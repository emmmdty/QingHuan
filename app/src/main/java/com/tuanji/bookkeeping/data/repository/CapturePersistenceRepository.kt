package com.tuanji.bookkeeping.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.tuanji.bookkeeping.domain.AccessibilityAiClassification
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.domain.MemoryPrefill
import com.tuanji.bookkeeping.domain.MemoryPrefillCatalog
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.SavedAccessibilityPayment
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.domain.toRootType
import com.tuanji.bookkeeping.engine.bookkeeping.AccountMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogAccount
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogCategory
import com.tuanji.bookkeeping.engine.bookkeeping.CategoryMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.ChannelMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.ParsedAccessibilityPayment
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * 自动捕获（无障碍 + 通知）持久化与去重仓库：
 * 负责待核对通知预填、通知确认入账与无障碍直接入账的共享事务去重与账户/分类匹配。
 */
class CapturePersistenceRepository(
    private val db: TuanJiDatabase,
    private val personalMemory: PersonalMemoryStore,
    private val draftWriter: TransactionDraftWriter
) {
    internal suspend fun loadMemoryPrefillCatalog(): MemoryPrefillCatalog = MemoryPrefillCatalog(
        categories = db.categoryDao().getAllCategories()
            .filter { !it.isArchived && !PendingCategories.isPendingCategoryId(it.id) },
        ledgers = db.ledgerDao().getAllLedgers().filter { !it.isArchived },
        platforms = db.platformDao().getAllPlatforms().filter { !it.isArchived },
        paymentAccounts = db.paymentAccountDao().getAllAccounts().filter { !it.isArchived }
    )

    private fun MemoryPrefillCatalog.capturePlatform(hint: String?, scene: String?) =
        platforms.singleOrNull { it.name == (hint ?: scene) }

    private fun MemoryPrefillCatalog.captureAccount(method: String, pkg: String): PaymentAccountEntity? {
        val hint = if (method == "余额" && pkg == "com.eg.android.AlipayGphone") "支付宝余额" else method
        val lastFour = Regex("""(?<!\d)\d{4}(?!\d)""").find(hint)?.value
        if (lastFour != null) return paymentAccounts.singleOrNull { it.lastFour == lastFour }
        val accounts = paymentAccounts.map { CatalogAccount(it.id, it.name, it.institution, it.isLiability, it.isArchived) }
        val match = AccountMatcher.matchCapture(hint, accounts) ?: return null
        return paymentAccounts.singleOrNull { it.id == match.id }
    }

    /** 通知只预填本地待核对字段，不改变确认方式。 */
    suspend fun prefillNotification(
        draft: ReviewDraft,
        platformHint: String?,
        paymentMethod: String? = null
    ): ReviewDraft = withContext(Dispatchers.IO) {
        val catalog = loadMemoryPrefillCatalog()
        val scene = ChannelMatcher.captureScene(draft.sourcePackage, platformHint)
        val ledger = catalog.ledgers.firstOrNull { it.isDefault }
        val recommendation = if (draft.merchant.isBlank()) MemoryRecommendation() else personalMemory.recommend(
            PreferenceQuery(ledger?.id, draft.direction, draft.merchant, scene)
        )
        fun target(field: MemoryField) = recommendation.fields[field]?.takeIf { it.prefill && !it.conflict }?.value
        val category = catalog.categories.singleOrNull {
            it.id == target(MemoryField.CATEGORY) && it.rootType.name == draft.direction
        }
        val platform = catalog.platforms.singleOrNull { it.id == target(MemoryField.PLATFORM) }
            ?: catalog.capturePlatform(platformHint, scene)
        val account = if (paymentMethod != null) catalog.captureAccount(paymentMethod, draft.sourcePackage)
            else catalog.paymentAccounts.singleOrNull { it.id == target(MemoryField.PAYMENT_ACCOUNT) }
        draft.copy(
            merchant = MemoryPrefill.canonicalMerchant(recommendation, draft.merchant) ?: draft.merchant,
            categoryName = category?.name ?: draft.categoryName,
            categoryId = category?.id,
            platformName = platform?.name.orEmpty(),
            paymentAccountName = account?.name.orEmpty(),
            captureScene = scene,
            note = draft.note.takeUnless { it == NOTIFICATION_NOTE }.orEmpty()
        )
    }

    /**
     * 通知待核对草稿确认入账：在同一 Room 写事务内同时检查同来源幂等与跨来源同订单号精确重复，
     * 防止无障碍与通知双路并发确认同一订单产生重复账单。返回 (transactionId, duplicate)。
     */
    suspend fun saveConfirmedReviewDraft(
        draft: TransactionDraft,
        orderRef: String?,
        learning: LearningOptions
    ): Pair<Long, Boolean> = withContext(Dispatchers.IO) {
        val ref = CrossSourceReconciler.normalizeSourceRef(orderRef ?: draft.sourceRef)
            ?: CrossSourceReconciler.normalizeSourceRef(CrossSourceReconciler.extractOrderRef(draft.note))
        saveCapture(draft.copy(sourceRef = ref), learning)
    }

    // 通知确认与无障碍共用写锁。只在至少一侧缺少支付时间时容忍短暂投递延迟。
    private suspend fun saveCapture(draft: TransactionDraft, learning: LearningOptions?): Pair<Long, Boolean> =
        db.withTransaction {
            val dao = db.transactionDao()
            draft.sourceDraftId?.let { id ->
                dao.getBySourceDraftId(id)?.let { return@withTransaction it.id to true }
            }
            val ref = draft.sourceRef
            val time = draft.paymentTimeMillis ?: draft.occurredAt.resolvedEpochMillis()
            val merchant = CrossSourceReconciler.merchantKey(draft.merchant.value.orEmpty())
            val candidates = dao.captureCandidates(
                requireNotNull(draft.amountCents.value), requireNotNull(draft.effectiveRootType).toRootType(),
                ref, time - 60_000L, time + 60_000L
            )
            fun TransactionEntity.reference() = orderRef
                ?: CrossSourceReconciler.normalizeSourceRef(CrossSourceReconciler.extractOrderRef(note))
            val exact = ref?.let { candidates.firstOrNull { it.reference() == ref } }
            val match = exact ?: candidates.singleOrNull { row ->
                if (ref != null && row.reference() != null) return@singleOrNull false
                val other = CrossSourceReconciler.merchantKey(row.merchant)
                val sameMerchant = merchant.isNotEmpty() && merchant == other
                val sameScene = draft.captureScene != null && draft.captureScene == row.captureScene()
                if (!sameMerchant && !(sameScene && (merchant.isEmpty() || other.isEmpty()))) return@singleOrNull false
                val paid = row.paymentTimeMillis
                if (draft.paymentTimeMillis != null && paid != null) {
                    CrossSourceReconciler.samePaymentTime(time, paid, draft.paymentMinuteOnly || row.paymentMinuteOnly)
                } else {
                    abs(time - (paid ?: row.occurredAtMillis)) <= 15_000L &&
                        (sameScene || (sameMerchant && (draft.captureScene == null || row.captureScene() == null)))
                }
            }
            if (match != null) {
                // 后到的详情可能补齐单号或支付时间，不能改动用户已校正的账单字段。
                val refineTime = draft.paymentTimeMillis != null && (match.paymentTimeMillis == null ||
                    (match.paymentMinuteOnly && !draft.paymentMinuteOnly))
                if ((match.orderRef == null && ref != null) || refineTime) {
                    dao.updateTransaction(
                        match.copy(
                            orderRef = match.orderRef ?: ref,
                            paymentTimeMillis = if (refineTime) draft.paymentTimeMillis else match.paymentTimeMillis,
                            paymentMinuteOnly = if (refineTime) draft.paymentMinuteOnly else match.paymentMinuteOnly
                        )
                    )
                }
                return@withTransaction match.id to true
            }
            draftWriter.persistInTransaction(draft, learning).transactionId to false
        }

    suspend fun findAccessibilityTransactionId(sourceDraftId: String): Long? = withContext(Dispatchers.IO) {
        if (sourceDraftId.isBlank()) return@withContext null
        db.transactionDao().getBySourceDraftId(sourceDraftId)?.id
    }

    /** 转账页账户提示与本地活跃支付账户模糊匹配：优先尾号，其次账户名/机构，歧义时放弃。 */
    private fun matchTransferAccounts(
        fromHint: String?,
        toHint: String?,
        accounts: List<PaymentAccountEntity>
    ): Pair<Long, Long>? {
        val from = matchPaymentAccountHint(fromHint, accounts) ?: return null
        val to = matchPaymentAccountHint(toHint, accounts) ?: return null
        if (from.id == to.id) return null
        return from.id to to.id
    }

    private fun matchPaymentAccountHint(
        hint: String?,
        accounts: List<PaymentAccountEntity>
    ): PaymentAccountEntity? {
        val raw = hint?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val noise = Regex("""[\s\-_()（）]""")
        val normalizedHint = raw.replace(noise, "")
        val hintDigits = raw.filter { it.isDigit() }
        val scored = accounts.mapNotNull { account ->
            var score = 0
            val lastFourDigits = account.lastFour.filter { it.isDigit() }
            val lastFour = if (lastFourDigits.length >= 4) lastFourDigits.takeLast(4) else ""
            if (lastFour.length == 4 && hintDigits.contains(lastFour)) score += 100
            val name = account.name.trim()
            val normalizedName = name.replace(noise, "")
            if (normalizedName.isNotEmpty()) {
                when {
                    normalizedHint.contains(normalizedName) -> score += 60 + normalizedName.length
                    normalizedHint.length >= 2 && normalizedName.contains(normalizedHint) ->
                        score += 40 + normalizedHint.length
                    name.length >= 2 && raw.contains(name) -> score += 40 + name.length
                }
            }
            val institution = account.institution.trim()
            val normalizedInstitution = institution.replace(noise, "")
            if (normalizedInstitution.isNotEmpty()) {
                when {
                    normalizedHint.contains(normalizedInstitution) -> score += 30
                    institution.length >= 2 && raw.contains(institution) -> score += 30
                    normalizedHint.length >= 2 && normalizedInstitution.contains(normalizedHint) -> score += 10
                }
            }
            if (score > 0) account to score else null
        }.sortedByDescending { it.second }
        val best = scored.firstOrNull() ?: return null
        val second = scored.getOrNull(1)
        if (second != null && second.second == best.second) return null
        return best.first
    }

    /**
     * 无障碍自动记账：直接落库（不写待核对草稿），AI 判断与本地习惯/词典预填仅用于分类/商户/账户补全；
     * 未匹配分类落方向隔离的「待分类」，自动入账不写入习惯学习（LearningOptions.remember=false）。
     */
    suspend fun saveAccessibilityPayment(
        parsed: ParsedAccessibilityPayment,
        ai: AccessibilityAiClassification? = null,
        aiUsed: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): SavedAccessibilityPayment = withContext(Dispatchers.IO) {
        val catalog = loadMemoryPrefillCatalog()
        fun categoryLabel(id: Long): String =
            catalog.categories.firstOrNull { it.id == id }?.name
                ?: if (PendingCategories.isPendingCategoryId(id)) PendingCategories.NAME else "待分类"

        db.transactionDao().getBySourceDraftId(parsed.draftId)?.let { existing ->
            return@withContext SavedAccessibilityPayment(
                transactionId = existing.id,
                duplicate = true,
                amountCents = existing.amountCents,
                rootType = existing.rootType,
                merchant = existing.merchant,
                categoryName = categoryLabel(existing.categoryId),
                occurredAtMillis = existing.occurredAtMillis,
                sourceAppLabel = parsed.appLabel,
                aiUsed = existing.createdByAi
            )
        }

        val activeCategories = catalog.categories
        val activeLedgers = catalog.ledgers
        val activePlatforms = catalog.platforms
        val activePaymentAccounts = catalog.paymentAccounts

        fun parseRootType(raw: String?): DraftRootType? = when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "EXPENSE" -> DraftRootType.EXPENSE
            "INCOME" -> DraftRootType.INCOME
            "EXCLUDED" -> DraftRootType.EXCLUDED
            else -> null
        }

        // AI 只能确认本地方向或把普通消费判为不计收支；不能把支出/收入在无人工确认下互相翻转。
        val localRoot = parseRootType(parsed.direction) ?: DraftRootType.EXPENSE
        val aiRootRaw = parseRootType(ai?.rootType)
        val effectiveAiRoot = aiRootRaw?.takeIf { candidate ->
            candidate == localRoot || (candidate == DraftRootType.EXCLUDED && localRoot != DraftRootType.INCOME)
        }
        val rootType = effectiveAiRoot ?: localRoot
        val rootEnum = rootType.toRootType()
        // 仅 EXCLUDED 且本地能匹配到两个不同活跃账户时才写入转出/转入账户；否则仍可保存 EXCLUDED。
        val matchedTransfer = if (rootType == DraftRootType.EXCLUDED) {
            matchTransferAccounts(parsed.transferFromHint, parsed.transferToHint, activePaymentAccounts)
        } else {
            null
        }

        val merchantSeed = parsed.merchant.trim().ifBlank { ai?.merchant?.trim().orEmpty() }
        val defaultLedgerId = activeLedgers.firstOrNull { it.isDefault }?.id
            ?: activeLedgers.firstOrNull()?.id
        val scene = ChannelMatcher.captureScene(parsed.packageName, parsed.platformHint)
        val recommendation = if (merchantSeed.isBlank()) MemoryRecommendation() else personalMemory.recommend(
            PreferenceQuery(defaultLedgerId, rootType.name, merchantSeed, scene = scene),
            nowMillis = nowMillis
        )
        val merchant = MemoryPrefill.canonicalMerchant(recommendation, merchantSeed) ?: merchantSeed

        fun recommendedId(field: MemoryField): Long? =
            recommendation.fields[field]?.takeIf { it.prefill && !it.conflict }?.value

        val memoryCategoryId = recommendedId(MemoryField.CATEGORY)
            ?.takeIf { id -> activeCategories.any { it.id == id && it.rootType == rootEnum } }

        // AI 只在分类名确实存在于对应当前根类型活跃分类中时采用，否则回退本地规则。
        val aiCategoryId = ai?.categoryName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
            val aiRootEnum = effectiveAiRoot?.toRootType() ?: rootEnum
            activeCategories.firstOrNull {
                it.name == name && it.rootType == aiRootEnum && it.parentId != null
            }?.id ?: activeCategories.firstOrNull {
                it.name == name && it.rootType == aiRootEnum
            }?.id
        }

        val matcherCategoryId = if (aiCategoryId == null && memoryCategoryId == null) {
            val hints = buildList {
                if (merchant.isNotBlank()) add(merchant)
                if (parsed.merchant.isNotBlank()) add(parsed.merchant)
                if (parsed.appLabel.isNotBlank()) add(parsed.appLabel)
                parsed.summary.split('·', ' ')
                    .map { it.trim() }
                    .filter { it.length >= 2 }
                    .take(6)
                    .forEach { add(it) }
            }
            CategoryMatcher.match(
                rootType = rootType.name,
                hints = hints,
                categories = activeCategories.map {
                    CatalogCategory(
                        id = it.id,
                        rootType = it.rootType.name,
                        parentId = it.parentId,
                        name = it.name,
                        archived = it.isArchived
                    )
                }
            )?.id?.takeIf { id -> activeCategories.any { it.id == id && it.rootType == rootEnum } }
        } else {
            null
        }

        // 已确认的本地习惯优先于本次 AI 猜测，避免用户纠正后下一笔又被模型改回去。
        val categoryId = memoryCategoryId ?: aiCategoryId ?: matcherCategoryId
        val categoryName = categoryId?.let { id -> activeCategories.firstOrNull { it.id == id }?.name }
            ?: PendingCategories.NAME

        val memoryPlatformId = recommendedId(MemoryField.PLATFORM)
            ?.takeIf { id -> activePlatforms.any { it.id == id } }
        val platformId = memoryPlatformId ?: catalog.capturePlatform(parsed.platformHint, scene)?.id
        val method = parsed.paymentMethod
        val accountId = if (method != null) {
            catalog.captureAccount(method, parsed.packageName)?.id
        } else recommendedId(MemoryField.PAYMENT_ACCOUNT)
            ?.takeIf { id -> activePaymentAccounts.any { it.id == id } }
        val ledgerId = recommendedId(MemoryField.LEDGER)
            ?.takeIf { id -> activeLedgers.any { it.id == id } }
            ?: defaultLedgerId
        val ledgerIds = listOfNotNull(ledgerId)

        // 转账页若无法匹配本地转出/转入账户，不要用记忆推荐的账户冒充转出账户。
        val hasTransferHints = rootType == DraftRootType.EXCLUDED &&
            (!parsed.transferFromHint.isNullOrBlank() || !parsed.transferToHint.isNullOrBlank())
        val draft = TransactionDraftFactory.fromAccessibility(
            parsed = parsed,
            rootType = rootType,
            categoryId = categoryId,
            ledgerIds = ledgerIds,
            platformId = platformId,
            paymentAccountId = matchedTransfer?.first ?: if (hasTransferHints) null else accountId,
            merchant = merchant,
            note = "",
            captureScene = scene,
            createdByAi = aiUsed,
            nowMillis = nowMillis,
            transferAccountId = matchedTransfer?.second
        )
        val (savedId, duplicate) = saveCapture(draft, learning = null)
        val saved = db.transactionDao().getById(savedId)
        SavedAccessibilityPayment(
            transactionId = savedId,
            duplicate = duplicate,
            amountCents = saved?.amountCents ?: parsed.amountCents,
            rootType = saved?.rootType ?: rootEnum,
            merchant = saved?.merchant ?: merchant,
            categoryName = saved?.categoryId?.let { categoryLabel(it) } ?: categoryName,
            occurredAtMillis = saved?.occurredAtMillis ?: parsed.occurredAtMillis,
            sourceAppLabel = parsed.appLabel,
            aiUsed = saved?.createdByAi ?: aiUsed
        )
    }

    companion object {
        /** 进程级线程安全缓存实例：供通知监听与无障碍服务复用，避免每次回调重复初始化仓库。 */
        fun getSharedInstance(context: Context): CapturePersistenceRepository =
            BookkeepingRepository.getSharedInstance(context).capturePersistenceRepository
    }
}

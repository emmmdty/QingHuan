package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.AccountMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogAccount
import com.tuanji.bookkeeping.engine.memory.AliasStatus
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation

/** 预填只读取未归档目录；由调用方传入活跃目录快照。 */
data class MemoryPrefillCatalog(
    val categories: List<CategoryEntity>,
    val ledgers: List<LedgerEntity>,
    val platforms: List<PlatformEntity>,
    val paymentAccounts: List<PaymentAccountEntity>
)

/**
 * 本地习惯推荐/个人词典的统一预填映射：手动编辑器、AI 对话/在线模型草稿与 CSV 预览共用同一规则。
 * 只在本机应用，不进入任何在线请求；只填空值或未匹配值，不覆盖已识别字段；关联人仍只推荐不自动预填。
 */
object MemoryPrefill {

    fun canonicalMerchant(recommendation: MemoryRecommendation, currentMerchant: String): String? {
        if (recommendation.aliasStatus != AliasStatus.RESOLVED) return null
        val canonical = recommendation.canonicalMerchant?.trim().orEmpty()
        if (canonical.isEmpty() || canonical == currentMerchant.trim()) return null
        return canonical
    }

    /** 草稿账本名能唯一解析到活跃账本时，作为记忆查询的账本作用域。 */
    fun ledgerScopeId(ledgerNames: List<String>, catalog: MemoryPrefillCatalog): Long? {
        val matched = ledgerNames.mapNotNull { name ->
            catalog.ledgers.firstOrNull { it.name == name }?.id
        }.distinct()
        return matched.singleOrNull()
    }

    private fun prefillTarget(
        recommendation: MemoryRecommendation,
        field: MemoryField
    ): Long? {
        val rec = recommendation.fields[field] ?: return null
        if (!rec.prefill || rec.conflict) return null
        return rec.value
    }

    private fun activeCategory(catalog: MemoryPrefillCatalog, id: Long, rootType: RootType): CategoryEntity? =
        catalog.categories.firstOrNull {
            it.id == id && it.rootType == rootType && !it.isArchived &&
                !PendingCategories.isPendingCategoryId(it.id)
        }

    fun applyToAiDraft(
        draft: AiTransactionDraft,
        recommendation: MemoryRecommendation,
        catalog: MemoryPrefillCatalog
    ): AiTransactionDraft {
        var result = draft
        val currentCategoryKnown = catalog.categories.any {
            it.rootType == draft.rootType && !it.isArchived && it.name == draft.categoryName
        }
        if (!currentCategoryKnown) {
            val catId = prefillTarget(recommendation, MemoryField.CATEGORY)
            val cat = catId?.let { activeCategory(catalog, it, draft.rootType) }
            if (cat != null) result = result.copy(categoryName = cat.name)
        }
        val currentPlatformKnown = catalog.platforms.any { !it.isArchived && it.name == draft.platformName }
        if (draft.platformName.isBlank() || !currentPlatformKnown) {
            val platform = prefillTarget(recommendation, MemoryField.PLATFORM)
                ?.let { id -> catalog.platforms.firstOrNull { it.id == id && !it.isArchived } }
            if (platform != null) result = result.copy(platformName = platform.name)
        }
        val currentAccountKnown = catalog.paymentAccounts.any {
            !it.isArchived && it.name == draft.paymentAccountName
        }
        if (draft.paymentAccountName.isBlank() || !currentAccountKnown) {
            val matched = AccountMatcher.matchCapture(draft.paymentAccountName, catalog.paymentAccounts.map {
                CatalogAccount(it.id, it.name, it.institution, it.isLiability, it.isArchived)
            })
            val account = matched?.let { match -> catalog.paymentAccounts.single { it.id == match.id } } ?: prefillTarget(recommendation, MemoryField.PAYMENT_ACCOUNT)
                ?.let { id -> catalog.paymentAccounts.firstOrNull { it.id == id && !it.isArchived } }
            if (account != null) result = result.copy(paymentAccountName = account.name)
        }
        val defaultLedger = catalog.ledgers.firstOrNull { it.isDefault && !it.isArchived }
        val fallbackLedgerNames = listOfNotNull(defaultLedger?.name)
        val ledgerIsOnlyFallback = draft.ledgerNames.isEmpty() || draft.ledgerNames == fallbackLedgerNames
        if (ledgerIsOnlyFallback) {
            val ledger = prefillTarget(recommendation, MemoryField.LEDGER)
                ?.let { id -> catalog.ledgers.firstOrNull { it.id == id && !it.isArchived } }
            if (ledger != null && ledger.id != defaultLedger?.id) {
                result = result.copy(ledgerNames = listOf(ledger.name))
            }
        }
        // MemoryField.PERSON 只推荐候选，不自动预填。
        val alias = canonicalMerchant(recommendation, draft.merchant)
        var merchant = alias ?: draft.merchant
        val basis = buildList {
            if (alias != null) add("个人词典 · ${recommendation.matchedMerchant ?: draft.merchant} → $alias")
            fun explain(field: MemoryField, name: String, value: String) {
                val rec = recommendation.fields.getValue(field)
                if (alias == null && draft.merchant.isBlank() && rec.matchesNoteMerchant) {
                    merchant = checkNotNull(recommendation.matchedMerchant)
                }
                val source = if (rec.source == "EXPLICIT_RULE") "固定规则" else rec.reason.ifBlank { "近期选择" }
                add("$name → $value（$source）")
            }
            if (result.categoryName != draft.categoryName) explain(MemoryField.CATEGORY, "分类", result.categoryName)
            if (result.platformName != draft.platformName) explain(MemoryField.PLATFORM, "平台", result.platformName)
            if (result.paymentAccountName != draft.paymentAccountName) {
                explain(MemoryField.PAYMENT_ACCOUNT, "账户", result.paymentAccountName)
            }
            if (result.ledgerNames != draft.ledgerNames) explain(MemoryField.LEDGER, "账本", result.ledgerNames.single())
        }
        return result.copy(merchant = merchant, memoryBasis = basis)
    }

    fun applyToCsvPreview(
        preview: ImportedBillPreview,
        recommendation: MemoryRecommendation,
        catalog: MemoryPrefillCatalog
    ): ImportedBillPreview {
        var result = preview
        val categoryKnown = preview.categoryId > 0L && catalog.categories.any {
            it.id == preview.categoryId && it.rootType == preview.rootType && !it.isArchived &&
                !PendingCategories.isPendingCategoryId(it.id)
        }
        if (!categoryKnown) {
            val cat = prefillTarget(recommendation, MemoryField.CATEGORY)
                ?.let { activeCategory(catalog, it, preview.rootType) }
            if (cat != null) {
                result = result.copy(categoryId = cat.id, categoryName = cat.name)
            }
        }
        if (preview.platformId == null) {
            val platform = prefillTarget(recommendation, MemoryField.PLATFORM)
                ?.let { id -> catalog.platforms.firstOrNull { it.id == id && !it.isArchived } }
            if (platform != null) result = result.copy(platformId = platform.id)
        }
        if (preview.paymentAccountId == null) {
            val account = prefillTarget(recommendation, MemoryField.PAYMENT_ACCOUNT)
                ?.let { id -> catalog.paymentAccounts.firstOrNull { it.id == id && !it.isArchived } }
            if (account != null) {
                result = result.copy(paymentAccountId = account.id, paymentAccountName = account.name)
            }
        }
        if (preview.ledgerNames.isEmpty()) {
            val ledger = prefillTarget(recommendation, MemoryField.LEDGER)
                ?.let { id -> catalog.ledgers.firstOrNull { it.id == id && !it.isArchived } }
            if (ledger != null) result = result.copy(ledgerNames = listOf(ledger.name))
        }
        if (result.merchant != preview.merchant) {
            // 商户别名规范化后同步指纹，确保去重仍按规范商户比较。
            result = result.copy(fingerprint = BillFingerprint.compute(result))
        }
        return result
    }
}

fun MemoryField.displayLabel(): String = when (this) {
    MemoryField.CATEGORY -> "分类"
    MemoryField.PLATFORM -> "消费平台"
    MemoryField.LEDGER -> "账本"
    MemoryField.PAYMENT_ACCOUNT -> "支付账户"
    MemoryField.PERSON -> "关联人"
}

package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.ai.AiTransactionDraft
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftOffsetKind
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.ParsedAccessibilityPayment
import java.time.ZoneId
import java.util.Locale

/** 入口解析需要的目录快照；由调用方按入口语义传入活跃或全部目录。 */
data class DraftCatalog(
    val categories: List<CategoryEntity>,
    val ledgers: List<LedgerEntity>,
    val platforms: List<PlatformEntity>,
    val paymentAccounts: List<PaymentAccountEntity>,
    val people: List<PersonEntity>
)

fun RootType.toDraftRootType(): DraftRootType = when (this) {
    RootType.EXPENSE -> DraftRootType.EXPENSE
    RootType.INCOME -> DraftRootType.INCOME
    RootType.EXCLUDED -> DraftRootType.EXCLUDED
}

fun DraftRootType.toRootType(): RootType = when (this) {
    DraftRootType.EXPENSE -> RootType.EXPENSE
    DraftRootType.INCOME -> RootType.INCOME
    DraftRootType.EXCLUDED -> RootType.EXCLUDED
}

fun DraftRootType.toDirectionOrNull(): Direction? = when (this) {
    DraftRootType.EXPENSE -> Direction.EXPENSE
    DraftRootType.INCOME -> Direction.INCOME
    DraftRootType.EXCLUDED -> null
}

fun OffsetKind.toDraftOffsetKind(): DraftOffsetKind = when (this) {
    OffsetKind.REFUND -> DraftOffsetKind.REFUND
    OffsetKind.REIMBURSEMENT -> DraftOffsetKind.REIMBURSEMENT
}

fun DraftOffsetKind.toOffsetKind(): OffsetKind = when (this) {
    DraftOffsetKind.REFUND -> OffsetKind.REFUND
    DraftOffsetKind.REIMBURSEMENT -> OffsetKind.REIMBURSEMENT
}

/**
 * 各普通流水入口到统一草稿的纯映射：分类/账本/账户/平台/关联人解析规则只在这里维护，
 * 入口本身不再拼装持久化实体。
 */
object TransactionDraftFactory {

    fun draftTimeOf(epochMillis: Long, precision: TimePrecision = TimePrecision.MINUTE): DraftTime =
        DraftTime.fromEpochMillis(epochMillis, precision, ZoneId.systemDefault().id)

    fun dateOnlyOf(epochMillis: Long): DraftTime =
        DraftTime.dateOnly(FormatUtils.toLocalDate(epochMillis), ZoneId.systemDefault().id)

    fun <T> userEvidence(value: T?): FieldEvidence<T> =
        FieldEvidence(value = value, source = EvidenceSource.USER_EXPLICIT)

    private fun activeLedgerIds(ledgers: List<LedgerEntity>): List<Long> =
        listOfNotNull(ledgers.firstOrNull { it.isDefault }?.id ?: ledgers.firstOrNull()?.id)

    private fun draftRootTypeOf(directionText: String): DraftRootType =
        when (runCatching { RootType.valueOf(directionText.uppercase(Locale.ROOT)) }.getOrDefault(RootType.EXPENSE)) {
            RootType.EXPENSE -> DraftRootType.EXPENSE
            RootType.INCOME -> DraftRootType.INCOME
            RootType.EXCLUDED -> DraftRootType.EXCLUDED
        }

    /** AI 文本/语音/图片草稿确认（ID-first：优先按有效活跃 ID 解析，缺失或失效时回退名称匹配）。 */
    fun fromAi(draft: AiTransactionDraft, catalog: DraftCatalog): TransactionDraft {
        val rootType = draft.rootType.toDraftRootType()
        val categoryName = draft.categoryName.trim()
        val matchedCategoryById = draft.categoryId?.let { cid ->
            catalog.categories.firstOrNull { !it.isArchived && it.id == cid && it.rootType == draft.rootType }
        }
        val matchedCategory = matchedCategoryById ?: if (
            categoryName.isBlank() || categoryName == PendingCategories.NAME || categoryName == "未分类"
        ) {
            null
        } else {
            catalog.categories.firstOrNull { !it.isArchived && it.name == categoryName && it.rootType == draft.rootType }
                ?: catalog.categories.firstOrNull { it.name == categoryName && it.rootType == draft.rootType }
        }
        val category = matchedCategory?.let { CategoryAssignment.Resolved(it.id) }
            ?: CategoryAssignment.Pending(rootType)
        val activeLedgersById = catalog.ledgers.filter { !it.isArchived }.associateBy { it.id }
        val ledgerIdsById = draft.ledgerIds
            ?.mapNotNull { lid -> activeLedgersById[lid]?.id }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
        val ledgerIds = ledgerIdsById ?: draft.ledgerNames.mapNotNull { name ->
            catalog.ledgers.firstOrNull { !it.isArchived && it.name == name }?.id
                ?: catalog.ledgers.firstOrNull { it.name == name }?.id
        }.distinct().ifEmpty { activeLedgerIds(catalog.ledgers) }
        val platformId = draft.platformId?.let { pid ->
            catalog.platforms.firstOrNull { !it.isArchived && it.id == pid }?.id
        } ?: catalog.platforms.firstOrNull { !it.isArchived && it.name == draft.platformName }?.id
            ?: catalog.platforms.firstOrNull { it.name == draft.platformName }?.id
        val paymentAccountId = draft.paymentAccountId?.let { aid ->
            catalog.paymentAccounts.firstOrNull { !it.isArchived && it.id == aid }?.id
        } ?: catalog.paymentAccounts.firstOrNull { !it.isArchived && it.name == draft.paymentAccountName }?.id
            ?: catalog.paymentAccounts.firstOrNull { it.name == draft.paymentAccountName }?.id
        val matchedPerson = draft.personId?.let { pid ->
            catalog.people.firstOrNull { !it.isArchived && it.id == pid }
                ?: catalog.people.firstOrNull { it.id == pid }
        } ?: draft.personName.takeIf { it.isNotBlank() }?.let { name ->
            catalog.people.filter { it.name == name }.distinctBy { it.id }.singleOrNull()
        }
        val occurredMillis = FormatUtils.parseIsoDateTime(draft.occurredDate, draft.occurredTime)
        val occurredAt = if (draft.occurredTime.isNotBlank()) {
            draftTimeOf(
                occurredMillis,
                if (draft.occurredTime.count { it == ':' } >= 2) TimePrecision.SECOND else TimePrecision.MINUTE
            )
        } else {
            dateOnlyOf(occurredMillis)
        }
        val direction = rootType.toDirectionOrNull()
        val amountCents = requireNotNull(FormatUtils.yuanDoubleToCentsExact(draft.amountYuan)) {
            "草稿金额无效：必须为正数且最多两位小数"
        }
        return TransactionDraft(
            draftId = DraftId(draft.draftId),
            source = DraftSource.AI_TEXT,
            status = DraftStatus.CONFIRMED,
            occurredAt = occurredAt,
            amountCents = FieldEvidence(amountCents, EvidenceSource.MODEL_SUGGESTION),
            rootType = FieldEvidence(rootType, EvidenceSource.MODEL_SUGGESTION),
            direction = direction?.let { FieldEvidence(it, EvidenceSource.MODEL_SUGGESTION) } ?: FieldEvidence(),
            category = FieldEvidence(category, EvidenceSource.MODEL_SUGGESTION),
            ledgerIds = FieldEvidence(ledgerIds, EvidenceSource.MODEL_SUGGESTION),
            merchant = FieldEvidence(draft.merchant, EvidenceSource.MODEL_SUGGESTION),
            platformId = FieldEvidence(platformId, EvidenceSource.MODEL_SUGGESTION),
            paymentAccountId = FieldEvidence(paymentAccountId, EvidenceSource.MODEL_SUGGESTION),
            personId = FieldEvidence(matchedPerson?.id, EvidenceSource.MODEL_SUGGESTION),
            note = draft.note,
            sourceDraftId = draft.draftId,
            createdByAi = true
        )
    }

    /** 通知捕获待核对草稿确认。 */
    fun fromReview(draft: ReviewDraft, catalog: DraftCatalog): TransactionDraft {
        val legacy = if (draft.captureScene == null) legacyCaptureFields(draft.id, draft.note) else null
        val rootType = draftRootTypeOf(draft.direction)
        val matchedCategoryId = draft.categoryId?.takeIf { id ->
            catalog.categories.any { it.id == id && it.rootType == rootType.toRootType() }
        } ?: catalog.categories.firstOrNull {
            it.name == draft.categoryName && it.rootType == rootType.toRootType()
        }?.id
        val category = matchedCategoryId?.let { CategoryAssignment.Resolved(it) }
            ?: CategoryAssignment.Pending(rootType)
        val platformId = catalog.platforms.firstOrNull { it.name == draft.platformName }?.id
        val paymentAccountId = catalog.paymentAccounts.firstOrNull { it.name == draft.paymentAccountName }?.id
        val occurredAt = if (draft.hasExplicitTime) {
            draftTimeOf(draft.occurredAtMillis, if (draft.paymentMinuteOnly) TimePrecision.MINUTE else TimePrecision.SECOND)
        } else {
            dateOnlyOf(draft.occurredAtMillis)
        }
        val direction = rootType.toDirectionOrNull()
        return TransactionDraft(
            draftId = DraftId(draft.id),
            source = draft.source,
            status = DraftStatus.CONFIRMED,
            occurredAt = occurredAt,
            amountCents = FieldEvidence(draft.amountCents, EvidenceSource.USER_EXPLICIT),
            rootType = FieldEvidence(rootType, EvidenceSource.USER_EXPLICIT),
            direction = direction?.let { FieldEvidence(it, EvidenceSource.USER_EXPLICIT) } ?: FieldEvidence(),
            category = FieldEvidence(category, EvidenceSource.USER_EXPLICIT),
            ledgerIds = FieldEvidence(activeLedgerIds(catalog.ledgers), EvidenceSource.USER_EXPLICIT),
            merchant = FieldEvidence(draft.merchant, EvidenceSource.USER_EXPLICIT),
            platformId = FieldEvidence(platformId, EvidenceSource.USER_EXPLICIT),
            paymentAccountId = FieldEvidence(paymentAccountId, EvidenceSource.USER_EXPLICIT),
            note = if (legacy == null) draft.note else "",
            sourceRef = CrossSourceReconciler.normalizeSourceRef(draft.orderRef ?: legacy?.order),
            paymentTimeMillis = draft.paymentTimeMillis,
            paymentMinuteOnly = draft.paymentMinuteOnly,
            captureScene = draft.captureScene ?: legacy?.scene,
            sourceDraftId = draft.id,
            createdByAi = false
        )
    }

    /** 首页常用模板「秒记」。 */
    fun fromTemplate(
        template: TemplateEntity,
        catalog: DraftCatalog,
        nowMillis: Long = System.currentTimeMillis(),
        draftId: DraftId = DraftId.random()
    ): TransactionDraft {
        val rootType = template.rootType.toDraftRootType()
        val matchedCategoryId = catalog.categories.firstOrNull {
            it.id == template.categoryId && it.rootType == template.rootType
        }?.id ?: catalog.categories.firstOrNull { it.rootType == template.rootType }?.id
        val category = matchedCategoryId?.let { CategoryAssignment.Resolved(it) }
            ?: CategoryAssignment.Pending(rootType)
        val ledgerId = template.ledgerId
            ?.takeIf { id -> catalog.ledgers.any { it.id == id } }
            ?: catalog.ledgers.firstOrNull { it.isDefault }?.id
            ?: catalog.ledgers.firstOrNull()?.id
        val direction = rootType.toDirectionOrNull()
        return TransactionDraft(
            draftId = draftId,
            source = DraftSource.TEMPLATE,
            status = DraftStatus.CONFIRMED,
            occurredAt = draftTimeOf(nowMillis),
            amountCents = FieldEvidence(template.amountCents, EvidenceSource.USER_EXPLICIT),
            rootType = FieldEvidence(rootType, EvidenceSource.USER_EXPLICIT),
            direction = direction?.let { FieldEvidence(it, EvidenceSource.USER_EXPLICIT) } ?: FieldEvidence(),
            category = FieldEvidence(category, EvidenceSource.USER_EXPLICIT),
            ledgerIds = FieldEvidence(listOfNotNull(ledgerId), EvidenceSource.USER_EXPLICIT),
            merchant = FieldEvidence(template.merchant, EvidenceSource.USER_EXPLICIT),
            platformId = FieldEvidence(
                template.platformId?.takeIf { id -> catalog.platforms.any { it.id == id } },
                EvidenceSource.USER_EXPLICIT
            ),
            paymentAccountId = FieldEvidence(
                template.paymentAccountId?.takeIf { id -> catalog.paymentAccounts.any { it.id == id } },
                EvidenceSource.USER_EXPLICIT
            ),
            personId = FieldEvidence(
                template.personId?.takeIf { id -> catalog.people.any { it.id == id } },
                EvidenceSource.USER_EXPLICIT
            ),
            note = template.note,
            createdAtMillis = nowMillis
        )
    }

    /** 外部 CSV 普通行。 */
    fun fromCsvNormal(
        preview: ImportedBillPreview,
        ledgerIds: List<Long>,
        draftId: DraftId = DraftId.random()
    ): TransactionDraft {
        val rootType = preview.rootType.toDraftRootType()
        val category = if (preview.categoryId > 0L) {
            CategoryAssignment.Resolved(preview.categoryId)
        } else {
            CategoryAssignment.Pending(rootType)
        }
        val direction = rootType.toDirectionOrNull()
        return TransactionDraft(
            draftId = draftId,
            source = DraftSource.CSV,
            status = DraftStatus.CONFIRMED,
            occurredAt = draftTimeOf(preview.occurredAtMillis),
            amountCents = FieldEvidence(preview.amountCents, EvidenceSource.CSV_IMPORT),
            rootType = FieldEvidence(rootType, EvidenceSource.CSV_IMPORT),
            direction = direction?.let { FieldEvidence(it, EvidenceSource.CSV_IMPORT) } ?: FieldEvidence(),
            category = FieldEvidence(category, EvidenceSource.CSV_IMPORT),
            ledgerIds = FieldEvidence(ledgerIds, EvidenceSource.CSV_IMPORT),
            merchant = FieldEvidence(preview.merchant, EvidenceSource.CSV_IMPORT),
            platformId = FieldEvidence(preview.platformId, EvidenceSource.CSV_IMPORT),
            paymentAccountId = FieldEvidence(preview.paymentAccountId, EvidenceSource.CSV_IMPORT),
            note = preview.note
        )
    }

    /** 外部 CSV 冲减行（仅本应用导出的 CSV 携带冲减关联）。 */
    fun fromCsvOffset(
        preview: ImportedBillPreview,
        target: TransactionEntity,
        targetLedgerIds: List<Long>,
        draftId: DraftId = DraftId.random()
    ): TransactionDraft = TransactionDraft(
        draftId = draftId,
        source = DraftSource.CSV,
        status = DraftStatus.CONFIRMED,
        occurredAt = draftTimeOf(preview.occurredAtMillis),
        amountCents = FieldEvidence(preview.amountCents, EvidenceSource.CSV_IMPORT),
        rootType = FieldEvidence(DraftRootType.EXPENSE, EvidenceSource.CSV_IMPORT),
        direction = FieldEvidence(Direction.EXPENSE, EvidenceSource.CSV_IMPORT),
        category = FieldEvidence(CategoryAssignment.Resolved(target.categoryId), EvidenceSource.CSV_IMPORT),
        ledgerIds = FieldEvidence(targetLedgerIds, EvidenceSource.CSV_IMPORT),
        merchant = FieldEvidence(target.merchant, EvidenceSource.CSV_IMPORT),
        platformId = FieldEvidence(target.platformId, EvidenceSource.CSV_IMPORT),
        paymentAccountId = FieldEvidence(preview.paymentAccountId, EvidenceSource.CSV_IMPORT),
        personId = FieldEvidence(target.personId, EvidenceSource.CSV_IMPORT),
        note = preview.note,
        offsetTargetId = target.id,
        offsetKind = preview.offsetKind?.toDraftOffsetKind()
    )

    /** 无障碍自动记账：直接入账（不进入待核对草稿），AI 判断结果由数据层预校验后传入。 */
    fun fromAccessibility(
        parsed: ParsedAccessibilityPayment,
        rootType: DraftRootType,
        categoryId: Long?,
        ledgerIds: List<Long>,
        platformId: Long? = null,
        paymentAccountId: Long? = null,
        merchant: String = parsed.merchant,
        note: String = "",
        createdByAi: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
        transferAccountId: Long? = null,
        captureScene: String? = null
    ): TransactionDraft {
        val direction = rootType.toDirectionOrNull()
        val category = categoryId?.let { CategoryAssignment.Resolved(it) }
            ?: CategoryAssignment.Pending(rootType)
        return TransactionDraft(
            draftId = DraftId(parsed.draftId),
            source = DraftSource.ACCESSIBILITY,
            status = DraftStatus.CONFIRMED,
            occurredAt = draftTimeOf(parsed.occurredAtMillis, if (parsed.paymentMinuteOnly) TimePrecision.MINUTE else TimePrecision.SECOND),
            amountCents = FieldEvidence(parsed.amountCents, EvidenceSource.GENERIC_RULE),
            rootType = FieldEvidence(rootType, EvidenceSource.GENERIC_RULE),
            direction = direction?.let { FieldEvidence(it, EvidenceSource.GENERIC_RULE) } ?: FieldEvidence(),
            category = FieldEvidence(category, EvidenceSource.GENERIC_RULE),
            ledgerIds = FieldEvidence(ledgerIds, EvidenceSource.GENERIC_RULE),
            merchant = FieldEvidence(merchant.trim(), EvidenceSource.GENERIC_RULE),
            platformId = FieldEvidence(platformId, EvidenceSource.GENERIC_RULE),
            paymentAccountId = FieldEvidence(paymentAccountId, EvidenceSource.GENERIC_RULE),
            note = note,
            captureScene = captureScene,
            paymentTimeMillis = parsed.occurredAtMillis.takeIf { parsed.hasPaymentTime },
            paymentMinuteOnly = parsed.paymentMinuteOnly,
            transferAccountId = transferAccountId,
            sourceDraftId = parsed.draftId,
            sourceRef = CrossSourceReconciler.normalizeSourceRef(parsed.orderRef),
            createdByAi = createdByAi,
            createdAtMillis = nowMillis
        )
    }

    /** 周期预期确认入账。 */
    fun fromRecurring(
        occurrence: RecurringOccurrenceEntity,
        rule: RecurringBillEntity,
        categoryExists: Boolean,
        ledgerId: Long?,
        nowMillis: Long = System.currentTimeMillis(),
        draftId: DraftId = DraftId.random()
    ): TransactionDraft {
        val rootType = occurrence.rootType.toDraftRootType()
        val category = if (categoryExists && occurrence.categoryId > 0L) {
            CategoryAssignment.Resolved(occurrence.categoryId)
        } else {
            CategoryAssignment.Pending(rootType)
        }
        val direction = rootType.toDirectionOrNull()
        return TransactionDraft(
            draftId = draftId,
            source = DraftSource.RECURRING,
            status = DraftStatus.CONFIRMED,
            occurredAt = draftTimeOf(occurrence.dueAtMillis),
            amountCents = FieldEvidence(occurrence.amountCents, EvidenceSource.USER_EXPLICIT),
            rootType = FieldEvidence(rootType, EvidenceSource.USER_EXPLICIT),
            direction = direction?.let { FieldEvidence(it, EvidenceSource.USER_EXPLICIT) } ?: FieldEvidence(),
            category = FieldEvidence(category, EvidenceSource.USER_EXPLICIT),
            ledgerIds = FieldEvidence(listOfNotNull(ledgerId), EvidenceSource.USER_EXPLICIT),
            merchant = FieldEvidence(occurrence.title, EvidenceSource.USER_EXPLICIT),
            platformId = FieldEvidence(rule.platformId, EvidenceSource.USER_EXPLICIT),
            paymentAccountId = FieldEvidence(rule.paymentAccountId, EvidenceSource.USER_EXPLICIT),
            personId = FieldEvidence(rule.personId, EvidenceSource.USER_EXPLICIT),
            note = listOf(
                rule.note.trim(),
                rule.accountLabel.trim().takeIf { it.isNotBlank() && !rule.note.contains(it) }?.let { "账号：$it" }.orEmpty()
            ).filter { it.isNotBlank() }.joinToString(" · "),
            sourceDraftId = "recurring:${rule.id}:${occurrence.periodKey}",
            createdAtMillis = nowMillis
        )
    }
}

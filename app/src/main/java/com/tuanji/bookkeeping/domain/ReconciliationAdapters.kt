package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.ai.AiTransactionDraft
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry

/**
 * 把手动账单、AI 草稿、CSV 预览行、通知待核对草稿统一映射成对账条目。
 * 只做字段归一化，不决定是否入账/删除。
 */
object ReconciliationAdapters {

    fun fromAiDraft(
        draft: AiTransactionDraft,
        source: DraftSource = DraftSource.AI_TEXT,
        fallbackMillis: Long = System.currentTimeMillis()
    ): ReconciliationEntry? {
        val cents = FormatUtils.yuanDoubleToCents(draft.amountYuan)
        if (cents <= 0L) return null
        val occurred = FormatUtils.parseIsoDateTime(draft.occurredDate, draft.occurredTime, fallbackMillis)
        return ReconciliationEntry(
            key = "ai:${draft.draftId}",
            source = source,
            sourceRef = CrossSourceReconciler.extractOrderRef(draft.note)
                ?: CrossSourceReconciler.extractOrderRef(draft.merchant),
            occurredAtMillis = occurred,
            hasExplicitTime = draft.occurredTime.isNotBlank(),
            amountCents = cents,
            direction = draft.rootType.name,
            merchant = draft.merchant,
            categoryKey = draft.categoryName,
            accountKey = draft.paymentAccountName,
            note = draft.note,
            confirmed = false
        )
    }

    fun fromPreview(
        preview: ImportedBillPreview,
        index: Int
    ): ReconciliationEntry {
        val key = buildString {
            append("csv:")
            append(preview.sourceRecordId ?: index)
            append(':')
            append(preview.fingerprint.take(12).ifBlank { index.toString() })
        }
        return ReconciliationEntry(
            key = key,
            source = DraftSource.CSV,
            sourceRef = CrossSourceReconciler.extractOrderRef(preview.note),
            occurredAtMillis = preview.occurredAtMillis,
            hasExplicitTime = true,
            amountCents = preview.amountCents,
            direction = preview.offsetKind?.name ?: preview.rootType.name,
            merchant = preview.merchant,
            categoryKey = preview.categoryName,
            accountKey = preview.paymentAccountName.orEmpty(),
            note = preview.note,
            confirmed = false
        )
    }

    fun fromTransaction(
        tx: TransactionEntity,
        categoryNames: Map<Long, String> = emptyMap(),
        accountNames: Map<Long, String> = emptyMap(),
        keyPrefix: String = "tx",
        source: DraftSource = DraftSource.MANUAL
    ): ReconciliationEntry = ReconciliationEntry(
        key = "$keyPrefix:${tx.id}",
        source = source,
        sourceRef = tx.orderRef ?: CrossSourceReconciler.extractOrderRef(tx.note),
        occurredAtMillis = tx.occurredAtMillis,
        paymentTimeMillis = tx.paymentTimeMillis,
        paymentMinuteOnly = tx.paymentMinuteOnly,
        hasExplicitTime = true,
        amountCents = tx.amountCents,
        direction = tx.offsetKind?.name ?: tx.rootType.name,
        merchant = tx.merchant,
        categoryKey = categoryNames[tx.categoryId] ?: tx.categoryId.toString(),
        accountKey = tx.paymentAccountId?.let { accountNames[it] ?: it.toString() }.orEmpty(),
        note = tx.note,
        confirmed = true
    )

    fun fromReviewDraft(draft: ReviewDraft): ReconciliationEntry = ReconciliationEntry(
        key = "review:${draft.id}",
        source = draft.source,
        sourceRef = draft.orderRef ?: CrossSourceReconciler.extractOrderRef(draft.note),
        occurredAtMillis = draft.occurredAtMillis,
        paymentTimeMillis = draft.paymentTimeMillis,
        paymentMinuteOnly = draft.paymentMinuteOnly,
        hasExplicitTime = draft.hasExplicitTime,
        amountCents = draft.amountCents,
        direction = draft.direction,
        merchant = draft.merchant,
        categoryKey = draft.categoryName,
        accountKey = draft.paymentAccountName,
        note = draft.note,
        confirmed = false
    )

    fun fromPendingManual(
        key: String,
        tx: TransactionEntity,
        categoryName: String = "",
        accountName: String = ""
    ): ReconciliationEntry = ReconciliationEntry(
        key = "manual:$key",
        source = DraftSource.MANUAL,
        sourceRef = tx.orderRef ?: CrossSourceReconciler.extractOrderRef(tx.note),
        occurredAtMillis = tx.occurredAtMillis,
        hasExplicitTime = true,
        amountCents = tx.amountCents,
        direction = if (tx.rootType == RootType.EXPENSE) "EXPENSE" else tx.rootType.name,
        merchant = tx.merchant,
        categoryKey = categoryName,
        accountKey = accountName,
        note = tx.note,
        confirmed = false
    )
}

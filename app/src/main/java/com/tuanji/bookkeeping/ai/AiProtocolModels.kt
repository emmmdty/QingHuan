package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import com.tuanji.bookkeeping.engine.bookkeeping.QueryMetric
import kotlinx.serialization.Serializable

@Serializable
data class AiMemoryActionMeta(
    val summary: String,
    val undoToken: String? = null,
    val undone: Boolean = false
)

@Serializable
data class AiHarnessChangeItem(
    val entityId: String,
    val summary: String
)

@Serializable
data class AiHarnessConflictItem(
    val entityId: String,
    val reason: String
)

/** 查询命中的少量候选流水。仅用于本地候选卡片，不携带完整账本明细。 */
@Serializable
data class AiHarnessCandidateItem(
    val stableId: String,
    val rowDigest: String,
    val amountCents: Long,
    val occurredDate: String,
    val categoryName: String = "",
    val merchant: String = "",
    val note: String = "",
    val isOffset: Boolean = false,
    val isEventChild: Boolean = false
)

@Serializable
data class AiHarnessReceiptMeta(
    val operationId: String = "",
    val tool: String = "",
    val status: String = "",
    val scopeLabel: String = "",
    val affectedCount: Int = 0,
    val changes: List<AiHarnessChangeItem> = emptyList(),
    val conflicts: List<AiHarnessConflictItem> = emptyList(),
    val candidateRows: List<AiHarnessCandidateItem> = emptyList(),
    val undoToken: String? = null,
    val undoTokens: List<String> = emptyList(),
    val undone: Boolean = false,
    val partialUndoAvailableCount: Int = 0,
    val undoSummary: String = ""
)

@Serializable
data class AiRefundPromptMeta(
    val amountCents: Long,
    val kind: String = "REFUND",
    val parsedDate: String? = null,
    val paymentAccountId: Long? = null,
    val stableIds: List<String> = emptyList(),
    val candidateDigests: Map<String, String> = emptyMap()
)

@Serializable
data class AiTextMessagePayload(
    val usage: AiUsageMetrics? = null,
    val memoryAction: AiMemoryActionMeta? = null,
    val harnessReceipt: AiHarnessReceiptMeta? = null,
    val document: Boolean = false,
    val retrySuggested: Boolean = false,
    val appAction: AppAction? = null,
    val contextReset: Boolean = false,
    val localOnly: Boolean = false,
    val localQuery: Boolean = false,
    val onlineReadOnly: Boolean = false,
    val refundPrompt: AiRefundPromptMeta? = null
)

@Serializable
data class AiMetricHighlight(
    val label: String,
    val value: String,
    val subtext: String = "",
    val accentHex: Long = 0xFFFF7A90
)

@Serializable
data class AiCategorySlice(
    val name: String,
    val amountYuan: Double,
    val ratio: Float,
    val colorHex: Long = 0xFFFF8A65,
    val offsetCents: Long = 0L
)

@Serializable
data class SpendingPattern(val title: String, val detail: String, val filter: BillLookup)

/** 峰值等卡片的明细可能只覆盖一天。解除筛选时要回到原查询的时间范围。 */
@Serializable
data class QueryReset(
    val title: String, val start: Long, val end: Long, val income: Boolean,
    val metric: QueryMetric, val review: Boolean, val compare: Boolean
) {
    fun query() = QueryContext(title, start, end, income = income, metric = metric, review = review, compare = compare)
}

@Serializable
data class AiAnalysisPayload(
    val periodTitle: String,
    val highlights: List<AiMetricHighlight>,
    val topCategories: List<AiCategorySlice> = emptyList(),
    val personHighlights: List<String> = emptyList(),
    val assetSummary: String = "",
    val amortizationSummary: String = "",
    val suggestions: List<String> = emptyList(),
    val usage: AiUsageMetrics? = null,
    val lookup: BillLookup? = null,
    val patterns: List<SpendingPattern> = emptyList(),
    val localInsights: LocalInsights? = null,
    val filterLabels: List<String> = emptyList(),
    val reset: QueryReset? = null,
    val noMatches: Boolean = false
)

@Serializable
data class AiStructuredResponse(
    val action: String = "chat", // "create_drafts" | "chat"
    val reply: String = "",
    val drafts: List<AiRawDraft> = emptyList(),
    val receiptTotalLine: String = "",
    val receiptDateLine: String = "",
    val receiptAmounts: List<Double> = emptyList()
)

@Serializable
data class AiRawDraft(
    val rootType: String = "EXPENSE",
    val amountYuan: Double = 0.0,
    val categoryName: String = "",
    val ledgerNames: List<String> = listOf("日常账本"),
    val merchant: String = "",
    val platformName: String = "",
    val paymentAccountName: String = "",
    val personName: String = "",
    val note: String = "",
    val occurredDate: String = "",
    val occurredTime: String = ""
)

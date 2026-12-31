package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import com.tuanji.bookkeeping.engine.bookkeeping.QueryMetric
import kotlinx.serialization.Serializable

@Serializable
data class AiTransactionDraft(
    val draftId: String,
    val revision: Int = 1,
    val rootType: RootType = RootType.EXPENSE,
    val amountYuan: Double,
    val categoryName: String = "",
    val ledgerNames: List<String> = listOf("日常账本"),
    val merchant: String = "",
    val platformName: String = "",
    val paymentAccountName: String = "",
    val personName: String = "",
    /** 同名关联人时用稳定 ID 消歧；旧消息/旧备份缺省为空，按姓名唯一匹配。 */
    val personId: Long? = null,
    val note: String = "",
    val occurredDate: String = "", // yyyy-MM-dd
    /** 显式时分（HH:mm 或 HH:mm:ss）；旧消息/只有日期时为空（A11 时间精度）。 */
    val occurredTime: String = "",
    val saved: Boolean = false,
    /** 用户明确取消（“算了/取消”）后卡片失效，不能再确认入账；旧消息缺省 false。 */
    val cancelled: Boolean = false,
    val bookingIssue: String = "",
    val savedTransactionId: Long? = null,
    /** 入账时记录的账单身份签名；用于撤销前核对，旧消息为空时拒绝直接删除。 */
    val savedTxSignature: String? = null,
    /** 入账时的账本纪元；导入/恢复备份后递增，使旧对话撤销关联失效（T02）。 */
    val savedLedgerEpoch: Long? = null,
    /** 入账时写入的跨库稳定 ID；撤销必须与库内稳定 ID 一致（A05）。 */
    val savedStableUid: String? = null,
    /** 仅本机卡片展示，来源于实际采用的预填。 */
    val memoryBasis: List<String> = emptyList(),
    /** ID-first 解析字段：目录匹配成功后回填，缺省为 null，100% 兼容旧序列化 JSON。 */
    val categoryId: Long? = null,
    val paymentAccountId: Long? = null,
    val platformId: Long? = null,
    val ledgerIds: List<Long>? = null
) {
    /** 若用户在编辑态修改了展示名称或收支方向但未同步更新 ID，清掉过期 ID 以免误绑旧目录。 */
    fun reconcileEditedIds(original: AiTransactionDraft?): AiTransactionDraft {
        if (original == null) return this
        return copy(
            categoryId = if (categoryName != original.categoryName || rootType != original.rootType) null else categoryId,
            paymentAccountId = if (paymentAccountName != original.paymentAccountName) null else paymentAccountId,
            platformId = if (platformName != original.platformName) null else platformId,
            ledgerIds = if (ledgerNames != original.ledgerNames) null else ledgerIds
        )
    }

    fun forConfirmation(original: AiTransactionDraft?): AiTransactionDraft =
        if (this == original) this else reconcileEditedIds(original).copy(memoryBasis = emptyList())
}

internal fun Int.plusTokens(other: Int): Int =
    (toLong() + other).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

@Serializable
data class AiUsageMetrics(
    val promptTokens: Int = 0,
    val cachedTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val reasoningTokens: Int = 0,
    /** 接口显式返回的美元报价（如 OpenCode Go list_cost / OpenRouter cost）；缺省时不凭空捏造金额。 */
    val providerCostUsd: Double? = null,
    val estimatedCostYuan: Double? = null,
    /** 标记本次计费口径（如 "provider_list_cost" / "provider_cost" / "none"）。 */
    val costSource: String = "",
    /** 服务商是否实际返回了有效 token 用量（区分 0 token 与接口未返回 usage）。 */
    val usageReported: Boolean = true,
    val modelId: String = "",
    val latencyMs: Long = 0L,
    val providerName: String = ""
) {
    val safePromptTokens: Int get() = promptTokens.coerceAtLeast(0)
    val safeCachedTokens: Int get() = cachedTokens.coerceIn(0, safePromptTokens)
    val safeCompletionTokens: Int get() = completionTokens.coerceAtLeast(0)
    val safeReasoningTokens: Int get() = reasoningTokens.coerceIn(0, safeCompletionTokens)
    val safeTotalTokens: Int
        get() {
            val sum = safePromptTokens.plusTokens(safeCompletionTokens)
            val raw = totalTokens.coerceAtLeast(0)
            return if (raw >= sum) raw else sum
        }
    val hasTokens: Boolean get() = safeTotalTokens > 0 || safePromptTokens > 0 || safeCompletionTokens > 0
    val cacheHitPercent: Int
        get() = if (safePromptTokens > 0) ((safeCachedTokens * 100L) / safePromptTokens).toInt().coerceIn(0, 100) else 0
    val hasExplicitCostEstimate: Boolean
        get() = providerCostUsd != null && providerCostUsd.isFinite() && providerCostUsd > 0 &&
            estimatedCostYuan != null && estimatedCostYuan.isFinite() && estimatedCostYuan > 0
}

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
    val undone: Boolean = false,
    val partialUndoAvailableCount: Int = 0,
    val undoSummary: String = ""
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
    val localQuery: Boolean = false
)

@Serializable
data class AiAssetDraft(
    val draftId: String,
    val itemType: String = "SUBSCRIPTION", // "SUBSCRIPTION" | "DURABLE_ASSET"
    val name: String,
    val amountCents: Long,
    val cycleDays: Int = 30,
    val billingCycleLabel: String = "按月",
    val categoryLabel: String = "AI工具",
    val startDateIso: String = "",
    val accountLabel: String = "",
    val paymentAccountName: String = "",
    val autoRenew: Boolean = true,
    val alsoRecordTransaction: Boolean = false,
    val note: String = "",
    val saved: Boolean = false,
    val cancelled: Boolean = false,
    val savedItemId: Long? = null,
    val savedTransactionId: Long? = null
)

@Serializable
data class AiDraftPayload(
    val drafts: List<AiTransactionDraft> = emptyList(),
    val usage: AiUsageMetrics? = null,
    val reviewReason: String = "",
    val assetDraft: AiAssetDraft? = null,
    val snapshots: List<AiSnapshotDraft> = emptyList()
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

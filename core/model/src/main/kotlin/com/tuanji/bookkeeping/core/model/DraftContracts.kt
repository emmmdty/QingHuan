package com.tuanji.bookkeeping.core.model

import java.time.LocalDate
import java.time.ZoneId

/** 收支方向（不计收支由 rootType 表达）。 */
enum class Direction {
    EXPENSE, INCOME
}

/** 统一草稿的根类型：支出 / 收入 / 不计收支。 */
enum class DraftRootType {
    EXPENSE, INCOME, EXCLUDED
}

/** 冲减类型（退款 / 报销）；与数据层 OffsetKind 一一映射。 */
enum class DraftOffsetKind {
    REFUND, REIMBURSEMENT
}

enum class DraftSource {
    MANUAL, AI_TEXT, AI_VOICE, AI_IMAGE, CSV, NOTIFICATION, TEMPLATE, RECURRING, ACCESSIBILITY, UNKNOWN
}

enum class DraftStatus {
    /** 缺关键事实（如金额），不能入账。 */
    NEEDS_INFO,
    /** 关键事实齐全但仅来自推测/模型或仍有冲突，需用户核对。 */
    NEEDS_REVIEW,
    /** 用户已确认，可写入正式账本。 */
    CONFIRMED,
    /** 用户取消；保留用于审计，不可再入账。 */
    CANCELLED
}

/** 时间的来源精度：只有日期时禁止伪造支付时刻。 */
enum class TimePrecision {
    DATE_ONLY, MINUTE, SECOND
}

enum class EvidenceSource {
    USER_EXPLICIT,
    USER_CONFIRMED,
    EXPLICIT_RULE,
    SESSION_REFERENCE,
    RECENT_PREFERENCE,
    GENERIC_RULE,
    MODEL_SUGGESTION,
    CSV_IMPORT,
    NONE
}

/** 单个字段的值 + 证据 + 候选 + 冲突标记；任何候选都不覆盖用户明确事实。 */
data class FieldEvidence<T>(
    val value: T? = null,
    val source: EvidenceSource = EvidenceSource.NONE,
    val candidates: List<T> = emptyList(),
    val conflict: Boolean = false,
    val reason: String = ""
) {
    val isExplicit: Boolean
        get() = source == EvidenceSource.USER_EXPLICIT || source == EvidenceSource.USER_CONFIRMED

    fun withExplicitUserValue(newValue: T, reason: String = ""): FieldEvidence<T> =
        copy(
            value = newValue,
            source = EvidenceSource.USER_EXPLICIT,
            candidates = emptyList(),
            conflict = false,
            reason = reason
        )
}

data class DraftTime(
    val epochMillis: Long? = null,
    val localDate: LocalDate? = null,
    val precision: TimePrecision = TimePrecision.DATE_ONLY,
    val zoneId: String = "Asia/Shanghai"
) {
    init {
        require(runCatching { ZoneId.of(zoneId) }.isSuccess) { "无效时区：$zoneId" }
        if (precision == TimePrecision.DATE_ONLY) {
            require(epochMillis == null) { "只有日期精度时不得伪造时刻 epochMillis" }
        }
    }

    companion object {
        fun dateOnly(localDate: LocalDate, zoneId: String = "Asia/Shanghai"): DraftTime =
            DraftTime(epochMillis = null, localDate = localDate, precision = TimePrecision.DATE_ONLY, zoneId = zoneId)

        fun withTime(
            epochMillis: Long,
            localDate: LocalDate,
            precision: TimePrecision,
            zoneId: String = "Asia/Shanghai"
        ): DraftTime {
            require(precision != TimePrecision.DATE_ONLY) { "带时刻的时间精度不能是 DATE_ONLY" }
            return DraftTime(epochMillis, localDate, precision, zoneId)
        }

        /** 按指定时区从毫秒时刻构造；非日期精度。 */
        fun fromEpochMillis(
            epochMillis: Long,
            precision: TimePrecision = TimePrecision.MINUTE,
            zoneId: String = ZoneId.systemDefault().id
        ): DraftTime {
            require(precision != TimePrecision.DATE_ONLY) { "带时刻的时间精度不能是 DATE_ONLY" }
            val date = java.time.Instant.ofEpochMilli(epochMillis).atZone(ZoneId.of(zoneId)).toLocalDate()
            return DraftTime(epochMillis, date, precision, zoneId)
        }
    }

    /**
     * 落库边界使用的毫秒值：只有日期精度时按所属时区当日零点落库，
     * 不把零点伪装成解析得到的支付时刻（epochMillis 仍保持为空）。
     */
    fun resolvedEpochMillis(): Long {
        epochMillis?.let { return it }
        val date = requireNotNull(localDate) { "草稿缺少日期或时刻" }
        return date.atStartOfDay(java.time.ZoneId.of(zoneId)).toInstant().toEpochMilli()
    }
}

/** 分类结果：未确定时显式进入按收支方向隔离的“待分类”，禁止挪用首个分类。 */
sealed interface CategoryAssignment {
    data class Resolved(val categoryId: Long) : CategoryAssignment
    data class Pending(val rootType: DraftRootType) : CategoryAssignment
}

/**
 * 落库用的系统“待分类”分类 ID，按收支方向隔离且为负数，避免与自增分类或预算保留值 0 冲突。
 * EXCLUDED 仅为兜底保留独立槽位；已确认的待分类支出/收入照常计入总额。
 */
object PendingCategoryIds {
    const val EXPENSE: Long = -1L
    const val INCOME: Long = -2L
    const val EXCLUDED: Long = -3L
    val all: Set<Long> = setOf(EXPENSE, INCOME, EXCLUDED)

    fun isPending(categoryId: Long?): Boolean = categoryId != null && categoryId in all

    fun idFor(rootType: DraftRootType): Long = when (rootType) {
        DraftRootType.EXPENSE -> EXPENSE
        DraftRootType.INCOME -> INCOME
        DraftRootType.EXCLUDED -> EXCLUDED
    }
}

/**
 * 统一交易草稿契约：所有普通流水入口（手动、AI、CSV、通知、模板、周期预期）
 * 最终都落到这一结构，再由数据层唯一写入路径落库。
 * 活动账单元属于独立聚合，使用 EventDraft，不在此契约内。
 */
data class TransactionDraft(
    /** 草稿身份；新交易稳定 ID 未显式提供时由它确定性推导。 */
    val draftId: DraftId,
    val revision: Int = 1,
    val source: DraftSource = DraftSource.UNKNOWN,
    /** 来源订单号，用于跨来源核对。 */
    val sourceRef: String? = null,
    val status: DraftStatus = DraftStatus.NEEDS_INFO,
    val occurredAt: DraftTime,
    val amountCents: FieldEvidence<Long> = FieldEvidence(),
    /** 根类型是落库的权威口径；direction 仅作为收支解析候选保留。 */
    val rootType: FieldEvidence<DraftRootType> = FieldEvidence(),
    val direction: FieldEvidence<Direction> = FieldEvidence(),
    val category: FieldEvidence<CategoryAssignment> = FieldEvidence(),
    val ledgerIds: FieldEvidence<List<Long>> = FieldEvidence(),
    val merchant: FieldEvidence<String> = FieldEvidence(),
    val platformId: FieldEvidence<Long> = FieldEvidence(),
    val paymentAccountId: FieldEvidence<Long> = FieldEvidence(),
    val personId: FieldEvidence<Long> = FieldEvidence(),
    val note: String = "",
    val mood: String = "",
    val amortizationItemId: Long? = null,
    /** 非空表示冲减记录，指向原支出。 */
    val offsetTargetId: Long? = null,
    val offsetKind: DraftOffsetKind? = null,
    /** 非空表示账户互转的转入账户；paymentAccountId 为转出账户。 */
    val transferAccountId: Long? = null,
    val attachmentPaths: List<String> = emptyList(),
    /** 非空表示原地更新已有交易；为空表示新增。 */
    val existingTransactionId: Long? = null,
    /** 编辑已有交易时保留的稳定 ID；新增交易为空时由 draftId 推导。 */
    val stableId: String? = null,
    /** 来源幂等键：非空时同一草稿重复确认返回原交易。 */
    val sourceDraftId: String? = null,
    /** 页面或通知明示的支付时间，独立于用户可编辑的记账时间。 */
    val paymentTimeMillis: Long? = null,
    /** 仅在来源明确缺秒时为真，旧数据按秒核对。 */
    val paymentMinuteOnly: Boolean = false,
    /** 自动捕获来源场景，供本地匹配，不写入备注。 */
    val captureScene: String? = null,
    val createdByAi: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    init {
        require(revision >= 1) { "草稿 revision 必须从 1 开始" }
        require(occurredAt.localDate != null || occurredAt.epochMillis != null) { "草稿必须带有日期或时刻" }
    }

    /** 根类型：显式 rootType 优先，缺失时由 direction 推导；EXCLUDED 必须显式携带。 */
    val effectiveRootType: DraftRootType?
        get() = rootType.value ?: when (direction.value) {
            Direction.EXPENSE -> DraftRootType.EXPENSE
            Direction.INCOME -> DraftRootType.INCOME
            null -> null
        }

    /** 只推进版本，不改 id，便于拒绝过期版本提交。 */
    fun nextRevision(nowMillis: Long): TransactionDraft =
        copy(revision = revision + 1, updatedAtMillis = nowMillis)
}

/** 确认前检查；缺关键事实不得入账。 */
data class DraftConfirmationCheck(
    val canConfirm: Boolean,
    val missingFields: List<String>,
    val reasons: List<String>
)

object DraftConfirmationRules {
    /** 确认前的草稿校验：已确认/已取消的草稿不可再次确认。 */
    fun check(draft: TransactionDraft): DraftConfirmationCheck =
        evaluate(draft, rejectConfirmed = true)

    /** 写入前的内容校验：允许已确认状态的提交草稿，只拒绝已取消草稿。 */
    fun checkForWrite(draft: TransactionDraft): DraftConfirmationCheck =
        evaluate(draft, rejectConfirmed = false)

    private fun evaluate(draft: TransactionDraft, rejectConfirmed: Boolean): DraftConfirmationCheck {
        val missing = mutableListOf<String>()
        val reasons = mutableListOf<String>()
        val cents = draft.amountCents.value
        if (cents == null || cents <= 0L) {
            missing += "amountCents"
            reasons += "缺少有效金额"
            if (draft.amountCents.conflict) reasons += "金额存在冲突"
        }
        val root = draft.effectiveRootType
        if (root == null) {
            missing += "rootType"
            reasons += "缺少收支方向或根类型"
        }
        val direction = draft.direction.value
        if (root != null && direction != null && root != DraftRootType.EXCLUDED) {
            val directionRoot = if (direction == Direction.EXPENSE) DraftRootType.EXPENSE else DraftRootType.INCOME
            if (directionRoot != root) {
                missing += "rootType"
                reasons += "收支方向与根类型不一致"
            }
        }
        if (rejectConfirmed && draft.status == DraftStatus.CONFIRMED) reasons += "草稿已确认"
        if (draft.status == DraftStatus.CANCELLED) reasons += "草稿已取消"
        val category = draft.category.value
        if (category == null) {
            missing += "category"
            reasons += "缺少分类或待分类标记"
        }
        if (draft.amountCents.conflict) reasons += "金额候选冲突需核对"
        return DraftConfirmationCheck(missing.isEmpty() && reasons.isEmpty(), missing, reasons)
    }
}

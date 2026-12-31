package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.core.model.TransactionDraft
import java.time.LocalDate

/** 金额在句子里的语义角色，避免把原价/优惠/数量当成实付。 */
enum class AmountRole {
    ACTUAL_PAID, ORIGINAL_PRICE, DISCOUNT, QUANTITY, UNIT_PRICE, BALANCE, REFUND, UNKNOWN
}

data class ParsedAmount(
    val cents: Long?,
    val rawText: String,
    val role: AmountRole = AmountRole.UNKNOWN,
    val precisionOk: Boolean = true,
    val conflict: Boolean = false
)

/** 分句后的候选片段，每句独立携带日期与金额，避免跨句串用。 */
data class ParsedSegment(
    val text: String,
    val amountCents: Long? = null,
    val direction: Direction? = null,
    val occurredAt: LocalDate? = null,
    /** 仅当 precision 为 MINUTE/SECOND 时携带真实时刻；只有日期时不伪造。 */
    val occurredAtMillis: Long? = null,
    val precision: TimePrecision = TimePrecision.DATE_ONLY,
    val categoryHint: String? = null,
    val merchantHint: String? = null,
    val rootType: String? = null
)

/** 引擎输入：固定参考时间/时区，便于纯函数重放与测试。 */
data class ParseInput(
    val text: String,
    val referenceDate: LocalDate,
    val referenceTimeMillis: Long,
    val zoneId: String = "Asia/Shanghai",
    val defaultDirection: Direction? = null
)

/** 引擎输出：只给候选与证据，不直接写库。 */
data class ParseOutput(
    val input: ParseInput,
    val intent: ParseIntent = ParseIntent.UNKNOWN,
    val segments: List<ParsedSegment> = emptyList(),
    val amounts: List<ParsedAmount> = emptyList(),
    val direction: FieldEvidence<Direction> = FieldEvidence(),
    val occurredAt: LocalDate? = null,
    val occurredAtMillis: Long? = null,
    val precision: TimePrecision = TimePrecision.DATE_ONLY,
    val warnings: List<String> = emptyList(),
    val rootType: String? = null
) {
    /** 由解析结果生成草稿字段；是否可入账由领域确认规则判断。 */
    fun toDraftEvidence(): FieldEvidence<Long> =
        FieldEvidence(
            value = segments.firstOrNull { it.amountCents != null }?.amountCents
                ?: amounts.firstOrNull { it.role == AmountRole.ACTUAL_PAID && !it.conflict }?.cents,
            source = com.tuanji.bookkeeping.core.model.EvidenceSource.GENERIC_RULE,
            conflict = amounts.any { it.conflict }
        )
}

enum class ParseIntent { CREATE, UPDATE, QUERY, REFUND, UNKNOWN }

/** 引擎契约：A06 实现真实解析；A04 先固定输入输出形状。 */
interface BookkeepingParserContract {
    fun parse(input: ParseInput): ParseOutput
    fun toDraft(output: ParseOutput, base: TransactionDraft): TransactionDraft
}

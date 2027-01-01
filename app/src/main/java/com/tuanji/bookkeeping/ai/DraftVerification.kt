package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.engine.bookkeeping.ComplexPayment

/** 对照独立识别结果，避免只比较总额时漏掉拆单、反向和错位。 */
internal fun verifyTextDrafts(
    text: String, proposed: List<AiTransactionDraft>, local: List<AiTransactionDraft>?
): String {
    ComplexPayment.review(text)?.let { return it }
    val paid = ComplexPayment.paidCents(text)
    fun cents(item: AiTransactionDraft) = FormatUtils.yuanDoubleToCentsExact(item.amountYuan)
    if (proposed.any { cents(it) == null } || local.orEmpty().any { cents(it) == null })
        return "有金额无法精确到分，请核对。"
    if (paid != null && (proposed.size != 1 || cents(proposed.single()) != paid))
        return "原文实付 ${FormatUtils.formatYuan(paid)}，请核对实付金额和笔数。"
    if (local.isNullOrEmpty()) return ""
    if (local.size != proposed.size)
        return "本地识别 ${local.size} 笔，AI 识别 ${proposed.size} 笔。请对照原文核对是否漏记或多记。"
    return local.zip(proposed).mapIndexedNotNull { index, (a, b) ->
        val fields = buildList {
            if (cents(a) != cents(b)) add("金额 ${FormatUtils.formatYuan(requireNotNull(cents(a)))} → ${FormatUtils.formatYuan(requireNotNull(cents(b)))}")
            if (a.rootType != b.rootType) add("收支方向 ${a.rootType.label} → ${b.rootType.label}")
            if (a.occurredDate.isNotEmpty() && b.occurredDate.isNotEmpty() && a.occurredDate != b.occurredDate)
                add("日期 ${a.occurredDate} → ${b.occurredDate}")
        }
        if (fields.isEmpty()) null else "第${index + 1}笔 " + fields.joinToString("，")
    }.let { if (it.isEmpty()) "" else it.joinToString("\n", prefix = "请核对差异（本地 → AI）\n") }
}

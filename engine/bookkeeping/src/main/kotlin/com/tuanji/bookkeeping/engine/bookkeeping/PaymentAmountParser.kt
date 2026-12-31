package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser

internal val failedPaymentStatus = Regex("""(?:支付|付款|扣款|交易|转账|收款)\s*(?:失败|[未不]成功)""")

// Both notification text and accessibility nodes may contain several currency amounts.
// Mask only the value attached to the label so a later payment on the same line survives.
private val informationalAmount = Regex(
    """(?:余额|可用|额度|积分|优惠|立减|满减|原价|已省|节省|限额|上限|待还|应还|最低还款|订单号|交易单号|卡号|尾号)(?:金额)?(?:为|还剩|剩余)?[：:\s]*(?:[¥￥]|RMB|CNY|人民币)?\s*[0-9][0-9,]*(?:\.[0-9]+)?\s*(?:元|块钱|块)?""",
    RegexOption.IGNORE_CASE
)

internal fun maskInformationalAmounts(content: String): String =
    informationalAmount.replace(content) { " ".repeat(it.value.length) }

internal fun parsePaymentCents(raw: String): Long? =
    when (val result = MoneyParser.parseToCents(raw.replace(",", ""))) {
        is MoneyParseResult.Ok -> result.cents.takeIf { it > 0L }
        is MoneyParseResult.Rejected -> null
    }

package com.tuanji.bookkeeping.core.model

import java.math.BigDecimal
import java.math.RoundingMode

/** 金额按分解析的结果；保留原始文本证据与失败原因，不做静默猜值。 */
sealed interface MoneyParseResult {
    data class Ok(val cents: Long, val rawText: String, val precisionDigits: Int) : MoneyParseResult
    data class Rejected(val rawText: String, val reason: String) : MoneyParseResult
}

/**
 * 纯函数金额解析：只接受十进制文本 -> 分，拒绝超过 2 位小数、空值、非数字和溢出。
 * 不负责从整句里挑数字（那是 engine:bookkeeping 的金额/意图解析）。
 */
object MoneyParser {
    const val MAX_CENTS: Long = 99_999_999_999_99L

    fun parseToCents(text: String): MoneyParseResult {
        val raw = text.trim()
        if (raw.isEmpty()) return MoneyParseResult.Rejected(text, "金额为空")
        // 排除科学计数法、货币符号和多数字混写；保留可选负号与小数点供符号规则判断。
        if (!Regex("^[+-]?\\d+(\\.\\d+)?$").matches(raw)) {
            return MoneyParseResult.Rejected(text, "不是有效的十进制金额")
        }
        val decimal = runCatching { BigDecimal(raw) }.getOrNull()
            ?: return MoneyParseResult.Rejected(text, "金额格式无效")
        val scale = decimal.stripTrailingZeros().scale()
        if (scale > 2) {
            return MoneyParseResult.Rejected(text, "金额超过 2 位小数")
        }
        val cents = runCatching {
            decimal.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        }.getOrNull() ?: return MoneyParseResult.Rejected(text, "金额超出范围")
        if (cents < 0L || cents > MAX_CENTS) {
            return MoneyParseResult.Rejected(text, "金额超出允许范围")
        }
        return MoneyParseResult.Ok(cents, raw, maxOf(scale, 0))
    }
}

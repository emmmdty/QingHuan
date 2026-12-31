package com.tuanji.bookkeeping.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 记账面板内置计算器表达式求值器：
 * 支持加减运算（例如 "12.5+8-2.3"），全程十进制精确转分，拒绝超过两位小数、科学计数法与溢出。
 */
object CalculatorEvaluator {
    private const val MAX_ABS_CENTS = 100_000_000_000_000L // 1 万亿元（分）
    private val unsignedDecimalRegex = Regex("^\\d+(?:\\.\\d*)?$|^\\.\\d+$")

    fun appendDigit(expr: String, digit: Char): String {
        val currentSegment = expr.substringAfterLast('+').substringAfterLast('-')
        if (currentSegment.contains('.')) {
            val decimals = currentSegment.substringAfter('.')
            if (decimals.length >= 2) return expr
        }
        if (currentSegment == "0" && digit != '.') {
            return expr.dropLast(1) + digit
        }
        if (expr.length >= 24) return expr
        return expr + digit
    }

    fun appendDot(expr: String): String {
        if (expr.isEmpty() || expr.endsWith('+') || expr.endsWith('-')) {
            return expr + "0."
        }
        val currentSegment = expr.substringAfterLast('+').substringAfterLast('-')
        if (currentSegment.contains('.')) return expr
        return "$expr."
    }

    fun appendOperator(expr: String, op: Char): String {
        if (expr.isEmpty()) return ""
        if (expr.endsWith('+') || expr.endsWith('-')) {
            return expr.dropLast(1) + op
        }
        if (expr.endsWith('.')) {
            return expr.dropLast(1) + op
        }
        return expr + op
    }

    fun backspace(expr: String): String = if (expr.isNotEmpty()) expr.dropLast(1) else ""

    fun hasPendingOperator(expr: String): Boolean {
        val trimmed = expr.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.drop(1).any { it == '+' || it == '-' }
    }

    private fun parseTokenToCents(token: String): Long? {
        if (!unsignedDecimalRegex.matches(token)) return null
        val normalized = if (token.endsWith('.')) token.dropLast(1) else token
        if (normalized.isEmpty()) return null
        val decimal = runCatching { BigDecimal(normalized) }.getOrNull() ?: return null
        if (decimal.stripTrailingZeros().scale() > 2) return null
        val cents = runCatching {
            decimal.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        }.getOrNull() ?: return null
        return cents.takeIf { it in 0L..MAX_ABS_CENTS }
    }

    /**
     * 按十进制精确计算表达式并返回“分”（Long）；无效、超过两位小数、溢出或结果 <= 0 返回 null。
     */
    fun evaluateToCents(expr: String): Long? {
        val cleaned = expr.replace(" ", "").replace("¥", "").replace("￥", "").replace(",", "")
        if (cleaned.isEmpty()) return null
        var sumCents = 0L
        var sign = 1L
        var numStart = 0
        var i = 0
        while (i <= cleaned.length) {
            val isEnd = i == cleaned.length
            val ch = if (!isEnd) cleaned[i] else '+'
            if (isEnd || (i > 0 && (ch == '+' || ch == '-'))) {
                val token = cleaned.substring(numStart, i)
                if (token.isNotEmpty()) {
                    val termCents = parseTokenToCents(token) ?: return null
                    val next = runCatching { Math.addExact(sumCents, Math.multiplyExact(sign, termCents)) }.getOrNull()
                        ?: return null
                    if (next < -MAX_ABS_CENTS || next > MAX_ABS_CENTS) return null
                    sumCents = next
                } else if (i == 0 && (ch == '+' || ch == '-')) {
                    // allow leading sign
                }
                if (!isEnd) {
                    sign = if (ch == '+') 1L else -1L
                    numStart = i + 1
                }
            }
            i++
        }
        return if (sumCents in 1L..MAX_ABS_CENTS) sumCents else null
    }

    fun collapseToPlainYuan(expr: String): String {
        val cents = evaluateToCents(expr) ?: return expr
        return FormatUtils.formatPlainYuan(cents)
    }
}

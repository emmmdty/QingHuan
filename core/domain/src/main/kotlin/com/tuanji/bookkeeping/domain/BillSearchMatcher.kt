package com.tuanji.bookkeeping.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer

/**
 * 账单与智记会话共用的多字段空格组合搜索引擎（纯 Kotlin）。
 *
 * 规则：
 * - 空格分隔的每个条件都必须命中同一笔记录（AND 语义）。
 * - 金额词（如 `268`、`¥268.00`、`268元`、`-268`、`+500`）按精确分值匹配，避免搜 `68` 误命中 `268`。
 * - 纯整数词同时允许命中独立数字边界的文本字段（如卡号尾号 `6218`、账本名 `2026实习`），但不会把 `68` 匹配进 `268`。
 * - 日期词支持 `2026-12-23`、`2026/12/23`、`2026.12.23`、`12月23日`、`12-23` 等常见写法。
 */
object BillSearchMatcher {

    data class SearchTerm(
        val raw: String,
        val normalizedText: String,
        val amountCents: Long? = null,
        val amountSign: Char? = null,
        val numericBoundaryRegex: Regex? = null,
        val normalizedDateVariants: List<String> = emptyList()
    )

    data class SearchableBill(
        val amountCents: Long,
        val rootTypeLabel: String, // "支出" | "收入" | "不计收支" | "不计"
        val isExpense: Boolean,
        val isIncome: Boolean,
        val titleOrMerchant: String = "",
        val categoryName: String = "",
        val parentCategoryName: String = "",
        val note: String = "",
        val accountName: String = "",
        val accountLastFour: String = "",
        val platformName: String = "",
        val personName: String = "",
        val personGroupName: String = "",
        val ledgerNames: List<String> = emptyList(),
        val dateIso: String = "", // yyyy-MM-dd
        val timeText: String = "", // HH:mm
        val sourceLabel: String = "" // "智记" | "手动"
    )

    private val MONEY_REGEX = Regex("^([+-])?[¥￥]?(\\d+(?:\\.\\d{1,2})?)元?$")
    private val DATE_FULL_REGEX = Regex("^(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?$")
    private val DATE_MD_REGEX = Regex("^(\\d{1,2})[-/月](\\d{1,2})日?$")
    private val THOUSANDS_COMMA_REGEX = Regex("(\\d),(?=\\d{3}(?:\\D|$))")
    private val DIGITS_ONLY_REGEX = Regex("^\\d+$")

    fun normalizeText(value: String?): String {
        if (value.isNullOrBlank()) return ""
        // 常见纯 ASCII 与基本汉字已是 NFKC 正规形式，跳过昂贵的 ICU Normalizer 调用；
        // 遇到全角数字/字母/标点或兼容字符时仍走完整 NFKC 归一，保证行为完全一致。
        var needsNfkc = false
        for (i in 0 until value.length) {
            val c = value[i].code
            if (c >= 128 && c !in 0x4E00..0x9FFF) {
                needsNfkc = true
                break
            }
        }
        val normalized = if (needsNfkc) Normalizer.normalize(value, Normalizer.Form.NFKC) else value
        return normalized.lowercase().trim()
    }

    fun parseTerms(query: String?): List<SearchTerm> {
        val cleaned = normalizeText(query).replace(THOUSANDS_COMMA_REGEX, "$1")
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { word ->
            val moneyMatch = MONEY_REGEX.matchEntire(word)
            if (moneyMatch != null) {
                val sign = moneyMatch.groupValues[1].firstOrNull()
                val numStr = moneyMatch.groupValues[2]
                val cents = runCatching {
                    BigDecimal(numStr).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
                }.getOrNull()
                val numRegex = if (DIGITS_ONLY_REGEX.matches(word)) {
                    Regex("(?:^|[^0-9.])${Regex.escape(word)}(?![0-9.])")
                } else null
                return@map SearchTerm(
                    raw = word,
                    normalizedText = word,
                    amountCents = cents,
                    amountSign = sign,
                    numericBoundaryRegex = numRegex
                )
            }
            val fullDate = DATE_FULL_REGEX.matchEntire(word)
            if (fullDate != null) {
                val y = fullDate.groupValues[1]
                val m = fullDate.groupValues[2].toInt()
                val d = fullDate.groupValues[3].toInt()
                val iso = "%s-%02d-%02d".format(y, m, d)
                val cn = "${y}年${m}月${d}日"
                return@map SearchTerm(
                    raw = word,
                    normalizedText = iso,
                    normalizedDateVariants = listOf(iso, cn)
                )
            }
            val mdDate = DATE_MD_REGEX.matchEntire(word)
            if (mdDate != null) {
                val m = mdDate.groupValues[1].toInt()
                val d = mdDate.groupValues[2].toInt()
                val suffix = "-%02d-%02d".format(m, d)
                val cn = "${m}月${d}日"
                return@map SearchTerm(
                    raw = word,
                    normalizedText = cn,
                    normalizedDateVariants = listOf(suffix, cn)
                )
            }
            SearchTerm(raw = word, normalizedText = word)
        }
    }

    fun matchesBill(terms: List<SearchTerm>, bill: SearchableBill): Boolean {
        if (terms.isEmpty()) return true
        val dateVariants = if (bill.dateIso.isBlank()) emptyList() else buildDateStrings(bill.dateIso)
        val combinedAccount = normalizeText("${bill.platformName}${bill.accountName}")
            .replace("·", "")
            .replace("-", "")
        val allTextFields = buildList(18) {
            fun addNorm(raw: String) {
                val n = normalizeText(raw)
                if (n.isNotEmpty()) add(n)
            }
            addNorm(bill.titleOrMerchant)
            addNorm(bill.categoryName)
            addNorm(bill.parentCategoryName)
            addNorm(bill.note)
            val normAcc = normalizeText(bill.accountName)
            if (normAcc.isNotEmpty()) {
                add(normAcc)
                if (normAcc.contains('·') || normAcc.contains('-')) {
                    add(normAcc.replace("·", "").replace("-", ""))
                }
            }
            addNorm(bill.accountLastFour)
            addNorm(bill.platformName)
            if (combinedAccount.isNotEmpty()) add(combinedAccount)
            addNorm(bill.personName)
            addNorm(bill.personGroupName)
            addNorm(bill.rootTypeLabel)
            addNorm(bill.sourceLabel)
            addNorm(bill.timeText)
            bill.ledgerNames.forEach { addNorm(it) }
            dateVariants.forEach { addNorm(it) }
        }

        val needsNumericBoundary = terms.any { it.numericBoundaryRegex != null }
        val numericBoundaryFields = if (!needsNumericBoundary) {
            emptyList()
        } else {
            buildList(8) {
                fun addNorm(raw: String) {
                    val n = normalizeText(raw)
                    if (n.isNotEmpty()) add(n)
                }
                addNorm(bill.titleOrMerchant)
                addNorm(bill.accountName)
                addNorm(bill.accountLastFour)
                addNorm(bill.note)
                addNorm(bill.personName)
                bill.ledgerNames.forEach { addNorm(it) }
            }
        }

        return terms.all { term ->
            when {
                term.amountCents != null -> {
                    val amountMatches = bill.amountCents == term.amountCents && when (term.amountSign) {
                        '+' -> bill.isIncome
                        '-' -> bill.isExpense
                        else -> true
                    }
                    if (amountMatches) {
                        true
                    } else {
                        val regex = term.numericBoundaryRegex ?: return@all false
                        numericBoundaryFields.any { regex.containsMatchIn(it) }
                    }
                }
                term.normalizedDateVariants.isNotEmpty() -> {
                    term.normalizedDateVariants.any { dv ->
                        allTextFields.any { it.contains(dv) }
                    }
                }
                else -> {
                    allTextFields.any { it.contains(term.normalizedText) }
                }
            }
        }
    }

    fun matchesTextFields(terms: List<SearchTerm>, fields: List<String>): Boolean {
        if (terms.isEmpty()) return true
        val normalized = fields.map { normalizeText(it) }.filter { it.isNotEmpty() }
        return terms.all { term ->
            when {
                term.amountCents != null -> {
                    val regex = term.numericBoundaryRegex
                    if (regex != null) {
                        normalized.any { regex.containsMatchIn(it) }
                    } else {
                        val plain = BigDecimal.valueOf(term.amountCents, 2).stripTrailingZeros().toPlainString()
                        val fixed = BigDecimal.valueOf(term.amountCents, 2).toPlainString()
                        normalized.any { it.contains(term.normalizedText) || it.contains(fixed) || it.contains(plain) }
                    }
                }
                term.normalizedDateVariants.isNotEmpty() -> {
                    term.normalizedDateVariants.any { dv -> normalized.any { it.contains(dv) } }
                }
                else -> normalized.any { it.contains(term.normalizedText) }
            }
        }
    }

    private fun buildDateStrings(iso: String): List<String> {
        val trimmed = iso.trim()
        val m = DATE_FULL_REGEX.matchEntire(trimmed) ?: return listOfNotNull(trimmed.takeIf { it.isNotEmpty() })
        val y = m.groupValues[1]
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        val padded = "%s-%02d-%02d".format(y, month, day)
        return listOf(
            padded,
            padded.replace("-", ""),
            padded.replace("-", "/"),
            "${y}年${month}月${day}日",
            "${y}年${month}月",
            "${month}月${day}日"
        )
    }
}

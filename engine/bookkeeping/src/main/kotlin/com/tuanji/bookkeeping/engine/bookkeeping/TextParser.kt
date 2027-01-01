package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.core.model.TransactionDraft
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 中文数字解析（含十百千万亿分段）；不识别“口语一百二=120”，按字面 102。 */
private fun parseChineseNumber(s: String): BigDecimal? {
    if (s.isEmpty()) return null
    var total = BigDecimal.ZERO
    var section = BigDecimal.ZERO
    var number = BigDecimal.ZERO
    var any = false
    for (ch in s) {
        when (ch) {
            '零', '〇' -> { number = BigDecimal.ZERO; any = true }
            '一' -> { number = BigDecimal.ONE; any = true }
            '二', '两' -> { number = BigDecimal(2); any = true }
            '三' -> { number = BigDecimal(3); any = true }
            '四' -> { number = BigDecimal(4); any = true }
            '五' -> { number = BigDecimal(5); any = true }
            '六' -> { number = BigDecimal(6); any = true }
            '七' -> { number = BigDecimal(7); any = true }
            '八' -> { number = BigDecimal(8); any = true }
            '九' -> { number = BigDecimal(9); any = true }
            '十' -> {
                if (number.compareTo(BigDecimal.ZERO) == 0) number = BigDecimal.ONE
                section = section.add(number.multiply(BigDecimal(10)))
                number = BigDecimal.ZERO
                any = true
            }
            '百' -> {
                if (number.compareTo(BigDecimal.ZERO) == 0) number = BigDecimal.ONE
                section = section.add(number.multiply(BigDecimal(100)))
                number = BigDecimal.ZERO
                any = true
            }
            '千' -> {
                if (number.compareTo(BigDecimal.ZERO) == 0) number = BigDecimal.ONE
                section = section.add(number.multiply(BigDecimal(1000)))
                number = BigDecimal.ZERO
                any = true
            }
            '万' -> {
                section = section.add(number)
                total = total.add(section.multiply(BigDecimal(10000)))
                section = BigDecimal.ZERO
                number = BigDecimal.ZERO
                any = true
            }
            '亿' -> {
                section = section.add(number)
                total = total.add(section).multiply(BigDecimal(100000000))
                section = BigDecimal.ZERO
                number = BigDecimal.ZERO
                any = true
            }
        }
    }
    if (!any) return null
    return total.add(section).add(number)
}

private fun trimPunctuation(text: String): String =
    text.trim().trim('，', ',', '。', '.', ';', '；', ':', '：', ' ')

private val pureTotalKeywordRegex = Regex("""一共|总共|合计|共计|共付|共""")
private val amountOnlyRegex = Regex(
    """^[¥￥]?\s*(?:\d[\d,]*(?:\.\d+)?|[零〇一二两三四五六七八九十百千万亿]+)\s*(?:元|块钱|块|圆|RMB|CNY)?$""",
    RegexOption.IGNORE_CASE
)

/** 纯总结段：仅“一共/总共/合计/共付/共 + 金额”（不含实付/原价/优惠等价格构成）。 */
private fun isPureTotalClause(text: String): Boolean {
    val trimmed = trimPunctuation(text)
    if (trimmed.isEmpty()) return false
    val match = pureTotalKeywordRegex.find(trimmed) ?: return false
    val prefix = trimmed.substring(0, match.range.first)
    if (prefix.any { !it.isWhitespace() && it !in "，,。.;；:：¥￥" }) return false
    val rest = trimPunctuation(
        trimmed.substring(0, match.range.first) + " " + trimmed.substring(match.range.last + 1)
    )
    return amountOnlyRegex.matches(rest)
}

/** 分句：逗号/分号/句号/换行与“另外/还有”切分，但价格构成子句并回所属交易。 */
object TextSegmenter {
    private val splitRegex = Regex("""[，；;。\n\r]+|(?<!\d),|,(?!\d)|另外|还有""")
    private val priceClauseRegex = Regex(
        """原价|标价|定价|优惠|减免|便宜|折扣|打折|满减|立减|实付|实际支付|合计|共计|共付|一共|总共|共花费|共花|券|抵扣|单价|余额|数量"""
    )

    // 空格只拆独立消费短句，避免把同一订单的价格构成或附加费拆成多笔。
    private val compactEntry = Regex(
        """(?:早餐|早饭|早茶|午餐|午饭|晚餐|晚饭|夜宵|宵夜|咖啡|奶茶|水果|零食|甜品|甜点|饮料|面包|外卖|便当|烧烤|火锅|面条|米粉|拉面|盖饭|快餐|汉堡|炸鸡|披萨|寿司|地铁|公交|打车|停车|洗车|加油|充电|高铁|火车|机票|酒店|买菜|生鲜|菜场|超市|便利店|电影|门票|药店|买药|挂号|看病|理发|健身|书店|买书|文具|日用品|纸巾|洗衣|话费|水费|电费|燃气|宽带|房租|物业|快递)[0-9]+(?:[.][0-9]{1,2})?元?"""
    )
    private val spaces = Regex("""[\s　]+""")

    private fun splitCompactEntries(clause: String): List<String> {
        val parts = clause.split(spaces)
        return if (parts.size > 1 && parts.all { compactEntry.matches(it) }) parts else listOf(clause)
    }

    fun split(text: String): List<String> {
        val clauses = splitRegex.split(text)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .flatMap(::splitCompactEntries)
        val merged = mutableListOf<String>()
        for (clause in clauses) {
            if (isPureTotalClause(clause)) {
                merged.add(clause)
                continue
            }
            if (priceClauseRegex.containsMatchIn(clause) && merged.isNotEmpty() && !isPureTotalClause(merged.last())) {
                merged[merged.lastIndex] = merged.last() + "，" + clause
            } else {
                merged.add(clause)
            }
        }
        return merged
    }
}

// 数字之间的横线也出现在店名、月日、时间段和门牌中。查询和记账共用这些边界。
internal val storeNumber = Regex("""(?<![\d-])7-11(?![\d-]|\s*(?:元|块))""")
internal val shortDashDate = Regex("""^(?!7-11\b)(0?[1-9]|1[0-2])-(0?[1-9]|[12]\d|3[01])(?=$|\s+(?!元|块)\p{IsHan})""")
internal val hourSpan = Regex("""(?<!\d)\d{1,2}\s*[至到~～—-]\s*\d{1,2}\s*(?:点|时)""")
internal val roomNumber = Regex("""(?<!\d)\d+-\d+\s*(?:室|房|楼|栋|单元)""")

/** 单句金额提取：保护日期/订单号/数量/型号，区分实付、原价、优惠等角色。 */
object AmountExtractor {

    private data class ProtectedRange(val start: Int, val endExclusive: Int)

    private data class RawNumber(
        val start: Int,
        val endExclusive: Int,
        val text: String,
        val chinese: Boolean
    )

    private data class Token(
        val start: Int,
        val endExclusive: Int,
        val rawText: String,
        val cents: Long?,
        val precisionOk: Boolean,
        val quantityBySuffix: Boolean,
        val suffixRefund: Boolean,
        val suffixDiscount: Boolean,
        var role: AmountRole?,
        var explicitActual: Boolean = false
    )

    private val protectedPatterns = listOf(
        storeNumber, shortDashDate, hourSpan, roomNumber, AccountMatcher.cardTail,
        Regex("""\d{4}\s*[-/.]\s*\d{1,2}\s*[-/.]\s*\d{1,2}"""),
        Regex("""\d{4}\s*年\s*\d{1,2}\s*月\s*\d{1,2}\s*[日号]?"""),
        Regex("""\d{4}\s*年(?:\s*\d{1,2}\s*月(?:\s*\d{1,2}\s*[日号]?)?)?"""),
        Regex("""\d{1,2}\s*月\s*\d{1,2}\s*[日号]?"""),
        Regex("""\d{1,2}\s*月"""),
        Regex("""[零〇一二两三四五六七八九十]{1,3}\s*月\s*[零〇一二两三四五六七八九十]{1,3}\s*[日号]?"""),
        Regex("""(?:凌晨|早上|上午|中午|下午|傍晚|晚上|夜里|晚间)?\s*(?:\d{1,2}|[零〇一二两三四五六七八九十]{1,3})\s*点(?:\s*(?:\d{1,2}|[零〇一二两三四五六七八九十]{1,3})\s*分?|\s*半)?"""),
        Regex("""\d{1,2}\s*[:：]\s*\d{2}(?:\s*[:：]\s*\d{2})?"""),
        Regex("""\d{1,2}\s*点(?:\s*\d{1,2}\s*分?|\s*半)?"""),
        Regex("""(?<!\d)\d{1,2}/\d{1,2}(?:/\d{1,2})?(?!\d)"""),
        Regex("""一共|总共|共计|共付|共花费|共花"""),
        Regex(
            """(?i)(?:订单号|订单编号|单号|编号|流水号|电话|手机号|手机号码|手机|卡号|身份证号?|快递单号|运单号|账号)\s*[:：#]?\s*[A-Za-z0-9-]{3,}"""
        )
    )

    private val arabicRegex = Regex("""(?<![\d.,])(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?(?![\d])""")
    private val chineseRegex = Regex("""[零〇一二两三四五六七八九十百千万亿]+""")
    private val longDigitsRegex = Regex("""\d{11,}""")

    private val measureWords = listOf(
        "平方米", "公斤", "千克", "厘米", "公里", "千米", "毫升", "分钟", "个月", "小时", "星期", "单元", "年级",
        "杯", "个", "人", "份", "张", "件", "瓶", "碗", "盒", "包", "袋", "只", "条", "斤", "克", "升",
        "听", "罐", "支", "根", "双", "套", "台", "本", "次", "回", "遍", "位", "名", "间", "晚", "天",
        "日", "号", "岁", "米", "片", "颗", "粒", "把", "扇", "辆", "架", "艘", "头", "匹", "枚", "板", "排",
        "组", "对", "副", "打", "箱", "桶", "壶", "串", "束", "朵", "棵", "株", "年", "周",
        "楼", "层", "期", "路", "步", "站", "栋", "座", "室", "届", "集", "季"
    ).sortedByDescending { it.length }

    private data class Clue(val role: AmountRole, val endIndex: Int, val word: String)

    private val cluePatterns = listOf(
        AmountRole.ORIGINAL_PRICE to Regex("""原价|标价|定价|原售价|满(?!减)"""),
        AmountRole.DISCOUNT to Regex("""优惠|便宜了?|减免|满减|立减|抵扣|折扣|打折|券|减(?!肥|少)"""),
        AmountRole.ACTUAL_PAID to Regex(
            """实付了?|实际支付|合计|共付|共计|一共|总共|共花费|共花|花了|花费|花销|付了|付款|支付|消费了?|用了|支出|扣款|扣了"""
        ),
        AmountRole.UNIT_PRICE to Regex("""单价|每(?:单位|支|杯|个|份|件|斤|张|次|瓶|碗|盒|包|袋|只|条|人|位|台|本|间|晚)"""),
        AmountRole.BALANCE to Regex("""余额(?!宝)|结余|可用余额|剩余额度"""),
        AmountRole.REFUND to Regex("""退款|退回|退费|退还|已退"""),
        AmountRole.QUANTITY to Regex("""数量|件数|份数|个数""")
    )

    private val refundSuffixWords = listOf("退款", "退回", "退费", "退还", "已退")
    private val discountSuffixWords = listOf("折", "%", "％", "优惠券", "代金券", "抵扣券", "满减券")

    private enum class CurrencyUnit { YUAN, JIAO, FEN }

    fun extract(segmentText: String): List<ParsedAmount> {
        if (segmentText.isBlank()) return emptyList()
        val protected = collectProtected(segmentText)

        val rawNumbers = mutableListOf<RawNumber>()
        for (m in arabicRegex.findAll(segmentText)) {
            val start = m.range.first
            val end = m.range.last + 1
            if (overlapsProtected(protected, start, end)) continue
            rawNumbers.add(RawNumber(start, end, m.value, chinese = false))
        }
        for (m in chineseRegex.findAll(segmentText)) {
            val start = m.range.first
            val end = m.range.last + 1
            if (overlapsProtected(protected, start, end)) continue
            rawNumbers.add(RawNumber(start, end, m.value, chinese = true))
        }
        rawNumbers.sortBy { it.start }

        val tokens = mutableListOf<Token>()
        var prevEnd = 0
        var consumedUntil = -1
        for (raw in rawNumbers) {
            if (raw.start < consumedUntil) continue

            if (!raw.chinese) {
                val token = buildArabicToken(segmentText, raw)
                if (token == null) {
                    prevEnd = maxOf(prevEnd, raw.endExclusive)
                    consumedUntil = maxOf(consumedUntil, raw.endExclusive)
                    continue
                }
                tokens.add(token)
                prevEnd = maxOf(prevEnd, token.endExclusive)
                consumedUntil = maxOf(consumedUntil, token.endExclusive)
            } else {
                val token = buildChineseToken(segmentText, raw)
                if (token == null) {
                    prevEnd = maxOf(prevEnd, raw.endExclusive)
                    consumedUntil = maxOf(consumedUntil, raw.endExclusive)
                    continue
                }
                tokens.add(token)
                prevEnd = maxOf(prevEnd, token.endExclusive)
                consumedUntil = maxOf(consumedUntil, token.endExclusive)
            }
        }

        // 第一轮：上下文角色。
        var explicitActual = false
        for (token in tokens) {
            when {
                token.quantityBySuffix -> token.role = AmountRole.QUANTITY
                token.suffixRefund -> token.role = AmountRole.REFUND
                token.suffixDiscount -> token.role = AmountRole.DISCOUNT
                else -> {
                    val tokenCtxStart = maxOf(0, minOf(token.start, contextStartFor(token, tokens, protected)))
                    val prefix = segmentText.substring(tokenCtxStart, token.start)
                    val clue = findClue(prefix)
                    if (clue != null) {
                        token.role = clue.role
                        if (clue.role == AmountRole.ACTUAL_PAID) {
                            token.explicitActual = true
                            explicitActual = true
                        }
                    }
                }
            }
        }

        // 第二轮：无明确线索默认实付；若同句已有明确实付则其他无标记数字不抢实付。
        for (token in tokens) {
            if (token.role == null) {
                token.role = if (explicitActual) AmountRole.UNKNOWN else AmountRole.ACTUAL_PAID
            }
        }

        val actualValues = tokens
            .filter { it.role == AmountRole.ACTUAL_PAID && it.cents != null }
            .mapNotNull { it.cents }
            .distinct()
        val hasConflict = actualValues.size > 1

        return tokens.map { token ->
            val role = token.role ?: AmountRole.UNKNOWN
            ParsedAmount(
                cents = token.cents,
                rawText = token.rawText,
                role = role,
                precisionOk = token.precisionOk,
                conflict = hasConflict && role == AmountRole.ACTUAL_PAID
            )
        }
    }

    private fun contextStartFor(
        token: Token,
        tokens: List<Token>,
        protected: List<ProtectedRange>
    ): Int {
        val index = tokens.indexOf(token)
        val prev = if (index > 0) tokens[index - 1].endExclusive else 0
        return maxOf(prev, protectedEndBefore(protected, token.start))
    }

    private fun findClue(prefix: String): Clue? {
        var best: Clue? = null
        for ((role, regex) in cluePatterns) {
            for (m in regex.findAll(prefix)) {
                val end = m.range.last
                val candidate = Clue(role, end, m.value)
                if (best == null || end > best.endIndex ||
                    (end == best.endIndex && m.value.length > best.word.length)
                ) {
                    best = candidate
                }
            }
        }
        return best
    }

    private fun buildArabicToken(text: String, raw: RawNumber): Token? {
        val start = raw.start
        val end = raw.endExclusive
        val hasPrefixCurrency = hasCurrencyPrefix(text, start)
        if (!hasPrefixCurrency) {
            val before = previousNonSpaceChar(text, start)
            if (before != null && before.isAsciiLetter()) return null
        }

        var spanEnd = end
        var unit = CurrencyUnit.YUAN
        var quantity = false
        var jiao: Int? = null
        var fen: Int? = null
        val suffixCurrency = matchCurrencySuffix(text, end)
        if (suffixCurrency != null) {
            spanEnd = suffixCurrency.second
            unit = suffixCurrency.third
            if (unit == CurrencyUnit.YUAN) {
                val composite = parseArabicCompositeTail(text, spanEnd)
                if (composite != null) {
                    jiao = composite.jiao
                    fen = composite.fen
                    spanEnd = composite.endExclusive
                }
            } else if (unit == CurrencyUnit.JIAO) {
                val tail = parseArabicFenAfterJiao(text, spanEnd)
                if (tail != null) {
                    fen = tail.fen
                    spanEnd = tail.endExclusive
                }
            }
        } else {
            val afterIdx = skipSpaces(text, end)
            val ch = text.getOrNull(afterIdx)
            if (ch != null && ch.isAsciiLetter()) return null
            val measure = matchMeasure(text, end)
            if (measure != null) {
                quantity = true
                spanEnd = measure.second
            }
        }

        val rawText = raw.text
        val numeric = rawText.replace(",", "")
        val parsed = parseArabicValue(numeric, unit, jiao, fen)
        val afterSpan = text.substring(spanEnd)
        val suffixRefund = startsWithAny(afterSpan.trimStart(), refundSuffixWords)
        val suffixDiscount = startsWithAny(afterSpan.trimStart(), discountSuffixWords)

        // 没有币种、没有量词、纯粹型号/版本号数字（如 v2、15G）不进入金额候选，上面已排除；
        // 无币种但无明确角色线索的数字保留，由两轮角色规则决定默认实付或 UNKNOWN。
        return Token(
            start = start,
            endExclusive = spanEnd,
            rawText = rawText,
            cents = parsed.first,
            precisionOk = parsed.second,
            quantityBySuffix = quantity,
            suffixRefund = suffixRefund,
            suffixDiscount = suffixDiscount,
            role = null
        )
    }

    private data class CompositeTail(val jiao: Int?, val fen: Int?, val endExclusive: Int)

    private fun parseArabicCompositeTail(text: String, from: Int): CompositeTail? {
        val i = skipSpaces(text, from)
        val d1Char = text.getOrNull(i) ?: return null
        val d1 = d1Char.digitToIntOrNull() ?: chineseDigitValue(d1Char) ?: return null
        val after = skipSpaces(text, i + 1)
        val nextChar = text.getOrNull(after)
        // 混合听写常见“18块五”。“18块五杯”“18块一共”中的汉字不是角。
        if (!d1Char.isDigit() && nextChar != null && nextChar !in "角毛分，,。.!！；;、") return null

        // 元/块 后直接跟“数字+分”（如 38元5分 或 38元52分）按分处理。
        if (nextChar == '分') {
            return CompositeTail(null, d1, after + 1)
        }
        // 角/毛：38元5角、38块5毛、38元5角2分、38块5毛2。
        if (nextChar == '角' || nextChar == '毛') {
            var pos = after + 1
            var fen: Int? = null
            val digitIdx = skipSpaces(text, pos)
            val d2Char = text.getOrNull(digitIdx)?.takeIf { it in '0'..'9' }
            if (d2Char != null && matchMeasure(text, digitIdx + 1) == null) {
                fen = d2Char - '0'
                val afterD2 = skipSpaces(text, digitIdx + 1)
                pos = if (text.getOrNull(afterD2) == '分') afterD2 + 1 else digitIdx + 1
            }
            return CompositeTail(d1, fen, pos)
        }
        // 直接紧跟两位数字+分：38元52分 -> 52 分。
        val d2Char = nextChar?.takeIf { it in '0'..'9' }
        if (d2Char != null) {
            val afterD2 = skipSpaces(text, after + 1)
            if (text.getOrNull(afterD2) == '分') {
                return CompositeTail(null, d1 * 10 + (d2Char - '0'), afterD2 + 1)
            }
            return null
        }
        // 量词开头的数字不当角（38元5杯、38元5个）。
        val afterMeasure = matchMeasure(text, i + 1)
        if (afterMeasure != null) return null
        // 单独的 1 位数字按角处理（38块5）。
        return CompositeTail(d1, null, i + 1)
    }

    private fun parseArabicFenAfterJiao(text: String, from: Int): CompositeTail? {
        val digitIdx = skipSpaces(text, from)
        val dChar = text.getOrNull(digitIdx)?.takeIf { it in '0'..'9' } ?: return null
        if (matchMeasure(text, digitIdx + 1) != null) return null
        val afterDigit = skipSpaces(text, digitIdx + 1)
        val end = if (text.getOrNull(afterDigit) == '分') afterDigit + 1 else digitIdx + 1
        return CompositeTail(null, dChar - '0', end)
    }

    private fun parseArabicValue(
        numeric: String,
        unit: CurrencyUnit,
        jiao: Int? = null,
        fen: Int? = null
    ): Pair<Long?, Boolean> {
        val yuanText = when (unit) {
            CurrencyUnit.YUAN -> if (jiao != null || fen != null) {
                runCatching {
                    var base = BigDecimal(numeric)
                    if (jiao != null) base = base.add(BigDecimal(jiao).movePointLeft(1))
                    if (fen != null) base = base.add(BigDecimal(fen).movePointLeft(2))
                    base.stripTrailingZeros().toPlainString()
                }.getOrNull() ?: return null to false
            } else {
                numeric
            }
            CurrencyUnit.JIAO -> runCatching {
                var base = BigDecimal(numeric).movePointLeft(1)
                if (fen != null) base = base.add(BigDecimal(fen).movePointLeft(2))
                base.stripTrailingZeros().toPlainString()
            }.getOrNull() ?: return null to false
            CurrencyUnit.FEN -> runCatching {
                BigDecimal(numeric).movePointLeft(2).stripTrailingZeros().toPlainString()
            }.getOrNull() ?: return null to false
        }
        val result = runCatching { MoneyParser.parseToCents(yuanText) }.getOrNull()
        return when (result) {
            is MoneyParseResult.Ok -> result.cents to true
            else -> null to false
        }
    }

    private fun buildChineseToken(text: String, raw: RawNumber): Token? {
        val start = raw.start
        val baseEnd = raw.endExclusive
        val baseValue = parseChineseNumber(raw.text) ?: return null

        val hasPrefixCurrency = hasCurrencyPrefix(text, start)
        var spanEnd = baseEnd
        var hasCurrency = hasPrefixCurrency
        var quantity = false
        var jiao: Int? = null
        var fen: Int? = null
        var valueYuan: BigDecimal = baseValue

        val firstAfter = text.getOrNull(baseEnd)
        if (firstAfter == '块' || firstAfter == '元' || firstAfter == '圆') {
            hasCurrency = true
            var pos = baseEnd + 1
            if (text.getOrNull(pos) == '钱') {
                pos += 1
            } else {
                val d1 = chineseDigitValue(text.getOrNull(pos))
                if (d1 != null && matchMeasure(text, pos + 1) != null) {
                    // 块/元 后的数字紧跟量词（三十八块五杯）时保留为数量，不当角。
                } else if (d1 != null) {
                    pos += 1
                    var d2: Int? = null
                    if (text.getOrNull(pos) == '毛' || text.getOrNull(pos) == '角') {
                        pos += 1
                        val d = chineseDigitValue(text.getOrNull(pos))
                        if (d != null) {
                            d2 = d
                            pos += 1
                            if (text.getOrNull(pos) == '分') pos += 1
                        }
                    } else {
                        val d = chineseDigitValue(text.getOrNull(pos))
                        if (d != null) {
                            d2 = d
                            pos += 1
                            if (text.getOrNull(pos) == '分') pos += 1
                        }
                    }
                    jiao = d1
                    fen = d2
                }
            }
            spanEnd = pos
            valueYuan = combineYuan(baseValue, jiao, fen)
        } else if (firstAfter == '毛' || firstAfter == '角') {
            hasCurrency = true
            var pos = baseEnd + 1
            val d = chineseDigitValue(text.getOrNull(pos))
            if (d != null) {
                fen = d
                pos += 1
                if (text.getOrNull(pos) == '分') pos += 1
            }
            spanEnd = pos
            valueYuan = baseValue.movePointLeft(1)
            if (fen != null) valueYuan = valueYuan.add(BigDecimal(fen).movePointLeft(2))
        }

        if (!hasCurrency) {
            val measure = matchMeasure(text, spanEnd)
            if (measure != null) {
                quantity = true
                spanEnd = measure.second
            }
        }

        if (!hasCurrency && !quantity) {
            val nextChar = text.getOrNull(spanEnd)
            val endBoundary = nextChar == null || !isHan(nextChar)
            val wholeText = text.trim() == text.substring(start, spanEnd)
            val preceding = text.substring(maxOf(0, start - 10), start)
            val clueBefore = findClue(preceding) != null
            val singleChar = raw.text.length == 1
            if (!(endBoundary || wholeText || clueBefore)) return null
            if (singleChar && !(wholeText || clueBefore)) return null
            if (singleChar && nextChar != null && isHan(nextChar)) return null
        }

        val yuanText = valueYuan.stripTrailingZeros().toPlainString()
        val result = runCatching { MoneyParser.parseToCents(yuanText) }.getOrNull()
        val cents = (result as? MoneyParseResult.Ok)?.cents
        val precisionOk = result is MoneyParseResult.Ok
        val rawText = text.substring(start, spanEnd)
        val afterSpan = text.substring(spanEnd)
        val suffixRefund = startsWithAny(afterSpan.trimStart(), refundSuffixWords)
        val suffixDiscount = startsWithAny(afterSpan.trimStart(), discountSuffixWords)

        return Token(
            start = start,
            endExclusive = spanEnd,
            rawText = rawText,
            cents = cents,
            precisionOk = precisionOk,
            quantityBySuffix = quantity,
            suffixRefund = suffixRefund,
            suffixDiscount = suffixDiscount,
            role = null
        )
    }

    private fun combineYuan(base: BigDecimal, jiao: Int?, fen: Int?): BigDecimal {
        if (jiao == null) return base
        var result = base.add(BigDecimal(jiao).movePointLeft(1))
        if (fen != null) result = result.add(BigDecimal(fen).movePointLeft(2))
        return result
    }

    private fun chineseDigitValue(ch: Char?): Int? = when (ch) {
        '零', '〇' -> 0
        '一' -> 1
        '二', '两' -> 2
        '三' -> 3
        '四' -> 4
        '五' -> 5
        '六' -> 6
        '七' -> 7
        '八' -> 8
        '九' -> 9
        else -> null
    }

    private fun collectProtected(text: String): List<ProtectedRange> {
        val result = mutableListOf<ProtectedRange>()
        for (pattern in protectedPatterns) {
            for (m in pattern.findAll(text)) {
                result.add(ProtectedRange(m.range.first, m.range.last + 1))
            }
        }
        for (m in longDigitsRegex.findAll(text)) {
            val start = m.range.first
            val end = m.range.last + 1
            val before = text.getOrNull(start - 1)
            val afterIdx = skipSpaces(text, end)
            val after = text.getOrNull(afterIdx)
            val currencyAdjacent = before == '¥' || before == '￥' ||
                after == '元' || after == '块' || after == '圆' ||
                text.regionMatches(afterIdx, "RMB", 0, 3, ignoreCase = true) ||
                text.regionMatches(afterIdx, "CNY", 0, 3, ignoreCase = true)
            if (!currencyAdjacent) {
                result.add(ProtectedRange(start, end))
            }
        }
        return result
    }

    private fun overlapsProtected(ranges: List<ProtectedRange>, start: Int, endExclusive: Int): Boolean =
        ranges.any { start < it.endExclusive && endExclusive > it.start }

    private fun protectedEndBefore(ranges: List<ProtectedRange>, position: Int): Int =
        ranges.filter { it.endExclusive <= position }.maxOfOrNull { it.endExclusive } ?: 0

    private fun hasCurrencyPrefix(text: String, start: Int): Boolean {
        var i = start - 1
        while (i >= 0 && text[i] == ' ') i--
        if (i < 0) return false
        if (text[i] == '¥' || text[i] == '￥') return true
        val endExclusive = i + 1
        return text.regionMatches(endExclusive - 3, "RMB", 0, 3, ignoreCase = true) && endExclusive >= 3 ||
            text.regionMatches(endExclusive - 3, "CNY", 0, 3, ignoreCase = true) && endExclusive >= 3
    }

    private fun matchCurrencySuffix(text: String, from: Int): Triple<String, Int, CurrencyUnit>? {
        var i = from
        while (i < text.length && text[i] == ' ') i++
        if (text.startsWith("分钟", i)) return null
        if (text.startsWith("块钱", i)) return Triple("块钱", i + 2, CurrencyUnit.YUAN)
        if (text.startsWith("块", i)) return Triple("块", i + 1, CurrencyUnit.YUAN)
        if (text.startsWith("元", i)) return Triple("元", i + 1, CurrencyUnit.YUAN)
        if (text.startsWith("圆", i)) return Triple("圆", i + 1, CurrencyUnit.YUAN)
        if (text.regionMatches(i, "RMB", 0, 3, ignoreCase = true)) return Triple("RMB", i + 3, CurrencyUnit.YUAN)
        if (text.regionMatches(i, "CNY", 0, 3, ignoreCase = true)) return Triple("CNY", i + 3, CurrencyUnit.YUAN)
        if (text.startsWith("毛", i)) return Triple("毛", i + 1, CurrencyUnit.JIAO)
        if (text.startsWith("角", i)) return Triple("角", i + 1, CurrencyUnit.JIAO)
        if (text.startsWith("分", i)) return Triple("分", i + 1, CurrencyUnit.FEN)
        return null
    }

    private fun matchMeasure(text: String, from: Int): Pair<String, Int>? {
        val i = skipSpaces(text, from)
        for (word in measureWords) {
            if (text.startsWith(word, i)) return word to i + word.length
        }
        return null
    }

    private fun startsWithAny(text: String, words: List<String>): Boolean = words.any { text.startsWith(it) }

    private fun skipSpaces(text: String, from: Int): Int {
        var i = from
        while (i < text.length && text[i] == ' ') i++
        return i
    }

    private fun previousNonSpaceChar(text: String, start: Int): Char? {
        var i = start - 1
        while (i >= 0 && text[i] == ' ') i--
        return if (i >= 0) text[i] else null
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private fun isHan(ch: Char): Boolean = ch.code in 0x4E00..0x9FFF
}

/** 时间表达解析：相对日、绝对日期、显式时刻与查询时间窗。 */
object TimeExpressionParser {

    data class ParsedDate(
        val date: LocalDate,
        val precision: TimePrecision = TimePrecision.DATE_ONLY,
        val epochMillis: Long? = null,
        val warning: String? = null
    )

    data class TimeWindow(
        val title: String,
        val startMillis: Long,
        val endMillis: Long
    )

    private data class TimeOfDay(val hour: Int, val minute: Int, val second: Int)

    private val fullDashDateRegex = Regex("""(?<!\d)(\d{4})\s*[-/.]\s*(\d{1,2})\s*[-/.]\s*(\d{1,2})(?!\d)""")
    private val fullChineseDateRegex = Regex("""(?<!\d)(\d{4})\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]?""")
    private val monthDayRegex = Regex("""(?<!\d)(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]?""")
    private val chineseMonthDayRegex = Regex(
        """(?<![\d零〇一二两三四五六七八九十百千万亿])([零〇一二两三四五六七八九十]{1,3})\s*月\s*([零〇一二两三四五六七八九十]{1,3})\s*[日号]?"""
    )
    private val slashMonthDayRegex = Regex("""(?<!\d)(\d{1,2})/(\d{1,2})(?!\d)""")
    private val shortDashQueryCue = Regex("""查|找|搜|翻|看看|账单|明细|记录|支出|收入|消费|花了|最近|那天|日期""")
    private val colonTimeRegex = Regex("""(?<!\d)([01]?\d|2[0-3])[:：]([0-5]\d)(?:[:：]([0-5]\d))?(?!\d)""")
    private val chineseTimeRegex = Regex(
        """(?<![\d零〇一二两三四五六七八九十百千万亿])((?:\d{1,2})|[零〇一二两三四五六七八九十]{1,3})\s*点(?:\s*((?:\d{1,2})|[零〇一二两三四五六七八九十]{1,3})\s*分?|\s*(半))?"""
    )
    private val periodWords = listOf("凌晨", "早上", "上午", "中午", "下午", "傍晚", "晚上", "夜里", "晚间")

    private val slashDateCues = listOf(
        "日期", "那天", "当天", "时候", "早上", "上午", "中午", "下午", "晚上", "凌晨",
        "打车", "买", "吃", "饭", "消费", "花", "付", "记账", "收入", "工资", "地铁", "房租", "超市", "咖啡"
    )

    internal fun hasDateExpression(text: String): Boolean {
        if (shortDashDate.containsMatchIn(text) || fullDashDateRegex.containsMatchIn(text) ||
            fullChineseDateRegex.containsMatchIn(text) ||
            monthDayRegex.containsMatchIn(text) ||
            chineseMonthDayRegex.containsMatchIn(text)
        ) return true
        val slash = slashMonthDayRegex.find(text) ?: return false
        return isSlashDateContext(text, slash)
    }

    fun parseDate(text: String, input: ParseInput): ParsedDate? {
        if (text.isBlank()) return null
        var date: LocalDate? = null
        var invalidExplicitDate = false

        val dash = fullDashDateRegex.find(text)
        val chineseFull = fullChineseDateRegex.find(text)
        val fullMatch = dash ?: chineseFull
        if (fullMatch != null) {
            val y = fullMatch.groupValues[1].toIntOrNull()
            val m = fullMatch.groupValues[2].toIntOrNull()
            val d = fullMatch.groupValues[3].toIntOrNull()
            val parsed = if (y != null && m != null && d != null) {
                runCatching { LocalDate.of(y, m, d) }.getOrNull()
            } else null
            if (parsed != null) {
                date = parsed
            } else {
                invalidExplicitDate = true
            }
        }

        if (date == null && !invalidExplicitDate) {
            val md = monthDayRegex.find(text) ?: shortDashDate.find(text)
            if (md != null) {
                val m = md.groupValues[1].toIntOrNull()
                val d = md.groupValues[2].toIntOrNull()
                if (m != null && d != null) {
                    val resolved = resolveMonthDay(m, d, input.referenceDate)
                    if (resolved != null) date = resolved else invalidExplicitDate = true
                }
            }
        }

        if (date == null && !invalidExplicitDate) {
            val cmd = chineseMonthDayRegex.find(text)
            if (cmd != null) {
                val m = parseChineseSmallInt(cmd.groupValues[1])
                val d = parseChineseSmallInt(cmd.groupValues[2])
                if (m != null && d != null) {
                    val resolved = resolveMonthDay(m, d, input.referenceDate)
                    if (resolved != null) date = resolved else invalidExplicitDate = true
                } else {
                    invalidExplicitDate = true
                }
            }
        }

        if (date == null && !invalidExplicitDate) {
            val slash = slashMonthDayRegex.find(text)
            if (slash != null && isSlashDateContext(text, slash)) {
                val m = slash.groupValues[1].toIntOrNull()
                val d = slash.groupValues[2].toIntOrNull()
                if (m != null && d != null) {
                    val resolved = resolveMonthDay(m, d, input.referenceDate)
                    if (resolved != null) date = resolved else invalidExplicitDate = true
                }
            }
        }

        if (invalidExplicitDate) return null

        if (date == null) {
            date = when {
                text.contains("大前天") -> input.referenceDate.minusDays(3)
                text.contains("前天") -> input.referenceDate.minusDays(2)
                text.contains("昨天") || text.contains("昨日") || text.contains("昨晚") ->
                    input.referenceDate.minusDays(1)
                text.contains("今天") || text.contains("今日") || text.contains("今晚") -> input.referenceDate
                else -> null
            }
        }

        val zoneLookup = runCatching { ZoneId.of(input.zoneId) }
        val zone = zoneLookup.getOrElse { ZoneId.of("Asia/Shanghai") }
        val zoneWarning = if (zoneLookup.isFailure) "时区无效，已按 Asia/Shanghai 计算" else null

        val timeText = extractTime(hourSpan.replace(text, " "))
        if (timeText != null) {
            val (time, timeWarning) = timeText
            if (time != null) {
                val baseDate = date ?: input.referenceDate
                val epoch = LocalDateTime.of(baseDate, LocalTime.of(time.hour, time.minute, time.second))
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
                val precision = if (time.second != 0 || hasExplicitSecond(text)) {
                    TimePrecision.SECOND
                } else {
                    TimePrecision.MINUTE
                }
                return ParsedDate(baseDate, precision, epoch, zoneWarning)
            } else if (timeWarning != null && date != null) {
                return ParsedDate(date, TimePrecision.DATE_ONLY, null, listOfNotNull(timeWarning, zoneWarning).joinToString("；"))
            } else if (timeWarning != null && date == null) {
                return null
            }
        }

        if (date != null) {
            return ParsedDate(date, TimePrecision.DATE_ONLY, null, zoneWarning)
        }
        return null
    }

    private fun hasExplicitSecond(text: String): Boolean =
        Regex("""\d{1,2}[:：]\d{2}[:：]\d{2}""").containsMatchIn(text)

    private fun resolveMonthDay(month: Int, day: Int, referenceDate: LocalDate): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        val sameYear = runCatching { LocalDate.of(referenceDate.year, month, day) }.getOrNull()
        if (sameYear != null) {
            if (!sameYear.isAfter(referenceDate)) return sameYear
            return runCatching { LocalDate.of(referenceDate.year - 1, month, day) }.getOrNull()
        }
        return runCatching { LocalDate.of(referenceDate.year - 1, month, day) }.getOrNull()
    }

    private fun isSlashDateContext(text: String, match: MatchResult): Boolean {
        if (text.contains("分之")) return false
        val start = match.range.first
        val end = match.range.last + 1
        val trimmed = text.trim()
        if (trimmed == match.value) return true
        val context = slashDateCues.any { text.contains(it) }
        if (!context) return false
        val next = text.getOrNull(end)
        if (next == '杯' || next == '个' || next == '份' || next == '元' || next == '块') return false
        return true
    }

    private fun parseChineseSmallInt(token: String): Int? =
        token.toIntOrNull() ?: runCatching { parseChineseNumber(token)?.intValueExact() }.getOrNull()

    private fun parseTimeNumber(token: String): Int? = parseChineseSmallInt(token)

    private fun applyPeriodWord(hour: Int, text: String, matchStart: Int): Int {
        val prefix = text.substring(0, matchStart)
        var period: String? = null
        var latestEnd = -1
        for (word in periodWords) {
            val idx = prefix.lastIndexOf(word)
            if (idx >= 0) {
                val end = idx + word.length
                if (end > latestEnd) {
                    latestEnd = end
                    period = word
                }
            }
        }
        return when (period) {
            "凌晨", "早上", "上午" -> if (hour == 12) 0 else hour
            "中午" -> if (hour in 1..2) hour + 12 else hour
            "下午" -> if (hour in 1..11) hour + 12 else hour
            "傍晚", "晚上", "夜里", "晚间" -> when {
                hour in 1..11 -> hour + 12
                hour == 12 -> 0
                else -> hour
            }
            else -> hour
        }
    }

    private fun extractTime(text: String): Pair<TimeOfDay?, String?>? {
        val colon = colonTimeRegex.find(text)
        if (colon != null) {
            val h = colon.groupValues[1].toIntOrNull()
            val m = colon.groupValues[2].toIntOrNull()
            val s = colon.groupValues[3].toIntOrNull() ?: 0
            if (h != null && m != null && h in 0..23 && m in 0..59 && s in 0..59) {
                val adjusted = applyPeriodWord(h, text, colon.range.first)
                if (adjusted in 0..23) return TimeOfDay(adjusted, m, s) to null
            }
            return null to "时间格式无效：${colon.value}"
        }
        val chinese = chineseTimeRegex.find(text)
        if (chinese != null) {
            val hourToken = chinese.groupValues[1]
            val minuteToken = chinese.groupValues[2]
            val half = chinese.groupValues[3].isNotEmpty()
            val rawHour = parseTimeNumber(hourToken)
            val rawMinute = when {
                half -> 30
                minuteToken.isEmpty() -> 0
                else -> parseTimeNumber(minuteToken)
            }
            if (rawHour != null && rawMinute != null && rawHour in 0..23 && rawMinute in 0..59) {
                val adjusted = applyPeriodWord(rawHour, text, chinese.range.first)
                if (adjusted in 0..23) return TimeOfDay(adjusted, rawMinute, 0) to null
            }
            return null to "时间格式无效：${chinese.value}"
        }
        return null
    }

    fun queryWindow(text: String, referenceTimeMillis: Long, zoneId: String): TimeWindow? {
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.of("Asia/Shanghai") }
        val today = Instant.ofEpochMilli(referenceTimeMillis).atZone(zone).toLocalDate()

        fun startOfDay(date: LocalDate): Long =
            date.atStartOfDay(zone).toInstant().toEpochMilli()

        fun endOfDay(date: LocalDate): Long =
            date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L

        fun monthWindow(ym: YearMonth, suffix: String): TimeWindow {
            val start = startOfDay(ym.atDay(1))
            val end = endOfDay(ym.atEndOfMonth())
            return TimeWindow("${ym.year}年${ym.monthValue}月（$suffix）", start, end)
        }

        fun dayWindow(date: LocalDate): TimeWindow =
            TimeWindow(date.toString(), startOfDay(date), endOfDay(date))

        // 完整年月日优先于年月/月日，避免“2025年12月1日”被扩成整月；不存在的日期必须澄清而不是降级。
        fullChineseDateRegex.find(text)?.let {
            val (year, month, day) = it.destructured
            val date = runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
            return date?.let(::dayWindow) ?: return null
        }
        fullDashDateRegex.find(text)?.let {
            val (year, month, day) = it.destructured
            val date = runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
            return date?.let(::dayWindow) ?: return null
        }
        Regex("""(去年|前年|今年)\s*(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]?""").find(text)?.let {
            val year = when (it.groupValues[1]) {
                "去年" -> today.year - 1
                "前年" -> today.year - 2
                else -> today.year
            }
            val date = runCatching {
                LocalDate.of(year, it.groupValues[2].toInt(), it.groupValues[3].toInt())
            }.getOrNull()
            return date?.let(::dayWindow) ?: return null
        }
        shortDashDate.find(text)?.let {
            val (month, day) = it.destructured
            val date = resolveMonthDay(month.toInt(), day.toInt(), today) ?: return null
            return dayWindow(date)
        }
        // 查询句中的“查12-01账单”：只带明确语境且排除价格区间、数量区间时按日期解析。
        val queryShortDash = Regex(
            """(?<![\d.\-])(?!(?:0?7)-11(?!\d))(0?[1-9]|1[0-2])-(0?[1-9]|[12]\d|3[01])(?![\d.\-]|\s*(?:元|块|块钱|个|杯|份|天|小时|折|万|千|笔|次|条|件|张|岁|人))"""
        ).find(text)
        if (queryShortDash != null && shortDashQueryCue.containsMatchIn(text)) {
            val date = resolveMonthDay(
                queryShortDash.groupValues[1].toInt(),
                queryShortDash.groupValues[2].toInt(),
                today
            ) ?: return null
            return dayWindow(date)
        }
        // 显式年月/年份优先于“去年/今年”粗粒度年度，避免“去年12月”被扩成整年。
        val explicitYearMonth = Regex("""(去年|前年|今年|(\d{4})\s*年)\s*(\d{1,2})\s*月""").find(text)
        if (explicitYearMonth != null) {
            val token = explicitYearMonth.groupValues[1]
            val year = when {
                explicitYearMonth.groupValues[2].isNotEmpty() -> explicitYearMonth.groupValues[2].toIntOrNull()
                token.startsWith("去年") -> today.year - 1
                token.startsWith("前年") -> today.year - 2
                token.startsWith("今年") -> today.year
                else -> null
            }
            val month = explicitYearMonth.groupValues[3].toIntOrNull()
            if (year != null && month != null && month in 1..12) {
                val ym = YearMonth.of(year, month)
                return monthWindow(ym, "指定月份")
            }
        }
        val explicitYear = Regex("""(?<!\d)(20\d{2})\s*年(?!\s*\d{1,2}\s*月)""").find(text)
        if (explicitYear != null) {
            val year = explicitYear.groupValues[1].toIntOrNull()
            if (year != null) {
                return TimeWindow(
                    "${year}年",
                    startOfDay(LocalDate.of(year, 1, 1)),
                    endOfDay(LocalDate.of(year, 12, 31))
                )
            }
        }
        monthDayRegex.find(text)?.let { match ->
            val month = match.groupValues[1].toIntOrNull()
            val day = match.groupValues[2].toIntOrNull()
            if (month != null && day != null) {
                val date = resolveMonthDay(month, day, today) ?: return null
                return dayWindow(date)
            }
        }
        chineseMonthDayRegex.find(text)?.let { match ->
            val month = parseChineseSmallInt(match.groupValues[1])
            val day = parseChineseSmallInt(match.groupValues[2])
            if (month != null && day != null) {
                val date = resolveMonthDay(month, day, today) ?: return null
                return dayWindow(date)
            }
        }
        slashMonthDayRegex.find(text)?.let { match ->
            if (isSlashDateContext(text, match)) {
                val month = match.groupValues[1].toIntOrNull()
                val day = match.groupValues[2].toIntOrNull()
                if (month != null && day != null) {
                    val date = resolveMonthDay(month, day, today) ?: return null
                    return dayWindow(date)
                }
            }
        }
        // 长词/明确范围优先，避免被“本月/今年”等吞掉。
        if (text.contains("上上月") || text.contains("上上个月")) {
            return monthWindow(YearMonth.from(today).minusMonths(2), "上上月")
        }
        if (text.contains("上月") || text.contains("上个月")) {
            return monthWindow(YearMonth.from(today).minusMonths(1), "上月")
        }
        if (text.contains("上周") || text.contains("上个星期") || text.contains("上个礼拜") ||
            text.contains("上星期") || text.contains("上礼拜")
        ) {
            val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val lastMonday = thisMonday.minusWeeks(1)
            val lastSunday = thisMonday.minusDays(1)
            return TimeWindow("上周", startOfDay(lastMonday), endOfDay(lastSunday))
        }
        // “前年12月”由显式年月分支处理；“前年”整体由年度分支处理。
        if (text.contains("前年")) {
            val year = today.year - 2
            return TimeWindow(
                "${year}年（前年）",
                startOfDay(LocalDate.of(year, 1, 1)),
                endOfDay(LocalDate.of(year, 12, 31))
            )
        }
        if (text.contains("去年")) {
            val year = today.year - 1
            return TimeWindow(
                "去年",
                startOfDay(LocalDate.of(year, 1, 1)),
                endOfDay(LocalDate.of(year, 12, 31))
            )
        }
        if (text.contains("本月") || text.contains("这个月")) {
            return monthWindow(YearMonth.from(today), "本月")
        }
        if (text.contains("本周") || text.contains("这周")) {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return TimeWindow("本周", startOfDay(monday), referenceTimeMillis)
        }
        if (text.contains("大前天")) {
            val day = today.minusDays(3)
            return TimeWindow("大前天", startOfDay(day), endOfDay(day))
        }
        if (text.contains("前天")) {
            val day = today.minusDays(2)
            return TimeWindow("前天", startOfDay(day), endOfDay(day))
        }
        if (text.contains("昨天") || text.contains("昨日") || text.contains("昨晚")) {
            val day = today.minusDays(1)
            return TimeWindow("昨天", startOfDay(day), endOfDay(day))
        }
        if (text.contains("今天") || text.contains("今日") || text.contains("今晚")) {
            return TimeWindow("今日", startOfDay(today), referenceTimeMillis)
        }
        val recentMatch = Regex(
            """(?:最近|近)\s*([0-9]+|[零〇一二两三四五六七八九十百千万亿两]+)\s*(个月|个星期|周|星期|天|月|年)"""
        ).find(text)
        if (recentMatch != null) {
            val numberText = recentMatch.groupValues[1]
            val amount = numberText.toIntOrNull()
                ?: runCatching { parseChineseNumber(numberText)?.intValueExact() }.getOrNull()
            val unit = recentMatch.groupValues[2]
            if (amount != null && amount > 0) {
                val days = when (unit) {
                    "天" -> amount.toLong()
                    "周", "星期", "个星期" -> amount.toLong() * 7L
                    "月", "个月" -> amount.toLong() * 30L
                    "年" -> amount.toLong() * 365L
                    else -> 0L
                }
                val span = days * 86_400_000L
                if (days > 0L && span > 0L) {
                    return TimeWindow("近 $days 天", referenceTimeMillis - span, referenceTimeMillis)
                }
            }
        }
        val recentCue = Regex("""最近|(?<!附)近""")
        if (recentCue.containsMatchIn(text)) {
            val days = 7L
            return TimeWindow(
                "近 $days 天（范围未识别）",
                referenceTimeMillis - days * 86_400_000L,
                referenceTimeMillis
            )
        }
        if (text.contains("今年") || text.contains("年度") || text.contains("全年")) {
            return TimeWindow("${today.year}年至今", startOfDay(LocalDate.of(today.year, 1, 1)), referenceTimeMillis)
        }
        if (text.contains("历史") || text.contains("全部") || text.contains("所有")) {
            return TimeWindow("全部历史记录", 0L, referenceTimeMillis)
        }
        return null
    }
}

/** 意图分类：不把查询/修正/退款当成新增记账。 */
object IntentClassifier {

    private val updateRegex = Regex("""改成|改为|更正|修正|应该是|不对\s*[，,、]?\s*是""")
    private val refundWords = listOf("退款", "退钱", "退费", "报销到账", "收到退款", "已退")
    private val refundGuardWords = listOf(
        "买了", "买", "花了", "垫付", "消费", "支付", "付款",
        "午饭", "晚饭", "早饭", "早餐", "午餐", "晚餐", "吃", "外卖", "打车", "地铁", "房租",
        "奶茶", "咖啡", "超市", "购物", "水果", "药", "书", "票", "加油"
    )
    private val queryNouns = listOf(
        "复盘", "分析", "统计", "总结", "收支", "对比", "排行", "报告", "明细", "查询", "清除筛选", "取消筛选", "全部分类"
    )
    private val explicitQueryWords = listOf(
        "多少", "几笔", "几次", "几号", "吗", "？", "?",
        "帮我分析", "分析一下", "统计一下", "复盘一下", "查一下", "查下", "查询",
        "花了多少", "花了啥", "花哪", "为什么多花", "为什么少花", "为什么这个月", "为什么本月", "上月同期", "上个月同期"
    )

    fun classify(text: String): ParseIntent {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ParseIntent.UNKNOWN

        // 口述的时间改口仍是查账，不能把“应该是上上个月”当成修改金额。
        if (Regex("收入|支出|花费|收支").containsMatchIn(trimmed) &&
            Regex("只说总数|只看总数|光汇总|只汇总|汇总(?:收入|支出|收支)|(?:查|看|问).{0,20}(?:总收入|总支出|总额)").containsMatchIn(trimmed) &&
            !Regex("改成|改为|删掉|删除|记一笔|帮我记").containsMatchIn(trimmed)
        ) return ParseIntent.QUERY

        if (updateRegex.containsMatchIn(trimmed)) return ParseIntent.UPDATE

        val hasRefundWord = refundWords.any { trimmed.contains(it) }
        val hasRefundGuard = refundGuardWords.any { trimmed.contains(it) }
        if (hasRefundWord && !hasRefundGuard) return ParseIntent.REFUND

        val amounts = AmountExtractor.extract(trimmed)
        val hasAmount = amounts.any { it.role != AmountRole.QUANTITY && (it.cents != null || !it.precisionOk) }
        val endsWithQuestionParticle = Regex("""呢\s*[。.!！?？]*$""").containsMatchIn(trimmed)
        val hasExplicitQuery = explicitQueryWords.any { trimmed.contains(it) } || endsWithQuestionParticle
        if (hasExplicitQuery || Regex("什么时候|哪天").containsMatchIn(trimmed)) return ParseIntent.QUERY
        if (hasRefundWord && QueryTerms.latest.containsMatchIn(trimmed)) return ParseIntent.REFUND
        // “昨天买的那笔今天到账退款”中的购买词描述原单。
        if (Regex("""(?:到账|收到)(?:了)?(?:一笔)?(?:退款|退费|报销)|(?:退款|退费|报销)(?:款)?(?:已|已经)?到账""").containsMatchIn(trimmed)) {
            return ParseIntent.REFUND
        }

        if (QueryTerms.isQuery(trimmed)) return ParseIntent.QUERY
        val hasQueryNoun = queryNouns.any { trimmed.contains(it) }
        if (!hasAmount && (hasQueryNoun || Regex("""用.+付的[。]?$""").containsMatchIn(trimmed))) return ParseIntent.QUERY
        if (hasAmount) return ParseIntent.CREATE
        return ParseIntent.UNKNOWN
    }
}

/** 收支方向提示：供解析器与多轮对话引擎共用，不在两处维护关键词。 */
data class DirectionHint(
    val direction: Direction?,
    val rootTypeKey: String,
    val excludedKeyword: String? = null,
    val keyword: String? = null,
    val reason: String = ""
)

object DirectionClassifier {
    private val excludedKeywords = listOf(
        "还信用卡", "还花呗", "还白条", "还款", "转入余额宝", "转入理财通", "互转", "提现", "垫付", "借出"
    )
    private val incomeKeywords = listOf("助学金", "工资", "发薪", "奖金", "收到", "进账", "收益", "分红", "卖出")
    // 限定为直接修饰金额的收款动作，避免把「收款方」「收款码」等商户描述当作收入。
    private val incomeAmount = Regex(
        """(?<!未)(?<!没)(?<!对方)(?<!对方已)(?<!商家已)(收入|到账|收款|赚了)(?:了|共计|合计|共)?[\s：:，,¥￥]*[0-9零一二两三四五六七八九十百千万]"""
    )

    fun infer(text: String, defaultDirection: Direction? = null): DirectionHint {
        val excluded = excludedKeywords.firstOrNull { text.contains(it) }
        if (excluded != null) {
            return DirectionHint(
                direction = null,
                rootTypeKey = "EXCLUDED",
                excludedKeyword = excluded,
                reason = "不计收支：命中「$excluded」"
            )
        }
        val income = incomeKeywords.firstOrNull { text.contains(it) }
            ?: incomeAmount.find(text)?.groupValues?.get(1)
        if (income != null) {
            return DirectionHint(
                direction = Direction.INCOME,
                rootTypeKey = "INCOME",
                keyword = income,
                reason = "收入关键词：命中「$income」"
            )
        }
        val direction = defaultDirection ?: Direction.EXPENSE
        val reason = if (defaultDirection != null) "采用输入默认方向" else "未命中收支关键词，默认支出"
        return DirectionHint(direction = direction, rootTypeKey = direction.name, reason = reason)
    }
}

/** A06 统一文本解析器：分句、金额角色、时间、方向与草稿证据。 */
object BookkeepingTextParser : BookkeepingParserContract {

    private data class DirectionInfo(
        val direction: Direction?,
        val excludedKeyword: String?,
        val reason: String,
        val rootTypeKey: String
    )

    override fun parse(input: ParseInput): ParseOutput {
        val intent = IntentClassifier.classify(input.text)
        if (intent != ParseIntent.CREATE) {
            val warning = when (intent) {
                ParseIntent.QUERY -> "查询请求：不新增账本草稿"
                ParseIntent.UPDATE -> "修正请求：需承接原草稿，不新建交易"
                ParseIntent.REFUND -> "退款请求：不按新增支出处理"
                else -> "未识别到明确金额或记账意图"
            }
            return ParseOutput(
                input = input,
                intent = intent,
                segments = emptyList(),
                amounts = emptyList(),
                direction = FieldEvidence(),
                occurredAt = input.referenceDate,
                precision = TimePrecision.DATE_ONLY,
                warnings = listOf(warning)
            )
        }

        val rawSegments = TextSegmenter.split(input.text)
        if (rawSegments.isEmpty()) {
            return ParseOutput(
                input = input,
                intent = ParseIntent.UNKNOWN,
                warnings = listOf("输入为空或无法分句")
            )
        }
        val workingSegments = mergeClauses(rawSegments, input)

        val warnings = mutableListOf<String>()
        val segments = mutableListOf<ParsedSegment>()
        val allAmounts = mutableListOf<ParsedAmount>()
        var outputDirection: FieldEvidence<Direction> = FieldEvidence()
        var accumulatedAmountCents = 0L
        var previousHasValidActualPaid = true

        for (segmentText in workingSegments) {
            if (segments.isNotEmpty() && previousHasValidActualPaid && isPureTotalClause(segmentText)) {
                val summaryValues = AmountExtractor.extract(segmentText)
                    .filter { it.role == AmountRole.ACTUAL_PAID && it.precisionOk && it.cents != null }
                    .mapNotNull { it.cents }
                    .distinct()
                if (summaryValues.size == 1) {
                    val summaryValue = summaryValues.first()
                    if (summaryValue == accumulatedAmountCents) {
                        warnings.add("「$segmentText」合计校验一致（${summaryValue}分）")
                    } else {
                        warnings.add(
                            "「$segmentText」合计不一致（合计${summaryValue}分，前面交易合计${accumulatedAmountCents}分），已跳过总结段"
                        )
                    }
                } else {
                    warnings.add("「$segmentText」合计段金额无效或存在歧义，已跳过总结段")
                }
                continue
            }

            val parsedDate = TimeExpressionParser.parseDate(segmentText, input)
            if (parsedDate?.warning != null) {
                warnings.add("「$segmentText」${parsedDate.warning}")
            }
            val occurredAt: LocalDate?
            val occurredAtMillis: Long?
            val precision: TimePrecision
            if (parsedDate != null) {
                occurredAt = parsedDate.date
                occurredAtMillis = parsedDate.epochMillis
                precision = parsedDate.precision
            } else if (TimeExpressionParser.hasDateExpression(segmentText)) {
                occurredAt = null
                occurredAtMillis = null
                precision = TimePrecision.DATE_ONLY
                warnings.add("「$segmentText」日期无效，未按今天处理")
            } else {
                occurredAt = input.referenceDate
                occurredAtMillis = null
                precision = TimePrecision.DATE_ONLY
                warnings.add("「$segmentText」未提及日期，按今天（${input.referenceDate}）处理")
            }

            val amounts = AmountExtractor.extract(segmentText)
            allAmounts.addAll(amounts)
            amounts.filter { !it.precisionOk }.forEach { amount ->
                warnings.add("「$segmentText」金额「${amount.rawText}」格式无效、精度超过 2 位或超出范围")
            }

            val actuals = amounts.filter {
                it.role == AmountRole.ACTUAL_PAID && it.precisionOk && it.cents != null
            }
            val distinctActual = actuals.mapNotNull { it.cents }.distinct()
            val hasConflict = amounts.any { it.role == AmountRole.ACTUAL_PAID && it.conflict } ||
                distinctActual.size > 1

            var segmentAmount: Long? = null
            var computedByUnitPrice = false
            if (hasConflict) {
                warnings.add("「$segmentText」存在多个不同的实付金额候选，需核对后再入账")
            } else if (distinctActual.size == 1) {
                segmentAmount = distinctActual.first()
            } else {
                val calculated = tryComputeUnitPriceTimesQuantity(segmentText, amounts, allAmounts, warnings)
                if (calculated != null) {
                    segmentAmount = calculated
                    computedByUnitPrice = true
                } else {
                    val unknownValues = amounts.filter {
                        it.role == AmountRole.UNKNOWN && it.precisionOk && it.cents != null
                    }.mapNotNull { it.cents }.distinct()
                    if (unknownValues.size == 1) {
                        segmentAmount = unknownValues.first()
                        warnings.add("「$segmentText」无明确实付词，按唯一候选金额处理，请核对")
                    } else if (amounts.none { it.role == AmountRole.ACTUAL_PAID && it.precisionOk && it.cents != null }) {
                        val priceOnly = amounts.any {
                            it.role == AmountRole.ORIGINAL_PRICE || it.role == AmountRole.DISCOUNT
                        }
                        if (priceOnly) {
                            warnings.add("「$segmentText」仅有原价/优惠候选，缺少实付金额，未自动选取最大值")
                        } else {
                            warnings.add("「$segmentText」缺少实付金额")
                        }
                    }
                }
            }

            val dirInfo = inferDirection(segmentText, input.defaultDirection)
            if (dirInfo.excludedKeyword != null) {
                warnings.add("「$segmentText」命中不计收支词「${dirInfo.excludedKeyword}」，方向留空待核对")
            }
            val segment = ParsedSegment(
                text = segmentText,
                amountCents = segmentAmount,
                direction = dirInfo.direction,
                occurredAt = occurredAt,
                occurredAtMillis = occurredAtMillis,
                precision = precision,
                rootType = dirInfo.rootTypeKey
            )
            segments.add(segment)
            val segmentHasValidActual = computedByUnitPrice || amounts.any {
                it.role == AmountRole.ACTUAL_PAID && it.precisionOk && it.cents != null && !it.conflict
            }
            previousHasValidActualPaid = previousHasValidActualPaid && segmentHasValidActual
            if (segmentAmount != null) {
                accumulatedAmountCents = if (Long.MAX_VALUE - accumulatedAmountCents >= segmentAmount) {
                    accumulatedAmountCents + segmentAmount
                } else {
                    Long.MAX_VALUE
                }
            }
            if (segments.size == 1) {
                outputDirection = FieldEvidence(
                    value = dirInfo.direction,
                    source = EvidenceSource.GENERIC_RULE,
                    reason = dirInfo.reason
                )
            }
        }

        val firstSegment = segments.first()
        val outputRootType = firstSegment.rootType
        val rootTypes = segments.mapNotNull { it.rootType }.distinct()
        if (rootTypes.size > 1) {
            warnings.add("各段收支类型不一致（${rootTypes.joinToString("/")}），输出取首段「$outputRootType」，请逐段核对")
        }
        return ParseOutput(
            input = input,
            intent = ParseIntent.CREATE,
            segments = segments,
            amounts = allAmounts,
            direction = outputDirection,
            occurredAt = firstSegment.occurredAt,
            occurredAtMillis = firstSegment.occurredAtMillis,
            precision = firstSegment.precision,
            warnings = warnings,
            rootType = outputRootType
        )
    }

    private fun hasAmountCandidate(text: String): Boolean =
        AmountExtractor.extract(text).any {
            it.role != AmountRole.QUANTITY && (it.cents != null || !it.precisionOk)
        }

    private fun hasDateTime(text: String, input: ParseInput): Boolean =
        TimeExpressionParser.parseDate(text, input) != null

    private val consumptionCueWords = listOf(
        "买", "吃", "喝", "点", "外卖", "咖啡", "奶茶", "饭", "餐", "水果", "超市",
        "打车", "地铁", "房租", "消费", "花", "充", "药", "书", "票", "酒店", "加油", "购物"
    )

    private fun hasConsumptionCue(text: String): Boolean = consumptionCueWords.any { text.contains(it) }

    private fun hasOnlyQuantityOrUnitPrice(text: String): Boolean {
        val amounts = AmountExtractor.extract(text)
        if (amounts.isEmpty()) return false
        if (amounts.any {
                it.role != AmountRole.QUANTITY && it.role != AmountRole.UNIT_PRICE &&
                    (it.cents != null || !it.precisionOk)
            }
        ) return false
        return amounts.any { it.role == AmountRole.QUANTITY || it.role == AmountRole.UNIT_PRICE }
    }

    private fun hasActualPaid(text: String): Boolean =
        AmountExtractor.extract(text).any { it.role == AmountRole.ACTUAL_PAID && it.precisionOk && it.cents != null }

    private fun isPriceCompositionWithoutActual(text: String): Boolean {
        val amounts = AmountExtractor.extract(text)
        if (amounts.isEmpty()) return false
        if (amounts.any {
                it.role == AmountRole.ACTUAL_PAID || it.role == AmountRole.UNKNOWN ||
                    it.role == AmountRole.BALANCE || it.role == AmountRole.REFUND
            }
        ) return false
        return amounts.any {
            it.role == AmountRole.ORIGINAL_PRICE || it.role == AmountRole.DISCOUNT ||
                it.role == AmountRole.UNIT_PRICE || it.role == AmountRole.QUANTITY
        }
    }

    private fun mergeClauses(clauses: List<String>, input: ParseInput): List<String> {
        val result = clauses.toMutableList()
        var changed = true
        while (changed) {
            changed = false

            // 规则T：纯合计段紧跟在仅有原价/优惠/单价/数量的构成组且无实付时，并回该组作为实付。
            var i = 1
            while (i < result.size) {
                val current = result[i]
                val prev = result[i - 1]
                if (isPureTotalClause(current) && isPriceCompositionWithoutActual(prev)) {
                    result[i - 1] = prev + "，" + current
                    result.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }

            // 规则0：只有数量/单价且带消费线索的前段，并入后段有实付的交易（如“买了2杯奶茶，花了36元”）。
            i = 0
            while (i < result.size - 1) {
                val clause = result[i]
                val next = result[i + 1]
                val bothDates = hasDateTime(clause, input) && hasDateTime(next, input)
                if (!bothDates && hasOnlyQuantityOrUnitPrice(clause) && hasConsumptionCue(clause) &&
                    hasActualPaid(next)
                ) {
                    result[i + 1] = clause + "，" + next
                    result.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }

            // 规则1：无金额、无日期时间的补充从句（如付款方式）并回前一笔。
            i = 0
            while (i < result.size) {
                val clause = result[i]
                if (i > 0 && !hasAmountCandidate(clause) && !hasDateTime(clause, input)) {
                    result[i - 1] = result[i - 1] + "，" + clause
                    result.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }

            // 规则2：无金额但有日期时间的从句，若下一段有金额且无日期时间，则并入下一笔。
            i = 0
            while (i < result.size - 1) {
                val clause = result[i]
                val next = result[i + 1]
                if (!hasAmountCandidate(clause) && hasDateTime(clause, input) &&
                    hasAmountCandidate(next) && !hasDateTime(next, input)
                ) {
                    result[i + 1] = clause + "，" + next
                    result.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }
        }
        return result
    }

    private fun tryComputeUnitPriceTimesQuantity(
        segmentText: String,
        amounts: List<ParsedAmount>,
        allAmounts: MutableList<ParsedAmount>,
        warnings: MutableList<String>
    ): Long? {
        if (amounts.any { it.conflict }) return null
        if (amounts.any { it.role == AmountRole.ACTUAL_PAID }) return null
        val quantities = amounts.filter { it.role == AmountRole.QUANTITY }
        val nonQuantities = amounts.filter { it.role != AmountRole.QUANTITY }
        if (quantities.isEmpty() || nonQuantities.isEmpty()) return null
        if (nonQuantities.any { it.role != AmountRole.UNIT_PRICE }) return null
        val unitPrices = nonQuantities
            .filter { it.precisionOk && it.cents != null }
            .mapNotNull { it.cents }
            .distinct()
        val quantityValues = quantities
            .filter { it.precisionOk && it.cents != null }
            .mapNotNull { it.cents }
            .distinct()
        if (unitPrices.size != 1 || quantityValues.size != 1) return null

        val unitPriceCents = unitPrices.first()
        val quantityCount = BigDecimal(quantityValues.first()).movePointLeft(2)
        val product = runCatching {
            BigDecimal(unitPriceCents).multiply(quantityCount).stripTrailingZeros()
        }.getOrNull() ?: return null
        if (product.scale() > 0) return null
        val productCents = runCatching { product.longValueExact() }.getOrNull() ?: return null
        if (productCents <= 0L || productCents > MoneyParser.MAX_CENTS) return null

        val qtyText = quantityCount.stripTrailingZeros().toPlainString()
        val calcRaise = "按单价×数量计算：${unitPriceCents}×${qtyText}=${productCents}分"
        warnings.add("「$segmentText」$calcRaise")
        allAmounts.add(
            ParsedAmount(
                cents = productCents,
                rawText = "单价×数量（${unitPriceCents}×${qtyText}）",
                role = AmountRole.ACTUAL_PAID,
                precisionOk = true,
                conflict = false
            )
        )
        return productCents
    }

    private fun inferDirection(text: String, defaultDirection: Direction?): DirectionInfo {
        val hint = DirectionClassifier.infer(text, defaultDirection)
        return DirectionInfo(hint.direction, hint.excludedKeyword, hint.reason, hint.rootTypeKey)
    }

    override fun toDraft(output: ParseOutput, base: TransactionDraft): TransactionDraft {
        var draft = base

        if (!base.amountCents.isExplicit) {
            val derived = output.toDraftEvidence()
            val candidates = output.amounts
                .filter { it.role == AmountRole.ACTUAL_PAID }
                .mapNotNull { it.cents }
                .distinct()
            if (derived.conflict) {
                draft = draft.copy(
                    amountCents = FieldEvidence(
                        value = null,
                        source = EvidenceSource.GENERIC_RULE,
                        candidates = candidates,
                        conflict = true,
                        reason = "存在多个不同实付金额候选"
                    )
                )
            } else if (derived.value != null) {
                draft = draft.copy(
                    amountCents = FieldEvidence(
                        value = derived.value,
                        source = EvidenceSource.GENERIC_RULE,
                        candidates = candidates,
                        conflict = false,
                        reason = "按实付金额解析"
                    )
                )
            }
        }

        if (!base.direction.isExplicit) {
            val od = output.direction
            if (od.value != null && od.source == EvidenceSource.GENERIC_RULE) {
                draft = draft.copy(
                    direction = FieldEvidence(
                        value = od.value,
                        source = EvidenceSource.GENERIC_RULE,
                        reason = od.reason
                    )
                )
            } else if (od.value == null && od.source == EvidenceSource.GENERIC_RULE) {
                draft = draft.copy(
                    direction = FieldEvidence(
                        value = null,
                        source = EvidenceSource.GENERIC_RULE,
                        reason = od.reason
                    )
                )
            }
        }

        if (!base.rootType.isExplicit) {
            val parsedRoot = when (output.rootType) {
                "EXPENSE" -> DraftRootType.EXPENSE
                "INCOME" -> DraftRootType.INCOME
                "EXCLUDED" -> DraftRootType.EXCLUDED
                else -> null
            }
            if (parsedRoot != null) {
                draft = draft.copy(
                    rootType = FieldEvidence(
                        value = parsedRoot,
                        source = EvidenceSource.GENERIC_RULE,
                        reason = output.direction.reason
                    )
                )
            }
        }

        if (output.intent == ParseIntent.CREATE && output.occurredAt != null) {
            val date = output.occurredAt
            val zone = output.input.zoneId.takeIf { runCatching { ZoneId.of(it) }.isSuccess }
                ?: base.occurredAt.zoneId
            val draftTime = if (output.precision == TimePrecision.DATE_ONLY) {
                DraftTime.dateOnly(date, zone)
            } else {
                val segmentText = output.segments.firstOrNull()?.text ?: output.input.text
                val parsed = TimeExpressionParser.parseDate(segmentText, output.input)
                val epoch = parsed?.epochMillis
                if (epoch != null) {
                    DraftTime.withTime(epoch, date, output.precision, zone)
                } else {
                    DraftTime.dateOnly(date, zone)
                }
            }
            draft = draft.copy(occurredAt = draftTime)
        }

        return draft
    }
}

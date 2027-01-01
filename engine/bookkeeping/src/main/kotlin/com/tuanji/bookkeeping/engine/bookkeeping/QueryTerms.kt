package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import java.math.BigDecimal

enum class QueryMetric { TOTAL, COUNT, AVERAGE, PEAK_DAY, LATEST, FREQUENT_MERCHANT, DETAIL }

/** 闭区间，以分为单位。保留用户的边界说法供卡片核对。 */
data class QueryAmount(val min: Long?, val max: Long?, val label: String)

data class PaymentChoice(val id: Long, val name: String, val platform: Boolean) {
    val label get() = (if (platform) "平台" else "账户") + name
    fun applyTo(focus: QueryFocus) = if (platform) focus.copy(platformId = id, platformName = name)
        else focus.copy(accountId = id, accountName = name)
}

internal object QueryTerms {
    val latest = Regex("最近一[次笔]|上一次|上次|上一笔")
    private val frequent = Regex("(?:最常|常|经常)去(?:的)?哪|最常去|最常(?:消费|光顾)|哪家.*(?:次数最多|最常去)")
    private val peak = Regex("花得?最多的?一天|哪天花得?最多|哪一天花得?最多|单日(?:支出|消费)最高")
    private val mean = Regex("平均每笔|每笔平均|笔均")
    private val count = Regex("几笔|几次|多少笔|多少次|笔数")
    private val detail = Regex("明细|哪些|购买记录|消费记录|账单列表|订单(?!号|编号)|记录[？?。]?$")
    private val purchase = Regex("购?买(?:过|的|了)?")
    private const val prefix = "不超过|不少于|不低于|至多|至少|大于|超过|小于|低于|等于|超(?=\\s*[¥￥0-9])"
    private const val suffix = "以上|以下|以内"
    private const val unit = "(?:块钱|块|元)"
    private const val value = """\d+(?:[.,，]\d+)*(?:\s*[千万])?"""
    private const val money = """(?:[¥￥]\s*)?($value)(?:\s*$unit)?"""
    private val bounds = Regex("""($prefix)\s*$money|(?<![\d.])$money\s*($suffix)""")
    private val amountCue = Regex("""(?:$prefix)\s*(?=[¥￥\d.一二两三四五六七八九十百千])|(?:$unit|[0-9十百千万])\s*(?:$suffix)""")
    private val decimal = Regex("""(?:\d{1,3}(?:[,，]\d{3})+|\d+)(?:\.\d+)?""")
    private val interval = Regex("""(?<![\d.-])$money\s*[至到~～—-]\s*$money(?![\d.-])""")
    private val currency = Regex("""[¥￥千万]|$unit""")
    private val beforeInterval = Regex("""(?:金额|单笔|消费|支出|收入)\s*$""")
    private val afterInterval = Regex("""^\s*(?:的?(?:消费|支出|收入)|有?几笔|花了?多少|$suffix)""")
    private val incompleteNumber = Regex("""\d[\s.,，百千万]+$""")
    private val invalidTail = Regex("""^(?:\s*(?:$suffix|[万千百])|[.,，\s]*\d)""")
    private val calendar = Regex("""\d{4}[-/.]\d{1,2}[-/.]\d{1,2}|(?:\d{4}年|去年|今年|前年)(?:\d{1,2}月(?:\d{1,2}[日号])?)?|(?:最近|近)\s*[\d零〇一二两三四五六七八九十百千万]+\s*个?(?:天|周|星期|月|年)|上个月|这个月|上月|本月|上个?(?:星期|礼拜|周)|这周|本周|大前天|前天|昨[天日晚]|今[天日晚]|全年|年度|(?:全部|所有)(?:历史)?|历史(?:订单|记录|账单|支出|收入|消费)?|以往|过往|(?<![\d.])(?!(?:0?7)-11(?!\d))(?:0?[1-9]|1[0-2])-(?:0?[1-9]|[12]\d|3[01])(?![\d.]|\s*(?:元|块|块钱|个|杯|份|天|小时|折|万|千|笔|次|条|件|张|岁|人))""")
    private val month = Regex("""(?<![\d年近])\d{1,2}月(?!付)""")
    private val correction = Regex("""^(?:不对[，, ]*我说的是|不是[^，,]+[，,]\s*是)""")
    private val dimension = Regex("""(?:按(?:账户|平台)看|再看(?:账户|平台))[？?。]?""")
    private val queryVerb = Regex("""找一下|找下|找找|搜一下|搜下|搜搜|查查|翻一下|翻找|查一下|查下|查询""")
    fun isCorrection(text: String) = correction.containsMatchIn(text)
    fun isDimension(text: String) = dimension.matches(text)
    fun normalize(text: String, year: Int): String {
        val cleaned = correction.replaceFirst(text, "").replace("支初", "支出")
            .replace("花废", "花费").replace("数码产平", "数码产品")
        return month.replace(cleaned) { "${year}年" + it.value }
    }

    // 时间、原单金额、支付渠道和关联人已提取。保留未知名词与数字，交给目录整词匹配。
    private val request = Regex("查一下|查下|查询|查|找一下|找下|找找|搜一下|搜下|搜搜|查查|翻一下|翻找|帮我|请问|再看|看看|清除筛选|取消筛选|不限制分类|不算|排除|去掉|不含|除去|" +
        "为什么|上月同期|同期|对比|比较|一共|总共|合计|原单|单笔|金额|明细|订单|历史|(?:分析|复盘|统计|总结)(?:一下)?|报告|预测|收支|结余|" +
        "最近|近期|消费规律|消费习惯|消费模式|消费趋势|规律|习惯|模式|趋势|结构|分布|情况|账单|开销|花销|" +
        "是什么时候|什么时候|多少钱|多少|几笔|几次|多花|少花|花费|花了|花得|用了|扣了|付了|支付|付款|" +
        "列出来?|记录|哪些|列表|到账|收款|赚了|净支出|消费|花|[，。？?！!、]")
    fun subject(text: String, hasPayment: Boolean): String {
        val core = listOf(frequent, peak, mean, count, request).fold(text) { s, pattern -> pattern.replace(s, "") }
        val word = core.replace("家咖啡店", "咖啡").trim('那', '我', '呢', '吗', '的', '了', '在', '有', '比', '多', '少', '是', '和', '给')
        return if (hasPayment) word.removePrefix("用").removePrefix("付").removeSuffix("付").trim('的') else word
    }

    fun dateCount(text: String) = calendar.findAll(text).count()
    fun invalidDate(text: String) =
        Regex("""\d{1,2}月(?:0{1,2}[日号]|[3-9]\d[日号]|\d{3,}[日号])|(?:^|\D)(?:0|1[3-9]|[2-9]\d)月""")
            .containsMatchIn(text)

    private val payment = Regex("""(?:实付|花了|付了|支付|消费|支出|收入)\s*[¥￥]?\s*\d""")
    private val channelNames = listOf("微信", "支付宝")

    fun metric(text: String): QueryMetric? = when {
        frequent.containsMatchIn(text) -> QueryMetric.FREQUENT_MERCHANT
        latest.containsMatchIn(text) && !text.contains("一样") -> QueryMetric.LATEST
        peak.containsMatchIn(text) -> QueryMetric.PEAK_DAY
        mean.containsMatchIn(text) -> QueryMetric.AVERAGE
        count.containsMatchIn(text) -> QueryMetric.COUNT
        Regex("多少|合计|总共|一共").containsMatchIn(text) -> null
        detail.containsMatchIn(text) -> QueryMetric.DETAIL
        purchase.containsMatchIn(text) && (Regex("查|看看|列出").containsMatchIn(text) ||
            (dateCount(text) > 0 && Regex("买的|买过").containsMatchIn(text) &&
                AmountExtractor.extract(amountContext(text)).none { it.cents != null })) -> QueryMetric.DETAIL
        else -> null
    }

    fun isQuery(text: String): Boolean {
        if (isDimension(text) || Regex("^(?:上个?月|本月|今年|去年|上周|[0-9]{1,2}月)(?:房租|餐饮|数码|交通|支出|收入|消费|奶茶|咖啡|工资)$").matches(text)) return true
        if (calendar.containsMatchIn(text) && Regex("(?:支出|收入|消费|花费|花销|账单|明细|记录)$").containsMatchIn(text)) return true
        val parsed = splitAmount(text) ?: return true
        if (parsed.amount == null && metric(text) == null && !queryVerb.containsMatchIn(text) && !text.startsWith("再看")) return false
        val rest = amountContext(parsed.rest)
        if (payment.containsMatchIn(rest)) return false
        if (parsed.amount == null && latest.containsMatchIn(text) && AmountExtractor.extract(rest).any { it.cents != null }) return false
        return true
    }

    fun withoutDates(text: String) = calendar.replace(shortDashDate.replace(text, " "), " ")

    private fun amountContext(text: String) =
        listOf(storeNumber, hourSpan, roomNumber).fold(withoutDates(text)) { s, pattern -> pattern.replace(s, " ") }

    private fun hasMoneyInterval(text: String): Boolean {
        if (!interval.containsMatchIn(text)) return false
        val remaining = amountContext(text).trim()
        return interval.findAll(remaining).any { match ->
            match.value == remaining || currency.containsMatchIn(match.value) ||
                beforeInterval.containsMatchIn(remaining.substring(0, match.range.first)) ||
                afterInterval.containsMatchIn(remaining.substring(match.range.last + 1))
        }
    }

    private fun cents(token: String): Long? {
        val power = when (token.last()) {
            '千' -> 3
            '万' -> 4
            else -> 0
        }
        val number = if (power == 0) token else token.dropLast(1).trimEnd()
        if (!decimal.matches(number)) return null
        val yuan = BigDecimal(number.replace(",", "").replace("，", "")).movePointRight(power)
        return (MoneyParser.parseToCents(yuan.toPlainString()) as? MoneyParseResult.Ok)?.cents
    }

    data class AmountTerms(val rest: String, val amount: QueryAmount? = null)

    /** 未提金额时保留原文。无效范围返回 null，分类和查账都进入澄清，绝不将残余数字当实付。 */
    fun splitAmount(text: String): AmountTerms? {
        if (hasMoneyInterval(text)) return null
        if (!amountCue.containsMatchIn(text)) return AmountTerms(text)
        var min: Long? = null
        var max: Long? = null
        val labels = mutableListOf<String>()
        val matches = bounds.findAll(text).toList()
        if (matches.isEmpty() || matches.size > 2 || text.contains("或")) return null
        val parts = bounds.split(text)
        val gaps = parts.map(::amountContext)
        for ((index, match) in matches.withIndex()) {
            val (before, left, right, after) = match.destructured
            // 数字残片不能留作实付。只看相邻条件之间的文字，日期与店名中的数字不参与。
            if (before.isEmpty() && incompleteNumber.containsMatchIn(gaps[index])) return null
            if (invalidTail.containsMatchIn(gaps[index + 1])) return null
            val cents = cents(left + right) ?: return null
            val op = if (before == "超") "超过" else before + after
            when (op) {
                "等于" -> {
                    if (matches.size != 1) return null
                    min = cents
                    max = cents
                }
                "不少于", "不低于", "至少", "以上", "大于", "超过" -> {
                    if (min != null) return null
                    min = if (op == "超过" || op == "大于") cents + 1 else cents
                }
                else -> {
                    if (max != null) return null
                    max = if (op == "低于" || op == "小于") cents - 1 else cents
                }
            }
            labels += (if (before == "超") "超过" else before) + BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString() + "元" + after
        }
        val rest = parts.joinToString(" ")
        if ((min ?: 0) > (max ?: MoneyParser.MAX_CENTS) || amountCue.containsMatchIn(rest)) return null
        return AmountTerms(rest, QueryAmount(min, max, labels.joinToString("、")))
    }

    /** 只移除完整的平台短语，保留同名账户及数字间隔。 */
    private fun platformExpression(token: String): Regex {
        val name = Regex.escape(token)
        val card = if (token in channelNames) """|$name[、\s]*(?=${AccountMatcher.bankCard}|尾号)""" else ""
        return Regex("""(?:在\s*)?(?:$name\s*(?:上|平台)|平台\s*$name$card)""")
    }

    fun platformToken(text: String, catalog: DialogueCatalog): String? {
        val tokens = catalog.platforms.filterNot { it.archived }.flatMap { listOf(it.name) + it.name.split("/") }
        return (tokens + channelNames + listOf("美团", "淘宝", "天猫", "京东", "拼多多")).filter {
            it.isNotBlank() && text.contains(it) && platformExpression(it).containsMatchIn(text)
        }.maxByOrNull { it.length }
    }

    fun withoutPlatform(text: String, token: String) = platformExpression(token).replaceFirst(text, " ")

    fun unspecifiedChannel(text: String, catalog: DialogueCatalog): String? = channelNames.firstOrNull { channel ->
        text.contains(channel) && !Regex("支付宝(?:花呗|余额宝)|微信(?:零钱通?|理财通)").containsMatchIn(text) &&
            catalog.accounts.none { it.name.contains(channel) && it.name != channel &&
                MerchantNormalizer.normalize(text).contains(MerchantNormalizer.normalize(it.name)) }
    }

    fun selection(text: String, options: List<PaymentChoice>): PaymentChoice? {
        val reply = MerchantNormalizer.normalize(text).trim('呢', '？', '?', '。', '「', '」', '“', '”', '"')
            .replace(Regex("^(?:选择?|是|用)"), "").trim('「', '」', '“', '”', '"')
            .replace(Regex("(?:支付的|付款的|付的)$"), "")
        options.singleOrNull { reply == MerchantNormalizer.normalize(it.name) || reply == MerchantNormalizer.normalize(it.label) }
            ?.let { return it }
        val alias = reply.removePrefix("账户")
        if (alias.length < 2) return null
        val accounts = options.filterNot { it.platform }
        return accounts.singleOrNull { MerchantNormalizer.normalize(it.name).removePrefix("微信").removePrefix("支付宝") == alias }
            ?: options.singleOrNull { MerchantNormalizer.normalize(it.name).contains(alias) }
    }

    fun withoutPayments(text: String, payments: List<PaymentChoice>, channel: String?): String {
        if (payments.isEmpty()) return text
        val names = payments.map { it.name.filterNot(Char::isWhitespace) }.sortedByDescending { it.length }
        val rest = names.fold(AccountMatcher.cardTail.replace(text, "")) { s, name -> s.replace(name, "", ignoreCase = true) }
        if (channel != null) return rest.replace(channel, "")
        return AccountMatcher.bankCard.replace(rest.replace(Regex("(?:邮政)?的?(?:数字人民币|数币)"), ""), "").replace(Regex("支付宝|微信|余额宝|零钱通?|花呗|白条|信用卡|储蓄卡|现金|万事达|mastercard|visa", RegexOption.IGNORE_CASE)) {
            val token = it.value
            if (token in listOf("支付宝", "微信") || names.any { token in it }) "" else token
        }
    }

    fun payments(text: String, channel: String?, catalog: DialogueCatalog): List<PaymentChoice> {
        val accounts = catalog.accounts.filterNot { it.archived }
        if (channel != null) {
            val accountChoices = accounts.filter { it.name.contains(channel) || it.institution.contains(channel) }
                .map { PaymentChoice(it.id, it.name, false) }
            val platforms = catalog.platforms.filter { !it.archived && it.name.contains(channel) }
                .map { PaymentChoice(it.id, it.name, true) }
            return accountChoices + platforms
        }
        return AccountMatcher.queryCandidates(text, catalog.accounts).map { PaymentChoice(it.id, it.name, false) }
    }
}

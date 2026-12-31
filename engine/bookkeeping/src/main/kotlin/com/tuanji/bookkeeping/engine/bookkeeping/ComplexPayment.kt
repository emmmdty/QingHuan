package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser

/**
 * 纯文本的复杂支付核对与实付金额提取。
 *
 * 只做本地文本判断，不写账、不估算、不做多笔金额的拆分或截断。
 */
object ComplexPayment {

    private val paidLabel = Regex(
        """实际(?:支付|付款|扣款)(?:总金额|金额|总额)?|实付(?:总金额|金额|总额|价款|款)?"""
    )

    private val connector = Regex(
        """^(?:\s*[（(]\s*(?:元|圆|人民币|RMB|CNY|¥|￥)?\s*[)）])?\s*(?:了|为|是)?\s*[:：]?\s*(?:人民币|RMB|CNY|¥|￥)?\s*""",
        RegexOption.IGNORE_CASE
    )

    private val amountNumber = Regex("""^[+-]?(?:\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?)""")

    private val currencyUnit = Regex(
        """^\s*(块钱|块|元|圆|RMB|CNY|¥|￥)(?![A-Za-z])""",
        RegexOption.IGNORE_CASE
    )

    private val approximateBefore = Regex(
        """(?:预计|预估|估计|大约|大概|约|参考|最低|最高|可能|差不多|将近|至少|最多|大概是|大约是|可能是)\s*$"""
    )

    private val negatedBefore = Regex("""(?:不是|并非|没有|不算|不属于|未|没|不|非)\s*$""")

    private val invalidAfterAmount = Regex(
        """^\s*(?:[0-9]|[.,，]\s*[0-9]|[A-Za-z]|%|％|折|倍|起|左右|上下|多|余|以上|以下|或|或者|至|到|~|～|/|-|×|✕|\*|券)"""
    )

    private val quantityAfterBareAmount = Regex(
        """^\s*(?:积分|里程|金币|京豆|点|个|人|份|件|杯|张|次|天|晚|小时|公斤|斤|克|米|年|月|日|周|颗|粒|瓶|盒|包|袋|只|条|本|台|间|页|股)"""
    )

    private val additionalPayment = Regex(
        """\+|＋|另付|另支付|另付款|另转|又付|又支付|又付款|又转|再付|再支付|再付款|再转|补付|补支付|补交|加付|额外支付|额外付|还要付|还需付"""
    )

    private val refundOrReimbursement = Regex(
        """退款|退费|退钱|退回|退还|退差价|价保|报销|返现|返还|退押金|退定金|退订金|退货款|退给我|退我了|退回来|退回了|退我|退给|退了[^，,。；;\n]{0,6}(?:给我|还我|到我)"""
    )

    private val directBehalf = Regex(
        """代付|代付款|代支付|代垫|代买|代缴|帮人付|替人付|帮人垫|替人垫|帮人买单|替人买单"""
    )

    private val behalfAction = Regex(
        """(?:帮|替|代)([^，,。；;\n]{0,8}?)(?:付了?|付款|支付|买单|结账|垫付|垫了|垫上|垫钱)"""
    )

    private val givenPersonBehalf = Regex(
        """给(?:朋友|同事|室友|同学|家人|爸妈|妈妈|爸爸|别人|他人|对方|他|她|他们|她们|女朋友|男朋友|对象)[^，,。；;\n]{0,6}(?:付了?|付款|支付|买单|结账|垫付|垫了|垫上)"""
    )

    private val advancePayment = Regex("""垫付|垫款|垫了|垫钱|垫资|垫上|先垫|代垫|垫出去""")

    private val sharePayment = Regex(
        """分摊|均摊|平摊|对半分|对半A|分账|各付各|各付|各自付|按人头|按人数|按人分|按人均摊|每人|每个人|人均|多人|几个人|几人|拼单|合买|一起拼|回款|收回垫付|(?<![A-Za-z])AA(?!电池|充电|碱性|南孚)(?![A-Za-z])|(?<![A-Za-z])[Aa]了|(?<![A-Za-z])[Aa]给我|(?<![A-Za-z])[Aa]我|(?:[2-9]|[1-9]\d+|[二两三四五六七八九十]+)\s*(?:个)?人(?![份餐桌])|(?:小[一-龥]|对方|朋友|同事|室友|同学|大家|他|她)[^，,。；;\n]{0,4}(?:转(?:了|给|回)?我|转(?:了)?(?:[0-9零一二两三四五六七八九十百千万]+)|给我转|还(?:了|给)?我)""",
        RegexOption.IGNORE_CASE
    )

    private val discountCombination = Regex(
        """原价|优惠(?!政策)|满\s*\d+(?:\.\d+)?\s*元?\s*减\s*\d+|满减|立减|直降|折扣|打折|折后|券后|优惠券|代金券|抵扣券|抵用券|消费券|立减券|立减金|积分抵扣|抵扣|抵用|[0-9一二三四五六七八九](?:\.\d)?\s*折|第[二2][件杯份](?:打)?半价|买一送一|加价购|以旧换新|国补|国家补贴|政府补贴|消费补贴|(?:红包|券)[^，,。；;\n]{0,4}(?:抵扣|抵用|抵|减|优惠)|(?:用|使用|用了)[^，,。；;\n]{0,6}?(?:红包|优惠券|代金券|抵扣券|抵用券|券)"""
    )

    private const val REFUND_ADVICE =
        "退款/报销到账后，按实际到账金额冲减原支出，不计入收入。待报销的垫付先核对实付金额。"
    private const val BEHALF_ADVICE =
        "请核对代付人和实付金额。代他人支付的部分记往来，他人代付的部分核对应付款，不要重复记支出。"
    private const val ADVANCE_ADVICE =
        "请核对垫付金额。往来回款只冲减原垫付，不计入收入。"
    private const val SHARE_ADVICE =
        "请核对 AA/多人分摊的实付总额、参与人数和每人应付金额。垫付部分记往来，回款不计入收入。"
    private const val DISCOUNT_ADVICE =
        "折扣优惠组合中，原价、满减、优惠券和红包抵扣可能重复计算。请核对「实付 / 实际支付」金额。"
    private const val MULTI_PAYMENT_ADVICE =
        "检测到多笔付款，无法确定唯一整单实付。请拆成每笔单独记录，写明唯一实付金额。"

    /**
     * 对复杂到账、代付/垫付、AA/分摊、优惠组合给出核对引导。
     * 简单文本，或只有单一明确实付且不涉及冲减/代付/垫付/分摊时返回 null。
     */
    fun review(text: String): String? {
        if (text.isBlank()) return null

        val hasRefund = refundOrReimbursement.containsMatchIn(text)
        val hasBehalf = hasBehalfPayment(text)
        val hasAdvance = advancePayment.containsMatchIn(text)
        val hasShare = sharePayment.containsMatchIn(text)
        val hasDiscount = discountCombination.containsMatchIn(text)
        val hasMultiPayment = paidLabel.findAll(text).count() > 1 || (paidLabel.containsMatchIn(text) && additionalPayment.containsMatchIn(text))

        if (!hasRefund && !hasBehalf && !hasAdvance && !hasShare && !hasDiscount && !hasMultiPayment) {
            return null
        }

        val hasOffsetOrShare = hasRefund || hasBehalf || hasAdvance || hasShare
        if (!hasOffsetOrShare && paidCents(text) != null) return null

        val advice = mutableListOf<String>()
        if (hasRefund) advice += REFUND_ADVICE
        if (hasBehalf) advice += BEHALF_ADVICE
        if (hasAdvance) advice += ADVANCE_ADVICE
        if (hasShare) advice += SHARE_ADVICE
        if (hasDiscount) advice += DISCOUNT_ADVICE
        if (hasMultiPayment) advice += MULTI_PAYMENT_ADVICE
        return advice.joinToString("\n")
    }

    /**
     * 只提取原文中唯一、标记清晰且不带负号的优惠后实付/实际支付金额。
     *
     * 多笔实付标记、缺少金额、额外付款、近似/区间表述、负数、多于两位小数和非法格式
     * 一律返回 null；金额转换最终交给 [MoneyParser]，不做四舍五入或截断。
     */
    fun paidCents(text: String): Long? {
        if (text.isBlank()) return null

        val labels = paidLabel.findAll(text).toList()
        if (labels.size != 1) return null
        if (additionalPayment.containsMatchIn(text)) return null

        val label = labels.single()
        val before = text.substring(maxOf(0, label.range.first - 8), label.range.first)
        if (approximateBefore.containsMatchIn(before) || negatedBefore.containsMatchIn(before)) return null

        val rest = text.substring(label.range.last + 1)
        val connectorMatch = connector.matchAt(rest, 0) ?: return null
        val afterConnector = rest.substring(connectorMatch.range.last + 1)

        val numberMatch = amountNumber.matchAt(afterConnector, 0) ?: return null
        val rawNumber = numberMatch.value
        if (rawNumber.startsWith("-")) return null

        val fractionLength = rawNumber.substringAfter('.', "").length
        if (fractionLength > 2) return null

        val tail = afterConnector.substring(numberMatch.range.last + 1)
        val unitMatch = currencyUnit.matchAt(tail, 0)
        val hasCurrencyUnit = unitMatch != null
        val afterUnit = if (unitMatch == null) tail else tail.substring(unitMatch.range.last + 1)

        if (invalidAfterAmount.containsMatchIn(afterUnit)) return null
        if (hasCurrencyUnit && afterUnit.startsWith("券")) return null
        if (!hasCurrencyUnit && quantityAfterBareAmount.containsMatchIn(afterUnit)) return null

        val normalized = rawNumber.replace(",", "")
        return when (val parsed = MoneyParser.parseToCents(normalized)) {
            is MoneyParseResult.Ok -> parsed.cents
            is MoneyParseResult.Rejected -> null
        }
    }

    private fun hasBehalfPayment(text: String): Boolean {
        if (directBehalf.containsMatchIn(text) || givenPersonBehalf.containsMatchIn(text)) return true
        return behalfAction.findAll(text).any { match ->
            !match.groupValues[1].contains("自己")
        }
    }
}

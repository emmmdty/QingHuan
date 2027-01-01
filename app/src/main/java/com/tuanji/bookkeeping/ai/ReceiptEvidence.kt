package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.FormatUtils
import java.time.LocalDate
import java.time.LocalTime

/** 校验模型转录的凭据字段和金额一致性，不能独立验证原图内容。 */
internal object ReceiptEvidence {
    val instructions = """
        图片任务必须在 JSON 顶层加字段 "receiptTotalLine":"","receiptDateLine":"","receiptAmounts":[]。不要写在 drafts 内。
        receiptAmounts 是数字数组，按顺序独立转录商品行含数量的行实付和额外费用各一次，赠品为0，不能包含总额、原价、单价、已分摊优惠。
        不要为凑总额改写明细。逐项求和复查总额数字，尤其区分 3 和 8。若商品按折前计价则单列未分摊的折扣为负数。
        receiptTotalLine 只转录整单实付标签及紧邻金额，如“实付合计 ¥123.45”或“实付款 ¥42.19”，不含左侧总优惠、其他文字或箭头。
        若标有共几件商品，把件数一起转录，例如“共2件商品 实付 ¥12.34”。
        只有商品单价、商品实付、原价、优惠、打包配送费或底部总额被截断时，该字段必须为空，严禁自己补写总额。
        这时可按可见金额和费用生成一笔待核对草稿，不重复扣优惠。单张订单只生成一笔支出，忽略广告、赠品、申请退款按钮。
        仔细读长图底部，receiptDateLine 必须保留支付或下单时间的标签和日期，例如“下单时间 2025-02-01 14:23:18”。
        同步填写 occurredDate、occurredTime，不得把历史订单改为今天。没有交易时间时 receiptDateLine 留空。
        不要把配送、提货、上市、生产日期当作交易日期。不要转录地址、电话、订单号。
    """.trimIndent()

    private val total = Regex("""^(?:实付合计|实付款|实付金额|实际付款|实际支付|合计实付|共\d+件商品实付|支付金额|付款金额|订单实付|合计支付)[:：]?[¥￥]?(\d{1,12}(?:\.\d{1,2})?)元?(?:[（(]免运费[）)])?$""")
    private val itemCount = Regex("""^共(\d+)件商品""")
    private val timestamp = Regex(
        """^(?:(下单时间|下单日期|支付时间|付款时间|交易时间|成交时间|交易日期|支付日期)\s*[:：]?\s*)?""" +
            """(\d{4}[-/.年]\d{1,2}[-/.月]\d{1,2})日?(?:[T\s]*(\d{1,2}:\d{2}(?::\d{2})?))?$"""
    )

    fun validTime(value: String): String {
        if (!Regex("""\d{1,2}:\d\d(?::\d\d)?""").matches(value.trim())) return ""
        val time = value.trim().padStart(if (value.count { it == ':' } == 2) 8 else 5, '0')
        return if (runCatching { LocalTime.parse(time) }.isSuccess) time else ""
    }

    fun check(response: AiStructuredResponse, drafts: List<AiTransactionDraft>, today: String): AiDraftPayload {
        val line = response.receiptTotalLine.replace(Regex("""\s"""), "")
        val amount = total.matchEntire(line)?.groupValues?.get(1)?.toBigDecimalOrNull()
        val cents = drafts.singleOrNull()?.let { FormatUtils.yuanDoubleToCentsExact(it.amountYuan) }
        val parts = response.receiptAmounts
        val itemMinimum = itemCount.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val partsValid = parts.size in 1..200 && parts.size >= itemMinimum &&
            parts.all { it.isFinite() && it.toBigDecimal().stripTrailingZeros().scale() <= 2 } &&
            parts.sumOf { it.toBigDecimal() }.compareTo(amount ?: java.math.BigDecimal.ZERO) == 0
        val dateLine = response.receiptDateLine.trim().replace('：', ':')
        val match = timestamp.matchEntire(dateLine)
        val labeled = !match?.groupValues?.get(1).isNullOrBlank()
        val date = match?.groupValues?.get(2)?.let { raw ->
            val fields = raw.split(Regex("""\D""")).map { it.toInt() }
            runCatching { LocalDate.of(fields[0], fields[1], fields[2]).toString() }.getOrNull()
        }
        val rawTime = match?.groupValues?.get(3).orEmpty()
        val candidate = response.drafts.singleOrNull()
        val candidateDate = candidate?.occurredDate?.trim()?.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it).toString() }.getOrNull()
        }
        val time = validTime(rawTime)
        val reason = when {
            amount == null -> "未读到完整的订单实付合计，请核对金额后再入账。"
            cents == null || response.drafts.size != 1 || amount.movePointRight(2).compareTo(cents.toBigDecimal()) != 0 ->
                "草稿与整单实付未能核对，请检查金额和笔数。"
            !partsValid && (parts.isNotEmpty() || !line.startsWith("支付金额") && !line.startsWith("付款金额")) ->
                "商品和费用明细与实付未能核对，请查看原单后再入账。"
            dateLine.isNotBlank() && (date == null || rawTime.isNotBlank() && time.isBlank()) ->
                "订单日期或时间不完整，请核对后再入账。"
            date != null && !labeled && candidateDate != date ->
                "未读到交易时间标签，请核对订单日期。"
            date == null && response.drafts.any { it.occurredDate.isNotBlank() && it.occurredDate != today } ->
                "未读到对应的交易日期，请核对后再入账。"
            else -> ""
        }
        val resolvedDate = date ?: candidateDate ?: today
        val resolvedTime = time.ifBlank {
            if (candidateDate == resolvedDate) validTime(candidate.occurredTime.orEmpty()) else ""
        }
        return AiDraftPayload(
            drafts.map { it.copy(occurredDate = resolvedDate, occurredTime = resolvedTime) },
            reviewReason = reason
        )
    }

    /** 限制解码像素数，保留长票据底部的小字号日期。 */
    fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > 4096 || (width / sample).toLong() * (height / sample) > 3_000_000L) {
            sample *= 2
        }
        return sample
    }
}

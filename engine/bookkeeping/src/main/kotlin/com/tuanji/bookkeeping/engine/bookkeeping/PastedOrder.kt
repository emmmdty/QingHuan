package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import java.math.BigDecimal

/** 同一次粘贴中的商品表与费用表。只读行实付，任一行无法定位就让用户核对整单。 */
object PastedOrder {
    private val stamp = Regex("""\d{4}年\d{1,2}月\d{1,2}日\s+\d{1,2}:\d{2}""")
    private val goods = Regex("""商品名称\s+规格\s+数量\s+实付[（(][¥￥][)）]\s+原价[（(][¥￥][)）].*""")
    private val fees = Regex("""费用项目\s+实付[（(][¥￥][)）].*""")
    private val item = Regex("""^.+\s+[xX×]\d+\s+(\d+(?:\.\d+)?)\s+\d+(?:\.\d+)?(?:\s+.*)?$""")
    private val fee = Regex("""^(?:打包费|配送费|包装费|运费)\s+(\d+(?:\.\d+)?)(?:\s+.*)?$""")

    fun timestamped(text: String) = stamp.matches(text.trim().removePrefix("🎐").trimStart().substringBefore('\n').trim())
    fun isTable(text: String) = text.lineSequence().any { goods.matches(it.trim()) || fees.matches(it.trim()) }

    internal fun asPayment(text: String): String? {
        val lines = text.lineSequence().map(String::trim).filter { it.isNotEmpty() && it != "🎐" }.toList()
        val split = lines.indexOfFirst(fees::matches)
        if (split !in 4..lines.lastIndex - 1 || !stamp.matches(lines.first()) ||
            lines[split - 1] != lines.first() || !goods.matches(lines[1])) return null
        val products = lines.subList(2, split - 1)
        val prices = products.map { item.matchEntire(it) } + lines.drop(split + 1).map { fee.matchEntire(it) }
        val cents = prices.sumOf { match ->
            val amount = match?.groupValues?.get(1) ?: return null
            (MoneyParser.parseToCents(amount) as? MoneyParseResult.Ok)?.cents ?: return null
        }
        val purpose = if (products.any { Regex("白菜|油菜|番茄|萝卜|西兰花").containsMatchIn(it) }) "买菜" else "商品订单"
        return lines.first() + " " + purpose + "实付" + BigDecimal.valueOf(cents, 2).toPlainString() + "元"
    }
}

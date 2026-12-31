package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import java.math.BigDecimal
import java.time.LocalDate

data class ParsedAssetSnapshot(
    val date: LocalDate,
    val entries: Map<String, Long>,
    val statedTotalCents: Long? = null,
    val inherited: Set<String> = emptySet()
)

sealed interface AssetSnapshotParseResult {
    data class Success(val snapshots: List<ParsedAssetSnapshot>) : AssetSnapshotParseResult
    data class NeedsClarification(val reply: String, val needsLanguageModel: Boolean = false) : AssetSnapshotParseResult
}

/** 只处理可完整核对的余额描述，绝不从一段话中挑几个数字直接写账。 */
object AssetSnapshotTextParser {
    private val date = Regex("""(?<!\d)(?=\d{4}[-/.年]|\d{1,2}月)(?:(\d{4})[-/.年])?(\d{1,2})[月/.–-](\d{1,2})[日号]?(?!\d)|今天|昨天|前天""")
    private val heading = Regex("""^(?:盘点日(?:期)?|日期)(?=[\s|])""")
    private val action = Regex("""(?:请|帮我|给我|把|将|记录|补记|记下|记|新建|新增|创建|做|进行|以下|这些|现在|目前|一下|的|[一二两三四五六七八九十\d]+期|资产盘点|资金盘点|盘点快照|盘点记录|资产快照|账户余额|盘点日|盘点|快照|余额(?!宝)|资产|资金|如下|为|[：:，,。\s])""")
    private val query = Regex("""查|看看|列出|最近的|哪[些期天]|有哪|多少|几期|对比|趋势|删除|删掉|不要|别记|不用记|[?？]""")
    private val payment = Regex("""支付(?!宝)了?|买了|实付|扣款|花了|转账|转入|收入|支出|消费""")
    private val assignment = Regex("""(?:余额)?(?:改成|改为|设为|更新为|更新成|调整为|调成|修改为|变更为|还剩|还有|剩下|剩余|为|是|有|剩)$""")
    private val cell = Regex("""(?:[¥￥]?(\d+(?:\.\d{1,2})?)元?)?([（(]?沿用[）)]?)?""")
    private val pair = Regex("""([\p{L}][\p{L}·_-]*?)\s*[:：=]?\s*([¥￥]?\d+(?:\.\d{1,2})?元?(?:[（(]沿用[）)])?|[（(]?沿用[）)]?)""")
    private val separator = Regex("""[\s，,、；;。:：|]+""")
    private val totalNames = setOf("合计", "总计", "共计", "总额")
    private val marker = Regex("""资产盘点|资产快照|资金盘点|盘点(?:一下)?(?:我(?:的)?|今天|今日|目前|当前|的){0,4}(?:资产|资金|余额)|盘点日|盘点记录|盘点快照|盘点[：:\s]|账户余额|余额[为是有剩：:]""")
    private const val account = "(?:微信(?:零钱)?|支付宝(?:余额)?|云闪付|理财通|余额宝|银行卡|现金|数币|数字人民币)"
    private val balance = Regex("""$account\s*(?:还剩|还有|余额|剩下|剩余|有)?\s*[:：]?\s*\d""")
    private val explicitBalance = Regex("""$account\s*(?:还剩|还有|余额|剩下|剩余)\s*[:：]?\s*[¥￥\d一二三四五六七八九十百千万两]""")

    fun isRequest(text: String): Boolean {
        if (query.containsMatchIn(text)) return false
        if (AssetAndSubscriptionParser.isAssetBalanceMutation(text) || marker.containsMatchIn(text)) return true
        if (payment.containsMatchIn(text)) return false
        return explicitBalance.containsMatchIn(text) || (date.containsMatchIn(text) &&
            balance.findAll(text).take(2).count() == 2)
    }

    private fun columns(line: String): List<String> {
        val row = line.trim(' ', '|')
        return when {
            '\t' in row -> row.split('\t')
            '|' in row -> row.split('|')
            else -> row.split(Regex("""\s+"""))
        }.map(String::trim)
    }

    fun parse(text: String, today: LocalDate = LocalDate.now()): AssetSnapshotParseResult? {
        if (!isRequest(text)) return null
        fun ask(reason: String, freeText: Boolean = false) = AssetSnapshotParseResult.NeedsClarification(reason, freeText)
        val lines = text.trim().lines().filter { it.isNotBlank() }
        val header = lines.indexOfFirst { heading.containsMatchIn(it) && !date.containsMatchIn(it) && columns(it).size > 1 }
        val names = if (header < 0) emptyList() else columns(lines[header]).drop(1)
        val periods = mutableListOf<ParsedAssetSnapshot>()
        val source = if (header >= 0) lines.drop(header + 1).joinToString("\n") else text.trim()
        val matches = date.findAll(source).toList()
        if (names.isNotEmpty() && (matches.isEmpty() || matches.size != lines.size - header - 1)) {
            return ask("请核对每期的日期和账户列。")
        }
        val prefix = source.take(matches.firstOrNull()?.range?.first ?: 0)
        if (action.replace(prefix, "").isNotBlank()) return ask("请核对盘点日期前的内容。", true)
        for (i in 0 until matches.size.coerceAtLeast(1)) {
            val m = matches.getOrNull(i)
            val day = when (m?.value) {
                null, "今天" -> today
                "昨天" -> today.minusDays(1)
                "前天" -> today.minusDays(2)
                else -> runCatching {
                    LocalDate.of(m.groupValues[1].toIntOrNull() ?: today.year, m.groupValues[2].toInt(), m.groupValues[3].toInt())
                }.getOrNull() ?: return ask("请核对日期「${m.value}」。")
            }
            if (periods.any { it.date == day }) return ask("$day 出现多次，请合并同一天的余额。")
            val body = source.substring(m?.range?.last?.plus(1) ?: 0, matches.getOrNull(i + 1)?.range?.first ?: source.length)
            val pairs = if (names.isNotEmpty()) {
                val values = columns(body.trimEnd('\r','\n',' ').removePrefix("\t").trimStart(' ', '|'))
                if (values.size != names.size) return ask("$day 的列数与表头不符，请核对。")
                names.zip(values)
            } else {
                var rest = body.trim()
                while (true) {
                    val token = action.matchAt(rest, 0) ?: break
                    rest = rest.drop(token.value.length)
                }
                buildList {
                    while (rest.isNotEmpty()) {
                        val part = pair.matchAt(rest, 0) ?: return ask("$day 请核对「${rest.take(20)}」的账户和余额。", true)
                        val label = assignment.replace(part.groupValues[1], "").removePrefix("把")
                        if (label.length > 20 || Regex("帮忙|目前|一共还|上次|现在|这次|盘点|记录|存着|里面|手头|账上").containsMatchIn(label))
                            return ask("请分开说明每个账户的余额。", true)
                        add(label to part.groupValues[2])
                        rest = separator.matchAt(rest, part.value.length)?.let { rest.drop(it.range.last + 1) }
                            ?: rest.drop(part.value.length)
                    }
                }
            }
            val entries = linkedMapOf<String, Long>()
            val inherited = mutableSetOf<String>()
            var total: Long? = null
            for ((name, raw) in pairs) {
                val value = cell.matchEntire(raw)
                if (name.isBlank() || raw.isBlank() || value == null || name in entries || name == "净资产") {
                    return ask("$day 请核对「$name」的账户名和余额。")
                }
                val number = value.groupValues[1]
                var cents = (MoneyParser.parseToCents(number) as? MoneyParseResult.Ok)?.cents
                if (value.groupValues[2].isNotEmpty()) {
                    if (periods.lastOrNull()?.date?.isAfter(day) == true) return ask("有沿用金额时，请按日期从早到晚提供盘点。")
                    val prev = periods.lastOrNull()?.entries?.get(name) ?: return ask("$day 的${name}没有上期金额可沿用。")
                    if (number.isNotBlank() && cents != prev) return ask("$day 的${name}标注沿用，金额却与上期不同。")
                    inherited += name
                    cents = prev
                }
                if (cents == null) return ask("$day 请核对${name}金额。")
                if (name in totalNames) {
                    if (total != null) return ask("$day 有多个合计。")
                    total = cents
                } else entries[name] = cents
            }
            if (entries.isEmpty()) return ask("请提供账户和余额，例如“微信 200，支付宝 100”。")
            val sum = entries.values.sum()
            if (total != null && total != sum) return ask("$day 账户合计 ${BigDecimal.valueOf(sum, 2)} 元，与填写的 ${BigDecimal.valueOf(total, 2)} 元不符。")
            periods += ParsedAssetSnapshot(day, entries, total, inherited)
        }
        return AssetSnapshotParseResult.Success(periods)
    }
}

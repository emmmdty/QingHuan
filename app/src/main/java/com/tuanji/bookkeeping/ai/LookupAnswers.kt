package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.engine.bookkeeping.QueryMetric
import java.time.ZoneId

internal fun List<TransactionEntity>.sampleLabel(): String {
    val offsets = count(LedgerMath::isOffset)
    return "${size - offsets} 笔" + if (offsets > 0) " · 冲减 $offsets 笔" else ""
}

/** rows 已按同一 BillLookup 筛选。派生明细只收窄范围，不在聊天里保存流水列表。 */
internal fun BillLookup.answer(
    metric: QueryMetric, title: String, rows: List<TransactionEntity>, categories: List<CategoryEntity>,
    prior: List<TransactionEntity>? = null, zone: ZoneId = ZoneId.systemDefault()
): AiAnalysisPayload {
    val direction = if (income) "收入" else "净支出"
    val purchases = rows.filterNot(LedgerMath::isOffset)
    val order = compareBy<TransactionEntity> { it.occurredAtMillis }.thenBy { it.id }
    fun yuan(entries: List<TransactionEntity>) = FormatUtils.formatYuan(total(entries))
    fun card(label: String, value: String, detail: String, filter: BillLookup = this) =
        AiAnalysisPayload(title, listOf(AiMetricHighlight(label, value, detail)), lookup = filter)
    fun empty(label: String) = card(label, "暂无记录", "没有匹配的记录").copy(noMatches = true)
    if (rows.isEmpty()) return empty(direction)
    return when (metric) {
        QueryMetric.COUNT -> card(if (income) "收入笔数" else "支出笔数（不含冲减）",
            "${purchases.size} 笔", "$direction ${yuan(rows)}" +
                if (rows.size > purchases.size) " · 冲减 ${rows.size - purchases.size} 笔" else "")
        QueryMetric.AVERAGE -> {
            val average = if (purchases.isEmpty()) "暂无均值"
                else FormatUtils.formatYuan(BillLookup.average(total(rows), purchases.size))
            val basis = if (purchases.isEmpty()) "只有冲减，没有原支出可计算均值" else "按原单笔数平均，四舍五入到分"
            card("平均每笔$direction", average, "${rows.sampleLabel()} · $direction ${yuan(rows)}\n$basis")
        }
        QueryMetric.LATEST -> {
            val last = purchases.maxWithOrNull(order) ?: return empty("最近一笔")
            val filter = copy(purchaseId = last.id, purchaseUid = last.stableId)
            val group = rows.filter { it.id == last.id || it.offsetTargetId == last.id }
            val category = categories.firstOrNull { it.id == last.categoryId }?.name ?: "待分类"
            val subject = listOf(last.merchant.trim(), category).filter { it.isNotBlank() }.joinToString(" · ")
            val detail = buildString {
                append("${FormatUtils.toLocalDate(last.occurredAtMillis, zone)} · $subject\n${group.sampleLabel()}")
                if (group.size > 1) append(" · 原单 ${FormatUtils.formatYuan(last.amountCents)}")
            }
            card("最近一笔 · $direction", yuan(group), detail, filter)
        }
        QueryMetric.PEAK_DAY -> {
            val daily = rows.groupBy { FormatUtils.toLocalDate(it.occurredAtMillis, zone) }
            val best = daily.values.maxOf(::total)
            if (best <= 0) return card("单日最高$direction", "暂无峰值", "没有正$direction · ${rows.sampleLabel()}")
            val ties = daily.filterValues { total(it) == best }
            val day = ties.keys.min()
            val startOfDay = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val endOfDay = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            val tie = if (ties.size == 1) "" else " · ${ties.size} 天并列，显示最早一天"
            card("单日最高$direction", FormatUtils.formatYuan(best),
                "$day · ${daily.getValue(day).sampleLabel()}$tie\n范围内共 ${rows.sampleLabel()}",
                copy(start = maxOf(start, startOfDay), end = minOf(end, endOfDay)))
        }
        QueryMetric.FREQUENT_MERCHANT -> {
            val groups = purchases.filter { it.merchant.isNotBlank() }.groupBy { BillFingerprint.normalizeMerchant(it.merchant) }
            val most = groups.values.maxOfOrNull { it.size } ?: return empty("常去商户（只看已填商户）")
            val ties = groups.values.filter { it.size == most }
            val last = ties.asSequence().flatten().maxWith(order)
            val name = BillFingerprint.normalizeMerchant(last.merchant)
            val group = rows.filter { BillFingerprint.normalizeMerchant(it.merchant) == name }
            val tie = if (ties.size == 1) "" else " · ${ties.size} 家并列，显示最近一家"
            card("常去商户 · 按原单笔数", "$most 笔",
                "${last.merchant.trim()} · $direction ${yuan(group)} · ${group.sampleLabel()}\n已填商户 ${groups.values.sumOf { it.size }} 笔$tie",
                copy(merchant = name, exactMerchant = true))
        }
        QueryMetric.DETAIL -> card(if (income) "收入明细" else "消费明细", rows.sampleLabel(),
            "$direction ${yuan(rows)}", copy(showDetails = true))
        QueryMetric.TOTAL -> summary(title, rows, prior)
    }
}

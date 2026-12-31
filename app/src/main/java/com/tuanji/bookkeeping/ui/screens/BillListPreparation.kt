package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.LedgerPeriodSummary
import java.time.LocalDate
import java.time.ZoneId

internal data class DayBillGroup(
    val dayDate: LocalDate,
    val dayLabel: String,
    val items: List<TransactionWithDetails>,
    val netExpenseCents: Long,
    val incomeCents: Long
)

internal data class PreparedBillList(
    val items: List<TransactionWithDetails>,
    val dayGroups: List<DayBillGroup>,
    val summary: LedgerPeriodSummary
)

/**
 * 按本地日期分组账单，每个日期只格式化一次标题（1,148 笔/24 天由 1,148 次降为 24 次），
 * 且用 LocalDate 作唯一分组键避免跨年同月同日冲突；金额文案留到可见行再格式化。
 */
internal fun buildDayBillGroups(
    items: List<TransactionWithDetails>,
    zone: ZoneId = ZoneId.systemDefault()
): List<DayBillGroup> {
    if (items.isEmpty()) return emptyList()
    val byDate = LinkedHashMap<LocalDate, MutableList<TransactionWithDetails>>()
    for (item in items) {
        val date = FormatUtils.toLocalDate(item.transaction.occurredAtMillis, zone)
        byDate.getOrPut(date) { mutableListOf() }.add(item)
    }
    return byDate.entries.map { (date, dayItems) ->
        val daySummary = LedgerMath.summarize(dayItems.map { it.transaction })
        DayBillGroup(
            dayDate = date,
            dayLabel = FormatUtils.formatDayHeader(date),
            items = dayItems,
            netExpenseCents = daySummary.netExpenseCents,
            incomeCents = daySummary.incomeCents
        )
    }
}

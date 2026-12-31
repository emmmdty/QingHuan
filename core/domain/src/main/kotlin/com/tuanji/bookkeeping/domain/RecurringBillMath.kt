package com.tuanji.bookkeeping.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class RecurringCycleKind(val label: String) {
    DAILY("每天"),
    WEEKLY("每周"),
    MONTHLY("每月"),
    QUARTERLY("每季"),
    YEARLY("每年"),
    CUSTOM_DAYS("自定义天数")
}

data class RecurringDueInstance(
    val periodKey: String,
    val dueDate: LocalDate
)

/**
 * A16 周期账单日期计算（纯逻辑）：
 * - 以首次到期日为锚点，每次按固定周期计算，避免 1 月 31 日按月顺延后永久偏移到 28 日；
 * - 同一周期使用稳定 periodKey 去重；
 * - 过很久的历史锚点最多回溯生成最近 [MAX_INSTANCES] 期，避免首次生成拖垮设备。
 */
object RecurringBillMath {

    const val MAX_INSTANCES = 732
    private val yearMonthFmt = DateTimeFormatter.ofPattern("yyyy-MM")

    fun dueDateFor(anchorDate: LocalDate, cycle: RecurringCycleKind, interval: Int, index: Int): LocalDate {
        require(interval >= 1) { "周期间隔至少为 1" }
        require(index >= 0) { "序号不能为负" }
        val steps = interval.toLong() * index.toLong()
        return when (cycle) {
            RecurringCycleKind.DAILY, RecurringCycleKind.CUSTOM_DAYS -> anchorDate.plusDays(steps)
            RecurringCycleKind.WEEKLY -> anchorDate.plusWeeks(steps)
            RecurringCycleKind.MONTHLY -> anchorDate.plusMonths(steps)
            RecurringCycleKind.QUARTERLY -> anchorDate.plusMonths(steps * 3L)
            RecurringCycleKind.YEARLY -> anchorDate.plusYears(steps)
        }
    }

    fun periodKey(cycle: RecurringCycleKind, dueDate: LocalDate): String = when (cycle) {
        RecurringCycleKind.MONTHLY, RecurringCycleKind.QUARTERLY -> dueDate.format(yearMonthFmt)
        RecurringCycleKind.CUSTOM_DAYS -> "D$dueDate"
        RecurringCycleKind.YEARLY -> dueDate.year.toString()
        RecurringCycleKind.DAILY, RecurringCycleKind.WEEKLY -> dueDate.toString()
    }

    private const val MAX_INDEX = 10_000_000

    private fun dueDateOrNull(anchorDate: LocalDate, cycle: RecurringCycleKind, interval: Int, index: Int): LocalDate? =
        runCatching { dueDateFor(anchorDate, cycle, interval, index) }.getOrNull()

    /** 二分查找最后一个不晚于 [upToDate] 的下标；早于锚点返回 -1。 */
    private fun lastIndexAtOrBefore(
        anchorDate: LocalDate,
        cycle: RecurringCycleKind,
        interval: Int,
        upToDate: LocalDate
    ): Int {
        var lo = 0
        if (dueDateFor(anchorDate, cycle, interval, 0) > upToDate) return -1
        var hi = 1
        while (hi < MAX_INDEX) {
            val d = dueDateOrNull(anchorDate, cycle, interval, hi) ?: break
            if (d > upToDate) break
            lo = hi
            hi = if (hi > MAX_INDEX / 2) MAX_INDEX else hi * 2
        }
        if (hi == MAX_INDEX) {
            val d = dueDateOrNull(anchorDate, cycle, interval, MAX_INDEX)
            if (d != null && d <= upToDate) return MAX_INDEX
        }
        var right = hi
        while (lo < right) {
            val mid = lo + (right - lo + 1) / 2
            val d = dueDateOrNull(anchorDate, cycle, interval, mid)
            if (d != null && d <= upToDate) lo = mid else right = mid - 1
        }
        return lo
    }

    fun dueInstances(
        anchorDate: LocalDate,
        cycle: RecurringCycleKind,
        interval: Int,
        upToDate: LocalDate,
        limit: Int = MAX_INSTANCES
    ): List<RecurringDueInstance> {
        if (interval < 1 || limit <= 0) return emptyList()
        if (anchorDate > upToDate) return emptyList()
        val lastIndex = lastIndexAtOrBefore(anchorDate, cycle, interval, upToDate)
        if (lastIndex < 0) return emptyList()
        val count = lastIndex + 1
        val startIndex = (count - limit).coerceAtLeast(0)
        return (startIndex until count).map { index ->
            val due = dueDateFor(anchorDate, cycle, interval, index)
            RecurringDueInstance(periodKey(cycle, due), due)
        }
    }

    fun nextDueDateAfter(
        anchorDate: LocalDate,
        cycle: RecurringCycleKind,
        interval: Int,
        date: LocalDate
    ): LocalDate {
        if (interval < 1) return date
        if (date < anchorDate) return anchorDate
        val lastIndex = lastIndexAtOrBefore(anchorDate, cycle, interval, date)
        val nextIndex = lastIndex + 1
        return dueDateFor(anchorDate, cycle, interval, nextIndex)
    }

    /**
     * 把订阅的固定周期天数映射到日历周期；标准天数仍映射到月/季/年/周，
     * 其余正整数天数使用「自定义天数（每 N 天）」规则，不再要求手动新增。
     */
    fun cycleForDays(cycleDays: Int): Pair<RecurringCycleKind, Int>? {
        if (cycleDays <= 0) return null
        if (cycleDays == 1) return RecurringCycleKind.DAILY to 1
        if (cycleDays in 28..31) return RecurringCycleKind.MONTHLY to 1
        if (cycleDays in 89..92) return RecurringCycleKind.QUARTERLY to 1
        if (cycleDays in 364..366) return RecurringCycleKind.YEARLY to 1
        if (cycleDays % 30 == 0) {
            val months = cycleDays / 30
            if (months in 1..24) {
                return if (months % 3 == 0) {
                    RecurringCycleKind.QUARTERLY to (months / 3)
                } else {
                    RecurringCycleKind.MONTHLY to months
                }
            }
        }
        if (cycleDays % 365 == 0) {
            val years = cycleDays / 365
            if (years in 1..10) return RecurringCycleKind.YEARLY to years
        }
        if (cycleDays % 7 == 0) {
            val weeks = cycleDays / 7
            if (weeks in 1..104) return RecurringCycleKind.WEEKLY to weeks
        }
        if (cycleDays in 1..3660) return RecurringCycleKind.CUSTOM_DAYS to cycleDays
        return null
    }

    fun dueAtMillis(dueDate: LocalDate, anchorMillis: Long, zoneId: ZoneId): Long {
        val anchorTime = Instant.ofEpochMilli(anchorMillis).atZone(zoneId).toLocalTime()
        return dueDate.atTime(anchorTime).atZone(zoneId).toInstant().toEpochMilli()
    }

    fun localDateOf(millis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
}

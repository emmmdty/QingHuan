package com.tuanji.bookkeeping.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class StatsGranularity(val label: String) { WEEK("周"), MONTH("月"), YEAR("年") }

/** 日期两端都包含。本月仅在同期比较时截止今天，账本汇总仍覆盖整月。 */
class StatsPeriod(val granularity: StatsGranularity, offset: Int, today: LocalDate) {
    private val unit = when (granularity) {
        StatsGranularity.WEEK -> ChronoUnit.WEEKS
        StatsGranularity.MONTH -> ChronoUnit.MONTHS
        StatsGranularity.YEAR -> ChronoUnit.YEARS
    }
    val start = when (granularity) {
        StatsGranularity.WEEK -> today.with(DayOfWeek.MONDAY)
        StatsGranularity.MONTH -> today.withDayOfMonth(1)
        StatsGranularity.YEAR -> today.withDayOfYear(1)
    }.plus(offset.toLong(), unit)
    val end = start.plus(1, unit).minusDays(1)
    val previousStart = start.minus(1, unit)
    val future = offset > 0
    val monthToDate = offset == 0 && granularity == StatsGranularity.MONTH
    val comparisonEnd = if (monthToDate) today else end
    val previousEnd = if (monthToDate) today.minusMonths(1) else start.minusDays(1)
    val bucketCount = when (granularity) {
        StatsGranularity.WEEK -> 7
        StatsGranularity.MONTH -> end.dayOfMonth
        StatsGranularity.YEAR -> 12
    }
    val label = when (granularity) {
        StatsGranularity.WEEK -> {
            val from = "${start.monthValue}/${start.dayOfMonth}"
            val to = "${end.monthValue}/${end.dayOfMonth}"
            when {
                start.year != end.year -> "${start.year}/$from–${end.year}/$to"
                start.year != today.year -> "${start.year}/$from–$to"
                else -> "$from–$to"
            }
        }
        StatsGranularity.MONTH -> "${start.year}年${start.monthValue}月"
        StatsGranularity.YEAR -> "${start.year}年"
    }
    val comparisonLabel = if (monthToDate) "较上月同期" else "较上${granularity.label}"
    val averageBasis = when (granularity) {
        StatsGranularity.WEEK -> "按整周 7 天"
        StatsGranularity.MONTH -> "按整月 $bucketCount 天"
        StatsGranularity.YEAR -> "按全年 12 个月"
    }

    fun average(cents: Long): Long =
        cents.toBigDecimal().divide(bucketCount.toBigDecimal(), 0, RoundingMode.HALF_UP).longValueExact()

    val zone = ZoneId.systemDefault()
    fun millis(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val queryStart = millis(previousStart)
    val queryEnd = millis(end.plusDays(1)) - 1
}

data class AmountChange(val current: Long?, val previous: Long?) {
    val involvesNegative = (current != null && current < 0) || (previous != null && previous < 0)
    val difference = if (current != null && previous != null) current - previous else null
    val percent: BigDecimal? = if (difference == null || previous == null || previous == 0L) null else
        difference.toBigDecimal().movePointRight(2).divide(previous.toBigDecimal().abs(), 1, RoundingMode.HALF_UP)
}

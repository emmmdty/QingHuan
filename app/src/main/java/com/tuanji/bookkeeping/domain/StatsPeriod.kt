package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal enum class StatsGranularity(val label: String) { WEEK("周"), MONTH("月"), YEAR("年") }

internal enum class StatsMetric(val label: String) {
    EXPENSE("支出"), INCOME("收入"), BALANCE("结余");

    /** 只有确有流水时，零元才是可以比较的金额。 */
    fun recorded(summary: LedgerPeriodSummary?): Long? = summary?.run {
        when (this@StatsMetric) {
            EXPENSE -> netExpenseCents.takeIf { grossExpenseCount + offsetCount > 0 }
            INCOME -> incomeCents.takeIf { incomeCount > 0 }
            BALANCE -> balanceCents.takeIf { recordCount > 0 }
        }
    }
}

internal enum class StatsDimension(val label: String) {
    CATEGORY("分类"), MERCHANT("商户"), PERSON("关联人"), ACCOUNT("账户"), PLATFORM("平台")
}

/** 日期两端都包含。本月仅在同期比较时截止今天，账本汇总仍覆盖整月。 */
internal class StatsPeriod(val granularity: StatsGranularity, offset: Int, today: LocalDate) {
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

    private val zone = ZoneId.systemDefault()
    private fun millis(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val queryStart = millis(previousStart)
    val queryEnd = millis(end.plusDays(1)) - 1

    /** 一次范围查询。上期只保留汇总和趋势，月中跳过上月同期之后的记录。 */
    fun resolve(rows: List<TransactionEntity>, categories: Map<Long, CategoryEntity>): StatsSnapshot {
        val currentStart = millis(start)
        val previousUntil = millis(previousEnd.plusDays(1))
        val current = rows.filter { it.occurredAtMillis in currentStart..queryEnd }
        val prior = rows.filter { it.occurredAtMillis in queryStart until previousUntil }
        val monthly = granularity == StatsGranularity.YEAR
        val stats = LedgerMath.periodStats(current, categories, monthly, zone)
        val until = millis(comparisonEnd.plusDays(1))
        val comparable = if (comparisonEnd == end) stats.total else
            LedgerMath.summarize(current.filter { it.occurredAtMillis < until })
        val priorTrend = prior.groupBy {
            val date = FormatUtils.toLocalDate(it.occurredAtMillis, zone)
            if (monthly) date.withDayOfMonth(1) else date
        }.mapValues { LedgerMath.summarize(it.value) }
        val bucketUnit = if (monthly) ChronoUnit.MONTHS else ChronoUnit.DAYS
        val buckets = List(bucketCount) { index ->
            val date = start.plus(index.toLong(), bucketUnit)
            val previousDate = previousStart.plus(index.toLong(), bucketUnit).takeIf { it <= previousEnd }
            StatsBucket(date, stats.trend[date], previousDate, priorTrend[previousDate])
        }
        return StatsSnapshot(this, stats, comparable, LedgerMath.summarize(prior), buckets)
    }
}

internal data class StatsBucket(
    val date: LocalDate,
    val current: LedgerPeriodSummary?,
    val previousDate: LocalDate?,
    val previous: LedgerPeriodSummary?
)

internal const val NEGATIVE_EXPENSE_BASE = "上期净支出为负，变化率按上期净支出的绝对值计算。"

internal fun changeRateLabel(rate: BigDecimal, delta: Long): String = when {
    rate.signum() == 0 && delta != 0L -> "变化不足 0.1%"
    rate.signum() > 0 -> "+${rate.toPlainString()}%"
    else -> "${rate.toPlainString()}%"
}

internal data class AmountChange(val current: Long?, val previous: Long?) {
    val involvesNegative = (current != null && current < 0) || (previous != null && previous < 0)
    val difference = if (current != null && previous != null) current - previous else null
    val percent: BigDecimal? = if (difference == null || previous == null || previous == 0L) null else
        difference.toBigDecimal().movePointRight(2).divide(previous.toBigDecimal().abs(), 1, RoundingMode.HALF_UP)
}

internal data class StatsSnapshot(
    val period: StatsPeriod,
    val stats: PeriodStats,
    val comparable: LedgerPeriodSummary,
    val previous: LedgerPeriodSummary,
    val buckets: List<StatsBucket>
) {
    private fun change(metric: StatsMetric) = AmountChange(metric.recorded(comparable), metric.recorded(previous))
    val expenseChange = change(StatsMetric.EXPENSE)
    val incomeChange = change(StatsMetric.INCOME)
    val balanceChange = change(StatsMetric.BALANCE)
    val averageExpense = period.average(stats.total.netExpenseCents)
    val largestExpense = stats.top.getValue(RootType.EXPENSE).firstOrNull()?.amountCents
}

internal data class StatsGroup(
    val key: String,
    val name: String,
    val amount: Long,
    val entries: List<TransactionEntity>,
    val category: CategoryNetTotal? = null
)

/** 只对选中的维度归组。目录按 ID 区分同名项，缺失引用合并到未指定。 */
internal fun PeriodStats.groups(
    root: RootType,
    dimension: StatsDimension,
    names: Map<Long, String> = emptyMap()
): List<StatsGroup> {
    fun directoryKey(id: Long?): String = id?.takeIf { it in names }?.toString().orEmpty()
    val keyOf: (TransactionEntity) -> String = when (dimension) {
        StatsDimension.CATEGORY -> return categories.getValue(root).map { category ->
            StatsGroup(category.categoryId.toString(), category.name, category.netAmountCents,
                breakdownRows.getValue(root to category.categoryId), category)
        }
        StatsDimension.MERCHANT -> { tx -> BillFingerprint.normalizeMerchant(tx.merchant) }
        StatsDimension.PERSON -> { tx -> directoryKey(tx.personId) }
        StatsDimension.ACCOUNT -> { tx -> directoryKey(tx.paymentAccountId) }
        StatsDimension.PLATFORM -> { tx -> directoryKey(tx.platformId) }
    }
    val grouped = breakdownRows.asSequence().filter { it.key.first == root }.flatMap { it.value }.groupBy(keyOf)
    return grouped.map { (key, entries) ->
        val name = if (dimension == StatsDimension.MERCHANT) entries.first().merchant.trim() else names[key.toLongOrNull()]
        val summary = LedgerMath.summarize(entries)
        val amount = if (root == RootType.INCOME) summary.incomeCents else summary.netExpenseCents
        StatsGroup(key, name.orEmpty().ifBlank { "未指定" }, amount, entries)
    }.sortedWith(compareByDescending<StatsGroup> { it.amount }.thenBy { it.name }.thenBy { it.key })
}

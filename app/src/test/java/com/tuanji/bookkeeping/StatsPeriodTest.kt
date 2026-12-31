package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.StatsTransactionRow
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.AmountChange
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.StatsDimension
import com.tuanji.bookkeeping.domain.StatsGranularity
import com.tuanji.bookkeeping.domain.StatsPeriod
import com.tuanji.bookkeeping.domain.groups
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsPeriodTest {
    private fun date(day: String) = LocalDate.parse(day)

    private fun row(id: Long, day: String, cents: Long, root: RootType = RootType.EXPENSE) =
        TransactionEntity(id, root, cents, 1, date(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())

    @Test
    fun thisMonthUsesSameDaysAcrossNewYearWithoutChangingFutureDatedLedgerTotals() {
        val period = StatsPeriod(StatsGranularity.MONTH, 0, date("2025-01-15"))
        val rows = listOf(
            row(1, "2024-12-01", 1000), row(2, "2024-12-15", 200),
            row(3, "2024-12-16", 5000), row(4, "2025-01-15", 1800),
            row(5, "2025-01-31", 3000), row(6, "2025-02-01", 7000)
        )
        val result = period.resolve(rows, emptyMap())
        assertEquals("较上月同期", period.comparisonLabel)
        assertEquals(date("2024-12-15"), period.previousEnd)
        assertEquals(4800L, result.stats.total.netExpenseCents)
        assertEquals(AmountChange(1800, 1200), result.expenseChange)
        assertEquals("50.0", result.expenseChange.percent.toString())
        assertEquals(200L, result.buckets[14].previous?.netExpenseCents)
        assertNull(result.buckets[15].previousDate)
        assertEquals(31, result.buckets.size)
    }

    @Test
    fun marchClampsFebruaryWithoutRepeatingItsLastDay() {
        for ((year, days) in listOf(2024 to 29, 2025 to 28)) {
            val period = StatsPeriod(StatsGranularity.MONTH, 0, date("$year-03-31"))
            val last = "$year-02-$days"
            val result = period.resolve(listOf(row(1, last, 500)), emptyMap())
            assertEquals(date(last), period.previousEnd)
            assertEquals(days, result.buckets.count { it.previousDate != null })
            assertEquals(500L, result.buckets[days - 1].previous?.netExpenseCents)
            assertNull(result.buckets[days].previous)
            assertNull(result.expenseChange.difference)
            assertNull(result.expenseChange.percent)
        }
    }

    @Test
    fun historicalFebruaryIncludesAllOfJanuaryInTotalsButOnlyMatchingDaysInChart() {
        val period = StatsPeriod(StatsGranularity.MONTH, -1, date("2024-03-05"))
        val result = period.resolve(listOf(row(1, "2024-01-31", 9200), row(2, "2024-02-29", 2900)), emptyMap())
        assertEquals("较上月", period.comparisonLabel)
        assertEquals(29, result.buckets.size)
        assertEquals(date("2024-01-29"), result.buckets.last().previousDate)
        assertEquals(AmountChange(2900, 9200), result.expenseChange)
        assertEquals(100L, result.averageExpense)
    }

    @Test
    fun weekPairsMondayThroughSundayAcrossYears() {
        val period = StatsPeriod(StatsGranularity.WEEK, 0, date("2025-01-01"))
        val result = period.resolve(listOf(row(1, "2024-12-29", 200), row(2, "2025-01-05", 700)), emptyMap())
        assertEquals(date("2024-12-30"), period.start)
        assertEquals("2024/12/30–2025/1/5", period.label)
        assertEquals(date("2024-12-23"), period.previousStart)
        assertEquals(7, result.buckets.size)
        assertEquals(200L, result.buckets.last().previous?.netExpenseCents)
        assertEquals(700L, result.buckets.last().current?.netExpenseCents)
        assertEquals(100L, result.averageExpense)
    }

    @Test
    fun yearlyBucketsKeepDailyNetPeakAndLargestPurchaseSeparateFromRefunds() {
        val period = StatsPeriod(StatsGranularity.YEAR, 0, date("2024-12-30"))
        val current = listOf(
            row(1, "2024-02-28", 2400), row(2, "2024-02-29", 1800),
            row(3, "2024-02-29", 1200), row(4, "2024-02-29", 600).copy(offsetTargetId = 2),
            row(5, "2024-01-12", 7000, RootType.INCOME), row(6, "2024-01-22", 9999, RootType.EXCLUDED),
            row(7, "2024-06-23", 3000).copy(offsetTargetId = 10)
        )
        val result = period.resolve(current.reversed() + listOf(
            row(10, "2023-02-28", 4000), row(11, "2023-12-31", 1000, RootType.INCOME)
        ), emptyMap())
        assertEquals(LedgerMath.summarize(current), result.stats.total)
        assertEquals(6, result.stats.total.recordCount)
        assertEquals(3, result.stats.total.grossExpenseCount)
        assertEquals(2, result.stats.total.offsetCount)
        assertEquals(1, result.stats.total.incomeCount)
        assertEquals(12, result.buckets.size)
        assertEquals(4800L, result.buckets[1].current?.netExpenseCents)
        assertEquals(4000L, result.buckets[1].previous?.netExpenseCents)
        assertEquals(150L, result.averageExpense)
        assertEquals(2400L, result.largestExpense)
        assertEquals(date("2024-02-28"), result.stats.peakDay)
        assertEquals(2400L, result.stats.peakDayCents)
        assertEquals(AmountChange(1800, 4000), result.expenseChange)
        assertEquals(AmountChange(7000, 1000), result.incomeChange)
    }

    @Test
    fun zeroBaseAndEmptyPeriodsHaveNoPercentageOrFictitiousPeak() {
        val period = StatsPeriod(StatsGranularity.MONTH, 0, date("2026-03-31"))
        val empty = period.resolve(emptyList(), emptyMap())
        assertNull(empty.expenseChange.percent)
        assertNull(empty.incomeChange.percent)
        assertNull(empty.stats.peakDay)
        assertNull(empty.largestExpense)
        assertEquals(0L, empty.averageExpense)
        val result = period.resolve(listOf(
            row(1, "2026-02-04", 200), row(2, "2026-02-05", 200).copy(offsetTargetId = 1),
            row(3, "2026-03-02", 50).copy(offsetTargetId = 9)
        ), emptyMap())
        assertEquals(-50L, result.expenseChange.difference)
        assertNull(result.expenseChange.percent)
        assertNull(result.stats.peakDay)
        assertNull(result.largestExpense)
        assertEquals(2, result.previous.recordCount)
    }

    @Test
    fun peakIgnoresRefundOnlyZeroAndNegativeDaysAndTiesPickEarliest() {
        val period = StatsPeriod(StatsGranularity.MONTH, 0, date("2024-03-31"))
        val rows = listOf(
            row(1, "2024-03-01", 1200).copy(offsetTargetId = 9),
            row(2, "2024-03-02", 800),
            row(3, "2024-03-02", 800).copy(offsetTargetId = 2),
            row(4, "2024-03-03", 500),
            row(5, "2024-03-03", 2000).copy(offsetTargetId = 10)
        )
        val none = period.resolve(rows, emptyMap()).stats
        assertNull(none.peakDay)
        assertNull(none.peakDayCents)
        val peak = period.resolve(rows + listOf(
            row(6, "2024-03-15", 1500), row(7, "2024-03-09", 2000),
            row(8, "2024-03-09", 500).copy(offsetTargetId = 7)
        ), emptyMap()).stats
        assertEquals(date("2024-03-09"), peak.peakDay)
        assertEquals(1500L, peak.peakDayCents)
    }

    @Test
    fun averagesUseDisplayedCalendarDivisorAndRoundHalfCentsAwayFromZero() {
        val day = date("2024-03-01")
        val week = StatsPeriod(StatsGranularity.WEEK, 0, day)
        val month = StatsPeriod(StatsGranularity.MONTH, 0, day)
        val year = StatsPeriod(StatsGranularity.YEAR, 0, day)
        assertEquals("按整周 7 天", week.averageBasis)
        assertEquals(30L, week.average(209))
        assertEquals("按整月 31 天", month.averageBasis)
        assertEquals(1L, month.resolve(listOf(row(1, "2024-03-01", 30)), emptyMap()).averageExpense)
        assertEquals("按全年 12 个月", year.averageBasis)
        assertEquals(2L, year.average(18))
        assertEquals(-2L, year.average(-18))
    }

    @Test
    fun absenceIsNotZeroAndPrebookedRowsCannotCreateMonthToDateDeltas() {
        val period = StatsPeriod(StatsGranularity.MONTH, 0, date("2024-03-12"))
        val prior = row(1, "2024-02-06", 2500)
        val current = row(2, "2024-03-06", 1000)
        val early = period.resolve(listOf(prior, row(3, "2024-03-13", 500)), emptyMap())
        assertEquals(1, early.stats.total.recordCount)
        assertNull(early.expenseChange.difference)
        assertNull(early.balanceChange.percent)
        val first = period.resolve(listOf(current), emptyMap())
        assertNull(first.expenseChange.difference)
        assertNull(first.balanceChange.difference)
        val netZero = period.resolve(listOf(prior, current, current.copy(id = 4, offsetTargetId = 2)), emptyMap())
        assertEquals(-2500L, netZero.expenseChange.difference)
        assertEquals("-100.0", netZero.expenseChange.percent.toString())
    }

    @Test
    fun comparisonsRequireRecordsByMetricAndBalanceUsesBothDirections() {
        val period = StatsPeriod(StatsGranularity.MONTH, 0, date("2024-03-12"))
        val mixed = period.resolve(listOf(
            row(1, "2024-02-10", 1200), row(2, "2024-03-10", 500, RootType.INCOME)
        ), emptyMap())
        assertNull(mixed.expenseChange.difference)
        assertNull(mixed.incomeChange.percent)
        assertEquals(AmountChange(500, -1200), mixed.balanceChange)
        val gains = period.resolve(listOf(
            row(1, "2024-02-01", 2000, RootType.INCOME), row(2, "2024-02-02", 1200),
            row(3, "2024-03-06", 2200, RootType.INCOME), row(4, "2024-03-10", 1000)
        ), emptyMap())
        assertEquals(-200L, gains.expenseChange.difference)
        assertEquals(200L, gains.incomeChange.difference)
        assertEquals(400L, gains.balanceChange.difference)
        assertEquals("50.0", gains.balanceChange.percent.toString())
    }

    @Test
    fun merchantFoldingPreservesDisplayNameAndCategoryTiesUseNameThenId() {
        val sample = row(1, "2024-03-01", 200).copy(merchant = "Tea Shop", categoryId = 3)
        val rows = listOf(sample, sample.copy(id = 2, merchant = "ＴＥＡ　shop", categoryId = 2),
            sample.copy(id = 3, merchant = "teashop", categoryId = 1))
        val categories = (1L..3L).associateWith {
            CategoryEntity(it, RootType.EXPENSE, name = if (it == 1L) "B" else "A", iconKey = "", colorHex = 0)
        }
        val stats = LedgerMath.periodStats(rows, categories, monthly = false)
        val shop = stats.groups(RootType.EXPENSE, StatsDimension.MERCHANT).single()
        assertEquals("Tea Shop", shop.name)
        assertEquals(600L, shop.amount)
        assertEquals(listOf(2L, 3L, 1L), stats.categories.getValue(RootType.EXPENSE).map { it.categoryId })
    }

    @Test
    fun negativeNetBaseKeepsDirectionAndPercentRoundsOnce() {
        assertEquals("0.0", AmountChange(20, 20).percent.toString())
        assertEquals("-33.3", AmountChange(200, 300).percent.toString())
        assertEquals("16.7", AmountChange(350, 300).percent.toString())
        assertEquals("150.0", AmountChange(50, -100).percent.toString())
    }

    @Test
    fun originalDimensionsCarryAcrossPeriodsIncludingNullFields() {
        val refund = row(1, "2024-01-01", 500).copy(offsetTargetId = 100, personId = 5, merchant = "退款渠道")
        val attributed = StatsTransactionRow(refund, 9, "小店", null, 8, 6).attributed()
        assertEquals(refund.copy(categoryId = 9, merchant = "小店", personId = null,
            paymentAccountId = 8, platformId = 6), attributed)
        val stats = LedgerMath.periodStats(listOf(attributed), emptyMap(), false)
        val merchants = stats.groups(RootType.EXPENSE, StatsDimension.MERCHANT)
        assertEquals("小店", merchants.single().name)
        assertEquals(-500L, merchants.single().amount)
        assertEquals("未指定", stats.groups(RootType.EXPENSE, StatsDimension.PERSON).single().name)
    }

    @Test
    fun eachDimensionSortsByNetAndDrillsIntoExactlyTheContributingRows() {
        val purchase = row(1, "2024-05-01", 900).copy(merchant = " 小店 ", personId = 2, paymentAccountId = 2, platformId = 2)
        val rows = listOf(
            purchase, purchase.copy(id = 2, merchant = "小店", offsetTargetId = 1, amountCents = 300),
            row(3, "2024-05-02", 700), purchase.copy(id = 4, rootType = RootType.INCOME),
            purchase.copy(id = 5, rootType = RootType.EXCLUDED),
            row(6, "2024-05-03", 50).copy(personId = 99, paymentAccountId = 99, platformId = 99)
        )
        val stats = LedgerMath.periodStats(rows, emptyMap(), false)
        for (dimension in StatsDimension.entries.drop(1)) {
            val groups = stats.groups(RootType.EXPENSE, dimension, mapOf(2L to "目录项"))
            assertEquals(listOf(750L, 600L), groups.map { it.amount })
            assertEquals("未指定", groups.first().name)
            assertEquals(listOf(1L, 2L), groups.last().entries.map { it.id })
            assertEquals(stats.total.netExpenseCents, groups.sumOf { it.amount })
            val income = stats.groups(RootType.INCOME, dimension, mapOf(2L to "目录项")).single()
            assertEquals(4L, income.entries.single().id)
            assertEquals(900L, income.amount)
        }
    }

    @Test
    fun equalNamesStayDistinctByIdAndMerchantTiesHaveStableOrder() {
        val first = row(1, "2024-02-04", 100).copy(personId = 1, merchant = "B")
        val stats = LedgerMath.periodStats(listOf(first, first.copy(id = 2, personId = 2, merchant = "A")), emptyMap(), false)
        val people = stats.groups(RootType.EXPENSE, StatsDimension.PERSON, mapOf(1L to "小月", 2L to "小月"))
        assertEquals(2, people.size)
        assertEquals(listOf("A", "B"), stats.groups(RootType.EXPENSE, StatsDimension.MERCHANT).map { it.name })
    }
}

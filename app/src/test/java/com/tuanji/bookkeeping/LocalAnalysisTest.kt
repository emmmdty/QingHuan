package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiAnalysisPayload
import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.ai.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiPromptBuilder
import com.tuanji.bookkeeping.ai.AiSendScopes
import com.tuanji.bookkeeping.ai.AnalysisPeriod
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.ai.LargeExpense
import com.tuanji.bookkeeping.ai.LocalAnalysis
import com.tuanji.bookkeeping.ai.MonthForecast
import com.tuanji.bookkeeping.ai.PeriodWindow
import com.tuanji.bookkeeping.ai.SpendChange
import com.tuanji.bookkeeping.ai.WeekdaySpend
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.QueryFocus
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LocalAnalysisTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun ms(day: String) = LocalDate.parse(day).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun month(now: String = "2026-03-08") =
        AnalysisPeriod(PeriodWindow("三月", ms("2026-03-01"), ms("2026-04-01") - 1), ms(now), zone)

    private val categories = listOf(
        CategoryEntity(1, RootType.EXPENSE, null, "餐饮", "food", 0),
        CategoryEntity(2, RootType.EXPENSE, 1, "午饭", "food", 0),
        CategoryEntity(3, RootType.EXPENSE, null, "出行", "taxi", 0),
        CategoryEntity(4, RootType.EXPENSE, null, "购物", "shop", 0)
    )
    private fun row(day: Int, cents: Long = 1000) =
        TransactionEntity(day.toLong(), RootType.EXPENSE, cents, 2, ms("2026-03-01") + (day - 1) * 86_400_000L,
            merchant = "午间小店", note = "私密备注")
    private fun analyze(rows: List<TransactionEntity>, period: AnalysisPeriod = month()) =
        LocalAnalysis.analyze(period, rows, categories)

    @Test fun comparableNetUsesOriginalCategoryAndSignedChanges() {
        val rows = (1..7).map { row(it) } + listOf(
            row(8, 10000).copy(categoryId = 4, merchant = "商场"),
            row(4, 200).copy(id = 20, offsetTargetId = 4),
            row(9, 50000), row(1).copy(deletedAtMillis = 1), row(1).copy(rootType = RootType.EXCLUDED),
            row(2).copy(rootType = RootType.INCOME),
            row(10, 3000).copy(occurredAtMillis = ms("2026-02-01")),
            row(11, 5000).copy(occurredAtMillis = ms("2026-02-08"), categoryId = 3, merchant = "地铁"),
            row(12, 90000).copy(occurredAtMillis = ms("2026-02-09"))
        )
        val result = analyze(rows)
        assertEquals(8800L, result.deltaCents)
        assertEquals("110.0", result.percent)
        assertEquals(listOf(SpendChange("购物", 10000), SpendChange("出行", -5000), SpendChange("餐饮", 3800)), result.categoryChanges)
        assertEquals(listOf("商场", "地铁", "午间小店"), result.merchantChanges.map { it.name })
        assertEquals(listOf(1000L, 1000, 800, 1000, 1000, 1000, 11000), result.weekdays.map { it.cents })
        assertEquals(WeekdaySpend(7, 11000, 2), result.peak)
        assertEquals(LargeExpense("2026-03-08", "购物", 10000, "商场", "私密备注",
            BillLookup(month().current.first, month().current.last, false, purchaseId = 8)), result.largeExpenses.single())
        assertEquals(MonthForecast(65100, 8, 31, 8), result.forecast)
        assertTrue(result.comparisonLabel.contains("+110.0%"))
        assertEquals(result, analyze(rows.reversed()))
    }

    @Test fun emptySingleAndZeroPriorDoNotInventEvidence() {
        val empty = analyze(emptyList())
        assertNull(empty.deltaCents)
        assertTrue(empty.weekdays.isEmpty())
        assertNull(empty.forecast)
        val single = analyze(listOf(row(1)))
        assertEquals("上期无记录，暂不比较变化原因", single.comparison)
        assertNull(single.peak)
        assertTrue(single.largeExpenseNote.contains("不足 8 笔"))
        val prior = row(10).copy(occurredAtMillis = ms("2026-02-01"))
        val zero = analyze(listOf(row(1), prior, prior.copy(id = 21, offsetTargetId = prior.id)))
        assertTrue(zero.comparison.contains("为零"))
        assertNull(zero.percent)
        assertTrue(zero.categoryChanges.isEmpty())
    }

    @Test fun fullRefundAndEarlierPurchaseNeverBecomeLargeSpending() {
        val rows = (1..7).map { row(it) } + listOf(
            row(8, 100000), row(8, 100000).copy(id = 9, offsetTargetId = 8),
            row(1, 9000).copy(id = 10, offsetTargetId = 99)
        )
        val result = analyze(rows)
        assertEquals(7, result.sampleCount)
        assertTrue(result.largeExpenses.isEmpty())
        assertEquals(-2000L, result.weekdays.sumOf { it.cents })
        assertEquals(-8000L, result.weekdays.last().cents)
        assertEquals(2, result.weekdays.last().count)
        assertNull(result.forecast)
    }

    @Test fun outlierBoundaryIsStrictAndUsesFractionalQuartiles() {
        fun large(last: Long) = analyze(listOf(1L, 2, 3, 4, 5, 6, 7, last)
            .mapIndexed { i, cents -> row(i + 1, cents) }).largeExpenses
        // Q1 = 2.5, Q3 = 6.5, upper fence = 12.5 cents.
        assertTrue(large(12).isEmpty())
        assertEquals(13L, large(13).single().cents)
        assertTrue(analyze((1..8).map { row(it) }).largeExpenses.isEmpty())
    }

    @Test fun halfUpOnceForForecastAndSignedPercent() {
        val rows = (1..6).map { row(it, if (it == 1) 4 else 1) }
        assertEquals(47L, analyze(rows, month("2026-03-06")).forecast?.cents) // 9 × 31 ÷ 6 = 46.5
        assertNull(analyze(rows.take(4) + row(1)).forecast)
        assertNull(analyze(rows, month("2026-04-01")).forecast)
        val prior = row(10, 2000).copy(occurredAtMillis = ms("2026-02-01"))
        assertEquals("0.1", analyze(listOf(prior, row(1, 2001))).percent)
        assertEquals("-0.1", analyze(listOf(prior, row(1, 1999))).percent)
    }

    @Test fun calendarPredecessorClampsShortMonthAndNeverProjectsOtherWindows() {
        val now = ms("2024-03-31")
        val leap = AnalysisPeriod(PeriodWindow("本月", ms("2024-03-01"), ms("2024-04-01") - 1), now, zone)
        val prior = BillLookup(leap.current.first, leap.current.last, false).previousMonth(now, zone)!!
        assertEquals(prior.start..prior.end, leap.previous)
        assertEquals(ms("2024-03-01") - 1, leap.previous.last)
        val week = AnalysisPeriod(PeriodWindow("本周", ms("2026-03-01"), ms("2026-03-08") - 1), ms("2026-03-07"), zone)
        assertEquals(ms("2026-02-22") until ms("2026-03-01"), week.previous)
        assertNull(analyze((1..7).map { row(it) }, week).forecast)
        val noon = ms("2026-03-04") + 43_200_000L
        val today = AnalysisPeriod(PeriodWindow("今日", ms("2026-03-04"), noon), noon, zone)
        assertEquals(ms("2026-03-03") until ms("2026-03-04"), today.previous)
        val partial = AnalysisPeriod(PeriodWindow("本周", ms("2026-03-02"), noon), noon, zone)
        assertEquals(ms("2026-02-23") until ms("2026-02-26"), partial.previous)
        assertEquals(ms("2026-03-05") - 1, partial.current.last)
        assertEquals(listOf("截至3月31日", "上月截至2月29日"), leap.comparisonDates)
        val year = AnalysisPeriod(PeriodWindow("2026年", ms("2026-01-01"), ms("2027-01-01") - 1), noon, zone)
        val toDate = AnalysisPeriod(PeriodWindow("2026年至今", ms("2026-01-01"), noon), noon, zone)
        assertEquals(toDate.current, year.current)
        assertEquals(toDate.previous, year.previous)
        assertEquals(ms("2025-01-01") until ms("2025-03-05"), year.previous)
    }

    @Test fun forecastUsesElapsedDaysButRequiresFiveNetSpendingDatesAndNoFilter() {
        val period = month("2026-03-28")
        val rows = listOf(1, 4, 8, 19, 28).map { row(it, 10000) }
        val forecast = checkNotNull(analyze(rows, period).forecast)
        assertEquals(MonthForecast(55357, 5, 31, 28), forecast)
        assertTrue(forecast.explanation.contains("已过 28 天（其中 5 天有支出）"))
        assertTrue(forecast.explanation.contains("仅含已记录账单，集中大额或漏记会导致偏差，仅供参考"))
        assertNull(analyze(rows, month("2026-03-31")).forecast)
        assertNull(analyze(rows + row(9, 10000).copy(offsetTargetId = 8), period).forecast)
        assertEquals(5, analyze(rows + row(2) + row(2).copy(id = 32, offsetTargetId = 2), period).forecast?.days)
        val filtered = AnalysisPeriod(PeriodWindow("三月", ms("2026-03-01"), ms("2026-04-01") - 1),
            ms("2026-03-28"), zone, QueryFocus(categoryId = 1))
        assertNull(analyze(rows, filtered).forecast)
    }

    @Test fun repeatedAmountsNeedMoreThanDoubleAndTiesHaveStableOrder() {
        val same = (1..7).map { row(it, 500) }
        for (last in listOf(501L, 1000L)) assertTrue(analyze(same + row(8, last)).largeExpenses.isEmpty())
        assertEquals(1001L, analyze(same + row(8, 1001)).largeExpenses.single().cents)
        val rows = (1..10).map { row(it, 500).copy(merchant = if (it % 2 == 0) "cafe" else "CAFE") } +
            listOf(row(11, 9999), row(11, 9999).copy(id = 12), row(14).copy(occurredAtMillis = ms("2026-02-01")))
        val result = analyze(rows, month("2026-03-12"))
        assertEquals(listOf(12L, 11L), result.largeExpenses.map { it.lookup?.purchaseId })
        assertEquals(result, analyze(rows.reversed(), month("2026-03-12")))
        assertEquals(1, result.merchantChanges.count { it.name.equals("cafe", ignoreCase = true) })
    }

    @Test fun singlePurchaseLookupRechecksIdentityAndOnlyIncludesLinkedOffsetsInWindow() {
        val tx = row(8, 10000).copy(stableId = "original")
        val offset = row(8, 500).copy(id = 9, offsetTargetId = 8)
        val rows = (1..7).map { row(it) } + listOf(tx, offset, row(9, 20).copy(id = 10, offsetTargetId = 8))
        val item = analyze(rows).largeExpenses.single()
        val lookup = checkNotNull(item.lookup)
        assertEquals(listOf(tx, offset), lookup.matching(rows))
        assertEquals(item.cents, lookup.total(lookup.matching(rows)))
        assertTrue(lookup.matching(rows - tx + tx.copy(stableId = "other")).isEmpty())
        assertTrue(lookup.matching(rows - tx + tx.copy(deletedAtMillis = 1)).isEmpty())
        assertEquals("未知日期", WeekdaySpend(8).label)
        assertEquals("支出 0 笔，冲减 1 笔", WeekdaySpend(1, -500, 0, 1).counts)
    }

    @Test fun cardAndPromptUseSameNegativeFlatAndTinyChangeLabels() {
        val prior = row(20, 10000).copy(occurredAtMillis = ms("2026-02-01"))
        val negative = analyze(listOf(prior.copy(offsetTargetId = 19), row(1, 10000)))
        val flat = analyze(listOf(prior, row(1, 10000)))
        val tiny = analyze(listOf(prior, row(1, 10001)))
        assertTrue(negative.comparisonLabel.contains("+200.0%"))
        assertTrue(negative.comparisonNote!!.contains("绝对值"))
        assertTrue(flat.comparisonLabel.contains("持平"))
        assertTrue(tiny.comparisonLabel.contains("变化不足 0.1%"))
        for (result in listOf(negative, flat, tiny)) {
            val prompt = AiPromptBuilder.buildAnalysisSystemPrompt(
                AiAnalysisPayload("三月", emptyList(), localInsights = result), AiSendScopes())
            assertTrue(prompt.contains(result.comparisonLabel))
            assertTrue(prompt.contains("截至3月8日，上月截至2月8日"))
            result.comparisonNote?.let { assertTrue(prompt.contains(it)) }
        }
    }

    @Test fun rollingThirtyDaysAreNotAFullCalendarMonth() {
        val start = ms("2026-03-01") + 43_200_000L
        val end = ms("2026-03-31") + 43_200_000L
        val period = AnalysisPeriod(PeriodWindow("近三十天", start, end), end, zone)
        assertEquals(end - start, period.previous.last - period.previous.first)
        assertEquals(start - 1, period.previous.last)
        assertNull(analyze((1..8).map { row(it) }, period).forecast)
    }

    @Test fun oldReportsDecodeAndAnalysisTurnsStayOutOfAuthorizedHistory() {
        val old = AiDraftPayloadCodec.decodeAnalysis("""{"periodTitle":"本月","highlights":[]}""")!!
        assertNull(old.localInsights)
        assertFalse(AiPromptBuilder.buildAnalysisSystemPrompt(old, AiSendScopes()).contains("本机深度分析"))
        val report = AiAnalysisPayload("本月", emptyList(), localInsights = analyze((1..8).map { row(it) }))
        val json = Json.encodeToString(report)
        assertFalse(json.contains("私密备注"))
        assertEquals(report, AiDraftPayloadCodec.decodeAnalysis(json))
        val user = AiChatMessageEntity(role = ChatRole.USER, content = "帮我复盘本月")
        val reply = AiChatMessageEntity(role = ChatRole.ASSISTANT, content = "午间小店支出增加",
            payloadType = ChatPayloadType.ANALYSIS_REPORT, payloadJson = json)
        assertTrue(AiChatHistoryFilter.buildOnlineHistory(listOf(user, reply)).isEmpty())
    }
}

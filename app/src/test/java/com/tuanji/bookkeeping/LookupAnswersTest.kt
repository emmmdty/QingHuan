package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.ai.*
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.QueryMetric
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import com.tuanji.bookkeeping.engine.bookkeeping.QueryFocus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LookupAnswersTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val dec = LocalDate.of(2025, 12, 31)
    private fun at(day: Long) = dec.plusDays(day).atStartOfDay(zone).toInstant().toEpochMilli()
    private val categories = listOf(CategoryEntity(1, RootType.EXPENSE, null, "咖啡", "coffee", 0))
    private val lookup = BillLookup(at(0), at(3) - 1, false)
    private fun tx(id: Long, amount: Long, day: Long = 0, name: String = "甲", offset: Long? = null) =
        TransactionEntity(id, RootType.EXPENSE, amount, 1, at(day), merchant = name, platformId = 8,
            paymentAccountId = 9, stableId = "row-$id", offsetTargetId = offset)
    private fun ask(metric: QueryMetric, rows: List<TransactionEntity>) =
        lookup.answer(metric, "跨年", lookup.matching(rows), categories, zone = zone)
    private fun AiAnalysisPayload.value() = highlights.single().value
    private fun AiAnalysisPayload.detail() = highlights.single().subtext

    @Test fun persistedResetKeepsOriginalWindowIncomeAndMetricEvenWhenDrillNarrows() {
        for (metric in QueryMetric.entries) {
            val query = QueryContext("跨年", lookup.start, lookup.end, income = true, metric = metric,
                focus = QueryFocus(accountId = 9, accountName = "工资卡"))
            val source = lookup.copy(income = true, accountId = 9)
            val report = source.answer(metric, "跨年", listOf(tx(1, 1300).copy(rootType = RootType.INCOME)), categories, zone = zone)
                .copy(reset = source.resetScope(query))
            val decoded = AiMessageCodec.decodeAnalysis(Json.encodeToString(report))!!
            assertEquals(query.copy(focus = QueryFocus()), decoded.reset!!.query())
            if (metric == QueryMetric.PEAK_DAY) assertTrue(decoded.lookup!!.end < query.endMillis)
        }
    }

    @Test fun purchaseDetailsMatchPlainKeywordAcrossCategoriesWithoutHardcodedProductRules() {
        val query = QueryContext("今年", lookup.start, lookup.end, false,
            focus = QueryFocus(categoryId = 1, categoryName = "数码产品", item = "电脑"), metric = QueryMetric.DETAIL)
        val filter = BillLookup.create(query, categories, at(0))
        val rows = listOf(tx(1, 500000).copy(note = "联想笔记本电脑", categoryId = 5),
            tx(2, 600000).copy(note = "买电脑"), tx(3, 200000).copy(note = "手机"),
            tx(4, 300000, day = 4).copy(note = "电脑"),
            tx(5, 15000).copy(note = "电脑包"), tx(6, 2900).copy(note = "电脑鼠标"))
        val hits = filter.matching(rows)
        assertEquals(listOf(1L, 2L), hits.map { it.id })
        val report = filter.answer(query.metric, query.title, hits, categories)
        assertEquals(true, report.lookup?.showDetails)
        assertEquals("2 笔", report.value())
        assertEquals(false, report.detail().contains("联想"))
    }

    @Test fun latestUsesSuppliedZoneEvenAtMidnight() {
        val rows = listOf(tx(1, 100, 1))
        fun inZone(id: String) = lookup.answer(QueryMetric.LATEST, "跨年", rows, categories,
            zone = ZoneId.of(id)).detail().substringBefore(" · ")
        assertEquals("2025-12-31", inZone("UTC"))
        assertEquals("2026-01-01", inZone("Asia/Shanghai"))
    }

    @Test fun reviewFocusExcludesOppositeAndUncountedRows() {
        val income = tx(1, 50000).copy(rootType = RootType.INCOME)
        val expense = tx(2, 12000)
        val repayment = tx(3, 88888).copy(rootType = RootType.EXCLUDED)
        val filter = lookup.copy(minOriginal = 10001)
        assertFalse(filter.matchesFocus(income, income.amountCents))
        assertFalse(filter.matchesFocus(repayment, repayment.amountCents))
        assertTrue(filter.matchesFocus(expense, expense.amountCents))
        assertFalse(filter.copy(income = true).matchesFocus(expense, expense.amountCents))
    }

    @Test fun amountUsesOriginalAndOffsetsKeepTheirOwnDates() {
        val filter = lookup.copy(start = at(1), minOriginal = 10001, maxOriginal = 20000, accountId = 9, platformId = 8)
        val rows = listOf(tx(1, 15000), tx(2, 50, 1, offset = 1), tx(3, 10000, 1), tx(4, 10001, 1),
            tx(5, 20000, 1), tx(6, 20001, 1), tx(7, 10001, 1).copy(paymentAccountId = 7),
            tx(8, 10001, 1).copy(platformId = null), tx(9, 10001, 1).copy(deletedAtMillis = 5))
        val hit = filter.matching(rows)
        assertEquals(listOf(2L, 4L, 5L), hit.map { it.id })
        assertEquals(29951L, filter.total(hit))
        assertEquals("2 笔 · 冲减 1 笔", filter.report("一月", rows, null).detail())
    }

    @Test fun countAndAverageUseOriginalCountAndSignedHalfUpCents() {
        val two = listOf(tx(1, 101), tx(2, 100))
        assertEquals("¥1.01", ask(QueryMetric.AVERAGE, two).value())
        val negative = two + tx(3, 202, 1, offset = 99)
        assertEquals("-¥0.01", ask(QueryMetric.AVERAGE, negative).value())
        assertEquals("2 笔", ask(QueryMetric.COUNT, negative).value())
        assertTrue(ask(QueryMetric.COUNT, negative).detail().contains("冲减 1 笔"))
        assertEquals("暂无均值", ask(QueryMetric.AVERAGE, negative.takeLast(1)).value())
        assertEquals("¥0", ask(QueryMetric.AVERAGE, listOf(tx(1, 100), tx(2, 100, 1, offset = 1))).value())
        assertEquals("¥1.01", ask(QueryMetric.AVERAGE, two.take(1)).value())
    }

    @Test fun latestUsesTimeThenIdNeverAnOffsetAndRechecksIdentity() {
        val rows = listOf(tx(1, 700), tx(3, 300, 1, "合成门店"), tx(2, 400, 1), tx(4, 50, 2, "合成门店", 3))
        val result = ask(QueryMetric.LATEST, rows)
        assertEquals("¥2.50", result.value())
        assertTrue(result.detail().contains("2026-01-01 · 合成门店 · 咖啡"))
        val drill = result.lookup!!
        assertEquals(listOf(3L, 4L), drill.matching(rows).map { it.id })
        assertTrue(drill.matching(rows.map { it.copy(stableId = "changed") }).isEmpty())
        assertTrue(ask(QueryMetric.LATEST, rows.takeLast(1)).noMatches)
    }

    @Test fun peakDayIsPositiveAndUsesEarliestTieWithThatDaysRefunds() {
        val rows = listOf(tx(1, 500), tx(2, 100, offset = 1), tx(3, 400, 1))
        val result = ask(QueryMetric.PEAK_DAY, rows.reversed())
        assertTrue("并列" in result.detail())
        assertTrue("2025-12-31" in result.detail())
        val drill = result.lookup!!
        assertEquals(400L, drill.total(drill.matching(rows)))
        assertEquals(listOf(1L, 2L), drill.matching(rows).map { it.id })
        assertEquals("暂无峰值", ask(QueryMetric.PEAK_DAY, listOf(rows[1])).value())
    }

    @Test fun frequentUsesNamedPurchasesThenMostRecentAndDrillsExactStore() {
        val rows = listOf(tx(1, 500), tx(2, 500), tx(3, 300, 1, "甲乙"), tx(4, 400, 1, "甲乙 "),
            tx(5, 200, 2, "甲乙", 3), tx(6, 1000, 2, ""))
        val result = ask(QueryMetric.FREQUENT_MERCHANT, rows)
        assertEquals("2 笔", result.value())
        assertTrue(result.detail().contains("2 家并列"))
        assertTrue(result.detail().contains("已填商户 4 笔"))
        assertTrue(result.detail().contains("冲减 1 笔"))
        assertTrue(result.detail().startsWith("甲乙 · "))
        val drill = checkNotNull(result.lookup)
        assertEquals(listOf(3L, 4L, 5L), drill.matching(rows).map { it.id })
        assertEquals(500L, drill.total(drill.matching(rows)))
        assertTrue(ask(QueryMetric.FREQUENT_MERCHANT, rows.takeLast(1)).noMatches)
    }

    @Test fun emptyIsNeverZeroAndOldLookupDecodes() {
        for (metric in QueryMetric.entries) {
            val result = ask(metric, emptyList())
            assertEquals("没有匹配的记录", result.detail())
            assertTrue(result.noMatches)
            assertFalse(result.value().contains("0"))
        }
        val old = AiMessageCodec.decodeAnalysis(
            """{"periodTitle":"昨天","highlights":[],"lookup":{"start":0,"end":500,"income":false}}""")!!
        assertEquals(BillLookup(0, 500, false), old.lookup)
        assertTrue(old.filterLabels.isEmpty())
    }

    @Test fun recallAndClarificationNeverBecomePromptOrHistory() {
        val report = ask(QueryMetric.LATEST, listOf(tx(1, 6587, name = "私密店名"))).copy(filterLabels = listOf("秘密账户"))
        val json = Json.encodeToString(report)
        assertEquals(report, AiMessageCodec.decodeAnalysis(json))
        val prompt = AiPromptBuilder.buildAnalysisSystemPrompt(report, AiSendScopes(sendMerchants = true))
        for (text in listOf("私密", "秘密", "65.87", "row-1")) assertFalse(text in prompt)
        val user = AiChatMessageEntity(role = ChatRole.USER, content = "上次用微信付的")
        val question = user.copy(role = ChatRole.ASSISTANT, content = "秘密账户",
            payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(localQuery = true)))
        val reply = question.copy(payloadType = ChatPayloadType.ANALYSIS_REPORT, payloadJson = json)
        assertTrue(AiChatHistoryFilter.buildOnlineHistory(listOf(user, question, user.copy(content = "秘密账户"), reply)).isEmpty())
    }
}

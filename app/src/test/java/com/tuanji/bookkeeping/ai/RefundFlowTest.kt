package com.tuanji.bookkeeping.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RefundFlowTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 29)
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun candidate(
        id: Long,
        merchant: String,
        amount: Long,
        remaining: Long = amount,
        date: String = "2026-10-01",
        note: String = ""
    ) = RefundCandidate(
        id = id,
        stableId = "tx-$id",
        merchant = merchant,
        note = note,
        categoryId = 1L,
        amountCents = amount,
        occurredAtMillis = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli(),
        remainingCents = remaining,
        paymentAccountId = 5L,
        platformId = null,
        personId = null
    )

    @Test
    fun spokenRefundKeepsTheMerchantButRejectsQuestionsAndHypotheticals() {
        for (text in listOf("青松小馆那笔给我退了五元", "青松小馆给我退了五块，冲原来那笔，别记成收入")) {
            assertTrue(text, TurnPlanner.isRefundRequest(text))
            val parsed = RefundFlow.parse(text, today, now, zone.id, emptyList())
            assertEquals(text, 500L, parsed.amountCents)
            assertEquals(text, listOf("青松小馆"), parsed.tokens)
        }
        for (text in listOf("青松小馆退了五元吗？", "撤销刚才的退款", "假如退款五元", "上周一共退了多少", "没有收到退款50元", "申请退款5元", "退款还没到账")) {
            assertTrue(text, !TurnPlanner.isRefundRequest(text))
        }
    }

    @Test
    fun parsesRefundAmountKeywordsAndIgnoresAccountAndStopWords() {
        val parsed = RefundFlow.parse(
            text = "收到 AutoDL GPU 的退款 54.53 元，微信零钱通收款",
            referenceDate = today,
            referenceTimeMillis = now,
            zoneId = zone.id,
            accountNames = listOf("微信零钱通")
        )
        assertEquals(RefundKind.REFUND, parsed.kind)
        assertEquals(5_453L, parsed.amountCents)
        assertNull(parsed.date)
        assertTrue(parsed.tokens.containsAll(listOf("autodl", "gpu")))
        assertTrue(parsed.tokens.none { it in setOf("微信", "零钱通", "退款", "元", "541") })
    }

    @Test
    fun parsesReimbursementWithRelativeDate() {
        val parsed = RefundFlow.parse(
            text = "昨天公司报销差旅费 650 元到账",
            referenceDate = today,
            referenceTimeMillis = now,
            zoneId = zone.id
        )
        assertEquals(RefundKind.REIMBURSEMENT, parsed.kind)
        assertEquals(65_000L, parsed.amountCents)
        assertEquals(LocalDate.of(2026, 12, 28), parsed.date)
    }

    @Test
    fun ambiguousTokenAsksForClarificationInsteadOfGuessing() {
        val pool = listOf(
            candidate(1, "AutoDL", 10_000, date = "2026-10-01"),
            candidate(2, "AutoDL", 8_000, date = "2026-11-01")
        )
        val result = RefundFlow.match(5_453L, listOf("autodl", "gpu"), null, pool, zone)
        assertTrue(result is RefundMatchOutcome.Multiple)
        assertEquals(2, (result as RefundMatchOutcome.Multiple).candidates.size)
    }

    @Test
    fun dateNarrowsDuplicateMerchantCandidates() {
        val pool = listOf(
            candidate(1, "AutoDL", 10_000, date = "2026-10-01"),
            candidate(2, "AutoDL", 8_000, date = "2026-11-01")
        )
        val result = RefundFlow.match(5_453L, listOf("autodl"), LocalDate.of(2026, 11, 1), pool, zone)
        assertTrue(result is RefundMatchOutcome.Ready)
        assertEquals(2L, (result as RefundMatchOutcome.Ready).target.id)
    }

    @Test
    fun remainingRefundableLimitsAndEligibilityAreEnforced() {
        val pool = listOf(
            candidate(1, "AutoDL", 10_000, remaining = 4_000),
            candidate(2, "AutoDL", 20_000, remaining = 20_000)
        )
        // 多笔候选即使只有一笔余额足够也必须确认，不能自动替用户挑原单。
        val multiple = RefundFlow.match(5_453L, listOf("autodl"), null, pool, zone)
        assertTrue(multiple is RefundMatchOutcome.Multiple)
        assertEquals(2, (multiple as RefundMatchOutcome.Multiple).candidates.size)

        val notEnough = RefundFlow.match(
            5_453L,
            listOf("autodl"),
            null,
            listOf(candidate(1, "AutoDL", 10_000, remaining = 1_000)),
            zone
        )
        assertTrue(notEnough is RefundMatchOutcome.NotEnough)

        val none = RefundFlow.match(5_453L, listOf("autodl"), null, emptyList(), zone)
        assertEquals(RefundMatchOutcome.None, none)

        val missing = RefundFlow.match(5_453L, listOf("unknown"), null, pool, zone)
        assertEquals(RefundMatchOutcome.None, missing)
    }

    @Test
    fun exactAmountFallbackOnlyWhenNoKeywordProvided() {
        val pool = listOf(candidate(1, "滴滴出行", 5_453), candidate(2, "美团", 3_000))
        val result = RefundFlow.match(5_453L, emptyList(), null, pool, zone)
        assertTrue(result is RefundMatchOutcome.Ready)
        assertEquals(1L, (result as RefundMatchOutcome.Ready).target.id)
    }

    @Test
    fun parsesCandidateSelectionRepliesAndPromptRoundTrips() {
        assertEquals(1, RefundFlow.selectionIndex("1"))
        assertEquals(2, RefundFlow.selectionIndex("第二笔"))
        assertEquals(3, RefundFlow.selectionIndex("选第3个"))
        assertEquals(4, RefundFlow.selectionIndex("第四个。"))
        assertNull(RefundFlow.selectionIndex("第一笔退款"))
        assertNull(RefundFlow.selectionIndex("随便"))

        val prompt = AiRefundPromptMeta(
            amountCents = 5_453L,
            kind = "REFUND",
            parsedDate = "2026-12-29",
            paymentAccountId = 5L,
            stableIds = listOf("tx-1", "tx-2")
        )
        val encoded = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(localQuery = true, refundPrompt = prompt))
        assertEquals(prompt, AiMessageCodec.decodeTextMeta(encoded)?.refundPrompt)
    }

    @Test
    fun longerChineseMerchantTokenDoesNotMatchGenericShortMerchant() {
        val pool = listOf(
            candidate(1, "松林咖啡", 8_800, date = "2026-12-31"),
            candidate(2, "咖啡", 390, date = "2024-10-26")
        )
        val result = RefundFlow.match(2_000L, listOf("松林咖啡"), null, pool, zone)
        assertTrue(result is RefundMatchOutcome.Ready)
        assertEquals(1L, (result as RefundMatchOutcome.Ready).target.id)
    }
}

package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test
    fun refundPromptCandidateDigests_detectsStaleModificationAndStaysBackwardCompatible() = runBlocking {
        val original = candidate(1, "AutoDL", 10_000, remaining = 10_000, date = "2026-10-01", note = "GPU充值")
        val second = candidate(2, "AutoDL", 20_000, remaining = 20_000, date = "2026-11-01", note = "算力卡")
        val digest1 = RefundFlow.candidateDigest(original)
        assertNotEquals(digest1, RefundFlow.candidateDigest(original.copy(amountCents = 12_000)))
        assertNotEquals(digest1, RefundFlow.candidateDigest(original.copy(remainingCents = 8_000)))
        assertNotEquals(digest1, RefundFlow.candidateDigest(original.copy(note = "已改备注")))
        assertNotEquals(digest1, RefundFlow.candidateDigest(original.copy(merchant = "新商户")))

        // 旧版 JSON 没有 candidateDigests 时向后兼容解码为空 Map
        val legacyJson = """{"localQuery":true,"refundPrompt":{"amountCents":5453,"kind":"REFUND","stableIds":["tx-1","tx-2"]}}"""
        val decodedLegacy = AiMessageCodec.decodeTextMeta(legacyJson)?.refundPrompt
        assertEquals(emptyMap<String, String>(), decodedLegacy?.candidateDigests)

        val prompt = AiRefundPromptMeta(
            amountCents = 5_000L,
            kind = "REFUND",
            stableIds = listOf(original.stableId, second.stableId),
            candidateDigests = mapOf(
                original.stableId to RefundFlow.candidateDigest(original),
                second.stableId to RefundFlow.candidateDigest(second)
            )
        )

        // 原单在候选展示后被修改（如金额或已冲减额变动）-> 乐观锁拦截，不执行登记
        var executed = false
        val conflict = RefundFlow.handleSelectionWith(
            index = 1,
            prompt = prompt,
            nowMillis = now,
            zoneId = zone.id,
            loadCandidates = { listOf(original.copy(remainingCents = 7_000L), second) },
            execute = { _, _, _, _, _, _, _ ->
                executed = true
                error("should not execute on digest mismatch")
            }
        )
        assertFalse(executed)
        assertTrue("应提示原支出已变动并拒绝登记: ${conflict.message.content}", conflict.message.content.contains("已被修改或已有新的冲减"))

        // 原单未变动 -> 正常放行执行
        val ok = RefundFlow.handleSelectionWith(
            index = 1,
            prompt = prompt,
            nowMillis = now,
            zoneId = zone.id,
            loadCandidates = { listOf(original, second) },
            execute = { _, amountCents, target, _, _, _, _ ->
                executed = true
                HarnessBridgeOutcome(
                    AiChatMessageEntity(
                        role = ChatRole.ASSISTANT,
                        content = "已登记 ${target.stableId} 退款 $amountCents 分",
                        payloadType = ChatPayloadType.TEXT
                    )
                )
            }
        )
        assertTrue(executed)
        assertTrue(ok.message.content.contains("tx-1"))
    }

    @Test
    fun findLatestRefundPrompt_skipsInterveningNoticesAndStopsAtResetOrCompletedWrite() {
        val prompt = AiRefundPromptMeta(
            amountCents = 5_000L,
            kind = "REFUND",
            stableIds = listOf("tx-1", "tx-2")
        )
        val promptMsg = AiChatMessageEntity(
            id = 1,
            sessionId = 1,
            role = ChatRole.ASSISTANT,
            content = "找到多笔匹配的原支出",
            payloadType = ChatPayloadType.TEXT,
            payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(localQuery = true, refundPrompt = prompt))
        )
        val noticeMsg = AiChatMessageEntity(
            id = 2,
            sessionId = 1,
            role = ChatRole.ASSISTANT,
            content = "请求超时，请重试",
            payloadType = ChatPayloadType.TEXT,
            payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(retrySuggested = true))
        )
        assertEquals(prompt, RefundFlow.findLatestRefundPrompt(listOf(promptMsg, noticeMsg)))

        val resetMsg = AiChatMessageEntity(
            id = 3,
            sessionId = 1,
            role = ChatRole.ASSISTANT,
            content = "已清空上下文",
            payloadType = ChatPayloadType.TEXT,
            payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(contextReset = true))
        )
        assertNull(RefundFlow.findLatestRefundPrompt(listOf(promptMsg, resetMsg)))

        val bookedMsg = AiChatMessageEntity(
            id = 4,
            sessionId = 1,
            role = ChatRole.ASSISTANT,
            content = "已登记退款",
            payloadType = ChatPayloadType.TEXT,
            payloadJson = AiMessageCodec.encodeTextMeta(
                AiTextMessagePayload(
                    harnessReceipt = AiHarnessReceiptMeta(
                        operationId = "op-1",
                        tool = "CREATE_TRANSACTION",
                        status = "SUCCEEDED"
                    )
                )
            )
        )
        assertNull(RefundFlow.findLatestRefundPrompt(listOf(promptMsg, bookedMsg)))
    }
}

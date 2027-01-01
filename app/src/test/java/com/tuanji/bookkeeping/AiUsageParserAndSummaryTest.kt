package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.ai.AiUsageParser
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiUsageParserAndSummaryTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun openCodeGoUsage_parsesCachedReasoningAndListCostWithoutFabricating() {
        val raw = """
            {
              "prompt_tokens": 1200,
              "completion_tokens": 350,
              "total_tokens": 1550,
              "prompt_tokens_details": { "cached_tokens": 600 },
              "completion_tokens_details": { "reasoning_tokens": 180 },
              "cost": 0,
              "opencode": {
                "billing_source": "go",
                "list_cost": 0.0025,
                "tokens": { "input": 1200, "output": 350, "reasoning": 180, "cache_read": 600 }
              }
            }
        """.trimIndent()
        val usage = AiUsageParser.parseOpenAiUsage(
            usageObj = json.parseToJsonElement(raw).jsonObject,
            modelId = "hy4-flash",
            latencyMs = 1420L
        )
        assertTrue(usage.usageReported)
        assertEquals(1200, usage.safePromptTokens)
        assertEquals(600, usage.safeCachedTokens)
        assertEquals(50, usage.cacheHitPercent)
        assertEquals(350, usage.safeCompletionTokens)
        assertEquals(180, usage.safeReasoningTokens)
        assertEquals(1550, usage.safeTotalTokens)
        assertTrue(usage.hasExplicitCostEstimate)
        assertEquals("provider_list_cost", usage.costSource)
        assertEquals(0.0025 * AiUsageParser.USD_TO_CNY_REFERENCE_RATE, usage.estimatedCostYuan!!, 1e-9)

        val footer = AiUsageParser.formatCompactFooter(usage)
        assertEquals("1,550 个词元 · 缓存 50% · 参考约 ¥0.0180", footer)
    }

    @Test
    fun openAiWithoutCost_neverFabricatesFallbackPrice() {
        val raw = """
            {
              "prompt_tokens": 500,
              "completion_tokens": 100,
              "total_tokens": 600
            }
        """.trimIndent()
        val usage = AiUsageParser.parseOpenAiUsage(
            usageObj = json.parseToJsonElement(raw).jsonObject,
            modelId = "gpt-4o-mini",
            latencyMs = 900L
        )
        assertTrue(usage.usageReported)
        assertFalse(usage.hasExplicitCostEstimate)
        assertNull(usage.estimatedCostYuan)
        assertNull(usage.providerCostUsd)
        val footer = AiUsageParser.formatCompactFooter(usage)
        assertFalse(footer.contains("¥"))
        assertTrue(footer.startsWith("600 个词元"))
    }

    @Test
    fun anthropicUsage_parsesCacheReadAndNeverFabricatesCost() {
        val raw = """
            {
              "input_tokens": 400,
              "cache_read_input_tokens": 600,
              "cache_creation_input_tokens": 0,
              "output_tokens": 200
            }
        """.trimIndent()
        val usage = AiUsageParser.parseAnthropicUsage(
            usageObj = json.parseToJsonElement(raw).jsonObject,
            modelId = "claude-3-5-sonnet",
            latencyMs = 1100L
        )
        assertTrue(usage.usageReported)
        assertEquals(1000, usage.safePromptTokens)
        assertEquals(600, usage.safeCachedTokens)
        assertEquals(60, usage.cacheHitPercent)
        assertEquals(200, usage.safeCompletionTokens)
        assertEquals(1200, usage.safeTotalTokens)
        assertFalse(usage.hasExplicitCostEstimate)
    }

    @Test
    fun missingOrCorruptUsage_degradesSafelyWithoutCrash() {
        val missing = AiUsageParser.parseOpenAiUsage(null, modelId = "custom", latencyMs = 850L)
        assertFalse(missing.usageReported)
        assertEquals("服务商未返回用量", AiUsageParser.formatCompactFooter(missing))

        val corrupt = """
            {
              "prompt_tokens": -50,
              "completion_tokens": "NaN",
              "total_tokens": -10,
              "prompt_tokens_details": { "cached_tokens": 999 },
              "cost": -3.5
            }
        """.trimIndent()
        val parsed = AiUsageParser.parseOpenAiUsage(
            usageObj = json.parseToJsonElement(corrupt).jsonObject,
            modelId = "broken",
            latencyMs = -100L
        )
        assertFalse(parsed.usageReported)
        assertEquals(0, parsed.safePromptTokens)
        assertEquals(0, parsed.safeCachedTokens)
        assertEquals(0, parsed.safeCompletionTokens)
        assertEquals(0, parsed.safeTotalTokens)
        assertFalse(parsed.hasExplicitCostEstimate)
        assertEquals(0L, parsed.latencyMs)
    }

    @Test
    fun sessionSummary_aggregatesDraftAnalysisAndTextMessages() {
        val u1 = AiUsageMetrics(
            promptTokens = 400,
            cachedTokens = 100,
            completionTokens = 80,
            totalTokens = 480,
            estimatedCostYuan = 0.0072,
            providerCostUsd = 0.001,
            costSource = "provider_list_cost",
            usageReported = true,
            modelId = "hy4-flash",
            latencyMs = 1000L
        )
        val u2 = AiUsageMetrics(
            promptTokens = 600,
            cachedTokens = 300,
            completionTokens = 120,
            reasoningTokens = 40,
            totalTokens = 720,
            usageReported = true,
            modelId = "hy4-flash",
            latencyMs = 1500L
        )
        val u3 = AiUsageMetrics(usageReported = false, modelId = "custom", latencyMs = 500L)

        val messages = listOf(
            AiChatMessageEntity(
                id = 1,
                sessionId = 10,
                role = ChatRole.USER,
                content = "午餐28",
                payloadType = ChatPayloadType.TEXT
            ),
            AiChatMessageEntity(
                id = 2,
                sessionId = 10,
                role = ChatRole.ASSISTANT,
                content = "已入账",
                payloadType = ChatPayloadType.DRAFT_TRANSACTIONS,
                payloadJson = AiDraftPayloadCodec.encode(AiDraftPayload(emptyList(), usage = u1))
            ),
            AiChatMessageEntity(
                id = 3,
                sessionId = 10,
                role = ChatRole.ASSISTANT,
                content = "纯文本回复",
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(usage = u2))
            ),
            AiChatMessageEntity(
                id = 4,
                sessionId = 10,
                role = ChatRole.ASSISTANT,
                content = "未返回用量回复",
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(usage = u3))
            )
        )
        val summary = AiUsageParser.summarizeSessionUsage(messages)
        assertEquals(3, summary.callCount)
        assertEquals(2, summary.reportedCallCount)
        assertEquals(1000, summary.promptTokens)
        assertEquals(400, summary.cachedTokens)
        assertEquals(40, summary.cacheHitPercent)
        assertEquals(200, summary.completionTokens)
        assertEquals(40, summary.reasoningTokens)
        assertEquals(1200, summary.totalTokens)
        assertEquals(1, summary.explicitCostCallCount)
        assertEquals(0.0072, summary.estimatedCostYuan, 1e-9)
        assertEquals(listOf("hy4-flash", "custom"), summary.models)
        assertEquals(1200, summary.totalTokens)
    }

    @Test
    fun malformedFieldsAreSkippedAndOpenCodeCountersSurvive() {
        val raw = """{"prompt_tokens":{},"completion_tokens":[],"total_tokens":1e100,"cost":1e308,
            "opencode":{"tokens":{"input":22,"cache_read":98,"output":60,"reasoning":31}}}"""
        val usage = AiUsageParser.parseOpenAiUsage(json.parseToJsonElement(raw).jsonObject)
        assertEquals(180, usage.safeTotalTokens)
        assertEquals(98, usage.safeCachedTokens)
        assertEquals(31, usage.safeReasoningTokens)
        assertFalse(usage.hasExplicitCostEstimate)
        assertNull(usage.estimatedCostYuan)
    }

    @Test
    fun extremeTokenSumsAndCachePercentDoNotWrap() {
        val raw = """{"input_tokens":1500000000,"cache_read_input_tokens":1500000000,"output_tokens":100}"""
        val usage = AiUsageParser.parseAnthropicUsage(json.parseToJsonElement(raw).jsonObject)
        assertEquals(Int.MAX_VALUE, usage.safeTotalTokens)
        assertEquals(50, AiUsageMetrics(promptTokens = 100000000, cachedTokens = 50000000).cacheHitPercent)
        val message = AiChatMessageEntity(sessionId = 1, role = ChatRole.ASSISTANT, content = "ok",
            payloadType = ChatPayloadType.TEXT, payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(usage = usage)))
        assertEquals(Int.MAX_VALUE, AiUsageParser.summarizeSessionUsage(listOf(message, message)).totalTokens)
    }

    @Test
    fun chatWithoutDraftArrayIsReadOnly() {
        val response = com.tuanji.bookkeeping.ai.AiProtocolCodec.parseStructured(
            """{"action":"chat","reply":"请在原账单修改金额"}"""
        )!!
        assertEquals("chat", response.action)
        assertTrue(response.drafts.isEmpty())
    }
}

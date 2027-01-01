package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.domain.plusTokens
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

data class AiSessionUsageSummary(
    val callCount: Int = 0,
    val reportedCallCount: Int = 0,
    val promptTokens: Int = 0,
    val cachedTokens: Int = 0,
    val completionTokens: Int = 0,
    val reasoningTokens: Int = 0,
    val totalTokens: Int = 0,
    val estimatedCostYuan: Double = 0.0,
    val explicitCostCallCount: Int = 0,
    val totalLatencyMs: Long = 0L,
    val models: List<String> = emptyList()
) {
    val cacheHitPercent: Int
        get() = if (promptTokens > 0) ((cachedTokens * 100L) / promptTokens).toInt().coerceIn(0, 100) else 0
}

/**
 * 统一解析并汇总 OpenAI / OpenCode Go / Anthropic 协议的 Token 用量与参考费用。
 *
 * 设计原则：
 * - 缺失、负数、NaN/Infinity 等异常字段均安全降级，不崩溃也不展示误导数字。
 * - 仅在服务商明确返回 `opencode.list_cost` 或 `cost > 0` 时展示「参考估算」，
 *   不再用硬编码单价伪造费用，避免误导用户以为这是真实账单扣费。
 */
object AiUsageParser {
    const val USD_TO_CNY_REFERENCE_RATE = 7.2
    const val DISCLAIMER_TEXT =
        "Token 数量取自模型服务商当次接口返回；参考费用仅在服务商返回参考金额时按 1 USD ≈ 7.2 CNY 换算，不代表实际账单扣费，请以服务商控制台结算为准。"

    fun parseOpenAiUsage(
        usageObj: JsonObject?,
        modelId: String = "",
        latencyMs: Long = 0L
    ): AiUsageMetrics {
        val safeLatency = latencyMs.coerceAtLeast(0L)
        if (usageObj == null) {
            return AiUsageMetrics(
                modelId = modelId.trim(),
                latencyMs = safeLatency,
                usageReported = false
            )
        }
        val openCodeObj = usageObj["opencode"] as? JsonObject
        val openCodeTokens = openCodeObj?.get("tokens") as? JsonObject

        // OpenCode Go 的 input 不含命中缓存，标准 prompt_tokens 已含缓存，不重复相加。
        val openCodePrompt = listOf("input", "cache_read", "cache_write_5m", "cache_write_1h")
            .fold(0) { sum, field -> sum.plusTokens(nonNegativeInt(openCodeTokens?.get(field)) ?: 0) }
        val prompt = nonNegativeInt(usageObj["prompt_tokens"]) ?: openCodePrompt
        val completion = nonNegativeInt(usageObj["completion_tokens"])
            ?: nonNegativeInt(openCodeTokens?.get("output"))
            ?: 0
        val rawTotal = nonNegativeInt(usageObj["total_tokens"])
        val total = (rawTotal ?: 0).coerceAtLeast(prompt.plusTokens(completion))

        val promptDetails = usageObj["prompt_tokens_details"] as? JsonObject
        val rawCached = nonNegativeInt(promptDetails?.get("cached_tokens"))
            ?: nonNegativeInt(usageObj["prompt_cache_hit_tokens"])
            ?: nonNegativeInt(usageObj["cached_tokens"])
            ?: nonNegativeInt(openCodeTokens?.get("cache_read"))
            ?: 0
        val cached = rawCached.coerceIn(0, prompt)

        val completionDetails = usageObj["completion_tokens_details"] as? JsonObject
        val reasoning = nonNegativeInt(completionDetails?.get("reasoning_tokens"))
            ?: nonNegativeInt(usageObj["reasoning_tokens"])
            ?: nonNegativeInt(openCodeTokens?.get("reasoning"))
            ?: 0

        val listCostUsd = positiveFiniteDouble(openCodeObj?.get("list_cost"))
        val directCostUsd = positiveFiniteDouble(usageObj["cost"])
        val (providerCostUsd, costSource) = when {
            listCostUsd != null -> listCostUsd to "provider_list_cost"
            directCostUsd != null -> directCostUsd to "provider_cost"
            else -> null to ""
        }
        val estimatedYuan = providerCostUsd?.let { it * USD_TO_CNY_REFERENCE_RATE }
        val reported = total > 0 || prompt > 0 || completion > 0 || reasoning > 0

        return AiUsageMetrics(
            promptTokens = prompt,
            cachedTokens = cached,
            completionTokens = completion,
            reasoningTokens = reasoning,
            totalTokens = total,
            estimatedCostYuan = estimatedYuan,
            providerCostUsd = providerCostUsd,
            costSource = costSource,
            usageReported = reported,
            modelId = modelId.trim(),
            latencyMs = safeLatency
        )
    }

    fun parseAnthropicUsage(
        usageObj: JsonObject?,
        modelId: String = "",
        latencyMs: Long = 0L
    ): AiUsageMetrics {
        val safeLatency = latencyMs.coerceAtLeast(0L)
        if (usageObj == null) {
            return AiUsageMetrics(
                modelId = modelId.trim(),
                latencyMs = safeLatency,
                usageReported = false
            )
        }
        val input = nonNegativeInt(usageObj["input_tokens"]) ?: 0
        val cacheRead = nonNegativeInt(usageObj["cache_read_input_tokens"]) ?: 0
        val cacheCreate = nonNegativeInt(usageObj["cache_creation_input_tokens"]) ?: 0
        val output = nonNegativeInt(usageObj["output_tokens"]) ?: 0
        val prompt = input.plusTokens(cacheRead).plusTokens(cacheCreate)
        val total = prompt.plusTokens(output)
        val directCostUsd = positiveFiniteDouble(usageObj["cost"])
        val estimatedYuan = directCostUsd?.let { it * USD_TO_CNY_REFERENCE_RATE }
        val reported = total > 0

        return AiUsageMetrics(
            promptTokens = prompt,
            cachedTokens = cacheRead.coerceIn(0, prompt),
            completionTokens = output,
            reasoningTokens = 0,
            totalTokens = total,
            estimatedCostYuan = estimatedYuan,
            providerCostUsd = directCostUsd,
            costSource = if (directCostUsd != null) "provider_cost" else "",
            usageReported = reported,
            modelId = modelId.trim(),
            latencyMs = safeLatency
        )
    }

    fun extractMessageUsage(message: AiChatMessageEntity): AiUsageMetrics? {
        if (message.role != ChatRole.ASSISTANT || message.payloadJson.isNullOrBlank()) return null
        return when (message.payloadType) {
            ChatPayloadType.DRAFT_TRANSACTIONS -> AiDraftPayloadCodec.decode(message.payloadJson)?.usage
            ChatPayloadType.ANALYSIS_REPORT -> AiMessageCodec.decodeAnalysis(message.payloadJson)?.usage
            ChatPayloadType.TEXT -> AiMessageCodec.decodeTextMeta(message.payloadJson)?.usage
        }
    }

    fun summarizeSessionUsage(messages: List<AiChatMessageEntity>): AiSessionUsageSummary =
        summarize(messages.mapNotNull(::extractMessageUsage))

    fun summarize(usages: List<AiUsageMetrics>): AiSessionUsageSummary {
        var callCount = 0
        var reportedCallCount = 0
        var prompt = 0
        var cached = 0
        var completion = 0
        var reasoning = 0
        var total = 0
        var estYuan = 0.0
        var explicitCostCalls = 0
        var latency = 0L
        val models = linkedSetOf<String>()

        for (u in usages) {
            callCount++
            latency += u.latencyMs.coerceIn(0L, Long.MAX_VALUE - latency)
            if (u.modelId.isNotBlank()) models += u.modelId
            if (u.usageReported && u.safeTotalTokens > 0) {
                reportedCallCount++
                prompt = prompt.plusTokens(u.safePromptTokens)
                cached = cached.plusTokens(u.safeCachedTokens)
                completion = completion.plusTokens(u.safeCompletionTokens)
                reasoning = reasoning.plusTokens(u.safeReasoningTokens)
                total = total.plusTokens(u.safeTotalTokens)
            }
            if (u.hasExplicitCostEstimate) {
                explicitCostCalls++
                estYuan = (estYuan + (u.estimatedCostYuan ?: 0.0)).coerceAtMost(Double.MAX_VALUE)
            }
        }
        return AiSessionUsageSummary(
            callCount = callCount,
            reportedCallCount = reportedCallCount,
            promptTokens = prompt,
            cachedTokens = cached,
            completionTokens = completion,
            reasoningTokens = reasoning,
            totalTokens = total,
            estimatedCostYuan = estYuan,
            explicitCostCallCount = explicitCostCalls,
            totalLatencyMs = latency,
            models = models.toList()
        )
    }

    fun formatCompactFooter(usage: AiUsageMetrics): String {
        val parts = mutableListOf<String>()
        if (!usage.usageReported || usage.safeTotalTokens == 0) {
            parts += "服务商未返回用量"
        } else {
            parts += String.format(Locale.US, "%,d 个词元", usage.safeTotalTokens)
            if (usage.safeCachedTokens > 0) parts += "缓存 ${usage.cacheHitPercent}%"
        }
        if (usage.hasExplicitCostEstimate) {
            val yuan = usage.estimatedCostYuan ?: 0.0
            parts += if (yuan < 0.0001) "参考 <¥0.0001" else String.format(Locale.US, "参考约 ¥%.4f", yuan)
        }
        return parts.joinToString(" · ")
    }

    private fun nonNegativeInt(el: kotlinx.serialization.json.JsonElement?): Int? {
        val raw = (el as? JsonPrimitive)?.contentOrNull?.trim() ?: return null
        return raw.toIntOrNull()?.takeIf { it >= 0 }
    }

    private fun positiveFiniteDouble(el: kotlinx.serialization.json.JsonElement?): Double? {
        val raw = (el as? JsonPrimitive)?.contentOrNull?.trim() ?: return null
        val parsed = raw.toDoubleOrNull() ?: return null
        return parsed.takeIf { it.isFinite() && it > 0.0 && (it * USD_TO_CNY_REFERENCE_RATE).isFinite() }
    }
}

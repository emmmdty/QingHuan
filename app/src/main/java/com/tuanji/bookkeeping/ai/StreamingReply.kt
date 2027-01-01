package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.data.model.AiProtocol
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.BufferedReader

internal const val THINKING_LIMIT_ERROR =
    "模型思考过程占满了输出长度，未生成正文回复；请调低「思考强度」或改用更轻量的模型"
internal const val STREAM_TOO_LARGE_ERROR = "回复内容过长，已停止接收"
internal const val MAX_FALLBACK_BODY_CHARS = 2_000_000

private const val MAX_SSE_EVENT_CHARS = 512_000
private const val MAX_STREAM_TEXT_CHARS = 200_000

private val PRESERVE_POSITIVE_USAGE_KEYS = setOf(
    "input_tokens",
    "cache_read_input_tokens",
    "cache_creation_input_tokens",
    "prompt_tokens",
    "prompt_cache_hit_tokens",
    "cached_tokens",
    "input",
    "cache_read",
    "cache_write_5m",
    "cache_write_1h"
)

private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonElement.positiveLongOrNull(): Long? =
    (this as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull()?.takeIf { it > 0L }

private fun JsonElement.isZeroNumber(): Boolean =
    (this as? JsonPrimitive)?.contentOrNull?.trim()?.toDoubleOrNull() == 0.0

private fun hasErrorField(el: JsonElement?): Boolean = when (el) {
    null, is JsonNull -> false
    is JsonPrimitive -> {
        val content = el.contentOrNull
        !content.isNullOrBlank() && !(!el.isString && content == "false")
    }
    else -> true
}

private fun mergeUsage(
    target: MutableMap<String, JsonElement>,
    incoming: JsonObject
) {
    for ((key, value) in incoming) {
        if (value is JsonNull) continue
        val existing = target[key]
        if (value is JsonObject && existing is JsonObject) {
            val nested = existing.toMutableMap()
            mergeUsage(nested, value)
            target[key] = JsonObject(nested)
            continue
        }
        if (key in PRESERVE_POSITIVE_USAGE_KEYS && existing?.positiveLongOrNull() != null && value.isZeroNumber()) {
            continue
        }
        target[key] = value
    }
}

internal fun readBoundedText(
    reader: BufferedReader,
    maxChars: Int,
    checkCancelled: () -> Unit = {}
): String {
    val sb = StringBuilder()
    val buf = CharArray(4096)
    while (true) {
        checkCancelled()
        val n = reader.read(buf)
        if (n < 0) break
        if (sb.length + n > maxChars) error(STREAM_TOO_LARGE_ERROR)
        sb.append(buf, 0, n)
    }
    return sb.toString()
}

/** 按 SSE 空行分帧。只有协议结束标记能确认正文完整，提前断流不能保存临时回复。 */
internal fun readStreamingReply(
    reader: BufferedReader,
    protocol: AiProtocol,
    parseBody: (String) -> Pair<String, AiUsageMetrics>,
    checkCancelled: () -> Unit = {},
    onReasoning: (() -> Unit)? = null,
    onDelta: (String) -> Unit
): Pair<String, AiUsageMetrics> {
    val interrupted = "回复中断，请稍后重试"
    val text = StringBuilder()
    val usage = mutableMapOf<String, JsonElement>()
    var event = ""
    val data = mutableListOf<String>()
    var eventChars = 0
    var sawReasoning = false
    var notifiedReasoning = false
    var hitLengthLimit = false

    fun markReasoning() {
        sawReasoning = true
        if (!notifiedReasoning) {
            notifiedReasoning = true
            onReasoning?.invoke()
        }
    }

    checkCancelled()
    // 部分兼容服务忽略 stream，甚至仍标为 event-stream。按首行识别普通响应。
    var line = reader.readLine()?.removePrefix("\uFEFF")
    checkCancelled()
    while (line != null && line.isBlank()) {
        line = reader.readLine()
        checkCancelled()
    }
    if (line?.trimStart()?.startsWith("{") == true) {
        if (line.length > MAX_FALLBACK_BODY_CHARS) error(STREAM_TOO_LARGE_ERROR)
        val rest = readBoundedText(reader, MAX_FALLBACK_BODY_CHARS - line.length, checkCancelled)
        val parsed = parseBody(line + "\n" + rest)
        checkCancelled()
        onDelta(parsed.first)
        return parsed
    }

    fun processEvent(name: String, payload: String, atEof: Boolean): Boolean {
        if (name == "error") error(interrupted)
        if (payload.trim() == "[DONE]") return true
        if (protocol == AiProtocol.ANTHROPIC_COMPATIBLE && name == "message_stop" && payload.isBlank()) {
            return true
        }
        if (payload.isBlank()) {
            if (atEof) error(interrupted)
            return false
        }
        val root = try {
            Json.parseToJsonElement(payload) as? JsonObject ?: error(interrupted)
        } catch (_: SerializationException) {
            error(interrupted)
        }
        val type = root.string("type") ?: name
        if (hasErrorField(root["error"]) || type == "error") error(interrupted)
        if (atEof) {
            // 未带尾随空行的 EOF 仅接受协议显式结束帧，绝不把截断的正文帧当成完整回复。
            if (protocol == AiProtocol.ANTHROPIC_COMPATIBLE && type == "message_stop") return true
            error(interrupted)
        }
        (root["usage"] as? JsonObject)?.let { mergeUsage(usage, it) }
        val delta = root["delta"] as? JsonObject
        val piece = when (protocol) {
            AiProtocol.OPENAI_COMPATIBLE -> {
                val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                val choiceDelta = choice?.get("delta") as? JsonObject
                if (!choiceDelta?.string("reasoning_content").isNullOrBlank() ||
                    !choiceDelta?.string("reasoning").isNullOrBlank()
                ) {
                    markReasoning()
                }
                when (choice?.string("finish_reason")) {
                    "content_filter", "error" -> error(interrupted)
                    "length" -> hitLengthLimit = true
                }
                choiceDelta?.string("content")
            }
            AiProtocol.ANTHROPIC_COMPATIBLE -> when (type) {
                "message_start" -> {
                    val message = root["message"] as? JsonObject
                    (message?.get("usage") as? JsonObject)?.let { mergeUsage(usage, it) }
                    null
                }
                "content_block_start" -> {
                    val block = root["content_block"] as? JsonObject
                    if (block?.string("type") == "thinking") markReasoning()
                    block?.takeIf { it.string("type") == "text" }?.string("text")
                }
                "content_block_delta" -> {
                    if (delta?.string("type") == "thinking_delta" && !delta.string("thinking").isNullOrEmpty()) {
                        markReasoning()
                    }
                    delta?.takeIf { it.string("type") == "text_delta" }?.string("text")
                }
                "message_delta" -> {
                    if (delta?.string("stop_reason") == "max_tokens") hitLengthLimit = true
                    null
                }
                "message_stop" -> return true
                else -> null
            }
        }
        if (!piece.isNullOrEmpty()) {
            if (text.length + piece.length > MAX_STREAM_TEXT_CHARS) error(STREAM_TOO_LARGE_ERROR)
            text.append(piece)
            checkCancelled()
            onDelta(piece)
        }
        if (hitLengthLimit) {
            if (text.isNotBlank()) error(interrupted)
            if (sawReasoning) error(THINKING_LIMIT_ERROR)
        }
        return false
    }

    while (true) {
        checkCancelled()
        val field = line
        if (field == null) {
            val payload = data.joinToString("\n")
            if (data.isNotEmpty() || event.isNotEmpty()) {
                if (processEvent(event, payload, atEof = true)) break
            }
            if (hitLengthLimit && text.isBlank() && sawReasoning) error(THINKING_LIMIT_ERROR)
            error(interrupted)
        }
        if (field.isNotEmpty()) {
            val value = field.substringAfter(':', "").removePrefix(" ")
            when (field.substringBefore(':')) {
                "event" -> event = value
                "data" -> {
                    eventChars += value.length
                    if (eventChars > MAX_SSE_EVENT_CHARS) error(STREAM_TOO_LARGE_ERROR)
                    data.add(value)
                }
            }
        } else {
            val payload = data.joinToString("\n")
            data.clear()
            eventChars = 0
            val name = event
            event = ""
            if (processEvent(name, payload, atEof = false)) break
        }
        line = reader.readLine()
    }
    val metrics = when (protocol) {
        AiProtocol.OPENAI_COMPATIBLE -> AiUsageParser.parseOpenAiUsage(JsonObject(usage))
        AiProtocol.ANTHROPIC_COMPATIBLE -> AiUsageParser.parseAnthropicUsage(JsonObject(usage))
    }
    if (hitLengthLimit) {
        if (text.isBlank() && (sawReasoning || metrics.safeReasoningTokens > 0)) {
            error(THINKING_LIMIT_ERROR)
        }
        error(interrupted)
    }
    check(text.isNotBlank()) { "模型未返回有效文本内容，请稍后重试" }
    return text.toString() to metrics
}

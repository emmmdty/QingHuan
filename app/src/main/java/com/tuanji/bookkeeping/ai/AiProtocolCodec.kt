package com.tuanji.bookkeeping.ai

import kotlinx.serialization.json.Json

/**
 * AI 返回文本的宽松 JSON 解析：模型常在 JSON 前后带解释文字或代码围栏，
 * 这里截取首个 `{` 到末个 `}` 再反序列化。纯 JVM 逻辑，便于单测覆盖。
 */
object AiProtocolCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseStructured(raw: String): AiStructuredResponse? {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val slice = trimmed.substring(start, end + 1)
        return runCatching { json.decodeFromString<AiStructuredResponse>(slice) }.getOrNull()
    }
}

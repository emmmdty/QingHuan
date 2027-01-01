package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.chatPayloadJson
import kotlinx.serialization.encodeToString

object AiMessageCodec {
    fun decodeAnalysis(raw: String?): AiAnalysisPayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching { chatPayloadJson.decodeFromString<AiAnalysisPayload>(raw) }.getOrNull()
    }

    fun decodeTextMeta(raw: String?): AiTextMessagePayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching { chatPayloadJson.decodeFromString<AiTextMessagePayload>(raw) }.getOrNull()
    }

    fun encodeTextMeta(payload: AiTextMessagePayload): String = chatPayloadJson.encodeToString(payload)
}

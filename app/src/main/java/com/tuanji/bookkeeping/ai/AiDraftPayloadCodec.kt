package com.tuanji.bookkeeping.ai

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** AI 草稿卡片的 JSON 编解码与更新，集中处理损坏/空载荷，避免 ViewModel 与界面重复解析。 */
object AiDraftPayloadCodec {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    fun decode(raw: String?): AiDraftPayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<AiDraftPayload>(raw) }.getOrNull()
    }

    fun decodeAnalysis(raw: String?): AiAnalysisPayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<AiAnalysisPayload>(raw) }.getOrNull()
    }

    fun decodeTextMeta(raw: String?): AiTextMessagePayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<AiTextMessagePayload>(raw) }.getOrNull()
    }

    fun encodeTextMeta(payload: AiTextMessagePayload): String = json.encodeToString(payload)

    fun encode(payload: AiDraftPayload): String = json.encodeToString(payload)

    fun encodeDrafts(drafts: List<AiTransactionDraft>): String = encode(AiDraftPayload(drafts))

    fun findDraft(raw: String?, draftId: String): AiTransactionDraft? =
        decode(raw)?.drafts?.firstOrNull { it.draftId == draftId }

    fun containsDraft(raw: String?, draftId: String): Boolean = findDraft(raw, draftId) != null
}

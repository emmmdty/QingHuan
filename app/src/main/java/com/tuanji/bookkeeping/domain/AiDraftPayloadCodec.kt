package com.tuanji.bookkeeping.domain

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal val chatPayloadJson = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

/** AI 草稿卡片的 JSON 编解码与更新，集中处理损坏/空载荷，避免 ViewModel 与界面重复解析。 */
object AiDraftPayloadCodec {
    fun decode(raw: String?): AiDraftPayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching { chatPayloadJson.decodeFromString<AiDraftPayload>(raw) }.getOrNull()
    }

    fun encode(payload: AiDraftPayload): String = chatPayloadJson.encodeToString(payload)

    fun encodeDrafts(drafts: List<AiTransactionDraft>): String = encode(AiDraftPayload(drafts))

    fun findDraft(raw: String?, draftId: String): AiTransactionDraft? =
        decode(raw)?.drafts?.firstOrNull { it.draftId == draftId }

    fun containsDraft(raw: String?, draftId: String): Boolean = findDraft(raw, draftId) != null
}

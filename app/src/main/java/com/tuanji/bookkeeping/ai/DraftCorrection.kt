package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.domain.FormatUtils
import java.time.LocalDate

/** 仅生成修改预览。保留原卡片身份与版本，用户核对后才走原编辑入口。 */
internal sealed interface DraftCorrection {
    data class Preview(val message: AiChatMessageEntity, val proposed: AiTransactionDraft) : DraftCorrection
    data class Clarify(val hint: String) : DraftCorrection

    companion object {
        private val correction = Regex(
            """(?:把)?(?:刚才的?|上次的?)?(.{1,24}?)(?:的金额|的日期)?(?:改成|改为|其实是|应该是|是)(昨天|前天|今天|[0-9]+(?:[.][0-9]{1,2})?元?)的?[。！!]?"""
        )
        private val ordinal = Regex("""第([一二三四五六七八九十]|[0-9]{1,3})笔""")
        private val ordinalNames = "一二三四五六七八九十"

        fun resolve(text: String, session: Long?, last: AiChatMessageEntity?, today: LocalDate): DraftCorrection? {
            if (com.tuanji.bookkeeping.engine.bookkeeping.DialogueEngine.noWriteReply(text) != null ||
                Regex("以后|今后|记住|别记|不要记|不用记|不要改|别改").containsMatchIn(text)) return null
            val match = correction.matchEntire(text.trim()) ?: return null
            val (key, value) = match.destructured
            val index = ordinal.matchEntire(key)?.groupValues?.get(1)?.let {
                it.toIntOrNull()?.minus(1) ?: ordinalNames.indexOf(it)
            }
            if (index == null && listOf("改成", "改为", "其实是", "应该是").none(text::contains) &&
                value !in listOf("昨天", "前天", "今天")) return null
            if (last == null || last.sessionId != session || last.role != ChatRole.ASSISTANT ||
                last.payloadType != ChatPayloadType.DRAFT_TRANSACTIONS) {
                return Clarify("没有找到上一次记账卡片，请点原账单修改。")
            }
            val drafts = AiDraftPayloadCodec.decode(last.payloadJson)?.drafts.orEmpty()
            val candidate = if (index != null) drafts.getOrNull(index) else drafts.singleOrNull { draft ->
                key.length >= 2 && (draft.merchant.contains(key) || draft.categoryName.contains(key) ||
                    draft.note.contains(key) || key == "这笔")
            }
            if (candidate == null || candidate.cancelled) return Clarify("无法确定是哪一笔，请说“第二笔改成28”，或点对应账单修改。")
            val updated = when (value) {
                "昨天", "前天", "今天" -> candidate.copy(occurredDate = today.minusDays(
                    when (value) { "昨天" -> 1L; "前天" -> 2L; else -> 0L }
                ).toString())
                else -> {
                    val cents = FormatUtils.parseYuanToCents(value.removeSuffix("元"))
                    if (cents == null || cents <= 0L) return Clarify("请确认修改后的金额。")
                    candidate.copy(amountYuan = cents / 100.0)
                }
            }
            return Preview(last, updated)
        }
    }
}

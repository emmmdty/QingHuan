package com.tuanji.bookkeeping.ui.components

import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState

/**
 * 纯逻辑：从给定消息列表中挑出当前会话的消息；无会话时返回空列表。
 * 数据层已按 sessionId 限定来源，这里仍可供 ViewModel 的防御性过滤与 JVM 单测复用。
 */
fun selectMessagesForSession(
    messages: List<AiChatMessageEntity>,
    sessionId: Long?
): List<AiChatMessageEntity> =
    if (sessionId == null) emptyList() else messages.filter { it.sessionId == sessionId }

/**
 * 纯逻辑：多轮对话上下文只在同一会话且账本纪元未变时有效；
 * 切换会话、恢复备份/快照（纪元变化）或锁定清空后都从空状态重新开始（A09/T07）。
 */
fun validConversationState(
    state: ConversationState?,
    sessionId: Long,
    ledgerEpoch: Long
): ConversationState = (state ?: ConversationState()).forSession(sessionId, ledgerEpoch)

/**
 * 纯逻辑：在线请求思考期间用户可能已确认入账同一草稿；
 * 新返回的上下文若仍把同一 draftId 标为未入账，须保留已入账标记，避免旧轮次覆盖（A09/H4）。
 */
fun mergeConversationStateAfterTurn(
    current: ConversationState?,
    incoming: ConversationState,
    sessionId: Long,
    ledgerEpoch: Long
): ConversationState {
    val merged = incoming.copy(sessionId = sessionId, ledgerEpoch = ledgerEpoch)
    if (current == null || current.sessionId != sessionId || current.ledgerEpoch != ledgerEpoch) return merged
    val currentActive = current.activeDraft
    val incomingActive = merged.activeDraft
    if (currentActive != null && incomingActive != null &&
        currentActive.draftId == incomingActive.draftId &&
        current.activeDraftSaved && !merged.activeDraftSaved
    ) {
        return merged.copy(
            activeDraft = currentActive,
            activeDraftSaved = true,
            awaitingAccountCandidates = emptyList()
        )
    }
    return merged
}

/** 纯逻辑：AI 草稿批量确认后的提示。 */
fun formatAiDraftConfirmToast(savedCount: Int, failedCount: Int): String? {
    if (savedCount > 0) {
        return if (failedCount > 0) {
            "已一键记入 $savedCount 笔，另有 $failedCount 笔失败"
        } else {
            "已一键记入 $savedCount 笔账单 ✅"
        }
    }
    if (failedCount > 0) return "入账失败，请稍后重试"
    return null
}

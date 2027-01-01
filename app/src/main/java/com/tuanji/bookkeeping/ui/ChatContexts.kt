package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.ui.components.mergeConversationStateAfterTurn
import com.tuanji.bookkeeping.ui.components.validConversationState
import java.util.concurrent.ConcurrentHashMap

/** 前台编辑与后台回复可能同时更新同一会话，按会话原子合并。 */
internal class ChatContexts {
    private val states = ConcurrentHashMap<Long, ConversationState>()

    operator fun get(id: Long?) = id?.let(states::get)

    fun forTurn(id: Long, epoch: Long) = validConversationState(states[id], id, epoch)

    fun store(id: Long, epoch: Long, incoming: ConversationState) {
        states.compute(id) { _, current -> mergeConversationStateAfterTurn(current, incoming, id, epoch) }
    }

    fun updateDraft(id: Long, draftId: String, update: (ConversationState) -> ConversationState) {
        states.computeIfPresent(id) { _, state ->
            if (state.activeDraft?.draftId == draftId) update(state) else state
        }
    }

    fun markSaved(id: Long, draftId: String) {
        updateDraft(id, draftId) { it.copy(activeDraftSaved = true, awaitingAccountCandidates = emptyList()) }
    }

    fun cancelDrafts(id: Long, epoch: Long) {
        states.computeIfPresent(id) { _, state ->
            if (state.ledgerEpoch != epoch) state else state.copy(
                pendingDraft = null,
                activeDraft = null,
                activeDraftSaved = false,
                activeDraftAmbiguous = false,
                awaitingAccountCandidates = emptyList()
            )
        }
    }

    fun remove(id: Long) { states.remove(id) }

    fun clear() = states.clear()
}

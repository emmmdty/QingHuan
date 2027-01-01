package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueDraft
import com.tuanji.bookkeeping.ui.ChatContexts
import com.tuanji.bookkeeping.ui.observeChat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSessionFlowTest {
    @Test
    fun lateReplyPreservesConfirmationOnlyForTheSameSessionDraftAndLedger() {
        val contexts = ChatContexts()
        val reply = ConversationState(activeDraft = DialogueDraft(draftId = "lunch"))
        contexts.store(1, 3, reply)
        contexts.store(2, 3, reply)
        contexts.markSaved(1, "lunch")
        contexts.store(1, 3, reply)
        assertTrue(contexts.forTurn(1, 3).activeDraftSaved)
        assertFalse(contexts.forTurn(2, 3).activeDraftSaved)
        assertNull(contexts.forTurn(1, 4).activeDraft)
        contexts.store(1, 4, reply)
        assertFalse(contexts.forTurn(1, 4).activeDraftSaved)
        contexts.markSaved(1, "another")
        assertFalse(contexts.forTurn(1, 4).activeDraftSaved)
    }

    @Test
    fun cancellationIsScopedAndAnEditCannotReviveARemovedSession() {
        val contexts = ChatContexts()
        val draft = DialogueDraft(draftId = "lunch")
        contexts.store(1, 4, ConversationState(activeDraft = draft, pendingDraft = draft))
        contexts.cancelDrafts(1, 3)
        assertEquals(draft, contexts[1]?.activeDraft)
        contexts.cancelDrafts(1, 4)
        assertNull(contexts[1]?.pendingDraft)
        assertNull(contexts[1]?.activeDraft)
        contexts.remove(1)
        contexts.markSaved(1, "lunch")
        assertNull(contexts[1])
    }

    @Test
    fun switchingSessionsNeverShowsAnotherSessionsMessages() = runBlocking {
        val selected = MutableStateFlow<Long?>(1L)
        val messages = listOf(1L, 2L).associateWith { Channel<List<AiChatMessageEntity>>() }
        val states = observeChat(
            selected, flowOf(emptyList()), { messages.getValue(it).receiveAsFlow() }, flowOf(setOf(2L))
        )
        val seen = Channel<Long?>()
        val job = launch {
            states.collect { state ->
                assertEquals(state.activeSessionId == 2L, state.isThinking)
                assertTrue(state.activeMessages.all { it.sessionId == state.activeSessionId })
                assertEquals(state.activeSessionId == null, state.activeMessages.isEmpty())
                seen.send(state.activeSessionId)
            }
        }
        withTimeout(5000) {
            for (id in messages.keys) {
                selected.value = id
                messages.getValue(id).send(listOf(AiChatMessageEntity(sessionId = id, role = ChatRole.USER, content = "午餐")))
                assertEquals(id, seen.receive())
            }
            selected.value = null
            assertEquals(null, seen.receive())
        }
        job.cancel()
    }
}

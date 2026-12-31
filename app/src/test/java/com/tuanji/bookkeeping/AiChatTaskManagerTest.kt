package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.ai.AiProgressPhase
import com.tuanji.bookkeeping.ai.AiProgressUpdate
import com.tuanji.bookkeeping.ai.TaskCompletionNotice
import com.tuanji.bookkeeping.ai.readStreamingReply
import com.tuanji.bookkeeping.data.model.AiProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader
import java.util.concurrent.atomic.AtomicInteger

class AiChatTaskManagerTest {

    @Before
    fun setUp() {
        AiChatTaskManager.taskDispatcher = Dispatchers.Default
        AiChatTaskManager.cancelAllTasks()
    }

    @After
    fun tearDown() {
        AiChatTaskManager.cancelAllTasks()
        AiChatTaskManager.taskDispatcher = Dispatchers.Main.immediate
    }

    @Test
    fun concurrentSessionsRunIndependentlyAndSameSessionDedupes() = runBlocking {
        val gateA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        val doneA = CompletableDeferred<Boolean>()
        val doneB = CompletableDeferred<Boolean>()

        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = 101L, canStop = true) { handle ->
                handle.updateProgress(AiProgressUpdate(AiProgressPhase.TOOL_CALL, "第 1 步 · 查询账单明细…"))
                gateA.await()
                assertTrue(handle.enterCommitting())
                doneA.complete(true)
                TaskCompletionNotice("完成", "会话A完成")
            }
        )
        // 同会话重复发送必须被防抖拒绝
        assertFalse(
            AiChatTaskManager.launchTask(initialSessionId = 101L, canStop = true) { null }
        )
        // 另一会话可以并发启动，互不阻塞
        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = 202L, canStop = true) { handle ->
                handle.appendStreamingDelta("部分正文")
                gateB.await()
                doneB.complete(true)
                TaskCompletionNotice("完成", "会话B完成")
            }
        )

        val deadline = System.currentTimeMillis() + 3_000L
        while ((AiChatTaskManager.activeTaskForSession(101L)?.phase != AiProgressPhase.TOOL_CALL ||
                AiChatTaskManager.activeTaskForSession(202L)?.streamingText != "部分正文") &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(15)
        }
        assertEquals("第 1 步 · 查询账单明细…", AiChatTaskManager.activeTaskForSession(101L)?.statusText)
        assertEquals("部分正文", AiChatTaskManager.activeTaskForSession(202L)?.streamingText)
        assertTrue(AiChatTaskManager.activeBackgroundSummary().contains("另有 1 个对话处理中"))

        gateA.complete(Unit)
        gateB.complete(Unit)
        assertTrue(doneA.await())
        assertTrue(doneB.await())

        val clearDeadline = System.currentTimeMillis() + 3_000L
        while (AiChatTaskManager.hasActiveTasks() && System.currentTimeMillis() < clearDeadline) {
            Thread.sleep(15)
        }
        assertFalse(AiChatTaskManager.hasActiveTasks())
    }

    @Test
    fun committingTaskCannotBeStoppedMidTransaction() = runBlocking {
        val enteredCommit = CompletableDeferred<Unit>()
        val finishCommit = CompletableDeferred<Unit>()
        val completed = CompletableDeferred<Boolean>()

        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = null, canStop = true) { handle ->
                handle.rebindSession(303L)
                assertTrue(handle.enterCommitting())
                enteredCommit.complete(Unit)
                finishCommit.await()
                completed.complete(true)
                null
            }
        )
        enteredCommit.await()
        assertNotNull(AiChatTaskManager.activeTaskForSession(303L))
        assertNull(AiChatTaskManager.activeTaskForSession(null))
        // 进入落库阶段后不允许中途停止
        assertFalse(AiChatTaskManager.stopSession(303L, requireStoppable = true))
        assertFalse(AiChatTaskManager.stopSession(303L, requireStoppable = false))
        finishCommit.complete(Unit)
        assertTrue(completed.await())
    }

    @Test
    fun stopSessionCancelsThinkingTaskImmediately() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()

        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = 404L, canStop = true) {
                started.complete(Unit)
                hold.await()
                null
            }
        )
        started.await()
        assertTrue(AiChatTaskManager.stopSession(404L))
        assertNull(AiChatTaskManager.activeTaskForSession(404L))
    }

    @Test
    fun streamingReplyNotifiesReasoningOnceWithoutDroppingContent() {
        val sse = """
            data: {"choices":[{"delta":{"reasoning_content":"先算总额"}}]}

            data: {"choices":[{"delta":{"reasoning_content":"再看分类"}}]}

            data: {"choices":[{"delta":{"content":"本月餐饮"}}]}

            data: {"choices":[{"delta":{"content":"共 120 元"}}]}

            data: [DONE]

        """.trimIndent()
        val reasoningCalls = AtomicInteger(0)
        val chunks = mutableListOf<String>()
        val (text, _) = readStreamingReply(
            reader = BufferedReader(StringReader(sse)),
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            parseBody = { error("should use SSE") },
            onReasoning = { reasoningCalls.incrementAndGet() },
            onDelta = { chunks += it }
        )
        assertEquals(1, reasoningCalls.get())
        assertEquals(listOf("本月餐饮", "共 120 元"), chunks)
        assertEquals("本月餐饮共 120 元", text)
    }
}

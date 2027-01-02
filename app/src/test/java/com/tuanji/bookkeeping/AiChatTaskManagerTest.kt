package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.ai.AiProgressPhase
import com.tuanji.bookkeeping.ai.AiProgressUpdate
import com.tuanji.bookkeeping.ai.TaskCompletionNotice
import com.tuanji.bookkeeping.ai.readStreamingReply
import com.tuanji.bookkeeping.data.model.AiProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class AiChatTaskManagerTest {

    @Before
    fun setUp() {
        AiChatTaskManager.taskDispatcher = Dispatchers.Default
        AiChatTaskManager.onAppResumed()
        AiChatTaskManager.cancelAllTasks()
        AiChatTaskManager.clearAllUnreadAndNotifications()
    }

    @After
    fun tearDown() {
        AiChatTaskManager.cancelAllTasks()
        AiChatTaskManager.clearAllUnreadAndNotifications()
        AiChatTaskManager.onAppResumed()
        AiChatTaskManager.taskDispatcher = Dispatchers.Default
    }

    @Test
    fun defaultDispatcherIsBackgroundDefault() {
        assertEquals(Dispatchers.Default, AiChatTaskManager.taskDispatcher)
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

    @Test
    fun uncaughtExceptionInTaskIsCaughtCleansStateAndMarksSessionUnread() = runBlocking {
        val started = CompletableDeferred<Unit>()
        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = 505L, canStop = true) {
                started.complete(Unit)
                throw IllegalStateException("模拟未捕获异常")
            }
        )
        started.await()

        val deadline = System.currentTimeMillis() + 3_000L
        while (AiChatTaskManager.activeTaskForSession(505L) != null && System.currentTimeMillis() < deadline) {
            Thread.sleep(15)
        }
        assertNull(AiChatTaskManager.activeTaskForSession(505L))
        assertTrue(505L in AiChatTaskManager.unreadCompletedSessions.value)
        // 异常清理后同一会话应可重新发起任务
        assertTrue(AiChatTaskManager.launchTask(initialSessionId = 505L, canStop = true) { null })
        val clearDeadline = System.currentTimeMillis() + 3_000L
        while (AiChatTaskManager.hasActiveTasks() && System.currentTimeMillis() < clearDeadline) {
            Thread.sleep(15)
        }
        assertFalse(AiChatTaskManager.hasActiveTasks())
    }

    @Test
    fun rebindSessionDoesNotOverwriteExistingActiveTaskOnTargetSession() = runBlocking {
        val existingStarted = CompletableDeferred<Unit>()
        val existingHold = CompletableDeferred<Unit>()
        val rebindResult = CompletableDeferred<Boolean>()
        val reboundAfterFree = CompletableDeferred<Boolean>()
        val secondHold = CompletableDeferred<Unit>()

        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = 606L, canStop = true, initialStatus = "原任务处理中") {
                existingStarted.complete(Unit)
                existingHold.await()
                null
            }
        )
        existingStarted.await()
        val originalTaskId = AiChatTaskManager.activeTaskForSession(606L)!!.taskId

        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = null, canStop = true, initialStatus = "待重绑定任务") { handle ->
                val firstAttempt = handle.rebindSession(606L)
                rebindResult.complete(firstAttempt)
                secondHold.await()
                val secondAttempt = handle.rebindSession(606L)
                reboundAfterFree.complete(secondAttempt)
                null
            }
        )

        // 目标会话 606 已有原任务，rebind 必须返回 false 且不覆盖原任务状态
        assertFalse(rebindResult.await())
        assertEquals(originalTaskId, AiChatTaskManager.activeTaskForSession(606L)?.taskId)
        assertNotNull(AiChatTaskManager.activeTaskForSession(null))

        // 放行原任务，等待 606 空闲后再次重绑定应成功
        existingHold.complete(Unit)
        val freeDeadline = System.currentTimeMillis() + 3_000L
        while (AiChatTaskManager.activeTaskForSession(606L) != null && System.currentTimeMillis() < freeDeadline) {
            Thread.sleep(15)
        }
        secondHold.complete(Unit)
        assertTrue(reboundAfterFree.await())

        val clearDeadline = System.currentTimeMillis() + 3_000L
        while (AiChatTaskManager.hasActiveTasks() && System.currentTimeMillis() < clearDeadline) {
            Thread.sleep(15)
        }
        assertFalse(AiChatTaskManager.hasActiveTasks())
    }

    @Test
    fun concurrentRebindAndProgressUpdatesDoNotDropStreamingOrPhaseUpdates() = runBlocking {
        val handleReady = CompletableDeferred<AiChatTaskManager.TaskHandle>()
        val finishTask = CompletableDeferred<Unit>()

        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = null, canStop = true) { handle ->
                handleReady.complete(handle)
                finishTask.await()
                null
            }
        )
        val handle = handleReady.await()
        val deltaCount = 200
        val startGate = CountDownLatch(1)

        val rebindJob = async(Dispatchers.Default) {
            startGate.await(3, TimeUnit.SECONDS)
            for (sid in 700L..740L) {
                assertTrue(handle.rebindSession(sid))
            }
        }
        val streamJob = async(Dispatchers.Default) {
            startGate.await(3, TimeUnit.SECONDS)
            repeat(deltaCount) {
                handle.appendStreamingDelta("a")
            }
        }
        val progressJob = async(Dispatchers.Default) {
            startGate.await(3, TimeUnit.SECONDS)
            repeat(50) { idx ->
                handle.updateProgress(AiProgressUpdate(AiProgressPhase.TOOL_CALL, "步骤 $idx"))
            }
        }

        startGate.countDown()
        rebindJob.await()
        streamJob.await()
        progressJob.await()

        val state = AiChatTaskManager.activeTaskForSession(740L)
        assertNotNull("重绑定后最终会话 740 必须持有活跃任务", state)
        assertEquals(deltaCount, state!!.streamingText.length)
        assertTrue(handle.enterCommitting())
        assertTrue(AiChatTaskManager.activeTaskForSession(740L)?.committing == true)

        finishTask.complete(Unit)
        val clearDeadline = System.currentTimeMillis() + 3_000L
        while (AiChatTaskManager.hasActiveTasks() && System.currentTimeMillis() < clearDeadline) {
            Thread.sleep(15)
        }
        assertFalse(AiChatTaskManager.hasActiveTasks())
    }

    @Test
    fun doneNotificationTagIsCollisionFreeAcrossFull64BitLongSpace() {
        assertEquals(42_000, AiChatTaskManager.doneNotificationId())
        val xorCollidingPairA = 0L
        val xorCollidingPairB = (1L shl 30) or (1L shl 60)
        assertFalse(
            AiChatTaskManager.doneNotificationTag(xorCollidingPairA) ==
                AiChatTaskManager.doneNotificationTag(xorCollidingPairB)
        )
        val samples = listOf(
            0L, 1L, 2L, 1L + 16_384L, 1L + (1L shl 30), 1L + (1L shl 32),
            xorCollidingPairB, -1L, Long.MIN_VALUE, Long.MAX_VALUE
        )
        val tags = samples.map { AiChatTaskManager.doneNotificationTag(it) }
        assertEquals(samples.size, tags.toSet().size)
        assertTrue(tags.all { it.startsWith("chat_session_") })

        val sequential = (1L..10_000L).map { AiChatTaskManager.doneNotificationTag(it) }.toSet()
        assertEquals(10_000, sequential.size)
    }

    @Test
    fun backgroundTaskLaunchDoesNotThrowAndForegroundPauseResumeLifecycleWorks() = runBlocking {
        assertTrue(AiChatTaskManager.isAppInForeground())

        // 退后台后再启动新任务：不得非法拉起 FGS 或抛异常，协程照常完成并标记未读
        AiChatTaskManager.onAppPausedWithBackgroundRisk()
        assertFalse(AiChatTaskManager.isAppInForeground())
        val bgDone = CompletableDeferred<Boolean>()
        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = 808L, canStop = true) {
                bgDone.complete(true)
                TaskCompletionNotice("后台完成", "后台任务正常结束")
            }
        )
        assertTrue(bgDone.await())
        val bgDeadline = System.currentTimeMillis() + 3_000L
        while (
            (AiChatTaskManager.activeTaskForSession(808L) != null ||
                808L !in AiChatTaskManager.unreadCompletedSessions.value) &&
            System.currentTimeMillis() < bgDeadline
        ) {
            Thread.sleep(15)
        }
        assertNull(AiChatTaskManager.activeTaskForSession(808L))
        assertTrue(808L in AiChatTaskManager.unreadCompletedSessions.value)

        // 回到前台后启动活跃任务 -> 暂停退后台 -> 恢复回前台 -> 正常完成
        AiChatTaskManager.onAppResumed()
        assertTrue(AiChatTaskManager.isAppInForeground())
        val fgStarted = CompletableDeferred<Unit>()
        val fgRelease = CompletableDeferred<Unit>()
        val fgCompleted = CompletableDeferred<Boolean>()
        assertTrue(
            AiChatTaskManager.launchTask(initialSessionId = 809L, canStop = true) {
                fgStarted.complete(Unit)
                fgRelease.await()
                fgCompleted.complete(true)
                TaskCompletionNotice("前台完成", "前台任务正常结束")
            }
        )
        fgStarted.await()
        assertNotNull(AiChatTaskManager.activeTaskForSession(809L))

        AiChatTaskManager.onAppPausedWithBackgroundRisk()
        assertFalse(AiChatTaskManager.isAppInForeground())
        assertTrue(AiChatTaskManager.hasActiveTasks())

        AiChatTaskManager.onAppResumed()
        assertTrue(AiChatTaskManager.isAppInForeground())
        assertTrue(AiChatTaskManager.hasActiveTasks())

        fgRelease.complete(Unit)
        assertTrue(fgCompleted.await())
        val fgDeadline = System.currentTimeMillis() + 3_000L
        while (AiChatTaskManager.hasActiveTasks() && System.currentTimeMillis() < fgDeadline) {
            Thread.sleep(15)
        }
        assertFalse(AiChatTaskManager.hasActiveTasks())
        assertFalse(809L in AiChatTaskManager.unreadCompletedSessions.value)
    }
}

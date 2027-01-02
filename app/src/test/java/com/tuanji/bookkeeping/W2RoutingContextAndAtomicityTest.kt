package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiHarnessReceiptMeta
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.ai.PendingHarnessCommand
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.domain.ConfirmationChallenge
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerConflict
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.PurgeTrashCommand
import com.tuanji.bookkeeping.ui.DraftActionLockRegistry
import com.tuanji.bookkeeping.ui.DraftCancelInputStore
import com.tuanji.bookkeeping.ui.HarnessSessionActionRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class W2RoutingContextAndAtomicityTest {

    private fun samplePending(sid: Long = 10L): PendingHarnessCommand {
        val grant = LedgerAuthorizationGrant("grant-w2", 1_700_000_000_000L)
        return PendingHarnessCommand(
            session = LedgerHarnessSession("chat_$sid", grant),
            command = PurgeTrashCommand(operationId = "op-purge", purgeAll = true),
            challenge = ConfirmationChallenge(
                confirmationId = "confirm-1",
                title = "确认清空回收站",
                summary = "将彻底删除 2 条记录",
                affectedCount = 2,
                irreversible = true
            ),
            chatSessionId = sid
        )
    }

    @Test
    fun confirmPending_restoresPendingAndShowsToastOnFailure() = runBlocking {
        val sid = 10L
        val pending = samplePending(sid)
        val pendingMap = ConcurrentHashMap<Long, PendingHarnessCommand>()
        var syncCalls = 0
        val toasts = mutableListOf<String>()

        val ok = HarnessSessionActionRunner.confirmPending(
            sid = sid,
            pending = pending,
            pendingBySession = pendingMap,
            activeSessionId = { sid },
            syncUi = { syncCalls++ },
            showToast = { toasts += it },
            execute = { throw IllegalStateException("数据库连接中断") },
            persistReply = { _, _ -> error("should not persist reply on failure") }
        )

        assertFalse(ok)
        assertEquals("失败时必须恢复 pending，禁止永久丢弃", pending, pendingMap[sid])
        assertEquals("仍在同一会话时应同步恢复确认弹窗", 1, syncCalls)
        assertTrue("失败时必须弹明确错误 Toast", toasts.single().contains("数据库连接中断"))

        // 切到其他会话时恢复到原会话映射，但不干扰当前其他会话 UI
        val otherPendingMap = ConcurrentHashMap<Long, PendingHarnessCommand>()
        var otherSyncCalls = 0
        HarnessSessionActionRunner.confirmPending(
            sid = sid,
            pending = pending,
            pendingBySession = otherPendingMap,
            activeSessionId = { 99L },
            syncUi = { otherSyncCalls++ },
            showToast = {},
            execute = { throw IllegalStateException("瞬时异常") },
            persistReply = { _, _ -> }
        )
        assertEquals(pending, otherPendingMap[sid])
        assertEquals(0, otherSyncCalls)
    }

    @Test
    fun undoOperation_recordsErrorAndSupportsMultiTokenPartialConflict() = runBlocking {
        val receipt = AiHarnessReceiptMeta(
            operationId = "op-plan",
            tool = "PLAN",
            status = "SUCCEEDED",
            scopeLabel = "确认执行 2 步操作",
            affectedCount = 2,
            undoToken = "tok-2",
            undoTokens = listOf("tok-1", "tok-2")
        )
        val msg = AiChatMessageEntity(
            id = 55L,
            sessionId = 10L,
            role = ChatRole.ASSISTANT,
            content = "已完成 2 步",
            payloadType = ChatPayloadType.TEXT,
            payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(harnessReceipt = receipt))
        )

        // 1) 执行抛异常时不得静默吞错：必须更新 receipt.undoSummary 并弹 Toast
        val updates = mutableListOf<AiChatMessageEntity>()
        val toasts = mutableListOf<String>()
        var seenTokens: List<String> = emptyList()
        val failed = HarnessSessionActionRunner.undoOperation(
            message = msg,
            undoToken = "tok-2",
            skipConflicts = false,
            loadLatestMessage = { _, _ -> msg },
            updateMessage = { updates += it },
            showToast = { toasts += it },
            executeUndoBatch = { _, tokens, _ ->
                seenTokens = tokens
                throw IllegalStateException("磁盘只读")
            }
        )
        assertFalse(failed)
        assertEquals(listOf("tok-1", "tok-2"), seenTokens)
        assertTrue(toasts.single().contains("磁盘只读"))
        val savedSummary = AiMessageCodec.decodeTextMeta(updates.single().payloadJson)?.harnessReceipt?.undoSummary.orEmpty()
        assertTrue("异常原因应写入 receipt.undoSummary: $savedSummary", savedSummary.contains("磁盘只读"))

        // 2) 多步撤销中途冲突：保留剩余未撤令牌并记录冲突与可部分撤销数
        val conflictUpdates = mutableListOf<AiChatMessageEntity>()
        val partialOk = HarnessSessionActionRunner.undoOperation(
            message = msg,
            undoToken = "tok-2",
            skipConflicts = false,
            loadLatestMessage = { _, _ -> msg },
            updateMessage = { conflictUpdates += it },
            showToast = {},
            executeUndoBatch = { _, _, _ ->
                AiLedgerHarnessBridge.HarnessUndoBatchOutcome(
                    status = LedgerToolStatus.REJECTED,
                    undoneTokens = listOf("tok-2"),
                    remainingTokens = listOf("tok-1"),
                    changesCount = 1,
                    conflicts = listOf(
                        LedgerConflict(
                            entityType = "transaction",
                            entityId = "tx-1",
                            expectedDigest = "d-old",
                            actualDigest = "d-new",
                            reason = "原账单已被手动修改"
                        )
                    ),
                    canPartiallyUndo = true,
                    summary = "已撤销 1 步，其余 1 步未撤销：原账单已被手动修改"
                )
            }
        )
        assertFalse(partialOk)
        val afterConflict = AiMessageCodec.decodeTextMeta(conflictUpdates.single().payloadJson)?.harnessReceipt!!
        assertFalse(afterConflict.undone)
        assertEquals("tok-1", afterConflict.undoToken)
        assertEquals(listOf("tok-1"), afterConflict.undoTokens)
        assertEquals(1, afterConflict.conflicts.size)
        assertTrue(afterConflict.partialUndoAvailableCount >= 1)

        // 3) 全部撤销成功：清理 undoToken / undoTokens 并标记 undone = true
        val okUpdates = mutableListOf<AiChatMessageEntity>()
        val succeeded = HarnessSessionActionRunner.undoOperation(
            message = msg,
            undoToken = "tok-2",
            skipConflicts = false,
            loadLatestMessage = { _, _ -> msg },
            updateMessage = { okUpdates += it },
            showToast = {},
            executeUndoBatch = { _, _, _ ->
                AiLedgerHarnessBridge.HarnessUndoBatchOutcome(
                    status = LedgerToolStatus.SUCCEEDED,
                    undoneTokens = listOf("tok-2", "tok-1"),
                    remainingTokens = emptyList(),
                    changesCount = 2,
                    conflicts = emptyList(),
                    canPartiallyUndo = false,
                    summary = "已逆序撤销全部 2 步变更"
                )
            }
        )
        assertTrue(succeeded)
        val afterSuccess = AiMessageCodec.decodeTextMeta(okUpdates.single().payloadJson)?.harnessReceipt!!
        assertTrue(afterSuccess.undone)
        assertNull(afterSuccess.undoToken)
        assertTrue(afterSuccess.undoTokens.isEmpty())
    }

    @Test
    fun draftCancelInputStore_preservesCrossSessionCancelledTextUntilSwitchedBack() {
        val store = DraftCancelInputStore()
        assertFalse(store.recordCrossSessionCancelledText(1L, "   "))
        assertTrue(store.recordCrossSessionCancelledText(1L, "昨天咖啡32元"))
        assertTrue(store.recordCrossSessionCancelledText(null, "新会话草稿文本"))

        assertEquals("昨天咖啡32元", store.takeForSession(1L))
        assertNull("取出后不应重复恢复", store.takeForSession(1L))
        assertEquals("新会话草稿文本", store.takeForSession(null))
        assertNull(store.takeForSession(null))

        store.recordCrossSessionCancelledText(2L, "待删除会话文本")
        store.removeSession(2L)
        assertNull(store.takeForSession(2L))
    }

    @Test
    fun draftActionLockRegistry_preventsConfirmAndCancelInterleavingUnderConcurrency() {
        val registry = DraftActionLockRegistry()
        // 1) 单卡确认持锁时，同卡取消与会话级批量取消目标卡均被互斥阻塞
        val cardLock = registry.tryAcquireMessageLock(sessionId = 7L, messageId = 101L)
        assertNotNull(cardLock)
        assertNull("同卡重复加锁必须被拒绝", registry.tryAcquireMessageLock(7L, 101L))
        val sessionLock = registry.tryAcquireSessionCancelLock(7L)
        assertNotNull(sessionLock)
        assertNull("目标卡已被确认持锁时，会话批量取消不得抢占", registry.tryAcquireMessageLocksUnderSession(7L, listOf(101L, 102L)))
        registry.release(sessionLock!!)
        registry.release(cardLock!!)

        // 2) 会话批量取消持锁时，该会话任意卡片的新确认/取消均被互斥阻塞
        val batchSessionLock = registry.tryAcquireSessionCancelLock(7L)
        assertNotNull(batchSessionLock)
        assertNull("批量取消进行中时，同会话单卡操作必须等待", registry.tryAcquireMessageLock(7L, 102L))
        assertNotNull("不同会话互不影响", registry.tryAcquireMessageLock(8L, 102L)?.also { registry.release(it) })
        registry.release(batchSessionLock!!)

        // 3) 多线程并发争抢同一卡片锁：任意时刻最多只有一个线程持锁
        val workers = 8
        val pool = Executors.newFixedThreadPool(workers)
        val startGate = CountDownLatch(1)
        val activeHolders = AtomicInteger(0)
        val maxConcurrentHolders = AtomicInteger(0)
        val acquiredCount = AtomicInteger(0)
        try {
            val futures = (1..workers).map {
                pool.submit {
                    startGate.await(3, TimeUnit.SECONDS)
                    repeat(50) {
                        val key = registry.tryAcquireMessageLock(7L, 999L)
                        if (key != null) {
                            try {
                                val current = activeHolders.incrementAndGet()
                                maxConcurrentHolders.accumulateAndGet(current, Math::max)
                                acquiredCount.incrementAndGet()
                                Thread.yield()
                            } finally {
                                activeHolders.decrementAndGet()
                                registry.release(key)
                            }
                        }
                    }
                }
            }
            startGate.countDown()
            futures.forEach { it.get(10, TimeUnit.SECONDS) }
            assertTrue(acquiredCount.get() > 0)
            assertEquals("同一卡片互斥锁绝不允许并发双入", 1, maxConcurrentHolders.get())
            assertNotNull("释放后锁可再次正常获取", registry.tryAcquireMessageLock(7L, 999L)?.also { registry.release(it) })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun repositoryAtomicDraftMethods_doNotNestIoDispatcherInsideRoomTransaction() {
        val repoFile = listOf(
            File("src/main/java/com/tuanji/bookkeeping/data/repository/BookkeepingRepository.kt"),
            File("app/src/main/java/com/tuanji/bookkeeping/data/repository/BookkeepingRepository.kt")
        ).first { it.isFile }
        val source = repoFile.readText(Charsets.UTF_8)
        val atomicMethods = listOf(
            "confirmAssetDraftInTransaction",
            "cancelAssetDraftInTransaction",
            "undoAssetDraftInTransaction",
            "cancelDraftsWithMessagesInTransaction",
            "cancelDraftCardInTransaction",
            "confirmChatDraftInTransaction",
            "reconcileSavedDraftCardIfPersisted"
        )
        for (method in atomicMethods) {
            val idx = source.indexOf("suspend fun $method(")
            assertTrue("BookkeepingRepository 缺少原子方法 $method", idx >= 0)
            val txStart = source.indexOf("db.withTransaction {", idx)
            assertTrue("$method 必须使用 db.withTransaction", txStart > idx)
            val txBlock = extractBraceBlock(source, txStart)
            assertFalse(
                "$method 的 db.withTransaction 内部严禁嵌套 withContext(Dispatchers.IO)",
                txBlock.contains("withContext(Dispatchers.IO)")
            )
        }
    }

    private fun extractBraceBlock(text: String, fromIndex: Int): String {
        val open = text.indexOf('{', fromIndex)
        require(open >= 0)
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(open, i + 1)
                }
            }
        }
        error("Unclosed brace block")
    }
}

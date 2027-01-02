package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiChatSessionEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.CaptureSettings
import com.tuanji.bookkeeping.data.preferences.UserAppPrefs
import com.tuanji.bookkeeping.domain.LedgerOverview
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.ui.CaptureStatus
import com.tuanji.bookkeeping.ui.LedgerUiStateSources
import com.tuanji.bookkeeping.ui.SessionControls
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.ledgerUiState
import com.tuanji.bookkeeping.ui.observeChat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * W4 状态流去重回归测试：
 * 验证上游各表/偏好/会话重复发射时，各中间 bundle 的 distinctUntilChanged 能拦截冗余对象构造与下游重发。
 */
class LedgerUiStateFlowTest {

    @Test
    fun duplicateUpstreamEmissionsDoNotReassembleUiState() = runBlocking {
        val prefs = MutableSharedFlow<UserAppPrefs>(replay = 1)
        val categories = MutableSharedFlow<List<CategoryEntity>>(replay = 1)
        val deletedTransactions = MutableSharedFlow<List<TransactionWithDetails>>(replay = 1)
        val memorySettings = MutableSharedFlow<MemorySettings>(replay = 1)
        val activeSessionId = MutableSharedFlow<Long?>(replay = 1)
        val chatSessions = MutableSharedFlow<List<AiChatSessionEntity>>(replay = 1)
        val session1Messages = MutableSharedFlow<List<AiChatMessageEntity>>(replay = 1)
        val runningSessions = MutableSharedFlow<Set<Long>>(replay = 1)
        val controls = MutableSharedFlow<SessionControls>(replay = 1)
        val capture = MutableSharedFlow<CaptureStatus>(replay = 1)
        val encrypted = MutableSharedFlow<Boolean>(replay = 1)

        val initialPrefs = UserAppPrefs(themeId = AppThemeId.YUNXIU_JADE, nestNickname = "清欢账本")
        val catDining = CategoryEntity(1L, RootType.EXPENSE, null, "餐饮美食", "food", 0xFFFF8A65)
        val initialDeleted = listOf(
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 1L,
                    rootType = RootType.EXPENSE,
                    amountCents = 1500L,
                    categoryId = 1L,
                    occurredAtMillis = 1_766_000_000_000L,
                    deletedAtMillis = 1_766_100_000_000L,
                    stableId = "trash-1"
                ),
                ledgers = emptyList(),
                attachments = emptyList()
            )
        )
        val initialControls = SessionControls(
            safetySnapshotCount = 1,
            pendingPreview = null,
            restoredInputText = null,
            localLedgerHarnessEnabled = false,
            pendingHarnessConfirmation = null
        )
        val initialCapture = CaptureStatus(
            drafts = emptyList(),
            settings = CaptureSettings(),
            listenerAuthorized = false,
            accessibilityAuthorized = false,
            connections = false to false
        )
        val msg1 = AiChatMessageEntity(id = 1L, sessionId = 1L, role = ChatRole.USER, content = "早饭 12")
        val session1 = AiChatSessionEntity(id = 1L, title = "会话1", createdAtMillis = 1000L, updatedAtMillis = 1000L)

        prefs.emit(initialPrefs)
        categories.emit(listOf(catDining))
        deletedTransactions.emit(initialDeleted)
        memorySettings.emit(MemorySettings())
        activeSessionId.emit(1L)
        chatSessions.emit(listOf(session1))
        session1Messages.emit(listOf(msg1))
        runningSessions.emit(emptySet())
        controls.emit(initialControls)
        capture.emit(initialCapture)
        encrypted.emit(true)

        val assembleCount = AtomicInteger(0)
        val messageSubscriptions = AtomicInteger(0)

        val sources = LedgerUiStateSources(
            preferences = prefs,
            hasPin = { false },
            categories = categories,
            ledgers = flowOf(emptyList()),
            people = flowOf(emptyList()),
            platforms = flowOf(emptyList()),
            paymentAccounts = flowOf(emptyList()),
            allCategories = flowOf(listOf(catDining)),
            allLedgers = flowOf(emptyList()),
            allPeople = flowOf(emptyList()),
            allPlatforms = flowOf(emptyList()),
            allPaymentAccounts = flowOf(emptyList()),
            deletedTransactions = deletedTransactions,
            deletedEvents = flowOf(emptyList()),
            snapshotPeriods = flowOf(emptyList()),
            amortizationItems = flowOf(emptyList()),
            ledgerOverview = flowOf(LedgerOverview()),
            recurringBills = flowOf(emptyList()),
            recurringOccurrences = flowOf(emptyList()),
            events = flowOf(emptyList()),
            eventBalances = flowOf(emptyList()),
            recentTransactions = flowOf(emptyList()),
            aiProviders = flowOf(emptyList()),
            budgets = flowOf(emptyList()),
            templates = flowOf(emptyList()),
            memorySettings = memorySettings,
            memoryAliases = flowOf(emptyList()),
            memoryRules = flowOf(emptyList()),
            memoryEvidence = flowOf(emptyList()),
            activeSessionId = activeSessionId,
            chatSessions = chatSessions,
            messagesForSession = { id ->
                messageSubscriptions.incrementAndGet()
                if (id == 1L) session1Messages else flowOf(emptyList())
            },
            runningSessions = runningSessions,
            controls = controls,
            capture = capture,
            encrypted = encrypted
        )

        val states = Channel<TuanJiUiState>(capacity = Channel.UNLIMITED)
        val job = launch {
            ledgerUiState(sources, onAssemble = { assembleCount.incrementAndGet() }).collect {
                states.send(it)
            }
        }

        try {
            withTimeout(5_000) {
                val first = states.receive()
                assertEquals(AppThemeId.YUNXIU_JADE, first.themeId)
                assertEquals(1, first.categories.size)
                assertFalse(first.isAiThinking)
                assertEquals(1, assembleCount.get())
                assertEquals(1, messageSubscriptions.get())

                // 连续向多条上游发射等价的新副本，全部应被各 bundle 的 distinctUntilChanged 吸收
                prefs.emit(initialPrefs.copy())
                categories.emit(listOf(catDining.copy()))
                deletedTransactions.emit(initialDeleted.toList())
                memorySettings.emit(MemorySettings())
                activeSessionId.emit(1L)
                chatSessions.emit(listOf(session1.copy()))
                session1Messages.emit(listOf(msg1.copy()))
                // 非当前会话（session 2）开始/结束思考，不应触发当前会话 UiState 重建
                runningSessions.emit(setOf(2L))
                runningSessions.emit(emptySet())
                controls.emit(initialControls.copy())
                capture.emit(initialCapture.copy())
                encrypted.emit(true)

                // 发射一次真实变更作为同步栅栏：若上面的重复值触发了重建，assembleCount 会大于 2
                prefs.emit(initialPrefs.copy(nestNickname = "新昵称"))
                val second = states.receive()
                assertEquals("新昵称", second.nestNickname)
                assertEquals(2, assembleCount.get())
                assertEquals(1, messageSubscriptions.get())

                // 当前会话开始思考应立即传播
                runningSessions.emit(setOf(1L))
                val third = states.receive()
                assertTrue(third.isAiThinking)
                assertEquals(3, assembleCount.get())
            }
        } finally {
            job.cancel()
        }
    }

    @Test
    fun observeChatSkipsResubscriptionOnRepeatedSessionIdAndUnrelatedRunningChanges() = runBlocking {
        val activeSession = MutableSharedFlow<Long?>(replay = 1)
        val sessions = MutableSharedFlow<List<AiChatSessionEntity>>(replay = 1)
        val running = MutableSharedFlow<Set<Long>>(replay = 1)
        val msgs = MutableStateFlow(
            listOf(AiChatMessageEntity(id = 1L, sessionId = 1L, role = ChatRole.USER, content = "咖啡 20"))
        )

        activeSession.emit(1L)
        sessions.emit(emptyList())
        running.emit(emptySet())

        val subscribeCount = AtomicInteger(0)
        val received = Channel<Boolean>(capacity = Channel.UNLIMITED)
        val job = launch {
            observeChat(
                activeSessionId = activeSession,
                sessions = sessions,
                messagesFor = {
                    subscribeCount.incrementAndGet()
                    msgs
                },
                runningSessions = running
            ).collect { bundle ->
                received.send(bundle.isThinking)
            }
        }

        try {
            withTimeout(5_000) {
                assertFalse(received.receive())
                assertEquals(1, subscribeCount.get())

                // 重复发送相同 sessionId 不应取消并重建 messagesFor(1L) 订阅
                activeSession.emit(1L)
                // 非当前会话 99L 的思考状态变化不应触发下游发射
                running.emit(setOf(99L))
                // 当前会话 1L 进入思考作为同步点
                running.emit(setOf(99L, 1L))
                assertTrue(received.receive())
                assertEquals(1, subscribeCount.get())
            }
        } finally {
            job.cancel()
        }
    }
}

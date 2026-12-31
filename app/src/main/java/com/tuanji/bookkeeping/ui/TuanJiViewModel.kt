package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.runCatchingCancellable
import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.ai.AiAssetDraft
import com.tuanji.bookkeeping.ai.AiBookkeepingAgent
import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.ai.AiDraftPayload
import com.tuanji.bookkeeping.ai.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.categorySuggestion
import com.tuanji.bookkeeping.ai.InsightRequest
import com.tuanji.bookkeeping.ai.BatchEditPlan
import com.tuanji.bookkeeping.ai.AiDraftUndoGuard
import com.tuanji.bookkeeping.ai.AiDraftUpdate
import com.tuanji.bookkeeping.ai.AiHarnessConflictItem
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.AiSessionTaskState
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.ai.DraftBookingService
import com.tuanji.bookkeeping.ai.PendingHarnessCommand
import com.tuanji.bookkeeping.ai.PreTurnDecision
import com.tuanji.bookkeeping.ai.TaskCompletionNotice
import com.tuanji.bookkeeping.ai.TurnPlanner
import com.tuanji.bookkeeping.domain.BillDocument
import com.tuanji.bookkeeping.ai.AiRequestPolicy
import com.tuanji.bookkeeping.ai.AiSendPreview
import com.tuanji.bookkeeping.ai.AiSendScope
import com.tuanji.bookkeeping.ai.TextConsent
import androidx.core.content.edit
import kotlinx.coroutines.flow.first
import com.tuanji.bookkeeping.ai.AiSendScopes
import com.tuanji.bookkeeping.ai.AiTransactionDraft
import com.tuanji.bookkeeping.ai.ChatTurnRoute
import com.tuanji.bookkeeping.ai.LocalConversation
import com.tuanji.bookkeeping.ai.LlmCallResult
import com.tuanji.bookkeeping.ai.LlmHistoryTurn
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.ai.MemoryCommandExecutor
import com.tuanji.bookkeeping.ai.MemoryUndoSnapshot
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.core.model.TransactionUid
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueEngine
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryCommandParser
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiChatSessionEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.BudgetEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticsStore
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.preferences.UserAppPrefs
import com.tuanji.bookkeeping.data.repository.AddReviewDraftResult
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.ReviewDraftStore
import com.tuanji.bookkeeping.data.security.AppLockStore
import com.tuanji.bookkeeping.data.security.DatabaseEncryptionManager
import com.tuanji.bookkeeping.data.security.PinAttemptLimiter
import com.tuanji.bookkeeping.data.security.PinVerifyResult
import com.tuanji.bookkeeping.ui.components.formatAiDraftConfirmToast
import com.tuanji.bookkeeping.ui.components.mergeConversationStateAfterTurn
import com.tuanji.bookkeeping.ui.components.validConversationState
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportParseResult
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.BudgetAlertLevel
import com.tuanji.bookkeeping.domain.BudgetMath
import com.tuanji.bookkeeping.domain.DraftSnapshotEntry
import com.tuanji.bookkeeping.domain.EditorSavePayload
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.ExternalBillSelectionPolicy
import com.tuanji.bookkeeping.domain.CrossSourcePreviewAnnotator
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.LedgerOverview
import com.tuanji.bookkeeping.domain.LedgerSelfCheckReport
import com.tuanji.bookkeeping.domain.RecurringBillMath
import com.tuanji.bookkeeping.domain.RecurringCycleKind
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import com.tuanji.bookkeeping.domain.ReviewDraftUndoGuard
import com.tuanji.bookkeeping.domain.ReviewReconciliationInfo
import com.tuanji.bookkeeping.engine.bookkeeping.AccountMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.CategoryMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.ChannelMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import com.tuanji.bookkeeping.accessibility.AccessibilityBookkeepingService
import com.tuanji.bookkeeping.capture.NotificationCaptureService
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private data class MemoryBundle(
    val settings: MemorySettings,
    val aliases: List<AliasEntry>,
    val rules: List<PreferenceRule>,
    val evidence: List<EvidenceRecord>
)

private data class ToastBundle(
    val safetySnapshotCount: Int,
    val pendingPreview: AiSendPreview?,
    val restoredInputText: String?,
    val localLedgerHarnessEnabled: Boolean,
    val pendingHarnessConfirmation: PendingHarnessConfirmationUi?
)

private data class ReviewAdminBundle(
    val drafts: List<ReviewDraft>,
    val notificationCaptureEnabled: Boolean,
    val notificationAllowedPackages: Set<String>,
    val listenerAuthorized: Boolean,
    val accessibilityCaptureEnabled: Boolean,
    val accessibilityAllowedPackages: Set<String>,
    val accessibilityAiClassifyEnabled: Boolean,
    val accessibilityAllowDetailPage: Boolean,
    val floatingBallTapScreenCapture: Boolean,
    val accessibilityAuthorized: Boolean,
    val notificationConnected: Boolean,
    val accessibilityConnected: Boolean
)

private data class TransientUiBundle(
    val safetySnapshotCount: Int,
    val pendingPreview: AiSendPreview?,
    val restoredInputText: String?,
    val localLedgerHarnessEnabled: Boolean,
    val pendingHarnessConfirmation: PendingHarnessConfirmationUi?,
    val memory: MemoryBundle,
    val admin: ReviewAdminBundle,
    val databaseEncrypted: Boolean
)

data class ToastEvent(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class TuanJiViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application
    private val themePrefs = ThemePreferences(application)
    private val appLockStore = AppLockStore(application)
    private val captureSettingsStore by lazy { CaptureSettingsStore.getInstance(appContext) }
    private val reviewDraftStore by lazy { ReviewDraftStore.getInstance(appContext) }
    private val accessibilityDiagnosticsStore by lazy { AccessibilityDiagnosticsStore.getInstance(appContext) }
    private val listenerAuthorizedState = MutableStateFlow(false)
    private val accessibilityAuthorizedState = MutableStateFlow(false)
    private val databaseEncryptedState = MutableStateFlow(false)
    private val confirmingTemplateKeys = ConcurrentHashMap.newKeySet<Long>()
    private val _reviewOpenRequest = MutableStateFlow<Long?>(null)
    val reviewOpenRequest: StateFlow<Long?> = _reviewOpenRequest
    private val _ledgerSelfCheckReport = MutableStateFlow<LedgerSelfCheckReport?>(null)
    val ledgerSelfCheckReport: StateFlow<LedgerSelfCheckReport?> = _ledgerSelfCheckReport

    private val repoDeferred = CompletableDeferred<BookkeepingRepository>()
    private val initState = MutableStateFlow<InitState>(InitState.Loading)
    @Volatile
    private var aiAgent: AiBookkeepingAgent? = null

    private val activeSessionId = MutableStateFlow<Long?>(null)

    /** 当前查看会话的活跃 AI 任务进度（切会话或切屏不中断其他会话）。 */
    val activeChatTask: StateFlow<AiSessionTaskState?> = combine(
        activeSessionId,
        AiChatTaskManager.tasksBySession
    ) { sid, tasks ->
        tasks[sid ?: AiChatTaskManager.UNASSIGNED_SESSION_KEY]
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 其他会话在后台运行的活跃 AI 任务数。 */
    val backgroundActiveTaskCount: StateFlow<Int> = combine(
        activeSessionId,
        AiChatTaskManager.tasksBySession
    ) { sid, tasks ->
        val activeKey = sid ?: AiChatTaskManager.UNASSIGNED_SESSION_KEY
        tasks.count { (key, _) -> key != activeKey }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** 其他会话已完成但尚未查看的会话 ID 集合。 */
    val unreadCompletedSessions: StateFlow<Set<Long>> = AiChatTaskManager.unreadCompletedSessions

    /** 兼容既有流式正文订阅：当前会话任务可停止时暴露流式文本（未出正文为空串）。 */
    val streamingReply: StateFlow<String?> = activeChatTask.map { task ->
        task?.takeIf { it.canStop }?.streamingText
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _toastEvent = MutableStateFlow<ToastEvent?>(null)
    /** 独立于 TuanJiUiState：弹/消 Snackbar（含可撤销动作）不触发整个主树和 5 个 Tab 重组。 */
    val toastEvent: StateFlow<ToastEvent?> = _toastEvent
    private val safetySnapshotCount = MutableStateFlow(0)
    private val confirmingDraftKeys = ConcurrentHashMap.newKeySet<String>()
    private val memoryUndoSnapshots = ConcurrentHashMap<String, MemoryUndoSnapshot>()
    private val _activeMemoryUndoTokens = MutableStateFlow<Set<String>>(emptySet())
    val activeMemoryUndoTokens: StateFlow<Set<String>> = _activeMemoryUndoTokens
    private val memorySubjects = ConcurrentHashMap<Long, String>()

    private data class ChatConversationContext(
        val sessionId: Long,
        val ledgerEpoch: Long,
        val state: ConversationState
    )

    private data class PendingOnlineSend(
        val text: String,
        val imageUri: Uri?,
        val sessionId: Long?,
        val scopes: AiSendScopes,
        val provider: AiProviderEntity,
        val consent: TextConsent?
    )

    private val textGrants = application.getSharedPreferences("ai_text_grants", 0)

    fun resetAiTextGrants() {
        cancelChatGeneration()
        textGrants.edit { clear() }
        showToast("已重置在线 AI 首次告知，下次联网前会重新提示")
    }

    private val pendingAiSendPreview = MutableStateFlow<AiSendPreview?>(null)
    private val localLedgerHarnessEnabled = MutableStateFlow(false)
    private val pendingHarnessConfirmation = MutableStateFlow<PendingHarnessConfirmationUi?>(null)
    private val pendingHarnessCommandsBySession = ConcurrentHashMap<Long, PendingHarnessCommand>()
    private val restoredAiInputText = MutableStateFlow<String?>(null)
    // 只在显式换会话时重建输入区，首次发送分配会话 ID 不打断下一笔输入。
    private val composerGeneration = MutableStateFlow(0L)
    val chatComposerGeneration: StateFlow<Long> = composerGeneration

    private fun resetComposerOnSessionSwitch() {
        // 切会话只清理当前输入框与待发送预览，绝不取消其他会话在后台运行的 AI 任务。
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        syncHarnessConfirmationForActiveSession()
        restoredAiInputText.value = null
        composerGeneration.value++
    }

    private fun syncHarnessConfirmationForActiveSession() {
        val sid = activeSessionId.value
        val pending = sid?.let { pendingHarnessCommandsBySession[it] }
        pendingHarnessConfirmation.value = pending?.let {
            PendingHarnessConfirmationUi(
                confirmationId = it.challenge.confirmationId,
                title = it.challenge.title,
                summary = it.challenge.summary,
                affectedCount = it.challenge.affectedCount,
                irreversible = it.challenge.irreversible,
                highRisk = it.challenge.irreversible || it.command.risk == com.tuanji.bookkeeping.domain.LedgerOperationRisk.DESTRUCTIVE
            )
        }
    }

    /** A10：发送前等待用户确认的在线请求；拒绝/锁屏/切会话即丢弃，不发起网络请求。 */
    @Volatile
    private var pendingOnlineSend: PendingOnlineSend? = null

    /** A09：按会话隔离多轮指代上下文；锁定、清库、恢复备份/快照后全量清空。 */
    private val chatConversationContexts = ConcurrentHashMap<Long, ChatConversationContext>()

    private fun clearMemoryUndoState() {
        memoryUndoSnapshots.clear()
        _activeMemoryUndoTokens.value = emptySet()
        memorySubjects.clear()
    }

    private fun resetChatConversationContext() {
        cancelChatGeneration()
        AiChatTaskManager.clearAllUnreadAndNotifications()
        chatConversationContexts.clear()
        clearMemoryUndoState()
        // 预览期间被锁定/清库时，把还没发送的输入还给输入框，避免静默丢失
        pendingOnlineSend?.takeIf { it.text.isNotBlank() }?.let { restoredAiInputText.value = it.text }
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        pendingHarnessCommandsBySession.clear()
        pendingHarnessConfirmation.value = null
    }

    private fun validConversationStateFor(sessionId: Long, ledgerEpoch: Long): ConversationState {
        val ctx = chatConversationContexts[sessionId]
        val raw = if (ctx != null && ctx.ledgerEpoch == ledgerEpoch) ctx.state else null
        return validConversationState(raw, sessionId, ledgerEpoch)
    }

    private fun storeConversationState(sessionId: Long, ledgerEpoch: Long, state: ConversationState) {
        val current = chatConversationContexts[sessionId]
            ?.takeIf { it.ledgerEpoch == ledgerEpoch }
            ?.state
        val merged = mergeConversationStateAfterTurn(current, state, sessionId, ledgerEpoch)
        chatConversationContexts[sessionId] = ChatConversationContext(
            sessionId = sessionId,
            ledgerEpoch = ledgerEpoch,
            state = merged
        )
    }

    private fun markConversationDraftSaved(sessionId: Long, draftId: String, saved: Boolean) {
        val ctx = chatConversationContexts[sessionId] ?: return
        val active = ctx.state.activeDraft ?: return
        if (active.draftId != draftId) return
        chatConversationContexts[sessionId] = ctx.copy(
            state = ctx.state.copy(
                activeDraftSaved = saved,
                awaitingAccountCandidates = if (saved) emptyList() else ctx.state.awaitingAccountCandidates
            )
        )
    }

    private val _isAppLocked = MutableStateFlow(appLockStore.isLockEnabledSync())
    val isAppLocked: StateFlow<Boolean> = _isAppLocked
    private val _appLockNotice = MutableStateFlow<String?>(null)
    val appLockNotice: StateFlow<String?> = _appLockNotice

    val providerTestResult = MutableStateFlow<Pair<Long, LlmCallResult>?>(null)
    val isTestingProvider = MutableStateFlow(false)
    val modelFetchState = MutableStateFlow(ModelFetchUiState())
    /** 导入账单向导状态常驻 ViewModel，横竖屏/切后台/配置重建不再丢失解析预览与修改。 */
    private val _billImportWizardState = MutableStateFlow(BillImportWizardState())
    val billImportWizardState: StateFlow<BillImportWizardState> = _billImportWizardState

    val uiState: StateFlow<TuanJiUiState> = initState.flatMapLatest { st ->
        when (st) {
            is InitState.Ready -> buildUiStateFlow(st.repo).map { it.copy(isLoading = false, initError = null) }
            is InitState.Failed -> flowOf(TuanJiUiState(isLoading = true, initError = st.message))
            InitState.Loading -> flowOf(TuanJiUiState(isLoading = true))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TuanJiUiState(isLoading = true))

    private sealed interface InitState {
        data object Loading : InitState
        data class Ready(val repo: BookkeepingRepository) : InitState
        data class Failed(val message: String) : InitState
    }

    init {
        initialize()
    }

    /** 初始化失败后由启动页“重试”按钮触发 */
    fun retryInit() {
        if (initState.value is InitState.Loading) return
        initState.value = InitState.Loading
        initialize()
    }

    private fun initialize() {
        viewModelScope.launch {
            try {
                // 加密库打开、Keystore 解密、种子写入全部放到 IO 线程，避免冷启动阻塞主线程
                val repo = withContext(Dispatchers.IO) { openRepositoryWithRecovery() }
                withContext(Dispatchers.IO) {
                    repo.ensureSeeded()
                    runCatchingCancellable { repo.generateDueRecurringOccurrences() }
                }
                databaseEncryptedState.value =
                    DatabaseEncryptionManager.isDatabaseEncryptedFile(appContext, "tuanji_bookkeeping.db")
                aiAgent = AiBookkeepingAgent(repo)
                repoDeferred.complete(repo)
                localLedgerHarnessEnabled.value = repo.getLocalHarnessGrant() != null
                initState.value = InitState.Ready(repo)
                refreshSafetySnapshotCount(repo)
                listenerAuthorizedState.value = CaptureSettingsStore.isNotificationListenerAuthorized(appContext)
                accessibilityAuthorizedState.value = CaptureSettingsStore.isAccessibilityServiceAuthorized(appContext)
                DatabaseEncryptionManager.consumeQuarantineNotice()?.let { notice ->
                    showToast(notice)
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                initState.value = InitState.Failed(err.message?.takeIf { it.isNotBlank() } ?: "账本初始化失败")
            }
        }
    }

    /**
     * Room/SQLCipher 只打开一次；若密钥错误或文件损坏，隔离原库后重建单例重试一次。
     * 迁移 SQL 等非加密库打开异常直接抛出，不误隔离用户数据。
     */
    private fun openRepositoryWithRecovery(): BookkeepingRepository {
        return try {
            val db = TuanJiDatabase.getInstance(appContext)
            db.openHelper.writableDatabase
            BookkeepingRepository(appContext, db)
        } catch (err: Throwable) {
            if (err is CancellationException) throw err
            if (!DatabaseEncryptionManager.isEncryptedDatabaseOpenFailure(err)) throw err
            TuanJiDatabase.resetInstance()
            DatabaseEncryptionManager.quarantineAfterOpenFailure(appContext, "tuanji_bookkeeping.db")
            val db = TuanJiDatabase.getInstance(appContext)
            db.openHelper.writableDatabase
            BookkeepingRepository(appContext, db)
        }
    }

    private suspend fun awaitRepo(): BookkeepingRepository? =
        runCatchingCancellable { repoDeferred.await() }.getOrNull()

    private fun buildUiStateFlow(repo: BookkeepingRepository): Flow<TuanJiUiState> {
        val activeDictsFlow = combine(
            repo.categories,
            repo.ledgers,
            repo.people,
            repo.platforms,
            repo.paymentAccounts
        ) { cats, leds, ppl, plats, accs ->
            BaseDicts(cats, leds, ppl, plats, accs)
        }
        val allDictsFlow = combine(
            repo.allCategories,
            repo.allLedgers,
            repo.allPeople,
            repo.allPlatforms,
            repo.allPaymentAccounts
        ) { cats, leds, ppl, plats, accs ->
            BaseDicts(cats, leds, ppl, plats, accs)
        }
        val combinedDictsFlow = combine(activeDictsFlow, allDictsFlow) { active, all ->
            active to all
        }
        val recordsCoreFlow = combine(
            repo.deletedTransactions,
            repo.deletedEvents,
            repo.snapshotPeriods,
            repo.amortizationItems,
            repo.ledgerOverview
        ) { deletedTxs, deletedEvents, snaps, amorts, overview ->
            CoreRecordsBundle(
                deletedTransactions = deletedTxs,
                deletedEvents = deletedEvents,
                snapshotPeriods = snaps,
                amortizationItems = amorts,
                ledgerOverview = overview
            )
        }
        val planningFlow = combine(
            repo.recurringBills,
            repo.recurringOccurrences,
            repo.events,
            repo.eventBalances,
            repo.recentTransactions
        ) { bills, occurrences, events, balances, recentTransactions ->
            PlanningBundle(bills, occurrences, events, balances, recentTransactions)
        }
        val recordsDataFlow = combine(
            recordsCoreFlow,
            repo.aiProviders,
            repo.budgets,
            repo.templates,
            planningFlow
        ) { core, provs, budgets, templates, planning ->
            RecordsBundle(
                deletedTransactions = core.deletedTransactions,
                deletedEvents = core.deletedEvents,
                snapshotPeriods = core.snapshotPeriods,
                amortizationItems = core.amortizationItems,
                aiProviders = provs,
                budgets = budgets,
                ledgerOverview = core.ledgerOverview,
                templates = templates,
                recurringBills = planning.bills,
                recurringOccurrences = planning.occurrences,
                events = planning.events,
                eventBalances = planning.balances,
                recentTransactions = planning.recentTransactions
            )
        }
        // 只订阅当前会话的消息，不再把全库聊天记录拉进内存后逐帧 filter。
        // 切换会话时 flatMapLatest 会取消上一条 Flow 并切到新会话。
        val activeMessagesFlow = activeSessionId.flatMapLatest { sid ->
            if (sid == null) flowOf(emptyList()) else repo.observeMessagesForSession(sid)
        }
        val activeSessionThinkingFlow = combine(
            activeSessionId,
            AiChatTaskManager.tasksBySession
        ) { sid, tasks ->
            tasks.containsKey(sid ?: AiChatTaskManager.UNASSIGNED_SESSION_KEY)
        }.distinctUntilChanged()
        val chatDataFlow = combine(
            repo.chatSessions,
            activeSessionId,
            activeMessagesFlow,
            activeSessionThinkingFlow
        ) { sessions, activeId, msgs, thinking ->
            ChatBundle(sessions, activeId, msgs, thinking)
        }
        val memoryFlow = combine(
            repo.memorySettings,
            repo.memoryAliases,
            repo.memoryRules,
            repo.memoryEvidence
        ) { settings, aliases, rules, evidence ->
            MemoryBundle(settings, aliases, rules, evidence)
        }
        val toastFlow = combine(
            safetySnapshotCount,
            pendingAiSendPreview,
            restoredAiInputText,
            localLedgerHarnessEnabled,
            pendingHarnessConfirmation
        ) { snapCount, sendPreview, restoredText, harnessEnabled, harnessConfirm ->
            ToastBundle(snapCount, sendPreview, restoredText, harnessEnabled, harnessConfirm)
        }
        val reviewAdminFlow = combine(
            reviewDraftStore.drafts,
            captureSettingsStore.settings,
            listenerAuthorizedState,
            accessibilityAuthorizedState,
            combine(NotificationCaptureService.connection, AccessibilityBookkeepingService.connection) { notify, accessibility ->
                notify to accessibility
            }
        ) { drafts, capture, authorized, accessibilityAuthorized, connections ->
            ReviewAdminBundle(
                drafts = drafts,
                notificationCaptureEnabled = capture.notificationCaptureEnabled,
                notificationAllowedPackages = capture.notificationAllowedPackages,
                listenerAuthorized = authorized,
                accessibilityCaptureEnabled = capture.accessibilityCaptureEnabled,
                accessibilityAllowedPackages = capture.accessibilityAllowedPackages,
                accessibilityAiClassifyEnabled = capture.accessibilityAiClassifyEnabled,
                accessibilityAllowDetailPage = capture.accessibilityAllowDetailPage,
                floatingBallTapScreenCapture = capture.floatingBallTapScreenCapture,
                accessibilityAuthorized = accessibilityAuthorized,
                notificationConnected = connections.first,
                accessibilityConnected = connections.second
            )
        }
        val transientFlow = combine(toastFlow, memoryFlow, reviewAdminFlow, databaseEncryptedState) { toastData, memory, admin, encrypted ->
            TransientUiBundle(
                safetySnapshotCount = toastData.safetySnapshotCount,
                pendingPreview = toastData.pendingPreview,
                restoredInputText = toastData.restoredInputText,
                localLedgerHarnessEnabled = toastData.localLedgerHarnessEnabled,
                pendingHarnessConfirmation = toastData.pendingHarnessConfirmation,
                memory = memory,
                admin = admin,
                databaseEncrypted = encrypted
            )
        }
        return combine(
            themePrefs.userPrefs,
            combinedDictsFlow,
            recordsDataFlow,
            chatDataFlow,
            transientFlow
        ) { prefs: UserAppPrefs, (dicts, allDicts), recs, chat, transient ->
            TuanJiUiState(
                themeId = prefs.themeId,
                lastPaymentAccountId = prefs.lastPaymentAccountId,
                budgets = recs.budgets,
                nestNickname = prefs.nestNickname,
                lastBackupAtMillis = prefs.lastBackupAtMillis,
                lastBackupTxCount = prefs.lastBackupTxCount,
                databaseEncrypted = transient.databaseEncrypted,
                hideAssetAmounts = prefs.hideAssetAmounts,
                aiReminders = prefs.aiReminders,
                floatingBallEnabled = prefs.floatingBallEnabled,
                appLockEnabled = prefs.appLockEnabled && appLockStore.hasPin(),
                biometricUnlockEnabled = prefs.biometricUnlockEnabled,
                blockScreenshotsEnabled = prefs.blockScreenshotsEnabled,
                hideInRecentsEnabled = prefs.hideInRecentsEnabled,
                hasCompletedOnboarding = prefs.hasCompletedOnboarding,
                pinnedSessionIds = prefs.pinnedSessionIds,
                safetySnapshotCount = transient.safetySnapshotCount,
                categories = dicts.categories,
                ledgers = dicts.ledgers,
                people = dicts.people,
                platforms = dicts.platforms,
                paymentAccounts = dicts.paymentAccounts,
                allCategories = allDicts.categories,
                allLedgers = allDicts.ledgers,
                allPeople = allDicts.people,
                allPlatforms = allDicts.platforms,
                allPaymentAccounts = allDicts.paymentAccounts,
                ledgerOverview = recs.ledgerOverview,
                deletedTransactions = recs.deletedTransactions,
                deletedEvents = recs.deletedEvents,
                snapshotPeriods = recs.snapshotPeriods,
                amortizationItems = recs.amortizationItems,
                templates = recs.templates,
                recurringBills = recs.recurringBills,
                recurringOccurrences = recs.recurringOccurrences,
                events = recs.events,
                eventBalances = recs.eventBalances,
                recentTransactions = recs.recentTransactions,
                aiProviders = recs.aiProviders,
                chatSessions = chat.sessions,
                activeSessionId = chat.activeSessionId,
                activeChatMessages = chat.activeMessages,
                isAiThinking = chat.isThinking,
                aiSendScopes = prefs.aiSendScopes,
                pendingAiSendPreview = transient.pendingPreview,
                localLedgerHarnessEnabled = transient.localLedgerHarnessEnabled,
                pendingHarnessConfirmation = transient.pendingHarnessConfirmation,
                restoredAiInputText = transient.restoredInputText,
                memorySettings = transient.memory.settings,
                memoryAliases = transient.memory.aliases,
                memoryRules = transient.memory.rules,
                memoryEvidence = transient.memory.evidence,
                reviewDrafts = transient.admin.drafts,
                notificationCaptureEnabled = transient.admin.notificationCaptureEnabled,
                notificationAllowedPackages = transient.admin.notificationAllowedPackages,
                notificationListenerAuthorized = transient.admin.listenerAuthorized,
                accessibilityCaptureEnabled = transient.admin.accessibilityCaptureEnabled,
                accessibilityAllowedPackages = transient.admin.accessibilityAllowedPackages,
                accessibilityAiClassifyEnabled = transient.admin.accessibilityAiClassifyEnabled,
                accessibilityAllowDetailPage = transient.admin.accessibilityAllowDetailPage,
                floatingBallTapScreenCapture = transient.admin.floatingBallTapScreenCapture,
                accessibilityServiceAuthorized = transient.admin.accessibilityAuthorized,
                notificationConnected = transient.admin.notificationConnected,
                accessibilityConnected = transient.admin.accessibilityConnected
            )
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    private fun refreshSafetySnapshotCount(repo: BookkeepingRepository) {
        viewModelScope.launch {
            safetySnapshotCount.value = runCatchingCancellable { repo.listSafetySnapshots().size }.getOrDefault(0)
        }
    }

    fun clearToast(eventId: Long? = null) {
        if (eventId == null || _toastEvent.value?.id == eventId) {
            _toastEvent.value = null
        }
    }

    fun showToast(msg: String) {
        _toastEvent.value = ToastEvent(message = msg)
    }

    fun showUndoToast(msg: String, actionLabel: String = "撤销", onAction: () -> Unit) {
        _toastEvent.value = ToastEvent(
            message = msg,
            actionLabel = actionLabel,
            onAction = onAction
        )
    }

    fun setAiReminders(enabled: Boolean) {
        viewModelScope.launch { themePrefs.setAiReminders(enabled) }
    }

    private suspend fun applyAppAction(
        repo: BookkeepingRepository, message: AiChatMessageEntity, undo: Boolean = false
    ): AiChatMessageEntity {
        if (message.payloadType != ChatPayloadType.TEXT) return message
        val meta = AiDraftPayloadCodec.decodeTextMeta(message.payloadJson) ?: return message
        val action = meta.appAction ?: return message
        if (action.action == "OPEN") return message
        val prefs = themePrefs.userPrefs.first()
        val before = when (action.action) {
            "SET_THEME" -> prefs.themeId.name
            "HIDE_ASSETS" -> prefs.hideAssetAmounts.toString()
            "SET_BUDGET" -> (repo.budgets.first().firstOrNull {
                it.yearMonth == action.month && it.categoryId == 0L
            }?.amountCents ?: 0L).toString()
            else -> error("无法识别的设置")
        }
        if (undo) require(before == action.value) { "此项已再次修改，保留最新设置" }
        val value = if (undo) checkNotNull(action.previous) else action.value
        if (value != before) when (action.action) {
            "SET_THEME" -> {
                themePrefs.setTheme(AppThemeId.valueOf(value))
                QuickBookkeepingWidgetProvider.requestRefresh(getApplication<Application>())
            }
            "HIDE_ASSETS" -> themePrefs.setHideAssetAmounts(value.toBooleanStrict())
            "SET_BUDGET" -> if (value == "0" && undo) repo.deleteBudget(action.month, 0L)
                else repo.upsertBudget(action.month, 0L, value.toLong())
        }
        val next = if (undo || value == before) null else action.copy(previous = before)
        return message.copy(content = if (undo) "已撤销本次调整" else message.content,
            payloadJson = AiDraftPayloadCodec.encodeTextMeta(meta.copy(appAction = next, localQuery = true)))
    }

    fun undoAppAction(message: AiChatMessageEntity) {
        runRepoWrite("无法撤销") { repo ->
            val current = repo.getMessagesForSession(message.sessionId).firstOrNull { it.id == message.id }
            require(current == message && current.sessionId == activeSessionId.value) { "消息已变化" }
            repo.updateChatMessage(applyAppAction(repo, message, undo = true))
        }
    }

    fun setTheme(themeId: AppThemeId) {
        viewModelScope.launch {
            themePrefs.setTheme(themeId)
            // 悬浮球服务通过 ThemePreferences.selectedTheme 实时响应主题变更；小组件显式请求刷新
            QuickBookkeepingWidgetProvider.requestRefresh(getApplication<Application>())
        }
    }

    fun setBudget(yearMonth: String, categoryId: Long, cents: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            if (cents <= 0L) {
                repo.deleteBudget(yearMonth, categoryId)
                showToast(if (categoryId == 0L) "已关闭该月总预算" else "已移除该月分类预算")
            } else {
                repo.upsertBudget(yearMonth, categoryId, cents)
                showToast(if (categoryId == 0L) "该月总预算已设为 ${FormatUtils.formatYuan(cents)}" else "分类预算已保存")
            }
        }
    }

    fun copyBudgetsFromPreviousMonth(yearMonth: String) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.copyBudgetsFromPreviousMonth(yearMonth) }
                .onSuccess { copied ->
                    showToast(if (copied > 0) "已沿用上月预算（$copied 项），可继续修改本月" else "上月没有可沿用的预算")
                }
                .onFailure { err -> showToast("沿用失败：${err.message ?: "未知错误"}") }
        }
    }

    fun setNestNickname(name: String) {
        val trimmed = name.trim().take(20)
        viewModelScope.launch {
            themePrefs.setNestNickname(trimmed)
            showToast("账本昵称已更新")
        }
    }

    // === Backup, Export & Data Management ===
    /** 换机加密备份导出：用户自设密码，加密信封才写入目标文件。 */
    fun exportEncryptedBackupToUri(uri: Uri, password: String) {
        if (password.length < 6) {
            showToast("备份密码至少 6 位")
            return
        }
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable {
                val encryptedText = repo.exportEncryptedBackupJson(password)
                repo.writeTextToUri(uri, encryptedText).getOrThrow()
                val txCount = repo.countActiveTransactions()
                themePrefs.setLastBackupSnapshot(System.currentTimeMillis(), txCount)
            }.onSuccess {
                showToast("已导出加密换机备份 ✅ 请牢记密码")
            }.onFailure { err ->
                showToast("备份失败：${err.message ?: "未知错误"}")
            }
        }
    }

    /** 明文 JSON 导出：仅经界面明文风险确认后调用。 */
    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable {
                val jsonText = repo.exportBackupJson()
                repo.writeTextToUri(uri, jsonText).getOrThrow()
                val txCount = repo.countActiveTransactions()
                themePrefs.setLastBackupSnapshot(System.currentTimeMillis(), txCount)
            }.onSuccess {
                showToast("明文备份已导出，请注意保管文件")
            }.onFailure { err ->
                showToast("备份失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun importBackupFromUri(
        uri: Uri,
        password: String? = null,
        onComplete: (String?) -> Unit = {}
    ) {
        cancelChatGeneration()
        viewModelScope.launch {
            val repo = awaitRepo() ?: run { onComplete("账本还在加载中，请稍后再试"); return@launch }
            runCatchingCancellable {
                val raw = repo.readTextFromUri(uri).getOrThrow()
                repo.importBackupJson(raw, password)
            }.onSuccess { summary ->
                resetChatConversationContext()
                clearMemoryUndoState()
                reviewDraftStore.clearAll()
                accessibilityDiagnosticsStore.clear()
                refreshSafetySnapshotCount(repo)
                showToast("恢复成功：${summary.transactionCount} 笔账单 · ${summary.snapshotCount} 期盘点 · ${summary.amortizationCount} 件物品")
                onComplete(null)
            }.onFailure { err ->
                val message = err.message ?: "文件格式错误"
                showToast("恢复失败：$message")
                onComplete(message)
            }
        }
    }

    fun restoreLatestSafetySnapshot() {
        cancelChatGeneration()
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable {
                repo.restoreLatestSafetySnapshot()
            }.onSuccess { res ->
                if (res == null) {
                    showToast("暂无可恢复的本地自动快照")
                } else {
                    val (_, summary) = res
                    resetChatConversationContext()
                    clearMemoryUndoState()
                    reviewDraftStore.clearAll()
                    accessibilityDiagnosticsStore.clear()
                    showToast("已从本地快照恢复 ${summary.transactionCount} 笔账单 · ${summary.snapshotCount} 期盘点")
                }
            }.onFailure { err ->
                showToast("快照恢复失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun exportCsvToUri(uri: Uri) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable {
                val csv = repo.exportBillsCsv()
                repo.writeTextToUri(uri, csv).getOrThrow()
            }.onSuccess {
                showToast("账单 CSV 已导出，可直接用 Excel 打开 ✅")
            }.onFailure { err ->
                showToast("导出失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun loadDemoData() {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.populateDemoData() }
                .onSuccess { showToast("已载入体验示例数据") }
                .onFailure { err -> showToast("载入失败：${err.message ?: "未知错误"}") }
        }
    }

    fun clearAllUserRecords() {
        cancelChatGeneration()
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable {
                repo.clearUserRecordsOnly()
            }.onSuccess {
                activeSessionId.value = null
                resetChatConversationContext()
                clearMemoryUndoState()
                reviewDraftStore.clearAll()
                accessibilityDiagnosticsStore.clear()
                refreshSafetySnapshotCount(repo)
                showToast("已清空记录（清空前已自动留存本机加密快照）")
            }.onFailure { err ->
                showToast("清空已取消：${err.message ?: "自动快照保护失败"}")
            }
        }
    }

    // === AI Chat Sessions & History ===
    fun clearCurrentContext() {
        val sid = activeSessionId.value ?: return
        if (AiChatTaskManager.activeTaskForSession(sid) != null) {
            showToast("请先停止当前任务，再清空上下文")
            return
        }
        runRepoWrite("清空上下文失败") { repo ->
            val boundary = AiChatMessageEntity(
                sessionId = sid, role = ChatRole.ASSISTANT,
                content = "已清空任务上下文，历史记录与记账习惯仍保留。",
                payloadJson = AiDraftPayloadCodec.encodeTextMeta(AiTextMessagePayload(contextReset = true))
            )
            if (repo.insertChatMessage(boundary) >= 0L) {
                chatConversationContexts.remove(sid)
                memorySubjects.remove(sid)
                pendingHarnessCommandsBySession.remove(sid)
                if (activeSessionId.value == sid) resetComposerOnSessionSwitch()
            }
        }
    }

    fun startNewChatSession() {
        activeSessionId.value = null
        resetComposerOnSessionSwitch()
    }

    fun selectChatSession(sessionId: Long) {
        AiChatTaskManager.markSessionViewed(sessionId)
        if (activeSessionId.value == sessionId) {
            syncHarnessConfirmationForActiveSession()
            return
        }
        activeSessionId.value = sessionId
        resetComposerOnSessionSwitch()
    }

    /** 点击后台完成通知直达会话前校验存在性，避免已删/恢复备份后跳入空会话。 */
    fun openChatSessionFromNotification(sessionId: Long) {
        AiChatTaskManager.markSessionViewed(sessionId)
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val exists = runCatchingCancellable { repo.getChatSession(sessionId) != null }.getOrDefault(false)
            if (exists) {
                selectChatSession(sessionId)
            } else {
                startNewChatSession()
                showToast("原对话已不存在")
            }
        }
    }

    suspend fun loadChatHistoryMessages(): List<AiChatMessageEntity> =
        runCatchingCancellable { awaitRepo()?.getAllChatMessagesForHistory() }.getOrNull().orEmpty()

    fun deleteChatSession(sessionId: Long) {
        AiChatTaskManager.stopSession(sessionId, requireStoppable = false)
        chatConversationContexts.remove(sessionId)
        memorySubjects.remove(sessionId)
        pendingHarnessCommandsBySession.remove(sessionId)
        AiChatTaskManager.markSessionViewed(sessionId)
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteChatSession(sessionId) }
                .onFailure { showToast("删除失败：${it.message ?: "未知错误"}"); return@launch }
            themePrefs.removePinnedSession(sessionId)
            if (activeSessionId.value == sessionId) {
                activeSessionId.value = null
                resetComposerOnSessionSwitch()
            }
            showToast("已删除会话（已入账账单保留）")
        }
    }

    fun renameChatSession(sessionId: Long, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.renameChatSession(sessionId, trimmed) }
                .onSuccess { showToast("会话名称已更新") }
                .onFailure { showToast("重命名失败：${it.message ?: "未知错误"}") }
        }
    }

    fun togglePinnedSession(sessionId: Long) {
        viewModelScope.launch {
            themePrefs.togglePinnedSession(sessionId)
        }
    }

    fun setOnboardingCompleted(completed: Boolean) {
        viewModelScope.launch {
            themePrefs.setOnboardingCompleted(completed)
        }
    }

    fun observeTransactionsForLedger(ledgerId: Long): Flow<List<TransactionWithDetails>> = flow {
        val repo = awaitRepo()
        if (repo == null) emit(emptyList()) else emitAll(repo.observeTransactionsForLedger(ledgerId))
    }

    /** 只由本次文件预览确认触发，不使用或更新纯文字授权。 */
    fun sendChatDocument(text: String, statement: BillDocument, approved: TuanJiUiState): Boolean {
        val provider = approved.onlineProvider ?: return false
        if (AiChatTaskManager.activeTaskForSession(approved.activeSessionId) != null ||
            pendingOnlineSend != null || !uiState.value.aiEnabled || !AiRequestPolicy.shouldCallOnline(provider)
        ) return false
        if (statement.pages.isNotEmpty() && (!provider.supportsVision || !approved.aiSendScopes.sendImages)) return false
        if (DialogueEngine.noWriteReply(text) != null || MemoryCommandParser.parse(text) != null) {
            showToast("本地指令请单独发送，文件仍在输入框中")
            return false
        }
        executeChatSend(text, null, true, approved.aiSendScopes, approved.activeSessionId, provider, statement = statement)
        return true
    }

    fun clearChatFilters(message: AiChatMessageEntity) {
        if (AiChatTaskManager.activeTaskForSession(message.sessionId) != null ||
            pendingOnlineSend != null || activeSessionId.value != message.sessionId
        ) return
        val reset = AiDraftPayloadCodec.decodeAnalysis(message.payloadJson)?.reset ?: return
        executeChatSend("取消筛选", null, false, uiState.value.aiSendScopes, message.sessionId, clearFilters = reset)
    }

    fun sendChatPrompt(text: String, pickedImageUri: Uri?) {
        val targetSessionId = activeSessionId.value
        if ((text.isBlank() && pickedImageUri == null) ||
            AiChatTaskManager.activeTaskForSession(targetSessionId) != null
        ) return
        if (pendingOnlineSend != null) return
        val stateNow = uiState.value
        val provider = stateNow.onlineProvider
        val scopes = stateNow.aiSendScopes
        val hasPendingDraft = targetSessionId?.let { chatConversationContexts[it] }
            ?.state?.pendingDraft != null
        val providerReady = stateNow.aiEnabled && AiRequestPolicy.shouldCallOnline(provider, allowNetwork = true)
        if (pickedImageUri == null && targetSessionId != null && TurnPlanner.isCancelPendingDraftsIntent(text)) {
            cancelPendingAiDrafts(text, targetSessionId)
            return
        }
        if (pickedImageUri == null && InsightRequest.parse(text) != null) {
            executeChatSend(text, null, allowNetwork = false, scopes, targetSessionId)
            return
        }
        when (TurnPlanner.planPreTurn(text, hasImage = pickedImageUri != null, hasPendingDraft = hasPendingDraft)) {
            is PreTurnDecision.NoWrite,
            is PreTurnDecision.Blocked,
            is PreTurnDecision.Memory -> {
                executeChatSend(text, pickedImageUri, allowNetwork = false, scopes, targetSessionId)
                return
            }
            is PreTurnDecision.OffTopic -> if (!providerReady) {
                executeChatSend(text, pickedImageUri, allowNetwork = false, scopes, targetSessionId)
                return
            }
            PreTurnDecision.Harness -> {
                if (!stateNow.localLedgerHarnessEnabled) {
                    executeChatSend(text, null, allowNetwork = false, scopes, targetSessionId)
                    return
                }
                if (stateNow.aiEnabled && AiRequestPolicy.shouldCallOnline(provider, allowNetwork = true)) {
                    val p = provider!!
                    val noticeConsent = TextConsent.forProviderNotice(p)
                    if (noticeConsent.coveredBy(textGrants.getStringSet(noticeConsent.key, null))) {
                        executeChatSend(text, null, allowNetwork = true, scopes, targetSessionId, approvedProvider = p)
                    } else {
                        pendingOnlineSend = PendingOnlineSend(text, null, targetSessionId, scopes, p, noticeConsent)
                        pendingAiSendPreview.value = AiRequestPolicy.previewProviderNotice(p)
                    }
                    return
                }
                executeChatSend(text, null, allowNetwork = false, scopes, targetSessionId)
                return
            }
            PreTurnDecision.Continue -> Unit
        }
        if (stateNow.aiEnabled && AiRequestPolicy.shouldCallOnline(provider, allowNetwork = true)) {
            val p = provider!!
            // 未预览的图文在这里停止，不能因附件读取失败而改发纯文字。
            if (pickedImageUri != null && (!p.supportsVision || !scopes.sendImages)) {
                val reason = if (!scopes.sendImages) "尚未开启「图片识图」授权" else "当前服务商不支持识图"
                stopImageSend(text, "$reason，本次未发送")
                return
            }
            if (pickedImageUri == null) {
                // 预览与 Agent 共用 TurnPlanner 判定，避免两套描述/预览不一致
                val route = previewLocalTurnRoute(text, targetSessionId, stateNow)
                if (route == ChatTurnRoute.LOCAL_ONLY) {
                    executeChatSend(
                        text = text,
                        pickedImageUri = null,
                        allowNetwork = false,
                        scopes = scopes,
                        targetSessionId = targetSessionId
                    )
                    return
                }
                val consent = TextConsent.forProviderNotice(p)
                if (consent.coveredBy(textGrants.getStringSet(consent.key, null))) {
                    executeChatSend(text, null, true, scopes, targetSessionId, p)
                    return
                }
                pendingOnlineSend = PendingOnlineSend(text, null, targetSessionId, scopes, p, consent)
                pendingAiSendPreview.value = AiRequestPolicy.previewProviderNotice(p)
                return
            }
            val preview = AiRequestPolicy.preview(
                provider = p,
                scopes = scopes,
                hasImage = true,
                hasHistory = targetSessionId != null && scopes.sendHistory,
                peopleCount = stateNow.people.count { it.parentId != null }
            )
            pendingOnlineSend = PendingOnlineSend(text, pickedImageUri, targetSessionId, scopes, p, null)
            pendingAiSendPreview.value = preview
            return
        }
        // 没有在线服务商时固定本地处理，即使稍后切换服务商也不能绕过预览。
        executeChatSend(
            text = text,
            pickedImageUri = pickedImageUri,
            allowNetwork = false,
            scopes = scopes,
            targetSessionId = targetSessionId
        )
    }

    /** 取消当前会话中所有未入账的 AI 草稿，保留聊天卡片供审计，不触碰已入账流水。 */
    fun cancelPendingAiDrafts(text: String, sessionId: Long? = activeSessionId.value) {
        val sid = sessionId ?: return
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val messages = repo.getMessagesForSession(sid)
            var cancelledCount = 0
            messages.filter { it.role == ChatRole.ASSISTANT && it.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS }
                .forEach { message ->
                    val payload = AiDraftPayloadCodec.decode(message.payloadJson) ?: return@forEach
                    var changed = false
                    val drafts = payload.drafts.map { draft ->
                        if (!draft.saved && !draft.cancelled) {
                            changed = true
                            cancelledCount += 1
                            draft.copy(cancelled = true, revision = draft.revision + 1)
                        } else draft
                    }
                    if (changed) {
                        repo.updateChatMessage(message.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(drafts = drafts))))
                    }
                }
            val userMessage = AiChatMessageEntity(
                sessionId = sid,
                role = ChatRole.USER,
                content = text,
                payloadJson = AiDraftPayloadCodec.encodeTextMeta(AiTextMessagePayload(localOnly = true)),
                payloadType = ChatPayloadType.TEXT
            )
            if (repo.insertChatMessage(userMessage) < 0L) return@launch
            val reply = if (cancelledCount > 0) {
                "已取消 $cancelledCount 笔未入账草稿，已入账的账单不受影响。"
            } else {
                "当前会话没有可取消的未入账草稿。"
            }
            repo.insertChatMessage(
                AiChatMessageEntity(
                    sessionId = sid,
                    role = ChatRole.ASSISTANT,
                    content = reply,
                    payloadJson = AiDraftPayloadCodec.encodeTextMeta(AiTextMessagePayload(localOnly = true)),
                    payloadType = ChatPayloadType.TEXT
                )
            )
            val epoch = repo.currentLedgerEpoch()
            chatConversationContexts[sid]?.takeIf { it.ledgerEpoch == epoch }?.let { current ->
                chatConversationContexts[sid] = current.copy(
                    state = current.state.copy(
                        pendingDraft = null,
                        activeDraft = null,
                        activeDraftSaved = false,
                        activeDraftAmbiguous = false,
                        awaitingAccountCandidates = emptyList()
                    )
                )
            }
            showToast(if (cancelledCount > 0) "已取消 $cancelledCount 笔草稿" else "当前没有可取消的草稿")
        }
    }

    /** 卡片上的手工入口只取消当前卡片，避免误伤同一会话里的其他草稿。 */
    fun cancelAiDraftCard(message: AiChatMessageEntity) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val latest = repo.getMessagesForSession(message.sessionId).firstOrNull { it.id == message.id } ?: return@launch
            val payload = AiDraftPayloadCodec.decode(latest.payloadJson) ?: return@launch
            var count = 0
            val drafts = payload.drafts.map { draft ->
                if (!draft.saved && !draft.cancelled) {
                    count += 1
                    draft.copy(cancelled = true, revision = draft.revision + 1)
                } else draft
            }
            if (count == 0) return@launch
            repo.updateChatMessage(latest.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(drafts = drafts))))
            showToast("已取消 $count 笔草稿")
        }
    }

    private fun stopImageSend(text: String, message: String) {
        if (text.isNotBlank()) restoredAiInputText.value = text
        showToast(message)
    }

    private fun previewLocalTurnRoute(
        userText: String,
        targetSessionId: Long?,
        stateNow: TuanJiUiState
    ): ChatTurnRoute {
        val ctx = targetSessionId?.let { chatConversationContexts[it] }
        val state = ctx?.state ?: ConversationState(
            sessionId = targetSessionId ?: -1L,
            ledgerEpoch = 0L
        )
        return TurnPlanner.previewLocalTurnRoute(
            userText = userText,
            state = state,
            categories = stateNow.categories,
            ledgers = stateNow.ledgers,
            people = stateNow.people,
            platforms = stateNow.platforms,
            accounts = stateNow.paymentAccounts,
            onlineModelAvailable = stateNow.aiEnabled
        )
    }

    /** 用户在发送前确认上传 */
    fun confirmAiSend(rememberText: Boolean = false) {
        val pending = pendingOnlineSend ?: return
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        val isOneTimeNotice = pending.consent?.fields?.contains(TextConsent.PROVIDER_NOTICE_FIELD) == true
        executeChatSend(
            text = pending.text,
            pickedImageUri = pending.imageUri,
            allowNetwork = true,
            scopes = pending.scopes,
            targetSessionId = pending.sessionId,
            approvedProvider = pending.provider,
            grant = pending.consent.takeIf { rememberText || isOneTimeNotice }
        )
    }

    /** 用户拒绝上传：不发起网络请求，仍用本地引擎/解析继续处理 */
    fun rejectAiSendUseLocal() {
        val pending = pendingOnlineSend ?: return
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        executeChatSend(
            text = pending.text,
            pickedImageUri = pending.imageUri,
            allowNetwork = false,
            scopes = pending.scopes,
            targetSessionId = pending.sessionId
        )
    }

    /** 取消只把当前会话的图文还给输入区，不发起请求。 */
    fun cancelAiSend(): Uri? {
        val pending = pendingOnlineSend ?: return null
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        if (pending.sessionId != activeSessionId.value) return null
        if (pending.text.isNotBlank()) restoredAiInputText.value = pending.text
        return pending.imageUri
    }

    fun consumeRestoredAiInput() {
        restoredAiInputText.value = null
    }

    fun setAiSendScope(scope: AiSendScope, enabled: Boolean) {
        if (!enabled) cancelChatGeneration()
        viewModelScope.launch {
            themePrefs.setAiSendScope(scope, enabled)
        }
    }

    fun setAiContextScopesEnabled(enabled: Boolean) {
        if (!enabled) cancelChatGeneration()
        viewModelScope.launch {
            themePrefs.setAiContextScopesEnabled(enabled)
        }
    }

    fun stopChatGeneration() {
        if (AiChatTaskManager.stopSession(activeSessionId.value, requireStoppable = true)) {
            showToast("已停止生成")
        }
    }

    private fun cancelChatGeneration() {
        AiChatTaskManager.cancelAllTasks()
    }

    private fun executeChatSend(
        text: String,
        pickedImageUri: Uri?,
        allowNetwork: Boolean,
        scopes: AiSendScopes,
        targetSessionId: Long?,
        approvedProvider: AiProviderEntity? = null,
        grant: TextConsent? = null,
        clearFilters: com.tuanji.bookkeeping.ai.QueryReset? = null,
        statement: BillDocument? = null
    ) {
        val generation = composerGeneration.value
        val started = AiChatTaskManager.launchTask(
            initialSessionId = targetSessionId,
            canStop = allowNetwork,
            initialStatus = "正在理解你的意思…"
        ) { handle ->
            try {
                val repo = awaitRepo() ?: return@launchTask null
                if (allowNetwork) {
                    if (repo.getLocalHarnessGrant() == null || approvedProvider == null || repo.getActiveAiProvider() != approvedProvider ||
                        themePrefs.userPrefs.first().aiSendScopes != scopes
                    ) {
                        if (generation == composerGeneration.value) stopImageSend(text, "服务商或授权已改变，请重新发送")
                        return@launchTask null
                    }
                    if (grant != null && pickedImageUri == null) {
                        val previous = textGrants.getStringSet(grant.key, null).orEmpty()
                        textGrants.edit { putStringSet(grant.key, previous + grant.fields) }
                    }
                }
                val localPath = if (pickedImageUri == null) null else {
                    repo.copyUriToPrivateAttachment(pickedImageUri) ?: run {
                        if (generation == composerGeneration.value) stopImageSend(text, "图片读取失败，本次未发送。请重新选择不超过 25 MB 的图片")
                        return@launchTask null
                    }
                }
                val userDisplay = if (statement != null) {
                    listOf("附件 · ${statement.name}", text).filter { it.isNotBlank() }.joinToString("\n")
                } else text.ifBlank { "上传了一张票据截图" }
                val ledgerEpoch = repo.currentLedgerEpoch()
                if (targetSessionId != null && repo.getChatSession(targetSessionId) == null) return@launchTask null
                val existingSid = targetSessionId
                val previous = if (statement == null && existingSid != null && allowNetwork && scopes.sendHistory)
                    repo.getMessagesForSession(existingSid) else emptyList()
                val mergePreview = if (localPath == null) AiLedgerHarnessBridge.resumeMerge(text, previous) else null
                val recentHistory: List<LlmHistoryTurn> = if (mergePreview == null)
                    AiChatHistoryFilter.buildOnlineHistory(previous) else emptyList()

                val userMsg = AiChatMessageEntity(
                    sessionId = existingSid ?: 0L,
                    role = ChatRole.USER,
                    content = userDisplay,
                    imagePath = localPath,
                    payloadJson = when {
                        !allowNetwork -> AiDraftPayloadCodec.encodeTextMeta(AiTextMessagePayload(localOnly = true))
                        statement != null -> AiDraftPayloadCodec.encodeTextMeta(AiTextMessagePayload(document = true))
                        else -> null
                    },
                    payloadType = ChatPayloadType.TEXT
                )
                ensureActive()
                val sid = if (existingSid == null) {
                    val title = userDisplay.replace("\n", " ").take(20)
                    val newId = repo.createChatSessionWithMessage(title, userMsg)
                    if (generation == composerGeneration.value && activeSessionId.value == null) activeSessionId.value = newId
                    newId
                } else {
                    if (repo.insertChatMessage(userMsg) < 0L) return@launchTask null
                    existingSid
                }
                handle.rebindSession(sid)
                val agent = aiAgent ?: AiBookkeepingAgent(repo).also { aiAgent = it }
                val stateBefore = validConversationStateFor(sid, ledgerEpoch)
                val turn = agent.handleUserPrompt(
                    userText = mergePreview ?: text,
                    imageLocalPath = localPath,
                    recentHistory = recentHistory,
                    conversationState = stateBefore,
                    clearFilters = clearFilters,
                    allowNetwork = allowNetwork,
                    sendScopes = scopes,
                    approvedProvider = approvedProvider,
                    fallbackMemorySubject = memorySubjects[sid],
                    statement = statement,
                    chatSessionId = sid,
                    onProgress = { progress -> handle.updateProgress(progress) },
                    onAnalysisDelta = { delta -> handle.appendStreamingDelta(delta) }
                )
                // 思考期间会话被删除或清库/导入覆盖：不再写入孤儿消息；切会话或切屏则照常落库！
                if (repo.getChatSession(sid) == null) {
                    showToast("对话已删除，本次请求未保存")
                    return@launchTask null
                }
                ensureActive()
                if (repo.currentLedgerEpoch() != ledgerEpoch) return@launchTask null
                if (!handle.enterCommitting()) return@launchTask null
                if (allowNetwork && repo.getLocalHarnessGrant() == null) return@launchTask null
                if (generation == composerGeneration.value && statement == null && localPath == null &&
                    AiDraftPayloadCodec.decodeTextMeta(turn.message.payloadJson)?.retrySuggested == true) {
                    restoredAiInputText.value = text
                }
                var stateAfterTurn = turn.conversationState
                var suppressNormalReply = false
                var bookedCount = 0
                val draftUpdate = turn.draftUpdate
                if (draftUpdate != null) {
                    when (applyConversationDraftUpdate(repo, sid, draftUpdate)) {
                        DraftUpdateOutcome.APPLIED -> Unit
                        DraftUpdateOutcome.ALREADY_SAVED -> {
                            suppressNormalReply = true
                            repo.insertChatMessage(
                                AiChatMessageEntity(
                                    sessionId = sid,
                                    role = ChatRole.ASSISTANT,
                                    content = "这笔草稿已经确认入账，对话里不能再改；请到账单详情里修改，避免账目不一致。",
                                    payloadType = ChatPayloadType.TEXT
                                )
                            )
                            stateAfterTurn = stateAfterTurn.copy(
                                activeDraftSaved = true,
                                awaitingAccountCandidates = emptyList()
                            )
                        }
                        DraftUpdateOutcome.CANCELLED -> {
                            suppressNormalReply = true
                            repo.insertChatMessage(
                                AiChatMessageEntity(
                                    sessionId = sid,
                                    role = ChatRole.ASSISTANT,
                                    content = "这笔草稿已取消，不能再修改；请重新说一笔要记的账。",
                                    payloadType = ChatPayloadType.TEXT
                                )
                            )
                        }
                        DraftUpdateOutcome.MISSING -> {
                            val updatedDraft = draftUpdate.draft
                            repo.insertChatMessage(
                                AiChatMessageEntity(
                                    sessionId = sid,
                                    role = ChatRole.ASSISTANT,
                                    content = "草稿已更新（原卡片不在当前会话，已附上更新后的草稿）",
                                    payloadType = ChatPayloadType.DRAFT_TRANSACTIONS,
                                    payloadJson = AiDraftPayloadCodec.encodeDrafts(listOf(updatedDraft))
                                )
                            )
                        }
                    }
                }
                val cancelledDraftId = turn.cancelledDraftId
                if (cancelledDraftId != null) {
                    applyConversationDraftCancelled(repo, sid, cancelledDraftId)
                }
                if (!suppressNormalReply) {
                    val messageToInsert = if (turn.message.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS) {
                        val decoded = AiDraftPayloadCodec.decode(turn.message.payloadJson)
                        if (statement == null && decoded != null && decoded.drafts.size == 1 && decoded.reviewReason.isBlank()) {
                            val stateNow = uiState.value
                            val booked = DraftBookingService.bookBatch(
                                repo = repo,
                                catalog = currentDraftCatalog(stateNow),
                                drafts = decoded.drafts,
                                autoReceipt = localPath != null,
                                autoText = localPath == null,
                                onAccountUsed = { themePrefs.setLastPaymentAccountId(it) }
                            )
                            bookedCount = booked.savedCount
                            val reviewReason = if (booked.checkReceiptDuplicate) {
                                DraftBookingService.DUPLICATE_RECEIPT_REVIEW_REASON
                            } else {
                                decoded.reviewReason
                            }
                            if (booked.savedCount > 0) {
                                stateAfterTurn = stateAfterTurn.copy(activeDraftSaved = true)
                                val categoryNames = stateNow.allCategories.associate { it.id to it.name }
                                val accountNames = stateNow.allPaymentAccounts.associate { it.id to it.name }
                                runCatchingCancellable {
                                    reconcileAfterConfirmedSources(
                                        repo = repo,
                                        confirmedEntries = booked.savedTransactions.map {
                                            ReconciliationAdapters.fromTransaction(it, categoryNames, accountNames)
                                        },
                                        epoch = booked.epoch
                                    )
                                }
                            }
                            turn.message.copy(
                                sessionId = sid,
                                content = reviewReason.ifBlank { if (booked.savedCount == 1) "已入账，可撤销或编辑" else "暂未入账，请核对草稿" },
                                payloadJson = AiDraftPayloadCodec.encode(decoded.copy(drafts = booked.drafts, reviewReason = reviewReason))
                            )
                        } else if (decoded != null && decoded.drafts.size > 1) {
                            val reason = decoded.reviewReason.ifBlank { "多笔账单需确认后入账" }
                            turn.message.copy(sessionId = sid, content = "共 ${decoded.drafts.size} 笔，待核对。$reason",
                                payloadJson = AiDraftPayloadCodec.encode(decoded.copy(reviewReason = reason)))
                        } else {
                            turn.message.copy(sessionId = sid)
                        }
                    } else {
                        turn.message.copy(sessionId = sid)
                    }
                    repo.insertChatMessage(applyAppAction(repo, messageToInsert))
                }
                if (repo.currentLedgerEpoch() == ledgerEpoch) {
                    turn.memorySubject?.let { memorySubjects[sid] = it } ?: memorySubjects.remove(sid)
                    turn.pendingHarnessConfirmation?.let { pending ->
                        pendingHarnessCommandsBySession[sid] = pending
                        if (activeSessionId.value == sid) {
                            syncHarnessConfirmationForActiveSession()
                        }
                    }
                    turn.memoryUndoSnapshot?.let { snap ->
                        memoryUndoSnapshots.clear()
                        memoryUndoSnapshots[snap.token] = snap
                        _activeMemoryUndoTokens.value = setOf(snap.token)
                    }
                    storeConversationState(sid, ledgerEpoch, stateAfterTurn)
                }
                val viewingOtherSession = activeSessionId.value != sid
                val noticeBody = when {
                    bookedCount > 0 -> "已处理并自动入账 $bookedCount 笔，点击查看"
                    turn.pendingHarnessConfirmation != null -> "有一项整理操作待你确认，点击查看"
                    turn.message.payloadType == ChatPayloadType.ANALYSIS_REPORT -> "账单复盘已生成，点击查看"
                    else -> "回复已就绪，点击回到对话查看"
                }
                if (viewingOtherSession && AiChatTaskManager.isAppInForeground()) {
                    showUndoToast("后台对话已完成：$noticeBody", actionLabel = "查看") {
                        selectChatSession(sid)
                    }
                }
                TaskCompletionNotice(
                    title = "清欢智记已完成",
                    body = noticeBody,
                    markUnreadIfNotViewing = viewingOtherSession
                )
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("AI 请求失败：${err.message ?: "未知错误"}")
                TaskCompletionNotice(
                    title = "清欢智记处理中断",
                    body = "请求未完成，点击回到应用重试",
                    markUnreadIfNotViewing = handle.currentSessionId() != activeSessionId.value
                )
            }
        }
        if (!started) {
            showToast("当前对话正在处理中，请稍候")
        }
    }

    private enum class DraftUpdateOutcome { APPLIED, ALREADY_SAVED, CANCELLED, MISSING }

    /** 把对话修正原地写回同一草稿卡片（同一 draftId，推进 revision，不新增草稿/账单）。 */
    private suspend fun applyConversationDraftUpdate(
        repo: BookkeepingRepository,
        sessionId: Long,
        update: AiDraftUpdate
    ): DraftUpdateOutcome {
        val messages = repo.getMessagesForSession(sessionId)
        val target = messages.lastOrNull { msg ->
            msg.role == ChatRole.ASSISTANT &&
                msg.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS &&
                AiDraftPayloadCodec.containsDraft(msg.payloadJson, update.draftId)
        } ?: return DraftUpdateOutcome.MISSING
        val payload = AiDraftPayloadCodec.decode(target.payloadJson)
            ?: return DraftUpdateOutcome.MISSING
        val existing = payload.drafts.firstOrNull { it.draftId == update.draftId } ?: return DraftUpdateOutcome.MISSING
        if (existing.saved) return DraftUpdateOutcome.ALREADY_SAVED
        if (existing.cancelled) return DraftUpdateOutcome.CANCELLED
        val updatedDraft = update.draft.copy(
            draftId = existing.draftId,
            revision = existing.revision + 1,
            saved = existing.saved,
            cancelled = existing.cancelled,
            savedTransactionId = existing.savedTransactionId,
            savedTxSignature = existing.savedTxSignature,
            savedLedgerEpoch = existing.savedLedgerEpoch,
            savedStableUid = existing.savedStableUid
        )
        val updatedPayload = payload.copy(
            drafts = payload.drafts.map { if (it.draftId == updatedDraft.draftId) updatedDraft else it }
        )
        repo.updateChatMessage(target.copy(payloadJson = AiDraftPayloadCodec.encode(updatedPayload)))
        return DraftUpdateOutcome.APPLIED
    }

    /** 把已取消的草稿卡片标记为失效（不删除历史记录，保留只读展示）。 */
    private suspend fun applyConversationDraftCancelled(
        repo: BookkeepingRepository,
        sessionId: Long,
        draftId: String
    ): Boolean {
        val messages = repo.getMessagesForSession(sessionId)
        val target = messages.lastOrNull { msg ->
            msg.role == ChatRole.ASSISTANT &&
                msg.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS &&
                AiDraftPayloadCodec.containsDraft(msg.payloadJson, draftId)
        } ?: return false
        val payload = AiDraftPayloadCodec.decode(target.payloadJson)
            ?: return false
        val existing = payload.drafts.firstOrNull { it.draftId == draftId } ?: return false
        if (existing.saved) return false
        val updatedDraft = existing.copy(cancelled = true, revision = existing.revision + 1)
        val updatedPayload = payload.copy(
            drafts = payload.drafts.map { if (it.draftId == draftId) updatedDraft else it }
        )
        repo.updateChatMessage(target.copy(payloadJson = AiDraftPayloadCodec.encode(updatedPayload)))
        return true
    }

    fun applySnapshotDrafts(message: AiChatMessageEntity, rows: List<com.tuanji.bookkeeping.ai.AiSnapshotDraft>,
                            action: com.tuanji.bookkeeping.ai.SnapshotAction) {
        runRepoWrite("盘点操作失败") { repo ->
            if (activeSessionId.value == message.sessionId) repo.applySnapshotDrafts(message, rows, action)
        }
    }

    fun confirmAiAssetDraft(message: AiChatMessageEntity, draft: AiAssetDraft) {
        if (draft.saved || draft.cancelled || draft.amountCents <= 0L) return
        val lockKey = "asset_${message.id}_${draft.draftId}"
        if (!confirmingDraftKeys.add(lockKey)) return
        viewModelScope.launch {
            try {
                if (activeSessionId.value != message.sessionId) return@launch
                val repo = awaitRepo() ?: return@launch
                val latestMsg = uiState.value.activeChatMessages.firstOrNull { it.id == message.id } ?: message
                val payload = AiDraftPayloadCodec.decode(latestMsg.payloadJson) ?: return@launch
                val current = payload.assetDraft?.takeIf { it.draftId == draft.draftId } ?: return@launch
                if (current.saved || current.cancelled) return@launch

                val isSub = current.itemType == "SUBSCRIPTION"
                val purchaseMillis = FormatUtils.parseIsoDateTime(current.startDateIso, "")
                val stateNow = uiState.value
                val matchedCat = stateNow.categories.firstOrNull {
                    it.rootType == RootType.EXPENSE && it.name.equals(current.categoryLabel, ignoreCase = true)
                }
                val itemColor = matchedCat?.colorHex
                    ?: stateNow.categories.firstOrNull { it.rootType == RootType.EXPENSE }?.colorHex
                    ?: 0L
                val entity = AmortizationItemEntity(
                    name = current.name.trim(),
                    itemType = if (isSub) AmortizationItemType.SUBSCRIPTION else AmortizationItemType.DURABLE_ASSET,
                    categoryLabel = current.categoryLabel.ifBlank { if (isSub) "AI工具" else "数码产品" },
                    iconKey = if (isSub) "sub_ai" else "shop_digital",
                    colorHex = itemColor,
                    purchasePriceCents = current.amountCents,
                    purchaseDateMillis = purchaseMillis,
                    cycleDays = current.cycleDays.coerceAtLeast(1),
                    billingCycleLabel = current.billingCycleLabel.ifBlank { if (isSub) "按月" else "预期 3 年" },
                    autoRenew = current.autoRenew,
                    status = AmortizationStatus.ACTIVE,
                    note = current.note.trim(),
                    accountLabel = if (isSub) current.accountLabel.trim() else ""
                )
                val savedItemId = repo.saveAmortizationItem(entity)
                var savedTxId: Long? = null
                if (!isSub && current.alsoRecordTransaction) {
                    val matchedAcc = current.paymentAccountName.takeIf { it.isNotBlank() }?.let { accName ->
                        stateNow.paymentAccounts.firstOrNull { it.name == accName }
                    }
                    val defaultLedger = stateNow.ledgers.firstOrNull { it.isDefault } ?: stateNow.ledgers.firstOrNull()
                    val txDraft = TransactionDraft(
                        draftId = DraftId.random(),
                        source = DraftSource.AI_TEXT,
                        status = DraftStatus.CONFIRMED,
                        occurredAt = TransactionDraftFactory.dateOnlyOf(purchaseMillis),
                        amountCents = FieldEvidence(current.amountCents, EvidenceSource.USER_EXPLICIT),
                        rootType = FieldEvidence(DraftRootType.EXPENSE, EvidenceSource.USER_EXPLICIT),
                        direction = FieldEvidence(Direction.EXPENSE, EvidenceSource.USER_EXPLICIT),
                        category = FieldEvidence(
                            matchedCat?.let { CategoryAssignment.Resolved(it.id) }
                                ?: CategoryAssignment.Pending(DraftRootType.EXPENSE),
                            EvidenceSource.USER_EXPLICIT
                        ),
                        ledgerIds = FieldEvidence(listOfNotNull(defaultLedger?.id), EvidenceSource.USER_EXPLICIT),
                        merchant = FieldEvidence(current.name.trim(), EvidenceSource.USER_EXPLICIT),
                        paymentAccountId = FieldEvidence(matchedAcc?.id, EvidenceSource.USER_EXPLICIT),
                        note = current.note.trim(),
                        amortizationItemId = savedItemId,
                        createdByAi = true
                    )
                    savedTxId = repo.saveDraft(txDraft)
                }
                val updated = current.copy(saved = true, savedItemId = savedItemId, savedTransactionId = savedTxId)
                repo.updateChatMessage(
                    latestMsg.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(assetDraft = updated)))
                )
                showToast(if (isSub) "已记入订阅列表 ✅" else "已记入物品并关联支出 ✅")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("记入失败：${err.message ?: "未知错误"}")
            } finally {
                confirmingDraftKeys.remove(lockKey)
            }
        }
    }

    fun cancelAiAssetDraft(message: AiChatMessageEntity, draft: AiAssetDraft) {
        if (draft.saved || draft.cancelled) return
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val latestMsg = uiState.value.activeChatMessages.firstOrNull { it.id == message.id } ?: message
            val payload = AiDraftPayloadCodec.decode(latestMsg.payloadJson) ?: return@launch
            val current = payload.assetDraft?.takeIf { it.draftId == draft.draftId } ?: return@launch
            if (current.saved || current.cancelled) return@launch
            repo.updateChatMessage(
                latestMsg.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(assetDraft = current.copy(cancelled = true))))
            )
            showToast("已取消草稿")
        }
    }

    fun undoAiAssetDraft(message: AiChatMessageEntity, draft: AiAssetDraft) {
        if (!draft.saved) return
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val latestMsg = uiState.value.activeChatMessages.firstOrNull { it.id == message.id } ?: message
            val payload = AiDraftPayloadCodec.decode(latestMsg.payloadJson) ?: return@launch
            val current = payload.assetDraft?.takeIf { it.draftId == draft.draftId && it.saved } ?: return@launch
            runCatchingCancellable {
                current.savedItemId?.let { id ->
                    repo.getAmortizationItemById(id)?.let { repo.deleteAmortizationItem(it) }
                }
                current.savedTransactionId?.let { txId ->
                    repo.getTransactionById(txId)?.let { repo.deleteTransaction(it) }
                }
                val reverted = current.copy(saved = false, savedItemId = null, savedTransactionId = null)
                repo.updateChatMessage(
                    latestMsg.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(assetDraft = reverted)))
                )
            }.onSuccess {
                showToast("已撤销记入")
            }.onFailure { err ->
                showToast("撤销失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun confirmAiDraft(message: AiChatMessageEntity, draft: AiTransactionDraft, done: (Boolean) -> Unit) {
        if (draft.cancelled) {
            showToast("草稿已取消，请重新输入")
            return done(false)
        }
        if (draft.saved || draft.amountYuan <= 0.0) return done(false)
        // 同一消息的“单笔确认”与“一键全部入账”共用一把锁，避免并发重复入账
        val lockKey = "msg_${message.id}"
        if (!confirmingDraftKeys.add(lockKey)) return done(false)
        viewModelScope.launch {
            var saved = false
            try {
                if (activeSessionId.value != message.sessionId) return@launch
                val repo = awaitRepo() ?: return@launch
                val latestMsg = uiState.value.activeChatMessages.firstOrNull { it.id == message.id } ?: message
                val currentPayload = AiDraftPayloadCodec.decode(latestMsg.payloadJson)
                val currentDraft = currentPayload?.drafts?.firstOrNull { it.draftId == draft.draftId }
                val latestDraft = draft.forConfirmation(currentDraft)
                // 旧版本请求拒绝覆盖新草稿（T02/A05）
                if (currentDraft != null && latestDraft.revision < currentDraft.revision) {
                    showToast("草稿已更新，请重新确认")
                    return@launch
                }
                if (latestDraft.saved || latestDraft.cancelled || latestDraft.amountYuan <= 0.0) return@launch
                if (currentDraft != null && (currentDraft.saved || currentDraft.cancelled)) return@launch
                val stateNow = uiState.value
                val booked = DraftBookingService.bookSingle(
                    repo = repo,
                    catalog = currentDraftCatalog(stateNow),
                    draft = latestDraft,
                    onAccountUsed = { themePrefs.setLastPaymentAccountId(it) }
                )
                val savedTx = booked.savedTransaction ?: return@launch
                if (currentPayload != null) {
                    val updatedDrafts = currentPayload.drafts.map {
                        if (it.draftId == latestDraft.draftId) booked.bookedDraft else it
                    }
                    repo.updateChatMessage(
                        latestMsg.copy(payloadJson = AiDraftPayloadCodec.encode(currentPayload.copy(drafts = updatedDrafts)))
                    )
                }
                saved = true
                markConversationDraftSaved(latestMsg.sessionId, latestDraft.draftId, true)
                val merged = runCatchingCancellable {
                    reconcileAfterConfirmedSources(
                        repo = repo,
                        confirmedEntries = listOf(
                            ReconciliationAdapters.fromTransaction(
                                tx = savedTx,
                                categoryNames = stateNow.allCategories.associate { it.id to it.name },
                                accountNames = stateNow.allPaymentAccounts.associate { it.id to it.name }
                            )
                        ),
                        epoch = booked.epoch
                    )
                }.getOrDefault(0)
                showToast(if (merged > 0) "已记入账本 ✅，并合并 $merged 条重复候选" else "已记入账本 ✅")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("入账失败：${err.message ?: "未知错误"}")
            } finally {
                confirmingDraftKeys.remove(lockKey)
                done(saved)
            }
        }
    }

    fun confirmAllAiDrafts(message: AiChatMessageEntity) {
        applyAiBatch(message, null)
    }

    internal fun applyAiBatch(message: AiChatMessageEntity, plan: BatchEditPlan?) {
        val lockKey = "msg_${message.id}"
        if (!confirmingDraftKeys.add(lockKey)) return
        viewModelScope.launch {
            try {
                val repo = awaitRepo() ?: return@launch
                if (activeSessionId.value != message.sessionId) return@launch
                val latestMsg = repo.checkedBatchMessage(message, plan)
                val currentPayload = AiDraftPayloadCodec.decode(latestMsg.payloadJson) ?: return@launch
                if (plan != null) {
                    chatConversationContexts.remove(message.sessionId)
                    if (!plan.confirm) {
                        showToast("已更新草稿")
                        return@launch
                    }
                }
                val stateNow = uiState.value
                val booked = DraftBookingService.bookBatch(
                    repo = repo,
                    catalog = currentDraftCatalog(stateNow),
                    drafts = currentPayload.drafts,
                    onAccountUsed = { themePrefs.setLastPaymentAccountId(it) }
                )
                if (booked.drafts != currentPayload.drafts) {
                    repo.updateChatMessage(
                        latestMsg.copy(payloadJson = AiDraftPayloadCodec.encode(currentPayload.copy(drafts = booked.drafts)))
                    )
                    booked.drafts.filter { it.saved }.forEach { savedDraft ->
                        markConversationDraftSaved(latestMsg.sessionId, savedDraft.draftId, true)
                    }
                    val categoryNames = stateNow.allCategories.associate { it.id to it.name }
                    val accountNames = stateNow.allPaymentAccounts.associate { it.id to it.name }
                    runCatchingCancellable {
                        reconcileAfterConfirmedSources(
                            repo = repo,
                            confirmedEntries = booked.savedTransactions.map {
                                ReconciliationAdapters.fromTransaction(it, categoryNames, accountNames)
                            },
                            epoch = booked.epoch
                        )
                    }
                }
                formatAiDraftConfirmToast(booked.savedCount, booked.failedCount)?.let { showToast(it) }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("入账失败：${err.message ?: "未知错误"}")
            } finally {
                confirmingDraftKeys.remove(lockKey)
            }
        }
    }

    fun undoAiDraft(message: AiChatMessageEntity, draft: AiTransactionDraft) {
        if (!draft.saved || draft.savedTransactionId == null) return
        viewModelScope.launch {
            try {
                val repo = awaitRepo() ?: return@launch
                if (activeSessionId.value != message.sessionId) return@launch
                val pending = repo.undoChatDraft(message, draft)
                val ctx = chatConversationContexts[message.sessionId]
                if (ctx != null && ctx.state.activeDraft?.draftId == draft.draftId) {
                    chatConversationContexts[message.sessionId] = ctx.copy(state = ctx.state.copy(
                        activeDraft = LocalConversation.toDialogueDraft(pending), activeDraftSaved = false
                    ))
                }
                showToast("已撤销该笔入账")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("撤销失败：${err.message ?: "未知错误"}")
            }
        }
    }

    private fun currentDraftCatalog(state: TuanJiUiState): DraftCatalog = DraftCatalog(
        categories = state.categories,
        ledgers = state.ledgers,
        platforms = state.platforms,
        paymentAccounts = state.paymentAccounts,
        people = state.people
    )

    fun updateAiDraftInMessage(message: AiChatMessageEntity, updatedDraft: AiTransactionDraft, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch done(false)
            if (activeSessionId.value != message.sessionId) return@launch done(false)
            val stateNow = uiState.value
            val latestMsg = stateNow.activeChatMessages.firstOrNull { it.id == message.id } ?: message
            val existingDraft = AiDraftPayloadCodec.findDraft(latestMsg.payloadJson, updatedDraft.draftId)
            val reconciledDraft = updatedDraft.reconcileEditedIds(existingDraft)
            val catalog = currentDraftCatalog(stateNow)
            val mirror = runCatchingCancellable { repo.editChatDraft(message, reconciledDraft, catalog) }
                .getOrElse {
                    showToast(it.message ?: "账单更新失败")
                    return@launch done(false)
                }
            done(true)
            if (mirror.saved) {
                showToast("已更新该笔入账账单")
                val uid = mirror.savedStableUid
                if (uid != null && existingDraft?.categoryName != mirror.categoryName && mirror.merchant.isNotBlank()) {
                    val suggestion = categorySuggestion(uid, repo.getMemorySettings(),
                        repo.getAllMemoryEvidence(), repo.getAllMemoryRules())
                    val category = stateNow.categories.firstOrNull { it.id == suggestion?.targetValue }
                    if (suggestion != null && category != null) {
                        val epoch = repo.currentLedgerEpoch()
                        showUndoToast("以后把「${mirror.merchant}」记到「${category.name}」吗？", "记住") {
                            viewModelScope.launch {
                                if (epoch == repo.currentLedgerEpoch() && categorySuggestion(uid, repo.getMemorySettings(),
                                        repo.getAllMemoryEvidence(), repo.getAllMemoryRules()) == suggestion)
                                    saveMemoryRule(suggestion)
                                else showToast("账单或习惯已变化，请重新核对")
                            }
                        }
                    }
                }
            }
            val ctx = chatConversationContexts[message.sessionId]
            if (ctx != null && ctx.state.activeDraft?.draftId == mirror.draftId) {
                chatConversationContexts[message.sessionId] = ctx.copy(
                    state = ctx.state.copy(
                        activeDraft = LocalConversation.toDialogueDraft(mirror),
                        activeDraftSaved = mirror.saved,
                        awaitingAccountCandidates = emptyList()
                    )
                )
            }
        }
    }

    // === 我的记账习惯 / 本地个人记忆管理（A12） ===
    fun updateMemorySettings(settings: MemorySettings) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.updateMemorySettings(settings) }
                .onFailure { showToast("保存习惯设置失败：${it.message ?: "未知错误"}") }
        }
    }

    fun saveMemoryAlias(entry: AliasEntry) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveMemoryAlias(entry) }
                .onSuccess { showToast("已保存个人词典") }
                .onFailure { showToast("保存失败：${it.message ?: "别名或目标商户为空"}") }
        }
    }

    fun setMemoryAliasEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.setMemoryAliasEnabled(id, enabled) }
                .onFailure { showToast("更新失败：${it.message ?: "未知错误"}") }
        }
    }

    fun deleteMemoryAlias(id: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteMemoryAlias(id) }
                .onSuccess { showToast("已删除该条词典") }
                .onFailure { showToast("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    fun saveMemoryRule(rule: PreferenceRule) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveMemoryRule(rule) }
                .onSuccess { showToast("已保存固定规则") }
                .onFailure { showToast("保存失败：${it.message ?: "规则目标无效"}") }
        }
    }

    fun setMemoryRuleEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.setMemoryRuleEnabled(id, enabled) }
                .onFailure { showToast("更新失败：${it.message ?: "未知错误"}") }
        }
    }

    fun deleteMemoryRule(id: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteMemoryRule(id) }
                .onSuccess { showToast("已删除该条固定规则") }
                .onFailure { showToast("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    fun deleteMemoryEvidenceGroup(groupKey: GroupKey) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteMemoryEvidenceGroup(groupKey) }
                .onSuccess { showToast("已删除这组学习依据") }
                .onFailure { showToast("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    fun setLocalLedgerHarnessEnabled(enabled: Boolean) {
        setAiEnabled(enabled)
    }

    fun setAiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            if (enabled) {
                if (!AiRequestPolicy.shouldCallOnline(repo.getActiveAiProvider())) {
                    showToast("请先配置模型并设为默认，再开启外部 AI")
                    return@launch
                }
                repo.grantLocalHarnessAccess()
                localLedgerHarnessEnabled.value = true
                showToast("已开启外部 AI")
            } else {
                repo.revokeLocalHarnessAccess()
                localLedgerHarnessEnabled.value = false
                pendingHarnessCommandsBySession.clear()
                pendingHarnessConfirmation.value = null
                cancelAiSend()
                cancelChatGeneration()
                showToast("已关闭 AI，手工记账和本地基础指令仍可用")
            }
        }
    }

    fun dismissHarnessDestructiveAction() {
        val sid = activeSessionId.value
        if (sid != null) pendingHarnessCommandsBySession.remove(sid)
        pendingHarnessConfirmation.value = null
        showToast("已取消操作，未作更改")
    }

    fun confirmHarnessDestructiveAction() {
        val sid = activeSessionId.value ?: return
        val pending = pendingHarnessCommandsBySession.remove(sid) ?: return
        pendingHarnessConfirmation.value = null
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val reply = runCatchingCancellable {
                AiLedgerHarnessBridge.executeConfirmedDestructive(repo, pending)
            }.getOrNull() ?: return@launch
            if (repo.getChatSession(pending.chatSessionId) != null) {
                repo.insertChatMessage(reply)
            }
            showToast(reply.content.take(40))
        }
    }

    fun undoHarnessOperation(message: AiChatMessageEntity, undoToken: String, skipConflicts: Boolean) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val result = runCatchingCancellable {
                AiLedgerHarnessBridge.executeUndo(repo, message.sessionId, undoToken, skipConflicts)
            }.getOrNull() ?: return@launch
            val meta = AiDraftPayloadCodec.decodeTextMeta(message.payloadJson)
            val receipt = meta?.harnessReceipt
            if (receipt != null) {
                val updatedReceipt = when (result.status) {
                    com.tuanji.bookkeeping.domain.LedgerToolStatus.SUCCEEDED -> receipt.copy(
                        undone = true,
                        conflicts = emptyList(),
                        partialUndoAvailableCount = 0,
                        undoSummary = result.message ?: "已撤销本次变更"
                    )
                    com.tuanji.bookkeeping.domain.LedgerToolStatus.REJECTED -> {
                        val safeRemaining = if (result.canPartiallyUndo) {
                            (receipt.affectedCount - result.conflicts.size).coerceAtLeast(1)
                        } else 0
                        receipt.copy(
                            conflicts = result.conflicts.take(8).map { AiHarnessConflictItem(it.entityId, it.reason) },
                            partialUndoAvailableCount = safeRemaining,
                            undoSummary = result.message ?: "撤销被拦截"
                        )
                    }
                    else -> receipt.copy(undoSummary = result.message ?: "撤销失败")
                }
                val updated = meta.copy(harnessReceipt = updatedReceipt)
                runCatchingCancellable {
                    repo.updateChatMessage(
                        message.copy(payloadJson = AiDraftPayloadCodec.encodeTextMeta(updated))
                    )
                }
            }
            showToast(result.message ?: "撤销操作已处理")
        }
    }

    fun undoMemoryAction(message: AiChatMessageEntity, undoToken: String) {
        val snapshot = memoryUndoSnapshots.remove(undoToken)
        _activeMemoryUndoTokens.value = memoryUndoSnapshots.keys.toSet()
        if (snapshot == null) {
            showToast("该习惯变更已超出可撤销范围，可前往「我的 → 记账习惯」调整")
            return
        }
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val ok = runCatchingCancellable { MemoryCommandExecutor.undo(snapshot, repo) }.getOrDefault(false)
            if (ok) {
                memorySubjects.remove(message.sessionId)
                val meta = AiDraftPayloadCodec.decodeTextMeta(message.payloadJson)
                if (meta?.memoryAction != null) {
                    val updated = meta.copy(memoryAction = meta.memoryAction.copy(undone = true))
                    runCatchingCancellable {
                        repo.updateChatMessage(message.copy(payloadJson = AiDraftPayloadCodec.encodeTextMeta(updated)))
                    }
                }
                showToast("已撤销本次习惯变更")
            } else {
                showToast("撤销失败，可前往「我的 → 记账习惯」手动调整")
            }
        }
    }

    fun clearPersonalMemory() {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.clearPersonalMemory() }
                .onSuccess {
                    clearMemoryUndoState()
                    showToast("已清除全部个人记账习惯，账单保留")
                }
                .onFailure { showToast("清除失败：${it.message ?: "未知错误"}") }
        }
    }

    suspend fun recommendMemory(
        merchant: String,
        ledgerId: Long?,
        rootType: RootType
    ): MemoryRecommendation {
        if (merchant.isBlank()) return MemoryRecommendation()
        val repo = awaitRepo() ?: return MemoryRecommendation()
        return runCatchingCancellable {
            repo.recommendFromMemory(
                PreferenceQuery(
                    ledgerId = ledgerId,
                    direction = rootType.name,
                    merchant = merchant,
                    scene = null
                )
            )
        }.getOrDefault(MemoryRecommendation())
    }

    // === A13 账本自检 / 跨来源对账 ===
    fun runLedgerSelfCheck() {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.runLedgerSelfCheck() }
                .onSuccess { _ledgerSelfCheckReport.value = it }
                .onFailure { showToast("自检失败：${it.message ?: "未知错误"}") }
        }
    }

    fun dismissLedgerSelfCheck() {
        _ledgerSelfCheckReport.value = null
    }

    // === A14 通知捕获设置 / 无障碍自动记账设置 ===
    fun refreshCaptureAuthorization() {
        listenerAuthorizedState.value = CaptureSettingsStore.isNotificationListenerAuthorized(appContext)
        accessibilityAuthorizedState.value = CaptureSettingsStore.isAccessibilityServiceAuthorized(appContext)
    }

    fun setAccessibilityCaptureEnabled(enabled: Boolean) {
        captureSettingsStore.setAccessibilityCaptureEnabled(enabled)
        refreshCaptureAuthorization()
        showToast(
            when {
                !enabled -> "已关闭无障碍自动记账，不再读取任何页面"
                !accessibilityAuthorizedState.value -> "已开启无障碍自动记账，还需在系统设置授予无障碍权限"
                captureSettingsStore.settings.value.accessibilityAllowedPackages.isEmpty() ->
                    "已开启，请至少勾选一个允许自动记账的应用"
                else -> "已开启无障碍自动记账：支付成功页直接入账并弹出小票"
            }
        )
    }

    fun setAccessibilityAllowedPackage(packageName: String, allowed: Boolean) {
        if (packageName == appContext.packageName) return
        captureSettingsStore.setAccessibilityPackageAllowed(packageName, allowed)
    }

    fun setAccessibilityAiClassifyEnabled(enabled: Boolean) {
        val state = uiState.value
        val provider = state.onlineProvider
        if (enabled && (provider == null || provider.apiKey.isBlank() || !provider.supportsVision ||
                !state.aiSendScopes.sendImages || !state.aiSendScopes.sendCategories)) {
            showToast("请先配置识图服务商，并开启图片识图和账本目录上下文")
            return
        }
        captureSettingsStore.setAccessibilityAiClassifyEnabled(enabled)
        showToast(
            if (enabled) "已开启，保存前会把支付页截图、分类名录与本地识别线索发给「${provider?.name}」"
            else "已关闭自动记账 AI 判断，仅使用本地规则"
        )
    }

    fun setAccessibilityAllowDetailPage(enabled: Boolean) {
        captureSettingsStore.setAccessibilityAllowDetailPage(enabled)
        showToast(
            if (enabled) "已开启账单详情页补录（按单号或交易时间去重）"
            else "已关闭账单详情页补录，后台仅识别实时支付结果页"
        )
    }

    fun setFloatingBallTapScreenCapture(enabled: Boolean) {
        captureSettingsStore.setFloatingBallTapScreenCapture(enabled)
        showToast(
            if (enabled) "悬浮球单击已切换为「不离屏静默识屏记账」"
            else "悬浮球单击已恢复为打开「记一笔」面板"
        )
    }

    fun setNotificationCaptureEnabled(enabled: Boolean) {
        captureSettingsStore.setNotificationCaptureEnabled(enabled)
        refreshCaptureAuthorization()
        showToast(
            when {
                !enabled -> "已关闭通知捕获，不再读取任何通知"
                !listenerAuthorizedState.value -> "已开启通知捕获，还需在系统设置授予通知使用权"
                captureSettingsStore.settings.value.notificationAllowedPackages.isEmpty() ->
                    "已开启，请至少选择一个允许捕获的应用"
                else -> "已开启通知捕获：只解析所选应用的支付通知为待核对草稿"
            }
        )
    }

    fun setNotificationAllowedPackage(packageName: String, allowed: Boolean) {
        if (packageName == appContext.packageName) return
        captureSettingsStore.setPackageAllowed(packageName, allowed)
    }

    fun consumeReviewOpenRequest() {
        _reviewOpenRequest.value = null
    }

    private fun sourceLabel(entry: ReconciliationEntry): String = when {
        entry.confirmed -> "账本"
        entry.source == DraftSource.NOTIFICATION -> "通知"
        entry.source == DraftSource.ACCESSIBILITY -> "无障碍自动记账"
        entry.source == DraftSource.CSV -> "CSV"
        entry.source == DraftSource.AI_TEXT || entry.source == DraftSource.AI_VOICE || entry.source == DraftSource.AI_IMAGE -> "AI 草稿"
        entry.source == DraftSource.MANUAL -> "手动记账"
        else -> "其他来源"
    }

    private data class OpenAiDraftCandidate(
        val message: AiChatMessageEntity,
        val draft: AiTransactionDraft,
        val entry: ReconciliationEntry
    )

    private suspend fun openAiDraftCandidates(repo: BookkeepingRepository): List<OpenAiDraftCandidate> {
        val messages = runCatchingCancellable { repo.getAllDraftPayloadMessages() }.getOrDefault(emptyList())
        return messages.flatMap { msg ->
            val payload = AiDraftPayloadCodec.decode(msg.payloadJson) ?: return@flatMap emptyList()
            payload.drafts.mapNotNull { draft ->
                if (draft.saved || draft.cancelled || draft.amountYuan <= 0.0 || !draft.amountYuan.isFinite()) {
                    return@mapNotNull null
                }
                val entry = ReconciliationAdapters.fromAiDraft(draft) ?: return@mapNotNull null
                OpenAiDraftCandidate(msg, draft, entry)
            }
        }
    }

    /** 待核对面板的对账展示信息：只在界面请求时计算，不自动改写任何草稿。 */
    suspend fun loadReviewReconciliation(drafts: List<ReviewDraft>): Map<String, ReviewReconciliationInfo> {
        val pending = drafts.filter { it.status == ReviewDraftStatus.PENDING }
        if (pending.isEmpty()) return emptyMap()
        val repo = awaitRepo() ?: return emptyMap()
        return runCatchingCancellable {
            val state = uiState.value
            val minTime = pending.minOf { it.occurredAtMillis } - 2L * 86_400_000L
            val maxTime = pending.maxOf { it.occurredAtMillis } + 2L * 86_400_000L
            val categoryNames = state.allCategories.associate { it.id to it.name }
            val accountNames = state.allPaymentAccounts.associate { it.id to it.name }
            val pendingEntries = pending.map { ReconciliationAdapters.fromReviewDraft(it) }
            val aiEntries = openAiDraftCandidates(repo).map { it.entry }
            val ledgerEntries = runCatchingCancellable { repo.getEntitiesInRange(minTime, maxTime) }
                .getOrDefault(emptyList())
                .map { ReconciliationAdapters.fromTransaction(it, categoryNames, accountNames) }
            val result = CrossSourceReconciler.reconcile(
                pendingEntries + aiEntries + ledgerEntries,
                zoneId = java.time.ZoneId.systemDefault().id
            )
            val info = mutableMapOf<String, ReviewReconciliationInfo>()
            for (draft in pending) {
                val key = "review:${draft.id}"
                val match = result.matchFor(key) ?: continue
                val others = match.entries.filter { it.key != key }
                if (others.isEmpty()) continue
                info[draft.id] = ReviewReconciliationInfo(
                    duplicateKeys = others.map { it.key },
                    duplicateSources = others.map { sourceLabel(it) }.distinct(),
                    hasConfirmedDuplicate = others.any { it.confirmed },
                    confidence = match.confidence,
                    exact = match.exact,
                    reason = match.reason,
                    conflicts = match.conflicts.map { it.message }
                )
            }
            info
        }.getOrDefault(emptyMap())
    }

    private fun annotatePreviewsWithReconciliation(
        previews: List<ImportedBillPreview>,
        entries: List<ReconciliationEntry>,
        result: com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationResult
    ): List<ImportedBillPreview> =
        CrossSourcePreviewAnnotator.annotate(previews, entries, result, ::sourceLabel)

    /**
     * 一处来源确认入账后，把其它待核对草稿/AI 草稿中完全匹配的重复候选标记为已合并，
     * 只处理高置信精确匹配；仅日期或低置信候选仍留给用户逐项核对。
     */
    private suspend fun reconcileAfterConfirmedSources(
        repo: BookkeepingRepository,
        confirmedEntries: List<ReconciliationEntry>,
        epoch: Long
    ): Int {
        if (confirmedEntries.isEmpty()) return 0
        val pending = reviewDraftStore.snapshot().filter { it.status == ReviewDraftStatus.PENDING }
        val aiCandidates = openAiDraftCandidates(repo)
        if (pending.isEmpty() && aiCandidates.isEmpty()) return 0
        val result = CrossSourceReconciler.reconcile(
            confirmedEntries + pending.map { ReconciliationAdapters.fromReviewDraft(it) } + aiCandidates.map { it.entry },
            zoneId = java.time.ZoneId.systemDefault().id
        )
        val confirmedKeys = confirmedEntries.map { it.key }.toSet()
        var merged = 0
        for (draft in pending) {
            val match = result.matchFor("review:${draft.id}") ?: continue
            val confirmedMatches = match.entries.filter { it.key in confirmedKeys }
            if (confirmedMatches.isEmpty() || !match.exact) continue
            reviewDraftStore.markIgnored(draft.id, confirmedMatches.map { it.key })
            merged++
        }
        val updatedMessages = LinkedHashMap<Long, AiChatMessageEntity>()
        for (candidate in aiCandidates) {
            val match = result.matchFor("ai:${candidate.draft.draftId}") ?: continue
            if (!match.exact || match.entries.none { it.key in confirmedKeys }) continue
            val payload = AiDraftPayloadCodec.decode(candidate.message.payloadJson) ?: continue
            var changed = false
            val updatedDrafts = payload.drafts.map { draft ->
                if (draft.draftId == candidate.draft.draftId && !draft.saved && !draft.cancelled) {
                    changed = true
                    draft.copy(
                        saved = true,
                        savedTransactionId = null,
                        savedTxSignature = null,
                        savedLedgerEpoch = epoch,
                        savedStableUid = null
                    )
                } else draft
            }
            if (changed) {
                updatedMessages[candidate.message.id] = candidate.message.copy(
                    payloadJson = AiDraftPayloadCodec.encode(AiDraftPayload(updatedDrafts))
                )
                merged++
            }
        }
        updatedMessages.values.forEach { repo.updateChatMessage(it) }
        return merged
    }

    private fun reviewDraftToConfirmedEntry(
        draft: ReviewDraft,
        categoryName: String,
        accountName: String
    ): ReconciliationEntry = ReconciliationEntry(
        key = "review:${draft.id}",
        source = draft.source,
        sourceRef = draft.orderRef ?: CrossSourceReconciler.extractOrderRef(draft.note),
        occurredAtMillis = draft.occurredAtMillis,
        hasExplicitTime = draft.hasExplicitTime,
        amountCents = draft.amountCents,
        direction = draft.direction,
        merchant = draft.merchant,
        categoryKey = categoryName,
        accountKey = accountName,
        note = draft.note,
        confirmed = true
    )

    fun updateReviewDraft(updated: ReviewDraft) {
        viewModelScope.launch {
            val old = reviewDraftStore.snapshot().firstOrNull { it.id == updated.id } ?: return@launch
            val remainingLow = old.lowConfidenceFields.filter { field ->
                when (field) {
                    "amount" -> old.amountCents == updated.amountCents
                    "merchant" -> old.merchant == updated.merchant
                    "date" -> old.occurredAtMillis == updated.occurredAtMillis
                    "category" -> old.categoryName == updated.categoryName
                    else -> true
                }
            }
            val cleaned = updated.copy(
                categoryCorrected = updated.categoryId != null && (old.categoryCorrected || updated.categoryId != old.categoryId),
                lowConfidenceFields = remainingLow,
                confidence = if (old.lowConfidenceFields.isNotEmpty() && remainingLow.isEmpty()) {
                    maxOf(updated.confidence, 0.95f)
                } else updated.confidence,
                mergedSourceKeys = old.mergedSourceKeys,
                createdAtMillis = old.createdAtMillis
            )
            reviewDraftStore.upsert(cleaned)
            showToast("待核对草稿已更新")
        }
    }

    fun confirmReviewDraft(draft: ReviewDraft) {
        val lockKey = "review_${draft.id}"
        if (!confirmingDraftKeys.add(lockKey)) return
        viewModelScope.launch {
            try {
                val repo = awaitRepo() ?: return@launch
                val latest = reviewDraftStore.snapshot().firstOrNull { it.id == draft.id } ?: return@launch
                if (latest.status != ReviewDraftStatus.PENDING) {
                    showToast("该草稿已处理，请刷新后再试")
                    return@launch
                }
                if (latest.amountCents <= 0L) {
                    showToast("金额必须大于 0")
                    return@launch
                }
                val state = uiState.value
                val catalog = DraftCatalog(
                    categories = state.allCategories,
                    ledgers = state.ledgers,
                    platforms = state.platforms,
                    paymentAccounts = state.paymentAccounts,
                    people = state.people
                )
                val transactionDraft = TransactionDraftFactory.fromReview(latest, catalog)
                val (txId, duplicate) = repo.saveConfirmedReviewDraft(
                    draft = transactionDraft,
                    orderRef = latest.orderRef,
                    learning = latest.confirmationLearning()
                )
                if (duplicate) {
                    reviewDraftStore.markIgnored(latest.id, listOf("tx:$txId"))
                    QuickBookkeepingWidgetProvider.requestRefresh(appContext)
                    showToast("账本已有同单记录，已合并重复候选")
                    return@launch
                }
                transactionDraft.paymentAccountId.value?.let { themePrefs.setLastPaymentAccountId(it) }
                val saved = repo.getTransactionById(txId) ?: return@launch
                val epoch = repo.currentLedgerEpoch()
                reviewDraftStore.markConfirmed(
                    id = latest.id,
                    transactionId = saved.id,
                    txSignature = AiDraftUndoGuard.signature(saved, repo.getLedgerIdsForTransaction(saved.id)),
                    ledgerEpoch = epoch,
                    stableUid = saved.stableId
                )
                val categoryName = state.allCategories.firstOrNull { it.id == saved.categoryId }?.name
                    ?: PendingCategories.NAME
                val accountName = saved.paymentAccountId
                    ?.let { id -> state.allPaymentAccounts.firstOrNull { it.id == id }?.name }
                    ?: latest.paymentAccountName
                val confirmedEntry = reviewDraftToConfirmedEntry(latest, categoryName, accountName)
                val merged = runCatchingCancellable {
                    reconcileAfterConfirmedSources(
                        repo = repo,
                        confirmedEntries = listOf(confirmedEntry),
                        epoch = epoch
                    )
                }.getOrDefault(0)
                QuickBookkeepingWidgetProvider.requestRefresh(appContext)
                showToast(if (merged > 0) "已记入账本 ✅，并合并 $merged 条重复候选" else "已记入账本 ✅")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("入账失败：${err.message ?: "未知错误"}")
            } finally {
                confirmingDraftKeys.remove(lockKey)
            }
        }
    }

    fun ignoreReviewDraft(draft: ReviewDraft) {
        viewModelScope.launch {
            reviewDraftStore.markIgnored(draft.id)
            showToast("已忽略该待核对草稿")
        }
    }

    fun undoConfirmedReviewDraft(draft: ReviewDraft) {
        viewModelScope.launch {
            try {
                val repo = awaitRepo() ?: return@launch
                val targetTx = draft.savedTransactionId?.let { repo.getTransactionById(it) }
                val targetLedgers = targetTx?.let { repo.getLedgerIdsForTransaction(it.id) }.orEmpty()
                when (val check = ReviewDraftUndoGuard.check(draft, targetTx, repo.currentLedgerEpoch(), targetLedgers)) {
                    is AiDraftUndoGuard.UndoCheck.Rejected -> {
                        showToast("无法撤销：${check.reason}")
                        return@launch
                    }
                    AiDraftUndoGuard.UndoCheck.Allowed -> Unit
                }
                repo.deleteTransaction(targetTx!!)
                reviewDraftStore.markIgnored(draft.id, listOf("undo"))
                showToast("已撤销入账，账单已移入回收站")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("撤销失败：${err.message ?: "未知错误"}")
            }
        }
    }

    // === Transactions ===

    fun saveEditorPayload(
        payload: EditorSavePayload,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: run { onComplete(false); return@launch }
            val draft = payload.draft
            val stateBefore = uiState.value
            val occurredMillis = draft.occurredAt.resolvedEpochMillis()
            val date = FormatUtils.toLocalDate(occurredMillis)
            val (monthStart, monthEnd) = FormatUtils.monthRange(date.year, date.monthValue - 1)
            // 只加载本次账单所在月份的轻量实体用于预算提示；加载失败则不提示，避免误报
            val beforeMonthTxs = runCatchingCancellable { repo.getEntitiesInRange(monthStart, monthEnd) }.getOrNull()
            val remember = payload.rememberForLearning && draft.transferAccountId == null
            val learning = LearningOptions(
                origin = EvidenceOrigin.USER_ACTIVE,
                remember = remember,
                excludedFields = payload.excludedFromLearning
            )
            runCatchingCancellable {
                repo.saveDraft(draft = draft, learning = learning)
            }
                .onSuccess { savedId ->
                    val saved = runCatchingCancellable { repo.getTransactionById(savedId) }.getOrNull()
                    if (saved != null) {
                        runCatchingCancellable {
                            reconcileAfterConfirmedSources(
                                repo = repo,
                                confirmedEntries = listOf(
                                    ReconciliationAdapters.fromTransaction(
                                        tx = saved,
                                        categoryNames = stateBefore.allCategories.associate { it.id to it.name },
                                        accountNames = stateBefore.allPaymentAccounts.associate { it.id to it.name }
                                    )
                                ),
                                epoch = repo.currentLedgerEpoch()
                            )
                        }
                    }
                    draft.paymentAccountId.value?.let { themePrefs.setLastPaymentAccountId(it) }
                    val alert = saved?.let { buildBudgetAlertMessage(stateBefore, beforeMonthTxs, it) }
                    val successText = when {
                        draft.transferAccountId != null -> "转账已记录（不计收支）"
                        draft.existingTransactionId == null -> "记账成功 🎉"
                        else -> "账单已更新"
                    }
                    // 编辑器是独立 Dialog 窗口，Activity 底部 Snackbar 会被遮住；用系统 Toast 保证可见。
                    runCatching {
                        Toast.makeText(appContext, alert ?: successText, Toast.LENGTH_SHORT).show()
                    }
                    QuickBookkeepingWidgetProvider.requestRefresh(appContext)
                    onComplete(true)
                }
                .onFailure { err ->
                    runCatching {
                        Toast.makeText(appContext, err.message ?: "保存失败", Toast.LENGTH_SHORT).show()
                    }
                    onComplete(false)
                }
        }
    }

    // === A16/A17 Templates / Recurring / Receivables / Home ===

    fun saveTemplate(template: TemplateEntity, done: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch done(false)
            runCatchingCancellable { repo.saveTemplate(template) }
                .onSuccess { done(true); showToast("已保存为常用模板") }
                .onFailure { err -> done(false); showToast("模板保存失败：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteTemplate(id: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteTemplate(id) }
                .onSuccess { showToast("已删除该常用模板") }
                .onFailure { err -> showToast("删除模板失败：${err.message ?: "未知错误"}") }
        }
    }

    fun touchTemplate(id: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.markTemplateUsed(id) }
        }
    }

    fun quickAddTemplate(template: TemplateEntity) {
        if (!confirmingTemplateKeys.add(template.id)) return
        viewModelScope.launch {
            try {
                val repo = awaitRepo() ?: return@launch
                val state = uiState.value
                val catalog = DraftCatalog(
                    categories = state.categories.filterNot { it.isArchived },
                    ledgers = state.ledgers.filterNot { it.isArchived },
                    platforms = state.platforms.filterNot { it.isArchived },
                    paymentAccounts = state.paymentAccounts.filterNot { it.isArchived },
                    people = state.people.filterNot { it.isArchived }
                )
                val now = System.currentTimeMillis()
                val transactionDraft = TransactionDraftFactory.fromTemplate(template, catalog, now)
                val id = runCatchingCancellable {
                    repo.saveDraft(
                        draft = transactionDraft,
                        learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
                    )
                }.getOrElse { err ->
                    showToast("快捷记账失败：${err.message ?: "未知错误"}")
                    return@launch
                }
                repo.markTemplateUsed(template.id)
                val saved = runCatchingCancellable { repo.getTransactionById(id) }.getOrNull()
                if (saved != null) {
                    runCatchingCancellable {
                        reconcileAfterConfirmedSources(
                            repo = repo,
                            confirmedEntries = listOf(
                                ReconciliationAdapters.fromTransaction(
                                    tx = saved,
                                    categoryNames = state.allCategories.associate { it.id to it.name },
                                    accountNames = state.allPaymentAccounts.associate { it.id to it.name }
                                )
                            ),
                            epoch = repo.currentLedgerEpoch()
                        )
                    }
                }
                showToast("已按模板「${template.name}」记一笔 ${FormatUtils.formatYuan(template.amountCents)}")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                showToast("快捷记账失败：${err.message ?: "未知错误"}")
            } finally {
                confirmingTemplateKeys.remove(template.id)
            }
        }
    }

    fun refreshRecurringOccurrences() {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.generateDueRecurringOccurrences() }
        }
    }

    fun saveRecurringBill(rule: RecurringBillEntity, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveRecurringBill(rule) }
                .onSuccess {
                    showToast("周期账单已保存，到期会先生成待确认预期")
                    onSuccess()
                }
                .onFailure { err -> showToast("周期账单保存失败：${err.message ?: "未知错误"}") }
        }
    }

    fun confirmRecurringOccurrence(occurrence: RecurringOccurrenceEntity, actualAmountCents: Long? = null) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.confirmRecurringOccurrence(occurrence.id, actualAmountCents = actualAmountCents) }
                .onSuccess { showToast("预期已确认入账 ✅") }
                .onFailure { err -> showToast("确认入账失败：${err.message ?: "未知错误"}") }
        }
    }

    fun undoRecurringOccurrence(occurrence: RecurringOccurrenceEntity) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.undoRecurringOccurrence(occurrence.id) }
                .onSuccess { done ->
                    showToast(if (done) "已撤销本期入账，预期恢复待确认" else "只有已入账的预期可以撤销")
                }
                .onFailure { err -> showToast("撤销失败：${err.message ?: "未知错误"}") }
        }
    }

    fun skipRecurringOccurrence(occurrence: RecurringOccurrenceEntity) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.skipRecurringOccurrence(occurrence.id) }
                .onSuccess { showToast("已跳过本期预期，不写入正式账本") }
                .onFailure { err -> showToast("跳过失败：${err.message ?: "未知错误"}") }
        }
    }

    fun cancelRecurringBill(rule: RecurringBillEntity) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.cancelRecurringBill(rule.id) }
                .onSuccess { showToast("已取消续费/周期规则，后续不再生成预期") }
                .onFailure { err -> showToast("取消失败：${err.message ?: "未知错误"}") }
        }
    }

    /** 从独立资产盘点的订阅生成周期规则：盘点保持独立，续费到期先生成预期，不自动入账。 */
    fun createRecurringFromSubscription(item: AmortizationItemEntity) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val state = uiState.value
            val categoryId = state.categories.firstOrNull {
                it.rootType == RootType.EXPENSE &&
                    (it.name.contains(item.categoryLabel) || item.categoryLabel.contains(it.name))
            }?.id
                ?: state.categories.firstOrNull {
                    it.rootType == RootType.EXPENSE &&
                        (it.name.contains("AI") && item.categoryLabel.contains("AI", ignoreCase = true))
                }?.id
                ?: state.categories.firstOrNull { it.rootType == RootType.EXPENSE && it.name.contains("订阅") }?.id
                ?: PendingCategories.idFor(RootType.EXPENSE)
            val mappedCycle = RecurringBillMath.cycleForDays(item.cycleDays)
            if (mappedCycle == null) {
                showToast("订阅周期 ${item.cycleDays} 天暂不支持自动映射，请在「周期账单」手动新增")
                return@launch
            }
            if (item.purchasePriceCents <= 0L) {
                showToast("订阅金额必须大于 0 才能生成周期规则")
                return@launch
            }
            val cycle = when (mappedCycle.first) {
                RecurringCycleKind.DAILY -> com.tuanji.bookkeeping.data.model.RecurringCycle.DAILY
                RecurringCycleKind.WEEKLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.WEEKLY
                RecurringCycleKind.MONTHLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.MONTHLY
                RecurringCycleKind.QUARTERLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.QUARTERLY
                RecurringCycleKind.YEARLY -> com.tuanji.bookkeeping.data.model.RecurringCycle.YEARLY
                RecurringCycleKind.CUSTOM_DAYS -> com.tuanji.bookkeeping.data.model.RecurringCycle.CUSTOM_DAYS
            }
            val nextDue = runCatching { AmortizationCalculator.calculate(item).nextRenewalDateMillis }.getOrNull()
                ?: System.currentTimeMillis()
            val defaultLedgerId = state.ledgers.firstOrNull { it.isDefault }?.id ?: state.ledgers.firstOrNull()?.id
            val rule = RecurringBillEntity(
                title = item.name,
                rootType = RootType.EXPENSE,
                amountCents = item.purchasePriceCents,
                categoryId = categoryId,
                merchant = item.name,
                paymentAccountId = state.lastPaymentAccountId,
                ledgerId = defaultLedgerId,
                cycle = cycle,
                intervalCount = mappedCycle.second,
                startAtMillis = nextDue,
                sourceAmortizationItemId = item.id,
                accountLabel = item.accountLabel
            )
            runCatchingCancellable { repo.saveRecurringBill(rule) }
                .onSuccess { showToast("续费周期规则已就绪：到期先生成预期，确认后才入账") }
                .onFailure { err -> showToast("生成周期规则失败：${err.message ?: "未知错误"}") }
        }
    }

    fun saveEvent(draft: EventDraft, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: run { onComplete(false); return@launch }
            val stateBefore = uiState.value
            runCatchingCancellable { repo.saveEvent(draft) }
                .onSuccess { result ->
                    val savedTxs = result.transactionIds.mapNotNull { id ->
                        runCatchingCancellable { repo.getTransactionById(id) }.getOrNull()
                    }
                    if (savedTxs.isNotEmpty()) {
                        runCatchingCancellable {
                            reconcileAfterConfirmedSources(
                                repo = repo,
                                confirmedEntries = savedTxs.map { saved ->
                                    ReconciliationAdapters.fromTransaction(
                                        tx = saved,
                                        categoryNames = stateBefore.allCategories.associate { it.id to it.name },
                                        accountNames = stateBefore.allPaymentAccounts.associate { it.id to it.name }
                                    )
                                },
                                epoch = repo.currentLedgerEpoch()
                            )
                        }
                    }
                    if (draft.selfPaymentAccountId != null) {
                        themePrefs.setLastPaymentAccountId(draft.selfPaymentAccountId)
                    }
                    val successText = if (draft.id != 0L) {
                        "活动已更新（${draft.items.size} 个项目）"
                    } else {
                        "活动已保存（${draft.items.size} 个项目）"
                    }
                    showToast(successText)
                    onComplete(true)
                }
                .onFailure { err ->
                    showToast(err.message ?: "保存失败")
                    onComplete(false)
                }
        }
    }

    fun settleEventBalance(
        balance: EventBalance,
        amountCents: Long,
        accountId: Long,
        occurredAtMillis: Long? = null,
        platformId: Long? = null,
        note: String = ""
    ) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable {
                repo.settleEventBalance(
                    eventId = balance.eventId,
                    participantId = balance.participantId,
                    amountCents = amountCents,
                    accountId = accountId,
                    occurredAtMillis = occurredAtMillis ?: System.currentTimeMillis(),
                    platformId = platformId,
                    note = note
                )
            }
                .onSuccess {
                    val action = if (balance.direction == EventBalanceDirection.PAYABLE) "付款" else "回款"
                    showToast("已登记活动$action ${FormatUtils.formatYuan(amountCents)}（不计收支）")
                }
                .onFailure { err -> showToast("登记结算失败：${err.message ?: "未知错误"}") }
        }
    }

    fun voidEventSettlement(eventId: Long, paymentId: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.voidEventSettlement(eventId, paymentId) }
                .onSuccess { showToast("已撤销该笔结算，往来已重新计算") }
                .onFailure { err -> showToast("撤销结算失败：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteEvent(eventId: Long, waiveUnsettled: Boolean = false) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteEvent(eventId, waiveUnsettled) }
                .onSuccess {
                    showToast(if (waiveUnsettled) "已放弃未结清往来并删除活动（30 天内可还原）" else "活动已移入回收站（30 天内可还原）")
                }
                .onFailure { err -> showToast(err.message ?: "删除失败") }
        }
    }

    fun restoreEvent(eventId: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.restoreEvent(eventId) }
                .onSuccess { showToast("已还原活动及其分项") }
                .onFailure { err -> showToast(err.message ?: "恢复失败") }
        }
    }

    fun permanentlyDeleteEvent(eventId: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.permanentlyDeleteEvent(eventId) }
                .onSuccess { showToast("已彻底删除该活动") }
                .onFailure { err -> showToast("删除失败：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteTransaction(tx) }
                .onSuccess {
                    showUndoToast(
                        msg = "已移入回收站（30 天内可还原）",
                        actionLabel = "撤销",
                        onAction = { restoreTransaction(tx.id) }
                    )
                }
                .onFailure { err -> showToast(err.message ?: "删除失败") }
        }
    }

    fun restoreTransaction(txId: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val state = uiState.value
            val deleted = state.deletedTransactions.firstOrNull { it.transaction.id == txId }?.transaction
                ?: repo.getTransactionById(txId)
            if (deleted?.offsetTargetId != null) {
                val target = repo.getTransactionById(deleted.offsetTargetId)
                if (target == null || target.deletedAtMillis != null) {
                    showToast("原支出已删除或不在账本中，无法恢复该冲减记录")
                    return@launch
                }
                val otherOffsets = repo.getActiveOffsetsForTarget(target.id).filter { it.id != deleted.id }
                val remaining = LedgerMath.remainingRefundableCents(target.amountCents, otherOffsets)
                if (deleted.amountCents > remaining) {
                    showToast("原支出剩余可冲减额度不足，无法恢复该冲减记录")
                    return@launch
                }
            }
            runCatchingCancellable { repo.restoreTransaction(txId) }
                .onSuccess { showToast("已撤销删除，账单已还原 ✅") }
                .onFailure { err -> showToast(err.message ?: "恢复失败") }
        }
    }

    /**
     * 保存支出后检查对应月份的总预算 / 一级分类预算是否跨过 80% 警告或超支线。
     * [beforeMonthTxs] 是保存前该月份的轻量账单（只加载单月，不再依赖全量账单）；为 null 时跳过提示。
     */
    private fun buildBudgetAlertMessage(
        state: TuanJiUiState,
        beforeMonthTxs: List<TransactionEntity>?,
        savedTx: TransactionEntity
    ): String? {
        if (beforeMonthTxs == null) return null
        if (!state.aiReminders || savedTx.rootType != RootType.EXPENSE || state.budgets.isEmpty()) return null
        val date = FormatUtils.toLocalDate(savedTx.occurredAtMillis)
        val monthKey = java.time.YearMonth.from(date).toString()
        val monthBudgets = state.budgets.filter { it.yearMonth == monthKey }
        if (monthBudgets.isEmpty()) return null
        val beforeTxs = beforeMonthTxs
        val afterTxs = beforeTxs.filter { it.id != savedTx.id } + savedTx
        val beforeSummary = LedgerMath.summarize(beforeTxs)
        val afterSummary = LedgerMath.summarize(afterTxs)

        val messages = mutableListOf<String>()
        val totalBudget = monthBudgets.firstOrNull { it.categoryId == 0L }?.amountCents ?: 0L
        BudgetMath.crossedAlertLevel(beforeSummary.netExpenseCents, afterSummary.netExpenseCents, totalBudget)?.let { level ->
            messages += budgetAlertText("本月总预算", level, afterSummary.netExpenseCents, totalBudget)
        }

        val catMap = state.allCategories.associateBy { it.id }
        val l1Id = LedgerMath.l1CategoryId(savedTx.categoryId, catMap)
        val catBudget = monthBudgets.firstOrNull { it.categoryId == l1Id && l1Id != 0L }?.amountCents ?: 0L
        if (catBudget > 0L) {
            val beforeByL1 = LedgerMath.categoryTotalsByL1(beforeTxs, catMap, RootType.EXPENSE)
                .firstOrNull { it.categoryId == l1Id }?.netAmountCents ?: 0L
            val afterByL1 = LedgerMath.categoryTotalsByL1(afterTxs, catMap, RootType.EXPENSE)
                .firstOrNull { it.categoryId == l1Id }?.netAmountCents ?: 0L
            BudgetMath.crossedAlertLevel(beforeByL1, afterByL1, catBudget)?.let { level ->
                val catName = catMap[l1Id]?.name ?: "分类"
                messages += budgetAlertText("「$catName」预算", level, afterByL1, catBudget)
            }
        }
        return messages.takeIf { it.isNotEmpty() }?.joinToString("；")
    }

    private fun budgetAlertText(label: String, level: BudgetAlertLevel, spentCents: Long, budgetCents: Long): String {
        val spent = spentCents.coerceAtLeast(0L)
        val percent = ((spent * 100L) / budgetCents).toInt()
        return when (level) {
            BudgetAlertLevel.OVER -> "$label 已超支 ${FormatUtils.formatYuan(spent - budgetCents)}（已用 $percent%）"
            BudgetAlertLevel.WARNING -> "$label 已用 $percent%，剩 ${FormatUtils.formatYuan(budgetCents - spent)}"
        }
    }

    fun permanentlyDeleteTransaction(txId: Long) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.permanentlyDeleteTransaction(txId) }
                .onSuccess { showToast("已彻底删除该笔账单") }
                .onFailure { err -> showToast("删除失败：${err.message ?: "未知错误"}") }
        }
    }

    fun emptyRecycleBin() {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.emptyRecycleBin() }
                .onSuccess { count ->
                    showToast(if (count > 0) "已清空回收站（$count 笔）" else "回收站已经是空的")
                }
                .onFailure { err -> showToast("清空回收站失败：${err.message ?: "未知错误"}") }
        }
    }

    // === App Lock & Local Privacy ===
    fun lockIfEnabled() {
        if (!appLockStore.isLockEnabledSync()) return
        resetChatConversationContext()
        clearMemoryUndoState()
        _isAppLocked.value = true
        // Keystore 解密出的 API Key 不能停留在进程内存里等锁屏期间被读取；
        // 放到 IO 线程，避免 onStop 路径被解密/清缓存阻塞。
        viewModelScope.launch(Dispatchers.IO) {
            runCatchingCancellable { awaitRepo()?.clearApiKeyCache() }
        }
    }

    private fun pinFailureMessage(result: PinVerifyResult): String = when {
        result.lockoutRemainingMillis > 0L -> {
            val seconds = ((result.lockoutRemainingMillis + 999L) / 1000L).coerceAtLeast(1L)
            "尝试次数过多，请 $seconds 秒后再试"
        }
        PinAttemptLimiter.freeAttemptsRemaining(result.failedAttempts) > 0 ->
            "PIN 码不正确，还可尝试 ${PinAttemptLimiter.freeAttemptsRemaining(result.failedAttempts)} 次"
        else -> "PIN 码不正确"
    }

    fun verifyUnlockPin(pin: String): Boolean {
        val result = appLockStore.verifyPinWithBackoff(pin)
        if (result.success) {
            _isAppLocked.value = false
            _appLockNotice.value = null
            return true
        }
        _appLockNotice.value = pinFailureMessage(result)
        return false
    }

    fun unlockByBiometric() {
        _isAppLocked.value = false
        _appLockNotice.value = null
        appLockStore.resetAttempts()
    }

    fun enableAppLockWithPin(pin: String, enableBiometric: Boolean) {
        appLockStore.savePin(pin)
        appLockStore.setLockEnabledMirror(true)
        _isAppLocked.value = false
        _appLockNotice.value = null
        // 开启应用锁后立即刷新桌面组件，隐藏金额（T09）。
        QuickBookkeepingWidgetProvider.requestRefresh(appContext)
        viewModelScope.launch {
            themePrefs.setAppLockEnabled(true)
            themePrefs.setBiometricUnlockEnabled(enableBiometric)
            showToast("应用锁已开启 🔒")
        }
    }

    fun changeAppLockPin(oldPin: String, newPin: String): String? {
        val result = appLockStore.verifyPinWithBackoff(oldPin)
        if (!result.success) return pinFailureMessage(result)
        appLockStore.savePin(newPin)
        _appLockNotice.value = null
        showToast("PIN 码已更新")
        return null
    }

    fun disableAppLockWithPin(currentPin: String): String? {
        val result = appLockStore.verifyPinWithBackoff(currentPin)
        if (!result.success) return pinFailureMessage(result)
        appLockStore.clearPin()
        _isAppLocked.value = false
        _appLockNotice.value = null
        QuickBookkeepingWidgetProvider.requestRefresh(appContext)
        viewModelScope.launch {
            themePrefs.setAppLockEnabled(false)
            themePrefs.setBiometricUnlockEnabled(false)
            showToast("已关闭应用锁")
        }
        return null
    }

    fun setBiometricUnlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePrefs.setBiometricUnlockEnabled(enabled)
            showToast(if (enabled) "已开启指纹/面容解锁" else "已关闭生物识别解锁")
        }
    }

    fun setBlockScreenshotsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePrefs.setBlockScreenshotsEnabled(enabled)
            showToast(if (enabled) "已开启防截屏保护" else "已允许正常截屏")
        }
    }

    fun setHideInRecentsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePrefs.setHideInRecentsEnabled(enabled)
            showToast(if (enabled) "已开启切后台多任务隐藏" else "已关闭切后台隐藏")
        }
    }

    suspend fun copyAttachmentUri(uri: Uri): String? = awaitRepo()?.copyUriToPrivateAttachment(uri)

    fun deleteUnsavedAttachment(path: String) {
        if (path.isBlank()) return
        viewModelScope.launch {
            runCatchingCancellable { awaitRepo()?.deleteUnsavedAttachment(path) }
        }
    }

    // === Asset Snapshots ===
    fun saveSnapshotPeriod(
        periodId: Long?,
        title: String,
        recordedAtMillis: Long,
        note: String,
        entries: List<DraftSnapshotEntry>,
        onSaved: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveSnapshotPeriod(periodId, title, recordedAtMillis, note, entries) }
                .onSuccess {
                    onSaved(it)
                    val net = entries.sumOf { if (it.isLiability) -it.balanceCents else it.balanceCents }
                    val amount = if (uiState.value.hideAssetAmounts) "" else " · 净资产 ${FormatUtils.formatYuan(net)}"
                    showToast("已保存盘点「$title」$amount")
                }
                .onFailure { err -> showToast("保存失败：${err.message ?: "未知错误"}") }
        }
    }

    /** 统一承接写操作异常，避免 SQLite/Keystore/磁盘异常在 viewModelScope 中直接崩溃。 */
    private fun runRepoWrite(
        failureLabel: String,
        successMessage: String? = null,
        block: suspend (BookkeepingRepository) -> Unit
    ) {
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable { block(repo) }
                .onSuccess { if (successMessage != null) showToast(successMessage) }
                .onFailure { err -> showToast("$failureLabel：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteSnapshotPeriod(period: AssetSnapshotPeriodEntity) =
        runRepoWrite("删除盘点失败", "已删除该期盘点") { repo -> repo.deleteSnapshotPeriod(period) }

    // === Amortization / Depreciation ===
    fun saveAmortizationItem(item: AmortizationItemEntity, onSaved: (Long) -> Unit) {
        val kind = if (item.itemType == com.tuanji.bookkeeping.data.model.AmortizationItemType.SUBSCRIPTION) "订阅" else "物品"
        val amount = if (uiState.value.hideAssetAmounts) "" else " · ${FormatUtils.formatYuan(item.purchasePriceCents)}"
        val action = if (item.id == 0L) "已添加" else "已更新"
        runRepoWrite("保存${kind}失败", "$action$kind「${item.name}」$amount") { repo ->
            onSaved(repo.saveAmortizationItem(item))
        }
    }

    fun deleteAmortizationItem(item: AmortizationItemEntity) =
        runRepoWrite("移除物品失败", "已移除物品") { repo -> repo.deleteAmortizationItem(item) }

    fun incrementUsage(itemId: Long) =
        runRepoWrite("打卡失败", "打卡 +1 次 ✨") { repo -> repo.incrementAmortizationUsage(itemId) }

    // === Dictionaries CRUD ===
    fun saveCategory(entity: CategoryEntity) =
        runRepoWrite("保存分类失败", "分类已保存") { repo -> repo.saveCategory(entity) }

    fun archiveCategory(id: Long) =
        runRepoWrite("删除分类失败", "分类已删除") { repo -> repo.archiveCategory(id) }

    fun saveLedger(entity: LedgerEntity) =
        runRepoWrite("保存账本失败", "账本已保存") { repo -> repo.saveLedger(entity) }

    fun setDefaultLedger(id: Long) =
        runRepoWrite("设置默认账本失败", "已设为默认账本") { repo -> repo.setDefaultLedger(id) }

    fun archiveLedger(id: Long) =
        runRepoWrite("停用账本失败", "已移入历史账本") { repo -> repo.archiveLedger(id) }

    fun unarchiveLedger(id: Long) =
        runRepoWrite("重新启用失败", "已重新启用该账本") { repo -> repo.unarchiveLedger(id) }

    fun savePerson(entity: PersonEntity) =
        runRepoWrite("保存关联人失败", "关联人已保存") { repo -> repo.savePerson(entity) }

    fun archivePerson(id: Long) =
        runRepoWrite("删除关联人失败", "关联人已删除") { repo -> repo.archivePerson(id) }

    fun savePlatform(entity: PlatformEntity) =
        runRepoWrite("保存平台失败", "消费平台已保存") { repo -> repo.savePlatform(entity) }

    fun archivePlatform(id: Long) =
        runRepoWrite("删除平台失败", "消费平台已删除") { repo -> repo.archivePlatform(id) }

    fun savePaymentAccount(entity: PaymentAccountEntity) =
        runRepoWrite("保存账户失败", "支付账户已保存") { repo -> repo.savePaymentAccount(entity) }

    fun archivePaymentAccount(id: Long) =
        runRepoWrite("删除账户失败", "支付账户已删除") { repo -> repo.archivePaymentAccount(id) }

    // === AI Providers + Auto Model Fetching ===
    fun saveAiProvider(entity: AiProviderEntity, onResult: (Boolean) -> Unit = {}) {
        val shouldActivate = entity.isActive && entity.apiKey.isNotBlank()
        val currentActiveId = uiState.value.activeProvider?.id
        if (shouldActivate || (entity.id != 0L && entity.id == currentActiveId)) {
            cancelChatGeneration()
        }
        viewModelScope.launch {
            val repo = awaitRepo()
            if (repo == null) {
                onResult(false)
                return@launch
            }
            runCatchingCancellable {
                val repoActiveId = repo.getActiveAiProvider()?.id
                if (shouldActivate || (entity.id != 0L && entity.id == repoActiveId)) {
                    cancelChatGeneration()
                }
                if (localLedgerHarnessEnabled.value && (shouldActivate || entity.id == repoActiveId)) {
                    repo.revokeLocalHarnessAccess()
                    localLedgerHarnessEnabled.value = false
                }
                repo.saveAiProvider(entity.copy(isEnabled = true, isActive = shouldActivate))
                shouldActivate
            }.onSuccess { activated ->
                showToast(
                    when {
                        activated -> "AI 服务商已保存并设为当前默认"
                        entity.apiKey.isNotBlank() -> "配置已保存，点列表行即可切换启用"
                        else -> "AI 服务商配置已保存"
                    }
                )
                onResult(true)
            }.onFailure { err ->
                showToast("保存 AI 服务商失败：${err.message ?: "未知错误"}")
                onResult(false)
            }
        }
    }

    fun setActiveAiProvider(id: Long) {
        val target = uiState.value.aiProviders.firstOrNull { it.id == id }
        if (target == null) {
            showToast("所选服务商不存在，请刷新后重试")
            return
        }
        if (target.apiKey.isBlank()) {
            showToast("请先为「${target.name}」填写 API Key 后再切换")
            return
        }
        cancelChatGeneration()
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            runCatchingCancellable {
                if (repo.getActiveAiProvider()?.id != id) {
                    repo.revokeLocalHarnessAccess()
                    localLedgerHarnessEnabled.value = false
                }
                repo.setActiveAiProvider(id)
            }.onSuccess { switched ->
                if (switched) showToast("已切换至「${target.name}」")
                else showToast("请先为「${target.name}」配置有效 API Key")
            }.onFailure { err ->
                showToast("切换 AI 服务商失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun clearActiveAiProvider() {
        cancelChatGeneration()
        setAiEnabled(false)
    }

    fun setAiProviderEnabled(id: Long, enabled: Boolean) {
        val target = uiState.value.aiProviders.firstOrNull { it.id == id }
        if (!enabled && target?.isActive == true) {
            showToast("当前正在使用的服务商不能取消勾选，请先启用其他服务商")
            return
        }
        runRepoWrite("更新 AI 服务商失败") { repo -> repo.setAiProviderEnabled(id, enabled) }
    }

    fun deleteAiProvider(entity: AiProviderEntity) {
        if (entity.isActive || uiState.value.activeProvider?.id == entity.id) {
            cancelChatGeneration()
        }
        runRepoWrite("删除 AI 服务商失败", "已删除自定义服务商") { repo ->
            if (repo.getActiveAiProvider()?.id == entity.id) {
                cancelChatGeneration()
                repo.revokeLocalHarnessAccess()
                localLedgerHarnessEnabled.value = false
            }
            repo.deleteAiProvider(entity)
        }
    }

    fun testAiProvider(provider: AiProviderEntity) {
        if (isTestingProvider.value) return
        viewModelScope.launch {
            isTestingProvider.value = true
            providerTestResult.value = null
            try {
                val res = LlmHttpClient.testConnection(provider)
                providerTestResult.value = provider.id to res
            } finally {
                isTestingProvider.value = false
            }
        }
    }

    fun fetchModelsForProvider(provider: AiProviderEntity) {
        if (modelFetchState.value.isLoading) return
        viewModelScope.launch {
            modelFetchState.value = ModelFetchUiState(providerId = provider.id, isLoading = true, result = null)
            val res = LlmHttpClient.fetchAvailableModels(provider)
            modelFetchState.value = ModelFetchUiState(providerId = provider.id, isLoading = false, result = res)
        }
    }

    fun clearModelFetchState() {
        modelFetchState.value = ModelFetchUiState()
    }

    fun setHideAssetAmounts(hide: Boolean) {
        viewModelScope.launch { themePrefs.setHideAssetAmounts(hide) }
    }

    fun setFloatingBallEnabled(enabled: Boolean) {
        viewModelScope.launch { themePrefs.setFloatingBallEnabled(enabled) }
    }

    // === Scoped data access for screens (SQL range queries instead of full-ledger in UiState) ===
    fun observeTransactionsInRange(startMillis: Long, endMillis: Long): Flow<List<TransactionWithDetails>> = flow {
        val repo = awaitRepo() ?: return@flow
        emitAll(repo.observeTransactionsInRange(startMillis, endMillis))
    }

    fun observeEntitiesInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<TransactionEntity>> = flow {
        val repo = awaitRepo() ?: return@flow
        emitAll(repo.observeEntitiesInRange(startMillis, endMillis, ledgerId))
    }

    fun observeStatsInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<TransactionEntity>> = flow {
        val repo = awaitRepo() ?: return@flow
        emitAll(repo.observeStatsInRange(startMillis, endMillis, ledgerId))
    }

    fun observeOffsetTotalForTarget(targetId: Long, excludeOffsetId: Long? = null): Flow<Long> = flow {
        val repo = awaitRepo() ?: return@flow
        emitAll(repo.observeOffsetTotalForTarget(targetId, excludeOffsetId))
    }

    suspend fun loadTransaction(id: Long): TransactionWithDetails? = awaitRepo()?.getTransactionWithDetails(id)

    suspend fun loadReviewBills(lookup: BillLookup): List<TransactionEntity> =
        awaitRepo()?.let { lookup.load(it) }.orEmpty()

    suspend fun loadEntitiesBetween(startMillis: Long, endMillis: Long): List<TransactionEntity> =
        awaitRepo()?.getEntitiesInRange(startMillis, endMillis).orEmpty()

    fun setImportWizardSource(source: BillImportSource) {
        _billImportWizardState.value = _billImportWizardState.value.copy(selectedSource = source)
    }

    fun setImportWizardTargetLedger(ledgerId: Long?) {
        _billImportWizardState.value = _billImportWizardState.value.copy(targetLedgerId = ledgerId)
    }

    fun parseImportWizardFile(uri: Uri) {
        val source = _billImportWizardState.value.selectedSource
        viewModelScope.launch {
            _billImportWizardState.value = _billImportWizardState.value.copy(
                isParsing = true,
                parseError = null
            )
            val res = parseExternalBillUri(uri, source)
            _billImportWizardState.value = _billImportWizardState.value.copy(
                isParsing = false,
                parseError = res.errorMessage,
                skippedCount = res.skippedCount,
                previewItems = res.items
            )
        }
    }

    fun setImportWizardItemSelected(index: Int, selected: Boolean) {
        val items = _billImportWizardState.value.previewItems
        if (index !in items.indices) return
        val next = items.toMutableList().also { it[index] = it[index].copy(selected = selected) }
        _billImportWizardState.value = _billImportWizardState.value.copy(previewItems = next)
    }

    fun toggleImportWizardSelectAll() {
        val items = _billImportWizardState.value.previewItems
        if (items.isEmpty()) return
        val target = !items.all { it.selected }
        _billImportWizardState.value = _billImportWizardState.value.copy(
            previewItems = items.map { it.copy(selected = target) }
        )
    }

    fun updateImportWizardItem(index: Int, updated: ImportedBillPreview, existingFingerprints: Set<String>) {
        val items = _billImportWizardState.value.previewItems
        if (index !in items.indices) return
        val updatedList = items.toMutableList().also { it[index] = updated }
        val marked = BillFingerprint.recheckAfterEdit(updatedList, existingFingerprints, index)
        _billImportWizardState.value = _billImportWizardState.value.copy(previewItems = marked)
    }

    fun clearImportWizardState() {
        val current = _billImportWizardState.value
        _billImportWizardState.value = BillImportWizardState(
            selectedSource = current.selectedSource,
            targetLedgerId = current.targetLedgerId
        )
    }

    suspend fun loadExistingFingerprints(): Set<String> = awaitRepo()?.getActiveFingerprints().orEmpty()

    suspend fun parseExternalBillUri(uri: Uri, preferredSource: BillImportSource?): BillImportParseResult {
        val repo = awaitRepo() ?: return BillImportParseResult(
            detectedSource = preferredSource ?: BillImportSource.GENERIC,
            items = emptyList(),
            skippedCount = 0,
            errorMessage = "账本还在初始化，请稍后再试"
        )
        val bytes = repo.readBytesFromUri(uri).getOrElse { err ->
            return BillImportParseResult(
                detectedSource = preferredSource ?: BillImportSource.GENERIC,
                items = emptyList(),
                skippedCount = 0,
                errorMessage = "读取文件失败：${err.message}"
            )
        }
        val snap = uiState.value
        // 解码与逐行解析放到后台线程，避免大 CSV 卡住主线程
        val parsed = withContext(Dispatchers.Default) {
            val rawText = ExternalBillImporter.decodeBytesSmart(bytes)
            ExternalBillImporter.parseCsv(
                rawText = rawText,
                preferredSource = preferredSource,
                categories = snap.categories,
                accounts = snap.paymentAccounts,
                platforms = snap.platforms
            )
        }
        // 本地习惯/词典预填：只在本机补空分类/平台/账户/账本并规范商户，不改变 CSV 原文与外发规则。
        val prefilledItems = if (parsed.items.isEmpty()) {
            parsed.items
        } else {
            repo.prefillCsvPreviewsWithMemory(parsed.items)
        }
        val existingFingerprints = repo.getActiveFingerprints()
        val marked = BillFingerprint.markInitialDuplicates(prefilledItems, existingFingerprints)
        if (marked.isEmpty()) return parsed.copy(items = marked)

        // A13：CSV 预览行与通知/截图待核对草稿、未确认 AI 草稿、时间窗内正式账单做跨来源对账
        val previewEntries = marked.mapIndexed { index, preview ->
            ReconciliationAdapters.fromPreview(preview, index)
        }
        val windowStart = marked.minOf { it.occurredAtMillis } - 2L * 86_400_000L
        val windowEnd = marked.maxOf { it.occurredAtMillis } + 2L * 86_400_000L
        val categoryNames = snap.allCategories.associate { it.id to it.name }
        val accountNames = snap.allPaymentAccounts.associate { it.id to it.name }
        val pendingEntries = reviewDraftStore.snapshot()
            .filter { it.status == ReviewDraftStatus.PENDING }
            .map { ReconciliationAdapters.fromReviewDraft(it) }
        val aiEntries = openAiDraftCandidates(repo).map { it.entry }
        val ledgerEntries = runCatchingCancellable { repo.getEntitiesInRange(windowStart, windowEnd) }
            .getOrDefault(emptyList())
            .map { ReconciliationAdapters.fromTransaction(it, categoryNames, accountNames) }
        val result = withContext(Dispatchers.Default) {
            CrossSourceReconciler.reconcile(
                entries = previewEntries + pendingEntries + aiEntries + ledgerEntries,
                zoneId = java.time.ZoneId.systemDefault().id
            )
        }
        return parsed.copy(
            items = annotatePreviewsWithReconciliation(marked, previewEntries, result)
        )
    }

    fun importExternalBills(items: List<ImportedBillPreview>, targetLedgerId: Long?) {
        val selection = ExternalBillSelectionPolicy.prepare(items)
        if (!selection.hasImportableSelected) {
            showToast("请先勾选至少一条要导入的账单")
            return
        }
        viewModelScope.launch {
            val repo = awaitRepo() ?: return@launch
            val snap = uiState.value
            val ledgerIds = buildList {
                if (targetLedgerId != null) add(targetLedgerId)
                else snap.ledgers.firstOrNull { it.isDefault }?.id?.let { add(it) }
            }
            runCatchingCancellable { repo.importBillPreviews(selection.itemsForPlanner, ledgerIds) }
                .onSuccess { outcome ->
                    val selectedPreviews = items.filter { it.selected && it.amountCents > 0L }
                    val confirmedEntries = selectedPreviews.mapIndexed { index, preview ->
                        ReconciliationAdapters.fromPreview(preview, index).copy(
                            key = "csvimport:${preview.sourceRecordId ?: index}:${preview.fingerprint.take(8)}",
                            confirmed = true
                        )
                    }
                    val merged = runCatchingCancellable {
                        reconcileAfterConfirmedSources(repo, confirmedEntries, repo.currentLedgerEpoch())
                    }.getOrDefault(0)
                    val parts = mutableListOf<String>()
                    parts += "成功导入 ${outcome.importedCount} 笔账单"
                    if (outcome.importedOffsetCount > 0) parts += "含 ${outcome.importedOffsetCount} 笔冲减"
                    if (outcome.skippedOffsetCount > 0) {
                        parts += "跳过 ${outcome.skippedOffsetCount} 笔冲减（原支出未找到或超出可冲减额度）"
                    }
                    if (selection.pendingCategoryCount > 0) {
                        parts += "其中 ${selection.pendingCategoryCount} 笔未匹配分类，已按“待分类”入账"
                    }
                    if (merged > 0) parts += "并合并 $merged 条重复候选"
                    showToast(parts.joinToString("，"))
                }
                .onFailure { err ->
                    showToast("导入失败：${err.message ?: "未知错误"}")
                }
        }
    }

    private data class BaseDicts(
        val categories: List<CategoryEntity>,
        val ledgers: List<LedgerEntity>,
        val people: List<PersonEntity>,
        val platforms: List<PlatformEntity>,
        val paymentAccounts: List<PaymentAccountEntity>
    )

    private data class CoreRecordsBundle(
        val deletedTransactions: List<TransactionWithDetails>,
        val deletedEvents: List<EventWithDetails>,
        val snapshotPeriods: List<SnapshotPeriodWithEntries>,
        val amortizationItems: List<AmortizationItemEntity>,
        val ledgerOverview: LedgerOverview
    )

    private data class PlanningBundle(
        val bills: List<RecurringBillEntity>,
        val occurrences: List<RecurringOccurrenceEntity>,
        val events: List<EventWithDetails>,
        val balances: List<EventBalance>,
        val recentTransactions: List<TransactionWithDetails>
    )

    private data class RecordsBundle(
        val deletedTransactions: List<TransactionWithDetails>,
        val deletedEvents: List<EventWithDetails>,
        val snapshotPeriods: List<SnapshotPeriodWithEntries>,
        val amortizationItems: List<AmortizationItemEntity>,
        val aiProviders: List<AiProviderEntity>,
        val budgets: List<BudgetEntity>,
        val ledgerOverview: LedgerOverview,
        val templates: List<TemplateEntity>,
        val recurringBills: List<RecurringBillEntity>,
        val recurringOccurrences: List<RecurringOccurrenceEntity>,
        val events: List<EventWithDetails>,
        val eventBalances: List<EventBalance>,
        val recentTransactions: List<TransactionWithDetails>
    )

    private data class ChatBundle(
        val sessions: List<AiChatSessionEntity>,
        val activeSessionId: Long?,
        val activeMessages: List<AiChatMessageEntity>,
        val isThinking: Boolean
    )
}


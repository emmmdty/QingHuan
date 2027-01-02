package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.ai.AiSendPreview
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiChatSessionEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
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
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.preferences.CaptureSettings
import com.tuanji.bookkeeping.data.preferences.UserAppPrefs
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.LedgerOverview
import com.tuanji.bookkeeping.domain.ReviewDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private data class MemoryBundle(
    val settings: MemorySettings,
    val aliases: List<AliasEntry>,
    val rules: List<PreferenceRule>,
    val evidence: List<EvidenceRecord>
)

internal data class SessionControls(
    val safetySnapshotCount: Int,
    val pendingPreview: AiSendPreview?,
    val restoredInputText: String?,
    val localLedgerHarnessEnabled: Boolean,
    val pendingHarnessConfirmation: PendingHarnessConfirmationUi?
)

internal data class CaptureStatus(
    val drafts: List<ReviewDraft>,
    val settings: CaptureSettings,
    val listenerAuthorized: Boolean,
    val accessibilityAuthorized: Boolean,
    val connections: Pair<Boolean, Boolean>
)

private data class LocalState(
    val controls: SessionControls,
    val memory: MemoryBundle,
    val admin: CaptureStatus,
    val databaseEncrypted: Boolean
)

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
    val core: CoreRecordsBundle,
    val aiProviders: List<AiProviderEntity>,
    val budgets: List<BudgetEntity>,
    val templates: List<TemplateEntity>,
    val planning: PlanningBundle
)

internal data class ChatBundle(
    val sessions: List<AiChatSessionEntity>,
    val activeSessionId: Long?,
    val activeMessages: List<AiChatMessageEntity>,
    val isThinking: Boolean
)

internal data class LedgerUiStateSources(
    val preferences: Flow<UserAppPrefs>,
    val hasPin: () -> Boolean,
    val categories: Flow<List<CategoryEntity>>,
    val ledgers: Flow<List<LedgerEntity>>,
    val people: Flow<List<PersonEntity>>,
    val platforms: Flow<List<PlatformEntity>>,
    val paymentAccounts: Flow<List<PaymentAccountEntity>>,
    val allCategories: Flow<List<CategoryEntity>>,
    val allLedgers: Flow<List<LedgerEntity>>,
    val allPeople: Flow<List<PersonEntity>>,
    val allPlatforms: Flow<List<PlatformEntity>>,
    val allPaymentAccounts: Flow<List<PaymentAccountEntity>>,
    val deletedTransactions: Flow<List<TransactionWithDetails>>,
    val deletedEvents: Flow<List<EventWithDetails>>,
    val snapshotPeriods: Flow<List<SnapshotPeriodWithEntries>>,
    val amortizationItems: Flow<List<AmortizationItemEntity>>,
    val ledgerOverview: Flow<LedgerOverview>,
    val recurringBills: Flow<List<RecurringBillEntity>>,
    val recurringOccurrences: Flow<List<RecurringOccurrenceEntity>>,
    val events: Flow<List<EventWithDetails>>,
    val eventBalances: Flow<List<EventBalance>>,
    val recentTransactions: Flow<List<TransactionWithDetails>>,
    val aiProviders: Flow<List<AiProviderEntity>>,
    val budgets: Flow<List<BudgetEntity>>,
    val templates: Flow<List<TemplateEntity>>,
    val memorySettings: Flow<MemorySettings>,
    val memoryAliases: Flow<List<AliasEntry>>,
    val memoryRules: Flow<List<PreferenceRule>>,
    val memoryEvidence: Flow<List<EvidenceRecord>>,
    val activeSessionId: Flow<Long?>,
    val chatSessions: Flow<List<AiChatSessionEntity>>,
    val messagesForSession: (Long) -> Flow<List<AiChatMessageEntity>>,
    val runningSessions: Flow<Set<Long>>,
    val controls: Flow<SessionControls>,
    val capture: Flow<CaptureStatus>,
    val encrypted: Flow<Boolean>
)

// 会话 ID 和消息一起切换，避免新会话短暂显示上一个会话的记录。
@OptIn(ExperimentalCoroutinesApi::class)
internal fun observeChat(
    activeSessionId: Flow<Long?>,
    sessions: Flow<List<AiChatSessionEntity>>,
    messagesFor: (Long) -> Flow<List<AiChatMessageEntity>>,
    runningSessions: Flow<Set<Long>>
): Flow<ChatBundle> {
    val selected = activeSessionId.distinctUntilChanged().flatMapLatest { id ->
        val messages = if (id == null) flowOf(emptyList()) else messagesFor(id).distinctUntilChanged()
        messages.map { rows -> id to rows }
    }.distinctUntilChanged()
    return combine(
        sessions.distinctUntilChanged(),
        selected,
        runningSessions.distinctUntilChanged()
    ) { list, (id, rows), running ->
        ChatBundle(list, id, rows, (id ?: AiChatTaskManager.UNASSIGNED_SESSION_KEY) in running)
    }.distinctUntilChanged()
}

internal fun ledgerUiState(
    repo: BookkeepingRepository,
    preferences: Flow<UserAppPrefs>,
    hasPin: () -> Boolean,
    activeSessionId: Flow<Long?>,
    controls: Flow<SessionControls>,
    capture: Flow<CaptureStatus>,
    encrypted: Flow<Boolean>
): Flow<TuanJiUiState> = ledgerUiState(
    sources = LedgerUiStateSources(
        preferences = preferences,
        hasPin = hasPin,
        categories = repo.categories,
        ledgers = repo.ledgers,
        people = repo.people,
        platforms = repo.platforms,
        paymentAccounts = repo.paymentAccounts,
        allCategories = repo.allCategories,
        allLedgers = repo.allLedgers,
        allPeople = repo.allPeople,
        allPlatforms = repo.allPlatforms,
        allPaymentAccounts = repo.allPaymentAccounts,
        deletedTransactions = repo.deletedTransactions,
        deletedEvents = repo.deletedEvents,
        snapshotPeriods = repo.snapshotPeriods,
        amortizationItems = repo.amortizationItems,
        ledgerOverview = repo.ledgerOverview,
        recurringBills = repo.recurringBills,
        recurringOccurrences = repo.recurringOccurrences,
        events = repo.events,
        eventBalances = repo.eventBalances,
        recentTransactions = repo.recentTransactions,
        aiProviders = repo.aiProviders,
        budgets = repo.budgets,
        templates = repo.templates,
        memorySettings = repo.memorySettings,
        memoryAliases = repo.memoryAliases,
        memoryRules = repo.memoryRules,
        memoryEvidence = repo.memoryEvidence,
        activeSessionId = activeSessionId,
        chatSessions = repo.chatSessions,
        messagesForSession = repo::observeMessagesForSession,
        runningSessions = AiChatTaskManager.tasksBySession.map { it.keys }.distinctUntilChanged(),
        controls = controls,
        capture = capture,
        encrypted = encrypted
    )
)

/**
 * 聚合全局 [TuanJiUiState]：
 * - 对每个上游流和每个中间 bundle 施加 [distinctUntilChanged]，避免 Room 跨表失效（如普通流水写入触发
 *   `deletedTransactions`、`events`/`deletedEvents` 或其他会话消息的无效重发）导致重复对象构造与全树重组。
 * - 后续可进一步拆分点：回收站（`deletedTransactions`/`deletedEvents`）、资产盘点（`snapshotPeriods`）、
 *   物品订阅（`amortizationItems`）与活动（`events`/`eventBalances`）当前为兼容既有界面仍留在全局状态，
 *   后续可按页面生命周期拆为按需订阅 Flow，进一步降低主链路常驻内存与重组范围。
 */
internal fun ledgerUiState(
    sources: LedgerUiStateSources,
    onAssemble: (() -> Unit)? = null
): Flow<TuanJiUiState> {
    val active = combine(
        sources.categories.distinctUntilChanged(),
        sources.ledgers.distinctUntilChanged(),
        sources.people.distinctUntilChanged(),
        sources.platforms.distinctUntilChanged(),
        sources.paymentAccounts.distinctUntilChanged(),
        ::BaseDicts
    ).distinctUntilChanged()
    val all = combine(
        sources.allCategories.distinctUntilChanged(),
        sources.allLedgers.distinctUntilChanged(),
        sources.allPeople.distinctUntilChanged(),
        sources.allPlatforms.distinctUntilChanged(),
        sources.allPaymentAccounts.distinctUntilChanged(),
        ::BaseDicts
    ).distinctUntilChanged()
    val dictionaries = combine(active, all, ::Pair).distinctUntilChanged()
    val core = combine(
        sources.deletedTransactions.distinctUntilChanged(),
        sources.deletedEvents.distinctUntilChanged(),
        sources.snapshotPeriods.distinctUntilChanged(),
        sources.amortizationItems.distinctUntilChanged(),
        sources.ledgerOverview.distinctUntilChanged(),
        ::CoreRecordsBundle
    ).distinctUntilChanged()
    val planning = combine(
        sources.recurringBills.distinctUntilChanged(),
        sources.recurringOccurrences.distinctUntilChanged(),
        sources.events.distinctUntilChanged(),
        sources.eventBalances.distinctUntilChanged(),
        sources.recentTransactions.distinctUntilChanged(),
        ::PlanningBundle
    ).distinctUntilChanged()
    val records = combine(
        core,
        sources.aiProviders.distinctUntilChanged(),
        sources.budgets.distinctUntilChanged(),
        sources.templates.distinctUntilChanged(),
        planning,
        ::RecordsBundle
    ).distinctUntilChanged()
    val memory = combine(
        sources.memorySettings.distinctUntilChanged(),
        sources.memoryAliases.distinctUntilChanged(),
        sources.memoryRules.distinctUntilChanged(),
        sources.memoryEvidence.distinctUntilChanged(),
        ::MemoryBundle
    ).distinctUntilChanged()
    val local = combine(
        sources.controls.distinctUntilChanged(),
        memory,
        sources.capture.distinctUntilChanged(),
        sources.encrypted.distinctUntilChanged(),
        ::LocalState
    ).distinctUntilChanged()

    val chatData = observeChat(
        sources.activeSessionId,
        sources.chatSessions,
        sources.messagesForSession,
        sources.runningSessions
    )
    return combine(
        sources.preferences.distinctUntilChanged(),
        dictionaries,
        records,
        chatData,
        local
    ) { prefs, (dicts, allDicts), recs, chat, transient ->
        onAssemble?.invoke()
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
            appLockEnabled = prefs.appLockEnabled && sources.hasPin(),
            biometricUnlockEnabled = prefs.biometricUnlockEnabled,
            blockScreenshotsEnabled = prefs.blockScreenshotsEnabled,
            hideInRecentsEnabled = prefs.hideInRecentsEnabled,
            hasCompletedOnboarding = prefs.hasCompletedOnboarding,
            pinnedSessionIds = prefs.pinnedSessionIds,
            safetySnapshotCount = transient.controls.safetySnapshotCount,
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
            ledgerOverview = recs.core.ledgerOverview,
            deletedTransactions = recs.core.deletedTransactions,
            deletedEvents = recs.core.deletedEvents,
            snapshotPeriods = recs.core.snapshotPeriods,
            amortizationItems = recs.core.amortizationItems,
            templates = recs.templates,
            recurringBills = recs.planning.bills,
            recurringOccurrences = recs.planning.occurrences,
            events = recs.planning.events,
            eventBalances = recs.planning.balances,
            recentTransactions = recs.planning.recentTransactions,
            aiProviders = recs.aiProviders,
            chatSessions = chat.sessions,
            activeSessionId = chat.activeSessionId,
            activeChatMessages = chat.activeMessages,
            isAiThinking = chat.isThinking,
            aiSendScopes = prefs.aiSendScopes,
            pendingAiSendPreview = transient.controls.pendingPreview,
            localLedgerHarnessEnabled = transient.controls.localLedgerHarnessEnabled,
            pendingHarnessConfirmation = transient.controls.pendingHarnessConfirmation,
            restoredAiInputText = transient.controls.restoredInputText,
            memorySettings = transient.memory.settings,
            memoryAliases = transient.memory.aliases,
            memoryRules = transient.memory.rules,
            memoryEvidence = transient.memory.evidence,
            reviewDrafts = transient.admin.drafts,
            notificationCaptureEnabled = transient.admin.settings.notificationCaptureEnabled,
            notificationAllowedPackages = transient.admin.settings.notificationAllowedPackages,
            notificationListenerAuthorized = transient.admin.listenerAuthorized,
            accessibilityCaptureEnabled = transient.admin.settings.accessibilityCaptureEnabled,
            accessibilityAllowedPackages = transient.admin.settings.accessibilityAllowedPackages,
            accessibilityAiClassifyEnabled = transient.admin.settings.accessibilityAiClassifyEnabled,
            accessibilityAllowDetailPage = transient.admin.settings.accessibilityAllowDetailPage,
            floatingBallTapScreenCapture = transient.admin.settings.floatingBallTapScreenCapture,
            accessibilityServiceAuthorized = transient.admin.accessibilityAuthorized,
            notificationConnected = transient.admin.connections.first,
            accessibilityConnected = transient.admin.connections.second
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)
}

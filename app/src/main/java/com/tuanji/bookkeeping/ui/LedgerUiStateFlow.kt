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

// 会话 ID 和消息一起切换，避免新会话短暂显示上一个会话的记录。
@OptIn(ExperimentalCoroutinesApi::class)
internal fun observeChat(
    activeSessionId: Flow<Long?>,
    sessions: Flow<List<AiChatSessionEntity>>,
    messagesFor: (Long) -> Flow<List<AiChatMessageEntity>>,
    runningSessions: Flow<Set<Long>>
): Flow<ChatBundle> {
    val selected = activeSessionId.flatMapLatest { id ->
        val messages = if (id == null) flowOf(emptyList()) else messagesFor(id)
        messages.map { rows -> id to rows }
    }
    return combine(sessions, selected, runningSessions) { list, (id, rows), running ->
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
): Flow<TuanJiUiState> {
    val active = combine(repo.categories, repo.ledgers, repo.people, repo.platforms, repo.paymentAccounts, ::BaseDicts)
    val all = combine(repo.allCategories, repo.allLedgers, repo.allPeople, repo.allPlatforms, repo.allPaymentAccounts, ::BaseDicts)
    val dictionaries = combine(active, all, ::Pair)
    val core = combine(
        repo.deletedTransactions, repo.deletedEvents, repo.snapshotPeriods,
        repo.amortizationItems, repo.ledgerOverview, ::CoreRecordsBundle
    )
    val planning = combine(
        repo.recurringBills, repo.recurringOccurrences, repo.events,
        repo.eventBalances, repo.recentTransactions, ::PlanningBundle
    )
    val records = combine(core, repo.aiProviders, repo.budgets, repo.templates, planning, ::RecordsBundle)
    val memory = combine(repo.memorySettings, repo.memoryAliases, repo.memoryRules, repo.memoryEvidence, ::MemoryBundle)
    val local = combine(controls, memory, capture, encrypted, ::LocalState)

    val chatData = observeChat(
        activeSessionId, repo.chatSessions, repo::observeMessagesForSession,
        AiChatTaskManager.tasksBySession.map { it.keys }.distinctUntilChanged()
    )
    return combine(preferences, dictionaries, records, chatData, local) { prefs, (dicts, allDicts), recs, chat, transient ->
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
            appLockEnabled = prefs.appLockEnabled && hasPin(),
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

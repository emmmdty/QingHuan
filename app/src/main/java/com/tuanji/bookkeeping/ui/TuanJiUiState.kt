package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.ai.AiSendPreview
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.ai.ModelFetchResult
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
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.ui.components.selectMessagesForSession
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.LedgerOverview
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus

data class ModelFetchUiState(
    val providerId: Long = -1L,
    val isLoading: Boolean = false,
    val result: ModelFetchResult? = null
)

data class BillImportWizardState(
    val selectedSource: BillImportSource = BillImportSource.ALIPAY,
    val targetLedgerId: Long? = null,
    val isParsing: Boolean = false,
    val parseError: String? = null,
    val skippedCount: Int = 0,
    val previewItems: List<ImportedBillPreview> = emptyList()
)

data class PendingHarnessConfirmationUi(
    val confirmationId: String,
    val title: String,
    val summary: String,
    val affectedCount: Int,
    val irreversible: Boolean,
    val highRisk: Boolean = irreversible
)

data class TuanJiUiState(
    val isLoading: Boolean = false,
    val initError: String? = null,
    val themeId: AppThemeId = AppThemeId.YUNXIU_JADE,
    val lastPaymentAccountId: Long? = null,
    val budgets: List<BudgetEntity> = emptyList(),
    val nestNickname: String = "清欢账本",
    val lastBackupAtMillis: Long? = null,
    val lastBackupTxCount: Int? = null,
    val databaseEncrypted: Boolean = true,
    val hideAssetAmounts: Boolean = false,
    val aiReminders: Boolean = false,
    val floatingBallEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val biometricUnlockEnabled: Boolean = false,
    val blockScreenshotsEnabled: Boolean = false,
    val hideInRecentsEnabled: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val pinnedSessionIds: Set<Long> = emptySet(),
    val safetySnapshotCount: Int = 0,
    // Active dictionaries for pickers
    val categories: List<CategoryEntity> = emptyList(),
    val ledgers: List<LedgerEntity> = emptyList(),
    val people: List<PersonEntity> = emptyList(),
    val platforms: List<PlatformEntity> = emptyList(),
    val paymentAccounts: List<PaymentAccountEntity> = emptyList(),
    // Full dictionaries (including archived) for rendering historical bills accurately
    val allCategories: List<CategoryEntity> = emptyList(),
    val allLedgers: List<LedgerEntity> = emptyList(),
    val allPeople: List<PersonEntity> = emptyList(),
    val allPlatforms: List<PlatformEntity> = emptyList(),
    val allPaymentAccounts: List<PaymentAccountEntity> = emptyList(),
    val ledgerOverview: LedgerOverview = LedgerOverview(),
    val deletedTransactions: List<TransactionWithDetails> = emptyList(),
    val deletedEvents: List<EventWithDetails> = emptyList(),
    val snapshotPeriods: List<SnapshotPeriodWithEntries> = emptyList(),
    val amortizationItems: List<AmortizationItemEntity> = emptyList(),
    val templates: List<TemplateEntity> = emptyList(),
    val recurringBills: List<RecurringBillEntity> = emptyList(),
    val recurringOccurrences: List<RecurringOccurrenceEntity> = emptyList(),
    val events: List<EventWithDetails> = emptyList(),
    val eventBalances: List<EventBalance> = emptyList(),
    val recentTransactions: List<TransactionWithDetails> = emptyList(),
    val aiProviders: List<AiProviderEntity> = emptyList(),
    val chatSessions: List<AiChatSessionEntity> = emptyList(),
    val activeSessionId: Long? = null,
    // 字段名沿用旧名以兼容草稿确认/撤销里的按 id 查找；内容实际是当前会话的消息。
    val activeChatMessages: List<AiChatMessageEntity> = emptyList(),
    val isAiThinking: Boolean = false,
    val aiSendScopes: AiSendScopes = AiSendScopes(),
    val pendingAiSendPreview: AiSendPreview? = null,
    val localLedgerHarnessEnabled: Boolean = false,
    val pendingHarnessConfirmation: PendingHarnessConfirmationUi? = null,
    val restoredAiInputText: String? = null,
    // A12：本地个人记忆管理界面数据（证据/词典/规则/开关），仅本机加密库。
    val memorySettings: MemorySettings = MemorySettings(),
    val memoryAliases: List<AliasEntry> = emptyList(),
    val memoryRules: List<PreferenceRule> = emptyList(),
    val memoryEvidence: List<EvidenceRecord> = emptyList(),
    // A13–A15：待核对草稿、通知捕获开关/白名单与系统通知使用权状态
    val reviewDrafts: List<ReviewDraft> = emptyList(),
    val notificationCaptureEnabled: Boolean = false,
    val notificationAllowedPackages: Set<String> = emptySet(),
    val notificationListenerAuthorized: Boolean = false,
    val accessibilityCaptureEnabled: Boolean = false,
    val accessibilityAllowedPackages: Set<String> = emptySet(),
    val accessibilityAiClassifyEnabled: Boolean = false,
    val accessibilityAllowDetailPage: Boolean = false,
    val floatingBallTapScreenCapture: Boolean = false,
    val accessibilityServiceAuthorized: Boolean = false,
    val notificationConnected: Boolean = false,
    val accessibilityConnected: Boolean = false
) {
    val aiEnabled: Boolean get() = localLedgerHarnessEnabled
    val onlineProvider: AiProviderEntity? get() = activeProvider?.takeIf { aiEnabled }
    val activeProvider: AiProviderEntity?
        get() = aiProviders.firstOrNull { it.isActive && it.isEnabled && it.apiKey.isNotBlank() }
    val pendingReviewCount: Int get() = reviewDrafts.count { it.status == ReviewDraftStatus.PENDING }
    val pendingRecurringCount: Int get() = recurringOccurrences.count { it.status == RecurringOccurrenceStatus.PENDING }
    val openReceivableTotalCents: Long
        get() = eventBalances
            .filter { it.direction == EventBalanceDirection.RECEIVABLE && it.openCents > 0L }
            .sumOf { it.openCents }
    val openPayableTotalCents: Long
        get() = eventBalances
            .filter { it.direction == EventBalanceDirection.PAYABLE && it.openCents > 0L }
            .sumOf { it.openCents }
    /**
     * 当前会话的消息。数据层按 activeSessionId 订阅，
     * 这里再过滤一次只是防御会话切换瞬间的错配，代价可忽略。
     */
    val activeMessages: List<AiChatMessageEntity>
        get() = selectMessagesForSession(activeChatMessages, activeSessionId)
    val chatMessages: List<AiChatMessageEntity> get() = activeMessages
}

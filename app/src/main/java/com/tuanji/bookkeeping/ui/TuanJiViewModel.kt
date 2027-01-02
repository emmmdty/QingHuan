package com.tuanji.bookkeeping.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tuanji.bookkeeping.accessibility.AccessibilityBookkeepingService
import com.tuanji.bookkeeping.capture.NotificationCaptureService
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.security.AppLockStore
import com.tuanji.bookkeeping.data.security.DatabaseEncryptionManager
import com.tuanji.bookkeeping.domain.LedgerSelfCheckReport
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class TuanJiViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application
    private val themePrefs = ThemePreferences(application)
    private val appLockStore = AppLockStore(application)
    private val databaseEncryptedState = MutableStateFlow(false)
    private val _ledgerSelfCheckReport = MutableStateFlow<LedgerSelfCheckReport?>(null)
    val ledgerSelfCheckReport: StateFlow<LedgerSelfCheckReport?> = _ledgerSelfCheckReport

    private val initState = MutableStateFlow<InitState>(InitState.Loading)
    val uiState: StateFlow<TuanJiUiState> = initState.flatMapLatest { st ->
        when (st) {
            is InitState.Ready -> buildUiStateFlow(st.repo)
            is InitState.Failed -> flowOf(TuanJiUiState(isLoading = true, initError = st.message))
            InitState.Loading -> flowOf(TuanJiUiState(isLoading = true))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TuanJiUiState(isLoading = true))

    internal val runtime = LedgerRuntime(viewModelScope)
    internal val sessions = ChatSessions(runtime, appContext, themePrefs)
    internal val capture = CaptureSettings(runtime, uiState, appContext)
    internal val review = ReviewActions(runtime, uiState, appContext, themePrefs)
    internal val memory = MemoryActions(runtime)
    internal val drafts = ChatDraftActions(runtime, uiState, themePrefs, sessions, review, memory)
    internal val chat = ChatSender(runtime, uiState, themePrefs, sessions, review, drafts)
    internal val backup = BackupActions(runtime, appContext, themePrefs, sessions)
    internal val entries = TransactionActions(runtime, uiState, appContext, themePrefs, review)
    internal val plans = PlanActions(runtime, uiState, themePrefs, review)
    internal val privacy = PrivacyActions(runtime, appContext, themePrefs, appLockStore, sessions)
    internal val providers = ProviderActions(runtime, uiState, sessions)
    internal val imports = BillImportActions(runtime, uiState, review)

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
                runtime.attach(repo)
                sessions.localLedgerHarnessEnabled.value = repo.getLocalHarnessGrant() != null
                initState.value = InitState.Ready(repo)
                backup.refreshSafetySnapshotCount(repo)
                capture.refreshCaptureAuthorization()
                DatabaseEncryptionManager.consumeQuarantineNotice()?.let { notice ->
                    runtime.showToast(notice)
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

    private fun buildUiStateFlow(repo: BookkeepingRepository): Flow<TuanJiUiState> {
        val controls = combine(
            backup.safetySnapshotCount, sessions.pendingAiSendPreview, sessions.restoredAiInputText,
            sessions.localLedgerHarnessEnabled, sessions.pendingHarnessConfirmation, ::SessionControls
        ).distinctUntilChanged()
        val connections = combine(
            NotificationCaptureService.connection, AccessibilityBookkeepingService.connection, ::Pair
        ).distinctUntilChanged()
        val captureStatus = combine(
            review.drafts, capture.captureSettingsStore.settings,
            capture.listenerAuthorizedState, capture.accessibilityAuthorizedState,
            connections,
            ::CaptureStatus
        ).distinctUntilChanged()
        return ledgerUiState(
            repo, themePrefs.userPrefs, appLockStore::hasPin,
            sessions.activeSessionId, controls, captureStatus, databaseEncryptedState
        )
    }

    fun setAiReminders(enabled: Boolean) {
        viewModelScope.launch { themePrefs.setAiReminders(enabled) }
    }

    fun setTheme(themeId: AppThemeId) {
        viewModelScope.launch {
            themePrefs.setTheme(themeId)
            // 悬浮球服务通过 ThemePreferences.selectedTheme 实时响应主题变更；小组件显式请求刷新
            QuickBookkeepingWidgetProvider.requestRefresh(getApplication<Application>())
        }
    }

    fun setNestNickname(name: String) {
        val trimmed = name.trim().take(20)
        viewModelScope.launch {
            themePrefs.setNestNickname(trimmed)
            runtime.showToast("账本昵称已更新")
        }
    }

    fun setOnboardingCompleted(completed: Boolean) {
        viewModelScope.launch {
            themePrefs.setOnboardingCompleted(completed)
        }
    }

    fun runLedgerSelfCheck() {
        viewModelScope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.runLedgerSelfCheck() }
                .onSuccess { _ledgerSelfCheckReport.value = it }
                .onFailure { runtime.showToast("自检失败：${it.message ?: "未知错误"}") }
        }
    }

    fun dismissLedgerSelfCheck() {
        _ledgerSelfCheckReport.value = null
    }

    fun setHideAssetAmounts(hide: Boolean) {
        viewModelScope.launch { themePrefs.setHideAssetAmounts(hide) }
    }

    fun setFloatingBallEnabled(enabled: Boolean) {
        viewModelScope.launch { themePrefs.setFloatingBallEnabled(enabled) }
    }
}

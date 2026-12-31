package com.tuanji.bookkeeping

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.core.content.IntentCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import com.tuanji.bookkeeping.data.model.RootType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tuanji.bookkeeping.accessibility.ReceiptOverlayController
import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.ai.AiHarnessCandidateItem
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.ui.TuanJiViewModel
import com.tuanji.bookkeeping.ui.components.AppLockOverlay
import com.tuanji.bookkeeping.ui.components.NavDestination
import com.tuanji.bookkeeping.ui.components.ProvideToday
import com.tuanji.bookkeeping.ui.components.QuickTransactionOverlay
import com.tuanji.bookkeeping.ui.components.ChatAxisButton
import com.tuanji.bookkeeping.ui.components.TuanJiThemeBottomBar
import com.tuanji.bookkeeping.ui.components.VoiceMode
import com.tuanji.bookkeeping.ui.components.rememberChatDictation
import com.tuanji.bookkeeping.ui.components.rememberVoiceStart
import com.tuanji.bookkeeping.ui.components.calculateWidthClass
import com.tuanji.bookkeeping.ui.screens.AboutAppPage
import com.tuanji.bookkeeping.ui.screens.AccessibilityCapturePage
import com.tuanji.bookkeeping.ui.screens.AiAndVoiceHubPage
import com.tuanji.bookkeeping.ui.screens.AiChatScreen
import com.tuanji.bookkeeping.ui.screens.AiProvidersManagerDialog
import com.tuanji.bookkeeping.ui.screens.AssetsAndAmortizationScreen
import com.tuanji.bookkeeping.ui.screens.AutoBookkeepingHubPage
import com.tuanji.bookkeeping.ui.screens.BillCalendarPage
import com.tuanji.bookkeeping.ui.screens.BillImportWizardDialog
import com.tuanji.bookkeeping.ui.screens.BillsScreen
import com.tuanji.bookkeeping.ui.screens.BudgetOverviewPage
import com.tuanji.bookkeeping.ui.screens.CaptureAppWhitelistPage
import com.tuanji.bookkeeping.ui.screens.CatalogDirectoryHubPage
import com.tuanji.bookkeeping.ui.screens.ChatHistoryPage
import com.tuanji.bookkeeping.ui.screens.DataManagementPage
import com.tuanji.bookkeeping.ui.components.LocalToday
import com.tuanji.bookkeeping.ui.screens.EventBalancesDialog
import com.tuanji.bookkeeping.ui.screens.FloatingBallPage
import com.tuanji.bookkeeping.ui.screens.HabitMemoryDialog
import com.tuanji.bookkeeping.ui.screens.LocalSecurityDialog
import com.tuanji.bookkeeping.ui.screens.ManageAndSettingsScreen
import com.tuanji.bookkeeping.ui.screens.NotificationCapturePage
import com.tuanji.bookkeeping.ui.screens.OfflinePluginHubPage
import com.tuanji.bookkeeping.ui.screens.OnboardingAnchors
import com.tuanji.bookkeeping.ui.screens.OnboardingGuideOverlay
import com.tuanji.bookkeeping.ui.screens.RecurringBillsDialog
import com.tuanji.bookkeeping.ui.screens.RecycleBinFullScreenPage
import com.tuanji.bookkeeping.ui.screens.ReviewInboxDialog
import com.tuanji.bookkeeping.ui.screens.ShortcutsHubPage
import com.tuanji.bookkeeping.ui.screens.StatsTabScreen
import com.tuanji.bookkeeping.ui.screens.TaxonomyManagerDialog
import com.tuanji.bookkeeping.ui.screens.TaxonomySection
import com.tuanji.bookkeeping.ui.screens.TemplateManagerPage
import com.tuanji.bookkeeping.ui.screens.ThemeGalleryPage
import com.tuanji.bookkeeping.ui.screens.UserGuidePage
import com.tuanji.bookkeeping.ui.screens.WidgetGuidePage
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.NavBarStyle
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiSnackbarHost
import com.tuanji.bookkeeping.ui.theme.TuanJiTheme
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : FragmentActivity() {
    private val launchActionState = mutableStateOf<String?>(null)
    private val sharedImageUriState = mutableStateOf<Uri?>(null)
    private val accessibilityEditTransactionState = mutableStateOf<Long?>(null)
    private val openChatSessionState = mutableStateOf<Long?>(null)
    private val isAppPausedState = mutableStateOf(false)
    private lateinit var appViewModel: TuanJiViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appViewModel = ViewModelProvider(this)[TuanJiViewModel::class.java]
        if (savedInstanceState == null) {
            // 进程重建时系统会重投原 Intent；只消费首次启动，避免重复弹出分享识图/编辑面板。
            launchActionState.value = intent?.getStringExtra(QuickBookkeepingWidgetProvider.EXTRA_LAUNCH_ACTION)
            sharedImageUriState.value = extractSharedImageUri(intent)
            accessibilityEditTransactionState.value = extractAccessibilityEditTransactionId(intent)
            openChatSessionState.value = extractOpenChatSessionId(intent)
        }
        enableEdgeToEdge()
        setContent {
            // 全 App 共用一个“今天”，跨零点自动刷新，避免各页面缓存旧日期。
            ProvideToday {
                TuanJiRootApp(
                    vm = appViewModel,
                    isAppPaused = isAppPausedState.value,
                    pendingLaunchAction = launchActionState.value,
                    onConsumedLaunchAction = { launchActionState.value = null },
                    sharedImageUri = sharedImageUriState.value,
                    onConsumedSharedImage = { sharedImageUriState.value = null },
                    pendingAccessibilityEditTxId = accessibilityEditTransactionState.value,
                    onConsumedAccessibilityEdit = { accessibilityEditTransactionState.value = null },
                    pendingOpenChatSessionId = openChatSessionState.value,
                    onConsumedOpenChatSession = { openChatSessionState.value = null }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isAppPausedState.value = false
        appViewModel.refreshCaptureAuthorization()
        appViewModel.refreshRecurringOccurrences()
        // 回到前台时刷新桌面小组件，补上在后台期间或上次保存后的数据变化。
        QuickBookkeepingWidgetProvider.requestRefresh(this)
    }

    override fun onPause() {
        super.onPause()
        isAppPausedState.value = true
        // 用户记账后按 Home/切走时也刷新桌面小组件，不必等下次打开 App。
        QuickBookkeepingWidgetProvider.requestRefresh(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            appViewModel.lockIfEnabled()
        }
    }

    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val act = intent.getStringExtra(QuickBookkeepingWidgetProvider.EXTRA_LAUNCH_ACTION)
        if (!act.isNullOrBlank()) {
            launchActionState.value = act
        }
        extractSharedImageUri(intent)?.let { sharedImageUriState.value = it }
        extractAccessibilityEditTransactionId(intent)?.let { accessibilityEditTransactionState.value = it }
        extractOpenChatSessionId(intent)?.let { sid ->
            openChatSessionState.value = sid
            intent.removeExtra(AiChatTaskManager.EXTRA_OPEN_CHAT_SESSION_ID)
        }
    }

    private fun extractOpenChatSessionId(intent: Intent?): Long? {
        if (intent == null || !intent.hasExtra(AiChatTaskManager.EXTRA_OPEN_CHAT_SESSION_ID)) return null
        val sid = intent.getLongExtra(AiChatTaskManager.EXTRA_OPEN_CHAT_SESSION_ID, -1L)
        return sid.takeIf { it > 0L }
    }

    private fun extractAccessibilityEditTransactionId(intent: Intent?): Long? =
        ReceiptOverlayController.consumeEdit(intent)

    private fun extractSharedImageUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_SEND) return null
        if (!intent.type.orEmpty().startsWith("image/")) return null
        return runCatching {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?.takeIf { it.scheme == "content" && !it.authority.isNullOrBlank() }
        }.getOrNull()
    }
}

@Composable
fun TuanJiRootApp(
    vm: TuanJiViewModel = viewModel(),
    isAppPaused: Boolean = false,
    pendingLaunchAction: String? = null,
    onConsumedLaunchAction: () -> Unit = {},
    sharedImageUri: Uri? = null,
    onConsumedSharedImage: () -> Unit = {},
    pendingAccessibilityEditTxId: Long? = null,
    onConsumedAccessibilityEdit: () -> Unit = {},
    pendingOpenChatSessionId: Long? = null,
    onConsumedOpenChatSession: () -> Unit = {}
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val isAppLocked by vm.isAppLocked.collectAsStateWithLifecycle()
    val appLockNotice by vm.appLockNotice.collectAsStateWithLifecycle()
    val testResult by vm.providerTestResult.collectAsStateWithLifecycle()
    val isTestingProvider by vm.isTestingProvider.collectAsStateWithLifecycle()
    val modelFetchState by vm.modelFetchState.collectAsStateWithLifecycle()
    val importWizardState by vm.billImportWizardState.collectAsStateWithLifecycle()
    val ledgerSelfCheckReport by vm.ledgerSelfCheckReport.collectAsStateWithLifecycle()
    val reviewOpenRequest by vm.reviewOpenRequest.collectAsStateWithLifecycle()
    val activeMemoryUndoTokens by vm.activeMemoryUndoTokens.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current as? ComponentActivity

    // 1. Independent Screenshot Blocking (FLAG_SECURE)
    // Android 12 及以下没有 setRecentsScreenshotEnabled，用 FLAG_SECURE 兜底多任务隐藏，
    // 避免独立 Dialog 窗口在最近任务缩略图中露出账单（旧系统上同时阻止截屏）。
    val needsSecureWindow = state.blockScreenshotsEnabled || isAppLocked ||
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && state.hideInRecentsEnabled)
    DisposableEffect(activity, needsSecureWindow) {
        if (activity != null) {
            if (needsSecureWindow) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose {}
    }

    // 2. Independent Recents / Multitasking Hiding (Android 13+ official API; pre-13 falls back to pause veil)
    DisposableEffect(activity, state.hideInRecentsEnabled, isAppLocked) {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(!(state.hideInRecentsEnabled || isAppLocked))
        }
        onDispose {}
    }

    // Dynamically keep status bar & navigation bar icons readable in BOTH light & dark themes!
    DisposableEffect(activity, state.themeId.isDark) {
        if (activity != null) {
            val isDark = state.themeId.isDark
            activity.enableEdgeToEdge(
                statusBarStyle = if (isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                },
                navigationBarStyle = if (isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
            )
        }
        onDispose {}
    }

    // 中轴对称 5 栏导航：左翼「账单 · 统计」— 中轴核心首屏「智记」— 右翼「资产 · 我的」
    val destinations = remember {
        listOf(
            NavDestination("账单", Icons.AutoMirrored.Rounded.ReceiptLong),
            NavDestination("统计", Icons.Rounded.DonutLarge),
            NavDestination("智记", Icons.Rounded.AutoAwesome),
            NavDestination("资产", Icons.Rounded.AccountBalanceWallet),
            NavDestination("我的", Icons.Rounded.Person)
        )
    }

    val pagerState = rememberPagerState(initialPage = 2, pageCount = { destinations.size })
    var requestedAllLedgers by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var replayOnboarding by rememberSaveable { mutableStateOf(false) }
    val showOnboarding = replayOnboarding || (
        !state.hasCompletedOnboarding &&
            state.ledgerOverview.activeCount == 0 &&
            state.chatSessions.isEmpty()
        )
    var replayReturnRoutes by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var replayReturnTab by rememberSaveable { mutableIntStateOf(4) }
    fun navigateToTab(targetIdx: Int) {
        val current = pagerState.currentPage
        scope.launch {
            if (abs(targetIdx - current) > 1) {
                pagerState.scrollToPage(targetIdx)
            } else {
                pagerState.animateScrollToPage(targetIdx)
            }
        }
    }
    var assetsSubTab by rememberSaveable { mutableIntStateOf(0) }
    var savedAssetId by remember { mutableStateOf<Long?>(null) }
    fun showSavedAsset(tab: Int, id: Long) {
        assetsSubTab = tab
        savedAssetId = id
        pagerState.requestScrollToPage(3)
    }
    val todayForRoutes by LocalToday.current
    var budgetYear by rememberSaveable { mutableIntStateOf(todayForRoutes.year) }
    var budgetMonthZeroBased by rememberSaveable { mutableIntStateOf(todayForRoutes.monthValue - 1) }
    var calendarYear by rememberSaveable { mutableIntStateOf(todayForRoutes.year) }
    var calendarMonthZeroBased by rememberSaveable { mutableIntStateOf(todayForRoutes.monthValue - 1) }
    var calendarLedgerId by rememberSaveable { mutableStateOf<Long?>(null) }
    val routeStack = rememberSaveable(
        saver = listSaver(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf<String>() }
    val currentRoute = routeStack.lastOrNull()
    fun pushRoute(route: String) { routeStack.add(route) }
    fun popRoute() { if (routeStack.isNotEmpty()) routeStack.removeAt(routeStack.lastIndex) }
    var openQuickEditorTrigger by rememberSaveable { mutableIntStateOf(0) }
    var creatingTemplate by rememberSaveable { mutableStateOf(false) }
    var quickDate by rememberSaveable { mutableStateOf<Long?>(null) }
    var quickLedger by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorCategoryRoot by rememberSaveable { mutableStateOf<RootType?>(null) }
    val guideState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    LaunchedEffect("mine/guide" in routeStack, replayOnboarding) {
        if ("mine/guide" !in routeStack && !replayOnboarding) guideState.removeState("guide")
    }
    val composerGeneration by vm.chatComposerGeneration.collectAsStateWithLifecycle()
    val voice = androidx.compose.runtime.key(composerGeneration) { rememberChatDictation() }
    val startVoice = rememberVoiceStart(voice)
    fun cancelAxisHold() {
        if (voice.mode == VoiceMode.HOLD) {
            voice.cancel()
            voice.notice = "听写已取消"
        }
    }
    fun onAxisHold(held: Boolean) {
        if (!held) {
            if (voice.mode == VoiceMode.HOLD) voice.stop()
        } else if (!isAppLocked && !isAppPaused && !voice.busy) {
            routeStack.clear()
            pagerState.requestScrollToPage(2)
            startVoice(VoiceMode.HOLD)
        }
    }
    LaunchedEffect(isAppPaused, isAppLocked, currentRoute, pagerState.currentPage) {
        if (isAppPaused || isAppLocked || currentRoute != null || pagerState.currentPage != 2) voice.stop()
    }
    var pendingTemplate by remember { mutableStateOf<TemplateEntity?>(null) }
    var pendingQuickEditTxId by remember { mutableStateOf<Long?>(null) }
    var pendingQuickViewTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingAiImageUri by rememberSaveable(composerGeneration) { mutableStateOf<Uri?>(null) }

    BackHandler(enabled = currentRoute != null || pagerState.currentPage != 2) {
        if (routeStack.isNotEmpty()) {
            routeStack.removeAt(routeStack.lastIndex)
        } else {
            scope.launch { pagerState.animateScrollToPage(2) }
        }
    }

    LaunchedEffect(pendingAccessibilityEditTxId, state.isLoading, isAppLocked) {
        val txId = pendingAccessibilityEditTxId ?: return@LaunchedEffect
        if (state.isLoading || isAppLocked) return@LaunchedEffect
        onConsumedAccessibilityEdit()
        routeStack.clear()
        pendingQuickEditTxId = txId
    }

    LaunchedEffect(sharedImageUri, state.isLoading, isAppLocked) {
        val uri = sharedImageUri ?: return@LaunchedEffect
        if (state.isLoading || isAppLocked) return@LaunchedEffect
        pendingAiImageUri = uri
        onConsumedSharedImage()
        routeStack.clear()
        pagerState.animateScrollToPage(2)
    }

    LaunchedEffect(pendingOpenChatSessionId, state.isLoading, isAppLocked) {
        val sid = pendingOpenChatSessionId ?: return@LaunchedEffect
        if (state.isLoading || isAppLocked) return@LaunchedEffect
        onConsumedOpenChatSession()
        routeStack.clear()
        vm.openChatSessionFromNotification(sid)
        pagerState.animateScrollToPage(2)
    }

    LaunchedEffect(reviewOpenRequest, state.isLoading, isAppLocked) {
        if (reviewOpenRequest == null || state.isLoading || isAppLocked) return@LaunchedEffect
        if (routeStack.lastOrNull() != "home/review") pushRoute("home/review")
        vm.consumeReviewOpenRequest()
    }

    LaunchedEffect(pendingLaunchAction, state.isLoading, isAppLocked) {
        val action = pendingLaunchAction ?: return@LaunchedEffect
        // 冷启动/锁屏时先不消费快捷动作；等解锁并完成加载后再打开编辑器，避免 Dialog 盖过锁层。
        if (state.isLoading || isAppLocked) return@LaunchedEffect
        when (action) {
            QuickBookkeepingWidgetProvider.ACTION_QUICK_ADD -> {
                onConsumedLaunchAction()
                routeStack.clear()
                openQuickEditorTrigger++
            }
            QuickBookkeepingWidgetProvider.ACTION_QUICK_AI -> {
                onConsumedLaunchAction()
                routeStack.clear()
                pagerState.scrollToPage(2)
            }
        }
    }

    ToastSnackbarEffect(vm = vm, snackbarHostState = snackbarHostState)

    TuanJiTheme(themeId = state.themeId) {
        if (state.isLoading) {
            AppStartupScreen(error = state.initError, onRetry = vm::retryInit)
        }
        val density = LocalDensity.current
        val isImeVisible = WindowInsets.ime.getBottom(density) > 0

        if (!state.isLoading) BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val widthClass = calculateWidthClass(maxWidth)
            val useRail = widthClass.isDualPane
            var composerAnchor by remember { mutableStateOf<Rect?>(null) }
            var axisAnchor by remember { mutableStateOf<Rect?>(null) }
            var navAnchor by remember { mutableStateOf<Rect?>(null) }
            LaunchedEffect(useRail) {
                axisAnchor = null
                navAnchor = null
            }

            Scaffold(
                snackbarHost = { TuanJiSnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    if (!useRail && !isImeVisible && currentRoute == null) {
                        TuanJiThemeBottomBar(
                            destinations = destinations,
                            selectedIndex = pagerState.currentPage,
                            onSelect = { idx ->
                                routeStack.clear()
                                navigateToTab(idx)
                            },
                            onCenterVoiceTrigger = ::onAxisHold,
                            onCancelVoice = ::cancelAxisHold,
                            onAxisBoundsChanged = { axisAnchor = it },
                            onBarBoundsChanged = { navAnchor = it }
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding()
                ) {
                    if (useRail) {
                        val railDesign = LocalTuanJiDesign.current
                        val railExt = LocalTuanJiColors.current
                        val railSelectedTint = when (railDesign.navBarStyle) {
                            NavBarStyle.SCHOLAR_SEAL_AXIS -> railExt.sealRed
                            NavBarStyle.FULL_MOON_AXIS -> railExt.goldAccent
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val railIndicator = when (railDesign.navBarStyle) {
                            NavBarStyle.JADE_ORB_AXIS -> railExt.softHighlight
                            NavBarStyle.FULL_MOON_AXIS -> railExt.goldAccent.copy(alpha = 0.16f)
                            NavBarStyle.SCHOLAR_SEAL_AXIS -> railExt.sealRed.copy(alpha = 0.12f)
                            NavBarStyle.LIQUID_CAPSULE_AXIS -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        }
                        val railItemColors = NavigationRailItemDefaults.colors(
                            selectedIconColor = railSelectedTint,
                            selectedTextColor = railSelectedTint,
                            indicatorColor = railIndicator,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val railContainer = if (railDesign.navBarStyle == NavBarStyle.FULL_MOON_AXIS) {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                        NavigationRail(
                            containerColor = railContainer,
                            modifier = Modifier
                                .fillMaxHeight()
                                .onGloballyPositioned { coords ->
                                    if (coords.isAttached) navAnchor = coords.boundsInRoot()
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.qinghuan_mascot),
                                    contentDescription = "清欢账本",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .padding(bottom = 6.dp)
                                        .size(38.dp)
                                        .clip(CircleShape)
                                )
                                destinations.forEachIndexed { idx, dest ->
                                    if (idx == 2) {
                                        ChatAxisButton(
                                            isSelected = pagerState.currentPage == idx,
                                            navBarStyle = railDesign.navBarStyle,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .onGloballyPositioned { coords ->
                                                    if (coords.isAttached) axisAnchor = coords.boundsInRoot()
                                                },
                                            onClick = {
                                                routeStack.clear()
                                                navigateToTab(idx)
                                            },
                                            onHold = ::onAxisHold,
                                            onCancel = ::cancelAxisHold
                                        )
                                    } else {
                                        NavigationRailItem(
                                            selected = pagerState.currentPage == idx,
                                            onClick = {
                                                routeStack.clear()
                                                navigateToTab(idx)
                                            },
                                            colors = railItemColors,
                                            icon = { Icon(dest.icon, contentDescription = dest.label, modifier = Modifier.size(22.dp)) },
                                            label = { Text(dest.label, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }
                            }
                        }
                        VerticalDivider(
                            thickness = 1.dp,
                            color = if (railDesign.navBarStyle == NavBarStyle.FULL_MOON_AXIS) {
                                railExt.goldAccent.copy(alpha = 0.28f)
                            } else {
                                railExt.cardBorder
                            }
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = currentRoute == null,
                        beyondViewportPageCount = 1,
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = pagerState,
                            snapPositionalThreshold = 0.25f
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (currentRoute != null) Modifier.clearAndSetSemantics {} else Modifier)
                    ) { page ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (page) {
                                0 -> BillsScreen(
                                    state = state,
                                    requestedAllLedgers = requestedAllLedgers,
                                    onScopeConsumed = { requestedAllLedgers = null },
                                    onCopyAttachment = vm::copyAttachmentUri,
                                    onDeleteAttachment = vm::deleteUnsavedAttachment,
                                    observeTransactionsInRange = vm::observeTransactionsInRange,
                                    observeTransactionsForLedger = vm::observeTransactionsForLedger,
                                    observeEntitiesInRange = vm::observeEntitiesInRange,
                                    observeOffsetTotalForTarget = vm::observeOffsetTotalForTarget,
                                    loadTransaction = vm::loadTransaction,
                                    onSaveTransaction = { payload, onResult ->
                                        vm.saveEditorPayload(payload, onResult)
                                    },
                                    onSaveEvent = { draft, onResult ->
                                        vm.saveEvent(draft, onResult)
                                    },
                                    onDeleteEvent = vm::deleteEvent,
                                    onSettleEventBalance = { balance, amountCents, accountId, occurredAtMillis, platformId, note ->
                                        vm.settleEventBalance(balance, amountCents, accountId, occurredAtMillis, platformId, note)
                                    },
                                    onVoidEventSettlement = vm::voidEventSettlement,
                                    onSaveTemplate = { vm.saveTemplate(it) },
                                    recommendMemory = vm::recommendMemory,
                                    onSaveMemoryRule = vm::saveMemoryRule,
                                    onDeleteTransaction = vm::deleteTransaction,
                                    onOpenCalendar = { y, m, lid ->
                                        calendarYear = y
                                        calendarMonthZeroBased = m
                                        calendarLedgerId = lid
                                        pushRoute("bills/calendar")
                                    },
                                    onOpenBudget = { y, m ->
                                        budgetYear = y
                                        budgetMonthZeroBased = m
                                        pushRoute("bills/budget")
                                    },
                                    onOpenRecurring = { pushRoute("home/recurring") },
                                    onOpenReceivables = { pushRoute("home/receivables") },
                                    onOpenTemplates = { pushRoute("home/templates") },
                                    onImportBills = { pushRoute("data/import") },
                                    onOpenReviewInbox = { pushRoute("home/review") },
                                    onManageCategories = { editorCategoryRoot = it },
                                    onManageLedgers = { pushRoute("mine/taxonomy/ledgers") },
                                    onGoAiTab = { scope.launch { pagerState.animateScrollToPage(2) } }
                                )
                                1 -> StatsTabScreen(
                                    state = state,
                                    initialLedgerId = null,
                                    observeStatsInRange = vm::observeStatsInRange,
                                    onSelectTransaction = { id -> pendingQuickViewTxId = id },
                                    onAddManual = { ledger -> quickLedger = ledger; openQuickEditorTrigger++ }
                                )
                                2 -> AiChatScreen(
                                    showHeaderActions = !showOnboarding,
                                    loadBills = vm::loadReviewBills,
                                    streamingReply = vm.streamingReply,
                                    activeChatTask = vm.activeChatTask,
                                    backgroundActiveTaskCount = vm.backgroundActiveTaskCount,
                                    onStopGeneration = vm::stopChatGeneration,
                                    state = state,
                                    activeMemoryUndoTokens = activeMemoryUndoTokens,
                                    onSendPrompt = vm::sendChatPrompt,
                                    onSendDocument = vm::sendChatDocument,
                                    onConfirmAiSend = vm::confirmAiSend,
                                    onRejectAiSend = vm::rejectAiSendUseLocal,
                                    onCancelAiSend = { pendingAiImageUri = vm.cancelAiSend() },
                                    onConsumeRestoredInput = vm::consumeRestoredAiInput,
                                    onConfirmDraft = vm::confirmAiDraft,
                                    onConfirmAllDrafts = vm::confirmAllAiDrafts,
                                    onUndoDraft = vm::undoAiDraft,
                                    onCancelDrafts = vm::cancelAiDraftCard,
                                    onUpdateDraft = vm::updateAiDraftInMessage,
                                    onBatchEdit = vm::applyAiBatch,
                                    onSnapshotAction = vm::applySnapshotDrafts,
                                    onConfirmAssetDraft = vm::confirmAiAssetDraft,
                                    onCancelAssetDraft = vm::cancelAiAssetDraft,
                                    onUndoAssetDraft = vm::undoAiAssetDraft,
                                    onUndoMemoryAction = vm::undoMemoryAction,
                                    onUndoHarnessOperation = vm::undoHarnessOperation,
                                    onConfirmHarnessCandidate = { row: AiHarnessCandidateItem ->
                                        val title = row.merchant.ifBlank { row.categoryName.ifBlank { "这笔账单" } }
                                        vm.sendChatPrompt(
                                            "选择账单 ${row.stableId}（${row.occurredDate} ${title} ${com.tuanji.bookkeeping.domain.FormatUtils.formatYuan(row.amountCents)}），请继续执行刚才的操作。",
                                            null
                                        )
                                    },
                                    onOpenHarnessSettings = { pushRoute("mine/ai_voice") },
                                    onAppAction = { message ->
                                        val action = com.tuanji.bookkeeping.ai.AiDraftPayloadCodec.decodeTextMeta(message.payloadJson)?.appAction
                                        if (action?.action == "OPEN") {
                                            if (action.value == "BUDGET") {
                                                budgetYear = todayForRoutes.year
                                                budgetMonthZeroBased = todayForRoutes.monthValue - 1
                                            }
                                            com.tuanji.bookkeeping.ai.AiAppTool.pages[action.value]?.let { pushRoute(it.second) }
                                        } else vm.undoAppAction(message)
                                    },
                                    onConfirmHarnessDestructive = vm::confirmHarnessDestructiveAction,
                                    onDismissHarnessDestructive = vm::dismissHarnessDestructiveAction,
                                    onStartNewChat = vm::startNewChatSession,
                                    onSelectSession = vm::selectChatSession,
                                    onDeleteSession = vm::deleteChatSession,
                                    onGoBillsTab = { allLedgers ->
                                        requestedAllLedgers = allLedgers
                                        navigateToTab(0)
                                    },
                                    onOpenProviderSettings = { pushRoute("ai/providers") },
                                    onClearChatFilters = vm::clearChatFilters,
                                    onOpenHabits = { pushRoute("mine/taxonomy/habit") },
                                    onOpenHistory = { pushRoute("ai/history") },
                                    onOpenAutoBookkeeping = { pushRoute("mine/auto") },
                                    onViewBill = { pendingQuickViewTxId = it },
                                    onEditAutoTransaction = { txId -> pendingQuickEditTxId = txId },
                                    onOpenBudget = {
                                        budgetYear = todayForRoutes.year
                                        budgetMonthZeroBased = todayForRoutes.monthValue - 1
                                        pushRoute("bills/budget")
                                    },
                                    onOpenDataManagement = { pushRoute("mine/data") },
                                    onQuickAddManual = { openQuickEditorTrigger++ },
                                    voice = voice,
                                    onStartVoice = { startVoice(VoiceMode.TAP) },
                                    pendingImageUri = pendingAiImageUri,
                                    onConsumedPendingImage = { pendingAiImageUri = null },
                                    onComposerBoundsChanged = { composerAnchor = it }
                                )
                                3 -> AssetsAndAmortizationScreen(
                                    state = state,
                                    selectedSubTab = assetsSubTab,
                                    onSelectSubTab = { assetsSubTab = it },
                                    onToggleHideAmounts = vm::setHideAssetAmounts,
                                    savedAssetId = savedAssetId,
                                    onSavedAssetVisible = { savedAssetId = null },
                                    onSaveSnapshotPeriod = { id, title, date, note, entries ->
                                        vm.saveSnapshotPeriod(id, title, date, note, entries) { showSavedAsset(0, it) }
                                    },
                                    onDeleteSnapshotPeriod = vm::deleteSnapshotPeriod,
                                    onSaveAmortizationItem = { item ->
                                        val tab = if (item.itemType == com.tuanji.bookkeeping.data.model.AmortizationItemType.SUBSCRIPTION) 2 else 1
                                        vm.saveAmortizationItem(item) { showSavedAsset(tab, it) }
                                    },
                                    onDeleteAmortizationItem = vm::deleteAmortizationItem,
                                    onIncrementUsage = vm::incrementUsage,
                                    onCreateRecurringFromSubscription = vm::createRecurringFromSubscription,
                                    onManageAccounts = { pushRoute("mine/taxonomy/accounts") },
                                    loadEntitiesBetween = vm::loadEntitiesBetween
                                )
                                4 -> ManageAndSettingsScreen(
                                    state = state,
                                    onOpenAutoBookkeeping = { pushRoute("mine/auto") },
                                    onOpenAiVoiceHub = { pushRoute("mine/ai_voice") }, onOpenHabits = { pushRoute("mine/taxonomy/habit") },
                                    onOpenDirectory = { pushRoute("mine/taxonomy/$it") },
                                    onOpenCatalogHub = { pushRoute("mine/catalog") },
                                    onOpenTheme = { pushRoute("mine/appearance/theme") },
                                    onOpenShortcuts = { pushRoute("mine/shortcuts") },
                                    onOpenDataManagement = { pushRoute("mine/data") },
                                    onOpenRecycle = { pushRoute("mine/data/recycle") },
                                    onOpenPrivacySecurity = { pushRoute("mine/data/security") },
                                    onOpenUserGuide = { pushRoute("mine/guide") },
                                    onOpenAbout = { pushRoute("mine/about") },
                                    onUpdateNestNickname = vm::setNestNickname,
                                    onNavigateToBills = { navigateToTab(0) },
                                    onNavigateToAssets = { subTab ->
                                        assetsSubTab = subTab
                                        navigateToTab(3)
                                    }
                                )
                            }
                        }
                    }

                    QuickTransactionOverlay(
                        state = state,
                        openEditorTrigger = openQuickEditorTrigger,
                        templateRequested = creatingTemplate,
                        initialDate = quickDate,
                        initialLedger = quickLedger,
                        onConsumeOpenEditor = {
                            openQuickEditorTrigger = 0
                            creatingTemplate = false
                            quickDate = null
                            quickLedger = null
                        },
                        pendingTemplate = pendingTemplate,
                        onConsumedPendingTemplate = { pendingTemplate = null },
                        pendingEditTxId = pendingQuickEditTxId,
                        onConsumedPendingEditTx = { pendingQuickEditTxId = null },
                        pendingViewTxId = pendingQuickViewTxId,
                        onConsumedPendingViewTx = { pendingQuickViewTxId = null },
                        onCopyAttachment = vm::copyAttachmentUri,
                        onDeleteAttachment = vm::deleteUnsavedAttachment,
                        loadTransaction = vm::loadTransaction,
                        observeOffsetTotalForTarget = vm::observeOffsetTotalForTarget,
                        recommendMemory = vm::recommendMemory,
                        onSaveMemoryRule = vm::saveMemoryRule,
                        onSaveTemplate = vm::saveTemplate,
                        onSaveTransaction = { payload, onResult -> vm.saveEditorPayload(payload, onResult) },
                        onSaveEvent = { draft, onResult -> vm.saveEvent(draft, onResult) },
                        onDeleteTransaction = vm::deleteTransaction,
                        onManageCategories = { editorCategoryRoot = it }
                    )

                    val manager: @Composable (TaxonomySection, () -> Unit) -> Unit = { section, dismiss ->
                        TaxonomyManagerDialog(
                                section = section,
                            initialRootType = editorCategoryRoot ?: RootType.EXPENSE,
                                state = state,
                                onDismiss = dismiss,
                                onSaveCategory = vm::saveCategory,
                                onArchiveCategory = vm::archiveCategory,
                                onSaveLedger = vm::saveLedger,
                                onSetDefaultLedger = vm::setDefaultLedger,
                                onArchiveLedger = vm::archiveLedger,
                                onUnarchiveLedger = vm::unarchiveLedger,
                                onSavePerson = vm::savePerson,
                                onArchivePerson = vm::archivePerson,
                                onSavePlatform = vm::savePlatform,
                                onArchivePlatform = vm::archivePlatform,
                                onSavePaymentAccount = vm::savePaymentAccount,
                                onArchivePaymentAccount = vm::archivePaymentAccount
                            )
                    }
                    // Keep the editor and the page that opened it mounted while managing categories.
                    if (editorCategoryRoot != null && !isAppLocked) {
                        androidx.compose.ui.window.Dialog(
                            onDismissRequest = { editorCategoryRoot = null },
                            properties = androidx.compose.ui.window.DialogProperties(
                                usePlatformDefaultWidth = false,
                                decorFitsSystemWindows = false
                            )
                        ) {
                            SyncDialogSystemBars()
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                    manager(TaxonomySection.CATEGORIES) { editorCategoryRoot = null }
                                }
                            }
                        }
                    }

                    if (currentRoute != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                // 仅作为命中占位阻挡点击穿透到底层 Pager，不消费事件，避免拦截子页滚动/点击。
                                .pointerInput(currentRoute) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent()
                                        }
                                    }
                                },
                            color = MaterialTheme.colorScheme.background
                        ) {
                            when (currentRoute) {
                                "mine/auto" -> AutoBookkeepingHubPage(
                                    state = state,
                                    onBack = { popRoute() },
                                    onOpenAccessibility = { pushRoute("mine/auto/accessibility") },
                                    onOpenNotification = { pushRoute("mine/auto/notification") }
                                )
                                "mine/plugins" -> OfflinePluginHubPage(onBack = { popRoute() })
                                "bills/budget" -> BudgetOverviewPage(
                                    state = state,
                                    initialYear = budgetYear,
                                    initialMonthZeroBased = budgetMonthZeroBased,
                                    observeEntitiesInRange = vm::observeEntitiesInRange,
                                    onSetBudget = vm::setBudget,
                                    onCopyPreviousMonthBudget = vm::copyBudgetsFromPreviousMonth,
                                    onDismiss = { popRoute() }
                                )
                                "bills/calendar" -> BillCalendarPage(
                                    state = state,
                                    initialYear = calendarYear,
                                    initialMonthZeroBased = calendarMonthZeroBased,
                                    initialLedgerId = calendarLedgerId,
                                    observeTransactionsInRange = vm::observeTransactionsInRange,
                                    onSelectTransaction = { txId -> pendingQuickViewTxId = txId },
                                    onAddOnDate = { date, ledger ->
                                        quickDate = date
                                        quickLedger = ledger
                                        openQuickEditorTrigger++
                                    },
                                    onDismiss = { popRoute() }
                                )
                                "mine/auto/accessibility" -> AccessibilityCapturePage(
                                    state = state,
                                    onBack = { popRoute() },
                                    onSetEnabled = vm::setAccessibilityCaptureEnabled,
                                    onSetAiClassifyEnabled = vm::setAccessibilityAiClassifyEnabled,
                                    onSetAllowDetailPage = vm::setAccessibilityAllowDetailPage,
                                    onSetFloatingBallTapScreenCapture = vm::setFloatingBallTapScreenCapture,
                                    onProviders = { pushRoute("ai/providers") },
                                    onPrivacy = { pushRoute("mine/data/security") },
                                    onOpenApps = { pushRoute("mine/auto/accessibility/apps") },
                                    onRefreshAuthorization = vm::refreshCaptureAuthorization
                                )
                                "mine/auto/accessibility/apps" -> CaptureAppWhitelistPage(
                                    title = "允许自动记账的应用",
                                    selectedPackages = state.accessibilityAllowedPackages,
                                    onSetPackageAllowed = vm::setAccessibilityAllowedPackage,
                                    onBack = { popRoute() }
                                )
                                "mine/auto/notification" -> NotificationCapturePage(
                                    state = state,
                                    onBack = { popRoute() },
                                    onSetEnabled = vm::setNotificationCaptureEnabled,
                                    onOpenApps = { pushRoute("mine/auto/notification/apps") },
                                    onRefreshAuthorization = vm::refreshCaptureAuthorization
                                )
                                "mine/auto/notification/apps" -> CaptureAppWhitelistPage(
                                    title = "允许捕获通知的应用",
                                    selectedPackages = state.notificationAllowedPackages,
                                    onSetPackageAllowed = vm::setNotificationAllowedPackage,
                                    onBack = { popRoute() }
                                )
                                "mine/taxonomy/categories",
                                "mine/taxonomy/ledgers",
                                "mine/taxonomy/people",
                                "mine/taxonomy/platforms",
                                "mine/taxonomy/accounts" -> {
                                    val section = when (currentRoute) {
                                        "mine/taxonomy/categories" -> TaxonomySection.CATEGORIES
                                        "mine/taxonomy/ledgers" -> TaxonomySection.LEDGERS
                                        "mine/taxonomy/people" -> TaxonomySection.PEOPLE
                                        "mine/taxonomy/platforms" -> TaxonomySection.PLATFORMS
                                        else -> TaxonomySection.ACCOUNTS
                                    }
                                    manager(section) { popRoute() }
                                }
                                "mine/taxonomy/habit" -> HabitMemoryDialog(
                                    state = state,
                                    onUpdateSettings = vm::updateMemorySettings,
                                    onSaveAlias = vm::saveMemoryAlias,
                                    onSetAliasEnabled = vm::setMemoryAliasEnabled,
                                    onDeleteAlias = vm::deleteMemoryAlias,
                                    onSaveRule = vm::saveMemoryRule,
                                    onSetRuleEnabled = vm::setMemoryRuleEnabled,
                                    onDeleteRule = vm::deleteMemoryRule,
                                    onDeleteEvidenceGroup = vm::deleteMemoryEvidenceGroup,
                                    onClearMemory = vm::clearPersonalMemory,
                                    onDismiss = { popRoute() }
                                )
                                "mine/data" -> DataManagementPage(
                                    state = state,
                                    onBack = { popRoute() },
                                    onOpenImportWizard = { pushRoute("data/import") },
                                    onExportEncryptedBackup = vm::exportEncryptedBackupToUri,
                                    onExportBackupJson = vm::exportBackupToUri,
                                    onImportBackupJson = vm::importBackupFromUri,
                                    onExportBillsCsv = vm::exportCsvToUri,
                                    onLoadDemoData = vm::loadDemoData,
                                    onClearAllRecords = vm::clearAllUserRecords,
                                    onOpenRecycle = { pushRoute("mine/data/recycle") },
                                    onOpenSecurity = { pushRoute("mine/data/security") },
                                    onRunLedgerSelfCheck = vm::runLedgerSelfCheck,
                                    ledgerSelfCheckReport = ledgerSelfCheckReport,
                                    onDismissLedgerSelfCheck = vm::dismissLedgerSelfCheck
                                )
                                "mine/data/security" -> LocalSecurityDialog(
                                    state = state,
                                    onEnableAppLock = vm::enableAppLockWithPin,
                                    onDisableAppLock = vm::disableAppLockWithPin,
                                    onChangeAppLockPin = vm::changeAppLockPin,
                                    onSetBiometricEnabled = vm::setBiometricUnlockEnabled,
                                    onSetBlockScreenshotsEnabled = vm::setBlockScreenshotsEnabled,
                                    onSetHideInRecentsEnabled = vm::setHideInRecentsEnabled,
                                    onSetAiSendScope = vm::setAiSendScope,
                                    onSetAiContextScopesEnabled = vm::setAiContextScopesEnabled,
                                    onSetLocalLedgerHarnessEnabled = vm::setLocalLedgerHarnessEnabled,
                                    onResetAiTextGrants = vm::resetAiTextGrants,
                                    onRestoreLatestSafetySnapshot = vm::restoreLatestSafetySnapshot,
                                    onDismiss = { popRoute() }
                                )
                                "mine/ai_voice" -> AiAndVoiceHubPage(
                                    state = state,
                                    onBack = { popRoute() },
                                    onOpenAiProviders = { pushRoute("ai/providers") },
                                    onOpenSessions = { pushRoute("ai/history") },
                                    onOpenPlugins = { pushRoute("mine/plugins") },
                                    onOpenHabits = { pushRoute("mine/taxonomy/habit") },
                                    onSetLocalLedgerHarnessEnabled = vm::setLocalLedgerHarnessEnabled
                                )
                                "mine/catalog" -> CatalogDirectoryHubPage(
                                    state = state,
                                    onBack = { popRoute() },
                                    onOpenDirectory = { pushRoute("mine/taxonomy/$it") }
                                )
                                "mine/shortcuts", "mine/appearance" -> ShortcutsHubPage(
                                    floatingBallEnabled = state.floatingBallEnabled,
                                    onBack = { popRoute() },
                                    onOpenFloatingBall = { pushRoute("mine/appearance/floating") },
                                    onOpenWidget = { pushRoute("mine/appearance/widget") }
                                )
                                "mine/appearance/theme" -> ThemeGalleryPage(
                                    currentTheme = state.themeId,
                                    onBack = { popRoute() },
                                    onSelectTheme = vm::setTheme
                                )
                                "mine/appearance/floating" -> FloatingBallPage(
                                    floatingBallEnabled = state.floatingBallEnabled,
                                    tapScreenCapture = state.floatingBallTapScreenCapture,
                                    onBack = { popRoute() },
                                    onSetFloatingBallEnabled = vm::setFloatingBallEnabled,
                                    onSetTapScreenCapture = vm::setFloatingBallTapScreenCapture
                                )
                                "mine/appearance/widget" -> WidgetGuidePage(onBack = { popRoute() })
                                "mine/guide" -> guideState.SaveableStateProvider("guide") {
                                    UserGuidePage(
                                        onBack = { popRoute() },
                                        onReplayOnboarding = {
                                            replayReturnRoutes = routeStack.toList()
                                            replayReturnTab = pagerState.currentPage
                                            routeStack.clear()
                                            navigateToTab(2)
                                            replayOnboarding = true
                                        },
                                        onOpenAiProviders = { pushRoute("ai/providers") },
                                        onOpenAutoBookkeeping = { pushRoute("mine/auto") },
                                        onOpenDataManagement = { pushRoute("mine/data") },
                                        onOpenPrivacySecurity = { pushRoute("mine/data/security") }
                                    )
                                }
                                "mine/about" -> AboutAppPage(onBack = { popRoute() })
                                "mine/data/recycle" -> RecycleBinFullScreenPage(
                                    state = state,
                                    onRestore = vm::restoreTransaction,
                                    onPermanentlyDelete = vm::permanentlyDeleteTransaction,
                                    onRestoreEvent = vm::restoreEvent,
                                    onPermanentlyDeleteEvent = vm::permanentlyDeleteEvent,
                                    onEmptyAll = vm::emptyRecycleBin,
                                    onDismiss = { popRoute() }
                                )
                                "data/import" -> BillImportWizardDialog(
                                    state = state,
                                    wizardState = importWizardState,
                                    onSelectSource = vm::setImportWizardSource,
                                    onSelectTargetLedger = vm::setImportWizardTargetLedger,
                                    onPickFile = vm::parseImportWizardFile,
                                    onToggleItemSelected = vm::setImportWizardItemSelected,
                                    onToggleSelectAll = vm::toggleImportWizardSelectAll,
                                    onUpdateItem = vm::updateImportWizardItem,
                                    onLoadExistingFingerprints = vm::loadExistingFingerprints,
                                    onConfirmImport = { items, ledgerId ->
                                        vm.importExternalBills(items, ledgerId)
                                        vm.clearImportWizardState()
                                    },
                                    onDismiss = { popRoute() }
                                )
                                "home/review" -> ReviewInboxDialog(
                                    state = state,
                                    onOpenNotification = { pushRoute("mine/auto/notification") },
                                    loadReconciliation = vm::loadReviewReconciliation,
                                    onConfirm = vm::confirmReviewDraft,
                                    onIgnore = vm::ignoreReviewDraft,
                                    onUndo = vm::undoConfirmedReviewDraft,
                                    onUpdate = vm::updateReviewDraft,
                                    onDismiss = { popRoute() }
                                )
                                "home/recurring" -> RecurringBillsDialog(
                                    state = state,
                                    onSaveRule = { rule -> vm.saveRecurringBill(rule) },
                                    onConfirmOccurrence = vm::confirmRecurringOccurrence,
                                    onUndoOccurrence = vm::undoRecurringOccurrence,
                                    onSkipOccurrence = vm::skipRecurringOccurrence,
                                    onCancelRule = vm::cancelRecurringBill,
                                    onRefresh = vm::refreshRecurringOccurrences,
                                    onDismiss = { popRoute() }
                                )
                                "home/receivables" -> EventBalancesDialog(
                                    state = state,
                                    onSaveEvent = vm::saveEvent,
                                    onSettle = { balance, amountCents, accountId, occurredAtMillis, platformId, note ->
                                        vm.settleEventBalance(balance, amountCents, accountId, occurredAtMillis, platformId, note)
                                    },
                                    onDismiss = { popRoute() }
                                )
                                "home/templates" -> TemplateManagerPage(
                                    state = state,
                                    onBack = { popRoute() },
                                    onCreateTemplate = { creatingTemplate = true; openQuickEditorTrigger++ },
                                    onDeleteTemplate = vm::deleteTemplate,
                                    onApplyTemplate = { template -> pendingTemplate = template },
                                    onQuickAddTemplate = vm::quickAddTemplate
                                )
                                "ai/history" -> ChatHistoryPage(
                                    sessions = state.chatSessions,
                                    allMessages = state.activeChatMessages,
                                    activeSessionId = state.activeSessionId,
                                    pinnedSessionIds = state.pinnedSessionIds,
                                    loadAllMessages = vm::loadChatHistoryMessages,
                                    onDismiss = { popRoute() },
                                    onClearContext = { vm.clearCurrentContext(); popRoute() },
                                    onNewChat = {
                                        vm.startNewChatSession()
                                        routeStack.clear()
                                        navigateToTab(2)
                                    },
                                    onSelectSession = { sid ->
                                        vm.selectChatSession(sid)
                                        routeStack.clear()
                                        navigateToTab(2)
                                    },
                                    onTogglePin = vm::togglePinnedSession,
                                    onRenameSession = vm::renameChatSession,
                                    onDeleteSession = vm::deleteChatSession
                                )
                                "ai/providers" -> AiProvidersManagerDialog(
                                    providers = state.aiProviders,
                                    loadUsageMessages = vm::loadChatHistoryMessages,
                                    testResult = testResult,
                                    isTestingProvider = isTestingProvider,
                                    modelFetchState = modelFetchState,
                                    onDismiss = {
                                        vm.clearModelFetchState()
                                        popRoute()
                                    },
                                    onOpenPrivacySecurity = { pushRoute("mine/data/security") },
                                    onSave = vm::saveAiProvider,
                                    onSetActive = vm::setActiveAiProvider,
                                    aiEnabled = state.aiEnabled,
                                    onSetAiEnabled = vm::setAiEnabled,
                                    aiReminders = state.aiReminders,
                                    onSetAiReminders = vm::setAiReminders,
                                    onDelete = vm::deleteAiProvider,
                                    onTest = vm::testAiProvider,
                                    onFetchModels = vm::fetchModelsForProvider,
                                    onClearModelFetch = vm::clearModelFetchState
                                )
                                else -> LaunchedEffect(currentRoute) { popRoute() }
                            }
                        }
                    }
                    }
                }
            }

            // 新手第一次打开引导（全新空账本或从「我的 → 使用指南」重播时展示）
            if (showOnboarding && !isAppLocked) {
                val navVisible = useRail || (!isImeVisible && currentRoute == null)
                val composerVisible = currentRoute == null && pagerState.currentPage == 2
                OnboardingGuideOverlay(
                    currentTheme = state.themeId,
                    initialNickname = state.nestNickname,
                    onSelectTheme = vm::setTheme,
                    onSaveNickname = vm::setNestNickname,
                    onFinishToAi = {
                        replayReturnRoutes = emptyList()
                        replayOnboarding = false
                        vm.setOnboardingCompleted(true)
                        routeStack.clear()
                        navigateToTab(2)
                    },
                    onFinishToImportBackup = {
                        replayReturnRoutes = emptyList()
                        replayOnboarding = false
                        vm.setOnboardingCompleted(true)
                        routeStack.clear()
                        pushRoute("mine/data")
                    },
                    onSkip = {
                        replayOnboarding = false
                        vm.setOnboardingCompleted(true)
                        if (replayReturnRoutes.isNotEmpty()) {
                            routeStack.clear()
                            routeStack.addAll(replayReturnRoutes)
                            navigateToTab(replayReturnTab)
                            replayReturnRoutes = emptyList()
                        }
                    },
                    anchors = OnboardingAnchors(
                        composerBounds = if (composerVisible) composerAnchor else null,
                        axisBounds = if (navVisible) axisAnchor else null,
                        navBounds = if (navVisible) navAnchor else null
                    )
                )
            }

            if (isAppPaused && state.hideInRecentsEnabled && !isAppLocked) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = "清欢账本",
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "账单隐私已隐藏",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

        }

        // 应用锁覆盖层放在最外层：加载页与主界面都能立即被锁屏遮住
        if (isAppLocked) {
            AppLockOverlay(
                biometricEnabled = state.biometricUnlockEnabled,
                onVerifyPin = vm::verifyUnlockPin,
                onBiometricUnlocked = vm::unlockByBiometric,
                lockoutNotice = appLockNotice
            )
        }
    }
}

@Composable
private fun ToastSnackbarEffect(
    vm: TuanJiViewModel,
    snackbarHostState: SnackbarHostState
) {
    val toastEvent by vm.toastEvent.collectAsStateWithLifecycle()
    LaunchedEffect(toastEvent?.id) {
        val event = toastEvent ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = event.message,
            actionLabel = event.actionLabel,
            withDismissAction = event.actionLabel != null,
            duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) {
            event.onAction?.invoke()
        }
        vm.clearToast(event.id)
    }
}

@Composable
private fun AppStartupScreen(error: String?, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        if (error == null) {
            // 与系统启动屏同底色/同品牌图标的静态过渡，不再出现“正在安全打开账本…”文案与转圈加载页。
            Image(
                painter = painterResource(R.drawable.ic_launcher_art),
                contentDescription = "清欢账本",
                modifier = Modifier
                    .size(92.dp)
                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountBalanceWallet,
                    contentDescription = "清欢账本",
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "账本打开失败",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRetry, shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner)) {
                    Text("重试")
                }
            }
        }
    }
}

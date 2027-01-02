package com.tuanji.bookkeeping.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.tuanji.bookkeeping.MainActivity
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.domain.AccessibilityAiClassification
import com.tuanji.bookkeeping.ai.AccessibilityAiClassifier
import com.tuanji.bookkeeping.ai.AccessibilityScreenshotExtraction
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticEntry
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticsStore
import com.tuanji.bookkeeping.data.preferences.CaptureSettings
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.ReviewDraftStore
import com.tuanji.bookkeeping.data.security.AppLockStore
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.Sha256
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPageSnapshot
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPaymentFilterReason
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPaymentParser
import com.tuanji.bookkeeping.engine.bookkeeping.AppCaptureAdapterRegistry
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.OrderlessReplayPolicy
import com.tuanji.bookkeeping.engine.bookkeeping.OrderlessReplayState
import com.tuanji.bookkeeping.engine.bookkeeping.ParsedAccessibilityPayment
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry
import com.tuanji.bookkeeping.engine.bookkeeping.ScreenTriggerDecision
import com.tuanji.bookkeeping.engine.bookkeeping.WechatCaptureAdapter
import com.tuanji.bookkeeping.engine.bookkeeping.WindowEventContext
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintWriter
import kotlin.coroutines.resume

/**
 * 无障碍自动记账服务：
 * - 仅处理用户在设置页开启并勾选白名单应用的支付成功页面；默认关闭；
 * - 页面文本只用于本地纯解析与去重，不保存原文、不写日志、不外发；
 * - 解析成功即通过统一 TransactionDraftWriter 直接入账（不进入待核对草稿）；
 * - 若用户另外开启「清欢智记辅助判断」且存在已启用的视觉模型，保存前截取当前整页截图交给 AI 判断类型/分类，
 *   超时/失败/无服务商立即回退本地规则；用户主动同意时才会联网发送截图；
 * - 入账后由无障碍窗口显示顶部小票，点击打开该笔账单编辑面板。
 */
class AccessibilityBookkeepingService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val repoInitMutex = Mutex()
    private var inspectRunnable: Runnable? = null
    private val retryRunnables = mutableListOf<Runnable>()
    private var pendingPackage: String? = null
    private var retryPackage: String? = null
    private var activePageKey: String? = null
    private var activeVisitSalt: String? = null
    private var activeDraftId: String? = null
    private var lastSuccessAtMillis = 0L
    private var visitCounter = 0L
    private var repository: BookkeepingRepository? = null
    private var overlayController: ReceiptOverlayController? = null
    private var destroyed = false
    private val appLabelCache = HashMap<String, String>()
    private val diagnosticThrottle = HashMap<String, Long>()
    private val blankFallbackThrottle = HashMap<String, Long>()
    private var lastWindowPackage: String? = null
    private var lastWindowClassName: String? = null
    private var lastWindowId = -1
    private var resultEvent: List<String> = emptyList()
    private var settingsObserverJob: Job? = null
    @Volatile private var keepAliveForegroundActive = false
    @Volatile private var screenshotExtractionInFlight = false

    private val captureSettingsStore by lazy { CaptureSettingsStore.getInstance(applicationContext) }
    private val screenshotSupported by lazy { CaptureSettingsStore.supportsPaymentScreenshots(this) }
    private val themePreferences by lazy { ThemePreferences(applicationContext) }
    private val diagnosticsStore by lazy { AccessibilityDiagnosticsStore.getInstance(applicationContext) }
    private val appLockStore by lazy { AppLockStore(applicationContext) }
    private val adapterRegistry: AppCaptureAdapterRegistry = AppCaptureAdapterRegistry.Default
    private val capturePrivacyGate by lazy {
        CapturePrivacyGate(
            screenshotSupported = { screenshotSupported },
            themePreferences = themePreferences,
            captureScreenshot = { captureScreenshotFile() },
            tempScreenshotDir = CapturePrivacyGate.tempScreenshotDir(applicationContext.cacheDir)
        )
    }
    private var screenOffReceiverRegistered = false
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                overlayController?.hideImmediately()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        overlayController = ReceiptOverlayController(this)
        runCatching {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenOffReceiver, filter)
            }
            screenOffReceiverRegistered = true
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        connected = true
        settingsObserverJob?.cancel()
        settingsObserverJob = serviceScope.launch {
            captureSettingsStore.settings.collect(::syncKeepAliveForeground)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnectCapture()
        onInterrupt()
        serviceScope.coroutineContext.cancelChildren()
        overlayController?.hideImmediately()
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {
        mainHandler.removeCallbacksAndMessages(null)
        inspectRunnable = null
        retryRunnables.clear()
        retryPackage = null
        pendingPackage = null
        activePageKey = null
        activeVisitSalt = null
        activeDraftId = null
        lastSuccessAtMillis = 0L
        lastWindowPackage = null
        lastWindowClassName = null
        resultEvent = emptyList()
    }

    override fun onDestroy() {
        destroyed = true
        disconnectCapture()
        if (screenOffReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        mainHandler.removeCallbacksAndMessages(null)
        retryRunnables.clear()
        serviceScope.cancel()
        overlayController?.hideImmediately()
        overlayController = null
        super.onDestroy()
    }

    private fun disconnectCapture() {
        settingsObserverJob?.cancel()
        settingsObserverJob = null
        stopKeepAliveForeground()
        if (activeInstance === this) {
            activeInstance = null
            connected = false
        }
    }

    // 部分系统会冻结已绑定的无障碍进程。只在实际监听支付页期间申请前台运行。
    private fun syncKeepAliveForeground(settings: CaptureSettings) {
        if (activeInstance === this && settings.accessibilityCaptureEnabled &&
            settings.accessibilityAllowedPackages.isNotEmpty()
        ) {
            startKeepAliveForeground()
        } else {
            stopKeepAliveForeground()
        }
    }

    private fun startKeepAliveForeground() {
        if (keepAliveForegroundActive) return
        try {
            val channel = NotificationChannel(
                KEEP_ALIVE_CHANNEL_ID, "自动记账后台服务", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持无障碍自动记账在支付完成时及时响应"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPi = PendingIntent.getActivity(
                this,
                2003,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(this, KEEP_ALIVE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bookkeeping)
                .setContentTitle("清欢账本自动记账运行中")
                .setContentText("正在监听已选应用的支付结果页")
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openPi)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    KEEP_ALIVE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(KEEP_ALIVE_NOTIFICATION_ID, notification)
            }
            keepAliveForegroundActive = true
        } catch (_: IllegalStateException) {
            // 系统限制从后台进入前台服务，保留原本的无障碍监听。
        } catch (_: SecurityException) {
            // 设备策略拒绝前台服务时，不尝试修改权限。
        }
    }

    private fun stopKeepAliveForeground() {
        if (!keepAliveForegroundActive) return
        keepAliveForegroundActive = false
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    // 只保留本实例的计数和白名单事件最大延迟，不记录页面内容。
    private var eventCount = 0L
    private var inspectionCount = 0L
    private var maxEventDelayMs = 0L

    override fun dump(fd: FileDescriptor, writer: PrintWriter, args: Array<out String>) {
        writer.println("connected=$connected fg=$keepAliveForegroundActive events=$eventCount " +
            "inspections=$inspectionCount maxEventDelayMs=$maxEventDelayMs " +
            "receiptWindows=${overlayController?.attachedCount ?: 0} attachFailures=${overlayController?.failureCount ?: 0}")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val safeEvent = event ?: return
        if (destroyed) return
        eventCount++
        val pkg = safeEvent.packageName?.toString()?.trim().orEmpty()
        if (pkg.isBlank() || pkg == packageName) return
        val settings = captureSettingsStore.settings.value
        val policy = AccessibilityCapturePolicy(settings.accessibilityCaptureEnabled,
            settings.accessibilityAllowedPackages, settings.accessibilityAllowDetailPage)
        val adapter = adapterRegistry.forPackage(pkg)
        if (!acceptWindowEvent(safeEvent, pkg, safeEvent.windowId, policy,
                adapter.requiresUnlockedWindow && isDeviceKeyguardLocked())) return
        if (safeEvent.eventTime > 0) {
            maxEventDelayMs = maxOf(maxEventDelayMs, SystemClock.uptimeMillis() - safeEvent.eventTime)
        }
        // 同包事件合并到已排定的检查，持续刷新的倒计时不能无限推迟首次读取。
        if (pendingPackage == pkg) return
        if (retryPackage != pkg) cancelPendingRetries()
        pendingPackage = pkg
        inspectRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            inspectRunnable = null
            val expected = pendingPackage
            pendingPackage = null
            inspectCurrentPage(expected)
        }
        inspectRunnable = runnable
        mainHandler.postDelayed(runnable, EVENT_SETTLE_DELAY_MS)
    }

    internal fun acceptWindowEvent(
        safeEvent: AccessibilityEvent, pkg: String, windowId: Int, policy: AccessibilityCapturePolicy, locked: Boolean,
        activeWindowId: () -> Int? = { rootInActiveWindow?.windowId }
    ): Boolean {
        when (safeEvent.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val cls = safeEvent.className?.toString()?.trim().orEmpty()
                val transient = isTransientViewClass(cls)
                // 旧窗口的容器事件可能晚于新 Activity 到达。只有活动窗口仍匹配时才忽略旧事件。
                if (transient && pkg == lastWindowPackage && windowId != lastWindowId && lastWindowId >= 0 &&
                    policy.enabled && pkg in policy.allowedPackages && !locked && !safeEvent.isPassword &&
                    activeWindowId() == lastWindowId) return false
                if (windowId != lastWindowId || pkg != lastWindowPackage || !transient) {
                    resultEvent = emptyList()
                    lastWindowId = windowId
                    lastWindowPackage = pkg
                    lastWindowClassName = cls
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> Unit
            else -> return false
        }
        if (!policy.enabled || pkg !in policy.allowedPackages) return false
        val adapter = adapterRegistry.forPackage(pkg)
        val eventTexts = if (adapter.supportsEventFallbackWhenRootNull && safeEvent.text.isNotEmpty()) {
            safeEvent.text.map { it.toString() }
        } else {
            emptyList()
        }
        val decision = adapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = pkg,
                windowId = windowId,
                lastWindowPackage = lastWindowPackage,
                lastWindowClassName = lastWindowClassName,
                lastWindowId = lastWindowId,
                isPassword = safeEvent.isPassword,
                isDeviceLocked = locked,
                eventTexts = eventTexts
            ),
            policy
        )
        if (decision.resetActivePageKey) {
            activePageKey = null
        }
        if (!decision.accepted) return false
        decision.capturedEventTexts?.let { resultEvent = it }
        return true
    }

    internal fun takeWechatTexts(
        windowId: Int?, policy: AccessibilityCapturePolicy, visible: List<String>, locked: Boolean
    ): List<String>? {
        val event = resultEvent
        resultEvent = emptyList()
        return WechatCaptureAdapter.extractPageTexts(
            windowClassName = lastWindowClassName,
            windowId = windowId,
            lastWindowPackage = lastWindowPackage,
            lastWindowId = lastWindowId,
            policy = policy,
            visibleTexts = visible,
            eventTexts = event,
            isDeviceLocked = locked
        )
    }

    private fun inspectCurrentPage(fallbackPackage: String?, attempt: Int = 0) {
        if (destroyed) return
        val settings = captureSettingsStore.settings.value
        if (!settings.accessibilityCaptureEnabled) {
            activePageKey = null
            activeVisitSalt = null
            activeDraftId = null
            return
        }
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val fallbackAdapter = fallbackPackage?.let { adapterRegistry.forPackage(it) }
        if (root == null && !(fallbackAdapter?.supportsEventFallbackWhenRootNull == true && resultEvent.isNotEmpty())) {
            if (attempt == 0 && fallbackPackage != null) scheduleRetries(fallbackPackage)
            return
        }
        val pkg = root?.packageName?.toString()?.trim() ?: fallbackPackage ?: return
        if (pkg != fallbackPackage || pkg == packageName || pkg !in settings.accessibilityAllowedPackages) {
            activePageKey = null
            activeVisitSalt = null
            activeDraftId = null
            return
        }
        inspectionCount++
        val now = System.currentTimeMillis()
        val actions = mutableSetOf<String>()
        val visible = if (root == null) emptyList() else collectVisibleTexts(root, actions)
        val appLabel = appLabelFor(pkg)
        val policy = AccessibilityCapturePolicy(
            enabled = settings.accessibilityCaptureEnabled,
            allowedPackages = settings.accessibilityAllowedPackages,
            allowDetailPage = settings.accessibilityAllowDetailPage
        )
        val adapter = adapterRegistry.forPackage(pkg)
        val texts = if (adapter.supportsEventFallbackWhenRootNull) {
            val event = resultEvent
            resultEvent = emptyList()
            adapter.extractPageTexts(
                windowClassName = lastWindowClassName,
                windowId = root?.windowId,
                lastWindowPackage = lastWindowPackage,
                lastWindowId = lastWindowId,
                policy = policy,
                visibleTexts = visible,
                eventTexts = event,
                isDeviceLocked = isDeviceKeyguardLocked()
            ) ?: return
        } else {
            adapter.extractPageTexts(
                windowClassName = lastWindowClassName,
                windowId = root?.windowId,
                lastWindowPackage = lastWindowPackage,
                lastWindowId = lastWindowId,
                policy = policy,
                visibleTexts = visible,
                eventTexts = emptyList(),
                isDeviceLocked = false
            ) ?: return
        }
        if (texts.isEmpty()) {
            if (visible.isNotEmpty()) {
                if (attempt == 0) scheduleRetries(pkg)
                return
            }
            // 首帧可能还没有节点。先重读本地窗口，避免把短暂空白当成截屏请求。
            if (attempt == 0) {
                scheduleRetries(pkg)
                return
            }
            if (attempt != RETRY_DELAYS_MS.last().second) return
            val windowClass = lastWindowClassName?.takeIf { lastWindowPackage == pkg }
            val decision = adapter.evaluateScreenTrigger(windowClass, policy)
            if (decision.shouldTrigger) {
                handleBlankPageScreenshotFallback(pkg, appLabel, windowClass.orEmpty(), decision)
            } else if (!windowClass.isNullOrBlank()) {
                recordDiagnostic(
                    packageName = pkg,
                    appLabel = appLabel,
                    outcome = AccessibilityDiagnosticsStore.OUTCOME_NOT_RECOGNIZED,
                    detail = "未读取到支付文字"
                )
            }
            return
        }
        val pageKey = Sha256.hex(pkg + "\n" + texts.joinToString("\n"))
        if (pageKey == activePageKey && now - lastSuccessAtMillis <= VISIT_SALT_TTL_MS) return
        val snapshot = AccessibilityPageSnapshot(
            packageName = pkg,
            appLabel = appLabel,
            visibleTexts = texts,
            actionLabels = actions,
            capturedAtMillis = now
        )
        // 支付结果页访问 salt 在短时间窗口内保持稳定：离开成功页去聊天/查看详情再返回不会重复入账；
        // 进程被杀重启后通过哈希状态识别同一无订单号页面重放，避免重复入账且不误合并新页面；
        // 超过窗口或换一笔不同金额/方向时仍生成独立草稿；有订单号时解析器始终优先订单号。
        val visitExpired = activeVisitSalt == null || now - lastSuccessAtMillis > VISIT_SALT_TTL_MS
        val candidateSalt = if (visitExpired) {
            OrderlessReplayPolicy.resolve(
                persisted = diagnosticsStore.loadLastVisitState(),
                currentPageKey = pageKey,
                nowMillis = now,
                ttlMillis = VISIT_SALT_TTL_MS
            ) { nextVisitSalt() }.visitSalt
        } else {
            activeVisitSalt!!
        }
        val result = AccessibilityPaymentParser.parse(
            snapshot = snapshot,
            policy = policy,
            nowMillis = now,
            dedupSalt = candidateSalt
        )
        val parsed = result.draft
        if (parsed == null) {
            // 已离开支付结果页/非支付页；短窗口内保留 visit salt，避免返回同一成功页时重复入账。
            activePageKey = null
            if (visitExpired) {
                activeVisitSalt = null
                activeDraftId = null
            }
            recordFilterDiagnostic(pkg, appLabel, result.filterReason)
            if (attempt == 0) {
                scheduleRetries(pkg)
            }
            return
        }
        cancelPendingRetries()
        activeVisitSalt = candidateSalt
        lastSuccessAtMillis = now
        activePageKey = pageKey
        diagnosticsStore.saveLastVisitState(
            OrderlessReplayState(
                lastPageKey = pageKey,
                lastVisitSalt = candidateSalt,
                lastSuccessAtMillis = now
            )
        )
        if (parsed.draftId == activeDraftId) return
        activeDraftId = parsed.draftId
        handleParsedPayment(parsed, pageKey)
    }

    private fun nextVisitSalt(): String {
        visitCounter += 1L
        return "visit_${System.currentTimeMillis()}_$visitCounter"
    }

    private fun scheduleRetries(pkg: String) {
        if (retryPackage == pkg) return
        cancelPendingRetries()
        retryPackage = pkg
        RETRY_DELAYS_MS.forEach { (delayMillis, attempt) ->
            val runnable = object : Runnable {
                override fun run() {
                    retryRunnables.remove(this)
                    if (retryRunnables.isEmpty()) retryPackage = null
                    if (!destroyed) inspectCurrentPage(pkg, attempt)
                }
            }
            retryRunnables.add(runnable)
            mainHandler.postDelayed(runnable, delayMillis)
        }
    }

    private fun cancelPendingRetries() {
        retryPackage = null
        retryRunnables.forEach { mainHandler.removeCallbacks(it) }
        retryRunnables.clear()
    }

    private fun recordFilterDiagnostic(
        packageName: String,
        appLabel: String,
        reason: AccessibilityPaymentFilterReason?
    ) {
        when (reason) {
            AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION ->
                recordDiagnostic(
                    packageName,
                    appLabel,
                    AccessibilityDiagnosticsStore.OUTCOME_NEEDS_CONFIRMATION,
                    "转账页信息不足，未自动入账"
                )
            AccessibilityPaymentFilterReason.FAILURE_OR_PENDING ->
                recordDiagnostic(
                    packageName,
                    appLabel,
                    AccessibilityDiagnosticsStore.OUTCOME_SKIPPED,
                    "支付未成功或处理中"
                )
            AccessibilityPaymentFilterReason.REFUND_OR_CANCEL ->
                recordDiagnostic(
                    packageName,
                    appLabel,
                    AccessibilityDiagnosticsStore.OUTCOME_SKIPPED,
                    "退款或已取消"
                )
            AccessibilityPaymentFilterReason.NO_AMOUNT ->
                recordDiagnostic(
                    packageName,
                    appLabel,
                    AccessibilityDiagnosticsStore.OUTCOME_NOT_RECOGNIZED,
                    "未识别到金额"
                )
            AccessibilityPaymentFilterReason.NON_PAYMENT_PAGE ->
                recordDiagnostic(
                    packageName,
                    appLabel,
                    AccessibilityDiagnosticsStore.OUTCOME_NOT_RECOGNIZED,
                    "非实时支付结果页"
                )
            else -> Unit
        }
    }

    private fun recordDiagnostic(
        packageName: String,
        appLabel: String,
        outcome: String,
        detail: String,
        amountCents: Long? = null,
        transactionId: Long? = null
    ) {
        val now = System.currentTimeMillis()
        // 同一包名+结果+固定说明 5 秒内只记一条，避免每个 content change 重复写；成功入账按实际交易逐笔记录。
        if (outcome != AccessibilityDiagnosticsStore.OUTCOME_BOOKED) {
            val throttleKey = "$packageName|$outcome|$detail"
            val last = diagnosticThrottle[throttleKey]
            if (last != null && now - last < DIAGNOSTIC_THROTTLE_MS) return
            diagnosticThrottle[throttleKey] = now
            if (diagnosticThrottle.size > 64) {
                val iterator = diagnosticThrottle.entries.iterator()
                while (iterator.hasNext()) {
                    if (now - iterator.next().value >= DIAGNOSTIC_THROTTLE_MS) iterator.remove()
                }
            }
        }
        // 诊断写盘移出主线程，避免页面事件回调里发生同步 JSON 编码/SharedPreferences 写入。
        serviceScope.launch(Dispatchers.IO) {
            runCatchingCancellable {
                diagnosticsStore.record(
                    AccessibilityDiagnosticEntry(
                        timestampMillis = now,
                        packageName = packageName,
                        appLabel = appLabel.ifBlank { packageName },
                        outcome = outcome,
                        detail = detail,
                        amountCents = amountCents,
                        transactionId = transactionId
                    )
                )
            }
        }
    }

    private fun isTransientViewClass(cls: String): Boolean {
        val simple = cls.substringAfterLast('.')
        return cls.startsWith("android.widget.") ||
            cls.startsWith("android.view.") ||
            cls.startsWith("androidx.") ||
            simple in setOf("FrameLayout", "LinearLayout", "RelativeLayout", "View", "ViewGroup", "Toast", "PopupWindow")
    }

    /**
     * 节点文本被目标应用清空（如新版微信）但窗口类名命中支付/转账/红包结果页时，
     * 在用户已开启「AI 辅助判断」且授权图片+分类外发的前提下，自动静默截屏识别 1 次。
     */
    private fun handleBlankPageScreenshotFallback(
        pkg: String,
        appLabel: String,
        windowClass: String,
        decision: ScreenTriggerDecision
    ) {
        val now = System.currentTimeMillis()
        val windowId = lastWindowId
        val throttleKey = "$pkg|$windowClass"
        val last = blankFallbackThrottle[throttleKey]
        if (last != null && now - last < BLANK_FALLBACK_THROTTLE_MS) return
        if (screenshotExtractionInFlight) return

        val settings = captureSettingsStore.settings.value
        if (!settings.accessibilityAiClassifyEnabled || !screenshotSupported) {
            recordDiagnostic(
                packageName = pkg,
                appLabel = appLabel,
                outcome = AccessibilityDiagnosticsStore.OUTCOME_NOT_RECOGNIZED,
                detail = "${decision.sceneHint}（未读取到支付文字）"
            )
            return
        }
        fun stillBlankResult(): Boolean {
            val current = captureSettingsStore.settings.value
            if (!connected || !current.accessibilityCaptureEnabled || !current.accessibilityAiClassifyEnabled ||
                pkg !in current.accessibilityAllowedPackages || (decision.isDetailPage && !current.accessibilityAllowDetailPage) ||
                lastWindowPackage != pkg || lastWindowClassName != windowClass
            ) return false
            val root = rootInActiveWindow ?: return false
            return !isDeviceKeyguardLocked() && root.windowId == windowId &&
                root.packageName?.toString() == pkg && collectVisibleTexts(root).isEmpty()
        }
        val adapter = adapterRegistry.forPackage(pkg)
        blankFallbackThrottle[throttleKey] = now
        screenshotExtractionInFlight = true
        serviceScope.launch {
            try {
                val repo = awaitRepository()
                val outcome = capturePrivacyGate.runVisionTask(
                    repo = repo,
                    screenshotTimeoutMs = SCREENSHOT_TIMEOUT_MS,
                    aiTimeoutMs = AccessibilityAiClassifier.AUTO_SCREENSHOT_TIMEOUT_MS.toLong() + 1_000L,
                    isContextValid = ::stillBlankResult
                ) { provider, categories, screenshotPath ->
                    val checkSettings = captureSettingsStore.settings.value
                    AccessibilityAiClassifier.extractFromScreenshot(
                        provider = provider,
                        activeCategories = categories,
                        screenshotPath = screenshotPath,
                        appLabel = appLabel,
                        sceneHint = decision.sceneHint,
                        allowDetailPage = decision.isDetailPage || checkSettings.accessibilityAllowDetailPage,
                        timeoutMs = AccessibilityAiClassifier.AUTO_SCREENSHOT_TIMEOUT_MS
                    )
                }
                val extraction = when (outcome) {
                    is VisionGateExecution.Success -> outcome.value
                    is VisionGateExecution.Blocked -> {
                        recordDiagnostic(
                            packageName = pkg,
                            appLabel = appLabel,
                            outcome = AccessibilityDiagnosticsStore.OUTCOME_NOT_RECOGNIZED,
                            detail = "${decision.sceneHint}（未配置识图模型或未授权）"
                        )
                        return@launch
                    }
                    VisionGateExecution.ContextChanged -> return@launch
                    VisionGateExecution.ScreenshotFailed -> {
                        recordDiagnostic(
                            packageName = pkg,
                            appLabel = appLabel,
                            outcome = AccessibilityDiagnosticsStore.OUTCOME_FAILED,
                            detail = "${decision.sceneHint}截屏失败"
                        )
                        return@launch
                    }
                    VisionGateExecution.AiFailedOrTimeout -> {
                        recordDiagnostic(
                            packageName = pkg,
                            appLabel = appLabel,
                            outcome = AccessibilityDiagnosticsStore.OUTCOME_FAILED,
                            detail = "${decision.sceneHint}识图超时或失败"
                        )
                        return@launch
                    }
                }
                if (!adapter.acceptsScreenshotExtraction(extraction.isTransaction, extraction.amountCents, extraction.statusText)) {
                    recordDiagnostic(
                        packageName = pkg,
                        appLabel = appLabel,
                        outcome = AccessibilityDiagnosticsStore.OUTCOME_SKIPPED,
                        detail = "未确认交易成功或金额"
                    )
                    return@launch
                }
                saveScreenshotExtraction(
                    repo = repo,
                    pkg = pkg,
                    appLabel = appLabel,
                    extraction = extraction,
                    detailPage = decision.isDetailPage,
                    manual = false
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                recordDiagnostic(
                    packageName = pkg,
                    appLabel = appLabel,
                    outcome = AccessibilityDiagnosticsStore.OUTCOME_FAILED,
                    detail = "${decision.sceneHint}识图异常"
                )
            } finally {
                screenshotExtractionInFlight = false
            }
        }
    }

    /**
     * 用户主动 1 步不离屏静默识屏记账（状态栏快捷磁贴 / 悬浮球单击）：
     * 1) 优先尝试本地节点文本解析（支持详情页补录），离线零延迟；
     * 2) 若页面无文本或本地未命中（例如微信 8.0.81 空白节点、微信转账或红包结果页），
     *    在用户已配置视觉模型并授权图片+分类外发时静默截屏交 AI 提取后直接入账并弹顶部小票。
     */
    internal fun performManualScreenCapture(
        sourceLabel: String,
        delayMs: Long = 220L,
        dismissShade: Boolean = false
    ) {
        if (destroyed || !connected) return
        if (screenshotExtractionInFlight) {
            showToast("正在识别当前屏幕，请稍候")
            return
        }
        if (dismissShade && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        }
        screenshotExtractionInFlight = true
        serviceScope.launch {
            try {
                if (delayMs > 0L) delay(delayMs)
                if (destroyed || !connected) return@launch
                val root = runCatching { rootInActiveWindow }.getOrNull()
                val pkg = root?.packageName?.toString()?.trim().orEmpty()
                    .ifBlank { lastWindowPackage.orEmpty() }
                if (pkg == packageName) {
                    showToast("请切换到支付、转账或红包页面后再点识屏")
                    return@launch
                }
                val adapter = adapterRegistry.forPackage(pkg)
                val manualPolicy = AccessibilityCapturePolicy(true, setOf(pkg), allowDetailPage = true)
                val initialWindow = root?.windowId
                fun sameWindow(): Boolean {
                    val current = rootInActiveWindow ?: return false
                    if (current.packageName?.toString() != pkg || current.windowId != initialWindow ||
                        isDeviceKeyguardLocked()) return false
                    return adapter.isWindowConsistent(
                        windowId = current.windowId,
                        lastWindowPackage = lastWindowPackage,
                        lastWindowClassName = lastWindowClassName,
                        lastWindowId = lastWindowId,
                        policy = manualPolicy
                    )
                }
                if (!sameWindow()) {
                    showToast("请在交易结果页识屏")
                    return@launch
                }
                val safePkg = pkg
                val appLabel = if (pkg.isNotBlank()) appLabelFor(pkg) else sourceLabel
                val now = System.currentTimeMillis()
                val actions = mutableSetOf<String>()
                val texts = if (root != null) collectVisibleTexts(root, actions) else emptyList()

                val repo = awaitRepository()

                // 1) 若页面有可读文字且本地规则可直接解析出支付/转账/红包/详情页，直接保存（AI 可选辅助分类）。
                if (texts.isNotEmpty() && pkg.isNotBlank()) {
                    val localResult = AccessibilityPaymentParser.parse(
                        snapshot = AccessibilityPageSnapshot(
                            packageName = pkg,
                            appLabel = appLabel,
                            visibleTexts = texts,
                            actionLabels = actions,
                            capturedAtMillis = now
                        ),
                        policy = manualPolicy,
                        nowMillis = now,
                        dedupSalt = null
                    )
                    val localParsed = localResult.draft
                    if (localParsed != null) {
                        val aiOutcome = capturePrivacyGate.runVisionTask(
                            repo = repo,
                            screenshotTimeoutMs = SCREENSHOT_TIMEOUT_MS,
                            aiTimeoutMs = AI_TOTAL_TIMEOUT_MS,
                            isContextValid = ::sameWindow,
                            isPostReturnValid = { !destroyed && connected },
                            onBeforeScreenshot = { showToast("正在识别当前屏幕…") }
                        ) { provider, categories, screenshotPath ->
                            AccessibilityAiClassifier.classify(
                                provider = provider,
                                parsed = localParsed,
                                activeCategories = categories,
                                screenshotPath = screenshotPath
                            )
                        }
                        val aiClassify = (aiOutcome as? VisionGateExecution.Success)?.value
                        val saved = repo.capturePersistenceRepository.saveAccessibilityPayment(
                            parsed = localParsed,
                            ai = aiClassify,
                            aiUsed = aiClassify != null,
                            nowMillis = System.currentTimeMillis()
                        )
                        handleSavedPaymentResult(localParsed, saved, manual = true)
                        return@launch
                    }
                }

                // 有可读文字但未确认交易的受限窗口（如微信），不能用识图绕过失败或退款过滤。
                if (adapter.blocksScreenshotFallbackWhenVisibleTextsUnparsed && texts.isNotEmpty()) {
                    showToast("未确认交易成功或金额")
                    return@launch
                }

                val outcome = capturePrivacyGate.runVisionTask(
                    repo = repo,
                    screenshotTimeoutMs = SCREENSHOT_TIMEOUT_MS,
                    aiTimeoutMs = AccessibilityAiClassifier.MANUAL_SCREENSHOT_TIMEOUT_MS.toLong() + 1_000L,
                    isContextValid = ::sameWindow,
                    onBeforeScreenshot = { showToast("正在识别当前屏幕…") }
                ) { provider, categories, screenshotPath ->
                    AccessibilityAiClassifier.extractFromScreenshot(
                        provider = provider,
                        activeCategories = categories,
                        screenshotPath = screenshotPath,
                        appLabel = appLabel,
                        sceneHint = sourceLabel,
                        allowDetailPage = true,
                        timeoutMs = AccessibilityAiClassifier.MANUAL_SCREENSHOT_TIMEOUT_MS
                    )
                }
                val extraction = when (outcome) {
                    is VisionGateExecution.Success -> outcome.value
                    is VisionGateExecution.Blocked -> {
                        when (outcome.reason) {
                            VisionGateCheck.UnsupportedDevice ->
                                showToast("当前系统不支持无障碍截屏，无法识屏记账")
                            VisionGateCheck.MissingVisionProvider -> {
                                showToast("当前页无可读文字，请先在清欢智记配置支持识图的模型")
                                recordDiagnostic(
                                    packageName = safePkg,
                                    appLabel = appLabel,
                                    outcome = AccessibilityDiagnosticsStore.OUTCOME_NOT_RECOGNIZED,
                                    detail = "$sourceLabel：未就绪（需识图模型与授权）"
                                )
                            }
                            VisionGateCheck.MissingPrivacyScope -> {
                                showToast("请在「隐私安全」开启图片识图和分类名录授权后再识屏")
                                recordDiagnostic(
                                    packageName = safePkg,
                                    appLabel = appLabel,
                                    outcome = AccessibilityDiagnosticsStore.OUTCOME_NOT_RECOGNIZED,
                                    detail = "$sourceLabel：未就绪（需识图模型与授权）"
                                )
                            }
                            is VisionGateCheck.Ready -> Unit
                        }
                        return@launch
                    }
                    VisionGateExecution.ContextChanged -> return@launch
                    VisionGateExecution.ScreenshotFailed -> {
                        showToast("截屏失败（可能处于防截屏页面），请稍后重试")
                        return@launch
                    }
                    VisionGateExecution.AiFailedOrTimeout -> {
                        showToast("识屏超时或服务商未返回有效结果")
                        recordDiagnostic(
                            packageName = safePkg,
                            appLabel = appLabel,
                            outcome = AccessibilityDiagnosticsStore.OUTCOME_FAILED,
                            detail = "$sourceLabel：识屏超时或失败"
                        )
                        return@launch
                    }
                }
                if (!adapter.acceptsScreenshotExtraction(extraction.isTransaction, extraction.amountCents, extraction.statusText)) {
                    val reason = "未确认交易成功或金额"
                    showToast("未记账：$reason")
                    recordDiagnostic(
                        packageName = safePkg,
                        appLabel = appLabel,
                        outcome = AccessibilityDiagnosticsStore.OUTCOME_SKIPPED,
                        detail = "$sourceLabel：$reason"
                    )
                    return@launch
                }
                saveScreenshotExtraction(
                    repo = repo,
                    pkg = safePkg,
                    appLabel = appLabel,
                    extraction = extraction,
                    detailPage = extraction.occurredAtMillis != null || extraction.orderRef != null,
                    manual = true
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                showToast("识屏记账失败，请重试")
            } finally {
                screenshotExtractionInFlight = false
            }
        }
    }

    private suspend fun saveScreenshotExtraction(
        repo: BookkeepingRepository,
        pkg: String,
        appLabel: String,
        extraction: AccessibilityScreenshotExtraction,
        detailPage: Boolean,
        manual: Boolean
    ) {
        val now = System.currentTimeMillis()
        val amountCents = extraction.amountCents ?: return
        val direction = extraction.rootType ?: "EXPENSE"
        val occurredAt = extraction.occurredAtMillis ?: now
        val dedupKey = AccessibilityPaymentParser.computeDedupKey(
            packageName = pkg,
            amountCents = amountCents,
            direction = direction,
            merchant = extraction.merchant,
            orderRef = extraction.orderRef,
            occurredAtMillis = occurredAt,
            dedupSalt = null,
            detailPage = detailPage,
            stableTimestamp = extraction.occurredAtMillis != null,
            minuteOnly = extraction.paymentMinuteOnly
        )
        val draftId = "a11y_" + Sha256.hex("$pkg|$dedupKey").take(32)
        val parsed = ParsedAccessibilityPayment(
            draftId = draftId,
            packageName = pkg,
            appLabel = appLabel,
            amountCents = amountCents,
            direction = direction,
            merchant = extraction.merchant,
            occurredAtMillis = occurredAt,
            orderRef = extraction.orderRef,
            dedupKey = dedupKey,
            summary = if (manual) "识屏记账 · $appLabel" else "自动识屏 · $appLabel",
            hasPaymentTime = extraction.occurredAtMillis != null,
            paymentMinuteOnly = extraction.paymentMinuteOnly,
            paymentMethod = extraction.paymentMethod,
            confidence = 0.9f
        )
        val aiClassification = AccessibilityAiClassification(
            rootType = direction,
            categoryName = extraction.categoryName,
            merchant = extraction.merchant
        )
        val saved = repo.capturePersistenceRepository.saveAccessibilityPayment(
            parsed = parsed,
            ai = aiClassification,
            aiUsed = true,
            nowMillis = now
        )
        handleSavedPaymentResult(parsed, saved, manual = manual)
    }

    private suspend fun handleSavedPaymentResult(
        parsed: ParsedAccessibilityPayment,
        saved: com.tuanji.bookkeeping.domain.SavedAccessibilityPayment,
        manual: Boolean,
        source: String = if (manual) "手动识屏" else "自动识屏"
    ) {
        val displayApp = saved.sourceAppLabel.ifBlank {
            parsed.appLabel.ifBlank { parsed.packageName }
        }
        if (saved.duplicate) {
            recordDiagnostic(
                packageName = parsed.packageName,
                appLabel = displayApp,
                outcome = AccessibilityDiagnosticsStore.OUTCOME_DUPLICATE,
                detail = "$source · 重复交易",
                amountCents = saved.amountCents,
                transactionId = saved.transactionId
            )
            if (manual) showToast("这笔交易已记录，已跳过重复入账")
            return
        }
        mergeMatchingPendingReviewDrafts(parsed, saved)
        recordDiagnostic(
            packageName = parsed.packageName,
            appLabel = displayApp,
            outcome = AccessibilityDiagnosticsStore.OUTCOME_BOOKED,
            detail = "$source · ${rootTypeLabel(saved.rootType)}",
            amountCents = saved.amountCents,
            transactionId = saved.transactionId
        )
        val userPrefs = runCatchingCancellable {
            themePreferences.userPrefs.first()
        }.getOrNull()
        val protect = userPrefs?.blockScreenshotsEnabled ?: true
        val themeId = userPrefs?.themeId ?: AppThemeId.YUNXIU_JADE
        val keyguardLocked = isDeviceKeyguardLocked()
        val appLockEnabled = runCatching { appLockStore.isLockEnabledSync() }.getOrDefault(false)
        if (!destroyed && connected) {
            overlayController?.show(
                payment = saved,
                blockScreenshots = protect,
                keyguardLocked = keyguardLocked,
                appLockEnabled = appLockEnabled,
                themeId = themeId
            ) { txId ->
                undoAutoBookedTransaction(txId, parsed.packageName, displayApp)
            }
        }
        QuickBookkeepingWidgetProvider.requestRefresh(applicationContext)
    }

    private fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun sameResultPage(expected: String, key: String): Boolean {
        if (destroyed || !connected || activePageKey != key) return false
        val root = rootInActiveWindow ?: return false
        val adapter = adapterRegistry.forPackage(expected)
        val policy = AccessibilityCapturePolicy(
            enabled = true,
            allowedPackages = setOf(expected),
            allowDetailPage = captureSettingsStore.settings.value.accessibilityAllowDetailPage
        )
        if (!adapter.isWindowConsistent(root.windowId, lastWindowPackage, lastWindowClassName, lastWindowId, policy)) {
            return false
        }
        return root.packageName?.toString() == expected &&
            Sha256.hex(expected + "\n" + collectVisibleTexts(root).joinToString("\n")) == key
    }

    private fun handleParsedPayment(parsed: ParsedAccessibilityPayment, pageKey: String) {
        serviceScope.launch {
            try {
                val repo = awaitRepository()
                val captureRepo = repo.capturePersistenceRepository
                // 同一来源草稿已入账（例如页面重复回调/离开再进入）直接跳过，不再调用 AI 或重复弹小票
                val existingId = captureRepo.findAccessibilityTransactionId(parsed.draftId)
                if (existingId != null) {
                    recordDiagnostic(
                        packageName = parsed.packageName,
                        appLabel = parsed.appLabel,
                        outcome = AccessibilityDiagnosticsStore.OUTCOME_DUPLICATE,
                        detail = "自动识别 · 重复页面",
                        amountCents = parsed.amountCents,
                        transactionId = existingId
                    )
                    return@launch
                }

                var effectiveAi: AccessibilityAiClassification? = null
                val settings = captureSettingsStore.settings.value
                if (settings.accessibilityAiClassifyEnabled &&
                    settings.accessibilityCaptureEnabled &&
                    parsed.packageName in settings.accessibilityAllowedPackages
                ) {
                    // 整段辅助判断最多等 2.5 秒（其中截图最多 800ms）；超时/失败/撤权回退本地规则继续入账。
                    val outcome = capturePrivacyGate.runVisionTask(
                        repo = repo,
                        screenshotTimeoutMs = SCREENSHOT_TIMEOUT_MS,
                        totalTimeoutMs = AI_TOTAL_TIMEOUT_MS,
                        isContextValid = {
                            val checkSettings = captureSettingsStore.settings.value
                            sameResultPage(parsed.packageName, pageKey) &&
                                checkSettings.accessibilityCaptureEnabled &&
                                checkSettings.accessibilityAiClassifyEnabled &&
                                parsed.packageName in checkSettings.accessibilityAllowedPackages
                        },
                        isPostReturnValid = {
                            val latestSettings = captureSettingsStore.settings.value
                            !destroyed && connected &&
                                latestSettings.accessibilityCaptureEnabled &&
                                latestSettings.accessibilityAiClassifyEnabled &&
                                parsed.packageName in latestSettings.accessibilityAllowedPackages
                        }
                    ) { provider, categories, screenshotPath ->
                        AccessibilityAiClassifier.classify(
                            provider = provider,
                            parsed = parsed,
                            activeCategories = categories,
                            screenshotPath = screenshotPath
                        )
                    }
                    effectiveAi = (outcome as? VisionGateExecution.Success)?.value
                }
                // 返回后重新核对开关与白名单；期间关闭/移除应用则放弃入账。
                val latestSettings = captureSettingsStore.settings.value
                if (destroyed || !connected || !latestSettings.accessibilityCaptureEnabled ||
                    parsed.packageName !in latestSettings.accessibilityAllowedPackages
                ) {
                    if (activePageKey == pageKey) activePageKey = null
                    if (activeDraftId == parsed.draftId) activeDraftId = null
                    return@launch
                }
                val saved = captureRepo.saveAccessibilityPayment(
                    parsed = parsed,
                    ai = effectiveAi,
                    aiUsed = effectiveAi != null,
                    nowMillis = System.currentTimeMillis()
                )
                handleSavedPaymentResult(parsed, saved, manual = false, source = "自动识别")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                if (activePageKey == pageKey) activePageKey = null
                if (activeDraftId == parsed.draftId) activeDraftId = null
                recordDiagnostic(
                    packageName = parsed.packageName,
                    appLabel = parsed.appLabel,
                    outcome = AccessibilityDiagnosticsStore.OUTCOME_FAILED,
                    detail = "保存失败",
                    amountCents = parsed.amountCents
                )
            }
        }
    }

    private fun undoAutoBookedTransaction(txId: Long, pkg: String, appLabel: String) {
        serviceScope.launch(Dispatchers.IO) {
            runCatchingCancellable {
                val repo = awaitRepository()
                val tx = repo.getTransactionById(txId)
                if (tx != null) {
                    repo.deleteTransaction(tx)
                    QuickBookkeepingWidgetProvider.requestRefresh(applicationContext)
                    recordDiagnostic(
                        packageName = pkg,
                        appLabel = appLabel,
                        outcome = AccessibilityDiagnosticsStore.OUTCOME_SKIPPED,
                        detail = "用户已从小票撤销入账",
                        amountCents = tx.amountCents
                    )
                    mainHandler.post {
                        android.widget.Toast.makeText(
                            applicationContext,
                            "已撤销该笔自动记账（可于回收站找回）",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun mergeMatchingPendingReviewDrafts(
        parsed: ParsedAccessibilityPayment,
        saved: com.tuanji.bookkeeping.domain.SavedAccessibilityPayment
    ) {
        serviceScope.launch(Dispatchers.IO) {
            runCatchingCancellable {
                val reviewStore = ReviewDraftStore.getInstance(applicationContext)
                val pending = reviewStore.snapshot().filter { it.status == ReviewDraftStatus.PENDING }
                if (pending.isEmpty()) return@runCatchingCancellable
                val confirmedEntry = ReconciliationEntry(
                    key = "tx:${saved.transactionId}",
                    source = DraftSource.ACCESSIBILITY,
                    sourceRef = parsed.orderRef,
                    occurredAtMillis = saved.occurredAtMillis,
                    paymentTimeMillis = parsed.occurredAtMillis.takeIf { parsed.hasPaymentTime },
                    paymentMinuteOnly = parsed.paymentMinuteOnly,
                    hasExplicitTime = true,
                    amountCents = saved.amountCents,
                    direction = saved.rootType.name,
                    merchant = saved.merchant,
                    categoryKey = saved.categoryName,
                    confirmed = true
                )
                val reviews = pending.associateWith(ReconciliationAdapters::fromReviewDraft)
                val match = CrossSourceReconciler.reconcile(
                    reviews.values + confirmedEntry, timeToleranceMillis = 15_000L
                ).matchFor(confirmedEntry.key) ?: return@runCatchingCancellable
                if (!match.exact) return@runCatchingCancellable
                for ((draft, entry) in reviews) {
                    if (entry.key in match.duplicateKeys) {
                        reviewStore.markIgnored(draft.id, listOf(confirmedEntry.key))
                    }
                }
            }
        }
    }

    private fun isDeviceKeyguardLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked || km.isDeviceLocked
    }

    private fun rootTypeLabel(rootType: RootType): String = when (rootType) {
        RootType.EXPENSE -> "支出"
        RootType.INCOME -> "收入"
        RootType.EXCLUDED -> "不计收支"
    }

    private suspend fun awaitRepository(): BookkeepingRepository {
        repository?.let { return it }
        return repoInitMutex.withLock {
            repository ?: withContext(Dispatchers.IO) {
                val db = TuanJiDatabase.getInstance(applicationContext)
                BookkeepingRepository.getSharedInstance(applicationContext).also {
                    // 已初始化的账本由主界面维护，首笔付款无需再次迁移附件和清理回收站。
                    if (db.ledgerDao().count() == 0) it.ensureSeeded()
                }
            }.also { repository = it }
        }
    }

    private fun collectVisibleTexts(
        root: AccessibilityNodeInfo,
        actions: MutableSet<String>? = null
    ): List<String> {
        val out = LinkedHashSet<String>()
        val labels = actions?.let { ClickableLabels() }
        val queue = ArrayDeque<Triple<AccessibilityNodeInfo, Int, ClickableLabels.Group?>>()
        queue.add(Triple(root, 0, null))
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES && out.size < MAX_TEXTS) {
            val (node, depth, parent) = queue.removeFirst()
            visited++
            val readable = (depth == 0 || node.isVisibleToUser) && !node.isPassword && !node.isEditable
            val group = labels?.group(parent, node.isClickable, readable && node.isEnabled)
            if (readable) {
                fun append(value: CharSequence?) {
                    val text = value?.toString()?.trim()?.take(MAX_TEXT_LENGTH).orEmpty()
                    if (text.isEmpty()) return
                    out.add(text)
                    labels?.record(group, text)
                }
                append(node.text)
                append(node.contentDescription)
            }
            val count = node.childCount
            if ((depth == MAX_DEPTH && count > 0) || count > MAX_CHILDREN) group?.incomplete = true
            if (depth == MAX_DEPTH) continue
            for (i in 0 until minOf(count, MAX_CHILDREN)) {
                val child = runCatching { node.getChild(i) }.getOrNull()
                if (child == null) group?.incomplete = true
                else queue.add(Triple(child, depth + 1, group))
            }
        }
        if (queue.isEmpty() && actions != null && labels != null) actions.addAll(labels.standalone())
        return out.toList()
    }

    private fun appLabelFor(pkg: String): String = appLabelCache.getOrPut(pkg) {
        runCatching {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    private suspend fun captureScreenshotFile(): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return captureScreenshotFileApi30()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun captureScreenshotFileApi30(): File? {
        val bitmap = suspendCancellableCoroutine<Bitmap?> { continuation ->
            val callback = object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val hardwareBuffer = result.hardwareBuffer
                    val wrapped = runCatching {
                        Bitmap.wrapHardwareBuffer(hardwareBuffer, result.colorSpace)
                    }.getOrNull()
                    runCatching { hardwareBuffer.close() }
                    val software = runCatching {
                        wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                    runCatching { wrapped?.recycle() }
                    if (continuation.isActive) {
                        continuation.resume(software)
                    } else {
                        runCatching { software?.recycle() }
                    }
                }

                override fun onFailure(errorCode: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            val started = runCatching {
                takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, callback)
            }.isSuccess
            if (!started && continuation.isActive) continuation.resume(null)
        } ?: return null
        return withContext(Dispatchers.IO) {
            val tempDir = CapturePrivacyGate.tempScreenshotDir(applicationContext.cacheDir).apply { mkdirs() }
            val target = File(
                tempDir,
                "${CapturePrivacyGate.TEMP_SCREENSHOT_PREFIX}${System.nanoTime()}${CapturePrivacyGate.TEMP_SCREENSHOT_SUFFIX}"
            )
            try {
                val ok = FileOutputStream(target).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                ensureActive()
                if (ok) target else {
                    target.delete()
                    null
                }
            } catch (cancel: CancellationException) {
                target.delete()
                throw cancel
            } catch (_: Throwable) {
                target.delete()
                null
            } finally {
                runCatching { bitmap.recycle() }
            }
        }
    }

    companion object {
        const val ACTION_OPEN_EDITOR = "com.tuanji.bookkeeping.action.ACCESSIBILITY_OPEN_EDITOR"

        private const val KEEP_ALIVE_CHANNEL_ID = "tuanji_a11y_keep_alive"
        private const val KEEP_ALIVE_NOTIFICATION_ID = 7002
        private const val MAX_NODES = 220
        private const val MAX_DEPTH = 28
        private const val MAX_CHILDREN = 80
        private const val MAX_TEXTS = 140
        private const val MAX_TEXT_LENGTH = 180
        private const val SCREENSHOT_TIMEOUT_MS = 800L
        private const val AI_TOTAL_TIMEOUT_MS = 2_500L
        private const val VISIT_SALT_TTL_MS = 30_000L
        private const val DIAGNOSTIC_THROTTLE_MS = 5_000L
        private const val BLANK_FALLBACK_THROTTLE_MS = 8_000L
        // 给首帧约两帧布局时间；短暂空白先在本地重读，截屏判断仍只发生在最后一次。
        private const val EVENT_SETTLE_DELAY_MS = 32L
        private val RETRY_DELAYS_MS = listOf(80L to 1, 900L to 2, 1800L to 3)

        @Volatile
        private var activeInstance: AccessibilityBookkeepingService? = null

        // 系统仍保留授权时，服务也可能已经断开。只公开连接状态。
        private val bound = MutableStateFlow(false)
        internal val connection = bound.asStateFlow()
        var connected: Boolean
            get() = bound.value
            private set(value) { bound.value = value }

        /**
         * 供状态栏快捷磁贴或悬浮球触发「不离屏静默识屏记账」；
         * 返回 true 表示已受理，false 表示无障碍服务未连接（调用方应提示前往开启）。
         */
        fun triggerManualScreenCapture(
            sourceLabel: String,
            delayMs: Long = 220L,
            dismissShade: Boolean = false
        ): Boolean {
            val instance = activeInstance ?: return false
            if (!connected || instance.destroyed) return false
            instance.performManualScreenCapture(
                sourceLabel = sourceLabel,
                delayMs = delayMs,
                dismissShade = dismissShade
            )
            return true
        }
    }
}

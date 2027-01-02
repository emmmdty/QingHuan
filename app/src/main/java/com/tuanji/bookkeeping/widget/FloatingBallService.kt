package com.tuanji.bookkeeping.widget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tuanji.bookkeeping.MainActivity
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.accessibility.AccessibilityBookkeepingService
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * 轻量化桌面悬浮球记账服务（仅需悬浮窗权限 SYSTEM_ALERT_WINDOW，不申请无障碍权限）：
 * - 单击悬浮球：直达「记一笔」计算器记账面板
 * - 长按悬浮球：直达「清欢账本 AI」对话/识图记账
 * - 拖动后自动吸附屏幕左右边缘
 */
class FloatingBallService : Service() {

    private var windowManager: WindowManager? = null
    private var ballView: View? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var ballSizePx: Int = 0
    private var currentThemeId: AppThemeId = AppThemeId.YUNXIU_JADE
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        companionRunning = true
        serviceScope.launch {
            ThemePreferences(applicationContext).selectedTheme
                .catch { /* DataStore 异常时不中断协程取消，保持当前配色 */ }
                .collectLatest { themeId ->
                    applyBallTheme(themeId)
                }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAndSyncPreference()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            // 已以 startForegroundService 启动时仍需先进入前台，避免 5 秒超时 ANR/崩溃。
            startForegroundSafely()
            stopAndSyncPreference()
            return START_NOT_STICKY
        }
        startForegroundSafely()
        if (ballView == null) {
            attachFloatingBall()
        }
        return START_STICKY
    }

    /** 从通知栏关闭或权限被收回时，同步把设置里的悬浮球开关写回关闭，再停止服务。 */
    private fun stopAndSyncPreference() {
        serviceScope.launch {
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    ThemePreferences(applicationContext).setFloatingBallEnabled(false)
                }
            }
            stopSelf()
        }
    }

    private fun startForegroundSafely() {
        val channelId = "tuanji_floating_ball"
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(channelId) == null) {
            val ch = NotificationChannel(
                channelId,
                "快捷悬浮球记账",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持桌面悬浮球可用，点按可一键打开记账面板"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }

        val stopIntent = Intent(this, FloatingBallService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this,
            2001,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(QuickBookkeepingWidgetProvider.EXTRA_LAUNCH_ACTION, QuickBookkeepingWidgetProvider.ACTION_QUICK_ADD)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            2002,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification_bookkeeping)
            .setContentTitle("清欢账本悬浮球运行中")
            .setContentText("点悬浮球快速记一笔 · 长按找清欢智记")
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "关闭悬浮球", stopPi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private class FloatingBallContainer(context: Context) : FrameLayout(context) {
        override fun performClick(): Boolean {
            return super.performClick()
        }
    }

    private fun attachFloatingBall() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        val sizePx = (52 * density).toInt()
        val padPx = (4 * density).toInt()

        val ballStyle = SystemTouchpointTheme.floatingBallFor(currentThemeId)
        val container = FloatingBallContainer(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ballStyle.fillColor)
                setStroke((2 * density).toInt(), ballStyle.strokeColor)
            }
            elevation = 8 * density
            setPadding(padPx, padPx, padPx, padPx)
            contentDescription = "记一笔悬浮球：点按快捷记账或识屏，长按打开清欢智记"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            setOnClickListener { handleSingleTap(this) }
            setOnLongClickListener {
                launchMainWithAction(QuickBookkeepingWidgetProvider.ACTION_QUICK_AI)
                true
            }
        }

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.qinghuan_mascot)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        container.addView(
            icon,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenW - sizePx - (10 * density).toInt()
            y = (screenH * 0.56f).toInt()
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var downTime = 0L
        var moved = false

        container.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    downTime = System.currentTimeMillis()
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = (startX + dx).coerceIn(0, screenW - sizePx)
                    params.y = (startY + dy).coerceIn((48 * density).toInt(), screenH - sizePx - (64 * density).toInt())
                    wm.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val elapsed = System.currentTimeMillis() - downTime
                        if (elapsed >= 450L) {
                            view.performLongClick()
                        } else {
                            view.performClick()
                        }
                    } else {
                        // Snap to nearest horizontal edge
                        val margin = (8 * density).toInt()
                        params.x = if (params.x + sizePx / 2 < screenW / 2) margin else screenW - sizePx - margin
                        wm.updateViewLayout(container, params)
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(container, params)
        ballView = container
        ballParams = params
        ballSizePx = sizePx
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val wm = windowManager ?: return
        val view = ballView ?: return
        val params = ballParams ?: return
        val metrics = resources.displayMetrics
        val density = metrics.density
        val size = ballSizePx.coerceAtLeast(1)
        params.x = params.x.coerceIn(0, (metrics.widthPixels - size).coerceAtLeast(0))
        params.y = params.y.coerceIn(
            (48 * density).toInt(),
            (metrics.heightPixels - size - (64 * density).toInt()).coerceAtLeast((48 * density).toInt())
        )
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun handleSingleTap(ball: View) {
        val tapScreenCapture = CaptureSettingsStore.getInstance(applicationContext)
            .settings.value.floatingBallTapScreenCapture
        if (!tapScreenCapture) {
            launchMainWithAction(QuickBookkeepingWidgetProvider.ACTION_QUICK_ADD)
            return
        }
        // 截屏瞬间先隐藏悬浮球本身，避免遮挡支付/转账页面文字。
        ball.visibility = View.INVISIBLE
        val triggered = AccessibilityBookkeepingService.triggerManualScreenCapture(
            sourceLabel = "悬浮球识屏",
            delayMs = 150L
        )
        if (!triggered) {
            ball.visibility = View.VISIBLE
            Toast.makeText(
                applicationContext,
                "请先开启「清欢账本 · 自动记账」无障碍权限",
                Toast.LENGTH_LONG
            ).show()
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
            return
        }
        mainHandler.postDelayed({
            if (ballView === ball) {
                ball.visibility = View.VISIBLE
            }
        }, 700L)
    }

    private fun launchMainWithAction(action: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(QuickBookkeepingWidgetProvider.EXTRA_LAUNCH_ACTION, action)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    private fun applyBallTheme(themeId: AppThemeId) {
        currentThemeId = themeId
        val view = ballView ?: return
        val density = resources.displayMetrics.density
        val ballStyle = SystemTouchpointTheme.floatingBallFor(themeId)
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ballStyle.fillColor)
            setStroke((2 * density).toInt(), ballStyle.strokeColor)
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        ballView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        ballView = null
        ballParams = null
        serviceScope.cancel()
        companionRunning = false
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 7001
        private const val ACTION_STOP = "com.tuanji.bookkeeping.ACTION_STOP_FLOATING_BALL"

        @Volatile
        private var companionRunning = false

        /** 同进程内服务实例是否已存在；冷启动恢复与设置开关共用此标记避免重复拉起。 */
        val isRunning: Boolean get() = companionRunning

        fun start(context: Context) {
            if (companionRunning) return
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBallService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingBallService::class.java))
        }
    }
}

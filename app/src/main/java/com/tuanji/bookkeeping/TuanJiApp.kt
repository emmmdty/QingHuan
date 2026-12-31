package com.tuanji.bookkeeping

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.ui.components.shouldStartFloatingBall
import com.tuanji.bookkeeping.widget.FloatingBallService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TuanJiApp : Application() {
    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var resumedActivities = 0
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingBackgroundCheck = Runnable {
        if (resumedActivities == 0) {
            AiChatTaskManager.onAppPausedWithBackgroundRisk()
        }
    }

    override fun onCreate() {
        super.onCreate()
        AiChatTaskManager.init(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                resumedActivities++
                mainHandler.removeCallbacks(pendingBackgroundCheck)
                AiChatTaskManager.onAppResumed()
            }

            override fun onActivityPaused(activity: Activity) {
                resumedActivities = (resumedActivities - 1).coerceAtLeast(0)
                if (resumedActivities == 0 && !activity.isChangingConfigurations) {
                    // 延迟 250ms 复查，过滤应用内 A->B 切换的瞬时归零，同时仍在切屏 FGS 合法窗口内。
                    mainHandler.removeCallbacks(pendingBackgroundCheck)
                    mainHandler.postDelayed(pendingBackgroundCheck, 250L)
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        prewarmDatabase()
        restoreFloatingBallIfEnabled()
    }

    /**
     * 进程启动时立刻在 IO 线程暖库（Keystore 解密钥 + SQLCipher/Room 首次打开），
     * 与 Activity/Compose 首帧初始化并行，避免冷启动时再把数据库打开串行叠加。
     */
    private fun prewarmDatabase() {
        startupScope.launch {
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    TuanJiDatabase.getInstance(applicationContext).openHelper.writableDatabase
                }
            }
        }
    }

    /**
     * 冷启动按持久化的偏好恢复悬浮球。Application.onCreate 每个进程只走一次，
     * 真正的重复启动由 [FloatingBallService.start] 里的 isRunning 兜底。
     */
    private fun restoreFloatingBallIfEnabled() {
        startupScope.launch {
            val enabled = runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    ThemePreferences(applicationContext).userPrefs.first().floatingBallEnabled
                }
            }.getOrDefault(false)
            val canDraw = Settings.canDrawOverlays(applicationContext)
            val hasNotificationPermission =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(
                        applicationContext,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                } else {
                    // API < 33 不需要 POST_NOTIFICATIONS，常驻通知不受该权限限制。
                    true
                }

            // 权限缺失时直接跳过：不崩、不弹窗，用户可在「我的 → 悬浮球」补授权后重开。
            if (!shouldStartFloatingBall(enabled, canDraw, hasNotificationPermission)) return@launch
            runCatchingCancellable {
                withContext(Dispatchers.Main) { FloatingBallService.start(applicationContext) }
            }
        }
    }
}


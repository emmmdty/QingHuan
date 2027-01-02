package com.tuanji.bookkeeping.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tuanji.bookkeeping.MainActivity
import com.tuanji.bookkeeping.R
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 轻量 AI 后台保活服务：
 * 仅在 AI 任务运行中且用户切屏/退后台时短暂拉起，避免国产系统冻结后台网络；
 * 回到前台或任务结束立刻 stopSelf，前台期间完全静默。
 */
class AiChatBackgroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning.set(true)
        startForegroundSafely()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 以 startForegroundService 拉起后必须立刻进入前台，防止 5 秒超时异常。
        if (!foregroundStarted.get()) {
            startForegroundSafely()
        }
        if (!foregroundStarted.get() || intent?.action == ACTION_STOP || !AiChatTaskManager.hasActiveTasks() || AiChatTaskManager.isAppInForeground()) {
            stopSelfSafely()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        foregroundStarted.set(false)
        isRunning.set(false)
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        try {
            val notification = buildNotification(this, AiChatTaskManager.activeBackgroundSummary())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foregroundStarted.set(true)
        } catch (_: Throwable) {
            // 系统限制前台服务或通知构建异常时降级为协程续跑，不崩溃
        }
    }

    private fun stopSelfSafely() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
            // 忽略停止前景异常
        }
        stopSelf()
    }

    companion object {
        private const val CHANNEL_ID = "qinghuan_ai_chat_running"
        private const val NOTIFICATION_ID = 41_990
        private const val ACTION_STOP = "com.tuanji.bookkeeping.action.STOP_AI_BG"
        private val isRunning = AtomicBoolean(false)
        private val foregroundStarted = AtomicBoolean(false)

        fun start(context: Context) {
            if (!AiChatTaskManager.hasActiveTasks() || AiChatTaskManager.isAppInForeground()) return
            try {
                val intent = Intent(context.applicationContext, AiChatBackgroundService::class.java)
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (_: Throwable) {
                // 系统策略拒绝后台拉起时静默降级为协程续跑
            }
        }

        fun updateNotification(context: Context) {
            if (!isRunning.get() || !foregroundStarted.get()) return
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification(context, AiChatTaskManager.activeBackgroundSummary()))
            } catch (_: Throwable) {
                // 静默忽略
            }
        }

        fun stop(context: Context) {
            // 若 startForegroundService 刚发出但尚未完成 startForeground，不提前 stopService，
            // 避免触发 ForegroundServiceDidNotStartInTimeException，交由 onStartCommand 自行 stopSelfSafely。
            if (!isRunning.get() || !foregroundStarted.get()) return
            try {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, AiChatBackgroundService::class.java)
                )
            } catch (_: Throwable) {
                // 静默忽略
            }
        }

        private fun buildNotification(context: Context, summary: String): Notification {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "清欢智记后台处理",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "切屏期间保持清欢智记任务持续运行，回到应用或完成后自动消失"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bookkeeping)
                .setContentTitle("清欢智记正在后台处理")
                .setContentText(summary)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pi)
                .build()
        }
    }
}

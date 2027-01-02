package com.tuanji.bookkeeping.ai

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tuanji.bookkeeping.MainActivity
import com.tuanji.bookkeeping.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Application 级 AI 对话异步任务协调器：
 * 1. 任务运行在应用级协程域中，切会话、切屏、息屏或 Activity 重建都不会中断或丢弃回复；
 * 2. 支持多会话互不阻塞，同会话防重复发送；
 * 3. 前台运行时静默无打扰；切屏/退后台时自动拉起轻量前台服务保活，完成后更新为可直达会话的结果通知。
 */
object AiChatTaskManager {
    const val UNASSIGNED_SESSION_KEY: Long = -1L
    const val EXTRA_OPEN_CHAT_SESSION_ID = "com.tuanji.bookkeeping.extra.OPEN_CHAT_SESSION_ID"

    private const val DONE_CHANNEL_ID = "qinghuan_ai_chat_done"
    private const val DONE_NOTIFICATION_BASE_ID = 42_000

    @Volatile
    internal var taskDispatcher: CoroutineDispatcher = Dispatchers.Default

    private val appScope = CoroutineScope(SupervisorJob())

    @Volatile
    private var appContext: Context? = null

    private val isForeground = AtomicBoolean(true)
    private val jobsByTaskId = ConcurrentHashMap<String, Job>()

    private val _tasksBySession = MutableStateFlow<Map<Long, AiSessionTaskState>>(emptyMap())
    val tasksBySession: StateFlow<Map<Long, AiSessionTaskState>> = _tasksBySession.asStateFlow()

    private val _unreadCompletedSessions = MutableStateFlow<Set<Long>>(emptySet())
    val unreadCompletedSessions: StateFlow<Set<Long>> = _unreadCompletedSessions.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun hasActiveTasks(): Boolean = _tasksBySession.value.isNotEmpty()

    fun isAppInForeground(): Boolean = isForeground.get()

    fun activeTaskForSession(sessionId: Long?): AiSessionTaskState? {
        val key = sessionId ?: UNASSIGNED_SESSION_KEY
        return _tasksBySession.value[key]
    }

    fun activeBackgroundSummary(): String {
        val values = _tasksBySession.value.values
        if (values.isEmpty()) return "清欢智记正在后台处理…"
        val latest = values.maxByOrNull { it.startedAtMillis } ?: return "清欢智记正在后台处理…"
        return if (values.size > 1) {
            "${latest.statusText}（另有 ${values.size - 1} 个对话处理中）"
        } else {
            latest.statusText
        }
    }

    fun onAppResumed() {
        isForeground.set(true)
        val ctx = appContext ?: return
        AiChatBackgroundService.stop(ctx)
    }

    /**
     * 在 Activity.onPause 的合法前台窗口内调用：若仍有活跃 AI 任务，立刻拉起轻量保活服务，
     * 避免切屏/息屏后国产系统冻结后台网络连接。
     */
    fun onAppPausedWithBackgroundRisk() {
        isForeground.set(false)
        val ctx = appContext ?: return
        if (_tasksBySession.value.isNotEmpty()) {
            AiChatBackgroundService.start(ctx)
        }
    }

    fun markSessionViewed(sessionId: Long?) {
        if (sessionId == null) return
        _unreadCompletedSessions.update { it - sessionId }
        val ctx = appContext ?: return
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(doneNotificationTag(sessionId), DONE_NOTIFICATION_BASE_ID)
        } catch (_: Throwable) {
            // 通知取消失败不影响主流程
        }
    }

    /** 锁屏、清库或恢复备份时清理全部未读完成标记与已挂出的完成通知。 */
    fun clearAllUnreadAndNotifications() {
        val toClear = _unreadCompletedSessions.value
        _unreadCompletedSessions.value = emptySet()
        val ctx = appContext ?: return
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            toClear.forEach { sid -> nm.cancel(doneNotificationTag(sid), DONE_NOTIFICATION_BASE_ID) }
        } catch (_: Throwable) {
            // 静默兜底
        }
    }

    class TaskHandle internal constructor(
        val taskId: String,
        @Volatile
        private var currentKey: Long
    ) {
        private fun locateEntry(map: Map<Long, AiSessionTaskState>): Pair<Long, AiSessionTaskState>? {
            val fastKey = currentKey
            val fast = map[fastKey]
            if (fast != null && fast.taskId == taskId) return fastKey to fast
            val found = map.entries.firstOrNull { it.value.taskId == taskId } ?: return null
            return found.key to found.value
        }

        fun rebindSession(sessionId: Long): Boolean {
            var rebound = false
            _tasksBySession.update { map ->
                rebound = false
                val (oldKey, cur) = locateEntry(map) ?: return@update map
                if (oldKey == sessionId) {
                    rebound = true
                    return@update map
                }
                val existing = map[sessionId]
                if (existing != null && existing.taskId != taskId) {
                    // 目标会话已存在其他活跃任务时禁止覆盖，避免产生孤儿 Job 或丢失原任务状态
                    return@update map
                }
                rebound = true
                (map - oldKey) + (sessionId to cur.copy(sessionId = sessionId))
            }
            if (!rebound) return false
            currentKey = sessionId
            refreshBackgroundServiceIfNeeded()
            return true
        }

        fun updateProgress(update: AiProgressUpdate) {
            var changed = false
            _tasksBySession.update { map ->
                changed = false
                val (key, cur) = locateEntry(map) ?: return@update map
                if (cur.committing && update.phase != AiProgressPhase.COMMITTING) return@update map
                if (cur.phase == update.phase && cur.statusText == update.label && cur.detailText == update.detail) {
                    return@update map
                }
                changed = true
                map + (
                    key to cur.copy(
                        phase = update.phase,
                        statusText = update.label,
                        detailText = update.detail
                    )
                )
            }
            if (changed) refreshBackgroundServiceIfNeeded()
        }

        fun appendStreamingDelta(delta: String) {
            if (delta.isEmpty()) return
            _tasksBySession.update { map ->
                val (key, cur) = locateEntry(map) ?: return@update map
                if (cur.committing) return@update map
                map + (
                    key to cur.copy(
                        phase = AiProgressPhase.STREAMING,
                        statusText = "正在生成回复…",
                        streamingText = cur.streamingText + delta
                    )
                )
            }
        }

        /** 原子切入落库阶段：此后 stopSession 不再中途掐断，避免多笔账单只写一半。 */
        fun enterCommitting(): Boolean {
            var entered = false
            _tasksBySession.update { map ->
                entered = false
                val (key, cur) = locateEntry(map) ?: return@update map
                entered = true
                map + (
                    key to cur.copy(
                        phase = AiProgressPhase.COMMITTING,
                        statusText = "正在核对并写入账本…",
                        detailText = "",
                        streamingText = "",
                        canStop = false,
                        committing = true
                    )
                )
            }
            if (entered) refreshBackgroundServiceIfNeeded()
            return entered
        }

        fun currentSessionId(): Long? {
            val liveKey = locateEntry(_tasksBySession.value)?.first ?: currentKey
            return liveKey.takeIf { it != UNASSIGNED_SESSION_KEY }
        }
    }

    /**
     * 为指定会话启动应用级 AI 任务。若该会话已有运行中的任务则返回 false。
     */
    fun launchTask(
        initialSessionId: Long?,
        canStop: Boolean,
        initialStatus: String = "正在理解你的意思…",
        block: suspend CoroutineScope.(TaskHandle) -> TaskCompletionNotice?
    ): Boolean {
        val initialKey = initialSessionId ?: UNASSIGNED_SESSION_KEY
        val taskId = UUID.randomUUID().toString()
        val initialState = AiSessionTaskState(
            taskId = taskId,
            sessionId = initialSessionId,
            startedAtMillis = System.currentTimeMillis(),
            phase = AiProgressPhase.PREPARING,
            statusText = initialStatus,
            canStop = canStop
        )
        var inserted = false
        _tasksBySession.update { map ->
            if (map.containsKey(initialKey)) {
                map
            } else {
                inserted = true
                map + (initialKey to initialState)
            }
        }
        if (!inserted) return false

        val handle = TaskHandle(taskId, initialKey)
        // LAZY 启动确保先登记 jobsByTaskId 再执行，避免极速完成时 finally 先于 put 触发残留。
        val job = appScope.launch(taskDispatcher, start = CoroutineStart.LAZY) {
            var notice: TaskCompletionNotice? = null
            try {
                notice = block(handle)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                val summary = err.message?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
                    ?: "后台处理遇到异常，请返回对话重试"
                notice = TaskCompletionNotice(
                    title = "清欢智记处理失败",
                    body = summary,
                    markUnreadIfNotViewing = true
                )
            } finally {
                jobsByTaskId.remove(taskId)
                val finalSessionId = handle.currentSessionId()
                _tasksBySession.update { map ->
                    map.filterValues { it.taskId != taskId }
                }
                val stillRunning = _tasksBySession.value.isNotEmpty()
                val ctx = appContext
                if (ctx != null) {
                    if (!stillRunning) {
                        AiChatBackgroundService.stop(ctx)
                    } else if (!isForeground.get()) {
                        AiChatBackgroundService.updateNotification(ctx)
                    }
                }
                if (notice != null && finalSessionId != null) {
                    if (!isForeground.get()) {
                        _unreadCompletedSessions.update { it + finalSessionId }
                        if (ctx != null) {
                            postCompletionNotification(ctx, finalSessionId, notice)
                        }
                    } else if (notice.markUnreadIfNotViewing) {
                        _unreadCompletedSessions.update { it + finalSessionId }
                    }
                }
            }
        }
        jobsByTaskId[taskId] = job
        job.start()
        // Android 12–17 禁止在已退后台后调用 startForegroundService()；
        // 保活前台服务仅在 onAppPausedWithBackgroundRisk() 的合法退后台窗口内拉起，
        // 已在后台启动的新任务直接以应用级协程运行。
        return true
    }

    /** 停止指定会话正在生成的任务（已进入落库阶段的不中断）。返回是否成功停止。 */
    fun stopSession(sessionId: Long?, requireStoppable: Boolean = true): Boolean {
        val key = sessionId ?: UNASSIGNED_SESSION_KEY
        var target: AiSessionTaskState? = null
        _tasksBySession.update { map ->
            val cur = map[key] ?: return@update map
            if (requireStoppable && !cur.canStop) return@update map
            if (cur.committing) return@update map
            target = cur
            map - key
        }
        val removed = target ?: return false
        jobsByTaskId.remove(removed.taskId)?.cancel()
        val ctx = appContext
        if (ctx != null && _tasksBySession.value.isEmpty()) {
            AiChatBackgroundService.stop(ctx)
        }
        return true
    }

    /** 停止全部运行中的非落库任务（用于清库/重置授权等全局操作）。 */
    fun cancelAllTasks() {
        val toCancel = mutableListOf<String>()
        _tasksBySession.update { map ->
            val remaining = mutableMapOf<Long, AiSessionTaskState>()
            for ((k, v) in map) {
                if (v.committing) {
                    remaining[k] = v
                } else {
                    toCancel += v.taskId
                }
            }
            remaining
        }
        toCancel.forEach { jobsByTaskId.remove(it)?.cancel() }
        val ctx = appContext
        if (ctx != null && _tasksBySession.value.isEmpty()) {
            AiChatBackgroundService.stop(ctx)
        }
    }

    private fun refreshBackgroundServiceIfNeeded() {
        val ctx = appContext ?: return
        if (!isForeground.get() && _tasksBySession.value.isNotEmpty()) {
            AiChatBackgroundService.updateNotification(ctx)
        }
    }

    internal fun doneNotificationTag(sessionId: Long): String = "chat_session_$sessionId"

    internal fun doneNotificationId(): Int = DONE_NOTIFICATION_BASE_ID

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun postCompletionNotification(
        context: Context,
        sessionId: Long,
        notice: TaskCompletionNotice
    ) {
        if (!hasNotificationPermission(context)) return
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(DONE_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    DONE_CHANNEL_ID,
                    "清欢智记完成提醒",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "后台处理完 AI 记账或复盘后提醒查看"
                }
                nm.createNotificationChannel(channel)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                // 唯一 action 确保不同 64 位 sessionId 的 PendingIntent 在 filterEquals 维度互不覆盖
                action = "com.tuanji.bookkeeping.action.OPEN_CHAT_SESSION_$sessionId"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_CHAT_SESSION_ID, sessionId)
            }
            val pi = PendingIntent.getActivity(
                context,
                DONE_NOTIFICATION_BASE_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, DONE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bookkeeping)
                .setContentTitle(notice.title)
                .setContentText(notice.body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build()
            nm.notify(doneNotificationTag(sessionId), DONE_NOTIFICATION_BASE_ID, notification)
        } catch (_: Throwable) {
            // 通知发送受系统策略限制时静默降级，消息已安全落库
        }
    }
}

data class TaskCompletionNotice(
    val title: String,
    val body: String,
    val markUnreadIfNotViewing: Boolean = false
)

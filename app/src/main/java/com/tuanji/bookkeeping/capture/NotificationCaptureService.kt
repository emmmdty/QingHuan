package com.tuanji.bookkeeping.capture

import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import com.tuanji.bookkeeping.data.repository.CapturePersistenceRepository
import com.tuanji.bookkeeping.data.repository.ReviewDraftStore
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCaptureParser
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationDedupRecord
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationSnapshot

/**
 * A14 通知监听服务：只做系统回调/内存快照收集，过滤解析全部委托给纯解析器。
 * - 用户默认关闭；仅白名单包名会被解析；
 * - 验证码/失败/隐藏通知在内存直接丢弃，原文不落盘、不外发、不打日志；
 * - 解析成功后只保存“待核对草稿”字段到加密本地文件，绝不静默写正式账本。
 */
class NotificationCaptureService : NotificationListenerService() {

    private val listenerJob = SupervisorJob()
    private val worker = CoroutineScope(listenerJob + Dispatchers.IO.limitedParallelism(1))
    @Volatile private var binding: Any? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        binding = Any()
        connected = true
    }

    override fun onListenerDisconnected() {
        binding = null
        connected = false
        listenerJob.cancelChildren()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        binding = null
        connected = false
        worker.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val token = binding ?: return
        val settings = CaptureSettingsStore.getInstance(applicationContext).settings.value
        if (!settings.notificationCaptureEnabled || sbn.packageName !in settings.notificationAllowedPackages) return
        worker.launch {
            runCatchingCancellable {
                if (binding === token) handlePosted(sbn, token)
            }
        }
        // 任何解析/IO异常都不得影响系统通知服务；也不打印通知内容。
    }

    private suspend fun handlePosted(sbn: StatusBarNotification, token: Any) {
        val appContext = applicationContext
        val settingsStore = CaptureSettingsStore.getInstance(appContext)
        val settings = settingsStore.settings.value
        if (!settings.notificationCaptureEnabled) return
        if (sbn.packageName !in settings.notificationAllowedPackages) return

        val snapshot = toSnapshot(sbn)
        val store = ReviewDraftStore.getInstance(appContext)
        val existingDrafts = store.snapshot()
        val existingKeys = existingDrafts.mapNotNull { it.dedupKey.takeIf { key -> key.isNotBlank() } }.toSet()
        val recentRecords = existingDrafts.mapNotNull { existing ->
            existing.dedupKey.takeIf { it.isNotBlank() }?.let { key ->
                NotificationDedupRecord(dedupKey = key, occurredAtMillis = existing.occurredAtMillis)
            }
        }
        val parsed = NotificationCaptureParser.parse(
            snapshot = snapshot,
            policy = NotificationCapturePolicy(
                enabled = settings.notificationCaptureEnabled,
                allowedPackages = settings.notificationAllowedPackages
            ),
            existingDedupKeys = existingKeys,
            recentRecords = recentRecords
        ).draft ?: return

        val now = System.currentTimeMillis()
        val draft = ReviewDraft(
            id = parsed.draftId,
            source = DraftSource.NOTIFICATION,
            title = parsed.appLabel,
            sourcePackage = parsed.packageName,
            sourceAppLabel = parsed.appLabel,
            occurredAtMillis = parsed.occurredAtMillis,
            hasExplicitTime = parsed.hasExplicitTime,
            amountCents = parsed.amountCents,
            direction = parsed.direction,
            merchant = parsed.merchant,
            categoryName = PendingCategories.NAME,
            orderRef = parsed.orderRef,
            paymentTimeMillis = parsed.paymentTimeMillis,
            paymentMinuteOnly = parsed.paymentMinuteOnly,
            dedupKey = parsed.dedupKey,
            confidence = parsed.confidence,
            lowConfidenceFields = parsed.lowConfidenceFields,
            warnings = if (parsed.lowConfidenceFields.isEmpty()) {
                listOf("来自「${parsed.appLabel}」的支付通知，请核对后确认入账")
            } else {
                listOf("来自「${parsed.appLabel}」的支付通知，部分字段置信度低：${parsed.lowConfidenceFields.joinToString("、")}")
            },
            status = ReviewDraftStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        // 预填依赖账本，保存已解析的通知草稿不依赖它；复用进程级缓存单例避免每条通知重建仓库。
        val review = runCatchingCancellable {
            CapturePersistenceRepository.getSharedInstance(appContext)
                .prefillNotification(draft, parsed.platformHint, parsed.paymentMethod)
        }.getOrDefault(draft)
        // Parsing and encrypted file I/O may outlive a permission or whitelist change.
        val latest = settingsStore.settings.value
        if (binding === token && latest.notificationCaptureEnabled &&
            sbn.packageName in latest.notificationAllowedPackages
        ) store.addFromCapture(review)
    }

    private fun toSnapshot(sbn: StatusBarNotification): NotificationSnapshot {
        val notification = sbn.notification
        val extras = notification.extras
        fun text(key: String): String = extras.getCharSequence(key)?.toString().orEmpty()
        val title = text(Notification.EXTRA_TITLE)
        val body = text(Notification.EXTRA_TEXT)
        val bigText = text(Notification.EXTRA_BIG_TEXT)
        val subText = text(Notification.EXTRA_SUB_TEXT)
        val label = runCatching {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrNull()
        val isSecret = notification.visibility == Notification.VISIBILITY_SECRET ||
            (title.isBlank() && body.isBlank() && bigText.isBlank() && subText.isBlank())
        return NotificationSnapshot(
            packageName = sbn.packageName,
            appLabel = label,
            title = title,
            text = body,
            bigText = bigText,
            subText = subText,
            postedAtMillis = sbn.postTime,
            isOngoing = sbn.isOngoing,
            isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isClearable = sbn.isClearable,
            isSecret = isSecret,
            notificationKey = sbn.key
        )
    }

    companion object {
        // 系统仍保留授权时，服务也可能已经断开。只公开连接状态。
        private val bound = MutableStateFlow(false)
        internal val connection = bound.asStateFlow()
        var connected: Boolean
            get() = bound.value
            private set(value) { bound.value = value }
    }
}

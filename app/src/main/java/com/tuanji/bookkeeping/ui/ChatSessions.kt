package com.tuanji.bookkeeping.ui

import android.app.Application
import android.net.Uri
import androidx.core.content.edit
import com.tuanji.bookkeeping.ai.AiAgentTurn
import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.ai.AiHarnessConflictItem
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.AiRequestPolicy
import com.tuanji.bookkeeping.ai.AiSendPreview
import com.tuanji.bookkeeping.ai.AiSessionTaskState
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.ai.PendingHarnessCommand
import com.tuanji.bookkeeping.ai.TextConsent
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.MemoryCommandExecutor
import com.tuanji.bookkeeping.data.repository.MemoryUndoSnapshot
import com.tuanji.bookkeeping.domain.AiSendScope
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

internal class ChatSessions(
    private val runtime: LedgerRuntime,
    private val appContext: Application,
    private val themePrefs: ThemePreferences
) {
    val activeSessionId = MutableStateFlow<Long?>(null)

    /** 当前查看会话的活跃 AI 任务进度（切会话或切屏不中断其他会话）。 */
    val activeChatTask: StateFlow<AiSessionTaskState?> = combine(
        activeSessionId,
        AiChatTaskManager.tasksBySession
    ) { sid, tasks ->
        tasks[sid ?: AiChatTaskManager.UNASSIGNED_SESSION_KEY]
    }.stateIn(runtime.scope, SharingStarted.WhileSubscribed(5_000), null)

    /** 其他会话在后台运行的活跃 AI 任务数。 */
    val backgroundActiveTaskCount: StateFlow<Int> = combine(
        activeSessionId,
        AiChatTaskManager.tasksBySession
    ) { sid, tasks ->
        val activeKey = sid ?: AiChatTaskManager.UNASSIGNED_SESSION_KEY
        tasks.count { (key, _) -> key != activeKey }
    }.stateIn(runtime.scope, SharingStarted.WhileSubscribed(5_000), 0)

    /** 其他会话已完成但尚未查看的会话 ID 集合。 */
    val unreadCompletedSessions: StateFlow<Set<Long>> = AiChatTaskManager.unreadCompletedSessions

    val streamingReply: StateFlow<String?> = activeChatTask.map { task ->
        task?.takeIf { it.canStop }?.streamingText
    }.stateIn(runtime.scope, SharingStarted.WhileSubscribed(5_000), null)

    private val memoryUndoSnapshots = ConcurrentHashMap<String, MemoryUndoSnapshot>()
    private val _activeMemoryUndoTokens = MutableStateFlow<Set<String>>(emptySet())
    val activeMemoryUndoTokens: StateFlow<Set<String>> = _activeMemoryUndoTokens
    private val memorySubjects = ConcurrentHashMap<Long, String>()

    data class PendingOnlineSend(
        val text: String,
        val imageUri: Uri?,
        val sessionId: Long?,
        val scopes: AiSendScopes,
        val provider: AiProviderEntity,
        val consent: TextConsent?
    )

    private val textGrants = appContext.getSharedPreferences("ai_text_grants", 0)

    fun hasGrant(consent: TextConsent) = consent.coveredBy(textGrants.getStringSet(consent.key, null))

    fun rememberGrant(grant: TextConsent) {
        val previous = textGrants.getStringSet(grant.key, null).orEmpty()
        textGrants.edit { putStringSet(grant.key, previous + grant.fields) }
    }

    fun resetAiTextGrants() {
        cancelChatGeneration()
        textGrants.edit { clear() }
        runtime.showToast("已重置在线 AI 首次告知，下次联网前会重新提示")
    }

    val pendingAiSendPreview = MutableStateFlow<AiSendPreview?>(null)
    val localLedgerHarnessEnabled = MutableStateFlow(false)
    val pendingHarnessConfirmation = MutableStateFlow<PendingHarnessConfirmationUi?>(null)
    private val pendingHarnessCommandsBySession = ConcurrentHashMap<Long, PendingHarnessCommand>()
    val restoredAiInputText = MutableStateFlow<String?>(null)
    // 只在显式换会话时重建输入区，首次发送分配会话 ID 不打断下一笔输入。
    private val composerGeneration = MutableStateFlow(0L)
    val chatComposerGeneration: StateFlow<Long> = composerGeneration

    private fun resetComposerOnSessionSwitch() {
        // 切会话只清理当前输入框与待发送预览，绝不取消其他会话在后台运行的 AI 任务。
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        syncHarnessConfirmationForActiveSession()
        restoredAiInputText.value = null
        composerGeneration.value++
    }

    private fun syncHarnessConfirmationForActiveSession() {
        val sid = activeSessionId.value
        val pending = sid?.let { pendingHarnessCommandsBySession[it] }
        pendingHarnessConfirmation.value = pending?.let {
            PendingHarnessConfirmationUi(
                confirmationId = it.challenge.confirmationId,
                title = it.challenge.title,
                summary = it.challenge.summary,
                affectedCount = it.challenge.affectedCount,
                irreversible = it.challenge.irreversible,
                highRisk = it.challenge.irreversible || it.command.risk == com.tuanji.bookkeeping.domain.LedgerOperationRisk.DESTRUCTIVE
            )
        }
    }

    /** A10：发送前等待用户确认的在线请求；拒绝/锁屏/切会话即丢弃，不发起网络请求。 */
    @Volatile
    private var pendingOnlineSend: PendingOnlineSend? = null

    val hasPendingSend get() = pendingOnlineSend != null

    fun requestApproval(send: PendingOnlineSend, preview: AiSendPreview) {
        pendingOnlineSend = send
        pendingAiSendPreview.value = preview
    }

    fun takePendingSend(): PendingOnlineSend? {
        val send = pendingOnlineSend ?: return null
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        return send
    }

    val contexts = ChatContexts()

    private fun clearMemoryUndoState() {
        memoryUndoSnapshots.clear()
        _activeMemoryUndoTokens.value = emptySet()
        memorySubjects.clear()
    }

    fun resetChatConversationContext() {
        cancelChatGeneration()
        AiChatTaskManager.clearAllUnreadAndNotifications()
        contexts.clear()
        clearMemoryUndoState()
        // 预览期间被锁定/清库时，把还没发送的输入还给输入框，避免静默丢失
        pendingOnlineSend?.takeIf { it.text.isNotBlank() }?.let { restoredAiInputText.value = it.text }
        pendingOnlineSend = null
        pendingAiSendPreview.value = null
        pendingHarnessCommandsBySession.clear()
        pendingHarnessConfirmation.value = null
    }

    fun memorySubject(sessionId: Long) = memorySubjects[sessionId]

    fun finishTurn(sid: Long, epoch: Long, turn: AiAgentTurn, state: ConversationState) {
        turn.memorySubject?.let { memorySubjects[sid] = it } ?: memorySubjects.remove(sid)
        turn.pendingHarnessConfirmation?.let { pending ->
            pendingHarnessCommandsBySession[sid] = pending
            if (activeSessionId.value == sid) syncHarnessConfirmationForActiveSession()
        }
        turn.memoryUndoSnapshot?.let { snap ->
            memoryUndoSnapshots.clear()
            memoryUndoSnapshots[snap.token] = snap
            _activeMemoryUndoTokens.value = setOf(snap.token)
        }
        contexts.store(sid, epoch, state)
    }

    suspend fun applyAppAction(
        repo: BookkeepingRepository, message: AiChatMessageEntity, undo: Boolean = false
    ): AiChatMessageEntity {
        if (message.payloadType != ChatPayloadType.TEXT) return message
        val meta = AiMessageCodec.decodeTextMeta(message.payloadJson) ?: return message
        val action = meta.appAction ?: return message
        if (action.action == "OPEN") return message
        val prefs = themePrefs.userPrefs.first()
        val before = when (action.action) {
            "SET_THEME" -> prefs.themeId.name
            "HIDE_ASSETS" -> prefs.hideAssetAmounts.toString()
            "SET_BUDGET" -> (repo.budgets.first().firstOrNull {
                it.yearMonth == action.month && it.categoryId == 0L
            }?.amountCents ?: 0L).toString()
            else -> error("无法识别的设置")
        }
        if (undo) require(before == action.value) { "此项已再次修改，保留最新设置" }
        val value = if (undo) checkNotNull(action.previous) else action.value
        if (value != before) when (action.action) {
            "SET_THEME" -> {
                themePrefs.setTheme(AppThemeId.valueOf(value))
                QuickBookkeepingWidgetProvider.requestRefresh(appContext)
            }
            "HIDE_ASSETS" -> themePrefs.setHideAssetAmounts(value.toBooleanStrict())
            "SET_BUDGET" -> if (value == "0" && undo) repo.deleteBudget(action.month, 0L)
                else repo.upsertBudget(action.month, 0L, value.toLong())
        }
        val next = if (undo || value == before) null else action.copy(previous = before)
        return message.copy(content = if (undo) "已撤销本次调整" else message.content,
            payloadJson = AiMessageCodec.encodeTextMeta(meta.copy(appAction = next, localQuery = true)))
    }

    fun undoAppAction(message: AiChatMessageEntity) {
        runtime.runRepoWrite("无法撤销") { repo ->
            val current = repo.getMessagesForSession(message.sessionId).firstOrNull { it.id == message.id }
            require(current == message && current.sessionId == activeSessionId.value) { "消息已变化" }
            repo.updateChatMessage(applyAppAction(repo, message, undo = true))
        }
    }

    fun clearCurrentContext() {
        val sid = activeSessionId.value ?: return
        if (AiChatTaskManager.activeTaskForSession(sid) != null) {
            runtime.showToast("请先停止当前任务，再清空上下文")
            return
        }
        runtime.runRepoWrite("清空上下文失败") { repo ->
            val boundary = AiChatMessageEntity(
                sessionId = sid, role = ChatRole.ASSISTANT,
                content = "已清空任务上下文，历史记录与记账习惯仍保留。",
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(contextReset = true))
            )
            if (repo.insertChatMessage(boundary) >= 0L) {
                contexts.remove(sid)
                memorySubjects.remove(sid)
                pendingHarnessCommandsBySession.remove(sid)
                if (activeSessionId.value == sid) resetComposerOnSessionSwitch()
            }
        }
    }

    fun startNewChatSession() {
        activeSessionId.value = null
        resetComposerOnSessionSwitch()
    }

    fun selectChatSession(sessionId: Long) {
        AiChatTaskManager.markSessionViewed(sessionId)
        if (activeSessionId.value == sessionId) {
            syncHarnessConfirmationForActiveSession()
            return
        }
        activeSessionId.value = sessionId
        resetComposerOnSessionSwitch()
    }

    /** 点击后台完成通知直达会话前校验存在性，避免已删/恢复备份后跳入空会话。 */
    fun openChatSessionFromNotification(sessionId: Long) {
        AiChatTaskManager.markSessionViewed(sessionId)
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            val exists = runCatchingCancellable { repo.getChatSession(sessionId) != null }.getOrDefault(false)
            if (exists) {
                selectChatSession(sessionId)
            } else {
                startNewChatSession()
                runtime.showToast("原对话已不存在")
            }
        }
    }

    suspend fun loadChatHistoryMessages(): List<AiChatMessageEntity> =
        runCatchingCancellable { runtime.awaitRepo()?.getAllChatMessagesForHistory() }.getOrNull().orEmpty()

    fun deleteChatSession(sessionId: Long) {
        AiChatTaskManager.stopSession(sessionId, requireStoppable = false)
        contexts.remove(sessionId)
        memorySubjects.remove(sessionId)
        pendingHarnessCommandsBySession.remove(sessionId)
        AiChatTaskManager.markSessionViewed(sessionId)
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteChatSession(sessionId) }
                .onFailure { runtime.showToast("删除失败：${it.message ?: "未知错误"}"); return@launch }
            themePrefs.removePinnedSession(sessionId)
            if (activeSessionId.value == sessionId) {
                activeSessionId.value = null
                resetComposerOnSessionSwitch()
            }
            runtime.showToast("已删除会话（已入账账单保留）")
        }
    }

    fun renameChatSession(sessionId: Long, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.renameChatSession(sessionId, trimmed) }
                .onSuccess { runtime.showToast("会话名称已更新") }
                .onFailure { runtime.showToast("重命名失败：${it.message ?: "未知错误"}") }
        }
    }

    fun togglePinnedSession(sessionId: Long) {
        runtime.scope.launch {
            themePrefs.togglePinnedSession(sessionId)
        }
    }

    /** 取消只把当前会话的图文还给输入区，不发起请求。 */
    fun cancelAiSend(): Uri? {
        val pending = takePendingSend() ?: return null
        if (pending.sessionId != activeSessionId.value) return null
        if (pending.text.isNotBlank()) restoredAiInputText.value = pending.text
        return pending.imageUri
    }

    fun consumeRestoredAiInput() {
        restoredAiInputText.value = null
    }

    fun setAiSendScope(scope: AiSendScope, enabled: Boolean) {
        if (!enabled) cancelChatGeneration()
        runtime.scope.launch {
            themePrefs.setAiSendScope(scope, enabled)
        }
    }

    fun setAiContextScopesEnabled(enabled: Boolean) {
        if (!enabled) cancelChatGeneration()
        runtime.scope.launch {
            themePrefs.setAiContextScopesEnabled(enabled)
        }
    }

    fun stopChatGeneration() {
        if (AiChatTaskManager.stopSession(activeSessionId.value, requireStoppable = true)) {
            runtime.showToast("已停止生成")
        }
    }

    fun cancelChatGeneration() {
        AiChatTaskManager.cancelAllTasks()
    }

    fun setAiEnabled(enabled: Boolean) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            if (enabled) {
                if (!AiRequestPolicy.shouldCallOnline(repo.getActiveAiProvider())) {
                    runtime.showToast("请先配置模型并设为默认，再开启外部 AI")
                    return@launch
                }
                repo.grantLocalHarnessAccess()
                localLedgerHarnessEnabled.value = true
                runtime.showToast("已开启外部 AI")
            } else {
                repo.revokeLocalHarnessAccess()
                localLedgerHarnessEnabled.value = false
                pendingHarnessCommandsBySession.clear()
                pendingHarnessConfirmation.value = null
                cancelAiSend()
                cancelChatGeneration()
                runtime.showToast("已关闭 AI，手工记账和本地基础指令仍可用")
            }
        }
    }

    fun dismissHarnessDestructiveAction() {
        val sid = activeSessionId.value
        if (sid != null) pendingHarnessCommandsBySession.remove(sid)
        pendingHarnessConfirmation.value = null
        runtime.showToast("已取消操作，未作更改")
    }

    fun confirmHarnessDestructiveAction() {
        val sid = activeSessionId.value ?: return
        val pending = pendingHarnessCommandsBySession.remove(sid) ?: return
        pendingHarnessConfirmation.value = null
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            val reply = runCatchingCancellable {
                AiLedgerHarnessBridge.executeConfirmedDestructive(repo, pending)
            }.getOrNull() ?: return@launch
            if (repo.getChatSession(pending.chatSessionId) != null) {
                repo.insertChatMessage(reply)
            }
            runtime.showToast(reply.content.take(40))
        }
    }

    fun undoHarnessOperation(message: AiChatMessageEntity, undoToken: String, skipConflicts: Boolean) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            val result = runCatchingCancellable {
                AiLedgerHarnessBridge.executeUndo(repo, message.sessionId, undoToken, skipConflicts)
            }.getOrNull() ?: return@launch
            val meta = AiMessageCodec.decodeTextMeta(message.payloadJson)
            val receipt = meta?.harnessReceipt
            if (receipt != null) {
                val updatedReceipt = when (result.status) {
                    com.tuanji.bookkeeping.domain.LedgerToolStatus.SUCCEEDED -> receipt.copy(
                        undone = true,
                        conflicts = emptyList(),
                        partialUndoAvailableCount = 0,
                        undoSummary = result.message ?: "已撤销本次变更"
                    )
                    com.tuanji.bookkeeping.domain.LedgerToolStatus.REJECTED -> {
                        val safeRemaining = if (result.canPartiallyUndo) {
                            (receipt.affectedCount - result.conflicts.size).coerceAtLeast(1)
                        } else 0
                        receipt.copy(
                            conflicts = result.conflicts.take(8).map { AiHarnessConflictItem(it.entityId, it.reason) },
                            partialUndoAvailableCount = safeRemaining,
                            undoSummary = result.message ?: "撤销被拦截"
                        )
                    }
                    else -> receipt.copy(undoSummary = result.message ?: "撤销失败")
                }
                val updated = meta.copy(harnessReceipt = updatedReceipt)
                runCatchingCancellable {
                    repo.updateChatMessage(
                        message.copy(payloadJson = AiMessageCodec.encodeTextMeta(updated))
                    )
                }
            }
            runtime.showToast(result.message ?: "撤销操作已处理")
        }
    }

    fun undoMemoryAction(message: AiChatMessageEntity, undoToken: String) {
        val snapshot = memoryUndoSnapshots.remove(undoToken)
        _activeMemoryUndoTokens.value = memoryUndoSnapshots.keys.toSet()
        if (snapshot == null) {
            runtime.showToast("该习惯变更已超出可撤销范围，可前往「我的 → 记账习惯」调整")
            return
        }
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            val ok = runCatchingCancellable { MemoryCommandExecutor.undo(snapshot, repo) }.getOrDefault(false)
            if (ok) {
                memorySubjects.remove(message.sessionId)
                val meta = AiMessageCodec.decodeTextMeta(message.payloadJson)
                if (meta?.memoryAction != null) {
                    val updated = meta.copy(memoryAction = meta.memoryAction.copy(undone = true))
                    runCatchingCancellable {
                        repo.updateChatMessage(message.copy(payloadJson = AiMessageCodec.encodeTextMeta(updated)))
                    }
                }
                runtime.showToast("已撤销本次习惯变更")
            } else {
                runtime.showToast("撤销失败，可前往「我的 → 记账习惯」手动调整")
            }
        }
    }

    fun clearPersonalMemory() {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.clearPersonalMemory() }
                .onSuccess {
                    clearMemoryUndoState()
                    runtime.showToast("已清除全部个人记账习惯，账单保留")
                }
                .onFailure { runtime.showToast("清除失败：${it.message ?: "未知错误"}") }
        }
    }

    suspend fun recommendMemory(
        merchant: String,
        ledgerId: Long?,
        rootType: RootType
    ): MemoryRecommendation {
        if (merchant.isBlank()) return MemoryRecommendation()
        val repo = runtime.awaitRepo() ?: return MemoryRecommendation()
        return runCatchingCancellable {
            repo.recommendFromMemory(
                PreferenceQuery(
                    ledgerId = ledgerId,
                    direction = rootType.name,
                    merchant = merchant,
                    scene = null
                )
            )
        }.getOrDefault(MemoryRecommendation())
    }
}

package com.tuanji.bookkeeping.ui

import android.net.Uri
import com.tuanji.bookkeeping.ai.AiBookkeepingAgent
import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.ai.AiChatTaskManager
import com.tuanji.bookkeeping.ai.AiDraftUpdate
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.AiRequestPolicy
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.ai.ChatTurnRoute
import com.tuanji.bookkeeping.ai.DraftBookingService
import com.tuanji.bookkeeping.ai.LlmHistoryTurn
import com.tuanji.bookkeeping.ai.PreTurnDecision
import com.tuanji.bookkeeping.ai.TaskCompletionNotice
import com.tuanji.bookkeeping.ai.TextConsent
import com.tuanji.bookkeeping.ai.TurnPlanner
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.domain.BillDocument
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueEngine
import com.tuanji.bookkeeping.engine.memory.MemoryCommandParser
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

internal class ChatSender(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val themePrefs: ThemePreferences,
    private val sessions: ChatSessions,
    private val review: ReviewActions,
    private val drafts: ChatDraftActions
) {
    /** 只由本次文件预览确认触发，不使用或更新纯文字授权。 */
    fun sendChatDocument(text: String, statement: BillDocument, approved: TuanJiUiState): Boolean {
        val provider = approved.onlineProvider ?: return false
        if (AiChatTaskManager.activeTaskForSession(approved.activeSessionId) != null ||
            sessions.hasPendingSend || !uiState.value.aiEnabled || !AiRequestPolicy.shouldCallOnline(provider)
        ) return false
        if (statement.pages.isNotEmpty() && (!provider.supportsVision || !approved.aiSendScopes.sendImages)) return false
        if (DialogueEngine.noWriteReply(text) != null || MemoryCommandParser.parse(text) != null) {
            runtime.showToast("本地指令请单独发送，文件仍在输入框中")
            return false
        }
        executeChatSend(text, null, true, approved.aiSendScopes, approved.activeSessionId, provider, statement = statement)
        return true
    }

    fun clearChatFilters(message: AiChatMessageEntity) {
        if (AiChatTaskManager.activeTaskForSession(message.sessionId) != null ||
            sessions.hasPendingSend || sessions.activeSessionId.value != message.sessionId
        ) return
        val reset = AiMessageCodec.decodeAnalysis(message.payloadJson)?.reset ?: return
        executeChatSend("取消筛选", null, false, uiState.value.aiSendScopes, message.sessionId, clearFilters = reset)
    }

    fun sendChatPrompt(text: String, pickedImageUri: Uri?) {
        val targetSessionId = sessions.activeSessionId.value
        if ((text.isBlank() && pickedImageUri == null) ||
            AiChatTaskManager.activeTaskForSession(targetSessionId) != null
        ) return
        if (sessions.hasPendingSend) return
        val stateNow = uiState.value
        val provider = stateNow.onlineProvider
        val scopes = stateNow.aiSendScopes
        val hasPendingDraft = sessions.contexts[targetSessionId]?.pendingDraft != null
        val providerReady = stateNow.aiEnabled && AiRequestPolicy.shouldCallOnline(provider, allowNetwork = true)
        if (pickedImageUri == null && targetSessionId != null && TurnPlanner.isCancelPendingDraftsIntent(text)) {
            drafts.cancelPendingAiDrafts(text, targetSessionId)
            return
        }
        when (TurnPlanner.planPreTurn(text, hasImage = pickedImageUri != null, hasPendingDraft = hasPendingDraft)) {
            is PreTurnDecision.NoWrite,
            is PreTurnDecision.Blocked,
            is PreTurnDecision.Memory -> {
                executeChatSend(text, pickedImageUri, allowNetwork = false, scopes, targetSessionId)
                return
            }
            is PreTurnDecision.OffTopic -> if (!providerReady) {
                executeChatSend(text, pickedImageUri, allowNetwork = false, scopes, targetSessionId)
                return
            }
            PreTurnDecision.Harness -> {
                if (!stateNow.localLedgerHarnessEnabled) {
                    executeChatSend(text, null, allowNetwork = false, scopes, targetSessionId)
                    return
                }
                if (stateNow.aiEnabled && AiRequestPolicy.shouldCallOnline(provider, allowNetwork = true)) {
                    val p = provider!!
                    val noticeConsent = TextConsent.forProviderNotice(p)
                    if (sessions.hasGrant(noticeConsent)) {
                        executeChatSend(text, null, allowNetwork = true, scopes, targetSessionId, approvedProvider = p)
                    } else {
                        sessions.requestApproval(
                            ChatSessions.PendingOnlineSend(text, null, targetSessionId, scopes, p, noticeConsent),
                            AiRequestPolicy.previewProviderNotice(p)
                        )
                    }
                    return
                }
                executeChatSend(text, null, allowNetwork = false, scopes, targetSessionId)
                return
            }
            PreTurnDecision.Continue -> Unit
        }
        if (stateNow.aiEnabled && AiRequestPolicy.shouldCallOnline(provider, allowNetwork = true)) {
            val p = provider!!
            // 未预览的图文在这里停止，不能因附件读取失败而改发纯文字。
            if (pickedImageUri != null && (!p.supportsVision || !scopes.sendImages)) {
                val reason = if (!scopes.sendImages) "尚未开启「图片识图」授权" else "当前服务商不支持识图"
                stopImageSend(text, "$reason，本次未发送")
                return
            }
            if (pickedImageUri == null) {
                // 预览与 Agent 共用 TurnPlanner 判定，避免两套描述/预览不一致
                val route = previewLocalTurnRoute(text, targetSessionId, stateNow)
                if (route == ChatTurnRoute.LOCAL_ONLY) {
                    executeChatSend(
                        text = text,
                        pickedImageUri = null,
                        allowNetwork = false,
                        scopes = scopes,
                        targetSessionId = targetSessionId
                    )
                    return
                }
                val consent = TextConsent.forProviderNotice(p)
                if (sessions.hasGrant(consent)) {
                    executeChatSend(text, null, true, scopes, targetSessionId, p)
                    return
                }
                sessions.requestApproval(
                    ChatSessions.PendingOnlineSend(text, null, targetSessionId, scopes, p, consent),
                    AiRequestPolicy.previewProviderNotice(p)
                )
                return
            }
            val preview = AiRequestPolicy.preview(
                provider = p,
                scopes = scopes,
                hasImage = true,
                hasHistory = targetSessionId != null && scopes.sendHistory,
                peopleCount = stateNow.people.count { it.parentId != null }
            )
            sessions.requestApproval(
                ChatSessions.PendingOnlineSend(text, pickedImageUri, targetSessionId, scopes, p, null),
                preview
            )
            return
        }
        // 没有在线服务商时固定本地处理，即使稍后切换服务商也不能绕过预览。
        executeChatSend(
            text = text,
            pickedImageUri = pickedImageUri,
            allowNetwork = false,
            scopes = scopes,
            targetSessionId = targetSessionId
        )
    }

    private fun stopImageSend(text: String, message: String) {
        if (text.isNotBlank()) sessions.restoredAiInputText.value = text
        runtime.showToast(message)
    }

    private fun previewLocalTurnRoute(
        userText: String,
        targetSessionId: Long?,
        stateNow: TuanJiUiState
    ): ChatTurnRoute {
        val state = sessions.contexts[targetSessionId] ?: ConversationState(
            sessionId = targetSessionId ?: -1L,
            ledgerEpoch = 0L
        )
        return TurnPlanner.previewLocalTurnRoute(
            userText = userText,
            state = state,
            categories = stateNow.categories,
            ledgers = stateNow.ledgers,
            people = stateNow.people,
            platforms = stateNow.platforms,
            accounts = stateNow.paymentAccounts,
            onlineModelAvailable = stateNow.aiEnabled
        )
    }

    /** 用户在发送前确认上传 */
    fun confirmAiSend(rememberText: Boolean = false) {
        val pending = sessions.takePendingSend() ?: return
        val isOneTimeNotice = pending.consent?.fields?.contains(TextConsent.PROVIDER_NOTICE_FIELD) == true
        executeChatSend(
            text = pending.text,
            pickedImageUri = pending.imageUri,
            allowNetwork = true,
            scopes = pending.scopes,
            targetSessionId = pending.sessionId,
            approvedProvider = pending.provider,
            grant = pending.consent.takeIf { rememberText || isOneTimeNotice }
        )
    }

    /** 用户拒绝上传：不发起网络请求，仍用本地引擎/解析继续处理 */
    fun rejectAiSendUseLocal() {
        val pending = sessions.takePendingSend() ?: return
        executeChatSend(
            text = pending.text,
            pickedImageUri = pending.imageUri,
            allowNetwork = false,
            scopes = pending.scopes,
            targetSessionId = pending.sessionId
        )
    }

    private fun executeChatSend(
        text: String,
        pickedImageUri: Uri?,
        allowNetwork: Boolean,
        scopes: AiSendScopes,
        targetSessionId: Long?,
        approvedProvider: AiProviderEntity? = null,
        grant: TextConsent? = null,
        clearFilters: com.tuanji.bookkeeping.ai.QueryReset? = null,
        statement: BillDocument? = null
    ) {
        val generation = sessions.chatComposerGeneration.value
        val started = AiChatTaskManager.launchTask(
            initialSessionId = targetSessionId,
            canStop = allowNetwork,
            initialStatus = "正在理解你的意思…"
        ) { handle ->
            var boundRepo: BookkeepingRepository? = null
            var createdOrBoundSessionId: Long? = null
            try {
                val repo = runtime.awaitRepo() ?: return@launchTask null
                boundRepo = repo
                if (allowNetwork) {
                    if (repo.getLocalHarnessGrant() == null || approvedProvider == null || repo.getActiveAiProvider() != approvedProvider ||
                        themePrefs.userPrefs.first().aiSendScopes != scopes
                    ) {
                        if (generation == sessions.chatComposerGeneration.value) stopImageSend(text, "服务商或授权已改变，请重新发送")
                        return@launchTask null
                    }
                    if (grant != null && pickedImageUri == null) sessions.rememberGrant(grant)
                }
                val localPath = if (pickedImageUri == null) null else {
                    repo.copyUriToPrivateAttachment(pickedImageUri) ?: run {
                        if (generation == sessions.chatComposerGeneration.value) stopImageSend(text, "图片读取失败，本次未发送。请重新选择不超过 25 MB 的图片")
                        return@launchTask null
                    }
                }
                val userDisplay = if (statement != null) {
                    listOf("附件 · ${statement.name}", text).filter { it.isNotBlank() }.joinToString("\n")
                } else text.ifBlank { "上传了一张票据截图" }
                val ledgerEpoch = repo.currentLedgerEpoch()
                if (targetSessionId != null && repo.getChatSession(targetSessionId) == null) return@launchTask null
                val existingSid = targetSessionId
                val previous = if (statement == null && existingSid != null && allowNetwork && scopes.sendHistory)
                    repo.getMessagesForSession(existingSid) else emptyList()
                val mergePreview = if (localPath == null) AiLedgerHarnessBridge.resumeMerge(text, previous) else null
                val recentHistory: List<LlmHistoryTurn> = if (mergePreview == null)
                    AiChatHistoryFilter.buildOnlineHistory(previous) else emptyList()

                val userMsg = AiChatMessageEntity(
                    sessionId = existingSid ?: 0L,
                    role = ChatRole.USER,
                    content = userDisplay,
                    imagePath = localPath,
                    payloadJson = when {
                        !allowNetwork -> AiMessageCodec.encodeTextMeta(AiTextMessagePayload(localOnly = true))
                        statement != null -> AiMessageCodec.encodeTextMeta(AiTextMessagePayload(document = true))
                        else -> null
                    },
                    payloadType = ChatPayloadType.TEXT
                )
                ensureActive()
                val sid = if (existingSid == null) {
                    val title = userDisplay.replace("\n", " ").take(20)
                    val newId = repo.createChatSessionWithMessage(title, userMsg)
                    if (generation == sessions.chatComposerGeneration.value && sessions.activeSessionId.value == null) sessions.activeSessionId.value = newId
                    newId
                } else {
                    if (repo.insertChatMessage(userMsg) < 0L) return@launchTask null
                    existingSid
                }
                createdOrBoundSessionId = sid
                handle.rebindSession(sid)
                val stateBefore = sessions.contexts.forTurn(sid, ledgerEpoch)
                val turn = AiBookkeepingAgent(repo).handleUserPrompt(
                    userText = mergePreview ?: text,
                    imageLocalPath = localPath,
                    recentHistory = recentHistory,
                    conversationState = stateBefore,
                    clearFilters = clearFilters,
                    allowNetwork = allowNetwork,
                    sendScopes = scopes,
                    approvedProvider = approvedProvider,
                    fallbackMemorySubject = sessions.memorySubject(sid),
                    statement = statement,
                    chatSessionId = sid,
                    onProgress = { progress -> handle.updateProgress(progress) },
                    onAnalysisDelta = { delta -> handle.appendStreamingDelta(delta) }
                )
                // 思考期间会话被删除或清库/导入覆盖：不再写入孤儿消息；切会话或切屏则照常落库！
                if (repo.getChatSession(sid) == null) {
                    runtime.showToast("对话已删除，本次请求未保存")
                    return@launchTask null
                }
                ensureActive()
                if (repo.currentLedgerEpoch() != ledgerEpoch) return@launchTask null
                if (!handle.enterCommitting()) return@launchTask null
                if (allowNetwork && repo.getLocalHarnessGrant() == null) return@launchTask null
                if (generation == sessions.chatComposerGeneration.value && statement == null && localPath == null &&
                    AiMessageCodec.decodeTextMeta(turn.message.payloadJson)?.retrySuggested == true) {
                    sessions.restoredAiInputText.value = text
                }
                var stateAfterTurn = turn.conversationState
                var suppressNormalReply = false
                var bookedCount = 0
                val draftUpdate = turn.draftUpdate
                if (draftUpdate != null) {
                    when (applyConversationDraftUpdate(repo, sid, draftUpdate)) {
                        DraftUpdateOutcome.APPLIED -> Unit
                        DraftUpdateOutcome.ALREADY_SAVED -> {
                            suppressNormalReply = true
                            repo.insertChatMessage(
                                AiChatMessageEntity(
                                    sessionId = sid,
                                    role = ChatRole.ASSISTANT,
                                    content = "这笔草稿已经确认入账，对话里不能再改；请到账单详情里修改，避免账目不一致。",
                                    payloadType = ChatPayloadType.TEXT
                                )
                            )
                            stateAfterTurn = stateAfterTurn.copy(
                                activeDraftSaved = true,
                                awaitingAccountCandidates = emptyList()
                            )
                        }
                        DraftUpdateOutcome.CANCELLED -> {
                            suppressNormalReply = true
                            repo.insertChatMessage(
                                AiChatMessageEntity(
                                    sessionId = sid,
                                    role = ChatRole.ASSISTANT,
                                    content = "这笔草稿已取消，不能再修改；请重新说一笔要记的账。",
                                    payloadType = ChatPayloadType.TEXT
                                )
                            )
                        }
                        DraftUpdateOutcome.MISSING -> {
                            val updatedDraft = draftUpdate.draft
                            repo.insertChatMessage(
                                AiChatMessageEntity(
                                    sessionId = sid,
                                    role = ChatRole.ASSISTANT,
                                    content = "草稿已更新（原卡片不在当前会话，已附上更新后的草稿）",
                                    payloadType = ChatPayloadType.DRAFT_TRANSACTIONS,
                                    payloadJson = AiDraftPayloadCodec.encodeDrafts(listOf(updatedDraft))
                                )
                            )
                        }
                    }
                }
                val cancelledDraftId = turn.cancelledDraftId
                if (cancelledDraftId != null) {
                    applyConversationDraftCancelled(repo, sid, cancelledDraftId)
                }
                if (!suppressNormalReply) {
                    val messageToInsert = if (turn.message.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS) {
                        val decoded = AiDraftPayloadCodec.decode(turn.message.payloadJson)
                        if (statement == null && decoded != null && decoded.drafts.size == 1 && decoded.reviewReason.isBlank()) {
                            val stateNow = uiState.value
                            val booked = DraftBookingService.bookBatch(
                                repo = repo,
                                catalog = drafts.currentDraftCatalog(stateNow),
                                drafts = decoded.drafts,
                                autoReceipt = localPath != null,
                                autoText = localPath == null,
                                onAccountUsed = { themePrefs.setLastPaymentAccountId(it) }
                            )
                            bookedCount = booked.savedCount
                            val reviewReason = if (booked.checkReceiptDuplicate) {
                                DraftBookingService.DUPLICATE_RECEIPT_REVIEW_REASON
                            } else {
                                decoded.reviewReason
                            }
                            if (booked.savedCount > 0) {
                                stateAfterTurn = stateAfterTurn.copy(activeDraftSaved = true)
                                val categoryNames = stateNow.allCategories.associate { it.id to it.name }
                                val accountNames = stateNow.allPaymentAccounts.associate { it.id to it.name }
                                runCatchingCancellable {
                                    review.reconcileAfterConfirmedSources(
                                        repo = repo,
                                        confirmedEntries = booked.savedTransactions.map {
                                            ReconciliationAdapters.fromTransaction(it, categoryNames, accountNames)
                                        },
                                        epoch = booked.epoch
                                    )
                                }
                            }
                            turn.message.copy(
                                sessionId = sid,
                                content = reviewReason.ifBlank { if (booked.savedCount == 1) "已入账，可撤销或编辑" else "暂未入账，请核对草稿" },
                                payloadJson = AiDraftPayloadCodec.encode(decoded.copy(drafts = booked.drafts, reviewReason = reviewReason))
                            )
                        } else if (decoded != null && decoded.drafts.size > 1) {
                            val reason = decoded.reviewReason.ifBlank { "多笔账单需确认后入账" }
                            turn.message.copy(sessionId = sid, content = "共 ${decoded.drafts.size} 笔，待核对。$reason",
                                payloadJson = AiDraftPayloadCodec.encode(decoded.copy(reviewReason = reason)))
                        } else {
                            turn.message.copy(sessionId = sid)
                        }
                    } else {
                        turn.message.copy(sessionId = sid)
                    }
                    repo.insertChatMessage(sessions.applyAppAction(repo, messageToInsert))
                }
                if (repo.currentLedgerEpoch() == ledgerEpoch) {
                    sessions.finishTurn(sid, ledgerEpoch, turn, stateAfterTurn)
                }
                val viewingOtherSession = sessions.activeSessionId.value != sid
                val noticeBody = when {
                    bookedCount > 0 -> "已处理并自动入账 $bookedCount 笔，点击查看"
                    turn.pendingHarnessConfirmation != null -> "有一项整理操作待你确认，点击查看"
                    turn.message.payloadType == ChatPayloadType.ANALYSIS_REPORT -> "账单复盘已生成，点击查看"
                    else -> "回复已就绪，点击回到对话查看"
                }
                if (viewingOtherSession && AiChatTaskManager.isAppInForeground()) {
                    runtime.showUndoToast("后台对话已完成：$noticeBody", actionLabel = "查看") {
                        sessions.selectChatSession(sid)
                    }
                }
                TaskCompletionNotice(
                    title = "清欢智记已完成",
                    body = noticeBody,
                    markUnreadIfNotViewing = viewingOtherSession
                )
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                val sid = createdOrBoundSessionId
                val repo = boundRepo
                val reason = err.message?.takeIf { it.isNotBlank() } ?: "未知错误"
                if (sid != null && repo != null) {
                    runCatchingCancellable {
                        if (repo.getChatSession(sid) != null) {
                            repo.insertChatMessage(
                                AiChatMessageEntity(
                                    sessionId = sid,
                                    role = ChatRole.ASSISTANT,
                                    content = "AI 请求失败：$reason。本次未改动账本，请重试。",
                                    payloadType = ChatPayloadType.TEXT,
                                    payloadJson = AiMessageCodec.encodeTextMeta(
                                        AiTextMessagePayload(retrySuggested = true, localOnly = !allowNetwork)
                                    )
                                )
                            )
                        }
                    }
                }
                if (generation == sessions.chatComposerGeneration.value &&
                    statement == null &&
                    pickedImageUri == null &&
                    text.isNotBlank()
                ) {
                    sessions.restoredAiInputText.value = text
                }
                runtime.showToast("AI 请求失败：$reason")
                TaskCompletionNotice(
                    title = "清欢智记处理中断",
                    body = "请求未完成，点击回到应用重试",
                    markUnreadIfNotViewing = handle.currentSessionId() != sessions.activeSessionId.value
                )
            }
        }
        if (!started) {
            runtime.showToast("当前对话正在处理中，请稍候")
        }
    }

    private enum class DraftUpdateOutcome { APPLIED, ALREADY_SAVED, CANCELLED, MISSING }

    /** 把对话修正原地写回同一草稿卡片（同一 draftId，推进 revision，不新增草稿/账单）。 */
    private suspend fun applyConversationDraftUpdate(
        repo: BookkeepingRepository,
        sessionId: Long,
        update: AiDraftUpdate
    ): DraftUpdateOutcome {
        val messages = repo.getMessagesForSession(sessionId)
        val target = messages.lastOrNull { msg ->
            msg.role == ChatRole.ASSISTANT &&
                msg.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS &&
                AiDraftPayloadCodec.containsDraft(msg.payloadJson, update.draftId)
        } ?: return DraftUpdateOutcome.MISSING
        val payload = AiDraftPayloadCodec.decode(target.payloadJson)
            ?: return DraftUpdateOutcome.MISSING
        val existing = payload.drafts.firstOrNull { it.draftId == update.draftId } ?: return DraftUpdateOutcome.MISSING
        if (existing.saved) return DraftUpdateOutcome.ALREADY_SAVED
        if (existing.cancelled) return DraftUpdateOutcome.CANCELLED
        val updatedDraft = update.draft.copy(
            draftId = existing.draftId,
            revision = existing.revision + 1,
            saved = existing.saved,
            cancelled = existing.cancelled,
            savedTransactionId = existing.savedTransactionId,
            savedTxSignature = existing.savedTxSignature,
            savedLedgerEpoch = existing.savedLedgerEpoch,
            savedStableUid = existing.savedStableUid
        )
        val updatedPayload = payload.copy(
            drafts = payload.drafts.map { if (it.draftId == updatedDraft.draftId) updatedDraft else it }
        )
        repo.updateChatMessage(target.copy(payloadJson = AiDraftPayloadCodec.encode(updatedPayload)))
        return DraftUpdateOutcome.APPLIED
    }

    /** 把已取消的草稿卡片标记为失效（不删除历史记录，保留只读展示）。 */
    private suspend fun applyConversationDraftCancelled(
        repo: BookkeepingRepository,
        sessionId: Long,
        draftId: String
    ): Boolean {
        val messages = repo.getMessagesForSession(sessionId)
        val target = messages.lastOrNull { msg ->
            msg.role == ChatRole.ASSISTANT &&
                msg.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS &&
                AiDraftPayloadCodec.containsDraft(msg.payloadJson, draftId)
        } ?: return false
        val payload = AiDraftPayloadCodec.decode(target.payloadJson)
            ?: return false
        val existing = payload.drafts.firstOrNull { it.draftId == draftId } ?: return false
        if (existing.saved) return false
        val updatedDraft = existing.copy(cancelled = true, revision = existing.revision + 1)
        val updatedPayload = payload.copy(
            drafts = payload.drafts.map { if (it.draftId == draftId) updatedDraft else it }
        )
        repo.updateChatMessage(target.copy(payloadJson = AiDraftPayloadCodec.encode(updatedPayload)))
        return true
    }
}

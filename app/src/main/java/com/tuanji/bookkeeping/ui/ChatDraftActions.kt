package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.TurnPlanner
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.ai.DraftBookingService
import com.tuanji.bookkeeping.ai.LocalConversation
import com.tuanji.bookkeeping.ai.categorySuggestion
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.domain.AiAssetDraft
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.BatchEditPlan
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.ui.components.formatAiDraftConfirmToast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** 同一卡片与会话级批量取消共用双向互斥锁，消除草稿确认、撤销、编辑与取消的交错竞态。 */
internal class DraftActionLockRegistry {
    private class SessionLockState(
        var sessionCancelHeld: Boolean = false,
        val activeMessageIds: MutableSet<Long> = mutableSetOf()
    )

    private val guard = Any()
    private val states = HashMap<Long, SessionLockState>()
    private val heldTokens = HashMap<String, Pair<Long, Long?>>()

    private fun messageLockKey(sessionId: Long, messageId: Long): String = "draft_${sessionId}_${messageId}"
    private fun sessionCancelKey(sessionId: Long): String = "cancel_session_${sessionId}"

    fun tryAcquireMessageLock(sessionId: Long, messageId: Long): String? =
        synchronized(guard) {
            val state = states.getOrPut(sessionId) { SessionLockState() }
            if (state.sessionCancelHeld || messageId in state.activeMessageIds) return null
            state.activeMessageIds.add(messageId)
            val key = messageLockKey(sessionId, messageId)
            heldTokens[key] = sessionId to messageId
            key
        }

    fun tryAcquireSessionCancelLock(sessionId: Long): String? =
        synchronized(guard) {
            val state = states.getOrPut(sessionId) { SessionLockState() }
            if (state.sessionCancelHeld || state.activeMessageIds.isNotEmpty()) return null
            state.sessionCancelHeld = true
            val key = sessionCancelKey(sessionId)
            heldTokens[key] = sessionId to null
            key
        }

    fun tryAcquireMessageLocksUnderSession(sessionId: Long, messageIds: List<Long>): List<String>? =
        synchronized(guard) {
            val state = states[sessionId] ?: return null
            if (!state.sessionCancelHeld) return null
            val uniqueIds = messageIds.distinct()
            if (uniqueIds.any { it in state.activeMessageIds }) return null
            uniqueIds.map { msgId ->
                state.activeMessageIds.add(msgId)
                val key = messageLockKey(sessionId, msgId)
                heldTokens[key] = sessionId to msgId
                key
            }
        }

    fun release(vararg keys: String) = release(keys.toList())

    fun release(keys: Collection<String>) = synchronized(guard) {
        keys.forEach { key ->
            val entry = heldTokens.remove(key) ?: return@forEach
            val (sessionId, messageId) = entry
            val state = states[sessionId] ?: return@forEach
            if (messageId == null) {
                state.sessionCancelHeld = false
            } else {
                state.activeMessageIds.remove(messageId)
            }
            if (!state.sessionCancelHeld && state.activeMessageIds.isEmpty()) {
                states.remove(sessionId)
            }
        }
    }
}

internal class ChatDraftActions(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val themePrefs: ThemePreferences,
    private val sessions: ChatSessions,
    private val review: ReviewActions,
    private val memory: MemoryActions
) {
    private val lockRegistry = DraftActionLockRegistry()

    internal fun tryAcquireMessageLock(sessionId: Long, messageId: Long): String? =
        lockRegistry.tryAcquireMessageLock(sessionId, messageId)

    internal fun tryAcquireSessionCancelLock(sessionId: Long): String? =
        lockRegistry.tryAcquireSessionCancelLock(sessionId)

    internal fun tryAcquireMessageLocksUnderSession(sessionId: Long, messageIds: List<Long>): List<String>? =
        lockRegistry.tryAcquireMessageLocksUnderSession(sessionId, messageIds)

    internal fun releaseLocks(vararg keys: String) = lockRegistry.release(*keys)

    internal fun releaseLocks(keys: Collection<String>) = lockRegistry.release(keys)

    /** “这几笔”只针对最近一组。指定笔数时，数量不一致须先澄清。 */
    fun cancelPendingAiDrafts(text: String, sessionId: Long? = sessions.activeSessionId.value) {
        val sid = sessionId ?: return
        val sessionKey = tryAcquireSessionCancelLock(sid) ?: run {
            runtime.showToast("草稿正在处理中，请稍候")
            return
        }
        runtime.scope.launch {
            val acquiredMessageKeys = mutableListOf<String>()
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                val messages = repo.getMessagesForSession(sid)
                val cards = messages.filter { it.role == ChatRole.ASSISTANT && it.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS }
                val count = TurnPlanner.cancellationCount(text)
                val targets = if (count != null || text.contains("这几笔") || text.contains("这些")) cards.takeLast(1) else cards
                val locked = tryAcquireMessageLocksUnderSession(sid, targets.map { it.id })
                if (locked == null) {
                    runtime.showToast("有草稿正在确认入账，请稍后再取消")
                    return@launch
                }
                acquiredMessageKeys += locked
                val userMessage = AiChatMessageEntity(
                    sessionId = sid,
                    role = ChatRole.USER,
                    content = text,
                    payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(localOnly = true)),
                    payloadType = ChatPayloadType.TEXT
                )
                val outcome = repo.cancelDraftsWithMessagesInTransaction(
                    sessionId = sid,
                    targetMessageIds = targets.map { it.id },
                    expectedCount = count,
                    userMessage = userMessage,
                    assistantReplyFactory = { cancelledCount, mismatch ->
                        val reply = when {
                            mismatch -> "最近一组待入账草稿的笔数不一致，请在对应卡片上核对。本次没有取消草稿。"
                            cancelledCount > 0 -> "已取消 $cancelledCount 笔未入账草稿，已入账的账单不受影响。"
                            else -> "当前会话没有可取消的未入账草稿。"
                        }
                        AiChatMessageEntity(
                            sessionId = sid,
                            role = ChatRole.ASSISTANT,
                            content = reply,
                            payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(localOnly = true)),
                            payloadType = ChatPayloadType.TEXT
                        )
                    }
                )
                if (!outcome.inserted) return@launch
                val epoch = repo.currentLedgerEpoch()
                if (outcome.cancelledCount > 0) sessions.contexts.cancelDrafts(sid, epoch)
                val toastText = when {
                    outcome.mismatch -> "最近一组待入账草稿的笔数不一致，请在对应卡片上核对。本次没有取消草稿。"
                    outcome.cancelledCount > 0 -> "已取消 ${outcome.cancelledCount} 笔草稿"
                    else -> "当前会话没有可取消的未入账草稿。"
                }
                runtime.showToast(toastText)
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("取消草稿失败：${err.message ?: "未知错误"}")
            } finally {
                releaseLocks(acquiredMessageKeys + sessionKey)
            }
        }
    }

    /** 卡片上的手工入口只取消当前卡片，避免误伤同一会话里的其他草稿。 */
    fun cancelAiDraftCard(message: AiChatMessageEntity) {
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                val count = repo.cancelDraftCardInTransaction(message)
                if (count > 0) {
                    runtime.showToast("已取消 $count 笔草稿")
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("取消草稿失败：${err.message ?: "未知错误"}")
            } finally {
                releaseLocks(lockKey)
            }
        }
    }

    fun applySnapshotDrafts(message: AiChatMessageEntity, rows: List<com.tuanji.bookkeeping.domain.AiSnapshotDraft>,
                            action: com.tuanji.bookkeeping.domain.SnapshotAction) {
        runtime.runRepoWrite("盘点操作失败") { repo ->
            if (sessions.activeSessionId.value == message.sessionId) repo.applySnapshotDrafts(message, rows, action)
        }
    }

    fun confirmAiAssetDraft(message: AiChatMessageEntity, draft: AiAssetDraft) {
        if (draft.saved || draft.cancelled || draft.amountCents <= 0L) return
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return
        runtime.scope.launch {
            try {
                if (sessions.activeSessionId.value != message.sessionId) return@launch
                val repo = runtime.awaitRepo() ?: return@launch
                val latestMsg = uiState.value.activeChatMessages.firstOrNull { it.id == message.id } ?: message
                val payload = AiDraftPayloadCodec.decode(latestMsg.payloadJson) ?: return@launch
                val current = payload.assetDraft?.takeIf { it.draftId == draft.draftId } ?: return@launch
                if (current.saved || current.cancelled) return@launch

                val isSub = current.itemType == "SUBSCRIPTION"
                val purchaseMillis = FormatUtils.parseIsoDateTime(current.startDateIso, "")
                val stateNow = uiState.value
                val matchedCat = stateNow.categories.firstOrNull {
                    it.rootType == RootType.EXPENSE && it.name.equals(current.categoryLabel, ignoreCase = true)
                }
                val itemColor = matchedCat?.colorHex
                    ?: stateNow.categories.firstOrNull { it.rootType == RootType.EXPENSE }?.colorHex
                    ?: 0L
                val entity = AmortizationItemEntity(
                    name = current.name.trim(),
                    itemType = if (isSub) AmortizationItemType.SUBSCRIPTION else AmortizationItemType.DURABLE_ASSET,
                    categoryLabel = current.categoryLabel.ifBlank { if (isSub) "AI工具" else "数码产品" },
                    iconKey = if (isSub) "sub_ai" else "shop_digital",
                    colorHex = itemColor,
                    purchasePriceCents = current.amountCents,
                    purchaseDateMillis = purchaseMillis,
                    cycleDays = current.cycleDays.coerceAtLeast(1),
                    billingCycleLabel = current.billingCycleLabel.ifBlank { if (isSub) "按月" else "预期 3 年" },
                    autoRenew = current.autoRenew,
                    status = AmortizationStatus.ACTIVE,
                    note = current.note.trim(),
                    accountLabel = if (isSub) current.accountLabel.trim() else ""
                )
                val matchedAcc = current.paymentAccountName.takeIf { it.isNotBlank() }?.let { accName ->
                    stateNow.paymentAccounts.firstOrNull { it.name == accName }
                }
                val defaultLedger = stateNow.ledgers.firstOrNull { it.isDefault } ?: stateNow.ledgers.firstOrNull()
                repo.confirmAssetDraftInTransaction(
                    message = latestMsg,
                    draftId = current.draftId,
                    entity = entity,
                    transactionDraftFactory = { savedItemId ->
                        if (!isSub && current.alsoRecordTransaction) {
                            TransactionDraft(
                                draftId = DraftId.random(),
                                source = DraftSource.AI_TEXT,
                                status = DraftStatus.CONFIRMED,
                                occurredAt = TransactionDraftFactory.dateOnlyOf(purchaseMillis),
                                amountCents = FieldEvidence(current.amountCents, EvidenceSource.USER_EXPLICIT),
                                rootType = FieldEvidence(DraftRootType.EXPENSE, EvidenceSource.USER_EXPLICIT),
                                direction = FieldEvidence(Direction.EXPENSE, EvidenceSource.USER_EXPLICIT),
                                category = FieldEvidence(
                                    matchedCat?.let { CategoryAssignment.Resolved(it.id) }
                                        ?: CategoryAssignment.Pending(DraftRootType.EXPENSE),
                                    EvidenceSource.USER_EXPLICIT
                                ),
                                ledgerIds = FieldEvidence(listOfNotNull(defaultLedger?.id), EvidenceSource.USER_EXPLICIT),
                                merchant = FieldEvidence(current.name.trim(), EvidenceSource.USER_EXPLICIT),
                                paymentAccountId = FieldEvidence(matchedAcc?.id, EvidenceSource.USER_EXPLICIT),
                                note = current.note.trim(),
                                amortizationItemId = savedItemId,
                                createdByAi = true,
                                sourceDraftId = "asset_draft:${latestMsg.id}:${current.draftId}"
                            )
                        } else null
                    }
                )
                runtime.showToast(if (isSub) "已记入订阅列表 ✅" else "已记入物品并关联支出 ✅")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("记入失败：${err.message ?: "未知错误"}")
            } finally {
                releaseLocks(lockKey)
            }
        }
    }

    fun cancelAiAssetDraft(message: AiChatMessageEntity, draft: AiAssetDraft) {
        if (draft.saved || draft.cancelled) return
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                if (repo.cancelAssetDraftInTransaction(message, draft.draftId)) {
                    runtime.showToast("已取消草稿")
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("取消草稿失败：${err.message ?: "未知错误"}")
            } finally {
                releaseLocks(lockKey)
            }
        }
    }

    fun undoAiAssetDraft(message: AiChatMessageEntity, draft: AiAssetDraft) {
        if (!draft.saved) return
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                if (sessions.activeSessionId.value != message.sessionId) return@launch
                runCatchingCancellable {
                    repo.undoAssetDraftInTransaction(message, draft.draftId)
                }.onSuccess {
                    runtime.showToast("已撤销记入")
                }.onFailure { err ->
                    runtime.showToast("撤销失败：${err.message ?: "未知错误"}")
                }
            } finally {
                releaseLocks(lockKey)
            }
        }
    }

    fun confirmAiDraft(message: AiChatMessageEntity, draft: AiTransactionDraft, done: (Boolean) -> Unit) {
        if (draft.cancelled) {
            runtime.showToast("草稿已取消，请重新输入")
            return done(false)
        }
        if (draft.saved || draft.amountYuan <= 0.0) return done(false)
        // 同一消息的“单笔确认”“一键全部入账”“取消”“撤销”共用一把互斥锁，避免并发竞态。
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return done(false)
        runtime.scope.launch {
            var saved = false
            var boundRepo: com.tuanji.bookkeeping.data.repository.BookkeepingRepository? = null
            var targetDraftId = draft.draftId
            try {
                if (sessions.activeSessionId.value != message.sessionId) return@launch
                val repo = runtime.awaitRepo() ?: return@launch
                boundRepo = repo
                val latestMsg = repo.getMessagesForSession(message.sessionId).firstOrNull { it.id == message.id }
                    ?: uiState.value.activeChatMessages.firstOrNull { it.id == message.id }
                    ?: message
                val currentPayload = AiDraftPayloadCodec.decode(latestMsg.payloadJson)
                val currentDraft = currentPayload?.drafts?.firstOrNull { it.draftId == draft.draftId }
                val latestDraft = draft.forConfirmation(currentDraft)
                targetDraftId = latestDraft.draftId
                // 旧版本请求拒绝覆盖新草稿（T02/A05）
                if (currentDraft != null && latestDraft.revision < currentDraft.revision) {
                    runtime.showToast("草稿已更新，请重新确认")
                    return@launch
                }
                if (latestDraft.saved || latestDraft.cancelled || latestDraft.amountYuan <= 0.0) return@launch
                if (currentDraft != null && (currentDraft.saved || currentDraft.cancelled)) return@launch
                val stateNow = uiState.value
                val catalog = currentDraftCatalog(stateNow)
                val transactionDraft = TransactionDraftFactory.fromAi(latestDraft, catalog)
                val confirmed = repo.confirmChatDraftInTransaction(
                    message = latestMsg,
                    proposedDraft = latestDraft,
                    transactionDraft = transactionDraft,
                    learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
                )
                transactionDraft.paymentAccountId.value?.let {
                    runCatchingCancellable { themePrefs.setLastPaymentAccountId(it) }
                }
                saved = true
                sessions.contexts.markSaved(latestMsg.sessionId, latestDraft.draftId)
                val merged = runCatchingCancellable {
                    review.reconcileAfterConfirmedSources(
                        repo = repo,
                        confirmedEntries = listOf(
                            ReconciliationAdapters.fromTransaction(
                                tx = confirmed.savedTransaction,
                                categoryNames = stateNow.allCategories.associate { it.id to it.name },
                                accountNames = stateNow.allPaymentAccounts.associate { it.id to it.name }
                            )
                        ),
                        epoch = confirmed.epoch
                    )
                }.getOrDefault(0)
                runtime.showToast(if (merged > 0) "已记入账本 ✅，并合并 $merged 条重复候选" else "已记入账本 ✅")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                // 异常时幂等回读：若账单已按 sourceDraftId 落库则同步卡片状态，避免已入账仍可重复确认。
                val recovered = boundRepo?.let { repo ->
                    runCatchingCancellable {
                        repo.reconcileSavedDraftCardIfPersisted(message, targetDraftId)
                    }.getOrNull()
                }
                if (recovered != null) {
                    saved = true
                    sessions.contexts.markSaved(message.sessionId, targetDraftId)
                    runtime.showToast("已记入账本 ✅")
                } else {
                    runtime.showToast("入账失败：${err.message ?: "未知错误"}")
                }
            } finally {
                releaseLocks(lockKey)
                done(saved)
            }
        }
    }

    fun confirmAllAiDrafts(message: AiChatMessageEntity) {
        applyAiBatch(message, null)
    }

    internal fun applyAiBatch(message: AiChatMessageEntity, plan: BatchEditPlan?) {
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                if (sessions.activeSessionId.value != message.sessionId) return@launch
                val latestMsg = repo.checkedBatchMessage(message, plan)
                val currentPayload = AiDraftPayloadCodec.decode(latestMsg.payloadJson) ?: return@launch
                if (plan != null) {
                    sessions.contexts.remove(message.sessionId)
                    if (!plan.confirm) {
                        runtime.showToast("已更新草稿")
                        return@launch
                    }
                }
                val stateNow = uiState.value
                val booked = DraftBookingService.bookBatch(
                    repo = repo,
                    catalog = currentDraftCatalog(stateNow),
                    drafts = currentPayload.drafts,
                    onAccountUsed = { themePrefs.setLastPaymentAccountId(it) }
                )
                if (booked.drafts != currentPayload.drafts) {
                    repo.updateChatMessage(
                        latestMsg.copy(payloadJson = AiDraftPayloadCodec.encode(currentPayload.copy(drafts = booked.drafts)))
                    )
                    booked.drafts.filter { it.saved }.forEach { savedDraft ->
                        sessions.contexts.markSaved(latestMsg.sessionId, savedDraft.draftId)
                    }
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
                formatAiDraftConfirmToast(booked.savedCount, booked.failedCount)?.let { runtime.showToast(it) }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("入账失败：${err.message ?: "未知错误"}")
            } finally {
                releaseLocks(lockKey)
            }
        }
    }

    fun undoAiDraft(message: AiChatMessageEntity, draft: AiTransactionDraft) {
        if (!draft.saved || draft.savedTransactionId == null) return
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                if (sessions.activeSessionId.value != message.sessionId) return@launch
                val pending = repo.undoChatDraft(message, draft)
                sessions.contexts.updateDraft(message.sessionId, draft.draftId) {
                    it.copy(activeDraft = LocalConversation.toDialogueDraft(pending), activeDraftSaved = false)
                }
                runtime.showToast("已撤销该笔入账")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("撤销失败：${err.message ?: "未知错误"}")
            } finally {
                releaseLocks(lockKey)
            }
        }
    }

    fun currentDraftCatalog(state: TuanJiUiState): DraftCatalog = DraftCatalog(
        categories = state.categories,
        ledgers = state.ledgers,
        platforms = state.platforms,
        paymentAccounts = state.paymentAccounts,
        people = state.people
    )

    fun updateAiDraftInMessage(message: AiChatMessageEntity, updatedDraft: AiTransactionDraft, done: (Boolean) -> Unit) {
        val lockKey = tryAcquireMessageLock(message.sessionId, message.id) ?: return done(false)
        runtime.scope.launch {
            var completed = false
            try {
                val repo = runCatchingCancellable { runtime.awaitRepo() }.getOrElse { err ->
                    runtime.showToast("账单更新失败：${err.message ?: "未知错误"}")
                    return@launch
                } ?: run {
                    runtime.showToast("账本尚未就绪，请稍后重试")
                    return@launch
                }
                if (sessions.activeSessionId.value != message.sessionId) return@launch
                val stateNow = uiState.value
                val latestMsg = stateNow.activeChatMessages.firstOrNull { it.id == message.id } ?: message
                val existingDraft = AiDraftPayloadCodec.findDraft(latestMsg.payloadJson, updatedDraft.draftId)
                val reconciledDraft = updatedDraft.reconcileEditedIds(existingDraft)
                val catalog = currentDraftCatalog(stateNow)
                val mirror = runCatchingCancellable { repo.editChatDraft(message, reconciledDraft, catalog) }
                    .getOrElse {
                        runtime.showToast(it.message ?: "账单更新失败")
                        return@launch
                    }
                completed = true
                done(true)
                if (mirror.saved) {
                    runtime.showToast("已更新该笔入账账单")
                    val uid = mirror.savedStableUid
                    if (uid != null && existingDraft?.categoryName != mirror.categoryName && mirror.merchant.isNotBlank()) {
                        val suggestion = runCatchingCancellable {
                            categorySuggestion(
                                uid,
                                repo.getMemorySettings(),
                                repo.getAllMemoryEvidence(),
                                repo.getAllMemoryRules()
                            )
                        }.getOrNull()
                        val category = stateNow.categories.firstOrNull { it.id == suggestion?.targetValue }
                        if (suggestion != null && category != null) {
                            val epoch = repo.currentLedgerEpoch()
                            runtime.showUndoToast("以后把「${mirror.merchant}」记到「${category.name}」吗？", "记住") {
                                runtime.scope.launch {
                                    val stillValid = runCatchingCancellable {
                                        epoch == repo.currentLedgerEpoch() && categorySuggestion(
                                            uid,
                                            repo.getMemorySettings(),
                                            repo.getAllMemoryEvidence(),
                                            repo.getAllMemoryRules()
                                        ) == suggestion
                                    }.getOrDefault(false)
                                    if (stillValid) {
                                        memory.saveMemoryRule(suggestion)
                                    } else {
                                        runtime.showToast("账单或习惯已变化，请重新核对")
                                    }
                                }
                            }
                        }
                    }
                }
                sessions.contexts.updateDraft(message.sessionId, mirror.draftId) {
                    it.copy(
                        activeDraft = LocalConversation.toDialogueDraft(mirror),
                        activeDraftSaved = mirror.saved,
                        awaitingAccountCandidates = emptyList()
                    )
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("账单更新失败：${err.message ?: "未知错误"}")
            } finally {
                releaseLocks(lockKey)
                if (!completed) done(false)
            }
        }
    }
}

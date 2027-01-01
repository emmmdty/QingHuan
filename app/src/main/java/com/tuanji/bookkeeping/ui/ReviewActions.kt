package com.tuanji.bookkeeping.ui

import android.app.Application
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.ReviewDraftStore
import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiDraftUndoGuard
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.CrossSourcePreviewAnnotator
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import com.tuanji.bookkeeping.domain.ReviewDraftUndoGuard
import com.tuanji.bookkeeping.domain.ReviewReconciliationInfo
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

internal class ReviewActions(
    private val runtime: LedgerRuntime,
    private val uiState: StateFlow<TuanJiUiState>,
    private val appContext: Application,
    private val themePrefs: ThemePreferences
) {
    private val reviewDraftStore by lazy { ReviewDraftStore.getInstance(appContext) }
    val drafts = flow<List<ReviewDraft>> { emitAll(reviewDraftStore.drafts) }.flowOn(Dispatchers.IO)

    private val confirmingDraftKeys = ConcurrentHashMap.newKeySet<String>()

    private fun sourceLabel(entry: ReconciliationEntry): String = when {
        entry.confirmed -> "账本"
        entry.source == DraftSource.NOTIFICATION -> "通知"
        entry.source == DraftSource.ACCESSIBILITY -> "无障碍自动记账"
        entry.source == DraftSource.CSV -> "CSV"
        entry.source == DraftSource.AI_TEXT || entry.source == DraftSource.AI_VOICE || entry.source == DraftSource.AI_IMAGE -> "AI 草稿"
        entry.source == DraftSource.MANUAL -> "手动记账"
        else -> "其他来源"
    }

    private data class OpenAiDraftCandidate(
        val message: AiChatMessageEntity,
        val draft: AiTransactionDraft,
        val entry: ReconciliationEntry
    )

    private suspend fun openAiDraftCandidates(repo: BookkeepingRepository): List<OpenAiDraftCandidate> {
        val messages = runCatchingCancellable { repo.getAllDraftPayloadMessages() }.getOrDefault(emptyList())
        return messages.flatMap { msg ->
            val payload = AiDraftPayloadCodec.decode(msg.payloadJson) ?: return@flatMap emptyList()
            payload.drafts.mapNotNull { draft ->
                if (draft.saved || draft.cancelled || draft.amountYuan <= 0.0 || !draft.amountYuan.isFinite()) {
                    return@mapNotNull null
                }
                val entry = ReconciliationAdapters.fromAiDraft(draft) ?: return@mapNotNull null
                OpenAiDraftCandidate(msg, draft, entry)
            }
        }
    }

    /** 待核对面板的对账展示信息：只在界面请求时计算，不自动改写任何草稿。 */
    suspend fun loadReviewReconciliation(drafts: List<ReviewDraft>): Map<String, ReviewReconciliationInfo> {
        val pending = drafts.filter { it.status == ReviewDraftStatus.PENDING }
        if (pending.isEmpty()) return emptyMap()
        val repo = runtime.awaitRepo() ?: return emptyMap()
        return runCatchingCancellable {
            val state = uiState.value
            val minTime = pending.minOf { it.occurredAtMillis } - 2L * 86_400_000L
            val maxTime = pending.maxOf { it.occurredAtMillis } + 2L * 86_400_000L
            val categoryNames = state.allCategories.associate { it.id to it.name }
            val accountNames = state.allPaymentAccounts.associate { it.id to it.name }
            val pendingEntries = pending.map { ReconciliationAdapters.fromReviewDraft(it) }
            val aiEntries = openAiDraftCandidates(repo).map { it.entry }
            val ledgerEntries = runCatchingCancellable { repo.getEntitiesInRange(minTime, maxTime) }
                .getOrDefault(emptyList())
                .map { ReconciliationAdapters.fromTransaction(it, categoryNames, accountNames) }
            val result = CrossSourceReconciler.reconcile(
                pendingEntries + aiEntries + ledgerEntries,
                zoneId = java.time.ZoneId.systemDefault().id
            )
            val info = mutableMapOf<String, ReviewReconciliationInfo>()
            for (draft in pending) {
                val key = "review:${draft.id}"
                val match = result.matchFor(key) ?: continue
                val others = match.entries.filter { it.key != key }
                if (others.isEmpty()) continue
                info[draft.id] = ReviewReconciliationInfo(
                    duplicateKeys = others.map { it.key },
                    duplicateSources = others.map { sourceLabel(it) }.distinct(),
                    hasConfirmedDuplicate = others.any { it.confirmed },
                    confidence = match.confidence,
                    exact = match.exact,
                    reason = match.reason,
                    conflicts = match.conflicts.map { it.message }
                )
            }
            info
        }.getOrDefault(emptyMap())
    }

    suspend fun annotateImports(
        repo: BookkeepingRepository,
        marked: List<ImportedBillPreview>,
        snap: TuanJiUiState
    ): List<ImportedBillPreview> {
        val previewEntries = marked.mapIndexed { index, preview ->
            ReconciliationAdapters.fromPreview(preview, index)
        }
        val windowStart = marked.minOf { it.occurredAtMillis } - 2L * 86_400_000L
        val windowEnd = marked.maxOf { it.occurredAtMillis } + 2L * 86_400_000L
        val categoryNames = snap.allCategories.associate { it.id to it.name }
        val accountNames = snap.allPaymentAccounts.associate { it.id to it.name }
        val pendingEntries = reviewDraftStore.snapshot()
            .filter { it.status == ReviewDraftStatus.PENDING }
            .map { ReconciliationAdapters.fromReviewDraft(it) }
        val aiEntries = openAiDraftCandidates(repo).map { it.entry }
        val ledgerEntries = runCatchingCancellable { repo.getEntitiesInRange(windowStart, windowEnd) }
            .getOrDefault(emptyList())
            .map { ReconciliationAdapters.fromTransaction(it, categoryNames, accountNames) }
        val result = withContext(Dispatchers.Default) {
            CrossSourceReconciler.reconcile(
                entries = previewEntries + pendingEntries + aiEntries + ledgerEntries,
                zoneId = java.time.ZoneId.systemDefault().id
            )
        }
        return CrossSourcePreviewAnnotator.annotate(marked, previewEntries, result, ::sourceLabel)
    }

    /**
     * 一处来源确认入账后，把其它待核对草稿/AI 草稿中完全匹配的重复候选标记为已合并，
     * 只处理高置信精确匹配；仅日期或低置信候选仍留给用户逐项核对。
     */
    suspend fun reconcileAfterConfirmedSources(
        repo: BookkeepingRepository,
        confirmedEntries: List<ReconciliationEntry>,
        epoch: Long
    ): Int {
        if (confirmedEntries.isEmpty()) return 0
        val pending = reviewDraftStore.snapshot().filter { it.status == ReviewDraftStatus.PENDING }
        val aiCandidates = openAiDraftCandidates(repo)
        if (pending.isEmpty() && aiCandidates.isEmpty()) return 0
        val result = CrossSourceReconciler.reconcile(
            confirmedEntries + pending.map { ReconciliationAdapters.fromReviewDraft(it) } + aiCandidates.map { it.entry },
            zoneId = java.time.ZoneId.systemDefault().id
        )
        val confirmedKeys = confirmedEntries.map { it.key }.toSet()
        var merged = 0
        for (draft in pending) {
            val match = result.matchFor("review:${draft.id}") ?: continue
            val confirmedMatches = match.entries.filter { it.key in confirmedKeys }
            if (confirmedMatches.isEmpty() || !match.exact) continue
            reviewDraftStore.markIgnored(draft.id, confirmedMatches.map { it.key })
            merged++
        }
        val updatedMessages = LinkedHashMap<Long, AiChatMessageEntity>()
        for (candidate in aiCandidates) {
            val match = result.matchFor("ai:${candidate.draft.draftId}") ?: continue
            if (!match.exact || match.entries.none { it.key in confirmedKeys }) continue
            val payload = AiDraftPayloadCodec.decode(candidate.message.payloadJson) ?: continue
            var changed = false
            val updatedDrafts = payload.drafts.map { draft ->
                if (draft.draftId == candidate.draft.draftId && !draft.saved && !draft.cancelled) {
                    changed = true
                    draft.copy(
                        saved = true,
                        savedTransactionId = null,
                        savedTxSignature = null,
                        savedLedgerEpoch = epoch,
                        savedStableUid = null
                    )
                } else draft
            }
            if (changed) {
                updatedMessages[candidate.message.id] = candidate.message.copy(
                    payloadJson = AiDraftPayloadCodec.encode(AiDraftPayload(updatedDrafts))
                )
                merged++
            }
        }
        updatedMessages.values.forEach { repo.updateChatMessage(it) }
        return merged
    }

    private fun reviewDraftToConfirmedEntry(
        draft: ReviewDraft,
        categoryName: String,
        accountName: String
    ): ReconciliationEntry = ReconciliationEntry(
        key = "review:${draft.id}",
        source = draft.source,
        sourceRef = draft.orderRef ?: CrossSourceReconciler.extractOrderRef(draft.note),
        occurredAtMillis = draft.occurredAtMillis,
        hasExplicitTime = draft.hasExplicitTime,
        amountCents = draft.amountCents,
        direction = draft.direction,
        merchant = draft.merchant,
        categoryKey = categoryName,
        accountKey = accountName,
        note = draft.note,
        confirmed = true
    )

    fun updateReviewDraft(updated: ReviewDraft) {
        runtime.scope.launch {
            val old = reviewDraftStore.snapshot().firstOrNull { it.id == updated.id } ?: return@launch
            val remainingLow = old.lowConfidenceFields.filter { field ->
                when (field) {
                    "amount" -> old.amountCents == updated.amountCents
                    "merchant" -> old.merchant == updated.merchant
                    "date" -> old.occurredAtMillis == updated.occurredAtMillis
                    "category" -> old.categoryName == updated.categoryName
                    else -> true
                }
            }
            val cleaned = updated.copy(
                categoryCorrected = updated.categoryId != null && (old.categoryCorrected || updated.categoryId != old.categoryId),
                lowConfidenceFields = remainingLow,
                confidence = if (old.lowConfidenceFields.isNotEmpty() && remainingLow.isEmpty()) {
                    maxOf(updated.confidence, 0.95f)
                } else updated.confidence,
                mergedSourceKeys = old.mergedSourceKeys,
                createdAtMillis = old.createdAtMillis
            )
            reviewDraftStore.upsert(cleaned)
            runtime.showToast("待核对草稿已更新")
        }
    }

    fun confirmReviewDraft(draft: ReviewDraft) {
        val lockKey = "review_${draft.id}"
        if (!confirmingDraftKeys.add(lockKey)) return
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                val latest = reviewDraftStore.snapshot().firstOrNull { it.id == draft.id } ?: return@launch
                if (latest.status != ReviewDraftStatus.PENDING) {
                    runtime.showToast("该草稿已处理，请刷新后再试")
                    return@launch
                }
                if (latest.amountCents <= 0L) {
                    runtime.showToast("金额必须大于 0")
                    return@launch
                }
                val state = uiState.value
                val catalog = DraftCatalog(
                    categories = state.allCategories,
                    ledgers = state.ledgers,
                    platforms = state.platforms,
                    paymentAccounts = state.paymentAccounts,
                    people = state.people
                )
                val transactionDraft = TransactionDraftFactory.fromReview(latest, catalog)
                val (txId, duplicate) = repo.saveConfirmedReviewDraft(
                    draft = transactionDraft,
                    orderRef = latest.orderRef,
                    learning = latest.confirmationLearning()
                )
                if (duplicate) {
                    reviewDraftStore.markIgnored(latest.id, listOf("tx:$txId"))
                    QuickBookkeepingWidgetProvider.requestRefresh(appContext)
                    runtime.showToast("账本已有同单记录，已合并重复候选")
                    return@launch
                }
                transactionDraft.paymentAccountId.value?.let { themePrefs.setLastPaymentAccountId(it) }
                val saved = repo.getTransactionById(txId) ?: return@launch
                val epoch = repo.currentLedgerEpoch()
                reviewDraftStore.markConfirmed(
                    id = latest.id,
                    transactionId = saved.id,
                    txSignature = AiDraftUndoGuard.signature(saved, repo.getLedgerIdsForTransaction(saved.id)),
                    ledgerEpoch = epoch,
                    stableUid = saved.stableId
                )
                val categoryName = state.allCategories.firstOrNull { it.id == saved.categoryId }?.name
                    ?: PendingCategories.NAME
                val accountName = saved.paymentAccountId
                    ?.let { id -> state.allPaymentAccounts.firstOrNull { it.id == id }?.name }
                    ?: latest.paymentAccountName
                val confirmedEntry = reviewDraftToConfirmedEntry(latest, categoryName, accountName)
                val merged = runCatchingCancellable {
                    reconcileAfterConfirmedSources(
                        repo = repo,
                        confirmedEntries = listOf(confirmedEntry),
                        epoch = epoch
                    )
                }.getOrDefault(0)
                QuickBookkeepingWidgetProvider.requestRefresh(appContext)
                runtime.showToast(if (merged > 0) "已记入账本 ✅，并合并 $merged 条重复候选" else "已记入账本 ✅")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("入账失败：${err.message ?: "未知错误"}")
            } finally {
                confirmingDraftKeys.remove(lockKey)
            }
        }
    }

    fun ignoreReviewDraft(draft: ReviewDraft) {
        runtime.scope.launch {
            reviewDraftStore.markIgnored(draft.id)
            runtime.showToast("已忽略该待核对草稿")
        }
    }

    fun undoConfirmedReviewDraft(draft: ReviewDraft) {
        runtime.scope.launch {
            try {
                val repo = runtime.awaitRepo() ?: return@launch
                val targetTx = draft.savedTransactionId?.let { repo.getTransactionById(it) }
                val targetLedgers = targetTx?.let { repo.getLedgerIdsForTransaction(it.id) }.orEmpty()
                when (val check = ReviewDraftUndoGuard.check(draft, targetTx, repo.currentLedgerEpoch(), targetLedgers)) {
                    is AiDraftUndoGuard.UndoCheck.Rejected -> {
                        runtime.showToast("无法撤销：${check.reason}")
                        return@launch
                    }
                    AiDraftUndoGuard.UndoCheck.Allowed -> Unit
                }
                repo.deleteTransaction(targetTx!!)
                reviewDraftStore.markIgnored(draft.id, listOf("undo"))
                runtime.showToast("已撤销入账，账单已移入回收站")
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                runtime.showToast("撤销失败：${err.message ?: "未知错误"}")
            }
        }
    }
}

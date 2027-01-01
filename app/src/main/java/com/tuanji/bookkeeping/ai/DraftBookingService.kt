package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiDraftUndoGuard
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.runCatchingCancellable

internal data class SingleDraftBookResult(
    val bookedDraft: AiTransactionDraft,
    val savedTransaction: TransactionEntity?,
    val epoch: Long,
    val checkReceiptDuplicate: Boolean = false
) {
    val succeeded: Boolean get() = savedTransaction != null
}

internal data class BatchDraftBookResult(
    val drafts: List<AiTransactionDraft>,
    val savedTransactions: List<TransactionEntity>,
    val savedCount: Int,
    val failedCount: Int,
    val checkReceiptDuplicate: Boolean,
    val epoch: Long
)

/**
 * 统一 AI 草稿入账服务：收敛自动入账、单笔确认与批量确认三条链路中共用的
 * 「草稿转统一模型 → 落库 → 算撤销签名 → 回写已入账元数据」逻辑，避免重复与漂移。
 */
internal object DraftBookingService {

    const val DUPLICATE_RECEIPT_REVIEW_REASON =
        "当天已有相似记录。标为疑似重复的账单尚未入账，若是另一笔消费，可单独确认。"

    suspend fun bookSingle(
        repo: BookkeepingRepository,
        catalog: DraftCatalog,
        draft: AiTransactionDraft,
        autoReceipt: Boolean = false,
        autoText: Boolean = false,
        epoch: Long = repo.currentLedgerEpoch(),
        onAccountUsed: suspend (Long) -> Unit = {}
    ): SingleDraftBookResult {
        val transactionDraft = TransactionDraftFactory.fromAi(draft, catalog)
        // 模型生成/解析的草稿确认不投票，避免自动回填污染本地偏好。
        val learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
        val txId = if (autoReceipt || autoText) {
            repo.saveReceiptUnlessPossibleDuplicate(transactionDraft, learning, textInput = autoText)
                ?: return SingleDraftBookResult(
                    bookedDraft = draft,
                    savedTransaction = null,
                    epoch = epoch,
                    checkReceiptDuplicate = true
                )
        } else {
            repo.saveDraft(transactionDraft, learning)
        }
        transactionDraft.paymentAccountId.value?.let { onAccountUsed(it) }
        // 读回落库后的完整实体（含 createdAtMillis 等），作为撤销核对签名。
        val savedTx = repo.getTransactionById(txId)
            ?: return SingleDraftBookResult(
                bookedDraft = draft,
                savedTransaction = null,
                epoch = epoch
            )
        val signature = AiDraftUndoGuard.signature(
            savedTx,
            repo.getLedgerIdsForTransaction(savedTx.id)
        )
        val bookedDraft = draft.copy(
            bookingIssue = "",
            saved = true,
            savedTransactionId = savedTx.id,
            savedTxSignature = signature,
            savedLedgerEpoch = epoch,
            savedStableUid = savedTx.stableId
        )
        return SingleDraftBookResult(
            bookedDraft = bookedDraft,
            savedTransaction = savedTx,
            epoch = epoch
        )
    }

    suspend fun bookBatch(
        repo: BookkeepingRepository,
        catalog: DraftCatalog,
        drafts: List<AiTransactionDraft>,
        autoReceipt: Boolean = false,
        autoText: Boolean = false,
        onAccountUsed: suspend (Long) -> Unit = {}
    ): BatchDraftBookResult {
        val epoch = repo.currentLedgerEpoch()
        val savedTxs = mutableListOf<TransactionEntity>()
        var savedCount = 0
        var failedCount = 0
        var checkReceiptDuplicate = false
        val updatedDrafts = drafts.map { draft ->
            if (draft.saved || draft.cancelled || draft.amountYuan <= 0.0) {
                draft
            } else {
                val single = runCatchingCancellable {
                    bookSingle(
                        repo = repo,
                        catalog = catalog,
                        draft = draft,
                        autoReceipt = autoReceipt,
                        autoText = autoText,
                        epoch = epoch,
                        onAccountUsed = onAccountUsed
                    )
                }.getOrNull()
                if (single?.checkReceiptDuplicate == true) {
                    checkReceiptDuplicate = true
                }
                val savedTx = single?.savedTransaction
                if (savedTx != null) {
                    savedCount++
                    savedTxs.add(savedTx)
                    single.bookedDraft
                } else {
                    failedCount++
                    draft.copy(bookingIssue = if (single?.checkReceiptDuplicate == true) "疑似重复" else "入账失败")
                }
            }
        }
        return BatchDraftBookResult(
            drafts = updatedDrafts,
            savedTransactions = savedTxs,
            savedCount = savedCount,
            failedCount = failedCount,
            checkReceiptDuplicate = checkReceiptDuplicate,
            epoch = epoch
        )
    }
}

package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.ai.AiDraftUndoGuard
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity

/** 待核对草稿确认入账后的撤销身份核对（与 AI 草稿同一套稳定标识/签名/纪元规则）。 */
object ReviewDraftUndoGuard {
    fun check(
        draft: ReviewDraft,
        tx: TransactionEntity?,
        currentLedgerEpoch: Long,
        ledgerIds: List<Long> = emptyList()
    ): AiDraftUndoGuard.UndoCheck {
        val expected = draft.savedTxSignature
            ?: return AiDraftUndoGuard.UndoCheck.Rejected("缺少交易身份记录，请到账单页核对后再删除")
        val savedEpoch = draft.savedLedgerEpoch
            ?: return AiDraftUndoGuard.UndoCheck.Rejected("缺少账本纪元记录，请到账单页核对后再删除")
        if (savedEpoch != currentLedgerEpoch) {
            return AiDraftUndoGuard.UndoCheck.Rejected("恢复备份后旧关联已失效，请到账单页核对")
        }
        val expectedStable = draft.savedStableUid
            ?: return AiDraftUndoGuard.UndoCheck.Rejected("缺少稳定标识，请到账单页核对后再删除")
        if (tx == null) return AiDraftUndoGuard.UndoCheck.Rejected("对应账单已不存在，请到账单页核对")
        if (tx.stableId.isBlank() || tx.stableId != expectedStable) {
            return AiDraftUndoGuard.UndoCheck.Rejected("账单稳定标识不一致，请到账单页核对")
        }
        if (tx.deletedAtMillis != null) {
            return AiDraftUndoGuard.UndoCheck.Rejected("对应账单已在回收站中，请到账单页核对")
        }
        if (tx.sourceDraftId != draft.id) {
            return AiDraftUndoGuard.UndoCheck.Rejected("来源草稿关联不一致，请到账单页核对")
        }
        if (!AiDraftUndoGuard.matches(tx, expected, ledgerIds)) {
            return AiDraftUndoGuard.UndoCheck.Rejected("账单内容已变更或恢复备份后身份不一致，请到账单页核对")
        }
        return AiDraftUndoGuard.UndoCheck.Allowed
    }
}

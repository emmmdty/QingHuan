package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.core.model.Sha256
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity

/**
 * AI 草稿撤销前的身份核对（纯逻辑，T02）：
 * 恢复备份或同 ID 复用时，自增 ID 不能证明还是原来那笔交易。
 * 旧消息没有签名时一律拒绝直接删除，交由用户在账单页核对。
 */
object AiDraftUndoGuard {

    fun signature(tx: TransactionEntity, ledgerIds: List<Long> = emptyList()): String {
        val payload = listOf(
            "v2",
            tx.id.toString(),
            tx.stableId,
            tx.sourceDraftId ?: "",
            tx.rootType.name,
            tx.amountCents.toString(),
            tx.categoryId.toString(),
            tx.occurredAtMillis.toString(),
            tx.createdAtMillis.toString(),
            tx.merchant,
            tx.platformId?.toString() ?: "",
            tx.paymentAccountId?.toString() ?: "",
            tx.personId?.toString() ?: "",
            tx.transferAccountId?.toString() ?: "",
            tx.mood,
            tx.amortizationItemId?.toString() ?: "",
            tx.note,
            tx.offsetTargetId?.toString() ?: "",
            tx.offsetKind?.name ?: "",
            tx.eventId?.toString() ?: "",
            tx.eventItemId?.toString() ?: "",
            tx.eventPaymentId?.toString() ?: "",
            ledgerIds.sorted().joinToString(",")
        ).joinToString("\u001F")
        return Sha256.hex(payload)
    }

    /** 兼容升级前保存的旧签名（仅覆盖原字段）；新草稿一律写入带版本前缀的完整签名。 */
    private fun legacySignature(tx: TransactionEntity): String {
        val payload = listOf(
            tx.id.toString(),
            tx.stableId,
            tx.sourceDraftId ?: "",
            tx.rootType.name,
            tx.amountCents.toString(),
            tx.occurredAtMillis.toString(),
            tx.createdAtMillis.toString(),
            tx.merchant,
            tx.note,
            tx.offsetTargetId?.toString() ?: ""
        ).joinToString("\u001F")
        return Sha256.hex(payload)
    }

    fun matches(tx: TransactionEntity, expected: String, ledgerIds: List<Long> = emptyList()): Boolean =
        expected == signature(tx, ledgerIds) || expected == legacySignature(tx)

    sealed interface UndoCheck {
        data object Allowed : UndoCheck
        data class Rejected(val reason: String) : UndoCheck
    }

    fun check(
        draft: AiTransactionDraft,
        tx: TransactionEntity?,
        currentLedgerEpoch: Long = 0L,
        ledgerIds: List<Long> = emptyList()
    ): UndoCheck {
        val expected = draft.savedTxSignature
            ?: return UndoCheck.Rejected("旧对话缺少交易身份记录，请到账单页核对后再删除")
        val savedEpoch = draft.savedLedgerEpoch
            ?: return UndoCheck.Rejected("旧对话缺少账本纪元记录，请到账单页核对后再删除")
        if (savedEpoch != currentLedgerEpoch) {
            return UndoCheck.Rejected("恢复备份后旧关联已失效，请到账单页核对")
        }
        val expectedStable = draft.savedStableUid
            ?: return UndoCheck.Rejected("旧对话缺少稳定标识，请到账单页核对后再删除")
        if (tx == null) {
            return UndoCheck.Rejected("对应账单已不存在，请到账单页核对")
        }
        if (tx.stableId.isBlank() || tx.stableId != expectedStable) {
            return UndoCheck.Rejected("账单稳定标识不一致或恢复备份后已变更，请到账单页核对")
        }
        if (tx.deletedAtMillis != null) {
            return UndoCheck.Rejected("对应账单已在回收站中，请到账单页核对")
        }
        if (!matches(tx, expected, ledgerIds)) {
            return UndoCheck.Rejected("账单内容已变更或恢复备份后身份不一致，请到账单页核对")
        }
        return UndoCheck.Allowed
    }
}

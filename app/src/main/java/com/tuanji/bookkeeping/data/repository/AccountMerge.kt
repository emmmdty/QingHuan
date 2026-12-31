package com.tuanji.bookkeeping.data.repository

import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import java.security.MessageDigest

internal fun TransactionEntity.collapsesTransfer(sources: List<Long>, target: Long): Boolean {
    val from = paymentAccountId ?: return false
    val to = transferAccountId ?: return false
    return (from == target || from in sources) && (to == target || to in sources)
}

/** 确认只适用于用户看到的账户与同一批流水。 */
internal fun mergeFingerprint(accounts: List<PaymentAccountEntity>, rows: List<TransactionEntity>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    accounts.sortedBy { it.id }.forEach { digest.update(it.toString().toByteArray()) }
    rows.sortedBy { it.id }.forEach { digest.update(it.toString().toByteArray()) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

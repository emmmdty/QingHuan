package com.tuanji.bookkeeping.domain

enum class BackupReminderReason {
    NEVER_BACKED_UP,
    STALE_DAYS,
    NEW_TRANSACTIONS
}

data class BackupReminderState(
    val due: Boolean,
    val reason: BackupReminderReason? = null,
    val daysSinceBackup: Long? = null,
    val newTransactions: Int = 0
)

/**
 * A17 轻量备份提醒：超过 14 天或自上次备份后新增至少 30 笔时提示；
 * 没有账单时不打扰，不自动上传、不阻塞记账。
 */
object BackupReminderPolicy {
    const val STALE_DAYS = 14L
    const val NEW_TRANSACTION_THRESHOLD = 30
    private const val DAY_MILLIS = 86_400_000L

    fun evaluate(
        nowMillis: Long,
        lastBackupAtMillis: Long?,
        currentTransactionCount: Int,
        lastBackupTransactionCount: Int?
    ): BackupReminderState {
        if (currentTransactionCount <= 0) return BackupReminderState(due = false)
        if (lastBackupAtMillis == null) {
            return BackupReminderState(due = true, reason = BackupReminderReason.NEVER_BACKED_UP)
        }
        val elapsed = (nowMillis - lastBackupAtMillis).coerceAtLeast(0L)
        val days = elapsed / DAY_MILLIS
        if (elapsed > STALE_DAYS * DAY_MILLIS) {
            return BackupReminderState(due = true, reason = BackupReminderReason.STALE_DAYS, daysSinceBackup = days)
        }
        val newTransactions = lastBackupTransactionCount
            ?.let { (currentTransactionCount - it).coerceAtLeast(0) }
            ?: 0
        if (lastBackupTransactionCount != null && newTransactions >= NEW_TRANSACTION_THRESHOLD) {
            return BackupReminderState(
                due = true,
                reason = BackupReminderReason.NEW_TRANSACTIONS,
                daysSinceBackup = days,
                newTransactions = newTransactions
            )
        }
        return BackupReminderState(due = false, daysSinceBackup = days, newTransactions = newTransactions)
    }
}

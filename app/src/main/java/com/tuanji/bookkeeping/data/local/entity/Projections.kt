package com.tuanji.bookkeeping.data.local.entity

import androidx.room.Embedded

/** 冲减按自身日期、账本和金额计入，构成归原单，原单可以在查询范围外。 */
data class StatsTransactionRow(
    @Embedded val entry: TransactionEntity,
    val originalCategory: Long?,
    val originalMerchant: String?,
    val originalPerson: Long?,
    val originalAccount: Long?,
    val originalPlatform: Long?,
    val originalAmount: Long? = null
) {
    fun attributed(): TransactionEntity = if (originalCategory == null) entry else entry.copy(
        categoryId = originalCategory,
        merchant = originalMerchant.orEmpty(),
        personId = originalPerson,
        paymentAccountId = originalAccount,
        platformId = originalPlatform
    )
}

/** 全库账单收支合计（SQL 聚合，避免把全部账单加载进内存）。 */
data class TransactionTotals(
    val netExpenseCents: Long = 0L,
    val incomeCents: Long = 0L
)

/** 某个时间区间内的收支汇总（全部账本）。 */
data class RangeLedgerSummary(
    val count: Int = 0,
    val grossExpenseCents: Long = 0L,
    val offsetCents: Long = 0L,
    val incomeCents: Long = 0L,
    val excludedCents: Long = 0L
) {
    val netExpenseCents: Long get() = grossExpenseCents - offsetCents
}

/** 仅用于计算去重指纹的轻量投影。 */
data class TransactionFingerprintRow(
    val occurredAtMillis: Long,
    val amountCents: Long,
    val merchant: String,
    val rootType: String,
    val offsetKind: String?
)

/**
 * CSV 导入规划所需的轻量投影：只取规划器实际用到的列，避免把整库账单明细读入内存。
 */
data class TransactionImportRow(
    val id: Long,
    val offsetTargetId: Long?,
    val rootType: String,
    val amountCents: Long,
    val occurredAtMillis: Long,
    val merchant: String,
    val offsetKind: String?
)

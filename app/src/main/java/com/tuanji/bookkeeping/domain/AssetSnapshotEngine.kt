package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotEntryEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity

data class DraftSnapshotEntry(
    val accountId: Long,
    val accountName: String,
    val groupType: com.tuanji.bookkeeping.data.model.AccountGroupType,
    val iconKey: String,
    val colorHex: Long,
    val balanceCents: Long,
    val isLiability: Boolean,
    val note: String = "",
    val inheritedFromPrevious: Boolean = false
)

data class PeriodValuation(
    val totalAssetsCents: Long,
    val totalLiabilitiesCents: Long,
    val netWorthCents: Long,
    val activeAccountCount: Int,
    val retiredZeroCount: Int
)

data class ReconciliationReference(
    val previousPeriodTitle: String,
    val actualNetWorthDeltaCents: Long,
    val bookIncomeCents: Long,
    val bookExpenseCents: Long,
    val bookNetCashflowCents: Long,
    val unexplainedDiffCents: Long
)

object AssetSnapshotEngine {

    /**
     * 核心资产继承规则：
     * 1. 若存在上一期盘点记录，默认仅继承上一期余额 != 0 的账户及其余额；
     *    上一期明确记为 0 的账户代表“已清零/不再使用”，本期默认不再出现。
     * 2. 若从未盘点过，则从当前活跃的常用支付账户生成初始列表（余额默认 0，方便首次录入）。
     */
    fun buildNextPeriodDraftEntries(
        latestPeriod: SnapshotPeriodWithEntries?,
        activeAccounts: List<PaymentAccountEntity>
    ): List<DraftSnapshotEntry> {
        if (latestPeriod != null) {
            val accountMap = activeAccounts.associateBy { it.id }
            return latestPeriod.entries
                .filter { it.balanceCents != 0L }
                .map { prev ->
                    val freshAcc = accountMap[prev.accountId]
                    DraftSnapshotEntry(
                        accountId = prev.accountId,
                        accountName = freshAcc?.name ?: prev.accountNameSnapshot,
                        groupType = freshAcc?.groupType ?: prev.groupTypeSnapshot,
                        iconKey = freshAcc?.iconKey ?: prev.iconKeySnapshot,
                        colorHex = freshAcc?.colorHex ?: prev.colorHexSnapshot,
                        balanceCents = prev.balanceCents,
                        isLiability = freshAcc?.isLiability ?: prev.isLiability,
                        note = prev.note,
                        inheritedFromPrevious = true
                    )
                }
        }
        val grouped = activeAccounts.groupBy { it.groupType }
        val starterAccounts = buildList {
            // Pick balanced common accounts across wallets, debit cards, credit, investment, and cash
            addAll(grouped[com.tuanji.bookkeeping.data.model.AccountGroupType.E_WALLET].orEmpty().take(3))
            addAll(grouped[com.tuanji.bookkeeping.data.model.AccountGroupType.DEBIT_CARD].orEmpty().take(2))
            addAll(grouped[com.tuanji.bookkeeping.data.model.AccountGroupType.INVESTMENT].orEmpty().take(1))
            addAll(grouped[com.tuanji.bookkeeping.data.model.AccountGroupType.CREDIT].orEmpty().take(2))
            addAll(grouped[com.tuanji.bookkeeping.data.model.AccountGroupType.CASH].orEmpty().take(1))
        }.ifEmpty { activeAccounts.take(8) }

        return starterAccounts.map { acc ->
            DraftSnapshotEntry(
                accountId = acc.id,
                accountName = acc.name,
                groupType = acc.groupType,
                iconKey = acc.iconKey,
                colorHex = acc.colorHex,
                balanceCents = 0L,
                isLiability = acc.isLiability,
                inheritedFromPrevious = false
            )
        }
    }

    fun evaluatePeriod(entries: List<AssetSnapshotEntryEntity>): PeriodValuation {
        val assets = entries.filter { !it.isLiability }.sumOf { it.balanceCents }
        val liabilities = entries.filter { it.isLiability }.sumOf { it.balanceCents }
        return PeriodValuation(
            totalAssetsCents = assets,
            totalLiabilitiesCents = liabilities,
            netWorthCents = assets - liabilities,
            activeAccountCount = entries.count { it.balanceCents != 0L },
            retiredZeroCount = entries.count { it.balanceCents == 0L }
        )
    }

    /**
     * 盘点与记账流水的对账参考（两者不强制联动，仅作差异提示）
     */
    fun computeReconciliation(
        current: SnapshotPeriodWithEntries,
        previous: SnapshotPeriodWithEntries?,
        transactionsBetween: List<TransactionEntity>
    ): ReconciliationReference? {
        if (previous == null) return null
        val curNet = evaluatePeriod(current.entries).netWorthCents
        val prevNet = evaluatePeriod(previous.entries).netWorthCents
        val actualDelta = curNet - prevNet
        val summary = LedgerMath.summarize(transactionsBetween)
        val bookIncome = summary.incomeCents
        val bookExpense = summary.netExpenseCents
        val bookNet = summary.balanceCents
        return ReconciliationReference(
            previousPeriodTitle = previous.period.title,
            actualNetWorthDeltaCents = actualDelta,
            bookIncomeCents = bookIncome,
            bookExpenseCents = bookExpense,
            bookNetCashflowCents = bookNet,
            unexplainedDiffCents = actualDelta - bookNet
        )
    }
}

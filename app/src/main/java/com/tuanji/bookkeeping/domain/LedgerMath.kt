package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import java.time.LocalDate
import java.time.ZoneId

data class LedgerPeriodSummary(
    val grossExpenseCents: Long,
    val offsetCents: Long,
    val netExpenseCents: Long,
    val incomeCents: Long,
    val excludedCents: Long,
    val grossExpenseCount: Int,
    val offsetCount: Int,
    val incomeCount: Int
) {
    val balanceCents: Long get() = incomeCents - netExpenseCents
    val recordCount: Int get() = grossExpenseCount + incomeCount + offsetCount
}

internal data class PeriodStats(
    val total: LedgerPeriodSummary,
    val trend: Map<LocalDate, LedgerPeriodSummary>,
    val peakDay: LocalDate?,
    val peakDayCents: Long?,
    val categories: Map<RootType, List<CategoryNetTotal>>,
    val breakdownRows: Map<Pair<RootType, Long>, List<TransactionEntity>>,
    val top: Map<RootType, List<TransactionEntity>>
)

data class CategoryNetTotal(
    val categoryId: Long,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val grossAmountCents: Long,
    val offsetCents: Long,
    val netAmountCents: Long,
    val grossCount: Int,
    val offsetCount: Int
) {
    val recordCount: Int get() = grossCount + offsetCount
}

/**
 * 全应用唯一的收支统计口径：
 * - 收入 = INCOME 交易之和
 * - 真实支出（净支出）= 正常支出之和 − 冲减（退款/报销）之和
 * - 结余 = 收入 − 净支出
 * - 一级分类聚合按 parentId ?: id 归并
 */
object LedgerMath {

    /** SQL 已限定统计周期。每笔只换算一次本地日期，年视图按月初归组。 */
    internal fun periodStats(
        rows: List<TransactionEntity>,
        categories: Map<Long, CategoryEntity>,
        monthly: Boolean,
        zone: ZoneId = ZoneId.systemDefault()
    ): PeriodStats {
        val byDay = rows.groupBy { FormatUtils.toLocalDate(it.occurredAtMillis, zone) }
        val daily = byDay.mapValues { summarize(it.value) }
        val peak = daily.entries.filter { it.value.grossExpenseCount > 0 && it.value.netExpenseCents > 0L }
            .maxWithOrNull(compareBy<Map.Entry<LocalDate, LedgerPeriodSummary>> { it.value.netExpenseCents }
                .thenByDescending { it.key })
        val trend = if (monthly) {
            byDay.entries.groupBy { it.key.withDayOfMonth(1) }
                .mapValues { (_, days) -> summarize(days.flatMap { it.value }) }
        } else daily
        val roots = listOf(RootType.EXPENSE, RootType.INCOME)
        return PeriodStats(
            total = summarize(rows),
            trend = trend,
            peakDay = peak?.key,
            peakDayCents = peak?.value?.netExpenseCents,
            categories = roots.associateWith { categoryTotalsByL1(rows, categories, it) },
            // Keep drill-down aligned with categoryTotalsByL1, including refunds in expense.
            breakdownRows = rows.filter { it.rootType in roots || isOffset(it) }
                .groupBy { tx ->
                    val root = if (isOffset(tx)) RootType.EXPENSE else tx.rootType
                    root to l1CategoryId(tx.categoryId, categories)
                },
            top = roots.associateWith { root ->
                rows.filter { it.rootType == root && !isOffset(it) }.sortedByDescending { it.amountCents }.take(10)
            }
        )
    }

    fun isOffset(tx: TransactionEntity): Boolean = tx.offsetTargetId != null

    fun summarize(transactions: Iterable<TransactionEntity>): LedgerPeriodSummary {
        var grossExpense = 0L
        var offsets = 0L
        var income = 0L
        var excluded = 0L
        var grossCount = 0
        var offsetCount = 0
        var incomeCount = 0
        for (tx in transactions) {
            if (tx.offsetTargetId != null) {
                offsets += tx.amountCents
                offsetCount++
                continue
            }
            when (tx.rootType) {
                RootType.EXPENSE -> {
                    grossExpense += tx.amountCents
                    grossCount++
                }
                RootType.INCOME -> {
                    income += tx.amountCents
                    incomeCount++
                }
                RootType.EXCLUDED -> {
                    excluded += tx.amountCents
                }
            }
        }
        return LedgerPeriodSummary(
            grossExpenseCents = grossExpense,
            offsetCents = offsets,
            netExpenseCents = grossExpense - offsets,
            incomeCents = income,
            excludedCents = excluded,
            grossExpenseCount = grossCount,
            offsetCount = offsetCount,
            incomeCount = incomeCount
        )
    }

    fun summarize(transactions: List<TransactionWithDetails>): LedgerPeriodSummary =
        summarize(transactions.map { it.transaction })

    fun netExpenseCents(transactions: Iterable<TransactionEntity>): Long =
        summarize(transactions).netExpenseCents

    fun incomeCents(transactions: Iterable<TransactionEntity>): Long =
        summarize(transactions).incomeCents

    fun excludedCents(transactions: Iterable<TransactionEntity>): Long =
        summarize(transactions).excludedCents

    /**
     * 同一原支出下所有有效冲减合计（key = 原支出 id）。
     */
    fun offsetTotalsByTarget(transactions: Iterable<TransactionEntity>): Map<Long, Long> {
        val result = mutableMapOf<Long, Long>()
        for (tx in transactions) {
            val targetId = tx.offsetTargetId ?: continue
            if (tx.deletedAtMillis != null) continue
            result[targetId] = (result[targetId] ?: 0L) + tx.amountCents
        }
        return result
    }

    /**
     * 原支出还能被冲减的剩余额度（不含 excludeOffsetId 自身，便于编辑已有冲减单）。
     */
    fun remainingRefundableCents(
        originalAmountCents: Long,
        offsets: Iterable<TransactionEntity>,
        excludeOffsetId: Long? = null
    ): Long {
        val used = offsets
            .filter { it.offsetTargetId != null && it.deletedAtMillis == null && it.id != excludeOffsetId }
            .sumOf { it.amountCents }
        return (originalAmountCents - used).coerceAtLeast(0L)
    }

    /**
     * 按一级分类聚合。rootType = EXPENSE 时金额为净支出（支出原额 − 冲减），并带出冲减笔数；
     * INCOME / EXCLUDED 时只统计同类型且非冲减的交易。
     */
    fun categoryTotalsByL1(
        transactions: Iterable<TransactionEntity>,
        catMap: Map<Long, CategoryEntity>,
        rootType: RootType = RootType.EXPENSE
    ): List<CategoryNetTotal> {
        data class Bucket(
            var gross: Long = 0L,
            var offset: Long = 0L,
            var grossCount: Int = 0,
            var offsetCount: Int = 0,
            var leafFallback: CategoryEntity? = null
        )

        val buckets = linkedMapOf<Long, Bucket>()
        for (tx in transactions) {
            val isOffset = tx.offsetTargetId != null
            if (rootType == RootType.EXPENSE) {
                if (!isOffset && tx.rootType != RootType.EXPENSE) continue
            } else {
                if (isOffset || tx.rootType != rootType) continue
            }
            val leaf = catMap[tx.categoryId]
            val l1Id = leaf?.parentId ?: leaf?.id ?: 0L
            val bucket = buckets.getOrPut(l1Id) { Bucket(leafFallback = leaf) }
            if (bucket.leafFallback == null && leaf != null) bucket.leafFallback = leaf
            if (isOffset) {
                bucket.offset += tx.amountCents
                bucket.offsetCount++
            } else {
                bucket.gross += tx.amountCents
                bucket.grossCount++
            }
        }

        return buckets.map { (l1Id, bucket) ->
            val leaf = bucket.leafFallback
            val l1 = if (leaf?.parentId != null) catMap[leaf.parentId] ?: leaf else leaf
            val isExpense = rootType == RootType.EXPENSE
            CategoryNetTotal(
                categoryId = l1Id,
                name = l1?.name ?: "待分类",
                iconKey = l1?.iconKey ?: "other",
                colorHex = l1?.colorHex ?: 0xFFFF8A65,
                grossAmountCents = bucket.gross,
                offsetCents = if (isExpense) bucket.offset else 0L,
                netAmountCents = if (isExpense) bucket.gross - bucket.offset else bucket.gross,
                grossCount = bucket.grossCount,
                offsetCount = if (isExpense) bucket.offsetCount else 0
            )
        }.sortedWith(compareByDescending<CategoryNetTotal> { it.netAmountCents }.thenBy { it.name }.thenBy { it.categoryId })
    }

    fun l1CategoryId(categoryId: Long, catMap: Map<Long, CategoryEntity>): Long {
        val leaf = catMap[categoryId] ?: return 0L
        return leaf.parentId ?: leaf.id
    }
}

package com.tuanji.bookkeeping.domain

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth

enum class BudgetStatus {
    NORMAL,
    WARNING,
    OVER
}

enum class BudgetAlertLevel {
    WARNING,
    OVER
}

data class BudgetProgress(
    val budgetCents: Long,
    val spentCents: Long,
    val remainingCents: Long,
    val ratio: Float,
    val percentUsed: Int,
    val overBudget: Boolean,
    val status: BudgetStatus,
    val remainingDays: Int?,
    val dailyAvailableCents: Long?
)

object BudgetMath {
    const val WARNING_THRESHOLD_PERCENT = 80

    fun progress(
        budgetCents: Long,
        netSpentCents: Long,
        today: LocalDate? = null,
        targetMonth: YearMonth? = null
    ): BudgetProgress? {
        if (budgetCents <= 0L) return null
        // 退款超过当月支出时不把预算额度撑大
        val spent = netSpentCents.coerceAtLeast(0L)
        val remaining = budgetCents - spent
        val over = remaining < 0L
        val ratio = (spent.toDouble() / budgetCents.toDouble()).coerceIn(0.0, 1.0).toFloat()
        val percent = BigInteger.valueOf(spent).multiply(BigInteger.valueOf(100))
            .divide(BigInteger.valueOf(budgetCents))
            .min(BigInteger.valueOf(Int.MAX_VALUE.toLong())).toInt()
        val status = when {
            over -> BudgetStatus.OVER
            percent >= WARNING_THRESHOLD_PERCENT -> BudgetStatus.WARNING
            else -> BudgetStatus.NORMAL
        }
        val remainingDays = if (today != null && targetMonth != null) {
            daysRemainingIncludingToday(today, targetMonth).takeIf { it > 0 }
        } else null
        val dailyAvailable = remainingDays?.let { days ->
            if (remaining > 0L) remaining / days else 0L
        }
        return BudgetProgress(
            budgetCents = budgetCents,
            spentCents = spent,
            remainingCents = remaining,
            ratio = ratio,
            percentUsed = percent,
            overBudget = over,
            status = status,
            remainingDays = remainingDays,
            dailyAvailableCents = dailyAvailable
        )
    }

    /** 当前月返回从今天到月末的天数（含今天）；非当前月返回 0 */
    fun daysRemainingIncludingToday(today: LocalDate, targetMonth: YearMonth): Int {
        if (YearMonth.from(today) != targetMonth) return 0
        return targetMonth.lengthOfMonth() - today.dayOfMonth + 1
    }

    /**
     * 判断一次保存（新增/编辑支出）是否让预算从阈值下方跨越到 80% 警告或超支。
     * 已处于该状态或金额未增长时返回 null，避免重复提示。
     */
    fun crossedAlertLevel(beforeSpentCents: Long, afterSpentCents: Long, budgetCents: Long): BudgetAlertLevel? {
        if (budgetCents <= 0L) return null
        val before = beforeSpentCents.coerceAtLeast(0L)
        val after = afterSpentCents.coerceAtLeast(0L)
        if (after <= before) return null
        val wasOver = before > budgetCents
        val isOver = after > budgetCents
        if (!wasOver && isOver) return BudgetAlertLevel.OVER
        // ceil(budget * 80 / 100)，避免在大额预算上先乘后除溢出。
        val warning = budgetCents - budgetCents / 5
        if (before < warning && after >= warning) return BudgetAlertLevel.WARNING
        return null
    }
}

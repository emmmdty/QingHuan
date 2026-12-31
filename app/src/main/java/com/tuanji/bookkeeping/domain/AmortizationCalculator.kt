package com.tuanji.bookkeeping.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import kotlin.math.max
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class AmortizationMetrics(
    val netCostCents: Long,
    val heldDays: Int,
    val dailyCostCents: Long,         // 订阅=按周期均摊每日损耗；大件=按实际持有天数日均成本
    val targetDailyCostCents: Long,   // 按设定周期(cycleDays)的计划每日损耗
    val monthlyEquivalentCents: Long, // 每 30 天估算
    val costPerUseCents: Long?,       // 次均成本（usageCount > 0 时有效）
    val progressRatio: Float,         // 服役/周期进度 0f..1f+
    val valueVerdict: String,         // 通俗复盘结论
    val daysUntilNextRenewal: Int? = null, // 订阅距离下次扣费天数
    val nextRenewalDateMillis: Long? = null // 订阅下次续费时间戳
)

object AmortizationCalculator {
    private const val DAY_MS = 86_400_000L

    private fun prorate(cents: Long, cycleDays: Int, days: Int): BigDecimal =
        BigDecimal.valueOf(cents).multiply(BigDecimal.valueOf(days.toLong()))
            .divide(BigDecimal.valueOf(cycleDays.coerceAtLeast(1).toLong()), MathContext.DECIMAL128)

    private fun BigDecimal.roundCents() = setScale(0, RoundingMode.HALF_UP)
        .min(BigDecimal.valueOf(Long.MAX_VALUE)).toLong()

    /** 每项使用原始金额换算，合计后只舍入一次。 */
    fun subscriptionEstimate(items: List<Pair<AmortizationItemEntity, AmortizationMetrics>>, days: Int): Long =
        items.sumOf { (item, metrics) -> prorate(metrics.netCostCents, item.cycleDays, days) }.roundCents()


    fun calculate(item: AmortizationItemEntity, nowMillis: Long = System.currentTimeMillis()): AmortizationMetrics {
        val netCost = (BigDecimal.valueOf(item.purchasePriceCents) + BigDecimal.valueOf(item.extraCostCents)
            - BigDecimal.valueOf(item.resaleValueCents)).max(BigDecimal.ZERO).roundCents()
        val effectiveEnd = when (item.status) {
            AmortizationStatus.RETIRED, AmortizationStatus.SOLD -> item.endDateMillis ?: nowMillis
            else -> nowMillis
        }
        val heldDays = max(1, (((effectiveEnd - item.purchaseDateMillis) / DAY_MS).toInt() + 1))
        val safeCycleDays = max(1, item.cycleDays)

        val dailyCost: Long
        val targetDaily: Long
        val progress: Float
        var daysUntilRenewal: Int? = null
        var nextRenewalMillis: Long? = null

        if (item.itemType == AmortizationItemType.SUBSCRIPTION) {
            dailyCost = prorate(netCost, safeCycleDays, 1).roundCents()
            targetDaily = dailyCost
            val elapsedInCurrentCycle = ((heldDays - 1) % safeCycleDays) + 1
            val completedCycles = if (nowMillis >= item.purchaseDateMillis) {
                ((nowMillis - item.purchaseDateMillis) / (safeCycleDays.toLong() * DAY_MS)) + 1L
            } else {
                0L
            }
            nextRenewalMillis = item.purchaseDateMillis + completedCycles * safeCycleDays.toLong() * DAY_MS
            val zone = ZoneId.systemDefault()
            fun localDay(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
            daysUntilRenewal = ChronoUnit.DAYS.between(localDay(nowMillis), localDay(nextRenewalMillis))
                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            progress = (elapsedInCurrentCycle.toFloat() / safeCycleDays.toFloat()).coerceIn(0f, 1f)
        } else {
            dailyCost = prorate(netCost, heldDays, 1).roundCents()
            targetDaily = prorate(netCost, safeCycleDays, 1).roundCents()
            progress = (heldDays.toFloat() / safeCycleDays.toFloat()).coerceIn(0f, 1.5f)
        }

        val monthlyEq = prorate(netCost, if (item.itemType == AmortizationItemType.SUBSCRIPTION) safeCycleDays else heldDays, 30).roundCents()
        val costPerUse = if (item.usageCount > 0) {
            prorate(netCost, item.usageCount, 1).roundCents()
        } else {
            null
        }

        val verdict = when {
            item.status == AmortizationStatus.SOLD && item.resaleValueCents > 0 ->
                "二手回血 ${FormatUtils.formatYuan(item.resaleValueCents)}，实际净花 ${FormatUtils.formatYuan(netCost)}"
            item.status == AmortizationStatus.IDLE ->
                "处于闲置吃灰状态，当前日均 ${FormatUtils.formatYuan(dailyCost)}，建议评估是否出二手"
            item.itemType == AmortizationItemType.SUBSCRIPTION -> {
                val renewHint = when (val d = daysUntilRenewal) {
                    null -> ""
                    0 -> " · 今日续费"
                    else -> " · 约 ${d} 天后下周期"
                }
                "每周期 ${safeCycleDays} 天，约 ${FormatUtils.formatYuan(monthlyEq)}/30 天$renewHint"
            }
            progress >= 1.0f ->
                "已超额完成预期服役周期 🎉 真·回本传家宝！"
            dailyCost <= 500 ->
                "日均不到 5 元，越用越值！"
            costPerUse != null && costPerUse > 20000 ->
                "单次使用成本偏高（${FormatUtils.formatYuan(costPerUse)}/次），多用用更回本"
            else ->
                "服役第 $heldDays 天，达成目标周期 ${(progress * 100).toInt().coerceAtMost(100)}%"
        }

        return AmortizationMetrics(
            netCostCents = netCost,
            heldDays = heldDays,
            dailyCostCents = dailyCost,
            targetDailyCostCents = targetDaily,
            monthlyEquivalentCents = monthlyEq,
            costPerUseCents = costPerUse,
            progressRatio = progress,
            valueVerdict = verdict,
            daysUntilNextRenewal = daysUntilRenewal,
            nextRenewalDateMillis = nextRenewalMillis
        )
    }
}

package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private const val UNUSED_SUBSCRIPTION_DAYS = 30L

internal enum class InsightRequest {
    SPENDING, SUBSCRIPTIONS;

    companion object {
        private val spending = Regex("""(?:帮我|查一下|看看|请问)?(?:这个月|这月|本月)(?:相比|对比|比|和|跟)上(?:个)?月(?:相比)?(?:多花(?:了)?(?:在)?哪(?:里|儿|些(?:方面|分类)?)?|哪些分类(?:花得更多|增加了)|支出增加在哪(?:里|儿)?)""")
        private val usage = Regex("""(?:帮我|查一下|看看|请问)?(?:有)?哪些订阅(?:已经)?(?:很久|好久|长期|30天|一个月)(?:都)?(?:没用|没使用|未用|未使用)(?:过)?了?""")
        fun parse(text: String): InsightRequest? {
            val question = text.trim().trimEnd('？', '?', '。', '呢')
            return when {
                spending.matches(question) -> SPENDING
                usage.matches(question) -> SUBSCRIPTIONS
                else -> null
            }
        }
    }
}

private data class CategoryGrowth(
    val id: Long,
    val name: String,
    val cents: Long
)

private data class UnusedSubscription(
    val item: AmortizationItemEntity,
    val purchasedOn: LocalDate,
    val unusedDays: Long
)

/**
 * 对比两期净支出：只列净支出增加为正的分类前三，并给出总变化。
 * 入参应已按目标月份筛选；这里仍按统一口径忽略删除、收入和计划外记录，冲减按负数计入。
 */
internal fun spendingChange(
    current: List<TransactionEntity>,
    prior: List<TransactionEntity>,
    categories: List<CategoryEntity>
): String {
    val nowRows = eligibleExpenses(current)
    val beforeRows = eligibleExpenses(prior)
    if (nowRows.isEmpty() && beforeRows.isEmpty()) {
        return "本期和上期均无支出记录，暂不比较。"
    }
    if (nowRows.isEmpty()) {
        val priorTotal = LedgerMath.netExpenseCents(beforeRows)
        return "本期暂无支出记录（上期净支出 ${FormatUtils.formatYuan(priorTotal)}），暂不比较变化。"
    }
    if (beforeRows.isEmpty()) {
        val currentTotal = LedgerMath.netExpenseCents(nowRows)
        return "本期净支出 ${FormatUtils.formatYuan(currentTotal)}，上期无支出记录，暂不比较变化。"
    }

    val currentTotal = LedgerMath.netExpenseCents(nowRows)
    val priorTotal = LedgerMath.netExpenseCents(beforeRows)
    val delta = currentTotal - priorTotal
    val totalText = when {
        delta > 0L -> "本期净支出 ${FormatUtils.formatYuan(currentTotal)}，上期净支出 " +
            "${FormatUtils.formatYuan(priorTotal)}，较上期增加 ${FormatUtils.formatYuan(delta)}。"
        delta < 0L -> "本期净支出 ${FormatUtils.formatYuan(currentTotal)}，上期净支出 " +
            "${FormatUtils.formatYuan(priorTotal)}，较上期减少 ${FormatUtils.formatYuan(-delta)}。"
        else -> "本期净支出 ${FormatUtils.formatYuan(currentTotal)}，上期净支出 " +
            "${FormatUtils.formatYuan(priorTotal)}，与上期持平。"
    }

    val categoryMap = categories.associateBy { it.id }
    val currentByCategory = LedgerMath.categoryTotalsByL1(nowRows, categoryMap, RootType.EXPENSE)
        .associateBy { it.categoryId }
    val priorByCategory = LedgerMath.categoryTotalsByL1(beforeRows, categoryMap, RootType.EXPENSE)
        .associateBy { it.categoryId }
    val growth = (currentByCategory.keys + priorByCategory.keys)
        .mapNotNull { id ->
            val now = currentByCategory[id]
            val before = priorByCategory[id]
            val cents = (now?.netAmountCents ?: 0L) - (before?.netAmountCents ?: 0L)
            if (cents <= 0L) {
                null
            } else {
                CategoryGrowth(id, now?.name ?: before?.name ?: "待分类", cents)
            }
        }
        .sortedWith(compareByDescending<CategoryGrowth> { it.cents }.thenBy { it.name }.thenBy { it.id })
        .take(3)

    val categoryText = if (growth.isEmpty()) {
        "分类增加额前三：没有正增长分类。"
    } else {
        "分类增加额前三：" + growth.joinToString("、") {
            "${it.name} ${FormatUtils.formatYuan(it.cents, showPlus = true)}"
        } + "。"
    }
    return "$totalText\n$categoryText"
}

/**
 * 找出购买满 30 天且使用次数为 0 的在册订阅。
 * 实体没有最后使用时间：有使用次数的订阅只提示无法判断，不反推或编造最后使用日期。
 */
internal fun unusedSubscriptions(items: List<AmortizationItemEntity>, today: LocalDate): String {
    val candidates = mutableListOf<UnusedSubscription>()
    val hasUsage = mutableListOf<AmortizationItemEntity>()
    val unknownPurchaseTime = mutableListOf<AmortizationItemEntity>()

    for (item in items) {
        if (item.itemType != AmortizationItemType.SUBSCRIPTION) continue
        if (item.status == AmortizationStatus.RETIRED || item.status == AmortizationStatus.SOLD) continue
        val endsOn = item.endDateMillis?.let { FormatUtils.toLocalDate(it) }
        if (endsOn != null && endsOn.isBefore(today)) continue

        if (item.purchaseDateMillis <= 0L) {
            unknownPurchaseTime += item
            continue
        }
        val purchasedOn = FormatUtils.toLocalDate(item.purchaseDateMillis)
        if (purchasedOn.isAfter(today)) {
            unknownPurchaseTime += item
            continue
        }
        if (item.usageCount > 0) {
            hasUsage += item
            continue
        }
        val days = ChronoUnit.DAYS.between(purchasedOn, today)
        if (days >= UNUSED_SUBSCRIPTION_DAYS) {
            candidates += UnusedSubscription(item, purchasedOn, days)
        }
    }

    val ordered = candidates.sortedWith(
        compareByDescending<UnusedSubscription> { it.unusedDays }
            .thenBy { subscriptionLabel(it.item) }
            .thenBy { it.item.id }
    )
    val lines = mutableListOf<String>()
    if (ordered.isEmpty()) {
        lines += "未发现至少 $UNUSED_SUBSCRIPTION_DAYS 天无使用记录的订阅。"
    } else {
        lines += "至少 $UNUSED_SUBSCRIPTION_DAYS 天无使用记录的订阅共 ${ordered.size} 项"
        ordered.forEach { candidate ->
            val item = candidate.item
            lines += "- ${subscriptionLabel(item)}：${FormatUtils.formatYuan(item.purchasePriceCents)}，" +
                "购买于 ${FormatUtils.formatFullDate(candidate.purchasedOn)}，" +
                "已 ${candidate.unusedDays} 天无使用记录。"
        }
    }
    if (hasUsage.isNotEmpty()) {
        lines += "另有 ${hasUsage.size} 项订阅有使用记录，但未保存最后使用时间，无法判断是否很久未用。"
    }
    if (unknownPurchaseTime.isNotEmpty()) {
        lines += "另有 ${unknownPurchaseTime.size} 项订阅购买时间未知或晚于今天，无法判断是否很久未用。"
    }
    return lines.joinToString("\n")
}

private fun eligibleExpenses(rows: List<TransactionEntity>): List<TransactionEntity> =
    rows.filter {
        it.deletedAtMillis == null && (it.rootType == RootType.EXPENSE || LedgerMath.isOffset(it))
    }

private fun subscriptionLabel(item: AmortizationItemEntity): String {
    val name = item.name.trim().ifBlank { "未命名订阅" }
    val account = item.accountLabel.trim()
    return if (account.isEmpty()) name else "$name（$account）"
}

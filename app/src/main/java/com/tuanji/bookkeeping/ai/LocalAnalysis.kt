package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.AmountChange
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.NEGATIVE_EXPENSE_BASE
import com.tuanji.bookkeeping.domain.changeRateLabel
import com.tuanji.bookkeeping.engine.bookkeeping.QueryFocus
import kotlinx.serialization.Serializable
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Serializable
data class LocalInsights(
    val version: Int = 1,
    val comparison: String = "",
    val deltaCents: Long? = null,
    val percent: String? = null,
    val categoryChanges: List<SpendChange> = emptyList(),
    val merchantChanges: List<SpendChange> = emptyList(),
    val weekdays: List<WeekdaySpend> = emptyList(),
    val sampleCount: Int = 0,
    val largeExpenses: List<LargeExpense> = emptyList(),
    val forecast: MonthForecast? = null,
    val negativeBase: Boolean = false,
    val comparisonDates: List<String> = emptyList()
) {
    val comparisonLabel get() = when (deltaCents) {
        null -> comparison
        0L -> "$comparison · 持平"
        else -> comparison + percent?.toBigDecimalOrNull()?.let { " · ${changeRateLabel(it, deltaCents)}" }.orEmpty()
    }
    val comparisonNote get() = NEGATIVE_EXPENSE_BASE.takeIf { negativeBase }
    val peak get() = weekdays.filter { it.cents > 0 && it.count > 0 }.maxByOrNull { it.cents }

    val largeExpenseNote get() = when {
        sampleCount < 8 -> "仅有 ${sampleCount} 笔有效支出，不足 8 笔，暂不判断大额。"
        largeExpenses.isEmpty() -> "按 ${sampleCount} 笔支出的常见范围判断，未发现明显大额。仅统计提示。"
        else -> "按 ${sampleCount} 笔支出的常见范围判断，以下金额明显偏高。仅统计提示。"
    }

    companion object {
        const val CATEGORY_TITLE = "按分类变化（前 3）"
        const val MERCHANT_TITLE = "按商户变化（前 3）"
        const val CHANGE_NOTE = "分类和商户分别拆解同一净差额，两组金额不可相加。"
    }
}

@Serializable
data class SpendChange(val name: String = "", val cents: Long = 0)

@Serializable
data class WeekdaySpend(val day: Int = 1, val cents: Long = 0, val count: Int = 0, val offsetCount: Int = 0) {
    val label get() = "一二三四五六日".getOrNull(day - 1)?.let { "周$it" } ?: "未知日期"
    val counts get() = when {
        offsetCount > 0 -> "支出 $count 笔，冲减 $offsetCount 笔"
        count == 0 && cents < 0 -> "仅有冲减"
        else -> "支出 $count 笔"
    }
}

@Serializable
data class LargeExpense(
    val date: String = "", val category: String = "", val cents: Long = 0,
    val merchant: String = "", val note: String = "", val lookup: BillLookup? = null
)

@Serializable
data class MonthForecast(val cents: Long = 0, val days: Int = 0, val monthDays: Int = 0, val elapsedDays: Int = 0) {
    val explanation get() = if (elapsedDays == 0) {
        "此前按 $days 个支出日的日均净支出估算，可能偏高，仅供参考。"
    } else {
        "本月已过 $elapsedDays 天（其中 $days 天有支出）。假设日均净支出不变，按已过天数的日均值 × $monthDays 天估算。" +
            "仅含已记录账单，集中大额或漏记会导致偏差，仅供参考。"
    }
}

/** 自然周期按同期比较，滚动窗口按相邻等长时间比较。 */
internal class AnalysisPeriod(
    window: PeriodWindow,
    now: Long,
    val zone: ZoneId = ZoneId.systemDefault(),
    val focus: QueryFocus = QueryFocus()
) {
    private fun millis(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun endOf(date: LocalDate) = millis(date.plusDays(1)) - 1
    private fun LocalDate.shortDay() = "${monthValue}月${dayOfMonth}日"

    val today = FormatUtils.toLocalDate(now, zone)
    private val start = FormatUtils.toLocalDate(window.startMillis, zone)
    private val midnight = window.startMillis == millis(start)
    private val wholeMonth = midnight && start.dayOfMonth == 1 && window.endMillis == millis(start.plusMonths(1)) - 1
    private val title = window.title.substringBefore(" · ")
    private val unit = when {
        !midnight -> null
        wholeMonth -> ChronoUnit.MONTHS
        title == "本周" || title == "上周" -> ChronoUnit.WEEKS
        start.dayOfYear == 1 && (title.endsWith("年至今") || window.endMillis == millis(start.plusYears(1)) - 1) -> ChronoUnit.YEARS
        window.endMillis < millis(start.plusDays(1)) -> ChronoUnit.DAYS
        else -> null
    }
    val currentMonth = wholeMonth && start == today.withDayOfMonth(1)
    private val ongoing = unit != null && today in start..FormatUtils.toLocalDate(window.endMillis, zone)
    val current = window.startMillis..(if (ongoing) endOf(today) else window.endMillis)
    val previous: LongRange = when {
        window.startMillis == 0L -> 0L until 0L
        unit != null -> {
            val from = millis(start.minus(1, unit))
            val until = if (ongoing) endOf(today.minus(1, unit)) else current.first - 1
            from..until
        }
        else -> (current.first - (current.last - current.first + 1)) until current.first
    }

    private val reference = when {
        currentMonth -> "上月"
        ongoing && unit == ChronoUnit.YEARS -> "去年"
        ongoing && unit == ChronoUnit.WEEKS -> "上周"
        else -> null
    }
    val comparison = if (reference == null) "净支出较上期" else "净支出较${reference}同期"
    val comparisonDates = if (reference == null) emptyList() else
        listOf("截至${today.shortDay()}", "${reference}截至${FormatUtils.toLocalDate(previous.last, zone).shortDay()}")
}

internal object LocalAnalysis {
    fun analyze(
        period: AnalysisPeriod,
        rows: List<TransactionEntity>,
        categories: List<CategoryEntity>
    ): LocalInsights {
        val expenses = rows.filter { it.deletedAtMillis == null && (it.rootType == RootType.EXPENSE || LedgerMath.isOffset(it)) }
        val current = expenses.filter { it.occurredAtMillis in period.current }
        val previous = expenses.filter { it.occurredAtMillis in period.previous }
        val total = LedgerMath.netExpenseCents(current)
        val prior = LedgerMath.netExpenseCents(previous)
        val comparison = when {
            current.isEmpty() -> "本期暂无支出记录"
            period.previous.isEmpty() -> "已涵盖全部记录，没有可比较的上期"
            previous.isEmpty() -> "上期无记录，暂不比较变化原因"
            prior == 0L -> "上期净支出为零，暂不比较变化原因"
            else -> period.comparison
        }
        val change = if (current.isEmpty() || previous.isEmpty() || prior == 0L) null else AmountChange(total, prior)
        val byId = categories.associateBy { it.id }
        fun category(tx: TransactionEntity) = byId[LedgerMath.l1CategoryId(tx.categoryId, byId)]?.name
            ?: byId[tx.categoryId]?.name ?: "待分类"
        fun changes(key: (TransactionEntity) -> String, name: (TransactionEntity) -> String): List<SpendChange> {
            if (change == null) return emptyList()
            val after = current.groupBy(key)
            val before = previous.groupBy(key)
            return (after.keys + before.keys).mapNotNull { id ->
                val cents = LedgerMath.netExpenseCents(after[id].orEmpty()) - LedgerMath.netExpenseCents(before[id].orEmpty())
                if (id.isBlank() || cents == 0L) null
                else SpendChange((after[id] ?: before.getValue(id)).minOf(name), cents)
            }.sortedWith(compareByDescending<SpendChange> { kotlin.math.abs(it.cents) }.thenBy { it.name }).take(3)
        }

        fun date(tx: TransactionEntity) = FormatUtils.toLocalDate(tx.occurredAtMillis, period.zone)
        // 节奏和净额按发生日扣减。单笔只扣同一周期内关联的退款，避免把已退货的大额当异常。
        val purchases = current.filterNot(LedgerMath::isOffset)
        val refunds = LedgerMath.offsetTotalsByTarget(current)
        val samples = purchases.mapNotNull { tx ->
            val net = tx.amountCents - (refunds[tx.id] ?: 0L)
            if (net > 0) tx.copy(amountCents = net) else null
        }
        val recordedDays = samples.map(::date).distinct().size
        val weekdays = if (purchases.map(::date).distinct().size < 2) emptyList() else {
            val grouped = current.groupBy { date(it).dayOfWeek.value }
            (1..7).map { day ->
                val sums = LedgerMath.summarize(grouped[day].orEmpty())
                WeekdaySpend(day, sums.netExpenseCents, sums.grossExpenseCount, sums.offsetCount)
            }
        }
        val monthDays = period.today.lengthOfMonth()
        val elapsed = period.today.dayOfMonth
        val forecast = if (period.currentMonth && period.focus.isEmpty && recordedDays >= 5 && elapsed < monthDays && total > 0L) {
            val projected = total.toBigDecimal().multiply(monthDays.toBigDecimal())
                .divide(elapsed.toBigDecimal(), 0, RoundingMode.HALF_UP)
            MonthForecast(projected.longValueExact(), recordedDays, monthDays, elapsed)
        } else null
        return LocalInsights(
            comparison = comparison,
            comparisonDates = period.comparisonDates,
            deltaCents = change?.difference,
            percent = change?.percent?.toPlainString(),
            negativeBase = change != null && prior < 0,
            categoryChanges = changes({ LedgerMath.l1CategoryId(it.categoryId, byId).toString() }, ::category),
            merchantChanges = changes({ BillFingerprint.normalizeMerchant(it.merchant) }, { it.merchant.trim() }),
            weekdays = weekdays,
            sampleCount = samples.size,
            largeExpenses = outliers(samples).map { tx ->
                LargeExpense(
                    date(tx).toString(), category(tx), tx.amountCents,
                    merchant = tx.merchant.trim().take(32), note = tx.note.trim().take(40),
                    lookup = BillLookup(period.current.first, period.current.last, false,
                        purchaseId = tx.id, purchaseUid = tx.stableId)
                )
            },
            forecast = forecast
        )
    }

    // Tukey 上界 Q3 + 1.5 × IQR，四分位数取上下半组中位数（奇数笔跳过中间一笔）。
    private fun outliers(samples: List<TransactionEntity>): List<TransactionEntity> {
        if (samples.size < 8) return emptyList()
        val sorted = samples.sortedWith(compareBy<TransactionEntity> { it.amountCents }
            .thenBy { it.occurredAtMillis }.thenBy { it.id })
        val half = sorted.size / 2
        fun median(start: Int) = (sorted[start + (half - 1) / 2].amountCents.toBigDecimal() +
            sorted[start + half / 2].amountCents.toBigDecimal()).divide(2.toBigDecimal())
        val q1 = median(0)
        val q3 = median(sorted.size - half)
        // 两个四分位数相同，只有严格超过常见金额两倍才提示。
        val limit = if (q1 == q3) q3 * 2.toBigDecimal() else q3 + (q3 - q1) * "1.5".toBigDecimal()
        return sorted.asReversed().take(3).takeWhile { it.amountCents.toBigDecimal() > limit }
    }
}

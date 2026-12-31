package com.tuanji.bookkeeping.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuanji.bookkeeping.domain.AmountChange
import com.tuanji.bookkeeping.domain.NEGATIVE_EXPENSE_BASE
import com.tuanji.bookkeeping.domain.changeRateLabel
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.StatsMetric
import com.tuanji.bookkeeping.domain.StatsGranularity
import com.tuanji.bookkeeping.domain.StatsSnapshot
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiSwitch
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

private fun LocalDate.shortDay() = "${monthValue}月${dayOfMonth}日"

@Composable
internal fun StatsAmount(
    cents: Long,
    showPlus: Boolean = false,
    color: Color = Color.Unspecified,
    hero: Boolean = false
) {
    val design = LocalTuanJiDesign.current
    val style = if (hero) design.amountHeroStyle else design.amountRowStyle
    Text(
        financialAmount(FormatUtils.formatYuan(cents, showPlus)),
        style = style, color = color, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        autoSize = TextAutoSize.StepBased(9.sp, style.fontSize)
    )
}

@Composable
private fun StatLine(label: String, content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        content()
    }
}

@Composable
internal fun StatsMetricsCard(snapshot: StatsSnapshot) {
    val stats = snapshot.stats
    val total = stats.total
    TuanJiCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatLine("记账笔数") {
                Text("${total.recordCount} 笔", style = LocalTuanJiDesign.current.amountRowStyle, fontWeight = FontWeight.Bold)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("支出" to total.grossExpenseCount, "收入" to total.incomeCount, "冲减" to total.offsetCount)
                    .forEach { (label, count) ->
                        Text("$label $count 笔", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
            }
            HorizontalDivider(color = LocalTuanJiColors.current.cardBorder)
            val average = if (snapshot.period.granularity == StatsGranularity.YEAR) "月均支出" else "日均支出"
            Column {
                StatLine(average) {
                    if (StatsMetric.EXPENSE.recorded(total) == null) Text("暂无") else StatsAmount(snapshot.averageExpense)
                }
                Text(snapshot.period.averageBasis, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val peak = stats.peakDay?.let { " · ${it.shortDay()}" }.orEmpty()
            StatLine("单日最高支出$peak") {
                stats.peakDayCents?.let { StatsAmount(it) } ?: Text("暂无")
            }
            StatLine("最大单笔支出") {
                snapshot.largestExpense?.let { StatsAmount(it) } ?: Text("暂无")
            }
        }
    }
}

@Composable
internal fun StatsComparisonCard(snapshot: StatsSnapshot) {
    val period = snapshot.period
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    TuanJiCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(period.comparisonLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (period.monthToDate) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("截至${period.comparisonEnd.shortDay()}", style = MaterialTheme.typography.labelMedium, color = muted)
                    Text("上月截至${period.previousEnd.shortDay()}", style = MaterialTheme.typography.labelMedium, color = muted)
                }
            }
            when {
                snapshot.comparable.recordCount == 0 -> Text("本期暂无可比记录", color = muted)
                snapshot.previous.recordCount == 0 -> Text("上期无记录", color = muted)
                else -> {
                    ChangeLine(StatsMetric.EXPENSE, snapshot.expenseChange)
                    ChangeLine(StatsMetric.INCOME, snapshot.incomeChange)
                    ChangeLine(StatsMetric.BALANCE, snapshot.balanceChange)
                    if (snapshot.previous.netExpenseCents < 0L && snapshot.expenseChange.difference != null) {
                        Text(NEGATIVE_EXPENSE_BASE,
                            style = MaterialTheme.typography.labelMedium, color = muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun changeColor(metric: StatsMetric, delta: Long): Color {
    val ext = LocalTuanJiColors.current
    if (delta == 0L) return MaterialTheme.colorScheme.onSurface
    val improved = if (metric == StatsMetric.EXPENSE) delta < 0 else delta > 0
    return if (improved) ext.incomeColor else ext.expenseColor
}

@Composable
private fun ChangeLine(metric: StatsMetric, change: AmountChange) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    StatLine(metric.label) {
        val delta = change.difference
        if (delta == null) {
            val message = when {
                change.current == null && change.previous == null -> "两期均无记录"
                change.previous == null -> "上期无记录"
                else -> "本期暂无可比记录"
            }
            Text(message, style = MaterialTheme.typography.labelLarge, color = muted)
            return@StatLine
        }
        val rate = change.percent
        val caption = when {
            rate == null -> "上期净额为零"
            metric == StatsMetric.BALANCE && change.involvesNegative -> null
            else -> changeRateLabel(rate, delta)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (delta == 0L) Text("持平", fontWeight = FontWeight.Bold)
            else StatsAmount(delta, showPlus = true, color = changeColor(metric, delta))
            if (caption != null) Text(caption, style = MaterialTheme.typography.labelLarge, color = muted)
        }
    }
}

private data class TrendPoint(val tick: String, val label: String, val value: Long?, val previous: Long?)

@Composable
internal fun StatsTrendCard(
    snapshot: StatsSnapshot,
    metric: StatsMetric,
    compare: Boolean,
    highlighted: Int?,
    onMetric: (StatsMetric) -> Unit,
    onCompare: (Boolean) -> Unit,
    onSelect: (Int) -> Unit
) {
    val period = snapshot.period
    val yearly = period.granularity == StatsGranularity.YEAR
    val points = remember(snapshot, metric) {
        snapshot.buckets.mapIndexed { index, bucket ->
            val date = bucket.date
            val tick = when (period.granularity) {
                StatsGranularity.WEEK -> "一二三四五六日"[index].toString()
                StatsGranularity.MONTH -> date.dayOfMonth.toString().padStart(2, '0')
                StatsGranularity.YEAR -> "${date.monthValue}月"
            }
            val label = if (yearly) "${date.year}年${date.monthValue}月" else date.shortDay()
            TrendPoint(tick, label, metric.recorded(bucket.current), metric.recorded(bucket.previous))
        }
    }
    val index = highlighted?.coerceIn(points.indices) ?: points.indices.maxBy { i ->
        points[i].value?.let(::abs) ?: -1L
    }
    val active = points[index]
    val average = metric.recorded(snapshot.stats.total)?.let(period::average)
    val colors = MaterialTheme.colorScheme
    val ext = LocalTuanJiColors.current
    val negativeColor = if (metric == StatsMetric.EXPENSE) ext.incomeColor else ext.expenseColor
    val barColor = when (metric) {
        StatsMetric.EXPENSE -> colors.primary
        StatsMetric.INCOME -> ext.incomeColor
        StatsMetric.BALANCE -> colors.tertiary
    }
    TuanJiCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (yearly) "每月趋势" else "每日趋势", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            StatsOptions(StatsMetric.entries, metric, { it.label }, onMetric)
        }
        FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (average != null) Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Spacer(Modifier.width(22.dp).height(2.dp).drawWithCache {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                        onDrawBehind {
                            drawLine(colors.onSurfaceVariant, Offset(0f, center.y), Offset(size.width, center.y),
                                1.dp.toPx(), pathEffect = dash)
                        }
                    })
                    Text(if (yearly) "月均线" else "日均线", style = MaterialTheme.typography.labelMedium)
                    StatsAmount(average)
                }
                Text(period.averageBasis, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            Row(
                Modifier.heightIn(min = 48.dp).toggleable(compare, role = Role.Switch, onValueChange = onCompare),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Text("对比上期", style = MaterialTheme.typography.labelLarge)
                TuanJiSwitch(checked = compare, onCheckedChange = null)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (compare) {
            Text("${active.label} · ${period.comparisonLabel}", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            val current = active.value
            val previous = active.previous
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TrendReading("本期", current, if (current != null && current < 0) negativeColor else barColor, false)
                TrendReading("上期", previous,
                    if (previous != null && previous < 0) negativeColor else colors.onSurfaceVariant, true)
                if (current != null && previous != null) {
                    val delta = current - previous
                    Column {
                        Text("差额", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        StatsAmount(delta, showPlus = true, color = changeColor(metric, delta))
                    }
                }
            }
            val bucket = snapshot.buckets[index]
            val note = when {
                bucket.date > period.comparisonEnd -> "所选日期晚于今天，不计入同期比较。"
                bucket.previousDate == null -> "上月没有这一天。"
                current == null -> "本期所选时段无记录。"
                previous == null -> "上期对应时段无记录。"
                else -> null
            }
            if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            val last = period.previousEnd.dayOfMonth
            if (period.granularity == StatsGranularity.MONTH && last > points.size) {
                val days = if (last == points.size + 1) "${last}日" else "${points.size + 1}日至${last}日"
                Text("上月${days}仅计入合计。", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        } else {
            StatLine(active.label) {
                val amount = active.value
                if (amount == null) Text("暂无记录", color = colors.onSurfaceVariant)
                else StatsAmount(amount, color = if (amount < 0) negativeColor else barColor)
            }
        }
        TrendBars(points, index, average, compare, barColor, negativeColor, onSelect)
    }
}

@Composable
private fun TrendReading(label: String, amount: Long?, color: Color, outlined: Boolean) {
    val shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Spacer(Modifier.width(if (outlined) 7.dp else 10.dp).height(14.dp).then(
                if (outlined) Modifier.border(LocalTuanJiDesign.current.cardBorderWidth, color, shape) else Modifier.background(color, shape)
            ))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (amount == null) Text("—") else StatsAmount(amount, color = color)
    }
}

@Composable
private fun TrendBars(
    points: List<TrendPoint>,
    index: Int,
    average: Long?,
    compare: Boolean,
    barColor: Color,
    negativeColor: Color,
    onSelect: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val latestSelect = rememberUpdatedState(onSelect)
    val focus = points[index]
    val description = buildString {
        append("${focus.label}，本期" + (focus.value?.let { FormatUtils.formatYuan(it) } ?: "无记录"))
        if (compare) append("，上期" + (focus.previous?.let { FormatUtils.formatYuan(it) } ?: "无记录"))
    }
    Spacer(
        Modifier.fillMaxWidth().height(155.dp)
            .pointerInput(points.size) {
                detectTapGestures { tap ->
                    latestSelect.value((tap.x * points.size / size.width).toInt().coerceIn(points.indices))
                }
            }
            .semantics {
                contentDescription = "收支趋势"
                stateDescription = description
                setProgress { value ->
                    onSelect(value.roundToInt().coerceIn(points.indices))
                    true
                }
            }
            .progressSemantics(index.toFloat(), 0f..points.lastIndex.toFloat(), points.size - 2)
            .drawWithCache {
                val values = points.map { it.value ?: 0L } + if (compare) points.mapNotNull { it.previous } else emptyList()
                val low = values.min().coerceAtMost(0L).toDouble()
                val high = values.max().coerceAtLeast(if (low == 0.0) 1L else 0L).toDouble()
                val inset = 10.dp.toPx()
                val scale = (size.height - 2 * inset) / (high - low)
                fun y(value: Long) = inset + ((high - value) * scale).toFloat()
                val zero = y(0L)
                val slot = size.width / points.size
                val width = (slot * if (compare) 0.40f else 0.56f).coerceAtMost(16.dp.toPx())
                val gap = width * 0.25f
                val priorWidth = width * 0.7f
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                val stroke = 1.dp.toPx()
                val selectedColor = barColor.copy(alpha = 0.11f)
                // 本期实心，上期空心。月视图按实际柱宽收窄描边，保留空心区域。
                val bars = buildList {
                    points.forEachIndexed { i, point ->
                        val center = (i + 0.5f) * slot
                        fun bar(amount: Long?, x: Float, w: Float, prior: Boolean) {
                            if (amount == null || amount == 0L) return
                            val height = abs(y(amount) - zero).coerceAtLeast(stroke)
                            val top = if (amount > 0) zero - height else zero
                            val color = when {
                                amount < 0 -> negativeColor
                                prior -> colors.onSurfaceVariant
                                else -> barColor
                            }
                            add(TrendBar(Offset(x, top), Size(w, height), CornerRadius(w / 2), color))
                            if (prior) {
                                val edge = minOf(1.5.dp.toPx(), w * 0.24f)
                                val innerWidth = w - 2 * edge
                                if (height > 2 * edge) add(TrendBar(Offset(x + edge, top + edge),
                                    Size(innerWidth, height - 2 * edge), CornerRadius(innerWidth / 2), colors.surface))
                            }
                        }
                        val left = center - if (compare) (width + gap + priorWidth) / 2 else width / 2
                        bar(point.value, left, width, prior = false)
                        if (compare) bar(point.previous, left + width + gap, priorWidth, prior = true)
                    }
                }
                val averageY = average?.let(::y)
                onDrawBehind {
                    drawRoundRect(selectedColor, Offset(index * slot, 0f), Size(slot, size.height), CornerRadius(slot / 4))
                    drawLine(colors.outline, Offset(0f, zero), Offset(size.width, zero), stroke)
                    for (bar in bars) drawRoundRect(bar.color, bar.origin, bar.size, bar.radius)
                    if (averageY != null) drawLine(colors.onSurfaceVariant, Offset(0f, averageY),
                        Offset(size.width, averageY), stroke, pathEffect = dash)
                }
            }
    )
    // 整张图可选任意日期。横轴只放能容纳 48dp 触控区的刻度。
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val capacity = (maxWidth / 48.dp).toInt().coerceIn(2, points.size)
        // 一周放不下七个完整热区时，隔日标注，避免只跳过周四。
        val count = if (points.size == 7 && capacity in 4..6) 4 else capacity
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(count) { tick ->
                val i = (tick * points.lastIndex.toFloat() / (count - 1)).roundToInt()
                Box(
                    Modifier.width(48.dp).heightIn(min = 48.dp)
                        .clickable { onSelect(i) }.semantics { selected = i == index },
                    contentAlignment = when {
                        points.size <= 12 -> Alignment.Center
                        i == 0 -> Alignment.CenterStart
                        i == points.lastIndex -> Alignment.CenterEnd
                        else -> Alignment.Center
                    }
                ) {
                    Text(points[i].tick, style = MaterialTheme.typography.labelSmall,
                        autoSize = TextAutoSize.StepBased(8.sp, 12.sp), maxLines = 1,
                        color = if (i == index) colors.primary else colors.onSurfaceVariant)
                }
            }
        }
    }
}

private data class TrendBar(val origin: Offset, val size: Size, val radius: CornerRadius, val color: Color)

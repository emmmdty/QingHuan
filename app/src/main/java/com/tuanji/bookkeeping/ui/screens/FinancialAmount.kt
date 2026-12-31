package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.domain.FormatUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em

private val yuanAmount = Regex("""¥[+−-]?[0-9,]+(?:\.[0-9]+)?""")

/** 逐笔处理金额，让同一行的单位、说明和下一笔金额保留原字号。 */
internal fun financialAmount(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    for (match in yuanAmount.findAll(text)) {
        val symbol = match.range.first
        val end = match.range.last + 1
        addStyle(SpanStyle(fontSize = 0.72.em), symbol, symbol + 1)
        styleDigits(text, symbol + 1, end)
        addStyle(SpanStyle(fontFeatureSettings = "tnum"), symbol, end)
    }
}

internal fun financialDelta(cents: Long): AnnotatedString = buildAnnotatedString {
    val value = FormatUtils.formatYuan(cents, showPlus = true).replace("¥", "")
    append(value)
    styleDigits(value, 0, value.length)
    addStyle(SpanStyle(fontFeatureSettings = "tnum"), 0, value.length)
}

private fun AnnotatedString.Builder.styleDigits(text: String, start: Int, end: Int) {
    val fraction = text.indexOf('.', start).takeIf { it in start until end } ?: end
    if (fraction < end) addStyle(SpanStyle(fontSize = 0.76.em), fraction, end)
    addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, fraction)
}

internal data class SummaryMetric(
    val label: String,
    val value: String,
    val color: Color = Color.Unspecified,
    val action: (() -> Unit)? = null
)

/** 按实际字宽判断等分列能否容纳完整金额，包括符号、小数和系统字号。 */
@Composable
internal fun AmountSummary(
    metrics: List<SummaryMetric>,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    valueColor: Color = LocalContentColor.current
) {
    val measure = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium
    val valueStyle = LocalTuanJiDesign.current.amountRowStyle.copy(fontWeight = FontWeight.Bold)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cellWidth = (constraints.maxWidth - with(androidx.compose.ui.platform.LocalDensity.current) {
            8.dp.roundToPx() * (metrics.size - 1)
        }) / metrics.size
        val stacked = metrics.any {
            measure.measure(financialAmount(it.value), valueStyle, softWrap = false).size.width > cellWidth ||
                measure.measure(it.label, labelStyle, softWrap = false).size.width > cellWidth
        }
        val cells: @Composable () -> Unit = {
            metrics.forEachIndexed { index, metric ->
                val action = metric.action
                val touch = if (action != null) Modifier.heightIn(min = 48.dp).clickable(onClick = action) else Modifier
                val color = if (metric.color == Color.Unspecified) valueColor else metric.color
                if (stacked) {
                    FlowRow(
                        Modifier.fillMaxWidth().then(touch),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(metric.label, style = labelStyle, color = labelColor)
                        Text(financialAmount(metric.value), style = valueStyle, color = color)
                    }
                } else {
                    Column(
                        Modifier.then(touch),
                        horizontalAlignment = when (index) {
                            0 -> Alignment.Start
                            metrics.lastIndex -> Alignment.End
                            else -> Alignment.CenterHorizontally
                        },
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(metric.label, style = labelStyle, color = labelColor)
                        Text(financialAmount(metric.value), style = valueStyle, color = color)
                    }
                }
            }
        }
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { cells() }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) { cells() }
        }
    }
}

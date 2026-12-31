package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.ui.theme.categoryColor
import com.tuanji.bookkeeping.ui.theme.progressInk
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BudgetMath
import com.tuanji.bookkeeping.domain.BudgetStatus
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiHeroCard
import com.tuanji.bookkeeping.ui.theme.TuanJiProgressBar
import com.tuanji.bookkeeping.ui.theme.defaultTuanJiProgressTrackColor
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import com.tuanji.bookkeeping.ui.components.LocalToday
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth

@Composable
fun BudgetProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    strokeWidth: Dp = 6.dp,
    trackColor: Color = defaultTuanJiProgressTrackColor(),
    content: @Composable () -> Unit = {}
) {
    val ink = progressInk(color, MaterialTheme.colorScheme)
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val sweep = 360f * progress.coerceIn(0f, 1f)
            // 在环的两端露出卡底，避免轨道与进度色相近时丢失分界。
            val gap = if (sweep == 0f) 0f else minOf((360f - sweep) / 4, 360f * 4.dp.toPx() / (Math.PI.toFloat() * arcSize.width))
            if (360f - sweep > gap * 2) {
                drawArc(
                    color = trackColor,
                    startAngle = -90f + sweep + gap,
                    sweepAngle = 360f - sweep - 2 * gap,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt)
                )
            }
            if (sweep > 0f) {
                drawArc(
                    color = ink,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt)
                )
            }
        }
        content()
    }
}

@Composable
private fun budgetStatusColor(status: BudgetStatus, normalColor: Color, warningColor: Color, overColor: Color): Color =
    when (status) {
        BudgetStatus.NORMAL -> normalColor
        BudgetStatus.WARNING -> warningColor
        BudgetStatus.OVER -> overColor
    }

/**
 * 预算管理全屏子页（挂载于路由栈，非 Dialog 弹窗）：
 * 月度总预算进度环 + 剩余每日可消费 + 分类预算列表（全部账本口径，已扣除退款/报销冲减）。
 */
@Composable
fun BudgetOverviewPage(
    state: TuanJiUiState,
    initialYear: Int,
    initialMonthZeroBased: Int,
    observeEntitiesInRange: (Long, Long, Long?) -> Flow<List<TransactionEntity>>,
    onSetBudget: (yearMonth: String, categoryId: Long, cents: Long) -> Unit,
    onCopyPreviousMonthBudget: (yearMonth: String) -> Unit,
    onDismiss: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val today by LocalToday.current
    val targetMonth = remember(initialYear, initialMonthZeroBased) {
        YearMonth.of(initialYear, initialMonthZeroBased + 1)
    }
    val monthKey = remember(targetMonth) { targetMonth.toString() }
    val previousMonth = remember(targetMonth) { targetMonth.minusMonths(1) }
    val previousMonthKey = remember(previousMonth) { previousMonth.toString() }
    val (monthStart, monthEnd) = remember(initialYear, initialMonthZeroBased) {
        FormatUtils.monthRange(initialYear, initialMonthZeroBased)
    }
    val catMap = remember(state.allCategories) { state.allCategories.associateBy { it.id } }

    val monthTxsFlow = remember(monthStart, monthEnd) {
        observeEntitiesInRange(monthStart, monthEnd, null)
    }
    val monthTxs: List<TransactionEntity> by monthTxsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val summary = remember(monthTxs) { LedgerMath.summarize(monthTxs) }
    val l1Totals = remember(monthTxs, catMap) {
        LedgerMath.categoryTotalsByL1(monthTxs, catMap, RootType.EXPENSE).associateBy { it.categoryId }
    }

    val totalBudgetCents = state.budgets
        .firstOrNull { it.yearMonth == monthKey && it.categoryId == 0L }?.amountCents ?: 0L
    val totalProgress = BudgetMath.progress(totalBudgetCents, summary.netExpenseCents, today, targetMonth)

    val categoryBudgets = remember(state.budgets, catMap, monthKey) {
        state.budgets
            .filter { it.yearMonth == monthKey && it.categoryId != 0L }
            .mapNotNull { budget ->
                val cat = catMap[budget.categoryId]
                if (cat != null && cat.rootType == RootType.EXPENSE && cat.parentId == null) budget to cat else null
            }
            .sortedBy { it.second.sortOrder }
    }
    val budgetedCategoryIds = remember(categoryBudgets) { categoryBudgets.map { it.first.categoryId }.toSet() }
    val availableCategories = remember(state.categories, budgetedCategoryIds) {
        state.categories.filter {
            it.rootType == RootType.EXPENSE && it.parentId == null && it.id !in budgetedCategoryIds
        }
    }
    val hasPrevMonthBudget = remember(state.budgets, previousMonthKey) {
        state.budgets.any { it.yearMonth == previousMonthKey && it.amountCents > 0L }
    }
    val monthHasAnyBudget = totalBudgetCents > 0L || categoryBudgets.isNotEmpty()

    var editingTotal by remember { mutableStateOf(false) }
    var pickingCategory by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }

    val normalColor = MaterialTheme.colorScheme.primary
    val warningColor = ext.warningColor
    val overColor = MaterialTheme.colorScheme.error

    com.tuanji.bookkeeping.ui.components.SettingsScaffold(
        title = "预算管理",
        subtitle = "${targetMonth.year}年${targetMonth.monthValue}月 · 全部账本 · 已扣冲减",
        onBack = onDismiss,
        scrollable = false
    ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!monthHasAnyBudget && hasPrevMonthBudget) {
                    item {
                        TuanJiCard(contentPadding = PaddingValues(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "本月尚未设置预算，可一键沿用上月",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { onCopyPreviousMonthBudget(monthKey) },
                                    shape = RoundedCornerShape(design.buttonCorner),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("沿用上月预算", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // 总预算卡片
                item {
                    TuanJiHeroCard(contentPadding = PaddingValues(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("月度总预算", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { editingTotal = true }) {
                                Text(if (totalBudgetCents > 0L) "修改" else "设置")
                            }
                        }
                        if (totalProgress != null) {
                            val ringColor = budgetStatusColor(totalProgress.status, normalColor, warningColor, overColor)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                BudgetProgressRing(
                                    progress = totalProgress.ratio,
                                    color = ringColor,
                                    size = 124.dp,
                                    strokeWidth = 11.dp
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            "${totalProgress.percentUsed}%",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = ringColor,
                                            maxLines = 1
                                        )
                                        Text(
                                            "已用",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        financialAmount("已用 ${FormatUtils.formatYuan(totalProgress.spentCents)}"),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        financialAmount("预算 ${FormatUtils.formatYuan(totalProgress.budgetCents)}"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (totalProgress.overBudget) {
                                        Text(
                                            financialAmount("已超支 ${FormatUtils.formatYuan(-totalProgress.remainingCents)}"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = overColor
                                        )
                                    } else {
                                        Text(
                                            financialAmount("剩余 ${FormatUtils.formatYuan(totalProgress.remainingCents)}"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    val totalDailyAvailable = totalProgress.dailyAvailableCents
                                    if (totalProgress.remainingDays != null && totalDailyAvailable != null) {
                                        Text(
                                            financialAmount("剩余 ${totalProgress.remainingDays} 天 · 每日可用 ${FormatUtils.formatYuan(totalDailyAvailable)}"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Text(
                                            "非当前月，仅显示当月结算",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (totalProgress.overBudget) {
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    color = overColor.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(design.chipCorner),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        financialAmount("本月总预算已超支 ${FormatUtils.formatYuan(-totalProgress.remainingCents)}，后续消费请留意。"),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = overColor,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        } else {
                            Text(
                                "还没有设置月度总预算。设置后会在账单页显示进度环与剩余每日可消费。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { editingTotal = true },
                                shape = RoundedCornerShape(design.buttonCorner),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("设置月度总预算")
                            }
                        }
                    }
                }

                // 分类预算标题
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("分类预算", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        TextButton(
                            onClick = { pickingCategory = true },
                            enabled = availableCategories.isNotEmpty()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("添加分类")
                        }
                    }
                }

                if (categoryBudgets.isEmpty()) {
                    item {
                        TuanJiCard(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = if (availableCategories.isNotEmpty()) ({ pickingCategory = true }) else null
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "按一级分类单独设限",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "餐饮、交通等分类超支前提前提醒",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (availableCategories.isNotEmpty()) {
                                    com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                                        text = "去添加",
                                        leadingIcon = Icons.Rounded.Add,
                                        onClick = { pickingCategory = true },
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        horizontalPadding = 12.dp,
                                        verticalPadding = 6.dp
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(categoryBudgets, key = { it.first.categoryId }) { (budget, cat) ->
                        val spent = l1Totals[cat.id]?.netAmountCents ?: 0L
                        val progress = BudgetMath.progress(budget.amountCents, spent, today, targetMonth)
                        val ringColor = if (progress != null) {
                            budgetStatusColor(progress.status, normalColor, warningColor, overColor)
                        } else categoryColor(cat.colorHex)
                        TuanJiCard(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { editingCategory = cat }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BudgetProgressRing(
                                    progress = progress?.ratio ?: 0f,
                                    color = ringColor,
                                    size = 56.dp,
                                    strokeWidth = 5.dp
                                ) {
                                    CartoonIconBadge(cat.iconKey, cat.colorHex, size = 30.dp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            cat.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            financialAmount("${FormatUtils.formatYuan(spent)} / ${FormatUtils.formatYuan(budget.amountCents)}"),
                                            style = design.amountRowStyle,
                                            color = if (progress?.overBudget == true) overColor else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (progress != null) {
                                        val detail = buildString {
                                            if (progress.overBudget) {
                                                append("已超支 ${FormatUtils.formatYuan(-progress.remainingCents)}")
                                            } else {
                                                append("剩 ${FormatUtils.formatYuan(progress.remainingCents)}")
                                            }
                                            val dailyAvailable = progress.dailyAvailableCents
                                            if (progress.remainingDays != null && dailyAvailable != null) {
                                                append(" · 日均可用 ${FormatUtils.formatYuan(dailyAvailable)}")
                                            }
                                        }
                                        Text(
                                            financialAmount(detail),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (progress.overBudget) overColor else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        TuanJiProgressBar(
                                            progress = { progress.ratio },
                                            color = ringColor,
                                            height = 5.dp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }

    if (editingTotal) {
        BudgetAmountEditDialog(
            title = "${targetMonth.year}年${targetMonth.monthValue}月 · 总预算",
            currentCents = totalBudgetCents,
            hint = "输入该月计划支出上限；留空或填 0 将关闭该月总预算，其他月份不受影响。",
            onDismiss = { editingTotal = false },
            onSave = { cents ->
                onSetBudget(monthKey, 0L, cents)
                editingTotal = false
            }
        )
    }

    editingCategory?.let { cat ->
        val existing = state.budgets.firstOrNull { it.yearMonth == monthKey && it.categoryId == cat.id }?.amountCents ?: 0L
        BudgetAmountEditDialog(
            title = "${cat.name} · ${targetMonth.year}年${targetMonth.monthValue}月",
            currentCents = existing,
            hint = "只统计该一级分类在该月的净支出（已扣退款/报销）；留空或填 0 将移除该分类该月预算。",
            onDismiss = { editingCategory = null },
            onSave = { cents ->
                onSetBudget(monthKey, cat.id, cents)
                editingCategory = null
            }
        )
    }

    if (pickingCategory) {
        TuanJiAlertDialog(
            onDismissRequest = { pickingCategory = false },
            title = { Text("选择要设预算的一级分类") },
            text = {
                if (availableCategories.isEmpty()) {
                    Text("所有支出一级分类都已设置预算")
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(availableCategories, key = { it.id }) { cat ->
                            Surface(
                                shape = RoundedCornerShape(design.chipCorner),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(design.chipCorner))
                                    .clickable {
                                        pickingCategory = false
                                        editingCategory = cat
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CartoonIconBadge(cat.iconKey, cat.colorHex, size = 34.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(cat.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { pickingCategory = false }
                ) { Text("关闭") }
            }
        )
    }
}

@Composable
private fun BudgetAmountEditDialog(
    title: String,
    currentCents: Long,
    hint: String,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit
) {
    val design = LocalTuanJiDesign.current
    var input by remember {
        mutableStateOf(if (currentCents > 0L) FormatUtils.formatPlainYuan(currentCents) else "")
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; errorMsg = null },
                    label = { Text("每月预算（元）") },
                    placeholder = { Text("例如 3000") },
                    singleLine = true,
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { m -> { Text(m) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(design.buttonCorner),
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = {
                    if (input.isBlank()) {
                        onSave(0L)
                    } else {
                        val cents = FormatUtils.parseYuanToCents(input)
                        if (cents == null || cents < 0L) {
                            errorMsg = "请输入有效金额"
                        } else {
                            onSave(cents)
                        }
                    }
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = onDismiss
            ) { Text("取消") }
        }
    )
}

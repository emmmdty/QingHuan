package com.tuanji.bookkeeping.ui.screens

import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.foundation.lazy.rememberLazyListState
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import com.tuanji.bookkeeping.ui.theme.TuanJiFilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.KeyboardOptions
import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiDateSelectorRow

@Composable
fun RecurringBillsDialog(
    state: TuanJiUiState,
    onSaveRule: (RecurringBillEntity) -> Unit,
    onConfirmOccurrence: (RecurringOccurrenceEntity, Long?) -> Unit,
    onUndoOccurrence: (RecurringOccurrenceEntity) -> Unit,
    onSkipOccurrence: (RecurringOccurrenceEntity) -> Unit,
    onCancelRule: (RecurringBillEntity) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    var showForm by remember { mutableStateOf(false) }
    var pendingCancelRule by remember { mutableStateOf<RecurringBillEntity?>(null) }
    var pendingVariableOccurrence by remember { mutableStateOf<RecurringOccurrenceEntity?>(null) }
    var pendingSkipOccurrence by remember { mutableStateOf<RecurringOccurrenceEntity?>(null) }
    LaunchedEffect(Unit) { onRefresh() }
    val pendingOccurrences = state.recurringOccurrences.filter { it.status == RecurringOccurrenceStatus.PENDING }
    val resolvedOccurrences = state.recurringOccurrences.filter { it.status != RecurringOccurrenceStatus.PENDING }.take(8)
    val rulesById = remember(state.recurringBills) { state.recurringBills.associateBy { it.id } }
    SettingsScaffold(
        title = "周期账单",
        subtitle = "到期后列为待确认，确认后才记入账本",
        onBack = onDismiss,
        scrollable = false,
        actions = {
            Box(Modifier.padding(end = 10.dp)) {
                com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                    text = "新增周期账单",
                    onClick = { showForm = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    horizontalPadding = 12.dp,
                    verticalPadding = 7.dp
                )
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                    if (pendingOccurrences.isNotEmpty()) {
                        item {
                            Text("待确认预期（${pendingOccurrences.size}）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        items(pendingOccurrences, key = { "occ_pending_${it.id}" }) { occ ->
                            OccurrenceCard(
                                occurrence = occ,
                                accountLabel = rulesById[occ.ruleId]?.accountLabel.orEmpty(),
                                onConfirm = {
                                    if (occ.amountCents <= 0L) {
                                        pendingVariableOccurrence = occ
                                    } else {
                                        onConfirmOccurrence(occ, null)
                                    }
                                },
                                onSkip = { pendingSkipOccurrence = occ }
                            )
                        }
                    }
                    if (state.recurringBills.isNotEmpty()) {
                        item {
                            Text("规则", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        items(state.recurringBills, key = { "rule_${it.id}" }) { rule ->
                            com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            if (rule.accountLabel.isNotBlank()) "${rule.title} · ${rule.accountLabel}" else rule.title,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            financialAmount("${cycleLabel(rule.cycle, rule.intervalCount)} · ${if (rule.variableAmount) "可变金额（确认时填写）" else FormatUtils.formatYuan(rule.amountCents)} · ${if (rule.enabled) "生效中" else "已取消"}"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "首次到期：${FormatUtils.formatFullDate(rule.startAtMillis)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (rule.enabled) {
                                        com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                                            text = "取消续费",
                                            onClick = { pendingCancelRule = rule },
                                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                            contentColor = MaterialTheme.colorScheme.error,
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp
                                        )
                                    }
                                }
                            }
                        }
                    } else if (pendingOccurrences.isEmpty()) {
                        item {
                            com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { showForm = true }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("暂无周期账单", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "房租、工资、会员等固定收支可按周/月自动提醒入账",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                                        text = "去新增",
                                        onClick = { showForm = true },
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        horizontalPadding = 12.dp,
                                        verticalPadding = 6.dp
                                    )
                                }
                            }
                        }
                    }
                    if (resolvedOccurrences.isNotEmpty()) {
                        item {
                            Text("最近记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        items(resolvedOccurrences, key = { "occ_resolved_${it.id}" }) { occ ->
                            com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(occ.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            financialAmount("${occ.status.label} · ${FormatUtils.formatFullDate(occ.dueAtMillis)} · ${if (occ.amountCents > 0L) FormatUtils.formatYuan(occ.amountCents) else "金额待填写"}"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (occ.status == RecurringOccurrenceStatus.CONFIRMED) {
                                        TextButton(onClick = { onUndoOccurrence(occ) }) { Text("撤销") }
                                    }
                                }
                            }
                        }
                    }
        }
    }

    if (showForm) {
        RecurringBillFormDialog(
            state = state,
            onDismiss = { showForm = false },
            onSave = { rule ->
                onSaveRule(rule)
                showForm = false
            }
        )
    }

    pendingCancelRule?.let { rule ->
        TuanJiConfirmDialog(
            title = "取消续费规则？",
            message = "取消「${rule.title}」后不再生成后续预期，未确认预期会标记为已取消；已入账记录保留。",
            confirmText = "确认取消",
            isDestructive = true,
            onConfirm = {
                pendingCancelRule = null
                onCancelRule(rule)
            },
            onDismiss = { pendingCancelRule = null }
        )
    }

    pendingVariableOccurrence?.let { occ ->
        VariableOccurrenceAmountDialog(
            occurrence = occ,
            onDismiss = { pendingVariableOccurrence = null },
            onConfirm = { cents ->
                pendingVariableOccurrence = null
                onConfirmOccurrence(occ, cents)
            }
        )
    }

    pendingSkipOccurrence?.let { occ ->
        TuanJiConfirmDialog(
            title = "跳过本期预期？",
            message = "将把「${occ.title}」本期标记为已跳过（不入账），本期内无法恢复为待确认，后续周期仍会继续生成。",
            confirmText = "跳过本期（不入账）",
            isDestructive = true,
            onConfirm = {
                pendingSkipOccurrence = null
                onSkipOccurrence(occ)
            },
            onDismiss = { pendingSkipOccurrence = null }
        )
    }
}

@Composable
private fun VariableOccurrenceAmountDialog(
    occurrence: RecurringOccurrenceEntity,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    var amountText by remember(occurrence.id) { mutableStateOf("") }
    var error by remember(occurrence.id) { mutableStateOf<String?>(null) }
    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("填写本期实际金额") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${occurrence.title} · 到期 ${FormatUtils.formatFullDate(occurrence.dueAtMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12); error = null },
                    label = { Text("实际金额（元）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
            }
        },
        confirmButton = {
            Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                val cents = when (val parsed = MoneyParser.parseToCents(amountText)) {
                    is MoneyParseResult.Ok -> parsed.cents
                    is MoneyParseResult.Rejected -> {
                        error = "金额无效：${parsed.reason}"
                        null
                    }
                }
                if (cents == null || cents <= 0L) {
                    if (error == null) error = "请输入大于 0 的金额"
                } else {
                    onConfirm(cents)
                }
            }) { Text("确认入账") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun OccurrenceCard(
    occurrence: RecurringOccurrenceEntity,
    accountLabel: String = "",
    onConfirm: () -> Unit,
    onSkip: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                if (accountLabel.isNotBlank()) "${occurrence.title} · $accountLabel" else occurrence.title,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                financialAmount("到期 ${FormatUtils.formatFullDate(occurrence.dueAtMillis)} · ${if (occurrence.amountCents > 0L) FormatUtils.formatYuan(occurrence.amountCents) else "金额待填写"}"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onSkip, modifier = Modifier.height(48.dp)) { Text("跳过本期（不入账）") }
                Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = onConfirm, modifier = Modifier.height(48.dp)) { Text("确认入账") }
            }
        }
    }
}

private fun cycleLabel(cycle: RecurringCycle, interval: Int): String {
    if (cycle == RecurringCycle.CUSTOM_DAYS) return "每 $interval 天"
    val base = cycle.label
    return if (interval <= 1) base else "每 $interval ${cycle.label.removePrefix("每")}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecurringBillFormDialog(
    state: TuanJiUiState,
    onDismiss: () -> Unit,
    onSave: (RecurringBillEntity) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var accountLabel by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var rootType by remember { mutableStateOf(RootType.EXPENSE) }
    var cycle by remember { mutableStateOf(RecurringCycle.MONTHLY) }
    var intervalText by remember { mutableStateOf("1") }
    var variableAmount by remember { mutableStateOf(false) }
    var startAtMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val candidates = remember(state.categories, rootType) {
        state.categories.filter { it.rootType == rootType && !it.isArchived }
    }
    var categoryId by remember(rootType, candidates) {
        mutableLongStateOf(candidates.firstOrNull { it.parentId != null }?.id ?: candidates.firstOrNull()?.id ?: 0L)
    }

    val list = rememberLazyListState()
    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增周期账单") },
        text = {
            Column(Modifier.heightIn(max = 440.dp)) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("名称") },
                            placeholder = { Text("如 ChatGPT Plus / 视频会员") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            enabled = !variableAmount,
                            label = { Text("金额（元）") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        TuanJiFilterChip(
                            selected = variableAmount,
                            onClick = { variableAmount = !variableAmount; errorText = null },
                            leadingIcon = {
                                Icon(if (variableAmount) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, null)
                            },
                            label = { Text("可变金额") }
                        )
                    }
                    if (variableAmount) item { Text("到期确认时再填实际金额。") }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RootType.entries.forEach { rt ->
                                TuanJiFilterChip(
                                    selected = rootType == rt,
                                    onClick = { rootType = rt },
                                    label = { Text(rt.label) }
                                )
                            }
                        }
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RecurringCycle.entries.forEach { c ->
                                TuanJiFilterChip(
                                    selected = cycle == c,
                                    onClick = {
                                        cycle = c
                                        intervalText = intervalText.take(if (c == RecurringCycle.CUSTOM_DAYS) 4 else 2)
                                        errorText = null
                                    },
                                    label = { Text(c.label) }
                                )
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { intervalText = it.filter { ch -> ch.isDigit() }.take(if (cycle == RecurringCycle.CUSTOM_DAYS) 4 else 2) },
                            label = { Text(if (cycle == RecurringCycle.CUSTOM_DAYS) "间隔天数（1–3660）" else "间隔期数（1–99）") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        Text("分类", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            candidates.forEach { cat ->
                                TuanJiFilterChip(
                                    selected = categoryId == cat.id,
                                    onClick = { categoryId = cat.id },
                                    label = { Text(cat.name, maxLines = 1) }
                                )
                            }
                        }
                    }
                    item {
                        TuanJiDateSelectorRow(
                            label = "首次到期日",
                            selectedMillis = startAtMillis,
                            onDateMillisChanged = { startAtMillis = it }
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = accountLabel,
                            onValueChange = { accountLabel = it.take(48) },
                            label = { Text("账号标签（选填，区分多账号）") },
                            placeholder = { Text("如 主号、工作号") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (errorText != null) {
                        item {
                            Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (list.canScrollForward) {
                    HorizontalDivider()
                    FormScrollHint(Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            Button(modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                if (title.isBlank()) {
                    errorText = "请填写名称"
                    return@Button
                }
                val cents = if (variableAmount) {
                    0L
                } else {
                    when (val parsed = MoneyParser.parseToCents(amountText)) {
                        is MoneyParseResult.Ok -> parsed.cents
                        is MoneyParseResult.Rejected -> {
                            errorText = "金额无效：${parsed.reason}"
                            null
                        }
                    }
                }
                if (!variableAmount && (cents == null || cents <= 0L)) {
                    if (errorText == null) errorText = "金额必须大于 0"
                    return@Button
                }
                if (categoryId == 0L) {
                    errorText = "请选择分类"
                    return@Button
                }
                val interval = intervalText.toIntOrNull()
                if (interval == null) {
                    errorText = if (cycle == RecurringCycle.CUSTOM_DAYS) "请填写间隔天数" else "请填写间隔期数"
                    return@Button
                }
                if (cycle == RecurringCycle.CUSTOM_DAYS) {
                    if (interval !in 1..3660) {
                        errorText = "自定义天数需在 1-3660 之间"
                        return@Button
                    }
                } else if (interval !in 1..99) {
                    errorText = "间隔需在 1-99 之间"
                    return@Button
                }
                onSave(
                    RecurringBillEntity(
                        title = title.trim(),
                        rootType = rootType,
                        amountCents = cents ?: 0L,
                        categoryId = categoryId,
                        merchant = title.trim(),
                        cycle = cycle,
                        intervalCount = interval,
                        startAtMillis = startAtMillis,
                        variableAmount = variableAmount,
                        accountLabel = accountLabel.trim()
                    )
                )
            }) { Text("保存规则") }
        },
        dismissButton = {
            TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) { Text("取消") }
        }
    )
}

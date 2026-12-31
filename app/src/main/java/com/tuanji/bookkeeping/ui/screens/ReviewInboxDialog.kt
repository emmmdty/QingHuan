package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import com.tuanji.bookkeeping.ui.theme.TuanJiFilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerAnomaly
import com.tuanji.bookkeeping.domain.LedgerAnomalySeverity
import com.tuanji.bookkeeping.domain.LedgerSelfCheckReport
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import com.tuanji.bookkeeping.domain.ReviewReconciliationInfo
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import java.util.Locale

private fun reviewSourceLabel(draft: ReviewDraft): String = when (draft.source) {
    DraftSource.NOTIFICATION -> draft.sourceAppLabel.takeIf { it.isNotBlank() }?.let { "$it · 通知" } ?: "应用通知"
    DraftSource.MANUAL -> "手动记账"
    DraftSource.AI_TEXT -> "文字智记"
    DraftSource.AI_VOICE -> "语音智记"
    DraftSource.AI_IMAGE -> "图片智记"
    DraftSource.CSV -> "账单导入"
    DraftSource.TEMPLATE -> "常用模板"
    DraftSource.RECURRING -> "周期账单"
    DraftSource.ACCESSIBILITY -> "自动记账"
    DraftSource.UNKNOWN -> "其他来源"
}

@Composable
internal fun ReviewInboxDialog(
    state: TuanJiUiState,
    loadReconciliation: suspend (List<ReviewDraft>) -> Map<String, ReviewReconciliationInfo>,
    onConfirm: (ReviewDraft) -> Unit,
    onIgnore: (ReviewDraft) -> Unit,
    onUndo: (ReviewDraft) -> Unit,
    onUpdate: (ReviewDraft) -> Unit,
    onOpenNotification: () -> Unit,
    onDismiss: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val pending = remember(state.reviewDrafts) {
        state.reviewDrafts.filter { it.status == ReviewDraftStatus.PENDING }
            .sortedByDescending { it.occurredAtMillis }
    }
    val confirmed = remember(state.reviewDrafts) {
        state.reviewDrafts.filter { it.status == ReviewDraftStatus.CONFIRMED && it.savedTransactionId != null }
            .sortedByDescending { it.updatedAtMillis }
            .take(5)
    }
    val reconciliation by produceState<Map<String, ReviewReconciliationInfo>>(
        initialValue = emptyMap(),
        pending
    ) {
        value = loadReconciliation(pending)
    }
    var editingDraft by remember { mutableStateOf<ReviewDraft?>(null) }

    SettingsScaffold(
        title = "待核对草稿",
        subtitle = "通知解析结果只进入这里，确认前不写正式账本；通知原文不保存、不外发",
        onBack = onDismiss,
        scrollable = false
    ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    TuanJiCard(
                        containerColor = if (pending.isNotEmpty()) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f) else MaterialTheme.colorScheme.surface,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                if (pending.isEmpty()) "当前无待核对草稿" else "待核对 ${pending.size} 笔 · 低可信字段与重复候选已标出",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (pending.isEmpty()) {
                    item {
                        TuanJiCard(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onOpenNotification
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "自动捕获支付通知",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "开启后识别结果会暂存这里，核对无误再入账",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                                    text = "设置通知捕获",
                                    onClick = onOpenNotification,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    horizontalPadding = 12.dp,
                                    verticalPadding = 6.dp
                                )
                            }
                        }
                    }
                }
                items(pending, key = { it.id }) { draft ->
                    ReviewDraftCard(
                        draft = draft,
                        info = reconciliation[draft.id],
                        onConfirm = { onConfirm(draft) },
                        onIgnore = { onIgnore(draft) },
                        onEdit = { editingDraft = draft }
                    )
                }
                if (confirmed.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "最近已入账（可撤销）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(confirmed, key = { "confirmed_${it.id}" }) { draft ->
                        TuanJiCard(contentPadding = PaddingValues(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        financialAmount("${FormatUtils.formatYuan(draft.amountCents)} · ${draft.merchant.ifBlank { "未填写商户" }}"),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "已入账 · 账单 #${draft.savedTransactionId} · ${FormatUtils.formatFullDate(draft.occurredAtMillis)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { onUndo(draft) }) {
                                    Text("撤销入账", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }

        val editing = editingDraft
        if (editing != null) {
            ReviewDraftEditDialog(
                draft = editing,
                state = state,
                onDismiss = { editingDraft = null },
                onSave = { updated ->
                    onUpdate(updated)
                    editingDraft = null
                }
            )
        }
    }
}

@Composable
private fun ReviewDraftCard(
    draft: ReviewDraft,
    info: ReviewReconciliationInfo?,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit,
    onEdit: () -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    val amountColor = when (draft.direction.uppercase(Locale.ROOT)) {
        "INCOME" -> ext.incomeColor
        "EXCLUDED" -> ext.excludedColor
        else -> ext.expenseColor
    }
    val prefix = when (draft.direction.uppercase(Locale.ROOT)) {
        "INCOME" -> "+"
        "EXCLUDED" -> ""
        else -> "-"
    }
    val lowFields = buildList {
        if ("amount" in draft.lowConfidenceFields) add("金额低可信")
        if ("merchant" in draft.lowConfidenceFields) add("商户待核对")
        if ("date" in draft.lowConfidenceFields) add("日期待核对")
        if ("category" in draft.lowConfidenceFields) add("分类待核对")
        if ("account" in draft.lowConfidenceFields) add("账户待核对")
        if (isEmpty() && draft.confidence < 0.75f) add("整体置信度偏低")
    }
    val sourceColor = MaterialTheme.colorScheme.primary

    TuanJiCard(contentPadding = PaddingValues(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TuanJiTag(
                reviewSourceLabel(draft), sourceColor.copy(alpha = 0.14f), sourceColor,
                leadingIcon = Icons.Rounded.Notifications, compact = true, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            Text(
                "可信度 ${(draft.confidence * 100).toInt().coerceIn(0, 100)}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (draft.lowConfidenceFields.isEmpty() && draft.confidence >= 0.75f) ext.incomeColor else ext.warningColor
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    draft.merchant.ifBlank { "商户待核对" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${FormatUtils.formatFullDate(draft.occurredAtMillis)} · ${draft.categoryName.ifBlank { PendingCategories.NAME }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                financialAmount("$prefix${FormatUtils.formatYuan(draft.amountCents)}"),
                style = design.amountRowStyle,
                color = amountColor,
                fontWeight = FontWeight.Bold
            )
        }
        if (lowFields.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "低可信字段：${lowFields.joinToString("、")}",
                style = MaterialTheme.typography.labelMedium,
                color = ext.warningColor,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (draft.warnings.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            draft.warnings.forEach { warning ->
                Text(
                    "• $warning",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (info != null) {
            Spacer(Modifier.height(6.dp))
            val dupText = buildString {
                append("重复候选：与 ${info.duplicateSources.joinToString("/")} 匹配（${(info.confidence * 100).toInt()}%，")
                append(if (info.exact) "高置信" else "待人工核对")
                append("）")
                if (info.reason.isNotBlank()) append("：${info.reason}")
            }
            Text(
                dupText,
                style = MaterialTheme.typography.labelSmall,
                color = if (info.exact) ext.warningColor else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (info.exact) FontWeight.SemiBold else FontWeight.Normal
            )
            info.conflicts.forEach { conflict ->
                Text(
                    "对账差异：$conflict",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.warningColor
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onIgnore) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("忽略")
            }
            TextButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("编辑")
            }
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(design.buttonCorner),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("确认入账", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewDraftEditDialog(
    draft: ReviewDraft,
    state: TuanJiUiState,
    onDismiss: () -> Unit,
    onSave: (ReviewDraft) -> Unit
) {
    val rootType = runCatching { RootType.valueOf(draft.direction.uppercase(Locale.ROOT)) }
        .getOrDefault(RootType.EXPENSE)
    var amountText by remember(draft) { mutableStateOf(FormatUtils.formatPlainYuan(draft.amountCents)) }
    var merchant by remember(draft) { mutableStateOf(draft.merchant) }
    var note by remember(draft) { mutableStateOf(draft.note) }
    var categoryId by remember(draft) {
        mutableStateOf(draft.categoryId?.takeIf { id -> state.categories.any { it.id == id } })
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val selectableCategories = remember(state.categories, rootType) {
        state.categories.filter { it.rootType == rootType }
    }

    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("核对并修改草稿") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it; errorMsg = null },
                        label = { Text("金额（元）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("商户（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Text("分类", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TuanJiFilterChip(
                            selected = categoryId == null,
                            onClick = { categoryId = null },
                            label = { Text(PendingCategories.NAME) }
                        )
                        selectableCategories.forEach { cat ->
                            TuanJiFilterChip(
                                selected = categoryId == cat.id,
                                onClick = { categoryId = cat.id },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (errorMsg != null) {
                    item {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                val cents = FormatUtils.parseYuanToCents(amountText)
                if (cents == null || cents <= 0L) {
                    errorMsg = "请输入大于 0 的有效金额"
                    return@Button
                }
                val selectedCat = categoryId?.let { id -> state.categories.firstOrNull { it.id == id } }
                onSave(
                    draft.copy(
                        amountCents = cents,
                        merchant = merchant.trim().take(40),
                        note = note.trim().take(80),
                        categoryId = selectedCat?.id,
                        categoryName = selectedCat?.name ?: PendingCategories.NAME
                    )
                )
            }) { Text("保存修改") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
internal fun LedgerSelfCheckDialog(
    report: LedgerSelfCheckReport,
    onDismiss: () -> Unit
) {
    val ext = LocalTuanJiColors.current
    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Rounded.FactCheck, contentDescription = null) },
        title = { Text("账本自检") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (report.isClean) "未发现差异（已检查 ${report.checkedCount} 笔账单）"
                    else "发现 ${report.anomalies.size} 处差异（已检查 ${report.checkedCount} 笔账单）",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (report.isClean) ext.incomeColor else ext.warningColor
                )
                if (report.anomalies.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(report.anomalies, key = { "${it.transactionId}_${it.code}_${it.message}" }) { anomaly ->
                            LedgerAnomalyRow(anomaly)
                        }
                    }
                    Text(
                        "自检只列出差异项，不修改任何账单。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = onDismiss) { Text("完成") }
        }
    )
}

@Composable
private fun LedgerAnomalyRow(anomaly: LedgerAnomaly) {
    val color = if (anomaly.severity == LedgerAnomalySeverity.ERROR) {
        MaterialTheme.colorScheme.error
    } else {
        LocalTuanJiColors.current.warningColor
    }
    Surface(
        shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
        color = color.copy(alpha = 0.10f),
        border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, color.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                when {
                    anomaly.transactionId > 0 -> "账单 #${anomaly.transactionId}"
                    else -> "活动账目"
                } + if (anomaly.severity == LedgerAnomalySeverity.ERROR) " · 需修正" else " · 请核对",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Text(anomaly.message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

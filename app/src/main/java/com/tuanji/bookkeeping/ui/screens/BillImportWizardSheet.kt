package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.tuanji.bookkeeping.ui.theme.TuanJiFilterChip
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.ImportDuplicateType
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.ui.BillImportWizardState
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 3 步本地离线账单导入向导（支持支付宝 CSV / 微信 CSV / 通用表格，全程本地解析，不限次数）
 * 支持按时间/金额/商户/收支方向指纹去重、重复项默认取消勾选、预览逐行修改。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillImportWizardDialog(
    state: TuanJiUiState,
    wizardState: BillImportWizardState,
    onSelectSource: (BillImportSource) -> Unit,
    onSelectTargetLedger: (Long?) -> Unit,
    onPickFile: (Uri) -> Unit,
    onToggleItemSelected: (Int, Boolean) -> Unit,
    onToggleSelectAll: () -> Unit,
    onUpdateItem: (Int, ImportedBillPreview, Set<String>) -> Unit,
    onLoadExistingFingerprints: suspend () -> Set<String>,
    onConfirmImport: (List<ImportedBillPreview>, Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current

    val selectedSource = wizardState.selectedSource
    val targetLedgerId = wizardState.targetLedgerId
        ?.takeIf { id -> state.ledgers.any { it.id == id } }
        ?: state.ledgers.firstOrNull { it.isDefault }?.id
        ?: state.ledgers.firstOrNull()?.id
    val isParsing = wizardState.isParsing
    val parseError = wizardState.parseError
    val skippedCount = wizardState.skippedCount
    val previewItems = wizardState.previewItems
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    // 已有账单指纹由 SQL 轻量投影在后台计算，编辑行后查重时会自动使用最新结果
    val existingFingerprints by produceState<Set<String>>(initialValue = emptySet()) {
        value = onLoadExistingFingerprints()
    }

    val previewBySourceId = remember(previewItems) {
        buildMap<Long, ImportedBillPreview> {
            previewItems.forEach { item ->
                if (item.offsetKind == null && item.sourceRecordId != null) {
                    putIfAbsent(item.sourceRecordId, item)
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            editingIndex = null
            onPickFile(uri)
        }
    }

    val selectedCount = previewItems.count { it.selected }
    val duplicateCount = previewItems.count { it.duplicateType != ImportDuplicateType.NONE }
    val duplicateSelectedCount = previewItems.count { it.selected && it.duplicateType != ImportDuplicateType.NONE }
    val targetLedgerName = state.ledgers.firstOrNull { it.id == targetLedgerId }?.name ?: "默认账本"
    var stepsExpanded by remember { mutableStateOf(previewItems.isEmpty()) }
    val previewList = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(previewItems.isNotEmpty()) {
        if (previewItems.isNotEmpty()) {
            stepsExpanded = false
            previewList.scrollToItem(0)
        } else {
            stepsExpanded = true
        }
    }

    SettingsScaffold(
        title = "导入账单",
        subtitle = "3 步本地解析，不上传云端、不限次数",
        onBack = onDismiss,
        scrollable = false
    ) {
        LazyColumn(
            state = previewList,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (previewItems.isNotEmpty() && !stepsExpanded) {
                item {
                    TuanJiCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${selectedSource.label} · 记入「$targetLedgerName」",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "已完成来源与账本选择，先核对下方预览再确认导入",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { stepsExpanded = true }) {
                                Text("修改设置")
                            }
                        }
                    }
                }
            } else {
                // Step 1: Choose Source
                item {
                    TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("第 1 步：选择账单来源", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BillImportSource.entries.forEach { src ->
                                val picked = selectedSource == src
                                Surface(
                                    shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
                                    color = if (picked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    border = if (picked) BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, MaterialTheme.colorScheme.primary) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
                                        .clickable { onSelectSource(src) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(src.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(src.hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Icon(
                                            if (picked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            contentDescription = null,
                                            tint = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Step 2: Target Ledger
                item {
                    TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("第 2 步：选择导入账本", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.ledgers.forEach { ledger ->
                                TuanJiFilterChip(
                                    selected = targetLedgerId == ledger.id,
                                    onClick = { onSelectTargetLedger(ledger.id) },
                                    label = { Text(ledger.name) }
                                )
                            }
                        }
                    }
                }

                // Step 3: Pick CSV File
                item {
                    TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("第 3 步：选择 CSV 账单文件", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "在支付宝「我的-账单-右上角-开具交易流水证明」或微信「服务-钱包-账单-常见问题-下载账单」导出 CSV 后直接选择。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { filePicker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) },
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            if (isParsing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("正在本地解析…")
                            } else {
                                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (previewItems.isEmpty()) "选择 CSV 账单文件" else "重新选择文件")
                            }
                        }
                        if (parseError != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(parseError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (previewItems.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            TextButton(onClick = { stepsExpanded = false }, modifier = Modifier.align(Alignment.End)) {
                                Text("收起设置，查看预览")
                            }
                        }
                    }
                }
            }

                // Parsed Preview List
                if (previewItems.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "已解析 ${previewItems.size} 笔（跳过 $skippedCount 行无效）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (duplicateCount > 0) {
                                    Text(
                                        "疑似重复 $duplicateCount 笔，已排除 ${duplicateCount - duplicateSelectedCount} 笔，点行可修改",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.warningColor
                                    )
                                }
                            }
                            TextButton(onClick = onToggleSelectAll) {
                                Text(if (previewItems.all { it.selected }) "取消全选" else "全选")
                            }
                        }
                    }

                    itemsIndexed(previewItems) { idx, row ->
                        val isOffset = row.offsetKind != null
                        val amtColor = if (isOffset) ext.incomeColor else when (row.rootType) {
                            RootType.EXPENSE -> ext.expenseColor
                            RootType.INCOME -> ext.incomeColor
                            RootType.EXCLUDED -> ext.excludedColor
                        }
                        val prefix = if (isOffset) "-" else when (row.rootType) {
                            RootType.EXPENSE -> "-"
                            RootType.INCOME -> "+"
                            RootType.EXCLUDED -> ""
                        }
                        val offsetTargetText = if (isOffset) {
                            val targetPreview = row.offsetTargetRef?.let { previewBySourceId[it] }
                            val refText = if (targetPreview != null) {
                                "${targetPreview.merchant.ifBlank { targetPreview.categoryName }} ${FormatUtils.formatYuan(targetPreview.amountCents)}"
                            } else {
                                "记录 #${row.offsetTargetRef ?: "?"}（仅按重复原支出匹配，找不到会跳过）"
                            }
                            "冲减自：$refText"
                        } else null
                        TuanJiCard(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { editingIndex = idx }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val rowLabel = "${row.categoryName}${if (row.merchant.isNotBlank()) " ${row.merchant}" else ""}"
                                Checkbox(
                                    checked = row.selected,
                                    onCheckedChange = { checked -> onToggleItemSelected(idx, checked) },
                                    modifier = Modifier.semantics { contentDescription = "选择导入 $rowLabel" }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isOffset) {
                                            ImportBadge(
                                                text = row.offsetKind?.label ?: "冲减",
                                                color = ext.incomeColor
                                            )
                                            Spacer(Modifier.width(5.dp))
                                        }
                                        Text(
                                            "${row.categoryName}${if (row.merchant.isNotBlank()) " · ${row.merchant}" else ""}",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (row.duplicateType != ImportDuplicateType.NONE) {
                                            Spacer(Modifier.width(5.dp))
                                            ImportBadge(
                                                text = when (row.duplicateType) {
                                                    ImportDuplicateType.EXISTING -> "已有相同"
                                                    ImportDuplicateType.IN_FILE -> "文件内重复"
                                                    ImportDuplicateType.CROSS_SOURCE -> "跨来源重复"
                                                    ImportDuplicateType.NONE -> ""
                                                },
                                                color = ext.warningColor
                                            )
                                        }
                                        if (row.edited) {
                                            Spacer(Modifier.width(5.dp))
                                            ImportBadge(text = "已修改", color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Text(
                                        "${FormatUtils.formatFullDate(row.occurredAtMillis)} ${FormatUtils.formatTimeWithSeconds(row.occurredAtMillis)} ${row.paymentAccountName ?: ""} ${row.note}".trim(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (offsetTargetText != null) {
                                        Text(
                                            offsetTargetText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.incomeColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (row.crossSourceNote.isNotBlank()) {
                                        Text(
                                            row.crossSourceNote,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.warningColor
                                        )
                                    } else if (row.duplicateType == ImportDuplicateType.EXISTING) {
                                        Text(
                                            "与账本中已有账单的时间/金额/商户/方向相同",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.warningColor
                                        )
                                    } else if (row.duplicateType == ImportDuplicateType.IN_FILE) {
                                        Text(
                                            "与本次文件里前面的行相同",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.warningColor
                                        )
                                    } else if (row.duplicateType == ImportDuplicateType.CROSS_SOURCE) {
                                        Text(
                                            "与其它来源的草稿或账本候选重复，已默认取消勾选，请核对",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.warningColor
                                        )
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        financialAmount("$prefix${FormatUtils.formatYuan(row.amountCents)}"),
                                        style = design.amountRowStyle,
                                        color = amtColor,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Text(
                                            "修改",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (previewItems.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = design.cardElevation,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        val ledger = state.ledgers.firstOrNull { it.id == targetLedgerId }?.name ?: "默认账本"
                        val offsets = previewItems.count { it.selected && it.offsetKind != null }
                        val warning = if (duplicateSelectedCount > 0) " · 含 $duplicateSelectedCount 笔疑似重复" else ""
                        Text(
                            "记入 $ledger · 已排除 ${previewItems.size - selectedCount} 笔 · 冲减 $offsets 笔$warning",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Button(
                            onClick = {
                                onConfirmImport(previewItems.toList(), targetLedgerId)
                                onDismiss()
                            },
                            enabled = selectedCount > 0,
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("确认导入 $selectedCount 笔账单", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

        val editing = editingIndex?.let { idx -> previewItems.getOrNull(idx) }
        if (editingIndex != null && editing != null) {
            ImportRowEditDialog(
                row = editing,
                state = state,
                onDismiss = { editingIndex = null },
                onSave = { updated ->
                    val idx = editingIndex
                    if (idx != null && idx in previewItems.indices) {
                        onUpdateItem(idx, updated, existingFingerprints)
                    }
                    editingIndex = null
                }
            )
        }
    }
}

@Composable
private fun ImportBadge(text: String, color: Color) {
    TuanJiTag(text, color.copy(alpha = 0.14f), color, compact = true, fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportRowEditDialog(
    row: ImportedBillPreview,
    state: TuanJiUiState,
    onDismiss: () -> Unit,
    onSave: (ImportedBillPreview) -> Unit
) {
    var rootType by remember(row) { mutableStateOf(row.rootType) }
    var offsetKind by remember(row) { mutableStateOf(row.offsetKind) }
    val isOffsetRow = row.offsetKind != null
    var amountText by remember(row) { mutableStateOf(FormatUtils.formatPlainYuan(row.amountCents)) }
    var dateText by remember(row) { mutableStateOf(FormatUtils.formatFullDate(row.occurredAtMillis)) }
    var timeText by remember(row) { mutableStateOf(FormatUtils.formatTimeWithSeconds(row.occurredAtMillis)) }
    var categoryId by remember(row) { mutableLongStateOf(row.categoryId) }
    var accountId by remember(row) { mutableStateOf(row.paymentAccountId) }
    var merchant by remember(row) { mutableStateOf(row.merchant) }
    var note by remember(row) { mutableStateOf(row.note) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAccountMenu by remember { mutableStateOf(false) }

    val l1Categories = remember(state.categories, rootType) {
        state.categories.filter { it.rootType == rootType && it.parentId == null }
    }
    val selectedCat = state.categories.firstOrNull { it.id == categoryId }
        ?: state.allCategories.firstOrNull { it.id == categoryId }
    val selectedL1Id = selectedCat?.let { it.parentId ?: it.id } ?: l1Categories.firstOrNull()?.id
    val l2Categories = remember(state.categories, selectedL1Id) {
        selectedL1Id?.let { l1 -> state.categories.filter { it.parentId == l1 } }.orEmpty()
    }
    val selectedAccountName = accountId?.let { id -> state.allPaymentAccounts.firstOrNull { it.id == id }?.name }

    fun switchRootType(newType: RootType) {
        if (rootType == newType) return
        rootType = newType
        val firstL1 = state.categories.firstOrNull { it.rootType == newType && it.parentId == null }
        val firstL2 = firstL1?.let { l1 -> state.categories.firstOrNull { it.parentId == l1.id } }
        categoryId = firstL2?.id ?: firstL1?.id ?: 0L
        errorMsg = null
    }

    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改导入行") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(if (isOffsetRow) "冲减类型" else "收支方向", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    if (isOffsetRow) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OffsetKind.entries.forEach { kind ->
                                TuanJiFilterChip(
                                    selected = offsetKind == kind,
                                    onClick = { offsetKind = kind; errorMsg = null },
                                    label = { Text(kind.label) }
                                )
                            }
                        }
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RootType.entries.forEach { rt ->
                                TuanJiFilterChip(
                                    selected = rootType == rt,
                                    onClick = { switchRootType(rt) },
                                    label = { Text(if (rt == RootType.EXCLUDED) "不计收支" else rt.label) }
                                )
                            }
                        }
                    }
                }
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dateText,
                            onValueChange = { dateText = it; errorMsg = null },
                            label = { Text("日期") },
                            placeholder = { Text("yyyy-MM-dd") },
                            singleLine = true,
                            modifier = Modifier.weight(1.2f)
                        )
                        OutlinedTextField(
                            value = timeText,
                            onValueChange = { timeText = it; errorMsg = null },
                            label = { Text("时间") },
                            placeholder = { Text("HH:mm:ss") },
                            singleLine = true,
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                }
                if (isOffsetRow) {
                    item {
                        Text(
                            "冲减行的分类、商户、账本、关联人会在导入时自动跟随原支出；如找不到原支出或超额则该行会被跳过。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    item {
                        Text("分类", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        if (l1Categories.isEmpty()) {
                            Text("当前收支类型下暂无可用分类", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                l1Categories.forEach { l1 ->
                                    TuanJiFilterChip(
                                        selected = selectedL1Id == l1.id,
                                        onClick = {
                                            val children = state.categories.filter { it.parentId == l1.id }
                                            categoryId = children.firstOrNull()?.id ?: l1.id
                                            errorMsg = null
                                        },
                                        label = { Text(l1.name) }
                                    )
                                }
                            }
                            if (l2Categories.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    l2Categories.forEach { sub ->
                                        TuanJiFilterChip(
                                            selected = categoryId == sub.id,
                                            onClick = { categoryId = sub.id; errorMsg = null },
                                            label = { Text(sub.name) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Text("支付账户", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TuanJiFilterChip(
                            selected = accountId == null,
                            onClick = { accountId = null },
                            label = { Text("不指定", maxLines = 1, softWrap = false) }
                        )
                        state.paymentAccounts.forEach { acc ->
                            TuanJiFilterChip(
                                selected = accountId == acc.id,
                                onClick = { accountId = acc.id },
                                label = { Text(acc.name, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
                if (!isOffsetRow) {
                    item {
                        OutlinedTextField(
                            value = merchant,
                            onValueChange = { merchant = it; errorMsg = null },
                            label = { Text("商户（选填）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                item {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it; errorMsg = null },
                        label = { Text("备注（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (errorMsg != null) {
                    item {
                        Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                val cents = FormatUtils.parseYuanToCents(amountText)
                if (cents == null || cents <= 0L) {
                    errorMsg = "请输入大于 0 的有效金额"
                    return@Button
                }
                val originalDate = FormatUtils.formatFullDate(row.occurredAtMillis)
                val originalTime = FormatUtils.formatTimeWithSeconds(row.occurredAtMillis)
                val occurredMillis = if (dateText.trim() == originalDate && timeText.trim() == originalTime) {
                    row.occurredAtMillis
                } else {
                    com.tuanji.bookkeeping.domain.ImportDateTimeParser.parse(dateText.trim(), timeText.trim())
                }
                if (occurredMillis == null) {
                    errorMsg = "日期格式应为 yyyy-MM-dd，时间格式应为 HH:mm:ss（也可只填 HH:mm）"
                    return@Button
                }
                val cat = if (isOffsetRow) {
                    null
                } else {
                    state.categories.firstOrNull { it.id == categoryId && it.rootType == rootType }
                        ?: state.allCategories.firstOrNull { it.id == categoryId && it.rootType == rootType }
                }
                if (!isOffsetRow && cat == null) {
                    errorMsg = "请选择分类"
                    return@Button
                }
                val finalRootType = if (isOffsetRow) RootType.EXPENSE else rootType
                val finalOffsetKind = if (isOffsetRow) offsetKind else null
                if (isOffsetRow && finalOffsetKind == null) {
                    errorMsg = "请选择冲减类型（退款/报销）"
                    return@Button
                }
                val finalMerchant = if (isOffsetRow) row.merchant else merchant.trim().take(40)
                val finalNote = note.trim().take(80)
                val acc = accountId?.let { id -> state.allPaymentAccounts.firstOrNull { it.id == id } }
                val finalCategoryId = if (isOffsetRow) row.categoryId else (cat?.id ?: 0L)
                val finalCategoryName = if (isOffsetRow) row.categoryName else (cat?.name ?: "待分类")
                onSave(
                    row.copy(
                        occurredAtMillis = occurredMillis,
                        rootType = finalRootType,
                        amountCents = cents,
                        categoryId = finalCategoryId,
                        categoryName = finalCategoryName,
                        merchant = finalMerchant,
                        note = finalNote,
                        paymentAccountId = acc?.id,
                        paymentAccountName = acc?.name,
                        offsetKind = finalOffsetKind,
                        edited = true,
                        fingerprint = BillFingerprint.compute(
                            occurredMillis,
                            cents,
                            finalMerchant,
                            finalOffsetKind?.name ?: finalRootType.name
                        )
                    )
                )
            }) { Text("保存修改") }
        },
        dismissButton = {
            TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) { Text("取消") }
        }
    )
}



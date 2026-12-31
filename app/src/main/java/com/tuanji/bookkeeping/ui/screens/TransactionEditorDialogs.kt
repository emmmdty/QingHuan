package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storefront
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.CalculatorEvaluator
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.engine.memory.AliasStatus
import com.tuanji.bookkeeping.engine.memory.FieldRecommendation
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.LocalAttachmentImage
import com.tuanji.bookkeeping.ui.components.LocalToday
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.components.displayLabel
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiDateSelectorRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemoryBasisDialog(
    recommendation: MemoryRecommendation?,
    state: TuanJiUiState,
    rootType: RootType,
    selectedCategoryId: Long,
    selectedPlatformId: Long?,
    selectedLedgerId: Long?,
    selectedAccountId: Long?,
    selectedPersonId: Long?,
    rememberForLearning: Boolean,
    onToggleRemember: (Boolean) -> Unit,
    onAdopt: (MemoryField, Long) -> Unit,
    onPinRule: (MemoryField, Long) -> Unit,
    onDismiss: () -> Unit
) {
    fun valueName(field: MemoryField, value: Long): String = when (field) {
        MemoryField.CATEGORY -> state.allCategories.firstOrNull { it.id == value }?.name ?: "已删除分类"
        MemoryField.PLATFORM -> state.allPlatforms.firstOrNull { it.id == value }?.name ?: "已删除平台"
        MemoryField.LEDGER -> state.allLedgers.firstOrNull { it.id == value }?.name ?: "已删除账本"
        MemoryField.PAYMENT_ACCOUNT -> state.allPaymentAccounts.firstOrNull { it.id == value }?.name ?: "已删除账户"
        MemoryField.PERSON -> state.allPeople.firstOrNull { it.id == value }?.name ?: "已删除关联人"
    }

    val currentValue: (MemoryField) -> Long? = { field ->
        when (field) {
            MemoryField.CATEGORY -> selectedCategoryId.takeIf { it > 0L }
            MemoryField.PLATFORM -> selectedPlatformId
            MemoryField.LEDGER -> selectedLedgerId
            MemoryField.PAYMENT_ACCOUNT -> selectedAccountId
            MemoryField.PERSON -> selectedPersonId
        }
    }

    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("字段依据与本地习惯") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    SettingsSwitchRow(
                        title = "记住这次选择",
                        subtitle = "关闭仅对当前这笔不写入/撤回本地习惯",
                        checked = rememberForLearning,
                        onCheckedChange = onToggleRemember,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                    )
                }
                recommendation?.let { rec ->
                    if (rec.aliasStatus == AliasStatus.RESOLVED && rec.canonicalMerchant != null) {
                        item {
                            Text(
                                "个人词典别名已规范为：${rec.canonicalMerchant}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (rec.aliasStatus == AliasStatus.AMBIGUOUS) {
                        item {
                            Text(
                                "别名存在多个目标：${rec.aliasCandidates.joinToString(" / ")}，未自动选择，请直接输入完整商户名。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (rec.fields.isEmpty()) {
                        item {
                            Text(
                                "这个商户近 90 天还没有可预填的本地习惯（需要同一商户 4 次以上主动选择、覆盖 3 个日期才会自动预填）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(
                        MemoryField.entries.filter { rec.fields.containsKey(it) },
                        key = { it.name }
                    ) { field ->
                        val fld = rec.fields.getValue(field)
                        val current = currentValue(field)
                        val candidates = fld.candidates.ifEmpty { listOfNotNull(fld.value) }
                        Surface(
                            shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "${field.displayLabel()}：${fld.sourceLabel()}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (fld.reason.isNotBlank()) {
                                    Text(
                                        fld.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "当前选择：${current?.let { valueName(field, it) } ?: "未选择"}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                if (candidates.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        candidates.forEach { candidate ->
                                            TuanJiFilterChip(
                                                selected = current == candidate,
                                                onClick = { onAdopt(field, candidate) },
                                                label = { Text(valueName(field, candidate), maxLines = 1) }
                                            )
                                        }
                                    }
                                }
                                current?.let { currentVal ->
                                    TextButton(
                                        onClick = { onPinRule(field, currentVal) },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text("固定为规则（以后${field.displayLabel()}优先用这个）")
                                    }
                                }
                            }
                        }
                    }
                } ?: item {
                    Text(
                        "还没有本地习惯依据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                item {
                    Text(
                        "本地习惯只保存在本机加密库，不进入 JSON 备份、不会发送给 AI，也不会推断金额和收支方向。可在「我的 → 记账习惯」暂停、删除或清空。",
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

private fun FieldRecommendation.sourceLabel(): String = when (source) {
    "EXPLICIT_RULE" -> "用户固定规则"
    "RECENT_PREFERENCE" -> "近期选择偏好"
    else -> "本地习惯"
}

private val BANK_SHORT_NAMES = listOf(
    "中国工商银行" to "工行", "工商银行" to "工行",
    "中国建设银行" to "建行", "建设银行" to "建行",
    "中国农业银行" to "农行", "农业银行" to "农行",
    "中国银行" to "中行",
    "招商银行" to "招行",
    "交通银行" to "交行",
    "中国邮政储蓄银行" to "邮储", "邮政储蓄银行" to "邮储", "邮储银行" to "邮储",
    "浦发银行" to "浦发", "兴业银行" to "兴业", "中信银行" to "中信",
    "光大银行" to "光大", "民生银行" to "民生", "平安银行" to "平安",
    "广发银行" to "广发", "华夏银行" to "华夏", "北京银行" to "北行", "上海银行" to "沪行"
)

internal fun compactAccountChipLabel(rawName: String?, maxChars: Int = 5): String {
    val clean = rawName?.trim().orEmpty()
    if (clean.isEmpty()) return "选账户"
    return when (clean) {
        "微信零钱" -> "微信"
        "微信零钱通" -> "零钱通"
        "支付宝余额" -> "支付宝"
        "支付宝花呗" -> "花呗"
        else -> {
            var short = clean
            for ((full, abbr) in BANK_SHORT_NAMES) {
                if (short.contains(full)) {
                    short = short.replace(full, abbr)
                    break
                }
            }
            short = short
                .replace("储蓄卡", "储蓄")
                .replace("借记卡", "借记")
                .replace("信用卡", "信用")
                .replace("银行卡", "卡")
                .replace("余额", "")
                .replace(" ", "")
            if (short.length > maxChars) short.take(maxChars) else short
        }
    }
}

internal fun compactTransferChipLabel(fromName: String?, toName: String?): String {
    val from = if (fromName.isNullOrBlank()) "转出" else compactAccountChipLabel(fromName, maxChars = 2)
    val to = if (toName.isNullOrBlank()) "转入" else compactAccountChipLabel(toName, maxChars = 2)
    return "$from→$to"
}

internal fun compactLedgerChipLabel(names: List<String>, isOffsetMode: Boolean, compact: Boolean): String {
    if (names.isEmpty()) return if (isOffsetMode) "随原支出" else "选账本"
    fun shorten(name: String): String {
        val trimmed = name.trim()
        val stripped = if ((compact || trimmed.length > 4) && trimmed.endsWith("账本") && trimmed.length > 2) {
            trimmed.removeSuffix("账本")
        } else trimmed
        val limit = if (compact) 4 else 5
        return if (stripped.length > limit) stripped.take(limit) else stripped
    }
    val first = shorten(names.first())
    return if (names.size == 1) first else "$first+${names.size - 1}"
}

@Composable
internal fun QuickMetaChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    contentDescription: String? = null,
    maxWidth: Dp = 112.dp,
    onClick: () -> Unit
) {
    TuanJiActionPill(
        text = label,
        leadingIcon = icon,
        onClick = onClick,
        modifier = Modifier.widthIn(max = if (LocalDensity.current.fontScale > 1.2f) maxWidth * LocalDensity.current.fontScale else maxWidth).semantics {
            if (contentDescription != null) this.contentDescription = contentDescription
        },
        containerColor = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            LocalTuanJiDesign.current.cardBorderWidth,
            if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else LocalTuanJiColors.current.cardBorder
        ),
        horizontalPadding = 8.dp,
        fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium
    )
}

@Composable
internal fun CalculatorKeypad(
    isEditing: Boolean,
    canDelete: Boolean,
    canSaveAndContinue: Boolean,
    creatingTemplate: Boolean = false,
    hasPendingOp: Boolean,
    onDigit: (Char) -> Unit,
    onDot: () -> Unit,
    onOp: (Char) -> Unit,
    onBackspace: () -> Unit,
    onEvaluate: () -> Unit,
    onDelete: () -> Unit,
    onSaveAndContinue: () -> Unit,
    onSave: () -> Unit
) {
    val gap = 6.dp
    val keyHeight = 48.dp
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val keyShape = RoundedCornerShape(design.buttonCorner)
    val keyCapBg = when {
        design.isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER -> MaterialTheme.colorScheme.surfaceBright
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val keyCapBorder = BorderStroke(0.65.dp, ext.cardBorder.copy(alpha = if (design.isDark) 0.75f else 0.65f))

    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        // Row 1: 1 2 3 Backspace
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            CalcKey("1", Modifier.weight(1f).height(keyHeight)) { onDigit('1') }
            CalcKey("2", Modifier.weight(1f).height(keyHeight)) { onDigit('2') }
            CalcKey("3", Modifier.weight(1f).height(keyHeight)) { onDigit('3') }
            Surface(
                shape = keyShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = keyCapBorder,
                modifier = Modifier
                    .weight(1f)
                    .height(keyHeight)
                    .clip(keyShape)
                    .clickable(onClick = onBackspace)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "退格",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        // Row 2: 4 5 6 +
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            CalcKey("4", Modifier.weight(1f).height(keyHeight)) { onDigit('4') }
            CalcKey("5", Modifier.weight(1f).height(keyHeight)) { onDigit('5') }
            CalcKey("6", Modifier.weight(1f).height(keyHeight)) { onDigit('6') }
            CalcKey("+", Modifier.weight(1f).height(keyHeight), isOperator = true) { onOp('+') }
        }
        // Row 3: 7 8 9 -
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            CalcKey("7", Modifier.weight(1f).height(keyHeight)) { onDigit('7') }
            CalcKey("8", Modifier.weight(1f).height(keyHeight)) { onDigit('8') }
            CalcKey("9", Modifier.weight(1f).height(keyHeight)) { onDigit('9') }
            CalcKey("-", Modifier.weight(1f).height(keyHeight), isOperator = true) { onOp('-') }
        }
        // Row 4: [再记一笔 / 删除]  0  .  [= / 完成]
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            when {
                canSaveAndContinue -> {
                    Surface(
                        shape = keyShape,
                        color = keyCapBg,
                        border = keyCapBorder,
                        modifier = Modifier
                            .weight(1f)
                            .height(keyHeight)
                            .clip(keyShape)
                            .clickable(onClick = onSaveAndContinue)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val density = LocalDensity.current
                            val narrow = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } < 360.dp
                            Text(
                                if (density.fontScale > 1.2f || narrow) "再记" else "再记一笔",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                autoSize = TextAutoSize.StepBased(10.sp, 14.sp)
                            )
                        }
                    }
                }
                canDelete -> {
                    Surface(
                        shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        modifier = Modifier
                            .weight(1f)
                            .height(keyHeight)
                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                            .clickable(onClick = onDelete)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "删除",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                else -> {
                    CalcKey("00", Modifier.weight(1f).height(keyHeight)) {
                        onDigit('0'); onDigit('0')
                    }
                }
            }

            CalcKey("0", Modifier.weight(1f).height(keyHeight)) { onDigit('0') }
            CalcKey(".", Modifier.weight(1f).height(keyHeight)) { onDot() }

            Surface(
                shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .weight(1f)
                    .height(keyHeight)
                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                    .clickable {
                        if (hasPendingOp) onEvaluate() else onSave()
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (hasPendingOp) "=" else if (creatingTemplate) "存模板" else if (isEditing) "保存" else "完成",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(12.sp, 18.sp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CalcKey(
    label: String,
    modifier: Modifier = Modifier,
    isOperator: Boolean = false,
    onClick: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val keyShape = RoundedCornerShape(design.buttonCorner)
    val bg = when {
        isOperator -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        design.isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER -> MaterialTheme.colorScheme.surfaceBright
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    Surface(
        shape = keyShape,
        color = bg,
        border = BorderStroke(0.65.dp, ext.cardBorder.copy(alpha = if (design.isDark) 0.75f else 0.65f)),
        modifier = modifier
            .clip(keyShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = if (isOperator) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (isOperator) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(14.sp, 22.sp)
            )
        }
    }
}

@Composable
internal fun SubPickerRow(
    title: String,
    subtitle: String?,
    iconKey: String? = null,
    colorHex: Long? = null,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconKey != null && colorHex != null) {
                CartoonIconBadge(iconKey, colorHex, size = 32.dp)
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

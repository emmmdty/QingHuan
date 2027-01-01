package com.tuanji.bookkeeping.ui.screens

import androidx.compose.ui.graphics.toArgb
import com.tuanji.bookkeeping.ui.theme.designTokensFor
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import com.tuanji.bookkeeping.ai.AiUsageParser
import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.BuildConfig
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.ai.LlmCallResult
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.ModelFetchUiState
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.theme.TuanJiSwitch
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.IconAndColorPickerSection
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiHeroCard
import com.tuanji.bookkeeping.ui.theme.colorSchemeFor
import com.tuanji.bookkeeping.ui.theme.extendedColorsFor
import com.tuanji.bookkeeping.ui.theme.rememberTuanJiHeroPalette
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import com.tuanji.bookkeeping.widget.FloatingBallService
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import com.tuanji.bookkeeping.ui.components.LocalToday
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/**
 * 真正展示 4 套内置主题“独立形制差异”的微缩架构预览卡：
 * 云岫玉露 / 玄天星象 / 素笺道卷 / 青碧琉璃（各自具备独立的背景材质、边框、主图与中轴导航几何）。
 */
@Composable
internal fun ThemePreviewStyleCard(
    theme: AppThemeId,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = remember(theme) { colorSchemeFor(theme) }
    val themedExt = remember(theme) { extendedColorsFor(theme) }
    val bgColor = scheme.background
    val accent = scheme.primary
    val preview = designTokensFor(theme)
    val shape = RoundedCornerShape(preview.cardCorner)
    val borderColor = if (selected) accent else themedExt.cardBorder

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .let { base ->
                    if (preview.cardElevation > 0.dp) {
                        base.shadow(elevation = preview.cardElevation, shape = shape, ambientColor = accent.copy(alpha = 0.22f), spotColor = accent.copy(alpha = 0.22f))
                    } else base
                }
                .clip(shape)
                .clickable(onClick = onClick),
            color = bgColor,
            shape = shape,
            border = BorderStroke(if (selected) preview.cardBorderWidth * 2 else preview.cardBorderWidth, borderColor)
        ) {
            Column(modifier = Modifier.padding(11.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val p2 = 2.dp.toPx()
                        val p3 = 3.dp.toPx()
                        val p4 = 4.dp.toPx()
                        val p6 = 6.dp.toPx()
                        val p8 = 8.dp.toPx()
                        val p10 = 10.dp.toPx()
                        when (theme) {
                            AppThemeId.YUNXIU_JADE -> {
                                // 云岫玉露：玉雾柔晕 + 白玉浮卡 + 流云金丝 + 正中玉环
                                drawCircle(
                                    color = Color(0xFFC4E5DA).copy(alpha = 0.55f),
                                    radius = size.width * 0.48f,
                                    center = Offset(size.width * 0.22f, size.height * 0.12f)
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.94f),
                                    topLeft = Offset(p4, p4),
                                    size = Size(size.width - p8, size.height - p10 - p4),
                                    cornerRadius = CornerRadius(p8, p8)
                                )
                                drawRoundRect(
                                    color = Color(0xFFB9934C).copy(alpha = 0.45f),
                                    topLeft = Offset(p4, p4),
                                    size = Size(size.width - p8, size.height - p10 - p4),
                                    cornerRadius = CornerRadius(p8, p8),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.9.dp.toPx())
                                )
                                drawRoundRect(
                                    color = Color(0xFF162925).copy(alpha = 0.42f),
                                    topLeft = Offset(p10, p10),
                                    size = Size(size.width * 0.38f, p3),
                                    cornerRadius = CornerRadius(p2, p2)
                                )
                                drawCircle(
                                    color = accent,
                                    radius = p6,
                                    center = Offset(size.width / 2f, size.height - p6)
                                )
                            }

                            AppThemeId.XUANTIAN_STAR -> {
                                // 玄天星象：深玄夜空 + 同心星盘弧 + 鎏金底线 + 发光满月
                                val cx = size.width * 0.72f
                                val cy = size.height * 0.45f
                                drawCircle(
                                    color = Color(0xFFDFC289).copy(alpha = 0.30f),
                                    radius = p10 + p4,
                                    center = Offset(cx, cy),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.9.dp.toPx())
                                )
                                drawArc(
                                    color = accent,
                                    startAngle = -90f,
                                    sweepAngle = 210f,
                                    useCenter = false,
                                    topLeft = Offset(cx - p10, cy - p10),
                                    size = Size(p10 * 2f, p10 * 2f),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawRoundRect(
                                    color = Color(0xFFECF5F2).copy(alpha = 0.72f),
                                    topLeft = Offset(p6, p10),
                                    size = Size(size.width * 0.34f, p3),
                                    cornerRadius = CornerRadius(p2, p2)
                                )
                                drawRoundRect(
                                    color = Color(0xFFDFC289).copy(alpha = 0.65f),
                                    topLeft = Offset(p6, p10 + p8),
                                    size = Size(size.width * 0.24f, p2),
                                    cornerRadius = CornerRadius(p2, p2)
                                )
                                drawLine(
                                    color = Color(0xFFDFC289).copy(alpha = 0.45f),
                                    start = Offset(p4, size.height - p6),
                                    end = Offset(size.width - p4, size.height - p6),
                                    strokeWidth = 0.8.dp.toPx()
                                )
                                drawCircle(
                                    color = accent,
                                    radius = p4 + 1.dp.toPx(),
                                    center = Offset(size.width / 2f, size.height - p6)
                                )
                            }

                            AppThemeId.SUJIAN_SCROLL -> {
                                // 素笺道卷：宣纸细墨框 + 传统节气色带 + 朱砂落印
                                drawRoundRect(
                                    color = Color(0xFFFBF8F1),
                                    topLeft = Offset(p4, p3),
                                    size = Size(size.width - p8, size.height - p8),
                                    cornerRadius = CornerRadius(p3, p3)
                                )
                                drawRoundRect(
                                    color = Color(0xFFDDD4C2),
                                    topLeft = Offset(p4, p3),
                                    size = Size(size.width - p8, size.height - p8),
                                    cornerRadius = CornerRadius(p3, p3),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                                )
                                // Traditional pigment ribbon
                                val barY = size.height - p10 - p3
                                val barW = size.width - p10 * 2f
                                drawRect(Color(0xFF2A6557), Offset(p10, barY), Size(barW * 0.42f, p4))
                                drawRect(Color(0xFF4C6F8C), Offset(p10 + barW * 0.44f, barY), Size(barW * 0.28f, p4))
                                drawRect(Color(0xFFA87D3E), Offset(p10 + barW * 0.74f, barY), Size(barW * 0.26f, p4))
                                // Cinnabar seal stamp
                                drawRoundRect(
                                    color = Color(0xFFB54234),
                                    topLeft = Offset(size.width - p10 * 2f, p8),
                                    size = Size(p10, p10),
                                    cornerRadius = CornerRadius(p2, p2),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
                                )
                                drawRoundRect(
                                    color = Color(0xFF1D2320).copy(alpha = 0.65f),
                                    topLeft = Offset(p10, p10),
                                    size = Size(size.width * 0.36f, p3),
                                    cornerRadius = CornerRadius(p2, p2)
                                )
                            }

                            AppThemeId.QINGBI_GLASS -> {
                                // 青碧琉璃：通透流光底 + 高对比白玉磨砂浮卡 + 悬浮胶囊底栏
                                drawCircle(
                                    color = Color(0xFF6DD4C8).copy(alpha = 0.45f),
                                    radius = size.width * 0.52f,
                                    center = Offset(size.width * 0.82f, size.height * 0.14f)
                                )
                                drawCircle(
                                    color = Color(0xFF9EB9F5).copy(alpha = 0.38f),
                                    radius = size.width * 0.42f,
                                    center = Offset(size.width * 0.15f, size.height * 0.85f)
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.94f),
                                    topLeft = Offset(p4, p4),
                                    size = Size(size.width - p8, size.height - p10 - p6),
                                    cornerRadius = CornerRadius(p10, p10)
                                )
                                drawRoundRect(
                                    color = Color(0xFF0F2626).copy(alpha = 0.48f),
                                    topLeft = Offset(p10 + p2, p10),
                                    size = Size(size.width * 0.40f, p3),
                                    cornerRadius = CornerRadius(p2, p2)
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.96f),
                                    topLeft = Offset(p8, size.height - p10),
                                    size = Size(size.width - p10 * 1.6f, p8),
                                    cornerRadius = CornerRadius(p6, p6)
                                )
                                drawCircle(
                                    color = accent,
                                    radius = p3 + 1.dp.toPx(),
                                    center = Offset(size.width / 2f, size.height - p6)
                                )
                            }
                        }
                    }
                    if (selected) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "已选中",
                            tint = accent,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    theme.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    theme.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun NestOverviewDialog(
    state: TuanJiUiState,
    onDismiss: () -> Unit,
    onSaveNickname: (String) -> Unit,
    onGoBills: () -> Unit,
    onGoAssets: () -> Unit,
    onGoItems: () -> Unit
) {
    var nickname by remember { mutableStateOf(state.nestNickname) }
    val overview = state.ledgerOverview
    val totalExpense = overview.totalNetExpenseCents
    val totalIncome = overview.totalIncomeCents
    val latestNetWorth = remember(state.snapshotPeriods) {
        state.snapshotPeriods.firstOrNull()?.let { AssetSnapshotEngine.evaluatePeriod(it.entries).netWorthCents }
    }
    val trackedDays = overview.trackedDays

    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("账本总览") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text("账本昵称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("累计记账天数：$trackedDays 天 · 共 ${overview.activeCount} 笔", style = MaterialTheme.typography.bodyMedium)
                        Text(financialAmount("历史累计支出：${FormatUtils.formatYuan(totalExpense)}"), style = MaterialTheme.typography.bodyMedium)
                        Text(financialAmount("历史累计收入：${FormatUtils.formatYuan(totalIncome)}"), style = MaterialTheme.typography.bodyMedium)
                        if (latestNetWorth != null) {
                            Text(financialAmount("最新盘点净资产：${FormatUtils.formatYuan(latestNetWorth)}"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = onGoBills, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("去账单", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = onGoAssets, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("去资产", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = onGoItems, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("去物品", maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        confirmButton = {
            Button(modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                onSaveNickname(nickname)
                onDismiss()
            }) { Text("保存名称", maxLines = 1, softWrap = false) }
        },
        dismissButton = { TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun ProviderUsagePanel(loadMessages: suspend () -> List<AiChatMessageEntity>) {
    var expanded by remember { mutableStateOf(false) }
    var allTime by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { expanded = !expanded }.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
        ) {
            Text("智记用量", style = MaterialTheme.typography.titleSmall)
            Text(if (expanded) "收起" else "查看明细", color = MaterialTheme.colorScheme.primary)
        }
        if (!expanded) return@Column
        Row {
            listOf("本月", "全部时间").forEachIndexed { index, label ->
                TextButton(onClick = { allTime = index == 1 }, enabled = allTime != (index == 1)) { Text(label) }
            }
        }
        val groups by produceState<Map<String, List<AiUsageMetrics>>?>(null, allTime) {
            value = null
            val period = if (allTime) null else java.time.YearMonth.now()
            val messages = loadMessages()
            value = withContext(Dispatchers.Default) {
                val zone = java.time.ZoneId.systemDefault()
                messages.asSequence().filter {
                    period == null || period == java.time.YearMonth.from(java.time.Instant.ofEpochMilli(it.createdAtMillis).atZone(zone))
                }.mapNotNull(AiUsageParser::extractMessageUsage)
                    .groupBy { it.providerName.ifBlank { "旧记录（未标明服务商）" } }
            }
        }
        val loaded = groups
        when {
            loaded == null -> Text("正在汇总…")
            loaded.isEmpty() -> Text("此期间暂无智记用量记录")
            else -> {
                if (loaded.size > 1) {
                    Text("所有服务商", style = MaterialTheme.typography.titleMedium)
                    AiProviderUsageDetails(remember(loaded) { AiUsageParser.summarize(loaded.values.flatten()) })
                }
                loaded.forEach { (name, records) ->
                    Text(name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
                    AiProviderUsageDetails(remember(records) { AiUsageParser.summarize(records) })
                }
            }
        }
        Text("仅统计本机保留的智记对话，不含连接测试和已删除会话。" + AiUsageParser.DISCLAIMER_TEXT,
            Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun AiProvidersManagerDialog(
    loadUsageMessages: suspend () -> List<AiChatMessageEntity>,
    providers: List<AiProviderEntity>,
    testResult: Pair<Long, LlmCallResult>?,
    isTestingProvider: Boolean,
    modelFetchState: ModelFetchUiState,
    onDismiss: () -> Unit,
    onOpenPrivacySecurity: () -> Unit,
    onSave: (AiProviderEntity, (Boolean) -> Unit) -> Unit,
    onSetActive: (Long) -> Unit,
    aiEnabled: Boolean,
    onSetAiEnabled: (Boolean) -> Unit,
    aiReminders: Boolean,
    onSetAiReminders: (Boolean) -> Unit,
    onDelete: (AiProviderEntity) -> Unit,
    onTest: (AiProviderEntity) -> Unit,
    onFetchModels: (AiProviderEntity) -> Unit,
    onClearModelFetch: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    var editingProvider by remember { mutableStateOf<AiProviderEntity?>(null) }
    var editingHintBanner by remember { mutableStateOf<String?>(null) }
    var editingAutoActivate by remember { mutableStateOf(false) }
    var editorSessionId by remember { mutableIntStateOf(0) }
    var isSavingProvider by remember { mutableStateOf(false) }

    val activeProvider = remember(providers) {
        providers.firstOrNull { it.isActive && it.isEnabled && it.apiKey.isNotBlank() }
    }
    fun closeEditor() {
        onClearModelFetch()
        isSavingProvider = false
        editingProvider = null
        editingHintBanner = null
        editingAutoActivate = false
    }

    fun openEditor(p: AiProviderEntity, hint: String? = null, precheckActive: Boolean = false) {
        onClearModelFetch()
        editorSessionId++
        isSavingProvider = false
        editingHintBanner = hint
        editingAutoActivate = precheckActive
        editingProvider = p
    }

    if (editingProvider != null) {
        val target = editingProvider!!
        BackHandler { closeEditor() }
        key(editorSessionId) {
            AiProviderEditPage(
                provider = target,
                initialSetActive = target.isActive || editingAutoActivate,
                bannerHint = editingHintBanner,
                isSaving = isSavingProvider,
                testResult = testResult?.takeIf { it.first == target.id }?.second,
                isTestingProvider = isTestingProvider,
                modelFetchState = modelFetchState.takeIf { it.providerId == target.id },
                onBack = { closeEditor() },
                onTest = { updated -> onTest(updated) },
                onFetchModels = { updated -> onFetchModels(updated) },
                onDelete = if (!target.isBuiltIn && target.id != 0L) {
                    {
                        onDelete(target)
                        closeEditor()
                    }
                } else null,
                onSave = { updated ->
                    if (!isSavingProvider) {
                        isSavingProvider = true
                        onSave(updated) { ok ->
                            isSavingProvider = false
                            if (ok) closeEditor()
                        }
                    }
                }
            )
        }
        return
    }

    SettingsScaffold(
        title = "AI 服务商",
        subtitle = "选模型、填密钥，再开启外部 AI",
        onBack = onDismiss,
        scrollable = false,
        actions = {
            IconButton(
                onClick = {
                    openEditor(
                        AiProviderEntity(
                            name = "我的自定义 AI",
                            category = AiProviderCategory.CUSTOM,
                            protocol = AiProtocol.OPENAI_COMPATIBLE,
                            baseUrl = "https://",
                            apiKey = "",
                            modelId = "",
                            supportsVision = true,
                            isActive = false,
                            isEnabled = true,
                            isBuiltIn = false,
                            helperHint = "填写你的专属接口地址与密钥后，可一键拉取可用模型。"
                        )
                    )
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新增自定义兼容接口")
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            // 顶部单行当前服务商摘要卡（v7 1:1，无伪用量数字）
            Surface(
                shape = RoundedCornerShape(design.cardCorner),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CartoonIconBadge("ledger_tech", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 34.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            activeProvider?.name ?: "本地指令",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (activeProvider != null) "已选择 · ${activeProvider.modelId}"
                            else "默认离线解析 · 零联网请求",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (activeProvider != null) {
                        OutlinedButton(
                            onClick = { openEditor(activeProvider) },
                            shape = RoundedCornerShape(design.buttonCorner),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("配置", maxLines = 1, softWrap = false)
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(design.chipCorner),
                            color = ext.incomeColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                "离线",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = ext.incomeColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "provider_usage") {
                    ProviderUsagePanel(loadUsageMessages)
                }
                item(key = "ai_reminders") {
                    SettingsSwitchRow(
                        title = "智记提醒",
                        subtitle = "在智记页提示备份，记账后提醒预算进度。只在本机计算",
                        checked = aiReminders,
                        onCheckedChange = onSetAiReminders
                    )
                }
                item(key = "external_ai_switch") {
                    SettingsSwitchRow(
                        title = "启用外部 AI",
                        subtitle = if (activeProvider == null) "请先配置下方模型，或点右上角添加兼容接口"
                            else "关闭后保留模型配置，手工记账和本地指令照常可用",
                        checked = aiEnabled,
                        enabled = activeProvider != null || aiEnabled,
                        onCheckedChange = onSetAiEnabled
                    )
                }
                // 定稿 v7 交互：点行切换（无 Key 自动引导进编辑），右侧独立「编辑」按钮
                items(providers, key = { it.id }) { p ->
                    val hasKey = p.apiKey.isNotBlank()
                    val isCur = activeProvider?.id == p.id
                    Surface(
                        color = if (isCur) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(design.chipCorner),
                        border = BorderStroke(
                            if (isCur) LocalTuanJiDesign.current.cardBorderWidth * 2 else LocalTuanJiDesign.current.cardBorderWidth,
                            if (isCur) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else ext.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(design.chipCorner))
                            .clickable {
                                if (hasKey) {
                                    onSetActive(p.id)
                                } else {
                                    openEditor(
                                        p,
                                        hint = "请先填写 ${p.name} 的 API Key，已为你预选「设为当前默认」（可按需关闭）",
                                        precheckActive = true
                                    )
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        p.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (p.supportsVision) {
                                        Surface(
                                            shape = RoundedCornerShape(design.chipCorner),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                "识图",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    if (hasKey) "已配密钥 · ${p.modelId.ifBlank { "未选模型" }}"
                                    else "未填密钥 · 点此配置",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (hasKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isCur) {
                                Surface(
                                    shape = RoundedCornerShape(design.chipCorner),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        "使用中",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { openEditor(p) },
                                shape = RoundedCornerShape(design.buttonCorner),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("编辑", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenPrivacySecurity,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(design.buttonCorner),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text("隐私安全 ›", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderEditPage(
    provider: AiProviderEntity,
    initialSetActive: Boolean,
    bannerHint: String?,
    isSaving: Boolean,
    testResult: LlmCallResult?,
    isTestingProvider: Boolean,
    modelFetchState: ModelFetchUiState?,
    onBack: () -> Unit,
    onTest: (AiProviderEntity) -> Unit,
    onFetchModels: (AiProviderEntity) -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (AiProviderEntity) -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    var name by remember { mutableStateOf(provider.name) }
    val protocol = provider.protocol
    var baseUrl by remember { mutableStateOf(provider.baseUrl) }
    var apiKey by remember { mutableStateOf(provider.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var modelId by remember { mutableStateOf(provider.modelId) }
    var modelSearch by remember { mutableStateOf("") }
    var thinkingEffort by remember { mutableStateOf(provider.thinkingEffort) }
    var supportsVision by remember { mutableStateOf(provider.supportsVision) }
    var setAsActive by remember { mutableStateOf(initialSetActive) }
    var showAdvanced by remember { mutableStateOf(!provider.isBuiltIn) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    fun buildCurrent() = provider.copy(
        name = name.trim().ifBlank { provider.name },
        protocol = protocol,
        baseUrl = baseUrl.trim(),
        apiKey = apiKey.trim(),
        modelId = modelId.trim(),
        thinkingEffort = thinkingEffort,
        supportsVision = supportsVision,
        isActive = setAsActive,
        isEnabled = true
    )

    fun validateUrlOnly(): Boolean {
        val urlErr = LlmHttpClient.validateEndpointUrl(baseUrl.trim(), allowLocalCleartext = BuildConfig.DEBUG)
        if (urlErr != null) {
            formError = urlErr
            return false
        }
        formError = null
        return true
    }

    fun validateAndSave() {
        val current = buildCurrent()
        val urlErr = LlmHttpClient.validateEndpointUrl(current.baseUrl, allowLocalCleartext = BuildConfig.DEBUG)
        formError = when {
            name.trim().isBlank() -> "请填写服务商名称"
            urlErr != null -> urlErr
            current.modelId.isBlank() -> "请填写或拉取一个可用模型名称"
            current.isActive && current.apiKey.isBlank() -> "设为默认服务商前请先填写 API Key"
            else -> null
        }
        if (formError == null) {
            onSave(current)
        }
    }

    val fetchedModels = modelFetchState?.result?.models.orEmpty()
    val filteredModels = remember(fetchedModels, modelSearch) {
        if (modelSearch.isBlank()) fetchedModels
        else fetchedModels.filter { it.contains(modelSearch.trim(), ignoreCase = true) }
    }

    SettingsScaffold(
        title = "配置 ${provider.name}",
        subtitle = provider.protocol.label,
        onBack = onBack,
        scrollable = false
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!bannerHint.isNullOrBlank()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(design.chipCorner)
                        ) {
                            Text(
                                bannerHint,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
                if (provider.helperHint.isNotBlank()) {
                    item {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f), shape = RoundedCornerShape(design.chipCorner)) {
                            Text(provider.helperHint, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it; formError = null },
                        label = { Text("密钥 (API Key)") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "隐藏" else "显示", maxLines = 1, softWrap = false) }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = modelId,
                            onValueChange = { modelId = it; formError = null },
                            label = { Text("模型名称") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { if (validateUrlOnly()) onFetchModels(buildCurrent()) },
                            enabled = modelFetchState?.isLoading != true,
                            shape = RoundedCornerShape(design.buttonCorner),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(52.dp)
                        ) {
                            if (modelFetchState?.isLoading == true) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("拉取模型", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                if (modelFetchState?.result != null) {
                    val fetchRes = modelFetchState.result
                    item {
                        if (fetchRes.success) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(design.chipCorner),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "已拉取 ${fetchRes.models.size} 个可用模型（点选填入）",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (fetchRes.models.size > 6) {
                                        OutlinedTextField(
                                            value = modelSearch,
                                            onValueChange = { modelSearch = it },
                                            placeholder = { Text("搜索模型，如 flash / deepseek", maxLines = 1) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        filteredModels.take(24).forEach { mId ->
                                            TuanJiFilterChip(
                                                selected = modelId == mId,
                                                onClick = { modelId = mId },
                                                label = { Text(mId, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                "拉取失败：${fetchRes.errorMessage}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                item {
                    SettingsSwitchRow(
                        title = "设为当前默认服务商",
                        checked = setAsActive,
                        onCheckedChange = { setAsActive = it },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                    )
                }
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(design.chipCorner),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(design.chipCorner))
                            .clickable { showAdvanced = !showAdvanced }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("高级参数（接口地址、思考深度）", style = MaterialTheme.typography.labelLarge)
                            Icon(if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                        }
                    }
                    AnimatedVisibility(visible = showAdvanced) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("显示名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Text(protocol.label, style = MaterialTheme.typography.labelMedium)
                            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("接口地址 (Base URL)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            when {
                                LlmHttpClient.isLocalCleartextEndpoint(baseUrl) -> {
                                    Text(
                                        text = if (BuildConfig.DEBUG) {
                                            "调试版明文 HTTP 风险提示：仅限本机地址（localhost / 127.0.0.1 / 10.0.2.2），请求头（含 API Key）及已授权发送的文本、分类与图片不会经 TLS 加密；正式版默认禁用明文 HTTP。"
                                        } else {
                                            "正式版默认禁用明文 HTTP（含本机地址），请求时将被拦截；请改用 HTTPS 接口或为本机模型服务配置 HTTPS。"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                LlmHttpClient.isNonLocalHttpEndpoint(baseUrl) -> {
                                    Text(
                                        text = "公网或局域网接口不支持明文 HTTP，请使用 HTTPS 地址以保护 API Key 与账单外发内容。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Column {
                                Text("思考深度（默认关闭响应更快）", style = MaterialTheme.typography.labelLarge)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    ThinkingEffort.entries.forEach { effort ->
                                        TuanJiFilterChip(
                                            selected = thinkingEffort == effort,
                                            onClick = { thinkingEffort = effort },
                                            label = { Text(effort.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }
                            }
                            SettingsSwitchRow(
                                title = "支持小票/账单识图",
                                checked = supportsVision,
                                onCheckedChange = { supportsVision = it },
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                item {
                    OutlinedButton(
                        onClick = { if (validateUrlOnly()) onTest(buildCurrent()) },
                        enabled = !isTestingProvider && !isSaving,
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        if (isTestingProvider) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在测试连接…", maxLines = 1, softWrap = false)
                        } else {
                            Text("测试连接", maxLines = 1, softWrap = false)
                        }
                    }
                    if (testResult != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (testResult.success) {
                                "连接成功 (${testResult.latencyMs}ms)"
                            } else {
                                "连接失败：${testResult.errorMessage}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (testResult.success) ext.incomeColor else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            if (!formError.isNullOrBlank()) {
                Text(
                    formError!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onDelete != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("删除", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                    }
                }
                Button(
                    onClick = { validateAndSave() },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(design.buttonCorner),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text(if (isSaving) "保存中…" else "保存配置", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }

    if (showDeleteConfirm && onDelete != null) {
        TuanJiConfirmDialog(
            title = "删除自定义服务商？",
            message = "确认删除「${provider.name}」吗？",
            onConfirm = onDelete,
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaxonomyManagerDialog(
    section: TaxonomySection,
    initialRootType: RootType = RootType.EXPENSE,
    state: TuanJiUiState,
    onDismiss: () -> Unit,
    onSaveCategory: (CategoryEntity) -> Unit,
    onArchiveCategory: (Long) -> Unit,
    onSaveLedger: (LedgerEntity) -> Unit,
    onSetDefaultLedger: (Long) -> Unit,
    onArchiveLedger: (Long) -> Unit,
    onUnarchiveLedger: (Long) -> Unit = {},
    onSavePerson: (PersonEntity) -> Unit,
    onArchivePerson: (Long) -> Unit,
    onSavePlatform: (PlatformEntity) -> Unit,
    onArchivePlatform: (Long) -> Unit,
    onSavePaymentAccount: (PaymentAccountEntity) -> Unit,
    onArchivePaymentAccount: (Long) -> Unit,
    onEnableAppLock: (pin: String, enableBiometric: Boolean) -> Unit = { _, _ -> },
    onDisableAppLock: (currentPin: String) -> String? = { null },
    onChangeAppLockPin: (oldPin: String, newPin: String) -> String? = { _, _ -> null },
    onSetBiometricEnabled: (Boolean) -> Unit = {},
    onSetBlockScreenshotsEnabled: (Boolean) -> Unit = {},
    onSetHideInRecentsEnabled: (Boolean) -> Unit = {},
    onRestoreDeletedTransaction: (Long) -> Unit = {},
    onPermanentlyDeleteTransaction: (Long) -> Unit = {},
    onEmptyRecycleBin: () -> Unit = {},
    onRestoreLatestSafetySnapshot: () -> Unit = {}
) {
    val design = LocalTuanJiDesign.current
    var selectedRootType by androidx.compose.runtime.saveable.rememberSaveable(initialRootType) { mutableStateOf(initialRootType) }
    var directoryQuery by androidx.compose.runtime.saveable.rememberSaveable(section) { mutableStateOf("") }
    var expandedKey by androidx.compose.runtime.saveable.rememberSaveable(section) { mutableStateOf("") }
    val term = directoryQuery.trim()
    fun matches(value: String) = value.contains(term, ignoreCase = true)
    fun toggle(key: String) {
        expandedKey = if (expandedKey == key) "" else key
    }
    var showItemForm by remember { mutableStateOf(false) }

    var editId by remember { mutableLongStateOf(0L) }
    var editParentId by remember { mutableStateOf<Long?>(null) }
    var editName by remember { mutableStateOf("") }
    var editNameError by remember { mutableStateOf<String?>(null) }
    var editExtra by remember { mutableStateOf("") }
    var editAccountGroup by remember { mutableStateOf(AccountGroupType.E_WALLET) }
    var editIsLiability by remember { mutableStateOf(false) }
    var editIconKey by remember { mutableStateOf("food_rice") }
    val defaultColor = MaterialTheme.colorScheme.primary.toArgb().toUInt().toLong()
    var editColorHex by remember { mutableLongStateOf(defaultColor) }
    // Preserve non-editable metadata when editing existing records!
    var editIsDefault by remember { mutableStateOf(false) }
    var editSortOrder by remember { mutableIntStateOf(0) }
    var editLastFour by remember { mutableStateOf("") }

    var pendingDeleteLabel by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var lastArchivedId by remember { mutableStateOf<Long?>(null) }

    val openCreateNew: () -> Unit = {
        editId = 0L
        editParentId = null
        editName = ""
        editNameError = null
        editExtra = ""
        editIsDefault = false
        editSortOrder = 0
        editLastFour = ""
        editAccountGroup = AccountGroupType.E_WALLET
        editIsLiability = false
        editIconKey = section.iconKey
        editColorHex = defaultColor
        showItemForm = true
    }
    val createNewLabel = when (section) {
        TaxonomySection.CATEGORIES -> "新增大类"
        TaxonomySection.PEOPLE -> "新增分组"
        else -> "新增项目"
    }

    SettingsScaffold(
        title = section.title,
        subtitle = if (section == TaxonomySection.LEDGERS) "共 ${state.allLedgers.size} 本账本" else null,
        onBack = onDismiss,
        scrollable = false,
        actions = {
            Box(Modifier.padding(end = 10.dp)) {
                com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                    text = createNewLabel,
                    leadingIcon = Icons.Rounded.Add,
                    onClick = openCreateNew,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    horizontalPadding = 12.dp,
                    verticalPadding = 7.dp
                )
            }
        }
    ) {
        val archived = state.allLedgers.firstOrNull { it.id == lastArchivedId && it.isArchived }
        if (section == TaxonomySection.LEDGERS && archived != null) {
            Surface(
                shape = RoundedCornerShape(design.chipCorner),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "已将「${archived.name}」移入历史账本",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        onUnarchiveLedger(archived.id)
                        lastArchivedId = null
                    }) {
                        Text("撤销")
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {

                if (section == TaxonomySection.CATEGORIES) {
                    com.tuanji.bookkeeping.ui.theme.TuanJiSegmentedControl(
                        options = RootType.entries,
                        selectedOption = selectedRootType,
                        label = { it.label },
                        onSelect = { selectedRootType = it },
                        fillWidth = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                }

                com.tuanji.bookkeeping.ui.theme.TuanJiSearchBar(
                    query = directoryQuery,
                    onQueryChange = { directoryQuery = it },
                    placeholder = if (section == TaxonomySection.ACCOUNTS) "搜索账户、机构或尾号" else "搜索名称",
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (section) {
                        TaxonomySection.CATEGORIES -> {
                            val parents = state.categories.filter { it.rootType == selectedRootType && it.parentId == null }
                                .filter { p -> matches(p.name) || state.categories.any { it.parentId == p.id && matches(it.name) } }
                            if (parents.isEmpty()) item { Text("没有匹配的项目") }
                            items(parents, key = { it.id }) { parent ->
                                val children = state.categories.filter { it.parentId == parent.id }
                                val expanded = term.isNotEmpty() || expandedKey == parent.id.toString()
                                com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(12.dp)
                                ) {
                                    Column {
                                        DirectoryHeading(parent.name, children.size, expanded, parent.iconKey, parent.colorHex,
                                            children.take(3).joinToString(" · ") { it.name }) {
                                            if (term.isNotEmpty()) directoryQuery = ""
                                            toggle(parent.id.toString())
                                        }
                                        if (expanded) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Spacer(Modifier.weight(1f))


                                            TextButton(onClick = {
                                                editId = 0L
                                                editParentId = parent.id
                                                editName = ""
                                                editNameError = null
                                                editSortOrder = children.size
                                                editIconKey = parent.iconKey
                                                editColorHex = parent.colorHex
                                                showItemForm = true
                                            }) { Text("+子类", maxLines = 1, softWrap = false) }
                                            IconButton(onClick = {
                                                editId = parent.id
                                                editParentId = null
                                                editName = parent.name
                                                editNameError = null
                                                editSortOrder = parent.sortOrder
                                                editIconKey = parent.iconKey
                                                editColorHex = parent.colorHex
                                                showItemForm = true
                                            }) { Icon(Icons.Rounded.Edit, contentDescription = "编辑", modifier = Modifier.size(18.dp)) }
                                            IconButton(onClick = {
                                                pendingDeleteLabel = "删除分类「${parent.name}」及其 ${children.size} 个子类吗？（历史账单名称会保留不受影响）" to {
                                                    onArchiveCategory(parent.id)
                                                }
                                            }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        if (children.isNotEmpty()) {
                                            Spacer(Modifier.height(6.dp))
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                children.forEach { child ->
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.surface,
                                                        shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner),
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                                            .clickable {
                                                                editId = child.id
                                                                editParentId = parent.id
                                                                editName = child.name
                                                                editNameError = null
                                                                editSortOrder = child.sortOrder
                                                                editIconKey = child.iconKey
                                                                editColorHex = child.colorHex
                                                                showItemForm = true
                                                            }
                                                    ) {
                                                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                            CartoonIconBadge(child.iconKey, child.colorHex, size = 22.dp)
                                                            Spacer(Modifier.width(5.dp))
                                                            Text(child.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                        }

                        TaxonomySection.PEOPLE -> {
                            val groups = state.people.filter { it.parentId == null }
                                .filter { p -> matches(p.name) || state.people.any { it.parentId == p.id && matches(it.name) } }
                            if (groups.isEmpty()) item { Text("没有匹配的项目") }
                            items(groups, key = { it.id }) { grp ->
                                val members = state.people.filter { it.parentId == grp.id }
                                val expanded = term.isNotEmpty() || expandedKey == grp.id.toString()
                                com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(12.dp)
                                ) {
                                    Column {
                                        DirectoryHeading(grp.name, members.size, expanded, grp.iconKey, grp.colorHex,
                                            members.take(3).joinToString(" · ") { it.name }) {
                                            if (term.isNotEmpty()) directoryQuery = ""
                                            toggle(grp.id.toString())
                                        }
                                        if (expanded) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Spacer(Modifier.weight(1f))


                                            TextButton(onClick = {
                                                editId = 0L
                                                editParentId = grp.id
                                                editName = ""
                                                editNameError = null
                                                editExtra = ""
                                                editSortOrder = members.size
                                                editIconKey = "person_buddy"
                                                editColorHex = grp.colorHex
                                                showItemForm = true
                                            }) { Text("+成员", maxLines = 1, softWrap = false) }
                                            IconButton(onClick = {
                                                editId = grp.id
                                                editParentId = null
                                                editName = grp.name
                                                editNameError = null
                                                editExtra = grp.note
                                                editSortOrder = grp.sortOrder
                                                editIconKey = grp.iconKey
                                                editColorHex = grp.colorHex
                                                showItemForm = true
                                            }) { Icon(Icons.Rounded.Edit, contentDescription = "编辑", modifier = Modifier.size(18.dp)) }
                                            IconButton(onClick = {
                                                pendingDeleteLabel = "删除关联人分组「${grp.name}」及其成员吗？" to {
                                                    onArchivePerson(grp.id)
                                                }
                                            }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        if (members.isNotEmpty()) {
                                            Spacer(Modifier.height(6.dp))
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                members.forEach { m ->
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.surface,
                                                        shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner),
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                                            .clickable {
                                                                editId = m.id
                                                                editParentId = grp.id
                                                                editName = m.name
                                                                editNameError = null
                                                                editExtra = m.note
                                                                editSortOrder = m.sortOrder
                                                                editIconKey = m.iconKey
                                                                editColorHex = m.colorHex
                                                                showItemForm = true
                                                            }
                                                    ) {
                                                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                            CartoonIconBadge(m.iconKey, m.colorHex, size = 22.dp)
                                                            Spacer(Modifier.width(5.dp))
                                                            Text(m.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                                        }
                                                    }
                                                }
                                        }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        TaxonomySection.LEDGERS -> {
                            val defaultLedger = state.ledgers.firstOrNull { it.isDefault } ?: state.ledgers.firstOrNull()
                            if (defaultLedger != null && term.isEmpty()) {
                                item(key = "default_ledger_hero") {
                                    val hero = rememberTuanJiHeroPalette(vivid = true)
                                    TuanJiHeroCard(vivid = true, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            CartoonIconBadge(defaultLedger.iconKey, defaultLedger.colorHex, size = 44.dp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(
                                                        defaultLedger.name,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = hero.onHero,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    TuanJiTag(
                                                        text = "默认账本",
                                                        containerColor = hero.pillBg,
                                                        contentColor = hero.onHero,
                                                        compact = true
                                                    )
                                                }
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    "共 ${state.allLedgers.size} 本账本 · ${state.ledgers.size} 本正在使用",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = hero.onHeroMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Text(
                                    "正在使用",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                            items(state.ledgers.filter { matches(it.name) }.sortedByDescending { it.isDefault }, key = { it.id }) { item ->
                                com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 9.dp, bottom = 9.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CartoonIconBadge(item.iconKey, item.colorHex, size = 36.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    item.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (item.isDefault) {
                                                    Spacer(Modifier.width(6.dp))
                                                    TuanJiTag(
                                                        text = "默认",
                                                        containerColor = MaterialTheme.colorScheme.primary,
                                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                                        compact = true
                                                    )
                                                }
                                            }
                                            Text(
                                                item.description.ifBlank { if (item.isDefault) "默认归属账本" else "参与日常记账" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!item.isDefault) {
                                            TextButton(
                                                onClick = { onSetDefaultLedger(item.id) },
                                                contentPadding = PaddingValues(horizontal = 6.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("设默认", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                editId = item.id; editName = item.name; editNameError = null; editExtra = item.description
                                                editIsDefault = item.isDefault; editSortOrder = item.sortOrder
                                                editIconKey = item.iconKey; editColorHex = item.colorHex; showItemForm = true
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "编辑${item.name}", modifier = Modifier.size(18.dp))
                                        }
                                        if (state.ledgers.size > 1 && !item.isDefault) {
                                            TuanJiSwitch(
                                                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "${item.name}，参与日常记账" },
                                                checked = true,
                                                onCheckedChange = { enabled ->
                                                    if (!enabled) {
                                                        pendingDeleteLabel = "将「${item.name}」移入历史账本吗？（历史流水完整保留，可在账单与统计中查询，随时可重新启用）" to {
                                                            onArchiveLedger(item.id)
                                                            lastArchivedId = item.id
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            val archivedLedgers = state.allLedgers.filter { it.isArchived && matches(it.name) }
                            if (archivedLedgers.isNotEmpty()) {
                                item {
                                    if (term.isNotEmpty()) Text("历史账本", style = MaterialTheme.typography.labelLarge)
                                    else DirectoryHeading("历史账本", archivedLedgers.size, expandedKey == "history") { toggle("history") }

                                }
                                if (term.isNotEmpty() || expandedKey == "history") items(archivedLedgers, key = { "arch_${it.id}" }) { item ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                        shape = RoundedCornerShape(design.chipCorner)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CartoonIconBadge(item.iconKey, item.colorHex, size = 38.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    item.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    item.description.ifBlank { "仅查历史 · 不参与日常记账" },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            TuanJiSwitch(
                                                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "${item.name}，参与日常记账" },
                                                checked = false,
                                                onCheckedChange = { enabled ->
                                                    if (enabled) onUnarchiveLedger(item.id)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        TaxonomySection.PLATFORMS -> {
                            items(state.platforms.filter { matches(it.name) }, key = { it.id }) { item ->
                                SimpleTaxonomyRow(
                                    iconKey = item.iconKey,
                                    colorHex = item.colorHex,
                                    title = item.name,
                                    subtitle = "消费平台",
                                    onEdit = {
                                        editId = item.id; editName = item.name; editNameError = null; editSortOrder = item.sortOrder
                                        editIconKey = item.iconKey; editColorHex = item.colorHex; showItemForm = true
                                    },
                                    onDelete = {
                                        pendingDeleteLabel = "删除消费平台「${item.name}」吗？" to { onArchivePlatform(item.id) }
                                    }
                                )
                            }
                        }

                        TaxonomySection.ACCOUNTS -> {
                            val byType = state.paymentAccounts.filter { it.matchesDirectory(term) }.groupBy { it.groupType }
                            if (byType.isEmpty()) item { Text("没有匹配的账户") }
                            byType.forEach { (type, accounts) ->
                                val expanded = term.isNotBlank() || expandedKey == type.name
                                item("group_" + type.name) {
                                    val first = accounts.first()
                                    if (term.isNotEmpty()) Text(type.label, style = MaterialTheme.typography.labelLarge)
                                    else DirectoryHeading(type.label, accounts.size, expanded, first.iconKey, first.colorHex,
                                        accounts.take(2).joinToString(" · ") { it.name }) { toggle(type.name) }
                                }
                                if (expanded) items(accounts, key = { it.id }) { acc ->
                                SimpleTaxonomyRow(
                                    iconKey = acc.iconKey,
                                    colorHex = acc.colorHex,
                                    title = acc.name,
                                    subtitle = listOf(acc.institution, acc.lastFour.takeIf { it.isNotBlank() }?.let { "尾号 $it" }.orEmpty(),
                                        if (acc.isLiability) "负债" else "").filter { it.isNotBlank() }.joinToString(" · "),
                                    onEdit = {
                                        editId = acc.id; editName = acc.name; editNameError = null; editExtra = acc.institution
                                        editAccountGroup = acc.groupType; editIsLiability = acc.isLiability
                                        editSortOrder = acc.sortOrder; editLastFour = acc.lastFour
                                        editIconKey = acc.iconKey; editColorHex = acc.colorHex; showItemForm = true
                                    },
                                    onDelete = {
                                        pendingDeleteLabel = "删除支付账户「${acc.name}」吗？（历史账单记录仍会保留）" to { onArchivePaymentAccount(acc.id) }
                                    }
                                )
                            }
                            }
                        }
                    }
                }
            }
    }

    if (showItemForm) {
        Dialog(
            onDismissRequest = { showItemForm = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            SyncDialogSystemBars()
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                SettingsScaffold(
                    title = (if (editId == 0L) "新增" else "编辑") + section.title,
                    onBack = { showItemForm = false },
                    scrollable = false
                ) {
                    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            item {
                                OutlinedTextField(
                                    value = editName,
                                    onValueChange = { editName = it; editNameError = null },
                                    label = { Text("名称") },
                                    isError = editNameError != null,
                                    supportingText = editNameError?.let { m -> { Text(m) } },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (section == TaxonomySection.ACCOUNTS) {
                                item {
                                    Text("账户类型", style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AccountGroupType.entries.forEach { gt ->
                                            TuanJiFilterChip(
                                                selected = editAccountGroup == gt,
                                                onClick = {
                                                    editAccountGroup = gt
                                                    editIsLiability = gt.defaultLiability
                                                },
                                                label = { Text(gt.label, maxLines = 1, softWrap = false) }
                                            )
                                        }
                                    }
                                }
                                item {
                                    OutlinedTextField(value = editExtra, onValueChange = { editExtra = it }, label = { Text("所属机构（如招行、Visa、山姆）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    SettingsSwitchRow(
                                        title = "计为信用负债账户",
                                        checked = editIsLiability,
                                        onCheckedChange = { editIsLiability = it },
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                                    )
                                }
                            } else if (section == TaxonomySection.LEDGERS) {
                                item {
                                    OutlinedTextField(value = editExtra, onValueChange = { editExtra = it }, label = { Text("备注（选填）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    SettingsSwitchRow(
                                        title = "设为默认账本",
                                        checked = editIsDefault,
                                        onCheckedChange = { editIsDefault = it },
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                                    )
                                }
                            } else if (section == TaxonomySection.PEOPLE) {
                                item { OutlinedTextField(value = editExtra, onValueChange = { editExtra = it }, label = { Text("备注（选填）") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                            }
                            item {
                                IconAndColorPickerSection(
                                    selectedIconKey = editIconKey,
                                    selectedColorHex = editColorHex,
                                    onIconSelected = { editIconKey = it },
                                    onColorSelected = { editColorHex = it }
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                            if (editId != 0L && (section == TaxonomySection.CATEGORIES || section == TaxonomySection.PEOPLE)) {
                                TextButton(onClick = {
                                    val idToDelete = editId
                                    val labelToDelete = editName
                                    showItemForm = false
                                    pendingDeleteLabel = "确认删除「$labelToDelete」吗？" to {
                                        if (section == TaxonomySection.CATEGORIES) onArchiveCategory(idToDelete) else onArchivePerson(idToDelete)
                                    }
                                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                            }
                            Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                                if (editName.isBlank()) {
                                    editNameError = "请输入名称"
                                    return@Button
                                }
                                when (section) {
                                    TaxonomySection.CATEGORIES -> onSaveCategory(
                                        CategoryEntity(
                                            id = editId,
                                            rootType = selectedRootType,
                                            parentId = editParentId,
                                            name = editName.trim(),
                                            iconKey = editIconKey,
                                            colorHex = editColorHex,
                                            sortOrder = editSortOrder
                                        )
                                    )
                                    TaxonomySection.LEDGERS -> onSaveLedger(
                                        LedgerEntity(
                                            id = editId,
                                            name = editName.trim(),
                                            iconKey = editIconKey,
                                            colorHex = editColorHex,
                                            description = editExtra.trim(),
                                            isDefault = editIsDefault,
                                            sortOrder = editSortOrder
                                        )
                                    )
                                    TaxonomySection.PEOPLE -> onSavePerson(
                                        PersonEntity(
                                            id = editId,
                                            parentId = editParentId,
                                            name = editName.trim(),
                                            iconKey = editIconKey,
                                            colorHex = editColorHex,
                                            note = editExtra.trim(),
                                            sortOrder = editSortOrder
                                        )
                                    )
                                    TaxonomySection.PLATFORMS -> onSavePlatform(
                                        PlatformEntity(
                                            id = editId,
                                            name = editName.trim(),
                                            iconKey = editIconKey,
                                            colorHex = editColorHex,
                                            sortOrder = editSortOrder
                                        )
                                    )
                                    TaxonomySection.ACCOUNTS -> onSavePaymentAccount(
                                        PaymentAccountEntity(
                                            id = editId,
                                            name = editName.trim(),
                                            groupType = editAccountGroup,
                                            institution = editExtra.trim().ifBlank { editName.trim() },
                                            iconKey = editIconKey,
                                            colorHex = editColorHex,
                                            lastFour = editLastFour,
                                            isLiability = editIsLiability,
                                            sortOrder = editSortOrder
                                        )
                                    )
                                }
                                showItemForm = false
                            }) { Text("保存") }
                        }
                    }
                }
                }
            }
        }
    }

    pendingDeleteLabel?.let { (msg, action) ->
        TuanJiConfirmDialog(
            title = if (section == TaxonomySection.LEDGERS) "移入历史账本" else "确认删除",
            confirmText = if (section == TaxonomySection.LEDGERS) "移入历史账本" else "确认删除",
            isDestructive = section != TaxonomySection.LEDGERS,
            message = msg,
            onConfirm = action,
            onDismiss = { pendingDeleteLabel = null }
        )
    }
}

@Composable
private fun SimpleTaxonomyRow(
    iconKey: String,
    colorHex: Long,
    title: String,
    subtitle: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    com.tuanji.bookkeeping.ui.theme.TuanJiCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CartoonIconBadge(iconKey, colorHex, size = 38.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.Edit, contentDescription = "编辑", modifier = Modifier.size(18.dp)) }
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            }
        }
    }
}

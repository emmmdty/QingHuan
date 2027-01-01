package com.tuanji.bookkeeping.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tuanji.bookkeeping.BuildConfig
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsDivider
import com.tuanji.bookkeeping.ui.components.SettingsGroup
import com.tuanji.bookkeeping.ui.components.SettingsGroupTitle
import com.tuanji.bookkeeping.ui.components.SettingsHint
import com.tuanji.bookkeeping.ui.components.SettingsRow
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiProgressBar
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import com.tuanji.bookkeeping.voice.OfflineVoicePluginManager
import com.tuanji.bookkeeping.voice.VoicePluginState
import com.tuanji.bookkeeping.widget.FloatingBallService
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider

enum class TaxonomySection(val title: String, val subtitle: String, val iconKey: String) {
    CATEGORIES("收支分类", "支出、收入与不计收支两级分类", "food_bento"),
    LEDGERS("账本管理", "按生活、旅行、人情等打标签", "ledger_daily"),
    PEOPLE("关联人分组", "按家人、朋友、同事分组管理", "person_friend"),
    PLATFORMS("消费平台", "淘宝、美团、京东、线下门店等", "plat_app"),
    ACCOUNTS("支付账户", "微信、支付宝、银行卡、信用与储值卡", "card_credit")
}

/**
 * 「我的」首页（成熟三层信息架构：5 组 12 项高频入口，低频设置收拢到 L2 汇聚页，高频项一键直达）。
 * 组 1（记账与智能）：自动记账 / AI 与语音 / 记账习惯
 * 组 2（账本与资料）：账本管理 / 分类与资料
 * 组 3（外观与快捷）：外观主题 / 悬浮球与桌面组件
 * 组 4（数据与安全）：数据管理 / 回收站 / 隐私安全
 * 组 5（帮助与关于）：使用指南 / 关于清欢账本
 */
@Composable
fun ManageAndSettingsScreen(
    state: TuanJiUiState,
    onOpenAutoBookkeeping: () -> Unit,
    onOpenAiVoiceHub: () -> Unit = {}, onOpenHabits: () -> Unit = {},
    onOpenDirectory: (String) -> Unit,
    onOpenCatalogHub: () -> Unit = {},
    onOpenTheme: () -> Unit,
    onOpenShortcuts: () -> Unit = {},
    onOpenDataManagement: () -> Unit,
    onOpenRecycle: () -> Unit,
    onOpenPrivacySecurity: () -> Unit = {},
    onOpenUserGuide: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onUpdateNestNickname: (String) -> Unit,
    onNavigateToBills: () -> Unit,
    onNavigateToAssets: (subTab: Int) -> Unit
) {
    val design = LocalTuanJiDesign.current
    val context = LocalContext.current
    val voiceManager = remember(context) { OfflineVoicePluginManager.getInstance(context) }
    val voiceState by voiceManager.state.collectAsStateWithLifecycle()
    val recordedDays = state.ledgerOverview.recordedDates.size
    var showNestOverviewDialog by remember { mutableStateOf(false) }

    val auto = autoBookkeepingOverview(state)
    val autoEnabled = auto.anyEnabled
    val autoEffective = auto.allEnabledEffective
    val autoAnyEffective = auto.anyEffective
    val appCount = state.accessibilityAllowedPackages.size
    val autoValue = when {
        auto.a11yEnabled && auto.a11yEffective -> "已开启 · $appCount 个应用"
        auto.a11yEnabled -> auto.a11yText
        auto.notifyEnabled -> auto.notifyText
        else -> "未开启"
    }
    val activeProvider = state.onlineProvider
    val providerValue = if (activeProvider != null && activeProvider.apiKey.isNotBlank()) {
        activeProvider.name
    } else {
        "本地离线"
    }
    val voiceShort = when (val vs = voiceState) {
        is VoicePluginState.Ready -> "语音就绪"
        is VoicePluginState.Downloading -> "下载 ${(vs.progress * 100).toInt()}%"
        is VoicePluginState.Error -> "语音待重试"
        VoicePluginState.NotInstalled -> "未下语音"
    }
    val defaultLedgerName = state.ledgers.firstOrNull { it.isDefault }?.name
        ?: state.ledgers.firstOrNull()?.name
        ?: "日常账本"
    val themeName = when (design.themeId) {
        AppThemeId.YUNXIU_JADE -> "云岫玉露"
        AppThemeId.XUANTIAN_STAR -> "玄天星象"
        AppThemeId.SUJIAN_SCROLL -> "素笺道卷"
        AppThemeId.QINGBI_GLASS -> "青碧琉璃"
    }
    val backupValue = state.lastBackupAtMillis?.let {
        FormatUtils.formatShortDate(it)
    } ?: "未备份"
    val privacyValue = buildList {
        if (state.appLockEnabled) add("应用锁")
        if (state.blockScreenshotsEnabled) add("防截屏")
        if (state.hideInRecentsEnabled) add("多任务隐藏")
    }.ifEmpty { listOf("未开启") }.joinToString(" · ")
    val recycleCount = state.deletedTransactions.size + state.deletedEvents.size
    val displayBrandTitle = state.nestNickname

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings-list")
            .tuanJiBackdrop(design, MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
                    .clickable { showNestOverviewDialog = true }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.qinghuan_mascot),
                    contentDescription = "清欢账本",
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        displayBrandTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "已记 $recordedDays 天 · 共 ${state.ledgerOverview.activeCount} 笔",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TuanJiTag(
                    text = "账本总览 ›",
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    compact = false
                )
            }
        }

        // 高频 2×2 紧实功能卡：消灭单行大白带，首屏直达 4 大核心配置
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MineQuickTileCard(
                        title = "自动记账",
                        subtitle = if (autoEnabled && !autoEffective) {
                            if (autoAnyEffective) "部分未生效" else "需检查权限"
                        } else autoValue,
                        iconKey = "motif_e997aae794b5",
                        iconColor = MaterialTheme.colorScheme.primary.toArgb().toLong(),
                        badge = if (autoEnabled && !autoEffective) "待处理" else if (autoEnabled) "已开" else null,
                        badgeIsError = autoEnabled && !autoEffective,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onOpenAutoBookkeeping
                    )
                    MineQuickTileCard(
                        title = "AI 与语音",
                        subtitle = "$providerValue · $voiceShort",
                        iconKey = "ledger_tech",
                        iconColor = MaterialTheme.colorScheme.tertiary.toArgb().toLong(),
                        badge = if (activeProvider != null && activeProvider.apiKey.isNotBlank()) "在线" else "离线",
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onOpenAiVoiceHub
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MineQuickTileCard(
                        title = "账本管理",
                        subtitle = "默认 · $defaultLedgerName",
                        iconKey = "ledger_daily",
                        iconColor = MaterialTheme.colorScheme.primary.toArgb().toLong(),
                        badge = "${state.allLedgers.size}本",
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onOpenDirectory("ledgers") }
                    )
                    MineQuickTileCard(
                        title = "外观主题",
                        subtitle = themeName,
                        iconKey = "motif_e8b083e889b2e79b98",
                        iconColor = MaterialTheme.colorScheme.secondary.toArgb().toLong(),
                        badge = "4套",
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onOpenTheme
                    )
                }
            }
        }

        item {
            SettingsGroupTitle("记账与资料")
            SettingsGroup {
                val customMemoryCount = state.memoryRules.size + state.memoryAliases.size
                val habitValue = when {
                    !state.memorySettings.preferencesEnabled -> "已关闭"
                    state.memorySettings.learningPaused -> "已暂停"
                    customMemoryCount > 0 -> "${customMemoryCount}条规则"
                    else -> "已开启"
                }
                SettingsRow(
                    title = "记账习惯",
                    subtitle = "偏好学习、个人词典与固定规则",
                    leading = { CartoonIconBadge("sub_sparkle", MaterialTheme.colorScheme.secondary.toArgb().toLong(), size = 32.dp) },
                    value = habitValue,
                    onClick = onOpenHabits
                )
                SettingsDivider(startIndent = 60.dp)
                SettingsRow(
                    title = "分类与资料",
                    subtitle = "收支分类、支付账户、关联人与平台",
                    leading = { CartoonIconBadge("motif_e6a1a3e6a188", MaterialTheme.colorScheme.secondary.toArgb().toLong(), size = 32.dp) },
                    value = "${state.categories.size}类·${state.paymentAccounts.size}户",
                    onClick = onOpenCatalogHub
                )
                SettingsDivider(startIndent = 60.dp)
                SettingsRow(
                    title = "悬浮球与桌面组件",
                    subtitle = "桌面快捷记账与悬浮球入口",
                    leading = { CartoonIconBadge("motif_e59c86e689a3", MaterialTheme.colorScheme.tertiary.toArgb().toLong(), size = 32.dp) },
                    value = if (state.floatingBallEnabled) "已开启" else "未开启",
                    onClick = onOpenShortcuts
                )
            }
        }

        item {
            SettingsGroupTitle("数据与安全")
            SettingsGroup {
                SettingsRow(
                    title = "数据管理",
                    subtitle = "加密备份恢复、账单导入与自检",
                    leading = { CartoonIconBadge("sub_cloud", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 32.dp) },
                    value = backupValue,
                    onClick = onOpenDataManagement
                )
                SettingsDivider(startIndent = 60.dp)
                SettingsRow(
                    title = "回收站",
                    subtitle = "已删除记录保留 30 天可随时恢复",
                    leading = { CartoonIconBadge("motif_e689abe5b89a", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 32.dp) },
                    value = if (recycleCount > 0) "${recycleCount}笔" else "暂无",
                    onClick = onOpenRecycle
                )
                SettingsDivider(startIndent = 60.dp)
                SettingsRow(
                    title = "隐私安全",
                    subtitle = "应用锁、防截屏与 AI 外发边界",
                    leading = { CartoonIconBadge("card_stored", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 32.dp) },
                    value = privacyValue,
                    onClick = onOpenPrivacySecurity
                )
            }
        }

        item {
            SettingsGroupTitle("帮助与关于")
            SettingsGroup {
                SettingsRow(
                    title = "使用指南",
                    subtitle = "上手手册与新手引导重播",
                    leading = { CartoonIconBadge("motif_e59cb0e79083", MaterialTheme.colorScheme.secondary.toArgb().toLong(), size = 32.dp) },
                    onClick = onOpenUserGuide
                )
                SettingsDivider(startIndent = 60.dp)
                SettingsRow(
                    title = "关于清欢账本",
                    subtitle = "纯离线本地架构与隐私说明",
                    leading = { CartoonIconBadge("motif_e6989fe5bebd", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 32.dp) },
                    value = "v${BuildConfig.VERSION_NAME}",
                    onClick = onOpenAbout
                )
            }
        }
    }

    if (showNestOverviewDialog) {
        NestOverviewDialog(
            state = state,
            onDismiss = { showNestOverviewDialog = false },
            onSaveNickname = onUpdateNestNickname,
            onGoBills = { showNestOverviewDialog = false; onNavigateToBills() },
            onGoAssets = { showNestOverviewDialog = false; onNavigateToAssets(0) },
            onGoItems = { showNestOverviewDialog = false; onNavigateToAssets(1) }
        )
    }
}

@Composable
private fun MineQuickTileCard(
    title: String,
    subtitle: String,
    iconKey: String,
    iconColor: Long,
    modifier: Modifier = Modifier,
    badge: String? = null,
    badgeIsError: Boolean = false,
    onClick: () -> Unit
) {
    TuanJiCard(
        modifier = modifier.heightIn(min = 78.dp),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CartoonIconBadge(iconKey, iconColor, size = 32.dp)
            if (!badge.isNullOrBlank()) {
                TuanJiTag(
                    text = badge,
                    containerColor = if (badgeIsError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    },
                    contentColor = if (badgeIsError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    compact = true,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * L2 汇聚页：AI 与语音（服务商 / 会话管理 / 离线语音 / 记账习惯）。
 */
@Composable
fun AiAndVoiceHubPage(
    state: TuanJiUiState,
    onBack: () -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenHabits: () -> Unit,
    onSetLocalLedgerHarnessEnabled: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val voiceManager = remember(context) { OfflineVoicePluginManager.getInstance(context) }
    val voiceState by voiceManager.state.collectAsStateWithLifecycle()
    val activeProvider = state.onlineProvider
    val providerValue = if (activeProvider != null && activeProvider.apiKey.isNotBlank()) {
        activeProvider.name
    } else {
        "本地离线"
    }
    val voiceValue = when (val vs = voiceState) {
        is VoicePluginState.Ready -> "已下载"
        is VoicePluginState.Downloading -> "${(vs.progress * 100).toInt()}%"
        is VoicePluginState.Error -> "重试下载"
        VoicePluginState.NotInstalled -> "未下载"
    }
    SettingsScaffold(
        title = "AI 与语音",
        subtitle = "大模型服务商、历史会话、离线语音与记账习惯",
        onBack = onBack
    ) {
        SettingsGroupTitle("智能模型与对话")
        SettingsGroup {
            SettingsRow(
                title = "AI 服务商",
                subtitle = "配置大模型 API 与查看智记用量",
                leading = { CartoonIconBadge("ledger_tech", MaterialTheme.colorScheme.tertiary.toArgb().toLong(), size = 32.dp) },
                value = providerValue,
                onClick = onOpenAiProviders
            )
            SettingsDivider()
            SettingsRow(
                title = "会话管理",
                subtitle = "搜索、置顶、重命名或清理历史对话",
                leading = { CartoonIconBadge("motif_e7bab8e9a39ee69cba", MaterialTheme.colorScheme.tertiary.toArgb().toLong(), size = 32.dp) },
                value = "${state.chatSessions.size} 个",
                onClick = onOpenSessions
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "启用外部 AI",
                subtitle = "先配置模型。关闭后仍可手工记账、使用本地指令",
                checked = state.aiEnabled,
                onCheckedChange = onSetLocalLedgerHarnessEnabled
            )
        }
        SettingsGroupTitle("语音与记忆")
        SettingsGroup {
            SettingsRow(
                title = "离线语音",
                subtitle = "按需下载本地语音转文字模型，断网可用",
                leading = { CartoonIconBadge("motif_e880b3e69cba", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 32.dp) },
                value = voiceValue,
                onClick = onOpenPlugins
            )
            SettingsDivider()
            SettingsRow(
                title = "记账习惯",
                subtitle = "商户别名、自动分类偏好与个人记忆",
                leading = { CartoonIconBadge("sub_sparkle", MaterialTheme.colorScheme.secondary.toArgb().toLong(), size = 32.dp) },
                value = if (state.memorySettings.preferencesEnabled && !state.memorySettings.learningPaused) "已开启" else "已暂停",
                onClick = onOpenHabits
            )
        }
    }
}

/**
 * L2 汇聚页：分类与资料（收支分类 / 支付账户 / 关联人 / 消费平台）。
 */
@Composable
fun CatalogDirectoryHubPage(
    state: TuanJiUiState,
    onBack: () -> Unit,
    onOpenDirectory: (String) -> Unit
) {
    SettingsScaffold(
        title = "分类与资料",
        subtitle = "统一维护记账基础词典，支持归档不影响历史账单",
        onBack = onBack
    ) {
        SettingsGroupTitle("基础资料")
        SettingsGroup {
            SettingsRow(
                title = "收支分类",
                subtitle = "支出、收入与不计收支两级分类",
                leading = { CartoonIconBadge("motif_e6a1a3e6a188", MaterialTheme.colorScheme.secondary.toArgb().toLong(), size = 32.dp) },
                value = "${state.categories.size} 个",
                onClick = { onOpenDirectory("categories") }
            )
            SettingsDivider()
            SettingsRow(
                title = "支付账户",
                subtitle = "微信、支付宝、银行卡、信用与储值卡",
                leading = { CartoonIconBadge("pay_wechat", MaterialTheme.colorScheme.tertiary.toArgb().toLong(), size = 32.dp) },
                value = "${state.paymentAccounts.size} 个",
                onClick = { onOpenDirectory("accounts") }
            )
            SettingsDivider()
            SettingsRow(
                title = "关联人",
                subtitle = "按家人、朋友、同事分组管理",
                leading = { CartoonIconBadge("person_family", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 32.dp) },
                value = "${state.people.size} 个",
                onClick = { onOpenDirectory("people") }
            )
            SettingsDivider()
            SettingsRow(
                title = "消费平台",
                subtitle = "淘宝、美团、京东、线下门店等",
                leading = { CartoonIconBadge("plat_pdd", MaterialTheme.colorScheme.tertiary.toArgb().toLong(), size = 32.dp) },
                value = "${state.platforms.size} 个",
                onClick = { onOpenDirectory("platforms") }
            )
        }
    }
}

@Composable
fun OfflinePluginHubPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val design = LocalTuanJiDesign.current
    val manager = remember(context) { OfflineVoicePluginManager.getInstance(context) }
    val state by manager.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    SettingsScaffold(
        title = "离线语音与模型插件",
        subtitle = "按需从国内魔搭源下载，下载后彻底断网可用",
        onBack = onBack
    ) {
        SettingsGroupTitle("语音转文字插件")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            OfflineVoicePluginManager.DISPLAY_MODEL_NAME,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "支持中英文离线识别 · ${OfflineVoicePluginManager.DISPLAY_MODEL_SIZE}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                when (val s = state) {
                    is VoicePluginState.NotInstalled -> {
                        Text(
                            "不依赖系统谷歌语音服务，国行真机断网即可秒速识别；录音仅在内存处理，不上传服务器。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { manager.startDownload() },
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("立即下载（国内魔搭源）")
                        }
                    }

                    is VoicePluginState.Downloading -> {
                        Text(
                            "${s.stageLabel} · ${(s.progress * 100).toInt()}%（${OfflineVoicePluginManager.formatBytes(s.downloadedBytes)} / ${OfflineVoicePluginManager.formatBytes(s.totalBytes)}）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TuanJiProgressBar(
                            progress = { s.progress },
                            height = 6.dp
                        )
                        OutlinedButton(
                            onClick = { manager.cancelDownload() },
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("取消下载")
                        }
                    }

                    is VoicePluginState.Ready -> {
                        Text(
                            "已安装到本地私有目录（占用 ${OfflineVoicePluginManager.formatBytes(s.totalBytes)}），按住「智记」说话，或点麦克风开始和停止。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(
                            onClick = { confirmDelete = true },
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("卸载插件释放空间", color = MaterialTheme.colorScheme.error)
                        }
                    }

                    is VoicePluginState.Error -> {
                        Text(
                            s.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Button(
                            onClick = { manager.startDownload() },
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("重新下载")
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        TuanJiConfirmDialog(
            title = "卸载离线语音包？",
            message = "将删除本地下载的离线语音包并释放空间，之后可随时重新下载。",
            confirmText = "卸载",
            onConfirm = { manager.deletePlugin() },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
fun ShortcutsHubPage(
    floatingBallEnabled: Boolean,
    onBack: () -> Unit,
    onOpenFloatingBall: () -> Unit,
    onOpenWidget: () -> Unit
) {
    SettingsScaffold(
        title = "悬浮球与桌面组件",
        subtitle = "侧边快捷记账、识屏入口与桌面小组件",
        onBack = onBack
    ) {
        SettingsGroupTitle("快捷入口")
        SettingsGroup {
            SettingsRow(
                title = "悬浮球",
                subtitle = "侧边一键记一笔、静默识屏或打开清欢智记",
                icon = Icons.Rounded.RadioButtonChecked,
                status = if (floatingBallEnabled) "已开启" else null,
                onClick = onOpenFloatingBall
            )
            SettingsDivider()
            SettingsRow(
                title = "桌面组件",
                subtitle = "把快捷记账放到手机桌面",
                icon = Icons.Rounded.Widgets,
                onClick = onOpenWidget
            )
        }
    }
}

@Composable
fun ThemeGalleryPage(
    currentTheme: AppThemeId,
    onBack: () -> Unit,
    onSelectTheme: (AppThemeId) -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors.current
    SettingsScaffold(
        title = "外观主题",
        subtitle = "四套东方美学主题，点选即时切换并预览效果",
        onBack = onBack
    ) {
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val rows = AppThemeId.entries.chunked(if (fontScale > 1.3f) 1 else 2)
        rows.forEachIndexed { rowIdx, pair ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { theme ->
                    ThemePreviewStyleCard(
                        theme = theme,
                        selected = currentTheme == theme,
                        onClick = { onSelectTheme(theme) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
            if (rowIdx < rows.lastIndex) Spacer(Modifier.height(10.dp))
        }

        Spacer(Modifier.height(14.dp))
        SettingsGroupTitle("当前主题实时效果")
        val hero = com.tuanji.bookkeeping.ui.theme.rememberTuanJiHeroPalette(vivid = true)
        com.tuanji.bookkeeping.ui.theme.TuanJiHeroCard(
            vivid = true,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "本月支出 · 示例预览",
                    style = MaterialTheme.typography.labelMedium,
                    color = hero.onHeroMuted
                )
                TuanJiTag(
                    text = currentTheme.displayName,
                    containerColor = hero.onHero.copy(alpha = 0.16f),
                    contentColor = hero.onHero,
                    compact = true
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                financialAmount("¥1,237.67"),
                style = design.amountHeroStyle,
                color = hero.onHero
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(hero.onHero.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.36f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(hero.onHero.copy(alpha = 0.90f))
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        TuanJiCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CartoonIconBadge("food_coffee", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 36.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("奶茶咖啡", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "卡片材质 · 字体层级 · 金额配色预览",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    financialAmount("-¥19"),
                    style = design.amountRowStyle,
                    fontWeight = FontWeight.Bold,
                    color = ext.expenseColor
                )
            }
        }
    }
}

@Composable
fun FloatingBallPage(
    floatingBallEnabled: Boolean,
    tapScreenCapture: Boolean = false,
    onBack: () -> Unit,
    onSetFloatingBallEnabled: (Boolean) -> Unit,
    onSetTapScreenCapture: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canOverlay = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onSetFloatingBallEnabled(true)
            FloatingBallService.start(context)
        } else {
            Toast.makeText(context, "未授予通知权限，无法显示悬浮球通知与关闭按钮", Toast.LENGTH_LONG).show()
        }
    }

    SettingsScaffold(
        title = "悬浮球",
        subtitle = "侧边快捷记账，不读取其他应用内容",
        onBack = onBack
    ) {
        SettingsGroupTitle("权限与开关")
        SettingsGroup {
            SettingsRow(
                title = "悬浮窗权限",
                subtitle = if (canOverlay) "已授权" else "尚未授权，需在系统设置中允许显示在其他应用上层",
                status = if (canOverlay) "已授权" else "未授权",
                statusIsError = !canOverlay,
                onClick = if (canOverlay) null else {
                    {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    "package:${context.packageName}".toUri()
                                )
                            )
                        }
                    }
                }
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "悬浮球总开关",
                subtitle = if (floatingBallEnabled) "已开启" else "已关闭",
                checked = floatingBallEnabled && canOverlay,
                onCheckedChange = { checked ->
                    if (checked) {
                        if (!Settings.canDrawOverlays(context)) {
                            Toast.makeText(context, "请先授予悬浮窗权限", Toast.LENGTH_SHORT).show()
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        "package:${context.packageName}".toUri()
                                    )
                                )
                            }
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onSetFloatingBallEnabled(true)
                            FloatingBallService.start(context)
                        }
                    } else {
                        onSetFloatingBallEnabled(false)
                        FloatingBallService.stop(context)
                    }
                }
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "单击悬浮球静默识屏记账",
                subtitle = if (tapScreenCapture) {
                    "已开启：点悬浮球不切应用直接识当前支付/转账/红包页"
                } else {
                    "已关闭：点悬浮球打开「记一笔」计算器面板"
                },
                checked = tapScreenCapture,
                onCheckedChange = onSetTapScreenCapture
            )
        }
        SettingsHint(
            if (tapScreenCapture) {
                "单击悬浮球：不离屏静默识屏记账（需开启无障碍权限）；长按：直达「清欢智记」。"
            } else {
                "单击悬浮球：直达「记一笔」计算器面板；长按：直达「清欢智记」。"
            }
        )
    }
}

@Composable
fun WidgetGuidePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val design = LocalTuanJiDesign.current
    SettingsScaffold(
        title = "桌面组件",
        subtitle = "把快捷记账放到手机桌面",
        onBack = onBack
    ) {
        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "把「快捷记账」放到手机桌面，不用翻图标，点一下即可秒开计算器记账或清欢智记。",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "如果系统未弹出确认框，也可在手机桌面双指捏合 → 桌面卡片/小组件 → 搜索「清欢账本」手动拖到桌面。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        val ok = QuickBookkeepingWidgetProvider.requestPinWidget(context)
                        if (!ok) {
                            Toast.makeText(
                                context,
                                "当前桌面不支持直接添加，请从桌面小组件列表手动添加",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(design.buttonCorner)
                ) {
                    Text("一键添加到桌面")
                }
            }
        }
    }
}


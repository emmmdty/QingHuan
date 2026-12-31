package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticEntry
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticsStore
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsDivider
import com.tuanji.bookkeeping.ui.components.SettingsGroup
import com.tuanji.bookkeeping.ui.components.SettingsGroupTitle
import com.tuanji.bookkeeping.ui.components.SettingsHint
import com.tuanji.bookkeeping.ui.components.SettingsRow
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun openBackgroundKeepAliveSettings(context: Context) {
    val candidates = listOf(
        // 荣耀还有一个同 action 的受权限保护入口，直接打开面向用户的启动管理列表。
        Intent("hihonor.intent.action.HSM_STARTUPAPP_MANAGER").setClassName(
            "com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
        ),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    )
    for (intent in candidates) {
        try {
            context.startActivity(intent)
            return
        } catch (_: android.content.ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            continue
        }
    }
}

private data class InstalledAppOption(val packageName: String, val label: String)
private data class InstalledAppOptionsState(val loading: Boolean, val apps: List<InstalledAppOption>)

@Composable
private fun rememberInstalledAppOptions(): InstalledAppOptionsState {
    val context = LocalContext.current
    val state by produceState(InstalledAppOptionsState(loading = true, apps = emptyList()), context) {
        val apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val own = context.packageName
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == own) return@mapNotNull null
                    val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                    InstalledAppOption(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label }
        }
        value = InstalledAppOptionsState(loading = false, apps = apps)
    }
    return state
}

/** 计算无障碍自动记账的真实生效状态：应用开关 + 系统授权 + 服务连接 + 至少一个白名单应用。 */
internal fun accessibilityEffectiveStatus(state: TuanJiUiState): Pair<Boolean, String> = when {
    !state.accessibilityCaptureEnabled -> false to "已关闭"
    !state.accessibilityServiceAuthorized -> false to "未生效：还差系统无障碍授权"
    !state.accessibilityConnected -> false to "服务未连接，若持续未恢复，请在系统设置中重新开启无障碍权限"
    state.accessibilityAllowedPackages.isEmpty() -> false to "未生效：请至少选择 1 个应用"
    else -> true to "已生效 · 已选 ${state.accessibilityAllowedPackages.size} 个应用"
}

/** 计算通知捕获的真实生效状态：应用开关 + 系统通知使用权 + 服务连接 + 至少一个白名单应用。 */
internal fun notificationEffectiveStatus(state: TuanJiUiState): Pair<Boolean, String> = when {
    !state.notificationCaptureEnabled -> false to "已关闭"
    !state.notificationListenerAuthorized -> false to "未生效：还差系统通知使用权"
    !state.notificationConnected -> false to "服务未连接，若持续未恢复，请在系统设置中重新开启通知使用权"
    state.notificationAllowedPackages.isEmpty() -> false to "未生效：请至少选择 1 个应用"
    else -> true to "已生效 · 已选 ${state.notificationAllowedPackages.size} 个应用"
}

/** 首页与“我的”共享的自动记账真实生效汇总，避免两处重复判定与文案漂移。 */
internal data class AutoBookkeepingOverview(
    val a11yEnabled: Boolean,
    val notifyEnabled: Boolean,
    val a11yEffective: Boolean,
    val notifyEffective: Boolean,
    val a11yText: String,
    val notifyText: String,
    val anyEnabled: Boolean,
    val anyEffective: Boolean,
    val allEnabledEffective: Boolean,
    val missingSummary: String
)

internal fun autoBookkeepingOverview(state: TuanJiUiState): AutoBookkeepingOverview {
    val (a11yEffective, a11yText) = accessibilityEffectiveStatus(state)
    val (notifyEffective, notifyText) = notificationEffectiveStatus(state)
    val a11yEnabled = state.accessibilityCaptureEnabled
    val notifyEnabled = state.notificationCaptureEnabled
    val anyEnabled = a11yEnabled || notifyEnabled
    val anyEffective = a11yEffective || notifyEffective
    val enabledChecks = listOfNotNull(
        if (a11yEnabled) a11yEffective else null,
        if (notifyEnabled) notifyEffective else null
    )
    val allEnabledEffective = enabledChecks.isNotEmpty() && enabledChecks.all { it }
    val missing = buildList {
        if (a11yEnabled && !a11yEffective) {
            if (!state.accessibilityServiceAuthorized) add("无障碍授权")
            if (state.accessibilityServiceAuthorized && !state.accessibilityConnected) add("无障碍服务连接")
            if (state.accessibilityAllowedPackages.isEmpty()) add("选择应用")
        }
        if (notifyEnabled && !notifyEffective) {
            if (!state.notificationListenerAuthorized) add("系统通知使用权")
            if (state.notificationListenerAuthorized && !state.notificationConnected) add("通知服务连接")
            if (state.notificationAllowedPackages.isEmpty()) add("选择应用")
        }
    }.joinToString("、").ifBlank { "权限或应用白名单" }
    return AutoBookkeepingOverview(
        a11yEnabled = a11yEnabled,
        notifyEnabled = notifyEnabled,
        a11yEffective = a11yEffective,
        notifyEffective = notifyEffective,
        a11yText = a11yText,
        notifyText = notifyText,
        anyEnabled = anyEnabled,
        anyEffective = anyEffective,
        allEnabledEffective = allEnabledEffective,
        missingSummary = missing
    )
}

@Composable
private fun CaptureStatusBanner(effective: Boolean, text: String, neutral: Boolean = false) {
    val bg = when {
        neutral -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        effective -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
    }
    val fg = when {
        neutral -> MaterialTheme.colorScheme.onSurfaceVariant
        effective -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }
    val icon = when {
        neutral -> Icons.Rounded.Info
        effective -> Icons.Rounded.CheckCircle
        else -> Icons.Rounded.ErrorOutline
    }
    Surface(
        shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
        color = bg,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = fg
            )
        }
    }
}

@Composable
private fun DiagnosticRows(entries: List<AccessibilityDiagnosticEntry>) {
    entries.forEachIndexed { index, entry ->
        val isError = entry.outcome != AccessibilityDiagnosticsStore.OUTCOME_BOOKED &&
            entry.outcome != AccessibilityDiagnosticsStore.OUTCOME_DUPLICATE
        val subtitle = buildList {
            add("${FormatUtils.formatFullDate(entry.timestampMillis)} ${FormatUtils.formatTimeWithSeconds(entry.timestampMillis)}")
            val reason = entry.detail.removePrefix("自动识别 · ").removePrefix(entry.appLabel)
            if (reason.isNotBlank() && reason != entry.outcome) add(reason)
        }.joinToString(" · ")
        SettingsRow(
            title = "${entry.appLabel} · ${entry.outcome}",
            subtitle = subtitle,
            status = entry.amountCents?.let { FormatUtils.formatYuan(it) },
            statusIsError = isError
        )
        if (index < entries.lastIndex) SettingsDivider()
    }
}

/**
 * 自动记账中心：无障碍直接入账与通知捕获的统一入口 + 最近识别记录。
 * 只展示元数据，不展示页面原文。
 */
@Composable
fun AutoBookkeepingHubPage(
    state: TuanJiUiState,
    onBack: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenNotification: () -> Unit
) {
    val context = LocalContext.current
    val store = remember(context) { AccessibilityDiagnosticsStore.getInstance(context) }
    val diagnostics by store.entries.collectAsStateWithLifecycle()
    val (a11yOk, a11yText) = accessibilityEffectiveStatus(state)
    val (notifyOk, notifyText) = notificationEffectiveStatus(state)

    SettingsScaffold(
        title = "自动记账",
        subtitle = "支付成功后自动入账，或从支付通知生成待核对",
        onBack = onBack
    ) {
        SettingsGroupTitle("自动记账方式")
        SettingsGroup {
            SettingsRow(
                title = "无障碍自动记账",
                subtitle = a11yText,
                icon = Icons.Rounded.Accessibility,
                status = if (a11yOk) "已生效" else if (state.accessibilityCaptureEnabled) "需处理" else null,
                statusIsError = state.accessibilityCaptureEnabled && !a11yOk,
                onClick = onOpenAccessibility
            )
            SettingsDivider()
            SettingsRow(
                title = "通知捕获",
                subtitle = notifyText,
                icon = Icons.Rounded.Notifications,
                status = if (notifyOk) "已生效" else if (state.notificationCaptureEnabled) "需处理" else null,
                statusIsError = state.notificationCaptureEnabled && !notifyOk,
                onClick = onOpenNotification
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "最近识别记录",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            if (diagnostics.isNotEmpty()) {
                TextButton(onClick = { store.clear() }) { Text("清空") }
            }
        }
        if (diagnostics.isEmpty()) {
            SettingsHint("还没有记录。开启无障碍自动记账后，每次识别结果会出现在这里。")
        } else {
            SettingsGroup {
                DiagnosticRows(diagnostics)
            }
            SettingsHint("只记录时间、应用、结果与简短原因，不保存页面原文或截图。")
        }
    }
}

@Composable
fun AccessibilityCapturePage(
    state: TuanJiUiState,
    onBack: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetAiClassifyEnabled: (Boolean) -> Unit,
    onSetAllowDetailPage: (Boolean) -> Unit = {},
    onSetFloatingBallTapScreenCapture: (Boolean) -> Unit = {},
    onProviders: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    onOpenApps: () -> Unit,
    onRefreshAuthorization: () -> Unit
) {
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshAuthorization()
    }
    val (effective, statusText) = accessibilityEffectiveStatus(state)
    val activeProvider = state.onlineProvider
    val screenshotSupported = remember(context) { CaptureSettingsStore.supportsPaymentScreenshots(context) }
    val providerReady = activeProvider != null && activeProvider.apiKey.isNotBlank() && activeProvider.supportsVision
    val scopesReady = state.aiSendScopes.sendImages && state.aiSendScopes.sendCategories
    val aiReady = providerReady && scopesReady
    val aiSubtitle = when {
        !screenshotSupported -> "当前版本无法截取支付页面，自动记账使用本地规则。需要识图时可在智记中手动选图。"
        !aiReady && state.accessibilityAiClassifyEnabled -> "暂未生效，仅使用本地规则。补齐设置后会自动恢复。"
        !aiReady -> "当前仅使用本地规则。请先完成下方设置，再开启辅助判断。"
        !state.accessibilityAiClassifyEnabled -> "自动记账仅用本地规则。手动一键识屏仍可调用视觉服务"
        else -> "当前「${activeProvider.name}」；开启后会把本页截图与分类名录发给服务商，也用于微信等无文字页面自动识图"
    }

    SettingsScaffold(
        title = "无障碍自动记账",
        subtitle = "只读取所选应用的支付成功页并直接入账",
        onBack = onBack
    ) {
        CaptureStatusBanner(
            effective = effective,
            text = if (!state.accessibilityCaptureEnabled) "已关闭 · 打开后支付成功页自动入账" else statusText,
            neutral = !state.accessibilityCaptureEnabled
        )

        SettingsGroupTitle("开启状态")
        SettingsGroup {
            SettingsRow(
                title = "系统无障碍权限",
                subtitle = if (state.accessibilityServiceAuthorized) {
                    "已授权：清欢账本 · 自动记账"
                } else {
                    "需要在系统设置中启用「清欢账本 · 自动记账」"
                },
                status = if (state.accessibilityServiceAuthorized) "已授权" else "未授权",
                statusIsError = !state.accessibilityServiceAuthorized && state.accessibilityCaptureEnabled,
                onClick = if (state.accessibilityServiceAuthorized && state.accessibilityConnected) null else {
                    {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                }
            )
            SettingsDivider()
            SettingsRow(
                title = "后台运行设置",
                subtitle = "关闭自动管理，允许后台活动，可能费电",
                onClick = { openBackgroundKeepAliveSettings(context) }
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "开启无障碍自动记账",
                subtitle = when {
                    !state.accessibilityCaptureEnabled -> "已关闭"
                    !state.accessibilityServiceAuthorized || !state.accessibilityConnected || state.accessibilityAllowedPackages.isEmpty() ->
                        "开关已开，但尚未生效（见上方状态）"
                    else -> "已开启（仅白名单应用，直接入账）"
                },
                checked = state.accessibilityCaptureEnabled,
                onCheckedChange = onSetEnabled
            )
            SettingsDivider()
            SettingsRow(
                title = "允许自动记账的应用",
                subtitle = if (state.accessibilityAllowedPackages.isEmpty()) {
                    "尚未选择应用"
                } else {
                    "已选 ${state.accessibilityAllowedPackages.size} 个，点击查看或增减"
                },
                onClick = onOpenApps
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "允许账单详情页补录",
                subtitle = if (state.accessibilityAllowDetailPage) {
                    "已开启：打开单笔账单详情可自动补录，按单号或交易时间去重"
                } else {
                    "已关闭：后台仅识别实时支付/转账/红包结果页，防翻旧账重复"
                },
                checked = state.accessibilityAllowDetailPage,
                onCheckedChange = onSetAllowDetailPage
            )
        }

        SettingsGroupTitle("不离屏一键识屏（支付页 / 微信转账与红包）")
        SettingsGroup {
            SettingsRow(
                title = "状态栏快捷开关「识屏记账」",
                subtitle = "下拉控制中心编辑并添加「识屏记账」，在任意支付/红包/详情页点一下即可静默识屏入账"
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "悬浮球单击静默识屏",
                subtitle = if (state.floatingBallTapScreenCapture) {
                    "已开启：单击悬浮球直接识屏入账（不切出当前应用）"
                } else {
                    "已关闭：单击悬浮球打开「记一笔」面板"
                },
                checked = state.floatingBallTapScreenCapture,
                onCheckedChange = onSetFloatingBallTapScreenCapture
            )
        }

        SettingsGroupTitle("智能判断（可选，默认关闭）")
        SettingsGroup {
            SettingsSwitchRow(
                title = "清欢智记辅助判断（发送当前页截图）",
                subtitle = aiSubtitle,
                checked = state.accessibilityAiClassifyEnabled && screenshotSupported && aiReady,
                enabled = screenshotSupported && aiReady,
                onCheckedChange = onSetAiClassifyEnabled
            )
        }
        if (screenshotSupported && !aiReady) {
            SettingsGroup {
                if (!providerReady) SettingsRow(
                    title = "配置识图服务商", subtitle = "选择支持图片的模型并填写密钥", onClick = onProviders
                )
                if (!scopesReady) SettingsRow(
                    title = "前往隐私安全",
                    subtitle = "还需开启" + listOfNotNull(
                        "图片识图".takeUnless { state.aiSendScopes.sendImages },
                        "账本目录与上下文".takeUnless { state.aiSendScopes.sendCategories }
                    ).joinToString("、"),
                    onClick = onPrivacy
                )
                if (state.accessibilityAiClassifyEnabled) SettingsRow(
                    title = "取消之前的开启设置", subtitle = "取消后，补齐授权也不会自动启用",
                    onClick = { onSetAiClassifyEnabled(false) }
                )
            }
        }
        if (screenshotSupported) SettingsHint("开启外部 AI 并允许图片与分类后，自动辅助判断或手动一键识屏可直接发送整页截图与分类给视觉服务商，不逐次确认。关闭辅助判断不影响手动识屏。")
    }
}

@Composable
fun NotificationCapturePage(
    state: TuanJiUiState,
    onBack: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onOpenApps: () -> Unit,
    onRefreshAuthorization: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { onRefreshAuthorization() }
    val (effective, statusText) = notificationEffectiveStatus(state)

    SettingsScaffold(
        title = "通知捕获",
        subtitle = "从所选应用的支付通知生成待核对草稿",
        onBack = onBack
    ) {
        CaptureStatusBanner(
            effective = effective,
            text = if (!state.notificationCaptureEnabled) "已关闭 · 打开后从支付通知生成待核对" else statusText,
            neutral = !state.notificationCaptureEnabled
        )

        SettingsGroupTitle("开启状态")
        SettingsGroup {
            SettingsRow(
                title = "系统通知使用权",
                subtitle = if (state.notificationListenerAuthorized) {
                    "已授权"
                } else {
                    "需要在系统设置中允许本应用读取通知"
                },
                status = if (state.notificationListenerAuthorized) "已授权" else "未授权",
                statusIsError = !state.notificationListenerAuthorized && state.notificationCaptureEnabled,
                onClick = if (state.notificationListenerAuthorized && state.notificationConnected) null else {
                    {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    }
                }
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "开启通知捕获",
                subtitle = when {
                    !state.notificationCaptureEnabled -> "已关闭"
                    !state.notificationListenerAuthorized || !state.notificationConnected || state.notificationAllowedPackages.isEmpty() ->
                        "开关已开，但尚未生效（见上方状态）"
                    else -> "已开启（仅白名单应用）"
                },
                checked = state.notificationCaptureEnabled,
                onCheckedChange = onSetEnabled
            )
            SettingsDivider()
            SettingsRow(
                title = "允许捕获的应用",
                subtitle = if (state.notificationAllowedPackages.isEmpty()) {
                    "尚未选择应用"
                } else {
                    "已选 ${state.notificationAllowedPackages.size} 个"
                },
                onClick = onOpenApps
            )
        }
        SettingsHint("只解析所选应用的支付通知；验证码、失败/退款、隐藏通知会直接丢弃，原文不保存、不外发。")
    }
}

@Composable
fun CaptureAppWhitelistPage(
    title: String,
    selectedPackages: Set<String>,
    onSetPackageAllowed: (String, Boolean) -> Unit,
    onBack: () -> Unit
) {
    val installedState = rememberInstalledAppOptions()
    val installedApps = installedState.apps
    var searchText by remember { mutableStateOf("") }
    val keyword = searchText.trim()
    val installedSet = remember(installedApps) { installedApps.map { it.packageName }.toSet() }
    val missingSelected = remember(installedApps, selectedPackages) {
        selectedPackages.filter { it !in installedSet }.sorted()
    }
    val filteredMissing = remember(missingSelected, keyword) {
        if (keyword.isEmpty()) missingSelected else missingSelected.filter { it.contains(keyword, ignoreCase = true) }
    }
    val filteredApps = remember(installedApps, selectedPackages, keyword) {
        val matched = if (keyword.isEmpty()) installedApps else installedApps.filter {
            it.label.contains(keyword, ignoreCase = true) || it.packageName.contains(keyword, ignoreCase = true)
        }
        // 已勾选的应用置顶，其次按名称排序，方便核对预设白名单。
        matched.sortedWith(
            compareByDescending<InstalledAppOption> { it.packageName in selectedPackages }
                .thenBy { it.label }
        )
    }
    val selectedCount = selectedPackages.size

    SettingsScaffold(
        title = title,
        subtitle = "已选 $selectedCount 个应用",
        onBack = onBack,
        scrollable = false
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            DirectorySearch(searchText, "搜索应用") { searchText = it }
        }
        when {
            installedState.loading -> Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "正在读取应用列表…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            installedApps.isEmpty() && missingSelected.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "暂未读取到可选择的桌面应用。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (filteredMissing.isNotEmpty()) {
                    item(key = "missing_header") {
                        Text(
                            "已选但当前未安装（预设或已卸载）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    items(filteredMissing, key = { "missing_$it" }) { pkg ->
                        WhitelistAppRow(
                            label = "未安装应用",
                            packageName = pkg,
                            checked = true,
                            onCheckedChange = { onSetPackageAllowed(pkg, it) }
                        )
                    }
                    item(key = "installed_header") {
                        Text(
                            "已安装应用",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }
                if (filteredApps.isEmpty() && filteredMissing.isEmpty()) {
                    item(key = "no_match") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "没有匹配的应用",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                items(filteredApps, key = { it.packageName }) { app ->
                    WhitelistAppRow(
                        label = app.label,
                        packageName = app.packageName,
                        checked = app.packageName in selectedPackages,
                        onCheckedChange = { onSetPackageAllowed(app.packageName, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WhitelistAppRow(
    label: String,
    packageName: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                packageName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

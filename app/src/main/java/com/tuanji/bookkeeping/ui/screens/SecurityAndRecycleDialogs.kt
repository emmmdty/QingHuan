package com.tuanji.bookkeeping.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.domain.AiSendScope
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsDivider
import com.tuanji.bookkeeping.ui.components.SettingsGroup
import com.tuanji.bookkeeping.ui.components.SettingsGroupTitle
import com.tuanji.bookkeeping.ui.components.SettingsRow
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.components.SetupPinDialog
import com.tuanji.bookkeeping.ui.components.canUseBiometricAuth
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog

@Composable
fun LocalSecurityDialog(
    state: TuanJiUiState,
    onEnableAppLock: (pin: String, enableBiometric: Boolean) -> Unit,
    onDisableAppLock: (currentPin: String) -> String?,
    onChangeAppLockPin: (oldPin: String, newPin: String) -> String?,
    onSetBiometricEnabled: (Boolean) -> Unit,
    onSetBlockScreenshotsEnabled: (Boolean) -> Unit,
    onSetHideInRecentsEnabled: (Boolean) -> Unit,
    onSetAiSendScope: (AiSendScope, Boolean) -> Unit,
    onResetAiTextGrants: () -> Unit,
    onRestoreLatestSafetySnapshot: () -> Unit,
    onDismiss: () -> Unit,
    onSetLocalLedgerHarnessEnabled: (Boolean) -> Unit = {},
    onSetAiContextScopesEnabled: (Boolean) -> Unit = { enabled ->
        AiSendScopes.contextScopes.forEach { onSetAiSendScope(it, enabled) }
    }
) {
    val context = LocalContext.current
    val ext = LocalTuanJiColors.current
    val biometricSupported = remember(context) { canUseBiometricAuth(context) }

    var showSetupPinDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showDisableLockDialog by remember { mutableStateOf(false) }
    var showRestoreSnapshotConfirm by remember { mutableStateOf(false) }

    SettingsScaffold(
        title = "隐私安全",
        subtitle = "应用保护与数据边界",
        onBack = onDismiss
    ) {
        val provider = state.onlineProvider?.takeIf { it.apiKey.isNotBlank() }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 面向用户的一眼状态总览卡
            TuanJiCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (provider == null) ext.incomeColor else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (provider == null) "当前纯离线运行" else "已连接自配模型 · ${provider.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (provider == null) "外部 AI 已关闭。测试连接和拉取模型需主动操作"
                            else "按需发送对话和工具结果。识屏需单独授权",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TuanJiTag(
                        text = if (provider == null) "本地" else "可控外发",
                        containerColor = if (provider == null) ext.incomeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (provider == null) ext.incomeColor else MaterialTheme.colorScheme.onPrimaryContainer,
                        compact = true,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            SettingsGroupTitle("访问保护")
            SettingsGroup {
                SettingsSwitchRow(
                    title = "应用锁",
                    subtitle = if (state.appLockEnabled) "已启用 PIN 码解锁" else "打开账本前需验证 PIN 码或指纹",
                    checked = state.appLockEnabled,
                    onCheckedChange = { wantEnable ->
                        if (wantEnable) showSetupPinDialog = true else showDisableLockDialog = true
                    }
                )

                if (state.appLockEnabled) {
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = if (biometricSupported) "指纹 / 面容解锁" else "设备不支持生物识别",
                        checked = state.biometricUnlockEnabled && biometricSupported,
                        enabled = biometricSupported,
                        onCheckedChange = onSetBiometricEnabled
                    )
                    SettingsDivider()
                    SettingsRow(
                        title = "修改 PIN 码",
                        subtitle = "重新设置 4–6 位解锁密码",
                        onClick = { showChangePinDialog = true }
                    )
                }

                SettingsDivider()
                SettingsSwitchRow(
                    title = "防截屏",
                    subtitle = "阻止系统或第三方应用截取账本画面",
                    checked = state.blockScreenshotsEnabled,
                    onCheckedChange = onSetBlockScreenshotsEnabled
                )

                SettingsDivider()
                SettingsSwitchRow(
                    title = "多任务隐藏",
                    subtitle = "切到后台时遮盖最近任务里的账单预览",
                    checked = state.hideInRecentsEnabled,
                    onCheckedChange = onSetHideInRecentsEnabled
                )
            }

            SettingsGroupTitle("使用在线 AI 时的内容范围")
            SettingsGroup {
                SettingsSwitchRow(
                    title = "启用外部 AI",
                    subtitle = "同一服务商首次确认后，文字请求可直接发送。关闭后仍可使用本地指令",
                    checked = state.aiEnabled,
                    onCheckedChange = onSetLocalLedgerHarnessEnabled
                )
                SettingsDivider()
                SettingsSwitchRow(
                    title = "带上分类、账户与对话上下文",
                    subtitle = "按需发送同会话近期对话、分类、账本、平台、账户、商户与备注、资产与损耗等汇总",
                    checked = state.aiSendScopes.contextEnabled,
                    onCheckedChange = onSetAiContextScopesEnabled
                )
                SettingsDivider()
                SettingsSwitchRow(
                    title = "允许发图识别小票",
                    subtitle = "智记手选图片和账单文件逐次确认。无障碍识屏可直接发送整页截图和分类",
                    checked = state.aiSendScopes.sendImages,
                    onCheckedChange = { onSetAiSendScope(AiSendScope.IMAGES, it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    title = "允许带上关联人姓名",
                    subtitle = "默认关闭；开启后查账与复盘可按人名识别",
                    checked = state.aiSendScopes.sendPeople,
                    onCheckedChange = { onSetAiSendScope(AiSendScope.PEOPLE, it) }
                )
                SettingsDivider()
                SettingsRow(
                    title = "重设联网前确认提示",
                    subtitle = "下次联网提问时重新弹出发送内容说明",
                    onClick = onResetAiTextGrants
                )
            }

            SettingsGroupTitle("本机加密与承诺")
            SettingsGroup {
                SettingsRow(
                    title = "整库加密存储",
                    subtitle = "账本由 SQLCipher 加密，密钥存于系统安全区",
                    value = "已保护"
                )
                SettingsDivider()
                SettingsRow(
                    title = "数据边界承诺",
                    subtitle = "密钥仅用于自配服务商鉴权。请检查手选文件和识屏画面中的敏感信息"
                )
                if (state.safetySnapshotCount > 0) {
                    SettingsDivider()
                    SettingsRow(
                        title = "保护快照",
                        subtitle = "已自动保留 ${state.safetySnapshotCount} 份本地安全快照",
                        value = "回滚",
                        onClick = { showRestoreSnapshotConfirm = true }
                    )
                }
            }
        }
    }

    if (showSetupPinDialog) {
        SetupPinDialog(
            title = "设置应用锁 PIN 码",
            requireOldPin = false,
            onDismiss = { showSetupPinDialog = false },
            onConfirm = { _, newPin ->
                onEnableAppLock(newPin, false)
                null
            }
        )
    }

    if (showChangePinDialog) {
        SetupPinDialog(
            title = "修改应用锁 PIN 码",
            requireOldPin = true,
            onDismiss = { showChangePinDialog = false },
            onConfirm = { oldPin, newPin ->
                onChangeAppLockPin(oldPin, newPin)
            }
        )
    }

    if (showDisableLockDialog) {
        val design = LocalTuanJiDesign.current
        var pinInput by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }
        TuanJiAlertDialog(
            onDismissRequest = { showDisableLockDialog = false },
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("验证 PIN 码以关闭应用锁", fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { pinInput = it; pinError = null } },
                        label = { Text("请输入当前 PIN 码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pinError != null) {
                        Text(pinError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(design.buttonCorner),
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                    onClick = {
                        val err = onDisableAppLock(pinInput)
                        if (err != null) pinError = err else showDisableLockDialog = false
                    }
                ) { Text("确认关闭") }
            },
            dismissButton = {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { showDisableLockDialog = false }
                ) { Text("取消") }
            }
        )
    }

    if (showRestoreSnapshotConfirm) {
        TuanJiConfirmDialog(
            title = "从最近本机自动快照回滚？",
            message = "将用最近一次清空/恢复前自动留存的快照还原账单、资产盘点与物品记录。",
            confirmText = "立即还原",
            isDestructive = true,
            onConfirm = {
                onRestoreLatestSafetySnapshot()
                showRestoreSnapshotConfirm = false
            },
            onDismiss = { showRestoreSnapshotConfirm = false }
        )
    }
}

@Composable
fun RecycleBinFullScreenPage(
    state: TuanJiUiState,
    onRestore: (Long) -> Unit,
    onPermanentlyDelete: (Long) -> Unit,
    onRestoreEvent: (Long) -> Unit = {},
    onPermanentlyDeleteEvent: (Long) -> Unit = {},
    onEmptyAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalTuanJiColors.current
    val catMap = remember(state.allCategories) { state.allCategories.associateBy { it.id } }
    var pendingHardDelete by remember { mutableStateOf<TransactionWithDetails?>(null) }
    var pendingHardDeleteEvent by remember { mutableStateOf<EventWithDetails?>(null) }
    var showEmptyConfirm by remember { mutableStateOf(false) }
    val recycleCount = state.deletedTransactions.size + state.deletedEvents.size

    SettingsScaffold(
        title = if (recycleCount == 0) "回收站" else "回收站（$recycleCount）",
        subtitle = "删除的账单保留 30 天，过期后在启动应用时自动清理",
        onBack = onDismiss,
        scrollable = false,
        actions = {
            if (recycleCount > 0) {
                TextButton(onClick = { showEmptyConfirm = true }) {
                    Text("清空", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    ) {
            if (recycleCount == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            "回收站是空的",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "删错的账单会先停在这里 30 天，随时可以点「撤销」恢复",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(
                        items = state.deletedEvents,
                        key = { _, item -> "event_${item.event.id}" }
                    ) { index, event ->
                        val sub = buildString {
                            append("活动 ${event.items.size} 项")
                            append(" · ")
                            append(FormatUtils.formatFullDate(event.event.occurredAtMillis))
                            if (event.event.note.isNotBlank()) {
                                append(" · ")
                                append(event.event.note)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = event.event.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Text(
                                        text = financialAmount("-${FormatUtils.formatYuan(EventAccounting.selfExpenseCents(event))}"),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.expenseColor
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TuanJiActionPill("撤销", { onRestoreEvent(event.event.id) }, ext.incomeColor.copy(alpha = 0.12f), ext.incomeColor)
                                TuanJiActionPill(
                                    "删除", { pendingHardDeleteEvent = event },
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.10f), MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        if (index < state.deletedEvents.lastIndex || state.deletedTransactions.isNotEmpty()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = ext.cardBorder.copy(alpha = 0.7f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                    itemsIndexed(
                        items = state.deletedTransactions,
                        key = { _, item -> item.transaction.id }
                    ) { index, twd ->
                        val tx = twd.transaction
                        val catName = catMap[tx.categoryId]?.name ?: "待分类"
                        val isOffset = tx.offsetTargetId != null
                        val sign = if (isOffset) "-" else when (tx.rootType) {
                            RootType.EXPENSE -> "-"
                            RootType.INCOME -> "+"
                            RootType.EXCLUDED -> ""
                        }
                        val title = if (isOffset) "${tx.offsetKind?.label ?: "冲减"} · ${tx.merchant.ifBlank { catName }}" else tx.merchant.ifBlank { catName }
                        val sub = buildString {
                            append(catName)
                            append(" · ")
                            append(FormatUtils.formatFullDate(tx.occurredAtMillis))
                            if (tx.note.isNotBlank()) {
                                append(" · ")
                                append(tx.note)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Text(
                                        text = financialAmount("$sign${FormatUtils.formatYuan(tx.amountCents)}"),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isOffset) ext.incomeColor else when (tx.rootType) {
                                            RootType.EXPENSE -> ext.expenseColor
                                            RootType.INCOME -> ext.incomeColor
                                            RootType.EXCLUDED -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TuanJiActionPill("撤销", { onRestore(tx.id) }, ext.incomeColor.copy(alpha = 0.12f), ext.incomeColor)
                                TuanJiActionPill(
                                    "删除", { pendingHardDelete = twd },
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.10f), MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        if (index < state.deletedTransactions.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = ext.cardBorder.copy(alpha = 0.7f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
    }

    pendingHardDelete?.let { twd ->
        val tx = twd.transaction
        val label = tx.merchant.ifBlank { catMap[tx.categoryId]?.name ?: "该笔账单" }
        TuanJiConfirmDialog(
            title = "彻底删除这笔账单？",
            message = "彻底删除「$label」${FormatUtils.formatYuan(tx.amountCents)} 后将无法再找回，确认删除吗？",
            confirmText = "彻底删除",
            isDestructive = true,
            onConfirm = {
                onPermanentlyDelete(tx.id)
                pendingHardDelete = null
            },
            onDismiss = { pendingHardDelete = null }
        )
    }

    pendingHardDeleteEvent?.let { event ->
        TuanJiConfirmDialog(
            title = "彻底删除这个活动？",
            message = "彻底删除「${event.event.title}」及其全部分项与流水后将无法再找回，确认删除吗？",
            confirmText = "彻底删除",
            isDestructive = true,
            onConfirm = {
                onPermanentlyDeleteEvent(event.event.id)
                pendingHardDeleteEvent = null
            },
            onDismiss = { pendingHardDeleteEvent = null }
        )
    }

    if (showEmptyConfirm) {
        TuanJiConfirmDialog(
            title = "清空回收站？",
            message = "将彻底删除回收站内的 $recycleCount 笔记录（活动按整笔计），无法再找回。",
            confirmText = "彻底清空",
            isDestructive = true,
            onConfirm = {
                onEmptyAll()
                showEmptyConfirm = false
            },
            onDismiss = { showEmptyConfirm = false }
        )
    }
}

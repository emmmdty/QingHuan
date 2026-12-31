package com.tuanji.bookkeeping.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerSelfCheckReport
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsDivider
import com.tuanji.bookkeeping.ui.components.SettingsGroup
import com.tuanji.bookkeeping.ui.components.SettingsGroupTitle
import com.tuanji.bookkeeping.ui.components.SettingsHint
import com.tuanji.bookkeeping.ui.components.SettingsRow
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog

private enum class PlaintextExportAction { JSON, CSV }

@Composable
fun DataManagementPage(
    state: TuanJiUiState,
    onBack: () -> Unit,
    onOpenImportWizard: () -> Unit,
    onExportEncryptedBackup: (Uri, String) -> Unit,
    onExportBackupJson: (Uri) -> Unit,
    onImportBackupJson: (Uri, String?, (String?) -> Unit) -> Unit,
    onExportBillsCsv: (Uri) -> Unit,
    onLoadDemoData: () -> Unit,
    onClearAllRecords: () -> Unit,
    onOpenRecycle: () -> Unit,
    onOpenSecurity: () -> Unit,
    onRunLedgerSelfCheck: () -> Unit,
    ledgerSelfCheckReport: LedgerSelfCheckReport?,
    onDismissLedgerSelfCheck: () -> Unit
) {
    var showEncryptedBackupDialog by remember { mutableStateOf(false) }
    // 备份/恢复密码只留在内存，不进入系统保存的实例状态；进程被回收后重新输入即可。
    var pendingEncryptedPassword by remember { mutableStateOf<String?>(null) }
    var pendingRestoreUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var restorePassword by remember { mutableStateOf("") }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var restoreInProgress by remember { mutableStateOf(false) }
    var pendingPlaintextExport by remember { mutableStateOf<PlaintextExportAction?>(null) }
    var showDemoConfirm by remember { mutableStateOf(false) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackupJson(uri) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val exportEncryptedLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val password = pendingEncryptedPassword
        pendingEncryptedPassword = null
        if (uri != null && password != null) {
            onExportEncryptedBackup(uri, password)
        } else if (uri != null) {
            // 进程在系统文件选择器期间被回收时密码已清空，避免静默留下空文件。
            android.widget.Toast.makeText(
                context,
                "备份密码已失效，请重新发起加密备份",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUriString = uri.toString()
            restorePassword = ""
            restoreError = null
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) onExportBillsCsv(uri) }

    val lastBackupText = state.lastBackupAtMillis?.let {
        "上次备份：${FormatUtils.formatFullDate(it)} ${FormatUtils.formatTimeOnly(it)}"
    } ?: "尚未备份"

    SettingsScaffold(
        title = "数据管理",
        subtitle = "备份恢复、导入导出与安全",
        onBack = onBack
    ) {
        SettingsGroupTitle("备份与恢复")
        SettingsGroup {
            SettingsRow(
                title = "加密换机备份",
                subtitle = lastBackupText,
                icon = Icons.Rounded.Backup,
                onClick = { showEncryptedBackupDialog = true }
            )
            SettingsDivider()
            SettingsRow(
                title = "恢复备份",
                subtitle = "支持加密备份与明文 JSON；恢复前需确认",
                icon = Icons.Rounded.Restore,
                onClick = {
                    importJsonLauncher.launch(
                        arrayOf("application/octet-stream", "application/json", "text/plain", "*/*")
                    )
                }
            )
        }

        SettingsGroupTitle("导入与导出")
        SettingsGroup {
            SettingsRow(
                title = "导入账单",
                subtitle = "支持通用 CSV、支付宝/微信账单预览导入",
                icon = Icons.Rounded.FileUpload,
                onClick = onOpenImportWizard
            )
            SettingsDivider()
            SettingsRow(
                title = "导出表格",
                subtitle = "明文 CSV，导出前会再次确认",
                icon = Icons.Rounded.Download,
                onClick = { pendingPlaintextExport = PlaintextExportAction.CSV }
            )
            SettingsDivider()
            SettingsRow(
                title = "导出明文 JSON",
                subtitle = "兼容外部工具，不加密",
                icon = Icons.Rounded.Download,
                onClick = { pendingPlaintextExport = PlaintextExportAction.JSON }
            )
        }

        SettingsGroupTitle("数据与安全")
        SettingsGroup {
            val recycleCount = state.deletedTransactions.size + state.deletedEvents.size
            SettingsRow(
                title = "回收站",
                subtitle = "删除的账单保留 30 天，可随时恢复",
                icon = Icons.Rounded.DeleteOutline,
                status = recycleCount.takeIf { it > 0 }?.toString(),
                onClick = onOpenRecycle
            )
            SettingsDivider()
            SettingsRow(
                title = "账本自检",
                subtitle = "只列出结构差异，不自动修改账单",
                icon = Icons.AutoMirrored.Rounded.FactCheck,
                onClick = onRunLedgerSelfCheck
            )
            SettingsDivider()
            SettingsRow(
                title = "隐私安全",
                subtitle = "应用锁、禁止截屏、切后台隐藏画面",
                icon = Icons.Rounded.Lock,
                status = if (state.appLockEnabled) "已开启" else null,
                onClick = onOpenSecurity
            )
        }

        SettingsGroupTitle("更多")
        SettingsGroup {
            val hasRealData = state.ledgerOverview.activeCount > 0 ||
                state.snapshotPeriods.isNotEmpty() ||
                state.amortizationItems.isNotEmpty() ||
                state.templates.isNotEmpty()
            SettingsRow(
                title = "载入示例数据",
                subtitle = if (hasRealData) "已有真实数据，为避免混合示例记录已停用" else "写入几笔示范账单，随时可以清空",
                onClick = {
                    if (hasRealData) {
                        android.widget.Toast.makeText(
                            context,
                            "已有真实数据，为避免混合示例记录已停用；如需体验请先备份并清空记录",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    } else {
                        showDemoConfirm = true
                    }
                }
            )
            SettingsDivider()
            SettingsRow(
                title = "清空全部记录",
                subtitle = "永久删除账单、资产、对话历史与个人词典，保留分类字典",
                status = "不可撤销",
                statusIsError = true,
                onClick = { showClearAllConfirm = true }
            )
        }
        SettingsHint("明文 JSON/CSV 不加密，请仅确需兼容外部工具时使用；换机建议使用加密备份。")
    }

    if (showEncryptedBackupDialog) {
        val design = LocalTuanJiDesign.current
        var password by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var passwordError by remember { mutableStateOf<String?>(null) }
        TuanJiAlertDialog(
            onDismissRequest = { showEncryptedBackupDialog = false },
            title = { Text("设置换机备份密码") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "密码至少 6 位，恢复备份时必须输入同一密码；忘记密码将无法恢复此备份。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; passwordError = null },
                        label = { Text("备份密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; passwordError = null },
                        label = { Text("再次输入密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    passwordError?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(design.buttonCorner),
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        when {
                            password.length < 6 -> passwordError = "密码至少 6 位"
                            password != confirmPassword -> passwordError = "两次输入的密码不一致"
                            else -> {
                                showEncryptedBackupDialog = false
                                val dateTag = FormatUtils.formatFullDate(System.currentTimeMillis())
                                pendingEncryptedPassword = password
                                exportEncryptedLauncher.launch("qinghuan_backup_$dateTag.tjbak")
                            }
                        }
                    }
                ) { Text("继续导出") }
            },
            dismissButton = {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { showEncryptedBackupDialog = false }
                ) { Text("取消") }
            }
        )
    }

    pendingRestoreUriString?.let { uriString ->
        val uri = uriString.toUri()
        RestoreBackupConfirmDialog(
            restorePassword = restorePassword,
            onPasswordChange = { restorePassword = it; restoreError = null },
            restoreError = restoreError,
            restoreInProgress = restoreInProgress,
            onConfirm = {
                val password = restorePassword.takeIf { it.isNotBlank() }
                restoreInProgress = true
                restoreError = null
                onImportBackupJson(uri, password) { errorMessage ->
                    restoreInProgress = false
                    if (errorMessage == null) {
                        pendingRestoreUriString = null
                        restorePassword = ""
                    } else {
                        restoreError = errorMessage
                    }
                }
            },
            onCancel = {
                pendingRestoreUriString = null
                restorePassword = ""
            }
        )
    }

    pendingPlaintextExport?.let { action ->
        TuanJiConfirmDialog(
            title = "导出明文文件？",
            message = if (action == PlaintextExportAction.CSV) {
                "CSV 表格为明文文件，任何拿到文件的设备都能直接查看你的全部账单明细。换机建议改用加密换机备份；如确需导出表格，请妥善保管文件。"
            } else {
                "明文 JSON 备份不加密，任何拿到文件的人都能读取你的完整账单与附件（不含清欢智记密钥）。换机建议改用密码加密的换机备份。"
            },
            confirmText = "仍要导出明文",
            isDestructive = true,
            onConfirm = {
                val target = action
                pendingPlaintextExport = null
                val dateTag = FormatUtils.formatFullDate(System.currentTimeMillis())
                if (target == PlaintextExportAction.CSV) {
                    exportCsvLauncher.launch("qinghuan_bills_$dateTag.csv")
                } else {
                    exportJsonLauncher.launch("qinghuan_backup_$dateTag.json")
                }
            },
            onDismiss = { pendingPlaintextExport = null }
        )
    }

    if (showDemoConfirm) {
        TuanJiConfirmDialog(
            title = "载入体验示例数据？",
            message = "将写入几笔示范账单、两期资产盘点和 4 件示例物品，方便预览全部功能；需要时可在下方「清空全部记录」一并清除。",
            confirmText = "载入示例",
            isDestructive = false,
            onConfirm = onLoadDemoData,
            onDismiss = { showDemoConfirm = false }
        )
    }

    if (showClearAllConfirm) {
        TuanJiConfirmDialog(
            title = "清空全部记账记录？",
            message = "将永久删除全部账单、周期规则与待确认预期、常用模板、AA 往来/活动、资产盘点、物品、对话历史，以及个人词典、固定规则与学习依据（保留分类字典与清欢智记配置）。此操作不可撤销，请确认！",
            confirmText = "确认清空",
            isDestructive = true,
            onConfirm = {
                showClearAllConfirm = false
                onClearAllRecords()
            },
            onDismiss = { showClearAllConfirm = false }
        )
    }

    val selfCheckValue = ledgerSelfCheckReport
    if (selfCheckValue != null) {
        LedgerSelfCheckDialog(
            report = selfCheckValue,
            onDismiss = onDismissLedgerSelfCheck
        )
    }
}

@Composable
internal fun RestoreBackupConfirmDialog(
    restorePassword: String,
    onPasswordChange: (String) -> Unit,
    restoreError: String?,
    restoreInProgress: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    TuanJiAlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnClickOutside = false,
            dismissOnBackPress = false
        ),
        title = { Text("恢复备份数据？") },
        text = {
            Column(
                modifier = Modifier
                    .testTag("restore-dialog-body")
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "恢复会覆盖当前账单、盘点、物品、预算、模板、周期、活动与分类/账户等字典（保留智记密钥），并清空未备份的待核对草稿与诊断记录。建议先备份。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "加密备份需输入导出密码，明文备份留空即可。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = restorePassword,
                    onValueChange = onPasswordChange,
                    label = { Text("备份密码（明文备份留空）") },
                    singleLine = true,
                    enabled = !restoreInProgress,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                restoreError?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !restoreInProgress,
                shape = RoundedCornerShape(design.buttonCorner),
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                onClick = onConfirm
            ) { Text(if (restoreInProgress) "恢复中…" else "确认恢复", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(
                enabled = !restoreInProgress,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = onCancel
            ) { Text("取消", maxLines = 1, softWrap = false) }
        }
    )
}

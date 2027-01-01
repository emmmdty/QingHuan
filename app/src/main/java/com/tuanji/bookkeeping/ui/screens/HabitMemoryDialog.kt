package com.tuanji.bookkeeping.ui.screens

import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.theme.TuanJiSwitch
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.components.MemoryNameLookup
import com.tuanji.bookkeeping.ui.components.buildMemoryGroupItems
import com.tuanji.bookkeeping.ui.components.directionDisplayLabel
import com.tuanji.bookkeeping.ui.components.displayLabel
import com.tuanji.bookkeeping.domain.displayLabel
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import kotlinx.coroutines.delay
import java.time.ZoneId

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitMemoryDialog(
    state: TuanJiUiState,
    onUpdateSettings: (MemorySettings) -> Unit,
    onSaveAlias: (AliasEntry) -> Unit,
    onSetAliasEnabled: (Long, Boolean) -> Unit,
    onDeleteAlias: (Long) -> Unit,
    onSaveRule: (PreferenceRule) -> Unit,
    onSetRuleEnabled: (Long, Boolean) -> Unit,
    onDeleteRule: (Long) -> Unit,
    onDeleteEvidenceGroup: (GroupKey) -> Unit,
    onClearMemory: () -> Unit,
    onDismiss: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    var showAddAlias by remember { mutableStateOf(false) }
    var showAddRule by remember { mutableStateOf(false) }
    var deletingAlias by remember { mutableStateOf<AliasEntry?>(null) }
    var deletingRule by remember { mutableStateOf<PreferenceRule?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val ledgerName = remember(state.allLedgers) { state.allLedgers.associate { it.id to it.name } }
    val lookup = remember(state.allCategories, state.allPlatforms, state.allLedgers, state.allPaymentAccounts, state.allPeople) {
        MemoryNameLookup(
            categories = state.allCategories.associate { it.id to it.name },
            platforms = state.allPlatforms.associate { it.id to it.name },
            ledgers = state.allLedgers.associate { it.id to it.name },
            paymentAccounts = state.allPaymentAccounts.associate { it.id to it.name },
            people = state.allPeople.associate { it.id to it.name }
        )
    }
    val activeCategoryIds = remember(state.categories) { state.categories.map { it.id }.toSet() }
    val activePlatformIds = remember(state.platforms) { state.platforms.map { it.id }.toSet() }
    val activeLedgerIds = remember(state.ledgers) { state.ledgers.map { it.id }.toSet() }
    val activeAccountIds = remember(state.paymentAccounts) { state.paymentAccounts.map { it.id }.toSet() }
    val activePersonIds = remember(state.people) { state.people.map { it.id }.toSet() }
    val isValid: (MemoryField, Long) -> Boolean = { field, value ->
        when (field) {
            MemoryField.CATEGORY -> value in activeCategoryIds
            MemoryField.PLATFORM -> value in activePlatformIds
            MemoryField.LEDGER -> value in activeLedgerIds
            MemoryField.PAYMENT_ACCOUNT -> value in activeAccountIds
            MemoryField.PERSON -> value in activePersonIds
        }
    }
    val nowMillis by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val groupItems = remember(state.memoryEvidence, state.memorySettings, lookup, activeCategoryIds, activePlatformIds, activeLedgerIds, activeAccountIds, activePersonIds, nowMillis) {
        buildMemoryGroupItems(
            evidence = state.memoryEvidence,
            settings = state.memorySettings,
            nowMillis = nowMillis,
            zone = ZoneId.systemDefault(),
            lookup = lookup,
            isValid = isValid
        )
    }

    fun targetName(field: MemoryField, value: Long): String = when (field) {
        MemoryField.CATEGORY -> state.allCategories.firstOrNull { it.id == value }?.name ?: "已删除分类"
        MemoryField.PLATFORM -> state.allPlatforms.firstOrNull { it.id == value }?.name ?: "已删除平台"
        MemoryField.LEDGER -> state.allLedgers.firstOrNull { it.id == value }?.name ?: "已删除账本"
        MemoryField.PAYMENT_ACCOUNT -> state.allPaymentAccounts.firstOrNull { it.id == value }?.name ?: "已删除账户"
        MemoryField.PERSON -> state.allPeople.firstOrNull { it.id == value }?.name ?: "已删除关联人"
    }

    SettingsScaffold(
        title = "记账习惯",
        subtitle = "本机偏好、个人词典与固定规则",
        onBack = onDismiss,
        scrollable = false
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
                    item {
                        SettingsSectionTitle("学习与使用")
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MemorySwitchRow(
                                title = "启用本地偏好",
                                subtitle = "关闭后不读取偏好、词典和固定规则（已有数据保留）",
                                checked = state.memorySettings.preferencesEnabled,
                                onCheckedChange = {
                                    onUpdateSettings(state.memorySettings.copy(preferencesEnabled = it))
                                }
                            )
                            com.tuanji.bookkeeping.ui.components.SettingsDivider(startIndent = 16.dp)
                            MemorySwitchRow(
                                title = "暂停学习",
                                subtitle = "暂停记录新选择，删改账单时仍同步清理",
                                checked = state.memorySettings.learningPaused,
                                onCheckedChange = {
                                    onUpdateSettings(state.memorySettings.copy(learningPaused = it))
                                }
                            )
                            com.tuanji.bookkeeping.ui.components.SettingsDivider(startIndent = 16.dp)
                            MemorySwitchRow(
                                title = "分类学习",
                                subtitle = "只记录你主动选择或纠正的分类",
                                checked = state.memorySettings.categoryLearningEnabled,
                                onCheckedChange = {
                                    onUpdateSettings(state.memorySettings.copy(categoryLearningEnabled = it))
                                }
                            )
                            com.tuanji.bookkeeping.ui.components.SettingsDivider(startIndent = 16.dp)
                            MemorySwitchRow(
                                title = "消费平台学习",
                                subtitle = "只记录你主动选择或纠正的平台",
                                checked = state.memorySettings.platformLearningEnabled,
                                onCheckedChange = {
                                    onUpdateSettings(state.memorySettings.copy(platformLearningEnabled = it))
                                }
                            )
                            com.tuanji.bookkeeping.ui.components.SettingsDivider(startIndent = 16.dp)
                            MemorySwitchRow(
                                title = "账本学习",
                                subtitle = "多账本账单不会猜测学习范围",
                                checked = state.memorySettings.ledgerLearningEnabled,
                                onCheckedChange = {
                                    onUpdateSettings(state.memorySettings.copy(ledgerLearningEnabled = it))
                                }
                            )
                            com.tuanji.bookkeeping.ui.components.SettingsDivider(startIndent = 16.dp)
                            MemorySwitchRow(
                                title = "支付账户学习（默认关闭）",
                                subtitle = "关闭时不会从习惯推断扣款账户",
                                checked = state.memorySettings.accountLearningEnabled,
                                onCheckedChange = {
                                    onUpdateSettings(state.memorySettings.copy(accountLearningEnabled = it))
                                }
                            )
                            com.tuanji.bookkeeping.ui.components.SettingsDivider(startIndent = 16.dp)
                            MemorySwitchRow(
                                title = "关联人学习（默认关闭）",
                                subtitle = "开启后也只推荐候选，不会自动预填",
                                checked = state.memorySettings.personLearningEnabled,
                                onCheckedChange = {
                                    onUpdateSettings(state.memorySettings.copy(personLearningEnabled = it))
                                }
                            )
                        }
                    }

                    item { SettingsSectionTitle("偏好依据（${groupItems.size} 组）") }
                    if (groupItems.isEmpty()) {
                        item {
                            com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "还没有可展示的学习依据。记一笔时主动选择分类/平台/账本，或在记账面板「依据」里固定规则后会出现在这里。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(groupItems, key = { it.groupKey.toString() }) { item ->
                        com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                            contentPadding = PaddingValues(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            item.scopeLabel, style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "${item.fieldLabel}选过「${item.targetName}」${item.evidenceCount} 次",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        val date = item.latestConfirmedAtMillis?.let {
                                            com.tuanji.bookkeeping.domain.FormatUtils.formatFullDate(it)
                                        }
                                        Text(
                                            listOfNotNull(item.status.displayLabel(), date?.let { "最近确认 $it" }).joinToString(" · "),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (state.memorySettings.preferencesEnabled) {
                                        TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = { onDeleteEvidenceGroup(item.groupKey) }) {
                                            Text("删除")
                                        }
                                    }
                                }
                                Text(
                                    item.nextStepHint ?: item.reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item { HorizontalDivider() }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsSectionTitle("个人词典（${state.memoryAliases.size} 条）")
                            TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = { showAddAlias = !showAddAlias }) {
                                Text(if (showAddAlias) "收起" else "添加别名")
                            }
                        }
                    }
                    if (showAddAlias) {
                        item {
                            AddAliasForm(
                                state = state,
                                onSave = { alias ->
                                    onSaveAlias(alias)
                                    showAddAlias = false
                                }
                            )
                        }
                    }
                    if (state.memoryAliases.isEmpty()) {
                        item {
                            Text(
                                "例如把常说的「老王家」指向规范商户「老王面馆」，下次输入别名会唯一解析（多目标不猜）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(state.memoryAliases, key = { "alias_${it.id}" }) { alias ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${alias.alias} → ${alias.targetMerchant}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    buildString {
                                        append(alias.ledgerId?.let { ledgerName[it] } ?: "全部账本")
                                        if (alias.locked) append(" · 已锁定")
                                        if (!alias.enabled) append(" · 已停用")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TuanJiSwitch(
                                modifier = Modifier.semantics { contentDescription = "启用别名 ${alias.alias}" },
                                checked = alias.enabled,
                                onCheckedChange = { onSetAliasEnabled(alias.id, it) }
                            )
                            IconButton(modifier = Modifier.size(48.dp), onClick = { deletingAlias = alias }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除别名")
                            }
                        }
                    }

                    item { HorizontalDivider() }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsSectionTitle("固定规则（${state.memoryRules.size} 条）")
                            TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = { showAddRule = !showAddRule }) {
                                Text(if (showAddRule) "收起" else "添加规则")
                            }
                        }
                    }
                    if (showAddRule) {
                        item {
                            AddRuleForm(
                                state = state,
                                onSave = { rule ->
                                    onSaveRule(rule)
                                    showAddRule = false
                                }
                            )
                        }
                    }
                    if (state.memoryRules.isEmpty()) {
                        item {
                            Text(
                                "固定规则优先于近期偏好；与本次明确输入冲突时仍以本次输入为准。一次例外不会改写固定规则。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(state.memoryRules, key = { "rule_${it.id}" }) { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${rule.field.displayLabel()} → ${targetName(rule.field, rule.targetValue)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    buildString {
                                        if (rule.merchantKey != null) append("商户含「${rule.merchantKey}」") else append("全部商户")
                                        append(" · ")
                                        append(rule.direction?.let { directionDisplayLabel(it).ifBlank { it } } ?: "全部方向")
                                        append(" · ")
                                        append(rule.ledgerId?.let { ledgerName[it] } ?: "全部账本")
                                        if (!rule.enabled) append(" · 已停用")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TuanJiSwitch(
                                modifier = Modifier.semantics { contentDescription = "启用规则 ${rule.field.displayLabel()}" },
                                checked = rule.enabled,
                                onCheckedChange = { onSetRuleEnabled(rule.id, it) }
                            )
                            IconButton(modifier = Modifier.size(48.dp), onClick = { deletingRule = rule }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除规则")
                            }
                        }
                    }

                    item { HorizontalDivider() }
                    item { SettingsSectionTitle("隐私与清除") }
                    item {
                        Text(
                            "本地习惯加密存放在本机数据库，不进入 JSON 备份/静默快照，也不会写入发给 AI 的提示词。金额、收支方向、退款原单与分摊比例永不从偏好推断。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    item {
                        OutlinedButton(
                            shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("清除全部个人记忆")
                        }
                    }
                }
    }

    deletingAlias?.let { alias ->
        TuanJiConfirmDialog(
            title = "删除别名？",
            message = "删除后，「${alias.alias}」将不再自动替换为「${alias.targetMerchant}」。已有账单不受影响。",
            onConfirm = { onDeleteAlias(alias.id) },
            onDismiss = { deletingAlias = null }
        )
    }
    deletingRule?.let { rule ->
        TuanJiConfirmDialog(
            title = "删除固定规则？",
            message = "不再自动填写${rule.field.displayLabel()}「${targetName(rule.field, rule.targetValue)}」。已有账单不受影响。",
            onConfirm = { onDeleteRule(rule.id) },
            onDismiss = { deletingRule = null }
        )
    }
    if (showClearConfirm) {
        TuanJiConfirmDialog(
            title = "清除全部个人记忆？",
            message = "将删除所有学习依据、个人词典与固定规则，账单不受影响。清除后恢复旧备份也不会带回这些偏好。",
            confirmText = "确认清除",
            isDestructive = true,
            onConfirm = {
                onClearMemory()
                showClearConfirm = false
            },
            onDismiss = { showClearConfirm = false }
        )
    }
}

@Composable
private fun SettingsSectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun MemorySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    SettingsSwitchRow(
        title = title,
        subtitle = subtitle,
        checked = checked,
        onCheckedChange = onCheckedChange,
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 6.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddAliasForm(
    state: TuanJiUiState,
    onSave: (AliasEntry) -> Unit
) {
    var alias by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var ledgerId by remember { mutableStateOf<Long?>(null) }
    var locked by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Surface(
        shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it; error = null },
                label = { Text("常说的别名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = target,
                onValueChange = { target = it; error = null },
                label = { Text("规范商户名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text("生效账本", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TuanJiFilterChip(
                    selected = ledgerId == null,
                    onClick = { ledgerId = null },
                    label = { Text("全部账本") }
                )
                state.ledgers.forEach { ledger ->
                    TuanJiFilterChip(
                        selected = ledgerId == ledger.id,
                        onClick = { ledgerId = ledger.id },
                        label = { Text(ledger.name, maxLines = 1) }
                    )
                }
            }
            SettingsSwitchRow(
                title = "锁定（本次输入不能覆盖别名规范）",
                checked = locked,
                onCheckedChange = { locked = it },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
            )
            error?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            Button(
                shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                onClick = {
                    val aliasKey = MemoryEngine.normalizeKey(alias)
                    val targetKey = MemoryEngine.normalizeKey(target)
                    if (aliasKey == null || targetKey == null) {
                        error = "别名和规范商户名都不能为空"
                    } else {
                        onSave(
                            AliasEntry(
                                ledgerId = ledgerId,
                                alias = alias.trim(),
                                aliasKey = aliasKey,
                                targetMerchant = target.trim(),
                                targetMerchantKey = targetKey,
                                locked = locked,
                                enabled = true
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("保存别名") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddRuleForm(
    state: TuanJiUiState,
    onSave: (PreferenceRule) -> Unit
) {
    var field by remember { mutableStateOf(MemoryField.CATEGORY) }
    var targetValue by remember { mutableStateOf<Long?>(null) }
    var merchant by remember { mutableStateOf("") }
    var ledgerId by remember { mutableStateOf<Long?>(null) }
    var direction by remember { mutableStateOf<RootType?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val targets: List<Pair<Long, String>> = when (field) {
        MemoryField.CATEGORY -> state.categories.map { it.id to "${it.rootType.label} · ${it.name}" }
        MemoryField.PLATFORM -> state.platforms.map { it.id to it.name }
        MemoryField.LEDGER -> state.ledgers.map { it.id to it.name }
        MemoryField.PAYMENT_ACCOUNT -> state.paymentAccounts.map { it.id to it.name }
        MemoryField.PERSON -> state.people.map { it.id to it.name }
    }

    Surface(
        shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("字段", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MemoryField.entries.forEach { f ->
                    TuanJiFilterChip(
                        selected = field == f,
                        onClick = { field = f; targetValue = null; error = null },
                        label = { Text(f.displayLabel()) }
                    )
                }
            }
            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it },
                label = { Text("商户关键词（留空=所有商户）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text("方向", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TuanJiFilterChip(selected = direction == null, onClick = { direction = null }, label = { Text("全部") })
                RootType.entries.forEach { rt ->
                    TuanJiFilterChip(
                        selected = direction == rt,
                        onClick = { direction = rt },
                        label = { Text(rt.label) }
                    )
                }
            }
            var choosing by remember { mutableStateOf(false) }
            val targetLabel = targets.firstOrNull { it.first == targetValue }?.second
            OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { choosing = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("目标${field.displayLabel()} · ${targetLabel ?: "请选择"}")
            }
            if (choosing) {
                var query by remember { mutableStateOf("") }
                val matches = targets.filter { it.second.contains(query.trim(), ignoreCase = true) }
                TuanJiAlertDialog(
                    onDismissRequest = { choosing = false },
                    title = { Text("选择${field.displayLabel()}") },
                    text = {
                        Column {
                            DirectorySearch(query, "搜索${field.displayLabel()}") { query = it }
                            if (matches.isEmpty()) Text("没有匹配结果，请换个关键词")
                            LazyColumn {
                                items(matches, key = { it.first }) { (id, name) ->
                                    Text(
                                        name,
                                        modifier = Modifier.fillMaxWidth().selectable(targetValue == id, role = Role.RadioButton) {
                                            targetValue = id
                                            error = null
                                            choosing = false
                                        }.heightIn(min = 48.dp).padding(vertical = 12.dp),
                                        color = if (id == targetValue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = { choosing = false }) { Text("取消") } }
                )
            }
            Text("作用账本", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TuanJiFilterChip(selected = ledgerId == null, onClick = { ledgerId = null }, label = { Text("全部账本") })
                state.ledgers.forEach { ledger ->
                    TuanJiFilterChip(
                        selected = ledgerId == ledger.id,
                        onClick = { ledgerId = ledger.id },
                        label = { Text(ledger.name, maxLines = 1) }
                    )
                }
            }
            error?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            Button(
                shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                onClick = {
                    val value = targetValue
                    if (value == null) {
                        error = "请选择规则目标"
                    } else {
                        onSave(
                            PreferenceRule(
                                ledgerId = if (field == MemoryField.LEDGER) null else ledgerId,
                                direction = direction?.name,
                                merchantKey = MemoryEngine.normalizeKey(merchant),
                                field = field,
                                targetValue = value,
                                locked = true,
                                enabled = true
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("保存规则") }
        }
    }
}

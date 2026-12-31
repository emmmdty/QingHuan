package com.tuanji.bookkeeping.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars

@Composable
internal fun DirectorySearch(query: String, hint: String, change: (String) -> Unit) {
    OutlinedTextField(
        value = query, onValueChange = change, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.isBlank()) null else ({
            IconButton(onClick = { change("") }, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, "清除搜索") }
        }),
        shape = MaterialTheme.shapes.extraSmall
    )
}

@Composable
internal fun DirectoryHeading(
    label: String, size: Int, expanded: Boolean,
    iconKey: String? = null, color: Long? = null, preview: String = "",
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
            .clickable(onClick = onToggle).heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (iconKey != null && color != null) CartoonIconBadge(iconKey, color, size = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!expanded && preview.isNotBlank()) Text(
                preview, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(size.toString(), style = MaterialTheme.typography.labelMedium)
        Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
    }
}

internal fun PaymentAccountEntity.matchesDirectory(term: String) =
    listOf(name, institution, groupType.label, lastFour).any { it.contains(term, ignoreCase = true) }

@Composable
internal fun LedgerDirectory(
    ledgers: List<LedgerEntity>, selected: Long?, close: () -> Unit, onManage: (() -> Unit)? = null,
    onSelect: (Long?) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var history by rememberSaveable { mutableStateOf(ledgers.any { it.id == selected && it.isArchived }) }
    val filtered = ledgers.filter { it.name.contains(query.trim(), ignoreCase = true) }
    val (archived, current) = filtered.partition { it.isArchived }
    val expanded = history || query.isNotBlank()
    fun choose(id: Long?) { close(); onSelect(id) }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                SettingsScaffold(
                    title = "切换账本", onBack = close, subtitle = "共 ${ledgers.size} 本", scrollable = false,
                    actions = { if (onManage != null) TextButton(onClick = { close(); onManage() }) { Text("管理") } }
                ) {
                    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
                        DirectorySearch(query, "搜索全部账本") { query = it }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (query.isBlank()) item {
                                SubPickerRow("全部账本", null, selected = selected == null, onClick = { choose(null) })
                            }
                            if (current.isNotEmpty()) item { Text("正在使用", style = MaterialTheme.typography.labelLarge) }
                            items(current.sortedByDescending { it.isDefault }, key = { it.id }) { entry ->
                                SubPickerRow(entry.name, if (entry.isDefault) "默认" else null, entry.iconKey, entry.colorHex,
                                    selected == entry.id) { choose(entry.id) }
                            }
                            if (archived.isNotEmpty()) {
                                item {
                                    if (query.isNotBlank()) Text("历史账本", style = MaterialTheme.typography.labelLarge)
                                    else DirectoryHeading("历史账本", archived.size, history) { history = !history }
                                }
                                if (expanded) items(archived, key = { it.id }) { entry ->
                                    SubPickerRow(entry.name, null, entry.iconKey, entry.colorHex, selected == entry.id) { choose(entry.id) }
                                }
                            }
                            if (filtered.isEmpty()) item { Text("未找到匹配账本") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AccountDirectory(
    accounts: List<PaymentAccountEntity>, selected: Long?,
    allowNone: Boolean = false, onSelect: (Long?) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf(accounts.find { it.id == selected }?.groupType?.name) }
    val groups = accounts.filter { it.matchesDirectory(query.trim()) }.groupBy { it.groupType }
    DirectorySearch(query, "搜索账户、机构或尾号") { query = it }
    LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (allowNone && query.isBlank()) item {
            SubPickerRow("不指定账户", null, selected = selected == null, onClick = { onSelect(null) })
        }
        groups.forEach { (type, rows) ->
            val expanded = query.isNotBlank() || group == type.name
            val sample = rows.first()
            item("type_${type.name}") {
                if (query.isNotBlank()) Text(type.label, style = MaterialTheme.typography.labelLarge)
                else DirectoryHeading(type.label, rows.size, expanded, sample.iconKey, sample.colorHex,
                    rows.take(2).joinToString(" · ") { it.name }) { group = if (expanded) null else type.name }
            }
            if (expanded) items(rows, key = { it.id }) { account ->
                val hint = listOfNotNull(
                    account.institution.takeIf { it.isNotBlank() && it !in account.name },
                    account.lastFour.takeIf { it.isNotBlank() }?.let { "尾号 $it" },
                    if (account.isLiability) "负债" else null
                ).joinToString(" · ")
                SubPickerRow(account.name, hint.ifBlank { null }, account.iconKey, account.colorHex,
                    selected == account.id) { onSelect(account.id) }
            }
        }
        if (groups.isEmpty()) item { Text("没有匹配的账户") }
    }
}

@Composable
internal fun PersonDirectory(people: List<PersonEntity>, selected: Long?, onSelect: (Long?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf(people.find { it.id == selected }?.parentId) }
    val byParent = people.groupBy { it.parentId }
    DirectorySearch(query, "搜索分组或关联人") { query = it }
    LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (query.isBlank()) item {
            SubPickerRow("不指定关联人", null, selected = selected == null, onClick = { onSelect(null) })
        }
        var hasMatches = false
        byParent[null].orEmpty().forEach { parent ->
            val all = byParent[parent.id].orEmpty()
            val matchesParent = parent.name.contains(query.trim(), true)
            val members = if (matchesParent) all else all.filter { it.name.contains(query.trim(), true) }
            if (!matchesParent && members.isEmpty()) return@forEach
            hasMatches = true
            val expanded = query.isNotBlank() || group == parent.id
            item(parent.id) {
                if (all.isEmpty()) {
                    SubPickerRow(parent.name, "分组", parent.iconKey, parent.colorHex, selected == parent.id) { onSelect(parent.id) }
                } else if (query.isNotBlank()) Text(parent.name, style = MaterialTheme.typography.labelLarge)
                else DirectoryHeading(parent.name, members.size, expanded, parent.iconKey, parent.colorHex,
                    members.take(3).joinToString(" · ") { it.name }) { group = if (expanded) null else parent.id }
            }
            if (expanded) items(members, key = { it.id }) { member ->
                SubPickerRow(member.name, null, member.iconKey, member.colorHex, selected == member.id) { onSelect(member.id) }
            }
        }
        if (!hasMatches) item { Text("没有匹配的关联人") }
    }
}


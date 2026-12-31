package com.tuanji.bookkeeping.ui.screens

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Bookmarks
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.SettingsHint
import com.tuanji.bookkeeping.ui.components.SettingsScaffold

@Composable
fun TemplateManagerPage(
    state: TuanJiUiState,
    onBack: () -> Unit,
    onCreateTemplate: () -> Unit,
    onDeleteTemplate: (Long) -> Unit,
    onApplyTemplate: (TemplateEntity) -> Unit,
    onQuickAddTemplate: (TemplateEntity) -> Unit
) {
    var deleting by remember { mutableStateOf<TemplateEntity?>(null) }
    deleting?.let { template ->
        TuanJiConfirmDialog(
            title = "删除模板？",
            message = "删除「${template.name}」后无法恢复，已记的账单会保留。",
            onConfirm = { deleting = null; onDeleteTemplate(template.id) },
            onDismiss = { deleting = null }
        )
    }
    val design = LocalTuanJiDesign.current
    val tonalBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (design.isDark) 0.78f else 0.68f)
    SettingsScaffold(
        title = "常用模板",
        subtitle = "套用可改金额备注，秒记直接入账",
        onBack = onBack,
        actions = {
            androidx.compose.foundation.layout.Box(Modifier.padding(end = 10.dp)) {
                com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                    text = "新增模板",
                    onClick = onCreateTemplate,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    horizontalPadding = 12.dp,
                    verticalPadding = 7.dp
                )
            }
        }
    ) {
        if (state.templates.isEmpty()) {
            com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxWidth(),
                onClick = onCreateTemplate
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Rounded.Bookmarks,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("还没有常用模板", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "常记的早餐、通勤存一次即可反复套用或秒记",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    com.tuanji.bookkeeping.ui.components.TuanJiActionPill(
                        text = "去创建",
                        onClick = onCreateTemplate,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        horizontalPadding = 12.dp,
                        verticalPadding = 6.dp
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.templates.forEach { template ->
                    com.tuanji.bookkeeping.ui.theme.TuanJiCard(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        template.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        financialAmount("${template.rootType.label} · ${FormatUtils.formatYuan(template.amountCents)} · 已用 ${template.useCount} 次"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { deleting = template }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除模板",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    shape = RoundedCornerShape(design.buttonCorner),
                                    onClick = { onApplyTemplate(template) },
                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                        containerColor = tonalBg,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    elevation = androidx.compose.material3.ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("套用", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                                Button(
                                    shape = RoundedCornerShape(design.buttonCorner),
                                    onClick = { onQuickAddTemplate(template) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("秒记", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

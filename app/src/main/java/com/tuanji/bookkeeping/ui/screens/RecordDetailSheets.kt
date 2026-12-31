package com.tuanji.bookkeeping.ui.screens

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.tuanji.bookkeeping.ui.theme.TuanJiFilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.TransactionEntrySource
import com.tuanji.bookkeeping.domain.TransactionSourceBadge
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.LocalAttachmentImage
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiProgressBar
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import kotlin.math.abs

/**
 * 第 2 层：账单只读详情卡（点列表记录先看清晰详情，再决定编辑 / 再记同类 / 删除）
 */
@Composable
fun TransactionDetailSheet(
    item: TransactionWithDetails,
    catMap: Map<Long, CategoryEntity>,
    platMap: Map<Long, PlatformEntity>,
    accMap: Map<Long, PaymentAccountEntity>,
    personMap: Map<Long, PersonEntity>,
    offsetTotalCents: Long = 0L,
    linkedOriginal: TransactionWithDetails? = null,
    linkedOriginalLoaded: Boolean = true,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onCreateOffset: (() -> Unit)? = null,
    onRecordSimilar: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    val tx = item.transaction
    val isOffset = tx.offsetTargetId != null
    val canOffset = !isOffset && tx.rootType == RootType.EXPENSE && onCreateOffset != null
    val cat = catMap[tx.categoryId]
    val parentCat = cat?.parentId?.let { catMap[it] }
    val catPath = listOfNotNull(parentCat?.name, cat?.name).joinToString(" · ").ifBlank { "待分类" }
    val account = tx.paymentAccountId?.let { accMap[it] }
    val platform = tx.platformId?.let { platMap[it] }
    val person = tx.personId?.let { personMap[it] }
    val personParent = person?.parentId?.let { personMap[it] }
    val personPath = listOfNotNull(personParent?.name, person?.name).joinToString(" · ")
    val moodObj = TransactionMood.fromCode(tx.mood)

    val amountColor = if (isOffset) ext.incomeColor else when (tx.rootType) {
        RootType.EXPENSE -> ext.expenseColor
        RootType.INCOME -> ext.incomeColor
        RootType.EXCLUDED -> ext.excludedColor
    }
    val prefix = if (isOffset) "-" else when (tx.rootType) {
        RootType.EXPENSE -> "-"
        RootType.INCOME -> "+"
        RootType.EXCLUDED -> ""
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Spacer(Modifier.matchParentSize().clickable(onClickLabel = "关闭详情", onClick = onDismiss))
            val sheetShape = RoundedCornerShape(topStart = design.dialogCorner, topEnd = design.dialogCorner)
            val sheetBorder = when {
                design.isDark -> BorderStroke(0.9.dp, ext.goldAccent.copy(alpha = 0.35f))
                design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER -> BorderStroke(1.dp, ext.cardBorder)
                design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.LIQUID_TURQUOISE -> BorderStroke(1.dp, Color.White.copy(alpha = 0.92f))
                else -> null
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
                shape = sheetShape,
                color = MaterialTheme.colorScheme.surface,
                border = sheetBorder
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    // iOS 顶部拖拽条
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.42f))
                        )
                    }
                    // Header（柔圆轻底顶栏按钮）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text("账单详情", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        IconButton(
                            onClick = {
                                onDelete()
                                onDismiss()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "移入回收站", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        // Hero Amount & Category
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CartoonIconBadge(cat?.iconKey ?: "other", cat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 56.dp)
                                Spacer(Modifier.height(8.dp))
                                Text(catPath, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = financialAmount("$prefix${FormatUtils.formatYuan(tx.amountCents)}"),
                                    style = design.amountHeroStyle, maxLines = 1,
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp, 32.sp),
                                    color = amountColor
                                )
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TuanJiTag(
                                        text = if (isOffset) "${tx.offsetKind?.label ?: "冲减"} · 冲减"
                                        else if (tx.transferAccountId != null) "转账 · 不计收支"
                                        else tx.rootType.label,
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (moodObj != null) {
                                        TuanJiTag(
                                            text = "${moodObj.emoji} ${moodObj.label}",
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    val entrySource = TransactionSourceBadge.resolve(tx.sourceDraftId, tx.createdByAi)
                                    val detailSourceLabel = TransactionSourceBadge.detailBadgeLabel(entrySource)
                                    if (detailSourceLabel != null) {
                                        val isAuto = entrySource == TransactionEntrySource.AUTO
                                        TuanJiTag(
                                            text = detailSourceLabel,
                                            containerColor = if (isAuto) {
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                            contentColor = if (isAuto) {
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            },
                                            leadingIcon = if (isAuto) Icons.Rounded.Bolt else Icons.Rounded.AutoAwesome,
                                            iconSize = 12.dp
                                        )
                                    }
                                }
                            }
                        }

                        // Metadata Details Group（去重复嵌套白卡，用柔和信息表 + 细腻分隔）
                        item {
                            Surface(
                                shape = RoundedCornerShape(design.cardCorner),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = if (design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER) {
                                    BorderStroke(0.8.dp, ext.cardBorder)
                                } else null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    DetailInfoRow("记账时间", "${FormatUtils.formatFullDate(tx.occurredAtMillis)} ${FormatUtils.formatTimeWithSeconds(tx.occurredAtMillis)}")
                                    if (tx.transferAccountId != null) {
                                        DetailInfoRow("转出账户", account?.name ?: "未指定")
                                        DetailInfoRow("转入账户", accMap[tx.transferAccountId]?.name ?: "已归档/不存在")
                                        DetailInfoRow("互转说明", "账户互转不计入支出与收入")
                                    } else {
                                        DetailInfoRow("支付账户", account?.name ?: "未指定")
                                    }
                                    if (item.ledgers.isNotEmpty()) {
                                        DetailInfoRow("所属账本", item.ledgers.joinToString(" · ") { it.name })
                                    }
                                    if (platform != null || tx.merchant.isNotBlank()) {
                                        DetailInfoRow(
                                            "平台与商户",
                                            listOfNotNull(platform?.name, tx.merchant.takeIf { it.isNotBlank() }).joinToString(" · ")
                                        )
                                    }
                                    if (personPath.isNotBlank()) {
                                        DetailInfoRow("关联人", personPath)
                                    }
                                    if (isOffset) {
                                        val originalText = linkedOriginal?.let { orig ->
                                            val origCat = catMap[orig.transaction.categoryId]?.name ?: "待分类"
                                            val origMerchant = orig.transaction.merchant.ifBlank { FormatUtils.formatFullDate(orig.transaction.occurredAtMillis) }
                                            "$origCat · $origMerchant · ${FormatUtils.formatYuan(orig.transaction.amountCents)}"
                                        } ?: if (linkedOriginalLoaded) "原支出已不存在" else "正在加载原支出…"
                                        DetailInfoRow("冲减自", originalText)
                                    } else if (canOffset && offsetTotalCents > 0L) {
                                        DetailInfoRow(
                                            "冲减情况",
                                            "已冲减 ${FormatUtils.formatYuan(offsetTotalCents)} · 剩余可冲减 ${FormatUtils.formatYuan((tx.amountCents - offsetTotalCents).coerceAtLeast(0L))}"
                                        )
                                    }
                                    tx.orderRef?.let { DetailInfoRow("交易单号", it) }
                                    if (tx.note.isNotBlank()) {
                                        HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.6f))
                                        Column {
                                            Text("备注", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.height(3.dp))
                                            Text(tx.note, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }

                        if (item.attachments.isNotEmpty()) {
                            item {
                                TuanJiCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text("小票与照片 (${item.attachments.size})", style = MaterialTheme.typography.labelLarge)
                                    Spacer(Modifier.height(8.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(item.attachments, key = { it.id }) { att ->
                                            BillAttachment(
                                                path = att.localPath,
                                                contentDescription = "附件照片",
                                                modifier = Modifier
                                                    .size(96.dp)
                                                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    val tonalBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (design.isDark) 0.78f else 0.68f)
                    val tonalBorder = if (design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER) {
                        BorderStroke(0.9.dp, ext.cardBorder)
                    } else null
                    if (canOffset && !isOffset) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onCreateOffset?.invoke() },
                                shape = RoundedCornerShape(design.buttonCorner),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tonalBg,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = tonalBorder,
                                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("退款 / 冲减", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp))
                            }
                            Button(
                                onClick = onRecordSimilar,
                                shape = RoundedCornerShape(design.buttonCorner),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tonalBg,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = tonalBorder,
                                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("再记同类", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onEdit,
                            shape = RoundedCornerShape(design.buttonCorner),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("编辑账单", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!isOffset) {
                                Button(
                                    onClick = onRecordSimilar,
                                    shape = RoundedCornerShape(design.buttonCorner),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tonalBg,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    border = tonalBorder,
                                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("再记同类", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp))
                                }
                            }
                            Button(
                                onClick = onEdit,
                                shape = RoundedCornerShape(design.buttonCorner),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(if (isOffset) 1f else 1.3f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isOffset) "编辑冲减记录" else "编辑账单", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 第 2 层：物品 / 订阅详情页（列表保持极简，点进来才看完整成本指标、进度、使用+1与编辑）
 */
@Composable
fun AmortizationDetailSheet(
    item: AmortizationItemEntity,
    onDismiss: () -> Unit,
    onIncrementUsage: () -> Unit,
    onCreateRecurringFromSubscription: (() -> Unit)? = null,
    recurringRuleCreated: Boolean = false,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    val metrics = remember(item) { AmortizationCalculator.calculate(item) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val isSub = item.itemType == AmortizationItemType.SUBSCRIPTION
    val inactive = isSub && item.status != AmortizationStatus.ACTIVE

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Spacer(Modifier.matchParentSize().clickable(onClickLabel = "关闭详情", onClick = onDismiss))
            val sheetShape = RoundedCornerShape(topStart = design.dialogCorner, topEnd = design.dialogCorner)
            val sheetBorder = when {
                design.isDark -> BorderStroke(0.9.dp, ext.goldAccent.copy(alpha = 0.35f))
                design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER -> BorderStroke(1.dp, ext.cardBorder)
                design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.LIQUID_TURQUOISE -> BorderStroke(1.dp, Color.White.copy(alpha = 0.92f))
                else -> null
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
                shape = sheetShape,
                color = MaterialTheme.colorScheme.surface,
                border = sheetBorder
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.42f))
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text(
                            if (isSub) "订阅详情" else "物品损耗详情",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.size(48.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CartoonIconBadge(item.iconKey, item.colorHex, size = 56.dp)
                                Spacer(Modifier.height(8.dp))
                                Text(item.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(design.chipCorner),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            item.status.displayLabel(isSub),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (isSub && item.accountLabel.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(design.chipCorner),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                "账号：${item.accountLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    if (isSub && item.status == AmortizationStatus.ACTIVE) {
                                        Surface(
                                            shape = RoundedCornerShape(design.chipCorner),
                                            color = if (item.autoRenew) ext.incomeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                if (item.autoRenew) "自动续费" else "到期不续",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (item.autoRenew) ext.incomeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = financialAmount(if (inactive) "未计入当前均摊" else "${FormatUtils.formatYuan(metrics.dailyCostCents)} / 天"),
                                    style = design.amountHeroStyle, maxLines = 1,
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp, 32.sp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (isSub && item.status == AmortizationStatus.ACTIVE && metrics.nextRenewalDateMillis != null) {
                                    Text(
                                        text = "${if (item.autoRenew) "下次续费" else "到期日期"}：${FormatUtils.formatDotDate(metrics.nextRenewalDateMillis)}（约 ${metrics.daysUntilNextRenewal ?: 0} 天后）",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // 2x2 Metrics Summary Grid
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MetricMiniCard(
                                    label = if (isSub) "每期价格" else "实际净投入",
                                    value = FormatUtils.formatYuan(metrics.netCostCents),
                                    modifier = Modifier.weight(1f)
                                )
                                MetricMiniCard(
                                    label = if (isSub) "30 天估算" else "已持有天数",
                                    value = if (inactive) "—" else if (isSub) FormatUtils.formatYuan(metrics.monthlyEquivalentCents) else "${metrics.heldDays} 天",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MetricMiniCard(
                                    label = if (isSub) "周期天数" else "目标日均",
                                    value = if (isSub) "${item.cycleDays} 天" else "${FormatUtils.formatYuan(metrics.targetDailyCostCents)}/天",
                                    modifier = Modifier.weight(1f)
                                )
                                MetricMiniCard(
                                    label = "使用与次均",
                                    value = metrics.costPerUseCents?.let { "${item.usageCount}次 · ${FormatUtils.formatYuan(it)}" } ?: "暂未记次",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Progress + Verdict Card
                        if (!inactive) item {
                            TuanJiCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(if (isSub) "本周期已过进度" else "目标服役达成度", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        "${(metrics.progressRatio * 100).toInt().coerceAtMost(100)}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                TuanJiProgressBar(
                                    progress = { metrics.progressRatio.coerceIn(0f, 1f) },
                                    height = 7.dp
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(metrics.valueVerdict, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        // Detailed Fields
                        item {
                            TuanJiCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    if (isSub && item.accountLabel.isNotBlank()) {
                                        DetailInfoRow("订阅账号", item.accountLabel)
                                    }
                                    DetailInfoRow("分类标签", item.categoryLabel)
                                    DetailInfoRow(if (isSub) "开始订阅日" else "购入日期", FormatUtils.formatFullDate(item.purchaseDateMillis))
                                    DetailInfoRow("原价", FormatUtils.formatYuan(item.purchasePriceCents))
                                    if (item.extraCostCents > 0L) {
                                        DetailInfoRow("附加/维护费", FormatUtils.formatYuan(item.extraCostCents))
                                    }
                                    if (item.resaleValueCents > 0L) {
                                        DetailInfoRow("二手回血/残值", FormatUtils.formatYuan(item.resaleValueCents))
                                    }
                                    if (item.note.isNotBlank()) {
                                        HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.6f))
                                        Text(item.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    val tonalBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (design.isDark) 0.78f else 0.68f)
                    val tonalBorder = if (design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER) {
                        BorderStroke(0.9.dp, ext.cardBorder)
                    } else null
                    if (isSub && item.status == AmortizationStatus.ACTIVE && onCreateRecurringFromSubscription != null) {
                        Button(
                            onClick = { onCreateRecurringFromSubscription() },
                            enabled = !recurringRuleCreated,
                            shape = RoundedCornerShape(design.buttonCorner),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tonalBg,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = tonalBorder,
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(
                                if (recurringRuleCreated) "已加入周期账单" else "添加到周期账单",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onIncrementUsage,
                            shape = RoundedCornerShape(design.buttonCorner),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tonalBg,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = tonalBorder,
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1.1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("使用 +1 (${item.usageCount})", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp))
                        }
                        Button(
                            onClick = onEdit,
                            shape = RoundedCornerShape(design.buttonCorner),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("编辑", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp))
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        TuanJiConfirmDialog(
            title = "删除「${item.name}」？",
            message = "删除后不可恢复，确认移除这条记录吗？",
            onConfirm = {
                onDelete()
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

/**
 * 第 2 层：资产趋势与账本对账参考全屏页（柱线组合图 + 同期流水对账参考 + 历史期次管理）
 */
@Composable
fun AssetTrendAndReconDialog(
    state: TuanJiUiState,
    initialPeriodId: Long?,
    hideAmounts: Boolean,
    onDismiss: () -> Unit,
    onSelectPeriod: (Long) -> Unit,
    onNewPeriod: () -> Unit,
    onEditPeriod: (SnapshotPeriodWithEntries) -> Unit,
    onDeletePeriod: (AssetSnapshotPeriodEntity) -> Unit,
    loadEntitiesBetween: suspend (Long, Long) -> List<TransactionEntity>
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current

    var selectedPeriodId by remember(initialPeriodId, state.snapshotPeriods) {
        mutableStateOf(initialPeriodId ?: state.snapshotPeriods.firstOrNull()?.period?.id)
    }
    var pendingDeletePeriod by remember { mutableStateOf<AssetSnapshotPeriodEntity?>(null) }

    val selectedIdx = state.snapshotPeriods.indexOfFirst { it.period.id == selectedPeriodId }.coerceAtLeast(0)
    val selectedPeriod = state.snapshotPeriods.getOrNull(selectedIdx)
    val previousPeriod = state.snapshotPeriods.getOrNull(selectedIdx + 1)

    val txsBetween by produceState<List<TransactionEntity>>(
        initialValue = emptyList(),
        previousPeriod?.period?.id,
        selectedPeriod?.period?.id
    ) {
        value = if (previousPeriod != null && selectedPeriod != null) {
            loadEntitiesBetween(previousPeriod.period.recordedAtMillis + 1L, selectedPeriod.period.recordedAtMillis)
        } else emptyList()
    }
    val recon = remember(selectedPeriod, previousPeriod, txsBetween) {
        if (selectedPeriod != null) AssetSnapshotEngine.computeReconciliation(selectedPeriod, previousPeriod, txsBetween) else null
    }

    fun maskOrFormat(cents: Long, showPlus: Boolean = false): String =
        if (hideAmounts) "¥****" else FormatUtils.formatYuan(cents, showPlus = showPlus)

    // Chronological order (oldest -> newest) for left-to-right trend chart
    val chartPoints = remember(state.snapshotPeriods) {
        state.snapshotPeriods.take(10).reversed().map { sp ->
            val v = AssetSnapshotEngine.evaluatePeriod(sp.entries)
            Triple(sp, v.totalAssetsCents, v.totalLiabilitiesCents to v.netWorthCents)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .tuanJiBackdrop(design, MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
                Text("资产趋势与对账", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onNewPeriod, enabled = !hideAmounts) {
                    Icon(Icons.Rounded.Add, contentDescription = "记一期")
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Combined Bar + Line Chart Card
                item {
                    TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("资产 / 负债 / 净资产变化", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        if (hideAmounts) {
                            Text("金额已隐藏", style = MaterialTheme.typography.bodyMedium)
                        } else if (chartPoints.isEmpty()) {
                            Text("暂无盘点期次", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val assetsColor = ext.incomeColor
                            val debtColor = ext.expenseColor
                            val netColor = MaterialTheme.colorScheme.primary
                            val pointOutline = MaterialTheme.colorScheme.surface
                            val gridColor = ext.cardBorder.copy(alpha = 0.55f)

                            val maxVal = chartPoints.maxOf { (_, assets, pair) ->
                                maxOf(assets, pair.first, pair.second)
                            }.coerceAtLeast(100L).toFloat()

                            val minVal = chartPoints.minOf { it.third.second }.coerceAtMost(0L).toFloat()
                            val description = chartPoints.joinToString("。") { (sp, assets, pair) ->
                                "${sp.period.title}，资产${maskOrFormat(assets)}，负债${maskOrFormat(pair.first)}，净资产${maskOrFormat(pair.second)}"
                            }
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = description }
                                    .height(185.dp)
                            ) {
                                val topPad = 14.dp.toPx()
                                val bottomPad = 14.dp.toPx()
                                val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                                val count = chartPoints.size
                                val slotW = size.width / count.coerceAtLeast(1)
                                val barW = (slotW * 0.22f).coerceIn(6.dp.toPx(), 18.dp.toPx())

                                // Horizontal grid lines
                                for (g in 0..3) {
                                    val y = topPad + chartH * (g / 3f)
                                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                                }

                                val unit = chartH / (maxVal - minVal)
                                val baseY = topPad + maxVal * unit
                                drawLine(netColor, Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1.dp.toPx())
                                val linePath = Path()
                                val dots = mutableListOf<Offset>()

                                chartPoints.forEachIndexed { idx, (_, assets, pair) ->
                                    val (debt, net) = pair
                                    val centerX = slotW * idx + slotW / 2f

                                    // Asset bar
                                    val aH = assets.coerceAtLeast(0L) * unit
                                    drawRoundRect(
                                        color = assetsColor,
                                        topLeft = Offset(centerX - barW - 2.dp.toPx(), baseY - aH),
                                        size = Size(barW, aH),
                                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                    )
                                    // Debt bar
                                    val dH = debt.coerceAtLeast(0L) * unit
                                    if (dH > 0f) {
                                        drawRoundRect(
                                            color = debtColor,
                                            topLeft = Offset(centerX + 2.dp.toPx(), baseY - dH),
                                            size = Size(barW, dH),
                                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                        )
                                    }

                                    // Net worth polyline point
                                    val netY = baseY - net * unit
                                    val pt = Offset(centerX, netY)
                                    dots.add(pt)
                                    if (idx == 0) linePath.moveTo(pt.x, pt.y) else linePath.lineTo(pt.x, pt.y)
                                }

                                if (dots.size >= 2) {
                                    drawPath(
                                        path = linePath,
                                        color = netColor,
                                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                                    )
                                }
                                dots.forEach { pt ->
                                    drawCircle(color = pointOutline, radius = 5.dp.toPx(), center = pt)
                                    drawCircle(color = netColor, radius = 3.5.dp.toPx(), center = pt)
                                }
                            }

                            // X-Axis Labels
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceAround
                            ) {
                                val stride = if (LocalDensity.current.fontScale >= 1.5f) 2 else 4
                                chartPoints.filterIndexed { index, _ ->
                                    index == 0 || index == chartPoints.lastIndex ||
                                        (chartPoints.size <= stride) || (stride == 4 && index == chartPoints.size / 2)
                                }.forEach { (sp, _, _) ->
                                    Text(
                                        FormatUtils.formatShortDate(sp.period.recordedAtMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sp.period.id == selectedPeriodId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            // Legend
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LegendDot(assetsColor, "总资产")
                                Spacer(Modifier.width(16.dp))
                                LegendDot(debtColor, "总负债")
                                Spacer(Modifier.width(16.dp))
                                LegendDot(netColor, "净资产")
                            }
                        }
                    }
                }

                // Period Picker Chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.snapshotPeriods, key = { it.period.id }) { p ->
                            TuanJiFilterChip(
                                selected = p.period.id == selectedPeriod?.period?.id,
                                onClick = {
                                    selectedPeriodId = p.period.id
                                    onSelectPeriod(p.period.id)
                                },
                                label = { Text(p.period.title, maxLines = 1, softWrap = false, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp)) }
                            )
                        }
                    }
                }

                // Reconciliation Card (now lives cleanly on Layer 2!)
                if (recon != null) {
                    item {
                        TuanJiCard(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            contentPadding = PaddingValues(15.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("账本流水对账参考（对比「${recon.previousPeriodTitle}」）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                DetailInfoRow("实际净资产变化", maskOrFormat(recon.actualNetWorthDeltaCents, showPlus = true))
                                DetailInfoRow("同期账本净流", maskOrFormat(recon.bookNetCashflowCents, showPlus = true))
                                DetailInfoRow("对账差额", maskOrFormat(recon.unexplainedDiffCents, showPlus = true), highlight = true)
                                Text(
                                    "差额多来自理财涨跌、未记零散开支或跨期入账，仅供参考无需强行平账。",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // All Snapshot Periods List (tap to view/edit/delete)
                item {
                    TuanJiCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("全部盘点期次 (${state.snapshotPeriods.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        state.snapshotPeriods.forEachIndexed { idx, sp ->
                            val v = AssetSnapshotEngine.evaluatePeriod(sp.entries)
                            if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.6f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedPeriodId = sp.period.id
                                        onSelectPeriod(sp.period.id)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        sp.period.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (sp.period.id == selectedPeriodId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "${FormatUtils.formatFullDate(sp.period.recordedAtMillis)} · ${v.activeAccountCount} 活跃账户",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    maskOrFormat(v.netWorthCents),
                                    style = design.amountRowStyle,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(onClick = { onEditPeriod(sp) }, enabled = !hideAmounts, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "编辑", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { pendingDeletePeriod = sp.period }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeletePeriod?.let { p ->
        TuanJiConfirmDialog(
            title = "删除这期盘点？",
            message = "删除「${p.title}」将移除本期全部账户快照，确认删除吗？",
            onConfirm = { onDeletePeriod(p) },
            onDismiss = { pendingDeletePeriod = null }
        )
    }
}

@Composable
private fun DetailInfoRow(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp))
        Text(
            financialAmount(value),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun MetricMiniCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(financialAmount(value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 16.sp))
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun BillAttachment(path: String, contentDescription: String, modifier: Modifier) {
    var preview by remember(path) { mutableStateOf(false) }
    LocalAttachmentImage(
        path = path,
        contentDescription = contentDescription,
        modifier = modifier.clickable(role = Role.Button, onClickLabel = "放大图片") { preview = true }
    )
    if (preview) AttachmentPreview(path = path, onClose = { preview = false })
}

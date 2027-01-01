package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ui.theme.categoryColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.horizontalScroll
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.statusBarsPadding
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.SettingsRow
import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ai.AiProgressPhase
import com.tuanji.bookkeeping.ai.AiSessionTaskState
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.ai.sampleLabel
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import com.tuanji.bookkeeping.ui.theme.TuanJiFilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.ai.AiAnalysisPayload
import com.tuanji.bookkeeping.domain.AiAssetDraft
import com.tuanji.bookkeeping.ai.AiHarnessCandidateItem
import com.tuanji.bookkeeping.domain.AiSnapshotDraft
import com.tuanji.bookkeeping.domain.SnapshotAction
import com.tuanji.bookkeeping.ai.LocalInsights
import com.tuanji.bookkeeping.ai.WeekdaySpend
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiSessionUsageSummary
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.ai.AiUsageParser
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiChatSessionEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.AdaptiveTwoPane
import com.tuanji.bookkeeping.ui.components.LocalAttachmentImage
import com.tuanji.bookkeeping.ui.components.createTempCameraUri
import androidx.compose.ui.draw.rotate
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiDateSelectorRow
import com.tuanji.bookkeeping.ui.theme.TuanJiProgressBar
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import kotlinx.serialization.json.Json

@Composable
internal fun AiProgressBubble(
    task: AiSessionTaskState
) {
    val design = LocalTuanJiDesign.current
    var elapsedSec by remember(task.taskId) {
        mutableLongStateOf(((System.currentTimeMillis() - task.startedAtMillis) / 1000L).coerceAtLeast(0L))
    }
    LaunchedEffect(task.taskId) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - task.startedAtMillis) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    val tail = design.chatBubbleTailCorner
    val bubbleShape = RoundedCornerShape(
        topStart = design.cardCorner,
        topEnd = design.cardCorner,
        bottomStart = tail,
        bottomEnd = design.cardCorner
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = bubbleShape,
            border = BorderStroke(design.cardBorderWidth, design.chatDraftCardBorder),
            modifier = Modifier
                .padding(end = 20.dp)
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (task.streamingText.isNotBlank()) {
                    Text(
                        text = task.streamingText,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                        textAlign = TextAlign.Start
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.6.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (elapsedSec >= 1L) "正在生成… · ${elapsedSec}s" else "正在生成…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = task.statusText.ifBlank { "正在思考…" },
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                            textAlign = TextAlign.Start,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (elapsedSec >= 1L) {
                            Text(
                                text = "${elapsedSec}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val subHint = when {
                        task.detailText.isNotBlank() -> task.detailText
                        task.phase != AiProgressPhase.COMMITTING && elapsedSec >= 2L ->
                            "切屏或切换对话后仍会在后台自动完成"
                        else -> ""
                    }
                    if (subHint.isNotBlank()) {
                        Text(
                            text = subHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatMessageBubble(
    message: AiChatMessageEntity,
    categories: List<CategoryEntity> = emptyList(),
    defaultLedgerName: String = "日常账本",
    activeMemoryUndoTokens: Set<String> = emptySet(),
    isThinkingPlaceholder: Boolean = false,
    onConfirmDraft: (AiTransactionDraft) -> Unit,
    onConfirmAllDrafts: () -> Unit,
    onUndoDraft: (AiTransactionDraft) -> Unit,
    onEditDraft: (AiTransactionDraft) -> Unit,
    onCancelDrafts: () -> Unit = {},
    amortizationItems: List<AmortizationItemEntity> = emptyList(),
    onSnapshotAction: (List<AiSnapshotDraft>, SnapshotAction) -> Unit = { _, _ -> },
    onConfirmAssetDraft: (AiAssetDraft) -> Unit = {},
    onCancelAssetDraft: (AiAssetDraft) -> Unit = {},
    onUndoAssetDraft: (AiAssetDraft) -> Unit = {},
    loadBills: (suspend (BillLookup) -> List<TransactionEntity>)? = null,
    onViewBill: ((Long) -> Unit)? = null,
    onOpenHabits: (() -> Unit)? = null,
    onClearFilters: (() -> Unit)? = null,
    onUndoMemoryAction: (AiChatMessageEntity, String) -> Unit = { _, _ -> },
    onUndoHarnessOperation: (AiChatMessageEntity, String, Boolean) -> Unit = { _, _, _ -> },
    onOpenHarnessSettings: () -> Unit = {},
    onAppAction: (AiChatMessageEntity) -> Unit = {},
    onConfirmHarnessCandidate: (AiHarnessCandidateItem) -> Unit = {}
) {
    val isUser = message.role == ChatRole.USER
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    val textMeta = remember(message.payloadType, message.payloadJson, isUser) {
        if (!isUser && message.payloadType == ChatPayloadType.TEXT && !message.payloadJson.isNullOrBlank()) {
            AiMessageCodec.decodeTextMeta(message.payloadJson)
        } else null
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        val payload = remember(message.payloadType, message.payloadJson, isUser) {
            if (!isUser && message.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS) {
                AiDraftPayloadCodec.decode(message.payloadJson)
            } else null
        }
        val hasDraftCard = !payload?.drafts.isNullOrEmpty()
        val assetDraft = payload?.assetDraft
        val bubbleUsage = textMeta?.usage ?: payload?.usage
        val harness = textMeta?.harnessReceipt
        // 当 AI 回复主要是入账卡片时，不额外堆叠重复的文字气泡（只有用户消息、分析报告或纯文字才展示气泡）
        val report = remember(message.payloadType, message.payloadJson) {
            if (message.payloadType == ChatPayloadType.ANALYSIS_REPORT && !message.payloadJson.isNullOrBlank()) {
                AiMessageCodec.decodeAnalysis(message.payloadJson)
            } else null
        }
        if (isUser || (!hasDraftCard && payload?.snapshots.isNullOrEmpty() && assetDraft == null && report?.lookup == null) || !message.imagePath.isNullOrBlank()) {
            val tail = design.chatBubbleTailCorner
            val bubbleShape = RoundedCornerShape(
                topStart = design.cardCorner,
                topEnd = design.cardCorner,
                bottomStart = if (isUser) design.cardCorner else tail,
                bottomEnd = if (isUser) tail else design.cardCorner
            )
            val userFg = design.chatUserBubbleInk
            val userBorder = design.chatUserBubbleBorder?.let {
                BorderStroke(design.cardBorderWidth, it)
            }

            val userGradientEnd = if (isUser) design.chatUserBubbleGradientEnd else null
            val userBg = design.chatUserBubbleBg
            val hasImage = !message.imagePath.isNullOrBlank()
            val hasCaption = message.content.isNotBlank() &&
                !(isUser && hasImage && message.content == "上传了一张票据截图")
            val fill = if (userGradientEnd != null) Modifier.background(
                Brush.linearGradient(listOf(userBg, userGradientEnd))
            ) else Modifier
            val wideText = message.content.contains('\n') || message.content.contains('\t') || message.content.length >= 72
            Surface(
                color = if (isUser) userBg else MaterialTheme.colorScheme.surface,
                contentColor = if (isUser) userFg else MaterialTheme.colorScheme.onSurface,
                shape = bubbleShape,
                border = if (isUser) userBorder else BorderStroke(design.cardBorderWidth, design.chatDraftCardBorder),
                modifier = if (wideText) Modifier.fillMaxWidth() else Modifier
                    .padding(start = if (isUser) 20.dp else 0.dp, end = if (isUser) 0.dp else 20.dp)
                    .widthIn(max = 520.dp)
            ) {
                Column(
                    modifier = fill.padding(
                        horizontal = if (hasCaption) 14.dp else 5.dp,
                        vertical = if (hasCaption) 10.dp else 5.dp
                    ),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (hasImage) {
                        var showImage by remember(message.imagePath) { mutableStateOf(false) }
                        if (showImage) AttachmentPreview(path = message.imagePath) { showImage = false }
                        LocalAttachmentImage(
                            path = message.imagePath.orEmpty(),
                            contentDescription = "票据图片",
                            modifier = Modifier.width(196.dp).height(148.dp).clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                .clickable(onClickLabel = "放大图片") { showImage = true }
                        )
                        if (hasCaption) Spacer(Modifier.height(6.dp))
                    }
                    if (hasCaption) {
                        if (isThinkingPlaceholder) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    message.content,
                                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                                    textAlign = TextAlign.Start
                                )
                            }
                        } else {
                            Text(
                                message.content, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                                modifier = if (isUser && '\t' in message.content)
                                    Modifier.horizontalScroll(rememberScrollState()) else Modifier,
                                textAlign = TextAlign.Start
                            )
                        }
                    }
                    val memAction = textMeta?.memoryAction
                    if (!isUser && memAction != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                modifier = Modifier.weight(1f),
                                text = if (memAction.undone) "已撤销本次习惯变更" else "仅保存在本机",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val token = memAction.undoToken
                            if (!memAction.undone && token != null && token in activeMemoryUndoTokens) {
                                TuanJiActionPill(
                                    text = "撤销",
                                    onClick = { onUndoMemoryAction(message, token) },
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    leadingIcon = Icons.AutoMirrored.Rounded.Undo,
                                    leadingIconDescription = "撤销本次习惯变更",
                                    iconSize = 13.dp,
                                    horizontalPadding = 10.dp,
                                    verticalPadding = 5.dp
                                )
                            }
                        }
                    }
                    if (!isUser) textMeta?.appAction?.let { action ->
                        val name = com.tuanji.bookkeeping.ai.AiAppTool.pages[action.value]?.first
                        if (action.previous != null || (action.action == "OPEN" && name != null)) {
                            androidx.compose.material3.TextButton(onClick = { onAppAction(message) }) {
                                Text(if (action.previous != null) "撤销本次调整" else "打开$name")
                            }
                        }
                    }
                    if (!isUser && harness != null) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(design.chipCorner),
                            border = BorderStroke(design.cardBorderWidth, design.chatDraftCardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = harness.scopeLabel.ifBlank { "整本整理回执" },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val statusLabel = when {
                                        harness.undone -> "已撤销"
                                        harness.status == "SUCCEEDED" -> "已完成 · ${harness.affectedCount}笔"
                                        harness.status == "REQUIRES_CONFIRMATION" -> "待确认"
                                        harness.status == "AMBIGUOUS" -> "待澄清 · ${harness.affectedCount}笔"
                                        harness.status == "UNAUTHORIZED" -> "未授权"
                                        else -> "未执行"
                                    }
                                    TuanJiTag(
                                        text = statusLabel,
                                        containerColor = if (harness.status == "SUCCEEDED" && !harness.undone) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        contentColor = if (harness.status == "SUCCEEDED" && !harness.undone) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                if (harness.changes.isNotEmpty()) {
                                    harness.changes.forEach { change ->
                                        Text(
                                            text = "• ${change.summary.ifBlank { change.entityId }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (harness.affectedCount > harness.changes.size) {
                                        Text(
                                            text = "等共 ${harness.affectedCount} 笔账单已更新",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (harness.conflicts.isNotEmpty()) {
                                    Text(
                                        text = "检测到 ${harness.conflicts.size} 笔冲突（已保留你的最新修改）：",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    harness.conflicts.take(3).forEach { conflict ->
                                        Text(
                                            text = "• ${conflict.reason}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                                if (harness.undoSummary.isNotBlank()) {
                                    Text(
                                        text = harness.undoSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val token = harness.undoToken
                                    if (harness.status == "UNAUTHORIZED") {
                                        TuanJiActionPill(
                                            text = "去开启授权",
                                            onClick = onOpenHarnessSettings,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                            contentColor = MaterialTheme.colorScheme.primary,
                                            horizontalPadding = 12.dp,
                                            verticalPadding = 6.dp
                                        )
                                    }
                                    if (!harness.undone && token != null && harness.partialUndoAvailableCount > 0) {
                                        TuanJiActionPill(
                                            text = "仅撤销未改动的其余 ${harness.partialUndoAvailableCount} 笔",
                                            onClick = { onUndoHarnessOperation(message, token, true) },
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                            contentColor = MaterialTheme.colorScheme.primary,
                                            leadingIcon = Icons.AutoMirrored.Rounded.Undo,
                                            leadingIconDescription = "仅撤销未改动项",
                                            iconSize = 13.dp,
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp
                                        )
                                    } else if (!harness.undone && token != null && harness.status == "SUCCEEDED") {
                                        TuanJiActionPill(
                                            text = "撤销本次操作",
                                            onClick = { onUndoHarnessOperation(message, token, false) },
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                            contentColor = MaterialTheme.colorScheme.primary,
                                            leadingIcon = Icons.AutoMirrored.Rounded.Undo,
                                            leadingIconDescription = "整批撤销本次操作",
                                            iconSize = 13.dp,
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!isUser && !hasDraftCard && bubbleUsage != null) AiUsageFooterRow(bubbleUsage)

        if (!isUser && harness?.candidateRows?.isNotEmpty() == true) {
            HarnessCandidateCard(
                rows = harness.candidateRows,
                onConfirm = onConfirmHarnessCandidate
            )
        }
        }

        if (hasDraftCard) {
            val drafts = payload?.drafts.orEmpty()
            if (drafts.isNotEmpty()) {
                if (!isUser && !message.imagePath.isNullOrBlank()) Spacer(Modifier.height(8.dp))
                if (drafts.any { !it.saved && !it.cancelled } && !payload?.reviewReason.isNullOrBlank()) {
                    Text(payload.reviewReason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                AiMergedDraftCard(
                    drafts = drafts,
                    categories = categories,
                    defaultLedgerName = defaultLedgerName,
                    usage = payload?.usage,
                    onOpenHabits = onOpenHabits,
                    onConfirmDraft = onConfirmDraft,
                    onConfirmAllDrafts = onConfirmAllDrafts,
                    onUndoDraft = onUndoDraft,
                    onEditDraft = onEditDraft,
                    onCancelDrafts = onCancelDrafts
                )
            }
        }

        payload?.snapshots?.takeIf { it.isNotEmpty() }?.let { rows ->
            SnapshotDraftCard(rows, onSnapshotAction)
        }
        if (assetDraft != null) {
            AiAssetDraftCard(
                draft = assetDraft,
                onConfirm = { onConfirmAssetDraft(assetDraft) },
                onCancel = { onCancelAssetDraft(assetDraft) },
                onUndo = { onUndoAssetDraft(assetDraft) }
            )
        }

        if (report != null) {
            val reset = onClearFilters.takeIf { report.reset != null }
            if (report.lookup != null) BillLookupCard(report, categories, reset, onViewBill, amortizationItems, loadBills)
            else AiAnalysisReportCard(report, categories, reset, onViewBill, loadBills)
        }
    }
}

/** 多条候选流水用可读行展示，用户单选后再继续原操作，避免模型或本地解析擅自改错。 */
@Composable
private fun HarnessCandidateCard(
    rows: List<AiHarnessCandidateItem>,
    onConfirm: (AiHarnessCandidateItem) -> Unit
) {
    var selectedId by remember(rows) { mutableStateOf<String?>(null) }
    val selected = rows.firstOrNull { it.stableId == selectedId }
    val ext = LocalTuanJiColors.current
    TuanJiCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp)
    ) {
        Text("请选择要继续操作的流水", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "命中 ${rows.size} 笔。选中后会把这一笔交回智记继续处理，不会自动修改其他记录。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                val title = row.merchant.ifBlank { row.categoryName.ifBlank { "未填商户" } }
                val detail = buildList {
                    add(row.occurredDate)
                    if (row.categoryName.isNotBlank()) add(row.categoryName)
                    if (row.note.isNotBlank()) add("备注：${row.note}")
                    if (row.isOffset) add("冲减")
                    if (row.isEventChild) add("活动子单")
                }.joinToString(" · ")
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = row.stableId == selectedId,
                            onClick = { selectedId = row.stableId },
                            role = Role.RadioButton
                        ),
                    shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner),
                    color = if (row.stableId == selectedId) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                    } else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        LocalTuanJiDesign.current.cardBorderWidth,
                        if (row.stableId == selectedId) MaterialTheme.colorScheme.primary
                        else ext.cardBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = row.stableId == selectedId, onClick = null)
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(
                                    FormatUtils.formatYuan(row.amountCents),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
        Button(
            onClick = { selected?.let(onConfirm) },
            enabled = selected != null,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)
        ) { Text("确认选择并继续") }
    }
}

@Composable
private fun SnapshotDraftCard(rows: List<AiSnapshotDraft>, act: (List<AiSnapshotDraft>, SnapshotAction) -> Unit) {
    val (pending, saved) = rows.partition { it.periodId == null }
    TuanJiCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Text("资产盘点 · ${rows.size} 期", style = MaterialTheme.typography.titleMedium)
        rows.forEach { row ->
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(row.day + if (row.periodId == null) " · 待确认" else " · 已记入",
                    style = MaterialTheme.typography.titleSmall)
                row.entries.forEach { (name, amount) ->
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        val account = row.accountNames[name] ?: name
                        val label = buildString {
                            append(account)
                            if (name in row.liabilities) append(" · 负债")
                            if (name in row.inherited) append("（沿用）")
                        }
                        Text(label, Modifier.weight(1f))
                        Text(financialAmount(FormatUtils.formatYuan(amount)))
                    }
                }
                val total = row.entries.values.sum()
                Text(financialAmount("合计 ${FormatUtils.formatYuan(total)}"),
                    modifier = Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
                if (row.liabilities.isNotEmpty()) {
                    val net = total - 2 * row.liabilities.sumOf { row.entries.getValue(it) }
                    Text(financialAmount("扣除负债后，净资产 ${FormatUtils.formatYuan(net)}"),
                        style = MaterialTheme.typography.bodyMedium)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (row.periodId == null) {
                        TextButton(onClick = { act(listOf(row), SnapshotAction.CANCEL) }) { Text("取消") }
                        TextButton(onClick = { act(listOf(row), SnapshotAction.CONFIRM) }) { Text("确认本期") }
                    } else {
                        TextButton(onClick = { act(listOf(row), SnapshotAction.UNDO) }) { Text("撤销本期") }
                    }
                }
            }
        }
        if (pending.size > 1) TextButton(modifier = Modifier.fillMaxWidth(),
            onClick = { act(pending, SnapshotAction.CONFIRM) }) { Text("确认全部 ${pending.size} 期") }
        if (saved.size > 1) TextButton(modifier = Modifier.fillMaxWidth(),
            onClick = { act(saved, SnapshotAction.UNDO) }) { Text("撤销已记入的 ${saved.size} 期") }
    }
}

@Composable
internal fun AiMergedDraftCard(
    drafts: List<AiTransactionDraft>,
    categories: List<CategoryEntity>,
    defaultLedgerName: String,
    usage: AiUsageMetrics?,
    onConfirmDraft: (AiTransactionDraft) -> Unit,
    onConfirmAllDrafts: () -> Unit,
    onUndoDraft: (AiTransactionDraft) -> Unit,
    onEditDraft: (AiTransactionDraft) -> Unit,
    onCancelDrafts: () -> Unit = {},
    onOpenHabits: (() -> Unit)? = null
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    val catByName = remember(categories) { categories.associateBy { it.rootType to it.name } }

    val editable = drafts.filterNot { it.cancelled }
    val allSaved = editable.isNotEmpty() && editable.all { it.saved }
    var choosing by remember(drafts) { mutableStateOf(false) }
    fun edit() {
        if (editable.size == 1) onEditDraft(editable.single()) else choosing = true
    }
    if (choosing) {
        TuanJiAlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("选择要编辑的账单") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(drafts.withIndex().filterNot { it.value.cancelled }, key = { it.value.draftId }) { (index, entry) ->
                        SubPickerRow(
                            title = "第${index + 1}笔 · ${entry.merchant.ifBlank { "未填商户" }}",
                            subtitle = listOf(
                                if (entry.saved) "已入账" else "待确认",
                                entry.rootType.label,
                                entry.categoryName.ifBlank { "待分类" },
                                FormatUtils.formatYuan(FormatUtils.yuanDoubleToCents(entry.amountYuan)),
                                entry.occurredDate
                            ).joinToString(" · "),
                            selected = false
                        ) { choosing = false; onEditDraft(entry) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("取消") } }
        )
    }
    val allCancelled = drafts.all { it.cancelled }
    val unsavedDrafts = drafts.filter { !it.saved && !it.cancelled }
    val savedDrafts = editable.filter { it.saved && it.savedTransactionId != null }
    val ledgerLabel = drafts.firstOrNull()?.ledgerNames?.firstOrNull()?.takeIf { it.isNotBlank() } ?: defaultLedgerName

    TuanJiCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        contentPadding = PaddingValues(14.dp)
    ) {
        // 卡片头：四套主题独立入账抬头 + 右上角状态印章/胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = ledgerLabel,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = design.chatDraftTitleColor
            )

            when {
                allSaved -> {
                    if (design.useSealStampSavedBadge) {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = ext.sealRed.copy(alpha = 0.08f),
                            border = BorderStroke(design.cardBorderWidth, ext.sealRed)
                        ) {
                            Text(
                                "已入账",
                                color = ext.sealRed,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        TuanJiTag("已入账", ext.incomeColor.copy(alpha = 0.14f), ext.incomeColor, compact = true)
                    }
                }
                allCancelled -> {
                    Text(
                        "已取消",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> {
                    TuanJiTag(
                        if (unsavedDrafts.size == 1) "待确认" else "待确认 ${unsavedDrafts.size} 笔",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                        compact = true
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 逐笔流水行：34dp 立体分类图标 + 商户/品名 + 二级分类·支付账户 + 金融排版金额（点击单笔即可编辑）
        drafts.forEachIndexed { idx, draft ->
            if (idx > 0) {
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = ext.cardBorder.copy(alpha = 0.55f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            val matchedCat = catByName[draft.rootType to draft.categoryName]
            val cents = FormatUtils.yuanDoubleToCents(draft.amountYuan)
            val amountColor = when (draft.rootType) {
                RootType.EXPENSE -> ext.expenseColor
                RootType.INCOME -> ext.incomeColor
                RootType.EXCLUDED -> ext.excludedColor
            }
            val signedAmount = when (draft.rootType) {
                RootType.EXPENSE -> "-${FormatUtils.formatYuan(cents)}"
                RootType.INCOME -> "+${FormatUtils.formatYuan(cents)}"
                RootType.EXCLUDED -> FormatUtils.formatYuan(cents)
            }
            val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f || signedAmount.length > 10
            val amount: @Composable () -> Unit = {
                Text(
                    text = financialAmount(signedAmount), style = design.amountRowStyle,
                    color = if (draft.cancelled) MaterialTheme.colorScheme.onSurfaceVariant else amountColor,
                    maxLines = 1, softWrap = false,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 18.sp)
                )
            }
            val title = draft.merchant.ifBlank { "未填商户" }
            val subParts = buildList {
                if (drafts.size > 1) add("第${idx + 1}笔")
                if (draft.cancelled) add("已取消")
                else if (!draft.saved && draft.bookingIssue.isNotBlank()) add(draft.bookingIssue)
                else if (!allSaved && !allCancelled) add(if (draft.saved) "已入账" else "待确认")
                add("分类 ${draft.categoryName.ifBlank { "待分类" }}")
                if (draft.platformName.isNotBlank()) add("平台 ${draft.platformName}")
                if (draft.paymentAccountName.isNotBlank()) add("账户 ${draft.paymentAccountName}")
                if (draft.personName.isNotBlank()) add(draft.personName)
                if (draft.occurredDate.isNotBlank()) {
                    add(0, (draft.occurredDate + " " + draft.occurredTime).trimEnd())
                }
            }.joinToString(" · ")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                    .heightIn(min = 48.dp)
                    .clickable(enabled = !draft.cancelled, onClickLabel = "编辑第${idx + 1}笔") { onEditDraft(draft) }
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CartoonIconBadge(
                    iconKey = matchedCat?.iconKey ?: "pending_help",
                    colorHex = matchedCat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(),
                    size = 36.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (draft.cancelled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subParts.isNotBlank()) {
                        Text(
                            text = subParts,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (draft.note.isNotBlank() && draft.note != title) {
                        Text(
                            text = draft.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (stacked) amount()
                }
                if (!stacked) amount()
                if (!draft.saved && !draft.cancelled && (drafts.size > 1 || draft.bookingIssue.isNotBlank())) {
                    TextButton(onClick = { onConfirmDraft(draft) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (draft.bookingIssue == "入账失败") "重试" else "确认")
                    }
                }
                if (drafts.size > 1 && draft.saved && draft.savedTransactionId != null && !draft.cancelled) {
                    IconButton(onClick = { onUndoDraft(draft) }) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, "撤销第${idx + 1}笔", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (onOpenHabits != null && editable.any { it.memoryBasis.isNotEmpty() }) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("按你的习惯", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                drafts.forEachIndexed { index, item ->
                    if (!item.cancelled && item.memoryBasis.isNotEmpty()) {
                        if (drafts.size > 1) Text("第${index + 1}笔 · ${item.merchant.ifBlank { item.categoryName }}",
                            style = MaterialTheme.typography.labelMedium)
                        item.memoryBasis.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                TuanJiActionPill("记账习惯", onOpenHabits, MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }

        // 底部统一操作栏
        if (!allCancelled) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (unsavedDrafts.isNotEmpty()) {
                    OutlinedButton(
                        onClick = ::edit,
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("修改", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            if (unsavedDrafts.size > 1) onConfirmAllDrafts()
                            else onConfirmDraft(unsavedDrafts.first())
                        },
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(
                            if (unsavedDrafts.size > 1) Icons.Rounded.DoneAll else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (unsavedDrafts.size > 1) "全部入账 (${unsavedDrafts.size})" else "确认入账",
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    TextButton(
                        onClick = onCancelDrafts,
                        modifier = Modifier.align(Alignment.CenterVertically).heightIn(min = 48.dp)
                    ) {
                        Text("取消草稿", maxLines = 1, softWrap = false)
                    }
                } else {
                    if (savedDrafts.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { savedDrafts.forEach(onUndoDraft) },
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (savedDrafts.size > 1) "撤销全部" else "撤销", maxLines = 1, softWrap = false,
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp))
                        }
                    }
                    Button(
                        onClick = ::edit,
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.weight(1.15f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("编辑", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        usage?.let { u ->
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.45f))
            Spacer(Modifier.height(6.dp))
            AiUsageFooterRow(u)
        }
    }
}

@Composable
internal fun BillLookupCard(
    report: AiAnalysisPayload,
    categories: List<CategoryEntity>,
    onClearFilters: (() -> Unit)? = null,
    onViewBill: ((Long) -> Unit)? = null,
    amortizationItems: List<AmortizationItemEntity> = emptyList(),
    loadBills: (suspend (BillLookup) -> List<TransactionEntity>)?
) {
    val lookup = report.lookup ?: return
    val assets = remember(lookup, amortizationItems) { lookup.matchingItems(amortizationItems) }
    val metric = report.highlights.firstOrNull() ?: return
    val design = LocalTuanJiDesign.current
    TuanJiCard(modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp), contentPadding = PaddingValues(16.dp)) {
        Text("本机全部账本 · ${report.periodTitle}", style = MaterialTheme.typography.titleSmall)
        if (report.noMatches && assets.isNotEmpty()) {
            Text("未找到相应的消费流水", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(metric.label, style = MaterialTheme.typography.labelMedium)
            Text(financialAmount(metric.value), style = design.amountHeroStyle, fontWeight = FontWeight.Bold,
                maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp, 32.sp))
            Text(metric.subtext, style = MaterialTheme.typography.bodyMedium)
        }
        report.suggestions.forEach {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
        QueryFilters(report.filterLabels, onClearFilters)
        if (lookup.showDetails && !report.noMatches && loadBills != null) {
            var preview by remember(lookup) { mutableStateOf(emptyList<TransactionEntity>()) }
            LaunchedEffect(lookup) {
                runCatchingCancellable { loadBills(lookup) }.onSuccess { rows ->
                    preview = rows.sortedByDescending { it.occurredAtMillis }.take(3)
                }
            }
            preview.forEach { tx ->
                val label = listOf(tx.merchant, tx.note).filter(String::isNotBlank).distinct().joinToString(" · ")
                Text(financialAmount("${FormatUtils.formatFullDate(tx.occurredAtMillis)} · ${FormatUtils.formatYuan(tx.amountCents)}\n$label"),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp))
            }
        }
        if (!report.noMatches) LookupAction("查看流水", report.periodTitle, lookup, categories, loadBills, onViewBill)
        if (assets.isNotEmpty()) {
            Text("物品记录 · 不计入流水合计", style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 10.dp))
            assets.forEach { item ->
                Text(financialAmount("${FormatUtils.formatFullDate(item.purchaseDateMillis)} · ${item.name} · ${FormatUtils.formatYuan(item.purchasePriceCents)}"),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
            }
        }
        PatternRows(report, categories, loadBills, onViewBill)
    }
}

@Composable
private fun QueryFilters(labels: List<String>, onClear: (() -> Unit)?) {
    if (labels.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically) {
        labels.forEach { label ->
            TuanJiTag(label, colors.secondaryContainer, colors.onSecondaryContainer, wrap = true)
        }
        if (onClear != null) TuanJiActionPill("取消筛选", onClear, colors.surface, colors.onSurface,
            border = androidx.compose.foundation.BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, colors.outline))
    }
}

@Composable
private fun PatternRows(
    report: AiAnalysisPayload, categories: List<CategoryEntity>,
    loadBills: (suspend (BillLookup) -> List<TransactionEntity>)?, onViewBill: ((Long) -> Unit)?
) {
    report.patterns.forEach { pattern ->
        Text(pattern.title, style = MaterialTheme.typography.titleSmall)
        Text(pattern.detail, style = MaterialTheme.typography.bodyMedium)
        LookupAction("查看${pattern.title}流水", pattern.title, pattern.filter, categories, loadBills, onViewBill)
    }
}

@Composable
private fun LookupAction(
    label: String, title: String, lookup: BillLookup,
    categories: List<CategoryEntity>, loadBills: (suspend (BillLookup) -> List<TransactionEntity>)?,
    onViewBill: ((Long) -> Unit)?,
    content: (@Composable () -> Unit)? = null
) {
    if (loadBills == null) return
    val design = LocalTuanJiDesign.current
    var showDetails by remember(lookup) { mutableStateOf(false) }
    if (content == null) {
        TuanJiActionPill(label, { showDetails = true }, MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.onPrimary)
    } else {
        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = label) { showDetails = true }
            .padding(vertical = 6.dp)) {
            content()
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (showDetails) {
        var rows by remember(lookup) { mutableStateOf<List<TransactionEntity>?>(null) }
        var error by remember(lookup) { mutableStateOf(false) }
        LaunchedEffect(lookup) {
            runCatchingCancellable { loadBills(lookup) }
                .onSuccess { rows = it }.onFailure { error = true }
        }
        TuanJiAlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text(title) },
            text = {
                val current = rows
                when {
                    error -> Text("读取失败，请重新打开")
                    current == null -> Text("正在读取…")
                    current.isEmpty() -> Text("当前没有匹配的流水")
                    else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        item {
                            Text(financialAmount("当前 ${current.sampleLabel()} · ${FormatUtils.formatYuan(lookup.total(current))}"),
                                fontWeight = FontWeight.Bold)
                        }
                        items(current, key = { it.id }) { tx ->
                            val label = tx.merchant.ifBlank { tx.note.ifBlank {
                                categories.firstOrNull { it.id == tx.categoryId }?.name ?: "待分类"
                            } }
                            val open = if (onViewBill == null) Modifier else Modifier.clickable(
                                role = Role.Button, onClickLabel = "查看账单详情"
                            ) {
                                showDetails = false
                                onViewBill(tx.id)
                            }
                            Column(Modifier.fillMaxWidth().then(open).heightIn(min = 48.dp).padding(vertical = 8.dp)) {
                                Text("${FormatUtils.formatFullDate(tx.occurredAtMillis)} · $label")
                                if ((lookup.purchaseId != null || lookup.showDetails) && tx.note.isNotBlank() && tx.note != label) Text(tx.note)
                                val prefix = if (LedgerMath.isOffset(tx)) "冲减 " else ""
                                Text(financialAmount(prefix + FormatUtils.formatYuan(tx.amountCents)), style = design.amountRowStyle,
                                    maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 18.sp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDetails = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("返回智记") } }
        )
    }
}

@Composable
internal fun AiAnalysisReportCard(
    report: AiAnalysisPayload, categories: List<CategoryEntity>,
    onClearFilters: (() -> Unit)? = null,
    onViewBill: ((Long) -> Unit)? = null,
    loadBills: (suspend (BillLookup) -> List<TransactionEntity>)?
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current

    TuanJiCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Text(
            (if (report.filterLabels.isEmpty()) report.periodTitle else report.periodTitle.substringBefore(" · ")) + " · 收支回顾",
            style = MaterialTheme.typography.titleMedium
        )
        QueryFilters(report.filterLabels, onClearFilters)
        Spacer(Modifier.height(12.dp))

        val valueStyle = design.amountRowStyle.copy(fontWeight = FontWeight.Bold)
        val measure = androidx.compose.ui.text.rememberTextMeasurer()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val half = with(androidx.compose.ui.platform.LocalDensity.current) {
                (constraints.maxWidth - 8.dp.roundToPx()) / 2 - 20.dp.roundToPx()
            }
            val columns = if (maxWidth < 280.dp || report.highlights.any {
                    measure.measure(it.value, valueStyle, softWrap = false).size.width > half
                }) 1 else 2
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (items in report.highlights.chunked(columns)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (item in items) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = RoundedCornerShape(design.chipCorner)
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.label, style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        financialAmount(item.value), style = valueStyle, maxLines = 1,
                                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 17.sp)
                                    )
                                    if (item.subtext.isNotBlank()) {
                                        Text(item.subtext, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        if (report.topCategories.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("支出占比", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            report.topCategories.forEach { slice ->
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        slice.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        financialAmount("${FormatUtils.formatYuan(FormatUtils.yuanDoubleToCents(slice.amountYuan))} (${(slice.ratio * 100).toInt()}%)"),
                        style = design.amountRowStyle,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 16.sp)
                    )
                }
                TuanJiProgressBar(
                    progress = { slice.ratio.coerceIn(0f, 1f) },
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = resolveCategoryBarColor(slice.colorHex, isDark = design.isDark),
                    height = 7.dp
                )
            }
        }

        report.localInsights?.let { LocalAnalysisSection(it, categories, loadBills, onViewBill) }

        if (report.personHighlights.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("关联人消费：${report.personHighlights.joinToString(" · ")}", style = MaterialTheme.typography.bodyMedium)
        }

        if (report.assetSummary.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(color = ext.softHighlight, shape = RoundedCornerShape(design.chipCorner), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(financialAmount(report.assetSummary), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (report.amortizationSummary.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), shape = RoundedCornerShape(design.chipCorner), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(financialAmount(report.amortizationSummary), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        PatternRows(report, categories, loadBills, onViewBill)
        if (report.suggestions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            report.suggestions.forEach { tip ->
                Text("• $tip", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        report.usage?.let { usage ->
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.45f))
            Spacer(Modifier.height(6.dp))
            AiUsageFooterRow(usage)
        }
    }
}

@Composable
private fun LocalAnalysisSection(
    insights: LocalInsights, categories: List<CategoryEntity>,
    loadBills: (suspend (BillLookup) -> List<TransactionEntity>)?, onViewBill: ((Long) -> Unit)?
) {
    var expanded by rememberSaveable(insights) { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    @Composable
    fun amountRow(label: String, cents: Long, change: Boolean = false) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, Modifier.padding(end = 6.dp), style = type.bodyMedium)
            Text(
                financialAmount(FormatUtils.formatYuan(cents, showPlus = change)),
                style = design.amountRowStyle,
                color = when {
                    !change || cents == 0L -> palette.primary
                    cents > 0L -> ext.expenseColor
                    else -> ext.incomeColor
                },
                maxLines = 1, softWrap = false,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 16.sp)
            )
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(color = ext.cardBorder)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            Text("本机深度分析", style = type.titleMedium, color = palette.primary)
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (expanded) "收起分析" else "展开分析")
            }
        }
        if (insights.comparisonDates.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                insights.comparisonDates.forEach { Text(it, style = type.labelMedium, color = palette.onSurfaceVariant) }
            }
        }
        val delta = insights.deltaCents
        if (delta == null || delta == 0L) Text(insights.comparisonLabel, style = type.bodyMedium)
        else amountRow(insights.comparisonLabel, delta, change = true)
        insights.comparisonNote?.let { Text(it, style = type.bodySmall) }
        if (!expanded) {
            val summary = listOfNotNull(
                insights.peak?.let { "${it.label}净支出最高" },
                insights.largeExpenses.takeIf { it.isNotEmpty() }?.let { "${it.size} 笔大额" },
                insights.forecast?.let { "可查看月末估算" }
            )
            if (summary.isNotEmpty()) Text(summary.joinToString(" · "), style = type.bodySmall, color = palette.onSurfaceVariant)
            return@Column
        }
        if (insights.categoryChanges.isNotEmpty() && insights.merchantChanges.isNotEmpty()) {
            Text(LocalInsights.CHANGE_NOTE, style = type.bodySmall, color = palette.onSurfaceVariant)
        }
        if (insights.categoryChanges.isNotEmpty()) {
            Text(LocalInsights.CATEGORY_TITLE, style = type.titleSmall)
            insights.categoryChanges.forEach { amountRow(it.name, it.cents, change = true) }
        }
        if (insights.merchantChanges.isNotEmpty()) {
            Text(LocalInsights.MERCHANT_TITLE, style = type.titleSmall)
            insights.merchantChanges.forEach { amountRow(it.name, it.cents, change = true) }
        }
        Text("消费节奏", style = type.titleSmall)
        if (insights.weekdays.isEmpty()) {
            Text("有支出的日期不足两天，暂不比较。", style = type.bodySmall)
        } else {
            val peak = insights.peak
            var selected by rememberSaveable(insights) { mutableIntStateOf((peak ?: insights.weekdays.first()).day) }
            WeekdayBars(insights.weekdays, selected) { selected = it }
            val day = insights.weekdays.firstOrNull { it.day == selected } ?: insights.weekdays.first()
            val label = if (day == peak) "净支出最高" else "净支出"
            amountRow("${day.label}$label · ${day.counts}", day.cents)
            if (peak == null) Text("扣除退款和报销后，没有净支出为正的星期。", style = type.bodySmall)
        }
        Text("大额支出", style = type.titleSmall)
        Text(insights.largeExpenseNote, style = type.bodySmall, color = palette.onSurfaceVariant)
        insights.largeExpenses.forEach { expense ->
            @Composable fun details() {
                amountRow("${expense.date} · ${expense.category}", expense.cents)
                val summary = listOf(expense.merchant, expense.note).filter { it.isNotBlank() }.joinToString(" · ")
                if (summary.isNotEmpty()) Text(summary, style = type.bodyMedium)
            }
            if (expense.lookup != null && loadBills != null) {
                LookupAction("查看这笔流水", "大额支出与本期冲减", expense.lookup, categories, loadBills, onViewBill) { details() }
            } else details()
        }
        insights.forecast?.let {
            Surface(shape = RoundedCornerShape(design.chipCorner), color = ext.softHighlight) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    amountRow("预计月末净支出", it.cents)
                    Text(it.explanation, style = type.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun WeekdayBars(days: List<WeekdaySpend>, selected: Int, onSelect: (Int) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val ext = LocalTuanJiColors.current
    val top = days.maxOf { it.cents }.coerceAtLeast(0).toDouble()
    val bottom = days.minOf { it.cents }.coerceAtMost(0).toDouble()
    val scale = 48.0 / (top - bottom).coerceAtLeast(1.0)
    val baseline = (1 + top * scale).dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 260.dp || LocalDensity.current.fontScale >= 2f) 4 else 7
        val chartWidth = maxOf(maxWidth, 48.dp * columns)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            days.chunked(columns).forEach { group ->
                Row(Modifier.horizontalScroll(rememberScrollState()).width(chartWidth)) {
                    group.forEach { day ->
                        val active = day.day == selected
                        val color = if (active) palette.primary else palette.onSurfaceVariant
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                .background(if (active) ext.softHighlight else Color.Transparent)
                                .selectable(active, role = Role.RadioButton, onClick = { onSelect(day.day) })
                                .semantics {
                                    contentDescription = "${day.label}，净支出 ${FormatUtils.formatYuan(day.cents)}，${day.counts}"
                                }.padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(Modifier.fillMaxWidth().height(50.dp), contentAlignment = Alignment.TopCenter) {
                                HorizontalDivider(Modifier.padding(top = baseline), color = palette.outline)
                                if (day.cents != 0L) {
                                    val height = (kotlin.math.abs(day.cents) * scale).dp.coerceAtLeast(1.dp)
                                    Box(Modifier.padding(top = if (day.cents > 0) baseline - height else baseline)
                                        .fillMaxWidth(0.52f).height(height)
                                        .background(if (!active && day.cents < 0) ext.incomeColor else color, RoundedCornerShape(2.dp)))
                                }
                            }
                            Text(day.label.takeLast(1), color = color, style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                    repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (bottom < 0) Text("零线以下表示退款或报销多于支出。", style = MaterialTheme.typography.bodySmall,
        color = palette.onSurfaceVariant)
}

@Composable
internal fun AiUsageFooterRow(usage: AiUsageMetrics) {
    var expanded by remember(usage) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = AiUsageParser.formatCompactFooter(usage),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                .clickable(role = Role.Button, onClickLabel = if (expanded) "收起用量" else "展开本次用量") { expanded = !expanded }
                .heightIn(min = 48.dp).wrapContentHeight().padding(vertical = 5.dp)
        )
        if (expanded) {
            if (usage.modelId.isNotBlank()) UsageDetailRow("模型", usage.modelId)
            if (usage.usageReported && usage.hasTokens) {
                UsageDetailRow("输入", "%,d".format(usage.safePromptTokens))
                if (usage.safeCachedTokens > 0) UsageDetailRow("缓存命中", "%,d".format(usage.safeCachedTokens))
                UsageDetailRow("输出", "%,d".format(usage.safeCompletionTokens))
                if (usage.safeReasoningTokens > 0) UsageDetailRow("其中思考", "%,d".format(usage.safeReasoningTokens))
            }
            if (usage.latencyMs > 0L) UsageDetailRow("耗时", "%.2fs".format(usage.latencyMs / 1000.0))
            if (usage.hasExplicitCostEstimate) Text("费用按服务商参考价估算，实际扣费以账单为准。", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun AiProviderUsageDetails(summary: AiSessionUsageSummary) {
    if (summary.callCount > 0) {
        Text(
            "累计（${summary.callCount} 次在线请求）",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        if (summary.reportedCallCount < summary.callCount) {
            UsageDetailRow("已返回用量", "${summary.reportedCallCount}/${summary.callCount} 次")
        }
        if (summary.models.isNotEmpty()) {
            UsageDetailRow("使用模型", summary.models.joinToString(" / "))
        }
        if (summary.totalTokens > 0) {
            UsageDetailRow("累计输入", "%,d".format(summary.promptTokens))
            if (summary.cachedTokens > 0) {
                UsageDetailRow(
                    "累计缓存命中",
                    "%,d（%d%%）".format(summary.cachedTokens, summary.cacheHitPercent)
                )
            }
            UsageDetailRow("累计输出", "%,d".format(summary.completionTokens))
            if (summary.reasoningTokens > 0) {
                UsageDetailRow("累计思考", "%,d".format(summary.reasoningTokens))
            }
            UsageDetailRow("累计总计", "%,d 个词元".format(summary.totalTokens))
        } else {
            UsageDetailRow("累计词元", "服务商均未返回用量")
        }
        if (summary.explicitCostCallCount > 0) {
            val yuan = summary.estimatedCostYuan
            val costLabel = if (yuan < 0.0001) "<¥0.0001" else "≈¥%.4f".format(yuan)
            UsageDetailRow(
                "累计参考估算",
                "$costLabel（${summary.explicitCostCallCount}/${summary.callCount} 次含参考价）"
            )
        }
    }
}

@Composable
private fun UsageDetailRow(label: String, value: String) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(end = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun AiWideScreenSidebar(
    state: TuanJiUiState,
    enabled: Boolean,
    onQuickAsk: (String) -> Unit
) {
    val monthExp = state.ledgerOverview.currentMonthNetExpenseCents
    val monthInc = state.ledgerOverview.currentMonthIncomeCents
    val latestSnap = state.snapshotPeriods.firstOrNull()?.let { AssetSnapshotEngine.evaluatePeriod(it.entries) }
    val dailyBurn = state.amortizationItems
        .filter { it.countsTowardCurrentCost() }
        .sumOf { AmortizationCalculator.calculate(it).dailyCostCents }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("本月概览", style = MaterialTheme.typography.titleMedium)
                    Text(financialAmount("本月支出：${FormatUtils.formatYuan(monthExp)}"), style = MaterialTheme.typography.bodyLarge)
                    Text(financialAmount("本月收入：${FormatUtils.formatYuan(monthInc)}"), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        financialAmount("当前净资产：${latestSnap?.let { FormatUtils.formatYuan(it.netWorthCents) } ?: "未盘点"}"),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(financialAmount("每日均摊：${FormatUtils.formatYuan(dailyBurn)}/天"), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item {
            TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("快捷复盘", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), enabled = enabled, onClick = { onQuickAsk("帮我复盘本月消费结构和储蓄率") }, modifier = Modifier.fillMaxWidth()) {
                        Text("本月消费复盘", maxLines = 1)
                    }
                    OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), enabled = enabled, onClick = { onQuickAsk("帮我复盘我的订阅和大件每天损耗值不值") }, modifier = Modifier.fillMaxWidth()) {
                        Text("物品与订阅评估", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TagPill(text: String) {
    TuanJiTag(
        text = text,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickEditDraftDialog(
    draft: AiTransactionDraft,
    state: TuanJiUiState,
    onDismiss: () -> Unit,
    onSubmit: (AiTransactionDraft, Boolean, (Boolean) -> Unit) -> Unit
) {
    var rootType by remember { mutableStateOf(draft.rootType) }
    var amountStr by remember { mutableStateOf(FormatUtils.formatPlainYuan(FormatUtils.yuanDoubleToCents(draft.amountYuan))) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var occurredMillis by remember { mutableLongStateOf(FormatUtils.parseIsoDateKeepingTime(draft.occurredDate)) }
    var categoryName by remember { mutableStateOf(draft.categoryName) }
    var merchant by remember { mutableStateOf(draft.merchant) }
    var platformName by remember { mutableStateOf(draft.platformName) }
    var accountName by remember { mutableStateOf(draft.paymentAccountName) }
    var personName by remember { mutableStateOf(draft.personName) }
    var personId by remember { mutableStateOf(draft.personId) }
    var note by remember { mutableStateOf(draft.note) }

    val availableCategories = remember(state.categories, rootType) {
        state.categories.filter { it.rootType == rootType && it.parentId != null }
            .ifEmpty { state.categories.filter { it.rootType == rootType } }
    }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun buildUpdatedDraft(): AiTransactionDraft? {
        val cents = FormatUtils.parseYuanToCents(amountStr)
        if (cents == null || cents <= 0L) {
            amountError = "请输入大于 0 的金额"
            return null
        }
        amountError = null
        return draft.copy(
            memoryBasis = emptyList(),
            rootType = rootType,
            amountYuan = cents / 100.0,
            categoryName = categoryName,
            merchant = merchant.trim(),
            platformName = platformName,
            paymentAccountName = accountName,
            personName = personName,
            personId = personId,
            note = note.trim(),
            occurredDate = FormatUtils.formatFullDate(occurredMillis),
            occurredTime = draft.occurredTime
        )
    }

    fun submit(confirm: Boolean) {
        if (saving) return
        val updated = buildUpdatedDraft()
        if (updated == null) {
            scope.launch { listState.scrollToItem(0) }
            return
        }
        saving = true
        onSubmit(updated, confirm) { ok ->
            saving = false
            if (ok) onDismiss()
        }
    }
    val close = { if (!saving) onDismiss() }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Surface(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .then(if (picker != null) Modifier.clearAndSetSemantics {} else Modifier),
            color = MaterialTheme.colorScheme.background
        ) {
            SettingsScaffold(
                title = if (draft.saved) "编辑已入账账单" else "修改草稿",
                onBack = close, scrollable = false
            ) {
                LazyColumn(
                    state = listState, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootType.entries.forEach { rt ->
                                TuanJiFilterChip(
                                    selected = rootType == rt,
                                    onClick = {
                                        if (rootType != rt) {
                                            rootType = rt
                                            categoryName = if (rt == draft.rootType) draft.categoryName else ""
                                        }
                                    },
                                    label = { Text(rt.label) }
                                )
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = amountStr, onValueChange = { amountStr = it; amountError = null },
                            label = { Text("金额（元）") }, isError = amountError != null,
                            supportingText = amountError?.let { m -> { Text(m) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        TuanJiDateSelectorRow(
                            selectedMillis = occurredMillis,
                            onDateMillisChanged = { occurredMillis = it }, label = "日期"
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = merchant, onValueChange = { merchant = it }, label = { Text("商户") },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        com.tuanji.bookkeeping.ui.components.SettingsGroup {
                            SettingsRow("分类", value = categoryName.ifBlank { "待分类" }, onClick = { picker = "分类" })
                            SettingsRow("支付账户", value = accountName.ifBlank { "不指定" }, onClick = { picker = "支付账户" })
                            SettingsRow("消费平台", value = platformName.ifBlank { "不指定" }, onClick = { picker = "消费平台" })
                            SettingsRow("关联人", value = personName.ifBlank { "不指定" }, onClick = { picker = "关联人" })
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = note, onValueChange = { note = it }, label = { Text("备注") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!draft.saved) {
                        OutlinedButton(
                            shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                            onClick = { submit(false) }, enabled = !saving,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text("仅保存") }
                    }
                    Button(
                        shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                        onClick = { submit(!draft.saved) }, enabled = !saving,
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                    ) { Text(if (draft.saved) "保存修改" else "保存并入账") }
                }
            }
        }

        picker?.let { field ->
            Dialog(
                onDismissRequest = { picker = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                SyncDialogSystemBars()
                Surface(
                    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SettingsScaffold(title = "选择$field", onBack = { picker = null }, scrollable = false) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            when (field) {
                                "支付账户" -> AccountDirectory(
                                    state.paymentAccounts,
                                    state.paymentAccounts.singleOrNull { it.name == accountName }?.id,
                                    allowNone = true
                                ) { id ->
                                    accountName = state.paymentAccounts.find { it.id == id }?.name.orEmpty()
                                    picker = null
                                }
                                "关联人" -> PersonDirectory(state.people, personId ?: state.people.singleOrNull { it.name == personName }?.id) { id ->
                                    personId = id
                                    personName = state.people.find { it.id == id }?.name.orEmpty()
                                    picker = null
                                }
                                else -> {
                                    val category = field == "分类"
                                    val names = if (category) availableCategories.map { it.name } else state.platforms.map { it.name }
                                    val current = if (category) categoryName else platformName
                                    var query by rememberSaveable { mutableStateOf("") }
                                    DirectorySearch(query, "搜索$field") { query = it }
                                    val results = names.distinct().filter { it.isNotBlank() && it.contains(query.trim(), true) }
                                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (query.isBlank()) item {
                                            SubPickerRow(if (category) "待分类" else "不指定平台", null, selected = current.isBlank()) {
                                                if (category) categoryName = "" else platformName = ""
                                                picker = null
                                            }
                                        }
                                        if (results.isEmpty()) item { Text("未找到匹配的$field") }
                                        items(results) { name ->
                                            SubPickerRow(name, null, selected = current == name) {
                                                if (category) categoryName = name else platformName = name
                                                picker = null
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
    }
}

@Composable
internal fun AiAssetDraftCard(
    draft: AiAssetDraft,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onUndo: () -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    val isSub = draft.itemType == "SUBSCRIPTION"
    TuanJiCard(
        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isSub) "AI 订阅草稿" else "高价值物品草稿",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            when {
                draft.saved -> TuanJiTag("已记入", ext.incomeColor.copy(alpha = 0.14f), ext.incomeColor, compact = true)
                draft.cancelled -> Text("已取消", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> TuanJiTag("待确认", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, compact = true)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(draft.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (isSub && draft.accountLabel.isNotBlank()) {
                    Text(
                        "账号：${draft.accountLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = financialAmount(FormatUtils.formatYuan(draft.amountCents)),
                style = design.amountRowStyle,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(6.dp))
        val metaParts = buildList {
            add(if (isSub) "${draft.billingCycleLabel}（每 ${draft.cycleDays} 天）" else "${draft.billingCycleLabel}（${draft.cycleDays} 天分摊）")
            if (draft.startDateIso.isNotBlank()) add("${if (isSub) "起算" else "购入"} ${draft.startDateIso}")
            if (draft.categoryLabel.isNotBlank()) add(draft.categoryLabel)
            if (draft.paymentAccountName.isNotBlank()) add(draft.paymentAccountName)
            if (isSub) add(if (draft.autoRenew) "自动续费" else "到期不续")
            if (!isSub && draft.alsoRecordTransaction) add("同步记入关联支出")
        }
        Text(
            text = metaParts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (draft.note.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(draft.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        when {
            draft.saved -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(
                        onClick = onUndo,
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("撤销记入", maxLines = 1, softWrap = false)
                    }
                }
            }
            !draft.cancelled -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("取消", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onConfirm,
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("确认记入", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** 保留 AnalyticsQueryEngine 返回的真实分类色，仅在浅色主题下对极浅自定义色做温和暗化保证可视性。 */
internal fun resolveCategoryBarColor(colorHex: Long, isDark: Boolean): Color {
    val raw = categoryColor(colorHex)
    if (isDark) return raw
    if (raw.luminance() <= 0.72f) return raw
    return raw.copy(
        red = (raw.red * 0.62f).coerceIn(0f, 1f),
        green = (raw.green * 0.62f).coerceIn(0f, 1f),
        blue = (raw.blue * 0.62f).coerceIn(0f, 1f),
        alpha = 1f
    )
}

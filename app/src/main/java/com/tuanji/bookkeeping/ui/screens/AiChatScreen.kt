package com.tuanji.bookkeeping.ui.screens

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.sizeIn
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Fullscreen
import com.tuanji.bookkeeping.ai.AiSessionTaskState
import com.tuanji.bookkeeping.domain.BillDocument
import com.tuanji.bookkeeping.domain.StatementReader
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import com.tuanji.bookkeeping.domain.BillSearchMatcher
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.ai.AiAnalysisPayload
import com.tuanji.bookkeeping.ai.DraftCorrection
import com.tuanji.bookkeeping.ai.BatchEditPlan
import com.tuanji.bookkeeping.ai.planBatchEdit
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.ai.AiAssetDraft
import com.tuanji.bookkeeping.ai.AiHarnessCandidateItem
import com.tuanji.bookkeeping.ai.AiSnapshotDraft
import com.tuanji.bookkeeping.ai.SnapshotAction
import com.tuanji.bookkeeping.ai.AiDraftPayload
import com.tuanji.bookkeeping.ai.AiTransactionDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiChatSessionEntity
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticsStore
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.BackupReminderPolicy
import com.tuanji.bookkeeping.domain.BackupReminderReason
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.AdaptiveTwoPane
import com.tuanji.bookkeeping.ui.components.LocalAttachmentImage
import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.components.LocalToday
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.ChatDictation
import com.tuanji.bookkeeping.ui.components.VoiceInputNotice
import com.tuanji.bookkeeping.runCatchingCancellable
import android.graphics.BitmapFactory
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.tuanji.bookkeeping.ui.components.createTempCameraUri
import java.time.YearMonth
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiDateSelectorRow
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import kotlinx.serialization.json.Json



// 同一输入节点切换布局，保持光标、选区和输入法连接。
@Composable
private fun ComposerLayout(wide: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { children, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val field = children.single { it.layoutId == "input" }
        val buttons = children.filterNot { it == field }.map { it.measure(loose) }
        val width = constraints.maxWidth
        val remaining = width - buttons.sumOf { it.width }
        val stack = wide || remaining < 80.dp.roundToPx()
        val toolHeight = buttons.maxOf { it.height }
        val fieldWidth = if (stack) width else remaining
        val input = field.measure(loose.copy(minWidth = fieldWidth, maxWidth = fieldWidth,
            maxHeight = (loose.maxHeight - if (stack) toolHeight else 0).coerceAtLeast(0)))
        val height = if (stack) input.height + toolHeight else maxOf(input.height, toolHeight)
        layout(width, height) {
            var x = 0
            if (stack) input.placeRelative(0, 0)
            buttons.forEachIndexed { i, button ->
                if (i == 2 && !stack) {
                    input.placeRelative(x, height - input.height)
                    x += input.width
                }
                if (stack && i == buttons.lastIndex) x = width - button.width
                button.placeRelative(x, height - button.height)
                x += button.width
            }
        }
    }
}

// 以扣除键盘和系统栏后的实际窗格为准。横屏双栏时屏幕高度并不等于可用高度。
@Composable
private fun ChatViewport(modifier: Modifier, content: @Composable ColumnScope.(compact: Boolean, singleLine: Boolean) -> Unit) {
    BoxWithConstraints(modifier) {
        val compact = maxHeight < 300.dp
        val singleLine = maxHeight < 110.dp
        Column(Modifier.fillMaxSize()) { content(compact, singleLine) }
    }
}

private data class ChatScrollSignal(
    val scrolling: Boolean,
    val canScrollForward: Boolean,
    val totalCount: Int,
    val lastItemKey: Long,
    val latestUserMessageKey: Long?,
    val followRequest: Long,
    val generating: Boolean
)

@Composable
internal fun AiChatScreen(
    loadBills: suspend (BillLookup) -> List<TransactionEntity>,
    state: TuanJiUiState,
    streamingReply: StateFlow<String?>,
    onStopGeneration: () -> Unit,
    activeChatTask: StateFlow<AiSessionTaskState?> = remember { MutableStateFlow(null) },
    backgroundActiveTaskCount: StateFlow<Int> = remember { MutableStateFlow(0) },
    activeMemoryUndoTokens: Set<String> = emptySet(),
    onSendPrompt: (String, Uri?) -> Unit,
    onSendDocument: (String, BillDocument, TuanJiUiState) -> Boolean,
    onConfirmAiSend: (Boolean) -> Unit,
    onRejectAiSend: () -> Unit,
    onCancelAiSend: () -> Unit,
    onConsumeRestoredInput: () -> Unit,
    onConfirmDraft: (AiChatMessageEntity, AiTransactionDraft, (Boolean) -> Unit) -> Unit,
    onConfirmAllDrafts: (AiChatMessageEntity) -> Unit,
    onUndoDraft: (AiChatMessageEntity, AiTransactionDraft) -> Unit,
    onCancelDrafts: (AiChatMessageEntity) -> Unit = {},
    onUpdateDraft: (AiChatMessageEntity, AiTransactionDraft, (Boolean) -> Unit) -> Unit,
    onBatchEdit: ((AiChatMessageEntity, BatchEditPlan) -> Unit)? = null,
    onSnapshotAction: (AiChatMessageEntity, List<AiSnapshotDraft>, SnapshotAction) -> Unit = { _, _, _ -> },
    onConfirmAssetDraft: (AiChatMessageEntity, AiAssetDraft) -> Unit = { _, _ -> },
    onCancelAssetDraft: (AiChatMessageEntity, AiAssetDraft) -> Unit = { _, _ -> },
    onUndoAssetDraft: (AiChatMessageEntity, AiAssetDraft) -> Unit = { _, _ -> },
    onUndoMemoryAction: (AiChatMessageEntity, String) -> Unit = { _, _ -> },
    onUndoHarnessOperation: (AiChatMessageEntity, String, Boolean) -> Unit = { _, _, _ -> },
    onConfirmHarnessCandidate: (AiHarnessCandidateItem) -> Unit = {},
    onOpenHarnessSettings: () -> Unit = {},
    onAppAction: (AiChatMessageEntity) -> Unit = {},
    onConfirmHarnessDestructive: () -> Unit = {},
    onDismissHarnessDestructive: () -> Unit = {},
    onStartNewChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onGoBillsTab: (allLedgers: Boolean) -> Unit,
    onOpenProviderSettings: () -> Unit,
    onClearChatFilters: (AiChatMessageEntity) -> Unit = {},
    onOpenHabits: () -> Unit = {},
    onOpenHistory: () -> Unit,
    showHeaderActions: Boolean = true,
    onOpenAutoBookkeeping: () -> Unit = {},
    onEditAutoTransaction: (Long) -> Unit = {},
    onViewBill: ((Long) -> Unit)? = null,
    onOpenBudget: () -> Unit = {},
    onOpenDataManagement: () -> Unit = {},
    onQuickAddManual: () -> Unit = {},
    voice: ChatDictation,
    onStartVoice: () -> Unit,
    pendingImageUri: Uri? = null,
    onConsumedPendingImage: () -> Unit = {},
    onComposerBoundsChanged: (Rect) -> Unit = {}
) {
    state.pendingAiSendPreview?.let { preview ->
        val design = LocalTuanJiDesign.current
        TuanJiAlertDialog(
            onDismissRequest = onCancelAiSend,
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnClickOutside = false,
                dismissOnBackPress = false
            ),
            title = { Text(preview.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "服务商：${preview.providerName} · 模型 ${preview.modelId}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("将发送：", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    preview.included.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("不会发送：", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    preview.excluded.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        preview.note,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(design.buttonCorner),
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { onConfirmAiSend(preview.isOneTimeNotice) }
                ) { Text(if (preview.isOneTimeNotice) "已知悉并继续" else "确认发送") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onCancelAiSend) { Text("取消") }
                    TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onRejectAiSend) { Text("仅本地处理") }
                }
            }
        )
    }
    state.pendingHarnessConfirmation?.let { confirm ->
        var reviewed by remember(confirm.confirmationId) { mutableStateOf(false) }
        TuanJiConfirmDialog(
            title = if (reviewed) "再次确认 · " + confirm.title else confirm.title,
            message = buildString {
                append(confirm.summary)
                if (confirm.affectedCount > 0) {
                    val unit = if (confirm.title == "合并支付账户") "个来源账户" else "笔记录"
                    append("\n预计影响：${confirm.affectedCount} $unit。")
                }
                if (confirm.irreversible) append("\n该操作不可撤销，请再次核对。")
            },
            confirmText = if (confirm.highRisk && !reviewed) "核对下一步" else "确认执行",
            isDestructive = confirm.highRisk,
            dismissOnConfirm = false,
            onConfirm = {
                if (confirm.highRisk && !reviewed) reviewed = true else onConfirmHarnessDestructive()
            },
            onDismiss = onDismissHarnessDestructive
        )
    }
    AdaptiveTwoPane(
        primaryWeight = 0.62f,
        secondaryWeight = 0.38f,
        primaryPane = {
            AiChatConversationPane(
                loadBills = loadBills,
                onViewBill = onViewBill,
                state = state,
                streamingReply = streamingReply,
                activeChatTask = activeChatTask,
                backgroundActiveTaskCount = backgroundActiveTaskCount,
                onStopGeneration = onStopGeneration,
                activeMemoryUndoTokens = activeMemoryUndoTokens,
                onSendPrompt = onSendPrompt,
                onSendDocument = onSendDocument,
                onConsumeRestoredInput = onConsumeRestoredInput,
                onConfirmDraft = onConfirmDraft,
                onConfirmAllDrafts = onConfirmAllDrafts,
                onUndoDraft = onUndoDraft,
                onCancelDrafts = onCancelDrafts,
                onUpdateDraft = onUpdateDraft,
                onBatchEdit = onBatchEdit,
                onSnapshotAction = onSnapshotAction,
                onConfirmAssetDraft = onConfirmAssetDraft,
                onCancelAssetDraft = onCancelAssetDraft,
                onUndoAssetDraft = onUndoAssetDraft,
                onUndoMemoryAction = onUndoMemoryAction,
                onUndoHarnessOperation = onUndoHarnessOperation,
                onConfirmHarnessCandidate = onConfirmHarnessCandidate,
                onOpenHarnessSettings = onOpenHarnessSettings,
                onAppAction = onAppAction,
                onStartNewChat = onStartNewChat,
                onSelectSession = onSelectSession,
                onDeleteSession = onDeleteSession,
                onGoBillsTab = onGoBillsTab,
                onOpenProviderSettings = onOpenProviderSettings,
                onOpenHabits = onOpenHabits,
                onClearChatFilters = onClearChatFilters,
                onOpenHistory = onOpenHistory,
                showHeaderActions = showHeaderActions,
                onOpenAutoBookkeeping = onOpenAutoBookkeeping,
                onEditAutoTransaction = onEditAutoTransaction,
                onOpenBudget = onOpenBudget,
                onOpenDataManagement = onOpenDataManagement,
                onQuickAddManual = onQuickAddManual,
                voice = voice,
                onStartVoice = onStartVoice,
                pendingImageUri = pendingImageUri,
                onConsumedPendingImage = onConsumedPendingImage,
                onComposerBoundsChanged = onComposerBoundsChanged
            )
        },
        secondaryPane = {
            AiWideScreenSidebar(
                state = state,
                enabled = !voice.busy && !state.isAiThinking,
                onQuickAsk = { prompt -> onSendPrompt(prompt, null) }
            )
        }
    )
}

@Composable
private fun AiChatConversationPane(
    loadBills: suspend (BillLookup) -> List<TransactionEntity>,
    state: TuanJiUiState,
    streamingReply: StateFlow<String?>,
    activeChatTask: StateFlow<AiSessionTaskState?>,
    backgroundActiveTaskCount: StateFlow<Int>,
    onStopGeneration: () -> Unit,
    activeMemoryUndoTokens: Set<String>,
    onSendPrompt: (String, Uri?) -> Unit,
    onSendDocument: (String, BillDocument, TuanJiUiState) -> Boolean,
    onConsumeRestoredInput: () -> Unit,
    onConfirmDraft: (AiChatMessageEntity, AiTransactionDraft, (Boolean) -> Unit) -> Unit,
    onConfirmAllDrafts: (AiChatMessageEntity) -> Unit,
    onUndoDraft: (AiChatMessageEntity, AiTransactionDraft) -> Unit,
    onCancelDrafts: (AiChatMessageEntity) -> Unit = {},
    onUpdateDraft: (AiChatMessageEntity, AiTransactionDraft, (Boolean) -> Unit) -> Unit,
    onBatchEdit: ((AiChatMessageEntity, BatchEditPlan) -> Unit)?,
    onSnapshotAction: (AiChatMessageEntity, List<AiSnapshotDraft>, SnapshotAction) -> Unit,
    onConfirmAssetDraft: (AiChatMessageEntity, AiAssetDraft) -> Unit,
    onCancelAssetDraft: (AiChatMessageEntity, AiAssetDraft) -> Unit,
    onUndoAssetDraft: (AiChatMessageEntity, AiAssetDraft) -> Unit,
    onUndoMemoryAction: (AiChatMessageEntity, String) -> Unit,
    onUndoHarnessOperation: (AiChatMessageEntity, String, Boolean) -> Unit,
    onOpenHarnessSettings: () -> Unit,
    onAppAction: (AiChatMessageEntity) -> Unit,
    onConfirmHarnessCandidate: (AiHarnessCandidateItem) -> Unit,
    onStartNewChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onGoBillsTab: (allLedgers: Boolean) -> Unit,
    onOpenProviderSettings: () -> Unit,
    onClearChatFilters: (AiChatMessageEntity) -> Unit,
    onOpenHabits: () -> Unit,
    onOpenHistory: () -> Unit,
    showHeaderActions: Boolean,
    onOpenAutoBookkeeping: () -> Unit,
    onEditAutoTransaction: (Long) -> Unit,
    onViewBill: ((Long) -> Unit)?,
    onOpenBudget: () -> Unit,
    onOpenDataManagement: () -> Unit,
    onQuickAddManual: () -> Unit,
    voice: ChatDictation,
    onStartVoice: () -> Unit,
    pendingImageUri: Uri? = null,
    onConsumedPendingImage: () -> Unit = {},
    onComposerBoundsChanged: (Rect) -> Unit = {}
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val today by LocalToday.current
    val diagnosticsStore = remember(context) { AccessibilityDiagnosticsStore.getInstance(context) }
    val autoEntries by diagnosticsStore.entries.collectAsStateWithLifecycle()

    val inputText = voice.input.text
    var pickedImageUri by rememberSaveable(voice) { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by rememberSaveable(voice) { mutableStateOf<Uri?>(null) }
    var backupReminderDismissed by rememberSaveable { mutableStateOf(false) }
    var editingDraftPair by remember(voice) { mutableStateOf<Pair<AiChatMessageEntity, AiTransactionDraft>?>(null) }
    var batchPreview by remember(state.activeSessionId) { mutableStateOf<Pair<AiChatMessageEntity, BatchEditPlan>?>(null) }
    val listState = rememberLazyListState()
    val reply = streamingReply.collectAsStateWithLifecycle()
    val activeTaskState = activeChatTask.collectAsStateWithLifecycle()
    val activeTask = activeTaskState.value
    val bgTaskCount by backgroundActiveTaskCount.collectAsStateWithLifecycle()
    val generating by remember(reply, activeTaskState) {
        derivedStateOf { activeTaskState.value != null || reply.value != null }
    }
    var scrollFollowRequest by remember(state.activeSessionId) { mutableLongStateOf(0L) }
    val latestUserMessageKey by rememberUpdatedState(
        state.chatMessages.indexOfLast { it.role == ChatRole.USER }.let { idx ->
            if (idx >= 0) (idx.toLong() shl 32) xor state.chatMessages[idx].id else null
        }
    )

    var document by remember(voice) { mutableStateOf<BillDocument?>(null) }
    var readingUri by remember(voice) { mutableStateOf<Uri?>(null) }
    var showFile by remember(document, state.onlineProvider, state.aiSendScopes) { mutableStateOf(false) }
    var confirmFile by remember(document, inputText, state.onlineProvider, state.aiSendScopes) { mutableStateOf(false) }
    var longText by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && pickedImageUri == null) readingUri = uri
    }
    LaunchedEffect(readingUri, voice) {
        val uri = readingUri ?: return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            runCatchingCancellable { StatementReader.read(context.contentResolver, uri) }
        }
        readingUri = null
        result.onSuccess {
            if (pickedImageUri == null) document = it
        }.onFailure { error ->
            val hint = when (error) {
                is IllegalArgumentException, is IllegalStateException -> error.message?.takeIf { it.length <= 50 }
                else -> null
            }
            Toast.makeText(context, hint ?: "无法读取，请检查文件是否损坏或加密", Toast.LENGTH_LONG).show()
        }
    }

    val photoTips = remember(context) { context.getSharedPreferences("chat_tips", 0) }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pickedImageUri = uri
        if (!photoTips.getBoolean("camera_tip", false)) {
            photoTips.edit { putBoolean("camera_tip", true) }
            Toast.makeText(context, "长按相册可拍照", Toast.LENGTH_SHORT).show()
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (ok && uri != null) pickedImageUri = uri
        else if (uri != null) {
            // 相机取消时可能留下尚未写完的文件。
            runCatching { context.contentResolver.delete(uri, null, null) }.onFailure { /* 由系统清理缓存 */ }
            Unit
        }
    }
    fun launchCamera() {
        runCatching {
            val uri = createTempCameraUri(context)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraUri = null
            Toast.makeText(context, "无法打开相机", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(listState, state.activeSessionId) {
        var follow = true
        var lastUserMsgKey = latestUserMessageKey
        var lastFollowRequest = scrollFollowRequest
        var wasGenerating = generating
        snapshotFlow {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()
            ChatScrollSignal(
                scrolling = listState.isScrollInProgress,
                canScrollForward = listState.canScrollForward,
                totalCount = listState.layoutInfo.totalItemsCount,
                lastItemKey = last?.let { (it.index.toLong() shl 32) xor (it.offset.toLong() shl 16) xor it.size.toLong() }
                    ?: Long.MIN_VALUE,
                latestUserMessageKey = latestUserMessageKey,
                followRequest = scrollFollowRequest,
                generating = generating
            )
        }.collect { sig ->
            val resumeFollow = sig.latestUserMessageKey != lastUserMsgKey ||
                sig.followRequest != lastFollowRequest ||
                (!wasGenerating && sig.generating)
            lastUserMsgKey = sig.latestUserMessageKey
            lastFollowRequest = sig.followRequest
            wasGenerating = sig.generating
            if (resumeFollow) {
                follow = true
                if (sig.totalCount > 0) {
                    try {
                        listState.scrollToItem(sig.totalCount - 1)
                    } catch (_: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        follow = false
                    }
                }
            } else if (sig.scrolling || !sig.canScrollForward) {
                follow = !sig.canScrollForward
            } else if (follow && sig.totalCount > 0) {
                val layout = listState.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull()
                try {
                    if (last != null && last.index == sig.totalCount - 1) {
                        val delta = (last.offset + last.size + layout.afterContentPadding - layout.viewportEndOffset).toFloat()
                        if (delta > 0f) listState.scrollBy(delta)
                    } else {
                        listState.scrollToItem(sig.totalCount - 1)
                    }
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    follow = false
                }
            }
        }
    }

    LaunchedEffect(state.restoredAiInputText) {
        val restored = state.restoredAiInputText
        if (!restored.isNullOrBlank()) {
            if (voice.input.text.isBlank()) {
                voice.cancel()
                voice.input = TextFieldValue(restored, TextRange(restored.length))
            }
            onConsumeRestoredInput()
        }
    }

    LaunchedEffect(pendingImageUri) {
        if (pendingImageUri != null) {
            document = null
            readingUri = null
            pickedImageUri = pendingImageUri
            onConsumedPendingImage()
        }
    }

    val activeProvider = state.onlineProvider
    val hasApiKey = activeProvider != null && activeProvider.apiKey.isNotBlank()
    val hasContent = inputText.isNotBlank() || pickedImageUri != null || document != null
    val canSend = hasContent && !voice.busy && !state.isAiThinking && readingUri == null
    val autoOverview = remember(
        state.accessibilityCaptureEnabled,
        state.accessibilityServiceAuthorized,
        state.accessibilityConnected,
        state.notificationConnected,
        state.accessibilityAllowedPackages,
        state.notificationCaptureEnabled,
        state.notificationListenerAuthorized,
        state.notificationAllowedPackages
    ) { autoBookkeepingOverview(state) }
    val latestBookedAuto = autoEntries.firstOrNull {
        it.outcome == AccessibilityDiagnosticsStore.OUTCOME_BOOKED &&
            it.transactionId != null &&
            it.amountCents != null
    }
    val monthKey = remember(today) { YearMonth.from(today).toString() }
    val totalBudget = state.budgets.firstOrNull { it.yearMonth == monthKey && it.categoryId == 0L }?.amountCents ?: 0L
    val monthNetExpense = state.ledgerOverview.currentMonthNetExpenseCents
    val backupReminder = remember(
        today,
        state.lastBackupAtMillis,
        state.lastBackupTxCount,
        state.ledgerOverview.activeCount
    ) {
        BackupReminderPolicy.evaluate(
            nowMillis = System.currentTimeMillis(),
            lastBackupAtMillis = state.lastBackupAtMillis,
            currentTransactionCount = state.ledgerOverview.activeCount,
            lastBackupTransactionCount = state.lastBackupTxCount
        )
    }

    fun triggerSend() {
        val textToSend = inputText.trim()
        val imgToSend = pickedImageUri
        if (canSend && !voice.busy) {
            if (document != null) {
                keyboard?.hide()
                confirmFile = true
                return
            }
            if (imgToSend == null) {
                val card = state.chatMessages.lastOrNull()?.takeIf {
                    it.role == ChatRole.ASSISTANT && it.sessionId == state.activeSessionId &&
                        it.payloadType == com.tuanji.bookkeeping.data.model.ChatPayloadType.DRAFT_TRANSACTIONS
                }
                val drafts = com.tuanji.bookkeeping.ai.AiDraftPayloadCodec.decode(card?.payloadJson)?.drafts.orEmpty()
                val correction = DraftCorrection.resolve(textToSend, state.activeSessionId, card, today)
                if (correction !is DraftCorrection.Preview && onBatchEdit != null && card != null &&
                    drafts.size > 1 && drafts.none { it.saved }) {
                    val plan = planBatchEdit(textToSend, drafts, state.allPaymentAccounts.ifEmpty { state.paymentAccounts })
                    if (plan != null) {
                        if (plan.error != null) voice.notice = plan.error
                        else {
                            keyboard?.hide()
                            batchPreview = card to plan
                        }
                        return
                    }
                }
                when (correction) {
                    is DraftCorrection.Preview -> {
                        keyboard?.hide()
                        voice.input = TextFieldValue()
                        voice.notice = null
                        editingDraftPair = correction.message to correction.proposed
                        return
                    }
                    is DraftCorrection.Clarify -> {
                        voice.notice = correction.hint
                        return
                    }
                    null -> Unit
                }
            }
            voice.input = TextFieldValue()
            voice.notice = null
            pickedImageUri = null
            keyboard?.hide()
            scrollFollowRequest++
            onSendPrompt(textToSend, imgToSend)
        }
    }

    ChatViewport(Modifier.fillMaxSize().tuanJiBackdrop(design, MaterialTheme.colorScheme.background)) { compact, singleLine ->
        val defaultLedgerName = state.ledgers.firstOrNull { it.isDefault }?.name
            ?: state.ledgers.firstOrNull()?.name
            ?: "日常账本"
        if (!compact) {
            // v5 顶部栏：头像 + 清欢智记 + 服务商胶囊（直达设置） + 主题化历史/新对话双钮
            val headerBtnShape = RoundedCornerShape(design.buttonCorner)
            val headerBtnBg = design.chatTopActionBg
            val headerBtnBorder = BorderStroke(design.cardBorderWidth, design.chatTopActionBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.qinghuan_mascot),
                            contentDescription = null,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .border(LocalTuanJiDesign.current.cardBorderWidth, MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "清欢智记",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (showHeaderActions) TuanJiActionPill(
                        text = if (hasApiKey) activeProvider.name else "本地规则",
                        onClick = onOpenProviderSettings,
                        containerColor = design.chatProviderPillBg,
                        contentColor = if (hasApiKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        border = BorderStroke(design.cardBorderWidth, design.chatProviderPillBorder),
                        leadingIcon = Icons.Rounded.AutoAwesome,
                        leadingIconDescription = "AI 与模型设置",
                        iconSize = 12.dp,
                        horizontalPadding = 8.dp,
                        verticalPadding = 5.dp,
                        textStyle = MaterialTheme.typography.labelSmall
                    )
                    if (showHeaderActions && bgTaskCount > 0) TuanJiActionPill(
                        text = "后台处理中($bgTaskCount)",
                        onClick = onOpenHistory,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        border = BorderStroke(design.cardBorderWidth, design.chatProviderPillBorder),
                        horizontalPadding = 8.dp,
                        verticalPadding = 5.dp,
                        textStyle = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(Modifier.width(2.dp))
                if (showHeaderActions) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(headerBtnShape)
                            .clickable(role = Role.Button, onClick = onOpenHistory),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = headerBtnShape,
                            color = headerBtnBg,
                            border = headerBtnBorder,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.History,
                                    contentDescription = "历史对话",
                                    tint = design.chatTopActionInk,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(headerBtnShape)
                            .clickable(role = Role.Button, onClick = onStartNewChat),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = headerBtnShape,
                            color = headerBtnBg,
                            border = BorderStroke(design.cardBorderWidth, design.chatNewActionBorder),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.AddComment,
                                    contentDescription = "新对话",
                                    tint = design.accentEmphasisColor,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 顶部精简状态行（v5：账本胶囊 + 月支金融排版 + 预算）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    TuanJiActionPill(
                        text = "记入 · $defaultLedgerName",
                        onClick = { onGoBillsTab(false) },
                        containerColor = design.chatPillBg,
                        contentColor = design.chatPillInk,
                        border = BorderStroke(design.cardBorderWidth, design.chatPillBorder),
                        trailingIcon = Icons.Rounded.KeyboardArrowDown,
                        iconSize = 14.dp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 5.dp
                    )
                    FlowRow(
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = financialAmount("本月支出 ${FormatUtils.formatYuan(monthNetExpense)}"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                .semantics { contentDescription = "全部账本本月支出 ${FormatUtils.formatYuan(monthNetExpense)}" }
                                .clickable(role = Role.Button) { onGoBillsTab(true) }
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp).wrapContentHeight()
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                        if (totalBudget > 0L) {
                            val pct = (100.0 * monthNetExpense / totalBudget).toLong().coerceAtLeast(0L)
                            Text(
                                text = "预算 $pct%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                    .clickable(role = Role.Button, onClick = onOpenBudget)
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp).wrapContentHeight()
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // 到期备份轻提示（沿用 BackupReminderPolicy：从未备份 / 超过 14 天 / 新增 ≥30 笔）
                if (state.aiReminders && backupReminder.due && !backupReminderDismissed) {
                    Surface(
                        shape = RoundedCornerShape(design.chipCorner),
                        color = MaterialTheme.colorScheme.surface.copy(
                            alpha = if (design.isDark) 0.92f else 0.82f
                        ),
                        border = BorderStroke(0.8.dp, ext.cardBorder.copy(alpha = 0.78f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenDataManagement)
                                .padding(start = 12.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                when (backupReminder.reason) {
                                    BackupReminderReason.NEVER_BACKED_UP -> "还没有备份过"
                                    BackupReminderReason.STALE_DAYS -> "备份已超过 14 天"
                                    BackupReminderReason.NEW_TRANSACTIONS -> "新增 ${backupReminder.newTransactions} 笔未备份"
                                    null -> "建议及时备份"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "去备份 ›",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                            IconButton(
                                onClick = { backupReminderDismissed = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "关闭备份提醒",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val focusManager = LocalFocusManager.current
        // Body
        if (state.chatMessages.isEmpty() && !state.isAiThinking) {
            EmptyChatWelcomePane(
                state = state,
                enabled = !voice.busy,
                onSendStarter = { prompt ->
                    keyboard?.hide()
                    onSendPrompt(prompt, null)
                },
                onQuickAddManual = {
                    keyboard?.hide()
                    onQuickAddManual()
                },
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        })
                    }
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        })
                    },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.chatMessages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        loadBills = loadBills,
                        onViewBill = onViewBill,
                        onOpenHabits = onOpenHabits.takeIf { state.memorySettings.allowsQuery },
                        onClearFilters = if (!generating && state.chatMessages.lastOrNull()?.id == msg.id)
                            ({ onClearChatFilters(msg) }) else null,
                        message = msg,
                        categories = state.categories,
                        defaultLedgerName = defaultLedgerName,
                        activeMemoryUndoTokens = activeMemoryUndoTokens,
                        onConfirmDraft = { draft -> onConfirmDraft(msg, draft) {} },
                        onConfirmAllDrafts = { onConfirmAllDrafts(msg) },
                        onUndoDraft = { draft -> onUndoDraft(msg, draft) },
                        onCancelDrafts = { onCancelDrafts(msg) },
                        onEditDraft = { draft -> editingDraftPair = msg to draft },
                        amortizationItems = state.amortizationItems,
                        onSnapshotAction = { rows, action -> onSnapshotAction(msg, rows, action) },
                        onConfirmAssetDraft = { draft -> onConfirmAssetDraft(msg, draft) },
                        onCancelAssetDraft = { draft -> onCancelAssetDraft(msg, draft) },
                        onUndoAssetDraft = { draft -> onUndoAssetDraft(msg, draft) },
                        onUndoMemoryAction = onUndoMemoryAction,
                        onUndoHarnessOperation = onUndoHarnessOperation,
                        onOpenHarnessSettings = onOpenHarnessSettings,
                        onAppAction = onAppAction,
                        onConfirmHarnessCandidate = onConfirmHarnessCandidate
                    )
                }
                if (generating) {
                    item(key = "streaming") {
                        val task = activeTask
                        if (task != null) {
                            AiProgressBubble(task = task)
                        } else {
                            val waiting = reply.value.isNullOrBlank()
                            val text = if (waiting) "正在思考…" else reply.value.orEmpty()
                            ChatMessageBubble(
                                AiChatMessageEntity(role = ChatRole.ASSISTANT, content = text),
                                isThinkingPlaceholder = waiting,
                                onConfirmDraft = {}, onConfirmAllDrafts = {}, onUndoDraft = {}, onEditDraft = {}
                            )
                        }
                    }
                }
            }
        }

        // 微信式贴键盘底栏：键盘弹起时 0dp 紧贴键盘顶边无悬空缝，多行输入原地平滑向上长高不跳按钮。
        val composerShape = if (isImeVisible) RectangleShape else RoundedCornerShape(design.cardCorner)
        val composerBg = if (isImeVisible) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
        val composerBorder = if (isImeVisible) null else BorderStroke(design.cardBorderWidth, design.chatInputBorder)
        val toolBtnShape = RoundedCornerShape(design.buttonCorner)
        val toolBtnBg = MaterialTheme.colorScheme.surfaceContainerHigh
        val toolBtnBorder = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder)
        val toolBtnTint = MaterialTheme.colorScheme.primary
        val primaryBtnBorder = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.35f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isImeVisible) 0.dp else 8.dp)
                .padding(
                    top = if (compact || isImeVisible) 0.dp else 4.dp,
                    bottom = if (compact || isImeVisible) 0.dp else 10.dp
                )
        ) {
            VoiceInputNotice(voice)
            if (pickedImageUri != null || document != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isImeVisible) 10.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) {
                        pickedImageUri?.let { uri -> PendingReceiptImage(uri) { pickedImageUri = null } }
                        document?.let { file ->
                            PendingDocument(file, onOpen = { showFile = true }, onRemove = { document = null })
                        }
                    }
                }
            }
            if (isImeVisible) {
                HorizontalDivider(thickness = 0.7.dp, color = ext.cardBorder.copy(alpha = 0.72f))
            }
            val barModifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) onComposerBoundsChanged(coords.boundsInRoot())
                }
                .let { base ->
                    if (!isImeVisible && design.cardElevation > 0.dp) {
                        base.shadow(
                            elevation = design.cardElevation,
                            shape = composerShape,
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        )
                    } else base
                }
            Surface(
                modifier = barModifier,
                shape = composerShape,
                color = composerBg,
                border = composerBorder
            ) {
                val wide = !singleLine && (inputText.length >= 16 || inputText.any { it == '\n' || it == '\t' })
                ComposerLayout(wide, Modifier.fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = if (isImeVisible) 5.dp else 3.dp)) {
                    val manualEnabled = !voice.busy
                    IconButton(onClick = onQuickAddManual, enabled = manualEnabled, modifier = Modifier.size(48.dp)) {
                        Box(
                            Modifier.size(36.dp).alpha(if (manualEnabled) 1f else 0.38f)
                                .background(toolBtnBg, toolBtnShape)
                                .border(toolBtnBorder, toolBtnShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Dialpad, contentDescription = "手动记一笔",
                                tint = toolBtnTint, modifier = Modifier.size(19.dp))
                        }
                    }
                    val fileEnabled = !voice.busy && pickedImageUri == null && readingUri == null
                    IconButton(
                        onClick = {
                            keyboard?.hide()
                            runCatching { filePicker.launch(arrayOf("*/*")) }.onFailure {
                                Toast.makeText(context, "无法打开文件选择器", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.size(48.dp),
                        enabled = fileEnabled
                    ) {
                        Box(
                            Modifier.size(36.dp).alpha(if (fileEnabled || readingUri != null) 1f else 0.38f)
                                .background(toolBtnBg, toolBtnShape)
                                .border(toolBtnBorder, toolBtnShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (readingUri != null) CircularProgressIndicator(Modifier.size(18.dp), color = toolBtnTint, strokeWidth = 2.dp)
                            else Icon(Icons.Rounded.Description, "选择账单文件",
                                tint = toolBtnTint, modifier = Modifier.size(19.dp))
                        }
                    }

                    Surface(
                        modifier = Modifier.layoutId("input").padding(3.dp),
                        shape = RoundedCornerShape(design.chipCorner),
                        color = if (isImeVisible) MaterialTheme.colorScheme.surface else Color.Transparent,
                        border = if (isImeVisible) BorderStroke(0.6.dp, ext.cardBorder.copy(alpha = 0.72f)) else null
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .padding(horizontal = if (isImeVisible) 10.dp else 4.dp, vertical = 9.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = when {
                                        voice.finishing -> "正在识别…"
                                        voice.mode != null -> "正在听…"
                                        document != null -> "补充要求（可选）"
                                        else -> "记一笔，或查账"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(8.sp, 14.sp),
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = voice.input,
                                readOnly = voice.busy,
                                onValueChange = {
                                    if (!voice.busy) {
                                        voice.notice = null
                                        voice.input = it
                                    }
                                },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                singleLine = singleLine,
                                maxLines = if (singleLine) 1 else if (compact) 3 else 8,
                                onTextLayout = { longText = it.lineCount >= 8 || it.didOverflowHeight },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "记一笔，或问账目" }
                            )
                        }
                    }

                    val photoEnabled = !voice.busy && document == null && readingUri == null
                    Box(
                        modifier = Modifier.size(48.dp).clip(toolBtnShape).combinedClickable(
                            role = Role.Button,
                            enabled = photoEnabled,
                            onClickLabel = "选择照片",
                            onLongClickLabel = "拍照",
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onLongClick = {
                                photoTips.edit { putBoolean("camera_tip", true) }
                                launchCamera()
                            }
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.size(36.dp).alpha(if (photoEnabled) 1f else 0.38f)
                                .background(toolBtnBg, toolBtnShape)
                                .border(toolBtnBorder, toolBtnShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "相册，长按拍照",
                                tint = toolBtnTint, modifier = Modifier.size(19.dp))
                        }
                    }

                    if ((wide || longText) && inputText.isNotEmpty()) {
                        IconButton(onClick = { expanded = true }, enabled = !voice.busy, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Fullscreen, "展开编辑", tint = toolBtnTint)
                        }
                    }

                    val recording = voice.mode != null
                    val canStopCurrent = activeTask?.let { it.canStop && !it.committing } ?: (reply.value != null)
                    val stopping = canStopCurrent && !recording
                    val pending = !recording && !stopping && (voice.finishing || readingUri != null || state.isAiThinking)
                    val primaryBtnBrush = SolidColor(
                        if (recording || stopping || hasContent) {
                            design.accentEmphasisColor
                        } else MaterialTheme.colorScheme.primary
                    )
                    androidx.compose.runtime.key(recording, stopping, pending, hasContent && !recording) {
                        IconButton(
                            onClick = {
                                when {
                                    recording -> voice.stop()
                                    stopping -> onStopGeneration()
                                    hasContent -> triggerSend()
                                    else -> {
                                        keyboard?.hide()
                                        onStartVoice()
                                    }
                                }
                            },
                            modifier = Modifier.size(48.dp),
                            enabled = !pending && (recording || stopping || canSend || !hasContent)
                        ) {
                            Box(
                                Modifier.size(36.dp)
                                    .background(primaryBtnBrush, toolBtnShape)
                                    .border(primaryBtnBorder, toolBtnShape),
                                contentAlignment = Alignment.Center
                            ) {
                                val tint = MaterialTheme.colorScheme.onPrimary
                                when {
                                    pending -> CircularProgressIndicator(Modifier.size(18.dp), color = tint, strokeWidth = 2.dp)
                                    recording -> Icon(Icons.Rounded.Stop, "停止语音输入", tint = tint, modifier = Modifier.size(19.dp))
                                    stopping -> Icon(Icons.Rounded.Stop, "停止生成", tint = tint, modifier = Modifier.size(19.dp))
                                    hasContent -> Icon(Icons.Rounded.ArrowUpward, "发送", tint = tint, modifier = Modifier.size(19.dp))
                                    else -> Icon(Icons.Rounded.Mic, "开始语音输入", tint = tint, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (expanded) {
        ExpandedChatInput(voice.input, onValueChange = { voice.input = it }, onClose = { expanded = false })
    }
    document?.let { file ->
        if (showFile || confirmFile) {
            DocumentPreview(file, inputText.trim(), state, confirming = confirmFile,
                onClose = { showFile = false; confirmFile = false },
                onConfirm = {
                    if (confirmFile && canSend && onSendDocument(inputText.trim(), file, state)) {
                        document = null
                        voice.input = TextFieldValue()
                        voice.notice = null
                        scrollFollowRequest++
                    }
                    confirmFile = false
                })
        }
    }

    batchPreview?.let { (msg, plan) ->
        TuanJiAlertDialog(
            onDismissRequest = { batchPreview = null },
            title = { Text("核对草稿变更") },
            text = { Text(plan.summary, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    onBatchEdit?.invoke(msg, plan)
                    voice.input = TextFieldValue()
                    voice.notice = null
                    batchPreview = null
                }) { Text(if (plan.confirm) "确认入账" else "更新草稿") }
            },
            dismissButton = { TextButton(onClick = { batchPreview = null }) { Text("取消") } }
        )
    }
    editingDraftPair?.let { (msg, draft) ->
        QuickEditDraftDialog(
            draft = draft,
            state = state,
            onDismiss = {
                if (editingDraftPair?.second?.draftId == draft.draftId) editingDraftPair = null
            },
            onSubmit = { updated, confirm, done ->
                if (confirm) onConfirmDraft(msg, updated, done) else onUpdateDraft(msg, updated, done)
            }
        )
    }

}

/** 选图只在本地解码缩略图，用户发送后才进入原有外发预览。 */
@Composable
private fun PendingReceiptImage(uri: Uri, onRemove: () -> Unit) {
    var showImage by remember(uri) { mutableStateOf(false) }
    if (showImage) AttachmentPreview(uri = uri) { showImage = false }
    val resolver = LocalContext.current.contentResolver
    val preview by produceState<android.graphics.Bitmap?>(null, uri) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatchingCancellable null
                val options = BitmapFactory.Options().apply {
                    while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 512) inSampleSize *= 2
                }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }.getOrNull()
        }
    }
    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val image = preview
        val tile = Modifier.size(60.dp).clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClickLabel = "放大图片") { showImage = true }
        if (image == null) {
            Icon(Icons.Rounded.Image, contentDescription = "已选图片", modifier = tile.padding(16.dp))
        } else {
            Image(image.asImageBitmap(), contentDescription = "已选图片", modifier = tile, contentScale = ContentScale.Crop)
        }
        IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, contentDescription = "移除图片") }
    }
}

private data class StarterPrompt(val label: String, val prompt: String? = null, val openManual: Boolean = false)

@Composable
private fun EmptyChatWelcomePane(
    state: TuanJiUiState,
    enabled: Boolean,
    onSendStarter: (String) -> Unit,
    onQuickAddManual: () -> Unit,
    modifier: Modifier = Modifier
) {
    val design = LocalTuanJiDesign.current
    val hasData = state.ledgerOverview.activeCount > 0

    val starters = remember(hasData) {
        buildList {
            add(StarterPrompt("试试「午餐28 咖啡19」", prompt = "午餐28 咖啡19"))
            if (hasData) {
                add(StarterPrompt("这个月花了多少", prompt = "这个月花了多少"))
                add(StarterPrompt("复盘本月消费", prompt = "复盘本月消费情况"))
            } else {
                add(StarterPrompt("记一笔", openManual = true))
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "记下今天的小事",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                starters.forEach { starter ->
                    TuanJiActionPill(
                        text = starter.label,
                        enabled = enabled,
                        onClick = {
                            if (starter.openManual) onQuickAddManual()
                            else starter.prompt?.let(onSendStarter)
                        },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        border = BorderStroke(design.cardBorderWidth, design.chatStarterPillBorder),
                        horizontalPadding = 14.dp,
                        verticalPadding = 8.dp,
                        fontWeight = FontWeight.Medium,
                        textStyle = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
internal fun ChatHistoryPage(
    sessions: List<AiChatSessionEntity>,
    allMessages: List<AiChatMessageEntity>,
    activeSessionId: Long?,
    pinnedSessionIds: Set<Long> = emptySet(),
    loadAllMessages: suspend () -> List<AiChatMessageEntity>,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onClearContext: () -> Unit = {},
    onSelectSession: (Long) -> Unit,
    onTogglePin: (Long) -> Unit = {},
    onRenameSession: (Long, String) -> Unit = { _, _ -> },
    onDeleteSession: (Long) -> Unit
) {
    val design = LocalTuanJiDesign.current
    var searchQuery by remember { mutableStateOf("") }
    var actionMenuSession by remember { mutableStateOf<AiChatSessionEntity?>(null) }
    var pendingDeleteSession by remember { mutableStateOf<AiChatSessionEntity?>(null) }
    var renamingSession by remember { mutableStateOf<AiChatSessionEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    val historyMessages by produceState(initialValue = allMessages, sessions) {
        value = loadAllMessages()
    }

    val messagesBySession = remember(historyMessages) {
        historyMessages.groupBy { it.sessionId }
    }

    val terms = remember(searchQuery) { BillSearchMatcher.parseTerms(searchQuery) }
    val matchedSessions by produceState(
        emptyList<Pair<AiChatSessionEntity, String>>(), sessions, messagesBySession, terms, pinnedSessionIds
    ) {
        value = withContext(Dispatchers.Default) {
            sessions.mapNotNull { session ->
                val msgs = messagesBySession[session.id].orEmpty()
                val lastPreview = msgs.lastOrNull()?.content?.replace("\n", " ").orEmpty()
                if (terms.isEmpty()) {
                    session to lastPreview
                } else {
                    val baseFields = listOf(session.title, FormatUtils.formatDateTime(session.updatedAtMillis))
                    if (BillSearchMatcher.matchesTextFields(terms, baseFields)) {
                        session to lastPreview
                    } else {
                        var hitPreview: String? = null
                        for (msg in msgs.asReversed()) {
                            if (msg.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS && !msg.payloadJson.isNullOrBlank()) {
                                val payload = com.tuanji.bookkeeping.ai.AiDraftPayloadCodec.decode(msg.payloadJson)
                                val hitDraft = payload?.drafts?.firstOrNull { d ->
                                    val bill = BillSearchMatcher.SearchableBill(
                                        amountCents = FormatUtils.yuanDoubleToCents(d.amountYuan),
                                        rootTypeLabel = d.rootType.label,
                                        isExpense = d.rootType == RootType.EXPENSE,
                                        isIncome = d.rootType == RootType.INCOME,
                                        titleOrMerchant = d.merchant,
                                        categoryName = d.categoryName,
                                        note = d.note,
                                        accountName = d.paymentAccountName,
                                        platformName = d.platformName,
                                        personName = d.personName,
                                        ledgerNames = d.ledgerNames,
                                        dateIso = d.occurredDate,
                                        timeText = d.occurredTime,
                                        sourceLabel = if (d.saved) "智记 已入账" else "智记 草稿"
                                    )
                                    BillSearchMatcher.matchesBill(terms, bill)
                                }
                                if (hitDraft != null) {
                                    hitPreview = "${FormatUtils.formatYuan(FormatUtils.yuanDoubleToCents(hitDraft.amountYuan))} · ${hitDraft.merchant.ifBlank { hitDraft.categoryName }} · ${hitDraft.paymentAccountName}".trimEnd(' ', '·')
                                    break
                                }
                            }
                            if (BillSearchMatcher.matchesTextFields(terms, baseFields + msg.content)) {
                                hitPreview = msg.content.replace("\n", " ")
                                break
                            }
                        }
                        hitPreview?.let { session to it }
                    }
                }
            }.sortedWith(
                compareByDescending<Pair<AiChatSessionEntity, String>> { it.first.id in pinnedSessionIds }
                    .thenByDescending { it.first.updatedAtMillis }
            )
        }
    }

    SettingsScaffold(
        title = "会话管理",
        subtitle = "共 ${sessions.size} 个会话 · 标题、金额、分类均可搜",
        onBack = onDismiss,
        scrollable = false,
        actions = {
            Box(Modifier.padding(end = 10.dp)) {
                TuanJiActionPill(
                    text = "新建会话",
                    leadingIcon = Icons.Rounded.Add,
                    onClick = onNewChat,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    horizontalPadding = 12.dp,
                    verticalPadding = 7.dp
                )
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
            com.tuanji.bookkeeping.ui.theme.TuanJiSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "搜标题、金额、分类、账户（空格组合）",
                modifier = Modifier.padding(bottom = 10.dp)
            )
            if (activeSessionId != null) {
                androidx.compose.material3.TextButton(onClick = onClearContext) {
                    Text("清空当前上下文，保留历史与习惯")
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (matchedSessions.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (searchQuery.isBlank()) "还没有历史会话" else "没有找到匹配的会话",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(matchedSessions, key = { it.first.id }) { (session, preview) ->
                        val sessionMsgs = messagesBySession[session.id].orEmpty()
                        val isSelected = session.id == activeSessionId
                        val isPinned = session.id in pinnedSessionIds
                        TuanJiCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                            contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            onClick = { onSelectSession(session.id) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        if (isPinned) {
                                            Icon(
                                                Icons.Rounded.PushPin,
                                                contentDescription = "已置顶",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            session.title.ifBlank { "未命名对话" },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (preview.isNotBlank()) {
                                        Text(
                                            preview,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        "${FormatUtils.formatDateTime(session.updatedAtMillis)} · ${sessionMsgs.size} 条消息",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                                IconButton(
                                    onClick = { actionMenuSession = session },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.MoreHoriz,
                                        contentDescription = "更多操作",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    actionMenuSession?.let { target ->
        val pinned = target.id in pinnedSessionIds
        TuanJiAlertDialog(
            onDismissRequest = { actionMenuSession = null },
            title = {
                Text(
                    target.title.ifBlank { "未命名对话" },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(design.chipCorner))
                            .clickable {
                                actionMenuSession = null
                                onTogglePin(target.id)
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(if (pinned) "取消置顶" else "置顶会话", style = MaterialTheme.typography.bodyLarge)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(design.chipCorner))
                            .clickable {
                                actionMenuSession = null
                                renamingSession = target
                                renameText = target.title
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Text("重命名会话", style = MaterialTheme.typography.bodyLarge)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(design.chipCorner))
                            .clickable {
                                actionMenuSession = null
                                pendingDeleteSession = target
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                        Text("删除会话（保留已入账账单）", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { actionMenuSession = null }
                ) { Text("关闭") }
            }
        )
    }

    renamingSession?.let { s ->
        TuanJiAlertDialog(
            onDismissRequest = { renamingSession = null },
            title = { Text("重命名会话") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("会话名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = renameText.trim().isNotEmpty(),
                    shape = RoundedCornerShape(design.buttonCorner),
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        onRenameSession(s.id, renameText.trim())
                        renamingSession = null
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { renamingSession = null }
                ) { Text("取消") }
            }
        )
    }

    pendingDeleteSession?.let { s ->
        TuanJiConfirmDialog(
            title = "删除这条历史会话？",
            message = "删除「${s.title.ifBlank { "未命名对话" }}」后对话记录不可恢复，但已入账的账单会完整保留。",
            onConfirm = { onDeleteSession(s.id) },
            onDismiss = { pendingDeleteSession = null }
        )
    }
}


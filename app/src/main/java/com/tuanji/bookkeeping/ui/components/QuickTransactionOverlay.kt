package com.tuanji.bookkeeping.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.EditorSavePayload
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventEditorSeed
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.screens.EventEditorDialog
import com.tuanji.bookkeeping.ui.screens.TransactionDetailSheet
import com.tuanji.bookkeeping.ui.screens.TransactionEditorDialog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * 跨 Tab 原地记账/查单弹层：
 * 从首页、我的、小组件或自动记账小票唤起「记一笔 / 账单详情 / 模板套用 / 活动分账」时直接叠加在当前页之上，
 * 避免强行切到账单 Tab 造成闪切与返回后迷失上下文。
 */
@Composable
fun QuickTransactionOverlay(
    state: TuanJiUiState,
    openEditorTrigger: Int,
    templateRequested: Boolean,
    initialDate: Long?,
    initialLedger: Long?,
    onConsumeOpenEditor: () -> Unit,
    pendingTemplate: TemplateEntity?,
    onConsumedPendingTemplate: () -> Unit,
    pendingEditTxId: Long?,
    onConsumedPendingEditTx: () -> Unit,
    pendingViewTxId: Long?,
    onConsumedPendingViewTx: () -> Unit,
    onCopyAttachment: suspend (Uri) -> String?,
    onDeleteAttachment: (String) -> Unit,
    loadTransaction: suspend (Long) -> TransactionWithDetails?,
    observeOffsetTotalForTarget: (Long, Long?) -> Flow<Long>,
    recommendMemory: suspend (String, Long?, RootType) -> MemoryRecommendation,
    onSaveMemoryRule: (PreferenceRule) -> Unit,
    onSaveTemplate: (TemplateEntity, (Boolean) -> Unit) -> Unit,
    onSaveTransaction: (EditorSavePayload, (Boolean) -> Unit) -> Unit,
    onSaveEvent: (EventDraft, (Boolean) -> Unit) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onManageCategories: (RootType) -> Unit
) {
    val context = LocalContext.current

    var viewingTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var editingTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var offsetTargetTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingTx by remember { mutableStateOf<TransactionWithDetails?>(null) }
    var offsetTargetTx by remember { mutableStateOf<TransactionWithDetails?>(null) }
    var presetCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var presetRootType by rememberSaveable { mutableStateOf<RootType?>(null) }
    var presetAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var presetTemplateId by rememberSaveable { mutableStateOf<Long?>(null) }
    var presetTemplate by remember { mutableStateOf<TemplateEntity?>(null) }

    var showEventEditor by rememberSaveable { mutableStateOf(false) }
    var eventEditorSeed by remember { mutableStateOf<EventEditorSeed?>(null) }

    var creatingTemplate by rememberSaveable { mutableStateOf(false) }
    var presetDate by rememberSaveable { mutableStateOf<Long?>(null) }
    var presetLedger by rememberSaveable { mutableStateOf<Long?>(null) }

    fun resetEditorState() {
        creatingTemplate = false
        presetDate = null
        presetLedger = null
        showEditor = false
        editingTx = null
        editingTxId = null
        offsetTargetTx = null
        offsetTargetTxId = null
        presetCategoryId = null
        presetRootType = null
        presetAccountId = null
        presetTemplate = null
        presetTemplateId = null
    }

    LaunchedEffect(openEditorTrigger) {
        if (openEditorTrigger > 0) {
            resetEditorState()
            creatingTemplate = templateRequested
            presetDate = initialDate
            presetLedger = initialLedger
            showEditor = true
            onConsumeOpenEditor()
        }
    }

    LaunchedEffect(pendingTemplate) {
        val tpl = pendingTemplate ?: return@LaunchedEffect
        resetEditorState()
        presetTemplate = tpl
        presetTemplateId = tpl.id
        showEditor = true
        onConsumedPendingTemplate()
    }

    LaunchedEffect(pendingViewTxId) {
        val id = pendingViewTxId ?: return@LaunchedEffect
        viewingTxId = id
        onConsumedPendingViewTx()
    }

    LaunchedEffect(pendingEditTxId) {
        val id = pendingEditTxId ?: return@LaunchedEffect
        val loaded = loadTransaction(id)
        onConsumedPendingEditTx()
        if (loaded != null) {
            viewingTxId = null
            resetEditorState()
            editingTx = loaded
            editingTxId = loaded.transaction.id
            showEditor = true
        }
    }

    // 进程重建后按保存的 ID 重新加载编辑/冲减/模板目标
    LaunchedEffect(showEditor, editingTxId, offsetTargetTxId, presetTemplateId, state.templates) {
        if (!showEditor) return@LaunchedEffect
        val eid = editingTxId
        if (eid != null && editingTx?.transaction?.id != eid) {
            val loaded = loadTransaction(eid)
            editingTx = loaded
            if (loaded == null) editingTxId = null
        }
        val oid = offsetTargetTxId
        if (oid != null && offsetTargetTx?.transaction?.id != oid) {
            val loaded = loadTransaction(oid)
            offsetTargetTx = loaded
            if (loaded == null) offsetTargetTxId = null
        }
        val tid = presetTemplateId
        if (tid != null && presetTemplate?.id != tid) {
            val tpl = state.templates.firstOrNull { it.id == tid }
            presetTemplate = tpl
            if (tpl == null) presetTemplateId = null
        }
    }

    val catMap = remember(state.allCategories) { state.allCategories.associateBy { it.id } }
    val platMap = remember(state.allPlatforms) { state.allPlatforms.associateBy { it.id } }
    val accMap = remember(state.allPaymentAccounts) { state.allPaymentAccounts.associateBy { it.id } }
    val personMap = remember(state.allPeople) { state.allPeople.associateBy { it.id } }
    val defaultLedger = remember(state.ledgers) {
        state.ledgers.firstOrNull { it.isDefault } ?: state.ledgers.firstOrNull()
    }

    val viewingTx by produceState<TransactionWithDetails?>(initialValue = null, viewingTxId) {
        val id = viewingTxId
        value = id?.let { loadTransaction(it) }
        if (id != null && id == viewingTxId && value == null) {
            viewingTxId = null
            Toast.makeText(context, "这笔账单已不存在", Toast.LENGTH_SHORT).show()
        }
    }
    val viewingLinkedOriginalState by produceState<Pair<Boolean, TransactionWithDetails?>>(
        initialValue = (viewingTx?.transaction?.offsetTargetId == null) to null,
        viewingTx?.transaction?.offsetTargetId
    ) {
        val targetId = viewingTx?.transaction?.offsetTargetId
        value = if (targetId == null) true to null else true to loadTransaction(targetId)
    }
    val viewingOffsetFlow = remember(viewingTx?.transaction?.id) {
        viewingTx?.let { observeOffsetTotalForTarget(it.transaction.id, null) } ?: flowOf(0L)
    }
    val viewingOffsetTotal by viewingOffsetFlow.collectAsStateWithLifecycle(initialValue = 0L)

    val viewingTxValue = viewingTx
    if (viewingTxValue != null) {
        TransactionDetailSheet(
            item = viewingTxValue,
            catMap = catMap,
            platMap = platMap,
            accMap = accMap,
            personMap = personMap,
            offsetTotalCents = viewingOffsetTotal,
            linkedOriginal = viewingLinkedOriginalState.second,
            linkedOriginalLoaded = viewingLinkedOriginalState.first,
            onDismiss = { viewingTxId = null },
            onEdit = {
                viewingTxId = null
                resetEditorState()
                editingTx = viewingTxValue
                editingTxId = viewingTxValue.transaction.id
                showEditor = true
            },
            onCreateOffset = {
                viewingTxId = null
                resetEditorState()
                offsetTargetTx = viewingTxValue
                offsetTargetTxId = viewingTxValue.transaction.id
                showEditor = true
            },
            onRecordSimilar = {
                val t = viewingTxValue.transaction
                viewingTxId = null
                resetEditorState()
                presetCategoryId = t.categoryId
                presetRootType = t.rootType
                presetAccountId = t.paymentAccountId
                showEditor = true
            },
            onDelete = {
                onDeleteTransaction(viewingTxValue.transaction)
                viewingTxId = null
            }
        )
    }

    val editorTargetsReady =
        (editingTxId == null || editingTx?.transaction?.id == editingTxId) &&
            (offsetTargetTxId == null || offsetTargetTx?.transaction?.id == offsetTargetTxId) &&
            (presetTemplateId == null || presetTemplate?.id == presetTemplateId)
    if (showEditor && editorTargetsReady) {
        TransactionEditorDialog(
            state = state,
            editing = editingTx,
            offsetTarget = offsetTargetTx,
            initialCategoryId = presetCategoryId,
            initialRootType = presetRootType,
            initialAccountId = presetAccountId,
            initialDateMillis = presetDate,
            initialLedgerId = presetLedger?.takeIf { id -> state.ledgers.any { it.id == id } } ?: defaultLedger?.id,
            initialTemplate = presetTemplate,
            onOpenEventEditor = { seed ->
                resetEditorState()
                eventEditorSeed = seed
                showEventEditor = true
            },
            onCopyAttachment = onCopyAttachment,
            onDeleteAttachment = onDeleteAttachment,
            loadTransaction = loadTransaction,
            observeOffsetTotalForTarget = observeOffsetTotalForTarget,
            onDismiss = { resetEditorState() },
            onDelete = { tx -> onDeleteTransaction(tx) },
            onManageCategories = onManageCategories,
            loadMemoryRecommendation = recommendMemory,
            onSaveMemoryRule = onSaveMemoryRule,
            onSaveTemplate = { onSaveTemplate(it) {} },
            createTemplate = if (creatingTemplate) onSaveTemplate else null,
            onSave = { payload, onResult ->
                onSaveTransaction(payload) { ok ->
                    onResult(ok)
                    if (ok) resetEditorState()
                }
            },
            onSaveAndContinue = { payload, onResult ->
                onSaveTransaction(payload) { ok -> onResult(ok) }
            }
        )
    }

    val activeEventSeed = eventEditorSeed
    if (showEventEditor && activeEventSeed != null) {
        EventEditorDialog(
            state = state,
            seed = activeEventSeed,
            editingEvent = null,
            onDismiss = {
                showEventEditor = false
                eventEditorSeed = null
            },
            onSave = { draft, onResult ->
                onSaveEvent(draft, onResult)
            }
        )
    }
}

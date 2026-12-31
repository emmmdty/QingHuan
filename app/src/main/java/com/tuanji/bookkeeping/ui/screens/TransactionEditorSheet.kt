package com.tuanji.bookkeeping.ui.screens

import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.ButtonDefaults
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.tuanji.bookkeeping.ui.theme.TuanJiFilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import kotlin.math.abs
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.CalculatorEvaluator
import com.tuanji.bookkeeping.domain.EditorSavePayload
import com.tuanji.bookkeeping.domain.EventEditorSeed
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.domain.toDirectionOrNull
import com.tuanji.bookkeeping.domain.toDraftOffsetKind
import com.tuanji.bookkeeping.domain.toDraftRootType
import com.tuanji.bookkeeping.engine.memory.AliasStatus
import com.tuanji.bookkeeping.engine.memory.FieldRecommendation
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.LocalAttachmentImage
import com.tuanji.bookkeeping.ui.components.LocalToday
import com.tuanji.bookkeeping.ui.components.displayLabel
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiDateSelectorRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.ZoneId
import com.tuanji.bookkeeping.core.model.TimePrecision


enum class TransactionMood(val code: String, val emoji: String, val label: String) {
    HAPPY("HAPPY", "😊", "值了"),
    NEUTRAL("NEUTRAL", "😐", "平静"),
    REGRET("REGRET", "😣", "剁手");

    companion object {
        fun fromCode(code: String): TransactionMood? = entries.firstOrNull { it.code == code }
    }
}

private enum class EditorSubPicker {
    DATE, ACCOUNT, LEDGER, PERSON, PLATFORM_MERCHANT, AMORTIZATION, PHOTOS, TRANSFER_ACCOUNT, MORE
}

private fun <T> savedStateListSaver(): Saver<SnapshotStateList<T>, ArrayList<T>> = Saver(
    save = { ArrayList(it) },
    restore = { mutableStateListOf<T>().apply { addAll(it) } }
)

@Composable
private fun EditorWindow(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        CompositionLocalProvider(LocalDensity provides density, content = content)
    }
}

/**
 * 第 3 层：高效率记账面板（参考 Z有钱：5 列图标分类网格 + 单行快捷芯片条 + 底部自绘计算器键盘）
 * - 二级维度（账户/日期/关联人/平台商户/多选账本/照片）收进点击芯片触发的次级弹层，彻底消除纵向平铺长表单。
 * - 默认使用自绘计算器键盘（支持 + / - 凑单直算），点备注时自动隐藏计算器让位给系统输入法。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorDialog(
    state: TuanJiUiState,
    editing: TransactionWithDetails?,
    offsetTarget: TransactionWithDetails? = null,
    initialCategoryId: Long? = null,
    initialRootType: RootType? = null,
    initialAccountId: Long? = null,
    initialDateMillis: Long? = null,
    initialLedgerId: Long? = null,
    initialTemplate: TemplateEntity? = null,
    onOpenEventEditor: ((EventEditorSeed) -> Unit)? = null,
    onCopyAttachment: suspend (Uri) -> String?,
    onDeleteAttachment: (String) -> Unit = {},
    loadTransaction: suspend (Long) -> TransactionWithDetails?,
    observeOffsetTotalForTarget: (Long, Long?) -> Flow<Long>,
    onDismiss: () -> Unit,
    onDelete: ((TransactionEntity) -> Unit)? = null,
    onManageCategories: ((RootType) -> Unit)? = null,
    loadMemoryRecommendation: suspend (String, Long?, RootType) -> MemoryRecommendation = { _, _, _ -> MemoryRecommendation() },
    onSaveMemoryRule: (PreferenceRule) -> Unit = {},
    onSaveTemplate: (TemplateEntity) -> Unit = {},
    createTemplate: ((TemplateEntity, (Boolean) -> Unit) -> Unit)? = null,
    onSave: (EditorSavePayload, (Boolean) -> Unit) -> Unit,
    onSaveAndContinue: ((EditorSavePayload, (Boolean) -> Unit) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val density = LocalDensity.current

    val keyId = editing?.transaction?.id ?: -1L
    val offsetTargetIdToLoad = editing?.transaction?.offsetTargetId
    var offsetTargetLoaded by remember(offsetTargetIdToLoad) { mutableStateOf(offsetTargetIdToLoad == null) }
    val loadedOffsetTarget by produceState<TransactionWithDetails?>(initialValue = null, offsetTargetIdToLoad) {
        if (offsetTargetIdToLoad == null) {
            value = null
            offsetTargetLoaded = true
        } else {
            value = loadTransaction(offsetTargetIdToLoad)
            offsetTargetLoaded = true
        }
    }
    val effectiveOffsetTarget: TransactionWithDetails? = offsetTarget ?: loadedOffsetTarget
    val isOffsetMode = offsetTarget != null || offsetTargetIdToLoad != null
    val offsetTotalFlow = remember(effectiveOffsetTarget?.transaction?.id, editing?.transaction?.id, isOffsetMode) {
        val target = effectiveOffsetTarget?.transaction
        if (!isOffsetMode || target == null) {
            flowOf(0L)
        } else {
            observeOffsetTotalForTarget(target.id, editing?.transaction?.id?.takeIf { it > 0L })
        }
    }
    val existingOffsetTotal by offsetTotalFlow.collectAsStateWithLifecycle(initialValue = 0L)
    val maxOffsetCents = remember(effectiveOffsetTarget?.transaction?.amountCents, existingOffsetTotal, isOffsetMode) {
        if (!isOffsetMode) Long.MAX_VALUE
        else ((effectiveOffsetTarget?.transaction?.amountCents ?: 0L) - existingOffsetTotal).coerceAtLeast(0L)
    }

    var rootType by rememberSaveable(keyId, initialRootType?.name) {
        mutableStateOf(
            when {
                isOffsetMode -> RootType.EXPENSE
                editing != null -> editing.transaction.rootType
                initialTemplate != null -> initialTemplate.rootType
                initialRootType != null -> initialRootType
                else -> RootType.EXPENSE
            }
        )
    }
    var offsetKind by rememberSaveable(keyId) {
        mutableStateOf(editing?.transaction?.offsetKind ?: OffsetKind.REFUND)
    }
    var exprText by rememberSaveable(keyId) {
        mutableStateOf(
            editing?.transaction?.amountCents?.let { FormatUtils.formatPlainYuan(it) }
                ?: initialTemplate?.amountCents?.let { FormatUtils.formatPlainYuan(it) }
                ?: ""
        )
    }
    var amountError by rememberSaveable { mutableStateOf<String?>(null) }
    var occurredAtMillis by rememberSaveable(keyId, initialDateMillis) {
        mutableLongStateOf(editing?.transaction?.occurredAtMillis ?: initialDateMillis ?: System.currentTimeMillis())
    }

    val l1Categories = remember(state.categories, rootType) {
        state.categories.filter { it.rootType == rootType && it.parentId == null }
    }
    val l2ByParent = remember(state.categories) {
        state.categories.filter { it.parentId != null }.groupBy { it.parentId!! }
    }

    val editingIsPendingCategory = editing != null &&
        PendingCategories.isPendingCategoryId(editing.transaction.categoryId)

    var selectedL1Id by rememberSaveable(keyId, initialCategoryId) {
        val seedCatId = editing?.transaction?.categoryId
            ?.takeUnless { PendingCategories.isPendingCategoryId(it) }
            ?: initialCategoryId
            ?: effectiveOffsetTarget?.transaction?.categoryId
                ?.takeUnless { PendingCategories.isPendingCategoryId(it) }
            ?: initialTemplate?.categoryId
        val existingCat = state.allCategories.firstOrNull { it.id == seedCatId }
        val initL1: Long? = if (editingIsPendingCategory) {
            null
        } else {
            existingCat?.parentId ?: existingCat?.id ?: l1Categories.firstOrNull()?.id
        }
        mutableStateOf(initL1)
    }
    val l2Categories = remember(l2ByParent, selectedL1Id) {
        selectedL1Id?.let { l2ByParent[it] }.orEmpty()
    }
    var selectedCategoryId by rememberSaveable(keyId, initialCategoryId) {
        val initCat = if (editingIsPendingCategory) {
            PendingCategories.idFor(editing!!.transaction.rootType)
        } else {
            editing?.transaction?.categoryId
                ?: initialCategoryId
                ?: effectiveOffsetTarget?.transaction?.categoryId
                ?: initialTemplate?.categoryId
                ?: l2Categories.firstOrNull()?.id
                ?: l1Categories.firstOrNull()?.id
                ?: 0L
        }
        mutableStateOf(initCat)
    }
    // 两步渐进记一笔：新建无预设分类时先全屏展出一级分类（不弹键盘）；点选一级后再进入二级胶囊 + 备注 + 数字键盘。
    var pickingL1 by rememberSaveable(keyId, initialCategoryId) {
        mutableStateOf(
            editing == null &&
                !isOffsetMode &&
                initialCategoryId == null &&
                initialTemplate == null &&
                !editingIsPendingCategory
        )
    }

    var selectedAccountId by rememberSaveable(keyId, initialAccountId) {
        val initAcc = if (editing != null) editing.transaction.paymentAccountId
        else initialAccountId
            ?: effectiveOffsetTarget?.transaction?.paymentAccountId
            ?: initialTemplate?.paymentAccountId?.takeIf { id -> state.paymentAccounts.any { it.id == id } }
            ?: state.lastPaymentAccountId?.takeIf { id -> state.paymentAccounts.any { it.id == id } }
        mutableStateOf(initAcc)
    }
    val selectedLedgerIds = rememberSaveable(
        keyId,
        initialLedgerId,
        offsetTarget?.transaction?.id,
        saver = savedStateListSaver<Long>()
    ) {
        mutableStateListOf<Long>().apply {
            if (editing != null) {
                addAll(editing.ledgers.map { it.id })
            } else if (offsetTarget != null) {
                addAll(offsetTarget.ledgers.map { it.id })
            } else {
                val templateLedgerId = initialTemplate?.ledgerId?.takeIf { id -> state.ledgers.any { it.id == id } }
                val targetId = templateLedgerId
                    ?: initialLedgerId?.takeIf { id -> state.ledgers.any { it.id == id } }
                    ?: state.ledgers.firstOrNull { it.isDefault }?.id
                    ?: state.ledgers.firstOrNull()?.id
                targetId?.let { add(it) }
            }
        }
    }
    var selectedPersonId by rememberSaveable(keyId) {
        mutableStateOf(editing?.transaction?.personId ?: effectiveOffsetTarget?.transaction?.personId ?: initialTemplate?.personId)
    }
    var merchant by rememberSaveable(keyId) {
        mutableStateOf(
            editing?.transaction?.merchant
                ?: effectiveOffsetTarget?.transaction?.merchant
                ?: initialTemplate?.merchant.orEmpty()
        )
    }
    var selectedPlatformId by rememberSaveable(keyId) {
        mutableStateOf(editing?.transaction?.platformId ?: effectiveOffsetTarget?.transaction?.platformId ?: initialTemplate?.platformId)
    }
    var note by rememberSaveable(keyId) {
        mutableStateOf(editing?.transaction?.note ?: initialTemplate?.note.orEmpty())
    }
    val noteBringIntoViewRequester = remember { BringIntoViewRequester() }
    var noteFocused by remember { mutableStateOf(false) }
    var mood by rememberSaveable(keyId) {
        mutableStateOf(
            editing?.transaction?.mood?.takeIf { it.isNotBlank() } ?: TransactionMood.NEUTRAL.code
        )
    }
    // 新建交易默认不关联；编辑时沿用已有 id，用户可在次级选择器里改回“不关联”。
    var selectedAmortizationItemId by rememberSaveable(keyId) {
        mutableStateOf(editing?.transaction?.amortizationItemId)
    }

    val attachmentPaths = rememberSaveable(keyId, saver = savedStateListSaver<String>()) {
        mutableStateListOf<String>().apply {
            editing?.attachments?.forEach { add(it.localPath) }
        }
    }
    // 仅记录本次编辑中新复制进私有目录的附件；取消/移除时清理，避免孤儿文件。
    val copiedAttachmentPaths = rememberSaveable(
        keyId,
        saver = savedStateListSaver<String>()
    ) { mutableStateListOf<String>() }
    fun deleteCopiedAttachment(path: String) {
        if (copiedAttachmentPaths.remove(path)) onDeleteAttachment(path)
    }
    fun cleanupCopiedAttachments() {
        copiedAttachmentPaths.toList().forEach { path ->
            onDeleteAttachment(path)
        }
        copiedAttachmentPaths.clear()
    }

    var activeSubPicker by rememberSaveable { mutableStateOf<EditorSubPicker?>(null) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var isSavePending by remember(keyId) { mutableStateOf(false) }

    // A17：账户互转、活动分账入口与保存常用模板
    val templateOnly = createTemplate != null
    val canUseTransfer = editing == null && !isOffsetMode && !templateOnly
    var transferEnabled by rememberSaveable(keyId) { mutableStateOf(editing?.transaction?.transferAccountId != null) }
    var transferTargetId by rememberSaveable(keyId) { mutableStateOf(editing?.transaction?.transferAccountId) }
    var showSaveTemplateDialog by rememberSaveable { mutableStateOf(false) }
    var templateNameInput by rememberSaveable { mutableStateOf("") }
    val transferCategoryId = remember(state.categories) { resolveTransferCategoryId(state.categories) }

    // A12：本地习惯预填、字段依据与“这次不记住”。用户手动改过的字段不再被推荐覆盖。
    var rememberForLearning by rememberSaveable(keyId) { mutableStateOf(true) }
    val memoryTouchedFields = remember(keyId) { mutableSetOf<MemoryField>() }
    val appliedRecommendations = remember(keyId) { mutableStateMapOf<MemoryField, String>() }
    var memoryRecommendation by remember(keyId) { mutableStateOf<MemoryRecommendation?>(null) }
    var showMemoryBasisDialog by remember { mutableStateOf(false) }
    var lastAutoCanonicalMerchant by remember(keyId) { mutableStateOf<String?>(null) }

    fun markFieldTouched(field: MemoryField) {
        memoryTouchedFields.add(field)
        appliedRecommendations.remove(field)
    }

    LaunchedEffect(merchant, rootType, selectedLedgerIds.toList(), editing, initialTemplate) {
        if (editing != null || isOffsetMode || initialTemplate != null || merchant.isBlank()) {
            if (merchant.isBlank()) {
                memoryRecommendation = null
                appliedRecommendations.clear()
            }
            return@LaunchedEffect
        }
        delay(220)
        val recommendation = loadMemoryRecommendation(merchant, selectedLedgerIds.singleOrNull(), rootType)
        val canonicalMerchant = recommendation.canonicalMerchant
        // 个人词典唯一别名：自动规范为词典里的规范商户，并可在依据弹窗中查看。
        if (recommendation.aliasStatus == AliasStatus.RESOLVED &&
            canonicalMerchant != null &&
            canonicalMerchant != merchant &&
            lastAutoCanonicalMerchant != merchant
        ) {
            lastAutoCanonicalMerchant = canonicalMerchant
            merchant = canonicalMerchant
            return@LaunchedEffect
        }
        memoryRecommendation = recommendation
        recommendation.fields.forEach { (field, rec) ->
            if (!rec.prefill || rec.value == null || field in memoryTouchedFields) return@forEach
            when (field) {
                MemoryField.CATEGORY -> {
                    val cat = state.categories.firstOrNull { it.id == rec.value && it.rootType == rootType }
                    if (cat != null) {
                        selectedL1Id = cat.parentId ?: cat.id
                        selectedCategoryId = cat.id
                        appliedRecommendations[field] = rec.reason
                    }
                }
                MemoryField.PLATFORM -> {
                    val platform = state.platforms.firstOrNull { it.id == rec.value }
                    if (platform != null) {
                        selectedPlatformId = platform.id
                        appliedRecommendations[field] = rec.reason
                    }
                }
                MemoryField.LEDGER -> {
                    val ledger = state.ledgers.firstOrNull { it.id == rec.value }
                    if (ledger != null && selectedLedgerIds.toList() != listOf(ledger.id)) {
                        selectedLedgerIds.clear()
                        selectedLedgerIds.add(ledger.id)
                        appliedRecommendations[field] = rec.reason
                    }
                }
                MemoryField.PAYMENT_ACCOUNT -> {
                    val account = state.paymentAccounts.firstOrNull { it.id == rec.value }
                    if (account != null && initialAccountId == null && selectedAccountId == null) {
                        selectedAccountId = account.id
                        appliedRecommendations[field] = rec.reason
                    }
                }
                MemoryField.PERSON -> Unit // 关联人只推荐不自动预填
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 6)
    ) { uris ->
        scope.launch {
            uris.forEach { uri ->
                onCopyAttachment(uri)?.let { path ->
                    attachmentPaths.add(path)
                    copiedAttachmentPaths.add(path)
                }
            }
        }
    }

    fun switchRootType(newType: RootType) {
        if (rootType == newType && !(newType != RootType.EXCLUDED && transferEnabled)) return
        if (newType != RootType.EXCLUDED) {
            transferEnabled = false
            transferTargetId = null
        }
        rootType = newType
        val nextL1 = state.categories.firstOrNull { it.rootType == newType && it.parentId == null }
        selectedL1Id = nextL1?.id
        val nextL2 = nextL1?.id?.let { l2ByParent[it]?.firstOrNull() }
        selectedCategoryId = nextL2?.id ?: nextL1?.id ?: 0L
        if (editing == null && !isOffsetMode && !templateOnly && initialCategoryId == null) {
            pickingL1 = true
        }
    }

    fun buildValidatedPayload(): EditorSavePayload? {
        val cents = CalculatorEvaluator.evaluateToCents(exprText)
        if (cents == null || cents <= 0L) {
            amountError = "请输入大于 0 的金额"
            return null
        }
        val ledgerIds = selectedLedgerIds.toList()
        val attachments = attachmentPaths.toList()
        val excluded = appliedRecommendations.keys.toSet()
        val existing = editing?.transaction
        val draftId = existing?.let { ex ->
            ex.sourceDraftId?.takeIf { it.isNotBlank() }?.let { DraftId(it) }
                ?: ex.stableId.takeIf { it.isNotBlank() }?.let { DraftId(it) }
                ?: DraftId("edit-${ex.id}")
        } ?: DraftId.random()
        val occurredAt = TransactionDraftFactory.draftTimeOf(occurredAtMillis, TimePrecision.SECOND)
        val existingId = existing?.id?.takeIf { it > 0L }
        val stableId = existing?.stableId?.takeIf { it.isNotBlank() }
        val sourceDraftId = existing?.sourceDraftId?.takeIf { it.isNotBlank() }
        val createdByAi = existing?.createdByAi ?: false
        val createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis()
        fun userEvidence(value: Long?): FieldEvidence<Long> = TransactionDraftFactory.userEvidence(value)

        if (isOffsetMode) {
            val target = effectiveOffsetTarget?.transaction
            if (target == null) {
                amountError = "关联的原支出不存在"
                return null
            }
            if (cents > maxOffsetCents) {
                amountError = "最多可冲减 ${FormatUtils.formatYuan(maxOffsetCents)}"
                return null
            }
            amountError = null
            val draft = TransactionDraft(
                draftId = draftId,
                source = DraftSource.MANUAL,
                status = DraftStatus.CONFIRMED,
                occurredAt = occurredAt,
                amountCents = userEvidence(cents),
                rootType = TransactionDraftFactory.userEvidence(DraftRootType.EXPENSE),
                direction = TransactionDraftFactory.userEvidence(Direction.EXPENSE),
                category = TransactionDraftFactory.userEvidence(CategoryAssignment.Resolved(target.categoryId)),
                ledgerIds = TransactionDraftFactory.userEvidence(ledgerIds),
                merchant = TransactionDraftFactory.userEvidence(target.merchant),
                platformId = userEvidence(target.platformId),
                paymentAccountId = userEvidence(selectedAccountId),
                personId = userEvidence(target.personId),
                note = note.trim(),
                mood = mood,
                amortizationItemId = existing?.amortizationItemId,
                offsetTargetId = target.id,
                offsetKind = offsetKind?.toDraftOffsetKind(),
                attachmentPaths = attachments,
                existingTransactionId = existingId,
                stableId = stableId,
                sourceDraftId = sourceDraftId,
                createdByAi = createdByAi,
                createdAtMillis = createdAtMillis
            )
            return EditorSavePayload(
                draft = draft,
                rememberForLearning = rememberForLearning,
                excludedFromLearning = excluded
            )
        }
        if (transferEnabled) {
            val fromId = selectedAccountId
            val toId = transferTargetId
            when {
                fromId == null -> {
                    amountError = "请选择转出账户"
                    return null
                }
                toId == null -> {
                    amountError = "请选择转入账户"
                    return null
                }
                fromId == toId -> {
                    amountError = "转出账户与转入账户不能相同"
                    return null
                }
            }
            amountError = null
            val draft = TransactionDraft(
                draftId = draftId,
                source = DraftSource.MANUAL,
                status = DraftStatus.CONFIRMED,
                occurredAt = occurredAt,
                amountCents = userEvidence(cents),
                rootType = TransactionDraftFactory.userEvidence(DraftRootType.EXCLUDED),
                direction = FieldEvidence(),
                category = TransactionDraftFactory.userEvidence(CategoryAssignment.Resolved(transferCategoryId)),
                ledgerIds = TransactionDraftFactory.userEvidence(ledgerIds),
                merchant = TransactionDraftFactory.userEvidence(merchant.trim()),
                platformId = FieldEvidence(),
                paymentAccountId = userEvidence(fromId),
                personId = FieldEvidence(),
                note = note.trim(),
                mood = mood,
                amortizationItemId = existing?.amortizationItemId,
                transferAccountId = toId,
                attachmentPaths = attachments,
                existingTransactionId = existingId,
                stableId = stableId,
                sourceDraftId = sourceDraftId,
                createdByAi = createdByAi,
                createdAtMillis = createdAtMillis
            )
            return EditorSavePayload(
                draft = draft,
                rememberForLearning = false,
                excludedFromLearning = excluded
            )
        }
        val finalCatId = if (selectedCategoryId != 0L) {
            selectedCategoryId
        } else {
            l2Categories.firstOrNull()?.id ?: l1Categories.firstOrNull()?.id ?: 0L
        }
        if (finalCatId == 0L) {
            amountError = "请先选择一个分类"
            return null
        }
        amountError = null
        val draftRootType = rootType.toDraftRootType()
        val draftDirection = draftRootType.toDirectionOrNull()
        val draft = TransactionDraft(
            draftId = draftId,
            source = DraftSource.MANUAL,
            status = DraftStatus.CONFIRMED,
            occurredAt = occurredAt,
            amountCents = userEvidence(cents),
            rootType = TransactionDraftFactory.userEvidence(draftRootType),
            direction = draftDirection?.let { TransactionDraftFactory.userEvidence(it) } ?: FieldEvidence(),
            category = TransactionDraftFactory.userEvidence(CategoryAssignment.Resolved(finalCatId)),
            ledgerIds = TransactionDraftFactory.userEvidence(ledgerIds),
            merchant = TransactionDraftFactory.userEvidence(merchant.trim()),
            platformId = userEvidence(selectedPlatformId),
            paymentAccountId = userEvidence(selectedAccountId),
            personId = userEvidence(selectedPersonId),
            note = note.trim(),
            mood = mood,
            amortizationItemId = selectedAmortizationItemId,
            attachmentPaths = attachments,
            existingTransactionId = existingId,
            stableId = stableId,
            sourceDraftId = sourceDraftId,
            createdByAi = createdByAi,
            createdAtMillis = createdAtMillis
        )
        return EditorSavePayload(
            draft = draft,
            rememberForLearning = rememberForLearning,
            excludedFromLearning = excluded
        )
    }

    val selectedLedgerNames = remember(selectedLedgerIds.toList(), state.ledgers) {
        state.ledgers.filter { it.id in selectedLedgerIds }.map { it.name }
    }
    val today = LocalToday.current.value
    val dateShortLabel = remember(occurredAtMillis, today) {
        val d = FormatUtils.toLocalDate(occurredAtMillis)
        when (d) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            today.minusDays(2) -> "前天"
            else -> "${d.monthValue}/${d.dayOfMonth}"
        }
    }
    val selectedAccountName = remember(selectedAccountId, state.allPaymentAccounts) {
        selectedAccountId?.let { id -> state.allPaymentAccounts.firstOrNull { it.id == id }?.name }
    }
    val transferTargetName = remember(transferTargetId, state.allPaymentAccounts) {
        transferTargetId?.let { id -> state.allPaymentAccounts.firstOrNull { it.id == id }?.name }
    }
    val selectedPersonName = remember(selectedPersonId, state.allPeople) {
        selectedPersonId?.let { id -> state.allPeople.firstOrNull { it.id == id }?.name }
    }
    val selectedPlatformName = remember(selectedPlatformId, state.allPlatforms) {
        selectedPlatformId?.let { id -> state.allPlatforms.firstOrNull { it.id == id }?.name }
    }

    val hasPendingOp = CalculatorEvaluator.hasPendingOperator(exprText)
    val evaluatedPreviewCents = if (hasPendingOp) CalculatorEvaluator.evaluateToCents(exprText) else null

    val containerSize = LocalWindowInfo.current.containerSize
    val windowWidthDp = with(density) { containerSize.width.toDp() }
    val windowHeightDp = with(density) { containerSize.height.toDp() }
    val landscape = windowWidthDp >= 600.dp && windowWidthDp > windowHeightDp
    val largeText = density.fontScale > 1.25f
    val pinAmount = landscape || largeText || windowHeightDp < 780.dp || isOffsetMode ||
        exprText.length > 10 || memoryRecommendation != null
    val maxSheetHeight = windowHeightDp * if (landscape) 0.98f else 0.94f
    val memoryBannerText = when {
        memoryRecommendation?.aliasStatus == AliasStatus.AMBIGUOUS ->
            "个人词典别名对应多个目标：${memoryRecommendation?.aliasCandidates?.joinToString(" / ").orEmpty()}，请直接输入完整名称"
        appliedRecommendations.isNotEmpty() ->
            "已按本地习惯预填：${appliedRecommendations.keys.joinToString("、") { it.displayLabel() }}"
        (memoryRecommendation?.fields?.isNotEmpty() == true) ->
            "本地习惯有 ${memoryRecommendation?.fields?.size} 项候选可参考"
        else -> ""
    }
    val totalGridItems = l1Categories.size + if (onManageCategories != null) 1 else 0
    // 以选中态四字分类的实际宽度留位，避免窄屏大字号下所有分类都只剩前三字。
    val labelSize = androidx.compose.ui.text.rememberTextMeasurer().measure(
        "餐饮美食", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        softWrap = false
    ).size
    val formWidth = if (landscape) windowWidthDp * (1.1f / 2.1f) else windowWidthDp
    val gridColumns = with(density) {
        val cell = maxOf(labelSize.width.toDp() + 4.dp, 48.dp)
        ((formWidth - 20.dp + 4.dp) / (cell + 4.dp)).toInt().coerceIn(1, if (largeText) 3 else 5)
    }
    val gridRows = ((totalGridItems + gridColumns - 1) / gridColumns)
        .coerceIn(1, if (l2Categories.isEmpty()) 3 else 2)
    val rowHeight = 52.dp + with(density) { labelSize.height.toDp() }
    val categoryGridHeight = (rowHeight + 6.dp) * gridRows + 2.dp

    fun draftFields(): String = listOf(
        exprText, note, merchant, mood, rootType.name, selectedCategoryId.toString(),
        selectedAccountId.toString(), selectedLedgerIds.toList().toString(), selectedPlatformId.toString(),
        selectedPersonId.toString(), occurredAtMillis.toString(), attachmentPaths.toList().toString(),
        transferTargetId.toString(), transferEnabled.toString(), offsetKind.name, selectedAmortizationItemId.toString()
    ).joinToString("\u001F")
    var savedFields by rememberSaveable(keyId) { mutableStateOf(draftFields()) }
    var confirmDiscard by rememberSaveable(keyId) { mutableStateOf(false) }

    fun cancelEditorAndDismiss() {
        cleanupCopiedAttachments()
        onDismiss()
    }

    fun requestTemplateName() {
        val cents = CalculatorEvaluator.evaluateToCents(exprText)
        if (cents == null || cents <= 0L) {
            amountError = "请先输入模板金额"
        } else {
            val catName = state.categories.firstOrNull { it.id == selectedCategoryId }?.name
                ?: state.categories.firstOrNull { it.id == selectedL1Id }?.name
                ?: "常用"
            templateNameInput = merchant.ifBlank { catName }
            showSaveTemplateDialog = true
        }
    }

    fun hasUnsavedDraftChanges(): Boolean {
        if (editing != null) return draftFields() != savedFields
        return exprText.isNotBlank() ||
            note.isNotBlank() ||
            merchant.isNotBlank() ||
            attachmentPaths.isNotEmpty() ||
            transferEnabled
    }

    fun requestClose(fromSystemBack: Boolean = false) {
        when {
            isSavePending -> return
            activeSubPicker != null -> activeSubPicker = null
            fromSystemBack &&
                !pickingL1 &&
                editing == null &&
                !isOffsetMode &&
                !transferEnabled &&
                !editingIsPendingCategory &&
                exprText.isEmpty() &&
                note.isBlank() -> {
                pickingL1 = true
            }
            hasUnsavedDraftChanges() -> {
                confirmDiscard = true
            }
            else -> {
                cancelEditorAndDismiss()
            }
        }
    }
    if (confirmDiscard) {
        TuanJiAlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("放弃未保存的内容？") },
            text = { Text("退出后，本次填写的内容会丢失。") },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        confirmDiscard = false
                        cancelEditorAndDismiss()
                    }
                ) { Text("放弃修改", maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("继续填写") }
            }
        )
    }

    EditorWindow(onDismissRequest = { requestClose(fromSystemBack = true) }) {
        val focusManager = LocalFocusManager.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                .clickable(onClick = { requestClose() }),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .wrapContentHeight()
                    .heightIn(max = maxSheetHeight)
                    .clickable(enabled = false) {}
                    .imePadding(),
                shape = RoundedCornerShape(topStart = LocalTuanJiDesign.current.dialogCorner, topEnd = LocalTuanJiDesign.current.dialogCorner),
                color = MaterialTheme.colorScheme.surface
            ) {
                val imeBottom = WindowInsets.ime.getBottom(density)
                val isImeVisible = imeBottom > 0
                val inL1PickStep = pickingL1 && !isOffsetMode && !transferEnabled && !editingIsPendingCategory && l1Categories.isNotEmpty()
                LaunchedEffect(noteFocused, imeBottom, note) {
                    if (noteFocused && isImeVisible) {
                        androidx.compose.runtime.withFrameNanos { }
                        noteBringIntoViewRequester.bringIntoView()
                    }
                }
                val showKeys = !isImeVisible && !inL1PickStep
                val formScroll = rememberScrollState()
                val form: @Composable (Modifier) -> Unit = { formModifier ->
                    Column(
                        formModifier
                            .testTag("editor-form")
                            .verticalScroll(formScroll)
                            .padding(bottom = if (isImeVisible || !inL1PickStep) 4.dp else 12.dp)
                    ) {
                        // Top Bar: Ledger dropdown (left) + RootType segmented pill (center/right) + Close
                        val compactTopBar = windowWidthDp < 370.dp || largeText
                        val selectedLedgerLabel = remember(selectedLedgerNames, isOffsetMode, compactTopBar) {
                            compactLedgerChipLabel(selectedLedgerNames, isOffsetMode, compact = windowWidthDp < 330.dp || largeText)
                        }
                        val splitHeader = largeText || windowWidthDp < 330.dp
                        val closeButton: @Composable () -> Unit = {
                            IconButton(onClick = { requestClose() }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                            }
                        }
                        val canReturnToL1 = !inL1PickStep && !isOffsetMode && !transferEnabled && !editingIsPendingCategory
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            horizontalArrangement = if (splitHeader) Arrangement.Center else Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = if (splitHeader) Modifier.fillMaxWidth() else Modifier,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canReturnToL1) {
                                    // 第 2 步左上角直接放「←」返回一级分类（顺手且零寻找成本），账本收进下方快捷属性条
                                    IconButton(
                                        onClick = {
                                            focusManager.clearFocus()
                                            pickingL1 = true
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "返回选分类",
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                } else {
                                    TuanJiActionPill(
                                        text = selectedLedgerLabel,
                                        enabled = !isOffsetMode,
                                        onClick = { activeSubPicker = EditorSubPicker.LEDGER },
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        trailingIcon = Icons.Rounded.KeyboardArrowDown,
                                        trailingIconDescription = "选账本",
                                        textStyle = MaterialTheme.typography.labelLarge,
                                        horizontalPadding = 9.dp
                                    )
                                }
                                if (splitHeader) closeButton()
                            }

                            // 顶部选择器：iOS 精致分段滑块条
                            if (isOffsetMode) {
                                com.tuanji.bookkeeping.ui.theme.TuanJiSegmentedControl(
                                    options = OffsetKind.entries,
                                    selectedOption = offsetKind,
                                    label = { it.label },
                                    onSelect = { offsetKind = it }
                                )
                            } else {
                                com.tuanji.bookkeeping.ui.theme.TuanJiSegmentedControl(
                                    options = RootType.entries,
                                    selectedOption = rootType,
                                    label = { rt ->
                                        when (rt) {
                                            RootType.EXPENSE -> "支出"
                                            RootType.INCOME -> "收入"
                                            RootType.EXCLUDED -> "不计"
                                        }
                                    },
                                    onSelect = { switchRootType(it) },
                                    modifier = Modifier.testTag("editor-root-tabs").pointerInput(rootType) {
                                        val threshold = 24.dp.toPx()
                                        var drag = 0f
                                        detectHorizontalDragGestures(
                                            onDragStart = { drag = 0f },
                                            onHorizontalDrag = { _, delta -> drag += delta },
                                            onDragEnd = {
                                                if (abs(drag) >= threshold) {
                                                    val next = rootType.ordinal + if (drag < 0) 1 else -1
                                                    RootType.entries.getOrNull(next)?.let { switchRootType(it) }
                                                }
                                            }
                                        )
                                    }
                                )
                            }

                            if (!splitHeader) closeButton()
                        }

                        if (inL1PickStep) {
                            // === 第 1 步：只展示完整一级分类（不弹出键盘与次级项），多分类也能一目了然 ===
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "先选${rootType.label}分类",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (canUseTransfer && rootType == RootType.EXCLUDED) {
                                    TuanJiActionPill(
                                        text = "账户互转",
                                        leadingIcon = Icons.Rounded.SwapHoriz,
                                        onClick = { activeSubPicker = EditorSubPicker.TRANSFER_ACCOUNT },
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        horizontalPadding = 10.dp,
                                        verticalPadding = 5.dp
                                    )
                                }
                            }
                            val allL1Rows = ((totalGridItems + gridColumns - 1) / gridColumns).coerceAtLeast(1)
                            val fullL1Height = minOf(
                                (rowHeight + 10.dp) * allL1Rows + 12.dp,
                                maxSheetHeight * 0.68f
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(gridColumns),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(fullL1Height)
                                    .padding(horizontal = 10.dp),
                                contentPadding = PaddingValues(top = 6.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(l1Categories, key = { it.id }) { cat ->
                                    val isSelected = selectedL1Id == cat.id
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .height(rowHeight)
                                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                            .clickable {
                                                focusManager.clearFocus()
                                                markFieldTouched(MemoryField.CATEGORY)
                                                selectedL1Id = cat.id
                                                val children = l2ByParent[cat.id].orEmpty()
                                                selectedCategoryId = if (children.any { it.id == selectedCategoryId }) {
                                                    selectedCategoryId
                                                } else {
                                                    children.firstOrNull()?.id ?: cat.id
                                                }
                                                pickingL1 = false
                                            }
                                            .padding(vertical = 2.dp, horizontal = 2.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(design.buttonCorner))
                                                .background(
                                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                )
                                                .border(
                                                    width = if (isSelected) LocalTuanJiDesign.current.cardBorderWidth * 2 else 0.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                    shape = RoundedCornerShape(design.buttonCorner)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CartoonIconBadge(cat.iconKey, cat.colorHex, size = 35.dp)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = cat.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (onManageCategories != null) {
                                    item(key = "manage_cats_btn") {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .height(rowHeight)
                                                .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                                .clickable { onManageCategories(rootType) }
                                                .padding(vertical = 2.dp, horizontal = 2.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(design.buttonCorner))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Settings,
                                                    contentDescription = "管理分类",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                "管理",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // === 第 2 步：已选定一级分类，收起其余一级，仅展示当前摘要 + 自适应二级胶囊 + 快捷属性 + 贴底备注/键盘 ===
                            if (isOffsetMode) {
                                val targetEntity = effectiveOffsetTarget?.transaction
                                val isLoadingTarget = targetEntity == null && !offsetTargetLoaded
                                val targetCat = targetEntity?.let { t -> state.allCategories.firstOrNull { it.id == t.categoryId } }
                                Surface(
                                    shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CartoonIconBadge(
                                            iconKey = targetCat?.iconKey ?: "other",
                                            colorHex = targetCat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(),
                                            size = 36.dp
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isLoadingTarget) {
                                                    "冲减自：正在加载原支出…"
                                                } else {
                                                    "冲减自：${targetCat?.name ?: "待分类"}${if (targetEntity?.merchant?.isNotBlank() == true) " · ${targetEntity.merchant}" else ""}"
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = when {
                                                    targetEntity != null -> "原支出 ${FormatUtils.formatYuan(targetEntity.amountCents)} · 最多可冲减 ${FormatUtils.formatYuan(maxOffsetCents)}"
                                                    isLoadingTarget -> "原支出加载中，请稍候"
                                                    else -> "关联的原支出已不存在"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (targetEntity != null || isLoadingTarget) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            if (transferEnabled && !isOffsetMode) {
                                Surface(
                                    shape = RoundedCornerShape(LocalTuanJiDesign.current.cardCorner),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "账户互转（不计收支）",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "转出：${selectedAccountName ?: "未选"} → 转入：${transferTargetName ?: "未选"}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        TextButton(onClick = {
                                            transferEnabled = false
                                            transferTargetId = null
                                            if (rootType == RootType.EXCLUDED) {
                                                rootType = RootType.EXPENSE
                                                val nextL1 = state.categories.firstOrNull { it.rootType == RootType.EXPENSE && it.parentId == null }
                                                selectedL1Id = nextL1?.id
                                                selectedCategoryId = nextL1?.id?.let { l2ByParent[it]?.firstOrNull()?.id } ?: nextL1?.id ?: 0L
                                            }
                                            pickingL1 = true
                                        }) { Text("取消转账") }
                                    }
                                }
                            }

                            if (!isOffsetMode && !transferEnabled && PendingCategories.isPendingCategoryId(selectedCategoryId)) {
                                Surface(
                                    shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 2.dp)
                                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                        .clickable { pickingL1 = true }
                                ) {
                                    Text(
                                        text = "当前为「待分类」：保存后按${rootType.label}计入总额，点此选择分类 ›",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            val inlineSummary = largeText && windowWidthDp < 330.dp && !transferEnabled &&
                                selectedL1Id != null && selectedCategoryId == selectedL1Id && l2Categories.isEmpty()
                            if (!isOffsetMode && !inlineSummary) {
                                val activeCat = state.categories.firstOrNull { it.id == selectedCategoryId }
                                    ?: state.categories.firstOrNull { it.id == selectedL1Id }
                                val activeL1 = state.categories.firstOrNull { it.id == selectedL1Id }
                                val compactSummary = largeText && !transferEnabled && activeCat?.id == activeL1?.id
                                val displayExpr = if (exprText.isEmpty()) "0.00" else exprText
                                val amountColor = when {
                                    exprText.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    rootType == RootType.EXPENSE -> ext.expenseColor
                                    rootType == RootType.INCOME -> ext.incomeColor
                                    else -> ext.excludedColor
                                }
                                Surface(
                                    shape = RoundedCornerShape(design.cardCorner),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                    border = BorderStroke(
                                        LocalTuanJiDesign.current.cardBorderWidth,
                                        if (amountError != null) MaterialTheme.colorScheme.error else ext.cardBorder.copy(alpha = 0.7f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = if (compactSummary) 5.dp else 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(design.chipCorner))
                                                .then(
                                                    if (!transferEnabled) {
                                                        Modifier.clickable(role = Role.Button) {
                                                            focusManager.clearFocus()
                                                            pickingL1 = true
                                                        }
                                                    } else Modifier
                                                )
                                                .padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            CartoonIconBadge(
                                                iconKey = activeCat?.iconKey ?: "pending_help",
                                                colorHex = activeCat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(),
                                                size = 38.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (transferEnabled) "账户互转" else (activeL1?.name ?: activeCat?.name ?: "待分类"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val subName = when {
                                                    transferEnabled -> "${selectedAccountName ?: "转出"} → ${transferTargetName ?: "转入"}"
                                                    activeCat != null && activeCat.id != activeL1?.id -> activeCat.name
                                                    else -> rootType.label
                                                }
                                                if (!compactSummary) Text(
                                                    text = subName,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (!pinAmount) Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = financialAmount("¥$displayExpr"),
                                                style = design.amountHeroStyle.copy(fontSize = 24.sp),
                                                color = amountColor,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            if (evaluatedPreviewCents != null) {
                                                Text(
                                                    text = financialAmount("= ${FormatUtils.formatYuan(evaluatedPreviewCents)}"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            } else if (amountError != null) {
                                                Text(
                                                    text = amountError!!,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 自适应宽度二级分类胶囊流（按文字宽度贴合排版，告别等宽矩形右侧大空白）
                            if (!isOffsetMode && !transferEnabled && l2Categories.isNotEmpty()) {
                                androidx.compose.runtime.key(selectedL1Id) {
                                    FlowRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        l2Categories.forEach { sub ->
                                            val picked = selectedCategoryId == sub.id
                                            Box(
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(design.chipCorner))
                                                    .selectable(picked, role = Role.RadioButton) {
                                                        focusManager.clearFocus()
                                                        markFieldTouched(MemoryField.CATEGORY)
                                                        selectedCategoryId = sub.id
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(design.chipCorner),
                                                    color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                                    border = if (picked) null else BorderStroke(0.6.dp, ext.cardBorder.copy(alpha = 0.7f))
                                                ) {
                                                    // 居中均衡胶囊：2字/3字有适度最小宽度居中不局促，4字+自然伸展，零右侧留白
                                                    Row(
                                                        modifier = Modifier
                                                            .widthIn(min = 78.dp)
                                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                                                    ) {
                                                        CartoonIconBadge(sub.iconKey, sub.colorHex, size = 22.dp)
                                                        Text(
                                                            text = sub.name,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (picked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 快捷属性芯片行（日期 / 账户 / 关联人 / 更多 + 习惯依据）
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("editor-meta")
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!isOffsetMode && memoryBannerText.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                            .clickable { showMemoryBasisDialog = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                memoryBannerText,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "依据 ›",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }

                                val hasMoreActive = transferEnabled || merchant.isNotBlank() ||
                                    selectedPlatformName != null || selectedLedgerIds.size > 1 ||
                                    selectedAmortizationItemId != null || !rememberForLearning
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (canReturnToL1) {
                                        QuickMetaChip(
                                            icon = Icons.Rounded.Book,
                                            label = selectedLedgerLabel,
                                            highlighted = selectedLedgerIds.size > 1,
                                            contentDescription = "选账本：$selectedLedgerLabel",
                                            maxWidth = if (windowWidthDp < 370.dp) 86.dp else 104.dp,
                                            onClick = { activeSubPicker = EditorSubPicker.LEDGER }
                                        )
                                    }
                                    if (!templateOnly) {
                                        QuickMetaChip(
                                            icon = Icons.Rounded.CalendarToday,
                                            label = dateShortLabel,
                                            highlighted = dateShortLabel != "今天",
                                            onClick = { activeSubPicker = EditorSubPicker.DATE }
                                        )
                                    }
                                    val accountChipLabel = when {
                                        transferEnabled -> compactTransferChipLabel(selectedAccountName, transferTargetName)
                                        else -> compactAccountChipLabel(selectedAccountName, maxChars = if (windowWidthDp < 370.dp) 4 else 5)
                                    }
                                    val accountChipDesc = when {
                                        transferEnabled -> "${selectedAccountName ?: "转出"}→${transferTargetName ?: "转入"}"
                                        else -> selectedAccountName ?: "选账户"
                                    }
                                    QuickMetaChip(
                                        icon = Icons.Rounded.AccountBalanceWallet,
                                        label = accountChipLabel,
                                        highlighted = selectedAccountName != null || transferEnabled,
                                        contentDescription = accountChipDesc,
                                        maxWidth = if (windowWidthDp < 370.dp) 96.dp else 118.dp,
                                        onClick = {
                                            activeSubPicker = if (transferEnabled) EditorSubPicker.TRANSFER_ACCOUNT else EditorSubPicker.ACCOUNT
                                        }
                                    )
                                    if (!isOffsetMode) {
                                        QuickMetaChip(
                                            icon = Icons.Rounded.Person,
                                            label = selectedPersonName ?: "关联人",
                                            highlighted = selectedPersonName != null,
                                            maxWidth = if (windowWidthDp < 370.dp) 82.dp else 104.dp,
                                            onClick = { activeSubPicker = EditorSubPicker.PERSON }
                                        )
                                    }
                                    if (canUseTransfer && rootType == RootType.EXCLUDED && !transferEnabled) {
                                        QuickMetaChip(
                                            icon = Icons.Rounded.SwapHoriz,
                                            label = "互转",
                                            highlighted = false,
                                            onClick = { activeSubPicker = EditorSubPicker.TRANSFER_ACCOUNT }
                                        )
                                    } else {
                                        QuickMetaChip(
                                            icon = Icons.Rounded.MoreHoriz,
                                            label = if (hasMoreActive) "更多·" else "更多",
                                            highlighted = hasMoreActive,
                                            onClick = { activeSubPicker = EditorSubPicker.MORE }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 微信式贴底备注输入栏：键盘弹起时 0dp 紧贴键盘顶边、单行稳定不跳行，右侧一键切回数字键盘
                val noteDock: @Composable () -> Unit = {
                    val dockBg = if (isImeVisible) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.background.copy(alpha = 0.72f)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(noteBringIntoViewRequester)
                            .testTag("editor-note"),
                        shape = RectangleShape,
                        color = dockBg
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(thickness = 0.7.dp, color = ext.cardBorder.copy(alpha = 0.65f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(design.chipCorner),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        if (noteFocused) 1.dp else 0.7.dp,
                                        if (noteFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else ext.cardBorder.copy(alpha = 0.8f)
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 42.dp)
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (note.isEmpty()) {
                                            Text(
                                                "写点备注…",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        BasicTextField(
                                            value = note,
                                            onValueChange = { note = it },
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            maxLines = 4,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onFocusChanged { noteFocused = it.isFocused }
                                                .semantics { contentDescription = "备注" }
                                        )
                                    }
                                }
                                if (!templateOnly) {
                                    val curMood = TransactionMood.fromCode(mood) ?: TransactionMood.NEUTRAL
                                    TuanJiActionPill(
                                        text = "${curMood.emoji} ${curMood.label}",
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textStyle = MaterialTheme.typography.labelSmall,
                                        horizontalPadding = 8.dp,
                                        onClick = {
                                            val entries = TransactionMood.entries
                                            mood = entries[(entries.indexOf(curMood) + 1) % entries.size].code
                                        }
                                    )
                                }
                                if (!templateOnly) {
                                    Surface(
                                        shape = RoundedCornerShape(design.buttonCorner),
                                        color = if (attachmentPaths.isNotEmpty()) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                        modifier = Modifier
                                            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                                            .clip(RoundedCornerShape(design.buttonCorner))
                                            .clickable(role = Role.Button) {
                                                if (attachmentPaths.isEmpty()) {
                                                    photoPicker.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                    )
                                                } else {
                                                    activeSubPicker = EditorSubPicker.PHOTOS
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Rounded.Image,
                                                contentDescription = "添加照片",
                                                tint = if (attachmentPaths.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            if (attachmentPaths.isNotEmpty()) {
                                                Spacer(Modifier.width(3.dp))
                                                Text(
                                                    "${attachmentPaths.size}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                                if (isImeVisible) {
                                    IconButton(
                                        onClick = { focusManager.clearFocus() },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Dialpad,
                                            contentDescription = "切回数字键盘",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                val keypad: @Composable (Modifier) -> Unit = { modifier ->
                    Column(
                        modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        if (pinAmount) {
                            val scroll = rememberScrollState()
                            LaunchedEffect(exprText, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                if (formScroll.canScrollForward && exprText.isEmpty() && !landscape) {
                                    FormScrollHint(Modifier.weight(1f))
                                } else Spacer(Modifier.weight(1f))
                                Text(
                                    financialAmount("¥${exprText.ifEmpty { "0.00" }}"),
                                    modifier = Modifier.horizontalScroll(scroll),
                                    color = when {
                                        isOffsetMode || rootType == RootType.INCOME -> ext.incomeColor
                                        rootType == RootType.EXPENSE -> ext.expenseColor
                                        else -> ext.excludedColor
                                    },
                                    style = design.amountHeroStyle.copy(fontSize = 22.sp, lineHeight = 26.sp),
                                    maxLines = 1
                                )
                            }
                            val hint = amountError ?: evaluatedPreviewCents?.let { "= ${FormatUtils.formatYuan(it)}" }
                            if (hint != null) Text(
                                hint, style = MaterialTheme.typography.labelSmall,
                                color = if (amountError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            )
                }
                        CalculatorKeypad(
                            isEditing = editing != null,
                            canDelete = editing != null && onDelete != null,
                            canSaveAndContinue = editing == null && onSaveAndContinue != null && !isOffsetMode && !templateOnly,
                            creatingTemplate = templateOnly,
                            hasPendingOp = hasPendingOp,
                            onDigit = { ch ->
                                amountError = null
                                exprText = CalculatorEvaluator.appendDigit(exprText, ch)
                            },
                            onDot = {
                                amountError = null
                                exprText = CalculatorEvaluator.appendDot(exprText)
                            },
                            onOp = { op ->
                                amountError = null
                                exprText = CalculatorEvaluator.appendOperator(exprText, op)
                            },
                            onBackspace = {
                                amountError = null
                                exprText = CalculatorEvaluator.backspace(exprText)
                            },
                            onEvaluate = {
                                exprText = CalculatorEvaluator.collapseToPlainYuan(exprText)
                            },
                            onDelete = { showDeleteConfirm = true },
                            onSaveAndContinue = {
                                if (isSavePending) return@CalculatorKeypad
                                val payload = buildValidatedPayload() ?: return@CalculatorKeypad
                                isSavePending = true
                                onSaveAndContinue?.invoke(
                                    payload
                                ) { ok ->
                                    isSavePending = false
                                    if (ok) {
                                        exprText = ""
                                        note = ""
                                        merchant = ""
                                        attachmentPaths.clear()
                                        // 已保存到账单的附件不再属于待清理临时文件。
                                        copiedAttachmentPaths.clear()
                                        rememberForLearning = true
                                        memoryRecommendation = null
                                        appliedRecommendations.clear()
                                        lastAutoCanonicalMerchant = null
                                        transferEnabled = false
                                        transferTargetId = null
                                        pickingL1 = true
                                        savedFields = draftFields()
                                    }
                                }
                            },
                            onSave = {
                                if (isSavePending) return@CalculatorKeypad
                                if (templateOnly) {
                                    requestTemplateName()
                                    return@CalculatorKeypad
                                }
                                val payload = buildValidatedPayload() ?: return@CalculatorKeypad
                                isSavePending = true
                                onSave(payload) { ok ->
                                    isSavePending = false
                                    // 保存成功：附件已归账单所有；保存失败：继续保留供重试。
                                    if (ok) copiedAttachmentPaths.clear()
                                }
                            }
                        )
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (isImeVisible) Modifier else Modifier.navigationBarsPadding())
                ) {
                    EditorDragHandle { requestClose() }
                    if (landscape && showKeys) {
                        Row(Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1.1f)) {
                                form(Modifier.fillMaxWidth().weight(1f, fill = false))
                                if (!inL1PickStep) noteDock()
                            }
                            keypad(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                        }
                    } else {
                        form(Modifier.fillMaxWidth().weight(1f, fill = false))
                        if (!inL1PickStep) noteDock()
                        if (showKeys) keypad(Modifier.fillMaxWidth())
                    }
                }
            }

            // === 内联次级选择抽屉（同窗滑出，彻底告别在记账面板上叠弹 AlertDialog） ===
            activeSubPicker?.let { picker ->
                var clock by rememberSaveable(picker) {
                    mutableStateOf(FormatUtils.formatTimeWithSeconds(occurredAtMillis).split(':'))
                }
                val timeValid = clock.withIndex().all { (i, part) ->
                    part.toIntOrNull() in 0..(if (i == 0) 23 else 59)
                }
                val pickerTitle = when (picker) {
                    EditorSubPicker.DATE -> "记账日期与时间"
                    EditorSubPicker.ACCOUNT -> "选择支付账户"
                    EditorSubPicker.LEDGER -> "归属账本（可多选）"
                    EditorSubPicker.AMORTIZATION -> "关联物品 / 订阅均摊"
                    EditorSubPicker.PERSON -> "选择关联人"
                    EditorSubPicker.PLATFORM_MERCHANT -> "消费平台与商户"
                    EditorSubPicker.TRANSFER_ACCOUNT -> "账户互转（不计收支）"
                    EditorSubPicker.PHOTOS -> "账单附件照片 (${attachmentPaths.size})"
                    EditorSubPicker.MORE -> "更多记账选项"
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.36f))
                        .clickable { activeSubPicker = null },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = LocalTuanJiDesign.current.dialogCorner, topEnd = LocalTuanJiDesign.current.dialogCorner),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = false) {}
                            .imePadding()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pickerTitle, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                TextButton(
                                    enabled = picker != EditorSubPicker.DATE || timeValid,
                                    modifier = Modifier.testTag("editor-picker-done"),
                                    onClick = {
                                        if (picker == EditorSubPicker.DATE) {
                                            val time = LocalTime.of(clock[0].toInt(), clock[1].toInt(), clock[2].toInt())
                                            val old = java.time.Instant.ofEpochMilli(occurredAtMillis).atZone(ZoneId.systemDefault())
                                            if (time != old.toLocalTime().withNano(0)) {
                                                occurredAtMillis = old.with(time).toInstant().toEpochMilli()
                                            }
                                        }
                                        activeSubPicker = null
                                    }
                                ) { Text("完成") }
                            }
                            when (picker) {
                                EditorSubPicker.DATE -> {
                                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TuanJiDateSelectorRow(
                                            label = "发生日期",
                                            selectedMillis = occurredAtMillis,
                                            onDateMillisChanged = { occurredAtMillis = it }
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf("时", "分", "秒").forEachIndexed { index, label ->
                                                OutlinedTextField(
                                                    value = clock[index],
                                                    onValueChange = { raw ->
                                                        if (raw.length <= 2 && raw.all { it in '0'..'9' }) {
                                                            clock = clock.toMutableList().also { it[index] = raw }
                                                        }
                                                    },
                                                    label = { Text(label) },
                                                    isError = clock[index].toIntOrNull() !in 0..(if (index == 0) 23 else 59),
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.weight(1f).testTag("editor-time-$index")
                                                )
                                            }
                                        }
                                        if (!timeValid) Text("小时填 0–23，分和秒填 0–59", color = MaterialTheme.colorScheme.error)
                                    }
                                }

                                EditorSubPicker.ACCOUNT -> {
                                    AccountDirectory(state.paymentAccounts, selectedAccountId, allowNone = true) { id ->
                                        markFieldTouched(MemoryField.PAYMENT_ACCOUNT)
                                        selectedAccountId = id
                                        activeSubPicker = null
                                    }
                                }

                                EditorSubPicker.LEDGER -> {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        state.ledgers.forEach { ledger ->
                                            val picked = ledger.id in selectedLedgerIds
                                            TuanJiFilterChip(
                                                selected = picked,
                                                onClick = {
                                                    markFieldTouched(MemoryField.LEDGER)
                                                    if (templateOnly) {
                                                        selectedLedgerIds.clear()
                                                        selectedLedgerIds.add(ledger.id)
                                                        activeSubPicker = null
                                                    } else if (picked) {
                                                        if (selectedLedgerIds.size > 1) selectedLedgerIds.remove(ledger.id)
                                                    } else {
                                                        selectedLedgerIds.add(ledger.id)
                                                    }
                                                },
                                                label = { Text(ledger.name, maxLines = 1) }
                                            )
                                        }
                                    }
                                }

                                EditorSubPicker.AMORTIZATION -> {
                                    LazyColumn(
                                        modifier = Modifier.heightIn(max = 320.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        item {
                                            SubPickerRow(
                                                title = "不关联",
                                                subtitle = null,
                                                selected = selectedAmortizationItemId == null,
                                                onClick = { selectedAmortizationItemId = null; activeSubPicker = null }
                                            )
                                        }
                                        items(state.amortizationItems, key = { it.id }) { am ->
                                            SubPickerRow(
                                                title = am.name,
                                                subtitle = listOfNotNull(
                                                    am.accountLabel.takeIf { it.isNotBlank() }?.let { "账号：$it" },
                                                    am.billingCycleLabel
                                                ).joinToString(" · "),
                                                iconKey = am.iconKey,
                                                colorHex = am.colorHex,
                                                selected = selectedAmortizationItemId == am.id,
                                                onClick = { selectedAmortizationItemId = am.id; activeSubPicker = null }
                                            )
                                        }
                                    }
                                }

                                EditorSubPicker.PERSON -> {
                                    PersonDirectory(state.people, selectedPersonId) { id ->
                                        markFieldTouched(MemoryField.PERSON)
                                        selectedPersonId = id
                                        activeSubPicker = null
                                    }
                                }

                                EditorSubPicker.PLATFORM_MERCHANT -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = merchant,
                                            onValueChange = {
                                                lastAutoCanonicalMerchant = null
                                                merchant = it
                                            },
                                            label = { Text("商户名称（选填）") },
                                            placeholder = { Text("如 瑞幸咖啡 / 盒马 / 滴滴") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text("消费平台", style = MaterialTheme.typography.labelLarge)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TuanJiFilterChip(
                                                selected = selectedPlatformId == null,
                                                onClick = {
                                                    markFieldTouched(MemoryField.PLATFORM)
                                                    selectedPlatformId = null
                                                },
                                                label = { Text("不指定") }
                                            )
                                            state.platforms.forEach { p ->
                                                TuanJiFilterChip(
                                                    selected = selectedPlatformId == p.id,
                                                    onClick = {
                                                        markFieldTouched(MemoryField.PLATFORM)
                                                        selectedPlatformId = p.id
                                                    },
                                                    label = { Text(p.name) }
                                                )
                                            }
                                        }
                                    }
                                }

                                EditorSubPicker.TRANSFER_ACCOUNT -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "转出账户：${selectedAccountName ?: "未选择（请先选支付账户）"}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (transferEnabled) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "当前转入：${transferTargetName ?: "未选择"}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                TextButton(onClick = {
                                                    transferEnabled = false
                                                    transferTargetId = null
                                                    if (rootType == RootType.EXCLUDED) {
                                                        rootType = RootType.EXPENSE
                                                        val nextL1 = state.categories.firstOrNull { it.rootType == RootType.EXPENSE && it.parentId == null }
                                                        selectedL1Id = nextL1?.id
                                                        selectedCategoryId = nextL1?.id?.let { l2ByParent[it]?.firstOrNull()?.id } ?: nextL1?.id ?: 0L
                                                    }
                                                    activeSubPicker = null
                                                }) { Text("取消转账") }
                                            }
                                        }
                                        AccountDirectory(
                                            accounts = state.paymentAccounts.filterNot { it.id == selectedAccountId },
                                            selected = transferTargetId
                                        ) { id ->
                                            if (id != null) {
                                                transferTargetId = id
                                                transferEnabled = true
                                                rootType = RootType.EXCLUDED
                                                activeSubPicker = null
                                            }
                                        }
                                    }
                                }

                                EditorSubPicker.PHOTOS -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(attachmentPaths.toList()) { path ->
                                                Box {
                                                    LocalAttachmentImage(
                                                        path = path,
                                                        contentDescription = "附件",
                                                        modifier = Modifier
                                                            .size(84.dp)
                                                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(48.dp)
                                                            .clickable(
                                                                role = androidx.compose.ui.semantics.Role.Button
                                                            ) {
                                                                attachmentPaths.remove(path)
                                                                deleteCopiedAttachment(path)
                                                            }
                                                            .padding(4.dp),
                                                        contentAlignment = Alignment.TopEnd
                                                    ) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(22.dp)
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.Close,
                                                                contentDescription = "删除照片",
                                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                                modifier = Modifier.padding(3.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        OutlinedButton(
                                            shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                                            onClick = {
                                                photoPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("继续添加照片")
                                        }
                                    }
                                }

                                EditorSubPicker.MORE -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        if (!templateOnly) {
                                            Text("消费心情（默认平静）", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TransactionMood.entries.forEach { m ->
                                                    val picked = (mood.ifBlank { TransactionMood.NEUTRAL.code }) == m.code
                                                    TuanJiFilterChip(
                                                        selected = picked,
                                                        onClick = { mood = m.code },
                                                        label = { Text("${m.emoji} ${m.label}") }
                                                    )
                                                }
                                            }
                                            HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.55f))
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (canUseTransfer) {
                                                QuickMetaChip(
                                                    icon = Icons.Rounded.SwapHoriz,
                                                    label = if (transferEnabled) "账户互转（已选）" else "账户互转",
                                                    highlighted = transferEnabled,
                                                    onClick = { activeSubPicker = EditorSubPicker.TRANSFER_ACCOUNT }
                                                )
                                            }
                                            if (!templateOnly && editing == null && !isOffsetMode && !transferEnabled && rootType == RootType.EXPENSE && onOpenEventEditor != null) {
                                                QuickMetaChip(
                                                    icon = Icons.Rounded.Book,
                                                    label = "活动分账",
                                                    highlighted = false,
                                                    onClick = {
                                                        activeSubPicker = null
                                                        val cents = CalculatorEvaluator.evaluateToCents(exprText)
                                                        val finalCatId = selectedCategoryId.takeIf { it != 0L }
                                                            ?: l2Categories.firstOrNull()?.id
                                                            ?: l1Categories.firstOrNull()?.id
                                                            ?: 0L
                                                        copiedAttachmentPaths.clear()
                                                        onOpenEventEditor(
                                                            EventEditorSeed(
                                                                title = note.trim().ifBlank { merchant.trim() }.ifBlank { "活动分账" },
                                                                occurredAtMillis = occurredAtMillis,
                                                                note = note.trim(),
                                                                categoryId = finalCatId.takeIf { it != 0L },
                                                                amountCents = cents?.takeIf { it > 0L },
                                                                accountId = selectedAccountId,
                                                                platformId = selectedPlatformId,
                                                                ledgerIds = selectedLedgerIds.toList(),
                                                                attachmentPaths = attachmentPaths.toList()
                                                            )
                                                        )
                                                    }
                                                )
                                            }
                                            if (!isOffsetMode && !transferEnabled) {
                                                QuickMetaChip(
                                                    icon = Icons.Rounded.Star,
                                                    label = "存为模板",
                                                    highlighted = false,
                                                    onClick = {
                                                        activeSubPicker = null
                                                        requestTemplateName()
                                                    }
                                                )
                                            }
                                            if (!isOffsetMode) {
                                                val platLabel = when {
                                                    merchant.isNotBlank() -> merchant.take(6)
                                                    selectedPlatformName != null -> selectedPlatformName
                                                    else -> "平台/商户"
                                                }
                                                QuickMetaChip(
                                                    icon = Icons.Rounded.Storefront,
                                                    label = platLabel,
                                                    highlighted = merchant.isNotBlank() || selectedPlatformName != null,
                                                    onClick = { activeSubPicker = EditorSubPicker.PLATFORM_MERCHANT }
                                                )
                                                QuickMetaChip(
                                                    icon = Icons.Rounded.Book,
                                                    label = if (templateOnly) "账本" else if (selectedLedgerIds.size > 1) "多账本(${selectedLedgerIds.size})" else "多账本",
                                                    highlighted = selectedLedgerIds.size > 1,
                                                    onClick = { activeSubPicker = EditorSubPicker.LEDGER }
                                                )
                                            }
                                            if (!templateOnly && !isOffsetMode && state.amortizationItems.isNotEmpty()) {
                                                val amortName = selectedAmortizationItemId?.let { id ->
                                                    state.amortizationItems.firstOrNull { it.id == id }?.name
                                                }
                                                QuickMetaChip(
                                                    icon = Icons.Rounded.Schedule,
                                                    label = amortName?.take(6) ?: "物品均摊",
                                                    highlighted = amortName != null,
                                                    onClick = { activeSubPicker = EditorSubPicker.AMORTIZATION }
                                                )
                                            }
                                            if (!templateOnly) QuickMetaChip(
                                                icon = Icons.Rounded.AutoAwesome,
                                                label = if (rememberForLearning) "记住偏好" else "这次不记住",
                                                highlighted = !rememberForLearning,
                                                onClick = { rememberForLearning = !rememberForLearning }
                                            )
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

    if (showSaveTemplateDialog) {
        TuanJiAlertDialog(
            onDismissRequest = { showSaveTemplateDialog = false },
            title = { Text("存为常用模板") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "可在「账单 → 常用模板」中套用或秒记。保存模板不会新增流水。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = templateNameInput,
                        onValueChange = { templateNameInput = it },
                        label = { Text("模板名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                    val cents = CalculatorEvaluator.evaluateToCents(exprText) ?: 0L
                    val catId = selectedCategoryId.takeIf { it != 0L }
                        ?: l2Categories.firstOrNull()?.id
                        ?: l1Categories.firstOrNull()?.id
                        ?: 0L
                    if (templateNameInput.isBlank() || cents <= 0L || catId == 0L) {
                        amountError = "模板需要名称、金额与分类"
                        showSaveTemplateDialog = false
                        return@Button
                    }
                    val template = TemplateEntity(
                        name = templateNameInput.trim(),
                        rootType = rootType,
                        amountCents = cents,
                        categoryId = catId,
                        merchant = merchant.trim(),
                        platformId = selectedPlatformId,
                        paymentAccountId = selectedAccountId,
                        personId = selectedPersonId,
                        note = note.trim(),
                        ledgerId = selectedLedgerIds.singleOrNull()
                    )
                    if (createTemplate != null) {
                        isSavePending = true
                        createTemplate(template) { ok ->
                            isSavePending = false
                            if (ok) onDismiss()
                        }
                    } else onSaveTemplate(template)
                    showSaveTemplateDialog = false
                }) { Text("保存模板") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTemplateDialog = false }) { Text("取消") }
            }
        )
    }

    if (showDeleteConfirm && editing != null && onDelete != null) {
        TuanJiConfirmDialog(
            title = "删除这笔账单？",
            message = "将移入回收站（30 天内可还原），确认删除这笔 ${FormatUtils.formatYuan(editing.transaction.amountCents)} 账单吗？",
            onConfirm = {
                onDelete(editing.transaction)
                cancelEditorAndDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showMemoryBasisDialog) {
        MemoryBasisDialog(
            recommendation = memoryRecommendation,
            state = state,
            rootType = rootType,
            selectedCategoryId = selectedCategoryId,
            selectedPlatformId = selectedPlatformId,
            selectedLedgerId = selectedLedgerIds.singleOrNull(),
            selectedAccountId = selectedAccountId,
            selectedPersonId = selectedPersonId,
            rememberForLearning = rememberForLearning,
            onToggleRemember = { rememberForLearning = it },
            onAdopt = { field, value ->
                when (field) {
                    MemoryField.CATEGORY -> {
                        val cat = state.categories.firstOrNull { it.id == value && it.rootType == rootType }
                        if (cat != null) {
                            markFieldTouched(MemoryField.CATEGORY)
                            selectedL1Id = cat.parentId ?: cat.id
                            selectedCategoryId = cat.id
                        }
                    }
                    MemoryField.PLATFORM -> {
                        if (state.platforms.any { it.id == value }) {
                            markFieldTouched(MemoryField.PLATFORM)
                            selectedPlatformId = value
                        }
                    }
                    MemoryField.LEDGER -> {
                        if (state.ledgers.any { it.id == value }) {
                            markFieldTouched(MemoryField.LEDGER)
                            selectedLedgerIds.clear()
                            selectedLedgerIds.add(value)
                        }
                    }
                    MemoryField.PAYMENT_ACCOUNT -> {
                        if (state.paymentAccounts.any { it.id == value }) {
                            markFieldTouched(MemoryField.PAYMENT_ACCOUNT)
                            selectedAccountId = value
                        }
                    }
                    MemoryField.PERSON -> {
                        if (state.people.any { it.id == value }) {
                            markFieldTouched(MemoryField.PERSON)
                            selectedPersonId = value
                        }
                    }
                }
                showMemoryBasisDialog = false
            },
            onPinRule = { field, value ->
                onSaveMemoryRule(
                    PreferenceRule(
                        ledgerId = if (field == MemoryField.LEDGER) null else selectedLedgerIds.singleOrNull(),
                        direction = rootType.name,
                        merchantKey = MemoryEngine.normalizeKey(merchant),
                        field = field,
                        targetValue = value,
                        locked = true,
                        enabled = true
                    )
                )
            },
            onDismiss = { showMemoryBasisDialog = false }
        )
    }
}

private fun resolveTransferCategoryId(categories: List<CategoryEntity>): Long {
    val excluded = categories.filter {
        it.rootType == RootType.EXCLUDED && !PendingCategories.isPendingCategoryId(it.id)
    }
    excluded.firstOrNull { it.name == "账户互转" }?.let { return it.id }
    val group = excluded.firstOrNull { it.parentId == null && (it.name.contains("资金划转") || it.name.contains("划转")) }
    group?.let { g -> excluded.firstOrNull { it.parentId == g.id }?.let { return it.id } }
    return excluded.firstOrNull { it.parentId != null }?.id
        ?: excluded.firstOrNull()?.id
        ?: PendingCategories.idFor(RootType.EXCLUDED)
}

@Composable
private fun EditorDragHandle(onDismiss: () -> Unit) {
    val dismissEditor by rememberUpdatedState(onDismiss)
    val gripHeight = with(LocalDensity.current) { kotlin.math.ceil(48.dp.toPx()).toDp() }
    Box(
        Modifier.fillMaxWidth().height(gripHeight)
            .semantics(mergeDescendants = true) {
                contentDescription = "下拉关闭记账面板"
                dismiss { dismissEditor(); true }
            }
            .pointerInput(Unit) {
                var distance = 0f
                detectVerticalDragGestures(
                    onDragStart = { distance = 0f },
                    onVerticalDrag = { _, delta -> distance += delta },
                    onDragEnd = { if (distance >= 36.dp.toPx()) dismissEditor() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)))
    }
}

@Composable
internal fun FormScrollHint(modifier: Modifier = Modifier) {
    Text("上滑查看更多", modifier = modifier, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium)
}

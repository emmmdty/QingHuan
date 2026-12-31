package com.tuanji.bookkeeping.ui.screens

import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillSearchMatcher
import com.tuanji.bookkeeping.domain.BudgetMath
import com.tuanji.bookkeeping.domain.BudgetStatus
import com.tuanji.bookkeeping.domain.EditorSavePayload
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventEditorSeed
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.TransactionEntrySource
import com.tuanji.bookkeeping.domain.TransactionSourceBadge
import com.tuanji.bookkeeping.domain.LedgerPeriodSummary
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.AdaptiveTwoPane
import com.tuanji.bookkeeping.ui.components.LocalAttachmentImage
import com.tuanji.bookkeeping.ui.components.createTempCameraUri
import com.tuanji.bookkeeping.ui.theme.BillListStyle
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiHeroCard
import com.tuanji.bookkeeping.ui.theme.rememberTuanJiHeroPalette
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.components.LocalToday
import androidx.compose.runtime.key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.YearMonth
import java.time.ZoneId

private const val ALL_LEDGERS_SENTINEL = -1L

private data class BillsToolItem(
    val label: String,
    val active: Boolean,
    val onClick: () -> Unit
)

private fun formatDaySummaryText(netExpenseCents: Long, incomeCents: Long): String = buildList(2) {
    if (netExpenseCents > 0L) add("支 ${FormatUtils.formatYuan(netExpenseCents)}")
    if (incomeCents > 0L) add("收 ${FormatUtils.formatYuan(incomeCents)}")
}.joinToString(" | ")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BillsScreen(
    state: TuanJiUiState,
    onCopyAttachment: suspend (Uri) -> String?,
    onDeleteAttachment: (String) -> Unit = {},
    observeTransactionsInRange: (Long, Long) -> Flow<List<TransactionWithDetails>>,
    observeTransactionsForLedger: (Long) -> Flow<List<TransactionWithDetails>> = { flowOf(emptyList()) },
    observeEntitiesInRange: (Long, Long, Long?) -> Flow<List<TransactionEntity>>,
    observeOffsetTotalForTarget: (Long, Long?) -> Flow<Long>,
    loadTransaction: suspend (Long) -> TransactionWithDetails?,
    onSaveTransaction: (EditorSavePayload, (Boolean) -> Unit) -> Unit,
    onSaveEvent: (EventDraft, (Boolean) -> Unit) -> Unit = { _, cb -> cb(false) },
    onDeleteEvent: (Long, Boolean) -> Unit = { _, _ -> },
    onSettleEventBalance: (EventBalance, Long, Long, Long, Long?, String) -> Unit = { _, _, _, _, _, _ -> },
    onVoidEventSettlement: (Long, Long) -> Unit = { _, _ -> },
    onSaveTemplate: (TemplateEntity) -> Unit = {},
    recommendMemory: suspend (String, Long?, RootType) -> MemoryRecommendation = { _, _, _ -> MemoryRecommendation() },
    onSaveMemoryRule: (PreferenceRule) -> Unit = {},
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onOpenCalendar: (year: Int, monthZeroBased: Int, ledgerId: Long?) -> Unit,
    onOpenBudget: (year: Int, monthZeroBased: Int) -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenReceivables: () -> Unit,
    onOpenTemplates: () -> Unit,
    onImportBills: () -> Unit,
    onOpenReviewInbox: () -> Unit,
    onManageCategories: (RootType) -> Unit,
    onManageLedgers: () -> Unit,
    requestedAllLedgers: Boolean? = null,
    onScopeConsumed: () -> Unit = {},
    onGoAiTab: () -> Unit
) {
    val today by LocalToday.current
    val context = LocalContext.current
    var selectedYear by rememberSaveable { mutableIntStateOf(today.year) }
    var selectedMonth by rememberSaveable { mutableIntStateOf(today.monthValue - 1) } // 0-based
    // null = 跟随当前默认账本；ALL_LEDGERS_SENTINEL (-1L) = 全部账本；> 0 = 指定账本
    var selectedLedgerFilterId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedRootFilter by rememberSaveable { mutableStateOf<RootType?>(null) }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var searchKeyword by rememberSaveable { mutableStateOf("") }
    var updatedSearchId by remember(searchKeyword, selectedLedgerFilterId) { mutableStateOf<Long?>(null) }
    var updatedSearchAmountCents by remember(searchKeyword, selectedLedgerFilterId) { mutableStateOf<Long?>(null) }

    // Layer-2 views
    var viewingTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var viewingEventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showEventEditor by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(requestedAllLedgers) {
        val all = requestedAllLedgers ?: return@LaunchedEffect
        selectedLedgerFilterId = if (all) ALL_LEDGERS_SENTINEL else null
        selectedYear = today.year
        selectedMonth = today.monthValue - 1
        selectedRootFilter = null
        searchKeyword = ""
        showSearchBar = false
        selectedTxId = null
        onScopeConsumed()
    }
    var eventEditorSeed by remember { mutableStateOf<EventEditorSeed?>(null) }
    var editingEventId by rememberSaveable { mutableStateOf<Long?>(null) }

    // Layer-3 editor state：可跨进程重建保存 ID/预设，实体在恢复后按 ID 重新加载。
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var editingTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var offsetTargetTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingTx by remember { mutableStateOf<TransactionWithDetails?>(null) }
    var offsetTargetTx by remember { mutableStateOf<TransactionWithDetails?>(null) }
    var editorPresetCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorPresetRootType by rememberSaveable { mutableStateOf<RootType?>(null) }
    var editorPresetAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorPresetDateMillis by rememberSaveable { mutableStateOf<Long?>(null) }

    fun setEditingTx(value: TransactionWithDetails?) {
        editingTx = value
        editingTxId = value?.transaction?.id
    }
    fun setOffsetTargetTx(value: TransactionWithDetails?) {
        offsetTargetTx = value
        offsetTargetTxId = value?.transaction?.id
    }

    // Clean top-bar and secondary actions replace the old floating capsule & camera triggers.

    // 进程重建后按保存的 ID 重新加载编辑/冲减目标。
    LaunchedEffect(showEditor, editingTxId, offsetTargetTxId) {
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
    }

    val design = LocalTuanJiDesign.current

    val catMap = remember(state.allCategories) { state.allCategories.associateBy { it.id } }
    val platMap = remember(state.allPlatforms) { state.allPlatforms.associateBy { it.id } }
    val accMap = remember(state.allPaymentAccounts) { state.allPaymentAccounts.associateBy { it.id } }
    val personMap = remember(state.allPeople) { state.allPeople.associateBy { it.id } }

    val (monthStart, monthEnd) = remember(selectedYear, selectedMonth) {
        FormatUtils.monthRange(selectedYear, selectedMonth)
    }

    val defaultLedger = remember(state.ledgers) {
        state.ledgers.firstOrNull { it.isDefault } ?: state.ledgers.firstOrNull()
    }
    val effectiveLedgerId: Long? = remember(selectedLedgerFilterId, state.allLedgers, defaultLedger) {
        when (selectedLedgerFilterId) {
            ALL_LEDGERS_SENTINEL -> null
            null -> defaultLedger?.id
            else -> selectedLedgerFilterId.takeIf { id -> state.allLedgers.any { it.id == id } } ?: defaultLedger?.id
        }
    }
    val selectedLedgerObj = remember(effectiveLedgerId, state.allLedgers) {
        effectiveLedgerId?.let { id -> state.allLedgers.firstOrNull { it.id == id } }
    }
    val isArchivedLedgerView = selectedLedgerObj?.isArchived == true

    // 当前月份流水（常规视图）或历史账本全量流水（历史账本视图）
    val monthTxsFlow = remember(monthStart, monthEnd) {
        observeTransactionsInRange(monthStart, monthEnd)
    }
    val monthAllTxs: List<TransactionWithDetails>? by monthTxsFlow.collectAsStateWithLifecycle(initialValue = null)
    val searchTerms = remember(searchKeyword) { BillSearchMatcher.parseTerms(searchKeyword) }
    val searching = searchTerms.isNotEmpty()
    // 只在历史账本或跨月搜索时订阅。编辑、删除、撤销后即使总笔数不变也会刷新。
    val scopedTxs: List<TransactionWithDetails>? = if (isArchivedLedgerView || searching) {
        key(effectiveLedgerId) {
            val scopedFlow = remember {
                if (effectiveLedgerId != null) observeTransactionsForLedger(effectiveLedgerId)
                else observeTransactionsInRange(Long.MIN_VALUE, Long.MAX_VALUE)
            }
            scopedFlow.collectAsStateWithLifecycle(initialValue = null).value
        }
    } else null
    val archivedLedgerTxs = if (isArchivedLedgerView) scopedTxs else null

    fun eventAsDisplayItem(event: EventWithDetails): TransactionWithDetails {
        val firstItem = event.orderedItems.firstOrNull()
        val synthetic = TransactionEntity(
            id = -event.event.id,
            rootType = RootType.EXPENSE,
            amountCents = EventAccounting.selfExpenseCents(event),
            categoryId = firstItem?.categoryId ?: 0L,
            occurredAtMillis = event.event.occurredAtMillis,
            merchant = event.event.title,
            paymentAccountId = event.transactions.firstOrNull { it.eventItemId != null }?.paymentAccountId,
            note = "活动 · ${event.items.size} 项",
            createdAtMillis = event.event.createdAtMillis,
            stableId = "event-${event.event.id}"
        )
        return TransactionWithDetails(
            transaction = synthetic,
            ledgers = event.ledgers,
            attachments = emptyList()
        )
    }

    val rootFilter = selectedRootFilter
    val events = state.events
    val needsDateSearch = remember(searchTerms) {
        searchTerms.any { term ->
            term.normalizedDateVariants.isNotEmpty() ||
                term.normalizedText.any { ch ->
                    ch.isDigit() || ch == '年' || ch == '月' || ch == '日' || ch == '-' || ch == '/' || ch == ':'
                }
        }
    }
    fun filterBills(searchPool: List<TransactionWithDetails>, job: Job? = null): List<TransactionWithDetails> {
        val zone = ZoneId.systemDefault()
        val normalItems = searchPool
            .filter { it.transaction.eventId == null }
            .filter { item ->
                job?.ensureActive()
                val tx = item.transaction
                val matchesRoot = rootFilter == null || tx.rootType == rootFilter
                val matchesKw = if (searchTerms.isEmpty()) true else {
                    val cat = catMap[tx.categoryId]
                    val parentCat = cat?.parentId?.let { catMap[it] }
                    val acc = tx.paymentAccountId?.let { accMap[it] }
                    val transferAcc = tx.transferAccountId?.let { accMap[it] }
                    val plat = tx.platformId?.let { platMap[it] }
                    val person = tx.personId?.let { personMap[it] }
                    val personGroup = person?.parentId?.let { personMap[it] }
                    val dateIso = if (needsDateSearch) FormatUtils.formatFullDate(FormatUtils.toLocalDate(tx.occurredAtMillis, zone)) else ""
                    val timeText = if (needsDateSearch) FormatUtils.formatTimeOnly(tx.occurredAtMillis) else ""
                    val bill = BillSearchMatcher.SearchableBill(
                        amountCents = tx.amountCents,
                        rootTypeLabel = tx.rootType.label,
                        isExpense = tx.rootType == RootType.EXPENSE,
                        isIncome = tx.rootType == RootType.INCOME,
                        titleOrMerchant = tx.merchant,
                        categoryName = cat?.name.orEmpty(),
                        parentCategoryName = parentCat?.name.orEmpty(),
                        note = tx.note,
                        accountName = listOfNotNull(acc?.name, transferAcc?.name).joinToString(" "),
                        accountLastFour = listOfNotNull(acc?.lastFour, transferAcc?.lastFour).filter { it.isNotBlank() }.joinToString(" "),
                        platformName = plat?.name.orEmpty(),
                        personName = person?.name.orEmpty(),
                        personGroupName = personGroup?.name.orEmpty(),
                        ledgerNames = item.ledgers.map { it.name },
                        dateIso = dateIso,
                        timeText = timeText,
                        sourceLabel = TransactionSourceBadge.searchSourceLabel(
                            TransactionSourceBadge.resolve(tx.sourceDraftId, tx.createdByAi)
                        )
                    )
                    BillSearchMatcher.matchesBill(searchTerms, bill)
                }
                matchesRoot && matchesKw
            }
        val eventItems = events.filter { event ->
            job?.ensureActive()
            val inPeriod = isArchivedLedgerView || searchTerms.isNotEmpty() || event.event.occurredAtMillis in monthStart..monthEnd
            val ledgerMatch = effectiveLedgerId == null || event.ledgers.any { it.id == effectiveLedgerId }
            val rootMatch = rootFilter == null || rootFilter == RootType.EXPENSE
            val kwMatch = if (searchTerms.isEmpty()) true else {
                val dateIso = if (needsDateSearch) FormatUtils.formatFullDate(FormatUtils.toLocalDate(event.event.occurredAtMillis, zone)) else ""
                val timeText = if (needsDateSearch) FormatUtils.formatTimeOnly(event.event.occurredAtMillis) else ""
                val bill = BillSearchMatcher.SearchableBill(
                    amountCents = EventAccounting.selfExpenseCents(event),
                    rootTypeLabel = "支出 活动",
                    isExpense = true,
                    isIncome = false,
                    titleOrMerchant = event.event.title,
                    categoryName = event.orderedItems.mapNotNull { catMap[it.categoryId]?.name }.joinToString(" "),
                    note = (listOf(event.event.note) + event.orderedItems.map { "${it.title} ${it.note}" }).joinToString(" "),
                    personName = event.orderedParticipants.joinToString(" ") { it.name },
                    ledgerNames = event.ledgers.map { it.name },
                    dateIso = dateIso,
                    timeText = timeText,
                    sourceLabel = "活动"
                )
                BillSearchMatcher.matchesBill(searchTerms, bill)
            }
            inPeriod && ledgerMatch && rootMatch && kwMatch
        }.map { eventAsDisplayItem(it) }
        return (normalItems + eventItems).sortedWith(
            compareByDescending<TransactionWithDetails> { it.transaction.occurredAtMillis }
                .thenByDescending { it.transaction.id }
        )
    }

    val emptySummary = remember { LedgerMath.summarize(emptyList<TransactionEntity>()) }
    val monthBaseTxs = remember(monthAllTxs, archivedLedgerTxs, effectiveLedgerId, isArchivedLedgerView) {
        if (isArchivedLedgerView) {
            archivedLedgerTxs.orEmpty()
        } else {
            (monthAllTxs ?: emptyList()).filter { item ->
                effectiveLedgerId == null || item.ledgers.any { it.id == effectiveLedgerId }
            }
        }
    }
    val allLedgerBudgetNetExpenseCents = remember(monthAllTxs) {
        LedgerMath.summarize((monthAllTxs ?: emptyList()).map { it.transaction }).netExpenseCents
    }
    val monthSummary = remember(monthBaseTxs) {
        LedgerMath.summarize(monthBaseTxs.map { it.transaction })
    }
    val monthPrepared = remember(
        monthBaseTxs,
        monthSummary,
        events,
        monthStart,
        monthEnd,
        effectiveLedgerId,
        isArchivedLedgerView,
        rootFilter,
        searching
    ) {
        if (searching) {
            null
        } else {
            val filtered = filterBills(monthBaseTxs)
            val groups = buildDayBillGroups(filtered)
            val listSummary = if (rootFilter == null && filtered.size == monthBaseTxs.size) {
                monthSummary
            } else {
                LedgerMath.summarize(filtered.map { it.transaction })
            }
            PreparedBillList(filtered, groups, listSummary)
        }
    }

    val searchPrepared: PreparedBillList? = if (!searching) {
        null
    } else if (scopedTxs == null) {
        null
    } else {
        // 新查询不显示上一次的金额和笔数，连续输入时取消过期的逐笔匹配与日分组汇总。
        val request = remember(scopedTxs, events, effectiveLedgerId, rootFilter, searchTerms, catMap, accMap, platMap, personMap) { Any() }
        key(request) {
            produceState<PreparedBillList?>(initialValue = null) {
                delay(120)
                value = withContext(Dispatchers.Default) {
                    val matched = filterBills(scopedTxs, coroutineContext.job)
                    coroutineContext.job.ensureActive()
                    val groups = buildDayBillGroups(matched)
                    val summary = LedgerMath.summarize(matched.map { it.transaction })
                    PreparedBillList(matched, groups, summary)
                }
            }.value
        }
    }

    val activePrepared = if (searching) searchPrepared else monthPrepared
    val displayedTxs = activePrepared?.items.orEmpty()
    val displayedDayGroups = activePrepared?.dayGroups.orEmpty()
    val displayedSummary = activePrepared?.summary ?: emptySummary
    val isMonthLoading = when {
        searching -> searchPrepared == null
        isArchivedLedgerView -> archivedLedgerTxs == null
        else -> monthAllTxs == null
    }

    val selectedTx = displayedTxs.firstOrNull { it.transaction.id == selectedTxId } ?: displayedTxs.firstOrNull()
    val selectedEvent = selectedTx?.transaction?.id?.takeIf { it < 0L }?.let { id ->
        state.events.firstOrNull { it.event.id == -id }
    }
    val viewingTx by produceState<TransactionWithDetails?>(initialValue = null, viewingTxId) {
        val id = viewingTxId
        value = id?.let { loadTransaction(it) }
        if (id != null && id == viewingTxId && value == null) {
            viewingTxId = null
            Toast.makeText(context, "这笔账单已不存在", Toast.LENGTH_SHORT).show()
        }
    }
    val viewingEvent = viewingEventId?.let { id -> state.events.firstOrNull { it.event.id == id } }
    val selectedLinkedOriginalState by produceState<Pair<Boolean, TransactionWithDetails?>>(
        initialValue = (selectedTx?.transaction?.offsetTargetId == null) to null,
        selectedTx?.transaction?.offsetTargetId
    ) {
        val targetId = selectedTx?.transaction?.offsetTargetId
        value = if (targetId == null) true to null else true to loadTransaction(targetId)
    }
    val viewingLinkedOriginalState by produceState<Pair<Boolean, TransactionWithDetails?>>(
        initialValue = (viewingTx?.transaction?.offsetTargetId == null) to null,
        viewingTx?.transaction?.offsetTargetId
    ) {
        val targetId = viewingTx?.transaction?.offsetTargetId
        value = if (targetId == null) true to null else true to loadTransaction(targetId)
    }
    val selectedLinkedOriginalLoaded = selectedLinkedOriginalState.first
    val selectedLinkedOriginal = selectedLinkedOriginalState.second
    val viewingLinkedOriginalLoaded = viewingLinkedOriginalState.first
    val viewingLinkedOriginal = viewingLinkedOriginalState.second
    val selectedOffsetFlow = remember(selectedTx?.transaction?.id) {
        val tx = selectedTx?.takeIf { it.transaction.id > 0L }
        tx?.let { observeOffsetTotalForTarget(it.transaction.id, null) } ?: flowOf(0L)
    }
    val selectedOffsetTotal by selectedOffsetFlow.collectAsStateWithLifecycle(initialValue = 0L)
    val viewingOffsetFlow = remember(viewingTx?.transaction?.id) {
        viewingTx?.let { observeOffsetTotalForTarget(it.transaction.id, null) } ?: flowOf(0L)
    }
    val viewingOffsetTotal by viewingOffsetFlow.collectAsStateWithLifecycle(initialValue = 0L)
    val isCurrentMonth = selectedYear == today.year && selectedMonth == (today.monthValue - 1)

    fun openNewEditor(
        presetCatId: Long? = null,
        presetRoot: RootType? = null,
        presetAccId: Long? = null,
        presetDate: Long? = null
    ) {
        setEditingTx(null)
        setOffsetTargetTx(null)
        editorPresetCategoryId = presetCatId
        editorPresetRootType = presetRoot
        editorPresetAccountId = presetAccId
        editorPresetDateMillis = presetDate
        showEditor = true
    }

    fun closeEditor() {
        showEditor = false
        setEditingTx(null)
        setOffsetTargetTx(null)
        editorPresetCategoryId = null
        editorPresetRootType = null
        editorPresetAccountId = null
        editorPresetDateMillis = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tuanJiBackdrop(design, MaterialTheme.colorScheme.background)
    ) {
        AdaptiveTwoPane(
            primaryWeight = 0.56f,
            secondaryWeight = 0.44f,
            primaryPane = { widthClass ->
                Box(modifier = Modifier.fillMaxSize()) {
                    BillsListPane(
                        state = state,
                        highlightedId = if (widthClass.isDualPane) selectedTx?.transaction?.id else null,
                        updatedSearchAmountCents = updatedSearchAmountCents,
                        onViewUpdate = updatedSearchId?.let { id -> { viewingTxId = id } },
                        catMap = catMap,
                        accMap = accMap,
                        year = selectedYear,
                        monthZeroBased = selectedMonth,
                        isCurrentMonth = isCurrentMonth,
                        isArchivedLedgerView = isArchivedLedgerView,
                        effectiveLedgerId = effectiveLedgerId,
                        selectedRootFilter = selectedRootFilter,
                        showSearchBar = showSearchBar,
                        searchKeyword = searchKeyword,
                        monthSummary = monthSummary,
                        displayedCount = displayedTxs.size,
                        dayGroups = displayedDayGroups,
                        searchSummary = displayedSummary,
                        isMonthLoading = isMonthLoading,
                        allLedgerBudgetNetExpenseCents = allLedgerBudgetNetExpenseCents,
                        onChangeMonth = { delta ->
                            val ym = YearMonth.of(selectedYear, selectedMonth + 1).plusMonths(delta.toLong())
                            selectedYear = ym.year
                            selectedMonth = ym.monthValue - 1
                        },
                        onJumpToCurrentMonth = {
                            selectedYear = today.year
                            selectedMonth = today.monthValue - 1
                        },
                        onOpenCalendar = { onOpenCalendar(selectedYear, selectedMonth, effectiveLedgerId) },
                        onOpenRecurring = onOpenRecurring,
                        onOpenReceivables = onOpenReceivables,
                        onOpenTemplates = onOpenTemplates,
                        onImportBills = onImportBills,
                        onOpenReviewInbox = onOpenReviewInbox,
                        onToggleSearch = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) searchKeyword = ""
                        },
                        onSearchChange = { searchKeyword = it },
                        onSelectRootFilter = { rt ->
                            selectedRootFilter = if (selectedRootFilter == rt) null else rt
                        },
                        onSelectLedgerFilter = { ledgerId ->
                            selectedLedgerFilterId = when {
                                ledgerId == null -> ALL_LEDGERS_SENTINEL
                                ledgerId == defaultLedger?.id -> null
                                else -> ledgerId
                            }
                        },
                        onManageLedgers = onManageLedgers,
                        onClickBudget = { onOpenBudget(selectedYear, selectedMonth) },
                        onAddManual = {
                            openNewEditor(presetDate = if (isCurrentMonth || isArchivedLedgerView || searching) null else monthStart)
                        },
                        onClickTx = { item ->
                            selectedTxId = item.transaction.id
                            if (!widthClass.isDualPane) {
                                if (item.transaction.id < 0L) {
                                    viewingEventId = -item.transaction.id
                                } else {
                                    viewingTxId = item.transaction.id
                                }
                            }
                        },
                        onGoAiTab = onGoAiTab
                    )
                }
            },
            secondaryPane = {
                androidx.compose.runtime.key(selectedTx?.transaction?.id) {
                if (selectedEvent != null) {
                    Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        EventDetailContent(
                            state = state,
                            event = selectedEvent,
                            balances = state.eventBalances.filter { it.eventId == selectedEvent.event.id },
                            onDelete = onDeleteEvent,
                            onSettle = onSettleEventBalance,
                            modifier = Modifier.fillMaxSize(),
                            onEdit = {
                                editingEventId = selectedEvent.event.id
                                eventEditorSeed = null
                                showEventEditor = true
                            },
                            onVoidSettlement = { paymentId ->
                                onVoidEventSettlement(selectedEvent.event.id, paymentId)
                            }
                        )
                    }
                } else {
                    BillDetailSidePane(
                        tx = selectedTx,
                        catMap = catMap,
                        platMap = platMap,
                        accMap = accMap,
                        personMap = personMap,
                        offsetTotalsByTarget = if (selectedTx != null) mapOf(selectedTx.transaction.id to selectedOffsetTotal) else emptyMap(),
                        linkedOriginal = selectedLinkedOriginal,
                        linkedOriginalLoaded = selectedLinkedOriginalLoaded,
                        onEdit = {
                            setOffsetTargetTx(null)
                            setEditingTx(it)
                            showEditor = true
                        },
                        onDelete = { onDeleteTransaction(it.transaction) },
                        onCreateOffset = { target ->
                            setEditingTx(null)
                            setOffsetTargetTx(target)
                            showEditor = true
                        }
                    )
                }
                }
            }
        )
    }

    // === Layer 2: Transaction Detail Sheet ===
    val viewingTxValue = viewingTx
    if (viewingTxValue != null) {
        TransactionDetailSheet(
            item = viewingTxValue,
            catMap = catMap,
            platMap = platMap,
            accMap = accMap,
            personMap = personMap,
            offsetTotalCents = viewingOffsetTotal,
            linkedOriginal = viewingLinkedOriginal,
            linkedOriginalLoaded = viewingLinkedOriginalLoaded,
            onDismiss = { viewingTxId = null },
            onEdit = {
                viewingTxId = null
                setOffsetTargetTx(null)
                setEditingTx(viewingTxValue)
                showEditor = true
            },
            onCreateOffset = {
                viewingTxId = null
                setEditingTx(null)
                setOffsetTargetTx(viewingTxValue)
                showEditor = true
            },
            onRecordSimilar = {
                val t = viewingTxValue.transaction
                viewingTxId = null
                openNewEditor(
                    presetCatId = t.categoryId,
                    presetRoot = t.rootType,
                    presetAccId = t.paymentAccountId
                )
            },
            onDelete = {
                onDeleteTransaction(viewingTxValue.transaction)
                viewingTxId = null
            }
        )
    }

    val viewingEventValue = viewingEvent
    if (viewingEventValue != null) {
        EventDetailSheet(
            state = state,
            event = viewingEventValue,
            balances = state.eventBalances.filter { it.eventId == viewingEventValue.event.id },
            onDismiss = { viewingEventId = null },
            onEdit = {
                editingEventId = viewingEventValue.event.id
                eventEditorSeed = null
                showEventEditor = true
            },
            onDelete = onDeleteEvent,
            onSettle = onSettleEventBalance,
            onVoidSettlement = { paymentId ->
                onVoidEventSettlement(viewingEventValue.event.id, paymentId)
            }
        )
    }

    // === Layer 3: Calculator Bookkeeping Editor ===
    val editorTargetsReady =
        (editingTxId == null || editingTx?.transaction?.id == editingTxId) &&
            (offsetTargetTxId == null || offsetTargetTx?.transaction?.id == offsetTargetTxId)
    if (showEditor && editorTargetsReady) {
        TransactionEditorDialog(
            state = state,
            editing = editingTx,
            offsetTarget = offsetTargetTx,
            initialCategoryId = editorPresetCategoryId,
            initialRootType = editorPresetRootType,
            initialAccountId = editorPresetAccountId,
            initialDateMillis = editorPresetDateMillis,
            initialLedgerId = effectiveLedgerId ?: defaultLedger?.id,
            initialTemplate = null,
            onOpenEventEditor = { seed ->
                closeEditor()
                editingEventId = null
                eventEditorSeed = seed
                showEventEditor = true
            },
            onCopyAttachment = onCopyAttachment,
            onDeleteAttachment = onDeleteAttachment,
            loadTransaction = loadTransaction,
            observeOffsetTotalForTarget = observeOffsetTotalForTarget,
            onDismiss = { closeEditor() },
            onDelete = { tx -> onDeleteTransaction(tx) },
            onManageCategories = onManageCategories,
            loadMemoryRecommendation = recommendMemory,
            onSaveMemoryRule = onSaveMemoryRule,
            onSaveTemplate = onSaveTemplate,
            onSave = { payload, onResult ->
                // 保存成功后再关闭面板，失败时保留输入方便修改
                onSaveTransaction(payload) { ok ->
                    onResult(ok)
                    if (ok) {
                        if (searching && editingTx != null) {
                            updatedSearchId = editingTx?.transaction?.id
                            updatedSearchAmountCents = payload.draft.amountCents.value
                        }
                        closeEditor()
                    }
                }
            },
            onSaveAndContinue = { payload, onResult ->
                onSaveTransaction(payload) { ok -> onResult(ok) }
            }
        )
    }

    val editingEventValue = editingEventId?.let { id -> state.events.firstOrNull { it.event.id == id } }
    if (showEventEditor && (eventEditorSeed != null || editingEventValue != null)) {
        val fallbackSeed = eventEditorSeed ?: EventEditorSeed(
            title = editingEventValue?.event?.title.orEmpty(),
            occurredAtMillis = editingEventValue?.event?.occurredAtMillis ?: System.currentTimeMillis(),
            note = editingEventValue?.event?.note.orEmpty(),
            categoryId = editingEventValue?.orderedItems?.firstOrNull()?.categoryId,
            accountId = editingEventValue?.transactions?.firstOrNull { it.eventItemId != null }?.paymentAccountId,
            platformId = editingEventValue?.transactions?.firstOrNull { it.eventItemId != null }?.platformId,
            ledgerIds = editingEventValue?.ledgers?.map { it.id }.orEmpty()
        )
        EventEditorDialog(
            state = state,
            seed = fallbackSeed,
            editingEvent = editingEventValue,
            onDismiss = {
                showEventEditor = false
                eventEditorSeed = null
                editingEventId = null
            },
            onSave = { draft, onResult ->
                onSaveEvent(draft, onResult)
            }
        )
    }
}

@Composable
private fun BillsListPane(
    state: TuanJiUiState,
    highlightedId: Long?,
    updatedSearchAmountCents: Long?,
    onViewUpdate: (() -> Unit)?,
    catMap: Map<Long, CategoryEntity>,
    accMap: Map<Long, PaymentAccountEntity>,
    year: Int,
    monthZeroBased: Int,
    isCurrentMonth: Boolean,
    isArchivedLedgerView: Boolean = false,
    effectiveLedgerId: Long?,
    selectedRootFilter: RootType?,
    showSearchBar: Boolean,
    searchKeyword: String,
    monthSummary: LedgerPeriodSummary,
    displayedCount: Int,
    dayGroups: List<DayBillGroup>,
    searchSummary: LedgerPeriodSummary,
    isMonthLoading: Boolean,
    allLedgerBudgetNetExpenseCents: Long,
    onChangeMonth: (Int) -> Unit,
    onJumpToCurrentMonth: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenReceivables: () -> Unit,
    onOpenTemplates: () -> Unit,
    onImportBills: () -> Unit,
    onOpenReviewInbox: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectRootFilter: (RootType) -> Unit,
    onSelectLedgerFilter: (Long?) -> Unit,
    onManageLedgers: () -> Unit,
    onClickBudget: () -> Unit,
    onAddManual: () -> Unit,
    onClickTx: (TransactionWithDetails) -> Unit,
    onGoAiTab: () -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    var showLedgerMenu by remember { mutableStateOf(false) }

    val totalExpense = monthSummary.netExpenseCents
    val totalIncome = monthSummary.incomeCents
    val totalExcluded = monthSummary.excludedCents
    val balance = monthSummary.balanceCents

    // 预算始终按全部账本口径计算，不随上方账本筛选变化（由当前月份的全部账本明细汇总得到）
    val budgetMonthKey = remember(year, monthZeroBased) { YearMonth.of(year, monthZeroBased + 1).toString() }
    val totalBudgetCents = state.budgets
        .firstOrNull { it.yearMonth == budgetMonthKey && it.categoryId == 0L }?.amountCents ?: 0L
    val today = LocalToday.current.value
    val budgetProgress = remember(totalBudgetCents, allLedgerBudgetNetExpenseCents, year, monthZeroBased, today) {
        BudgetMath.progress(
            budgetCents = totalBudgetCents,
            netSpentCents = allLedgerBudgetNetExpenseCents,
            today = today,
            targetMonth = YearMonth.of(year, monthZeroBased + 1)
        )
    }

    val selectedLedgerName = remember(effectiveLedgerId, state.allLedgers) {
        effectiveLedgerId?.let { id -> state.allLedgers.firstOrNull { it.id == id }?.name } ?: "全部账本"
    }


    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // v7 定稿顶栏：[账本]  [< 12月 >]  [日历] [搜索] [+]
        item {
            BillsTopBar(
                selectedLedgerName = selectedLedgerName,
                year = year,
                monthZeroBased = monthZeroBased,
                currentYear = today.year,
                isArchivedLedgerView = isArchivedLedgerView,
                showSearchBar = showSearchBar,
                searchKeyword = searchKeyword,
                onOpenLedgerMenu = { showLedgerMenu = true },
                onChangeMonth = onChangeMonth,
                onOpenCalendar = onOpenCalendar,
                onToggleSearch = onToggleSearch,
                onAddManual = onAddManual
            ) {
                if (showLedgerMenu) LedgerDirectory(
                    state.allLedgers, effectiveLedgerId,
                    close = { showLedgerMenu = false },
                    onManage = onManageLedgers,
                    onSelect = onSelectLedgerFilter
                )
            }

            AnimatedVisibility(visible = showSearchBar) {
                val searchFocusRequester = remember { FocusRequester() }
                LaunchedEffect(showSearchBar) {
                    if (showSearchBar) {
                        runCatching { searchFocusRequester.requestFocus() }
                    }
                }
                OutlinedTextField(
                    value = searchKeyword,
                    onValueChange = onSearchChange,
                    placeholder = { Text("金额、分类、备注、账户、日期，空格组合…") },
                    singleLine = true,
                    shape = RoundedCornerShape(design.buttonCorner),
                    trailingIcon = {
                        if (searchKeyword.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清空")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .focusRequester(searchFocusRequester)
                )
            }
        }

        if (searchKeyword.isNotBlank() && !isMonthLoading) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "找到 ${displayedCount} 笔",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (searchSummary.incomeCents > 0L) {
                            Text(
                                financialAmount("收 ${FormatUtils.formatYuan(searchSummary.incomeCents)}"),
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.incomeColor
                            )
                        }
                        if (searchSummary.grossExpenseCount + searchSummary.offsetCount > 0) {
                            Text(
                                financialAmount("支 ${FormatUtils.formatYuan(searchSummary.netExpenseCents)}"),
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.expenseColor
                            )
                        }
                    }
                }
            }
        }

        // Visual-Hierarchy Hero Card: v5/v6 主题实色主卡（云岫深玉青 / 玄天黑曜金边 / 素笺宣纸墨框 / 青碧流光蓝）
        if (searchKeyword.isBlank() && (state.ledgerOverview.activeCount > 0 || state.budgets.isNotEmpty())) item {
            val hero = rememberTuanJiHeroPalette(vivid = true)
            TuanJiHeroCard(vivid = true, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp)) {
                // Hero Header Row (dynamic period title matching selected month)
                val heroPeriodTitle = when {
                    isArchivedLedgerView -> "历史账本 · 累计支出"
                    isCurrentMonth -> "本月支出"
                    else -> "${year}年${monthZeroBased + 1}月支出"
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = heroPeriodTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = hero.onHeroMuted,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                    if (!isArchivedLedgerView && !isCurrentMonth) {
                        TuanJiActionPill(
                            text = "回本月",
                            onClick = onJumpToCurrentMonth,
                            containerColor = hero.pillBg,
                            contentColor = hero.onHero,
                            leadingIcon = Icons.Rounded.Today,
                            iconSize = 13.dp,
                            horizontalPadding = 10.dp,
                            verticalPadding = 5.dp
                        )
                    }
                }

                // Giant Primary Expense Figure (clickable to filter expenses)
                FlowRow(
                    modifier = Modifier
                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                        .clickable { onSelectRootFilter(RootType.EXPENSE) }
                        .padding(vertical = 2.dp),
                    itemVerticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = financialAmount(FormatUtils.formatYuan(totalExpense)),
                        style = design.amountHeroStyle.copy(fontSize = 36.sp),
                        color = hero.onHero,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(14.sp, 36.sp)
                    )
                    if (selectedRootFilter == RootType.EXPENSE) {
                        Spacer(Modifier.width(8.dp))
                        Text("· 仅看支出", style = MaterialTheme.typography.labelMedium, color = hero.onHeroMuted)
                    }
                }
                if (monthSummary.offsetCents > 0L) {
                    Text(
                        text = financialAmount("已扣退款/报销 ${FormatUtils.formatYuan(monthSummary.offsetCents)}"),
                        style = MaterialTheme.typography.labelMedium,
                        color = hero.onHeroMuted,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(thickness = 0.6.dp, color = hero.divider)
                Spacer(Modifier.height(10.dp))

                AmountSummary(
                    metrics = listOf(
                        SummaryMetric(
                            if (budgetProgress != null) "预算 · 全部账本" else "预算",
                            when {
                                budgetProgress == null -> "去设置"
                                budgetProgress.overBudget -> "已用 ${budgetProgress.percentUsed}%"
                                else -> "${budgetProgress.percentUsed}%"
                            },
                            action = onClickBudget
                        ),
                        SummaryMetric(
                            if (selectedRootFilter == RootType.INCOME) "收入 ✓" else "收入",
                            FormatUtils.formatYuan(totalIncome)
                        ) { onSelectRootFilter(RootType.INCOME) },
                        SummaryMetric("结余", FormatUtils.formatYuan(balance, showPlus = balance > 0L))
                    ),
                    labelColor = hero.onHeroMuted,
                    valueColor = hero.onHero
                )
                if (budgetProgress != null) {
                    val dailyAvailable = budgetProgress.dailyAvailableCents
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = hero.pillBg,
                        shape = RoundedCornerShape(design.chipCorner),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(design.chipCorner))
                            .clickable(onClick = onClickBudget)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (budgetProgress.remainingDays != null && dailyAvailable != null) {
                                    "总预算 ${FormatUtils.formatYuan(budgetProgress.budgetCents)} · 日均可用 ${FormatUtils.formatYuan(dailyAvailable)}"
                                } else {
                                    "总预算 ${FormatUtils.formatYuan(budgetProgress.budgetCents)} · 已用 ${FormatUtils.formatYuan(budgetProgress.spentCents)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = hero.onHero,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (budgetProgress.overBudget) {
                                    "超 ${FormatUtils.formatPlainYuan(-budgetProgress.remainingCents)}"
                                } else {
                                    "剩 ${FormatUtils.formatPlainYuan(budgetProgress.remainingCents)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = hero.onHero,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (totalExcluded > 0L) {
                    Spacer(Modifier.height(6.dp))
                    val excludedSelected = selectedRootFilter == RootType.EXCLUDED
                    Text(
                        text = financialAmount("另有不计收支 ${FormatUtils.formatYuan(totalExcluded)}（${if (excludedSelected) "点此恢复全部" else "点此筛选"}）"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (excludedSelected) hero.onHero else hero.onHeroMuted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                            .clickable { onSelectRootFilter(RootType.EXCLUDED) }
                            .padding(vertical = 2.dp)
                    )
                }
            }
        }

        // v7 定稿 Hero 下方 4 项工具条（待核对 / 周期账单 / AA 活动 / 常用模板，历史账本下同样可达）
        if (!showSearchBar) {
            item(key = "bills_v7_tool_bar") {
                val hasPendingReview = state.pendingReviewCount > 0
                val hasPendingRecurring = state.pendingRecurringCount > 0
                val hasOpenReceivable = state.openReceivableTotalCents > 0L || state.openPayableTotalCents > 0L
                val tools = listOf(
                    BillsToolItem(
                        label = if (hasPendingReview) "待核对 (${state.pendingReviewCount})" else "待核对",
                        active = hasPendingReview,
                        onClick = onOpenReviewInbox
                    ),
                    BillsToolItem(
                        label = if (hasPendingRecurring) "周期账单 (${state.pendingRecurringCount})" else "周期账单",
                        active = hasPendingRecurring,
                        onClick = onOpenRecurring
                    ),
                    BillsToolItem(
                        label = "AA 活动",
                        active = hasOpenReceivable,
                        onClick = onOpenReceivables
                    ),
                    BillsToolItem(
                        label = if (state.templates.isNotEmpty()) "常用模板 (${state.templates.size})" else "常用模板",
                        active = false,
                        onClick = onOpenTemplates
                    )
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = when {
                        maxWidth < 300.dp && LocalDensity.current.fontScale > 1.6f -> 1
                        maxWidth < 350.dp || LocalDensity.current.fontScale > 1.15f -> 2
                        else -> 4
                    }
                    val cardSurface = if (design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.LIQUID_TURQUOISE) {
                        MaterialTheme.colorScheme.surfaceBright.copy(alpha = design.surfaceOverlayAlpha)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        tools.chunked(columns).forEach { group ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                group.forEach { tool ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(design.chipCorner))
                                            .clickable(onClick = tool.onClick),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(design.chipCorner),
                                            color = if (tool.active) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (design.isDark) 0.92f else 0.78f)
                                            } else {
                                                cardSurface
                                            },
                                            border = BorderStroke(
                                                0.8.dp,
                                                if (tool.active) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                                } else {
                                                    ext.cardBorder.copy(alpha = 0.85f)
                                                }
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (tool.active) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(5.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (design.backdropStyle == com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER) {
                                                                    ext.sealRed
                                                                } else {
                                                                    MaterialTheme.colorScheme.primary
                                                                }
                                                            )
                                                    )
                                                }
                                                Text(
                                                    tool.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (tool.active) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (tool.active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                }
            }
        }

        // Active Filter Indicator Chip (only appears when user actually filtered!)
        if (selectedRootFilter != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TuanJiActionPill(
                        text = "筛选：${selectedRootFilter.label}",
                        onClick = { onSelectRootFilter(selectedRootFilter) },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        trailingIcon = Icons.Rounded.Close,
                        trailingIconDescription = "取消筛选",
                        iconSize = 14.dp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 5.dp
                    )
                }
            }
        }

        if (isMonthLoading) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        } else if (displayedCount == 0) {
            item {
                TuanJiCard(contentPadding = PaddingValues(22.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (searchKeyword.isNotBlank() || selectedRootFilter != null) {
                            val kw = searchKeyword.trim()
                            val emptyTitle = when {
                                onViewUpdate != null && updatedSearchAmountCents != null && kw.isNotEmpty() ->
                                    "已改为 ${FormatUtils.formatYuan(updatedSearchAmountCents)}，不再匹配「$kw」"
                                onViewUpdate != null ->
                                    "账单已更新，不再符合当前筛选条件"
                                else ->
                                    "没有符合筛选条件的账单"
                            }
                            Text(
                                emptyTitle,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                onViewUpdate?.let { view ->
                                    OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = view) { Text("查看这笔账单") }
                                }
                                Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = {
                                    if (showSearchBar) onToggleSearch()
                                    selectedRootFilter?.let(onSelectRootFilter)
                                }) { Text(if (kw.isNotEmpty()) "清除搜索" else "清除筛选") }
                            }
                        } else {
                        val darkColorFilter = if (design.themeId.isDark) {
                            ColorFilter.colorMatrix(
                                ColorMatrix(
                                    floatArrayOf(
                                        0.78f, 0f, 0f, 0f, 0f,
                                        0f, 0.76f, 0f, 0f, 0f,
                                        0f, 0f, 0.85f, 0f, 0f,
                                        0f, 0f, 0f, 1f, 0f
                                    )
                                )
                            )
                        } else null
                        Image(
                            painter = painterResource(R.drawable.illustration_empty_state),
                            contentDescription = "暂无账单",
                            colorFilter = darkColorFilter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(145.dp)
                                .clip(RoundedCornerShape(design.cardCorner)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (state.ledgerOverview.activeCount == 0) "从第一笔开始" else "本月暂无流水",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (state.ledgerOverview.activeCount == 0) "随手记录今天的花费，或从旧账本导入。" else "可以手动记一笔，或切换账本和日期",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        FlowRow(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onAddManual, shape = RoundedCornerShape(design.buttonCorner), modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("记一笔", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(onClick = if (state.ledgerOverview.activeCount == 0) onImportBills else onGoAiTab, shape = RoundedCornerShape(design.buttonCorner), modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (state.ledgerOverview.activeCount == 0) "导入账单" else "找清欢智记", maxLines = 1, softWrap = false)
                            }
                        }
                        }
                    }
                }
            }
        } else {
            dayGroups.forEach { group ->
                val dayDate = group.dayDate
                val dayLabel = group.dayLabel
                val dayItems = group.items

                when (design.billListStyle) {
                    BillListStyle.JADE_GLASS_CARDS, BillListStyle.BOOK_LEDGER -> {
                        val isBook = design.billListStyle == BillListStyle.BOOK_LEDGER
                        item(key = "grp_$dayDate") {
                            val daySummaryText = remember(group.netExpenseCents, group.incomeCents) {
                                formatDaySummaryText(group.netExpenseCents, group.incomeCents)
                            }
                            TuanJiCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (isBook) ext.softHighlight
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
                                        )
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        dayLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (daySummaryText.isNotEmpty()) {
                                        Text(
                                            daySummaryText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                if (isBook) {
                                    HorizontalDivider(thickness = 0.8.dp, color = ext.cardBorder)
                                }
                                dayItems.forEachIndexed { idx, item ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            thickness = 0.5.dp,
                                            color = ext.cardBorder.copy(alpha = 0.72f)
                                        )
                                    }
                                    BillRowContent(
                                        item = item,
                                        catMap = catMap,
                                        accMap = accMap,
                                        isSelected = highlightedId == item.transaction.id,
                                        onClick = { onClickTx(item) }
                                    )
                                }
                            }
                        }
                    }

                    BillListStyle.STAR_ORBIT_CARDS, BillListStyle.FROSTED_FLOATING -> {
                        val isStar = design.billListStyle == BillListStyle.STAR_ORBIT_CARDS
                        item(key = "header_$dayDate") {
                            val daySummaryText = remember(group.netExpenseCents, group.incomeCents) {
                                formatDaySummaryText(group.netExpenseCents, group.incomeCents)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    dayLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isStar) ext.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (daySummaryText.isNotEmpty()) {
                                    Text(
                                        daySummaryText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        items(dayItems, key = { it.transaction.id }) { item ->
                            TuanJiCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onClickTx(item) }
                            ) {
                                BillRowContent(
                                    item = item,
                                    catMap = catMap,
                                    accMap = accMap,
                                    isSelected = highlightedId == item.transaction.id,
                                    onClick = null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 第 1 层账单行（严格极简：图标 + 分类 + 简短时间/备注 + 右侧金额；完整信息留给第 2 层详情卡）
 */
@Composable
private fun BillRowContent(
    item: TransactionWithDetails,
    catMap: Map<Long, CategoryEntity>,
    accMap: Map<Long, PaymentAccountEntity>,
    isSelected: Boolean,
    onClick: (() -> Unit)?
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    val tx = item.transaction
    val cat = catMap[tx.categoryId]
    val acc = tx.paymentAccountId?.let { accMap[it] }
    val moodObj = TransactionMood.fromCode(tx.mood)
    val isOffset = tx.offsetTargetId != null
    val isEventRow = tx.id < 0L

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

    val subtitle = buildList {
        add(FormatUtils.formatTimeOnly(tx.occurredAtMillis))
        if (isEventRow) {
            add(tx.note.ifBlank { "活动" })
        } else {
            when {
                tx.note.isNotBlank() -> add(tx.note)
                tx.merchant.isNotBlank() -> add(tx.merchant)
                acc != null -> add(acc.name)
            }
        }
    }.joinToString(" | ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { selected = isSelected }
            .then(if (isSelected) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) else Modifier)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.width(10.dp))
        }
        CartoonIconBadge(
            iconKey = cat?.iconKey ?: "food_rice",
            colorHex = cat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(),
            size = 40.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOffset) {
                    TuanJiTag(
                        text = tx.offsetKind?.label ?: "冲减",
                        containerColor = offsetTagBackground(ext.incomeColor, MaterialTheme.colorScheme.surface, isSelected),
                        contentColor = ext.incomeColor,
                        compact = true,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = if (isEventRow) tx.merchant.ifBlank { "活动分账" } else cat?.name ?: "待分类",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (moodObj != null && moodObj != TransactionMood.NEUTRAL) {
                    Spacer(Modifier.width(4.dp))
                    Text(moodObj.emoji, fontSize = 13.sp)
                }
                val entrySource = TransactionSourceBadge.resolve(tx.sourceDraftId, tx.createdByAi)
                val sourceBadge = TransactionSourceBadge.listBadgeLabel(entrySource)
                if (sourceBadge != null) {
                    Spacer(Modifier.width(5.dp))
                    val isAuto = entrySource == TransactionEntrySource.AUTO
                    TuanJiTag(
                        text = sourceBadge,
                        containerColor = if (isAuto) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                        },
                        contentColor = if (isAuto) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        compact = true,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (item.attachments.isNotEmpty()) {
                    Spacer(Modifier.width(3.dp))
                    Icon(Icons.Rounded.Photo, contentDescription = "含图片", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.secondary)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = financialAmount("$prefix${FormatUtils.formatYuan(tx.amountCents)}"),
            style = design.amountRowStyle,
            fontWeight = FontWeight.Bold,
            color = amountColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun DashedDivider(color: Color) {
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(1.dp)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = dashEffect
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillDetailSidePane(
    tx: TransactionWithDetails?,
    catMap: Map<Long, CategoryEntity>,
    platMap: Map<Long, PlatformEntity>,
    accMap: Map<Long, PaymentAccountEntity>,
    personMap: Map<Long, PersonEntity>,
    offsetTotalsByTarget: Map<Long, Long>,
    linkedOriginal: TransactionWithDetails?,
    linkedOriginalLoaded: Boolean = true,
    onEdit: (TransactionWithDetails) -> Unit,
    onDelete: (TransactionWithDetails) -> Unit,
    onCreateOffset: (TransactionWithDetails) -> Unit
) {
    val ext = LocalTuanJiColors.current

    if (tx == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("点左侧账单查看详情", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val txEntity = tx.transaction
    val isOffset = txEntity.offsetTargetId != null
    val offsetTotal = offsetTotalsByTarget[txEntity.id] ?: 0L
    val canOffset = !isOffset && txEntity.rootType == RootType.EXPENSE
    val cat = catMap[txEntity.categoryId]
    val plat = txEntity.platformId?.let { platMap[it] }
    val acc = txEntity.paymentAccountId?.let { accMap[it] }
    val person = txEntity.personId?.let { personMap[it] }

    val typeSummary = "${txEntity.offsetKind?.label ?: txEntity.rootType.label}${if (isOffset) "（冲减）" else ""}"
    val dateShort = FormatUtils.formatDateTime(txEntity.occurredAtMillis)

    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 固定头部：切换流水或向下滚动操作区时，始终保留类型、金额与日期，防止误删/误改。
        TuanJiCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CartoonIconBadge(cat?.iconKey ?: "food_rice", cat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 44.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            cat?.name ?: "待分类",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TuanJiTag(
                            text = typeSummary,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            compact = true
                        )
                    }
                    Text(
                        dateShort,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = financialAmount("${if (isOffset) "-" else ""}${FormatUtils.formatYuan(txEntity.amountCents)}"),
                    style = LocalTuanJiDesign.current.amountRowStyle,
                    fontWeight = FontWeight.Bold,
                    color = if (isOffset) ext.incomeColor else when (txEntity.rootType) {
                        RootType.EXPENSE -> ext.expenseColor
                        RootType.INCOME -> ext.incomeColor
                        RootType.EXCLUDED -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isOffset) {
                            if (linkedOriginal != null) {
                                val originalCat = catMap[linkedOriginal.transaction.categoryId]
                                Text(
                                    financialAmount("关联原支出：${originalCat?.name ?: "待分类"} · ${linkedOriginal.transaction.merchant.ifBlank { FormatUtils.formatFullDate(linkedOriginal.transaction.occurredAtMillis) }} · ${FormatUtils.formatYuan(linkedOriginal.transaction.amountCents)}"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (!linkedOriginalLoaded) {
                                Text("正在加载关联原支出…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text("关联原支出已不存在", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            }
                        } else if (canOffset && offsetTotal > 0L) {
                            Text(
                                financialAmount("已冲减 ${FormatUtils.formatYuan(offsetTotal)} · 剩余可冲减 ${FormatUtils.formatYuan((txEntity.amountCents - offsetTotal).coerceAtLeast(0L))}"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.incomeColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (txEntity.merchant.isNotBlank()) Text("商户：${txEntity.merchant}")
                        if (plat != null) Text("消费平台：${plat.name}")
                        if (acc != null) Text("支付账户：${acc.name}")
                        if (person != null) Text("关联人：${person.name}")
                        if (tx.ledgers.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                tx.ledgers.forEach {
                                    TuanJiTag(
                                        text = "#${it.name}",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                        if (txEntity.note.isNotBlank()) Text("备注：${txEntity.note}")

                        if (tx.attachments.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("备注图片", style = MaterialTheme.typography.labelLarge)
                            tx.attachments.forEach { att ->
                                BillAttachment(
                                    path = att.localPath,
                                    contentDescription = "账单图片",
                                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
                                )
                            }
                        }

                        if (canOffset) {
                            Spacer(Modifier.height(2.dp))
                            OutlinedButton(
                                shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                                onClick = { onCreateOffset(tx) },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("退款 / 报销冲减", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 2.dp)) {
                            Button(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { onEdit(tx) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("编辑", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { onDelete(tx) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error), modifier = Modifier.weight(1f).height(48.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("删除", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

// 选中行先在不透明表面合成标签，避免选中底和徽标连续染色。
internal fun offsetTagBackground(income: Color, surface: Color, selected: Boolean): Color {
    val tint = income.copy(alpha = 0.14f)
    return if (selected) tint.compositeOver(surface) else tint
}

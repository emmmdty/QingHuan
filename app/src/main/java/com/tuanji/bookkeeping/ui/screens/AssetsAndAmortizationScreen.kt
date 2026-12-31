package com.tuanji.bookkeeping.ui.screens

import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.sizeIn
import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ChevronLeft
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.BillSearchMatcher
import com.tuanji.bookkeeping.domain.DraftSnapshotEntry
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.AdaptiveTwoPane
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.IconAndColorPickerSection
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiDateSelectorRow
import com.tuanji.bookkeeping.ui.theme.TuanJiHeroCard
import com.tuanji.bookkeeping.ui.theme.rememberTuanJiHeroPalette
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop

@Composable
fun AssetsAndAmortizationScreen(
    savedAssetId: Long?,
    onSavedAssetVisible: () -> Unit,
    state: TuanJiUiState,
    selectedSubTab: Int,
    onSelectSubTab: (Int) -> Unit,
    onToggleHideAmounts: (Boolean) -> Unit,
    onSaveSnapshotPeriod: (Long?, String, Long, String, List<DraftSnapshotEntry>) -> Unit,
    onDeleteSnapshotPeriod: (AssetSnapshotPeriodEntity) -> Unit,
    onSaveAmortizationItem: (AmortizationItemEntity) -> Unit,
    onDeleteAmortizationItem: (AmortizationItemEntity) -> Unit,
    onIncrementUsage: (Long) -> Unit,
    onCreateRecurringFromSubscription: (AmortizationItemEntity) -> Unit = {},
    onManageAccounts: (() -> Unit)? = null,
    loadEntitiesBetween: suspend (Long, Long) -> List<TransactionEntity>
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val scope = rememberCoroutineScope()

    var showSnapshotEditor by remember { mutableStateOf(false) }
    var editingPeriod by remember { mutableStateOf<SnapshotPeriodWithEntries?>(null) }
    var showAmortEditor by remember { mutableStateOf(false) }
    var editingAmort by remember { mutableStateOf<AmortizationItemEntity?>(null) }
    var presetAmortType by remember { mutableStateOf<AmortizationItemType?>(null) }
    var viewingAmortId by remember { mutableStateOf<Long?>(null) }

    val viewingAmort = viewingAmortId?.let { id -> state.amortizationItems.firstOrNull { it.id == id } }

    // Smooth 3-page HorizontalPager: 0 = 资金资产, 1 = 大件物品, 2 = 周期订阅
    val subPagerState = rememberPagerState(
        initialPage = selectedSubTab.coerceIn(0, 2),
        pageCount = { 3 }
    )
    LaunchedEffect(selectedSubTab) {
        val target = selectedSubTab.coerceIn(0, 2)
        if (subPagerState.currentPage != target) {
            subPagerState.scrollToPage(target)
        }
    }
    LaunchedEffect(subPagerState.currentPage) {
        if (selectedSubTab != subPagerState.currentPage) {
            onSelectSubTab(subPagerState.currentPage)
        }
    }

    val durableCount = remember(state.amortizationItems) {
        state.amortizationItems.count { it.itemType == AmortizationItemType.DURABLE_ASSET }
    }
    val subCount = remember(state.amortizationItems) {
        state.amortizationItems.count { it.itemType == AmortizationItemType.SUBSCRIPTION }
    }

    fun triggerAddForCurrentTab() {
        if (state.hideAssetAmounts) return
        when (subPagerState.currentPage) {
            0 -> {
                editingPeriod = null
                showSnapshotEditor = true
            }
            1 -> {
                editingAmort = null
                presetAmortType = AmortizationItemType.DURABLE_ASSET
                showAmortEditor = true
            }
            else -> {
                editingAmort = null
                presetAmortType = AmortizationItemType.SUBSCRIPTION
                showAmortEditor = true
            }
        }
    }

    // 嵌套横滑边界控制：页内切换流畅不泄漏，仅在 0 页右滑 / 2 页左滑时自然透传给外层 5 栏 Pager
    val innerPagerGuard = remember(subPagerState) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val atLeftEdge = subPagerState.currentPage == 0 && available.x > 0f
                val atRightEdge = subPagerState.currentPage == 2 && available.x < 0f
                return if (atLeftEdge || atRightEdge) Offset.Zero else Offset(available.x, 0f)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tuanJiBackdrop(design, MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶栏合并式文字 Tab：资金 · 物品 · 订阅 直接置入顶栏左侧，彻底告别整行扁长分段条
            val assetTabs = listOf("资金", "物品", "订阅")
            val activeAccent = when (design.backdropStyle) {
                com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUANTIAN_COSMOS -> ext.goldAccent
                com.tuanji.bookkeeping.ui.theme.BackdropStyle.XUAN_PAPER -> ext.sealRed
                else -> MaterialTheme.colorScheme.primary
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    assetTabs.forEachIndexed { idx, title ->
                        val selected = subPagerState.currentPage == idx
                        Column(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(design.chipCorner))
                                .selectable(selected, role = androidx.compose.ui.semantics.Role.Tab) {
                                    scope.launch { subPagerState.animateScrollToPage(idx) }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = title,
                                style = if (selected) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (selected) 20.dp else 0.dp)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) activeAccent else Color.Transparent)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                            onToggleHideAmounts(!state.hideAssetAmounts)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                        color = if (state.hideAssetAmounts) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (state.hideAssetAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (state.hideAssetAmounts) "显示金额" else "隐藏金额",
                                tint = if (state.hideAssetAmounts) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
                if (!state.hideAssetAmounts) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                            .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                                triggerAddForCurrentTab()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = when (subPagerState.currentPage) {
                                        0 -> "新增盘点"
                                        1 -> "新增物品"
                                        else -> "新增订阅"
                                    },
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalPager(
                state = subPagerState,
                beyondViewportPageCount = 1,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = subPagerState,
                    snapPositionalThreshold = 0.22f
                ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .nestedScroll(innerPagerGuard)
            ) { page ->
                when (page) {
                    0 -> AssetSnapshotsTab(
                        savedAssetId = savedAssetId.takeIf { selectedSubTab == 0 },
                        onSavedAssetVisible = onSavedAssetVisible,
                        state = state,
                        hideAmounts = state.hideAssetAmounts,
                        onNewPeriod = {
                            editingPeriod = null
                            showSnapshotEditor = true
                        },
                        onEditPeriod = {
                            editingPeriod = it
                            showSnapshotEditor = true
                        },
                        onDeletePeriod = onDeleteSnapshotPeriod,
                        onManageAccounts = onManageAccounts,
                        loadEntitiesBetween = loadEntitiesBetween
                    )
                    1 -> SingleAmortizationTypePage(
                        savedAssetId = savedAssetId.takeIf { selectedSubTab == 1 },
                        onSavedAssetVisible = onSavedAssetVisible,
                        state = state,
                        itemType = AmortizationItemType.DURABLE_ASSET,
                        onAdd = {
                            editingAmort = null
                            presetAmortType = AmortizationItemType.DURABLE_ASSET
                            showAmortEditor = true
                        },
                        onClickItem = { viewingAmortId = it.id }
                    )
                    else -> SingleAmortizationTypePage(
                        savedAssetId = savedAssetId.takeIf { selectedSubTab == 2 },
                        onSavedAssetVisible = onSavedAssetVisible,
                        state = state,
                        itemType = AmortizationItemType.SUBSCRIPTION,
                        onAdd = {
                            editingAmort = null
                            presetAmortType = AmortizationItemType.SUBSCRIPTION
                            showAmortEditor = true
                        },
                        onClickItem = { viewingAmortId = it.id }
                    )
                }
            }
        }

    }

    // Layer 2: Item / Subscription Detail Sheet
    if (viewingAmort != null && !showAmortEditor) {
        AmortizationDetailSheet(
            item = viewingAmort,
            onDismiss = { viewingAmortId = null },
            onIncrementUsage = { onIncrementUsage(viewingAmort.id) },
            recurringRuleCreated = state.recurringBills.any { it.enabled && it.sourceAmortizationItemId == viewingAmort.id },
            onCreateRecurringFromSubscription = { onCreateRecurringFromSubscription(viewingAmort) },
            onEdit = {
                val target = viewingAmort
                editingAmort = target
                presetAmortType = target.itemType
                showAmortEditor = true
            },
            onDelete = {
                onDeleteAmortizationItem(viewingAmort)
                viewingAmortId = null
            }
        )
    }

    if (showSnapshotEditor) {
        SnapshotPeriodEditorDialog(
            editing = editingPeriod,
            latestPeriod = state.snapshotPeriods.firstOrNull(),
            allAccounts = state.paymentAccounts,
            onDismiss = { showSnapshotEditor = false },
            onSave = { id, title, time, note, entries ->
                onSaveSnapshotPeriod(id, title, time, note, entries)
                showSnapshotEditor = false
            }
        )
    }

    if (showAmortEditor) {
        AmortizationEditorDialog(
            editing = editingAmort,
            initialType = presetAmortType,
            onDismiss = { showAmortEditor = false },
            onDelete = if (editingAmort != null) { item ->
                viewingAmortId = null
                onDeleteAmortizationItem(item)
                showAmortEditor = false
            } else null,
            onSave = { item ->
                onSaveAmortizationItem(item)
                showAmortEditor = false
            }
        )
    }
}

@Composable
private fun SubTabPillSegment(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    Surface(
        shape = RoundedCornerShape(design.chipCorner),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = if (selected) BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
        modifier = modifier
            .clip(RoundedCornerShape(design.chipCorner))
            .selectable(selected, role = androidx.compose.ui.semantics.Role.Tab, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp),
                softWrap = false
            )
        }
    }
}

@Composable
private fun AssetSnapshotsTab(
    savedAssetId: Long?,
    onSavedAssetVisible: () -> Unit,
    state: TuanJiUiState,
    hideAmounts: Boolean,
    onNewPeriod: () -> Unit,
    onEditPeriod: (SnapshotPeriodWithEntries) -> Unit,
    onDeletePeriod: (AssetSnapshotPeriodEntity) -> Unit,
    onManageAccounts: (() -> Unit)? = null,
    loadEntitiesBetween: suspend (Long, Long) -> List<TransactionEntity>
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    var selectedPeriodId by remember {
        mutableStateOf(state.snapshotPeriods.firstOrNull()?.period?.id)
    }
    val periodsList = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(savedAssetId, state.snapshotPeriods) {
        val id = savedAssetId ?: return@LaunchedEffect
        if (state.snapshotPeriods.any { it.period.id == id }) {
            selectedPeriodId = id
            periodsList.scrollToItem(0)
            onSavedAssetVisible()
        }
    }
    var showTrendDialog by remember { mutableStateOf(false) }
    var showPeriodMenu by remember { mutableStateOf(false) }

    val selectedIdx = state.snapshotPeriods.indexOfFirst { it.period.id == selectedPeriodId }.coerceAtLeast(0)
    val selectedPeriod = state.snapshotPeriods.getOrNull(selectedIdx)
    val previousPeriod = state.snapshotPeriods.getOrNull(selectedIdx + 1)

    fun maskOrFormat(cents: Long, showPlus: Boolean = false): String =
        if (hideAmounts) "¥****" else FormatUtils.formatYuan(cents, showPlus = showPlus)

    if (selectedPeriod == null) {
        val hero = rememberTuanJiHeroPalette(vivid = true)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TuanJiHeroCard(vivid = true, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
                Text("净资产", style = MaterialTheme.typography.labelLarge, color = hero.onHeroMuted)
                Spacer(Modifier.height(6.dp))
                Text(
                    "待盘点",
                    style = design.amountHeroStyle,
                    color = hero.onHero,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "按实际余额盘点，流水不会自动折算成资产。",
                    style = MaterialTheme.typography.bodySmall,
                    color = hero.onHeroMuted
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CartoonIconBadge("pay_wechat", MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 56.dp)
                Spacer(Modifier.height(14.dp))
                Text("记第一期盘点", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "可先记录常用账户，下期自动带出非零余额。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onNewPeriod,
                    enabled = !hideAmounts,
                    shape = RoundedCornerShape(design.buttonCorner),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("记第一期盘点", maxLines = 1, softWrap = false)
                }
                if (onManageAccounts != null) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onManageAccounts) {
                        Text("账户管理")
                    }
                }
            }
        }
        return
    }

    val valuation = remember(selectedPeriod) { AssetSnapshotEngine.evaluatePeriod(selectedPeriod.entries) }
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
        AssetSnapshotEngine.computeReconciliation(selectedPeriod, previousPeriod, txsBetween)
    }

    AdaptiveTwoPane(
        primaryWeight = 0.58f,
        secondaryWeight = 0.42f,
        primaryPane = {
            LazyColumn(
                state = periodsList,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Layer 1 Clean Net Worth Hero Card: v6 主题实色主卡 + "趋势与对账 ›"
                item {
                    val hero = rememberTuanJiHeroPalette(vivid = true)
                    TuanJiHeroCard(vivid = true, contentPadding = PaddingValues(18.dp), showSeal = false) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "净资产（元）",
                                    modifier = Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = hero.onHeroMuted
                                )
                            }
                            TextButton(onClick = { showTrendDialog = true }) {
                                Text(
                                    "趋势与对账",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = hero.onHero
                                )
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = hero.onHero,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        FlowRow(
                            itemVerticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = financialAmount(maskOrFormat(valuation.netWorthCents)),
                                style = design.amountHeroStyle,
                                color = hero.onHero,
                                maxLines = 1,
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp, 36.sp),
                                softWrap = false
                            )
                            if (recon != null && recon.actualNetWorthDeltaCents != 0L && !hideAmounts) {
                                Surface(
                                    color = hero.pillBg,
                                    shape = RoundedCornerShape(design.chipCorner)
                                ) {
                                    Text(
                                        text = financialAmount("净值变化 " + FormatUtils.formatYuan(recon.actualNetWorthDeltaCents, showPlus = true)),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = hero.onHero,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        AmountSummary(
                            listOf(
                                SummaryMetric("总资产", maskOrFormat(valuation.totalAssetsCents)),
                                SummaryMetric("总负债", maskOrFormat(valuation.totalLiabilitiesCents))
                            ),
                            labelColor = hero.onHeroMuted,
                            valueColor = hero.onHero
                        )

                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = hero.divider)
                        Spacer(Modifier.height(8.dp))
                        // 期次左右直切（告别下拉菜单：左右箭头一键翻期）
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (state.snapshotPeriods.size > 1) {
                                    val hasOlder = selectedIdx < state.snapshotPeriods.lastIndex
                                    IconButton(
                                        onClick = {
                                            if (hasOlder) selectedPeriodId = state.snapshotPeriods[selectedIdx + 1].period.id
                                        },
                                        enabled = hasOlder,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ChevronLeft,
                                            contentDescription = "上一期盘点",
                                            tint = if (hasOlder) hero.onHero else hero.onHeroMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${selectedPeriod.period.title} · ${FormatUtils.formatShortDate(selectedPeriod.period.recordedAtMillis)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = hero.onHeroMuted
                                )
                                if (state.snapshotPeriods.size > 1) {
                                    val hasNewer = selectedIdx > 0
                                    IconButton(
                                        onClick = {
                                            if (hasNewer) selectedPeriodId = state.snapshotPeriods[selectedIdx - 1].period.id
                                        },
                                        enabled = hasNewer,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = "下一期盘点",
                                            tint = if (hasNewer) hero.onHero else hero.onHeroMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            TuanJiActionPill(
                                text = "编辑本期",
                                trailingIcon = Icons.Rounded.ChevronRight,
                                onClick = { onEditPeriod(selectedPeriod) },
                                enabled = !hideAmounts,
                                containerColor = Color.Transparent,
                                contentColor = hero.onHero
                            )
                        }
                    }
                }

                // Section Header + Inline "+ 记一期" Button
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "我的账户 · ${valuation.activeAccountCount} 个活跃",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        TuanJiActionPill(
                            text = "记一期",
                            onClick = onNewPeriod,
                            enabled = !hideAmounts,
                            leadingIcon = Icons.Rounded.Add,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            textStyle = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                // Grouped Account Cards (Clean Layer 1!)
                val grouped = selectedPeriod.entries.groupBy { it.groupTypeSnapshot }
                if (grouped.isEmpty()) {
                    item {
                        TuanJiCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                            Text("本期还没有账户", style = MaterialTheme.typography.titleMedium)
                            Text("点「记一期」添加账户并填写余额。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                grouped.forEach { (grpType, grpEntries) ->
                    val grpTotal = grpEntries.sumOf { if (it.isLiability) -it.balanceCents else it.balanceCents }
                    item(key = "grp_${grpType.name}") {
                        TuanJiCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(grpType.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "合计 ${maskOrFormat(grpTotal)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.5f))
                                grpEntries.forEach { entry ->
                                    val isZero = entry.balanceCents == 0L
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                                            .clickable(enabled = !hideAmounts) { onEditPeriod(selectedPeriod) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CartoonIconBadge(entry.iconKeySnapshot, entry.colorHexSnapshot, size = 38.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                entry.accountNameSnapshot,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isZero) {
                                                Text(
                                                    "已归零 · 下期隐藏",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else if (!hideAmounts && entry.note.isNotBlank()) {
                                                Text(
                                                    entry.note,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        val amountStr = if (hideAmounts) {
                                            "¥****"
                                        } else if (entry.isLiability && entry.balanceCents > 0) {
                                            "-${FormatUtils.formatYuan(entry.balanceCents)}"
                                        } else {
                                            FormatUtils.formatYuan(entry.balanceCents)
                                        }
                                        Text(
                                            text = financialAmount(amountStr),
                                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 16.sp),
                                            style = design.amountRowStyle,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isZero) MaterialTheme.colorScheme.onSurfaceVariant else if (entry.isLiability) ext.expenseColor else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        secondaryPane = {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("历次盘点净资产", style = MaterialTheme.typography.titleMedium)
                            state.snapshotPeriods.forEach { p ->
                                val v = AssetSnapshotEngine.evaluatePeriod(p.entries)
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { selectedPeriodId = p.period.id }.padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(p.period.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(maskOrFormat(v.netWorthCents), style = design.amountRowStyle, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            OutlinedButton(shape = RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner), onClick = { showTrendDialog = true }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                Text("查看完整趋势与对账", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    )

    // Layer 2: Full-Screen Asset Trend + Reconciliation Reference
    if (showTrendDialog) {
        AssetTrendAndReconDialog(
            state = state,
            initialPeriodId = selectedPeriod.period.id,
            hideAmounts = hideAmounts,
            onDismiss = { showTrendDialog = false },
            onSelectPeriod = { selectedPeriodId = it },
            onNewPeriod = {
                showTrendDialog = false
                onNewPeriod()
            },
            onEditPeriod = { sp ->
                showTrendDialog = false
                onEditPeriod(sp)
            },
            onDeletePeriod = onDeletePeriod,
            loadEntitiesBetween = loadEntitiesBetween
        )
    }
}

/**
 * 物品 / 订阅独立滑动页（由外层 HorizontalPager 支持左右滑切换，顶部分段控件切页、右下角按钮新增）
 */
@Composable
private fun SingleAmortizationTypePage(
    savedAssetId: Long?,
    onSavedAssetVisible: () -> Unit,
    state: TuanJiUiState,
    itemType: AmortizationItemType,
    onAdd: () -> Unit,
    onClickItem: (AmortizationItemEntity) -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    var showMaskedHint by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(showMaskedHint) {
        if (showMaskedHint) {
            android.widget.Toast.makeText(context, "先点右上角显示金额，再查看详情", android.widget.Toast.LENGTH_SHORT).show()
            showMaskedHint = false
        }
    }
    var statusFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }

    val typedAll = remember(state.amortizationItems, itemType) {
        state.amortizationItems.filter { it.itemType == itemType }
    }
    val searchTerms = remember(searchQuery) { BillSearchMatcher.parseTerms(searchQuery) }

    val filtered = remember(itemType, statusFilter, typedAll, searchTerms) {
        val statusMatched = if (itemType == AmortizationItemType.DURABLE_ASSET) {
            when (statusFilter) {
                "ACTIVE" -> typedAll.filter { it.status == AmortizationStatus.ACTIVE }
                "IDLE" -> typedAll.filter { it.status == AmortizationStatus.IDLE }
                "RETIRED" -> typedAll.filter { it.status == AmortizationStatus.RETIRED }
                "SOLD" -> typedAll.filter { it.status == AmortizationStatus.SOLD }
                else -> typedAll
            }
        } else {
            when (statusFilter) {
                "ACTIVE" -> typedAll.filter { it.status == AmortizationStatus.ACTIVE }
                "ENDED" -> typedAll.filter { it.status != AmortizationStatus.ACTIVE }
                else -> typedAll
            }
        }
        if (searchTerms.isEmpty()) statusMatched
        else statusMatched.filter { item ->
            BillSearchMatcher.matchesTextFields(
                searchTerms,
                listOf(item.name, item.accountLabel, item.categoryLabel, item.note)
            )
        }
    }

    val itemList = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(savedAssetId, filtered) {
        val id = savedAssetId ?: return@LaunchedEffect
        val index = filtered.indexOfFirst { it.id == id }
        if (index < 0) {
            statusFilter = "ALL"
            searchQuery = ""
        } else {
            // 前三项分别是汇总卡、搜索栏和筛选栏。首项保留汇总，其余定位到保存行。
            itemList.scrollToItem(if (index == 0) 0 else index + 3)
            onSavedAssetVisible()
        }
    }

    val activeMetrics = remember(typedAll) {
        typedAll
            .filter { it.countsTowardCurrentCost() }
            .map { it to AmortizationCalculator.calculate(it) }
    }
    val totalDaily = activeMetrics.sumOf { it.second.dailyCostCents }
    val totalRawCost = activeMetrics.sumOf { it.second.netCostCents }
    val isSub = itemType == AmortizationItemType.SUBSCRIPTION
    fun display(cents: Long) = if (state.hideAssetAmounts) "¥****" else FormatUtils.formatYuan(cents)

    val hero = rememberTuanJiHeroPalette(vivid = true)

    LazyColumn(
        state = itemList,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // v6 1:1 统一三页实色 Hero 主卡（在用物品原值 / 每 30 天均摊）
        item {
            TuanJiHeroCard(vivid = true, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = if (isSub) "每 30 天均摊" else "在用物品原值",
                    style = MaterialTheme.typography.labelLarge,
                    color = hero.onHeroMuted
                )
                Spacer(Modifier.height(6.dp))
                if (typedAll.isEmpty()) {
                    Text(
                        text = "暂无记录",
                        style = design.amountHeroStyle,
                        color = hero.onHero,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (isSub) "按每期价格和间隔天数估算。" else "从购入日开始计算每天的使用成本。",
                        style = MaterialTheme.typography.bodySmall,
                        color = hero.onHeroMuted
                    )
                } else {
                    Text(
                        text = financialAmount(if (isSub) display(AmortizationCalculator.subscriptionEstimate(activeMetrics, 30)) else display(totalRawCost)),
                        style = design.amountHeroStyle,
                        color = hero.onHero,
                        maxLines = 1,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp, 36.sp),
                        softWrap = false
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(thickness = 0.6.dp, color = hero.divider)
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(if (isSub) "生效" else "在用", style = MaterialTheme.typography.labelSmall, color = hero.onHeroMuted)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${activeMetrics.size} ${if (isSub) "项" else "件"}",
                                style = design.amountRowStyle,
                                fontWeight = FontWeight.Bold,
                                color = hero.onHero
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(if (isSub) "365 天估算" else "日均成本", style = MaterialTheme.typography.labelSmall, color = hero.onHeroMuted)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                financialAmount(if (isSub) display(AmortizationCalculator.subscriptionEstimate(activeMetrics, 365)) else "${display(totalDaily)}/天"),
                                style = design.amountRowStyle,
                                fontWeight = FontWeight.Bold,
                                color = hero.onHero
                            )
                        }
                    }
                }
            }
        }

        // 有数据时才展示搜索栏与状态筛选条
        if (typedAll.isNotEmpty()) {
            item {
                com.tuanji.bookkeeping.ui.theme.TuanJiSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = if (isSub) "搜索订阅名称、账号标签或备注" else "搜索物品名称、分类或备注"
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (itemType == AmortizationItemType.DURABLE_ASSET) {
                        val chips = listOf(
                            "ALL" to "全部 ${typedAll.size}",
                            "ACTIVE" to "服役中 ${typedAll.count { it.status == AmortizationStatus.ACTIVE }}",
                            "IDLE" to "闲置 ${typedAll.count { it.status == AmortizationStatus.IDLE }}",
                            "RETIRED" to "已退役 ${typedAll.count { it.status == AmortizationStatus.RETIRED }}",
                            "SOLD" to "已卖出 ${typedAll.count { it.status == AmortizationStatus.SOLD }}"
                        )
                        items(chips) { (code, label) ->
                            TuanJiFilterChip(
                                selected = statusFilter == code,
                                onClick = { statusFilter = code },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    } else {
                        val chips = listOf(
                            "ALL" to "全部 ${typedAll.size}",
                            "ACTIVE" to "订阅中 ${typedAll.count { it.status == AmortizationStatus.ACTIVE }}",
                            "ENDED" to "已停用 ${typedAll.count { it.status != AmortizationStatus.ACTIVE }}"
                        )
                        items(chips) { (code, label) ->
                            TuanJiFilterChip(
                                selected = statusFilter == code,
                                onClick = { statusFilter = code },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty() && typedAll.isNotEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (isSub) "没有符合筛选条件的订阅" else "没有符合筛选条件的物品")
                    TextButton(onClick = { statusFilter = "ALL"; searchQuery = "" }) { Text("查看全部") }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CartoonIconBadge(
                        iconKey = if (isSub) "sub_video" else "shop_digital",
                        colorHex = (if (isSub) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary).toArgb().toLong(),
                        size = 56.dp
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (isSub) "记第一个订阅" else "记第一件物品",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "只用于成本分析，不重复记账。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onAdd,
                        enabled = !state.hideAssetAmounts,
                        shape = RoundedCornerShape(design.buttonCorner),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isSub) "添加第一条订阅" else "添加第一件物品", maxLines = 1, softWrap = false)
                    }
                }
            }
        } else {
            // Layer 1 Clean Scannable Cards -> tap opens Layer 2 AmortizationDetailSheet!
            items(filtered, key = { it.id }) { item ->
                val metrics = remember(item) { AmortizationCalculator.calculate(item) }
                val isSub = item.itemType == AmortizationItemType.SUBSCRIPTION
                val statusColor = when (item.status) {
                    AmortizationStatus.ACTIVE -> ext.incomeColor
                    AmortizationStatus.IDLE -> ext.warningColor
                    AmortizationStatus.RETIRED -> ext.excludedColor
                    AmortizationStatus.SOLD -> MaterialTheme.colorScheme.primary
                }
                TuanJiCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    onClick = { if (!state.hideAssetAmounts) onClickItem(item) else showMaskedHint = true }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CartoonIconBadge(item.iconKey, item.colorHex, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                itemVerticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                TuanJiTag(
                                    text = item.status.displayLabel(isSub),
                                    containerColor = statusColor.copy(alpha = 0.14f),
                                    contentColor = statusColor,
                                    compact = true
                                )
                                if (isSub && item.status == AmortizationStatus.ACTIVE) {
                                    TuanJiTag(
                                        text = if (item.autoRenew) "自动续费" else "到期不续",
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        compact = true
                                    )
                                }
                                if (isSub && item.accountLabel.isNotBlank()) {
                                    TuanJiTag(
                                        text = item.accountLabel,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        compact = true
                                    )
                                }
                            }
                            val metaLine = if (isSub) {
                                val renewal = metrics.nextRenewalDateMillis
                                if (renewal != null && item.status == AmortizationStatus.ACTIVE) {
                                    "${if (item.autoRenew) "下次续费" else "到期"} ${FormatUtils.formatDotDate(renewal)}"
                                } else {
                                    "已停用 · 每 ${item.cycleDays} 天"
                                }
                            } else {
                                buildString {
                                    append("原价 ${display(metrics.netCostCents)} · ${metrics.heldDays}天")
                                    if (item.usageCount > 0) append(" · ${item.usageCount}次")
                                }
                            }
                            Text(
                                text = financialAmount(metaLine),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = financialAmount(if (isSub) display(metrics.netCostCents) else "${display(metrics.dailyCostCents)}/天"),
                                style = design.amountRowStyle,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = financialAmount(if (isSub) "每 ${item.cycleDays} 天" else "目标 ${display(metrics.targetDailyCostCents)}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapshotPeriodEditorDialog(
    editing: SnapshotPeriodWithEntries?,
    latestPeriod: SnapshotPeriodWithEntries?,
    allAccounts: List<PaymentAccountEntity>,
    onDismiss: () -> Unit,
    onSave: (Long?, String, Long, String, List<DraftSnapshotEntry>) -> Unit
) {
    val design = LocalTuanJiDesign.current
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp * 0.90f).dp
    val defaultTitle = editing?.period?.title ?: "${FormatUtils.formatMonthLabel(System.currentTimeMillis())}盘点"
    var title by remember { mutableStateOf(defaultTitle) }
    var note by remember { mutableStateOf(editing?.period?.note.orEmpty()) }
    var recordedAtMillis by remember { mutableLongStateOf(editing?.period?.recordedAtMillis ?: System.currentTimeMillis()) }
    var showAddAccountPicker by remember { mutableStateOf(false) }

    val draftEntries = remember {
        mutableStateListOf<DraftSnapshotEntry>().apply {
            if (editing != null) {
                addAll(
                    editing.entries.map {
                        DraftSnapshotEntry(
                            accountId = it.accountId,
                            accountName = it.accountNameSnapshot,
                            groupType = it.groupTypeSnapshot,
                            iconKey = it.iconKeySnapshot,
                            colorHex = it.colorHexSnapshot,
                            balanceCents = it.balanceCents,
                            isLiability = it.isLiability,
                            note = it.note
                        )
                    }
                )
            } else {
                addAll(AssetSnapshotEngine.buildNextPeriodDraftEntries(latestPeriod, allAccounts))
            }
        }
    }
    val textMap = remember {
        mutableStateMapOf<Long, String>().apply {
            draftEntries.forEach { put(it.accountId, FormatUtils.formatPlainYuan(it.balanceCents)) }
        }
    }
    val invalidAccountIds = remember { mutableStateMapOf<Long, Boolean>() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogHeight)
                .imePadding()
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(design.dialogCorner),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (editing == null) "记一期资产盘点" else "编辑资产盘点", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
                Text(
                    "已自动带出上期非零余额；把某账户填为 0 后，下期新建盘点将自动隐藏。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("盘点标题") },
                            singleLine = true,
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        TuanJiDateSelectorRow(
                            selectedMillis = recordedAtMillis,
                            onDateMillisChanged = { recordedAtMillis = it },
                            label = "盘点日期"
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("备注（选填）") },
                            singleLine = true,
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    items(draftEntries, key = { it.accountId }) { item ->
                        val textVal = textMap[item.accountId] ?: FormatUtils.formatPlainYuan(item.balanceCents)
                        val isInvalid = invalidAccountIds[item.accountId] == true
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(design.chipCorner)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CartoonIconBadge(item.iconKey, item.colorHex, size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.accountName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (isInvalid) "请输入有效数字"
                                        else if (item.isLiability) "填当前待还金额"
                                        else if (item.inheritedFromPrevious) "沿用上期余额"
                                        else item.groupType.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isInvalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                OutlinedTextField(
                                    value = textVal,
                                    onValueChange = { v ->
                                        textMap[item.accountId] = v
                                        val parsed = if (v.isBlank()) 0L else FormatUtils.parseYuanToCents(v)
                                        if (parsed == null || parsed < 0L) {
                                            invalidAccountIds[item.accountId] = true
                                        } else {
                                            invalidAccountIds[item.accountId] = false
                                            val idx = draftEntries.indexOfFirst { it.accountId == item.accountId }
                                            if (idx >= 0) draftEntries[idx] = item.copy(balanceCents = parsed)
                                        }
                                    },
                                    isError = isInvalid,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Decimal,
                                        imeAction = ImeAction.Next
                                    ),
                                    modifier = Modifier.width(120.dp)
                                )
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = { showAddAccountPicker = true },
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("添加或恢复其他账户", maxLines = 1)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                val hasError = invalidAccountIds.values.any { it }
                Button(
                    onClick = {
                        if (hasError) return@Button
                        onSave(
                            editing?.period?.id,
                            title.ifBlank { defaultTitle },
                            recordedAtMillis,
                            note,
                            draftEntries.toList()
                        )
                    },
                    enabled = !hasError,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(design.buttonCorner)
                ) {
                    Text(if (hasError) "请修正标红金额" else "保存本期盘点", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showAddAccountPicker) {
        val existingIds = draftEntries.map { it.accountId }.toSet()
        val available = allAccounts.filter { it.id !in existingIds }
        TuanJiAlertDialog(
            onDismissRequest = { showAddAccountPicker = false },
            title = { Text("添加账户到本期盘点") },
            text = {
                if (available.isEmpty()) Text("所有账户都已在列表里")
                else Column {
                    AccountDirectory(available, selected = null) { selected ->
                        val acc = available.firstOrNull { it.id == selected } ?: return@AccountDirectory
                        draftEntries.add(
                            DraftSnapshotEntry(
                                accountId = acc.id,
                                accountName = acc.name,
                                groupType = acc.groupType,
                                iconKey = acc.iconKey,
                                colorHex = acc.colorHex,
                                balanceCents = 0L,
                                isLiability = acc.isLiability
                            )
                        )
                        textMap[acc.id] = "0"
                        showAddAccountPicker = false
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddAccountPicker = false }) { Text("关闭") } }
        )
    }
}

internal fun AmortizationItemEntity.countsTowardCurrentCost() =
    status == AmortizationStatus.ACTIVE ||
        (itemType == AmortizationItemType.DURABLE_ASSET && status == AmortizationStatus.IDLE)

internal fun AmortizationStatus.displayLabel(subscription: Boolean): String = if (!subscription) label else when (this) {
    AmortizationStatus.ACTIVE -> "订阅中"
    AmortizationStatus.IDLE -> "已暂停"
    AmortizationStatus.RETIRED, AmortizationStatus.SOLD -> "已结束"
}

internal fun amortizationCyclePresets(isSub: Boolean): List<Pair<String, Int>> =
    if (isSub) listOf("每周" to 7, "按月" to 30, "按季" to 90, "按年" to 365)
    else listOf("1 年" to 365, "2 年" to 730, "3 年" to 1095, "4 年" to 1460)

internal data class AmortizationCycleSelection(
    val presetDays: Int?,
    val customDaysText: String = ""
) {
    val isCustom: Boolean get() = presetDays == null
}

private val explicitCustomCycleLabelRegex = Regex("""^每\s*\d+\s*天$""")

internal fun initialAmortizationCycleSelection(
    editing: AmortizationItemEntity?,
    isSub: Boolean
): AmortizationCycleSelection {
    if (editing == null) {
        return AmortizationCycleSelection(presetDays = if (isSub) 30 else 365)
    }
    // 旧版快捷标签有「1年」「按年」等写法，只有「每 N 天」明确表示手填。
    val explicitCustom = explicitCustomCycleLabelRegex.matches(editing.billingCycleLabel.trim())
    return if (!explicitCustom && amortizationCyclePresets(isSub).any { it.second == editing.cycleDays }) {
        AmortizationCycleSelection(presetDays = editing.cycleDays)
    } else {
        AmortizationCycleSelection(presetDays = null, customDaysText = editing.cycleDays.toString())
    }
}

internal fun resolveAmortizationCycle(
    selection: AmortizationCycleSelection,
    isSub: Boolean
): Pair<Int, String>? {
    val presetDays = selection.presetDays
    if (presetDays != null) {
        val label = amortizationCyclePresets(isSub).first { it.second == presetDays }.first
        return presetDays to label
    }
    val days = selection.customDaysText.trim().toIntOrNull() ?: return null
    if (days <= 0) return null
    return days to "每 $days 天"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AmortizationEditorDialog(
    editing: AmortizationItemEntity?,
    initialType: AmortizationItemType? = null,
    onDismiss: () -> Unit,
    onDelete: ((AmortizationItemEntity) -> Unit)?,
    onSave: (AmortizationItemEntity) -> Unit
) {
    val design = LocalTuanJiDesign.current
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp * 0.90f).dp
    var name by remember { mutableStateOf(editing?.name.orEmpty()) }
    var nameError by remember { mutableStateOf<String?>(null) }
    val itemType = editing?.itemType ?: initialType ?: AmortizationItemType.DURABLE_ASSET
    val isSub = itemType == AmortizationItemType.SUBSCRIPTION
    val kind = if (isSub) "订阅" else "物品"
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    var cycleError by remember { mutableStateOf(false) }
    var categoryLabel by remember { mutableStateOf(editing?.categoryLabel ?: if (isSub) "会员服务" else "数码电子") }
    var priceText by remember { mutableStateOf(editing?.purchasePriceCents?.let { FormatUtils.formatPlainYuan(it) }.orEmpty()) }
    var priceError by remember { mutableStateOf<String?>(null) }
    var purchaseDateMillis by remember { mutableLongStateOf(editing?.purchaseDateMillis ?: System.currentTimeMillis()) }
    var extraText by remember { mutableStateOf(editing?.extraCostCents?.takeIf { it > 0 }?.let { FormatUtils.formatPlainYuan(it) }.orEmpty()) }
    var resaleText by remember { mutableStateOf(editing?.resaleValueCents?.takeIf { it > 0 }?.let { FormatUtils.formatPlainYuan(it) }.orEmpty()) }
    var cycleSelection by remember(editing?.id, isSub) {
        mutableStateOf(initialAmortizationCycleSelection(editing, isSub))
    }
    var autoRenew by remember { mutableStateOf(editing?.autoRenew ?: true) }
    var status by remember { mutableStateOf(editing?.status ?: AmortizationStatus.ACTIVE) }
    var iconKey by remember { mutableStateOf(editing?.iconKey ?: if (isSub) "sub_ai" else "shop_digital") }
    val defaultColor = MaterialTheme.colorScheme.primary.toArgb().toUInt().toLong()
    var colorHex by remember { mutableLongStateOf(editing?.colorHex ?: defaultColor) }
    var note by remember { mutableStateOf(editing?.note.orEmpty()) }
    var accountLabel by remember { mutableStateOf(editing?.accountLabel.orEmpty()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogHeight)
                .imePadding()
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(design.dialogCorner),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (editing == null) "添加$kind" else "编辑$kind", modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, maxLines = 1,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp, 22.sp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (editing != null && onDelete != null) {
                            IconButton(
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除$kind", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        TextButton(onClick = onDismiss) { Text("取消") }
                    }
                }
                LazyColumn(state = listState, modifier = Modifier.testTag("amortization-form").weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; nameError = null },
                            label = { Text(if (isSub) "订阅名称" else "物品名称") },
                            isError = nameError != null,
                            supportingText = nameError?.let { m -> { Text(m) } },
                            singleLine = true,
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (isSub) {
                        item {
                            OutlinedTextField(
                                value = accountLabel,
                                onValueChange = { accountLabel = it.take(48) },
                                label = { Text("订阅账号 / 身份标签（选填，建议脱敏）") },
                                placeholder = { Text("如 主号、工作号、a***@gmail.com") },
                                singleLine = true,
                                shape = RoundedCornerShape(design.buttonCorner),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = priceText,
                            onValueChange = { priceText = it; priceError = null },
                            label = { Text(if (isSub) "每期费用（元）" else "购入金额（元）") },
                            isError = priceError != null,
                            supportingText = priceError?.let { m -> { Text(m) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        TuanJiDateSelectorRow(
                            selectedMillis = purchaseDateMillis,
                            onDateMillisChanged = { purchaseDateMillis = it },
                            label = if (isSub) "订阅开始日期" else "购入日期（用于计算真实日均）"
                        )
                    }
                    item {
                        Text(if (isSub) "续费间隔" else "目标使用周期", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            amortizationCyclePresets(isSub).forEach { (lbl, days) ->
                                TuanJiFilterChip(
                                    selected = cycleSelection.presetDays == days,
                                    onClick = {
                                        cycleSelection = cycleSelection.copy(presetDays = days)
                                        cycleError = false
                                    },
                                    label = { Text(lbl, maxLines = 1, softWrap = false) }
                                )
                            }
                            TuanJiFilterChip(
                                selected = cycleSelection.isCustom,
                                onClick = {
                                    cycleSelection = cycleSelection.copy(presetDays = null)
                                    cycleError = false
                                },
                                label = { Text("自定义", maxLines = 1, softWrap = false) }
                            )
                        }
                        if (cycleSelection.isCustom) {
                            OutlinedTextField(
                                value = cycleSelection.customDaysText,
                                onValueChange = {
                                    cycleSelection = AmortizationCycleSelection(presetDays = null, customDaysText = it)
                                    cycleError = false
                                },
                                isError = cycleError,
                                supportingText = if (cycleError) ({ Text("请输入大于 0 的整数天数") }) else null,
                                label = { Text("自定义天数") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                shape = RoundedCornerShape(design.buttonCorner),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (isSub && status == AmortizationStatus.ACTIVE) {
                        item {
                            SettingsSwitchRow(
                                title = "自动续费",
                                subtitle = "仅记录续费方式，实际扣款请在服务商处管理",
                                checked = autoRenew,
                                onCheckedChange = { autoRenew = it },
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!isSub) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = extraText, onValueChange = { extraText = it }, label = { Text("配件/维修费") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = resaleText, onValueChange = { resaleText = it }, label = { Text("二手卖出价") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    item {
                        Text("当前状态", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AmortizationStatus.entries.filterNot { isSub && it == AmortizationStatus.SOLD }.forEach { st ->
                            TuanJiFilterChip(
                                selected = status.displayLabel(isSub) == st.displayLabel(isSub),
                                onClick = { status = st }, label = { Text(st.displayLabel(isSub)) }
                            )
                            }
                        }
                    }
                    item { OutlinedTextField(value = categoryLabel, onValueChange = { categoryLabel = it }, label = { Text("分类标签") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注") }, modifier = Modifier.fillMaxWidth()) }
                    item {
                        IconAndColorPickerSection(
                            selectedIconKey = iconKey,
                            selectedColorHex = colorHex,
                            onIconSelected = { iconKey = it },
                            onColorSelected = { colorHex = it }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        var hasErr = false
                        if (name.isBlank()) {
                            nameError = "请输入名称"
                            hasErr = true
                        }
                        val priceCents = FormatUtils.parseYuanToCents(priceText)
                        if (priceCents == null || priceCents <= 0L) {
                            priceError = "请输入大于 0 的金额"
                            hasErr = true
                        }
                        val resolvedCycle = resolveAmortizationCycle(cycleSelection, isSub)
                        cycleError = resolvedCycle == null
                        if (hasErr || priceCents == null || resolvedCycle == null) {
                            val cycleItemIndex = if (isSub) 4 else 3
                            scope.launch { listState.scrollToItem(if (hasErr) 0 else cycleItemIndex) }
                            return@Button
                        }
                        val (days, cycleLabel) = resolvedCycle
                        val extraCents = FormatUtils.parseYuanToCents(extraText) ?: 0L
                        val resaleCents = FormatUtils.parseYuanToCents(resaleText) ?: 0L
                        onSave(
                            AmortizationItemEntity(
                                id = editing?.id ?: 0L,
                                name = name.trim(),
                                itemType = itemType,
                                categoryLabel = categoryLabel.ifBlank { "未分组" },
                                iconKey = iconKey,
                                colorHex = colorHex,
                                purchasePriceCents = priceCents,
                                extraCostCents = extraCents,
                                resaleValueCents = resaleCents,
                                purchaseDateMillis = purchaseDateMillis,
                                endDateMillis = if (status == AmortizationStatus.RETIRED || status == AmortizationStatus.SOLD) {
                                    editing?.endDateMillis ?: System.currentTimeMillis()
                                } else null,
                                cycleDays = days,
                                billingCycleLabel = cycleLabel,
                                usageCount = editing?.usageCount ?: 0,
                                autoRenew = autoRenew,
                                status = status,
                                note = note.trim(),
                                accountLabel = if (isSub) accountLabel.trim() else ""
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(design.buttonCorner)
                ) {
                    Text("保存", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showDeleteConfirm && editing != null && onDelete != null) {
        TuanJiConfirmDialog(
            title = "删除$kind？",
            message = "确认删除「${editing.name}」吗？删除后无法恢复，已记账单会保留。",
            onConfirm = { onDelete(editing) },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

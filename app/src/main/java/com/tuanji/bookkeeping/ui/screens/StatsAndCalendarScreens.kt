package com.tuanji.bookkeeping.ui.screens

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxHeight

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.theme.ChartStyle
import com.tuanji.bookkeeping.ui.theme.CartoonIconBadge
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiCard
import com.tuanji.bookkeeping.ui.theme.TuanJiProgressBar
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.rememberReduceMotion
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop
import com.tuanji.bookkeeping.ui.components.LocalToday
import com.tuanji.bookkeeping.ui.components.TuanJiActionPill
import com.tuanji.bookkeeping.ui.components.TuanJiTag
import com.tuanji.bookkeeping.domain.StatsDimension
import com.tuanji.bookkeeping.domain.StatsGranularity
import com.tuanji.bookkeeping.domain.StatsGroup
import com.tuanji.bookkeeping.domain.StatsMetric
import com.tuanji.bookkeeping.domain.StatsPeriod
import com.tuanji.bookkeeping.domain.resolve
import com.tuanji.bookkeeping.domain.StatsSnapshot
import com.tuanji.bookkeeping.domain.groups
import com.tuanji.bookkeeping.ui.components.AdaptiveTwoPane
import com.tuanji.bookkeeping.ui.components.AdaptiveWidthClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

internal data class CategorySlice(
    val categoryId: Long,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val totalCents: Long,
    val count: Int
)

private data class ResolvedStatsSnapshot(
    val snapshot: StatsSnapshot,
    val dimension: StatsDimension,
    val root: RootType,
    val groups: List<StatsGroup>
)

@Composable
fun StatsTabScreen(
    state: TuanJiUiState,
    initialLedgerId: Long?,
    observeStatsInRange: (Long, Long, Long?) -> Flow<List<TransactionEntity>>,
    onSelectTransaction: (Long) -> Unit,
    onAddManual: (Long?) -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val today by LocalToday.current
    var granularity by remember { mutableStateOf(StatsGranularity.MONTH) }
    var periodOffset by remember { mutableIntStateOf(0) }
    var selectedLedgerId by remember(initialLedgerId) { mutableStateOf(initialLedgerId) }
    var showLedgerMenu by remember { mutableStateOf(false) }
    var trendMetric by remember { mutableStateOf(StatsMetric.EXPENSE) }
    var compare by remember { mutableStateOf(false) }
    var breakdownRoot by remember { mutableStateOf(RootType.EXPENSE) }
    var dimension by remember { mutableStateOf(StatsDimension.CATEGORY) }
    var rankingRoot by remember { mutableStateOf(RootType.EXPENSE) }
    val catMap = remember(state.allCategories) { state.allCategories.associateBy { it.id } }
    val directories = remember(state.allPeople, state.allPaymentAccounts, state.allPlatforms) {
        val people = state.allPeople.associate { it.id to it.name }
        mapOf(
            StatsDimension.PERSON to state.allPeople.associate {
                it.id to listOfNotNull(people[it.parentId], it.name).joinToString(" · ")
            },
            StatsDimension.ACCOUNT to state.allPaymentAccounts.associate {
                it.id to statsAccountLabel(it.name, it.lastFour)
            },
            StatsDimension.PLATFORM to state.allPlatforms.associate { it.id to it.name }
        )
    }
    val period = remember(granularity, periodOffset, today) { StatsPeriod(granularity, periodOffset, today) }
    val statsFlow = remember(period, selectedLedgerId, catMap, directories) {
        observeStatsInRange(period.queryStart, period.queryEnd, selectedLedgerId)
            .map { period.resolve(it, catMap) }
            .combine(snapshotFlow { dimension to breakdownRoot }) { snapshot, (groupBy, root) ->
                val groups = snapshot.stats.groups(root, groupBy, directories[groupBy].orEmpty())
                ResolvedStatsSnapshot(snapshot, groupBy, root, groups)
            }
            .flowOn(Dispatchers.Default)
    }
    // 周期切换保留完整快照。只换维度时复用已加载的本期流水，不重查 SQL。
    val content = statsFlow.collectAsStateWithLifecycle(initialValue = null).value
    val snapshot = content?.snapshot
    val stats = snapshot?.stats
    val total = stats?.total
    val periodLabel = snapshot?.period?.label ?: period.label
    val topTransactions = stats?.top?.get(rankingRoot).orEmpty()
    var highlightedSlot by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(snapshot?.period, selectedLedgerId, trendMetric) { highlightedSlot = null }
    var detailKey by remember(snapshot?.period, selectedLedgerId, content?.root, content?.dimension) {
        mutableStateOf<String?>(null)
    }
    var expanded by remember(snapshot?.period, selectedLedgerId, content?.root, content?.dimension) {
        mutableStateOf(false)
    }
    val selectedGroup = detailKey?.let { key -> content?.groups?.firstOrNull { it.key == key } }
    if (selectedGroup != null) {
        StatsDetail(selectedGroup, dimension, periodLabel, catMap, { detailKey = null }, onSelectTransaction)
    }

    val selectedLedgerName = remember(selectedLedgerId, state.allLedgers) {
        selectedLedgerId?.let { id -> state.allLedgers.firstOrNull { it.id == id }?.name } ?: "全部账本"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .tuanJiBackdrop(design, MaterialTheme.colorScheme.background)
    ) {
        // Top Bar (v7: title + ledger selector + primary '+' button)
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                when (design.chartStyle) {
                    ChartStyle.STAR_MANDALA -> "星盘统计"
                    ChartStyle.SOLAR_RIBBON -> "岁时统计"
                    else -> "收支统计"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    TuanJiActionPill(
                        text = selectedLedgerName,
                        onClick = { showLedgerMenu = true },
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder),
                        trailingIcon = Icons.Rounded.KeyboardArrowDown,
                        iconSize = 16.dp,
                        horizontalPadding = 12.dp,
                        verticalPadding = 7.dp,
                        textStyle = MaterialTheme.typography.labelLarge
                    )
                    if (showLedgerMenu) LedgerDirectory(
                        state.allLedgers, selectedLedgerId, close = { showLedgerMenu = false }
                    ) { selectedLedgerId = it }
                }
                IconButton(
                    onClick = { onAddManual(selectedLedgerId) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(design.buttonCorner),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, contentDescription = "记一笔", modifier = Modifier.size(21.dp))
                        }
                    }
                }
            }
        }

        val spacing = Arrangement.spacedBy(12.dp)
        val padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        val empty = total == null || total.recordCount == 0
        fun LazyListScope.insights() {
            if (snapshot == null || empty) return
            item { StatsMetricsCard(snapshot) }
            if (!snapshot.period.future) {
                item { StatsComparisonCard(snapshot) }
                item {
                    StatsTrendCard(
                        snapshot, trendMetric, compare, highlightedSlot,
                        onMetric = { trendMetric = it }, onCompare = { compare = it }, onSelect = { highlightedSlot = it }
                    )
                }
            }
            item {
                StatsRanking(topTransactions, catMap, rankingRoot, { rankingRoot = it }, onSelectTransaction)
            }
        }

        val overview: @Composable (AdaptiveWidthClass) -> Unit = { width ->
            LazyColumn(contentPadding = padding, verticalArrangement = spacing) {
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        StatsOptions(
                            options = StatsGranularity.entries,
                            current = granularity,
                            label = { it.label }
                        ) { g ->
                            granularity = g
                            periodOffset = 0
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { periodOffset-- },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一周期", modifier = Modifier.size(18.dp))
                            }
                            Text(
                                periodLabel,
                                modifier = Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                autoSize = TextAutoSize.StepBased(9.sp, 12.sp)
                            )
                            IconButton(
                                onClick = { periodOffset++ },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "下一周期", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (content == null || total == null) return@LazyColumn
                if (empty) {
                    item {
                        TuanJiCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
                            Text("这一周期还没有收支，记账后就能查看分类和趋势。")
                            Spacer(Modifier.height(12.dp))
                            androidx.compose.material3.Button(
                                onClick = { onAddManual(selectedLedgerId) },
                                shape = RoundedCornerShape(design.buttonCorner)
                            ) { Text("记一笔") }
                        }
                    }
                } else {
                    item {
                        TuanJiCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
                            AmountSummary(listOf(
                                SummaryMetric("支出", FormatUtils.formatYuan(total.netExpenseCents), ext.expenseColor),
                                SummaryMetric("收入", FormatUtils.formatYuan(total.incomeCents), ext.incomeColor),
                                SummaryMetric("结余", FormatUtils.formatYuan(total.balanceCents), MaterialTheme.colorScheme.primary)
                            ))
                        }
                    }
                    item {
                        StatsBreakdown(
                            content, expanded, onExpand = { expanded = it },
                            onRoot = { breakdownRoot = it }, onDimension = { dimension = it },
                            onDetail = { detailKey = it }
                        )
                    }
                }
                if (!width.isDualPane) insights()
            }
        }
        if (empty) overview(AdaptiveWidthClass.COMPACT) else AdaptiveTwoPane(
            primaryWeight = 0.5f,
            secondaryWeight = 0.5f,
            primaryPane = overview,
            secondaryPane = {
                LazyColumn(contentPadding = padding, verticalArrangement = spacing) { insights() }
            }
        )
    }
}

@Composable
private fun StatsRanking(
    topTransactions: List<TransactionEntity>,
    catMap: Map<Long, CategoryEntity>,
    rankingRoot: RootType,
    onRoot: (RootType) -> Unit,
    onSelectTransaction: (Long) -> Unit
) {
    val ext = LocalTuanJiColors.current
    val design = LocalTuanJiDesign.current
    TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text("单笔${rankingRoot.label}排行", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            SmallRootToggle(rankingRoot, onRoot)
        }
        if (topTransactions.isEmpty()) {
            Text("本周期暂无记录", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        topTransactions.forEachIndexed { index, tx ->
            if (index > 0) HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder.copy(alpha = 0.55f))
            StatsEntryRow(tx, catMap[tx.categoryId], index + 1, onSelectTransaction)
        }
    }
}

@Composable
private fun StatsDetail(
    group: StatsGroup,
    dimension: StatsDimension,
    periodLabel: String,
    catMap: Map<Long, CategoryEntity>,
    close: () -> Unit,
    onSelectTransaction: (Long) -> Unit
) {
    val entries = remember(group) {
        group.entries.sortedWith(compareByDescending<TransactionEntity> { it.occurredAtMillis }.thenByDescending { it.id })
    }
    StatsDialog(group.name, "$periodLabel · ${entries.size} 笔", close) {
        item { StatsAmount(group.amount, hero = true) }
        items(entries, key = { it.id }) { tx ->
            StatsEntryRow(tx, catMap[tx.categoryId], null, onSelectTransaction, dimension)
        }
    }
}

@Composable
private fun StatsDialog(title: String, subtitle: String, close: () -> Unit, content: LazyListScope.() -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SyncDialogSystemBars()
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.statusBarsPadding().navigationBarsPadding()) {
                com.tuanji.bookkeeping.ui.components.SettingsScaffold(
                    title = title, onBack = close, scrollable = false, subtitle = subtitle
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = content
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsEntryRow(
    tx: TransactionEntity,
    cat: CategoryEntity?,
    rank: Int?,
    onSelect: (Long) -> Unit,
    dimension: StatsDimension? = null
) {
    val ext = LocalTuanJiColors.current
    val refund = LedgerMath.isOffset(tx)
    val income = tx.rootType == RootType.INCOME
    Row(
        Modifier.fillMaxWidth().clickable { onSelect(tx.id) }.heightIn(min = 48.dp).padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (rank != null) Text(
            rank.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold,
            color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        CartoonIconBadge(cat?.iconKey ?: "pending_help", cat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 32.dp)
        Column(Modifier.weight(1f)) {
            val category = cat?.name ?: "待分类"
            val title = when {
                rank != null -> category
                dimension == StatsDimension.MERCHANT -> tx.note.ifBlank { category }
                else -> tx.merchant.ifBlank { tx.note.ifBlank { category } }
            }
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (rank == null) {
                val details = listOf(category, tx.note).filter { it.isNotBlank() && it != title }.distinct()
                if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                val caption = if (rank == null) FormatUtils.formatFullDate(tx.occurredAtMillis) else
                    listOf(FormatUtils.formatShortDate(tx.occurredAtMillis), tx.note.ifBlank { tx.merchant })
                        .filter { it.isNotBlank() }.joinToString(" · ")
                Text(if (refund) "冲减 · $caption" else caption, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                StatsAmount(
                    if (refund || (rank != null && !income)) -tx.amountCents else tx.amountCents,
                    showPlus = rank != null, color = if (income || refund) ext.incomeColor else ext.expenseColor
                )
            }
        }
    }
}

@Composable
private fun StatsBreakdown(
    content: ResolvedStatsSnapshot,
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
    onRoot: (RootType) -> Unit,
    onDimension: (StatsDimension) -> Unit,
    onDetail: (String) -> Unit
) {
    val ext = LocalTuanJiColors.current
    val groups = content.groups
    val category = content.dimension == StatsDimension.CATEGORY
    val dimension = content.dimension.label
    val title = "${dimension}构成"
    val positiveTotal = remember(groups) { groups.sumOf { it.amount.coerceAtLeast(0L) } }
    val palette = ext.chartPalette
    val groupRow: @Composable (Int, StatsGroup) -> Unit = { index, group ->
        StatsGroupRow(group, palette[index % palette.size], positiveTotal) { onDetail(group.key) }
    }
    // 商户可能有数千个。展开时按需渲染，返回后保留选择和滚动位置。
    if (expanded && !category) {
        StatsDialog(title, "${content.snapshot.period.label} · ${content.root.label}", { onExpand(false) }) {
            itemsIndexed(groups, key = { _, group -> group.key }) { index, group -> groupRow(index, group) }
        }
    }
    TuanJiCard(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            SmallRootToggle(content.root, onRoot)
        }
        StatsOptions(StatsDimension.entries, content.dimension, { it.label }, onDimension)
        Spacer(Modifier.height(8.dp))
        if (groups.isEmpty()) {
            Text("本周期暂无${content.root.label}数据", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@TuanJiCard
        }
        if (positiveTotal == 0L && content.root == RootType.EXPENSE) {
            Text("本期有退款或报销，${dimension}净额均不大于零。点击查看明细。", style = MaterialTheme.typography.bodyMedium)
        } else if (category) {
            val slices = remember(groups) {
                groups.filter { it.amount > 0 }.map { group ->
                    val item = requireNotNull(group.category)
                    CategorySlice(item.categoryId, item.name, item.iconKey, item.colorHex, group.amount, group.entries.size)
                }
            }
            val total = content.snapshot.stats.total
            ThemeCategoryPrimaryChart(
                LocalTuanJiDesign.current.chartStyle, slices, positiveTotal,
                if (content.root == RootType.EXPENSE) total.netExpenseCents else total.incomeCents,
                content.root.label, palette, ext.goldAccent, ext.cardBorder
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
            groups.take(if (expanded && category) groups.size else 5).forEachIndexed { index, group ->
                groupRow(index, group)
            }
        }
        if (groups.size > 5) {
            androidx.compose.material3.TextButton(
                onClick = { onExpand(!expanded) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(if (expanded && category) "收起" else "查看全部 ${groups.size} 个$dimension")
            }
        }
        if (positiveTotal > 0 && groups.any { it.amount < 0 }) {
            Text("净额为负的${dimension}未计入占比。", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatsGroupRow(group: StatsGroup, barColor: Color, total: Long, onClick: () -> Unit) {
    val ratio = if (group.amount > 0) group.amount.toFloat() / total else 0f
    val pct = categoryPercentage(group.amount, total)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        group.category?.let {
            CartoonIconBadge(it.iconKey, it.colorHex, size = 34.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(barColor))
                    Spacer(Modifier.width(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${group.name} ·", style = MaterialTheme.typography.labelLarge)
                        Text("$pct (${group.entries.size}笔)", style = MaterialTheme.typography.labelLarge)
                    }
                }
                StatsAmount(group.amount)
            }
            Spacer(Modifier.height(5.dp))
            TuanJiProgressBar(
                progress = { ratio },
                color = barColor,
                height = 6.dp
            )
        }
    }
}

/**
 * 记账日历全屏子页（挂载于路由栈，非 Dialog 弹窗）：每天显示收支金额，点日期查看当天明细 + 一键补记当日一笔。
 */
@Composable
fun BillCalendarPage(
    state: TuanJiUiState,
    initialYear: Int,
    initialMonthZeroBased: Int,
    initialLedgerId: Long?,
    observeTransactionsInRange: (Long, Long) -> Flow<List<TransactionWithDetails>>,
    onSelectTransaction: (Long) -> Unit,
    onAddOnDate: (Long, Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val today by LocalToday.current

    var currentYm by remember { mutableStateOf(YearMonth.of(initialYear, initialMonthZeroBased + 1)) }
    var selectedDate by remember {
        mutableStateOf(
            if (currentYm == YearMonth.from(today)) today else currentYm.atDay(1)
        )
    }
    var selectedLedgerId by remember(initialLedgerId) { mutableStateOf(initialLedgerId) }
    var showLedgerMenu by remember { mutableStateOf(false) }

    val catMap = remember(state.allCategories) { state.allCategories.associateBy { it.id } }
    val (monthStart, monthEnd) = remember(currentYm) {
        FormatUtils.monthRange(currentYm.year, currentYm.monthValue - 1)
    }

    val monthAllTxsFlow = remember(monthStart, monthEnd) {
        observeTransactionsInRange(monthStart, monthEnd)
    }
    val monthAllTxs: List<TransactionWithDetails> by monthAllTxsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val monthTxs = remember(monthAllTxs, selectedLedgerId) {
        monthAllTxs.filter { item ->
            selectedLedgerId == null || item.ledgers.any { it.id == selectedLedgerId }
        }
    }

    val txsByDate = remember(monthTxs) {
        monthTxs.groupBy { FormatUtils.toLocalDate(it.transaction.occurredAtMillis) }
    }
    val selectedDayTxs = txsByDate[selectedDate].orEmpty()
    val summaries = remember(txsByDate) {
        val emptyDay = LedgerMath.summarize(emptyList<TransactionWithDetails>())
        txsByDate.mapValues { (_, day) -> LedgerMath.summarize(day) }.withDefault { emptyDay }
    }
    val amountStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp)
    val amountMeasurer = rememberTextMeasurer()

    val firstDayOfMonth = currentYm.atDay(1)
    val leadingBlanks = (firstDayOfMonth.dayOfWeek.value - 1).coerceIn(0, 6) // Monday = 0
    val totalDays = currentYm.lengthOfMonth()
    val cells = remember(currentYm) {
        buildList<LocalDate?> {
            repeat(leadingBlanks) { add(null) }
            for (d in 1..totalDays) add(currentYm.atDay(d))
            while (size % 7 != 0) add(null)
        }
    }

    val selectedLedgerName = remember(selectedLedgerId, state.allLedgers) {
        selectedLedgerId?.let { id -> state.allLedgers.firstOrNull { it.id == id }?.name } ?: "全部账本"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .tuanJiBackdrop(design, MaterialTheme.colorScheme.background)
    ) {
        // Top Bar
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
                Text("记账日历", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Box(modifier = Modifier.padding(end = 8.dp)) {
                TuanJiActionPill(
                    text = selectedLedgerName,
                    onClick = { showLedgerMenu = true },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(LocalTuanJiDesign.current.cardBorderWidth, ext.cardBorder),
                    trailingIcon = Icons.Rounded.KeyboardArrowDown,
                    iconSize = 16.dp,
                    horizontalPadding = 12.dp,
                    verticalPadding = 6.dp,
                    textStyle = MaterialTheme.typography.labelLarge
                )
                if (showLedgerMenu) LedgerDirectory(
                    state.allLedgers, selectedLedgerId, close = { showLedgerMenu = false }
                ) { selectedLedgerId = it }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                // Month Switcher
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            currentYm = currentYm.minusMonths(1)
                            selectedDate = currentYm.atDay(1)
                        }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "上月")
                        }
                        Text("${currentYm.year}年${currentYm.monthValue}月", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        IconButton(onClick = {
                            currentYm = currentYm.plusMonths(1)
                            selectedDate = currentYm.atDay(1)
                        }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "下月")
                        }
                    }
                    if (currentYm != YearMonth.from(today)) {
                        TuanJiActionPill(
                            "回今天",
                            { currentYm = YearMonth.from(today); selectedDate = today },
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                // 优先留足七个热区，再对称分配边距。只有视口不足 336dp 时才滚动。
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val minimum = 48.dp * 7
                    val inset = ((maxWidth - minimum) / 2).coerceIn(0.dp, 12.dp)
                    val grid = if (maxWidth < minimum) {
                        Modifier.horizontalScroll(rememberScrollState()).width(minimum)
                    } else Modifier.fillMaxWidth().padding(horizontal = inset)
                    val cardPad = 6.dp
                    val available = with(LocalDensity.current) {
                        ((maxOf(minimum, maxWidth) - inset * 2 - cardPad * 2) / 7 - 4.dp).toPx() - 1
                    }
                    val minText = with(LocalDensity.current) { 10.dp.toSp() }
                    fun fitAmount(cents: Long): androidx.compose.ui.text.TextStyle {
                        val width = amountMeasurer.measure(financialDelta(cents), amountStyle, softWrap = false).size.width
                        if (width <= available) return amountStyle
                        // 极长金额保留全部数字，字号触及下限后随内容增高。
                        return amountStyle.copy(fontSize = maxOf(minText.value, 10f * available / width).sp)
                    }
                    TuanJiCard(
                        modifier = grid,
                        contentPadding = PaddingValues(horizontal = cardPad, vertical = 8.dp)
                    ) {
                        // Weekday Headers
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                                Text(
                                    wd,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = ext.cardBorder.copy(alpha = 0.55f),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )

                        // Calendar Grid
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            cells.chunked(7).forEach { week ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    week.forEach { date ->
                                        if (date == null) {
                                            Spacer(modifier = Modifier.weight(1f).height(48.dp))
                                        } else {
                                            val dayList = txsByDate[date].orEmpty()
                                            val daySummary = summaries.getValue(date)
                                            val dayExp = daySummary.netExpenseCents
                                            val dayInc = daySummary.incomeCents
                                            val isToday = date == today
                                            val isSelected = date == selectedDate

                                            Surface(
                                                shape = RoundedCornerShape(design.chipCorner),
                                                color = when {
                                                    isSelected -> MaterialTheme.colorScheme.primary
                                                    isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                                    else -> Color.Transparent
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(design.chipCorner))
                                                    .selectable(isSelected, role = Role.RadioButton) { selectedDate = date }
                                                    .semantics {
                                                        contentDescription = "${date.year}年${date.monthValue}月${date.dayOfMonth}日，" +
                                                            "${dayList.size}笔，净支出${FormatUtils.formatYuan(dayExp)}，收入${FormatUtils.formatYuan(dayInc)}"
                                                    }
                                            ) {
                                                Column(
                                                    modifier = Modifier.fillMaxSize().padding(vertical = 4.dp, horizontal = 2.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                                                ) {
                                                    Text(
                                                        text = if (isToday) "今" else "${date.dayOfMonth}",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = if (isSelected || isToday) FontWeight.ExtraBold else FontWeight.Medium,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        if (dayExp <= 0L && daySummary.offsetCount > 0) {
                                                            Text("冲减", color = if (isSelected) MaterialTheme.colorScheme.onPrimary else ext.incomeColor, fontSize = 10.sp, lineHeight = 13.sp)
                                                        } else if (dayExp > 0L) {
                                                            Text(
                                                                text = financialDelta(-dayExp),
                                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else ext.expenseColor,
                                                                style = fitAmount(-dayExp)
                                                            )
                                                        }
                                                        if (dayInc > 0L) {
                                                            Text(
                                                                text = financialDelta(dayInc),
                                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else ext.incomeColor,
                                                                style = fitAmount(dayInc)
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
                }
                Spacer(Modifier.height(10.dp))

                // Selected Day Details Header + List
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日（${selectedDayTxs.size}笔）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    TuanJiActionPill(
                        text = "补记当日",
                        leadingIcon = Icons.Rounded.Add,
                        iconSize = 14.dp,
                        onClick = { onAddOnDate(FormatUtils.localDateToMillisKeepingTime(selectedDate), selectedLedgerId) },
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

            }
            if (selectedDayTxs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("这一天还没有记账记录", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(selectedDayTxs, key = { it.transaction.id }) { item ->
                    val tx = item.transaction
                    val cat = catMap[tx.categoryId]
                    val isOffset = tx.offsetTargetId != null
                    val amtColor = if (isOffset) ext.incomeColor else when (tx.rootType) {
                        RootType.EXPENSE -> ext.expenseColor
                        RootType.INCOME -> ext.incomeColor
                        RootType.EXCLUDED -> ext.excludedColor
                    }
                    val prefix = if (isOffset) "-" else when (tx.rootType) {
                        RootType.EXPENSE -> "-"
                        RootType.INCOME -> "+"
                        RootType.EXCLUDED -> ""
                    }
                    TuanJiCard(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        onClick = { onSelectTransaction(tx.id) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CartoonIconBadge(cat?.iconKey ?: "other", cat?.colorHex ?: MaterialTheme.colorScheme.primary.toArgb().toLong(), size = 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = (cat?.name ?: "待分类") + if (isOffset) "（${tx.offsetKind?.label ?: "冲减"}）" else "",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1
                                )
                                Text(
                                    listOfNotNull(
                                        FormatUtils.formatTimeOnly(tx.occurredAtMillis),
                                        tx.note.takeIf { it.isNotBlank() } ?: tx.merchant.takeIf { it.isNotBlank() }
                                    ).joinToString(" | "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                financialAmount("$prefix${FormatUtils.formatYuan(tx.amountCents)}"),
                                style = design.amountRowStyle,
                                color = amtColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 仅在未开启系统「移除动画」且当前主题为玄天星象星盘图时启动旋转动画。 */
internal fun shouldAnimateStarMandala(reduceMotion: Boolean, chartStyle: ChartStyle): Boolean =
    !reduceMotion && chartStyle == ChartStyle.STAR_MANDALA

/**
 * 随 4 套主题各自切换数据可视化形态的分类主图：
 * - CELADON_DONUT（云岫玉露）：青瓷留白圆环
 * - STAR_MANDALA（玄天星象）：杉浦康平式道韵同心星轨图
 * - SOLAR_RIBBON（素笺道卷）：中国传统节气色谱比例带
 * - CRYSTAL_ARC（青碧琉璃）：圆帽通透琉璃光环
 */
@Composable
internal fun ThemeCategoryPrimaryChart(
    chartStyle: ChartStyle,
    slices: List<CategorySlice>,
    breakdownTotal: Long,
    netBreakdownTotal: Long,
    rootLabel: String,
    palette: List<Color>,
    goldAccent: Color,
    cardBorder: Color
) {
    val validSlices = slices.filter { it.totalCents > 0L }
    if (validSlices.isEmpty() || breakdownTotal <= 0L) return
    val topSlice = validSlices.first()
    val topPctText = categoryPercentage(topSlice.totalCents, breakdownTotal)

    when (chartStyle) {
        ChartStyle.STAR_MANDALA -> {
            val topOrbits = validSlices.take(5)
            var focusedOrbitIdx by remember(topOrbits) { mutableIntStateOf(0) }
            val safeIdx = focusedOrbitIdx.coerceIn(0, topOrbits.lastIndex)
            val focusedSlice = topOrbits[safeIdx]
            val focusedPctText = categoryPercentage(focusedSlice.totalCents, breakdownTotal)
            val focusedColor = palette[safeIdx % palette.size]
            val discCenter = Color(0xFF15273D)
            val discMid = Color(0xFF0E1B2D)
            val discEdge = Color(0xFF09121F)
            val moonCyan = Color(0xFF6DB8A6)

            // 尊重系统「移除动画」；正常模式下 1:1 对齐 v7 原型 24s 顺 / 32s 逆，在 Canvas 绘制阶段读取状态
            val reduceMotion = rememberReduceMotion()
            val animateMandala = shouldAnimateStarMandala(reduceMotion, chartStyle)
            val spinCwState: State<Float>
            val spinCcwState: State<Float>
            if (animateMandala) {
                val infinite = rememberInfiniteTransition(label = "star_mandala_motion")
                spinCwState = infinite.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 24_000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "mandala_cw"
                )
                spinCcwState = infinite.animateFloat(
                    initialValue = 360f,
                    targetValue = 0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 32_000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "mandala_ccw"
                )
            } else {
                spinCwState = remember { mutableFloatStateOf(0f) }
                spinCcwState = remember { mutableFloatStateOf(360f) }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(if (animateMandala) "star-mandala-animating" else "star-mandala-static"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .widthIn(max = 252.dp).fillMaxWidth().aspectRatio(1f)
                        .clip(CircleShape)
                        .clickable(
                            enabled = topOrbits.size > 1,
                            onClickLabel = "切换高亮星轨"
                        ) {
                            focusedOrbitIdx = (safeIdx + 1) % topOrbits.size
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val dialScale = maxWidth / 252.dp
                    Spacer(Modifier.size(246.dp * dialScale).drawWithCache {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = size.minDimension / 2f - 4.dp.toPx()
                        val coreRadius = 46.dp.toPx() * dialScale
                        val discBrush = Brush.radialGradient(
                            0f to discCenter, 0.62f to discMid, 1f to discEdge,
                            center = Offset(cx, cy), radius = outerR
                        )
                        val coreBrush = Brush.radialGradient(
                            colors = listOf(Color(0xFF192C44), Color(0xFF0A1422)),
                            center = Offset(cx, cy), radius = coreRadius
                        )
                        val coreDash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
                        val d = 2.6.dp.toPx()
                        val diamond = Path().apply {
                            moveTo(0f, -d)
                            lineTo(d, 0f)
                            lineTo(0f, d)
                            lineTo(-d, 0f)
                            close()
                        }
                        val starSeeds = listOf(
                            Triple(0.18f, 0.24f, 1.2f),
                            Triple(0.81f, 0.21f, 1.5f),
                            Triple(0.24f, 0.78f, 1.1f),
                            Triple(0.76f, 0.79f, 1.3f),
                            Triple(0.86f, 0.56f, 1.0f),
                            Triple(0.14f, 0.48f, 1.1f),
                            Triple(0.62f, 0.14f, 1.0f),
                            Triple(0.36f, 0.87f, 1.2f)
                        )
                        onDrawBehind {
                            val cwAngle = spinCwState.value
                            val ccwAngle = spinCcwState.value

                            // 1. 深空星盘底盘（径向微光渐变，衬托星轨与星芒）
                            drawCircle(
                                brush = discBrush,
                                radius = outerR,
                                center = Offset(cx, cy)
                            )

                            // 2. 轻微背景星尘点（确定性布局，不喧宾夺主）
                            starSeeds.forEach { (sx, sy, sr) ->
                                drawCircle(
                                    color = Color(0xFFFFF4D2).copy(alpha = 0.28f),
                                    radius = sr.dp.toPx(),
                                    center = Offset(size.width * sx, size.height * sy)
                                )
                            }

                            // 3. 八方位经纬准线
                            val bezelInnerR = outerR - 11.dp.toPx()
                            for (i in 0 until 8) {
                                val rad = Math.toRadians(i * 45.0 - 90.0)
                                val cosA = kotlin.math.cos(rad).toFloat()
                                val sinA = kotlin.math.sin(rad).toFloat()
                                drawLine(
                                    color = goldAccent.copy(alpha = if (i % 2 == 0) 0.16f else 0.08f),
                                    start = Offset(cx + cosA * (coreRadius + 4.dp.toPx()), cy + sinA * (coreRadius + 4.dp.toPx())),
                                    end = Offset(cx + cosA * bezelInnerR, cy + sinA * bezelInnerR),
                                    strokeWidth = 0.75.dp.toPx()
                                )
                            }

                            // 3.5 双倾椭圆浑天旋转星轨（与设计稿玄天中轴同源：24s 顺时针金轨 + 32s 逆时针月青轨，带运行星珠）
                            val armillaryRx = bezelInnerR - 3.dp.toPx()
                            val armillaryRy = armillaryRx * 0.36f
                            rotate(degrees = 32f + cwAngle, pivot = Offset(cx, cy)) {
                                drawOval(
                                    color = goldAccent.copy(alpha = 0.28f),
                                    topLeft = Offset(cx - armillaryRx, cy - armillaryRy),
                                    size = Size(armillaryRx * 2f, armillaryRy * 2f),
                                    style = Stroke(width = 1.dp.toPx())
                                )
                                val beadX = cx + armillaryRx * 0.88f
                                val beadY = cy + armillaryRy * 0.47f
                                drawCircle(
                                    color = goldAccent.copy(alpha = 0.35f),
                                    radius = 4.2.dp.toPx(),
                                    center = Offset(beadX, beadY)
                                )
                                drawCircle(
                                    color = Color(0xFFFFF3CE),
                                    radius = 2.dp.toPx(),
                                    center = Offset(beadX, beadY)
                                )
                            }
                            rotate(degrees = -32f + ccwAngle, pivot = Offset(cx, cy)) {
                                drawOval(
                                    color = moonCyan.copy(alpha = 0.24f),
                                    topLeft = Offset(cx - armillaryRx, cy - armillaryRy),
                                    size = Size(armillaryRx * 2f, armillaryRy * 2f),
                                    style = Stroke(width = 0.9.dp.toPx())
                                )
                                val beadX = cx - armillaryRx * 0.86f
                                val beadY = cy + armillaryRy * 0.50f
                                drawCircle(
                                    color = moonCyan.copy(alpha = 0.34f),
                                    radius = 3.8.dp.toPx(),
                                    center = Offset(beadX, beadY)
                                )
                                drawCircle(
                                    color = moonCyan,
                                    radius = 1.8.dp.toPx(),
                                    center = Offset(beadX, beadY)
                                )
                            }

                            // 4. 外环双金圈与 72/12 分度星仪刻度 + 四方菱形星标
                            drawCircle(
                                color = goldAccent.copy(alpha = 0.42f),
                                radius = outerR,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.dp.toPx())
                            )
                            drawCircle(
                                color = goldAccent.copy(alpha = 0.22f),
                                radius = bezelInnerR,
                                center = Offset(cx, cy),
                                style = Stroke(width = 0.8.dp.toPx())
                            )
                            for (i in 0 until 72) {
                                val rad = Math.toRadians(i * 5.0 - 90.0)
                                val cosA = kotlin.math.cos(rad).toFloat()
                                val sinA = kotlin.math.sin(rad).toFloat()
                                val isCardinal = i % 18 == 0
                                val isMajor = i % 6 == 0
                                val tickLen = when {
                                    isCardinal -> 8.dp.toPx()
                                    isMajor -> 5.5.dp.toPx()
                                    else -> 2.8.dp.toPx()
                                }
                                drawLine(
                                    color = goldAccent.copy(
                                        alpha = when {
                                            isCardinal -> 0.95f
                                            isMajor -> 0.62f
                                            else -> 0.24f
                                        }
                                    ),
                                    start = Offset(cx + cosA * (outerR - 1.dp.toPx()), cy + sinA * (outerR - 1.dp.toPx())),
                                    end = Offset(cx + cosA * (outerR - 1.dp.toPx() - tickLen), cy + sinA * (outerR - 1.dp.toPx() - tickLen)),
                                    strokeWidth = if (isCardinal) 1.5.dp.toPx() else if (isMajor) 1.dp.toPx() else 0.7.dp.toPx()
                                )
                                if (isCardinal) {
                                    val dx = cx + cosA * (outerR - 5.dp.toPx())
                                    val dy = cy + sinA * (outerR - 5.dp.toPx())
                                    translate(dx, dy) { drawPath(diamond, color = Color(0xFFFFF2CC)) }
                                }
                            }

                            // 5. 缓旋同心星轨（交替顺/逆缓慢公转 + 外发光晕 + 高对比流光星弧 + 轨道星珠）
                            val outerOrbitR = bezelInnerR - 8.dp.toPx()
                            val innerOrbitMinR = coreRadius + 10.dp.toPx()
                            val orbitStep = if (topOrbits.size > 1) {
                                ((outerOrbitR - innerOrbitMinR) / (topOrbits.size - 1)).coerceIn(8.5.dp.toPx(), 13.5.dp.toPx())
                            } else 0f

                            topOrbits.forEachIndexed { idx, slice ->
                                val r = (outerOrbitR - idx * orbitStep).coerceAtLeast(innerOrbitMinR)
                                val isFocused = idx == safeIdx
                                val arcColor = palette[idx % palette.size]
                                val strokeW = if (isFocused) 6.4.dp.toPx() else 4.6.dp.toPx()
                                val orbitStartAngle = -90f + if (idx % 2 == 0) cwAngle else ccwAngle

                                // 轨道凹槽底环
                                drawCircle(
                                    color = arcColor.copy(alpha = if (isFocused) 0.24f else 0.14f),
                                    radius = r,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = strokeW)
                                )

                                val ratio = (slice.totalCents.toFloat() / breakdownTotal.toFloat()).coerceIn(0.01f, 1f)
                                val sweep = (ratio * 360f).coerceAtLeast(8f)
                                val arcTopLeft = Offset(cx - r, cy - r)
                                val arcSize = Size(r * 2f, r * 2f)

                                // 柔和外光晕
                                drawArc(
                                    color = arcColor.copy(alpha = if (isFocused) 0.34f else 0.14f),
                                    startAngle = orbitStartAngle,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = arcTopLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeW + 5.5.dp.toPx(), cap = StrokeCap.Round)
                                )

                                // 星轨主弧
                                drawArc(
                                    color = if (isFocused) arcColor else arcColor.copy(alpha = 0.82f),
                                    startAngle = orbitStartAngle,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = arcTopLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )

                                // 选中星轨叠加高光细丝
                                if (isFocused) {
                                    drawArc(
                                        color = Color(0xFFFFF5D6).copy(alpha = 0.65f),
                                        startAngle = orbitStartAngle,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = arcTopLeft,
                                        size = arcSize,
                                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                                    )
                                }

                                // 星轨末端行星亮珠（随星弧公转）
                                val endRad = Math.toRadians((orbitStartAngle + sweep).toDouble())
                                val tipX = cx + kotlin.math.cos(endRad).toFloat() * r
                                val tipY = cy + kotlin.math.sin(endRad).toFloat() * r
                                drawCircle(
                                    color = arcColor.copy(alpha = if (isFocused) 0.45f else 0.25f),
                                    radius = if (isFocused) 6.5.dp.toPx() else 4.5.dp.toPx(),
                                    center = Offset(tipX, tipY)
                                )
                                drawCircle(
                                    color = if (isFocused) Color(0xFFFFF6DC) else Color(0xFFEFF6FF),
                                    radius = if (isFocused) 3.dp.toPx() else 2.1.dp.toPx(),
                                    center = Offset(tipX, tipY)
                                )
                            }

                            // 6. 中央玄玉星核双框底座（内虚线星环随 32s 逆旋）
                            drawCircle(
                                brush = coreBrush,
                                radius = coreRadius,
                                center = Offset(cx, cy)
                            )
                            drawCircle(
                                color = goldAccent.copy(alpha = 0.62f),
                                radius = coreRadius,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                            rotate(degrees = ccwAngle, pivot = Offset(cx, cy)) {
                                drawCircle(
                                    color = focusedColor.copy(alpha = 0.55f),
                                    radius = coreRadius - 3.5.dp.toPx(),
                                    center = Offset(cx, cy),
                                    style = Stroke(
                                        width = 1.dp.toPx(),
                                        pathEffect = coreDash
                                    )
                                )
                            }
                        }
                    })

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.widthIn(max = 78.dp * dialScale)
                    ) {
                        Text(
                            focusedSlice.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE7DFC8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            focusedPctText,
                            autoSize = TextAutoSize.StepBased(8.sp, 18.sp),
                            style = MaterialTheme.typography.titleMedium,
                            color = goldAccent,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center
                        )
                        // 金额在下方排行中完整展示，星盘只在内圈放得下时重复显示。
                        val amount = FormatUtils.formatYuan(focusedSlice.totalCents)
                        val type = MaterialTheme.typography
                        val measurer = rememberTextMeasurer()
                        val amountSize = measurer.measure(amount, style = type.labelSmall).size
                        val percentSize = measurer.measure(focusedPctText, style = type.titleMedium.copy(fontSize = 18.sp)).size
                        val fits = with(LocalDensity.current) {
                            amountSize.width <= 60.dp.toPx() * dialScale &&
                                amountSize.height * 2 + percentSize.height <= 68.dp.toPx() * dialScale
                        }
                        if (fits) Text(amount, style = type.labelSmall, color = Color(0xFFB4C3D4))
                    }
                }
                if (topOrbits.size > 1) {
                    Spacer(Modifier.height(4.dp))
                    TuanJiTag(
                        text = "轻点星盘切换星轨 · ${safeIdx + 1}/${topOrbits.size}",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        compact = true
                    )
                }
            }
        }

        ChartStyle.SOLAR_RIBBON -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("本周期总$rootLabel", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(financialAmount(FormatUtils.formatYuan(netBreakdownTotal)),
                    style = LocalTuanJiDesign.current.amountHeroStyle.copy(fontSize = 26.sp),
                    fontWeight = FontWeight.Bold)
                // 正向构成以完整分母绘制，不拉宽小额分类，冲减项仅在列表中展示。
                Row(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(3.dp))) {
                    slices.forEachIndexed { index, slice ->
                        if (slice.totalCents > 0L) {
                            Box(Modifier.weight(slice.totalCents.toFloat() / breakdownTotal)
                                .fillMaxHeight().background(palette[index % palette.size]))
                        }
                    }
                }
                HorizontalDivider(thickness = 0.8.dp, color = cardBorder)
            }
        }

        ChartStyle.CELADON_DONUT, ChartStyle.CRYSTAL_ARC -> {
            val isCrystal = chartStyle == ChartStyle.CRYSTAL_ARC
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(156.dp)) {
                    val strokeWidth = if (isCrystal) 20.dp.toPx() else 22.dp.toPx()
                    val diameter = size.minDimension - strokeWidth
                    val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                    drawArc(
                        color = cardBorder.copy(alpha = 0.35f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = Size(diameter, diameter),
                        style = Stroke(width = strokeWidth)
                    )
                    var startAngle = -90f
                    slices.forEachIndexed { idx, slice ->
                        val sweep = (slice.totalCents.toFloat() / breakdownTotal.toFloat()) * 360f
                        val gap = if (slices.size > 1) (if (isCrystal) 4f else 2f) else 0f
                        drawArc(
                            color = palette[idx % palette.size],
                            startAngle = startAngle,
                            sweepAngle = (sweep - gap).coerceAtLeast(1.5f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(diameter, diameter),
                            style = Stroke(
                                width = strokeWidth,
                                cap = if (isCrystal) StrokeCap.Round else StrokeCap.Butt
                            )
                        )
                        startAngle += sweep
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.widthIn(max = 86.dp)
                ) {
                    Text(
                        topSlice.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        topPctText,
                        autoSize = TextAutoSize.StepBased(10.sp, 16.sp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false
                    )
                }
            }
        }
    }
}


internal fun categoryPercentage(cents: Long, total: Long): String {
    if (cents < 0L) return "已冲减"
    if (total <= 0L || cents == 0L) return "0.0%"
    val pct = cents.toDouble() / total * 100.0
    return when {
        pct < 0.1 -> "<0.1%"
        cents < total && pct > 99.9 -> ">99.9%"
        else -> String.format(Locale.ROOT, "%.1f%%", pct)
    }
}

@Composable
private fun SmallRootToggle(
    selected: RootType,
    onSelect: (RootType) -> Unit
) {
    StatsOptions(listOf(RootType.EXPENSE, RootType.INCOME), selected, { it.label }, onSelect)
}

@Composable
internal fun <T> StatsOptions(options: List<T>, current: T, label: (T) -> String, onSelect: (T) -> Unit) {
    if (options.size <= 3 && LocalDensity.current.fontScale < 1.5f) {
        com.tuanji.bookkeeping.ui.theme.TuanJiSegmentedControl(
            options = options,
            selectedOption = current,
            label = label,
            onSelect = onSelect
        )
        return
    }
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val shape = RoundedCornerShape(design.chipCorner)
    val colors = MaterialTheme.colorScheme
    val trackColor = colors.surfaceVariant.copy(alpha = 0.52f)
    val seal = design.chartStyle == ChartStyle.SOLAR_RIBBON
    val accent = if (seal) ext.sealRed else colors.primary
    FlowRow(
        maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.5f) 3 else Int.MAX_VALUE,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val picked = option == current
            val interactions = remember(option) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .clickable(interactionSource = interactions, indication = null,
                        role = androidx.compose.ui.semantics.Role.Tab) { onSelect(option) }
                    .semantics { selected = picked },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = shape,
                    color = if (!picked) trackColor else if (seal) accent.copy(alpha = 0.09f) else colors.primaryContainer,
                    border = if (picked) {
                        BorderStroke(0.9.dp, accent.copy(alpha = 0.55f))
                    } else {
                        BorderStroke(0.6.dp, ext.cardBorder.copy(alpha = 0.55f))
                    },
                    modifier = Modifier.padding(horizontal = 2.dp).clip(shape)
                        .indication(interactions, LocalIndication.current)
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(min = 42.dp)
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label(option),
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (!picked) colors.onSurfaceVariant else if (seal) accent else colors.onPrimaryContainer,
                            fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

internal fun statsAccountLabel(name: String, lastFour: String): String =
    if (lastFour.isEmpty() || name.contains(lastFour)) name else "$name · $lastFour"

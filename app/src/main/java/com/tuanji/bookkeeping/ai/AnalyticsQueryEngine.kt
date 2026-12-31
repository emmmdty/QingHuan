package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import com.tuanji.bookkeeping.engine.bookkeeping.TimeExpressionParser
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

data class PeriodWindow(
    val title: String,
    val startMillis: Long,
    val endMillis: Long
)

object AnalyticsQueryEngine {

    fun inferPeriodWindow(prompt: String, nowMillis: Long = System.currentTimeMillis()): PeriodWindow {
        val zone = ZoneId.systemDefault()
        val engineWindow = TimeExpressionParser.queryWindow(prompt, nowMillis, zone.id)
        if (engineWindow != null) {
            return PeriodWindow(
                title = engineWindow.title,
                startMillis = engineWindow.startMillis,
                endMillis = engineWindow.endMillis
            )
        }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val currentMonth = YearMonth.from(today)
        val (s, e) = FormatUtils.monthRange(currentMonth.year, currentMonth.monthValue - 1)
        return PeriodWindow("${currentMonth.year}年${currentMonth.monthValue}月（本月）", s, e)
    }

    /** 查询上下文标题：保留时间范围，并附上已明确的分类/关联人/商户筛选。 */
    fun displayTitle(query: QueryContext): String {
        val focusParts = buildList {
            query.focus.categoryName?.takeIf { it.isNotBlank() }?.let { add(if (query.focus.excludeCategory) "不含$it" else it) }
            query.focus.personName?.takeIf { it.isNotBlank() }?.let { add(it) }
            query.focus.merchant?.takeIf { it.isNotBlank() }?.let { add(it) }
            query.focus.accountName?.let { add("账户 $it") }
            query.focus.platformName?.let { add("平台 $it") }
            query.focus.amount?.let { add("原单${it.label}") }
        }
        return if (focusParts.isEmpty()) query.title else "${query.title} · ${focusParts.joinToString(" · ")}"
    }

    fun buildAnalysisPayload(
        window: PeriodWindow,
        allTransactions: List<TransactionEntity>,
        categories: List<CategoryEntity>,
        people: List<PersonEntity>,
        snapshotPeriods: List<SnapshotPeriodWithEntries>,
        amortizationItems: List<AmortizationItemEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        direction: RootType? = null
    ): AiAnalysisPayload {
        val inRangeTxs = allTransactions.filter {
            it.occurredAtMillis in window.startMillis..window.endMillis
        }
        val catMap = categories.associateBy { it.id }
        val personMap = people.associateBy { it.id }

        val summary = LedgerMath.summarize(inRangeTxs)
        val expenseCents = summary.netExpenseCents
        val incomeCents = summary.incomeCents
        val excludedCents = summary.excludedCents
        val netCashflow = summary.balanceCents

        // 与统计页分类环图共用同一份一级分类聚合口径；净额为负的分类不进入 Top5
        val l1ExpenseTotals = LedgerMath.categoryTotalsByL1(inRangeTxs, catMap, RootType.EXPENSE)
        val positiveL1 = l1ExpenseTotals.filter { it.netAmountCents > 0L }
        val positiveTotal = positiveL1.sumOf { it.netAmountCents }
        val topCategories = if (positiveTotal > 0L) {
            positiveL1.take(5).map { item ->
                AiCategorySlice(
                    name = item.name,
                    amountYuan = item.netAmountCents / 100.0,
                    ratio = item.netAmountCents.toFloat() / positiveTotal.toFloat(),
                    colorHex = item.colorHex,
                    offsetCents = item.offsetCents
                )
            }
        } else emptyList()

        val personTotals = inRangeTxs
            .filter { it.personId != null && it.rootType == RootType.EXPENSE }
            .groupBy { it.personId!! }
            .map { (pid, list) ->
                val p = personMap[pid]
                val parent = p?.parentId?.let { personMap[it]?.name }
                val displayName = if (parent != null) "$parent · ${p.name}" else (p?.name ?: "关联人")
                val net = list.sumOf { if (it.offsetTargetId != null) -it.amountCents else it.amountCents }
                displayName to net
            }
            .filter { it.second > 0L }
            .sortedByDescending { it.second }
            .take(4)
            .map { (name, amt) -> "$name：${FormatUtils.formatYuan(amt)}" }

        // Asset snapshot summary
        val latestSnap = snapshotPeriods.firstOrNull()
        val prevSnap = snapshotPeriods.getOrNull(1)
        val assetSummary = if (latestSnap != null) {
            val latestVal = AssetSnapshotEngine.evaluatePeriod(latestSnap.entries)
            if (prevSnap != null) {
                val prevVal = AssetSnapshotEngine.evaluatePeriod(prevSnap.entries)
                val delta = latestVal.netWorthCents - prevVal.netWorthCents
                "最新盘点「${latestSnap.period.title}」净资产 ${FormatUtils.formatYuan(latestVal.netWorthCents)}（总资产 ${FormatUtils.formatYuan(latestVal.totalAssetsCents)} / 负债 ${FormatUtils.formatYuan(latestVal.totalLiabilitiesCents)}），较「${prevSnap.period.title}」变化 ${FormatUtils.formatYuan(delta, showPlus = true)}。"
            } else {
                "最新盘点「${latestSnap.period.title}」净资产 ${FormatUtils.formatYuan(latestVal.netWorthCents)}（含 ${latestVal.activeAccountCount} 个活跃账户）。"
            }
        } else {
            "还没有资产盘点记录，去「资产」页记一期就能追踪净资产变化啦。"
        }

        // Amortization & depreciation summary（已暂停的订阅不计入当前均摊，与资产页口径一致）
        val activeItems = amortizationItems.filter {
            it.status == AmortizationStatus.ACTIVE ||
                (it.itemType == AmortizationItemType.DURABLE_ASSET && it.status == AmortizationStatus.IDLE)
        }
        val itemMetrics = activeItems.map { it to AmortizationCalculator.calculate(it, nowMillis) }
        val totalDailyBurn = itemMetrics.sumOf { it.second.dailyCostCents }
        val subDailyBurn = itemMetrics.filter { it.first.itemType == AmortizationItemType.SUBSCRIPTION }.sumOf { it.second.dailyCostCents }
        val idleItems = itemMetrics.filter { it.first.status == AmortizationStatus.IDLE }
        val amortizationSummary = if (activeItems.isNotEmpty()) {
            val idleHint = if (idleItems.isNotEmpty()) {
                "；其中 ${idleItems.size} 件处于闲置（如「${idleItems.first().first.name}」，日均 ${FormatUtils.formatYuan(idleItems.first().second.dailyCostCents)}）"
            } else ""
            "当前在册 ${activeItems.size} 项订阅/大件，合计每日损耗 ${FormatUtils.formatYuan(totalDailyBurn)}（折合 ${FormatUtils.formatYuan(totalDailyBurn * 30)}/月，其中周期订阅占 ${FormatUtils.formatYuan(subDailyBurn)}/天）$idleHint。"
        } else {
            "暂无资产损耗/订阅均摊项目。"
        }

        val expenseSubtext = if (summary.offsetCents > 0L) {
            "${summary.grossExpenseCount} 笔 · 已扣退款/报销 ${FormatUtils.formatYuan(summary.offsetCents)}"
        } else {
            "${summary.grossExpenseCount} 笔"
        }
        val highlights = buildList {
            if (direction != RootType.INCOME) {
                add(AiMetricHighlight("周期支出", FormatUtils.formatYuan(expenseCents), expenseSubtext, 0xFFFF7043))
            }
            if (direction != RootType.EXPENSE) {
                add(AiMetricHighlight("周期收入", FormatUtils.formatYuan(incomeCents), "${summary.incomeCount} 笔", 0xFF26A69A))
            }
            if (direction == null) {
                add(AiMetricHighlight("账面结余", FormatUtils.formatYuan(netCashflow, showPlus = true),
                    if (excludedCents > 0) "另有不计收支 ${FormatUtils.formatYuan(excludedCents)}" else "收入减净支出", 0xFF5C6BC0))
                add(AiMetricHighlight("每日均摊损耗", FormatUtils.formatYuan(totalDailyBurn),
                    "约 ${FormatUtils.formatYuan(totalDailyBurn * 30)}/月", 0xFF7E57C2))
            }
        }

        val autoSuggestions = buildList {
            if (topCategories.isNotEmpty()) {
                val top = topCategories.first()
                if (positiveTotal != expenseCents) add("占比仅按净支出为正的分类计算，退款已计入总净支出。")
                add("本期支出最多的是「${top.name}」，共 ${FormatUtils.formatYuan(positiveL1.first().netAmountCents)}。")
            }
            if (idleItems.isNotEmpty()) {
                val idleSum = idleItems.sumOf { it.second.netCostCents }
                add("有 ${idleItems.size} 件物品正在闲置（净投入 ${FormatUtils.formatYuan(idleSum)}），可以考虑转手回血或重新启用。")
            }
            if (inRangeTxs.isEmpty()) {
                add("本周期暂无记账流水，发一句话或传张小票截图就能马上开记。")
            } else if (summary.offsetCount > 0 && positiveTotal == 0L) {
                add("本期有 ${summary.offsetCount} 笔退款或报销，已从本期支出扣除。")
            }
        }

        return AiAnalysisPayload(
            periodTitle = window.title,
            highlights = highlights,
            topCategories = topCategories,
            personHighlights = personTotals,
            assetSummary = assetSummary,
            amortizationSummary = amortizationSummary,
            suggestions = autoSuggestions
        )
    }
}

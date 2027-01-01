package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AnalyticsQueryEngine
import com.tuanji.bookkeeping.ai.PeriodWindow
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.BudgetAlertLevel
import com.tuanji.bookkeeping.domain.BudgetMath
import com.tuanji.bookkeeping.domain.BudgetStatus
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.ImportDuplicateType
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.LedgerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AccuracyAndBudgetTest {
    @Test
    fun categoryDrilldownUsesTheSameParentRefundAndDirectionAsChart() {
        val categories = listOf(
            cat(1, null, RootType.EXPENSE, "餐饮"),
            cat(2, 1, RootType.EXPENSE, "咖啡"),
            cat(3, null, RootType.INCOME, "工资")
        ).associateBy { it.id }
        val rows = listOf(
            tx(1, amount = 2100, categoryId = 2),
            tx(2, RootType.EXCLUDED, 500, 2, offsetTargetId = 1),
            tx(3, RootType.INCOME, 3000, 3),
            tx(4, RootType.EXCLUDED, 100, 1),
            tx(5, amount = 1200, categoryId = 99)
        )
        val stats = LedgerMath.periodStats(rows, categories, monthly = false)
        assertEquals(listOf(1L, 2L), stats.breakdownRows.getValue(RootType.EXPENSE to 1L).map { it.id })
        assertEquals(listOf(5L), stats.breakdownRows.getValue(RootType.EXPENSE to 0L).map { it.id })
        stats.categories.forEach { (root, buckets) ->
            buckets.forEach { bucket ->
                val detail = stats.breakdownRows.getValue(root to bucket.categoryId)
                assertEquals(bucket.recordCount, detail.size)
                val summary = LedgerMath.summarize(detail)
                assertEquals(bucket.netAmountCents, if (root == RootType.INCOME) summary.incomeCents else summary.netExpenseCents)
            }
        }
    }


    @Test
    fun largePeriodStatsMatchLedgerSummariesForDaysAndMonths() {
        val start = LocalDate.of(2024, 1, 1)
        val zone = java.time.ZoneId.systemDefault()
        val rows = List(14_563) { index ->
            val day = start.plusDays((index % 366).toLong())
            tx(
                id = index + 1L,
                root = if (index % 5 == 0) RootType.INCOME else RootType.EXPENSE,
                amount = index + 100L, categoryId = 1,
                occurredAt = day.atStartOfDay(zone).toInstant().toEpochMilli(),
                offsetTargetId = if (index % 10 == 3) 2L else null
            )
        }
        val daily = LedgerMath.periodStats(rows, emptyMap(), monthly = false)
        val yearly = LedgerMath.periodStats(rows, emptyMap(), monthly = true)
        assertEquals(366, daily.trend.size)
        assertEquals(12, yearly.trend.size)
        assertEquals(LedgerMath.summarize(rows), yearly.total)
        assertEquals(daily.total, yearly.total)
        for ((month, summary) in yearly.trend) {
            val days = daily.trend.filterKeys { it.month == month.month }.values
            assertEquals(days.sumOf { it.netExpenseCents }, summary.netExpenseCents)
            assertEquals(days.sumOf { it.balanceCents }, summary.balanceCents)
            assertEquals(days.sumOf { it.offsetCount }, summary.offsetCount)
        }
        assertEquals(10, yearly.top.getValue(RootType.EXPENSE).size)
        assertTrue(yearly.top.getValue(RootType.EXPENSE).all { it.offsetTargetId == null })
        assertEquals(rows.last { it.rootType == RootType.INCOME }, yearly.top.getValue(RootType.INCOME).first())
    }

    private fun cat(id: Long, parentId: Long?, root: RootType, name: String) = CategoryEntity(
        id = id,
        rootType = root,
        parentId = parentId,
        name = name,
        iconKey = "icon_$id",
        colorHex = 0xFF112233
    )

    private fun tx(
        id: Long,
        root: RootType = RootType.EXPENSE,
        amount: Long,
        categoryId: Long,
        occurredAt: Long = 1_000L,
        merchant: String = "",
        personId: Long? = null,
        offsetTargetId: Long? = null,
        offsetKind: OffsetKind? = null
    ) = TransactionEntity(
        id = id,
        rootType = root,
        amountCents = amount,
        categoryId = categoryId,
        occurredAtMillis = occurredAt,
        merchant = merchant,
        personId = personId,
        offsetTargetId = offsetTargetId,
        offsetKind = offsetKind
    )

    @Test
    fun ledgerMath_offsetsReduceNetExpenseAndAggregateByL1() {
        val catMap = listOf(
            cat(1, null, RootType.EXPENSE, "餐饮美食"),
            cat(11, 1, RootType.EXPENSE, "三餐正餐"),
            cat(12, 1, RootType.EXPENSE, "奶茶咖啡"),
            cat(2, null, RootType.EXPENSE, "日用购物"),
            cat(21, 2, RootType.EXPENSE, "日用百货")
        ).associateBy { it.id }

        val txs = listOf(
            tx(1, amount = 10_000, categoryId = 11),
            tx(2, amount = 5_000, categoryId = 12),
            tx(3, amount = 8_000, categoryId = 21),
            tx(4, amount = 3_000, categoryId = 11, offsetTargetId = 1, offsetKind = OffsetKind.REFUND),
            tx(5, root = RootType.INCOME, amount = 50_000, categoryId = 31),
            tx(6, root = RootType.EXCLUDED, amount = 20_000, categoryId = 41)
        )

        val summary = LedgerMath.summarize(txs)
        assertEquals(23_000L, summary.grossExpenseCents)
        assertEquals(3_000L, summary.offsetCents)
        assertEquals(20_000L, summary.netExpenseCents)
        assertEquals(50_000L, summary.incomeCents)
        assertEquals(20_000L, summary.excludedCents)
        assertEquals(30_000L, summary.balanceCents)
        assertEquals(3, summary.grossExpenseCount)
        assertEquals(1, summary.offsetCount)

        val totals = LedgerMath.categoryTotalsByL1(txs, catMap, RootType.EXPENSE)
        assertEquals(2, totals.size)
        assertEquals("餐饮美食", totals[0].name)
        assertEquals(15_000L, totals[0].grossAmountCents)
        assertEquals(3_000L, totals[0].offsetCents)
        assertEquals(12_000L, totals[0].netAmountCents)
        assertEquals(2, totals[0].grossCount)
        assertEquals(1, totals[0].offsetCount)
        assertEquals("日用购物", totals[1].name)
        assertEquals(8_000L, totals[1].netAmountCents)

        // 累计冲减额度与编辑时排除自身
        val offsets = listOf(
            tx(10, amount = 3_000, categoryId = 11, offsetTargetId = 1, offsetKind = OffsetKind.REFUND),
            tx(11, amount = 2_000, categoryId = 11, offsetTargetId = 1, offsetKind = OffsetKind.REIMBURSEMENT)
        )
        assertEquals(5_000L, LedgerMath.remainingRefundableCents(10_000L, offsets))
        assertEquals(8_000L, LedgerMath.remainingRefundableCents(10_000L, offsets, excludeOffsetId = 10L))
        assertEquals(0L, LedgerMath.remainingRefundableCents(4_000L, offsets))
    }

    @Test
    fun analyticsQuery_groupsTopCategoriesByL1AndUsesNetExpense() {
        val categories = listOf(
            cat(1, null, RootType.EXPENSE, "餐饮美食"),
            cat(11, 1, RootType.EXPENSE, "三餐正餐"),
            cat(12, 1, RootType.EXPENSE, "奶茶咖啡"),
            cat(2, null, RootType.EXPENSE, "日用购物"),
            cat(21, 2, RootType.EXPENSE, "日用百货"),
            cat(3, null, RootType.INCOME, "职业收入"),
            cat(31, 3, RootType.INCOME, "工资薪水")
        )
        val txs = listOf(
            tx(1, amount = 4_000, categoryId = 11),
            tx(2, amount = 6_000, categoryId = 12),
            tx(3, amount = 3_000, categoryId = 21),
            tx(4, amount = 2_000, categoryId = 11, offsetTargetId = 1, offsetKind = OffsetKind.REFUND),
            tx(5, root = RootType.INCOME, amount = 10_000, categoryId = 31)
        )

        val payload = AnalyticsQueryEngine.buildAnalysisPayload(
            window = PeriodWindow("测试周期", 0L, 10_000L),
            allTransactions = txs,
            categories = categories,
            people = emptyList(),
            snapshotPeriods = emptyList(),
            amortizationItems = emptyList()
        )

        // 周期支出为净额 4000+6000+3000-2000 = 11000
        assertEquals("¥110", payload.highlights.first().value)
        assertEquals("3 笔 · 已扣退款/报销 ¥20", payload.highlights.first().subtext)
        // Top 分类按一级聚合：餐饮美食 8000（不是末级“三餐正餐”），日用购物 3000
        assertEquals(2, payload.topCategories.size)
        assertEquals("餐饮美食", payload.topCategories[0].name)
        assertEquals(80.0, payload.topCategories[0].amountYuan, 0.001)
        assertEquals("日用购物", payload.topCategories[1].name)
        assertEquals(30.0, payload.topCategories[1].amountYuan, 0.001)
        // 结余 = 收入 10000 - 净支出 11000 = -1000 分
        assertEquals("-¥10", payload.highlights[2].value)
    }

    @Test
    fun lookupUsesExactAmountsAndComparableDaysEvenInLeapYears() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        fun start(date: String) = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
        val lookup = com.tuanji.bookkeeping.ai.BillLookup(
            start("2024-03-01"), start("2024-04-01") - 1, income = false, categoryIds = setOf(1)
        )
        val previous = lookup.previousMonth(start("2024-03-31"), zone)!!
        assertEquals(start("2024-02-01"), previous.start)
        assertEquals(start("2024-03-01") - 1, previous.end)
        val rows = listOf(
            tx(1, amount = 101, categoryId = 1, occurredAt = lookup.start),
            tx(2, amount = 102, categoryId = 1, occurredAt = lookup.end),
            tx(3, amount = 4000, categoryId = 2, occurredAt = lookup.end),
            tx(4, RootType.EXCLUDED, 9000, 1, lookup.end),
            tx(5, RootType.INCOME, 5000, 1, lookup.end)
        )
        val previousRows = listOf(tx(6, amount = 100, categoryId = 1, occurredAt = previous.end))
        val report = lookup.report("本月", rows, previousRows)
        assertEquals("¥2.03", report.highlights.single().value)
        assertTrue(report.highlights.single().subtext.contains("¥1.02"))
        assertTrue(report.suggestions.first().contains("1.03"))
        val unusual = lookup.report("本月", rows + tx(7, amount = 30000, categoryId = 1, occurredAt = lookup.start),
            listOf(previousRows.single().copy(amountCents = 250)))
        assertTrue(unusual.suggestions.any { it.contains("最大一笔 ¥300") && it.contains("¥2.03") })
        assertFalse(report.suggestions.any { it.contains("最大一笔") })
        assertEquals(4000L, lookup.copy(excluded = true).let { it.total(rows.filter(it::matches)) })
        assertEquals("暂无记录", lookup.report("空", emptyList(), null).highlights.single().value)
        assertTrue(report.assetSummary.isEmpty() && report.amortizationSummary.isEmpty())
    }

    @Test
    fun spendingPatternsHaveReproducibleLocalFilters() {
        val day = 86_400_000L
        val lookup = com.tuanji.bookkeeping.ai.BillLookup(0, 100 * day, false)
        val rows = (1L..5L).map { tx(it, amount = 1600, categoryId = 1, occurredAt = it * day, merchant = "合成小店") } +
            (1L..3L).map { tx(10 + it, amount = 25000, categoryId = 2, occurredAt = it * 30 * day, merchant = "合成月付") } +
            tx(19, amount = 3000, categoryId = 1, occurredAt = day, merchant = "合成小店")
        val items = lookup.patterns(rows, java.time.ZoneOffset.UTC)
        assertEquals(listOf("规律支出", "高频小额"), items.map { it.title })
        assertEquals(listOf(75000L, 8000L), items.map { item -> item.filter.total(rows.filter(item.filter::matches)) })
        assertTrue(lookup.patterns(rows.take(4)).isEmpty())
        val prompt = com.tuanji.bookkeeping.ai.AiPromptBuilder.buildAnalysisSystemPrompt(
            com.tuanji.bookkeeping.ai.AiAnalysisPayload("今年", emptyList(), patterns = items),
            com.tuanji.bookkeeping.domain.AiSendScopes(sendAnalysisExtras = true)
        )
        assertFalse(prompt.contains("合成小店") || prompt.contains("合成月付"))
    }

    @Test
    fun refundsDoNotInflateCategoryShareOrImplySavings() {
        val refund = tx(2, amount = 5000, categoryId = 2, offsetTargetId = 1, offsetKind = OffsetKind.REFUND)
        fun report(vararg rows: TransactionEntity) = AnalyticsQueryEngine.buildAnalysisPayload(
            PeriodWindow("本月", 0, 10_000),
            rows.toList(),
            listOf(cat(1, null, RootType.EXPENSE, "餐饮"), cat(2, null, RootType.EXPENSE, "购物")),
            emptyList(), emptyList(), emptyList()
        )
        val mixed = report(refund, tx(3, amount = 10000, categoryId = 1), tx(4, RootType.INCOME, 2000, 3))
        assertEquals(1f, mixed.topCategories.single().ratio)
        assertEquals("¥50", mixed.highlights.first().value)
        assertFalse(mixed.suggestions.any { it.contains("储蓄率") })
        val only = report(refund)
        assertEquals("-¥50", only.highlights.first().value)
        assertTrue(only.suggestions.any { it.contains("退款") })
    }

    @Test
    fun budgetMath_computesRemainingDailyAndThresholds() {
        val today = LocalDate.of(2026, 12, 17)
        val month = YearMonth.of(2026, 12)

        val half = BudgetMath.progress(300_000L, 150_000L, today, month)
        assertNotNull(half)
        half!!
        assertEquals(15, half.remainingDays)
        assertEquals(150_000L, half.remainingCents)
        assertEquals(10_000L, half.dailyAvailableCents)
        assertEquals(50, half.percentUsed)
        assertEquals(BudgetStatus.NORMAL, half.status)
        assertEquals(0.5f, half.ratio, 0.0001f)

        val warning = BudgetMath.progress(300_000L, 240_000L, today, month)!!
        assertEquals(BudgetStatus.WARNING, warning.status)
        assertEquals(4_000L, warning.dailyAvailableCents)

        val over = BudgetMath.progress(300_000L, 300_001L, today, month)!!
        assertEquals(BudgetStatus.OVER, over.status)
        assertTrue(over.overBudget)
        assertEquals(-1L, over.remainingCents)
        assertEquals(0L, over.dailyAvailableCents)
        assertEquals(1f, over.ratio, 0.0001f)

        // 净支出为负（退款超过当月支出）时，预算已用按 0 计，不撑大剩余额度
        val negativeNet = BudgetMath.progress(300_000L, -50_000L, today, month)!!
        assertEquals(0L, negativeNet.spentCents)
        assertEquals(300_000L, negativeNet.remainingCents)
        assertEquals(20_000L, negativeNet.dailyAvailableCents)

        // 非当前月不计算剩余每日可消费
        val pastMonth = BudgetMath.progress(300_000L, 100_000L, today, YearMonth.of(2026, 11))!!
        assertNull(pastMonth.remainingDays)
        assertNull(pastMonth.dailyAvailableCents)

        assertNull(BudgetMath.progress(0L, 100_000L, today, month))

        // 超支/预警跨越判断
        assertNull(BudgetMath.crossedAlertLevel(0L, 100_000L, 300_000L))
        assertEquals(BudgetAlertLevel.WARNING, BudgetMath.crossedAlertLevel(0L, 240_000L, 300_000L))
        assertNull(BudgetMath.crossedAlertLevel(240_000L, 250_000L, 300_000L))
        assertEquals(BudgetAlertLevel.OVER, BudgetMath.crossedAlertLevel(250_000L, 300_001L, 300_000L))
        assertNull(BudgetMath.crossedAlertLevel(300_001L, 350_000L, 300_000L))
        assertNull(BudgetMath.crossedAlertLevel(200_000L, 150_000L, 300_000L))
        assertNull(BudgetMath.crossedAlertLevel(0L, 240_000L, 0L))
    }

    @Test
    fun billFingerprint_normalizesAndMarksDuplicates() {
        val t1 = 1_700_000_000_000L // arbitrary instant
        val t2 = t1 + 300L // same second
        val t3 = t1 + 1_000L // next second

        val fp1 = BillFingerprint.compute(t1, 1_850L, " 瑞幸 咖啡　", "EXPENSE")
        val fp2 = BillFingerprint.compute(t2, 1_850L, "瑞幸咖啡", "EXPENSE")
        assertEquals(fp1, fp2)
        assertNotEquals(fp1, BillFingerprint.compute(t3, 1_850L, "瑞幸咖啡", "EXPENSE"))
        assertNotEquals(fp1, BillFingerprint.compute(t1, 1_851L, "瑞幸咖啡", "EXPENSE"))
        assertNotEquals(fp1, BillFingerprint.compute(t1, 1_850L, "瑞幸咖啡", "INCOME"))
        assertEquals(
            BillFingerprint.compute(t1, 1_000L, "Starbucks", "EXPENSE"),
            BillFingerprint.compute(t1, 1_000L, " starbucks ", "EXPENSE")
        )

        fun preview(amount: Long, merchant: String, minuteOffset: Long = 0L): ImportedBillPreview {
            val time = t1 + minuteOffset * 60_000L
            return ImportedBillPreview(
                occurredAtMillis = time,
                rootType = RootType.EXPENSE,
                amountCents = amount,
                categoryId = 11,
                categoryName = "三餐正餐",
                merchant = merchant,
                note = "",
                paymentAccountId = 1,
                paymentAccountName = "微信零钱",
                platformId = null,
                fingerprint = BillFingerprint.compute(time, amount, merchant, RootType.EXPENSE.name)
            )
        }

        val existing = preview(1_850L, "瑞幸咖啡", 0L)
        val unique = preview(2_500L, "美团外卖", 1L)
        val inFileDup = preview(2_500L, "美团外卖", 1L)

        val marked = BillFingerprint.markInitialDuplicates(
            items = listOf(existing, unique, inFileDup),
            existingFingerprints = setOf(existing.fingerprint)
        )
        assertEquals(ImportDuplicateType.EXISTING, marked[0].duplicateType)
        assertFalse(marked[0].selected)
        assertEquals(ImportDuplicateType.NONE, marked[1].duplicateType)
        assertTrue(marked[1].selected)
        assertEquals(ImportDuplicateType.IN_FILE, marked[2].duplicateType)
        assertFalse(marked[2].selected)

        // 把第 2 行改成与已有账单相同指纹 → 仍重复并取消勾选
        val editedDuplicate = marked[1].copy(
            amountCents = 1_850L,
            merchant = "瑞幸咖啡",
            fingerprint = BillFingerprint.compute(t1, 1_850L, "瑞幸咖啡", RootType.EXPENSE.name),
            edited = true
        )
        val rechecked = BillFingerprint.recheckAfterEdit(
            listOf(marked[0], editedDuplicate, marked[2]),
            setOf(existing.fingerprint),
            editedIndex = 1
        )
        assertEquals(ImportDuplicateType.EXISTING, rechecked[1].duplicateType)
        assertFalse(rechecked[1].selected)
        // 第 3 行不再与第 2 行重复，重复标记解除，但保留用户原本的勾选状态（false）
        assertEquals(ImportDuplicateType.NONE, rechecked[2].duplicateType)
        assertFalse(rechecked[2].selected)

        // 改成唯一指纹后自动勾选
        val editedUnique = marked[1].copy(
            occurredAtMillis = t3,
            amountCents = 9_900L,
            merchant = "盒马",
            fingerprint = BillFingerprint.compute(t3, 9_900L, "盒马", RootType.EXPENSE.name),
            edited = true
        )
        val recheckedUnique = BillFingerprint.recheckAfterEdit(
            listOf(marked[0], editedUnique, marked[2]),
            setOf(existing.fingerprint),
            editedIndex = 1
        )
        assertEquals(ImportDuplicateType.NONE, recheckedUnique[1].duplicateType)
        assertTrue(recheckedUnique[1].selected)
        // 第 3 行不再与文件内其他行重复，保留原勾选状态
        assertEquals(ImportDuplicateType.NONE, recheckedUnique[2].duplicateType)
    }

    @Test
    fun externalBillImporter_populatesFingerprintAndSkipsRefundRows() {
        val cats = listOf(
            cat(1, null, RootType.EXPENSE, "餐饮美食"),
            cat(11, 1, RootType.EXPENSE, "三餐正餐")
        )
        val accounts = listOf(
            PaymentAccountEntity(id = 1, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信支付", iconKey = "pay_wechat", colorHex = 0xFF07C160)
        )
        val csv = """
            日期时间,收支类型,一级分类,二级分类,金额(元),支付账户,商户,备注
            2026-12-14 09:30:05,支出,餐饮美食,三餐正餐,25.50,微信零钱,瑞幸咖啡,
            2026-12-14 09:30:05,支出,餐饮美食,三餐正餐,25.50,微信零钱,瑞幸咖啡,
            2026-12-15 10:00:00,退款,日用购物,日用百货,25.50,微信零钱,瑞幸咖啡,
        """.trimIndent()

        val result = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, cats, accounts, emptyList())
        assertEquals(2, result.items.size)
        assertEquals(1, result.skippedCount)
        assertEquals(result.items[0].fingerprint, result.items[1].fingerprint)
        // 同一文件内第 2 行同指纹 → 标记为文件内重复
        val marked = BillFingerprint.markInitialDuplicates(result.items, emptySet())
        assertEquals(ImportDuplicateType.NONE, marked[0].duplicateType)
        assertTrue(marked[0].selected)
        assertEquals(ImportDuplicateType.IN_FILE, marked[1].duplicateType)
        assertFalse(marked[1].selected)
        assertEquals(FormatUtils.formatYuan(2_550L), FormatUtils.formatYuan(marked[0].amountCents))
    }
}

package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AnalyticsQueryEngine
import com.tuanji.bookkeeping.ai.PeriodWindow
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BackupAmortizationDto
import com.tuanji.bookkeeping.data.repository.BackupCategoryDto
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.BackupRecurringBillDto
import com.tuanji.bookkeeping.data.repository.TuanJiBackupPayload
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.BillSearchMatcher
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.ui.screens.AmortizationCycleSelection
import com.tuanji.bookkeeping.ui.screens.amortizationCyclePresets
import com.tuanji.bookkeeping.ui.screens.initialAmortizationCycleSelection
import com.tuanji.bookkeeping.ui.screens.resolveAmortizationCycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionAccountAndSmartEntryTest {

    private val nowMillis = 1_798_416_000_000L // 2026-12-28

    @Test
    fun sameToolMultipleAccountsCoexistAndAmortizeIndependently() {
        val chatgptMain = AmortizationItemEntity(
            id = 1L,
            name = "ChatGPT Plus",
            itemType = AmortizationItemType.SUBSCRIPTION,
            categoryLabel = "AI工具",
            iconKey = "sub_ai",
            colorHex = 0xFF7E57C2,
            purchasePriceCents = 14_400L,
            purchaseDateMillis = nowMillis - 10L * 86_400_000L,
            cycleDays = 30,
            billingCycleLabel = "按月",
            autoRenew = true,
            status = AmortizationStatus.ACTIVE,
            accountLabel = "主号"
        )
        val chatgptWork = chatgptMain.copy(
            id = 2L,
            purchasePriceCents = 14_400L,
            accountLabel = "工作号"
        )
        val chatgptPaused = chatgptMain.copy(
            id = 3L,
            name = "ChatGPT Pro",
            purchasePriceCents = 144_000L,
            status = AmortizationStatus.IDLE,
            accountLabel = "副号"
        )
        val claudePro = chatgptMain.copy(
            id = 4L,
            name = "Claude Pro",
            purchasePriceCents = 15_000L,
            accountLabel = "研究号"
        )

        val allSubs = listOf(chatgptMain, chatgptWork, chatgptPaused, claudePro)
        val activeMetrics = allSubs
            .filter { it.status == AmortizationStatus.ACTIVE }
            .map { it to AmortizationCalculator.calculate(it, nowMillis) }
        // 30天估算应为 144 + 144 + 150 = 438.00 元，不包含已暂停的 ChatGPT Pro
        assertEquals(43_800L, AmortizationCalculator.subscriptionEstimate(activeMetrics, 30))

        // 按账号搜索能精准区分同一 AI 工具的不同账号
        val terms = BillSearchMatcher.parseTerms("ChatGPT 工作号")
        val matched = allSubs.filter {
            BillSearchMatcher.matchesTextFields(terms, listOf(it.name, it.accountLabel, it.categoryLabel, it.note))
        }
        assertEquals(listOf(2L), matched.map { it.id })

        // 分析引擎口径与资产页一致：已暂停订阅不计入当前均摊
        val report = AnalyticsQueryEngine.buildAnalysisPayload(
            window = PeriodWindow("本月", nowMillis - 30L * 86_400_000L, nowMillis),
            allTransactions = emptyList(),
            categories = emptyList(),
            people = emptyList(),
            snapshotPeriods = emptyList(),
            amortizationItems = allSubs,
            nowMillis = nowMillis
        )
        assertTrue(report.amortizationSummary.contains("在册 3 项"))
        assertFalse(report.amortizationSummary.contains("闲置"))
    }

    @Test
    fun highValueDigitalItemsCalculateNetCostDailyBurnAndResaleAccurately() {
        val laptop = AmortizationItemEntity(
            id = 10L,
            name = "MacBook Pro 14",
            itemType = AmortizationItemType.DURABLE_ASSET,
            categoryLabel = "数码产品",
            iconKey = "shop_digital",
            colorHex = 0xFF26A69A,
            purchasePriceCents = 1_499_900L,
            extraCostCents = 50_000L,
            resaleValueCents = 0L,
            purchaseDateMillis = nowMillis - 99L * 86_400_000L,
            cycleDays = 1460,
            billingCycleLabel = "预期 4 年",
            usageCount = 100,
            autoRenew = false,
            status = AmortizationStatus.ACTIVE
        )
        val m = AmortizationCalculator.calculate(laptop, nowMillis)
        assertEquals(1_549_900L, m.netCostCents)
        assertEquals(100, m.heldDays)
        assertEquals(15_499L, m.dailyCostCents)
        assertEquals(15_499L, m.costPerUseCents)

        val soldPhone = laptop.copy(
            id = 11L,
            name = "iPhone 16 Pro",
            purchasePriceCents = 899_900L,
            extraCostCents = 0L,
            resaleValueCents = 500_000L,
            endDateMillis = nowMillis,
            status = AmortizationStatus.SOLD
        )
        val sm = AmortizationCalculator.calculate(soldPhone, nowMillis)
        assertEquals(399_900L, sm.netCostCents)
        assertTrue(sm.valueVerdict.contains("二手回血"))
    }

    @Test
    fun recurringFromSubscriptionPreservesAccountLabelAndValidatesInBackup() {
        val rule = RecurringBillEntity(
            id = 5L,
            title = "Cursor Pro",
            rootType = RootType.EXPENSE,
            amountCents = 14_400L,
            categoryId = 10L,
            merchant = "Cursor Pro",
            cycle = RecurringCycle.MONTHLY,
            intervalCount = 1,
            startAtMillis = nowMillis,
            accountLabel = "工作号",
            note = "月付"
        )
        val occ = RecurringOccurrenceEntity(
            id = 9L,
            ruleId = 5L,
            periodKey = "2026-12",
            dueAtMillis = nowMillis,
            title = "Cursor Pro",
            rootType = RootType.EXPENSE,
            amountCents = 14_400L,
            categoryId = 10L
        )
        val draft = TransactionDraftFactory.fromRecurring(occ, rule, categoryExists = true, ledgerId = 1L, nowMillis = nowMillis)
        assertEquals("月付 · 账号：工作号", draft.note)

        val payload = TuanJiBackupPayload(
            schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION,
            categories = listOf(BackupCategoryDto(10L, "EXPENSE", null, "AI工具", "sub_ai", 0xFF7E57C2)),
            amortizationItems = listOf(
                BackupAmortizationDto(
                    id = 1L,
                    name = "ChatGPT Plus",
                    itemType = "SUBSCRIPTION",
                    categoryLabel = "AI工具",
                    iconKey = "sub_ai",
                    colorHex = 0xFF7E57C2,
                    purchasePriceCents = 14_400L,
                    purchaseDateMillis = nowMillis,
                    cycleDays = 30,
                    billingCycleLabel = "按月",
                    accountLabel = "主号"
                )
            ),
            recurringBills = listOf(
                BackupRecurringBillDto(
                    id = 5L,
                    title = "Cursor Pro",
                    rootType = "EXPENSE",
                    amountCents = 14_400L,
                    categoryId = 10L,
                    startAtMillis = nowMillis,
                    accountLabel = "工作号"
                )
            )
        )
        BackupManager.validate(payload)
    }

    @Test
    fun cyclePresetsUseNaturalUnitsAndStayMutuallyExclusiveFromCustom() {
        val itemPresets = amortizationCyclePresets(isSub = false)
        assertEquals(listOf("1 年" to 365, "2 年" to 730, "3 年" to 1095, "4 年" to 1460), itemPresets)
        assertTrue(itemPresets.none { it.first.contains("天") })

        val subPresets = amortizationCyclePresets(isSub = true)
        assertEquals(listOf("每周" to 7, "按月" to 30, "按季" to 90, "按年" to 365), subPresets)
        assertTrue(subPresets.none { it.first.contains("天") })

        // 新建默认落预设，不显示自定义输入
        val newItem = initialAmortizationCycleSelection(editing = null, isSub = false)
        assertFalse(newItem.isCustom)
        assertEquals(365 to "1 年", resolveAmortizationCycle(newItem, isSub = false))

        val newSub = initialAmortizationCycleSelection(editing = null, isSub = true)
        assertFalse(newSub.isCustom)
        assertEquals(30 to "按月", resolveAmortizationCycle(newSub, isSub = true))

        // 自定义输入 365 仍处于自定义模式，不与预设「1 年」冲突
        val custom365 = AmortizationCycleSelection(presetDays = null, customDaysText = "365")
        assertTrue(custom365.isCustom)
        assertEquals(365 to "每 365 天", resolveAmortizationCycle(custom365, isSub = false))

        // 无效自定义天数被拒绝
        assertNull(resolveAmortizationCycle(AmortizationCycleSelection(presetDays = null, customDaysText = "0"), isSub = true))
        assertNull(resolveAmortizationCycle(AmortizationCycleSelection(presetDays = null, customDaysText = ""), isSub = false))

        // 编辑回填：既有预设或旧按年/4年标签落入对应预设；显式「每 365 天」或非预设天数落入自定义
        val legacyItem = AmortizationItemEntity(
            id = 20L, name = "笔记本", itemType = AmortizationItemType.DURABLE_ASSET,
            categoryLabel = "数码产品", iconKey = "shop_digital", colorHex = 0xFF26A69A,
            purchasePriceCents = 800_000L, purchaseDateMillis = nowMillis,
            cycleDays = 1460, billingCycleLabel = "按年"
        )
        val editLegacy = initialAmortizationCycleSelection(legacyItem, isSub = false)
        assertFalse(editLegacy.isCustom)
        assertEquals(1460, editLegacy.presetDays)

        val explicitCustom365 = legacyItem.copy(cycleDays = 365, billingCycleLabel = "每 365 天")
        val editCustom365 = initialAmortizationCycleSelection(explicitCustom365, isSub = false)
        assertTrue(editCustom365.isCustom)
        assertEquals("365", editCustom365.customDaysText)

        val custom45Sub = legacyItem.copy(
            itemType = AmortizationItemType.SUBSCRIPTION,
            cycleDays = 45,
            billingCycleLabel = "每 45 天"
        )
        val editCustom45 = initialAmortizationCycleSelection(custom45Sub, isSub = true)
        assertTrue(editCustom45.isCustom)
        assertEquals("45", editCustom45.customDaysText)

        for ((label, days) in subPresets) {
            val sub = custom45Sub.copy(cycleDays = days, billingCycleLabel = label)
            val preset = initialAmortizationCycleSelection(sub, isSub = true)
            assertEquals(days to label, resolveAmortizationCycle(preset, isSub = true))
            val custom = sub.copy(billingCycleLabel = "每 $days 天")
            val reopened = initialAmortizationCycleSelection(custom, isSub = true)
            assertTrue(reopened.isCustom)
            assertEquals(days to custom.billingCycleLabel, resolveAmortizationCycle(reopened, isSub = true))
        }
        for (invalid in listOf("-1", "1.5", "2147483648")) {
            assertNull(resolveAmortizationCycle(AmortizationCycleSelection(null, invalid), isSub = false))
        }
    }
}

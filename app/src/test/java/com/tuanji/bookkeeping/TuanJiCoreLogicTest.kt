package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.LocalBookkeepingParser
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotEntryEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import com.tuanji.bookkeeping.domain.AmortizationCalculator
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.CalculatorEvaluator
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TuanJiCoreLogicTest {

    @Test
    fun snapshotInheritance_inheritsNonZeroAndHidesZeroedAccounts() {
        val accounts = listOf(
            PaymentAccountEntity(id = 1, name = "招商银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD, institution = "招行", iconKey = "bank_cmb", colorHex = 0xFFE53935),
            PaymentAccountEntity(id = 2, name = "超市储值卡", groupType = AccountGroupType.STORED_VALUE, institution = "山姆", iconKey = "card_stored", colorHex = 0xFFFFA726),
            PaymentAccountEntity(id = 3, name = "蚂蚁花呗", groupType = AccountGroupType.CREDIT, institution = "支付宝", iconKey = "pay_huabei", colorHex = 0xFF00B0FF, isLiability = true)
        )
        val prev = SnapshotPeriodWithEntries(
            period = AssetSnapshotPeriodEntity(id = 10, title = "上期盘点", recordedAtMillis = 1_000_000L),
            entries = listOf(
                AssetSnapshotEntryEntity(id = 1, periodId = 10, accountId = 1, accountNameSnapshot = "招商银行储蓄卡", groupTypeSnapshot = AccountGroupType.DEBIT_CARD, iconKeySnapshot = "bank_cmb", colorHexSnapshot = 0xFFE53935, balanceCents = 500_000L, isLiability = false),
                AssetSnapshotEntryEntity(id = 2, periodId = 10, accountId = 2, accountNameSnapshot = "超市储值卡", groupTypeSnapshot = AccountGroupType.STORED_VALUE, iconKeySnapshot = "card_stored", colorHexSnapshot = 0xFFFFA726, balanceCents = 0L, isLiability = false),
                AssetSnapshotEntryEntity(id = 3, periodId = 10, accountId = 3, accountNameSnapshot = "蚂蚁花呗", groupTypeSnapshot = AccountGroupType.CREDIT, iconKeySnapshot = "pay_huabei", colorHexSnapshot = 0xFF00B0FF, balanceCents = 120_000L, isLiability = true)
            )
        )

        val nextDrafts = AssetSnapshotEngine.buildNextPeriodDraftEntries(prev, accounts)
        assertEquals(2, nextDrafts.size)
        assertTrue(nextDrafts.any { it.accountId == 1L && it.balanceCents == 500_000L && it.inheritedFromPrevious })
        assertTrue(nextDrafts.any { it.accountId == 3L && it.balanceCents == 120_000L && it.isLiability })
        assertFalse(nextDrafts.any { it.accountId == 2L })

        val valuation = AssetSnapshotEngine.evaluatePeriod(prev.entries)
        assertEquals(500_000L, valuation.totalAssetsCents)
        assertEquals(120_000L, valuation.totalLiabilitiesCents)
        assertEquals(380_000L, valuation.netWorthCents)
        assertEquals(1, valuation.retiredZeroCount)
    }

    @Test
    fun reconciliationReference_computesDeltaAgainstDecoupledBookCashflow() {
        val p1 = SnapshotPeriodWithEntries(
            period = AssetSnapshotPeriodEntity(id = 1, title = "11月", recordedAtMillis = 100L),
            entries = listOf(
                AssetSnapshotEntryEntity(id = 1, periodId = 1, accountId = 1, accountNameSnapshot = "招行", groupTypeSnapshot = AccountGroupType.DEBIT_CARD, iconKeySnapshot = "bank_cmb", colorHexSnapshot = 0xFFE53935, balanceCents = 1_000_000L)
            )
        )
        val p2 = SnapshotPeriodWithEntries(
            period = AssetSnapshotPeriodEntity(id = 2, title = "12月", recordedAtMillis = 200L),
            entries = listOf(
                AssetSnapshotEntryEntity(id = 2, periodId = 2, accountId = 1, accountNameSnapshot = "招行", groupTypeSnapshot = AccountGroupType.DEBIT_CARD, iconKeySnapshot = "bank_cmb", colorHexSnapshot = 0xFFE53935, balanceCents = 1_500_000L)
            )
        )
        val txs = listOf(
            TransactionEntity(id = 1, rootType = RootType.INCOME, amountCents = 800_000L, categoryId = 1, occurredAtMillis = 150L),
            TransactionEntity(id = 2, rootType = RootType.EXPENSE, amountCents = 350_000L, categoryId = 2, occurredAtMillis = 160L),
            TransactionEntity(id = 3, rootType = RootType.EXCLUDED, amountCents = 200_000L, categoryId = 3, occurredAtMillis = 170L)
        )

        val recon = AssetSnapshotEngine.computeReconciliation(p2, p1, txs)!!
        assertEquals(500_000L, recon.actualNetWorthDeltaCents)
        assertEquals(450_000L, recon.bookNetCashflowCents)
        assertEquals(50_000L, recon.unexplainedDiffCents)
    }

    @Test
    fun amortizationCalculator_handlesSubscriptionAndDurableWithResale() {
        val dayMs = 86_400_000L
        val now = 1000L * dayMs

        val sub = AmortizationItemEntity(
            name = "AI 订阅",
            itemType = AmortizationItemType.SUBSCRIPTION,
            categoryLabel = "订阅",
            iconKey = "sub_ai",
            colorHex = 0xFF7E57C2,
            purchasePriceCents = 15000L, // ¥150 / 30天 = ¥5/天
            purchaseDateMillis = now - 5 * dayMs,
            cycleDays = 30
        )
        val subMetrics = AmortizationCalculator.calculate(sub, now)
        assertEquals(500L, subMetrics.dailyCostCents)
        assertEquals(15000L, subMetrics.monthlyEquivalentCents)
        val monthly = sub.copy(purchasePriceCents = 2990L)
        val metrics = AmortizationCalculator.calculate(monthly, now)
        assertEquals(2990L, metrics.monthlyEquivalentCents)
        assertEquals(36378L, AmortizationCalculator.subscriptionEstimate(listOf(monthly to metrics), 365))
        val quarterly = sub.copy(purchasePriceCents = 1000L, cycleDays = 90)
        val group = List(3) { quarterly to AmortizationCalculator.calculate(quarterly, now) }
        assertEquals(1000L, AmortizationCalculator.subscriptionEstimate(group, 30))

        val laptop = AmortizationItemEntity(
            name = "电脑",
            itemType = AmortizationItemType.DURABLE_ASSET,
            categoryLabel = "数码",
            iconKey = "shop_digital",
            colorHex = 0xFF7E57C2,
            purchasePriceCents = 1_000_000L, // ¥10,000
            extraCostCents = 50_000L,        // +¥500 配件
            resaleValueCents = 250_000L,     // -¥2,500 二手回收 => 净投入 ¥8,000
            purchaseDateMillis = now - 99 * dayMs, // 持有 100 天 => ¥80/天
            endDateMillis = now,
            cycleDays = 1000,
            usageCount = 80,                 // 次均 ¥100/次
            status = AmortizationStatus.SOLD
        )
        val laptopMetrics = AmortizationCalculator.calculate(laptop, now)
        assertEquals(800_000L, laptopMetrics.netCostCents)
        assertEquals(100, laptopMetrics.heldDays)
        assertEquals(8000L, laptopMetrics.dailyCostCents)
        assertEquals(10000L, laptopMetrics.costPerUseCents)
    }

    @Test
    fun localParser_extractsExpenseAndExcludedCorrectly() {
        val cats = listOf(
            CategoryEntity(id = 1, rootType = RootType.EXPENSE, parentId = 10, name = "聚餐宵夜", iconKey = "food_hotpot", colorHex = 0xFFEF5350),
            CategoryEntity(id = 2, rootType = RootType.EXCLUDED, parentId = 20, name = "信用卡还款", iconKey = "excluded_repay", colorHex = 0xFF78909C)
        )
        val ledgers = listOf(
            LedgerEntity(id = 1, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, isDefault = true),
            LedgerEntity(id = 2, name = "人情往来", iconKey = "ledger_social", colorHex = 0xFFFF8A65)
        )
        val people = listOf(
            PersonEntity(id = 1, parentId = null, name = "朋友", iconKey = "person_friend", colorHex = 0xFF42A5F5),
            PersonEntity(id = 2, parentId = 1, name = "饭搭子", iconKey = "person_foodbuddy", colorHex = 0xFF42A5F5)
        )
        val platforms = listOf(PlatformEntity(id = 1, name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107))
        val accounts = listOf(PaymentAccountEntity(id = 1, name = "蚂蚁花呗", groupType = AccountGroupType.CREDIT, institution = "支付宝", iconKey = "pay_huabei", colorHex = 0xFF00B0FF, isLiability = true))

        val drafts = LocalBookkeepingParser.parse(
            input = "和饭搭子在美团吃海底捞花了268元，用花呗付的",
            categories = cats,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = "2026-12-16"
        )
        assertEquals(1, drafts.size)
        val d = drafts.first()
        assertEquals(RootType.EXPENSE, d.rootType)
        assertEquals(268.0, d.amountYuan, 0.01)
        assertEquals("聚餐宵夜", d.categoryName)
        assertEquals("美团", d.platformName)
        assertEquals("蚂蚁花呗", d.paymentAccountName)
        assertEquals("饭搭子", d.personName)
        assertTrue(d.ledgerNames.contains("人情往来"))

        val repayDrafts = LocalBookkeepingParser.parse(
            input = "还信用卡2500元",
            categories = cats,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = "2026-12-16"
        )
        assertEquals(1, repayDrafts.size)
        assertEquals(RootType.EXCLUDED, repayDrafts.first().rootType)
        assertEquals("信用卡还款", repayDrafts.first().categoryName)
    }

    @Test
    fun aiProvider_defaultsThinkingEffortToOff() {
        val provider = AiProviderEntity(
            name = "OpenCode Go",
            category = AiProviderCategory.TOKEN_PLAN,
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://opencode.ai/inference/go/openai/v1",
            modelId = "hy4-flash"
        )
        assertEquals(ThinkingEffort.OFF, provider.thinkingEffort)
        assertEquals("none", provider.thinkingEffort.apiValue)
    }

    @Test
    fun formatUtils_handlesPrecisionAndRejectsNonFiniteInputs() {
        assertEquals(1999L, FormatUtils.yuanDoubleToCents(19.99))
        assertEquals(1999L, FormatUtils.parseYuanToCents("¥19.99"))
        assertEquals(0L, FormatUtils.yuanDoubleToCents(Double.NaN))
        assertEquals(0L, FormatUtils.yuanDoubleToCents(Double.POSITIVE_INFINITY))
        assertNull(FormatUtils.parseYuanToCents("NaN"))
        assertNull(FormatUtils.parseYuanToCents("Infinity"))
        assertNull(FormatUtils.parseYuanToCents("1e309"))
    }

    @Test
    fun localParser_infersRelativeYesterdayAndDayBeforeDates() {
        val cats = listOf(
            CategoryEntity(id = 1, rootType = RootType.EXPENSE, parentId = 10, name = "打车网约车", iconKey = "transport_taxi", colorHex = 0xFFFFB300),
            CategoryEntity(id = 2, rootType = RootType.EXPENSE, parentId = 10, name = "奶茶咖啡", iconKey = "food_coffee", colorHex = 0xFFFFA726)
        )
        val ledgers = listOf(LedgerEntity(id = 1, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, isDefault = true))
        val d1 = LocalBookkeepingParser.parse("昨天打车花了35元", cats, ledgers, emptyList(), emptyList(), emptyList(), "2026-12-16")
        assertEquals(1, d1.size)
        assertEquals("2026-12-15", d1.first().occurredDate)

        val d2 = LocalBookkeepingParser.parse("前天喝瑞幸咖啡28元", cats, ledgers, emptyList(), emptyList(), emptyList(), "2026-12-16")
        assertEquals(1, d2.size)
        assertEquals("2026-12-14", d2.first().occurredDate)
    }

    @Test
    fun amortizationCalculator_wrapsSubscriptionProgressAcrossCycles() {
        val dayMs = 86_400_000L
        val now = 1000L * dayMs
        // 含购买日在内持有 40 天，实际经过 39 天，距离第 60 天续费还剩 21 天。
        val sub = AmortizationItemEntity(
            name = "云盘月卡",
            itemType = AmortizationItemType.SUBSCRIPTION,
            categoryLabel = "订阅",
            iconKey = "sub_cloud",
            colorHex = 0xFF42A5F5,
            purchasePriceCents = 3000L,
            purchaseDateMillis = now - 39 * dayMs,
            cycleDays = 30
        )
        val metrics = AmortizationCalculator.calculate(sub, now)
        assertEquals(40, metrics.heldDays)
        assertEquals(21, metrics.daysUntilNextRenewal)
        assertTrue(metrics.progressRatio < 0.5f)
    }

    @Test
    fun snapshotFirstPeriod_picksBalancedStarterAccountsIncludingCredit() {
        val accounts = (1..10).map { i ->
            PaymentAccountEntity(id = i.toLong(), name = "储蓄卡$i", groupType = AccountGroupType.DEBIT_CARD, institution = "银行", iconKey = "bank_cmb", colorHex = 0xFFE53935)
        } + listOf(
            PaymentAccountEntity(id = 20, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信", iconKey = "pay_wechat", colorHex = 0xFF07C160),
            PaymentAccountEntity(id = 21, name = "蚂蚁花呗", groupType = AccountGroupType.CREDIT, institution = "支付宝", iconKey = "pay_huabei", colorHex = 0xFF00B0FF, isLiability = true)
        )
        val starter = AssetSnapshotEngine.buildNextPeriodDraftEntries(null, accounts)
        assertTrue(starter.any { it.accountName == "微信零钱" })
        assertTrue(starter.any { it.accountName == "蚂蚁花呗" && it.isLiability })
    }

    @Test
    fun calculatorEvaluator_handlesAddSubtractAndDecimalLimits() {
        var expr = ""
        expr = CalculatorEvaluator.appendDigit(expr, '1')
        expr = CalculatorEvaluator.appendDigit(expr, '2')
        expr = CalculatorEvaluator.appendDot(expr)
        expr = CalculatorEvaluator.appendDigit(expr, '5')
        expr = CalculatorEvaluator.appendDigit(expr, '5')
        // 3rd decimal digit must be ignored
        expr = CalculatorEvaluator.appendDigit(expr, '9')
        assertEquals("12.55", expr)

        expr = CalculatorEvaluator.appendOperator(expr, '+')
        expr = CalculatorEvaluator.appendDigit(expr, '8')
        expr = CalculatorEvaluator.appendOperator(expr, '-')
        expr = CalculatorEvaluator.appendDigit(expr, '0')
        expr = CalculatorEvaluator.appendDot(expr)
        expr = CalculatorEvaluator.appendDigit(expr, '5')
        expr = CalculatorEvaluator.appendDigit(expr, '5')
        assertTrue(CalculatorEvaluator.hasPendingOperator(expr))
        assertEquals(2000L, CalculatorEvaluator.evaluateToCents(expr))
        assertEquals("20", CalculatorEvaluator.collapseToPlainYuan(expr))
    }

    @Test
    fun externalBillImporter_parsesWeChatAndAlipayCsvLocally() {
        val cats = listOf(
            CategoryEntity(id = 10, rootType = RootType.EXPENSE, parentId = 1, name = "奶茶咖啡", iconKey = "food_coffee", colorHex = 0xFFFFA726),
            CategoryEntity(id = 11, rootType = RootType.EXPENSE, parentId = 2, name = "打车网约车", iconKey = "transport_taxi", colorHex = 0xFFFFB300),
            CategoryEntity(id = 20, rootType = RootType.INCOME, parentId = 3, name = "工资薪水", iconKey = "income_salary", colorHex = 0xFF26A69A)
        )
        val accounts = listOf(
            PaymentAccountEntity(id = 1, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信", iconKey = "pay_wechat", colorHex = 0xFF07C160),
            PaymentAccountEntity(id = 2, name = "蚂蚁花呗", groupType = AccountGroupType.CREDIT, institution = "支付宝", iconKey = "pay_huabei", colorHex = 0xFF00B0FF, isLiability = true)
        )

        val wechatCsv = """
            微信支付账单明细
            ----------------------
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-12-14 09:30:00,商户消费,瑞幸咖啡,生椰拿铁,支出,¥18.50,零钱,支付成功,1001,2001,/
            2026-12-14 10:00:00,商户消费,某退款店,测试,支出,¥50.00,零钱,已全额退款,1002,2002,/
        """.trimIndent()

        val wxRes = ExternalBillImporter.parseCsv(wechatCsv, BillImportSource.WECHAT, cats, accounts, emptyList())
        assertEquals(BillImportSource.WECHAT, wxRes.detectedSource)
        assertEquals(1, wxRes.items.size)
        assertEquals(1, wxRes.skippedCount)
        assertEquals(1850L, wxRes.items.first().amountCents)
        assertEquals(10L, wxRes.items.first().categoryId)
        assertEquals(1L, wxRes.items.first().paymentAccountId)

        val alipayCsv = """
            支付宝交易记录明细
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注
            2026-12-15 18:20:00,交通出行,滴滴出行,didi@alipay,快车行程,支出,32.40,花呗,交易成功,A1,B1,加班回家
        """.trimIndent()

        val aliRes = ExternalBillImporter.parseCsv(alipayCsv, BillImportSource.ALIPAY, cats, accounts, emptyList())
        assertEquals(BillImportSource.ALIPAY, aliRes.detectedSource)
        assertEquals(1, aliRes.items.size)
        assertEquals(3240L, aliRes.items.first().amountCents)
        assertEquals(11L, aliRes.items.first().categoryId)
        assertEquals(2L, aliRes.items.first().paymentAccountId)
    }

    @Test
    fun amortizationCalculator_computesExactNextRenewalDateMillis() {
        val dayMs = 86_400_000L
        val purchase = 1_700_000_000_000L
        val now = purchase + 10 * dayMs
        val sub = AmortizationItemEntity(
            name = "iCloud",
            itemType = AmortizationItemType.SUBSCRIPTION,
            categoryLabel = "云服务",
            iconKey = "sub_cloud",
            colorHex = 0xFF42A5F5,
            purchasePriceCents = 2100L,
            purchaseDateMillis = purchase,
            cycleDays = 30,
            autoRenew = true
        )
        val m = AmortizationCalculator.calculate(sub, now)
        assertEquals(purchase + 30 * dayMs, m.nextRenewalDateMillis)
        assertEquals(20, m.daysUntilNextRenewal)
        assertEquals(1, AmortizationCalculator.calculate(sub, purchase + 29 * dayMs).daysUntilNextRenewal)
        assertEquals(30, AmortizationCalculator.calculate(sub, purchase + 30 * dayMs).daysUntilNextRenewal)
        assertEquals(Long.MAX_VALUE, AmortizationCalculator.calculate(
            sub.copy(purchasePriceCents = Long.MAX_VALUE, extraCostCents = 1), now
        ).netCostCents)
    }
}

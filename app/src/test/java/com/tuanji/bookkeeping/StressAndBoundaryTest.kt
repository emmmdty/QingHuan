package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BackupCipher
import com.tuanji.bookkeeping.domain.BackupDecryptResult
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.ImportDuplicateType
import com.tuanji.bookkeeping.domain.BillImportPlanner
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.BillSearchMatcher
import com.tuanji.bookkeeping.domain.BillsCsvCodec
import com.tuanji.bookkeeping.domain.BudgetAlertLevel
import com.tuanji.bookkeeping.domain.BudgetMath
import com.tuanji.bookkeeping.domain.CalculatorEvaluator
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.RecurringBillMath
import com.tuanji.bookkeeping.domain.RecurringCycleKind
import com.tuanji.bookkeeping.engine.bookkeeping.BookkeepingTextParser
import com.tuanji.bookkeeping.engine.bookkeeping.ParseInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.system.measureTimeMillis

/**
 * 全功能压力与极端边界测试：
 * 万笔流水聚合与检索、超大金额精度、跨年/闰年周期账单、千行 CSV 批量导入去重冲减、
 * 长名称与异常输入解析、大载荷加密备份往返。全部纯 JVM 执行，稳定快速。
 */
class StressAndBoundaryTest {

    @Test
    fun tenThousandTransactions_ledgerMathAndSearchStayFastAndExact() {
        val baseMillis = LocalDateTime.of(2026, 1, 1, 8, 0, 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val cats = (1L..10L).map { idx ->
            CategoryEntity(id = idx, rootType = RootType.EXPENSE, parentId = null, name = "一级$idx", iconKey = "food", colorHex = 0xFF4F8A7B)
        } + (11L..20L).map { idx ->
            CategoryEntity(id = idx, rootType = RootType.EXPENSE, parentId = idx - 10L, name = "二级$idx", iconKey = "food", colorHex = 0xFF4F8A7B)
        } + listOf(
            CategoryEntity(id = 100L, rootType = RootType.INCOME, parentId = null, name = "工资", iconKey = "salary", colorHex = 0xFF2E7D32)
        )
        val catMap = cats.associateBy { it.id }

        val txs = ArrayList<TransactionEntity>(10_000)
        var expectedGrossExpense = 0L
        var expectedOffset = 0L
        var expectedIncome = 0L
        for (i in 1..10_000) {
            val occurred = baseMillis + i * 3_000_000L // ~347 天跨度
            when {
                i % 20 == 0 -> {
                    // 收入
                    val amt = 500_000L + (i % 7) * 100L
                    expectedIncome += amt
                    txs.add(
                        TransactionEntity(
                            id = i.toLong(),
                            rootType = RootType.INCOME,
                            amountCents = amt,
                            categoryId = 100L,
                            occurredAtMillis = occurred,
                            merchant = "科技公司发薪$i",
                            note = "第${i}期工资",
                            stableId = "inc-$i"
                        )
                    )
                }
                i % 25 == 0 && i > 1 -> {
                    // 冲减前一条支出
                    val amt = 500L
                    expectedOffset += amt
                    txs.add(
                        TransactionEntity(
                            id = i.toLong(),
                            rootType = RootType.EXPENSE,
                            amountCents = amt,
                            categoryId = 11L,
                            occurredAtMillis = occurred,
                            merchant = "退款商户$i",
                            offsetTargetId = (i - 1).toLong(),
                            offsetKind = OffsetKind.REFUND,
                            note = "部分退款",
                            stableId = "off-$i"
                        )
                    )
                }
                else -> {
                    val amt = 1_500L + (i % 100) * 10L
                    expectedGrossExpense += amt
                    val catId = 11L + (i % 10)
                    txs.add(
                        TransactionEntity(
                            id = i.toLong(),
                            rootType = RootType.EXPENSE,
                            amountCents = amt,
                            categoryId = catId,
                            occurredAtMillis = occurred,
                            merchant = if (i == 9999) "超长商户名称" + "轩".repeat(90) else "常规商户$i",
                            note = if (i % 500 == 1) "特殊搜索锚点ALPHA" else "日常消费",
                            stableId = "exp-$i"
                        )
                    )
                }
            }
        }

        val elapsedMs = measureTimeMillis {
            val summary = LedgerMath.summarize(txs)
            assertEquals(expectedGrossExpense, summary.grossExpenseCents)
            assertEquals(expectedOffset, summary.offsetCents)
            assertEquals(expectedGrossExpense - expectedOffset, summary.netExpenseCents)
            assertEquals(expectedIncome, summary.incomeCents)

            val byL1 = LedgerMath.categoryTotalsByL1(txs, catMap, RootType.EXPENSE)
            assertEquals(10, byL1.size)
            assertEquals(summary.netExpenseCents, byL1.sumOf { it.netAmountCents })

            val terms = BillSearchMatcher.parseTerms("特殊搜索锚点ALPHA")
            val hits = txs.count { tx ->
                BillSearchMatcher.matchesTextFields(terms, listOf(tx.merchant, tx.note))
            }
            assertEquals(20, hits)
        }
        assertTrue("10,000 笔聚合与搜索耗时过长: ${elapsedMs}ms", elapsedMs < 3_000L)
    }

    @Test
    fun extremeAmountsAndCalculatorBoundaries_doNotOverflowOrCrash() {
        // 千万级/亿级金额解析与格式化无精度漂移
        val large = MoneyParser.parseToCents("99999999.99")
        assertTrue(large is MoneyParseResult.Ok)
        assertEquals(9_999_999_999L, (large as MoneyParseResult.Ok).cents)
        assertEquals("¥99,999,999.99", FormatUtils.formatYuan(9_999_999_999L))

        // 超出上限金额拒绝而不是溢出回绕成负数
        val huge = MoneyParser.parseToCents("999999999999999999999999")
        assertFalse(huge is MoneyParseResult.Ok)

        // 计算器极端表达式安全处理
        assertNull(CalculatorEvaluator.evaluateToCents("100/0"))
        assertNull(CalculatorEvaluator.evaluateToCents("+++---***"))
        assertEquals(3_050L, CalculatorEvaluator.evaluateToCents("12.5+18"))
        assertNull(CalculatorEvaluator.evaluateToCents("50-50"))

        // 预算超支大额计算无 Long 溢出
        assertEquals(
            BudgetAlertLevel.OVER,
            BudgetMath.crossedAlertLevel(
                beforeSpentCents = 80_000_000L,
                afterSpentCents = 100_000_001L,
                budgetCents = 100_000_000L
            )
        )
    }

    @Test
    fun crossYearAndLeapYearRecurringDates_stayAccurate() {
        // 2028 闰年 2 月 29 日 vs 2027 平年 2 月 28 日
        val jan31 = LocalDate.of(2027, 1, 31)
        val nextMonth2027 = RecurringBillMath.dueDateFor(jan31, RecurringCycleKind.MONTHLY, interval = 1, index = 1)
        assertEquals(LocalDate.of(2027, 2, 28), nextMonth2027)

        val jan31Leap = LocalDate.of(2028, 1, 31)
        val nextMonth2028 = RecurringBillMath.dueDateFor(jan31Leap, RecurringCycleKind.MONTHLY, interval = 1, index = 1)
        assertEquals(LocalDate.of(2028, 2, 29), nextMonth2028)

        // 跨年推进
        val dec28 = LocalDate.of(2026, 12, 28)
        val jan2027 = RecurringBillMath.dueDateFor(dec28, RecurringCycleKind.MONTHLY, interval = 1, index = 1)
        assertEquals(LocalDate.of(2027, 1, 28), jan2027)

        // 自定义周期 90 天跨年
        val customNext = RecurringBillMath.dueDateFor(LocalDate.of(2026, 11, 1), RecurringCycleKind.CUSTOM_DAYS, interval = 90, index = 1)
        assertEquals(LocalDate.of(2027, 1, 30), customNext)
    }

    @Test
    fun thousandRowCsvImport_parsesAndDeduplicatesCleanly() {
        val cats = listOf(
            CategoryEntity(id = 1, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "food", colorHex = 0xFFFF8A65),
            CategoryEntity(id = 11, rootType = RootType.EXPENSE, parentId = 1, name = "三餐正餐", iconKey = "food", colorHex = 0xFFFF8A65)
        )
        val accs = listOf(
            PaymentAccountEntity(id = 1, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信", iconKey = "pay_wechat", colorHex = 0xFF07C160)
        )
        val plats = listOf(
            PlatformEntity(id = 1, name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107)
        )
        val baseMillis = LocalDateTime.of(2026, 12, 1, 10, 0, 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val sb = StringBuilder(64_000)
        sb.append(BillsCsvCodec.HEADER).append('\n')
        for (i in 1..1_000) {
            val isRefund = i % 100 == 0
            sb.append(
                BillsCsvCodec.encodeRow(
                    occurredAtMillis = baseMillis + i * 60_000L,
                    typeLabel = if (isRefund) "退款" else "支出",
                    l1Name = "餐饮美食",
                    l2Name = "三餐正餐",
                    amountPlainYuan = if (isRefund) "10" else "35.5",
                    accountName = "微信零钱",
                    platformName = "美团",
                    merchant = "压力测试商户$i",
                    personName = "",
                    ledgerNames = "日常账本",
                    note = "第${i}笔",
                    recordId = i.toLong(),
                    offsetTargetId = if (isRefund) (i - 1).toLong() else null
                )
            ).append('\n')
        }

        val elapsed = measureTimeMillis {
            val parsed = ExternalBillImporter.parseCsv(
                rawText = sb.toString(),
                preferredSource = BillImportSource.GENERIC,
                categories = cats,
                accounts = accs,
                platforms = plats
            )
            assertEquals(1_000, parsed.items.size)
            assertEquals(0, parsed.skippedCount)
            val repeated = parsed.items[1].copy(note = "长备注".repeat(2000))
            val marked = BillFingerprint.markInitialDuplicates(
                parsed.items + repeated, setOf(BillFingerprint.compute(parsed.items.first()))
            )
            assertEquals(ImportDuplicateType.EXISTING, marked.first().duplicateType)
            assertEquals(ImportDuplicateType.IN_FILE, marked.last().duplicateType)
            assertEquals(999, marked.count { it.selected })
            assertFalse(marked.first().selected || marked.last().selected)

            val plan = BillImportPlanner.plan(
                previews = parsed.items,
                existingActive = emptyList()
            )
            assertEquals(990, plan.normalToInsert.size)
            assertEquals(10, plan.offsetsToInsert.size)
            assertEquals(0, plan.skippedOffsets.size)
        }
        assertTrue("1,000 行 CSV 解析规划耗时过长: ${elapsed}ms", elapsed < 3_000L)
    }

    @Test
    fun backupCipher_largePayloadEncryptDecryptRoundTrip() {
        val largeJson = buildString(120_000) {
            append("{\"records\":[")
            repeat(2_000) { i ->
                if (i > 0) append(',')
                append("{\"id\":$i,\"merchant\":\"清欢账本压力测试商户$i\",\"amount\":${1000 + i}}")
            }
            append("]}")
        }
        val encrypted = BackupCipher.encrypt(largeJson, "QhStress#2026")
        assertTrue(BackupCipher.isEncryptedBackup(encrypted))
        assertFalse(encrypted.contains("清欢账本压力测试商户"))
        val decrypted = BackupCipher.decrypt(encrypted, "QhStress#2026")
        assertTrue(decrypted is BackupDecryptResult.Success)
        assertEquals(largeJson, (decrypted as BackupDecryptResult.Success).plainText)
        assertTrue(BackupCipher.decrypt(encrypted, "WrongPass123") is BackupDecryptResult.WrongPassword)
    }

    @Test
    fun textParserFuzzInputs_neverThrowOrHang() {
        val fuzzInputs = listOf(
            "",
            "   \n\t  ",
            "0元",
            "-50元",
            "咖啡999999999999999999999999元",
            "2月30日 午餐28",
            "午餐28 ".repeat(50),
            "😀🔥💰🚀 买了个啥 12.3456789 元 微信/支付宝/花呗",
            "今天花了二十八块五毛买咖啡，又打车花了三十二，还买书四十五块八",
            "SELECT * FROM transactions; DROP TABLE transactions;--"
        )
        val refDate = LocalDate.of(2026, 12, 25)
        val refMillis = refDate.atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
        for (input in fuzzInputs) {
            val out = BookkeepingTextParser.parse(
                ParseInput(
                    text = input,
                    referenceDate = refDate,
                    referenceTimeMillis = refMillis,
                    zoneId = "Asia/Shanghai"
                )
            )
            assertNotNull(out)
        }
    }
}

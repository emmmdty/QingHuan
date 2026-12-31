package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AnalyticsQueryEngine
import com.tuanji.bookkeeping.ai.LocalBookkeepingParser
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillImportPlanner
import com.tuanji.bookkeeping.domain.BillImportTarget
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.AbstractList

class ImportAndParserRegressionTest {

    private val t1 = LocalDateTime.of(2026, 12, 15, 12, 0, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val t2 = LocalDateTime.of(2026, 12, 16, 9, 30, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun tx(
        id: Long,
        amount: Long,
        merchant: String = "",
        occurredAt: Long = t1,
        offsetTargetId: Long? = null,
        offsetKind: OffsetKind? = null
    ) = TransactionEntity(
        id = id,
        rootType = RootType.EXPENSE,
        amountCents = amount,
        categoryId = 11L,
        occurredAtMillis = occurredAt,
        merchant = merchant,
        offsetTargetId = offsetTargetId,
        offsetKind = offsetKind
    )

    private fun preview(
        sourceRecordId: Long?,
        amount: Long,
        offsetKind: OffsetKind? = null,
        offsetTargetRef: Long? = null,
        selected: Boolean = true,
        occurredAt: Long = t1,
        merchant: String = "海底捞火锅"
    ) = ImportedBillPreview(
        occurredAtMillis = occurredAt,
        rootType = RootType.EXPENSE,
        amountCents = amount,
        categoryId = 11L,
        categoryName = "聚餐宵夜",
        merchant = merchant,
        note = "",
        paymentAccountId = 1L,
        paymentAccountName = "微信零钱",
        platformId = null,
        selected = selected,
        offsetKind = offsetKind,
        offsetTargetRef = offsetTargetRef,
        sourceRecordId = sourceRecordId
    )

    @Test
    fun billImportPlanner_doesNotLinkOffsetToUnrelatedLocalId() {
        // 跨设备/换库导入：导出端原支出记录ID = 12，本地恰好有一笔 id=12 的无关支出且额度足够
        val localUnrelated = tx(id = 12L, amount = 50_000L, merchant = "本地无关账单")

        // 1) 文件里只有冲减行，原支出不在文件里：必须跳过，而不是挂到本地 id=12
        val offsetOnly = listOf(
            preview(
                sourceRecordId = 13L,
                amount = 5_000L,
                offsetKind = OffsetKind.REFUND,
                offsetTargetRef = 12L,
                occurredAt = t2,
                merchant = "导出端原支出"
            )
        )
        val plan1 = BillImportPlanner.plan(offsetOnly, listOf(localUnrelated))
        assertTrue(plan1.offsetsToInsert.isEmpty())
        assertEquals(1, plan1.skippedOffsets.size)

        // 2) 文件里带着被取消勾选的原支出行，但指纹与本地 id=12 不一致：同样不能按裸 ID 猜
        val newOriginal = preview(
            sourceRecordId = 12L,
            amount = 19_800L,
            selected = false,
            occurredAt = t1,
            merchant = "导出端原支出"
        )
        val offset = preview(
            sourceRecordId = 13L,
            amount = 5_000L,
            offsetKind = OffsetKind.REFUND,
            offsetTargetRef = 12L,
            selected = true,
            occurredAt = t2,
            merchant = "导出端原支出"
        )
        val plan2 = BillImportPlanner.plan(listOf(newOriginal, offset), listOf(localUnrelated))
        assertTrue(plan2.normalToInsert.isEmpty())
        assertTrue(plan2.offsetsToInsert.isEmpty())
        assertEquals(1, plan2.skippedOffsets.size)
    }

    @Test
    fun billImportPlanner_handlesLargeExistingLedgerLinearly() {
        val existing = ArrayList<TransactionEntity>(25_600)
        for (i in 1..25_000) {
            existing += tx(
                id = i.toLong(),
                amount = 10_000L + i,
                merchant = "商户$i",
                occurredAt = t1 - i * 1_000L
            )
        }
        for (i in 1..500) {
            existing += tx(
                id = 30_000L + i,
                amount = 1_000L,
                offsetTargetId = i.toLong(),
                offsetKind = OffsetKind.REFUND,
                occurredAt = t2
            )
        }
        val previews = listOf(
            preview(sourceRecordId = 900_001L, amount = 30_000L, occurredAt = t2, merchant = "新原支出"),
            preview(
                sourceRecordId = 900_002L,
                amount = 5_000L,
                offsetKind = OffsetKind.REFUND,
                offsetTargetRef = 900_001L,
                occurredAt = t2 + 60_000L,
                merchant = "新原支出"
            )
        )

        // 不再断言墙钟时间：慢 CI 会让线性实现也超时，属于假失败。
        // 改为对传入 List 的迭代器计数，确定性验证「不会按 原支出数 × 全部账单数 反复扫描」。
        // 线性实现约 3 次全表遍历 + 2 次子集遍历；旧 O(N²) 实现会达到千万级。
        val counting = CountingList(existing)
        val plan = BillImportPlanner.plan(previews, counting)

        assertEquals(1, plan.normalToInsert.size)
        assertEquals(1, plan.offsetsToInsert.size)
        assertEquals(BillImportTarget.NewInBatch(900_001L), plan.offsetsToInsert.first().target)
        assertTrue(plan.skippedOffsets.isEmpty())
        val maxIterations = 6L * existing.size
        assertTrue(
            "规划过程遍历 ${counting.iterations} 次，线性上限 $maxIterations",
            counting.iterations <= maxIterations
        )
    }

    /** 统计 planner 对存量账单的遍历次数，把性能回归变成与机器速度无关的确定性断言。 */
    private class CountingList<T>(private val delegate: List<T>) : AbstractList<T>() {
        var iterations: Long = 0L
            private set

        override val size: Int get() = delegate.size
        override fun get(index: Int): T = delegate[index]
        override fun iterator(): MutableIterator<T> {
            val inner = delegate.iterator()
            return object : MutableIterator<T> {
                override fun hasNext(): Boolean = inner.hasNext()
                override fun next(): T {
                    iterations++
                    return inner.next()
                }
                override fun remove() = throw UnsupportedOperationException()
            }
        }
    }

    private val parserCategories = listOf(
        CategoryEntity(id = 1, rootType = RootType.EXPENSE, parentId = 10, name = "三餐正餐", iconKey = "food_bento", colorHex = 0xFFFF8A65),
        CategoryEntity(id = 2, rootType = RootType.EXPENSE, parentId = 10, name = "奶茶咖啡", iconKey = "food_coffee", colorHex = 0xFFFFA726),
        CategoryEntity(id = 3, rootType = RootType.EXPENSE, parentId = 20, name = "聚餐宵夜", iconKey = "food_hotpot", colorHex = 0xFFEF5350),
        CategoryEntity(id = 4, rootType = RootType.EXPENSE, parentId = 20, name = "打车网约车", iconKey = "transport_taxi", colorHex = 0xFFFFB300),
        CategoryEntity(id = 5, rootType = RootType.INCOME, parentId = 30, name = "工资薪水", iconKey = "income_salary", colorHex = 0xFF26A69A)
    )
    private val parserLedgers = listOf(
        LedgerEntity(id = 1, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, isDefault = true)
    )

    private fun parseOne(input: String) = LocalBookkeepingParser.parse(
        input = input,
        categories = parserCategories,
        ledgers = parserLedgers,
        people = emptyList(),
        platforms = emptyList(),
        accounts = emptyList(),
        today = "2026-12-18"
    )

    @Test
    fun localParser_extractsSpendAmountInsteadOfCountsAndDates() {
        assertEquals(36.0, parseOne("买了2杯奶茶花了36").single().amountYuan, 0.001)
        assertEquals(260.0, parseOne("3个人吃火锅花了260").single().amountYuan, 0.001)
        assertEquals(3000.0, parseOne("还了2张信用卡3000").single().amountYuan, 0.001)
        assertEquals(18.0, parseOne("2026年12月18日买咖啡花了18元").single().amountYuan, 0.001)
        assertEquals(80.0, parseOne("打车35.5公里花了80").single().amountYuan, 0.001)
        assertEquals(30.0, parseOne("花了30买2杯咖啡").single().amountYuan, 0.001)
        assertEquals(5999.0, parseOne("买iPhone 15花了5999").single().amountYuan, 0.001)
        assertEquals(36.5, parseOne("昨天午饭花了36.5").single().amountYuan, 0.001)
        assertEquals("2026-12-17", parseOne("昨天午饭花了36.5").single().occurredDate)

        val salary = parseOne("发了工资8000元").single()
        assertEquals(RootType.INCOME, salary.rootType)
        assertEquals(8000.0, salary.amountYuan, 0.001)

        // 没有金额的句子（只有数量）不再被误当成一笔 2 元消费
        assertTrue(parseOne("买了2杯奶茶").isEmpty())
    }

    @Test
    fun analyticsQuery_usesCalendarDayWeekAndNowMillis() {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.of(2026, 12, 17, 10, 30).atZone(zone).toInstant().toEpochMilli() // 周四
        val todayStart = LocalDateTime.of(2026, 12, 17, 0, 0).atZone(zone).toInstant().toEpochMilli()
        val mondayStart = LocalDateTime.of(2026, 12, 14, 0, 0).atZone(zone).toInstant().toEpochMilli()

        val today = AnalyticsQueryEngine.inferPeriodWindow("今天花了多少", now)
        assertEquals("今日", today.title)
        assertEquals(todayStart, today.startMillis)
        assertEquals(now, today.endMillis)

        val week = AnalyticsQueryEngine.inferPeriodWindow("本周消费复盘", now)
        assertEquals("本周", week.title)
        assertEquals(mondayStart, week.startMillis)
        assertEquals(now, week.endMillis)

        val last7 = AnalyticsQueryEngine.inferPeriodWindow("最近7天花了多少", now)
        assertEquals("近 7 天", last7.title)
        assertEquals(now - 7L * 86_400_000L, last7.startMillis)
        assertEquals(now, last7.endMillis)

        val lastMonth = AnalyticsQueryEngine.inferPeriodWindow("上个月花了多少", now)
        assertEquals(
            LocalDateTime.of(2026, 11, 1, 0, 0).atZone(zone).toInstant().toEpochMilli(),
            lastMonth.startMillis
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 1, 0, 0).atZone(zone).toInstant().toEpochMilli() - 1L,
            lastMonth.endMillis
        )

        // 昨晚 23:50 的消费不能落进“今天”的复盘窗口
        val yesterdayLate = LocalDateTime.of(2026, 12, 16, 23, 50).atZone(zone).toInstant().toEpochMilli()
        val todayEarly = LocalDateTime.of(2026, 12, 17, 0, 5).atZone(zone).toInstant().toEpochMilli()
        val txs = listOf(
            TransactionEntity(id = 1, rootType = RootType.EXPENSE, amountCents = 2_000L, categoryId = 2L, occurredAtMillis = yesterdayLate),
            TransactionEntity(id = 2, rootType = RootType.EXPENSE, amountCents = 3_600L, categoryId = 2L, occurredAtMillis = todayEarly)
        )
        val cats = listOf(
            CategoryEntity(id = 10, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "food_rice", colorHex = 0xFFFF8A65),
            CategoryEntity(id = 2, rootType = RootType.EXPENSE, parentId = 10, name = "奶茶咖啡", iconKey = "food_coffee", colorHex = 0xFFFFA726)
        )
        val payload = AnalyticsQueryEngine.buildAnalysisPayload(
            window = today,
            allTransactions = txs,
            categories = cats,
            people = emptyList(),
            snapshotPeriods = emptyList(),
            amortizationItems = emptyList(),
            nowMillis = now
        )
        assertEquals("¥36", payload.highlights.first().value)
    }
}

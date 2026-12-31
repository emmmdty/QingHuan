package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.Charset

class ReleaseBoundaryTest {
    private fun preview(text: String) = ExternalBillImporter.parseCsv(
        text, BillImportSource.GENERIC, emptyList(), emptyList(), emptyList()
    )
    private val header = "日期时间,收支类型,金额(元),商户,备注,记录ID,冲减自ID\n"

    @Test fun invalidDatesNeverBecomeTodayOrMonthEnd() {
        for (invalid in listOf("坏日期", "2025-02-29 10:00", "2024-02-30", "2024-02-29 24:00", "2024-02-29xyz")) {
            assertNull(invalid, ImportDateTimeParser.parse(invalid))
        }
        assertNull(ImportDateTimeParser.parse("2024-02-29", "24:00"))
        assertNotNull(ImportDateTimeParser.parse("2024/2/29 9:05"))
        assertNotNull(ImportDateTimeParser.parse("2024-02-29"))
    }

    @Test fun quotedRowsKeepOffsetsAndCannotCreatePhantomBills() {
        val note = "第一行,引号\"\n2026-01-01,支出,999,另一笔"
        val csv = header + "2026-01-01,支出,30,餐厅,${BillsCsvCodec.escape(note)},7,\r\n" +
            "2026-01-02,退款,5,餐厅,退菜,8,7"
        val result = preview(ExternalBillImporter.decodeBytesSmart(csv.toByteArray(Charset.forName("GBK"))))
        assertEquals(2, result.items.size)
        assertEquals(note, result.items.first().note)
        assertEquals(7L, result.items.first().sourceRecordId)
        assertEquals(1, BillImportPlanner.plan(result.items, emptyList()).offsetsToInsert.size)
    }

    @Test fun brokenQuotesNeverBecomeSelectedRows() {
        val result = preview(header + "2026-12-10,支出,10,餐厅,\"未闭合\n2026-12-10,支出,20,店,清单,2,")
        assertTrue(result.items.isEmpty())
        assertNotNull(result.errorMessage)
    }

    @Test fun ambiguousRefundTargetsAreSkippedInsteadOfPickingLastRow() {
        val rows = preview(header + "2026-01-01,支出,20,早餐,,7,\n" +
            "2026-01-02,支出,30,午餐,,7,\n2026-01-03,退款,5,餐厅,,8,7").items
        for (ambiguous in listOf(rows, rows.drop(1) + rows.first().copy(selected = false))) {
            val plan = BillImportPlanner.plan(ambiguous, emptyList())
            assertTrue(plan.offsetsToInsert.isEmpty())
            assertEquals(8L, plan.skippedOffsets.single().sourceRecordId)
        }
    }

    @Test fun dateOnlyRowsHaveStableLocalDayAndFingerprint() {
        val row = preview(header + "2024-02-29,支出,20,早餐,,7,").items.single()
        val start = java.time.LocalDate.of(2024, 2, 29).atStartOfDay(java.time.ZoneId.systemDefault())
        assertEquals(start.toInstant().toEpochMilli(), row.occurredAtMillis)
        assertEquals(BillFingerprint.compute(row), row.fingerprint)
    }

    @Test fun sourceComesFromHeaderInsteadOfMerchantOrPaymentMethod() {
        val own = preview(header + "2026-01-01,支出,1,商户,支付宝 微信支付,4,")
        assertEquals(BillImportSource.GENERIC, own.detectedSource)
        val wechat = preview("交易时间,交易类型,交易对方,收/支,金额(元)\n2026-01-01,消费,店,支出,1")
        assertEquals(BillImportSource.WECHAT, wechat.detectedSource)
    }

    @Test fun budgetThresholdAndPercentageDoNotWrap() {
        val max = Long.MAX_VALUE
        val threshold = max - max / 5
        assertEquals(79, BudgetMath.progress(max, threshold - 1)!!.percentUsed)
        assertEquals(80, BudgetMath.progress(max, threshold)!!.percentUsed)
        assertEquals(BudgetAlertLevel.WARNING, BudgetMath.crossedAlertLevel(threshold - 1, threshold, max))
        assertEquals(Int.MAX_VALUE, BudgetMath.progress(1, 100_000_000)!!.percentUsed)
    }

    @Test fun largeCsvKeepsIdsAndBoundsLongNotes() {
        val rows = buildString {
            append(header)
            for (id in 1..10_001) append("2024-02-29 10:01:02,支出,1.23,商户$id,备注,$id,\n")
            append("2024-03-01,收入,2,店,${"长".repeat(100_000)},10002,")
        }
        val result = preview(rows)
        assertEquals(10_002, result.items.size)
        assertEquals(80, result.items.last().note.length)
        assertEquals(10_002, result.items.map { it.sourceRecordId }.distinct().size)
        assertEquals(1_230_323L, result.items.sumOf { it.amountCents })
    }
}

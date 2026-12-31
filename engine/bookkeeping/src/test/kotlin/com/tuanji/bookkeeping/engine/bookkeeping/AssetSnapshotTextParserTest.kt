package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetSnapshotTextParserTest {
    @Test
    fun parsesTabSeparatedPeriodsAndInheritsOnlyTheSameColumn() {
        val text = """盘点日\t微信\t支付宝\t云闪付\tVisa\t万事达\t理财通\t合计
            |2026-11-20\t120.50\t15.20\t1500.00\t210.00\t240.00\t8000.00\t10085.70
            |2026-12-01\t80.00\t10.00\t1600.00\t210.00（沿用）\t240.00（沿用）\t3500.00\t5640.00
            |2026-12-14\t150.00\t20.00\t400.00\t0.00\t180.00\t3800.00\t4550.00""".trimMargin().replace("\\t", "\t")

        val result = AssetSnapshotTextParser.parse(text)
        assertTrue(result is AssetSnapshotParseResult.Success)
        val rows = (result as AssetSnapshotParseResult.Success).snapshots
        assertEquals(3, rows.size)
        assertEquals(21_000L, rows[1].entries["Visa"])
        assertEquals(24_000L, rows[1].entries["万事达"])
        assertEquals(564_000L, rows[1].statedTotalCents)
    }

    @Test
    fun parsesProsePairsWithoutInventingCash() {
        val result = AssetSnapshotTextParser.parse("记一期资产盘点 邮政数币 12.50 微信零钱 8.00")
        assertTrue(result is AssetSnapshotParseResult.Success)
        val row = (result as AssetSnapshotParseResult.Success).snapshots.single()
        assertEquals(mapOf("邮政数币" to 1_250L, "微信零钱" to 800L), row.entries)
    }

    @Test fun prosePeriodsAndInvalidAmountsAreCheckedBeforeAnyWrite() {
        val result = AssetSnapshotTextParser.parse("11月20日微信120.50，支付宝15.20。12月1日微信80.0，支付宝沿用")
        val periods = (result as AssetSnapshotParseResult.Success).snapshots
        assertEquals(1520L, periods.last().entries["支付宝"])
        assertEquals(setOf("支付宝"), periods.last().inherited)
        for (text in listOf("盘点：微信沿用", "资产盘点 微信20，合计30", "资产盘点 微信1，微信2",
            "资产盘点 11月31日微信10", "资产盘点 11月20日微信10，12月1日微信20（沿用）")) {
            val error = AssetSnapshotTextParser.parse(text)
            assertTrue(text, error is AssetSnapshotParseResult.NeedsClarification && !error.needsLanguageModel)
        }
        val natural = AssetSnapshotTextParser.parse("今天微信还剩120.50，支付宝还有15.20") as AssetSnapshotParseResult.Success
        assertEquals(mapOf("微信" to 12050L, "支付宝" to 1520L), natural.snapshots.single().entries)
        assertEquals(null, AssetSnapshotTextParser.parse("查一下资产盘点记录"))
        assertEquals(null, AssetSnapshotTextParser.parse("昨天微信支付午餐28，支付宝付了10"))
    }

    @Test
    fun parsesDirectBalanceCorrectionAsAnAssetSnapshot() {
        val result = AssetSnapshotTextParser.parse("把微信零钱余额改成 32.00")
        assertTrue(result is AssetSnapshotParseResult.Success)
        assertEquals(3_200L, (result as AssetSnapshotParseResult.Success).snapshots.single().entries["微信零钱"])
    }
}

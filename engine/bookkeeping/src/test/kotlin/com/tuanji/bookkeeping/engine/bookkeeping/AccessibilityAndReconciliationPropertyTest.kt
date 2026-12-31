package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.DraftSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class AccessibilityAndReconciliationPropertyTest {

    @Test
    fun accessibilityParser_alwaysRejectsHistoricalDetailPagesAcrossRandomInputs() {
        val random = Random(20261224)
        val detailMarkers = listOf("账单详情", "交易详情", "转账详情", "收支明细", "消费记录", "订单详情")
        val merchants = listOf("瑞幸咖啡", "美团外卖", "滴滴出行", "盒马鲜生", "麦当劳", "星巴克")
        val policy = AccessibilityCapturePolicy(enabled = true, allowedPackages = setOf("com.tencent.mm", "com.eg.android.AlipayGphone"))

        repeat(100) { idx ->
            val yuan = random.nextInt(1, 5000)
            val fen = random.nextInt(0, 100)
            val amountStr = String.format("¥%d.%02d", yuan, fen)
            val detailMarker = detailMarkers[random.nextInt(detailMarkers.size)]
            val merchant = merchants[random.nextInt(merchants.size)]
            val snapshot = AccessibilityPageSnapshot(
                packageName = if (idx % 2 == 0) "com.tencent.mm" else "com.eg.android.AlipayGphone",
                appLabel = if (idx % 2 == 0) "微信" else "支付宝",
                visibleTexts = listOf(detailMarker, "支付成功", merchant, amountStr, "交易时间 2026-12-24 12:00:00"),
                capturedAtMillis = 1_766_548_800_000L + idx * 1000L,
                windowTitle = detailMarker
            )
            val result = AccessibilityPaymentParser.parse(snapshot, policy)
            assertFalse("Detail page must never be accepted: $detailMarker / $amountStr", result.accepted)
            assertNull(result.draft)
        }
    }

    @Test
    fun reconciler_neverMergesDistinctOrderIdsEvenAtIdenticalTimestampAndAmount() {
        val random = Random(20261225)
        val merchants = listOf("瑞幸咖啡", "全家便利店", "海底捞", "京东超市", "星巴克")
        val baseTime = 1_766_548_800_000L

        repeat(200) { idx ->
            val ts = baseTime + random.nextLong(0L, 86_400_000L)
            val amount = random.nextLong(100L, 100_000L)
            val merchant = merchants[random.nextInt(merchants.size)]
            val orderA = "ORD-A-${100000 + idx}"
            val orderB = "ORD-B-${900000 + idx}"
            val entryA = ReconciliationEntry(
                key = "tx:$idx-a",
                source = DraftSource.MANUAL,
                sourceRef = orderA,
                occurredAtMillis = ts,
                hasExplicitTime = true,
                amountCents = amount,
                direction = "EXPENSE",
                merchant = merchant,
                confirmed = true
            )
            val entryB = ReconciliationEntry(
                key = "csv:$idx-b",
                source = DraftSource.CSV,
                sourceRef = orderB,
                occurredAtMillis = ts,
                hasExplicitTime = true,
                amountCents = amount,
                direction = "EXPENSE",
                merchant = merchant,
                confirmed = false
            )
            val result = CrossSourceReconciler.reconcile(listOf(entryA, entryB))
            assertTrue(
                "Entries with distinct orderIds ($orderA vs $orderB) must never merge",
                result.matches.isEmpty()
            )
            assertTrue(entryA.key in result.uniqueKeys)
            assertTrue(entryB.key in result.uniqueKeys)
        }
    }
}

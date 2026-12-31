package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.DraftSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** A13/T08：跨来源对账纯算法。 */
class A13ReconciliationEngineTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private fun at(hour: Int, minute: Int, second: Int = 0): Long =
        LocalDateTime.of(2026, 12, 20, hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    private fun entry(
        key: String,
        source: DraftSource,
        amount: Long = 1850L,
        time: Long = at(12, 30, 5),
        explicitTime: Boolean = true,
        merchant: String = "瑞幸咖啡",
        direction: String = "EXPENSE",
        ref: String? = null,
        category: String = "奶茶咖啡",
        account: String = "微信零钱",
        confirmed: Boolean = false
    ) = ReconciliationEntry(
        key = key,
        source = source,
        sourceRef = ref,
        occurredAtMillis = time,
        hasExplicitTime = explicitTime,
        amountCents = amount,
        direction = direction,
        merchant = merchant,
        categoryKey = category,
        accountKey = account,
        confirmed = confirmed
    )

    @Test
    fun sameConsumptionFromNotificationVoiceCsvAndLedgerFormsOneGroupWithDiffOnly() {
        val entries = listOf(
            entry("tx-1", DraftSource.UNKNOWN, confirmed = true, category = "奶茶咖啡", account = "微信零钱"),
            entry("ai-1", DraftSource.AI_VOICE, time = at(12, 30), merchant = "瑞幸"),
            entry("csv-1", DraftSource.CSV, time = at(12, 30, 4), category = "三餐正餐", account = "支付宝"),
            entry("notif-1", DraftSource.NOTIFICATION, time = at(12, 30, 5), merchant = "瑞幸咖啡")
        )
        val result = CrossSourceReconciler.reconcile(entries, zoneId = zone.id)
        val match = result.matchFor("notif-1")
        assertNotNull(match)
        assertEquals("tx-1", match!!.primaryKey)
        assertEquals(4, match.entries.size)
        assertTrue(match.entries.any { it.confirmed })
        assertTrue(result.isDuplicateOfConfirmed("csv-1"))
        assertFalse(result.isDuplicateOfConfirmed("tx-1"))
        assertTrue(match.hasConflict)
        assertTrue(match.conflicts.any { it.field == "category" })
        assertTrue(match.conflicts.any { it.field == "account" })
        assertTrue(match.duplicateKeys.containsAll(listOf("ai-1", "csv-1", "notif-1")))
    }

    @Test
    fun sameSecondSameAmountDifferentOrdersAreNeverMerged() {
        val entries = listOf(
            entry("order-a", DraftSource.NOTIFICATION, ref = "ORD-20261220-001"),
            entry("order-b", DraftSource.NOTIFICATION, ref = "ORD-20261220-002"),
            entry("csv-a", DraftSource.CSV, ref = "ORD-20261220-001")
        )
        val result = CrossSourceReconciler.reconcile(entries, zoneId = zone.id)
        assertFalse(result.matchFor("order-a")!!.keys.contains("order-b"))
        assertNotNull(result.matchFor("order-a"))
        assertEquals(setOf("order-a", "csv-a"), result.matchFor("order-a")!!.keys.toSet())
        assertTrue("order-b" in result.uniqueKeys)
    }

    @Test
    fun differentAmountDirectionMerchantLedgerOrTimeDoNotMatch() {
        val base = entry("base", DraftSource.CSV)
        val variants = listOf(
            entry("amount", DraftSource.AI_TEXT, amount = 1851L),
            entry("direction", DraftSource.AI_TEXT, direction = "INCOME"),
            entry("merchant", DraftSource.AI_TEXT, merchant = "星巴克"),
            entry("ledger", DraftSource.AI_TEXT).copy(ledgerId = 9L),
            entry("time", DraftSource.AI_TEXT, time = at(12, 33))
        ).map { if (it.key == "ledger") it else it }
        val result = CrossSourceReconciler.reconcile(
            listOf(base.copy(ledgerId = 1L)) + variants,
            zoneId = zone.id
        )
        // base(ledger 1) 只与 ledger=null 的条目在各自桶里比较；这里没有同桶匹配，全部唯一。
        assertTrue(result.matches.isEmpty())
        assertEquals(6, result.uniqueKeys.size)
    }

    @Test
    fun missingMerchantOrDateOnlyProducesPossibleDuplicateNotExact() {
        val missing = CrossSourceReconciler.reconcile(
            listOf(
                entry("a", DraftSource.CSV, merchant = ""),
                entry("b", DraftSource.NOTIFICATION, merchant = "")
            ),
            zoneId = zone.id
        )
        val missingMatch = missing.matchFor("a")
        assertNotNull(missingMatch)
        assertFalse(missingMatch!!.exact)
        assertTrue(missingMatch.confidence < CrossSourceReconciler.DUPLICATE_CONFIDENCE_THRESHOLD)

        val dateOnly = CrossSourceReconciler.reconcile(
            listOf(
                entry("d1", DraftSource.AI_VOICE, explicitTime = false, time = at(8, 0)),
                entry("d2", DraftSource.CSV, time = at(20, 0))
            ),
            zoneId = zone.id
        )
        val dateMatch = dateOnly.matchFor("d1")
        assertNotNull(dateMatch)
        assertFalse(dateMatch!!.exact)
        assertEquals(0.80, dateMatch.confidence, 0.0001)
    }

    @Test
    fun orderRefExtractionHandlesChineseOrderNumbers() {
        assertEquals("20261220001", CrossSourceReconciler.extractOrderRef("瑞幸 消费 订单号：20261220001"))
        assertEquals("A-9988", CrossSourceReconciler.extractOrderRef("支付成功 交易单号 A-9988"))
        assertNull(CrossSourceReconciler.extractOrderRef("瑞幸咖啡 18.50 元"))
    }

    @Test
    fun largeBatchReconcilesWithoutQuadraticExplosion() {
        val entries = (0 until 3000).map { idx ->
            entry(
                key = "e-$idx",
                source = if (idx % 2 == 0) DraftSource.CSV else DraftSource.NOTIFICATION,
                amount = 100L + (idx % 200),
                time = at(8, 0, 0) + (idx % 50) * 120_000L,
                merchant = "商户${idx % 40}",
                ref = if (idx < 2400) "R-${idx % 1200}" else "U-$idx"
            )
        }
        val start = System.nanoTime()
        val result = CrossSourceReconciler.reconcile(entries, zoneId = zone.id)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertTrue("对账耗时过长: ${elapsedMs}ms", elapsedMs < 4000L)
        assertTrue(result.matches.isNotEmpty())
        assertTrue(result.uniqueKeys.isNotEmpty())
    }
}

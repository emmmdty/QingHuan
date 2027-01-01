package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiDraftUndoGuard
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.CrossSourcePreviewAnnotator
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.LedgerSelfCheck
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftUndoGuard
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** A13：账本自检只列差异、跨来源适配与确认后撤销身份核对。 */
class A13ReconciliationAppTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val t1 = LocalDateTime.of(2026, 12, 20, 12, 30, 5).atZone(zone).toInstant().toEpochMilli()
    private val cats = listOf(
        CategoryEntity(id = 11L, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "ic", colorHex = 1L),
        CategoryEntity(id = 12L, rootType = RootType.EXPENSE, parentId = 11L, name = "三餐正餐", iconKey = "ic", colorHex = 1L)
    )

    private fun tx(
        id: Long,
        amount: Long = 10_000L,
        rootType: RootType = RootType.EXPENSE,
        categoryId: Long = 12L,
        occurredAt: Long = t1,
        merchant: String = "海底捞火锅",
        offsetKind: OffsetKind? = null,
        offsetTargetId: Long? = null,
        deletedAt: Long? = null,
        stableId: String = "stable-$id",
        sourceDraftId: String? = null
    ) = TransactionEntity(
        id = id,
        rootType = rootType,
        amountCents = amount,
        categoryId = categoryId,
        occurredAtMillis = occurredAt,
        merchant = merchant,
        deletedAtMillis = deletedAt,
        offsetKind = offsetKind,
        offsetTargetId = offsetTargetId,
        stableId = stableId,
        sourceDraftId = sourceDraftId
    )

    @Test
    fun selfCheck_onlyListsDifferencesAndRespectsT01DeletedOffsetQuota() {
        // T01：原支出 100，回收站退款 80，有效退款 50：有效合计 50 ≤ 100，不应报差异。
        val clean = listOf(
            tx(1L, amount = 10_000L),
            tx(2L, amount = 8_000L, offsetKind = OffsetKind.REFUND, offsetTargetId = 1L, deletedAt = t1 + 10_000L),
            tx(3L, amount = 5_000L, offsetKind = OffsetKind.REFUND, offsetTargetId = 1L)
        )
        val cleanReport = LedgerSelfCheck.check(clean, cats, checkCategories = true)
        assertTrue(cleanReport.isClean)
        assertTrue(cleanReport.anomalies.isEmpty())
        assertEquals(3, cleanReport.checkedCount)

        val broken = listOf(
            tx(1L, amount = 10_000L, stableId = "dup-stable"),
            tx(2L, amount = 6_000L, offsetKind = OffsetKind.REFUND, offsetTargetId = 1L),
            tx(3L, amount = 5_000L, offsetKind = OffsetKind.REFUND, offsetTargetId = 1L),
            tx(4L, amount = 100L, offsetKind = OffsetKind.REFUND, offsetTargetId = 999L),
            tx(5L, amount = 0L, stableId = "dup-stable"),
            tx(6L, amount = 200L, offsetKind = OffsetKind.REIMBURSEMENT, offsetTargetId = null),
            tx(7L, amount = 300L, rootType = RootType.INCOME, categoryId = 12L),
            tx(8L, amount = 400L, categoryId = 999L, sourceDraftId = "draft-x"),
            tx(9L, amount = 500L, sourceDraftId = "draft-x")
        )
        val report = LedgerSelfCheck.check(broken, cats, checkCategories = true)
        val codes = report.anomalies.map { it.code }.toSet()
        assertTrue("OFFSET_OVER_CAPACITY" in codes)
        assertTrue("OFFSET_TARGET_MISSING" in codes)
        assertTrue("AMOUNT_NON_POSITIVE" in codes)
        assertTrue("DUPLICATE_STABLE_ID" in codes)
        assertTrue("OFFSET_KIND_WITHOUT_TARGET" in codes)
        assertTrue("CATEGORY_DIRECTION_MISMATCH" in codes)
        assertTrue("CATEGORY_MISSING" in codes)
        assertTrue("DUPLICATE_SOURCE_DRAFT" in codes)
        assertFalse(report.isClean)
        // 只列差异项：异常条数应少于总检查数，不生成通过项噪音。
        assertTrue(report.anomalies.size < report.checkedCount * 2)
    }

    @Test
    fun adapters_unifyManualAiCsvNotificationAndPreserveDistinctOrders() {
        val draft = AiTransactionDraft(
            draftId = "d-1",
            amountYuan = 18.50,
            merchant = "瑞幸咖啡",
            categoryName = "奶茶咖啡",
            paymentAccountName = "微信零钱",
            occurredDate = "2026-12-20",
            occurredTime = "12:30",
            note = "订单号：ORD-1"
        )
        val aiEntry = ReconciliationAdapters.fromAiDraft(draft, DraftSource.AI_TEXT, t1)!!
        assertEquals("ai:d-1", aiEntry.key)
        assertEquals(1850L, aiEntry.amountCents)
        assertTrue(aiEntry.hasExplicitTime)
        assertEquals("ORD-1", aiEntry.sourceRef)

        val preview = ImportedBillPreview(
            occurredAtMillis = t1,
            rootType = RootType.EXPENSE,
            amountCents = 1850L,
            categoryId = 12L,
            categoryName = "三餐正餐",
            merchant = "瑞幸",
            note = "订单号：ORD-1",
            paymentAccountId = 1L,
            paymentAccountName = "支付宝",
            platformId = null
        )
        val csvEntry = ReconciliationAdapters.fromPreview(preview, 0)
        assertEquals(DraftSource.CSV, csvEntry.source)
        assertEquals("ORD-1", csvEntry.sourceRef)

        val review = ReviewDraft(
            id = "notif_1",
            source = DraftSource.NOTIFICATION,
            occurredAtMillis = t1 + 2_000L,
            amountCents = 1850L,
            merchant = "瑞幸咖啡",
            direction = "EXPENSE",
            categoryName = "奶茶咖啡",
            paymentAccountName = "微信零钱",
            dedupKey = "k"
        )
        val reviewEntry = ReconciliationAdapters.fromReviewDraft(review)
        val result = CrossSourceReconciler.reconcile(
            listOf(aiEntry, csvEntry, reviewEntry),
            zoneId = zone.id
        )
        val match = result.matchFor(reviewEntry.key)
        assertNotNull(match)
        assertEquals(3, match!!.entries.size)
        assertTrue(match.conflicts.any { it.field == "merchant" })
        assertTrue(match.conflicts.any { it.field == "category" })
        assertTrue(match.conflicts.any { it.field == "account" })

        // 同秒同额不同订单号绝不合并（T08）。
        val otherOrder = csvEntry.copy(key = "csv:other", sourceRef = "ORD-2", merchant = "瑞幸咖啡")
        val split = CrossSourceReconciler.reconcile(
            listOf(aiEntry, otherOrder, ReconciliationAdapters.fromReviewDraft(review.copy(orderRef = "ORD-2"))),
            zoneId = zone.id
        )
        assertTrue(split.matchesFor("ai:d-1").none { "csv:other" in it.keys })
        assertTrue("ai:d-1" in split.uniqueKeys)
        assertNotNull(split.matchFor("csv:other"))
    }

    @Test
    fun adapters_mapTransactionCategoryAndAccountNames() {
        val entry = ReconciliationAdapters.fromTransaction(
            tx = tx(7L, sourceDraftId = "d-7"),
            categoryNames = mapOf(12L to "三餐正餐"),
            accountNames = mapOf(3L to "微信零钱"),
            keyPrefix = "tx"
        )
        assertEquals("tx:7", entry.key)
        assertTrue(entry.confirmed)
        assertEquals("三餐正餐", entry.categoryKey)
        assertEquals("EXPENSE", entry.direction)
    }

    @Test
    fun previewAnnotator_keepsInFileDuplicatesOutOfCrossSourceAndFlagsRealOtherSource() {
        fun preview(id: Long, selected: Boolean = true, dup: com.tuanji.bookkeeping.domain.ImportDuplicateType = com.tuanji.bookkeeping.domain.ImportDuplicateType.NONE) =
            ImportedBillPreview(
                occurredAtMillis = t1,
                rootType = RootType.EXPENSE,
                amountCents = 3500L,
                categoryId = 0L,
                categoryName = "待分类",
                merchant = "冒烟面馆",
                note = "",
                paymentAccountId = null,
                paymentAccountName = null,
                platformId = null,
                selected = selected,
                fingerprint = "same-fp",
                duplicateType = dup,
                sourceRecordId = id
            )
        // 同批 CSV 内部重复：原始行不应因与后面的重复行匹配而被标成跨来源重复。
        val originals = listOf(preview(1L), preview(2L, selected = false, dup = com.tuanji.bookkeeping.domain.ImportDuplicateType.IN_FILE))
        val entries = originals.mapIndexed { i, p -> ReconciliationAdapters.fromPreview(p, i) }
        val internalResult = CrossSourceReconciler.reconcile(entries, zoneId = zone.id)
        val unchanged = CrossSourcePreviewAnnotator.annotate(originals, entries, internalResult) { "CSV" }
        assertTrue(unchanged[0].selected)
        assertEquals(0, unchanged[0].crossSourceSources.size)
        assertEquals(com.tuanji.bookkeeping.domain.ImportDuplicateType.IN_FILE, unchanged[1].duplicateType)

        // 与其它来源（通知草稿）同金额/同商户/同时间：精确匹配 -> 默认取消勾选并提示，冲突只列差异。
        val notification = ReviewDraft(
            id = "n-1",
            source = DraftSource.NOTIFICATION,
            occurredAtMillis = t1 + 1_000L,
            amountCents = 3500L,
            merchant = "冒烟面馆",
            direction = "EXPENSE",
            categoryName = "餐饮美食",
            dedupKey = "k-n1"
        )
        val reviewEntry = ReconciliationAdapters.fromReviewDraft(notification)
        val mixedEntries = entries + reviewEntry
        val mixedResult = CrossSourceReconciler.reconcile(mixedEntries, zoneId = zone.id)
        val annotated = CrossSourcePreviewAnnotator.annotate(originals, entries, mixedResult) {
            if (it.source == DraftSource.NOTIFICATION) "通知" else "CSV"
        }
        assertFalse(annotated[0].selected)
        assertEquals(com.tuanji.bookkeeping.domain.ImportDuplicateType.CROSS_SOURCE, annotated[0].duplicateType)
        assertEquals(listOf("通知"), annotated[0].crossSourceSources)
        assertTrue(annotated[0].crossSourceNote.contains("对账差异"))
        assertFalse(annotated[0].crossSourceNote.contains("CSV"))
        assertTrue(annotated[0].crossSourceExact)
        assertEquals(com.tuanji.bookkeeping.domain.ImportDuplicateType.IN_FILE, annotated[1].duplicateType)
    }

    @Test
    fun reviewDraftUndoGuard_requiresMatchingSignatureEpochAndSourceDraft() {
        val saved = tx(9L, amount = 1850L, sourceDraftId = "notif_9", stableId = "stable-9")
        val draft = ReviewDraft(
            id = "notif_9",
            source = DraftSource.NOTIFICATION,
            occurredAtMillis = t1,
            amountCents = 1850L,
            merchant = "海底捞火锅",
            status = com.tuanji.bookkeeping.domain.ReviewDraftStatus.CONFIRMED,
            savedTransactionId = 9L,
            savedTxSignature = AiDraftUndoGuard.signature(saved),
            savedLedgerEpoch = 2L,
            savedStableUid = "stable-9"
        )
        assertEquals(AiDraftUndoGuard.UndoCheck.Allowed, ReviewDraftUndoGuard.check(draft, saved, 2L))
        assertTrue(ReviewDraftUndoGuard.check(draft, saved, 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(ReviewDraftUndoGuard.check(draft, saved.copy(amountCents = 1900L), 2L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(ReviewDraftUndoGuard.check(draft, saved.copy(deletedAtMillis = 123L), 2L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(ReviewDraftUndoGuard.check(draft.copy(savedTxSignature = null), saved, 2L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(ReviewDraftUndoGuard.check(draft, saved.copy(sourceDraftId = "other"), 2L) is AiDraftUndoGuard.UndoCheck.Rejected)
    }

    @Test
    fun selfCheckHandlesLargeLedgerQuickly() {
        val list = (1L..5000L).map { id ->
            tx(id, amount = 1000L + id, occurredAt = t1 + id * 60_000L, merchant = "商户$id")
        }
        val start = System.nanoTime()
        val report = LedgerSelfCheck.check(list, cats, checkCategories = true)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertTrue(report.isClean)
        assertTrue("大账本自检耗时过长: ${elapsedMs}ms", elapsedMs < 3000L)
    }
}

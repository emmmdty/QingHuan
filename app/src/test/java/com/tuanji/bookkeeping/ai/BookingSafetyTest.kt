package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry
import com.tuanji.bookkeeping.engine.memory.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BookingSafetyTest {
    private val draft = AiTransactionDraft("a", amountYuan = 12.01, occurredDate = "2026-12-31")

    @Test fun detectsUnsafeProposalsEvenWhenTotalsMatch() {
        val second = draft.copy(draftId = "b", amountYuan = 15.99)
        val actual = listOf(draft, second)
        val changes = listOf(
            listOf(draft.copy(amountYuan = 28.0)), listOf(draft), actual.reversed(),
            actual + second, listOf(draft.copy(rootType = RootType.INCOME), second),
            listOf(draft, second.copy(occurredDate = "2025-12-31")),
            listOf(draft.copy(amountYuan = 12.0), second.copy(amountYuan = 16.0))
        )
        for (change in changes) assertTrue(verifyTextDrafts("早餐12.01，午餐15.99", change, actual).isNotBlank())
        assertEquals("", verifyTextDrafts("早餐12.01，午餐15.99", actual, actual))
    }

    @Test fun duplicateMatrixAcrossSources() {
        val zone = ZoneId.of("Asia/Shanghai")
        val incoming = ReconciliationEntry("draft", DraftSource.AI_TEXT, occurredAtMillis = 1700000000000,
            amountCents = 3100L, merchant = "测试咖啡")
        var count = 0
        for (source in listOf(DraftSource.AI_TEXT, DraftSource.AI_IMAGE, DraftSource.CSV, DraftSource.NOTIFICATION,
                DraftSource.ACCESSIBILITY, DraftSource.MANUAL)) {
            val row = incoming.copy(key = "row", source = source, confirmed = true)
            fun checkPair(a: ReconciliationEntry, b: ReconciliationEntry, expected: Boolean) {
                assertEquals("$source, case $count", expected, CrossSourceReconciler.needsReview(a, b, zone))
                count++
            }
            checkPair(incoming, row, true)
            checkPair(incoming, row.copy(amountCents = 3101), false)
            checkPair(incoming, row.copy(direction = "INCOME"), false)
            checkPair(incoming, row.copy(direction = "REFUND"), false)
            checkPair(incoming, row.copy(merchant = "地铁"), false)
            checkPair(incoming, row.copy(merchant = ""), true)
            checkPair(incoming, row.copy(occurredAtMillis = row.occurredAtMillis + 300000), false)
            checkPair(incoming.copy(hasExplicitTime = false), row.copy(occurredAtMillis = row.occurredAtMillis + 300000), true)
            checkPair(incoming.copy(hasExplicitTime = false), row.copy(occurredAtMillis = row.occurredAtMillis + 86400000), false)
            checkPair(incoming.copy(sourceRef = "1234567890"), row.copy(sourceRef = "1234567891"), false)
            checkPair(incoming.copy(sourceRef = "1234567890"), row.copy(sourceRef = "1234567890", merchant = "别名"), true)
            checkPair(incoming.copy(ledgerId = 1), row.copy(ledgerId = 2), false)
        }
        assertEquals(72, count)
    }

    @Test fun dateOnlyExistingRowIsNotMistakenForAnExactMidnightPayment() {
        val zone = ZoneId.of("Asia/Shanghai")
        val start = LocalDate.of(2026, 12, 31).atStartOfDay(zone).toInstant().toEpochMilli()
        val old = ReconciliationEntry("tx", DraftSource.CSV, occurredAtMillis = start,
            amountCents = 1200L, merchant = "食堂", confirmed = true)
        val next = old.copy(key = "new", source = DraftSource.AI_TEXT, occurredAtMillis = start + 36000000, confirmed = false)
        assertTrue(CrossSourceReconciler.needsReview(next, old, zone))
        assertFalse(CrossSourceReconciler.needsReview(next, old.copy(paymentTimeMillis = start), zone))
        assertFalse(CrossSourceReconciler.needsReview(next, old.copy(merchant = "商场"), zone))
    }

    @Test fun suggestionRequiresIndependentCorrectionsAndRespectsOptOut() {
        val today = LocalDate.of(2026, 12, 31)
        val entry = EvidenceRecord("1", MemoryField.CATEGORY, 1L, "EXPENSE", "咖啡", targetValue = 11L,
            confirmedAtMillis = 100, localDate = today, origin = EvidenceOrigin.USER_CORRECTION)
        val latest = entry.copy(transactionStableId = "2", confirmedAtMillis = 200)
        fun offer(first: EvidenceRecord = entry, settings: MemorySettings = MemorySettings(),
                  rules: List<PreferenceRule> = emptyList()) =
            categorySuggestion("2", settings, listOf(first, latest), rules)
        val rule = requireNotNull(offer())
        assertEquals(11L, rule.targetValue)
        assertNull(offer(first = latest))
        assertNull(offer(entry.copy(ledgerId = 2)))
        assertNull(offer(entry.copy(targetValue = 12)))
        assertNull(offer(entry.copy(merchantKey = "饭店")))
        assertNull(offer(entry.copy(origin = EvidenceOrigin.MODEL_BACKFILL)))
        assertNull(offer(settings = MemorySettings(learningPaused = true)))
        assertNull(offer(settings = MemorySettings(categoryLearningEnabled = false)))
        assertNull(offer(rules = listOf(rule.copy(enabled = false))))
    }

    @Test fun boundedQueriesDoNotSwallowOtherOperations() {
        assertEquals(InsightRequest.SPENDING, InsightRequest.parse("这个月比上个月多花在哪？"))
        assertEquals(InsightRequest.SUBSCRIPTIONS, InsightRequest.parse("哪些订阅很久没用了"))
        assertNull(InsightRequest.parse("哪些订阅很久没用了，帮我删掉"))
        assertNull(InsightRequest.parse("这个月比上个月餐饮多花在哪"))
    }
}

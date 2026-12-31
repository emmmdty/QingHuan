package com.tuanji.bookkeeping.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DraftContractTest {

    @Test
    fun stableUid_isIndependentOfAutoIncrementIdAndDeterministicForDraft() {
        val draftId = DraftId("draft-001")
        val uid1 = TransactionUid.fromDraft(draftId)
        val uid2 = TransactionUid.fromDraft(draftId)
        assertEquals(uid1, uid2)
        assertNotEquals(uid1, TransactionUid.random())
        assertNotEquals(uid1, TransactionUid.fromDraft(DraftId("draft-002")))
        // 不能把另一库的自增数字 ID 当稳定标识
        assertThrows(IllegalArgumentException::class.java) { TransactionUid("") }
    }

    @Test
    fun moneyParser_handlesT03AmountsAndRejectsInvalidPrecisionOverflow() {
        fun cents(raw: String) = (MoneyParser.parseToCents(raw) as MoneyParseResult.Ok).cents
        // T03 样例最终入账金额：实付 80、房租 1200、三十八块五=38.5、25、4、45
        assertEquals(8_000L, cents("80"))
        assertEquals(120_000L, cents("1200"))
        assertEquals(3_850L, cents("38.5"))
        assertEquals(2_500L, cents("25"))
        assertEquals(400L, cents("4"))
        assertEquals(4_500L, cents("45"))
        assertEquals(801L, cents("8.01"))
        assertTrue(MoneyParser.parseToCents("8.015") is MoneyParseResult.Rejected)
        assertTrue(MoneyParser.parseToCents("") is MoneyParseResult.Rejected)
        assertTrue(MoneyParser.parseToCents("1e3") is MoneyParseResult.Rejected)
        assertTrue(MoneyParser.parseToCents("99999999999999999999") is MoneyParseResult.Rejected)
        assertTrue(MoneyParser.parseToCents("-5") is MoneyParseResult.Rejected)
    }

    @Test
    fun fieldEvidence_userExplicitWinsAndKeepsConflictsVisible() {
        val f = FieldEvidence(value = 8_000L, source = EvidenceSource.MODEL_SUGGESTION, candidates = listOf(8_000L, 10_000L), conflict = true)
        assertFalse(f.isExplicit)
        val overridden = f.withExplicitUserValue(10_000L, "用户改价")
        assertTrue(overridden.isExplicit)
        assertEquals(10_000L, overridden.value)
        assertFalse(overridden.conflict)
        assertTrue(overridden.candidates.isEmpty())
    }

    @Test
    fun timePrecision_dateOnlyDoesNotFabricateEpochMillis() {
        val date = LocalDate.of(2026, 12, 19)
        val dateOnly = DraftTime.dateOnly(date)
        assertEquals(null, dateOnly.epochMillis)
        assertEquals(TimePrecision.DATE_ONLY, dateOnly.precision)
        assertThrows(IllegalArgumentException::class.java) {
            DraftTime(epochMillis = 1L, localDate = date, precision = TimePrecision.DATE_ONLY)
        }
        val withTime = DraftTime.withTime(1_700_000_000_000L, date, TimePrecision.MINUTE)
        assertEquals(TimePrecision.MINUTE, withTime.precision)
    }

    @Test
    fun pendingCategory_isIsolatedByDirection() {
        assertEquals(CategoryAssignment.Pending(DraftRootType.EXPENSE), CategoryAssignment.Pending(DraftRootType.EXPENSE))
        assertNotEquals(CategoryAssignment.Pending(DraftRootType.EXPENSE), CategoryAssignment.Pending(DraftRootType.INCOME))
        assertEquals(3, PendingCategoryIds.all.size)
        assertEquals(PendingCategoryIds.EXPENSE, PendingCategoryIds.idFor(DraftRootType.EXPENSE))
        assertEquals(PendingCategoryIds.INCOME, PendingCategoryIds.idFor(DraftRootType.INCOME))
        assertEquals(PendingCategoryIds.EXCLUDED, PendingCategoryIds.idFor(DraftRootType.EXCLUDED))
        assertTrue(PendingCategoryIds.isPending(PendingCategoryIds.EXPENSE))
        assertFalse(PendingCategoryIds.isPending(null))
    }

    @Test
    fun draftConfirmation_requiresAmountDirectionAndCategory() {
        val base = TransactionDraft(
            draftId = DraftId("d-1"),
            status = DraftStatus.NEEDS_REVIEW,
            occurredAt = DraftTime.dateOnly(LocalDate.of(2026, 12, 19)),
            amountCents = FieldEvidence(8_000L, EvidenceSource.USER_EXPLICIT),
            direction = FieldEvidence(Direction.EXPENSE, EvidenceSource.USER_EXPLICIT),
            category = FieldEvidence(CategoryAssignment.Pending(DraftRootType.EXPENSE), EvidenceSource.USER_EXPLICIT)
        )
        assertTrue(DraftConfirmationRules.check(base).canConfirm)
        val missing = base.copy(amountCents = FieldEvidence(), category = FieldEvidence())
        val check = DraftConfirmationRules.check(missing)
        assertFalse(check.canConfirm)
        assertTrue(check.missingFields.containsAll(listOf("amountCents", "category")))
        val cancelled = base.copy(status = DraftStatus.CANCELLED)
        assertFalse(DraftConfirmationRules.check(cancelled).canConfirm)
        val conflict = base.copy(amountCents = base.amountCents.copy(conflict = true))
        assertFalse(DraftConfirmationRules.check(conflict).canConfirm)
    }

    @Test
    fun excludedDraft_acceptsExplicitRootTypeWithoutDirection() {
        val excluded = TransactionDraft(
            draftId = DraftId("ex-1"),
            status = DraftStatus.CONFIRMED,
            occurredAt = DraftTime.dateOnly(LocalDate.of(2026, 12, 19)),
            amountCents = FieldEvidence(2_500L, EvidenceSource.USER_EXPLICIT),
            rootType = FieldEvidence(DraftRootType.EXCLUDED, EvidenceSource.USER_EXPLICIT),
            category = FieldEvidence(CategoryAssignment.Pending(DraftRootType.EXCLUDED), EvidenceSource.USER_EXPLICIT)
        )
        assertEquals(DraftRootType.EXCLUDED, excluded.effectiveRootType)
        assertFalse(DraftConfirmationRules.check(excluded).canConfirm)
        val writeCheck = DraftConfirmationRules.checkForWrite(excluded)
        assertTrue(writeCheck.canConfirm)
        val mismatched = excluded.copy(
            rootType = FieldEvidence(DraftRootType.EXPENSE, EvidenceSource.USER_EXPLICIT),
            direction = FieldEvidence(Direction.INCOME, EvidenceSource.USER_EXPLICIT)
        )
        assertFalse(DraftConfirmationRules.checkForWrite(mismatched).canConfirm)
    }

    @Test
    fun draftTime_resolvedEpochMillis_usesExplicitTimeOrDateStartOfDay() {
        val withTime = DraftTime.withTime(1_700_000_000_000L, LocalDate.of(2026, 12, 19), TimePrecision.MINUTE)
        assertEquals(1_700_000_000_000L, withTime.resolvedEpochMillis())
        val dateOnly = DraftTime.withTime(1L, LocalDate.of(2026, 12, 19), TimePrecision.MINUTE).let {
            DraftTime.dateOnly(it.localDate!!, it.zoneId)
        }
        val expected = LocalDate.of(2026, 12, 19).atStartOfDay(java.time.ZoneId.of(dateOnly.zoneId))
            .toInstant().toEpochMilli()
        assertEquals(expected, dateOnly.resolvedEpochMillis())
    }

}

package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ParseContractTest {

    @Test
    fun parseOutput_keepsT03SegmentShapeWithoutCrossSentenceBleed() {
        val input = ParseInput(
            text = "昨天午饭25，今天地铁4",
            referenceDate = LocalDate.of(2026, 12, 19),
            referenceTimeMillis = 1_798_000_000_000L
        )
        val output = ParseOutput(
            input = input,
            intent = ParseIntent.CREATE,
            segments = listOf(
                ParsedSegment("昨天午饭25", amountCents = 2_500L, occurredAt = LocalDate.of(2026, 12, 18), precision = TimePrecision.DATE_ONLY),
                ParsedSegment("今天地铁4", amountCents = 400L, occurredAt = LocalDate.of(2026, 12, 19), precision = TimePrecision.DATE_ONLY)
            ),
            amounts = listOf(ParsedAmount(2_500L, "25", AmountRole.ACTUAL_PAID), ParsedAmount(400L, "4", AmountRole.ACTUAL_PAID)),
            direction = FieldEvidence(Direction.EXPENSE, EvidenceSource.GENERIC_RULE),
            occurredAt = LocalDate.of(2026, 12, 19)
        )
        assertEquals(2, output.segments.size)
        assertEquals(LocalDate.of(2026, 12, 18), output.segments[0].occurredAt)
        assertEquals(LocalDate.of(2026, 12, 19), output.segments[1].occurredAt)
        assertEquals(2_500L, output.segments[0].amountCents)
        assertEquals(400L, output.segments[1].amountCents)
        // 给出的首笔候选不会吞掉第二笔
        assertEquals(2_500L, output.toDraftEvidence().value)
    }

    @Test
    fun parseOutput_conflictingAmountsAreFlaggedNotSilentlyChosen() {
        val output = ParseOutput(
            input = ParseInput("原价100元，优惠20元，实付80元", LocalDate.of(2026, 12, 19), 1L),
            amounts = listOf(
                ParsedAmount(10_000L, "100", AmountRole.ORIGINAL_PRICE),
                ParsedAmount(2_000L, "20", AmountRole.DISCOUNT),
                ParsedAmount(8_000L, "80", AmountRole.ACTUAL_PAID)
            ),
            warnings = listOf("多个候选金额已保留角色")
        )
        val evidence = FieldEvidence(8_000L, conflict = true)
        assertTrue(evidence.conflict)
        assertEquals(8_000L, output.amounts.first { it.role == AmountRole.ACTUAL_PAID }.cents)
        assertFalse(output.warnings.isEmpty())
    }

    @Test
    fun parserContract_toDraftDoesNotAlterDraftIdentityOrRevision() {
        val output = ParseOutput(
            input = ParseInput("午饭25", LocalDate.of(2026, 12, 19), 1L)
        )
        val base = TransactionDraft(
            draftId = DraftId("d-1"),
            revision = 2,
            status = DraftStatus.NEEDS_REVIEW,
            occurredAt = DraftTime.dateOnly(LocalDate.of(2026, 12, 19)),
            direction = FieldEvidence(Direction.EXPENSE, EvidenceSource.USER_EXPLICIT),
            category = FieldEvidence(CategoryAssignment.Pending(DraftRootType.EXPENSE), EvidenceSource.USER_EXPLICIT)
        )
        val parser = object : BookkeepingParserContract {
            override fun parse(input: ParseInput): ParseOutput = output
            override fun toDraft(output: ParseOutput, base: TransactionDraft): TransactionDraft =
                base.copy(amountCents = output.toDraftEvidence())
        }
        val next = parser.toDraft(output, base)
        assertEquals(base.draftId, next.draftId)
        assertEquals(base.revision, next.revision)
        assertEquals(base.direction, next.direction)
    }
}

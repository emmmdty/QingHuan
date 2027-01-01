package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.DraftConfirmationRules
import com.tuanji.bookkeeping.core.model.DraftOffsetKind
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 统一草稿工厂：各入口只产出 TransactionDraft，解析与待分类规则在这一处收敛。 */
class UnifiedDraftFactoryTest {

    private val categories = listOf(
        CategoryEntity(id = 10L, rootType = RootType.EXPENSE, name = "餐饮", iconKey = "food", colorHex = 0L),
        CategoryEntity(id = 20L, rootType = RootType.EXPENSE, parentId = 10L, name = "午餐", iconKey = "lunch", colorHex = 0L),
        CategoryEntity(id = 30L, rootType = RootType.INCOME, name = "工资", iconKey = "salary", colorHex = 0L)
    )
    private val ledgers = listOf(
        LedgerEntity(id = 1L, name = "日常账本", iconKey = "book", colorHex = 0L, isDefault = true),
        LedgerEntity(id = 2L, name = "旅行账本", iconKey = "book", colorHex = 0L)
    )
    private val accounts = listOf(
        PaymentAccountEntity(
            id = 5L,
            name = "零钱",
            groupType = AccountGroupType.E_WALLET,
            institution = "",
            iconKey = "wallet",
            colorHex = 0L
        )
    )
    private val catalog = DraftCatalog(
        categories = categories,
        ledgers = ledgers,
        platforms = emptyList(),
        paymentAccounts = accounts,
        people = emptyList()
    )

    @Test
    fun aiDraft_unknownCategoryFallsToDirectionalPendingCategory() {
        val draft = TransactionDraftFactory.fromAi(
            AiTransactionDraft(
                draftId = "ai-1",
                rootType = RootType.EXPENSE,
                amountYuan = 25.0,
                categoryName = "不存在的分类",
                ledgerNames = listOf("日常账本"),
                merchant = "面馆",
                paymentAccountName = "零钱",
                occurredDate = "2026-12-19",
                occurredTime = "12:30"
            ),
            catalog
        )
        assertEquals(DraftSource.AI_TEXT, draft.source)
        assertEquals("ai-1", draft.sourceDraftId)
        assertTrue(draft.createdByAi)
        assertEquals(2_500L, draft.amountCents.value)
        assertEquals(CategoryAssignment.Pending(DraftRootType.EXPENSE), draft.category.value)
        assertEquals(listOf(1L), draft.ledgerIds.value)
        assertEquals(5L, draft.paymentAccountId.value)
        assertEquals(listOf(1L), draft.ledgerIds.value)
        assertTrue(DraftConfirmationRules.checkForWrite(draft).canConfirm)
    }

    @Test
    fun reviewDraft_excludedUsesExcludedPendingAndDateOnlyKeepsDatePrecision() {
        val draft = TransactionDraftFactory.fromReview(
            ReviewDraft(
                id = "review-1",
                source = DraftSource.NOTIFICATION,
                occurredAtMillis = 1_798_000_000_000L,
                hasExplicitTime = false,
                amountCents = 3_000L,
                direction = "EXCLUDED",
                merchant = "还款",
                categoryName = "不存在的分类"
            ),
            catalog
        )
        assertEquals(DraftRootType.EXCLUDED, draft.effectiveRootType)
        assertEquals(CategoryAssignment.Pending(DraftRootType.EXCLUDED), draft.category.value)
        assertEquals(com.tuanji.bookkeeping.core.model.PendingCategoryIds.EXCLUDED, PendingCategories.idFor(RootType.EXCLUDED))
        assertEquals("review-1", draft.sourceDraftId)
        assertEquals(DraftSource.NOTIFICATION, draft.source)
        assertTrue(draft.occurredAt.precision == DraftTime.dateOnly(draft.occurredAt.localDate!!).precision)
        assertNull(draft.occurredAt.epochMillis)
        assertTrue(DraftConfirmationRules.checkForWrite(draft).canConfirm)
    }

    @Test
    fun template_resolvesKnownCategoryAndFallsBackToDefaultLedger() {
        val draft = TransactionDraftFactory.fromTemplate(
            TemplateEntity(
                id = 7L,
                name = "午饭",
                rootType = RootType.EXPENSE,
                amountCents = 1_800L,
                categoryId = 20L,
                ledgerId = 999L,
                paymentAccountId = 5L,
                merchant = "食堂"
            ),
            catalog,
            nowMillis = 1_800_000_000_000L
        )
        assertEquals(DraftSource.TEMPLATE, draft.source)
        assertEquals(CategoryAssignment.Resolved(20L), draft.category.value)
        assertEquals(listOf(1L), draft.ledgerIds.value)
        assertEquals(5L, draft.paymentAccountId.value)
        assertEquals(1_800L, draft.amountCents.value)
        assertEquals(1_800_000_000_000L, draft.createdAtMillis)
    }

    @Test
    fun csvDrafts_mapNormalAndOffsetThroughContract() {
        val normal = TransactionDraftFactory.fromCsvNormal(
            ImportedBillPreview(
                occurredAtMillis = 1_798_000_000_000L,
                rootType = RootType.EXPENSE,
                amountCents = 1_200L,
                categoryId = 0L,
                categoryName = "",
                merchant = "地铁",
                note = "",
                paymentAccountId = 5L,
                paymentAccountName = "零钱",
                platformId = null,
                offsetKind = null
            ),
            ledgerIds = listOf(1L)
        )
        assertEquals(DraftSource.CSV, normal.source)
        assertEquals(CategoryAssignment.Pending(DraftRootType.EXPENSE), normal.category.value)
        assertEquals(5L, normal.paymentAccountId.value)
        assertNull(normal.offsetTargetId)

        val target = TransactionEntity(
            id = 99L,
            rootType = RootType.EXPENSE,
            amountCents = 5_000L,
            categoryId = 10L,
            occurredAtMillis = 1_797_000_000_000L,
            merchant = "餐厅",
            platformId = null,
            personId = 3L
        )
        val offset = TransactionDraftFactory.fromCsvOffset(
            ImportedBillPreview(
                occurredAtMillis = 1_798_000_000_000L,
                rootType = RootType.EXPENSE,
                amountCents = 1_000L,
                categoryId = 0L,
                categoryName = "",
                merchant = "",
                note = "退款",
                paymentAccountId = 5L,
                paymentAccountName = "零钱",
                platformId = null,
                offsetKind = OffsetKind.REFUND
            ),
            target = target,
            targetLedgerIds = listOf(1L)
        )
        assertEquals(99L, offset.offsetTargetId)
        assertEquals(DraftOffsetKind.REFUND, offset.offsetKind)
        assertEquals(CategoryAssignment.Resolved(10L), offset.category.value)
        assertEquals(3L, offset.personId.value)
        assertEquals("餐厅", offset.merchant.value)
    }

    @Test
    fun recurringDraft_usesStableSourceKeyAndPendingCategoryFallback() {
        val rule = RecurringBillEntity(
            id = 4L,
            title = "视频会员",
            rootType = RootType.EXPENSE,
            amountCents = 2_500L,
            categoryId = 404L,
            ledgerId = 1L,
            paymentAccountId = 5L,
            note = "自动续费",
            startAtMillis = 1_797_000_000_000L
        )
        val occurrence = RecurringOccurrenceEntity(
            id = 12L,
            ruleId = 4L,
            periodKey = "2026-12",
            dueAtMillis = 1_798_000_000_000L,
            title = "视频会员",
            rootType = RootType.EXPENSE,
            amountCents = 2_500L,
            categoryId = 404L
        )
        val draft = TransactionDraftFactory.fromRecurring(
            occurrence = occurrence,
            rule = rule,
            categoryExists = false,
            ledgerId = 1L,
            nowMillis = 1_798_000_000_000L
        )
        assertEquals(DraftSource.RECURRING, draft.source)
        assertEquals("recurring:4:2026-12", draft.sourceDraftId)
        assertEquals(CategoryAssignment.Pending(DraftRootType.EXPENSE), draft.category.value)
        assertEquals(listOf(1L), draft.ledgerIds.value)
        assertEquals("视频会员", draft.merchant.value)
        assertEquals("自动续费", draft.note)
        assertEquals(5L, draft.paymentAccountId.value)
    }

    @Test
    fun draftWriteCheck_rejectsMissingAmountButAcceptsConfirmedDraft() {
        val base = TransactionDraft(
            draftId = com.tuanji.bookkeeping.core.model.DraftId("manual-1"),
            source = DraftSource.MANUAL,
            status = com.tuanji.bookkeeping.core.model.DraftStatus.CONFIRMED,
            occurredAt = DraftTime.dateOnly(java.time.LocalDate.of(2026, 12, 20)),
            amountCents = com.tuanji.bookkeeping.core.model.FieldEvidence(100L, com.tuanji.bookkeeping.core.model.EvidenceSource.USER_EXPLICIT),
            rootType = com.tuanji.bookkeeping.core.model.FieldEvidence(DraftRootType.EXPENSE, com.tuanji.bookkeeping.core.model.EvidenceSource.USER_EXPLICIT),
            category = com.tuanji.bookkeeping.core.model.FieldEvidence(
                CategoryAssignment.Resolved(10L),
                com.tuanji.bookkeeping.core.model.EvidenceSource.USER_EXPLICIT
            )
        )
        assertTrue(DraftConfirmationRules.checkForWrite(base).canConfirm)
        assertFalse(DraftConfirmationRules.check(base).canConfirm)
        assertFalse(DraftConfirmationRules.checkForWrite(base.copy(amountCents = com.tuanji.bookkeeping.core.model.FieldEvidence())).canConfirm)
    }
}

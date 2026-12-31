package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.LocalConversation
import com.tuanji.bookkeeping.core.model.PendingCategoryIds
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.toMemoryFacts
import com.tuanji.bookkeeping.domain.ExternalBillSelectionPolicy
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceStatus
import com.tuanji.bookkeeping.ui.components.MemoryNameLookup
import com.tuanji.bookkeeping.ui.components.buildMemoryGroupItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** A11/A12 纯逻辑回归：待分类落库映射、待分类学习隔离、习惯依据摘要与 CSV 待分类导入策略。 */
class A11A12MemoryAndPendingTest {

    @Test
    fun pendingCategoryIds_areNegativeAndDirectionIsolated() {
        assertEquals(-1L, PendingCategoryIds.EXPENSE)
        assertEquals(-2L, PendingCategoryIds.INCOME)
        assertEquals(-3L, PendingCategoryIds.EXCLUDED)
        assertEquals(3, PendingCategoryIds.all.size)
        assertTrue(PendingCategoryIds.isPending(-1L))
        assertTrue(PendingCategoryIds.isPending(-2L))
        assertFalse(PendingCategoryIds.isPending(0L))
        assertFalse(PendingCategoryIds.isPending(1L))
        assertFalse(PendingCategoryIds.isPending(null))

        assertEquals(-1L, PendingCategories.idFor(RootType.EXPENSE))
        assertEquals(-2L, PendingCategories.idFor(RootType.INCOME))
        assertEquals(-3L, PendingCategories.idFor(RootType.EXCLUDED))
        val entities = PendingCategories.entities()
        assertEquals(3, entities.size)
        assertEquals(setOf(RootType.EXPENSE, RootType.INCOME, RootType.EXCLUDED), entities.map { it.rootType }.toSet())
        assertTrue(entities.all { it.name == "待分类" && it.parentId == null && !it.isArchived })
        assertEquals(entities.map { it.id }.toSet(), entities.map { it.id }.distinct().toSet())
    }

    @Test
    fun pendingCategoryTransactions_neverLearnCategoryPreference() {
        val pendingTx = TransactionWithDetails(
            transaction = TransactionEntity(
                id = 1L,
                rootType = RootType.EXPENSE,
                amountCents = 2500L,
                categoryId = PendingCategoryIds.EXPENSE,
                occurredAtMillis = 1_000L,
                merchant = "未知小店",
                stableId = "pending-1"
            ),
            ledgers = emptyList(),
            attachments = emptyList()
        )
        assertNull(pendingTx.toMemoryFacts().categoryId)

        val normalTx = TransactionWithDetails(
            transaction = pendingTx.transaction.copy(categoryId = 88L),
            ledgers = emptyList(),
            attachments = emptyList()
        )
        assertEquals(88L, normalTx.toMemoryFacts().categoryId)

        // 即使调用方误把负数待分类塞入学习事实，引擎也只把 >0 的分类当有效值。
        val settings = MemorySettings()
        val mutation = MemoryEngine.planTransactionMutation(
            previous = null,
            current = pendingTx.toMemoryFacts().copy(categoryId = PendingCategoryIds.EXPENSE, ledgerIds = listOf(5L)),
            options = com.tuanji.bookkeeping.engine.memory.LearningOptions(),
            settings = settings,
            confirmedAtMillis = 1_000L
        )
        assertTrue(mutation.incoming.none { it.field == MemoryField.CATEGORY })

        // 未改动的推荐预填字段不投票（excludedFields），其余主动字段照常学习。
        val currentFacts = pendingTx.toMemoryFacts().copy(
            categoryId = 20L,
            ledgerIds = listOf(5L),
            merchant = "面馆"
        )
        val excluded = MemoryEngine.planTransactionMutation(
            previous = null,
            current = currentFacts,
            options = com.tuanji.bookkeeping.engine.memory.LearningOptions(
                excludedFields = setOf(MemoryField.CATEGORY)
            ),
            settings = settings,
            confirmedAtMillis = 1_000L
        )
        assertTrue(excluded.incoming.none { it.field == MemoryField.CATEGORY })
        assertTrue(excluded.incoming.any { it.field == MemoryField.LEDGER })
        val normal = MemoryEngine.planTransactionMutation(
            previous = null,
            current = currentFacts,
            options = com.tuanji.bookkeeping.engine.memory.LearningOptions(),
            settings = settings,
            confirmedAtMillis = 1_000L
        )
        assertTrue(normal.incoming.any { it.field == MemoryField.CATEGORY })
    }

    @Test
    fun csvSelection_allowsPendingRowsAndCountsThemForToast() {
        fun row(id: Long, categoryId: Long, selected: Boolean = true) = ImportedBillPreview(
            occurredAtMillis = 1_000L + id,
            rootType = RootType.EXPENSE,
            amountCents = 1_200L,
            categoryId = categoryId,
            categoryName = if (categoryId > 0L) "餐饮" else "待分类",
            merchant = "小店$id",
            note = "",
            paymentAccountId = null,
            paymentAccountName = null,
            platformId = null,
            selected = selected,
            sourceRecordId = id
        )
        val onlyPending = ExternalBillSelectionPolicy.prepare(listOf(row(1L, 0L)))
        assertTrue(onlyPending.hasImportableSelected)
        assertEquals(1, onlyPending.pendingCategoryCount)
        assertEquals(1, onlyPending.itemsForPlanner.size)

        val mixed = ExternalBillSelectionPolicy.prepare(
            listOf(row(1L, 0L), row(2L, 9L), row(3L, 9L, selected = false))
        )
        assertTrue(mixed.hasImportableSelected)
        assertEquals(1, mixed.pendingCategoryCount)
        assertEquals(3, mixed.itemsForPlanner.size) // 未勾选行保留给冲减映射

        val noneSelected = ExternalBillSelectionPolicy.prepare(listOf(row(1L, 0L, selected = false)))
        assertFalse(noneSelected.hasImportableSelected)
    }

    @Test
    fun explicitTimePrecision_survivesLocalConversationAndFormatRoundTrip() {
        val today = "2026-12-19"
        val result = LocalConversation.handle(
            text = "2026-12-18 10:30 打车 25元",
            categories = emptyList(),
            ledgers = emptyList(),
            people = emptyList(),
            platforms = emptyList(),
            accounts = emptyList(),
            today = today,
            zoneId = "Asia/Shanghai"
        )
        val draft = result.drafts.singleOrNull() ?: result.updatedDraft
        assertNotNull(draft)
        assertEquals("2026-12-18", draft!!.occurredDate)
        assertEquals("10:30", draft.occurredTime)

        val expected = java.time.LocalDateTime.of(2026, 12, 18, 10, 30)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, FormatUtils.parseIsoDateTime("2026-12-18", "10:30"))
        val withSeconds = FormatUtils.parseIsoDateTime("2026-12-18", "10:30:45")
        assertEquals(
            java.time.LocalDateTime.of(2026, 12, 18, 10, 30, 45)
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            withSeconds
        )
    }

    @Test
    fun memoryGroupItems_summarizeWithReadableNamesAndRespectSwitches() {
        val zone = ZoneId.of("Asia/Shanghai")
        val ledgerId = 7L
        val merchantKey = MemoryEngine.normalizeKey("老王面馆")!!
        val dates = listOf("2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13")
        val evidence = dates.mapIndexed { idx, d ->
            EvidenceRecord(
                transactionStableId = "s$idx",
                field = MemoryField.CATEGORY,
                ledgerId = ledgerId,
                direction = "EXPENSE",
                merchantKey = merchantKey,
                targetValue = 20L,
                confirmedAtMillis = LocalDate.parse(d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                localDate = LocalDate.parse(d),
                origin = EvidenceOrigin.USER_ACTIVE
            )
        }
        val lookup = MemoryNameLookup(
            categories = mapOf(20L to "餐饮美食"),
            ledgers = mapOf(ledgerId to "日常账本")
        )
        val now = LocalDate.parse("2026-12-20").atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val items = buildMemoryGroupItems(
            evidence = evidence,
            settings = MemorySettings(),
            nowMillis = now,
            zone = zone,
            lookup = lookup
        )
        assertEquals(1, items.size)
        val item = items.single()
        assertEquals(MemoryField.CATEGORY, item.groupKey.field)
        assertEquals("分类", item.fieldLabel)
        assertEquals("餐饮美食", item.targetName)
        assertEquals("餐饮美食", item.prefillName)
        assertEquals(PreferenceStatus.PREFILL, item.status)
        assertEquals(4, item.evidenceCount)
        assertTrue(item.scopeLabel.contains("日常账本"))
        assertTrue(item.scopeLabel.contains("支出"))
        assertTrue(item.scopeLabel.contains("老王面馆"))
        assertTrue(item.reason.contains("4"))

        // 关闭“启用本地偏好”后不读取/展示任何偏好依据。
        assertTrue(
            buildMemoryGroupItems(
                evidence = evidence,
                settings = MemorySettings(preferencesEnabled = false),
                nowMillis = now,
                zone = zone,
                lookup = lookup
            ).isEmpty()
        )
        // 关闭分类学习后该字段不参与展示。
        assertTrue(
            buildMemoryGroupItems(
                evidence = evidence,
                settings = MemorySettings(categoryLearningEnabled = false),
                nowMillis = now,
                zone = zone,
                lookup = lookup
            ).isEmpty()
        )
        // 归档目标无效：不得继续当作自动预填。
        val invalidTarget = buildMemoryGroupItems(
            evidence = evidence,
            settings = MemorySettings(),
            nowMillis = now,
            zone = zone,
            lookup = lookup,
            isValid = { _, _ -> false }
        )
        assertNull(invalidTarget.single().prefillName)
        assertTrue(invalidTarget.single().status != PreferenceStatus.PREFILL)
    }
}

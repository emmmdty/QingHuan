package com.tuanji.bookkeeping

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventItemDraft
import com.tuanji.bookkeeping.domain.EventParticipantDraft
import com.tuanji.bookkeeping.domain.EventPaymentDraft
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.time.ZoneId

/** 任务 3–6 数据层回归：全部在独立内存库运行，不触碰模拟器已有数据。 */
@RunWith(AndroidJUnit4::class)
class A18FollowupFeaturesInstrumentedTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun runWithRepo(block: suspend (TuanJiDatabase, BookkeepingRepository) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = BookkeepingRepository(context, db)
        try {
            runBlocking {
                repo.ensureSeeded()
                block(db, repo)
            }
        } finally {
            db.close()
        }
    }

    private suspend fun seedTransaction(
        db: TuanJiDatabase,
        repo: BookkeepingRepository,
        category: CategoryEntity,
        occurredAtMillis: Long,
        amountCents: Long,
        merchant: String = "测试商户"
    ): Long {
        val ledgerId = db.ledgerDao().getActiveLedgers().first().id
        return repo.saveDraft(
            TransactionDraft(
                draftId = DraftId.random(),
                source = DraftSource.MANUAL,
                status = DraftStatus.CONFIRMED,
                occurredAt = DraftTime.fromEpochMillis(occurredAtMillis, TimePrecision.MINUTE, zone.id),
                amountCents = FieldEvidence(amountCents, EvidenceSource.USER_EXPLICIT),
                rootType = FieldEvidence(DraftRootType.EXPENSE, EvidenceSource.USER_EXPLICIT),
                category = FieldEvidence(CategoryAssignment.Resolved(category.id), EvidenceSource.USER_EXPLICIT),
                ledgerIds = FieldEvidence(listOf(ledgerId), EvidenceSource.USER_EXPLICIT),
                merchant = FieldEvidence(merchant, EvidenceSource.USER_EXPLICIT)
            )
        )
    }

    @Test
    fun seedBackfill_insertsMissingBuiltinsWithoutTouchingCustomOrArchived() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = BookkeepingRepository(context, db)
        try {
            runBlocking {
                val customId = db.categoryDao().insert(
                    CategoryEntity(rootType = RootType.EXPENSE, name = "我的自定义分类", iconKey = "x", colorHex = 1L, sortOrder = 0)
                )
                val archivedParentId = db.categoryDao().insert(
                    CategoryEntity(
                        rootType = RootType.EXPENSE,
                        parentId = null,
                        name = "餐饮美食",
                        iconKey = "food_rice",
                        colorHex = 1L,
                        sortOrder = 1,
                        isArchived = true
                    )
                )
                repo.ensureSeeded()
                val all = db.categoryDao().getAllCategories()
                assertEquals(1, all.count { it.name == "餐饮美食" && it.parentId == null })
                assertTrue(all.first { it.id == archivedParentId }.isArchived)
                assertTrue(all.none { it.parentId == archivedParentId })
                assertTrue(all.any { it.id == customId && it.name == "我的自定义分类" })
                // 其它缺失内置分组已补齐，待分类固定 ID 存在
                assertTrue(all.any { it.rootType == RootType.EXPENSE && it.name == "保险保障" && !it.isArchived })
                assertTrue(all.any { it.rootType == RootType.INCOME && it.name == "职业收入" && !it.isArchived })
                assertTrue(all.any { it.id == PendingCategories.idFor(RootType.EXPENSE) })
                // 首启默认仅本地模式：不自动激活任何内置 AI 服务商
                assertNull(repo.getActiveAiProvider())
                val countAfterFirst = all.size
                repo.ensureSeeded()
                assertEquals(countAfterFirst, db.categoryDao().getAllCategories().size)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun encryptedBackup_handlesWrongPasswordTruncationAndMissingAttachment() {
        runWithRepo { db, repo ->
            val cat = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXPENSE && it.parentId != null && it.id > 0 }
            val txId = seedTransaction(db, repo, cat, at(2026, 12, 1), 2_500L)
            assertEquals(1, repo.countActiveTransactions())
            val encrypted = repo.exportEncryptedBackupJson("secret123")
            assertTrue(encrypted.startsWith("TJBACKUP1"))
            assertFalse(encrypted.contains("测试商户"))

            val wrong = runCatching { repo.importBackupJson(encrypted, "wrong999") }
            assertTrue(wrong.isFailure)
            assertTrue(wrong.exceptionOrNull()?.message.orEmpty().contains("密码错误"))
            assertEquals(1, repo.countActiveTransactions())

            val truncated = encrypted.lines().filterNot { it.startsWith("data=") }.joinToString("\n")
            val incomplete = runCatching { repo.importBackupJson(truncated, "secret123") }
            assertTrue(incomplete.isFailure)
            assertEquals(1, repo.countActiveTransactions())

            // 内存库直接清空，避免向真实设备的 files 目录写自动快照
            db.clearAllTables()
            db.categoryDao().insertAll(PendingCategories.entities())
            assertEquals(0, repo.countActiveTransactions())
            val restored = repo.importBackupJson(encrypted, "secret123")
            assertEquals(1, restored.transactionCount)
            assertEquals(txId, db.transactionDao().getAllActiveEntities().single().id)
            assertEquals("测试商户", db.transactionDao().getById(txId)!!.merchant)

            // 附件文件缺失时导出必须明确失败，不生成不完整备份
            db.transactionDao().insertAttachments(
                listOf(TransactionAttachmentEntity(transactionId = txId, localPath = "/missing/receipt_missing.jpg"))
            )
            val missing = runCatching { repo.exportBackupJson() }
            assertTrue(missing.isFailure)
            assertTrue(missing.exceptionOrNull()?.message.orEmpty().contains("附件文件缺失"))
            val missingEncrypted = runCatching { repo.exportEncryptedBackupJson("secret123") }
            assertTrue(missingEncrypted.isFailure)
        }
    }

    @Test
    fun memoryPrefill_appliesRulesAndAliasToAiDraftAndCsvPreview() {
        runWithRepo { db, repo ->
            val cat = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXPENSE && it.parentId != null && it.id > 0 }
            val ledger = db.ledgerDao().getActiveLedgers().first()
            repo.saveMemoryAlias(
                AliasEntry(
                    ledgerId = ledger.id,
                    alias = "星吧克",
                    aliasKey = "星吧克",
                    targetMerchant = "星巴克",
                    targetMerchantKey = "星巴克",
                    enabled = true
                )
            )
            repo.saveMemoryRule(
                PreferenceRule(
                    ledgerId = ledger.id,
                    direction = "EXPENSE",
                    merchantKey = "星巴克",
                    field = MemoryField.CATEGORY,
                    targetValue = cat.id,
                    enabled = true
                )
            )
            val aiDrafts = repo.prefillAiDraftsWithMemory(
                listOf(
                    AiTransactionDraft(
                        draftId = "ai-prefill-1",
                        rootType = RootType.EXPENSE,
                        amountYuan = 28.0,
                        categoryName = "待分类",
                        ledgerNames = listOf(ledger.name),
                        merchant = "星吧克"
                    )
                )
            )
            val ai = aiDrafts.single()
            assertEquals("星巴克", ai.merchant)
            assertEquals(cat.name, ai.categoryName)

            val preview = ImportedBillPreview(
                occurredAtMillis = at(2026, 12, 2),
                rootType = RootType.EXPENSE,
                amountCents = 2_800L,
                categoryId = 0L,
                categoryName = "待分类",
                merchant = "星吧克",
                note = "",
                paymentAccountId = null,
                paymentAccountName = null,
                platformId = null,
                fingerprint = "before",
                ledgerNames = listOf(ledger.name)
            )
            val prefilled = repo.prefillCsvPreviewsWithMemory(listOf(preview)).single()
            assertEquals("星巴克", prefilled.merchant)
            assertEquals(cat.id, prefilled.categoryId)
            assertEquals(cat.name, prefilled.categoryName)
            assertNotEquals("before", prefilled.fingerprint)
            assertEquals(2_800L, prefilled.amountCents)
        }
    }

    @Test
    fun eventFeatures_incomeItemsCustomPaidMergedPaymentsPersonAndWaiveDelete() {
        runWithRepo { db, repo ->
            val expenseCat = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXPENSE && it.parentId != null && it.id > 0 }
            val incomeCat = db.categoryDao().getAllCategories().first { it.rootType == RootType.INCOME && it.parentId != null && it.id > 0 }
            val ledger = db.ledgerDao().getActiveLedgers().first().id
            val account = db.paymentAccountDao().getAllAccounts().first().id
            val person = db.personDao().getAllPeople().first { !it.isArchived && it.parentId != null }

            val draft = EventDraft(
                sourceDraftId = "evt-followup-1",
                title = "收入与自定义实付",
                occurredAtMillis = at(2026, 12, 3),
                ledgerIds = listOf(ledger),
                participants = listOf(
                    EventParticipantDraft("我", isSelf = true),
                    EventParticipantDraft(person.name, personId = person.id)
                ),
                items = listOf(
                    EventItemDraft(
                        categoryId = expenseCat.id,
                        title = "聚餐",
                        totalCents = 20_000L,
                        payerIndex = 0,
                        shares = listOf(10_000L, 10_000L),
                        rootType = RootType.EXPENSE,
                        paidCents = 15_000L
                    ),
                    EventItemDraft(
                        categoryId = incomeCat.id,
                        title = "代收红包",
                        totalCents = 5_000L,
                        payerIndex = 0,
                        shares = listOf(2_500L, 2_500L),
                        rootType = RootType.INCOME
                    )
                ),
                selfPaymentAccountId = account
            )
            val saveResult = repo.saveEvent(draft)
            val details = db.eventDao().getWithDetailsById(saveResult.eventId)!!
            assertEquals(person.id, details.orderedParticipants.first { !it.isSelf }.personId)
            assertEquals(setOf(RootType.EXPENSE, RootType.INCOME), details.orderedItems.map { it.rootType }.toSet())
            val activeTxs = db.transactionDao().getAllByEvent(saveResult.eventId).filter { it.deletedAtMillis == null }
            assertEquals(1, activeTxs.count { it.rootType == RootType.EXPENSE && it.eventItemId != null })
            assertEquals(1, activeTxs.count { it.rootType == RootType.INCOME && it.eventItemId != null })
            // 自定义实付 150 + 收入实付 50 → 本人相关垫付流水共 200
            assertEquals(listOf(15_000L, 5_000L), details.payments.filter { it.kind == com.tuanji.bookkeeping.data.model.EventPaymentKind.ADVANCE }.map { it.amountCents })
            assertEquals(20_000L, activeTxs.filter { it.rootType == RootType.EXCLUDED }.sumOf { it.amountCents })
            val balance = com.tuanji.bookkeeping.domain.EventAccounting
                .computeBalances(db.eventDao().getWithDetailsById(saveResult.eventId)!!).single()
            assertEquals(7_500L, balance.openCents)
            assertTrue(runCatching { repo.deleteEvent(saveResult.eventId) }.isFailure)
            repo.deleteEvent(saveResult.eventId, waiveUnsettled = true)
            assertNotNull(db.eventDao().getEventById(saveResult.eventId)!!.deletedAtMillis)

            // 多笔/合并资金流水：一条合并支付 300 覆盖两个项目，只生成一条 300 的不计收支流水
            val merged = draft.copy(
                sourceDraftId = "evt-followup-merged",
                title = "合并支付",
                participants = listOf(EventParticipantDraft("我", isSelf = true)),
                items = listOf(
                    EventItemDraft(expenseCat.id, "项目A", 20_000L, 0, listOf(20_000L), rootType = RootType.EXPENSE),
                    EventItemDraft(expenseCat.id, "项目B", 10_000L, 0, listOf(10_000L), rootType = RootType.EXPENSE)
                ),
                payments = listOf(
                    EventPaymentDraft(
                        kind = com.tuanji.bookkeeping.data.model.EventPaymentKind.ADVANCE,
                        fromIndex = 0,
                        amountCents = 30_000L,
                        paymentAccountId = account,
                        occurredAtMillis = at(2026, 12, 3),
                        note = "合并支付"
                    )
                )
            )
            val mergedResult = repo.saveEvent(merged)
            val mergedTxs = db.transactionDao().getAllByEvent(mergedResult.eventId).filter { it.deletedAtMillis == null }
            assertEquals(2, mergedTxs.count { it.rootType == RootType.EXPENSE && it.eventItemId != null })
            assertEquals(1, mergedTxs.count { it.rootType == RootType.EXCLUDED })
            assertEquals(30_000L, mergedTxs.first { it.rootType == RootType.EXCLUDED }.amountCents)
            assertEquals(1, db.eventDao().getWithDetailsById(mergedResult.eventId)!!.payments.size)
        }
    }

    @Test
    fun recurringFeatures_customDaysAndVariableAmountConfirmation() {
        runWithRepo { db, repo ->
            val cat = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXPENSE && it.parentId != null && it.id > 0 }
            val ledger = db.ledgerDao().getActiveLedgers().first().id
            val now = at(2026, 12, 20, 10)
            val ruleId = repo.saveRecurringBill(
                RecurringBillEntity(
                    title = "灵活订阅",
                    rootType = RootType.EXPENSE,
                    amountCents = 0L,
                    categoryId = cat.id,
                    merchant = "灵活订阅",
                    ledgerId = ledger,
                    cycle = RecurringCycle.CUSTOM_DAYS,
                    intervalCount = 10,
                    startAtMillis = at(2026, 11, 20, 10),
                    variableAmount = true
                ),
                nowMillis = now
            )
            val occurrences = db.recurringDao().getAllOccurrences().filter { it.ruleId == ruleId }
            assertEquals(4, occurrences.size)
            assertEquals(
                listOf(at(2026, 11, 20, 10), at(2026, 11, 30, 10), at(2026, 12, 10, 10), at(2026, 12, 20, 10)),
                occurrences.map { it.dueAtMillis }.sorted()
            )
            assertTrue(occurrences.all { it.amountCents == 0L && it.status == RecurringOccurrenceStatus.PENDING })
            val target = occurrences.first { it.dueAtMillis == now }
            assertTrue(runCatching { repo.confirmRecurringOccurrence(target.id, now) }.isFailure)
            val txId = repo.confirmRecurringOccurrence(target.id, now, actualAmountCents = 12_345L)
            val tx = db.transactionDao().getById(txId)!!
            assertEquals(12_345L, tx.amountCents)
            assertEquals(RootType.EXPENSE, tx.rootType)
            val confirmed = db.recurringDao().getOccurrence(target.id)!!
            assertEquals(RecurringOccurrenceStatus.CONFIRMED, confirmed.status)
            assertEquals(12_345L, confirmed.amountCents)
            assertTrue(repo.undoRecurringOccurrence(target.id, now + 1_000L))
            val reset = db.recurringDao().getOccurrence(target.id)!!
            assertEquals(RecurringOccurrenceStatus.PENDING, reset.status)
            assertEquals(0L, reset.amountCents)
            assertNotNull(db.transactionDao().getById(txId)!!.deletedAtMillis)
        }
    }
}

package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftOffsetKind
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.DraftWriterStore
import com.tuanji.bookkeeping.data.repository.TransactionDraftWriter
import com.tuanji.bookkeeping.domain.toDirectionOrNull
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryFacts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 唯一写入器 [TransactionDraftWriter] 不变量回归测试：
 * - 禁止对活动子账单创建普通退款/报销冲减
 * - 编辑已有冲减单时强制锁定原支出继承维度（categoryId / merchant / platformId / personId / ledgerIds）
 * - 允许编辑已有冲减单的金额（仍受可冲减余额约束）、发生时间、支付账户与备注
 * - 更新原支出时内部同步冲减单维度不受冲减单草稿锁定拦截
 */
class TransactionDraftWriterTest {

    private val ledgerDaily = LedgerEntity(1L, "日常账本", "book", 0xFF4F8A7BL, isDefault = true)
    private val ledgerTravel = LedgerEntity(2L, "旅行账本", "book", 0xFF1E88E5L, isDefault = false)

    private class InMemoryDraftWriterStore(
        private val ledgers: Map<Long, LedgerEntity>
    ) : DraftWriterStore {
        private var nextId = 100L
        val transactions = linkedMapOf<Long, TransactionEntity>()
        val ledgerRefs = linkedMapOf<Long, MutableList<Long>>()
        val attachments = linkedMapOf<Long, List<TransactionAttachmentEntity>>()
        val accountIds = mutableSetOf(10L, 11L)

        fun seed(tx: TransactionEntity, ledgers: List<Long> = listOf(1L)): TransactionEntity {
            val id = if (tx.id == 0L) nextId++ else tx.id
            val saved = tx.copy(id = id)
            transactions[id] = saved
            ledgerRefs[id] = ledgers.toMutableList()
            return saved
        }

        override suspend fun <T> inTransaction(block: suspend () -> T): T = block()

        override suspend fun getBySourceDraftId(sourceDraftId: String): TransactionEntity? =
            transactions.values.firstOrNull { it.sourceDraftId == sourceDraftId }

        override suspend fun getAllAccountIds(): Set<Long> = accountIds.toSet()

        override suspend fun getById(id: Long): TransactionEntity? = transactions[id]

        override suspend fun getWithDetailsById(id: Long): TransactionWithDetails? {
            val tx = transactions[id] ?: return null
            val txLedgers = ledgerRefs[id].orEmpty().mapNotNull { ledgers[it] }
            return TransactionWithDetails(
                transaction = tx,
                ledgers = txLedgers,
                attachments = attachments[id].orEmpty()
            )
        }

        override suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionEntity> =
            transactions.values.filter { it.offsetTargetId == targetId && it.deletedAtMillis == null }

        override suspend fun getAttachmentsForTransaction(txId: Long): List<TransactionAttachmentEntity> =
            attachments[txId].orEmpty()

        override suspend fun insertTransaction(tx: TransactionEntity): Long {
            val id = if (tx.id == 0L) nextId++ else tx.id
            transactions[id] = tx.copy(id = id)
            return id
        }

        override suspend fun updateTransaction(tx: TransactionEntity) {
            transactions[tx.id] = tx
        }

        override suspend fun clearLedgerRefs(txId: Long) {
            ledgerRefs[txId] = mutableListOf()
        }

        override suspend fun insertLedgerRefs(refs: List<TransactionLedgerCrossRef>) {
            refs.forEach { ref ->
                ledgerRefs.getOrPut(ref.transactionId) { mutableListOf() }.add(ref.ledgerId)
            }
        }

        override suspend fun clearAttachments(txId: Long) {
            attachments.remove(txId)
        }

        override suspend fun insertAttachments(attachments: List<TransactionAttachmentEntity>) {
            if (attachments.isEmpty()) return
            this.attachments[attachments.first().transactionId] = attachments
        }

        override suspend fun removeMemoryEvidenceForTransaction(stableId: String) = Unit

        override suspend fun applyMemoryMutationInTransaction(
            previous: MemoryFacts?,
            current: MemoryFacts,
            options: LearningOptions
        ) = Unit
    }

    private fun newWriter(): Pair<InMemoryDraftWriterStore, TransactionDraftWriter> {
        val store = InMemoryDraftWriterStore(mapOf(ledgerDaily.id to ledgerDaily, ledgerTravel.id to ledgerTravel))
        val writer = TransactionDraftWriter(store = store, attachmentCleaner = {})
        return store to writer
    }

    private fun buildDraft(
        draftId: String = "d-1",
        existingId: Long? = null,
        stableId: String? = null,
        rootType: DraftRootType = DraftRootType.EXPENSE,
        amountCents: Long = 3_000L,
        categoryId: Long = 1L,
        occurredAtMillis: Long = 1_767_000_000_000L,
        merchant: String = "星巴克",
        platformId: Long? = 20L,
        paymentAccountId: Long? = 10L,
        personId: Long? = 30L,
        ledgerIds: List<Long> = listOf(1L),
        note: String = "",
        offsetTargetId: Long? = null,
        offsetKind: DraftOffsetKind? = null
    ): TransactionDraft = TransactionDraft(
        draftId = DraftId(draftId),
        source = DraftSource.MANUAL,
        status = DraftStatus.CONFIRMED,
        occurredAt = DraftTime.fromEpochMillis(occurredAtMillis, TimePrecision.MINUTE, "Asia/Shanghai"),
        amountCents = FieldEvidence(amountCents, EvidenceSource.USER_EXPLICIT),
        rootType = FieldEvidence(rootType, EvidenceSource.USER_EXPLICIT),
        direction = FieldEvidence(rootType.toDirectionOrNull(), EvidenceSource.USER_EXPLICIT),
        category = FieldEvidence(CategoryAssignment.Resolved(categoryId), EvidenceSource.USER_EXPLICIT),
        ledgerIds = FieldEvidence(ledgerIds, EvidenceSource.USER_EXPLICIT),
        merchant = FieldEvidence(merchant, EvidenceSource.USER_EXPLICIT),
        platformId = FieldEvidence(platformId, EvidenceSource.USER_EXPLICIT),
        paymentAccountId = FieldEvidence(paymentAccountId, EvidenceSource.USER_EXPLICIT),
        personId = FieldEvidence(personId, EvidenceSource.USER_EXPLICIT),
        note = note,
        offsetTargetId = offsetTargetId,
        offsetKind = offsetKind,
        existingTransactionId = existingId,
        stableId = stableId
    )

    @Test
    fun creatingOffsetAgainstEventChildIsRejected() {
        val (store, writer) = newWriter()
        val eventChild = store.seed(
            TransactionEntity(
                id = 50L,
                rootType = RootType.EXPENSE,
                amountCents = 10_000L,
                categoryId = 1L,
                occurredAtMillis = 1_767_000_000_000L,
                merchant = "周末聚餐",
                eventId = 99L,
                stableId = "evt-child-1"
            )
        )

        val err = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    draft = buildDraft(
                        draftId = "d-offset-event",
                        amountCents = 2_000L,
                        merchant = "周末聚餐",
                        offsetTargetId = eventChild.id,
                        offsetKind = DraftOffsetKind.REFUND
                    ),
                    learning = null
                )
            }
        }
        assertTrue(err.message.orEmpty().contains("普通支出"))
        assertEquals(1, store.transactions.size)
    }

    @Test
    fun editingExistingOffsetLocksAllInheritedDimensionsButAllowsSafeFields() = runBlocking {
        val (store, writer) = newWriter()
        val parent = store.seed(
            TransactionEntity(
                id = 10L,
                rootType = RootType.EXPENSE,
                amountCents = 10_000L,
                categoryId = 1L,
                occurredAtMillis = 1_766_900_000_000L,
                merchant = "星巴克",
                platformId = 20L,
                paymentAccountId = 10L,
                personId = 30L,
                stableId = "parent-1"
            ),
            ledgers = listOf(1L)
        )
        val offset = store.seed(
            TransactionEntity(
                id = 11L,
                rootType = RootType.EXPENSE,
                amountCents = 3_000L,
                categoryId = 1L,
                occurredAtMillis = 1_767_000_000_000L,
                merchant = "星巴克",
                platformId = 20L,
                paymentAccountId = 10L,
                personId = 30L,
                note = "原备注",
                offsetTargetId = parent.id,
                offsetKind = OffsetKind.REFUND,
                stableId = "offset-1"
            ),
            ledgers = listOf(1L)
        )

        fun baseOffsetEditDraft() = buildDraft(
            draftId = "d-edit-offset",
            existingId = offset.id,
            stableId = offset.stableId,
            amountCents = 3_000L,
            categoryId = 1L,
            occurredAtMillis = 1_767_000_000_000L,
            merchant = "星巴克",
            platformId = 20L,
            paymentAccountId = 10L,
            personId = 30L,
            ledgerIds = listOf(1L),
            note = "原备注",
            offsetTargetId = parent.id,
            offsetKind = DraftOffsetKind.REFUND
        )

        // 1. 尝试修改 5 个继承维度均应被拦截
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    baseOffsetEditDraft().copy(category = FieldEvidence(CategoryAssignment.Resolved(2L), EvidenceSource.USER_EXPLICIT)),
                    learning = null
                )
            }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    baseOffsetEditDraft().copy(merchant = FieldEvidence("瑞幸", EvidenceSource.USER_EXPLICIT)),
                    learning = null
                )
            }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    baseOffsetEditDraft().copy(platformId = FieldEvidence(21L, EvidenceSource.USER_EXPLICIT)),
                    learning = null
                )
            }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    baseOffsetEditDraft().copy(personId = FieldEvidence(31L, EvidenceSource.USER_EXPLICIT)),
                    learning = null
                )
            }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    baseOffsetEditDraft().copy(ledgerIds = FieldEvidence(listOf(2L), EvidenceSource.USER_EXPLICIT)),
                    learning = null
                )
            }
        }

        // 2. 超过可冲减余额依然拦截
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    baseOffsetEditDraft().copy(amountCents = FieldEvidence(10_001L, EvidenceSource.USER_EXPLICIT)),
                    learning = null
                )
            }
        }

        // 3. 允许修改金额（不超余额）、发生时间、支付账户与备注
        val updatedTime = 1_767_100_000_000L
        writer.persistInTransaction(
            baseOffsetEditDraft().copy(
                amountCents = FieldEvidence(4_500L, EvidenceSource.USER_EXPLICIT),
                occurredAt = DraftTime.fromEpochMillis(updatedTime, TimePrecision.MINUTE, "Asia/Shanghai"),
                paymentAccountId = FieldEvidence(11L, EvidenceSource.USER_EXPLICIT),
                note = "更新后的退款备注"
            ),
            learning = null
        )
        val savedOffset = store.transactions[offset.id]!!
        assertEquals(4_500L, savedOffset.amountCents)
        assertEquals(updatedTime, savedOffset.occurredAtMillis)
        assertEquals(11L, savedOffset.paymentAccountId)
        assertEquals("更新后的退款备注", savedOffset.note)
        assertEquals(1L, savedOffset.categoryId)
        assertEquals("星巴克", savedOffset.merchant)
        assertEquals(20L, savedOffset.platformId)
        assertEquals(30L, savedOffset.personId)
        assertEquals(listOf(1L), store.ledgerRefs[offset.id])
    }

    @Test
    fun updatingOriginalExpenseStillSyncsDimensionsToLinkedOffsets() = runBlocking {
        val (store, writer) = newWriter()
        val parent = store.seed(
            TransactionEntity(
                id = 20L,
                rootType = RootType.EXPENSE,
                amountCents = 8_000L,
                categoryId = 1L,
                occurredAtMillis = 1_766_900_000_000L,
                merchant = "旧商户",
                platformId = 20L,
                paymentAccountId = 10L,
                personId = 30L,
                stableId = "parent-sync"
            ),
            ledgers = listOf(1L)
        )
        val offset = store.seed(
            TransactionEntity(
                id = 21L,
                rootType = RootType.EXPENSE,
                amountCents = 2_000L,
                categoryId = 1L,
                occurredAtMillis = 1_767_000_000_000L,
                merchant = "旧商户",
                platformId = 20L,
                paymentAccountId = 10L,
                personId = 30L,
                offsetTargetId = parent.id,
                offsetKind = OffsetKind.REFUND,
                stableId = "offset-sync"
            ),
            ledgers = listOf(1L)
        )

        writer.persistInTransaction(
            draft = buildDraft(
                draftId = "d-update-parent",
                existingId = parent.id,
                stableId = parent.stableId,
                amountCents = 8_000L,
                categoryId = 2L,
                merchant = "新商户",
                platformId = 25L,
                personId = 35L,
                ledgerIds = listOf(2L)
            ),
            learning = null
        )

        val syncedOffset = store.transactions[offset.id]!!
        assertEquals(2L, syncedOffset.categoryId)
        assertEquals("新商户", syncedOffset.merchant)
        assertEquals(25L, syncedOffset.platformId)
        assertEquals(35L, syncedOffset.personId)
        assertEquals(listOf(2L), store.ledgerRefs[offset.id])
    }

    @Test
    fun editingExistingTransactionLocksOffsetBindingAndOffsetKind() {
        val (store, writer) = newWriter()
        val parentA = store.seed(
            TransactionEntity(
                id = 30L,
                rootType = RootType.EXPENSE,
                amountCents = 10_000L,
                categoryId = 1L,
                occurredAtMillis = 1_766_900_000_000L,
                merchant = "商户A",
                stableId = "parent-a"
            ),
            ledgers = listOf(1L)
        )
        val parentB = store.seed(
            TransactionEntity(
                id = 31L,
                rootType = RootType.EXPENSE,
                amountCents = 10_000L,
                categoryId = 1L,
                occurredAtMillis = 1_766_900_000_000L,
                merchant = "商户A",
                stableId = "parent-b"
            ),
            ledgers = listOf(1L)
        )
        val offset = store.seed(
            TransactionEntity(
                id = 32L,
                rootType = RootType.EXPENSE,
                amountCents = 2_000L,
                categoryId = 1L,
                occurredAtMillis = 1_767_000_000_000L,
                merchant = "商户A",
                offsetTargetId = parentA.id,
                offsetKind = OffsetKind.REFUND,
                stableId = "offset-lock"
            ),
            ledgers = listOf(1L)
        )

        // 1. 冲减单不能改绑到另一笔原支出
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    draft = buildDraft(
                        draftId = "d-rebind",
                        existingId = offset.id,
                        stableId = offset.stableId,
                        amountCents = 2_000L,
                        categoryId = 1L,
                        merchant = "商户A",
                        platformId = null,
                        personId = null,
                        ledgerIds = listOf(1L),
                        offsetTargetId = parentB.id,
                        offsetKind = DraftOffsetKind.REFUND
                    ),
                    learning = null
                )
            }
        }

        // 2. 冲减单不能修改 offsetKind（REFUND -> REIMBURSEMENT）
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    draft = buildDraft(
                        draftId = "d-rekind",
                        existingId = offset.id,
                        stableId = offset.stableId,
                        amountCents = 2_000L,
                        categoryId = 1L,
                        merchant = "商户A",
                        platformId = null,
                        personId = null,
                        ledgerIds = listOf(1L),
                        offsetTargetId = parentA.id,
                        offsetKind = DraftOffsetKind.REIMBURSEMENT
                    ),
                    learning = null
                )
            }
        }

        // 3. 冲减单不能转为普通支出
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    draft = buildDraft(
                        draftId = "d-unoffset",
                        existingId = offset.id,
                        stableId = offset.stableId,
                        amountCents = 2_000L,
                        categoryId = 1L,
                        merchant = "商户A",
                        platformId = null,
                        personId = null,
                        ledgerIds = listOf(1L),
                        offsetTargetId = null,
                        offsetKind = null
                    ),
                    learning = null
                )
            }
        }

        // 4. 普通支出不能直接转为冲减单
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writer.persistInTransaction(
                    draft = buildDraft(
                        draftId = "d-to-offset",
                        existingId = parentB.id,
                        stableId = parentB.stableId,
                        amountCents = 2_000L,
                        categoryId = 1L,
                        merchant = "商户A",
                        platformId = null,
                        personId = null,
                        ledgerIds = listOf(1L),
                        offsetTargetId = parentA.id,
                        offsetKind = DraftOffsetKind.REFUND
                    ),
                    learning = null
                )
            }
        }
    }
}

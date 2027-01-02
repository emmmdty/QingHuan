package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.repository.MemoryCommandGateway
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.DraftConfirmationRules
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.core.model.TransactionUid
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotEntryEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemShareEntity
import com.tuanji.bookkeeping.data.local.entity.EventParticipantEntity
import com.tuanji.bookkeeping.data.local.entity.EventPaymentEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.HarnessOperationEntity
import com.tuanji.bookkeeping.data.local.entity.HarnessQuerySnapshotEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.LedgerHarnessGateway
import com.tuanji.bookkeeping.data.repository.LocalLedgerHarnessExecutor
import com.tuanji.bookkeeping.data.repository.ProjectCapabilityPort
import com.tuanji.bookkeeping.data.security.SafetySnapshotInfo
import com.tuanji.bookkeeping.domain.AssetToolAction
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BulkEditCommand
import com.tuanji.bookkeeping.domain.BulkTarget
import com.tuanji.bookkeeping.domain.CatalogToolAction
import com.tuanji.bookkeeping.domain.CatalogToolKind
import com.tuanji.bookkeeping.domain.CreateCheckpointCommand
import com.tuanji.bookkeeping.domain.CreateTransactionCommand
import com.tuanji.bookkeeping.domain.DeleteToTrashCommand
import com.tuanji.bookkeeping.domain.DraftSnapshotEntry
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventToolAction
import com.tuanji.bookkeeping.domain.FieldUpdate
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerQueryFilter
import com.tuanji.bookkeeping.domain.LedgerQueryMode
import com.tuanji.bookkeeping.domain.LedgerQueryPayload
import com.tuanji.bookkeeping.domain.LedgerRootKind
import com.tuanji.bookkeeping.domain.LedgerSelfCheck
import com.tuanji.bookkeeping.domain.LedgerSelfCheckReport
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.ManageAssetCommand
import com.tuanji.bookkeeping.domain.ManageCatalogCommand
import com.tuanji.bookkeeping.domain.ManageEventCommand
import com.tuanji.bookkeeping.domain.ManageMemoryCommand
import com.tuanji.bookkeeping.domain.ManageRecurringCommand
import com.tuanji.bookkeeping.domain.ManageTemplateCommand
import com.tuanji.bookkeeping.domain.PurgeTrashCommand
import com.tuanji.bookkeeping.domain.QueryLedgerCommand
import com.tuanji.bookkeeping.domain.ReconcileCommand
import com.tuanji.bookkeeping.domain.RecurringToolAction
import com.tuanji.bookkeeping.domain.RestoreTransactionCommand
import com.tuanji.bookkeeping.domain.RollbackCheckpointCommand
import com.tuanji.bookkeeping.domain.RowTarget
import com.tuanji.bookkeeping.domain.RunSelfCheckCommand
import com.tuanji.bookkeeping.domain.TemplateToolAction
import com.tuanji.bookkeeping.domain.TransactionCreatePayload
import com.tuanji.bookkeeping.domain.TransactionPatch
import com.tuanji.bookkeeping.domain.UndoConflictPolicy
import com.tuanji.bookkeeping.domain.UndoOperationCommand
import com.tuanji.bookkeeping.domain.toOffsetKind
import com.tuanji.bookkeeping.domain.toRootType
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * H3 本地 Harness 执行器全路径回归测试：
 * - 范围不符（4 笔打车 vs 预期 3 笔）提示澄清且零写入
 * - 3 笔打车单事务批量改分类（含关联冲减单自动联动）
 * - 断线同 operationId 幂等重放 & 误换新 operationId 摘要冲突拦截
 * - 单事务中第 2 笔异常触发完整回滚（0 笔落库、无脏审计、无 undoToken）
 * - 整批撤销、重复撤销拦截、第 2 笔手动编辑后的冲突中止与 SKIP_CONFLICTS 部分撤销
 * - 大范围结果集快照（12 笔星巴克）不搬运全量明细、按快照引用一次批量修改
 * - 本地授权撤销拒绝、活动子单拦截、破坏性清空回收站与检查点回滚二次确认门禁
 */
class LedgerHarnessExecutorTest {

    private val catDining = CategoryEntity(1L, RootType.EXPENSE, null, "餐饮美食", "food", 0xFFFF8A65)
    private val catTransport = CategoryEntity(2L, RootType.EXPENSE, null, "交通出行", "car", 0xFF42A5F5)
    private val catCoffee = CategoryEntity(3L, RootType.EXPENSE, 1L, "奶茶咖啡", "coffee", 0xFF8D6E63)
    private val catIncome = CategoryEntity(4L, RootType.INCOME, null, "工资", "income", 0xFF66BB6A)
    private val catArchived = CategoryEntity(5L, RootType.EXPENSE, null, "旧分类", "old", 0xFF9E9E9E, isArchived = true)
    private val defaultLedger = LedgerEntity(1L, "日常账本", "book", 0xFF4F8A7B, isDefault = true)

    private val activeGrant = LedgerAuthorizationGrant("grant-1", 1_767_000_000_000L)
    private val session = LedgerHarnessSession("session-1", activeGrant)

    internal class FakeHarnessGateway(
        val categories: MutableList<CategoryEntity>,
        val ledgers: MutableList<LedgerEntity>,
        var activeGrant: LedgerAuthorizationGrant?
    ) : LedgerHarnessGateway {
        private var nextTxId = 100L
        var transactions = mutableMapOf<Long, TransactionEntity>()
        var ledgerLinks = mutableMapOf<Long, List<Long>>()
        var attachments = mutableMapOf<Long, List<TransactionAttachmentEntity>>()
        var operations = mutableMapOf<String, HarnessOperationEntity>()
        var snapshots = mutableMapOf<String, HarnessQuerySnapshotEntity>()
        val cleanedAttachments = mutableListOf<String>()
        var persistWriteCalls = 0
        var persistAttempts = 0
        var persistIdempotentHits = 0
        var failOnPersistForStableId: String? = null
        var fullScanCalls = 0
        var activeQueryCalls = 0
        var rangeQueryCalls = 0
        var filteredQueryCalls = 0
        var emulateRoomSqlFilter = false
        var activeTransactionDepth = 0
        var customCapabilityPort: ProjectCapabilityPort? = null

        override val capabilityPort: ProjectCapabilityPort?
            get() = customCapabilityPort

        fun seedTransaction(
            stableId: String,
            amountCents: Long,
            categoryId: Long,
            merchant: String,
            occurredAtMillis: Long,
            note: String = "",
            rootType: RootType = RootType.EXPENSE,
            eventId: Long? = null,
            offsetTargetId: Long? = null,
            offsetKind: OffsetKind? = null,
            deletedAtMillis: Long? = null,
            attachmentPaths: List<String> = emptyList(),
            paymentAccountId: Long? = null,
            platformId: Long? = null,
            personId: Long? = null,
            ledgerIds: List<Long> = listOf(1L)
        ): TransactionEntity {
            val id = nextTxId++
            val tx = TransactionEntity(
                id = id,
                rootType = rootType,
                amountCents = amountCents,
                categoryId = categoryId,
                occurredAtMillis = occurredAtMillis,
                merchant = merchant,
                paymentAccountId = paymentAccountId,
                platformId = platformId,
                personId = personId,
                note = note,
                createdAtMillis = occurredAtMillis,
                deletedAtMillis = deletedAtMillis,
                offsetTargetId = offsetTargetId,
                offsetKind = offsetKind,
                stableId = stableId,
                eventId = eventId
            )
            transactions[id] = tx
            ledgerLinks[id] = ledgerIds
            attachments[id] = attachmentPaths.mapIndexed { idx, p ->
                TransactionAttachmentEntity(id = id * 10 + idx, transactionId = id, localPath = p, sortOrder = idx)
            }
            return tx
        }

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            val txBackup = transactions.toMap()
            val linkBackup = ledgerLinks.mapValues { it.value.toList() }
            val attBackup = attachments.mapValues { it.value.toList() }
            val opBackup = operations.toMap()
            val snapBackup = snapshots.toMap()
            val writesBefore = persistWriteCalls
            val hitsBefore = persistIdempotentHits
            activeTransactionDepth++
            return try {
                block()
            } catch (ex: Throwable) {
                transactions = txBackup.toMutableMap()
                ledgerLinks = linkBackup.toMutableMap()
                attachments = attBackup.toMutableMap()
                operations = opBackup.toMutableMap()
                snapshots = snapBackup.toMutableMap()
                persistWriteCalls = writesBefore
                persistIdempotentHits = hitsBefore
                throw ex
            } finally {
                activeTransactionDepth--
            }
        }

        override suspend fun isGrantActive(grant: LedgerAuthorizationGrant): Boolean =
            activeGrant != null && activeGrant == grant

        override suspend fun findOperation(operationId: String): HarnessOperationEntity? = operations[operationId]

        override suspend fun findOperationByUndoToken(undoToken: String): HarnessOperationEntity? =
            operations.values.firstOrNull { it.undoToken == undoToken }

        override suspend fun insertOperation(entity: HarnessOperationEntity) {
            check(entity.operationId !in operations) { "duplicate operationId" }
            operations[entity.operationId] = entity
        }

        override suspend fun markUndoConsumed(operationId: String, consumedAtMillis: Long) {
            val old = operations[operationId] ?: return
            operations[operationId] = old.copy(undoConsumedAtMillis = consumedAtMillis)
        }

        override suspend fun trimOperations(keepLimit: Int) {
            if (operations.size <= keepLimit) return
            val keep = operations.values.sortedByDescending { it.createdAtMillis }.take(keepLimit).map { it.operationId }.toSet()
            operations.keys.retainAll(keep)
        }

        override suspend fun findSnapshot(snapshotId: String): HarnessQuerySnapshotEntity? = snapshots[snapshotId]

        override suspend fun saveSnapshot(entity: HarnessQuerySnapshotEntity) {
            snapshots[entity.snapshotId] = entity
        }

        override suspend fun trimSnapshots(keepLimit: Int) {
            if (snapshots.size <= keepLimit) return
            val keep = snapshots.values.sortedByDescending { it.createdAtMillis }.take(keepLimit).map { it.snapshotId }.toSet()
            snapshots.keys.retainAll(keep)
        }

        override suspend fun getAllCategories(): List<CategoryEntity> = categories.toList()
        override suspend fun getAllLedgers(): List<LedgerEntity> = ledgers.toList()

        override suspend fun getAllTransactionsIncludingDeleted(): List<TransactionWithDetails> {
            fullScanCalls++
            return transactions.values.map { buildDetails(it) }
        }

        override suspend fun getAllActiveTransactionsWithDetails(): List<TransactionWithDetails> {
            activeQueryCalls++
            return transactions.values
                .filter { it.deletedAtMillis == null }
                .sortedWith(compareByDescending<TransactionEntity> { it.occurredAtMillis }.thenByDescending { it.id })
                .map { buildDetails(it) }
        }

        override suspend fun getTransactionsInRange(
            startMillis: Long,
            endMillis: Long
        ): List<TransactionWithDetails> {
            rangeQueryCalls++
            return transactions.values
                .filter { it.deletedAtMillis == null && it.occurredAtMillis in startMillis..endMillis }
                .sortedWith(compareByDescending<TransactionEntity> { it.occurredAtMillis }.thenByDescending { it.id })
                .map { buildDetails(it) }
        }

        override suspend fun getActiveTransactionsFiltered(
            filter: LedgerQueryFilter
        ): List<TransactionWithDetails> {
            if (!emulateRoomSqlFilter) {
                return super.getActiveTransactionsFiltered(filter)
            }
            filteredQueryCalls++
            val catIds = filter.categoryIds
            if (catIds != null && catIds.isEmpty() && !filter.excludeCategories) {
                return emptyList()
            }
            val start = filter.startMillis ?: Long.MIN_VALUE
            val end = filter.endMillis ?: Long.MAX_VALUE
            val rootName = filter.rootKind?.name
            return transactions.values
                .filter { t ->
                    if (t.deletedAtMillis != null) return@filter false
                    if (t.occurredAtMillis !in start..end) return@filter false
                    if (!filter.includeEventChildren && t.eventId != null) return@filter false
                    if (rootName != null && t.rootType.name != rootName) return@filter false
                    val o = t.offsetTargetId?.let { transactions[it] }
                    val src = if (t.offsetTargetId != null && o != null) o else t
                    if (catIds != null && catIds.isNotEmpty()) {
                        val inSet = src.categoryId in catIds
                        if (inSet == filter.excludeCategories) return@filter false
                    }
                    if (filter.ledgerId != null && filter.ledgerId !in ledgerLinks[src.id].orEmpty()) return@filter false
                    if (filter.paymentAccountId != null && src.paymentAccountId != filter.paymentAccountId) return@filter false
                    if (filter.platformId != null && src.platformId != filter.platformId) return@filter false
                    if (filter.personId != null && src.personId != filter.personId) return@filter false
                    if (filter.minOriginalCents != null && src.amountCents < filter.minOriginalCents!!) return@filter false
                    if (filter.maxOriginalCents != null && src.amountCents > filter.maxOriginalCents!!) return@filter false
                    true
                }
                .sortedWith(compareByDescending<TransactionEntity> { it.occurredAtMillis }.thenByDescending { it.id })
                .map { buildDetails(it) }
        }

        override suspend fun getTransactionWithDetailsByStableId(stableId: String): TransactionWithDetails? =
            transactions.values.firstOrNull { it.stableId == stableId }?.let { buildDetails(it) }

        override suspend fun getTransactionWithDetailsById(id: Long): TransactionWithDetails? =
            transactions[id]?.let { buildDetails(it) }

        override suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionWithDetails> =
            transactions.values
                .filter { it.offsetTargetId == targetId && it.deletedAtMillis == null }
                .map { buildDetails(it) }

        override suspend fun persistDraftInTransaction(draft: TransactionDraft, nowMillis: Long): Long {
            val check = DraftConfirmationRules.checkForWrite(draft)
            require(check.canConfirm) { check.reasons.joinToString("；") }
            persistAttempts++
            if (draft.existingTransactionId == null && !draft.sourceDraftId.isNullOrBlank()) {
                transactions.values.firstOrNull { it.sourceDraftId == draft.sourceDraftId }?.let {
                    persistIdempotentHits++
                    return it.id
                }
            }
            if (draft.stableId != null && draft.stableId == failOnPersistForStableId) {
                throw IllegalStateException("模拟 SQLite 写入失败：${draft.stableId}")
            }
            persistWriteCalls++
            val root = requireNotNull(draft.effectiveRootType).toRootType()
            val catId = when (val c = draft.category.value) {
                is CategoryAssignment.Resolved -> c.categoryId
                is CategoryAssignment.Pending -> PendingCategories.idFor(c.rootType.toRootType())
                null -> error("缺少分类")
            }
            val id = draft.existingTransactionId ?: nextTxId++
            val existing = transactions[id]
            val stableId = draft.stableId?.takeIf { it.isNotBlank() }
                ?: existing?.stableId?.takeIf { it.isNotBlank() }
                ?: TransactionUid.fromDraft(draft.draftId).value
            val entity = TransactionEntity(
                id = id,
                rootType = root,
                amountCents = requireNotNull(draft.amountCents.value),
                categoryId = catId,
                occurredAtMillis = draft.occurredAt.resolvedEpochMillis(),
                merchant = draft.merchant.value.orEmpty(),
                platformId = draft.platformId.value,
                paymentAccountId = draft.paymentAccountId.value,
                personId = draft.personId.value,
                note = draft.note,
                mood = draft.mood,
                amortizationItemId = draft.amortizationItemId,
                createdByAi = draft.createdByAi,
                createdAtMillis = draft.createdAtMillis.takeIf { it > 0L } ?: nowMillis,
                deletedAtMillis = existing?.deletedAtMillis,
                offsetTargetId = draft.offsetTargetId,
                offsetKind = draft.offsetKind?.toOffsetKind(),
                stableId = stableId,
                sourceDraftId = draft.sourceDraftId ?: existing?.sourceDraftId,
                transferAccountId = draft.transferAccountId
            ).let { it.copy(dedupFingerprint = BillFingerprint.compute(it)) }
            transactions[id] = entity
            val nextLedgers = draft.ledgerIds.value.orEmpty().distinct()
            ledgerLinks[id] = nextLedgers
            attachments[id] = draft.attachmentPaths.mapIndexed { idx, p ->
                TransactionAttachmentEntity(id = id * 10 + idx, transactionId = id, localPath = p, sortOrder = idx)
            }
            // 复用 TransactionDraftWriter 同步关联冲减单维度语义
            if (entity.offsetTargetId == null && entity.rootType == RootType.EXPENSE && existing != null) {
                transactions.values
                    .filter { it.offsetTargetId == id && it.deletedAtMillis == null }
                    .forEach { off ->
                        val updatedOff = off.copy(
                            categoryId = entity.categoryId,
                            platformId = entity.platformId,
                            personId = entity.personId,
                            merchant = entity.merchant
                        ).let { it.copy(dedupFingerprint = BillFingerprint.compute(it)) }
                        transactions[off.id] = updatedOff
                        ledgerLinks[off.id] = nextLedgers
                    }
            }
            return id
        }

        override suspend fun softDeleteInTransaction(txId: Long, stableId: String, deletedAtMillis: Long) {
            val tx = transactions[txId] ?: throw IllegalStateException("账单不存在")
            if (tx.eventId != null) throw IllegalStateException("活动账单不能单独删除")
            val activeOffsets = transactions.values.count { it.offsetTargetId == txId && it.deletedAtMillis == null }
            if (activeOffsets > 0) throw IllegalStateException("存在冲减记录，请先删除冲减")
            transactions[txId] = tx.copy(deletedAtMillis = deletedAtMillis)
        }

        override suspend fun restoreInTransaction(txId: Long) {
            val tx = transactions[txId] ?: throw IllegalStateException("账单不存在")
            if (tx.eventId != null) throw IllegalStateException("活动账单不能单独恢复")
            transactions[txId] = tx.copy(deletedAtMillis = null)
        }

        override suspend fun purgeTrashInTransaction(
            stableIds: List<String>,
            purgeAll: Boolean
        ): Pair<Int, List<String>> {
            val targets = if (purgeAll) {
                transactions.values.filter { it.deletedAtMillis != null }
            } else {
                val idSet = stableIds.toSet()
                transactions.values.filter { it.stableId in idSet && it.deletedAtMillis != null }
            }
            val paths = targets.flatMap { attachments[it.id].orEmpty().map { a -> a.localPath } }
            targets.forEach { tx ->
                transactions.remove(tx.id)
                ledgerLinks.remove(tx.id)
                attachments.remove(tx.id)
            }
            return targets.size to paths
        }

        override suspend fun deleteStaleAttachmentFiles(paths: List<String>) {
            cleanedAttachments += paths
        }

        private fun buildDetails(tx: TransactionEntity): TransactionWithDetails {
            val txLedgers = ledgerLinks[tx.id].orEmpty().mapNotNull { lid -> ledgers.firstOrNull { it.id == lid } }
            return TransactionWithDetails(
                transaction = tx,
                ledgers = txLedgers,
                attachments = attachments[tx.id].orEmpty()
            )
        }
    }

    private fun createEnv(nowStart: Long = 1_767_000_000_000L): Pair<FakeHarnessGateway, LocalLedgerHarnessExecutor> {
        var now = nowStart
        var seq = 1
        val gw = FakeHarnessGateway(
            categories = mutableListOf(catDining, catTransport, catCoffee, catIncome, catArchived),
            ledgers = mutableListOf(defaultLedger),
            activeGrant = activeGrant
        )
        val exec = LocalLedgerHarnessExecutor(
            gateway = gw,
            clock = { now += 1000L; now },
            zoneId = { ZoneId.of("Asia/Shanghai") },
            idGenerator = { "id_${seq++}" }
        )
        return gw to exec
    }

    @Test
    fun fourTaxiRowsVsExpectedThreeFlagsScopeAmbiguityWithoutWriting() = runBlocking {
        val (gw, exec) = createEnv()
        gw.seedTransaction("taxi-1", 3200L, catDining.id, "滴滴出行", 1_766_500_000_000L, note = "打车")
        gw.seedTransaction("taxi-2", 2800L, catDining.id, "高德打车", 1_766_510_000_000L, note = "打车")
        gw.seedTransaction("taxi-3", 4100L, catDining.id, "曹操出行", 1_766_520_000_000L, note = "打车")
        gw.seedTransaction("taxi-4", 1900L, catDining.id, "滴滴打车", 1_766_530_000_000L, note = "加班打车")

        val res = exec.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-4",
                filter = LedgerQueryFilter(merchantKeyword = "打车", rootKind = LedgerRootKind.EXPENSE),
                expectedCount = 3
            )
        )

        assertEquals(LedgerToolStatus.SUCCEEDED, res.status)
        val payload = res.queryPayload as LedgerQueryPayload.Candidates
        assertEquals(4, payload.totalMatchedCount)
        assertNotNull(payload.ambiguousReason)
        assertTrue(payload.ambiguousReason!!.contains("4"))
        assertTrue(payload.ambiguousReason!!.contains("3"))
        assertEquals(0, gw.persistWriteCalls)
    }

    @Test
    fun bulkEditThreeTaxiRowsSyncsLinkedOffsetSupportsIdempotentReplayAndRejectsStaleRetry() = runBlocking {
        val (gw, exec) = createEnv()
        val t1 = gw.seedTransaction("taxi-1", 3200L, catDining.id, "滴滴出行", 1_766_500_000_000L, note = "打车")
        gw.seedTransaction("taxi-2", 2800L, catDining.id, "高德打车", 1_766_510_000_000L, note = "打车")
        gw.seedTransaction("taxi-3", 4100L, catDining.id, "曹操出行", 1_766_520_000_000L, note = "打车")
        val offset = gw.seedTransaction(
            stableId = "taxi-1-reimb",
            amountCents = 1000L,
            categoryId = catDining.id,
            merchant = "滴滴出行",
            occurredAtMillis = 1_766_540_000_000L,
            offsetTargetId = t1.id,
            offsetKind = OffsetKind.REIMBURSEMENT
        )

        val query = exec.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-3",
                filter = LedgerQueryFilter(merchantKeyword = "打车", includeOffsets = false),
                expectedCount = 3
            )
        )
        val candidates = (query.queryPayload as LedgerQueryPayload.Candidates).rows
        assertEquals(3, candidates.size)
        val targets = candidates.map { RowTarget(it.stableId, it.rowDigest) }

        val bulkCmd = BulkEditCommand(
            operationId = "op-bulk-taxi",
            target = BulkTarget.ExactRows(targets),
            patch = TransactionPatch(categoryId = FieldUpdate.Set(catTransport.id))
        )
        val first = exec.execute(session, bulkCmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, first.status)
        assertFalse(first.idempotentReplay)
        assertEquals(3, first.changes.size)
        assertNotNull(first.undoToken)
        assertEquals(catTransport.id, gw.transactions[t1.id]!!.categoryId)
        assertEquals(catTransport.id, gw.transactions[offset.id]!!.categoryId)
        val writesAfterFirst = gw.persistWriteCalls

        // 断线超时：用同一 operationId 重试，直接原样回放，不重复写库
        val replay = exec.execute(session, bulkCmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, replay.status)
        assertTrue(replay.idempotentReplay)
        assertEquals(first.undoToken, replay.undoToken)
        assertEquals(first.changes, replay.changes)
        assertEquals(writesAfterFirst, gw.persistWriteCalls)

        // 误换新 operationId 重发旧摘要：触发乐观锁冲突拦截，0 写入
        val staleRetry = exec.execute(session, bulkCmd.copy(operationId = "op-bulk-taxi-new-id"))
        assertEquals(LedgerToolStatus.REJECTED, staleRetry.status)
        assertEquals("VERSION_CONFLICT", staleRetry.errorCode)
        assertEquals(3, staleRetry.conflicts.size)
        assertEquals(writesAfterFirst, gw.persistWriteCalls)
    }

    @Test
    fun transactionFailureMidBatchRollsBackEarlierWritesCleanly() = runBlocking {
        val (gw, exec) = createEnv()
        val t1 = gw.seedTransaction("taxi-1", 3200L, catDining.id, "滴滴出行", 1_766_500_000_000L, note = "打车")
        val t2 = gw.seedTransaction("taxi-2", 2800L, catDining.id, "高德打车", 1_766_510_000_000L, note = "打车")
        val t3 = gw.seedTransaction("taxi-3", 4100L, catDining.id, "曹操出行", 1_766_520_000_000L, note = "打车")

        val rows = (exec.execute(
            session,
            QueryLedgerCommand("op-q", LedgerQueryFilter(merchantKeyword = "打车"))
        ).queryPayload as LedgerQueryPayload.Candidates).rows

        gw.failOnPersistForStableId = "taxi-2"
        val res = exec.execute(
            session,
            BulkEditCommand(
                operationId = "op-fail-mid",
                target = BulkTarget.ExactRows(rows.map { RowTarget(it.stableId, it.rowDigest) }),
                patch = TransactionPatch(categoryId = FieldUpdate.Set(catTransport.id))
            )
        )

        assertEquals(LedgerToolStatus.FAILED, res.status)
        assertNull(res.undoToken)
        assertTrue(res.changes.isEmpty())
        assertEquals(catDining.id, gw.transactions[t1.id]!!.categoryId)
        assertEquals(catDining.id, gw.transactions[t2.id]!!.categoryId)
        assertEquals(catDining.id, gw.transactions[t3.id]!!.categoryId)
        assertTrue(gw.operations.isEmpty())
    }

    @Test
    fun undoConflictAbortsByDefaultThenSkipConflictsRestoresOnlyUneditedRows() = runBlocking {
        val (gw, exec) = createEnv()
        val t1 = gw.seedTransaction("taxi-1", 3200L, catDining.id, "滴滴出行", 1_766_500_000_000L, note = "打车")
        val t2 = gw.seedTransaction("taxi-2", 2800L, catDining.id, "高德打车", 1_766_510_000_000L, note = "打车")
        val t3 = gw.seedTransaction("taxi-3", 4100L, catDining.id, "曹操出行", 1_766_520_000_000L, note = "打车")

        val rows = (exec.execute(
            session,
            QueryLedgerCommand("op-q", LedgerQueryFilter(merchantKeyword = "打车"))
        ).queryPayload as LedgerQueryPayload.Candidates).rows

        val committed = exec.execute(
            session,
            BulkEditCommand(
                operationId = "op-bulk",
                target = BulkTarget.ExactRows(rows.map { RowTarget(it.stableId, it.rowDigest) }),
                patch = TransactionPatch(categoryId = FieldUpdate.Set(catTransport.id))
            )
        )
        val undoToken = requireNotNull(committed.undoToken)

        // 模拟用户在提交后手动修改了第 2 笔金额（28 元 -> 40 元）
        gw.transactions[t2.id] = gw.transactions[t2.id]!!.copy(amountCents = 4000L)

        // 默认 ABORT_ON_CONFLICT：整批中止，3 笔都保持现状，提示可部分撤销
        val abortRes = exec.execute(
            session,
            UndoOperationCommand("op-undo-abort", undoToken, UndoConflictPolicy.ABORT_ON_CONFLICT)
        )
        assertEquals(LedgerToolStatus.REJECTED, abortRes.status)
        assertEquals("UNDO_CONFLICT", abortRes.errorCode)
        assertTrue(abortRes.canPartiallyUndo)
        assertEquals(listOf("taxi-2"), abortRes.conflicts.map { it.entityId })
        assertEquals(catTransport.id, gw.transactions[t1.id]!!.categoryId)
        assertEquals(4000L, gw.transactions[t2.id]!!.amountCents)
        assertEquals(catTransport.id, gw.transactions[t3.id]!!.categoryId)

        // 用户确认「仅撤销未改动项」：恢复 taxi-1 和 taxi-3，保留 taxi-2 的 40 元与交通分类
        val partialRes = exec.execute(
            session,
            UndoOperationCommand("op-undo-partial", undoToken, UndoConflictPolicy.SKIP_CONFLICTS)
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, partialRes.status)
        assertEquals(setOf("taxi-1", "taxi-3"), partialRes.changes.map { it.entityId }.toSet())
        assertEquals(listOf("taxi-2"), partialRes.skippedConflictIds)
        assertEquals(catDining.id, gw.transactions[t1.id]!!.categoryId)
        assertEquals(catTransport.id, gw.transactions[t2.id]!!.categoryId)
        assertEquals(4000L, gw.transactions[t2.id]!!.amountCents)
        assertEquals(catDining.id, gw.transactions[t3.id]!!.categoryId)

        // 同一 undoToken 再次撤销被拒绝
        val secondUndo = exec.execute(
            session,
            UndoOperationCommand("op-undo-again", undoToken, UndoConflictPolicy.ABORT_ON_CONFLICT)
        )
        assertEquals(LedgerToolStatus.REJECTED, secondUndo.status)
        assertEquals("UNDO_ALREADY_CONSUMED", secondUndo.errorCode)
    }

    @Test
    fun largeScopeQueryReturnsSnapshotSummaryAndAppliesBulkEditInOneTransaction() = runBlocking {
        val (gw, exec) = createEnv()
        val seeded = (1..12).map { i ->
            gw.seedTransaction(
                stableId = "sbux-$i",
                amountCents = 3500L,
                categoryId = catDining.id,
                merchant = "星巴克",
                occurredAtMillis = 1_766_000_000_000L + i * 86_400_000L
            )
        }

        val queryRes = exec.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-sbux",
                filter = LedgerQueryFilter(merchantKeyword = "星巴克"),
                mode = LedgerQueryMode.AUTO,
                sampleLimit = 5
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, queryRes.status)
        val snapPayload = queryRes.queryPayload as LedgerQueryPayload.SnapshotSummary
        assertEquals(12, snapPayload.snapshot.expectedCount)
        assertEquals(5, snapPayload.sampleRows.size)
        assertEquals(12 * 3500L, snapPayload.netAmountCents)

        val bulkRes = exec.execute(
            session,
            BulkEditCommand(
                operationId = "op-bulk-sbux",
                target = BulkTarget.Snapshot(snapPayload.snapshot),
                patch = TransactionPatch(categoryId = FieldUpdate.Set(catCoffee.id))
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, bulkRes.status)
        assertEquals(12, bulkRes.changes.size)
        assertTrue(seeded.all { gw.transactions[it.id]!!.categoryId == catCoffee.id })
    }

    @Test
    fun authorizationRevocationEventChildGuardAndDestructiveConfirmationGatesWork() = runBlocking {
        val (gw, exec) = createEnv()
        val eventChild = gw.seedTransaction(
            stableId = "evt-tx-1",
            amountCents = 5000L,
            categoryId = catDining.id,
            merchant = "聚餐",
            occurredAtMillis = 1_766_500_000_000L,
            eventId = 99L
        )
        val trashed = gw.seedTransaction(
            stableId = "trash-1",
            amountCents = 1500L,
            categoryId = catDining.id,
            merchant = "便利店",
            occurredAtMillis = 1_766_500_000_000L,
            deletedAtMillis = 1_766_600_000_000L,
            attachmentPaths = listOf("/private/attachments/a.jpg")
        )

        // 1. 活动子单不可用批量修改
        val evtRow = (exec.execute(
            session,
            QueryLedgerCommand("op-q-evt", LedgerQueryFilter(includeEventChildren = true))
        ).queryPayload as LedgerQueryPayload.Candidates).rows.single { it.stableId == eventChild.stableId }
        val evtEdit = exec.execute(
            session,
            BulkEditCommand(
                operationId = "op-edit-evt",
                target = BulkTarget.ExactRows(listOf(RowTarget(evtRow.stableId, evtRow.rowDigest))),
                patch = TransactionPatch(categoryId = FieldUpdate.Set(catTransport.id))
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, evtEdit.status)
        assertEquals("EVENT_CHILD_FORBIDDEN", evtEdit.errorCode)

        // 2. 检查点回滚与彻底删除无确认凭证一律拦截
        val rbChallenge = exec.execute(session, RollbackCheckpointCommand("op-rb", "cp-1"))
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, rbChallenge.status)
        assertTrue(rbChallenge.confirmation!!.irreversible)

        val purgeChallenge = exec.execute(session, PurgeTrashCommand("op-purge-1", purgeAll = true))
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, purgeChallenge.status)
        assertEquals(1, purgeChallenge.confirmation!!.affectedCount)

        // 伪造 confirmationId 拒绝
        val fakeConfirm = exec.execute(
            session,
            PurgeTrashCommand("op-purge-fake", purgeAll = true, confirmationId = "fake-id")
        )
        assertEquals(LedgerToolStatus.REJECTED, fakeConfirm.status)
        assertEquals("INVALID_CONFIRMATION", fakeConfirm.errorCode)
        assertNotNull(gw.transactions[trashed.id])

        // 携带真实 confirmationId 后彻底删除并清理私有附件
        val confirmedPurge = exec.execute(
            session,
            PurgeTrashCommand(
                operationId = "op-purge-ok",
                purgeAll = true,
                confirmationId = purgeChallenge.confirmation!!.confirmationId
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, confirmedPurge.status)
        assertNull(gw.transactions[trashed.id])
        assertEquals(listOf("/private/attachments/a.jpg"), gw.cleanedAttachments)

        // 3. 撤销本地授权后所有工具立即拒绝
        gw.activeGrant = null
        val denied = exec.execute(session, QueryLedgerCommand("op-denied", LedgerQueryFilter()))
        assertEquals(LedgerToolStatus.REJECTED, denied.status)
        assertEquals("UNAUTHORIZED", denied.errorCode)
    }

    @Test
    fun createDeleteRestoreAndUndoRoundTripWorks() = runBlocking {
        val (gw, exec) = createEnv()
        val created = exec.execute(
            session,
            CreateTransactionCommand(
                operationId = "op-create-1",
                draftId = "draft-create-1",
                payload = TransactionCreatePayload(
                    rootKind = LedgerRootKind.EXPENSE,
                    amountCents = 2500L,
                    occurredAtMillis = 1_766_900_000_000L,
                    categoryId = catDining.id,
                    merchant = "牛肉面"
                )
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, created.status)
        val stableId = created.changes.single().entityId
        val createdDigest = requireNotNull(created.changes.single().afterDigest)

        val deleted = exec.execute(
            session,
            DeleteToTrashCommand("op-del-1", listOf(RowTarget(stableId, createdDigest)))
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, deleted.status)
        assertNotNull(gw.transactions.values.single { it.stableId == stableId }.deletedAtMillis)

        // 撤销软删 -> 恢复有效账单
        val undoDel = exec.execute(session, UndoOperationCommand("op-undo-del", requireNotNull(deleted.undoToken)))
        assertEquals(LedgerToolStatus.SUCCEEDED, undoDel.status)
        assertNull(gw.transactions.values.single { it.stableId == stableId }.deletedAtMillis)

        // 再次删除后用 RESTORE_TRANSACTION 恢复
        val currentDigest = requireNotNull(undoDel.changes.single().afterDigest)
        val del2 = exec.execute(session, DeleteToTrashCommand("op-del-2", listOf(RowTarget(stableId, currentDigest))))
        assertEquals(LedgerToolStatus.SUCCEEDED, del2.status)
        val restored = exec.execute(session, RestoreTransactionCommand("op-restore-1", listOf(stableId)))
        assertEquals(LedgerToolStatus.SUCCEEDED, restored.status)
        assertNull(gw.transactions.values.single { it.stableId == stableId }.deletedAtMillis)
    }

    @Test
    fun offsetCreateCopiesOriginalDimensionsSupportsReimbursementAndChecksRemaining() = runBlocking {
        val (gw, exec) = createEnv()
        val original = gw.seedTransaction(
            stableId = "orig-autodl",
            amountCents = 10_000L,
            categoryId = catDining.id,
            merchant = "AutoDL",
            occurredAtMillis = 1_766_500_000_000L,
            note = "GPU 续费",
            paymentAccountId = 7L,
            platformId = 8L
        )
        val created = exec.execute(
            session,
            CreateTransactionCommand(
                operationId = "op-offset-create-1",
                draftId = "draft-offset-1",
                payload = TransactionCreatePayload(
                    rootKind = LedgerRootKind.EXPENSE,
                    amountCents = 5_453L,
                    occurredAtMillis = 1_767_000_000_000L,
                    categoryId = catTransport.id,
                    merchant = "误填商户",
                    ledgerIds = emptyList(),
                    paymentAccountId = 11L,
                    platformId = 99L,
                    offsetTargetStableId = original.stableId,
                    offsetKind = "REIMBURSEMENT"
                )
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, created.status)
        val saved = gw.transactions.values.single { it.stableId == created.changes.single().entityId }
        assertEquals(original.id, saved.offsetTargetId)
        assertEquals(OffsetKind.REIMBURSEMENT, saved.offsetKind)
        assertEquals(catDining.id, saved.categoryId)
        assertEquals("AutoDL", saved.merchant)
        assertEquals(8L, saved.platformId)
        assertEquals(11L, saved.paymentAccountId)
        assertEquals(listOf(1L), gw.ledgerLinks[saved.id])
        assertTrue(created.message!!.contains("报销"))

        val exceeds = exec.execute(
            session,
            CreateTransactionCommand(
                operationId = "op-offset-create-2",
                draftId = "draft-offset-2",
                payload = TransactionCreatePayload(
                    rootKind = LedgerRootKind.EXPENSE,
                    amountCents = 4_548L,
                    occurredAtMillis = 1_767_000_000_000L,
                    offsetTargetStableId = original.stableId
                )
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, exceeds.status)
        assertEquals("OFFSET_EXCEEDS_REMAINING", exceeds.errorCode)

        val remaining = exec.execute(
            session,
            CreateTransactionCommand(
                operationId = "op-offset-create-3",
                draftId = "draft-offset-3",
                payload = TransactionCreatePayload(
                    rootKind = LedgerRootKind.EXPENSE,
                    amountCents = 4_547L,
                    occurredAtMillis = 1_767_000_000_000L,
                    offsetTargetStableId = original.stableId
                )
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, remaining.status)
        val last = gw.transactions.values.single { it.stableId == remaining.changes.single().entityId }
        assertEquals(OffsetKind.REFUND, last.offsetKind)
    }

    // === 全项目能力测试（Batch 2A） ===

    internal class FakeProjectCapabilityPort(
        private val gw: FakeHarnessGateway
    ) : ProjectCapabilityPort {
        private var nextId = 500L
        val accounts = mutableListOf(
            PaymentAccountEntity(10L, "微信零钱", AccountGroupType.E_WALLET, "微信", "wallet", 0xFF07C160L),
            PaymentAccountEntity(11L, "招行信用卡", AccountGroupType.CREDIT, "招商银行", "card", 0xFFD32F2FL, isLiability = true)
        )
        val platforms = mutableListOf(
            PlatformEntity(20L, "美团", "store", 0xFFFFC107L)
        )
        val people = mutableListOf(
            PersonEntity(30L, null, "朋友", "person", 0xFF4F8A7BL)
        )
        val snapshots = mutableListOf<SnapshotPeriodWithEntries>()
        val items = mutableListOf<AmortizationItemEntity>()
        val recurringBills = mutableListOf<RecurringBillEntity>()
        val recurringOccurrences = mutableListOf<RecurringOccurrenceEntity>()
        val templates = mutableListOf<TemplateEntity>()
        val events = mutableListOf<EventWithDetails>()
        val checkpoints = mutableListOf<SafetySnapshotInfo>()

        val memoryRules = mutableListOf<PreferenceRule>()
        val memoryAliases = mutableListOf<AliasEntry>()
        val memoryEvidence = mutableListOf<EvidenceRecord>()
        var memorySettings = MemorySettings()

        override suspend fun getAllCategories(): List<CategoryEntity> = gw.categories.toList()
        override suspend fun saveCategory(entity: CategoryEntity): Long {
            val saved = if (entity.id == 0L) entity.copy(id = nextId++) else entity
            gw.categories.removeAll { it.id == saved.id }
            gw.categories += saved
            return saved.id
        }
        override suspend fun archiveCategory(id: Long) {
            gw.categories.replaceAll { if (it.id == id || it.parentId == id) it.copy(isArchived = true) else it }
        }

        override suspend fun getAllLedgers(): List<LedgerEntity> = gw.ledgers.toList()
        override suspend fun saveLedger(entity: LedgerEntity): Long {
            val saved = if (entity.id == 0L) entity.copy(id = nextId++) else entity
            gw.ledgers.removeAll { it.id == saved.id }
            gw.ledgers += saved
            return saved.id
        }
        override suspend fun archiveLedger(id: Long) {
            val active = gw.ledgers.filterNot { it.isArchived }
            require(active.any { it.id != id && it.isDefault }) { "请先将其他账本设为默认" }
            gw.ledgers.replaceAll { if (it.id == id) it.copy(isArchived = true, isDefault = false) else it }
        }

        override suspend fun getAllAccounts(): List<PaymentAccountEntity> = accounts.toList()
        override suspend fun savePaymentAccount(entity: PaymentAccountEntity): Long {
            val saved = if (entity.id == 0L) entity.copy(id = nextId++) else entity
            accounts.removeAll { it.id == saved.id }
            accounts += saved
            return saved.id
        }
        override suspend fun archivePaymentAccount(id: Long) {
            accounts.replaceAll { if (it.id == id) it.copy(isArchived = true) else it }
        }
        var affectedRows = emptyList<TransactionEntity>()
        override suspend fun mergeRows(sourceIds: List<Long>) = affectedRows
        override suspend fun mergePaymentAccounts(sourceIds: List<Long>, targetId: Long, expected: List<TransactionEntity>) {
            accounts.replaceAll { if (it.id in sourceIds) it.copy(isArchived = true) else it }
        }

        override suspend fun getAllPlatforms(): List<PlatformEntity> = platforms.toList()
        override suspend fun savePlatform(entity: PlatformEntity): Long {
            val saved = if (entity.id == 0L) entity.copy(id = nextId++) else entity
            platforms.removeAll { it.id == saved.id }
            platforms += saved
            return saved.id
        }
        override suspend fun archivePlatform(id: Long) {
            platforms.replaceAll { if (it.id == id) it.copy(isArchived = true) else it }
        }

        override suspend fun getAllPeople(): List<PersonEntity> = people.toList()
        override suspend fun savePerson(entity: PersonEntity): Long {
            val saved = if (entity.id == 0L) entity.copy(id = nextId++) else entity
            people.removeAll { it.id == saved.id }
            people += saved
            return saved.id
        }
        override suspend fun archivePerson(id: Long) {
            people.replaceAll { if (it.id == id || it.parentId == id) it.copy(isArchived = true) else it }
        }

        override suspend fun getSnapshotPeriods(): List<SnapshotPeriodWithEntries> = snapshots.toList()
        override suspend fun saveSnapshotPeriod(
            periodId: Long?,
            title: String,
            recordedAtMillis: Long,
            note: String,
            entries: List<DraftSnapshotEntry>
        ): Long {
            val id = periodId ?: nextId++
            val period = AssetSnapshotPeriodEntity(id = id, title = title, recordedAtMillis = recordedAtMillis, note = note)
            val entryRows = entries.map {
                AssetSnapshotEntryEntity(
                    id = nextId++,
                    periodId = id,
                    accountId = it.accountId,
                    accountNameSnapshot = it.accountName,
                    groupTypeSnapshot = it.groupType,
                    iconKeySnapshot = it.iconKey,
                    colorHexSnapshot = it.colorHex,
                    balanceCents = it.balanceCents,
                    isLiability = it.isLiability,
                    note = it.note
                )
            }
            snapshots.removeAll { it.period.id == id }
            snapshots.add(0, SnapshotPeriodWithEntries(period, entryRows))
            return id
        }

        override suspend fun getAmortizationItems(): List<AmortizationItemEntity> = items.toList()
        override suspend fun saveAmortizationItem(item: AmortizationItemEntity): Long {
            val saved = if (item.id == 0L) item.copy(id = nextId++) else item
            items.removeAll { it.id == saved.id }
            items += saved
            return saved.id
        }
        override suspend fun deleteAmortizationItem(item: AmortizationItemEntity) {
            items.removeAll { it.id == item.id }
        }
        override suspend fun incrementAmortizationUsage(id: Long) {
            items.replaceAll { if (it.id == id) it.copy(usageCount = it.usageCount + 1) else it }
        }

        override suspend fun getRecurringBills(): List<RecurringBillEntity> = recurringBills.toList()
        override suspend fun getRecurringOccurrences(): List<RecurringOccurrenceEntity> = recurringOccurrences.toList()
        override suspend fun saveRecurringBill(rule: RecurringBillEntity, nowMillis: Long): Long {
            val saved = if (rule.id == 0L) rule.copy(id = nextId++) else rule
            recurringBills.removeAll { it.id == saved.id }
            recurringBills += saved
            // 立即生成当期待确认预期供测试验证
            val occ = RecurringOccurrenceEntity(
                id = nextId++,
                ruleId = saved.id,
                periodKey = "2026-12",
                dueAtMillis = nowMillis,
                title = saved.merchant.ifBlank { saved.title },
                rootType = saved.rootType,
                amountCents = saved.amountCents,
                categoryId = saved.categoryId,
                status = RecurringOccurrenceStatus.PENDING,
                createdAtMillis = nowMillis
            )
            recurringOccurrences += occ
            return saved.id
        }
        override suspend fun generateDueRecurringOccurrences(nowMillis: Long, zoneId: ZoneId): Int = 0
        override suspend fun confirmRecurringOccurrence(
            occurrenceId: Long,
            nowMillis: Long,
            actualAmountCents: Long?
        ): Long {
            val occ = recurringOccurrences.first { it.id == occurrenceId }
            val amt = actualAmountCents ?: occ.amountCents
            val tx = gw.seedTransaction("rec_${occ.id}", amt, occ.categoryId, occ.title, nowMillis)
            recurringOccurrences.replaceAll {
                if (it.id == occurrenceId) it.copy(
                    amountCents = amt,
                    status = RecurringOccurrenceStatus.CONFIRMED,
                    transactionId = tx.id,
                    resolvedAtMillis = nowMillis
                ) else it
            }
            return tx.id
        }
        override suspend fun skipRecurringOccurrence(occurrenceId: Long, nowMillis: Long) {
            recurringOccurrences.replaceAll {
                if (it.id == occurrenceId) it.copy(
                    status = RecurringOccurrenceStatus.SKIPPED,
                    resolvedAtMillis = nowMillis
                ) else it
            }
        }
        override suspend fun cancelRecurringBill(ruleId: Long, nowMillis: Long) {
            recurringBills.replaceAll {
                if (it.id == ruleId) it.copy(enabled = false, cancelledAtMillis = nowMillis) else it
            }
            recurringOccurrences.replaceAll {
                if (it.ruleId == ruleId && it.status == RecurringOccurrenceStatus.PENDING) {
                    it.copy(status = RecurringOccurrenceStatus.CANCELLED, resolvedAtMillis = nowMillis)
                } else it
            }
        }

        override suspend fun getTemplates(): List<TemplateEntity> = templates.toList()
        override suspend fun saveTemplate(template: TemplateEntity): Long {
            val saved = if (template.id == 0L) template.copy(id = nextId++) else template
            templates.removeAll { it.id == saved.id }
            templates += saved
            return saved.id
        }
        override suspend fun deleteTemplate(id: Long) {
            templates.removeAll { it.id == id }
        }
        override suspend fun markTemplateUsed(id: Long) {
            templates.replaceAll { if (it.id == id) it.copy(useCount = it.useCount + 1) else it }
        }

        override suspend fun getAllEventsWithDetails(): List<EventWithDetails> = events.toList()
        override suspend fun saveEvent(draft: EventDraft, nowMillis: Long): Long {
            val err = EventAccounting.validateDraft(draft)
            require(err == null) { err ?: "invalid draft" }
            val eventId = nextId++
            val event = EventEntity(id = eventId, title = draft.title, occurredAtMillis = draft.occurredAtMillis, note = draft.note, createdAtMillis = nowMillis)
            val participants = draft.participants.mapIndexed { idx, p ->
                EventParticipantEntity(id = nextId++, eventId = eventId, name = p.name, personId = p.personId, isSelf = p.isSelf, sortOrder = idx)
            }
            val itemsList = mutableListOf<EventItemEntity>()
            val sharesList = mutableListOf<EventItemShareEntity>()
            draft.items.forEachIndexed { idx, item ->
                val itemId = nextId++
                itemsList += EventItemEntity(
                    id = itemId,
                    eventId = eventId,
                    categoryId = item.categoryId,
                    title = item.title,
                    totalCents = item.totalCents,
                    payerParticipantId = participants[item.payerIndex].id,
                    sortOrder = idx,
                    rootType = item.rootType
                )
                item.shares.forEachIndexed { pIdx, amt ->
                    sharesList += EventItemShareEntity(
                        id = nextId++,
                        eventId = eventId,
                        itemId = itemId,
                        participantId = participants[pIdx].id,
                        amountCents = amt
                    )
                }
            }
            events += EventWithDetails(event, participants, itemsList, sharesList, emptyList(), emptyList(), gw.ledgers.take(1))
            return eventId
        }
        override suspend fun settleEventBalance(
            eventId: Long,
            participantId: Long,
            amountCents: Long,
            accountId: Long,
            occurredAtMillis: Long,
            note: String,
            nowMillis: Long
        ): Long {
            val idx = events.indexOfFirst { it.event.id == eventId }
            val ev = events[idx]
            val self = ev.selfParticipant!!
            val bal = EventAccounting.computeBalances(ev).first { it.participantId == participantId }
            val fromSelf = bal.direction == EventBalanceDirection.PAYABLE
            val payment = EventPaymentEntity(
                id = nextId++,
                eventId = eventId,
                kind = EventPaymentKind.SETTLEMENT,
                fromParticipantId = if (fromSelf) self.id else participantId,
                toParticipantId = if (fromSelf) participantId else self.id,
                amountCents = amountCents,
                paymentAccountId = accountId,
                occurredAtMillis = occurredAtMillis,
                note = note,
                createdAtMillis = nowMillis
            )
            events[idx] = ev.copy(payments = ev.payments + payment)
            return payment.id
        }
        override suspend fun deleteEvent(eventId: Long, waiveUnsettled: Boolean) {
            val idx = events.indexOfFirst { it.event.id == eventId }
            val ev = events[idx]
            val openCount = EventAccounting.computeBalances(ev).count { it.openCents > 0L }
            if (openCount > 0 && !waiveUnsettled) {
                throw IllegalStateException("该活动还有未结清往来")
            }
            events[idx] = ev.copy(event = ev.event.copy(deletedAtMillis = System.currentTimeMillis()))
        }

        override val memoryGateway: MemoryCommandGateway = object : MemoryCommandGateway {
            override suspend fun getMemorySettings(): MemorySettings = memorySettings
            override suspend fun getAllMemoryRules(): List<PreferenceRule> = memoryRules.toList()
            override suspend fun getAllMemoryAliases(): List<AliasEntry> = memoryAliases.toList()
            override suspend fun getAllMemoryEvidence(): List<EvidenceRecord> = memoryEvidence.toList()
            override suspend fun saveMemoryRule(rule: PreferenceRule): Long {
                val saved = if (rule.id == 0L) rule.copy(id = nextId++) else rule
                memoryRules.removeAll { it.id == saved.id }
                memoryRules += saved
                return saved.id
            }
            override suspend fun deleteMemoryRule(id: Long): Int =
                if (memoryRules.removeAll { it.id == id }) 1 else 0
            override suspend fun saveMemoryAlias(entry: AliasEntry): Long {
                val saved = if (entry.id == 0L) entry.copy(id = nextId++) else entry
                memoryAliases.removeAll { it.id == saved.id }
                memoryAliases += saved
                return saved.id
            }
            override suspend fun deleteMemoryAlias(id: Long): Int =
                if (memoryAliases.removeAll { it.id == id }) 1 else 0
            override suspend fun deleteMemoryEvidenceRecords(records: List<EvidenceRecord>) {
                memoryEvidence.removeAll(records.toSet())
            }
            override suspend fun restoreMemoryEvidenceRecords(records: List<EvidenceRecord>) {
                memoryEvidence.addAll(records)
            }
        }

        override suspend fun runLedgerSelfCheck(): LedgerSelfCheckReport =
            LedgerSelfCheck.check(
                transactions = gw.transactions.values.toList(),
                categories = gw.categories.toList(),
                checkCategories = true,
                events = events.toList()
            )

        override suspend fun createSafetyCheckpoint(label: String): SafetySnapshotInfo {
            val info = SafetySnapshotInfo(
                fileName = "snap_20261229_${label.replace(' ', '_')}.tjenc",
                reason = label,
                createdAtMillis = 1_767_000_000_000L,
                sizeBytes = 2048L
            )
            checkpoints += info
            return info
        }
    }

    private fun createCapabilityEnv(): Triple<FakeHarnessGateway, FakeProjectCapabilityPort, LocalLedgerHarnessExecutor> {
        val (gw, exec) = createEnv()
        val port = FakeProjectCapabilityPort(gw)
        gw.customCapabilityPort = port
        return Triple(gw, port, exec)
    }

    @Test
    fun queryWithTimeWindowUsesRangePushdownAndPreservesCrossWindowOffsetDigest() = runBlocking {
        val (gw, exec) = createEnv()
        val inWindowTx = gw.seedTransaction("tx-dec", 10_000L, catDining.id, "星巴克", 1_766_500_000_000L)
        gw.seedTransaction("tx-nov", 5_000L, catDining.id, "老账单", 1_760_000_000_000L)
        // 冲减发生在查询时间窗之外，行摘要仍须与 computeSingleDigest 一致
        gw.seedTransaction(
            stableId = "tx-jan-refund",
            amountCents = 2_000L,
            categoryId = catDining.id,
            merchant = "星巴克",
            occurredAtMillis = 1_768_000_000_000L,
            offsetTargetId = inWindowTx.id,
            offsetKind = OffsetKind.REFUND
        )

        val query = exec.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-range",
                filter = LedgerQueryFilter(
                    startMillis = 1_766_000_000_000L,
                    endMillis = 1_767_000_000_000L,
                    merchantKeyword = "星巴克"
                )
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, query.status)
        assertEquals(1, gw.rangeQueryCalls)
        assertEquals(0, gw.fullScanCalls)

        val row = (query.queryPayload as LedgerQueryPayload.Candidates).rows.single()
        assertEquals(1, row.linkedOffsetCount)

        val edit = exec.execute(
            session,
            BulkEditCommand(
                operationId = "op-edit-range-row",
                target = BulkTarget.ExactRows(listOf(RowTarget(row.stableId, row.rowDigest))),
                patch = TransactionPatch(categoryId = FieldUpdate.Set(catCoffee.id))
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, edit.status)
        assertEquals(catCoffee.id, gw.transactions[inWindowTx.id]!!.categoryId)
    }

    @Test
    fun manageCatalogSupportsCreateListRenameArchiveAcrossAllKinds() = runBlocking {
        val (_, port, exec) = createCapabilityEnv()

        val createCat = exec.execute(
            session,
            ManageCatalogCommand("op-cat-add", CatalogToolAction.CREATE, CatalogToolKind.CATEGORY, name = "宠物用品", rootKind = LedgerRootKind.EXPENSE)
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, createCat.status)

        val renameCat = exec.execute(
            session,
            ManageCatalogCommand("op-cat-ren", CatalogToolAction.RENAME, CatalogToolKind.CATEGORY, name = "宠物用品", newName = "萌宠开销")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, renameCat.status)

        val listCat = exec.execute(
            session,
            ManageCatalogCommand("op-cat-list", CatalogToolAction.LIST, CatalogToolKind.CATEGORY)
        )
        assertTrue(listCat.dataSummary!!.contains("萌宠开销"))

        val archiveCat = exec.execute(
            session,
            ManageCatalogCommand("op-cat-arc", CatalogToolAction.ARCHIVE, CatalogToolKind.CATEGORY, name = "萌宠开销")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, archiveCat.status)

        // 账本新建与默认账本归档保护
        val createLedger = exec.execute(
            session,
            ManageCatalogCommand("op-led-add", CatalogToolAction.CREATE, CatalogToolKind.LEDGER, name = "旅游账本")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, createLedger.status)
        val archiveDefault = exec.execute(
            session,
            ManageCatalogCommand("op-led-arc-def", CatalogToolAction.ARCHIVE, CatalogToolKind.LEDGER, name = "日常账本")
        )
        assertEquals(LedgerToolStatus.REJECTED, archiveDefault.status)

        // 账户 / 平台 / 关联人（银行卡类需显式指定 accountGroup 或 liability，禁止仅凭名称自行推断）
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(
                session,
                ManageCatalogCommand(
                    "op-acc-add",
                    CatalogToolAction.CREATE,
                    CatalogToolKind.ACCOUNT,
                    name = "工行储蓄卡",
                    accountGroup = "DEBIT_CARD",
                    institution = "工商银行",
                    lastFour = "1234",
                    liability = false
                )
            ).status
        )
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, ManageCatalogCommand("op-plat-add", CatalogToolAction.CREATE, CatalogToolKind.PLATFORM, name = "京东")).status
        )
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, ManageCatalogCommand("op-per-add", CatalogToolAction.CREATE, CatalogToolKind.PERSON, name = "小明", parentName = "朋友")).status
        )
        assertTrue(port.accounts.any { it.name == "工行储蓄卡" })
        assertTrue(port.platforms.any { it.name == "京东" })
        assertTrue(port.people.any { it.name == "小明" && it.parentId == 30L })

        val updated = exec.execute(
            session,
            ManageCatalogCommand(
                "op-acc-update",
                CatalogToolAction.UPDATE,
                CatalogToolKind.ACCOUNT,
                name = "招行信用卡",
                newName = "招行万事达卡 8848",
                institution = "招商银行",
                lastFour = "8848"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, updated.status)
        assertTrue(port.accounts.any { it.name == "招行万事达卡 8848" && it.lastFour == "8848" })

        val mergeChallenge = exec.execute(
            session,
            ManageCatalogCommand(
                "op-acc-merge-1",
                CatalogToolAction.MERGE,
                CatalogToolKind.ACCOUNT,
                accountIds = listOf(10L, 11L),
                targetAccountId = 10L
            )
        )
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, mergeChallenge.status)
        val merged = exec.execute(
            session,
            ManageCatalogCommand(
                "op-acc-merge-2",
                CatalogToolAction.MERGE,
                CatalogToolKind.ACCOUNT,
                accountIds = listOf(10L, 11L),
                targetAccountId = 10L,
                confirmationId = mergeChallenge.confirmation!!.confirmationId
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, merged.status)
        assertTrue(port.accounts.single { it.id == 11L }.isArchived)
    }

    @Test
    fun accountMergeRejectsMissingSourcesSelfTransfersAndChangedRows() = runBlocking {
        val (_, port, exec) = createCapabilityEnv()
        val request = ManageCatalogCommand("merge-preview", CatalogToolAction.MERGE, CatalogToolKind.ACCOUNT,
            accountIds = listOf(10L, 11L), targetAccountId = 10L)
        val transfer = TransactionEntity(9, RootType.EXCLUDED, 500L, 1L, 0L,
            paymentAccountId = 11L, transferAccountId = 10L)
        val missing = exec.execute(session, request.copy(operationId = "missing", accountIds = listOf(10L, 11L, 99L)))
        assertEquals(LedgerToolStatus.REJECTED, missing.status)
        listOf(transfer, transfer.copy(paymentAccountId = 10, transferAccountId = 11),
            transfer.copy(deletedAtMillis = 5)).forEachIndexed { idx, row ->
            port.affectedRows = listOf(row)
            val result = exec.execute(session, request.copy(operationId = "self-$idx"))
            assertEquals(LedgerToolStatus.REJECTED, result.status)
            assertTrue(result.message.orEmpty().contains("1 笔转账"))
        }
        port.affectedRows = listOf(transfer.copy(transferAccountId = 12L))
        val preview = exec.execute(session, request).confirmation!!
        assertTrue("转账 1 笔" in preview.summary)
        port.affectedRows = listOf(transfer.copy(transferAccountId = 13L))
        val stale = exec.execute(session, request.copy(operationId = "changed", confirmationId = preview.confirmationId))
        assertEquals(LedgerToolStatus.REJECTED, stale.status)
        assertTrue(port.accounts.none { it.isArchived })
    }

    @Test
    fun manageAssetCoversSnapshotsItemsIncrementUseAndDestructiveDeleteGate() = runBlocking {
        val (_, port, exec) = createCapabilityEnv()

        val snap = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-snap-1",
                action = AssetToolAction.CREATE_SNAPSHOT,
                name = "12月盘点",
                snapshotEntries = mapOf("微信零钱" to 500_000L, "招行信用卡" to 100_000L)
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, snap.status)
        assertTrue(snap.dataSummary!!.contains("¥4,000"))

        val listSnap = exec.execute(session, ManageAssetCommand("op-snap-list", AssetToolAction.LIST_SNAPSHOTS))
        assertEquals(LedgerToolStatus.SUCCEEDED, listSnap.status)
        assertTrue(listSnap.dataSummary!!.contains("12月盘点"))

        val addSub = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-item-add",
                action = AssetToolAction.CREATE_ITEM,
                itemType = "SUBSCRIPTION",
                name = "ChatGPT Plus",
                amountCents = 14_500L,
                cycleDays = 30,
                accountLabel = "主号"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, addSub.status)

        suspend fun listItems(id: String) = exec.execute(
            session, ManageAssetCommand(id, AssetToolAction.LIST_ITEMS)
        ).dataSummary.orEmpty()
        assertTrue(listItems("op-active-count").contains("订阅中 1 项"))
        val subscription = port.items.single()
        port.items[0] = subscription.copy(itemType = AmortizationItemType.DURABLE_ASSET)
        assertTrue(listItems("op-durable-only").contains("订阅中 0 项"))
        port.items[0] = subscription.copy(status = AmortizationStatus.RETIRED)
        assertTrue(listItems("op-retired").contains("已停用 1 项"))
        port.items[0] = subscription

        val useRes = exec.execute(
            session,
            ManageAssetCommand("op-item-use", AssetToolAction.INCREMENT_USE, name = "ChatGPT Plus", accountLabel = "主号")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, useRes.status)
        assertEquals(1, port.items.single().usageCount)

        // 删除物品/订阅未带确认令牌必须拦截
        val delChallenge = exec.execute(
            session,
            ManageAssetCommand("op-item-del-1", AssetToolAction.DELETE_ITEM, name = "ChatGPT Plus", accountLabel = "主号")
        )
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, delChallenge.status)
        assertEquals(1, port.items.size)

        val delFake = exec.execute(
            session,
            ManageAssetCommand("op-item-del-fake", AssetToolAction.DELETE_ITEM, name = "ChatGPT Plus", accountLabel = "主号", confirmationId = "bad")
        )
        assertEquals(LedgerToolStatus.REJECTED, delFake.status)

        val delOk = exec.execute(
            session,
            ManageAssetCommand(
                operationId = "op-item-del-ok",
                action = AssetToolAction.DELETE_ITEM,
                name = "ChatGPT Plus",
                accountLabel = "主号",
                confirmationId = delChallenge.confirmation!!.confirmationId
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, delOk.status)
        assertTrue(port.items.isEmpty())
    }

    @Test
    fun manageRecurringCoversCreateListConfirmSkipAndDestructiveCancel() = runBlocking {
        val (gw, port, exec) = createCapabilityEnv()

        val create = exec.execute(
            session,
            ManageRecurringCommand(
                operationId = "op-rec-add",
                action = RecurringToolAction.CREATE,
                name = "房租",
                amountCents = 300_000L,
                frequency = "MONTHLY",
                categoryName = "餐饮美食"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, create.status)

        val list = exec.execute(session, ManageRecurringCommand("op-rec-list", RecurringToolAction.LIST))
        assertEquals(LedgerToolStatus.SUCCEEDED, list.status)
        assertTrue(list.dataSummary!!.contains("房租"))

        val confirm = exec.execute(session, ManageRecurringCommand("op-rec-cfm", RecurringToolAction.CONFIRM_DUE, name = "房租"))
        assertEquals(LedgerToolStatus.SUCCEEDED, confirm.status)
        assertTrue(gw.transactions.values.any { it.merchant == "房租" && it.amountCents == 300_000L })

        val cancelChallenge = exec.execute(session, ManageRecurringCommand("op-rec-cancel-1", RecurringToolAction.CANCEL, name = "房租"))
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, cancelChallenge.status)
        assertTrue(port.recurringBills.single().enabled)

        val cancelOk = exec.execute(
            session,
            ManageRecurringCommand(
                operationId = "op-rec-cancel-ok",
                action = RecurringToolAction.CANCEL,
                name = "房租",
                confirmationId = cancelChallenge.confirmation!!.confirmationId
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, cancelOk.status)
        assertFalse(port.recurringBills.single().enabled)
    }

    @Test
    fun manageTemplateCoversCreateListApplyWithUndoAndDestructiveDelete() = runBlocking {
        val (gw, port, exec) = createCapabilityEnv()

        val created = exec.execute(
            session,
            ManageTemplateCommand(
                operationId = "op-tpl-add",
                action = TemplateToolAction.CREATE,
                name = "工作日午饭",
                amountCents = 3_000L,
                categoryName = "餐饮美食",
                merchant = "食堂"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, created.status)

        val applied = exec.execute(
            session,
            ManageTemplateCommand("op-tpl-apply", TemplateToolAction.APPLY, name = "工作日午饭")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, applied.status)
        assertNotNull(applied.undoToken)
        assertEquals(1, port.templates.single().useCount)
        assertTrue(gw.transactions.values.any { it.merchant == "食堂" && it.amountCents == 3_000L })

        val delChallenge = exec.execute(
            session,
            ManageTemplateCommand("op-tpl-del-1", TemplateToolAction.DELETE, name = "工作日午饭")
        )
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, delChallenge.status)

        val delOk = exec.execute(
            session,
            ManageTemplateCommand(
                operationId = "op-tpl-del-ok",
                action = TemplateToolAction.DELETE,
                name = "工作日午饭",
                confirmationId = delChallenge.confirmation!!.confirmationId
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, delOk.status)
        assertTrue(port.templates.isEmpty())
    }

    @Test
    fun manageEventCoversCreateListSettleAndUnsettledDeleteConfirmationGate() = runBlocking {
        val (_, port, exec) = createCapabilityEnv()

        val created = exec.execute(
            session,
            ManageEventCommand(
                operationId = "op-ev-add",
                action = EventToolAction.CREATE,
                title = "周末火锅",
                amountCents = 30_000L,
                participants = listOf("我", "张三", "李四"),
                payerName = "我",
                categoryName = "餐饮美食"
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, created.status)
        assertTrue(created.dataSummary!!.contains("张三"))

        // 未结清活动删除必须触发二次确认
        val unsettledDel = exec.execute(
            session,
            ManageEventCommand("op-ev-del-open", EventToolAction.DELETE, title = "周末火锅")
        )
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, unsettledDel.status)

        // 结清张三和李四后，可直接删除
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, ManageEventCommand("op-ev-settle-1", EventToolAction.SETTLE, title = "周末火锅", counterpartName = "张三")).status
        )
        assertEquals(
            LedgerToolStatus.SUCCEEDED,
            exec.execute(session, ManageEventCommand("op-ev-settle-2", EventToolAction.SETTLE, title = "周末火锅", counterpartName = "李四")).status
        )
        val settledDel = exec.execute(
            session,
            ManageEventCommand("op-ev-del-settled", EventToolAction.DELETE, title = "周末火锅")
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, settledDel.status)
        assertNotNull(port.events.single().event.deletedAtMillis)
    }

    @Test
    fun manageMemorySelfCheckCheckpointAndReconcileWorkDeterministically() = runBlocking {
        val (gw, port, exec) = createCapabilityEnv()

        // 1. 本地习惯记忆：写入、高危拒绝、删除
        val memAdd = exec.execute(session, ManageMemoryCommand("op-mem-1", "以后瑞幸都归到奶茶咖啡"))
        assertEquals(LedgerToolStatus.SUCCEEDED, memAdd.status)
        assertEquals(1, port.memoryRules.size)

        val memHighRisk = exec.execute(session, ManageMemoryCommand("op-mem-2", "以后午饭都记30元"))
        assertEquals(LedgerToolStatus.REJECTED, memHighRisk.status)
        assertEquals("HIGH_RISK_MEMORY_REJECTED", memHighRisk.errorCode)

        val memDel = exec.execute(session, ManageMemoryCommand("op-mem-3", "忘掉瑞幸的分类习惯"))
        assertEquals(LedgerToolStatus.SUCCEEDED, memDel.status)
        assertTrue(port.memoryRules.isEmpty())

        // 2. 创建检查点
        val cp = exec.execute(session, CreateCheckpointCommand("op-cp-1", "批量整理前"))
        assertEquals(LedgerToolStatus.SUCCEEDED, cp.status)
        assertNotNull(cp.checkpointId)
        assertEquals(1, port.checkpoints.size)

        // 3. 账本自检（干净 & 发现异常）
        gw.seedTransaction("dup-1", 3500L, catDining.id, "星巴克", 1_766_500_000_000L)
        gw.seedTransaction("dup-2", 3500L, catDining.id, "星巴克", 1_766_500_010_000L)
        val cleanCheck = exec.execute(session, RunSelfCheckCommand("op-sc-clean"))
        assertEquals(LedgerToolStatus.SUCCEEDED, cleanCheck.status)
        assertTrue(cleanCheck.message!!.contains("未发现结构异常"))

        // 4. 跨来源对账发现重复组
        val rec = exec.execute(session, ReconcileCommand("op-reconcile-1", listOf("dup-1", "dup-2")))
        assertEquals(LedgerToolStatus.SUCCEEDED, rec.status)
        assertTrue(rec.message!!.contains("1 组"))
        assertTrue(rec.dataSummary!!.contains("tx:dup-1"))
        assertTrue(rec.dataSummary!!.contains("tx:dup-2"))

        // 注入一条方向错配的异常流水后自检应检出
        gw.seedTransaction("bad-root", 1000L, catIncome.id, "异常", 1_766_500_020_000L, rootType = RootType.EXPENSE)
        val dirtyCheck = exec.execute(session, RunSelfCheckCommand("op-sc-dirty"))
        assertEquals(LedgerToolStatus.SUCCEEDED, dirtyCheck.status)
        assertTrue(dirtyCheck.dataSummary!!.contains("CATEGORY_DIRECTION_MISMATCH"))
    }

    @Test
    fun mutationBatchBlocksAllInheritedDimensionsOnOffsetRow() = runBlocking {
        val (gw, exec) = createEnv()
        val original = gw.seedTransaction(
            stableId = "orig-dim-1",
            amountCents = 10_000L,
            categoryId = catDining.id,
            merchant = "海底捞",
            occurredAtMillis = 1_766_500_000_000L,
            paymentAccountId = 10L,
            platformId = 20L
        )
        val offset = gw.seedTransaction(
            stableId = "off-dim-1",
            amountCents = 2_000L,
            categoryId = catDining.id,
            merchant = "海底捞",
            occurredAtMillis = 1_766_510_000_000L,
            paymentAccountId = 10L,
            platformId = 20L,
            offsetTargetId = original.id,
            offsetKind = OffsetKind.REFUND
        )

        val offsetRow = (exec.execute(
            session,
            QueryLedgerCommand("op-q-off-dim", LedgerQueryFilter(includeOffsets = true))
        ).queryPayload as LedgerQueryPayload.Candidates).rows.single { it.stableId == offset.stableId }
        val target = RowTarget(offsetRow.stableId, offsetRow.rowDigest)

        val blockedPatches = listOf(
            TransactionPatch(categoryId = FieldUpdate.Set(catTransport.id)),
            TransactionPatch(merchant = FieldUpdate.Set("其他商户")),
            TransactionPatch(platformId = FieldUpdate.Set(21L)),
            TransactionPatch(personId = FieldUpdate.Set(30L)),
            TransactionPatch(ledgerIds = FieldUpdate.Set(listOf(1L, 2L)))
        )
        blockedPatches.forEachIndexed { idx, patch ->
            val res = exec.execute(
                session,
                BulkEditCommand("op-off-block-$idx", BulkTarget.ExactRows(listOf(target)), patch)
            )
            assertEquals("冲减单继承维度修改应被拦截 #$idx", LedgerToolStatus.REJECTED, res.status)
            assertEquals("OFFSET_DIMENSION_READONLY", res.errorCode)
        }

        // 允许修改备注与支付账户
        val allowed = exec.execute(
            session,
            BulkEditCommand(
                "op-off-allow",
                BulkTarget.ExactRows(listOf(target)),
                TransactionPatch(note = FieldUpdate.Set("部分退款说明"), paymentAccountId = FieldUpdate.Set(11L))
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, allowed.status)
        assertEquals("部分退款说明", gw.transactions[offset.id]!!.note)
        assertEquals(11L, gw.transactions[offset.id]!!.paymentAccountId)
    }

    @Test
    fun restoreTransactionPrechecksAtomicallyAndHandlesParentPlusOffsetOrder() = runBlocking {
        val (gw, exec) = createEnv()
        val trashedNormal = gw.seedTransaction(
            stableId = "trash-ok-1",
            amountCents = 2_000L,
            categoryId = catDining.id,
            merchant = "便利店",
            occurredAtMillis = 1_766_500_000_000L,
            deletedAtMillis = 1_766_600_000_000L
        )
        val activeTx = gw.seedTransaction(
            stableId = "active-1",
            amountCents = 3_000L,
            categoryId = catDining.id,
            merchant = "拉面",
            occurredAtMillis = 1_766_500_000_000L
        )
        val trashedEvent = gw.seedTransaction(
            stableId = "trash-evt-1",
            amountCents = 5_000L,
            categoryId = catDining.id,
            merchant = "聚餐",
            occurredAtMillis = 1_766_500_000_000L,
            eventId = 88L,
            deletedAtMillis = 1_766_600_000_000L
        )

        // 1. 第 2 笔不在回收站 / 不存在 / 是活动子单 -> 整批拒绝且第 1 笔不得被部分恢复
        for ((opId, badId, expectedCode) in listOf(
            Triple("op-res-miss", "missing-id", "NOT_FOUND"),
            Triple("op-res-active", activeTx.stableId, "NOT_IN_TRASH"),
            Triple("op-res-evt", trashedEvent.stableId, "EVENT_CHILD_FORBIDDEN")
        )) {
            val res = exec.execute(session, RestoreTransactionCommand(opId, listOf(trashedNormal.stableId, badId)))
            assertEquals(LedgerToolStatus.REJECTED, res.status)
            assertEquals(expectedCode, res.errorCode)
            assertNotNull("失败时前序行必须保持在回收站", gw.transactions[trashedNormal.id]!!.deletedAtMillis)
        }

        // 2. 冲减单的原支出仍在回收站且未同批恢复 -> 整批拒绝且不部分恢复
        val trashedParent = gw.seedTransaction(
            stableId = "trash-parent",
            amountCents = 5_000L,
            categoryId = catDining.id,
            merchant = "书店",
            occurredAtMillis = 1_766_500_000_000L,
            deletedAtMillis = 1_766_600_000_000L
        )
        val trashedOffset = gw.seedTransaction(
            stableId = "trash-offset",
            amountCents = 3_000L,
            categoryId = catDining.id,
            merchant = "书店",
            occurredAtMillis = 1_766_510_000_000L,
            offsetTargetId = trashedParent.id,
            offsetKind = OffsetKind.REFUND,
            deletedAtMillis = 1_766_600_000_000L
        )
        val orphanRestore = exec.execute(
            session,
            RestoreTransactionCommand("op-res-orphan", listOf(trashedNormal.stableId, trashedOffset.stableId))
        )
        assertEquals(LedgerToolStatus.REJECTED, orphanRestore.status)
        assertEquals("OFFSET_TARGET_INVALID", orphanRestore.errorCode)
        assertNotNull(gw.transactions[trashedNormal.id]!!.deletedAtMillis)
        assertNotNull(gw.transactions[trashedOffset.id]!!.deletedAtMillis)

        // 3. 同一批同时恢复两笔冲减超过原支出额度 -> 整批拒绝
        val trashedOffset2 = gw.seedTransaction(
            stableId = "trash-offset-2",
            amountCents = 2_500L,
            categoryId = catDining.id,
            merchant = "书店",
            occurredAtMillis = 1_766_520_000_000L,
            offsetTargetId = trashedParent.id,
            offsetKind = OffsetKind.REFUND,
            deletedAtMillis = 1_766_600_000_000L
        )
        val exceedRestore = exec.execute(
            session,
            RestoreTransactionCommand(
                "op-res-exceed",
                listOf(trashedParent.stableId, trashedOffset.stableId, trashedOffset2.stableId)
            )
        )
        assertEquals(LedgerToolStatus.REJECTED, exceedRestore.status)
        assertEquals("OFFSET_EXCEEDS_REMAINING", exceedRestore.errorCode)
        assertNotNull(gw.transactions[trashedParent.id]!!.deletedAtMillis)

        // 4. 同批恢复原支出及其冲减（即使冲减排在原支出前面）-> 成功且支持整批撤销
        val batchRestore = exec.execute(
            session,
            RestoreTransactionCommand("op-res-pair", listOf(trashedOffset.stableId, trashedParent.stableId))
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, batchRestore.status)
        assertNull(gw.transactions[trashedParent.id]!!.deletedAtMillis)
        assertNull(gw.transactions[trashedOffset.id]!!.deletedAtMillis)

        val undoBatch = exec.execute(
            session,
            UndoOperationCommand("op-undo-res-pair", requireNotNull(batchRestore.undoToken))
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, undoBatch.status)
        assertNotNull(gw.transactions[trashedParent.id]!!.deletedAtMillis)
        assertNotNull(gw.transactions[trashedOffset.id]!!.deletedAtMillis)
    }

    @Test
    fun purgeTrashReplaysIdempotentlyBeforeConsumingConfirmation() = runBlocking {
        val (gw, exec) = createEnv()
        gw.seedTransaction(
            stableId = "trash-idem-1",
            amountCents = 1_200L,
            categoryId = catDining.id,
            merchant = "零食",
            occurredAtMillis = 1_766_500_000_000L,
            deletedAtMillis = 1_766_600_000_000L
        )
        val challenge = exec.execute(session, PurgeTrashCommand("op-purge-req", purgeAll = true))
        assertEquals(LedgerToolStatus.REQUIRES_CONFIRMATION, challenge.status)

        val confirmedCmd = PurgeTrashCommand(
            operationId = "op-purge-idem-1",
            purgeAll = true,
            confirmationId = challenge.confirmation!!.confirmationId
        )
        val first = exec.execute(session, confirmedCmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, first.status)
        assertFalse(first.idempotentReplay)
        assertTrue(gw.transactions.isEmpty())

        // 同 operationId 重试（确认凭证已被消费）必须直接回放成功，不再误报 INVALID_CONFIRMATION
        val replay = exec.execute(session, confirmedCmd)
        assertEquals(LedgerToolStatus.SUCCEEDED, replay.status)
        assertTrue(replay.idempotentReplay)
        assertEquals(first.changes, replay.changes)
    }

    @Test
    fun queryWithIncludeOffsetsFalseHidesOffsetRowsButDeductsOffsetsInAggregatesAndBuckets() = runBlocking {
        val (gw, exec) = createEnv()
        val exp = gw.seedTransaction("exp-1", 10_000L, catDining.id, "星巴克", 1_766_500_000_000L)
        gw.seedTransaction(
            stableId = "off-1",
            amountCents = 3_000L,
            categoryId = catDining.id,
            merchant = "星巴克",
            occurredAtMillis = 1_766_510_000_000L,
            offsetTargetId = exp.id,
            offsetKind = OffsetKind.REFUND
        )

        val agg = exec.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-agg-no-off",
                filter = LedgerQueryFilter(rootKind = LedgerRootKind.EXPENSE, includeOffsets = false),
                mode = LedgerQueryMode.AGGREGATE_ONLY
            )
        )
        val aggPayload = agg.queryPayload as LedgerQueryPayload.Aggregate
        assertEquals(1, aggPayload.matchedOriginalCount)
        assertEquals(7_000L, aggPayload.netAmountCents)
        assertEquals(7_000L, aggPayload.buckets.single().netAmountCents)

        val cand = exec.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-cand-no-off",
                filter = LedgerQueryFilter(rootKind = LedgerRootKind.EXPENSE, includeOffsets = false),
                mode = LedgerQueryMode.CANDIDATE_ROWS
            )
        )
        val candPayload = cand.queryPayload as LedgerQueryPayload.Candidates
        assertEquals(1, candPayload.rows.size)
        assertFalse(candPayload.rows.single().isOffset)

        val snap = exec.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-snap-no-off",
                filter = LedgerQueryFilter(rootKind = LedgerRootKind.EXPENSE, includeOffsets = false),
                mode = LedgerQueryMode.SNAPSHOT_SUMMARY
            )
        )
        val snapPayload = snap.queryPayload as LedgerQueryPayload.SnapshotSummary
        assertEquals(7_000L, snapPayload.netAmountCents)
        assertEquals(7_000L, snapPayload.buckets.single().netAmountCents)
        assertEquals(1, snapPayload.sampleRows.size)
    }

    @Test
    fun parseOffsetKindAndPatchedCategoryClearHandleEdgeCasesStrictly() {
        assertEquals(
            com.tuanji.bookkeeping.core.model.DraftOffsetKind.REFUND,
            LocalLedgerHarnessExecutor.parseOffsetKindOrNull(null)
        )
        assertEquals(
            com.tuanji.bookkeeping.core.model.DraftOffsetKind.REFUND,
            LocalLedgerHarnessExecutor.parseOffsetKindOrNull("")
        )
        assertEquals(
            com.tuanji.bookkeeping.core.model.DraftOffsetKind.REFUND,
            LocalLedgerHarnessExecutor.parseOffsetKindOrNull("REFUND")
        )
        assertEquals(
            com.tuanji.bookkeeping.core.model.DraftOffsetKind.REIMBURSEMENT,
            LocalLedgerHarnessExecutor.parseOffsetKindOrNull("REIMBURSEMENT")
        )
        assertNull(LocalLedgerHarnessExecutor.parseOffsetKindOrNull("CASHBACK"))

        assertEquals(
            CategoryAssignment.Pending(com.tuanji.bookkeeping.core.model.DraftRootType.EXPENSE),
            LocalLedgerHarnessExecutor.resolvePatchedCategoryAssignment(
                update = FieldUpdate.Clear,
                currentCategoryId = catDining.id,
                rootType = com.tuanji.bookkeeping.core.model.DraftRootType.EXPENSE
            )
        )
        assertEquals(
            CategoryAssignment.Pending(com.tuanji.bookkeeping.core.model.DraftRootType.INCOME),
            LocalLedgerHarnessExecutor.resolvePatchedCategoryAssignment(
                update = FieldUpdate.Clear,
                currentCategoryId = catIncome.id,
                rootType = com.tuanji.bookkeeping.core.model.DraftRootType.INCOME
            )
        )
        assertEquals(
            CategoryAssignment.Resolved(catDining.id),
            LocalLedgerHarnessExecutor.resolvePatchedCategoryAssignment(
                update = FieldUpdate.Unchanged,
                currentCategoryId = catDining.id,
                rootType = com.tuanji.bookkeeping.core.model.DraftRootType.EXPENSE
            )
        )
    }

    @Test
    fun datelessQueryAvoidsFullDeletedScanAndSqlPushdownMatchesBruteForceAcrossOffsetScenarios() = runBlocking {
        val travelLedger = LedgerEntity(2L, "旅行账本", "flight", 0xFF26A69A)

        fun seedRichDataset(gw: FakeHarnessGateway): Pair<TransactionEntity, TransactionEntity> {
            gw.ledgers += travelLedger
            // 1. 回收站账单（即使商户与金额命中也绝不可进入查询，且无日期查账不得触发全库含回收站扫描）
            gw.seedTransaction(
                stableId = "trash-starbucks",
                amountCents = 4_500L,
                categoryId = catDining.id,
                merchant = "星巴克",
                occurredAtMillis = 1_766_500_000_000L,
                deletedAtMillis = 1_766_600_000_000L,
                paymentAccountId = 7L,
                platformId = 8L,
                personId = 9L,
                ledgerIds = listOf(1L, 2L)
            )
            // 2. 11 月原支出 + 12 月跨月退款（原支出账户 7，退款单账户 11，验证按账户/平台/关联人/账本/分类/商户过滤都沿用原支出）
            val novOrig = gw.seedTransaction(
                stableId = "nov-orig",
                amountCents = 12_000L,
                categoryId = catDining.id,
                merchant = "星巴克甄选",
                occurredAtMillis = 1_762_000_000_000L,
                note = "请客咖啡",
                paymentAccountId = 7L,
                platformId = 8L,
                personId = 9L,
                ledgerIds = listOf(2L)
            )
            gw.seedTransaction(
                stableId = "dec-refund-for-nov",
                amountCents = 3_000L,
                categoryId = catDining.id,
                merchant = "星巴克甄选",
                occurredAtMillis = 1_766_500_000_000L,
                offsetTargetId = novOrig.id,
                offsetKind = OffsetKind.REFUND,
                paymentAccountId = 11L,
                platformId = 8L,
                personId = 9L,
                ledgerIds = listOf(2L)
            )
            // 3. 原支出 paymentAccountId = null，冲减单 paymentAccountId = 11：过滤 paymentAccountId = 11 绝不能误命中该冲减单
            val nullAccountOrig = gw.seedTransaction(
                stableId = "nov-null-acc-orig",
                amountCents = 8_000L,
                categoryId = catTransport.id,
                merchant = "滴滴出行",
                occurredAtMillis = 1_762_500_000_000L,
                paymentAccountId = null,
                platformId = 12L,
                personId = 15L,
                ledgerIds = listOf(1L)
            )
            gw.seedTransaction(
                stableId = "dec-reimb-null-acc",
                amountCents = 2_000L,
                categoryId = catTransport.id,
                merchant = "滴滴出行",
                occurredAtMillis = 1_766_550_000_000L,
                offsetTargetId = nullAccountOrig.id,
                offsetKind = OffsetKind.REIMBURSEMENT,
                paymentAccountId = 11L,
                platformId = 12L,
                personId = 15L,
                ledgerIds = listOf(1L)
            )
            // 4. 12 月原支出 + 次年 1 月跨月退款（验证半开时间窗 startMillis-only / endMillis-only 下 rowDigest 与改账一致）
            val decOrig = gw.seedTransaction(
                stableId = "dec-orig",
                amountCents = 9_000L,
                categoryId = catCoffee.id,
                merchant = "星巴克",
                occurredAtMillis = 1_766_600_000_000L,
                paymentAccountId = 7L,
                platformId = 8L,
                personId = 9L,
                ledgerIds = listOf(1L, 2L)
            )
            gw.seedTransaction(
                stableId = "jan-refund-for-dec",
                amountCents = 1_500L,
                categoryId = catCoffee.id,
                merchant = "星巴克",
                occurredAtMillis = 1_768_200_000_000L,
                offsetTargetId = decOrig.id,
                offsetKind = OffsetKind.REFUND,
                paymentAccountId = 7L,
                platformId = 8L,
                personId = 9L,
                ledgerIds = listOf(1L, 2L)
            )
            // 5. 收入与活动子单干扰项
            gw.seedTransaction(
                stableId = "dec-income",
                amountCents = 50_000L,
                categoryId = catIncome.id,
                merchant = "公司发薪",
                occurredAtMillis = 1_766_650_000_000L,
                rootType = RootType.INCOME,
                paymentAccountId = 7L,
                ledgerIds = listOf(1L)
            )
            gw.seedTransaction(
                stableId = "dec-event-child",
                amountCents = 6_000L,
                categoryId = catDining.id,
                merchant = "星巴克团建",
                occurredAtMillis = 1_766_700_000_000L,
                eventId = 42L,
                paymentAccountId = 7L,
                ledgerIds = listOf(1L)
            )
            return novOrig to decOrig
        }

        val (gwBaseline, execBaseline) = createEnv()
        seedRichDataset(gwBaseline)

        val (gwSql, execSql) = createEnv()
        gwSql.emulateRoomSqlFilter = true
        val (_, decOrigSql) = seedRichDataset(gwSql)

        // 先验证无日期查账走活跃路径而非 getAllTransactionsIncludingDeleted
        val datelessDefault = execBaseline.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-dateless-default",
                filter = LedgerQueryFilter(merchantKeyword = "星巴克"),
                mode = LedgerQueryMode.CANDIDATE_ROWS
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, datelessDefault.status)
        assertEquals(0, gwBaseline.fullScanCalls)
        assertEquals(1, gwBaseline.activeQueryCalls)
        val defaultRows = (datelessDefault.queryPayload as LedgerQueryPayload.Candidates).rows
        assertFalse(defaultRows.any { it.stableId == "trash-starbucks" })

        val decStart = 1_766_000_000_000L
        val decEnd = 1_767_500_000_000L
        val filters = listOf(
            "dateless-all" to LedgerQueryFilter(),
            "dateless-merchant-starbucks" to LedgerQueryFilter(merchantKeyword = "星巴克"),
            "dec-window-account-7" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, paymentAccountId = 7L),
            "dec-window-account-11-must-not-match-null-parent" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, paymentAccountId = 11L),
            "dec-window-platform-8-no-offsets" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, platformId = 8L, includeOffsets = false),
            "dec-window-person-9" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, personId = 9L),
            "dec-window-ledger-2" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, ledgerId = 2L),
            "dec-window-category-include" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, categoryIds = setOf(catDining.id)),
            "dec-window-category-exclude" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, categoryIds = setOf(catDining.id), excludeCategories = true),
            "dec-window-min-max-original" to LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, minOriginalCents = 10_000L, maxOriginalCents = 15_000L),
            "half-bound-start-only" to LedgerQueryFilter(startMillis = decStart, rootKind = LedgerRootKind.EXPENSE),
            "half-bound-end-only" to LedgerQueryFilter(endMillis = decEnd, rootKind = LedgerRootKind.EXPENSE),
            "include-event-children" to LedgerQueryFilter(includeEventChildren = true, merchantKeyword = "星巴克"),
            "empty-category-include" to LedgerQueryFilter(categoryIds = emptySet(), excludeCategories = false),
            "empty-category-exclude" to LedgerQueryFilter(categoryIds = emptySet(), excludeCategories = true)
        )

        for ((label, filter) in filters) {
            for (mode in listOf(LedgerQueryMode.AGGREGATE_ONLY, LedgerQueryMode.CANDIDATE_ROWS)) {
                val baseRes = execBaseline.execute(session, QueryLedgerCommand("base-$label-$mode", filter, mode))
                val sqlRes = execSql.execute(session, QueryLedgerCommand("sql-$label-$mode", filter, mode))
                assertEquals("status mismatch for $label/$mode", baseRes.status, sqlRes.status)
                assertEquals("payload mismatch for $label/$mode", baseRes.queryPayload, sqlRes.queryPayload)
            }
        }
        assertEquals(0, gwSql.fullScanCalls)
        assertTrue(gwSql.filteredQueryCalls >= filters.size * 2)

        // 明确校验关键业务语义：
        // 1) 12 月窗口按账户 7 查账应命中 11 月原支出产生的 12 月跨月退款，且在 includeOffsets=false 时聚合净额正确扣减该退款
        val decAcc7Agg = execSql.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-verify-dec-acc7-agg",
                filter = LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, paymentAccountId = 7L, includeOffsets = false),
                mode = LedgerQueryMode.AGGREGATE_ONLY
            )
        ).queryPayload as LedgerQueryPayload.Aggregate
        // 12月账户7有效支出：decOrig(9000) - dec-refund-for-nov(3000) = 6000
        assertEquals(6_000L, decAcc7Agg.netAmountCents)
        assertEquals(1, decAcc7Agg.matchedOffsetCount)

        // 2) 12 月窗口按账户 11 查账不得误命中原支出账户为空或为 7 的冲减单
        val decAcc11Rows = (execSql.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-verify-dec-acc11",
                filter = LedgerQueryFilter(startMillis = decStart, endMillis = decEnd, paymentAccountId = 11L),
                mode = LedgerQueryMode.CANDIDATE_ROWS
            )
        ).queryPayload as LedgerQueryPayload.Candidates).rows
        assertTrue(decAcc11Rows.isEmpty())

        // 3) 仅传 endMillis 半开边界查到 12 月原支出时，仍补齐 1 月跨月退款的 rowDigest，后续修改可零冲突提交
        val endOnlyRows = (execSql.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-verify-end-only",
                filter = LedgerQueryFilter(endMillis = decEnd, merchantKeyword = "星巴克", categoryIds = setOf(catCoffee.id)),
                mode = LedgerQueryMode.CANDIDATE_ROWS
            )
        ).queryPayload as LedgerQueryPayload.Candidates).rows
        val decRow = endOnlyRows.single { it.stableId == decOrigSql.stableId }
        assertEquals(1, decRow.linkedOffsetCount)

        val editRes = execSql.execute(
            session,
            BulkEditCommand(
                operationId = "op-edit-half-bound",
                target = BulkTarget.ExactRows(listOf(RowTarget(decRow.stableId, decRow.rowDigest))),
                patch = TransactionPatch(note = FieldUpdate.Set("半开时间窗回写"))
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, editRes.status)
        assertEquals("半开时间窗回写", gwSql.transactions[decOrigSql.id]!!.note)
    }
}

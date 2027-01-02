package com.tuanji.bookkeeping.data.repository

import androidx.room.withTransaction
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
import com.tuanji.bookkeeping.data.local.entity.HarnessOperationEntity
import com.tuanji.bookkeeping.data.local.entity.HarnessQuerySnapshotEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BulkEditCommand
import com.tuanji.bookkeeping.domain.BulkTarget
import com.tuanji.bookkeeping.domain.ConfirmationChallenge
import com.tuanji.bookkeeping.domain.CreateCheckpointCommand
import com.tuanji.bookkeeping.domain.CreateTransactionCommand
import com.tuanji.bookkeeping.domain.DeleteToTrashCommand
import com.tuanji.bookkeeping.domain.FieldUpdate
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.GetTransactionCommand
import com.tuanji.bookkeeping.domain.ImportCsvCommand
import com.tuanji.bookkeeping.domain.LedgerAggregateBucket
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerChange
import com.tuanji.bookkeeping.domain.LedgerConflict
import com.tuanji.bookkeeping.domain.LedgerDigests
import com.tuanji.bookkeeping.domain.LedgerHarness
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.LedgerQueryFilter
import com.tuanji.bookkeeping.domain.LedgerQueryMode
import com.tuanji.bookkeeping.domain.LedgerQueryPayload
import com.tuanji.bookkeeping.domain.LedgerQueryRow
import com.tuanji.bookkeeping.domain.LedgerRootKind
import com.tuanji.bookkeeping.domain.LedgerRowDigestInput
import com.tuanji.bookkeeping.domain.LedgerTimePrecision
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolName
import com.tuanji.bookkeeping.domain.LedgerToolResult
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.ManageAssetCommand
import com.tuanji.bookkeeping.domain.ManageCatalogCommand
import com.tuanji.bookkeeping.domain.ManageEventCommand
import com.tuanji.bookkeeping.domain.ManageMemoryCommand
import com.tuanji.bookkeeping.domain.ManageRecurringCommand
import com.tuanji.bookkeeping.domain.ManageTemplateCommand
import com.tuanji.bookkeeping.domain.PurgeTrashCommand
import com.tuanji.bookkeeping.domain.QueryLedgerCommand
import com.tuanji.bookkeeping.domain.QuerySnapshotRef
import com.tuanji.bookkeeping.domain.ReconcileCommand
import com.tuanji.bookkeeping.domain.RestoreTransactionCommand
import com.tuanji.bookkeeping.domain.RollbackCheckpointCommand
import com.tuanji.bookkeeping.domain.RowTarget
import com.tuanji.bookkeeping.domain.RunSelfCheckCommand
import com.tuanji.bookkeeping.domain.TransactionCreatePayload
import com.tuanji.bookkeeping.domain.TransactionPatch
import com.tuanji.bookkeeping.domain.UndoConflictPolicy
import com.tuanji.bookkeeping.domain.UndoOperationCommand
import com.tuanji.bookkeeping.domain.UpdateTransactionCommand
import com.tuanji.bookkeeping.domain.toDirectionOrNull
import com.tuanji.bookkeeping.domain.toDraftOffsetKind
import com.tuanji.bookkeeping.domain.toDraftRootType
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * Harness 执行器所需的数据访问与事务边界。
 * 生产实现由 [RoomLedgerHarnessGateway] 绑定 Room 与 [TransactionDraftWriter]；
 * 纯 JVM 测试可注入带事务回滚能力的内存网关，直接验证全部并发/幂等/冲突路径。
 */
internal interface LedgerHarnessGateway {
    suspend fun <T> inTransaction(block: suspend () -> T): T
    suspend fun isGrantActive(grant: LedgerAuthorizationGrant): Boolean

    suspend fun findOperation(operationId: String): HarnessOperationEntity?
    suspend fun findOperationByUndoToken(undoToken: String): HarnessOperationEntity?
    suspend fun insertOperation(entity: HarnessOperationEntity)
    suspend fun markUndoConsumed(operationId: String, consumedAtMillis: Long)
    suspend fun trimOperations(keepLimit: Int = 200)

    suspend fun findSnapshot(snapshotId: String): HarnessQuerySnapshotEntity?
    suspend fun saveSnapshot(entity: HarnessQuerySnapshotEntity)
    suspend fun trimSnapshots(keepLimit: Int = 50)

    suspend fun getAllCategories(): List<CategoryEntity>
    suspend fun getAllLedgers(): List<LedgerEntity>
    suspend fun getAllTransactionsIncludingDeleted(): List<TransactionWithDetails>
    /** 仅查询未删除的活跃流水，默认回退至过滤全量接口以兼容已有内存测试网关。 */
    suspend fun getAllActiveTransactionsWithDetails(): List<TransactionWithDetails> =
        getAllTransactionsIncludingDeleted().filter { it.transaction.deletedAtMillis == null }
    /** 时间窗查询下推：优先走 SQL 范围索引，默认回退至内存筛选以兼容已有单测网关。 */
    suspend fun getTransactionsInRange(startMillis: Long, endMillis: Long): List<TransactionWithDetails> =
        getAllActiveTransactionsWithDetails().filter {
            it.transaction.deletedAtMillis == null &&
                it.transaction.occurredAtMillis in startMillis..endMillis
        }
    /**
     * 活跃账单多条件预筛选下推：
     * - 生产 Room 网关覆写为单条 SQL 查询（始终排除回收站，并保留冲减沿用原支出属性语义）；
     * - 默认实现保持对既有内存单测网关的兼容：起止时间齐全时走 [getTransactionsInRange]，否则走 [getAllActiveTransactionsWithDetails]。
     */
    suspend fun getActiveTransactionsFiltered(filter: LedgerQueryFilter): List<TransactionWithDetails> =
        if (filter.startMillis != null && filter.endMillis != null) {
            getTransactionsInRange(filter.startMillis!!, filter.endMillis!!)
        } else {
            getAllActiveTransactionsWithDetails()
        }
    suspend fun getTransactionWithDetailsByStableId(stableId: String): TransactionWithDetails?
    suspend fun getTransactionWithDetailsById(id: Long): TransactionWithDetails?
    suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionWithDetails>

    /** 全项目能力可选端口（目录、资产/订阅、周期、模板、AA、习惯、自检、检查点）。 */
    val capabilityPort: ProjectCapabilityPort? get() = null

    /** 在已有事务内经唯一写入器持久化草稿（learning = null，避免批量整理污染个人习惯）。 */
    suspend fun persistDraftInTransaction(draft: TransactionDraft, nowMillis: Long): Long
    suspend fun softDeleteInTransaction(txId: Long, stableId: String, deletedAtMillis: Long)
    suspend fun restoreInTransaction(txId: Long)
    suspend fun purgeTrashInTransaction(stableIds: List<String>, purgeAll: Boolean): Pair<Int, List<String>>
    suspend fun deleteStaleAttachmentFiles(paths: List<String>)
}

/** Room 生产网关：严格复用 [TransactionDraftWriter.persistInTransaction] 与现有软删/恢复不变量。 */
internal class RoomLedgerHarnessGateway(
    private val db: TuanJiDatabase,
    private val draftWriter: TransactionDraftWriter,
    private val personalMemory: PersonalMemoryStore,
    private val grantChecker: (LedgerAuthorizationGrant) -> Boolean,
    private val attachmentCleaner: suspend (List<String>) -> Unit,
    override val capabilityPort: ProjectCapabilityPort? = null
) : LedgerHarnessGateway {

    override suspend fun <T> inTransaction(block: suspend () -> T): T =
        db.withTransaction { block() }

    override suspend fun isGrantActive(grant: LedgerAuthorizationGrant): Boolean =
        grantChecker(grant)

    override suspend fun findOperation(operationId: String): HarnessOperationEntity? =
        db.harnessDao().getOperationById(operationId)

    override suspend fun findOperationByUndoToken(undoToken: String): HarnessOperationEntity? =
        db.harnessDao().getOperationByUndoToken(undoToken)

    override suspend fun insertOperation(entity: HarnessOperationEntity) =
        db.harnessDao().insertOperation(entity)

    override suspend fun markUndoConsumed(operationId: String, consumedAtMillis: Long) =
        db.harnessDao().markUndoConsumed(operationId, consumedAtMillis)

    override suspend fun trimOperations(keepLimit: Int) =
        db.harnessDao().trimOperations(keepLimit)

    override suspend fun findSnapshot(snapshotId: String): HarnessQuerySnapshotEntity? =
        db.harnessDao().getSnapshotById(snapshotId)

    override suspend fun saveSnapshot(entity: HarnessQuerySnapshotEntity) =
        db.harnessDao().upsertSnapshot(entity)

    override suspend fun trimSnapshots(keepLimit: Int) =
        db.harnessDao().trimSnapshots(keepLimit)

    override suspend fun getAllCategories(): List<CategoryEntity> =
        db.categoryDao().getAllCategories()

    override suspend fun getAllLedgers(): List<LedgerEntity> =
        db.ledgerDao().getAllLedgers()

    override suspend fun getAllTransactionsIncludingDeleted(): List<TransactionWithDetails> =
        db.transactionDao().getAllIncludingDeletedWithDetails()

    override suspend fun getAllActiveTransactionsWithDetails(): List<TransactionWithDetails> =
        db.transactionDao().getAllWithDetails()

    override suspend fun getTransactionsInRange(
        startMillis: Long,
        endMillis: Long
    ): List<TransactionWithDetails> =
        db.transactionDao().getWithDetailsInRange(startMillis, endMillis)

    override suspend fun getActiveTransactionsFiltered(
        filter: LedgerQueryFilter
    ): List<TransactionWithDetails> {
        val catIds = filter.categoryIds
        if (catIds != null && catIds.isEmpty() && !filter.excludeCategories) {
            return emptyList()
        }
        val (categoryFilterMode, sqlCategoryIds) = when {
            catIds == null || catIds.isEmpty() || catIds.size > MAX_SQL_IN_CLAUSE_SIZE ->
                0 to DUMMY_CATEGORY_IDS
            filter.excludeCategories ->
                2 to catIds.toList()
            else ->
                1 to catIds.toList()
        }
        return db.transactionDao().getActiveTransactionsFiltered(
            startMillis = filter.startMillis ?: Long.MIN_VALUE,
            endMillis = filter.endMillis ?: Long.MAX_VALUE,
            includeEventChildren = filter.includeEventChildren,
            rootType = filter.rootKind?.name,
            categoryFilterMode = categoryFilterMode,
            categoryIds = sqlCategoryIds,
            ledgerId = filter.ledgerId,
            paymentAccountId = filter.paymentAccountId,
            platformId = filter.platformId,
            personId = filter.personId,
            minOriginalCents = filter.minOriginalCents,
            maxOriginalCents = filter.maxOriginalCents
        )
    }

    override suspend fun getTransactionWithDetailsByStableId(stableId: String): TransactionWithDetails? {
        val tx = db.transactionDao().getByStableId(stableId) ?: return null
        return db.transactionDao().getWithDetailsByIdIncludingDeleted(tx.id)
    }

    override suspend fun getTransactionWithDetailsById(id: Long): TransactionWithDetails? =
        db.transactionDao().getWithDetailsByIdIncludingDeleted(id)

    override suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionWithDetails> {
        val offsets = db.transactionDao().getActiveOffsetsForTarget(targetId)
        return offsets.mapNotNull { db.transactionDao().getWithDetailsById(it.id) }
    }

    override suspend fun persistDraftInTransaction(draft: TransactionDraft, nowMillis: Long): Long =
        draftWriter.persistInTransaction(draft, learning = null, nowMillis = nowMillis).transactionId

    override suspend fun softDeleteInTransaction(txId: Long, stableId: String, deletedAtMillis: Long) {
        val tx = db.transactionDao().getById(txId)
            ?: throw IllegalStateException("账单不存在")
        if (tx.eventId != null) {
            throw IllegalStateException("活动账单不能单独删除，请在活动详情中整笔删除")
        }
        val linkedCount = db.transactionDao().countActiveOffsetsForTarget(tx.id)
        if (linkedCount > 0) {
            throw IllegalStateException("该支出有 $linkedCount 笔退款/报销冲减，请先删除冲减记录")
        }
        db.transactionDao().softDeleteTransaction(tx.id, deletedAtMillis)
        personalMemory.removeEvidenceForTransaction(stableId.ifBlank { tx.stableId })
    }

    override suspend fun restoreInTransaction(txId: Long) {
        val tx = requireNotNull(db.transactionDao().getById(txId)) { "账单不存在或已被彻底删除" }
        if (tx.eventId != null) {
            throw IllegalStateException("活动账单需在回收站中整笔恢复活动")
        }
        val targetId = tx.offsetTargetId
        if (targetId != null) {
            val target = db.transactionDao().getById(targetId)
            if (target == null || target.deletedAtMillis != null ||
                target.offsetTargetId != null || target.rootType != RootType.EXPENSE || target.eventId != null
            ) {
                throw IllegalStateException("冲减对应的原支出不在有效账单中，无法恢复")
            }
            val activeOffsetSum = db.transactionDao().getActiveOffsetsForTarget(targetId).sumOf { it.amountCents }
            if (activeOffsetSum + tx.amountCents > target.amountCents) {
                throw IllegalStateException("恢复后将超过原支出可冲减额度")
            }
        }
        db.transactionDao().restoreTransaction(txId)
    }

    override suspend fun purgeTrashInTransaction(
        stableIds: List<String>,
        purgeAll: Boolean
    ): Pair<Int, List<String>> {
        if (purgeAll) {
            val attachmentPaths = db.transactionDao().getAttachmentPathsInRecycleBin()
            val deletedEventIds = db.eventDao().getDeletedIds()
            deletedEventIds.forEach { eventId ->
                db.transactionDao().getAllByEvent(eventId).forEach { tx ->
                    personalMemory.removeEvidenceForTransaction(tx.stableId)
                }
                db.transactionDao().hardDeleteByEvent(eventId)
                db.eventDao().hardDeleteEvent(eventId)
            }
            db.transactionDao().getDeletedStableIds().forEach { personalMemory.removeEvidenceForTransaction(it) }
            val count = db.transactionDao().emptyRecycleBin() + deletedEventIds.size
            return count to attachmentPaths
        }
        val attachmentPaths = mutableListOf<String>()
        var deletedCount = 0
        for (stableId in stableIds) {
            val tx = db.transactionDao().getByStableId(stableId)
                ?: throw IllegalStateException("回收站中未找到账单：$stableId")
            if (tx.deletedAtMillis == null) {
                throw IllegalStateException("账单尚未移入回收站，禁止直接彻底删除：$stableId")
            }
            if (tx.eventId != null) {
                throw IllegalStateException("活动账单不能单独彻底删除，请按活动整笔处理")
            }
            attachmentPaths += db.transactionDao().getAttachmentsForTransaction(tx.id).map { it.localPath }
            db.transactionDao().hardDeleteById(tx.id)
            personalMemory.removeEvidenceForTransaction(tx.stableId)
            deletedCount++
        }
        return deletedCount to attachmentPaths
    }

    override suspend fun deleteStaleAttachmentFiles(paths: List<String>) {
        attachmentCleaner(paths)
    }

    private companion object {
        const val MAX_SQL_IN_CLAUSE_SIZE = 500
        val DUMMY_CATEGORY_IDS = listOf(0L)
    }
}

/**
 * H3 本地整本账本执行器。
 * 遵循 docs/design.md §1.1：
 * - 只读查询按需返回聚合、候选行（含 rowDigest）或大范围结果集快照；
 * - 写操作在同一数据库事务内做 operationId 幂等查表、rowDigest 乐观锁校验、统一草稿写入与审计落盘；
 * - 撤销默认遇冲突整批中止并标出冲突行，提供 SKIP_CONFLICTS 部分撤销；
 * - 破坏性操作未携带有效确认凭证一律拦截返回 REQUIRES_CONFIRMATION。
 */
internal class LocalLedgerHarnessExecutor(
    private val gateway: LedgerHarnessGateway,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zoneId: () -> ZoneId = { ZoneId.systemDefault() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) : LedgerHarness {

    private data class PendingConfirmation(
        val tool: LedgerToolName,
        val scopeKey: String,
        val expiresAtMillis: Long
    )

    private val pendingConfirmations = mutableMapOf<String, PendingConfirmation>()

    private val capabilityExecutor: ProjectCapabilityToolExecutor by lazy {
        ProjectCapabilityToolExecutor(
            gateway = gateway,
            confirmationGate = object : HarnessConfirmationGate {
                override fun issueConfirmation(
                    tool: LedgerToolName,
                    scopeKey: String,
                    title: String,
                    summary: String,
                    affectedCount: Int
                ): ConfirmationChallenge = this@LocalLedgerHarnessExecutor.issueConfirmation(
                    tool = tool,
                    scopeKey = scopeKey,
                    title = title,
                    summary = summary,
                    affectedCount = affectedCount
                )

                override fun consumeConfirmation(
                    confirmationId: String,
                    tool: LedgerToolName,
                    scopeKey: String
                ): Boolean = this@LocalLedgerHarnessExecutor.consumeConfirmation(
                    confirmationId = confirmationId,
                    tool = tool,
                    scopeKey = scopeKey
                )
            },
            clock = clock,
            zoneId = zoneId,
            runIdempotentWrite = { session, command, block ->
                runCapabilityWriteTransaction(session, command, block)
            },
            runExternalIoIdempotentWrite = { session, command, block ->
                runExternalIoCapabilityWrite(session, command, block)
            },
            runTemplateApply = { session, command, prepare ->
                executeTemplateApply(session, command, prepare)
            }
        )
    }

    override suspend fun execute(
        session: LedgerHarnessSession,
        command: LedgerToolCommand
    ): LedgerToolResult {
        if (!gateway.isGrantActive(session.authorization)) {
            return rejected(
                command = command,
                errorCode = "UNAUTHORIZED",
                message = "本地整本操作授权未开启或已撤销，请在应用内开启后再试。"
            )
        }

        return when (command) {
            is QueryLedgerCommand -> executeQuery(session, command)
            is GetTransactionCommand -> executeGet(command)
            is CreateTransactionCommand -> executeCreate(session, command)
            is UpdateTransactionCommand -> executeMutationBatch(
                session = session,
                command = command,
                target = BulkTarget.ExactRows(listOf(command.target)),
                patch = command.patch
            )
            is BulkEditCommand -> executeMutationBatch(
                session = session,
                command = command,
                target = command.target,
                patch = command.patch
            )
            is DeleteToTrashCommand -> executeDeleteToTrash(session, command)
            is RestoreTransactionCommand -> executeRestore(session, command)
            is UndoOperationCommand -> executeUndo(session, command)
            is PurgeTrashCommand -> executePurgeTrash(session, command)
            is RollbackCheckpointCommand -> executeRollbackCheckpoint(command)
            is ManageCatalogCommand -> capabilityExecutor.executeCatalog(session, command)
            is ManageAssetCommand -> capabilityExecutor.executeAsset(session, command)
            is ManageRecurringCommand -> capabilityExecutor.executeRecurring(session, command)
            is ManageTemplateCommand -> capabilityExecutor.executeTemplate(session, command)
            is ManageEventCommand -> capabilityExecutor.executeEvent(session, command)
            is ManageMemoryCommand -> capabilityExecutor.executeMemory(session, command)
            is CreateCheckpointCommand -> capabilityExecutor.executeCreateCheckpoint(session, command)
            is RunSelfCheckCommand -> capabilityExecutor.executeRunSelfCheck(command)
            is ReconcileCommand -> capabilityExecutor.executeReconcile(command)
            is ImportCsvCommand -> rejected(
                command = command,
                errorCode = "NOT_IMPLEMENTED",
                message = "CSV 导入请通过导入向导预览确认后执行。"
            )
        }
    }

    // === 只读查询 ===

    private suspend fun executeQuery(
        session: LedgerHarnessSession,
        command: QueryLedgerCommand
    ): LedgerToolResult {
        val categories = gateway.getAllCategories().associateBy { it.id }
        val filter = command.filter
        val hasDateBound = filter.startMillis != null || filter.endMillis != null
        val loadedRows = gateway.getActiveTransactionsFiltered(filter)
        val activeRows = loadedRows.filter { it.transaction.deletedAtMillis == null }
        val byId = loadedRows.associateByTo(mutableMapOf()) { it.transaction.id }
        // 冲减单若命中查询窗/筛选条件但其原支出落在窗外，必须回补原支出到 byId，保证 matchesFilter 与 rowDigest 语义一致
        val missingTargetIds = activeRows
            .mapNotNull { it.transaction.offsetTargetId }
            .filter { it !in byId }
            .distinct()
        for (targetId in missingTargetIds) {
            gateway.getTransactionWithDetailsById(targetId)?.let { byId[targetId] = it }
        }
        val activeOffsetsByTarget = activeRows
            .filter { it.transaction.offsetTargetId != null }
            .groupByTo(mutableMapOf()) { it.transaction.offsetTargetId!! }

        val matched = activeRows
            .filter { matchesFilter(it, command.filter, byId) }
            .sortedWith(compareByDescending<TransactionWithDetails> { it.transaction.occurredAtMillis }.thenByDescending { it.transaction.id })

        // includeOffsets = false 仅隐藏列表中的冲减明细，聚合净额与分类桶必须继续扣减命中的有效冲减
        val aggregateMatched = if (command.filter.includeOffsets) {
            matched
        } else {
            val aggregateFilter = command.filter.copy(includeOffsets = true)
            activeRows.filter { matchesFilter(it, aggregateFilter, byId) }
        }

        val originals = matched.filterNot { LedgerMath.isOffset(it.transaction) }
        val offsets = matched.filter { LedgerMath.isOffset(it.transaction) }
        val aggregateOffsets = aggregateMatched.filter { LedgerMath.isOffset(it.transaction) }
        val scopeLabel = buildScopeLabel(command.filter, categories)
        val summary = LedgerMath.summarize(aggregateMatched.map { it.transaction })
        val netAmountCents = when (command.filter.rootKind) {
            LedgerRootKind.INCOME -> summary.incomeCents
            LedgerRootKind.EXCLUDED -> aggregateMatched.sumOf { it.transaction.amountCents }
            LedgerRootKind.EXPENSE, null -> summary.netExpenseCents
        }
        val buckets = buildCategoryBuckets(aggregateMatched, categories, command.filter.rootKind)

        val resolvedMode = when (command.mode) {
            LedgerQueryMode.AUTO -> when {
                originals.isEmpty() && offsets.isEmpty() -> LedgerQueryMode.AGGREGATE_ONLY
                command.expectedCount != null || originals.size <= AUTO_CANDIDATE_THRESHOLD -> LedgerQueryMode.CANDIDATE_ROWS
                else -> LedgerQueryMode.SNAPSHOT_SUMMARY
            }
            else -> command.mode
        }

        // 带时间边界的下推查询需要输出 rowDigest 时，补齐窗外有效冲减以保证与 computeSingleDigest 摘要一致
        if (hasDateBound && (resolvedMode == LedgerQueryMode.CANDIDATE_ROWS || resolvedMode == LedgerQueryMode.SNAPSHOT_SUMMARY)) {
            for (orig in originals) {
                val fullOffsets = gateway.getActiveOffsetsForTarget(orig.transaction.id)
                if (fullOffsets.isNotEmpty()) {
                    activeOffsetsByTarget[orig.transaction.id] = fullOffsets.toMutableList()
                    fullOffsets.forEach { byId[it.transaction.id] = it }
                }
            }
        }

        val payload: LedgerQueryPayload = when (resolvedMode) {
            LedgerQueryMode.AGGREGATE_ONLY -> LedgerQueryPayload.Aggregate(
                scopeLabel = scopeLabel,
                matchedOriginalCount = originals.size,
                matchedOffsetCount = aggregateOffsets.size,
                netAmountCents = netAmountCents,
                buckets = buckets
            )

            LedgerQueryMode.CANDIDATE_ROWS -> {
                val rows = matched.map { details ->
                    toQueryRow(details, categories, byId, activeOffsetsByTarget)
                }
                val ambiguousReason = when {
                    command.expectedCount != null && originals.size != command.expectedCount ->
                        "实际命中 ${originals.size} 笔原单，与预期的 ${command.expectedCount} 笔不符，请先与用户确认范围。"
                    else -> null
                }
                LedgerQueryPayload.Candidates(
                    scopeLabel = scopeLabel,
                    totalMatchedCount = rows.size,
                    rows = rows,
                    ambiguousReason = ambiguousReason
                )
            }

            LedgerQueryMode.SNAPSHOT_SUMMARY -> {
                val editableOriginals = originals.filter { it.transaction.eventId == null }
                if (editableOriginals.isEmpty()) {
                    LedgerQueryPayload.Aggregate(
                        scopeLabel = scopeLabel,
                        matchedOriginalCount = originals.size,
                        matchedOffsetCount = aggregateOffsets.size,
                        netAmountCents = netAmountCents,
                        buckets = buckets
                    )
                } else {
                    val rowTargets = editableOriginals.map { details ->
                        RowTarget(
                            stableId = details.transaction.stableId,
                            expectedRowDigest = computeRowDigest(details, byId, activeOffsetsByTarget)
                        )
                    }
                    val setDigest = LedgerDigests.setDigest(rowTargets)
                    val snapshotId = "snap_${idGenerator()}"
                    val now = clock()
                    gateway.saveSnapshot(
                        HarnessQuerySnapshotEntity(
                            snapshotId = snapshotId,
                            sessionId = session.sessionId,
                            scopeLabel = scopeLabel,
                            expectedCount = rowTargets.size,
                            setDigest = setDigest,
                            targetsJson = json.encodeToString(rowTargets.map { SerializedRowTarget(it.stableId, it.expectedRowDigest) }),
                            createdAtMillis = now
                        )
                    )
                    gateway.trimSnapshots()
                    val sampleRows = editableOriginals
                        .take(command.sampleLimit)
                        .map { details -> toQueryRow(details, categories, byId, activeOffsetsByTarget) }
                    LedgerQueryPayload.SnapshotSummary(
                        scopeLabel = scopeLabel,
                        snapshot = QuerySnapshotRef(
                            snapshotId = snapshotId,
                            expectedCount = rowTargets.size,
                            setDigest = setDigest
                        ),
                        netAmountCents = netAmountCents,
                        sampleRows = sampleRows,
                        buckets = buckets
                    )
                }
            }

            LedgerQueryMode.AUTO -> error("unreachable")
        }

        return LedgerToolResult(
            operationId = command.operationId,
            tool = command.tool,
            status = LedgerToolStatus.SUCCEEDED,
            queryPayload = payload,
            message = "查询完成：命中 ${originals.size} 笔原单" + if (offsets.isNotEmpty()) "、${offsets.size} 笔冲减" else ""
        )
    }

    private suspend fun executeGet(command: GetTransactionCommand): LedgerToolResult {
        val details = gateway.getTransactionWithDetailsByStableId(command.stableId)
            ?: return rejected(command, "NOT_FOUND", "未找到对应账单：${command.stableId}")
        val categories = gateway.getAllCategories().associateBy { it.id }
        val activeOffsets = if (details.transaction.offsetTargetId == null) {
            gateway.getActiveOffsetsForTarget(details.transaction.id)
        } else {
            emptyList()
        }
        val parentDetails = details.transaction.offsetTargetId?.let { gateway.getTransactionWithDetailsById(it) }
        val byId = buildMap {
            put(details.transaction.id, details)
            if (parentDetails != null) put(parentDetails.transaction.id, parentDetails)
            activeOffsets.forEach { put(it.transaction.id, it) }
        }
        val offsetsMap = if (activeOffsets.isNotEmpty()) mapOf(details.transaction.id to activeOffsets) else emptyMap()
        val row = toQueryRow(details, categories, byId, offsetsMap)
        return LedgerToolResult(
            operationId = command.operationId,
            tool = command.tool,
            status = LedgerToolStatus.SUCCEEDED,
            queryPayload = LedgerQueryPayload.Candidates(
                scopeLabel = "单笔查询",
                totalMatchedCount = 1,
                rows = listOf(row)
            )
        )
    }

    // === 新建普通流水 ===

    private suspend fun executeCreate(
        session: LedgerHarnessSession,
        command: CreateTransactionCommand
    ): LedgerToolResult = executeCreatePayload(
        session = session,
        command = command,
        draftId = command.draftId,
        payload = command.payload
    )

    private suspend fun executeCreatePayload(
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        draftId: String,
        payload: TransactionCreatePayload
    ): LedgerToolResult {
        return runWriteTransaction(session, command) { now ->
            createTransactionInTransaction(
                command = command,
                draftId = draftId,
                payload = payload,
                now = now
            )
        }
    }

    private suspend fun executeTemplateApply(
        session: LedgerHarnessSession,
        command: ManageTemplateCommand,
        prepare: suspend (nowMillis: Long) -> TemplateApplyPreparation
    ): LedgerToolResult {
        return runCapabilityWriteTransactionOutcome(session, command) { now ->
            when (val prep = prepare(now)) {
                is TemplateApplyPreparation.Rejected -> TransactionOutcome.Direct(prep.result)
                is TemplateApplyPreparation.Ready -> createTransactionInTransaction(
                    command = command,
                    draftId = prep.draftId,
                    payload = prep.payload,
                    now = now,
                    onAfterPersist = prep.onAfterPersist,
                    messageOverride = prep.successMessage
                )
            }
        }
    }

    private suspend fun createTransactionInTransaction(
        command: LedgerToolCommand,
        draftId: String,
        payload: TransactionCreatePayload,
        now: Long,
        onAfterPersist: (suspend () -> Unit)? = null,
        messageOverride: String? = null
    ): TransactionOutcome {
        val offsetDetails = payload.offsetTargetStableId?.let { targetUid ->
            gateway.getTransactionWithDetailsByStableId(targetUid)
                ?: return TransactionOutcome.Direct(
                    rejected(command, "OFFSET_TARGET_NOT_FOUND", "关联的原支出不存在：$targetUid")
                )
        }
        val offsetTarget = offsetDetails?.transaction
        if (offsetTarget != null) {
            if (offsetTarget.deletedAtMillis != null) {
                return TransactionOutcome.Direct(
                    rejected(command, "OFFSET_TARGET_DELETED", "关联的原支出已删除，无法冲减")
                )
            }
            if (offsetTarget.rootType != RootType.EXPENSE || offsetTarget.offsetTargetId != null || offsetTarget.eventId != null) {
                return TransactionOutcome.Direct(
                    rejected(command, "OFFSET_TARGET_INVALID", "只能对普通支出做退款/报销冲减")
                )
            }
            val offsetSum = gateway.getActiveOffsetsForTarget(offsetTarget.id).sumOf { it.transaction.amountCents }
            val remaining = offsetTarget.amountCents - offsetSum
            if (payload.amountCents > remaining) {
                return TransactionOutcome.Direct(
                    rejected(command, "OFFSET_EXCEEDS_REMAINING", "冲减金额超过可冲减余额 ${FormatUtils.formatYuan(remaining)}")
                )
            }
        }
        val offsetKind = if (offsetTarget != null) {
            parseOffsetKindOrNull(payload.offsetKind)
                ?: return TransactionOutcome.Direct(
                    rejected(
                        command,
                        "INVALID_ARGUMENT",
                        "不支持的冲减类型「${payload.offsetKind}」，仅支持 REFUND 或 REIMBURSEMENT。"
                    )
                )
        } else null
        val rootType = payload.rootKind.toDraftRootType()
        val categories = gateway.getAllCategories().associateBy { it.id }
        val effectiveCategoryId = offsetTarget?.categoryId ?: payload.categoryId
        val categoryAssignment = if (effectiveCategoryId == null || PendingCategories.isPendingCategoryId(effectiveCategoryId)) {
            CategoryAssignment.Pending(rootType)
        } else {
            val cat = categories[effectiveCategoryId]
                ?: return TransactionOutcome.Direct(
                    rejected(command, "INVALID_CATEGORY", "分类不存在：$effectiveCategoryId")
                )
            // 冲减必须沿用原支出分类；即使该历史分类已归档也允许登记冲减。
            if (cat.isArchived && offsetTarget == null) {
                return TransactionOutcome.Direct(
                    rejected(command, "ARCHIVED_CATEGORY", "分类「${cat.name}」已归档，不能用于新账单")
                )
            }
            if (cat.rootType.toDraftRootType() != rootType) {
                return TransactionOutcome.Direct(
                    rejected(command, "CATEGORY_ROOT_MISMATCH", "分类「${cat.name}」与收支类型不匹配")
                )
            }
            CategoryAssignment.Resolved(cat.id)
        }
        val ledgers = gateway.getAllLedgers().filterNot { it.isArchived }
        val targetLedgerIds = offsetDetails?.ledgers?.map { it.id }.orEmpty()
        val effectiveLedgerIds = (if (offsetTarget != null) targetLedgerIds else emptyList())
            .ifEmpty { payload.ledgerIds }
            .ifEmpty { listOfNotNull(ledgers.firstOrNull { it.isDefault }?.id ?: ledgers.firstOrNull()?.id) }
        val effectiveMerchant = offsetTarget?.merchant ?: payload.merchant
        val effectivePlatformId = if (offsetTarget != null) offsetTarget.platformId else payload.platformId
        val effectiveAccountId = if (offsetTarget != null) payload.paymentAccountId ?: offsetTarget.paymentAccountId else payload.paymentAccountId
        val effectivePersonId = if (offsetTarget != null) offsetTarget.personId else payload.personId
        val draftTime = toDraftTime(payload.occurredAtMillis, payload.timePrecision, zoneId())
        val draft = TransactionDraft(
            draftId = DraftId(draftId),
            source = DraftSource.AI_TEXT,
            status = DraftStatus.CONFIRMED,
            occurredAt = draftTime,
            amountCents = FieldEvidence(payload.amountCents, EvidenceSource.USER_EXPLICIT),
            rootType = FieldEvidence(rootType, EvidenceSource.USER_EXPLICIT),
            direction = FieldEvidence(rootType.toDirectionOrNull(), EvidenceSource.USER_EXPLICIT),
            category = FieldEvidence(categoryAssignment, EvidenceSource.USER_EXPLICIT),
            ledgerIds = FieldEvidence(effectiveLedgerIds, EvidenceSource.USER_EXPLICIT),
            merchant = FieldEvidence(effectiveMerchant, EvidenceSource.USER_EXPLICIT),
            platformId = FieldEvidence(effectivePlatformId, EvidenceSource.USER_EXPLICIT),
            paymentAccountId = FieldEvidence(effectiveAccountId, EvidenceSource.USER_EXPLICIT),
            personId = FieldEvidence(effectivePersonId, EvidenceSource.USER_EXPLICIT),
            note = payload.note,
            offsetTargetId = offsetTarget?.id,
            offsetKind = offsetKind,
            transferAccountId = payload.transferAccountId,
            sourceDraftId = draftId,
            createdByAi = true,
            createdAtMillis = now,
            updatedAtMillis = now
        )

        val savedId = gateway.persistDraftInTransaction(draft, now)
        onAfterPersist?.invoke()
        val savedDetails = requireNotNull(gateway.getTransactionWithDetailsById(savedId)) {
            "新建账单写入后无法回读"
        }
        val afterDigest = computeSingleDigest(savedDetails)
        val undoToken = "undo_${idGenerator()}"
        val offsetLabel = if (offsetKind == com.tuanji.bookkeeping.core.model.DraftOffsetKind.REIMBURSEMENT) "报销" else "退款"
        val defaultMessage = if (offsetTarget != null) {
            "已登记${offsetLabel}冲减 ${FormatUtils.formatYuan(savedDetails.transaction.amountCents)}，关联原支出 ${FormatUtils.formatFullDate(offsetTarget.occurredAtMillis)} ${offsetTarget.merchant.ifBlank { "未命名" }}"
        } else {
            "已新建 1 笔账单"
        }
        val result = LedgerToolResult(
            operationId = command.operationId,
            tool = command.tool,
            status = LedgerToolStatus.SUCCEEDED,
            changes = listOf(
                LedgerChange(
                    entityType = "transaction",
                    entityId = savedDetails.transaction.stableId,
                    beforeDigest = null,
                    afterDigest = afterDigest,
                    summary = if (offsetTarget != null) {
                        "登记${offsetLabel}冲减 ${savedDetails.transaction.merchant.ifBlank { "未命名" }}"
                    } else {
                        "新建账单 ${savedDetails.transaction.merchant.ifBlank { "未命名" }}"
                    }
                )
            ),
            undoToken = undoToken,
            message = messageOverride ?: defaultMessage
        )
        val undoPayload = UndoOperationPayload(
            kind = UndoPayloadKind.CREATED_TRANSACTIONS,
            items = listOf(
                UndoItemRecord(
                    stableId = savedDetails.transaction.stableId,
                    expectedAfterDigest = afterDigest
                )
            )
        )
        return TransactionOutcome.Committed(result, undoToken, undoPayload)
    }

    // === 单笔与批量修改（核心闭环） ===

    private suspend fun executeMutationBatch(
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        target: BulkTarget,
        patch: TransactionPatch
    ): LedgerToolResult {
        return runWriteTransaction(session, command) { now ->
            val targets = when (target) {
                is BulkTarget.ExactRows -> target.targets
                is BulkTarget.Snapshot -> {
                    val snapshot = gateway.findSnapshot(target.ref.snapshotId)
                        ?: return@runWriteTransaction TransactionOutcome.Direct(
                            rejected(command, "SNAPSHOT_NOT_FOUND", "查询快照不存在或已失效，请重新查询后再执行。")
                        )
                    if (snapshot.expectedCount != target.ref.expectedCount || snapshot.setDigest != target.ref.setDigest) {
                        return@runWriteTransaction TransactionOutcome.Direct(
                            rejected(command, "SNAPSHOT_MISMATCH", "查询快照计数或摘要不匹配，已拦截执行。")
                        )
                    }
                    json.decodeFromString<List<SerializedRowTarget>>(snapshot.targetsJson)
                        .map { RowTarget(it.stableId, it.expectedRowDigest) }
                }
            }

            val categories = gateway.getAllCategories().associateBy { it.id }
            val targetCategory = when (val catUpdate = patch.categoryId) {
                is FieldUpdate.Set -> {
                    val found = categories[catUpdate.value]
                        ?: return@runWriteTransaction TransactionOutcome.Direct(
                            rejected(command, "INVALID_CATEGORY", "目标分类不存在：${catUpdate.value}")
                        )
                    if (found.isArchived) {
                        return@runWriteTransaction TransactionOutcome.Direct(
                            rejected(command, "ARCHIVED_CATEGORY", "目标分类「${found.name}」已归档，无法使用")
                        )
                    }
                    found
                }
                FieldUpdate.Unchanged, FieldUpdate.Clear -> null
            }

            // 第一阶段：全部校验（未修改数据库任何一行）
            data class PreparedRow(
                val details: TransactionWithDetails,
                val beforeDigest: String,
                val beforeSnapshot: SerializedTransactionState,
                val updatedDraft: TransactionDraft
            )

            val prepared = mutableListOf<PreparedRow>()
            val conflicts = mutableListOf<LedgerConflict>()

            for (rowTarget in targets) {
                val details = gateway.getTransactionWithDetailsByStableId(rowTarget.stableId)
                if (details == null) {
                    conflicts += LedgerConflict(
                        entityType = "transaction",
                        entityId = rowTarget.stableId,
                        expectedDigest = rowTarget.expectedRowDigest,
                        actualDigest = null,
                        reason = "账单不存在或已被彻底删除"
                    )
                    continue
                }
                val tx = details.transaction
                if (tx.deletedAtMillis != null) {
                    conflicts += LedgerConflict(
                        entityType = "transaction",
                        entityId = rowTarget.stableId,
                        expectedDigest = rowTarget.expectedRowDigest,
                        actualDigest = computeSingleDigest(details),
                        reason = "账单已移入回收站"
                    )
                    continue
                }
                if (tx.eventId != null) {
                    return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(command, "EVENT_CHILD_FORBIDDEN", "活动子账单不能通过普通批量命令修改：${tx.stableId}")
                    )
                }
                val modifiesInheritedOffsetDimension =
                    patch.categoryId !is FieldUpdate.Unchanged ||
                        patch.merchant !is FieldUpdate.Unchanged ||
                        patch.platformId !is FieldUpdate.Unchanged ||
                        patch.personId !is FieldUpdate.Unchanged ||
                        patch.ledgerIds !is FieldUpdate.Unchanged
                if (tx.offsetTargetId != null && modifiesInheritedOffsetDimension) {
                    return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(
                            command,
                            "OFFSET_DIMENSION_READONLY",
                            "冲减单的分类、商户、消费平台、关联人与账本随原支出自动同步，请修改原支出：${tx.stableId}"
                        )
                    )
                }
                if (targetCategory != null && targetCategory.rootType != tx.rootType) {
                    return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(
                            command,
                            "CATEGORY_ROOT_MISMATCH",
                            "目标分类「${targetCategory.name}」的收支类型与账单 ${tx.stableId} 不一致"
                        )
                    )
                }

                val currentDigest = computeSingleDigest(details)
                if (currentDigest != rowTarget.expectedRowDigest) {
                    conflicts += LedgerConflict(
                        entityType = "transaction",
                        entityId = rowTarget.stableId,
                        expectedDigest = rowTarget.expectedRowDigest,
                        actualDigest = currentDigest,
                        reason = "账单内容在查询后已发生变化，为避免覆盖最新值已拦截"
                    )
                    continue
                }

                prepared += PreparedRow(
                    details = details,
                    beforeDigest = currentDigest,
                    beforeSnapshot = details.toSerializedState(),
                    updatedDraft = applyPatchToDraft(details, patch, now, zoneId())
                )
            }

            if (conflicts.isNotEmpty()) {
                return@runWriteTransaction TransactionOutcome.Direct(
                    LedgerToolResult(
                        operationId = command.operationId,
                        tool = command.tool,
                        status = LedgerToolStatus.REJECTED,
                        conflicts = conflicts,
                        errorCode = "VERSION_CONFLICT",
                        message = "发现 ${conflicts.size} 笔账单状态已变化，整批操作已中止（0 笔写入）。"
                    )
                )
            }

            // 第二阶段：单事务原子落库（任意一笔异常将由外层事务整批回滚）
            val changes = mutableListOf<LedgerChange>()
            val undoItems = mutableListOf<UndoItemRecord>()
            var syncedOffsetCount = 0

            for (row in prepared) {
                gateway.persistDraftInTransaction(row.updatedDraft, now)
                val reloaded = requireNotNull(gateway.getTransactionWithDetailsById(row.details.transaction.id)) {
                    "更新账单后无法回读：${row.details.transaction.stableId}"
                }
                val activeOffsets = if (reloaded.transaction.offsetTargetId == null) {
                    gateway.getActiveOffsetsForTarget(reloaded.transaction.id)
                } else {
                    emptyList()
                }
                syncedOffsetCount += activeOffsets.size
                val afterDigest = computeSingleDigest(reloaded)
                changes += LedgerChange(
                    entityType = "transaction",
                    entityId = reloaded.transaction.stableId,
                    beforeDigest = row.beforeDigest,
                    afterDigest = afterDigest,
                    summary = localEditSummary(row.details, reloaded, categories)
                )
                undoItems += UndoItemRecord(
                    stableId = reloaded.transaction.stableId,
                    expectedAfterDigest = afterDigest,
                    restoreState = row.beforeSnapshot
                )
            }

            val undoToken = "undo_${idGenerator()}"
            val offsetNote = if (syncedOffsetCount > 0) "（已联动同步 $syncedOffsetCount 笔关联冲减单）" else ""
            val result = LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.SUCCEEDED,
                changes = changes,
                undoToken = undoToken,
                message = "已更新 ${changes.size} 笔账单$offsetNote"
            )
            val undoPayload = UndoOperationPayload(
                kind = UndoPayloadKind.RESTORE_PREVIOUS_STATE,
                items = undoItems
            )
            TransactionOutcome.Committed(result, undoToken, undoPayload)
        }
    }

    // === 软删入回收站 ===

    private suspend fun executeDeleteToTrash(
        session: LedgerHarnessSession,
        command: DeleteToTrashCommand
    ): LedgerToolResult {
        return runWriteTransaction(session, command) { now ->
            val conflicts = mutableListOf<LedgerConflict>()
            val resolved = mutableListOf<Pair<TransactionWithDetails, String>>()

            for (rowTarget in command.targets) {
                val details = gateway.getTransactionWithDetailsByStableId(rowTarget.stableId)
                if (details == null || details.transaction.deletedAtMillis != null) {
                    conflicts += LedgerConflict(
                        entityType = "transaction",
                        entityId = rowTarget.stableId,
                        expectedDigest = rowTarget.expectedRowDigest,
                        actualDigest = details?.let { computeSingleDigest(it) },
                        reason = if (details == null) "账单不存在" else "账单已在回收站中"
                    )
                    continue
                }
                val digest = computeSingleDigest(details)
                if (digest != rowTarget.expectedRowDigest) {
                    conflicts += LedgerConflict(
                        entityType = "transaction",
                        entityId = rowTarget.stableId,
                        expectedDigest = rowTarget.expectedRowDigest,
                        actualDigest = digest,
                        reason = "账单内容在查询后已发生变化"
                    )
                    continue
                }
                resolved += details to digest
            }

            if (conflicts.isNotEmpty()) {
                return@runWriteTransaction TransactionOutcome.Direct(
                    LedgerToolResult(
                        operationId = command.operationId,
                        tool = command.tool,
                        status = LedgerToolStatus.REJECTED,
                        conflicts = conflicts,
                        errorCode = "VERSION_CONFLICT",
                        message = "发现 ${conflicts.size} 笔账单状态已变化，未执行删除。"
                    )
                )
            }

            val changes = mutableListOf<LedgerChange>()
            val undoItems = mutableListOf<UndoItemRecord>()
            for ((details, beforeDigest) in resolved) {
                gateway.softDeleteInTransaction(details.transaction.id, details.transaction.stableId, now)
                val reloaded = requireNotNull(gateway.getTransactionWithDetailsById(details.transaction.id))
                val afterDigest = computeSingleDigest(reloaded)
                changes += LedgerChange(
                    entityType = "transaction",
                    entityId = details.transaction.stableId,
                    beforeDigest = beforeDigest,
                    afterDigest = afterDigest,
                    summary = "移入回收站"
                )
                undoItems += UndoItemRecord(
                    stableId = details.transaction.stableId,
                    expectedAfterDigest = afterDigest
                )
            }

            val undoToken = "undo_${idGenerator()}"
            val result = LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.SUCCEEDED,
                changes = changes,
                undoToken = undoToken,
                message = "已将 ${changes.size} 笔账单移入 30 天回收站"
            )
            TransactionOutcome.Committed(
                result = result,
                undoToken = undoToken,
                undoPayload = UndoOperationPayload(UndoPayloadKind.RESTORE_FROM_TRASH, undoItems)
            )
        }
    }

    // === 从回收站恢复 ===

    private suspend fun executeRestore(
        session: LedgerHarnessSession,
        command: RestoreTransactionCommand
    ): LedgerToolResult {
        return runWriteTransaction(session, command) { _ ->
            // 第一阶段：完整预检全部目标，任何校验不通过均在零写入前返回，避免 Room 部分提交。
            data class PreparedRestore(
                val details: TransactionWithDetails,
                val beforeDigest: String
            )

            val prepared = mutableListOf<PreparedRestore>()
            for (stableId in command.stableIds) {
                val details = gateway.getTransactionWithDetailsByStableId(stableId)
                    ?: return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(command, "NOT_FOUND", "回收站中未找到账单：$stableId")
                    )
                if (details.transaction.deletedAtMillis == null) {
                    return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(command, "NOT_IN_TRASH", "账单不在回收站中：$stableId")
                    )
                }
                if (details.transaction.eventId != null) {
                    return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(command, "EVENT_CHILD_FORBIDDEN", "活动账单需在回收站中整笔恢复活动：$stableId")
                    )
                }
                prepared += PreparedRestore(
                    details = details,
                    beforeDigest = computeSingleDigest(details)
                )
            }

            val restoringById = prepared.associateBy { it.details.transaction.id }
            val restoringOffsetsByTarget = prepared
                .map { it.details }
                .filter { it.transaction.offsetTargetId != null }
                .groupBy { it.transaction.offsetTargetId!! }

            for ((targetId, restoringOffsets) in restoringOffsetsByTarget) {
                val targetDetails = restoringById[targetId]?.details
                    ?: gateway.getTransactionWithDetailsById(targetId)
                val target = targetDetails?.transaction
                val targetWillBeActive = target != null &&
                    (target.deletedAtMillis == null || target.id in restoringById)
                if (target == null || !targetWillBeActive ||
                    target.offsetTargetId != null || target.rootType != RootType.EXPENSE || target.eventId != null
                ) {
                    return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(
                            command,
                            "OFFSET_TARGET_INVALID",
                            "冲减对应的原支出不在有效账单中，无法恢复：${restoringOffsets.first().transaction.stableId}"
                        )
                    )
                }
                val existingActiveSum = gateway.getActiveOffsetsForTarget(targetId)
                    .sumOf { it.transaction.amountCents }
                val restoringSum = restoringOffsets.sumOf { it.transaction.amountCents }
                if (existingActiveSum + restoringSum > target.amountCents) {
                    val remaining = (target.amountCents - existingActiveSum).coerceAtLeast(0L)
                    return@runWriteTransaction TransactionOutcome.Direct(
                        rejected(
                            command,
                            "OFFSET_EXCEEDS_REMAINING",
                            "恢复后冲减合计将超过原支出可冲减余额 ${FormatUtils.formatYuan(remaining)}"
                        )
                    )
                }
            }

            // 第二阶段：先恢复原单再恢复冲减单，确保依赖约束满足；全部恢复后再计算最终行摘要。
            val restoreOrder = prepared.sortedBy { if (it.details.transaction.offsetTargetId == null) 0 else 1 }
            for (item in restoreOrder) {
                gateway.restoreInTransaction(item.details.transaction.id)
            }

            val afterDigestsByStableId = LinkedHashMap<String, String>(prepared.size)
            for (item in prepared) {
                val reloaded = requireNotNull(gateway.getTransactionWithDetailsById(item.details.transaction.id))
                afterDigestsByStableId[item.details.transaction.stableId] = computeSingleDigest(reloaded)
            }

            val changes = prepared.map { item ->
                val stableId = item.details.transaction.stableId
                LedgerChange(
                    entityType = "transaction",
                    entityId = stableId,
                    beforeDigest = item.beforeDigest,
                    afterDigest = afterDigestsByStableId.getValue(stableId),
                    summary = "从回收站恢复"
                )
            }
            // 撤销恢复时按“先删冲减、再删原单”排序，避免触发“请先删除冲减记录”约束
            val undoItems = prepared
                .sortedBy { if (it.details.transaction.offsetTargetId != null) 0 else 1 }
                .map { item ->
                    val stableId = item.details.transaction.stableId
                    UndoItemRecord(
                        stableId = stableId,
                        expectedAfterDigest = afterDigestsByStableId.getValue(stableId)
                    )
                }

            val undoToken = "undo_${idGenerator()}"
            val result = LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.SUCCEEDED,
                changes = changes,
                undoToken = undoToken,
                message = "已恢复 ${changes.size} 笔账单"
            )
            TransactionOutcome.Committed(
                result = result,
                undoToken = undoToken,
                undoPayload = UndoOperationPayload(UndoPayloadKind.CREATED_TRANSACTIONS, undoItems)
            )
        }
    }

    // === 整批撤销与冲突部分撤销 ===

    private suspend fun executeUndo(
        session: LedgerHarnessSession,
        command: UndoOperationCommand
    ): LedgerToolResult {
        return runWriteTransaction(session, command) { now ->
            val originOp = gateway.findOperationByUndoToken(command.undoToken)
                ?: return@runWriteTransaction TransactionOutcome.Direct(
                    rejected(command, "UNDO_TOKEN_NOT_FOUND", "找不到对应的撤销记录，可能已被清理或已恢复备份。")
                )
            if (originOp.undoConsumedAtMillis != null) {
                return@runWriteTransaction TransactionOutcome.Direct(
                    rejected(command, "UNDO_ALREADY_CONSUMED", "该次操作已经撤销过，不能重复撤销。")
                )
            }
            val payloadJson = originOp.undoPayloadJson
                ?: return@runWriteTransaction TransactionOutcome.Direct(
                    rejected(command, "UNDO_UNAVAILABLE", "该操作没有可恢复的撤销快照。")
                )
            val payload = json.decodeFromString<UndoOperationPayload>(payloadJson)

            val conflicts = mutableListOf<LedgerConflict>()
            val safeItems = mutableListOf<Pair<UndoItemRecord, TransactionWithDetails>>()

            for (item in payload.items) {
                val current = gateway.getTransactionWithDetailsByStableId(item.stableId)
                val currentDigest = current?.let { computeSingleDigest(it) }
                if (current == null || currentDigest != item.expectedAfterDigest) {
                    conflicts += LedgerConflict(
                        entityType = "transaction",
                        entityId = item.stableId,
                        expectedDigest = item.expectedAfterDigest,
                        actualDigest = currentDigest,
                        reason = if (current == null) {
                            "该笔账单已被彻底删除"
                        } else {
                            "该笔账单（或其关联冲减单）在提交后已被修改，为避免覆盖最新值已拦截"
                        }
                    )
                } else {
                    safeItems += item to current
                }
            }

            if (conflicts.isNotEmpty() && command.conflictPolicy == UndoConflictPolicy.ABORT_ON_CONFLICT) {
                val canPartial = safeItems.isNotEmpty()
                val hint = if (canPartial) {
                    "（其余 ${safeItems.size} 笔未改动，可选择仅撤销未改动项）"
                } else {
                    "（全部记录均已被修改，无法自动撤销）"
                }
                return@runWriteTransaction TransactionOutcome.Direct(
                    LedgerToolResult(
                        operationId = command.operationId,
                        tool = command.tool,
                        status = LedgerToolStatus.REJECTED,
                        conflicts = conflicts,
                        canPartiallyUndo = canPartial,
                        errorCode = "UNDO_CONFLICT",
                        message = "发现 ${conflicts.size} 笔账单已被手动修改，整批撤销已中止$hint"
                    )
                )
            }

            if (safeItems.isEmpty()) {
                return@runWriteTransaction TransactionOutcome.Direct(
                    LedgerToolResult(
                        operationId = command.operationId,
                        tool = command.tool,
                        status = LedgerToolStatus.REJECTED,
                        conflicts = conflicts,
                        canPartiallyUndo = false,
                        errorCode = "NOTHING_TO_UNDO",
                        message = "所有目标账单均已变动，没有可安全撤销的记录。"
                    )
                )
            }

            val changes = mutableListOf<LedgerChange>()
            for ((item, currentDetails) in safeItems) {
                val beforeUndoDigest = item.expectedAfterDigest
                when (payload.kind) {
                    UndoPayloadKind.RESTORE_PREVIOUS_STATE -> {
                        val state = requireNotNull(item.restoreState) { "撤销快照缺少改前状态" }
                        val restoreDraft = state.toRestoreDraft(currentDetails.transaction.id, now, zoneId())
                        gateway.persistDraftInTransaction(restoreDraft, now)
                        val restored = requireNotNull(gateway.getTransactionWithDetailsById(currentDetails.transaction.id))
                        changes += LedgerChange(
                            entityType = "transaction",
                            entityId = item.stableId,
                            beforeDigest = beforeUndoDigest,
                            afterDigest = computeSingleDigest(restored),
                            summary = "已恢复改前状态"
                        )
                    }

                    UndoPayloadKind.CREATED_TRANSACTIONS -> {
                        gateway.softDeleteInTransaction(
                            currentDetails.transaction.id,
                            currentDetails.transaction.stableId,
                            now
                        )
                        val trashed = requireNotNull(gateway.getTransactionWithDetailsById(currentDetails.transaction.id))
                        changes += LedgerChange(
                            entityType = "transaction",
                            entityId = item.stableId,
                            beforeDigest = beforeUndoDigest,
                            afterDigest = computeSingleDigest(trashed),
                            summary = "已撤回并移入回收站"
                        )
                    }

                    UndoPayloadKind.RESTORE_FROM_TRASH -> {
                        gateway.restoreInTransaction(currentDetails.transaction.id)
                        val restored = requireNotNull(gateway.getTransactionWithDetailsById(currentDetails.transaction.id))
                        changes += LedgerChange(
                            entityType = "transaction",
                            entityId = item.stableId,
                            beforeDigest = beforeUndoDigest,
                            afterDigest = computeSingleDigest(restored),
                            summary = "已从回收站恢复"
                        )
                    }
                }
            }

            gateway.markUndoConsumed(originOp.operationId, now)
            val skippedIds = conflicts.map { it.entityId }
            val msg = if (skippedIds.isEmpty()) {
                "已整批撤销 ${changes.size} 笔变更"
            } else {
                "已撤销未改动的 ${changes.size} 笔，跳过 ${skippedIds.size} 笔已手动修改的账单"
            }
            val result = LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.SUCCEEDED,
                changes = changes,
                skippedConflictIds = skippedIds,
                message = msg
            )
            TransactionOutcome.Committed(result, undoToken = null, undoPayload = null)
        }
    }

    // === 破坏性操作拦截 ===

    private suspend fun executePurgeTrash(
        session: LedgerHarnessSession,
        command: PurgeTrashCommand
    ): LedgerToolResult {
        // 先查幂等表：同 operationId 重试时直接回放原结果，避免因确认凭证已消费而误报 INVALID_CONFIRMATION
        val existing = gateway.findOperation(command.operationId)
        if (existing != null) {
            if (existing.tool != command.tool.name) {
                return rejected(
                    command,
                    "OPERATION_ID_CONFLICT",
                    "operationId 已被其他命令占用：${command.operationId}"
                )
            }
            if (existing.status == LedgerToolStatus.SUCCEEDED.name) {
                return decodeReplayResult(existing.resultJson)
            }
        }
        val scopeKey = if (command.purgeAll) "ALL" else command.stableIds.sorted().joinToString(",")
        val confirmationId = command.confirmationId
        if (confirmationId == null) {
            val allTrash = gateway.getAllTransactionsIncludingDeleted().filter { it.transaction.deletedAtMillis != null }
            val affected = if (command.purgeAll) {
                allTrash.size
            } else {
                val idSet = command.stableIds.toSet()
                allTrash.count { it.transaction.stableId in idSet }
            }
            val challenge = issueConfirmation(
                tool = command.tool,
                scopeKey = scopeKey,
                title = if (command.purgeAll) "清空回收站" else "彻底删除回收站账单",
                summary = if (command.purgeAll) {
                    "将永久删除回收站内共 $affected 笔账单及私有附件，删除后无法恢复。"
                } else {
                    "将永久删除选中的 $affected 笔账单及私有附件，删除后无法恢复。"
                },
                affectedCount = affected
            )
            return LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.REQUIRES_CONFIRMATION,
                confirmation = challenge,
                message = "该操作不可逆，需要用户在原生弹窗中二次确认。"
            )
        }

        if (!consumeConfirmation(confirmationId, command.tool, scopeKey)) {
            return rejected(command, "INVALID_CONFIRMATION", "破坏性操作确认凭证无效、已过期或与当前操作范围不匹配。")
        }

        var staleAttachments: List<String> = emptyList()
        val result = runWriteTransaction(session, command) { _ ->
            val (deletedCount, paths) = gateway.purgeTrashInTransaction(command.stableIds, command.purgeAll)
            staleAttachments = paths
            val res = LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.SUCCEEDED,
                changes = listOf(
                    LedgerChange(
                        entityType = "recycle_bin",
                        entityId = scopeKey,
                        beforeDigest = null,
                        afterDigest = null,
                        summary = "永久删除 $deletedCount 笔"
                    )
                ),
                message = "已永久删除 $deletedCount 笔回收站记录"
            )
            TransactionOutcome.Committed(res, undoToken = null, undoPayload = null)
        }
        if (result.status == LedgerToolStatus.SUCCEEDED && !result.idempotentReplay && staleAttachments.isNotEmpty()) {
            gateway.deleteStaleAttachmentFiles(staleAttachments)
        }
        return result
    }

    private fun executeRollbackCheckpoint(command: RollbackCheckpointCommand): LedgerToolResult {
        val scopeKey = command.checkpointId
        val confirmationId = command.confirmationId
        if (confirmationId == null) {
            val challenge = issueConfirmation(
                tool = command.tool,
                scopeKey = scopeKey,
                title = "回滚至历史检查点",
                summary = "回滚至检查点「${command.checkpointId}」会覆盖其后的全部账本变更，需用户原生确认。",
                affectedCount = 0
            )
            return LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.REQUIRES_CONFIRMATION,
                confirmation = challenge,
                message = "回滚检查点会覆盖后续编辑，需要用户在原生弹窗中二次确认。"
            )
        }
        if (!consumeConfirmation(confirmationId, command.tool, scopeKey)) {
            return rejected(command, "INVALID_CONFIRMATION", "检查点回滚确认凭证无效或已过期。")
        }
        return rejected(command, "NOT_IMPLEMENTED", "检查点快照回滚将在后续阶段接入本地安全快照系统。")
    }

    // === 事务与幂等框架 ===

    private sealed interface TransactionOutcome {
        data class Direct(val result: LedgerToolResult) : TransactionOutcome
        data class Committed(
            val result: LedgerToolResult,
            val undoToken: String?,
            val undoPayload: UndoOperationPayload?
        ) : TransactionOutcome
    }

    /**
     * 含磁盘 I/O 的幂等能力写（如安全检查点）：
     * 先查幂等表直接回放；仅新操作在事务外执行磁盘 I/O，再短事务写入 harness_operations，避免事务锁跨磁盘 I/O。
     */
    private suspend fun runExternalIoCapabilityWrite(
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        block: suspend () -> LedgerToolResult
    ): LedgerToolResult {
        val existing = gateway.findOperation(command.operationId)
        if (existing != null) {
            if (existing.tool != command.tool.name) {
                return rejected(
                    command,
                    "OPERATION_ID_CONFLICT",
                    "operationId 已被其他命令占用：${command.operationId}"
                )
            }
            if (existing.status == LedgerToolStatus.SUCCEEDED.name) {
                return decodeReplayResult(existing.resultJson)
            }
        }
        val ioResult = runCatchingCancellable { block() }.getOrElse { ex ->
            return when (ex) {
                is IllegalArgumentException, is IllegalStateException -> rejected(
                    command,
                    "DOMAIN_REJECTED",
                    ex.message?.takeIf { it.isNotBlank() } ?: "参数或当前状态不满足业务约束。"
                )
                else -> LedgerToolResult(
                    operationId = command.operationId,
                    tool = command.tool,
                    status = LedgerToolStatus.FAILED,
                    errorCode = "EXECUTION_FAILED",
                    message = ex.message?.takeIf { it.isNotBlank() } ?: "执行失败。"
                )
            }
        }
        if (ioResult.status != LedgerToolStatus.SUCCEEDED) return ioResult
        return runCapabilityWriteTransaction(session, command) { ioResult }
    }

    private suspend fun runCapabilityWriteTransaction(
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        block: suspend () -> LedgerToolResult
    ): LedgerToolResult = runCapabilityWriteTransactionOutcome(session, command) { _ ->
        val result = block()
        if (result.status == LedgerToolStatus.SUCCEEDED) {
            TransactionOutcome.Committed(result, undoToken = null, undoPayload = null)
        } else {
            TransactionOutcome.Direct(result)
        }
    }

    private suspend fun runCapabilityWriteTransactionOutcome(
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        body: suspend (nowMillis: Long) -> TransactionOutcome
    ): LedgerToolResult {
        return runCatchingCancellable {
            gateway.inTransaction {
                val existing = gateway.findOperation(command.operationId)
                if (existing != null) {
                    if (existing.tool != command.tool.name) {
                        return@inTransaction rejected(
                            command,
                            "OPERATION_ID_CONFLICT",
                            "operationId 已被其他命令占用：${command.operationId}"
                        )
                    }
                    if (existing.status == LedgerToolStatus.SUCCEEDED.name) {
                        return@inTransaction decodeReplayResult(existing.resultJson)
                    }
                }

                val now = clock()
                when (val outcome = body(now)) {
                    is TransactionOutcome.Direct -> outcome.result
                    is TransactionOutcome.Committed -> {
                        gateway.insertOperation(
                            HarnessOperationEntity(
                                operationId = command.operationId,
                                sessionId = session.sessionId,
                                grantId = session.authorization.grantId,
                                tool = command.tool.name,
                                status = outcome.result.status.name,
                                undoToken = outcome.undoToken,
                                undoConsumedAtMillis = null,
                                resultJson = encodeResult(outcome.result),
                                undoPayloadJson = outcome.undoPayload?.let { json.encodeToString(it) },
                                createdAtMillis = now
                            )
                        )
                        gateway.trimOperations()
                        outcome.result
                    }
                }
            }
        }.getOrElse { ex ->
            when (ex) {
                is IllegalArgumentException, is IllegalStateException -> rejected(
                    command,
                    "DOMAIN_REJECTED",
                    ex.message?.takeIf { it.isNotBlank() } ?: "参数或当前状态不满足业务约束。"
                )
                else -> LedgerToolResult(
                    operationId = command.operationId,
                    tool = command.tool,
                    status = LedgerToolStatus.FAILED,
                    errorCode = "TRANSACTION_FAILED",
                    message = ex.message?.takeIf { it.isNotBlank() } ?: "执行失败，事务已完整回滚。"
                )
            }
        }
    }

    private suspend fun runWriteTransaction(
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        body: suspend (nowMillis: Long) -> TransactionOutcome
    ): LedgerToolResult {
        return runCatchingCancellable {
            gateway.inTransaction {
                val existing = gateway.findOperation(command.operationId)
                if (existing != null) {
                    if (existing.tool != command.tool.name) {
                        return@inTransaction rejected(
                            command,
                            "OPERATION_ID_CONFLICT",
                            "operationId 已被其他命令占用：${command.operationId}"
                        )
                    }
                    if (existing.status == LedgerToolStatus.SUCCEEDED.name) {
                        return@inTransaction decodeReplayResult(existing.resultJson)
                    }
                }

                val now = clock()
                when (val outcome = body(now)) {
                    is TransactionOutcome.Direct -> outcome.result
                    is TransactionOutcome.Committed -> {
                        gateway.insertOperation(
                            HarnessOperationEntity(
                                operationId = command.operationId,
                                sessionId = session.sessionId,
                                grantId = session.authorization.grantId,
                                tool = command.tool.name,
                                status = outcome.result.status.name,
                                undoToken = outcome.undoToken,
                                undoConsumedAtMillis = null,
                                resultJson = encodeResult(outcome.result),
                                undoPayloadJson = outcome.undoPayload?.let { json.encodeToString(it) },
                                createdAtMillis = now
                            )
                        )
                        gateway.trimOperations()
                        outcome.result
                    }
                }
            }
        }.getOrElse { ex ->
            LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.FAILED,
                errorCode = "TRANSACTION_FAILED",
                message = ex.message?.takeIf { it.isNotBlank() } ?: "执行失败，事务已完整回滚。"
            )
        }
    }

    // === 确认挑战管理 ===

    private fun issueConfirmation(
        tool: LedgerToolName,
        scopeKey: String,
        title: String,
        summary: String,
        affectedCount: Int
    ): ConfirmationChallenge {
        val now = clock()
        val id = "cfm_${idGenerator()}"
        synchronized(pendingConfirmations) {
            pendingConfirmations.entries.removeAll { it.value.expiresAtMillis <= now }
            pendingConfirmations[id] = PendingConfirmation(
                tool = tool,
                scopeKey = scopeKey,
                expiresAtMillis = now + CONFIRMATION_TTL_MILLIS
            )
        }
        return ConfirmationChallenge(
            confirmationId = id,
            title = title,
            summary = summary,
            affectedCount = affectedCount,
            irreversible = true
        )
    }

    private fun consumeConfirmation(
        confirmationId: String,
        tool: LedgerToolName,
        scopeKey: String
    ): Boolean {
        val now = clock()
        synchronized(pendingConfirmations) {
            pendingConfirmations.entries.removeAll { it.value.expiresAtMillis <= now }
            val pending = pendingConfirmations[confirmationId] ?: return false
            if (pending.tool != tool || pending.scopeKey != scopeKey) return false
            pendingConfirmations.remove(confirmationId)
            return true
        }
    }

    // === 查询筛选、分桶与摘要 ===

    private fun matchesFilter(
        details: TransactionWithDetails,
        filter: LedgerQueryFilter,
        byId: Map<Long, TransactionWithDetails>
    ): Boolean {
        val tx = details.transaction
        if (!filter.includeEventChildren && tx.eventId != null) return false
        val isOffset = LedgerMath.isOffset(tx)
        if (!filter.includeOffsets && isOffset) return false
        if (filter.startMillis != null && tx.occurredAtMillis < filter.startMillis!!) return false
        if (filter.endMillis != null && tx.occurredAtMillis > filter.endMillis!!) return false

        val source = if (isOffset) byId[tx.offsetTargetId] ?: details else details
        val srcTx = source.transaction
        if (filter.rootKind != null && tx.rootType.toLedgerRootKind() != filter.rootKind) return false
        if (filter.categoryIds != null) {
            val inSet = srcTx.categoryId in filter.categoryIds!!
            if (inSet == filter.excludeCategories) return false
        }
        if (filter.ledgerId != null && source.ledgers.none { it.id == filter.ledgerId }) return false
        if (filter.paymentAccountId != null && srcTx.paymentAccountId != filter.paymentAccountId) return false
        if (filter.platformId != null && srcTx.platformId != filter.platformId) return false
        if (filter.personId != null && srcTx.personId != filter.personId) return false
        if (filter.minOriginalCents != null && srcTx.amountCents < filter.minOriginalCents!!) return false
        if (filter.maxOriginalCents != null && srcTx.amountCents > filter.maxOriginalCents!!) return false
        if (!filter.merchantKeyword.isNullOrBlank()) {
            val kw = BillFingerprint.normalizeMerchant(filter.merchantKeyword!!)
            val merchantNorm = BillFingerprint.normalizeMerchant(srcTx.merchant)
            val noteNorm = BillFingerprint.normalizeMerchant(srcTx.note)
            if (filter.exactMerchant) {
                if (merchantNorm != kw) return false
            } else {
                // 反向包含仅允许有区分度的商户名（中文 ≥2 字或纯 ASCII ≥4 字符），防止单字/短符号商户（如 "A"、"º"、"/"）污染任意查询。
                val allowReverseMerchant = merchantNorm.length >= 2 &&
                    (merchantNorm.any { it.code > 127 } || merchantNorm.length >= 4)
                val merchantHit = merchantNorm.isNotBlank() &&
                    (merchantNorm.contains(kw) || (allowReverseMerchant && kw.contains(merchantNorm)))
                val noteHit = noteNorm.isNotBlank() && noteNorm.contains(kw)
                if (!merchantHit && !noteHit) return false
            }
        }
        return true
    }

    private fun buildCategoryBuckets(
        rows: List<TransactionWithDetails>,
        categories: Map<Long, CategoryEntity>,
        rootKind: LedgerRootKind?
    ): List<LedgerAggregateBucket> {
        return rows.groupBy { it.transaction.categoryId }.map { (catId, group) ->
            val label = categories[catId]?.name ?: categoryFallbackName(catId)
            val originalCount = group.count { !LedgerMath.isOffset(it.transaction) }
            val sums = LedgerMath.summarize(group.map { it.transaction })
            val net = when (rootKind) {
                LedgerRootKind.INCOME -> sums.incomeCents
                LedgerRootKind.EXCLUDED -> group.sumOf { it.transaction.amountCents }
                LedgerRootKind.EXPENSE, null -> sums.netExpenseCents
            }
            LedgerAggregateBucket(
                key = "cat_$catId",
                label = label,
                count = originalCount,
                netAmountCents = net
            )
        }.sortedByDescending { kotlin.math.abs(it.netAmountCents) }
    }

    private fun buildScopeLabel(
        filter: LedgerQueryFilter,
        categories: Map<Long, CategoryEntity>
    ): String {
        val parts = mutableListOf<String>()
        filter.rootKind?.let {
            parts += when (it) {
                LedgerRootKind.EXPENSE -> "支出"
                LedgerRootKind.INCOME -> "收入"
                LedgerRootKind.EXCLUDED -> "不计收支"
            }
        }
        filter.merchantKeyword?.takeIf { it.isNotBlank() }?.let { parts += "含「$it」" }
        filter.categoryIds?.takeIf { it.isNotEmpty() }?.let { ids ->
            val names = ids.map { categories[it]?.name ?: categoryFallbackName(it) }.distinct().take(3)
            parts += if (filter.excludeCategories) "排除${names.joinToString("、")}" else names.joinToString("、")
        }
        return if (parts.isEmpty()) "全部匹配账单" else parts.joinToString(" · ")
    }

    private suspend fun computeSingleDigest(details: TransactionWithDetails): String {
        val activeOffsets = if (details.transaction.offsetTargetId == null) {
            gateway.getActiveOffsetsForTarget(details.transaction.id)
        } else {
            emptyList()
        }
        val parentDetails = details.transaction.offsetTargetId?.let { gateway.getTransactionWithDetailsById(it) }
        val byId = buildMap {
            put(details.transaction.id, details)
            if (parentDetails != null) put(parentDetails.transaction.id, parentDetails)
            activeOffsets.forEach { put(it.transaction.id, it) }
        }
        val offsetsMap = if (activeOffsets.isNotEmpty()) mapOf(details.transaction.id to activeOffsets) else emptyMap()
        return computeRowDigest(details, byId, offsetsMap)
    }

    private fun computeRowDigest(
        details: TransactionWithDetails,
        byId: Map<Long, TransactionWithDetails>,
        activeOffsetsByTarget: Map<Long, List<TransactionWithDetails>>
    ): String {
        val tx = details.transaction
        val linkedDigests = if (tx.offsetTargetId == null) {
            activeOffsetsByTarget[tx.id].orEmpty().map { off ->
                LedgerDigests.rowDigest(toDigestInput(off, byId, emptyList()))
            }
        } else {
            emptyList()
        }
        return LedgerDigests.rowDigest(toDigestInput(details, byId, linkedDigests))
    }

    private fun toDigestInput(
        details: TransactionWithDetails,
        byId: Map<Long, TransactionWithDetails>,
        linkedOffsetDigests: List<String>
    ): LedgerRowDigestInput {
        val tx = details.transaction
        val offsetTargetStableId = tx.offsetTargetId?.let { byId[it]?.transaction?.stableId ?: "id:$it" }
        return LedgerRowDigestInput(
            stableId = tx.stableId,
            rootKind = tx.rootType.toLedgerRootKind(),
            amountCents = tx.amountCents,
            categoryId = tx.categoryId,
            occurredAtMillis = tx.occurredAtMillis,
            merchant = tx.merchant,
            note = tx.note,
            ledgerIds = details.ledgers.map { it.id },
            paymentAccountId = tx.paymentAccountId,
            transferAccountId = tx.transferAccountId,
            platformId = tx.platformId,
            personId = tx.personId,
            deletedAtMillis = tx.deletedAtMillis,
            eventId = tx.eventId,
            offsetTargetStableId = offsetTargetStableId,
            offsetKind = tx.offsetKind?.name,
            linkedOffsetDigests = linkedOffsetDigests
        )
    }

    private fun toQueryRow(
        details: TransactionWithDetails,
        categories: Map<Long, CategoryEntity>,
        byId: Map<Long, TransactionWithDetails>,
        activeOffsetsByTarget: Map<Long, List<TransactionWithDetails>>
    ): LedgerQueryRow {
        val tx = details.transaction
        val precision = when {
            tx.paymentTimeMillis != null && tx.paymentMinuteOnly -> LedgerTimePrecision.MINUTE
            tx.paymentTimeMillis != null -> LedgerTimePrecision.SECOND
            else -> LedgerTimePrecision.MINUTE
        }
        return LedgerQueryRow(
            stableId = tx.stableId,
            rowDigest = computeRowDigest(details, byId, activeOffsetsByTarget),
            rootKind = tx.rootType.toLedgerRootKind(),
            amountCents = tx.amountCents,
            occurredAtMillis = tx.occurredAtMillis,
            timePrecision = precision,
            categoryId = tx.categoryId,
            categoryName = categories[tx.categoryId]?.name ?: categoryFallbackName(tx.categoryId),
            merchant = tx.merchant,
            note = tx.note,
            isOffset = LedgerMath.isOffset(tx),
            isEventChild = tx.eventId != null,
            linkedOffsetCount = activeOffsetsByTarget[tx.id]?.size ?: 0
        )
    }

    private fun applyPatchToDraft(
        details: TransactionWithDetails,
        patch: TransactionPatch,
        nowMillis: Long,
        zone: ZoneId
    ): TransactionDraft {
        val tx = details.transaction
        val rootType = tx.rootType.toDraftRootType()
        val categoryAssignment = resolvePatchedCategoryAssignment(
            update = patch.categoryId,
            currentCategoryId = tx.categoryId,
            rootType = rootType
        )
        val nextAmount = when (val u = patch.amountCents) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Unchanged, FieldUpdate.Clear -> tx.amountCents
        }
        val nextOccurred = when (val u = patch.occurredAtMillis) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Unchanged, FieldUpdate.Clear -> tx.occurredAtMillis
        }
        val nextPrecision = when (val u = patch.timePrecision) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Unchanged, FieldUpdate.Clear -> LedgerTimePrecision.SECOND
        }
        val nextMerchant = when (val u = patch.merchant) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Clear -> ""
            FieldUpdate.Unchanged -> tx.merchant
        }
        val nextNote = when (val u = patch.note) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Clear -> ""
            FieldUpdate.Unchanged -> tx.note
        }
        val nextLedgers = when (val u = patch.ledgerIds) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Clear -> emptyList()
            FieldUpdate.Unchanged -> details.ledgers.map { it.id }
        }
        val nextAccount = when (val u = patch.paymentAccountId) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Clear -> null
            FieldUpdate.Unchanged -> tx.paymentAccountId
        }
        val nextPlatform = when (val u = patch.platformId) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Clear -> null
            FieldUpdate.Unchanged -> tx.platformId
        }
        val nextPerson = when (val u = patch.personId) {
            is FieldUpdate.Set -> u.value
            FieldUpdate.Clear -> null
            FieldUpdate.Unchanged -> tx.personId
        }
        return TransactionDraft(
            draftId = DraftId("harness_edit_${tx.stableId}"),
            source = DraftSource.AI_TEXT,
            sourceRef = tx.orderRef,
            status = DraftStatus.CONFIRMED,
            occurredAt = toDraftTime(nextOccurred, nextPrecision, zone),
            amountCents = FieldEvidence(nextAmount, EvidenceSource.USER_EXPLICIT),
            rootType = FieldEvidence(rootType, EvidenceSource.USER_EXPLICIT),
            direction = FieldEvidence(rootType.toDirectionOrNull(), EvidenceSource.USER_EXPLICIT),
            category = FieldEvidence(categoryAssignment, EvidenceSource.USER_EXPLICIT),
            ledgerIds = FieldEvidence(nextLedgers, EvidenceSource.USER_EXPLICIT),
            merchant = FieldEvidence(nextMerchant, EvidenceSource.USER_EXPLICIT),
            platformId = FieldEvidence(nextPlatform, EvidenceSource.USER_EXPLICIT),
            paymentAccountId = FieldEvidence(nextAccount, EvidenceSource.USER_EXPLICIT),
            personId = FieldEvidence(nextPerson, EvidenceSource.USER_EXPLICIT),
            note = nextNote,
            mood = tx.mood,
            amortizationItemId = tx.amortizationItemId,
            offsetTargetId = tx.offsetTargetId,
            offsetKind = tx.offsetKind?.toDraftOffsetKind(),
            transferAccountId = tx.transferAccountId,
            attachmentPaths = details.attachments.sortedBy { it.sortOrder }.map { it.localPath },
            existingTransactionId = tx.id,
            stableId = tx.stableId,
            sourceDraftId = tx.sourceDraftId,
            paymentTimeMillis = tx.paymentTimeMillis,
            paymentMinuteOnly = tx.paymentMinuteOnly,
            captureScene = tx.captureScene,
            createdByAi = tx.createdByAi,
            createdAtMillis = tx.createdAtMillis,
            updatedAtMillis = nowMillis
        )
    }

    private fun rejected(
        command: LedgerToolCommand,
        errorCode: String,
        message: String
    ): LedgerToolResult = LedgerToolResult(
        operationId = command.operationId,
        tool = command.tool,
        status = LedgerToolStatus.REJECTED,
        errorCode = errorCode,
        message = message
    )

    // === 序列化结构 ===

    @Serializable
    private data class SerializedRowTarget(
        val stableId: String,
        val expectedRowDigest: String
    )

    @Serializable
    private data class SerializedChange(
        val entityType: String,
        val entityId: String,
        val beforeDigest: String? = null,
        val afterDigest: String? = null,
        val summary: String = ""
    )

    @Serializable
    private data class SerializedReplayResult(
        val operationId: String,
        val tool: String,
        val status: String,
        val changes: List<SerializedChange> = emptyList(),
        val skippedConflictIds: List<String> = emptyList(),
        val checkpointId: String? = null,
        val undoToken: String? = null,
        val message: String? = null,
        val dataSummary: String? = null
    )

    @Serializable
    private enum class UndoPayloadKind {
        RESTORE_PREVIOUS_STATE,
        CREATED_TRANSACTIONS,
        RESTORE_FROM_TRASH
    }

    @Serializable
    private data class SerializedTransactionState(
        val rootType: String,
        val amountCents: Long,
        val categoryId: Long,
        val occurredAtMillis: Long,
        val merchant: String,
        val platformId: Long? = null,
        val paymentAccountId: Long? = null,
        val personId: Long? = null,
        val note: String = "",
        val mood: String = "",
        val amortizationItemId: Long? = null,
        val createdByAi: Boolean = false,
        val createdAtMillis: Long = 0L,
        val offsetTargetId: Long? = null,
        val offsetKind: String? = null,
        val stableId: String,
        val sourceDraftId: String? = null,
        val paymentTimeMillis: Long? = null,
        val paymentMinuteOnly: Boolean = false,
        val captureScene: String? = null,
        val orderRef: String? = null,
        val transferAccountId: Long? = null,
        val ledgerIds: List<Long> = emptyList(),
        val attachmentPaths: List<String> = emptyList()
    ) {
        fun toRestoreDraft(existingId: Long, nowMillis: Long, zone: ZoneId): TransactionDraft {
            val parsedRoot = RootType.valueOf(rootType).toDraftRootType()
            val catAssignment = if (PendingCategories.isPendingCategoryId(categoryId)) {
                CategoryAssignment.Pending(parsedRoot)
            } else {
                CategoryAssignment.Resolved(categoryId)
            }
            return TransactionDraft(
                draftId = DraftId("harness_undo_$stableId"),
                source = DraftSource.AI_TEXT,
                sourceRef = orderRef,
                status = DraftStatus.CONFIRMED,
                occurredAt = toDraftTime(occurredAtMillis, LedgerTimePrecision.SECOND, zone),
                amountCents = FieldEvidence(amountCents, EvidenceSource.USER_EXPLICIT),
                rootType = FieldEvidence(parsedRoot, EvidenceSource.USER_EXPLICIT),
                direction = FieldEvidence(parsedRoot.toDirectionOrNull(), EvidenceSource.USER_EXPLICIT),
                category = FieldEvidence(catAssignment, EvidenceSource.USER_EXPLICIT),
                ledgerIds = FieldEvidence(ledgerIds, EvidenceSource.USER_EXPLICIT),
                merchant = FieldEvidence(merchant, EvidenceSource.USER_EXPLICIT),
                platformId = FieldEvidence(platformId, EvidenceSource.USER_EXPLICIT),
                paymentAccountId = FieldEvidence(paymentAccountId, EvidenceSource.USER_EXPLICIT),
                personId = FieldEvidence(personId, EvidenceSource.USER_EXPLICIT),
                note = note,
                mood = mood,
                amortizationItemId = amortizationItemId,
                offsetTargetId = offsetTargetId,
                offsetKind = offsetKind?.let { OffsetKind.valueOf(it).toDraftOffsetKind() },
                transferAccountId = transferAccountId,
                attachmentPaths = attachmentPaths,
                existingTransactionId = existingId,
                stableId = stableId,
                sourceDraftId = sourceDraftId,
                paymentTimeMillis = paymentTimeMillis,
                paymentMinuteOnly = paymentMinuteOnly,
                captureScene = captureScene,
                createdByAi = createdByAi,
                createdAtMillis = createdAtMillis,
                updatedAtMillis = nowMillis
            )
        }
    }

    @Serializable
    private data class UndoItemRecord(
        val stableId: String,
        val expectedAfterDigest: String,
        val restoreState: SerializedTransactionState? = null
    )

    @Serializable
    private data class UndoOperationPayload(
        val kind: UndoPayloadKind,
        val items: List<UndoItemRecord>
    )

    private fun TransactionWithDetails.toSerializedState(): SerializedTransactionState {
        val tx = transaction
        return SerializedTransactionState(
            rootType = tx.rootType.name,
            amountCents = tx.amountCents,
            categoryId = tx.categoryId,
            occurredAtMillis = tx.occurredAtMillis,
            merchant = tx.merchant,
            platformId = tx.platformId,
            paymentAccountId = tx.paymentAccountId,
            personId = tx.personId,
            note = tx.note,
            mood = tx.mood,
            amortizationItemId = tx.amortizationItemId,
            createdByAi = tx.createdByAi,
            createdAtMillis = tx.createdAtMillis,
            offsetTargetId = tx.offsetTargetId,
            offsetKind = tx.offsetKind?.name,
            stableId = tx.stableId,
            sourceDraftId = tx.sourceDraftId,
            paymentTimeMillis = tx.paymentTimeMillis,
            paymentMinuteOnly = tx.paymentMinuteOnly,
            captureScene = tx.captureScene,
            orderRef = tx.orderRef,
            transferAccountId = tx.transferAccountId,
            ledgerIds = ledgers.map { it.id },
            attachmentPaths = attachments.sortedBy { it.sortOrder }.map { it.localPath }
        )
    }

    private fun localEditSummary(
        before: TransactionWithDetails, after: TransactionWithDetails, categories: Map<Long, CategoryEntity>
    ): String {
        val old = before.transaction
        val new = after.transaction
        val fields = mutableListOf<String>()
        fun compare(label: String, a: String?, b: String?) {
            fun short(value: String?) = value?.trim()?.ifEmpty { null }?.take(48) ?: "未填"
            if (a != b) fields += "$label ${short(a)} → ${short(b)}"
        }
        compare("分类", categories[old.categoryId]?.name, categories[new.categoryId]?.name)
        compare("金额", com.tuanji.bookkeeping.domain.FormatUtils.formatYuan(old.amountCents),
            com.tuanji.bookkeeping.domain.FormatUtils.formatYuan(new.amountCents))
        compare("商户", old.merchant, new.merchant)
        compare("备注", old.note, new.note)
        compare("时间", com.tuanji.bookkeeping.domain.FormatUtils.formatFullDateTimeWithSeconds(old.occurredAtMillis),
            com.tuanji.bookkeeping.domain.FormatUtils.formatFullDateTimeWithSeconds(new.occurredAtMillis))
        compare("账本", before.ledgers.joinToString { it.name }, after.ledgers.joinToString { it.name })
        compare("账户编号", old.paymentAccountId?.toString(), new.paymentAccountId?.toString())
        compare("平台编号", old.platformId?.toString(), new.platformId?.toString())
        compare("关联人编号", old.personId?.toString(), new.personId?.toString())
        return fields.joinToString("，").ifEmpty { "账单字段未变化" }
    }

    private fun encodeResult(result: LedgerToolResult): String = json.encodeToString(
        SerializedReplayResult(
            operationId = result.operationId,
            tool = result.tool.name,
            status = result.status.name,
            changes = result.changes.map {
                SerializedChange(it.entityType, it.entityId, it.beforeDigest, it.afterDigest, it.summary)
            },
            skippedConflictIds = result.skippedConflictIds,
            checkpointId = result.checkpointId,
            undoToken = result.undoToken,
            message = result.message,
            dataSummary = result.dataSummary
        )
    )

    private fun decodeReplayResult(raw: String): LedgerToolResult {
        val decoded = json.decodeFromString<SerializedReplayResult>(raw)
        return LedgerToolResult(
            operationId = decoded.operationId,
            tool = LedgerToolName.valueOf(decoded.tool),
            status = LedgerToolStatus.valueOf(decoded.status),
            idempotentReplay = true,
            changes = decoded.changes.map {
                LedgerChange(it.entityType, it.entityId, it.beforeDigest, it.afterDigest, it.summary)
            },
            skippedConflictIds = decoded.skippedConflictIds,
            checkpointId = decoded.checkpointId,
            undoToken = decoded.undoToken,
            message = decoded.message,
            dataSummary = decoded.dataSummary
        )
    }

    companion object {
        private const val AUTO_CANDIDATE_THRESHOLD = 10
        private const val CONFIRMATION_TTL_MILLIS = 5 * 60 * 1000L

        internal fun parseOffsetKindOrNull(raw: String?): com.tuanji.bookkeeping.core.model.DraftOffsetKind? =
            when (raw?.trim()?.uppercase()) {
                null, "", "REFUND" -> com.tuanji.bookkeeping.core.model.DraftOffsetKind.REFUND
                "REIMBURSEMENT" -> com.tuanji.bookkeeping.core.model.DraftOffsetKind.REIMBURSEMENT
                else -> null
            }

        internal fun resolvePatchedCategoryAssignment(
            update: FieldUpdate<Long>,
            currentCategoryId: Long,
            rootType: DraftRootType
        ): CategoryAssignment = when (update) {
            is FieldUpdate.Set -> if (PendingCategories.isPendingCategoryId(update.value)) {
                CategoryAssignment.Pending(rootType)
            } else {
                CategoryAssignment.Resolved(update.value)
            }
            FieldUpdate.Clear -> CategoryAssignment.Pending(rootType)
            FieldUpdate.Unchanged -> if (PendingCategories.isPendingCategoryId(currentCategoryId)) {
                CategoryAssignment.Pending(rootType)
            } else {
                CategoryAssignment.Resolved(currentCategoryId)
            }
        }

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        private fun categoryFallbackName(categoryId: Long): String =
            if (PendingCategories.isPendingCategoryId(categoryId)) PendingCategories.NAME else "未分类"

        private fun RootType.toLedgerRootKind(): LedgerRootKind = when (this) {
            RootType.EXPENSE -> LedgerRootKind.EXPENSE
            RootType.INCOME -> LedgerRootKind.INCOME
            RootType.EXCLUDED -> LedgerRootKind.EXCLUDED
        }

        private fun LedgerRootKind.toDraftRootType(): DraftRootType = when (this) {
            LedgerRootKind.EXPENSE -> DraftRootType.EXPENSE
            LedgerRootKind.INCOME -> DraftRootType.INCOME
            LedgerRootKind.EXCLUDED -> DraftRootType.EXCLUDED
        }

        private fun toDraftTime(
            epochMillis: Long,
            precision: LedgerTimePrecision,
            zone: ZoneId
        ): DraftTime = when (precision) {
            LedgerTimePrecision.DATE_ONLY -> DraftTime.dateOnly(
                Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate(),
                zone.id
            )
            LedgerTimePrecision.MINUTE -> DraftTime.fromEpochMillis(epochMillis, TimePrecision.MINUTE, zone.id)
            LedgerTimePrecision.SECOND -> DraftTime.fromEpochMillis(epochMillis, TimePrecision.SECOND, zone.id)
        }
    }
}

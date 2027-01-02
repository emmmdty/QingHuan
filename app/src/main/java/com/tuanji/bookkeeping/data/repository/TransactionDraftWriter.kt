package com.tuanji.bookkeeping.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.DraftConfirmationRules
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.core.model.TransactionUid
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.toOffsetKind
import com.tuanji.bookkeeping.domain.toRootType
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryFacts
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 唯一写入器的存储端口：生产实现绑定 Room 与 [PersonalMemoryStore]，纯 JVM 单测可注入内存实现。 */
internal interface DraftWriterStore {
    suspend fun <T> inTransaction(block: suspend () -> T): T
    suspend fun getBySourceDraftId(sourceDraftId: String): TransactionEntity?
    suspend fun getAllAccountIds(): Set<Long>
    suspend fun getById(id: Long): TransactionEntity?
    suspend fun getWithDetailsById(id: Long): TransactionWithDetails?
    suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionEntity>
    suspend fun getAttachmentsForTransaction(txId: Long): List<TransactionAttachmentEntity>
    suspend fun insertTransaction(tx: TransactionEntity): Long
    suspend fun updateTransaction(tx: TransactionEntity)
    suspend fun clearLedgerRefs(txId: Long)
    suspend fun insertLedgerRefs(refs: List<TransactionLedgerCrossRef>)
    suspend fun clearAttachments(txId: Long)
    suspend fun insertAttachments(attachments: List<TransactionAttachmentEntity>)
    suspend fun removeMemoryEvidenceForTransaction(stableId: String)
    suspend fun applyMemoryMutationInTransaction(
        previous: MemoryFacts?,
        current: MemoryFacts,
        options: LearningOptions
    )
}

private class RoomDraftWriterStore(
    private val db: TuanJiDatabase,
    private val personalMemory: PersonalMemoryStore
) : DraftWriterStore {
    override suspend fun <T> inTransaction(block: suspend () -> T): T =
        db.withTransaction { block() }

    override suspend fun getBySourceDraftId(sourceDraftId: String): TransactionEntity? =
        db.transactionDao().getBySourceDraftId(sourceDraftId)

    override suspend fun getAllAccountIds(): Set<Long> =
        db.paymentAccountDao().getAllAccounts().map { it.id }.toSet()

    override suspend fun getById(id: Long): TransactionEntity? =
        db.transactionDao().getById(id)

    override suspend fun getWithDetailsById(id: Long): TransactionWithDetails? =
        db.transactionDao().getWithDetailsById(id)

    override suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionEntity> =
        db.transactionDao().getActiveOffsetsForTarget(targetId)

    override suspend fun getAttachmentsForTransaction(txId: Long): List<TransactionAttachmentEntity> =
        db.transactionDao().getAttachmentsForTransaction(txId)

    override suspend fun insertTransaction(tx: TransactionEntity): Long =
        db.transactionDao().insertTransaction(tx)

    override suspend fun updateTransaction(tx: TransactionEntity) =
        db.transactionDao().updateTransaction(tx)

    override suspend fun clearLedgerRefs(txId: Long) =
        db.transactionDao().clearLedgerRefs(txId)

    override suspend fun insertLedgerRefs(refs: List<TransactionLedgerCrossRef>) =
        db.transactionDao().insertLedgerRefs(refs)

    override suspend fun clearAttachments(txId: Long) =
        db.transactionDao().clearAttachments(txId)

    override suspend fun insertAttachments(attachments: List<TransactionAttachmentEntity>) =
        db.transactionDao().insertAttachments(attachments)

    override suspend fun removeMemoryEvidenceForTransaction(stableId: String) =
        personalMemory.removeEvidenceForTransaction(stableId)

    override suspend fun applyMemoryMutationInTransaction(
        previous: MemoryFacts?,
        current: MemoryFacts,
        options: LearningOptions
    ) = personalMemory.applyTransactionMutationInTransaction(
        previous = previous,
        current = current,
        options = options
    )
}

/**
 * 普通流水唯一持久化写入器：把统一草稿规范化并写入 Room。
 * 入口层（手动/AI/CSV/通知/模板/周期）只产出 TransactionDraft，
 * 校验、幂等、稳定 ID、账本关联、附件与学习贡献全部在此收敛。
 */
class TransactionDraftWriter internal constructor(
    private val store: DraftWriterStore,
    private val attachmentCleaner: (Iterable<String>) -> Unit
) {
    constructor(
        context: Context,
        db: TuanJiDatabase,
        personalMemory: PersonalMemoryStore
    ) : this(
        store = RoomDraftWriterStore(db, personalMemory),
        attachmentCleaner = { paths -> deletePrivateAttachmentFiles(context, paths) }
    )

    data class PersistResult(
        val transactionId: Long,
        val removedAttachmentPaths: List<String> = emptyList()
    )

    suspend fun saveDraft(draft: TransactionDraft, learning: LearningOptions): Long = withContext(Dispatchers.IO) {
        var removed: List<String> = emptyList()
        val savedId = store.inTransaction {
            val result = persistInTransaction(draft, learning)
            removed = result.removedAttachmentPaths
            result.transactionId
        }
        attachmentCleaner(removed)
        savedId
    }

    /** 在调用方已开启的 Room 事务内写入（CSV 批量导入、周期确认复用同一落库逻辑）。 */
    suspend fun persistInTransaction(
        draft: TransactionDraft,
        learning: LearningOptions?,
        nowMillis: Long = System.currentTimeMillis()
    ): PersistResult {
        val check = DraftConfirmationRules.checkForWrite(draft)
        require(check.canConfirm) { check.reasons.joinToString("；") }
        val tx = draft.toEntity(nowMillis)
        val ledgerIds = draft.ledgerIds.value.orEmpty()
        val attachmentPaths = draft.attachmentPaths
        var removedAttachmentPaths: List<String> = emptyList()

        // 幂等：同一来源草稿已入账时直接返回原交易，避免并发/重试重复入账（T02）。
        val existingByDraft = tx.sourceDraftId?.takeIf { it.isNotBlank() }?.let {
            store.getBySourceDraftId(it)
        }
        if (tx.id == 0L && existingByDraft != null) {
            return PersistResult(existingByDraft.id)
        }
        if (tx.transferAccountId != null) {
            require(tx.offsetTargetId == null) { "转账不能同时作为冲减记录" }
            require(tx.rootType == RootType.EXCLUDED) { "转账必须归入不计收支" }
            require(tx.amountCents > 0L) { "转账金额必须大于 0" }
            val fromId = tx.paymentAccountId
            val toId = tx.transferAccountId
            require(fromId != null && fromId != toId) { "转出账户与转入账户不能相同" }
            val accountIds = store.getAllAccountIds()
            require(fromId in accountIds && toId in accountIds) { "转账账户不存在" }
        }
        val existingForIdentity = if (tx.id != 0L) store.getById(tx.id) else null
        if (existingForIdentity?.eventId != null) {
            throw IllegalStateException("活动账单由活动账单元统一管理，请在活动详情中查看或整笔删除")
        }
        if (existingForIdentity != null) {
            if (existingForIdentity.offsetTargetId != null) {
                if (tx.offsetTargetId == null) {
                    throw IllegalStateException("冲减单不能转为普通账单，请删除后重新记账")
                }
                if (tx.offsetTargetId != existingForIdentity.offsetTargetId) {
                    throw IllegalStateException("冲减单不能改绑到其他原支出，请删除后重新登记")
                }
                if (tx.offsetKind != existingForIdentity.offsetKind) {
                    throw IllegalStateException("冲减单类型（退款/报销）创建后不可更改")
                }
            } else if (tx.offsetTargetId != null) {
                throw IllegalStateException("普通账单不能直接改为冲减单，请另行登记退款/报销")
            }
        }
        val offsetTargetId = tx.offsetTargetId
        val isOffset = offsetTargetId != null
        var normalized: TransactionEntity
        if (isOffset) {
            if (tx.offsetKind == null) throw IllegalStateException("缺少冲减类型（退款/报销）")
            if (tx.amountCents <= 0L) throw IllegalStateException("冲减金额必须大于 0")
            val target = store.getById(offsetTargetId)
                ?: throw IllegalStateException("关联的原支出不存在")
            if (target.deletedAtMillis != null) throw IllegalStateException("关联的原支出已删除，无法保存冲减记录")
            if (target.rootType != RootType.EXPENSE || target.offsetTargetId != null || target.eventId != null) {
                throw IllegalStateException("只能对普通支出做退款/报销冲减")
            }
            if (tx.id != 0L) {
                val targetLedgerIds = store.getWithDetailsById(target.id)?.ledgers?.map { it.id }?.toSet().orEmpty()
                if (tx.categoryId != target.categoryId) {
                    throw IllegalStateException("冲减单分类随原支出自动同步，禁止单独修改")
                }
                if (tx.merchant != target.merchant) {
                    throw IllegalStateException("冲减单商户随原支出自动同步，禁止单独修改")
                }
                if (tx.platformId != target.platformId) {
                    throw IllegalStateException("冲减单消费平台随原支出自动同步，禁止单独修改")
                }
                if (tx.personId != target.personId) {
                    throw IllegalStateException("冲减单关联人随原支出自动同步，禁止单独修改")
                }
                if (ledgerIds.toSet() != targetLedgerIds) {
                    throw IllegalStateException("冲减单账本随原支出自动同步，禁止单独修改")
                }
            }
            val existingOffsets = store.getActiveOffsetsForTarget(target.id)
            val remaining = LedgerMath.remainingRefundableCents(
                originalAmountCents = target.amountCents,
                offsets = existingOffsets,
                excludeOffsetId = tx.id.takeIf { it > 0L }
            )
            if (tx.amountCents > remaining) {
                throw IllegalStateException("冲减金额超过可冲减余额 ${FormatUtils.formatYuan(remaining)}")
            }
            val withExpenseType = tx.copy(rootType = RootType.EXPENSE)
            normalized = withExpenseType.copy(dedupFingerprint = BillFingerprint.compute(withExpenseType))
        } else {
            normalized = tx.copy(dedupFingerprint = BillFingerprint.compute(tx))
            if (tx.id != 0L) {
                val existingOffsets = store.getActiveOffsetsForTarget(tx.id)
                if (existingOffsets.isNotEmpty()) {
                    if (tx.rootType != RootType.EXPENSE) {
                        throw IllegalStateException("该账单已有 ${existingOffsets.size} 笔退款/报销冲减，不能修改收支类型")
                    }
                    val offsetTotal = existingOffsets.sumOf { it.amountCents }
                    if (tx.amountCents < offsetTotal) {
                        throw IllegalStateException("已有退款/报销冲减 ${FormatUtils.formatYuan(offsetTotal)}，原支出金额不能低于冲减合计")
                    }
                }
            }
        }

        // 稳定 ID：新记录由草稿推导；旧记录/显式携带时保留原值，更新空值仅兜底补齐。
        normalized = normalized.copy(
            stableId = normalized.stableId.ifBlank {
                existingForIdentity?.stableId?.takeIf { it.isNotBlank() }
                    ?: TransactionUid.fromDraft(draft.draftId).value
            },
            sourceDraftId = normalized.sourceDraftId?.takeIf { it.isNotBlank() }
                ?: existingForIdentity?.sourceDraftId,
            paymentTimeMillis = existingForIdentity?.paymentTimeMillis ?: normalized.paymentTimeMillis,
            paymentMinuteOnly = existingForIdentity?.paymentMinuteOnly ?: normalized.paymentMinuteOnly,
            captureScene = existingForIdentity?.captureScene ?: normalized.captureScene,
            orderRef = existingForIdentity?.orderRef ?: normalized.orderRef
        )
        // 学习层旧事实：必须在覆盖交易字段前读取，用于撤回/重算旧组贡献。
        val previousMemoryFacts = existingForIdentity?.let {
            store.getWithDetailsById(it.id)?.toMemoryFacts()
        }

        val previousAttachmentPaths = if (normalized.id != 0L) {
            store.getAttachmentsForTransaction(normalized.id).map { it.localPath }
        } else emptyList()
        val txId = if (normalized.id == 0L) {
            store.insertTransaction(normalized)
        } else {
            store.updateTransaction(normalized)
            normalized.id
        }
        store.clearLedgerRefs(txId)
        if (ledgerIds.isNotEmpty()) {
            store.insertLedgerRefs(
                ledgerIds.distinct().map { TransactionLedgerCrossRef(txId, it) }
            )
        }
        store.clearAttachments(txId)
        if (attachmentPaths.isNotEmpty()) {
            store.insertAttachments(
                attachmentPaths.mapIndexed { idx, path ->
                    TransactionAttachmentEntity(
                        transactionId = txId,
                        localPath = path,
                        sortOrder = idx
                    )
                }
            )
        }
        // 原支出的分类/关联人/商户/平台/账本变化时同步到其冲减单，保证统计维度一致
        if (!isOffset && normalized.rootType == RootType.EXPENSE && normalized.id != 0L) {
            val linked = store.getActiveOffsetsForTarget(txId)
            linked.forEach { off ->
                val dimsUpdated = off.copy(
                    categoryId = normalized.categoryId,
                    platformId = normalized.platformId,
                    personId = normalized.personId,
                    merchant = normalized.merchant
                )
                store.updateTransaction(
                    dimsUpdated.copy(dedupFingerprint = BillFingerprint.compute(dimsUpdated))
                )
                // 原支出账本无论是否为空都同步给冲减单（原支出清空账本时冲减单也清空）
                store.clearLedgerRefs(off.id)
                if (ledgerIds.isNotEmpty()) {
                    store.insertLedgerRefs(
                        ledgerIds.distinct().map { TransactionLedgerCrossRef(off.id, it) }
                    )
                }
            }
        }
        // 有效学习贡献与交易写入同一事务；冲减记录与模型/导入来源不投票；learning 为 null 表示该入口不参与学习。
        if (learning != null) {
            if (isOffset) {
                store.removeMemoryEvidenceForTransaction(normalized.stableId)
            } else {
                val effectiveLearning = if (
                    learning.origin == EvidenceOrigin.USER_ACTIVE &&
                    normalized.createdByAi &&
                    previousMemoryFacts == null
                ) {
                    learning.copy(origin = EvidenceOrigin.MODEL_BACKFILL)
                } else {
                    learning
                }
                val currentFacts = MemoryFacts(
                    scene = normalized.captureScene(),
                    transactionStableId = normalized.stableId,
                    direction = normalized.rootType.name,
                    ledgerIds = ledgerIds.distinct(),
                    merchant = normalized.merchant,
                    categoryId = normalized.categoryId.takeUnless { PendingCategories.isPendingCategoryId(it) },
                    platformId = normalized.platformId,
                    paymentAccountId = normalized.paymentAccountId,
                    personId = normalized.personId
                )
                store.applyMemoryMutationInTransaction(
                    previous = previousMemoryFacts,
                    current = currentFacts,
                    options = effectiveLearning
                )
            }
        }
        val keptPaths = attachmentPaths.toSet()
        removedAttachmentPaths = previousAttachmentPaths.filter { it !in keptPaths }
        return PersistResult(txId, removedAttachmentPaths)
    }

    private fun TransactionDraft.toEntity(nowMillis: Long): TransactionEntity {
        val root = effectiveRootType ?: throw IllegalArgumentException("缺少根类型")
        val categoryId = when (val assignment = category.value) {
            is CategoryAssignment.Resolved -> assignment.categoryId
            is CategoryAssignment.Pending -> PendingCategories.idFor(assignment.rootType.toRootType())
            null -> throw IllegalArgumentException("缺少分类或待分类标记")
        }
        return TransactionEntity(
            id = existingTransactionId ?: 0L,
            rootType = root.toRootType(),
            amountCents = amountCents.value ?: 0L,
            categoryId = categoryId,
            occurredAtMillis = occurredAt.resolvedEpochMillis(),
            merchant = merchant.value ?: "",
            platformId = platformId.value,
            paymentAccountId = paymentAccountId.value,
            personId = personId.value,
            note = note,
            mood = mood,
            amortizationItemId = amortizationItemId,
            createdByAi = createdByAi,
            createdAtMillis = createdAtMillis.takeIf { it > 0L } ?: nowMillis,
            offsetTargetId = offsetTargetId,
            offsetKind = offsetKind?.toOffsetKind(),
            stableId = stableId.orEmpty(),
            sourceDraftId = sourceDraftId?.takeIf { it.isNotBlank() },
            paymentTimeMillis = paymentTimeMillis,
            paymentMinuteOnly = paymentMinuteOnly,
            captureScene = captureScene,
            orderRef = sourceRef,
            transferAccountId = transferAccountId
        )
    }

    companion object {
        /** 只删除位于应用私有 attachments 目录下的附件文件。 */
        private fun deletePrivateAttachmentFiles(context: Context, paths: Iterable<String>) {
            if (paths.none { it.isNotBlank() }) return
            val rootDir = File(context.filesDir, "attachments").canonicalFile
            paths.forEach { path ->
                runCatchingCancellable {
                    val file = File(path).canonicalFile
                    if (file.parentFile == rootDir && file.exists()) {
                        file.delete()
                    }
                }
            }
        }
    }
}

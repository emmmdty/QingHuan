package com.tuanji.bookkeeping.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiChatSessionEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotEntryEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.BudgetEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemShareEntity
import com.tuanji.bookkeeping.data.local.entity.EventLedgerCrossRef
import com.tuanji.bookkeeping.data.local.entity.EventParticipantEntity
import com.tuanji.bookkeeping.data.local.entity.EventPaymentEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.HarnessOperationEntity
import com.tuanji.bookkeeping.data.local.entity.HarnessQuerySnapshotEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.MemoryAliasEntity
import com.tuanji.bookkeeping.data.local.entity.MemoryEvidenceEntity
import com.tuanji.bookkeeping.data.local.entity.MemoryMetaEntity
import com.tuanji.bookkeeping.data.local.entity.MemoryRuleEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.RangeLedgerSummary
import com.tuanji.bookkeeping.data.local.entity.StatsTransactionRow
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionFingerprintRow
import com.tuanji.bookkeeping.data.local.entity.TransactionImportRow
import com.tuanji.bookkeeping.data.local.entity.TransactionTotals
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.RootType
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE isArchived = 0 ORDER BY rootType, parentId, sortOrder, id")
    fun observeActiveCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY rootType, parentId, sortOrder, id")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY rootType, parentId, sortOrder, id")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query("DELETE FROM categories")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>): List<Long>

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("UPDATE categories SET isArchived = 1 WHERE id = :id OR parentId = :id")
    suspend fun archiveWithChildren(id: Long)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int
}

@Dao
interface LedgerDao {
    @Query("SELECT * FROM ledgers WHERE isArchived = 0 ORDER BY isDefault DESC, sortOrder, id")
    fun observeActiveLedgers(): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledgers ORDER BY isDefault DESC, sortOrder, id")
    fun observeAllLedgers(): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledgers ORDER BY isDefault DESC, sortOrder, id")
    suspend fun getAllLedgers(): List<LedgerEntity>

    @Query("SELECT * FROM ledgers WHERE isArchived = 0 ORDER BY isDefault DESC, sortOrder, id")
    suspend fun getActiveLedgers(): List<LedgerEntity>

    @Query("UPDATE ledgers SET isDefault = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun setDefaultLedger(id: Long)

    @Query("DELETE FROM ledgers")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(ledger: LedgerEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(ledgers: List<LedgerEntity>): List<Long>

    @Update
    suspend fun update(ledger: LedgerEntity)

    @Query("UPDATE ledgers SET isArchived = 1, isDefault = 0 WHERE id = :id")
    suspend fun archive(id: Long)

    @Query("UPDATE ledgers SET isArchived = 0 WHERE id = :id")
    suspend fun unarchive(id: Long)

    @Query("SELECT COUNT(*) FROM ledgers")
    suspend fun count(): Int
}

@Dao
interface PersonDao {
    @Query("SELECT * FROM people WHERE isArchived = 0 ORDER BY parentId, sortOrder, id")
    fun observeActivePeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people ORDER BY parentId, sortOrder, id")
    fun observeAllPeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people ORDER BY parentId, sortOrder, id")
    suspend fun getAllPeople(): List<PersonEntity>

    @Query("DELETE FROM people")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(person: PersonEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(people: List<PersonEntity>): List<Long>

    @Update
    suspend fun update(person: PersonEntity)

    @Query("UPDATE people SET isArchived = 1 WHERE id = :id OR parentId = :id")
    suspend fun archiveWithChildren(id: Long)

    @Query("SELECT COUNT(*) FROM people")
    suspend fun count(): Int
}

@Dao
interface PlatformDao {
    @Query("SELECT * FROM platforms WHERE isArchived = 0 ORDER BY sortOrder, id")
    fun observeActivePlatforms(): Flow<List<PlatformEntity>>

    @Query("SELECT * FROM platforms ORDER BY sortOrder, id")
    fun observeAllPlatforms(): Flow<List<PlatformEntity>>

    @Query("SELECT * FROM platforms ORDER BY sortOrder, id")
    suspend fun getAllPlatforms(): List<PlatformEntity>

    @Query("DELETE FROM platforms")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(platform: PlatformEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(platforms: List<PlatformEntity>): List<Long>

    @Update
    suspend fun update(platform: PlatformEntity)

    @Query("UPDATE platforms SET isArchived = 1 WHERE id = :id")
    suspend fun archive(id: Long)

    @Query("SELECT COUNT(*) FROM platforms")
    suspend fun count(): Int
}

@Dao
interface PaymentAccountDao {
    @Query("SELECT * FROM payment_accounts WHERE isArchived = 0 ORDER BY groupType, sortOrder, id")
    fun observeActiveAccounts(): Flow<List<PaymentAccountEntity>>

    @Query("SELECT * FROM payment_accounts ORDER BY groupType, sortOrder, id")
    fun observeAllAccounts(): Flow<List<PaymentAccountEntity>>

    @Query("SELECT * FROM payment_accounts ORDER BY groupType, sortOrder, id")
    suspend fun getAllAccounts(): List<PaymentAccountEntity>

    @Query("DELETE FROM payment_accounts")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: PaymentAccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(accounts: List<PaymentAccountEntity>): List<Long>

    @Update
    suspend fun update(account: PaymentAccountEntity)

    @Query("UPDATE payment_accounts SET isArchived = 1 WHERE id = :id")
    suspend fun archive(id: Long)

    @Query("SELECT COUNT(*) FROM payment_accounts")
    suspend fun count(): Int
}

private const val STATS_ROWS = """
    SELECT t.*, o.categoryId AS originalCategory, o.merchant AS originalMerchant, o.amountCents AS originalAmount,
           o.personId AS originalPerson, o.paymentAccountId AS originalAccount, o.platformId AS originalPlatform
    FROM transactions t LEFT JOIN transactions o ON o.id = t.offsetTargetId
    WHERE t.deletedAtMillis IS NULL AND t.occurredAtMillis BETWEEN :startMillis AND :endMillis
"""

@Dao
interface TransactionDao {
    @Transaction
    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NOT NULL ORDER BY deletedAtMillis DESC, id DESC")
    fun observeDeletedWithDetails(): Flow<List<TransactionWithDetails>>

    @Query(STATS_ROWS + " ORDER BY t.occurredAtMillis DESC, t.id DESC")
    suspend fun getStatsInRange(startMillis: Long, endMillis: Long): List<StatsTransactionRow>

    // 先由主键与冲减索引取出这一组行号，再按原单归属投影。
    @Query(STATS_ROWS + """ AND t.id IN (
        SELECT :purchaseId UNION ALL SELECT id FROM transactions WHERE offsetTargetId = :purchaseId
    ) ORDER BY t.occurredAtMillis DESC, t.id DESC""")
    suspend fun getPurchaseStats(startMillis: Long, endMillis: Long, purchaseId: Long): List<StatsTransactionRow>

    @Transaction
    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL ORDER BY occurredAtMillis DESC, id DESC")
    suspend fun getAllWithDetails(): List<TransactionWithDetails>

    /** 备份专用：连回收站一起导出，避免恢复后回收站内容永久丢失。 */
    @Transaction
    @Query("SELECT * FROM transactions ORDER BY occurredAtMillis DESC, id DESC")
    suspend fun getAllIncludingDeletedWithDetails(): List<TransactionWithDetails>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionEntity?

    @Query("SELECT stableId FROM transactions WHERE deletedAtMillis IS NOT NULL")
    suspend fun getDeletedStableIds(): List<String>

    @Query("SELECT * FROM transactions WHERE stableId = :stableId LIMIT 1")
    suspend fun getByStableId(stableId: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE sourceDraftId = :draftId LIMIT 1")
    suspend fun getBySourceDraftId(draftId: String): TransactionEntity?

    @Query("""
        SELECT * FROM transactions WHERE deletedAtMillis IS NULL AND offsetTargetId IS NULL
          AND amountCents = :amountCents AND rootType = :rootType
          AND ((:orderRef IS NOT NULL AND (orderRef = :orderRef OR (orderRef IS NULL AND note LIKE '%' || :orderRef || '%')))
            OR (COALESCE(paymentTimeMillis, occurredAtMillis) BETWEEN :start AND :end AND
                (sourceDraftId GLOB 'a11y_*' OR sourceDraftId GLOB 'notif_*')))
    """)
    suspend fun captureCandidates(
        amountCents: Long, rootType: RootType, orderRef: String?, start: Long, end: Long
    ): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(tx: TransactionEntity): Long

    @Update
    suspend fun updateTransaction(tx: TransactionEntity)

    @Delete
    suspend fun deleteTransaction(tx: TransactionEntity)

    @Query("UPDATE transactions SET deletedAtMillis = :deletedAtMillis WHERE id = :id")
    suspend fun softDeleteTransaction(id: Long, deletedAtMillis: Long)

    @Query("UPDATE transactions SET deletedAtMillis = NULL WHERE id = :id")
    suspend fun restoreTransaction(id: Long)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun hardDeleteById(id: Long)

    @Query("DELETE FROM transactions WHERE deletedAtMillis IS NOT NULL AND deletedAtMillis < :cutoffMillis")
    suspend fun purgeDeletedBefore(cutoffMillis: Long): Int

    @Query("DELETE FROM transactions WHERE deletedAtMillis IS NOT NULL")
    suspend fun emptyRecycleBin(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLedgerRefs(refs: List<TransactionLedgerCrossRef>)

    @Query("DELETE FROM transaction_ledgers WHERE transactionId = :txId")
    suspend fun clearLedgerRefs(txId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttachments(attachments: List<TransactionAttachmentEntity>)

    @Query("DELETE FROM transaction_attachments WHERE transactionId = :txId")
    suspend fun clearAttachments(txId: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAtMillis IS NULL")
    suspend fun count(): Int

    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL AND offsetTargetId = :targetId ORDER BY occurredAtMillis ASC, id ASC")
    suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAtMillis IS NULL AND offsetTargetId = :targetId")
    suspend fun countActiveOffsetsForTarget(targetId: Long): Int

    @Query("SELECT ledgerId FROM transaction_ledgers WHERE transactionId = :txId")
    suspend fun getLedgerIdsForTransaction(txId: Long): List<Long>

    // === SQL 侧范围查询 / 聚合（替代全量账单常驻内存） ===
    @Transaction
    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL AND occurredAtMillis BETWEEN :startMillis AND :endMillis ORDER BY occurredAtMillis DESC, id DESC")
    fun observeWithDetailsInRange(startMillis: Long, endMillis: Long): Flow<List<TransactionWithDetails>>

    @Transaction
    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL AND occurredAtMillis BETWEEN :startMillis AND :endMillis ORDER BY occurredAtMillis DESC, id DESC")
    suspend fun getWithDetailsInRange(startMillis: Long, endMillis: Long): List<TransactionWithDetails>

    /**
     * Harness 活跃账单预筛选查询：
     * - 始终限定 `t.deletedAtMillis IS NULL`，走 v9 组合索引 `(deletedAtMillis, occurredAtMillis, id)`；
     * - 经 `LEFT JOIN transactions o ON o.id = t.offsetTargetId` 严格保持冲减单沿用原支出属性的语义；
     * - 保留冲减行给上层计算 `aggregateMatched`，避免 `includeOffsets = false` 时漏扣有效冲减净额。
     *
     * @param categoryFilterMode 0 = 不过滤分类；1 = 包含 categoryIds；2 = 排除 categoryIds；3 = 空包含集合（恒不命中）
     */
    @Transaction
    @Query(
        """
        SELECT t.* FROM transactions t
        LEFT JOIN transactions o ON o.id = t.offsetTargetId
        WHERE t.deletedAtMillis IS NULL
          AND t.occurredAtMillis BETWEEN :startMillis AND :endMillis
          AND (:includeEventChildren = 1 OR t.eventId IS NULL)
          AND (:rootType IS NULL OR t.rootType = :rootType)
          AND (
              :categoryFilterMode = 0
              OR (:categoryFilterMode = 1 AND (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.categoryId ELSE t.categoryId END) IN (:categoryIds))
              OR (:categoryFilterMode = 2 AND (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.categoryId ELSE t.categoryId END) NOT IN (:categoryIds))
          )
          AND (:ledgerId IS NULL OR EXISTS (
              SELECT 1 FROM transaction_ledgers tl
              WHERE tl.transactionId = (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.id ELSE t.id END)
                AND tl.ledgerId = :ledgerId
          ))
          AND (:paymentAccountId IS NULL OR (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.paymentAccountId ELSE t.paymentAccountId END) = :paymentAccountId)
          AND (:platformId IS NULL OR (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.platformId ELSE t.platformId END) = :platformId)
          AND (:personId IS NULL OR (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.personId ELSE t.personId END) = :personId)
          AND (:minOriginalCents IS NULL OR (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.amountCents ELSE t.amountCents END) >= :minOriginalCents)
          AND (:maxOriginalCents IS NULL OR (CASE WHEN t.offsetTargetId IS NOT NULL AND o.id IS NOT NULL THEN o.amountCents ELSE t.amountCents END) <= :maxOriginalCents)
        ORDER BY t.occurredAtMillis DESC, t.id DESC
        """
    )
    suspend fun getActiveTransactionsFiltered(
        startMillis: Long,
        endMillis: Long,
        includeEventChildren: Boolean,
        rootType: String?,
        categoryFilterMode: Int,
        categoryIds: List<Long>,
        ledgerId: Long?,
        paymentAccountId: Long?,
        platformId: Long?,
        personId: Long?,
        minOriginalCents: Long?,
        maxOriginalCents: Long?
    ): List<TransactionWithDetails>

    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtMillis IS NULL
          AND EXISTS (SELECT 1 FROM transaction_ledgers WHERE transactionId = transactions.id AND ledgerId = :ledgerId)
        ORDER BY occurredAtMillis DESC, id DESC
        """
    )
    fun observeWithDetailsForLedger(ledgerId: Long): Flow<List<TransactionWithDetails>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtMillis IS NULL AND occurredAtMillis BETWEEN :startMillis AND :endMillis
          AND (:ledgerId IS NULL OR EXISTS (
              SELECT 1 FROM transaction_ledgers WHERE transactionId = transactions.id AND ledgerId = :ledgerId
          ))
        ORDER BY occurredAtMillis DESC, id DESC
        """
    )
    fun observeEntitiesInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<TransactionEntity>>

    @Query(
        STATS_ROWS + """
          AND (:ledgerId IS NULL OR EXISTS (
              SELECT 1 FROM transaction_ledgers WHERE transactionId = t.id AND ledgerId = :ledgerId
          ))
        ORDER BY t.occurredAtMillis DESC, t.id DESC
        """
    )
    fun observeStatsInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<StatsTransactionRow>>

    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL AND occurredAtMillis BETWEEN :startMillis AND :endMillis ORDER BY occurredAtMillis DESC, id DESC")
    suspend fun getEntitiesInRange(startMillis: Long, endMillis: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL ORDER BY occurredAtMillis DESC, id DESC")
    suspend fun getAllActiveEntities(): List<TransactionEntity>

    @Transaction
    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL AND eventId IS NULL ORDER BY occurredAtMillis DESC, id DESC LIMIT :limit")
    fun observeRecentWithDetails(limit: Int): Flow<List<TransactionWithDetails>>

    @Query("SELECT * FROM transactions ORDER BY occurredAtMillis DESC, id DESC")
    suspend fun getAllEntitiesIncludingDeleted(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE paymentAccountId IN (:ids) OR transferAccountId IN (:ids) ORDER BY id")
    suspend fun accountMergeRows(ids: List<Long>): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE stableId = ''")
    suspend fun getTransactionsMissingStableId(): List<TransactionEntity>

    @Transaction
    @Query("SELECT * FROM transactions WHERE deletedAtMillis IS NULL AND id = :id LIMIT 1")
    suspend fun getWithDetailsById(id: Long): TransactionWithDetails?

    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getWithDetailsByIdIncludingDeleted(id: Long): TransactionWithDetails?

    @Query("SELECT id FROM transactions WHERE deletedAtMillis IS NOT NULL AND deletedAtMillis < :cutoffMillis")
    suspend fun getExpiredDeletedIds(cutoffMillis: Long): List<Long>

    @Query("SELECT id FROM transactions WHERE deletedAtMillis IS NOT NULL")
    suspend fun getDeletedIds(): List<Long>

    @Query("SELECT * FROM transactions WHERE eventId = :eventId ORDER BY id ASC")
    suspend fun getAllByEvent(eventId: Long): List<TransactionEntity>

    @Query("UPDATE transactions SET deletedAtMillis = :deletedAtMillis WHERE eventId = :eventId AND deletedAtMillis IS NULL")
    suspend fun softDeleteByEvent(eventId: Long, deletedAtMillis: Long)

    @Query("UPDATE transactions SET deletedAtMillis = NULL WHERE eventId = :eventId")
    suspend fun restoreByEvent(eventId: Long)

    @Query("DELETE FROM transactions WHERE eventId = :eventId")
    suspend fun hardDeleteByEvent(eventId: Long)

    @Query("SELECT occurredAtMillis FROM transactions WHERE deletedAtMillis IS NULL")
    fun observeActiveOccurredAt(): Flow<List<Long>>

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAtMillis IS NULL AND occurredAtMillis BETWEEN :startMillis AND :endMillis")
    suspend fun countActiveInRange(startMillis: Long, endMillis: Long): Int

    @Query(
        """
        SELECT
          COALESCE(SUM(CASE WHEN offsetTargetId IS NOT NULL THEN -amountCents WHEN rootType = 'EXPENSE' THEN amountCents ELSE 0 END), 0) AS netExpenseCents,
          COALESCE(SUM(CASE WHEN offsetTargetId IS NULL AND rootType = 'INCOME' THEN amountCents ELSE 0 END), 0) AS incomeCents
        FROM transactions WHERE deletedAtMillis IS NULL
        """
    )
    fun observeTotals(): Flow<TransactionTotals>

    @Query(
        """
        SELECT
          COUNT(*) AS count,
          COALESCE(SUM(CASE WHEN offsetTargetId IS NULL AND rootType = 'EXPENSE' THEN amountCents ELSE 0 END), 0) AS grossExpenseCents,
          COALESCE(SUM(CASE WHEN offsetTargetId IS NOT NULL THEN amountCents ELSE 0 END), 0) AS offsetCents,
          COALESCE(SUM(CASE WHEN offsetTargetId IS NULL AND rootType = 'INCOME' THEN amountCents ELSE 0 END), 0) AS incomeCents,
          COALESCE(SUM(CASE WHEN offsetTargetId IS NULL AND rootType = 'EXCLUDED' THEN amountCents ELSE 0 END), 0) AS excludedCents
        FROM transactions WHERE deletedAtMillis IS NULL AND occurredAtMillis BETWEEN :startMillis AND :endMillis
        """
    )
    fun observeRangeSummary(startMillis: Long, endMillis: Long): Flow<RangeLedgerSummary>

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM transactions WHERE deletedAtMillis IS NULL AND offsetTargetId = :targetId AND id != :excludeOffsetId")
    fun observeOffsetTotalForTarget(targetId: Long, excludeOffsetId: Long): Flow<Long>

    @Query("SELECT occurredAtMillis, amountCents, merchant, rootType, offsetKind FROM transactions WHERE deletedAtMillis IS NULL")
    suspend fun getActiveFingerprintRows(): List<TransactionFingerprintRow>

    @Query("SELECT id, offsetTargetId, rootType, amountCents, occurredAtMillis, merchant, offsetKind FROM transactions WHERE deletedAtMillis IS NULL")
    suspend fun getActiveImportRows(): List<TransactionImportRow>

    @Query("SELECT * FROM transaction_attachments WHERE transactionId = :txId")
    suspend fun getAttachmentsForTransaction(txId: Long): List<TransactionAttachmentEntity>

    @Query("SELECT a.localPath FROM transaction_attachments a INNER JOIN transactions t ON a.transactionId = t.id WHERE t.deletedAtMillis IS NOT NULL")
    suspend fun getAttachmentPathsInRecycleBin(): List<String>

    @Query("SELECT a.localPath FROM transaction_attachments a INNER JOIN transactions t ON a.transactionId = t.id WHERE t.deletedAtMillis IS NOT NULL AND t.deletedAtMillis < :cutoffMillis")
    suspend fun getExpiredAttachmentPaths(cutoffMillis: Long): List<String>

    /** 账单（含回收站）与智记共用附件目录，清理时须在一次查询中取全引用。 */
    @Query("""
        SELECT localPath FROM transaction_attachments
        UNION
        SELECT imagePath AS localPath FROM ai_chat_messages WHERE imagePath IS NOT NULL AND imagePath != ''
    """)
    suspend fun getAllAttachmentPaths(): List<String>
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets ORDER BY yearMonth, categoryId")
    fun observeAll(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets ORDER BY yearMonth, categoryId")
    suspend fun getAll(): List<BudgetEntity>

    @Query("SELECT * FROM budgets WHERE yearMonth = :yearMonth ORDER BY categoryId")
    suspend fun getForMonth(yearMonth: String): List<BudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(budget: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(budgets: List<BudgetEntity>)

    @Query("DELETE FROM budgets WHERE yearMonth = :yearMonth AND categoryId = :categoryId")
    suspend fun delete(yearMonth: String, categoryId: Long)

    @Query("DELETE FROM budgets")
    suspend fun deleteAll()
}

@Dao
interface AssetSnapshotDao {
    @Transaction
    @Query("SELECT * FROM asset_snapshot_periods ORDER BY recordedAtMillis DESC, id DESC")
    fun observePeriodsWithEntries(): Flow<List<SnapshotPeriodWithEntries>>

    @Transaction
    @Query("SELECT * FROM asset_snapshot_periods ORDER BY recordedAtMillis DESC, id DESC")
    suspend fun getPeriodsWithEntries(): List<SnapshotPeriodWithEntries>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPeriod(period: AssetSnapshotPeriodEntity): Long

    @Update
    suspend fun updatePeriod(period: AssetSnapshotPeriodEntity)

    @Delete
    suspend fun deletePeriod(period: AssetSnapshotPeriodEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<AssetSnapshotEntryEntity>)

    @Query("DELETE FROM asset_snapshot_entries WHERE periodId = :periodId")
    suspend fun deleteEntriesForPeriod(periodId: Long)

    @Query("DELETE FROM asset_snapshot_periods")
    suspend fun deleteAllPeriods()
}

@Dao
interface AmortizationDao {
    @Query("SELECT * FROM amortization_items ORDER BY status, purchaseDateMillis DESC, id DESC")
    fun observeAll(): Flow<List<AmortizationItemEntity>>

    @Query("SELECT * FROM amortization_items ORDER BY status, purchaseDateMillis DESC, id DESC")
    suspend fun getAll(): List<AmortizationItemEntity>

    @Query("SELECT * FROM amortization_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AmortizationItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: AmortizationItemEntity): Long

    @Update
    suspend fun update(item: AmortizationItemEntity)

    @Delete
    suspend fun delete(item: AmortizationItemEntity)

    @Query("UPDATE amortization_items SET usageCount = usageCount + 1 WHERE id = :id")
    suspend fun incrementUsage(id: Long)

    @Query("DELETE FROM amortization_items")
    suspend fun deleteAll()
}

@Dao
interface AiProviderDao {
    @Query("SELECT * FROM ai_providers ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<AiProviderEntity>>

    @Query("SELECT * FROM ai_providers ORDER BY sortOrder, id")
    suspend fun getAll(): List<AiProviderEntity>

    @Query("SELECT * FROM ai_providers WHERE isActive = 1 LIMIT 1")
    suspend fun getActive(): AiProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(provider: AiProviderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(providers: List<AiProviderEntity>)

    @Update
    suspend fun update(provider: AiProviderEntity)

    @Delete
    suspend fun delete(provider: AiProviderEntity)

    @Query("UPDATE ai_providers SET isActive = CASE WHEN id = :id THEN 1 ELSE 0 END, isEnabled = CASE WHEN id = :id THEN 1 ELSE isEnabled END")
    suspend fun setActive(id: Long)

    @Query("UPDATE ai_providers SET isActive = 0")
    suspend fun clearActive()

    @Query("UPDATE ai_providers SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("SELECT COUNT(*) FROM ai_providers")
    suspend fun count(): Int
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_meta WHERE id = 1 LIMIT 1")
    suspend fun getMeta(): MemoryMetaEntity?

    @Query("SELECT * FROM memory_meta WHERE id = 1 LIMIT 1")
    fun observeMeta(): Flow<MemoryMetaEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: MemoryMetaEntity)

    @Query("SELECT * FROM memory_aliases ORDER BY ledgerId, aliasKey, id")
    suspend fun getAllAliases(): List<MemoryAliasEntity>

    @Query("SELECT * FROM memory_aliases ORDER BY ledgerId, aliasKey, id")
    fun observeAliases(): Flow<List<MemoryAliasEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlias(alias: MemoryAliasEntity): Long

    @Query("DELETE FROM memory_aliases WHERE id = :id")
    suspend fun deleteAlias(id: Long): Int

    @Query("UPDATE memory_aliases SET enabled = :enabled, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun setAliasEnabled(id: Long, enabled: Boolean, updatedAt: Long): Int

    @Query("DELETE FROM memory_aliases")
    suspend fun deleteAllAliases()

    @Query("SELECT * FROM memory_rules ORDER BY id")
    suspend fun getAllRules(): List<MemoryRuleEntity>

    @Query("SELECT * FROM memory_rules ORDER BY id")
    fun observeRules(): Flow<List<MemoryRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: MemoryRuleEntity): Long

    @Query("DELETE FROM memory_rules WHERE id = :id")
    suspend fun deleteRule(id: Long): Int

    @Query("UPDATE memory_rules SET enabled = :enabled, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun setRuleEnabled(id: Long, enabled: Boolean, updatedAt: Long): Int

    @Query("DELETE FROM memory_rules")
    suspend fun deleteAllRules()

    @Query("SELECT * FROM memory_evidence ORDER BY confirmedAtMillis, transactionStableId, field")
    suspend fun getAllEvidence(): List<MemoryEvidenceEntity>

    @Query("SELECT * FROM memory_evidence ORDER BY confirmedAtMillis, transactionStableId, field")
    fun observeAllEvidence(): Flow<List<MemoryEvidenceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvidence(rows: List<MemoryEvidenceEntity>)

    @Query("DELETE FROM memory_evidence WHERE transactionStableId = :stableId AND field = :field")
    suspend fun deleteEvidence(stableId: String, field: String): Int

    @Query("DELETE FROM memory_evidence WHERE transactionStableId = :stableId")
    suspend fun deleteEvidenceForTransaction(stableId: String): Int

    @Query("DELETE FROM memory_evidence")
    suspend fun deleteAllEvidence()
}

@Dao
interface AiChatDao {
    @Query("SELECT * FROM ai_chat_sessions ORDER BY updatedAtMillis DESC, id DESC")
    fun observeSessions(): Flow<List<AiChatSessionEntity>>

    @Query("SELECT * FROM ai_chat_sessions WHERE id = :sessionId")
    suspend fun getSession(sessionId: Long): AiChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: AiChatSessionEntity): Long

    @Query("UPDATE ai_chat_sessions SET title = :title, updatedAtMillis = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionMeta(sessionId: Long, title: String, updatedAt: Long)

    @Query("UPDATE ai_chat_sessions SET updatedAtMillis = :updatedAt WHERE id = :sessionId")
    suspend fun touchSession(sessionId: Long, updatedAt: Long)

    @Query("DELETE FROM ai_chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("SELECT DISTINCT imagePath FROM ai_chat_messages WHERE sessionId = :sessionId AND imagePath IS NOT NULL AND length(imagePath) > 0")
    suspend fun getSessionImagePaths(sessionId: Long): List<String>

    @Query("DELETE FROM ai_chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: Long)

    @Query("DELETE FROM ai_chat_messages")
    suspend fun deleteAllMessages()

    @Query("DELETE FROM ai_chat_sessions")
    suspend fun deleteAllSessions()

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY createdAtMillis ASC, id ASC")
    fun observeMessagesForSession(sessionId: Long): Flow<List<AiChatMessageEntity>>

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getMessagesForSession(sessionId: Long): List<AiChatMessageEntity>

    @Query("SELECT * FROM ai_chat_messages WHERE id = :id AND sessionId = :sessionId")
    suspend fun messageInSession(id: Long, sessionId: Long): AiChatMessageEntity?

    /** 历史对话页按需搜索/预览全部会话消息（不常驻订阅）。 */
    @Query("SELECT * FROM ai_chat_messages ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getAllMessages(): List<AiChatMessageEntity>

    /** 跨来源对账按需读取草稿卡片（不在 UI 层订阅全量消息）。 */
    @Query("SELECT * FROM ai_chat_messages WHERE payloadType = 'DRAFT_TRANSACTIONS' ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getDraftPayloadMessages(): List<AiChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: AiChatMessageEntity): Long

    @Update
    suspend fun update(message: AiChatMessageEntity)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM bookkeeping_templates ORDER BY useCount DESC, CASE WHEN lastUsedAtMillis IS NULL THEN 1 ELSE 0 END, lastUsedAtMillis DESC, id ASC")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM bookkeeping_templates ORDER BY useCount DESC, id ASC")
    suspend fun getAll(): List<TemplateEntity>

    @Query("SELECT * FROM bookkeeping_templates WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: TemplateEntity): Long

    @Update
    suspend fun update(template: TemplateEntity)

    @Query("DELETE FROM bookkeeping_templates WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bookkeeping_templates SET useCount = useCount + 1, lastUsedAtMillis = :now WHERE id = :id")
    suspend fun markUsed(id: Long, now: Long)

    @Query("DELETE FROM bookkeeping_templates")
    suspend fun deleteAll()
}

@Dao
interface RecurringDao {
    @Query("SELECT * FROM recurring_bills ORDER BY enabled DESC, createdAtMillis DESC, id DESC")
    fun observeBills(): Flow<List<RecurringBillEntity>>

    @Query("SELECT * FROM recurring_bills ORDER BY id ASC")
    suspend fun getAllBills(): List<RecurringBillEntity>

    @Query("SELECT * FROM recurring_bills WHERE enabled = 1 AND cancelledAtMillis IS NULL ORDER BY id ASC")
    suspend fun getActiveBills(): List<RecurringBillEntity>

    @Query("SELECT * FROM recurring_bills WHERE id = :id LIMIT 1")
    suspend fun getBill(id: Long): RecurringBillEntity?

    @Query("SELECT * FROM recurring_bills WHERE sourceAmortizationItemId = :itemId AND enabled = 1 AND cancelledAtMillis IS NULL ORDER BY id ASC LIMIT 1")
    suspend fun getActiveBillBySourceAmortization(itemId: Long): RecurringBillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBill(rule: RecurringBillEntity): Long

    @Update
    suspend fun updateBill(rule: RecurringBillEntity)

    @Query("UPDATE recurring_bills SET enabled = 0, cancelledAtMillis = :now, updatedAtMillis = :now WHERE id = :id")
    suspend fun cancelBill(id: Long, now: Long)

    @Query("SELECT * FROM recurring_occurrences ORDER BY CASE status WHEN 'PENDING' THEN 0 WHEN 'CONFIRMED' THEN 1 ELSE 2 END, dueAtMillis DESC, id DESC")
    fun observeOccurrences(): Flow<List<RecurringOccurrenceEntity>>

    @Query("SELECT * FROM recurring_occurrences ORDER BY id ASC")
    suspend fun getAllOccurrences(): List<RecurringOccurrenceEntity>

    @Query("SELECT * FROM recurring_occurrences WHERE id = :id LIMIT 1")
    suspend fun getOccurrence(id: Long): RecurringOccurrenceEntity?

    @Query("SELECT periodKey FROM recurring_occurrences WHERE ruleId = :ruleId")
    suspend fun getOccurrenceKeysForRule(ruleId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOccurrence(occurrence: RecurringOccurrenceEntity): Long

    @Update
    suspend fun updateOccurrence(occurrence: RecurringOccurrenceEntity)

    @Query("UPDATE recurring_occurrences SET status = 'CANCELLED', resolvedAtMillis = :now WHERE ruleId = :ruleId AND status = 'PENDING'")
    suspend fun cancelPendingForRule(ruleId: Long, now: Long): Int

    @Query("DELETE FROM recurring_occurrences")
    suspend fun deleteAllOccurrences()

    @Query("DELETE FROM recurring_bills")
    suspend fun deleteAllBills()
}

@Dao
interface EventDao {
    @Transaction
    @Query("SELECT * FROM events WHERE deletedAtMillis IS NULL ORDER BY occurredAtMillis DESC, id DESC")
    fun observeActiveWithDetails(): Flow<List<EventWithDetails>>

    @Transaction
    @Query("SELECT * FROM events WHERE deletedAtMillis IS NOT NULL ORDER BY deletedAtMillis DESC, id DESC")
    fun observeDeletedWithDetails(): Flow<List<EventWithDetails>>

    @Transaction
    @Query("SELECT * FROM events WHERE id = :id LIMIT 1")
    suspend fun getWithDetailsById(id: Long): EventWithDetails?

    @Transaction
    @Query("SELECT * FROM events ORDER BY id ASC")
    suspend fun getAllWithDetailsIncludingDeleted(): List<EventWithDetails>

    @Query("SELECT * FROM events WHERE id = :id LIMIT 1")
    suspend fun getEventById(id: Long): EventEntity?

    @Query("SELECT * FROM events WHERE sourceDraftId = :draftId LIMIT 1")
    suspend fun getBySourceDraftId(draftId: String): EventEntity?

    @Query("SELECT * FROM events ORDER BY id ASC")
    suspend fun getAllEvents(): List<EventEntity>

    @Query("SELECT id FROM events WHERE deletedAtMillis IS NOT NULL AND deletedAtMillis < :cutoffMillis")
    suspend fun getExpiredDeletedIds(cutoffMillis: Long): List<Long>

    @Query("SELECT id FROM events WHERE deletedAtMillis IS NOT NULL")
    suspend fun getDeletedIds(): List<Long>

    @Query("SELECT COUNT(*) FROM events WHERE deletedAtMillis IS NULL")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: EventEntity): Long

    @Update
    suspend fun updateEvent(event: EventEntity)

    @Query("UPDATE events SET deletedAtMillis = :deletedAtMillis WHERE id = :id")
    suspend fun softDeleteEvent(id: Long, deletedAtMillis: Long)

    @Query("UPDATE events SET deletedAtMillis = NULL WHERE id = :id")
    suspend fun restoreEvent(id: Long)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun hardDeleteEvent(id: Long)

    @Query("DELETE FROM events WHERE deletedAtMillis IS NOT NULL AND deletedAtMillis < :cutoffMillis")
    suspend fun purgeDeletedBefore(cutoffMillis: Long): Int

    @Query("DELETE FROM events WHERE deletedAtMillis IS NOT NULL")
    suspend fun emptyRecycleBin(): Int

    @Query("DELETE FROM events")
    suspend fun deleteAllEvents()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertParticipants(participants: List<EventParticipantEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<EventItemEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShares(shares: List<EventItemShareEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayments(payments: List<EventPaymentEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLedgerRefs(refs: List<EventLedgerCrossRef>)

    @Query("UPDATE event_payments SET linkedTransactionId = :txId WHERE id = :paymentId")
    suspend fun setPaymentLinkedTransaction(paymentId: Long, txId: Long)

    @Query("DELETE FROM event_participants WHERE eventId = :eventId")
    suspend fun deleteParticipantsForEvent(eventId: Long)

    @Query("DELETE FROM event_items WHERE eventId = :eventId")
    suspend fun deleteItemsForEvent(eventId: Long)

    @Query("DELETE FROM event_item_shares WHERE eventId = :eventId")
    suspend fun deleteSharesForEvent(eventId: Long)

    @Query("DELETE FROM event_payments WHERE id = :id")
    suspend fun deletePaymentById(id: Long)

    @Query("DELETE FROM event_ledgers WHERE eventId = :eventId")
    suspend fun clearLedgerRefs(eventId: Long)
}

@Dao
interface HarnessDao {
    @Query("SELECT * FROM harness_operations WHERE operationId = :operationId LIMIT 1")
    suspend fun getOperationById(operationId: String): HarnessOperationEntity?

    @Query("SELECT * FROM harness_operations WHERE undoToken = :undoToken LIMIT 1")
    suspend fun getOperationByUndoToken(undoToken: String): HarnessOperationEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOperation(entity: HarnessOperationEntity)

    @Query("UPDATE harness_operations SET undoConsumedAtMillis = :consumedAtMillis WHERE operationId = :operationId")
    suspend fun markUndoConsumed(operationId: String, consumedAtMillis: Long)

    @Query(
        """DELETE FROM harness_operations WHERE operationId NOT IN (
            SELECT operationId FROM harness_operations ORDER BY createdAtMillis DESC LIMIT :keepLimit
        )"""
    )
    suspend fun trimOperations(keepLimit: Int = 200)

    @Query("SELECT * FROM harness_query_snapshots WHERE snapshotId = :snapshotId LIMIT 1")
    suspend fun getSnapshotById(snapshotId: String): HarnessQuerySnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(entity: HarnessQuerySnapshotEntity)

    @Query(
        """DELETE FROM harness_query_snapshots WHERE snapshotId NOT IN (
            SELECT snapshotId FROM harness_query_snapshots ORDER BY createdAtMillis DESC LIMIT :keepLimit
        )"""
    )
    suspend fun trimSnapshots(keepLimit: Int = 50)

    @Query("DELETE FROM harness_operations")
    suspend fun deleteAllOperations()

    @Query("DELETE FROM harness_query_snapshots")
    suspend fun deleteAllSnapshots()
}

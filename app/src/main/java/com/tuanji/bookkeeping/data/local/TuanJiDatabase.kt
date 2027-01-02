package com.tuanji.bookkeeping.data.local

import android.content.Context
import com.tuanji.bookkeeping.domain.legacyCaptureFields
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.tuanji.bookkeeping.data.local.dao.AiChatDao
import com.tuanji.bookkeeping.data.local.dao.AiProviderDao
import com.tuanji.bookkeeping.data.local.dao.AmortizationDao
import com.tuanji.bookkeeping.data.local.dao.AssetSnapshotDao
import com.tuanji.bookkeeping.data.local.dao.BudgetDao
import com.tuanji.bookkeeping.data.local.dao.CategoryDao
import com.tuanji.bookkeeping.data.local.dao.EventDao
import com.tuanji.bookkeeping.data.local.dao.HarnessDao
import com.tuanji.bookkeeping.data.local.dao.LedgerDao
import com.tuanji.bookkeeping.data.local.dao.MemoryDao
import com.tuanji.bookkeeping.data.local.dao.PaymentAccountDao
import com.tuanji.bookkeeping.data.local.dao.PersonDao
import com.tuanji.bookkeeping.data.local.dao.PlatformDao
import com.tuanji.bookkeeping.data.local.dao.RecurringDao
import com.tuanji.bookkeeping.data.local.dao.TemplateDao
import com.tuanji.bookkeeping.data.local.dao.TransactionDao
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
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.security.DatabaseEncryptionManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        CategoryEntity::class,
        LedgerEntity::class,
        PersonEntity::class,
        PlatformEntity::class,
        PaymentAccountEntity::class,
        TransactionEntity::class,
        TransactionLedgerCrossRef::class,
        TransactionAttachmentEntity::class,
        AssetSnapshotPeriodEntity::class,
        AssetSnapshotEntryEntity::class,
        AmortizationItemEntity::class,
        AiProviderEntity::class,
        AiChatSessionEntity::class,
        AiChatMessageEntity::class,
        BudgetEntity::class,
        MemoryMetaEntity::class,
        MemoryAliasEntity::class,
        MemoryRuleEntity::class,
        MemoryEvidenceEntity::class,
        TemplateEntity::class,
        RecurringBillEntity::class,
        RecurringOccurrenceEntity::class,
        EventEntity::class,
        EventParticipantEntity::class,
        EventItemEntity::class,
        EventItemShareEntity::class,
        EventPaymentEntity::class,
        EventLedgerCrossRef::class,
        HarnessOperationEntity::class,
        HarnessQuerySnapshotEntity::class
    ],
    version = 9,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class TuanJiDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun personDao(): PersonDao
    abstract fun platformDao(): PlatformDao
    abstract fun paymentAccountDao(): PaymentAccountDao
    abstract fun transactionDao(): TransactionDao
    abstract fun assetSnapshotDao(): AssetSnapshotDao
    abstract fun amortizationDao(): AmortizationDao
    abstract fun aiProviderDao(): AiProviderDao
    abstract fun aiChatDao(): AiChatDao
    abstract fun budgetDao(): BudgetDao
    abstract fun memoryDao(): MemoryDao
    abstract fun templateDao(): TemplateDao
    abstract fun recurringDao(): RecurringDao
    abstract fun eventDao(): EventDao
    abstract fun harnessDao(): HarnessDao

    companion object {
        @Volatile
        private var INSTANCE: TuanJiDatabase? = null
        private val instanceLock = Any()
        private const val DB_NAME = "tuanji_bookkeeping.db"

        /**
         * A16/A17 增量表与字段：只做加法，保留现有账单、回收站、盘点与预算数据。
         * 当前未上线，未保留旧 AA/拆分语义；每次 schema 变更都需追加迁移并导出新 JSON。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `transferAccountId` INTEGER")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `splitGroupId` TEXT")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `receivableId` INTEGER")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `grossAmountCents` INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bookkeeping_templates` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `rootType` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `platformId` INTEGER,
                        `paymentAccountId` INTEGER,
                        `personId` INTEGER,
                        `note` TEXT NOT NULL,
                        `ledgerId` INTEGER,
                        `useCount` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `lastUsedAtMillis` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookkeeping_templates_useCount` ON `bookkeeping_templates` (`useCount`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookkeeping_templates_lastUsedAtMillis` ON `bookkeeping_templates` (`lastUsedAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_bills` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `rootType` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `platformId` INTEGER,
                        `paymentAccountId` INTEGER,
                        `personId` INTEGER,
                        `note` TEXT NOT NULL,
                        `ledgerId` INTEGER,
                        `cycle` TEXT NOT NULL,
                        `intervalCount` INTEGER NOT NULL,
                        `startAtMillis` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `cancelledAtMillis` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        `lastGeneratedPeriodKey` TEXT,
                        `sourceAmortizationItemId` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_bills_enabled` ON `recurring_bills` (`enabled`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_bills_cancelledAtMillis` ON `recurring_bills` (`cancelledAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_occurrences` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `ruleId` INTEGER NOT NULL,
                        `periodKey` TEXT NOT NULL,
                        `dueAtMillis` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `rootType` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `transactionId` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL,
                        `resolvedAtMillis` INTEGER,
                        FOREIGN KEY(`ruleId`) REFERENCES `recurring_bills`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_occurrences_ruleId` ON `recurring_occurrences` (`ruleId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_occurrences_status` ON `recurring_occurrences` (`status`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_recurring_occurrences_ruleId_periodKey` ON `recurring_occurrences` (`ruleId`, `periodKey`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `receivables` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `transactionId` INTEGER NOT NULL,
                        `participantIndex` INTEGER NOT NULL,
                        `personId` INTEGER,
                        `personName` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `receivedCents` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `settledAtMillis` INTEGER,
                        FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_receivables_transactionId` ON `receivables` (`transactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_receivables_status` ON `receivables` (`status`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_receivables_transactionId_participantIndex` ON `receivables` (`transactionId`, `participantIndex`)")
            }
        }

        /**
         * 活动账单元重构：普通账单保留；旧 AA/拆分/应收字段与表不再兼容，直接移除。
         * 当前未上线，只保证已有普通流水不丢，不迁移旧 AA/拆分语义。
         * 迁移链：1→2→3→4 全部保留，新增变更继续追加并导出对应 N.json。
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `receivables`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `rootType` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        `occurredAtMillis` INTEGER NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `platformId` INTEGER,
                        `paymentAccountId` INTEGER,
                        `personId` INTEGER,
                        `note` TEXT NOT NULL,
                        `mood` TEXT NOT NULL,
                        `amortizationItemId` INTEGER,
                        `createdByAi` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `deletedAtMillis` INTEGER,
                        `offsetTargetId` INTEGER,
                        `offsetKind` TEXT,
                        `dedupFingerprint` TEXT,
                        `stableId` TEXT NOT NULL,
                        `sourceDraftId` TEXT,
                        `transferAccountId` INTEGER,
                        `eventId` INTEGER,
                        `eventItemId` INTEGER,
                        `eventPaymentId` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `transactions_new` (
                        `id`, `rootType`, `amountCents`, `categoryId`, `occurredAtMillis`, `merchant`,
                        `platformId`, `paymentAccountId`, `personId`, `note`, `mood`, `amortizationItemId`,
                        `createdByAi`, `createdAtMillis`, `deletedAtMillis`, `offsetTargetId`, `offsetKind`,
                        `dedupFingerprint`, `stableId`, `sourceDraftId`, `transferAccountId`
                    )
                    SELECT
                        `id`, `rootType`, `amountCents`, `categoryId`, `occurredAtMillis`, `merchant`,
                        `platformId`, `paymentAccountId`, `personId`, `note`, `mood`, `amortizationItemId`,
                        `createdByAi`, `createdAtMillis`, `deletedAtMillis`, `offsetTargetId`, `offsetKind`,
                        `dedupFingerprint`, `stableId`, `sourceDraftId`, `transferAccountId`
                    FROM `transactions`
                    """.trimIndent()
                )
                // DROP TABLE 在外键已开启的连接上会触发 ON DELETE CASCADE。
                // 迁移已处于事务中，不能通过 PRAGMA 临时关闭外键。
                val foreignKeysEnabled = db.query("PRAGMA foreign_keys").use {
                    it.moveToFirst() && it.getInt(0) == 1
                }
                if (foreignKeysEnabled) {
                    db.execSQL("CREATE TEMP TABLE migration_links AS SELECT transactionId, ledgerId FROM transaction_ledgers")
                    db.execSQL(
                        "CREATE TEMP TABLE migration_files AS SELECT id, transactionId, localPath, caption, sortOrder FROM transaction_attachments"
                    )
                }
                db.execSQL("DROP TABLE `transactions`")
                db.execSQL("ALTER TABLE `transactions_new` RENAME TO `transactions`")
                if (foreignKeysEnabled) {
                    db.execSQL("INSERT INTO transaction_ledgers (transactionId, ledgerId) SELECT transactionId, ledgerId FROM migration_links")
                    db.execSQL(
                        "INSERT INTO transaction_attachments (id, transactionId, localPath, caption, sortOrder) " +
                            "SELECT id, transactionId, localPath, caption, sortOrder FROM migration_files"
                    )
                    db.execSQL("DROP TABLE temp.migration_links")
                    db.execSQL("DROP TABLE temp.migration_files")
                }
                listOf(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_occurredAtMillis` ON `transactions` (`occurredAtMillis`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_platformId` ON `transactions` (`platformId`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_paymentAccountId` ON `transactions` (`paymentAccountId`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_personId` ON `transactions` (`personId`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_deletedAtMillis` ON `transactions` (`deletedAtMillis`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_offsetTargetId` ON `transactions` (`offsetTargetId`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_dedupFingerprint` ON `transactions` (`dedupFingerprint`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_eventId` ON `transactions` (`eventId`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_eventItemId` ON `transactions` (`eventItemId`)",
                    "CREATE INDEX IF NOT EXISTS `index_transactions_eventPaymentId` ON `transactions` (`eventPaymentId`)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_sourceDraftId` ON `transactions` (`sourceDraftId`)"
                ).forEach { db.execSQL(it) }

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `occurredAtMillis` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `deletedAtMillis` INTEGER,
                        `sourceDraftId` TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_events_occurredAtMillis` ON `events` (`occurredAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_events_deletedAtMillis` ON `events` (`deletedAtMillis`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_events_sourceDraftId` ON `events` (`sourceDraftId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `event_participants` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `eventId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `personId` INTEGER,
                        `isSelf` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        FOREIGN KEY(`eventId`) REFERENCES `events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_participants_eventId` ON `event_participants` (`eventId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_event_participants_eventId_sortOrder` ON `event_participants` (`eventId`, `sortOrder`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `event_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `eventId` INTEGER NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `totalCents` INTEGER NOT NULL,
                        `payerParticipantId` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        FOREIGN KEY(`eventId`) REFERENCES `events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_items_eventId` ON `event_items` (`eventId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_items_categoryId` ON `event_items` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_items_payerParticipantId` ON `event_items` (`payerParticipantId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `event_item_shares` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `eventId` INTEGER NOT NULL,
                        `itemId` INTEGER NOT NULL,
                        `participantId` INTEGER NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        FOREIGN KEY(`itemId`) REFERENCES `event_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`participantId`) REFERENCES `event_participants`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_item_shares_eventId` ON `event_item_shares` (`eventId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_item_shares_itemId` ON `event_item_shares` (`itemId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_item_shares_participantId` ON `event_item_shares` (`participantId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_event_item_shares_itemId_participantId` ON `event_item_shares` (`itemId`, `participantId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `event_payments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `eventId` INTEGER NOT NULL,
                        `kind` TEXT NOT NULL,
                        `fromParticipantId` INTEGER NOT NULL,
                        `toParticipantId` INTEGER,
                        `amountCents` INTEGER NOT NULL,
                        `paymentAccountId` INTEGER,
                        `platformId` INTEGER,
                        `occurredAtMillis` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `linkedTransactionId` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`eventId`) REFERENCES `events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_payments_eventId` ON `event_payments` (`eventId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_payments_linkedTransactionId` ON `event_payments` (`linkedTransactionId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `event_ledgers` (
                        `eventId` INTEGER NOT NULL,
                        `ledgerId` INTEGER NOT NULL,
                        PRIMARY KEY(`eventId`, `ledgerId`),
                        FOREIGN KEY(`eventId`) REFERENCES `events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`ledgerId`) REFERENCES `ledgers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_ledgers_ledgerId` ON `event_ledgers` (`ledgerId`)")
            }
        }

        /**
         * A16/B 增量字段：活动项目根类型（支持收入类项目）与周期规则可变金额开关。
         * 只做加法，保留全部既有账单、活动、周期与备份数据。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `event_items` ADD COLUMN `rootType` TEXT NOT NULL DEFAULT 'EXPENSE'")
                db.execSQL("ALTER TABLE `recurring_bills` ADD COLUMN `variableAmount` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN captureScene TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN orderRef TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN paymentTimeMillis INTEGER")
                splitCaptureNotes(db)
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN paymentMinuteOnly INTEGER NOT NULL DEFAULT 0")
                splitCaptureNotes(db)
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `amortization_items` ADD COLUMN `accountLabel` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `recurring_bills` ADD COLUMN `accountLabel` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `harness_operations` (
                        `operationId` TEXT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `grantId` TEXT NOT NULL,
                        `tool` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `undoToken` TEXT,
                        `undoConsumedAtMillis` INTEGER,
                        `resultJson` TEXT NOT NULL,
                        `undoPayloadJson` TEXT,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`operationId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_harness_operations_undoToken` ON `harness_operations` (`undoToken`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_harness_operations_createdAtMillis` ON `harness_operations` (`createdAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `harness_query_snapshots` (
                        `snapshotId` TEXT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `scopeLabel` TEXT NOT NULL,
                        `expectedCount` INTEGER NOT NULL,
                        `setDigest` TEXT NOT NULL,
                        `targetsJson` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`snapshotId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_harness_query_snapshots_createdAtMillis` ON `harness_query_snapshots` (`createdAtMillis`)")
            }
        }

        /**
         * W4 性能索引升级：
         * - `transactions(stableId)` 使用普通索引（非 UNIQUE），避免历史老库空串 `stableId` 触发唯一约束迁移失败；
         * - `transactions(deletedAtMillis, occurredAtMillis, id)` 覆盖活跃范围查账与倒序列表查询；
         * - `transactions(rootType, amountCents, paymentTimeMillis)` 覆盖无障碍/通知自动捕获去重查询；
         * - `ai_chat_messages(sessionId, createdAtMillis, id)` 覆盖单会话消息按时间顺序加载。
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_stableId` ON `transactions` (`stableId`)")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_deletedAtMillis_occurredAtMillis_id` ON `transactions` (`deletedAtMillis`, `occurredAtMillis`, `id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_rootType_amountCents_paymentTimeMillis` ON `transactions` (`rootType`, `amountCents`, `paymentTimeMillis`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ai_chat_messages_sessionId_createdAtMillis_id` ON `ai_chat_messages` (`sessionId`, `createdAtMillis`, `id`)"
                )
            }
        }

        private fun splitCaptureNotes(db: SupportSQLiteDatabase) {
            db.query("""SELECT id, sourceDraftId, note FROM transactions WHERE captureScene IS NULL AND orderRef IS NULL AND (
                (sourceDraftId GLOB 'a11y_*' AND note LIKE '无障碍自动记账 · %') OR
                (sourceDraftId GLOB 'notif_*' AND note LIKE '通知解析草稿（%'))""").use { rows ->
                while (rows.moveToNext()) {
                    val fields = legacyCaptureFields(rows.getString(1), rows.getString(2)) ?: continue
                    db.execSQL("UPDATE transactions SET captureScene=?, orderRef=?, note='' WHERE id=?",
                        arrayOf<Any?>(fields.scene, fields.order, rows.getLong(0)))
                }
            }
        }

        /** 首次打开失败隔离旧库后，释放单例以便用新库重试。 */
        fun resetInstance() {
            val current = synchronized(instanceLock) {
                val existing = INSTANCE
                INSTANCE = null
                existing
            }
            if (current != null) {
                try {
                    current.close()
                } catch (_: Throwable) {
                    // 关闭旧实例失败不阻断后续隔离与重建新实例的恢复流程
                }
            }
        }

        fun getInstance(context: Context): TuanJiDatabase {
            return INSTANCE ?: synchronized(instanceLock) {
                INSTANCE ?: run {
                    val appCtx = context.applicationContext
                    val bootstrap = DatabaseEncryptionManager.prepareEncryptedDatabase(appCtx, DB_NAME)
                    val factory = SupportOpenHelperFactory(bootstrap.passphraseBytes)
                    Room.databaseBuilder(appCtx, TuanJiDatabase::class.java, DB_NAME)
                        .addMigrations(
                            MIGRATION_1_2,
                            MIGRATION_2_3,
                            MIGRATION_3_4,
                            MIGRATION_4_5,
                            MIGRATION_5_6,
                            MIGRATION_6_7,
                            MIGRATION_7_8,
                            MIGRATION_8_9
                        )
                        // SQLCipher 每次打开连接都要重跑 KDF；禁 WAL 多连接池，避免启动时 20+ 个查询各开连接把首屏拖到数秒。
                        .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                        .openHelperFactory(factory)
                        .addCallback(object : Callback() {
                            override fun onOpen(db: SupportSQLiteDatabase) {
                                super.onOpen(db)
                                db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
                                db.query("PRAGMA foreign_keys = ON").use { it.moveToFirst() }
                            }
                        })
                        .build()
                }.also { INSTANCE = it }
            }
        }
    }
}

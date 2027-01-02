package com.tuanji.bookkeeping

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), TuanJiDatabase::class.java)

    private fun seed(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO ledgers VALUES (5,'fixture','book',0,'',1,0,0)")
        db.execSQL(
            """INSERT INTO transactions
               (id,rootType,amountCents,categoryId,occurredAtMillis,merchant,note,mood,
                createdByAi,createdAtMillis,stableId,sourceDraftId)
               VALUES (7,'EXPENSE',1205,1,1000,'shop','note','',0,1000,'stable-7','draft-7')"""
        )
        db.execSQL("INSERT INTO transaction_ledgers VALUES (7,5)")
        db.execSQL("INSERT INTO transaction_attachments VALUES (9,7,'fixture.jpg','caption',0)")
    }

    private fun indexNames(db: SupportSQLiteDatabase, table: String): Set<String> = buildSet {
        db.query("PRAGMA index_list(`$table`)").use { cursor ->
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                add(cursor.getString(nameIdx))
            }
        }
    }

    private fun assertV9IndexesPresent(db: SupportSQLiteDatabase) {
        val txIndexes = indexNames(db, "transactions")
        assertTrue(txIndexes.contains("index_transactions_stableId"))
        assertTrue(txIndexes.contains("index_transactions_deletedAtMillis_occurredAtMillis_id"))
        assertTrue(txIndexes.contains("index_transactions_rootType_amountCents_paymentTimeMillis"))
        val chatIndexes = indexNames(db, "ai_chat_messages")
        assertTrue(chatIndexes.contains("index_ai_chat_messages_sessionId_createdAtMillis_id"))
    }

    private fun assertPreserved(db: SupportSQLiteDatabase) {
        db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        db.query(
            """SELECT t.amountCents, t.stableId, t.sourceDraftId, l.ledgerId, a.localPath
               FROM transactions AS t JOIN transaction_ledgers AS l ON l.transactionId=t.id
               JOIN transaction_attachments AS a ON a.transactionId=t.id WHERE t.id=7"""
        ).use {
            assertEquals(1, it.count)
            it.moveToFirst()
            assertEquals(1205L, it.getLong(0))
            assertEquals("stable-7", it.getString(1))
            assertEquals("draft-7", it.getString(2))
            assertEquals(5L, it.getLong(3))
            assertEquals("fixture.jpg", it.getString(4))
        }
    }

    @Test
    fun allExportedVersionsReachCurrentSchemaWithLinksIntact() {
        for (version in 1..8) {
            val name = "migration-test-$version.db"
            helper.createDatabase(name, version).use { seed(it) }
            helper.runMigrationsAndValidate(
                name, 9, true,
                TuanJiDatabase.MIGRATION_1_2,
                TuanJiDatabase.MIGRATION_2_3,
                TuanJiDatabase.MIGRATION_3_4,
                TuanJiDatabase.MIGRATION_4_5,
                TuanJiDatabase.MIGRATION_5_6,
                TuanJiDatabase.MIGRATION_6_7,
                TuanJiDatabase.MIGRATION_7_8,
                TuanJiDatabase.MIGRATION_8_9
            ).use { db ->
                assertPreserved(db)
                assertV9IndexesPresent(db)
                db.query("SELECT accountLabel FROM amortization_items LIMIT 1").use { assertEquals(0, it.count) }
                db.query("SELECT accountLabel FROM recurring_bills LIMIT 1").use { assertEquals(0, it.count) }
                db.query("SELECT operationId, undoToken FROM harness_operations LIMIT 1").use { assertEquals(0, it.count) }
                db.query("SELECT snapshotId, setDigest FROM harness_query_snapshots LIMIT 1").use { assertEquals(0, it.count) }
            }
        }
    }

    @Test
    fun migration8To9CreatesCompositeIndexesAndAllowsDuplicateBlankStableIds() {
        val name = "migration-8-to-9.db"
        helper.createDatabase(name, 8).use { db ->
            seed(db)
            db.execSQL(
                """INSERT INTO transactions
                   (id,rootType,amountCents,categoryId,occurredAtMillis,merchant,note,mood,
                    createdByAi,createdAtMillis,stableId,sourceDraftId)
                   VALUES
                   (8,'EXPENSE',800,1,2000,'legacy-a','','',0,2000,'',NULL),
                   (9,'EXPENSE',900,1,3000,'legacy-b','','',0,3000,'',NULL)"""
            )
            db.execSQL(
                """INSERT INTO ai_chat_sessions (id,title,createdAtMillis,updatedAtMillis)
                   VALUES (1,'默认会话',1000,2000)"""
            )
            db.execSQL(
                """INSERT INTO ai_chat_messages (id,sessionId,role,content,payloadType,createdAtMillis)
                   VALUES (10,1,'USER','午饭 25','TEXT',1500)"""
            )
        }
        helper.runMigrationsAndValidate(name, 9, true, TuanJiDatabase.MIGRATION_8_9).use { db ->
            assertPreserved(db)
            assertV9IndexesPresent(db)
            db.query("SELECT COUNT(*) FROM transactions WHERE stableId = ''").use {
                it.moveToFirst()
                assertEquals(2, it.getInt(0))
            }
            db.query("SELECT content FROM ai_chat_messages WHERE sessionId = 1 ORDER BY createdAtMillis ASC, id ASC").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals("午饭 25", it.getString(0))
            }
        }
    }

    @Test
    fun upgradeSplitsPreviouslyMissedBankLabelsWithoutAssumingZeroSecondsAreMissing() {
        for (version in 4..5) {
            val name = "capture-label-$version.db"
            helper.createDatabase(name, version).use { db ->
                seed(db)
                db.execSQL("UPDATE transactions SET sourceDraftId='a11y_old', note='无障碍自动记账 · 宁波银行 · 单号 abc123'")
                if (version == 5) db.execSQL("UPDATE transactions SET paymentTimeMillis=60000")
            }
            helper.runMigrationsAndValidate(name, 6, true, TuanJiDatabase.MIGRATION_4_5, TuanJiDatabase.MIGRATION_5_6).use { db ->
                db.query("SELECT note,captureScene,orderRef,paymentMinuteOnly,paymentTimeMillis FROM transactions").use {
                    it.moveToFirst()
                    assertEquals("", it.getString(0))
                    assertEquals("宁波银行", it.getString(1))
                    assertEquals("ABC123", it.getString(2))
                    assertEquals(0, it.getInt(3))
                    if (version == 5) assertEquals(60000L, it.getLong(4))
                }
            }
        }
    }

    @Test
    fun migrationSeparatesOriginalLabelsAndPreservesUserNotesAndMillis() {
        val name = "migration-capture.db"
        helper.createDatabase(name, 4).use { db ->
            seed(db)
            db.execSQL("UPDATE transactions SET occurredAtMillis=123456789, sourceDraftId='a11y_x', note='无障碍自动记账 · 支付宝 · 单号 ORD-1234'")
            db.execSQL("""INSERT INTO transactions
                (id,rootType,amountCents,categoryId,occurredAtMillis,merchant,note,mood,createdByAi,createdAtMillis,stableId,sourceDraftId)
                VALUES (8,'EXPENSE',1300,1,1000,'shop','无障碍自动记账 · 微信 · 午饭','',0,1000,'stable-8','a11y_user')""")
        }
        helper.runMigrationsAndValidate(name, 5, true, TuanJiDatabase.MIGRATION_4_5).use { db ->
            db.query("SELECT note,captureScene,orderRef,occurredAtMillis FROM transactions ORDER BY id").use {
                assertEquals(2, it.count)
                it.moveToFirst()
                assertEquals("", it.getString(0))
                assertEquals("支付宝", it.getString(1))
                assertEquals("ORD-1234", it.getString(2))
                assertEquals(123456789L, it.getLong(3))
                it.moveToNext()
                assertEquals("无障碍自动记账 · 微信 · 午饭", it.getString(0))
            }
        }
    }

    @Test
    fun rebuildingTransactionsWithForeignKeysEnabledPreservesChildren() {
        helper.createDatabase("migration-fk-test.db", 2).use { db ->
            db.setForeignKeyConstraintsEnabled(true)
            seed(db)
            db.beginTransaction()
            try {
                TuanJiDatabase.MIGRATION_2_3.migrate(db)
                assertPreserved(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}

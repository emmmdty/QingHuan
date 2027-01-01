package com.tuanji.bookkeeping

import android.content.Context
import android.content.ContextWrapper
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatRole
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.ai.AiBookkeepingAgent
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.security.AttachmentStorage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 备份往返仪器化测试：证明附件字节与回收站状态能随 JSON 单文件备份完整恢复，
 * 且恢复时不会误删刚还原的附件文件。
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundtripInstrumentedTest {

    @Test
    fun startupKeepsChatImagesUntilLastReferenceIsGone() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        // 给内存库独立的附件目录，确保测试不会清理应用的实际文件。
        val root = File(app.cacheDir, "chat-images-${System.nanoTime()}")
        val context = object : ContextWrapper(app) {
            override fun getFilesDir(): File = root
        }
        val dir = File(root, "attachments").apply { mkdirs() }
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val bytes = byteArrayOf(1, 2, 3)
            fun image(name: String) = File(dir, name).apply { AttachmentStorage.writeEncryptedAtomic(this, bytes) }
            val chat = image("chat.jpg")
            val shared = image("shared.jpg")
            val orphan = image("orphan.jpg")
            val a = repo.createChatSession("会话一")
            val b = repo.createChatSession("会话二")
            for ((sid, file) in listOf(a to chat, a to shared, b to chat)) {
                repo.insertChatMessage(AiChatMessageEntity(
                    sessionId = sid, role = ChatRole.USER, content = "测试", imagePath = file.absolutePath
                ))
            }
            db.categoryDao().insert(CategoryEntity(id = 9001, rootType = RootType.EXPENSE, name = "测试", iconKey = "ic", colorHex = 1L))
            val id = db.transactionDao().insertTransaction(TransactionEntity(
                rootType = RootType.EXPENSE, amountCents = 100, categoryId = 9001, occurredAtMillis = 1_700_000_000_000L
            ))
            db.transactionDao().insertAttachments(listOf(
                TransactionAttachmentEntity(transactionId = id, localPath = shared.absolutePath)
            ))
            repo.ensureSeeded()
            assertFalse(orphan.exists())
            assertArrayEquals(bytes, AttachmentStorage.readPlainBytes(chat))
            repo.deleteChatSession(a)
            assertTrue(chat.isFile)
            assertTrue(shared.isFile)
            repo.deleteChatSession(b)
            assertFalse(chat.exists())
            assertArrayEquals(bytes, AttachmentStorage.readPlainBytes(shared))
        } finally {
            db.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun invalidDefaultAndArchivedTargetsCannotRemoveActiveDefault() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            repo.ensureSeeded()
            val dao = db.ledgerDao()
            val first = dao.getActiveLedgers().single { it.isDefault }
            val other = dao.getActiveLedgers().first { !it.isDefault }
            suspend fun rejected(write: suspend () -> Unit) {
                try {
                    write()
                    throw AssertionError("invalid ledger write accepted")
                } catch (_: IllegalArgumentException) {
                    assertEquals(first.id, dao.getActiveLedgers().single { it.isDefault }.id)
                }
            }
            rejected { repo.archiveLedger(first.id) }
            rejected { repo.setDefaultLedger(Long.MAX_VALUE) }
            repo.archiveLedger(other.id)
            rejected { repo.setDefaultLedger(other.id) }
            rejected { repo.saveLedger(other.copy(isDefault = true)) }
            repo.unarchiveLedger(other.id)
            repo.setDefaultLedger(other.id)
            repo.archiveLedger(first.id)
            assertEquals(other.id, dao.getActiveLedgers().single { it.isDefault }.id)
        } finally {
            db.close()
        }
    }

    @Test
    fun completeBackupClearsEmptyAccountCatalogButLegacyOmissionKeepsIt() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            BookkeepingRepository(context, db).ensureSeeded()
            val payload = BackupManager.parseAndValidate(BackupManager.exportJson(db))
            assertTrue(payload.accounts.isNotEmpty())
            val empty = payload.copy(accounts = emptyList())
            BackupManager.importPayload(db, empty.copy(completeCatalogs = false))
            assertEquals(payload.accounts.size, db.paymentAccountDao().getAllAccounts().size)
            BackupManager.importPayload(db, empty)
            assertTrue(db.paymentAccountDao().getAllAccounts().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun restoreRejectsDuplicateLedgerIdsAndNormalizesLegacyDefaults() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            BookkeepingRepository(context, db).ensureSeeded()
            val payload = BackupManager.parseAndValidate(BackupManager.exportJson(db))
            val dao = db.ledgerDao()
            val original = dao.getAllLedgers()
            val first = payload.ledgers.first()
            try {
                BackupManager.importPayload(db, payload.copy(ledgers = listOf(first, first)))
                throw AssertionError("duplicate ledger accepted")
            } catch (_: IllegalArgumentException) {
                assertEquals(original, dao.getAllLedgers())
            }
            val legacy = payload.ledgers.map { it.copy(isDefault = true, isArchived = it.id == first.id) }
            BackupManager.importPayload(db, payload.copy(ledgers = legacy))
            assertTrue(!dao.getAllLedgers().single { it.isDefault }.isArchived)
            BackupManager.importPayload(db, payload.copy(ledgers = legacy.map { it.copy(isDefault = false) }))
            assertEquals(1, dao.getActiveLedgers().count { it.isDefault })
        } finally {
            db.close()
        }
    }

    @Test
    fun restoreSplitsLegacyLabelButKeepsUserTextAndMinutePrecision() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            db.categoryDao().insert(CategoryEntity(id = 11L, rootType = RootType.EXPENSE, name = "测试", iconKey = "ic", colorHex = 1L))
            val old = TransactionEntity(rootType = RootType.EXPENSE, amountCents = 1500L, categoryId = 11L,
                occurredAtMillis = 1_800_000_000_000L, sourceDraftId = "a11y_old", note = "无障碍自动记账 · 拼多多 · 单号 order123")
            val dao = db.transactionDao()
            dao.insertTransaction(old)
            val edited = old.copy(sourceDraftId = "a11y_user", note = old.note + " 午餐",
                paymentTimeMillis = old.occurredAtMillis, paymentMinuteOnly = true)
            dao.insertTransaction(edited)
            val payload = BackupManager.parseAndValidate(BackupManager.exportJson(db))
            dao.deleteAllTransactions()
            BackupManager.importPayload(db, payload)
            val clean = dao.getBySourceDraftId("a11y_old")!!
            assertEquals("", clean.note)
            assertEquals("拼多多", clean.captureScene)
            assertEquals("ORDER123", clean.orderRef)
            val retained = dao.getBySourceDraftId("a11y_user")!!
            assertEquals(edited.note, retained.note)
            assertTrue(retained.paymentMinuteOnly)
        } finally {
            db.close()
        }
    }

    @Test
    fun exportThenImport_preservesAttachmentFileAndRecycleBinState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "backup_roundtrip_test_${System.currentTimeMillis()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val attDir = File(context.filesDir, "attachments")
        attDir.mkdirs()
        attDir.listFiles()?.forEach { it.delete() }

        val db = Room.databaseBuilder(context, TuanJiDatabase::class.java, dbName).build()
        try {
            db.categoryDao().insert(CategoryEntity(id = 11L, rootType = RootType.EXPENSE, name = "测试", iconKey = "ic", colorHex = 1L))
            val txId = db.transactionDao().insertTransaction(
                TransactionEntity(
                    rootType = RootType.EXPENSE,
                    amountCents = 5_678L,
                    categoryId = 11L,
                    occurredAtMillis = 1_700_000_000_000L,
                    sourceDraftId = "a11y_backup",
                    paymentTimeMillis = 1_700_000_000_123L,
                    captureScene = "微信",
                    orderRef = "REF-QH-123",
                    merchant = "带小票的账单",
                    deletedAtMillis = 1_700_000_100_000L
                )
            )
            val photo = File(attDir, "original_receipt.jpg")
            val bytes = ByteArray(1_048_576) { (it % 251).toByte() }
            photo.writeBytes(bytes)
            db.transactionDao().insertAttachments(
                listOf(TransactionAttachmentEntity(transactionId = txId, localPath = photo.absolutePath, caption = "小票"))
            )

            val json = BackupManager.exportJson(db, attDir)
            assertTrue(json.contains("original_receipt.jpg"))

            // 模拟换机前的清空：删库内容 + 删私有附件，确保恢复只能依赖备份文件本身
            db.transactionDao().deleteAllTransactions()
            attDir.listFiles()?.forEach { it.delete() }
            assertEquals(0, db.transactionDao().count())

            val summary = BackupManager.importPayload(db, BackupManager.parseAndValidate(json), attDir)
            assertEquals(1, summary.transactionCount)

            val restored = db.transactionDao().getAllIncludingDeletedWithDetails().single()
            assertEquals(1_700_000_000_123L, restored.transaction.paymentTimeMillis)
            assertEquals("微信", restored.transaction.captureScene)
            assertEquals("REF-QH-123", restored.transaction.orderRef)
            assertNotNull(restored.transaction.deletedAtMillis)
            assertEquals(1_700_000_100_000L, restored.transaction.deletedAtMillis)
            assertEquals(1, restored.attachments.size)

            val attachmentFile = File(restored.attachments.single().localPath)
            assertTrue(attachmentFile.exists())
            // 恢复落盘后应为静态加密密文，不能以明文存于磁盘，且可透明还原原字节
            assertTrue(AttachmentStorage.isEncryptedFile(attachmentFile))
            assertFalse(attachmentFile.readBytes().contentEquals(bytes))
            assertArrayEquals(bytes, AttachmentStorage.readPlainBytes(attachmentFile))

            // 加密态附件二次导出并恢复，仍完整保留原始字节
            val json2 = BackupManager.exportJson(db, attDir)
            db.transactionDao().deleteAllTransactions()
            attDir.listFiles()?.forEach { it.delete() }
            BackupManager.importPayload(db, BackupManager.parseAndValidate(json2), attDir)
            val restoredAgain = db.transactionDao().getAllIncludingDeletedWithDetails().single()
            val secondFile = File(restoredAgain.attachments.single().localPath)
            assertTrue(AttachmentStorage.isEncryptedFile(secondFile))
            assertArrayEquals(bytes, AttachmentStorage.readPlainBytes(secondFile))

            // 旧明文附件 + 残留临时文件原地迁移测试（真实 AndroidKeyStore）
            val legacyPlain = File(attDir, "legacy_plain.jpg").apply { writeBytes(bytes) }
            val leftoverTmp = File(attDir, "legacy_plain.jpg.mig.tmp").apply { writeBytes(byteArrayOf(9, 9)) }
            val report = AttachmentStorage.migrateDirectory(attDir)
            assertEquals(1, report.cleanedTempFiles)
            assertEquals(1, report.migrated)
            assertEquals(0, report.failed)
            assertFalse(leftoverTmp.exists())
            assertTrue(AttachmentStorage.isEncryptedFile(legacyPlain))
            assertArrayEquals(bytes, AttachmentStorage.readPlainBytes(legacyPlain))
        } finally {
            db.close()
            dbFile.delete()
            attDir.listFiles()?.forEach { it.delete() }
        }
    }

    @Test
    fun multiAccountSubscriptionAndCustomCatalogSurviveBackupAndRestart() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(app, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(app, db)
            db.categoryDao().insert(CategoryEntity(id = 101L, rootType = RootType.EXPENSE, name = "通讯数码", iconKey = "shop_digital", colorHex = 0xFF7E57C2))
            db.categoryDao().insert(CategoryEntity(id = 102L, rootType = RootType.EXPENSE, parentId = 101L, name = "AI工具", iconKey = "sub_ai", colorHex = 0xFF7E57C2))
            db.ledgerDao().insert(LedgerEntity(id = 1L, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, isDefault = true))
            val s1 = db.amortizationDao().insert(
                AmortizationItemEntity(
                    name = "ChatGPT Plus",
                    itemType = AmortizationItemType.SUBSCRIPTION,
                    categoryLabel = "AI工具",
                    iconKey = "sub_ai",
                    colorHex = 0xFF7E57C2,
                    purchasePriceCents = 14_400L,
                    purchaseDateMillis = 1_798_000_000_000L,
                    cycleDays = 30,
                    billingCycleLabel = "按月",
                    accountLabel = "主号"
                )
            )
            val s2 = db.amortizationDao().insert(
                AmortizationItemEntity(
                    name = "ChatGPT Plus",
                    itemType = AmortizationItemType.SUBSCRIPTION,
                    categoryLabel = "AI工具",
                    iconKey = "sub_ai",
                    colorHex = 0xFF7E57C2,
                    purchasePriceCents = 14_400L,
                    purchaseDateMillis = 1_798_000_000_000L,
                    cycleDays = 30,
                    billingCycleLabel = "按月",
                    accountLabel = "工作号"
                )
            )
            db.recurringDao().insertBill(
                RecurringBillEntity(
                    title = "ChatGPT Plus",
                    amountCents = 14_400L,
                    categoryId = 102L,
                    startAtMillis = 1_798_000_000_000L,
                    cycle = RecurringCycle.MONTHLY,
                    sourceAmortizationItemId = s2,
                    accountLabel = "工作号"
                )
            )

            val encrypted = repo.exportEncryptedBackupJson("t9pass123")
            val summary = repo.importBackupJson(encrypted, "t9pass123")
            assertEquals(2, summary.amortizationCount)
            assertEquals(1, summary.recurringBillCount)

            // 重启调用 ensureSeeded 时不应把旧内置分类（如“餐饮美食”）重新塞回自定义目录
            repo.ensureSeeded()
            val allCats = db.categoryDao().getAllCategories()
            assertFalse(allCats.any { it.name == "餐饮美食" })
            assertTrue(allCats.any { it.name == "AI工具" })

            val restoredSubs = db.amortizationDao().getAll().sortedBy { it.id }
            assertEquals(listOf("主号", "工作号"), restoredSubs.map { it.accountLabel })
            assertEquals(listOf(s1, s2), restoredSubs.map { it.id })
            assertEquals("工作号", db.recurringDao().getAllBills().single().accountLabel)
        } finally {
            app.getSharedPreferences("tuanji_ledger_meta_v1", Context.MODE_PRIVATE).edit().clear().commit()
            db.close()
        }
    }

    @Test
    fun aiAgentSmartEntryDraftsBeforeConfirmAndRejectsBoundaries() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(app, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(app, db)
            repo.ensureSeeded()
            val agent = AiBookkeepingAgent(repo)

            val subTurn = agent.handleUserPrompt("ChatGPT Plus 20 美元/月 账号A", null, allowNetwork = false)
            assertEquals(ChatPayloadType.DRAFT_TRANSACTIONS, subTurn.message.payloadType)
            val subDraft = AiDraftPayloadCodec.decode(subTurn.message.payloadJson)?.assetDraft
            assertNotNull(subDraft)
            assertEquals("SUBSCRIPTION", subDraft!!.itemType)
            assertEquals("ChatGPT Plus", subDraft.name)
            assertEquals("账号A", subDraft.accountLabel)
            assertEquals(14_400L, subDraft.amountCents)
            assertEquals(30, subDraft.cycleDays)
            assertFalse(subDraft.saved)
            // 确认前不落库
            assertEquals(0, db.amortizationDao().getAll().size)

            val itemTurn = agent.handleUserPrompt("买了一台 MacBook Pro 14999元 用4年", null, allowNetwork = false)
            assertEquals(ChatPayloadType.DRAFT_TRANSACTIONS, itemTurn.message.payloadType)
            val itemDraft = AiDraftPayloadCodec.decode(itemTurn.message.payloadJson)?.assetDraft
            assertNotNull(itemDraft)
            assertEquals("DURABLE_ASSET", itemDraft!!.itemType)
            assertEquals(1_499_900L, itemDraft.amountCents)
            assertEquals(1460, itemDraft.cycleDays)
            assertTrue(itemDraft.alsoRecordTransaction)
            assertEquals(0, db.amortizationDao().getAll().size)
            assertEquals(0, db.transactionDao().count())

            val askTurn = agent.handleUserPrompt("ChatGPT", null, allowNetwork = false)
            assertEquals(ChatPayloadType.TEXT, askTurn.message.payloadType)
            assertTrue(askTurn.message.content.contains("金额"))

            val apiTurn = agent.handleUserPrompt("订阅 OpenAI API 中转站 50元/月", null, allowNetwork = false)
            assertEquals(ChatPayloadType.TEXT, apiTurn.message.payloadType)
            assertTrue(apiTurn.message.content.contains("API"))

            assertEquals(null, repo.getLocalHarnessGrant())
            val balDraft = agent.handleUserPrompt("把微信零钱余额改成 3200", null, allowNetwork = false)
            assertEquals(ChatPayloadType.DRAFT_TRANSACTIONS, balDraft.message.payloadType)
            val snaps = AiDraftPayloadCodec.decode(balDraft.message.payloadJson)?.snapshots.orEmpty()
            assertEquals(1, snaps.size)
            assertEquals(320_000L, snaps.single().entries["微信零钱"])
            assertEquals(0, db.transactionDao().count())
            assertEquals(0, db.assetSnapshotDao().getPeriodsWithEntries().size)
        } finally {
            db.close()
        }
    }
}

package com.tuanji.bookkeeping

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.core.model.PendingCategoryIds
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.PersonalMemoryStore
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.AliasStatus
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryFacts
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * A08 数据层仪器化测试：在真实 Room 库上验证学习证据与交易写入的原子性、
 * 纠错撤回、删除/撤销/暂停/单次不记住、清除保留账单、备份不含记忆、
 * 恢复旧备份不重建偏好，以及 v9→v10 迁移后的默认设置。
 */
@RunWith(AndroidJUnit4::class)
class PersonalMemoryInstrumentedTest {

    private fun openDb(): TuanJiDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    private fun dateMillis(iso: String): Long =
        LocalDate.parse(iso).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun facts(
        stableId: String,
        ledgerId: Long,
        categoryId: Long = 10L,
        merchant: String = "面馆",
        platformId: Long? = null,
        accountId: Long? = null,
        personId: Long? = null
    ) = MemoryFacts(
        transactionStableId = stableId,
        direction = RootType.EXPENSE.name,
        ledgerIds = listOf(ledgerId),
        merchant = merchant,
        categoryId = categoryId,
        platformId = platformId,
        paymentAccountId = accountId,
        personId = personId
    )

    @Test
    fun localNoteRequiresAnAppliedPreferenceBeforeSupplyingAMerchant() = runBlocking {
        val db = openDb()
        try {
            val store = PersonalMemoryStore(db)
            val repo = BookkeepingRepository(ApplicationProvider.getApplicationContext<Context>(), db)
            val ledger = db.ledgerDao().insert(LedgerEntity(name = "日常账本", iconKey = "ic", colorHex = 0, isDefault = true))
            db.categoryDao().insert(CategoryEntity(id = 10, rootType = RootType.EXPENSE, name = "餐饮", iconKey = "ic", colorHex = 0))
            val person = db.personDao().insert(PersonEntity(name = "小林", iconKey = "ic", colorHex = 0))
            store.saveRule(PreferenceRule(ledgerId = ledger, direction = "EXPENSE", merchantKey = "超市",
                field = MemoryField.PERSON, targetValue = person))
            val today = LocalDate.now()
            suspend fun learn(name: String, daysAgo: Long) = db.withTransaction {
                store.applyTransactionMutationInTransaction(null, facts("$name-$daysAgo", ledger, merchant = name),
                    LearningOptions(), nowMillis = dateMillis(today.minusDays(daysAgo).toString()))
            }
            suspend fun prefill(note: String, category: String = "") = repo.prefillAiDraftsWithMemory(
                listOf(AiTransactionDraft("local", amountYuan = 28.0, note = note, categoryName = category)),
                fromLocalText = true
            ).single()
            learn("饭", 1)
            learn("楼下", 3)
            for (note in listOf("晚饭 28", "楼下买水 5", "超市买水果 15")) {
                val draft = prefill(note)
                assertEquals(note, "", draft.merchant)
                assertTrue(note, draft.memoryBasis.isEmpty())
            }
            for (day in 2L downTo 0L) learn("楼下", day)
            val filled = prefill("楼下买水 5")
            assertEquals("楼下", filled.merchant)
            assertEquals("餐饮", filled.categoryName)
            assertTrue(filled.memoryBasis.single().contains("4 次"))
            val explicit = prefill("楼下买水 5", "餐饮")
            assertEquals("", explicit.merchant)
            assertTrue(explicit.memoryBasis.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun memoryLifecycle_persistsEditsClearsAndNeverComesBackFromBackup() = runBlocking {
        val db = openDb()
        try {
            val store = PersonalMemoryStore(db)
            val ledgerId = db.ledgerDao().insert(LedgerEntity(name = "默认账本", iconKey = "ic", colorHex = 0))
            db.categoryDao().insert(
                CategoryEntity(id = 99L, rootType = RootType.EXPENSE, name = "餐饮", iconKey = "ic", colorHex = 0)
            )
            val now1 = dateMillis("2026-12-01")
            val now2 = dateMillis("2026-12-02")

            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = null,
                    current = facts("stable-1", ledgerId, categoryId = 10L),
                    options = LearningOptions(),
                    nowMillis = now1
                )
            }
            var evidence = store.getAllEvidence()
            assertEquals(2, evidence.size) // 分类 + 账本
            assertEquals(10L, evidence.single { it.field == MemoryField.CATEGORY }.targetValue)

            // 纠错改分类：旧贡献撤回，新贡献只记一次。
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = facts("stable-1", ledgerId, categoryId = 10L),
                    current = facts("stable-1", ledgerId, categoryId = 20L),
                    options = LearningOptions(origin = EvidenceOrigin.USER_CORRECTION),
                    nowMillis = now2
                )
            }
            evidence = store.getAllEvidence()
            assertEquals(1, evidence.count { it.field == MemoryField.CATEGORY })
            assertEquals(20L, evidence.single { it.field == MemoryField.CATEGORY }.targetValue)

            // 写入真实账单（保留稳定 ID），导出旧备份（不应包含记忆），再清除记忆。
            val txId = db.transactionDao().insertTransaction(
                TransactionEntity(
                    rootType = RootType.EXPENSE,
                    amountCents = 1800L,
                    categoryId = 20L,
                    occurredAtMillis = now1,
                    merchant = "面馆",
                    stableId = "stable-1"
                )
            )
            db.transactionDao().insertLedgerRefs(listOf(TransactionLedgerCrossRef(txId, ledgerId)))
            val backupBeforeClear = BackupManager.exportJson(db)
            assertFalse(backupBeforeClear.contains("memory_"))
            assertFalse(backupBeforeClear.contains("stable-1\",\"field"))

            val aliasId = store.saveAlias(
                AliasEntry(
                    ledgerId = ledgerId,
                    alias = "老王家",
                    aliasKey = MemoryEngine.normalizeKey("老王家")!!,
                    targetMerchant = "老王面馆",
                    targetMerchantKey = MemoryEngine.normalizeKey("老王面馆")!!
                ),
                now2
            )
            assertTrue(aliasId > 0L)
            store.saveRule(
                PreferenceRule(
                    ledgerId = ledgerId,
                    merchantKey = MemoryEngine.normalizeKey("老王面馆"),
                    field = MemoryField.CATEGORY,
                    targetValue = 99L
                ),
                now2
            )
            assertNotNull(
                store.recommend(
                    PreferenceQuery(ledgerId = ledgerId, direction = "EXPENSE", merchant = "老王家"),
                    now2
                ).fields[MemoryField.CATEGORY]
            )

            db.withTransaction { store.clearPersonalMemoryInTransaction(now2) }
            assertTrue(store.getAllEvidence().isEmpty())
            assertTrue(store.getAllAliases().isEmpty())
            assertTrue(store.getAllRules().isEmpty())
            assertEquals(1L, store.getMeta().clearedGeneration)
            // 清除只删记忆，不删账单。
            assertNotNull(db.transactionDao().getById(txId))

            // 恢复清除前的旧备份：备份不含记忆表，账单恢复后也不会重建已清除偏好。
            val payload = BackupManager.parseAndValidate(backupBeforeClear)
            BackupManager.importPayload(db, payload)
            db.withTransaction { store.reconcileAfterRestore(now2) }
            assertTrue(store.getAllEvidence().isEmpty())
            assertNotNull(db.transactionDao().getByStableId("stable-1"))
            val afterRestore = store.recommend(
                PreferenceQuery(ledgerId = ledgerId, direction = "EXPENSE", merchant = "面馆"),
                now2
            )
            assertNull(afterRestore.fields[MemoryField.CATEGORY])
        } finally {
            db.close()
        }
    }

    @Test
    fun deletePauseSingleTimeAndDefaults_areEnforcedAtDataLayer() = runBlocking {
        val db = openDb()
        try {
            val store = PersonalMemoryStore(db)
            val ledgerId = db.ledgerDao().insert(LedgerEntity(name = "默认账本", iconKey = "ic", colorHex = 0))
            val now = dateMillis("2026-12-19")

            // 默认设置：基础字段学习开启，账户/关联人关闭。
            val defaults = store.getSettings()
            assertTrue(defaults.preferencesEnabled)
            assertFalse(defaults.learningPaused)
            assertFalse(defaults.accountLearningEnabled)
            assertFalse(defaults.personLearningEnabled)

            // 新交易带账户/关联人但默认不学习它们。
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = null,
                    current = facts("s1", ledgerId, accountId = 7L, personId = 8L),
                    options = LearningOptions(),
                    nowMillis = now
                )
            }
            val fields = store.getAllEvidence().map { it.field }.toSet()
            assertTrue(MemoryField.CATEGORY in fields)
            assertFalse(MemoryField.PAYMENT_ACCOUNT in fields)
            assertFalse(MemoryField.PERSON in fields)

            // 暂停学习：新增不写入；删除/撤回仍生效。
            store.updateSettings(defaults.copy(learningPaused = true), now)
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = null,
                    current = facts("s2", ledgerId, categoryId = 30L),
                    options = LearningOptions(),
                    nowMillis = now
                )
            }
            assertTrue(store.getAllEvidence().none { it.transactionStableId == "s2" })
            db.withTransaction { store.removeEvidenceForTransaction("s1") }
            assertTrue(store.getAllEvidence().isEmpty())

            // 恢复学习；关闭使用后不查询偏好。
            store.updateSettings(defaults, now)
            store.saveRule(
                PreferenceRule(
                    merchantKey = MemoryEngine.normalizeKey("面馆"),
                    field = MemoryField.CATEGORY,
                    targetValue = 99L
                ),
                now
            )
            store.updateSettings(defaults.copy(preferencesEnabled = false), now)
            val disabledRec = store.recommend(
                PreferenceQuery(ledgerId = ledgerId, direction = "EXPENSE", merchant = "面馆"),
                now
            )
            assertTrue(disabledRec.fields.isEmpty())

            // 单次不记住：已有贡献撤回，新交易不写入。
            store.updateSettings(defaults, now)
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = null,
                    current = facts("s3", ledgerId, categoryId = 20L),
                    options = LearningOptions(),
                    nowMillis = now
                )
            }
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = facts("s3", ledgerId, categoryId = 20L),
                    current = facts("s3", ledgerId, categoryId = 40L),
                    options = LearningOptions(remember = false),
                    nowMillis = now
                )
            }
            assertTrue(store.getAllEvidence().none { it.transactionStableId == "s3" })

            // 模型回填与批量/导入历史不投票。
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = null,
                    current = facts("s4", ledgerId, categoryId = 50L),
                    options = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL),
                    nowMillis = now
                )
            }
            assertTrue(store.getAllEvidence().none { it.transactionStableId == "s4" })
        } finally {
            db.close()
        }
    }

    @Test
    fun aliasAndExplicitRule_areStoredAndManagedSeparately() = runBlocking {
        val db = openDb()
        try {
            val store = PersonalMemoryStore(db)
            val ledgerId = db.ledgerDao().insert(LedgerEntity(name = "默认账本", iconKey = "ic", colorHex = 0))
            db.categoryDao().insert(
                CategoryEntity(id = 12L, rootType = RootType.EXPENSE, name = "餐饮", iconKey = "ic", colorHex = 0)
            )
            val now = dateMillis("2026-12-19")
            val aliasId = store.saveAlias(
                AliasEntry(
                    ledgerId = ledgerId,
                    alias = "老王家",
                    aliasKey = MemoryEngine.normalizeKey("老王家")!!,
                    targetMerchant = "老王面馆",
                    targetMerchantKey = MemoryEngine.normalizeKey("老王面馆")!!
                ),
                now
            )
            val ruleId = store.saveRule(
                PreferenceRule(
                    ledgerId = ledgerId,
                    merchantKey = MemoryEngine.normalizeKey("老王面馆"),
                    field = MemoryField.CATEGORY,
                    targetValue = 12L
                ),
                now
            )
            val rec = store.recommend(
                PreferenceQuery(ledgerId = ledgerId, direction = "EXPENSE", merchant = "老王家"),
                now
            )
            assertEquals(AliasStatus.RESOLVED, rec.aliasStatus)
            assertEquals(12L, rec.fields.getValue(MemoryField.CATEGORY).value)

            // 归档目标不参与匹配，即使显式规则仍指向它。
            val category = db.categoryDao().getAllCategories().first { it.id == 12L }
            db.categoryDao().update(category.copy(isArchived = true))
            val archivedRec = store.recommend(
                PreferenceQuery(ledgerId = ledgerId, direction = "EXPENSE", merchant = "老王家"),
                now
            )
            assertNull(archivedRec.fields[MemoryField.CATEGORY])
            db.categoryDao().update(category)

            store.setAliasEnabled(aliasId, false, now)
            store.setRuleEnabled(ruleId, false, now)
            val afterDisable = store.recommend(
                PreferenceQuery(ledgerId = ledgerId, direction = "EXPENSE", merchant = "老王家"),
                now
            )
            assertEquals(AliasStatus.NONE, afterDisable.aliasStatus)
            assertTrue(afterDisable.fields.isEmpty())
            store.deleteAlias(aliasId)
            store.deleteRule(ruleId)
            assertTrue(store.getAllAliases().isEmpty())
            assertTrue(store.getAllRules().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun pendingCategoryIsNeverLearned_andGroupDeletionKeepsOtherFields() = runBlocking {
        val db = openDb()
        try {
            val store = PersonalMemoryStore(db)
            val ledgerId = db.ledgerDao().insert(LedgerEntity(name = "默认账本", iconKey = "ic", colorHex = 0))

            // 同商户多笔分类证据（按时间顺序写入，避免未来日期被窗口裁剪）。
            val merchantKey = MemoryEngine.normalizeKey("面馆")!!
            listOf("2026-12-10", "2026-12-11", "2026-12-12").forEachIndexed { idx, day ->
                db.withTransaction {
                    store.applyTransactionMutationInTransaction(
                        previous = null,
                        current = facts("group-$idx", ledgerId, categoryId = 20L),
                        options = LearningOptions(),
                        nowMillis = dateMillis(day)
                    )
                }
            }
            // 落库为系统“待分类”（负数 ID）的交易不产生分类学习证据，账本证据仍可正常存在。
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = null,
                    current = facts("pending-1", ledgerId, categoryId = PendingCategoryIds.EXPENSE),
                    options = LearningOptions(),
                    nowMillis = dateMillis("2026-12-13")
                )
            }
            val pendingEvidence = store.getAllEvidence()
            assertTrue(pendingEvidence.none { it.field == MemoryField.CATEGORY && it.transactionStableId == "pending-1" })
            assertTrue(pendingEvidence.any { it.field == MemoryField.LEDGER && it.transactionStableId == "pending-1" })

            assertEquals(3, store.getAllEvidence().count { it.field == MemoryField.CATEGORY && it.merchantKey == merchantKey })
            store.deleteEvidenceForGroup(
                GroupKey(
                    ledgerId = ledgerId,
                    direction = "EXPENSE",
                    merchantKey = merchantKey,
                    scene = null,
                    field = MemoryField.CATEGORY
                )
            )
            val remaining = store.getAllEvidence()
            assertTrue(remaining.none { it.field == MemoryField.CATEGORY && it.merchantKey == merchantKey })
            assertTrue(remaining.any { it.field == MemoryField.LEDGER && it.transactionStableId == "pending-1" })
            assertTrue(remaining.any { it.field == MemoryField.LEDGER && it.transactionStableId == "group-0" })
        } finally {
            db.close()
        }
    }

    @Test
    fun reconcileAfterRestore_dropsEvidenceThatNoLongerMatchesBill() = runBlocking {
        val db = openDb()
        try {
            val store = PersonalMemoryStore(db)
            val ledgerId = db.ledgerDao().insert(LedgerEntity(name = "默认账本", iconKey = "ic", colorHex = 0))
            val now = dateMillis("2026-12-19")
            val txId = db.transactionDao().insertTransaction(
                TransactionEntity(
                    rootType = RootType.EXPENSE,
                    amountCents = 100L,
                    categoryId = 10L,
                    occurredAtMillis = now,
                    merchant = "面馆",
                    stableId = "stable-reconcile"
                )
            )
            db.transactionDao().insertLedgerRefs(listOf(TransactionLedgerCrossRef(txId, ledgerId)))
            db.withTransaction {
                store.applyTransactionMutationInTransaction(
                    previous = null,
                    current = facts("stable-reconcile", ledgerId, categoryId = 10L),
                    options = LearningOptions(),
                    nowMillis = now
                )
            }
            assertTrue(store.getAllEvidence().isNotEmpty())

            // 模拟恢复后同稳定 ID 账单字段已变化：不一致的旧证据必须丢弃，不能补票重建。
            db.transactionDao().updateTransaction(
                db.transactionDao().getById(txId)!!.copy(categoryId = 77L)
            )
            db.withTransaction { store.reconcileAfterRestore(now) }
            assertTrue(store.getAllEvidence().none { it.field == MemoryField.CATEGORY })
            assertEquals(1, store.getAllEvidence().count { it.field == MemoryField.LEDGER })
        } finally {
            db.close()
        }
    }
}

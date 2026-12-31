package com.tuanji.bookkeeping

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.Direction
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
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.EventBalanceStatus
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventItemDraft
import com.tuanji.bookkeeping.domain.EventParticipantDraft
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * A16 数据层仪器化测试：在真实 Room 库上验证活动账单元（分项/垫付/应收应付/结算）、
 * 转账、周期账单、备份往返、并发幂等和大账本压力。每个用例使用独立内存库，不触碰模拟器已有数据。
 */
@RunWith(AndroidJUnit4::class)
class A16PlanningFeaturesInstrumentedTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    /** 测试侧把旧实体写法映射为统一草稿，实际仍走唯一 saveDraft 写入路径。 */
    private fun testDraft(
        tx: TransactionEntity,
        ledgerIds: List<Long>,
        attachmentPaths: List<String>
    ): TransactionDraft {
        val root = when (tx.rootType) {
            RootType.EXPENSE -> DraftRootType.EXPENSE
            RootType.INCOME -> DraftRootType.INCOME
            RootType.EXCLUDED -> DraftRootType.EXCLUDED
        }
        val direction = when (root) {
            DraftRootType.EXPENSE -> FieldEvidence(Direction.EXPENSE, EvidenceSource.USER_EXPLICIT)
            DraftRootType.INCOME -> FieldEvidence(Direction.INCOME, EvidenceSource.USER_EXPLICIT)
            DraftRootType.EXCLUDED -> FieldEvidence()
        }
        val offsetKind = when (tx.offsetKind) {
            com.tuanji.bookkeeping.data.model.OffsetKind.REFUND -> DraftOffsetKind.REFUND
            com.tuanji.bookkeeping.data.model.OffsetKind.REIMBURSEMENT -> DraftOffsetKind.REIMBURSEMENT
            null -> null
        }
        return TransactionDraft(
            draftId = DraftId(
                tx.sourceDraftId?.takeIf { it.isNotBlank() }
                    ?: tx.stableId.takeIf { it.isNotBlank() }
                    ?: "test-${tx.id.takeIf { it != 0L } ?: java.util.UUID.randomUUID()}"
            ),
            source = DraftSource.MANUAL,
            status = DraftStatus.CONFIRMED,
            occurredAt = DraftTime.fromEpochMillis(tx.occurredAtMillis, TimePrecision.MINUTE, zone.id),
            amountCents = FieldEvidence(tx.amountCents, EvidenceSource.USER_EXPLICIT),
            rootType = FieldEvidence(root, EvidenceSource.USER_EXPLICIT),
            direction = direction,
            category = FieldEvidence(CategoryAssignment.Resolved(tx.categoryId), EvidenceSource.USER_EXPLICIT),
            ledgerIds = FieldEvidence(ledgerIds, EvidenceSource.USER_EXPLICIT),
            merchant = FieldEvidence(tx.merchant, EvidenceSource.USER_EXPLICIT),
            platformId = FieldEvidence(tx.platformId, EvidenceSource.USER_EXPLICIT),
            paymentAccountId = FieldEvidence(tx.paymentAccountId, EvidenceSource.USER_EXPLICIT),
            personId = FieldEvidence(tx.personId, EvidenceSource.USER_EXPLICIT),
            note = tx.note,
            mood = tx.mood,
            amortizationItemId = tx.amortizationItemId,
            offsetTargetId = tx.offsetTargetId,
            offsetKind = offsetKind,
            transferAccountId = tx.transferAccountId,
            attachmentPaths = attachmentPaths,
            existingTransactionId = tx.id.takeIf { it != 0L },
            stableId = tx.stableId.takeIf { it.isNotBlank() },
            sourceDraftId = tx.sourceDraftId?.takeIf { it.isNotBlank() },
            createdByAi = tx.createdByAi,
            createdAtMillis = tx.createdAtMillis
        )
    }

    private suspend fun BookkeepingRepository.saveTransaction(
        tx: TransactionEntity,
        ledgerIds: List<Long>,
        attachmentPaths: List<String>,
        learning: LearningOptions = LearningOptions()
    ): Long = saveDraft(testDraft(tx, ledgerIds, attachmentPaths), learning)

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

    private suspend fun firstExpenseCategory(db: TuanJiDatabase): Long {
        val cats = db.categoryDao().getAllCategories()
        val l1 = cats.first { it.rootType == RootType.EXPENSE && it.parentId == null && it.id > 0 }
        return cats.firstOrNull { it.parentId == l1.id }?.id ?: l1.id
    }

    private suspend fun secondExpenseCategory(db: TuanJiDatabase, exclude: Long): Long {
        val cats = db.categoryDao().getAllCategories()
        return cats.first { it.rootType == RootType.EXPENSE && it.id > 0 && it.id != exclude && !it.isArchived }.id
    }

    private suspend fun defaultLedger(db: TuanJiDatabase): Long =
        db.ledgerDao().getActiveLedgers().first { it.isDefault }.id

    private fun at(year: Int, month: Int, day: Int, hour: Int = 10): Long =
        LocalDateTime.of(year, month, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    private suspend fun activeSummary(db: TuanJiDatabase): com.tuanji.bookkeeping.domain.LedgerPeriodSummary {
        return LedgerMath.summarize(db.transactionDao().getAllActiveEntities())
    }

    private suspend fun failureOf(block: suspend () -> Unit): Throwable {
        try {
            block()
        } catch (err: Throwable) {
            return err
        }
        throw AssertionError("期望抛出异常，但操作成功")
    }

    private suspend fun assertSelfCheckClean(db: TuanJiDatabase, repo: BookkeepingRepository) {
        val report = repo.runLedgerSelfCheck()
        assertTrue("账本自检不应有差异: ${report.anomalies.joinToString { it.code + ":" + it.message }}", report.isClean)
    }

    private suspend fun eventDetails(db: TuanJiDatabase, eventId: Long): EventWithDetails =
        requireNotNull(db.eventDao().getWithDetailsById(eventId))

    private suspend fun balancesOf(db: TuanJiDatabase, eventId: Long): List<EventBalance> =
        EventAccounting.computeBalances(eventDetails(db, eventId))

    private fun selfFrontedDraft(
        db: TuanJiDatabase,
        categoryId: Long,
        totalCents: Long,
        occurredAt: Long,
        accountId: Long?,
        sourceDraftId: String,
        title: String = "三人火锅",
        otherNames: List<String> = listOf("甲", "乙")
    ): EventDraft {
        val shares = List(otherNames.size + 1) { totalCents / (otherNames.size + 1) }
            .toMutableList()
            .also { it[0] += totalCents - it.sum() }
        return EventDraft(
            sourceDraftId = sourceDraftId,
            title = title,
            occurredAtMillis = occurredAt,
            participants = listOf(EventParticipantDraft("我", isSelf = true)) +
                otherNames.map { EventParticipantDraft(it) },
            items = listOf(
                EventItemDraft(
                    categoryId = categoryId,
                    title = "项目",
                    totalCents = totalCents,
                    payerIndex = 0,
                    shares = shares
                )
            ),
            selfPaymentAccountId = accountId
        )
    }

    @Test
    fun eventLedger_selfFronted300By3_payableAndSettleBehaviorAndDeleteGuard() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val acc1 = accounts[0].id
            val acc2 = accounts[1].id
            val draft = selfFrontedDraft(
                db = db,
                categoryId = cat,
                totalCents = 30_000L,
                occurredAt = at(2026, 12, 20),
                accountId = acc1,
                sourceDraftId = "evt-self-300"
            )
            val saved = repo.saveEvent(draft)
            // 一条本人份额支出 + 一条本人垫付不计收支流水
            assertEquals(2, saved.transactionIds.size)
            val event = eventDetails(db, saved.eventId)
            assertEquals(1, event.items.size)
            assertEquals(1, event.payments.size)
            assertEquals(30_000L, event.payments.single().amountCents)
            assertEquals(EventPaymentKind.ADVANCE, event.payments.single().kind)
            val linkedAdvance = db.transactionDao().getById(event.payments.single().linkedTransactionId!!)!!
            assertEquals(RootType.EXCLUDED, linkedAdvance.rootType)
            assertEquals(30_000L, linkedAdvance.amountCents)
            assertEquals(acc1, linkedAdvance.paymentAccountId)

            // 主账本只计本人份额 100 元，垫付 300 元为不计收支，不重复计支出
            var summary = activeSummary(db)
            assertEquals(10_000L, summary.netExpenseCents)
            assertEquals(0L, summary.incomeCents)
            assertEquals(30_000L, summary.excludedCents)
            val initialBalances = balancesOf(db, saved.eventId)
            assertEquals(2, initialBalances.size)
            assertTrue(initialBalances.all {
                it.direction == EventBalanceDirection.RECEIVABLE &&
                    it.openCents == 10_000L &&
                    it.status == EventBalanceStatus.OPEN
            })
            assertSelfCheckClean(db, repo)

            // 未结清往来阻止删除整个活动
            assertTrue(failureOf { repo.deleteEvent(saved.eventId) } is IllegalStateException)
            assertNull(db.eventDao().getEventById(saved.eventId)!!.deletedAtMillis)

            val jiaId = initialBalances.first { it.participantName == "甲" }.participantId
            val yiId = initialBalances.first { it.participantName == "乙" }.participantId

            // 活动子账单不能按普通账单编辑/删除/单独恢复
            val itemPosting = event.transactions.first { it.eventItemId != null }
            assertTrue(
                failureOf {
                    repo.saveTransaction(
                        tx = itemPosting.copy(amountCents = 9_000L),
                        ledgerIds = listOf(ledger),
                        attachmentPaths = emptyList()
                    )
                } is IllegalStateException
            )
            assertTrue(failureOf { repo.deleteTransaction(itemPosting) } is IllegalStateException)
            assertTrue(failureOf { repo.restoreTransaction(itemPosting.id) } is IllegalStateException)
            assertTrue(failureOf { repo.permanentlyDeleteTransaction(itemPosting.id) } is IllegalStateException)

            // 甲部分收款 40 元、再收 60 元结清；流水均为不计收支
            val partialTxId = repo.settleEventBalance(
                eventId = saved.eventId,
                participantId = jiaId,
                amountCents = 4_000L,
                accountId = acc2,
                occurredAtMillis = at(2026, 12, 21),
                note = "微信转账"
            )
            val partialTx = db.transactionDao().getById(partialTxId)!!
            assertEquals(RootType.EXCLUDED, partialTx.rootType)
            assertEquals(4_000L, partialTx.amountCents)
            assertEquals(saved.eventId, partialTx.eventId)
            val afterPartial = balancesOf(db, saved.eventId).first { it.participantId == jiaId }
            assertEquals(EventBalanceStatus.PARTIAL, afterPartial.status)
            assertEquals(4_000L, afterPartial.settledCents)
            assertEquals(6_000L, afterPartial.openCents)

            // 超出剩余额度 / 重复结清被拒绝，数据不变
            assertTrue(
                failureOf {
                    repo.settleEventBalance(saved.eventId, jiaId, 6_001L, acc2)
                } is IllegalArgumentException
            )
            assertEquals(6_000L, balancesOf(db, saved.eventId).first { it.participantId == jiaId }.openCents)

            repo.settleEventBalance(saved.eventId, jiaId, 6_000L, acc2, occurredAtMillis = at(2026, 12, 22))
            assertEquals(EventBalanceStatus.SETTLED, balancesOf(db, saved.eventId).first { it.participantId == jiaId }.status)
            assertTrue(failureOf { repo.settleEventBalance(saved.eventId, jiaId, 1L, acc2) } is IllegalArgumentException)
            val beforeCount = db.transactionDao().getAllActiveEntities().size
            failureOf { repo.settleEventBalance(saved.eventId, jiaId, 1L, acc2) }
            assertEquals(beforeCount, db.transactionDao().getAllActiveEntities().size)

            summary = activeSummary(db)
            assertEquals(10_000L, summary.netExpenseCents)
            assertEquals(0L, summary.incomeCents)
            assertEquals(40_000L, summary.excludedCents) // 垫付 300 + 回款 100

            // 乙仍未结清 -> 仍不能删除；结清后可以删除并恢复
            repo.settleEventBalance(saved.eventId, yiId, 10_000L, acc2, occurredAtMillis = at(2026, 12, 22))
            assertSelfCheckClean(db, repo)
            repo.deleteEvent(saved.eventId)
            assertNotNull(db.eventDao().getEventById(saved.eventId)!!.deletedAtMillis)
            assertTrue(eventDetails(db, saved.eventId).transactions.all { it.deletedAtMillis != null })
            assertEquals(0L, activeSummary(db).netExpenseCents)
            assertEquals(0L, activeSummary(db).excludedCents)
            assertSelfCheckClean(db, repo)

            repo.restoreEvent(saved.eventId)
            assertNull(db.eventDao().getEventById(saved.eventId)!!.deletedAtMillis)
            assertTrue(eventDetails(db, saved.eventId).transactions.none { it.deletedAtMillis != null })
            assertEquals(10_000L, activeSummary(db).netExpenseCents)
            assertSelfCheckClean(db, repo)

            // 再次删除后清空回收站：活动与所有子账单彻底删除
            repo.deleteEvent(saved.eventId)
            repo.emptyRecycleBin()
            assertNull(db.eventDao().getEventById(saved.eventId))
            assertTrue(db.transactionDao().getAllByEvent(saved.eventId).isEmpty())
            assertSelfCheckClean(db, repo)
            val payload = BackupManager.parseAndValidate(repo.exportBackupJson())
            assertTrue(payload.events.isEmpty())
        }
    }

    @Test
    fun eventUserExample_multiItemOthersAdvance_settlement10167AndChannelRecord() {
        runWithRepo { db, repo ->
            val catMeal = firstExpenseCategory(db)
            val catTaxi = secondExpenseCategory(db, catMeal)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val wechatZeroChange = accounts.firstOrNull { it.name == "微信零钱通" }?.id ?: accounts[1].id
            val eventAt = at(2026, 12, 19, 19)
            val draft = EventDraft(
                sourceDraftId = "evt-user-example-room",
                title = "聚餐+打车 AA",
                occurredAtMillis = eventAt,
                note = "3人聚餐及来回打车AA群收款",
                ledgerIds = listOf(ledger),
                participants = listOf(
                    EventParticipantDraft("我", isSelf = true),
                    EventParticipantDraft("林舟"),
                    EventParticipantDraft("同行人3")
                ),
                items = listOf(
                    EventItemDraft(
                        categoryId = catMeal,
                        title = "餐饮",
                        totalCents = 28_400L,
                        payerIndex = 1,
                        shares = listOf(9_451L, 9_474L, 9_475L),
                        note = "252元券+额外付32元"
                    ),
                    EventItemDraft(
                        categoryId = catTaxi,
                        title = "打车",
                        totalCents = 2_150L,
                        payerIndex = 1,
                        shares = listOf(716L, 717L, 717L),
                        note = "去9.3元+回12.2元"
                    )
                ),
                selfPaymentAccountId = wechatZeroChange
            )
            val saved = repo.saveEvent(draft)
            val graph = eventDetails(db, saved.eventId)
            // 林舟是他人垫付：只留代垫记录，不产生我的账本流水；只有两条本人分摊支出
            assertEquals(2, graph.payments.size)
            assertTrue(graph.payments.all { it.kind == EventPaymentKind.ADVANCE && it.linkedTransactionId == null })
            assertEquals(listOf(28_400L, 2_150L), graph.payments.map { it.amountCents })
            assertEquals(listOf("252元券+额外付32元", "去9.3元+回12.2元"), graph.payments.map { it.note })
            val activeTxs = db.transactionDao().getAllActiveEntities()
            assertEquals(2, activeTxs.size)
            assertTrue(activeTxs.all { it.rootType == RootType.EXPENSE && it.eventId == saved.eventId })
            assertEquals(setOf(catMeal, catTaxi), activeTxs.map { it.categoryId }.toSet())
            assertEquals(10_167L, activeTxs.sumOf { it.amountCents })

            var summary = activeSummary(db)
            assertEquals(10_167L, summary.netExpenseCents)
            assertEquals(0L, summary.excludedCents)
            assertEquals(2, summary.grossExpenseCount)
            val payable = balancesOf(db, saved.eventId).single()
            assertEquals("林舟", payable.participantName)
            assertEquals(EventBalanceDirection.PAYABLE, payable.direction)
            assertEquals(10_167L, payable.originalCents)
            assertEquals(10_167L, payable.openCents)
            assertEquals(EventBalanceStatus.OPEN, payable.status)
            assertSelfCheckClean(db, repo)

            // 微信零钱通群收款 101.67：生成可在渠道对账中找到的不计收支流水，结清挂账
            val settleTxId = repo.settleEventBalance(
                eventId = saved.eventId,
                participantId = payable.participantId,
                amountCents = 10_167L,
                accountId = wechatZeroChange,
                occurredAtMillis = at(2026, 12, 19, 19),
                note = "微信群收款"
            )
            val settleTx = db.transactionDao().getById(settleTxId)!!
            assertEquals(RootType.EXCLUDED, settleTx.rootType)
            assertEquals(10_167L, settleTx.amountCents)
            assertEquals(wechatZeroChange, settleTx.paymentAccountId)
            assertEquals("林舟", settleTx.merchant)
            assertTrue(settleTx.note.contains("活动结算"))
            assertTrue(settleTx.note.contains("微信群收款") || settleTx.note.contains("101.67"))
            val settledPayment = eventDetails(db, saved.eventId).payments.first { it.id == settleTx.eventPaymentId }
            assertEquals(EventPaymentKind.SETTLEMENT, settledPayment.kind)
            assertEquals(settleTxId, settledPayment.linkedTransactionId)

            summary = activeSummary(db)
            assertEquals(10_167L, summary.netExpenseCents)
            assertEquals(0L, summary.incomeCents)
            assertEquals(10_167L, summary.excludedCents)
            val settledBalance = balancesOf(db, saved.eventId).single()
            assertEquals(EventBalanceStatus.SETTLED, settledBalance.status)
            assertEquals(0L, settledBalance.openCents)
            assertSelfCheckClean(db, repo)

            // 已结清后可以整笔删除
            repo.deleteEvent(saved.eventId)
            assertEquals(0L, activeSummary(db).netExpenseCents)
            assertEquals(0L, activeSummary(db).excludedCents)
        }
    }

    @Test
    fun eventValidation_rejectsBrokenDraftsAtomically_andDuplicateSaveIsIdempotent() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val acc = accounts.first().id
            val beforeTxs = db.transactionDao().getAllEntitiesIncludingDeleted().size
            val brokenShare = EventDraft(
                sourceDraftId = "evt-broken-share",
                title = "错误分摊",
                occurredAtMillis = at(2026, 12, 20),
                ledgerIds = listOf(ledger),
                participants = listOf(
                    EventParticipantDraft("我", isSelf = true),
                    EventParticipantDraft("甲")
                ),
                items = listOf(
                    EventItemDraft(cat, "餐饮", 30_000L, 0, listOf(10_000L, 10_001L))
                )
            )
            assertTrue(failureOf { repo.saveEvent(brokenShare) } is IllegalArgumentException)

            val duplicateNames = brokenShare.copy(
                sourceDraftId = "evt-broken-name",
                participants = listOf(
                    EventParticipantDraft("我", isSelf = true),
                    EventParticipantDraft("我")
                ),
                items = listOf(EventItemDraft(cat, "餐饮", 30_000L, 0, listOf(10_000L, 20_000L)))
            )
            assertTrue(failureOf { repo.saveEvent(duplicateNames) } is IllegalArgumentException)

            // 项目根类型必须与分类方向一致（收入分类需显式标记 INCOME）
            val incomeCat = db.categoryDao().getAllCategories().first {
                it.rootType == RootType.INCOME && it.id > 0 && it.parentId != null
            }.id
            val incomeItem = brokenShare.copy(
                sourceDraftId = "evt-broken-cat",
                items = listOf(EventItemDraft(incomeCat, "工资", 30_000L, 0, listOf(10_000L, 20_000L)))
            )
            assertTrue(failureOf { repo.saveEvent(incomeItem) } is IllegalArgumentException)

            assertEquals(beforeTxs, db.transactionDao().getAllEntitiesIncludingDeleted().size)
            assertTrue(db.eventDao().getAllEvents().isEmpty())

            // 同一 sourceDraftId 重复提交幂等，不产生第二组活动/账单
            val draft = selfFrontedDraft(db, cat, 30_000L, at(2026, 12, 20), acc, "evt-idempotent")
            val first = repo.saveEvent(draft)
            val second = repo.saveEvent(draft)
            assertEquals(first.eventId, second.eventId)
            assertEquals(first.transactionIds, second.transactionIds)
            assertEquals(1, db.eventDao().getAllEvents().size)
            assertEquals(first.transactionIds.size, db.transactionDao().getAllActiveEntities().size)
            assertSelfCheckClean(db, repo)
        }
    }

    @Test
    fun eventSplitAndTransfer_keepTotalsCorrect_andRejectInvalidInputs() {
        runWithRepo { db, repo ->
            val cat1 = firstExpenseCategory(db)
            val cat2 = secondExpenseCategory(db, cat1)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val acc1 = accounts[0].id
            val acc2 = accounts[1].id
            val transferCat = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXCLUDED && it.name == "账户互转" }.id

            // 单人活动按项目拆分：一餐两分类，列表只显示一个活动，统计仍按分类合计 300
            val soloDraft = EventDraft(
                sourceDraftId = "evt-solo-split",
                title = "超市两类",
                occurredAtMillis = at(2026, 12, 20),
                note = "按项目拆分",
                ledgerIds = listOf(ledger),
                participants = listOf(EventParticipantDraft("我", isSelf = true)),
                items = listOf(
                    EventItemDraft(cat1, "日用品", 20_000L, 0, listOf(20_000L)),
                    EventItemDraft(cat2, "零食", 10_000L, 0, listOf(10_000L))
                ),
                selfPaymentAccountId = acc1
            )
            val saved = repo.saveEvent(soloDraft)
            val txs = db.transactionDao().getAllActiveEntities()
            // 2 条分项支出 + 2 条垫付不计收支流水
            assertEquals(4, txs.size)
            assertEquals(2, txs.count { it.rootType == RootType.EXPENSE })
            assertEquals(2, txs.count { it.rootType == RootType.EXCLUDED })
            assertEquals(30_000L, txs.filter { it.rootType == RootType.EXPENSE }.sumOf { it.amountCents })
            assertEquals(30_000L, txs.filter { it.rootType == RootType.EXCLUDED }.sumOf { it.amountCents })
            assertEquals(setOf(cat1, cat2), txs.filter { it.rootType == RootType.EXPENSE }.map { it.categoryId }.toSet())
            assertEquals(30_000L, activeSummary(db).netExpenseCents)
            assertEquals(30_000L, activeSummary(db).excludedCents)
            assertSelfCheckClean(db, repo)
            // 活动子账单不可单独删除/修改
            val posting = txs.first { it.eventItemId != null }
            assertTrue(failureOf { repo.deleteTransaction(posting) } is IllegalStateException)
            assertTrue(
                failureOf {
                    repo.saveTransaction(
                        tx = posting.copy(amountCents = 5_000L),
                        ledgerIds = listOf(ledger),
                        attachmentPaths = emptyList()
                    )
                } is IllegalStateException
            )

            // 非法转账：同账户 / 支出方向
            if (acc1 != acc2) {
                assertTrue(
                    failureOf {
                        repo.saveTransaction(
                            tx = TransactionEntity(
                                rootType = RootType.EXCLUDED,
                                amountCents = 5_000L,
                                categoryId = transferCat,
                                occurredAtMillis = at(2026, 12, 20),
                                merchant = "自转",
                                paymentAccountId = acc1,
                                transferAccountId = acc1
                            ),
                            ledgerIds = listOf(ledger),
                            attachmentPaths = emptyList()
                        )
                    } is IllegalArgumentException
                )
            }
            assertTrue(
                failureOf {
                    repo.saveTransaction(
                        tx = TransactionEntity(
                            rootType = RootType.EXPENSE,
                            amountCents = 5_000L,
                            categoryId = cat1,
                            occurredAtMillis = at(2026, 12, 20),
                            merchant = "方向错误",
                            paymentAccountId = acc1,
                            transferAccountId = acc2
                        ),
                        ledgerIds = listOf(ledger),
                        attachmentPaths = emptyList()
                    )
                } is IllegalArgumentException
            )

            val transferId = repo.saveTransaction(
                tx = TransactionEntity(
                    rootType = RootType.EXCLUDED,
                    amountCents = 5_000L,
                    categoryId = transferCat,
                    occurredAtMillis = at(2026, 12, 20),
                    merchant = "",
                    paymentAccountId = acc1,
                    transferAccountId = acc2
                ),
                ledgerIds = listOf(ledger),
                attachmentPaths = emptyList()
            )
            val transfer = db.transactionDao().getById(transferId)!!
            assertEquals(RootType.EXCLUDED, transfer.rootType)
            assertEquals(acc2, transfer.transferAccountId)
            assertEquals(acc1, transfer.paymentAccountId)
            val summary = activeSummary(db)
            assertEquals(30_000L, summary.netExpenseCents)
            assertEquals(0L, summary.incomeCents)
            assertEquals(35_000L, summary.excludedCents)
            assertSelfCheckClean(db, repo)
        }
    }

    @Test
    fun recurringBills_generatePendingExpectedOnly_idempotentConfirmUndoAndCancel() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val ledger = defaultLedger(db)
            val account = db.paymentAccountDao().getAllAccounts().first().id
            val nowMar15 = at(2026, 3, 15)
            val startJan31 = at(2026, 1, 31, 9)

            val ruleId = repo.saveRecurringBill(
                RecurringBillEntity(
                    title = "视频会员",
                    rootType = RootType.EXPENSE,
                    amountCents = 2_500L,
                    categoryId = cat,
                    merchant = "视频会员",
                    paymentAccountId = account,
                    ledgerId = ledger,
                    cycle = RecurringCycle.MONTHLY,
                    intervalCount = 1,
                    startAtMillis = startJan31
                ),
                nowMillis = nowMar15
            )
            val firstList = db.recurringDao().getAllOccurrences().filter { it.ruleId == ruleId }
            assertEquals(2, firstList.size)
            assertEquals(setOf("2026-01", "2026-02"), firstList.map { it.periodKey }.toSet())
            assertTrue(firstList.all { it.status == RecurringOccurrenceStatus.PENDING })
            assertEquals(0, db.transactionDao().count())

            repeat(3) { repo.generateDueRecurringOccurrences(nowMar15, zone) }
            assertEquals(2, db.recurringDao().getAllOccurrences().count { it.ruleId == ruleId })

            val jan = firstList.first { it.periodKey == "2026-01" }
            val feb = firstList.first { it.periodKey == "2026-02" }

            val confirmedIds = coroutineScope {
                List(4) {
                    async(Dispatchers.IO) { repo.confirmRecurringOccurrence(jan.id, nowMar15) }
                }.awaitAll()
            }
            assertEquals(1, confirmedIds.distinct().size)
            assertEquals(1, db.transactionDao().count())
            val janTx = db.transactionDao().getById(confirmedIds.first())!!
            assertEquals("recurring:$ruleId:2026-01", janTx.sourceDraftId)
            assertEquals(2_500L, janTx.amountCents)
            assertEquals(at(2026, 1, 31, 9), janTx.occurredAtMillis)
            assertEquals(RecurringOccurrenceStatus.CONFIRMED, db.recurringDao().getOccurrence(jan.id)!!.status)

            assertEquals(confirmedIds.first(), repo.confirmRecurringOccurrence(jan.id, nowMar15))
            assertEquals(1, db.transactionDao().count())
            assertEquals(2_500L, activeSummary(db).netExpenseCents)
            assertSelfCheckClean(db, repo)

            assertTrue(repo.undoRecurringOccurrence(jan.id, nowMar15))
            assertNotNull(db.transactionDao().getById(confirmedIds.first())!!.deletedAtMillis)
            assertEquals(RecurringOccurrenceStatus.PENDING, db.recurringDao().getOccurrence(jan.id)!!.status)
            assertNull(db.recurringDao().getOccurrence(jan.id)!!.transactionId)
            assertEquals(0L, activeSummary(db).netExpenseCents)
            assertEquals(confirmedIds.first(), repo.confirmRecurringOccurrence(jan.id, nowMar15))
            assertNull(db.transactionDao().getById(confirmedIds.first())!!.deletedAtMillis)
            assertEquals(1, db.transactionDao().count())
            assertEquals(2_500L, activeSummary(db).netExpenseCents)

            val edited = db.transactionDao().getById(confirmedIds.first())!!.copy(amountCents = 2_600L)
            db.transactionDao().updateTransaction(edited)
            val undoError = runCatching { repo.undoRecurringOccurrence(jan.id, nowMar15) }.exceptionOrNull()
            assertNotNull(undoError)
            assertEquals(RecurringOccurrenceStatus.CONFIRMED, db.recurringDao().getOccurrence(jan.id)!!.status)
            assertNull(db.transactionDao().getById(confirmedIds.first())!!.deletedAtMillis)

            repo.skipRecurringOccurrence(feb.id, nowMar15)
            assertEquals(RecurringOccurrenceStatus.SKIPPED, db.recurringDao().getOccurrence(feb.id)!!.status)
            assertEquals(1, db.transactionDao().count())

            repo.cancelRecurringBill(ruleId, nowMar15)
            val rule = db.recurringDao().getBill(ruleId)!!
            assertFalse(rule.enabled)
            assertNotNull(rule.cancelledAtMillis)
            assertTrue(failureOf { repo.undoRecurringOccurrence(jan.id, nowMar15) } is IllegalStateException)
            repo.generateDueRecurringOccurrences(at(2026, 4, 2), zone)
            assertEquals(2, db.recurringDao().getAllOccurrences().count { it.ruleId == ruleId })
        }
    }

    @Test
    fun recurringUndo_rejectsActiveOffsets_andSubscriptionRulesAreIdempotent() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val ledger = defaultLedger(db)
            val now = at(2026, 12, 20)
            val ruleId = repo.saveRecurringBill(
                RecurringBillEntity(
                    title = "云盘续费",
                    rootType = RootType.EXPENSE,
                    amountCents = 5_000L,
                    categoryId = cat,
                    ledgerId = ledger,
                    cycle = RecurringCycle.MONTHLY,
                    startAtMillis = now
                ),
                nowMillis = now
            )
            val occ = db.recurringDao().getAllOccurrences().single { it.ruleId == ruleId }
            val txId = repo.confirmRecurringOccurrence(occ.id, now)
            repo.saveTransaction(
                tx = TransactionEntity(
                    rootType = RootType.EXPENSE,
                    amountCents = 1_000L,
                    categoryId = cat,
                    occurredAtMillis = now,
                    merchant = "云盘续费",
                    offsetTargetId = txId,
                    offsetKind = com.tuanji.bookkeeping.data.model.OffsetKind.REFUND
                ),
                ledgerIds = listOf(ledger),
                attachmentPaths = emptyList()
            )
            assertTrue(failureOf { repo.undoRecurringOccurrence(occ.id, now) } is IllegalStateException)
            assertNull(db.transactionDao().getById(txId)!!.deletedAtMillis)
            assertEquals(RecurringOccurrenceStatus.CONFIRMED, db.recurringDao().getOccurrence(occ.id)!!.status)
            assertSelfCheckClean(db, repo)

            val sourceItemId = 8801L
            val firstRuleId = repo.saveRecurringBill(
                RecurringBillEntity(
                    title = "订阅A",
                    amountCents = 2_000L,
                    categoryId = cat,
                    cycle = RecurringCycle.MONTHLY,
                    startAtMillis = at(2027, 1, 1),
                    sourceAmortizationItemId = sourceItemId
                ),
                nowMillis = now
            )
            val secondRuleId = repo.saveRecurringBill(
                RecurringBillEntity(
                    title = "订阅A-重复点击",
                    amountCents = 9_999L,
                    categoryId = cat,
                    cycle = RecurringCycle.MONTHLY,
                    startAtMillis = at(2027, 1, 1),
                    sourceAmortizationItemId = sourceItemId
                ),
                nowMillis = now
            )
            assertEquals(firstRuleId, secondRuleId)
            assertEquals(1, db.recurringDao().getAllBills().count { it.sourceAmortizationItemId == sourceItemId })
            assertEquals(2_000L, db.recurringDao().getBill(firstRuleId)!!.amountCents)
        }
    }

    @Test
    fun eventSettleDeleteRestore_andPurgeKeepLedgerAndBackupValid() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val acc = accounts.first().id
            val saved = repo.saveEvent(
                selfFrontedDraft(db, cat, 30_000L, at(2026, 12, 20), acc, "evt-settle-delete")
            )
            val initial = balancesOf(db, saved.eventId)
            val first = initial.first { it.participantName == "甲" }
            val second = initial.first { it.participantName == "乙" }
            val payment1 = repo.settleEventBalance(saved.eventId, first.participantId, 10_000L, acc, occurredAtMillis = at(2026, 12, 21))
            val payment2 = repo.settleEventBalance(saved.eventId, second.participantId, 10_000L, acc, occurredAtMillis = at(2026, 12, 22))
            assertEquals(EventBalanceStatus.SETTLED, balancesOf(db, saved.eventId).first { it.participantId == first.participantId }.status)
            assertEquals(EventBalanceStatus.SETTLED, balancesOf(db, saved.eventId).first { it.participantId == second.participantId }.status)
            assertSelfCheckClean(db, repo)

            // 结算流水属于活动子账单：不能被普通编辑/删除接口单独操作
            val paymentTx = db.transactionDao().getById(payment1)!!
            assertTrue(
                failureOf {
                    repo.saveTransaction(
                        tx = paymentTx.copy(amountCents = 12_000L),
                        ledgerIds = listOf(ledger),
                        attachmentPaths = emptyList()
                    )
                } is IllegalStateException
            )
            assertTrue(failureOf { repo.deleteTransaction(paymentTx) } is IllegalStateException)
            assertTrue(failureOf { repo.restoreTransaction(paymentTx.id) } is IllegalStateException)
            assertTrue(failureOf { repo.permanentlyDeleteTransaction(paymentTx.id) } is IllegalStateException)

            // 整笔删除活动 -> 恢复活动 -> 再次删除并清空回收站
            repo.deleteEvent(saved.eventId)
            assertNotNull(db.eventDao().getEventById(saved.eventId)!!.deletedAtMillis)
            assertTrue(eventDetails(db, saved.eventId).transactions.all { it.deletedAtMillis != null })
            repo.restoreEvent(saved.eventId)
            assertNull(db.eventDao().getEventById(saved.eventId)!!.deletedAtMillis)
            assertEquals(EventBalanceStatus.SETTLED, balancesOf(db, saved.eventId).first { it.participantId == first.participantId }.status)
            assertSelfCheckClean(db, repo)

            repo.deleteEvent(saved.eventId)
            repo.emptyRecycleBin()
            assertNull(db.eventDao().getEventById(saved.eventId))
            assertNull(db.transactionDao().getById(saved.transactionIds.first()))
            assertNull(db.transactionDao().getById(payment2))
            assertSelfCheckClean(db, repo)
            val payload = BackupManager.parseAndValidate(repo.exportBackupJson())
            assertTrue(payload.events.isEmpty())
        }
    }

    @Test
    fun recurringBills_cancelSubscriptionCancelsPendingAndFutureRulesStayQuietUntilDue() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val nowMar15 = at(2026, 3, 15)
            val futureRuleId = repo.saveRecurringBill(
                RecurringBillEntity(
                    title = "年度云盘",
                    rootType = RootType.EXPENSE,
                    amountCents = 9_900L,
                    categoryId = cat,
                    cycle = RecurringCycle.YEARLY,
                    startAtMillis = at(2026, 4, 1)
                ),
                nowMillis = nowMar15
            )
            assertTrue(db.recurringDao().getAllOccurrences().none { it.ruleId == futureRuleId })
            repo.generateDueRecurringOccurrences(at(2026, 4, 1, 23), zone)
            val futureOcc = db.recurringDao().getAllOccurrences().single { it.ruleId == futureRuleId }
            assertEquals("2026", futureOcc.periodKey)

            repo.cancelRecurringBill(futureRuleId, at(2026, 4, 2))
            assertEquals(
                RecurringOccurrenceStatus.CANCELLED,
                db.recurringDao().getOccurrence(futureOcc.id)!!.status
            )
            assertTrue(failureOf { repo.confirmRecurringOccurrence(futureOcc.id, at(2026, 4, 2)) } is IllegalArgumentException)
            repo.generateDueRecurringOccurrences(at(2027, 4, 2), zone)
            assertEquals(1, db.recurringDao().getAllOccurrences().count { it.ruleId == futureRuleId })
            assertEquals(0, db.transactionDao().count())
        }
    }

    @Test
    fun expiredRecycleBinPurge_cleansDeletedEventAndChildTransactions() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val saved = repo.saveEvent(
                selfFrontedDraft(db, cat, 10_000L, at(2026, 12, 20), accounts.first().id, "evt-expired", otherNames = emptyList())
            )
            repo.deleteEvent(saved.eventId)
            val old = System.currentTimeMillis() - 40L * 86_400_000L
            val event = db.eventDao().getEventById(saved.eventId)!!
            db.eventDao().updateEvent(event.copy(deletedAtMillis = old))
            db.transactionDao().getAllByEvent(saved.eventId).forEach { tx ->
                db.transactionDao().updateTransaction(tx.copy(deletedAtMillis = old))
            }
            assertSelfCheckClean(db, repo)
            // ensureSeeded 内部触发 30 天回收站过期清理
            repo.ensureSeeded()
            assertNull(db.eventDao().getEventById(saved.eventId))
            assertTrue(db.transactionDao().getAllByEvent(saved.eventId).isEmpty())
            assertSelfCheckClean(db, repo)
            val payload = BackupManager.parseAndValidate(repo.exportBackupJson())
            assertTrue(payload.events.isEmpty())
        }
    }

    @Test
    fun backupRoundtrip_preservesTemplatesRecurringEventsAndTransfer() {
        runWithRepo { db, repo ->
            val cat1 = firstExpenseCategory(db)
            val cat2 = secondExpenseCategory(db, cat1)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val acc1 = accounts[0].id
            val acc2 = accounts[1].id
            val transferCat = db.categoryDao().getAllCategories().first { it.rootType == RootType.EXCLUDED && it.name == "账户互转" }.id

            repo.saveTemplate(
                TemplateEntity(
                    name = "工作日午饭",
                    rootType = RootType.EXPENSE,
                    amountCents = 2_800L,
                    categoryId = cat1,
                    merchant = "楼下食堂",
                    paymentAccountId = acc1,
                    ledgerId = ledger
                )
            )
            // 活动 1：我垫付 300 三人 AA，甲已回款 100，乙仍待收
            val event1 = repo.saveEvent(
                selfFrontedDraft(db, cat1, 30_000L, at(2026, 12, 1), acc1, "evt-backup-1", title = "AA火锅")
                    .copy(ledgerIds = listOf(ledger))
            )
            val balances1 = balancesOf(db, event1.eventId)
            val firstJia = balances1.first { it.participantName == "甲" }
            repo.settleEventBalance(
                event1.eventId, firstJia.participantId, 10_000L, acc2,
                occurredAtMillis = at(2026, 12, 2), platformId = null, note = "回款"
            )
            // 活动 2：单人按分类拆分（餐饮+打车）
            val event2 = repo.saveEvent(
                EventDraft(
                    sourceDraftId = "evt-backup-2",
                    title = "一餐两分类",
                    occurredAtMillis = at(2026, 12, 3),
                    ledgerIds = listOf(ledger),
                    participants = listOf(EventParticipantDraft("我", isSelf = true)),
                    items = listOf(
                        EventItemDraft(cat1, "餐饮", 20_000L, 0, listOf(20_000L)),
                        EventItemDraft(cat2, "打车", 10_000L, 0, listOf(10_000L))
                    ),
                    selfPaymentAccountId = acc1
                )
            )
            repo.saveTransaction(
                tx = TransactionEntity(
                    rootType = RootType.EXCLUDED,
                    amountCents = 5_000L,
                    categoryId = transferCat,
                    occurredAtMillis = at(2026, 12, 4),
                    paymentAccountId = acc1,
                    transferAccountId = acc2
                ),
                ledgerIds = listOf(ledger),
                attachmentPaths = emptyList()
            )
            val ruleId = repo.saveRecurringBill(
                RecurringBillEntity(
                    title = "视频会员",
                    rootType = RootType.EXPENSE,
                    amountCents = 2_500L,
                    categoryId = cat1,
                    ledgerId = ledger,
                    cycle = RecurringCycle.MONTHLY,
                    startAtMillis = at(2026, 12, 5)
                ),
                nowMillis = at(2026, 12, 10)
            )
            val occ = db.recurringDao().getAllOccurrences().first { it.ruleId == ruleId }
            repo.confirmRecurringOccurrence(occ.id, at(2026, 12, 10))
            val templateId = db.templateDao().getAll().single().id
            repo.markTemplateUsed(templateId)
            assertSelfCheckClean(db, repo)

            val json = repo.exportBackupJson()
            val payload = BackupManager.parseAndValidate(json)
            assertEquals(1, payload.templates.size)
            assertEquals(1, payload.recurringBills.size)
            assertEquals(1, payload.recurringOccurrences.size)
            assertEquals(2, payload.events.size)
            assertEquals(1, payload.events.first { it.id == event1.eventId }.payments.count { it.kind == "SETTLEMENT" })
            val summary = BackupManager.importPayload(db, payload)
            assertEquals(1, summary.templateCount)
            assertEquals(1, summary.recurringBillCount)
            assertEquals(2, summary.eventCount)

            val template = db.templateDao().getAll().single()
            assertEquals("工作日午饭", template.name)
            assertEquals(2_800L, template.amountCents)
            assertEquals(1, template.useCount)
            val restoredRule = db.recurringDao().getBill(ruleId)!!
            assertEquals("视频会员", restoredRule.title)
            val restoredOcc = db.recurringDao().getAllOccurrences().single()
            assertEquals(RecurringOccurrenceStatus.CONFIRMED, restoredOcc.status)
            assertNotNull(restoredOcc.transactionId)

            val restoredEvent1 = eventDetails(db, event1.eventId)
            assertEquals("AA火锅", restoredEvent1.event.title)
            assertEquals(3, restoredEvent1.participants.size)
            assertEquals(1, restoredEvent1.orderedItems.size)
            assertEquals(2, restoredEvent1.payments.size)
            val restoredBalances = EventAccounting.computeBalances(restoredEvent1)
            assertEquals(EventBalanceStatus.SETTLED, restoredBalances.first { it.participantName == "甲" }.status)
            assertEquals(EventBalanceStatus.OPEN, restoredBalances.first { it.participantName == "乙" }.status)
            assertEquals(10_000L, restoredBalances.first { it.participantName == "乙" }.openCents)
            val restoredEvent2 = eventDetails(db, event2.eventId)
            assertEquals(2, restoredEvent2.orderedItems.size)
            assertEquals(setOf(cat1, cat2), restoredEvent2.orderedItems.map { it.categoryId }.toSet())
            val restoredTxs = db.transactionDao().getAllActiveEntities()
            assertEquals(1, restoredTxs.count { it.transferAccountId == acc2 })
            assertEquals(2, db.eventDao().getAllEvents().size)
            assertTrue(restoredTxs.filter { it.eventId != null }.all { it.eventItemId != null || it.eventPaymentId != null })
            assertSelfCheckClean(db, repo)
        }
    }

    @Test
    fun concurrentSameDraftSave_isIdempotent_andDoesNotDuplicateEvents() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val draft = EventDraft(
                sourceDraftId = "evt-concurrent-${System.currentTimeMillis()}",
                title = "并发活动",
                occurredAtMillis = at(2026, 12, 20),
                ledgerIds = listOf(ledger),
                participants = listOf(
                    EventParticipantDraft("我", isSelf = true),
                    EventParticipantDraft("甲"),
                    EventParticipantDraft("乙")
                ),
                items = listOf(
                    EventItemDraft(cat, "火锅", 30_000L, 0, listOf(10_000L, 10_000L, 10_000L))
                ),
                selfPaymentAccountId = accounts.first().id
            )
            val results = coroutineScope {
                List(8) {
                    async(Dispatchers.IO) { repo.saveEvent(draft) }
                }.awaitAll()
            }
            assertEquals(1, results.map { it.eventId }.distinct().size)
            val eventId = results.first().eventId
            assertEquals(1, db.eventDao().getAllEvents().size)
            val event = eventDetails(db, eventId)
            // 1 条本人份额支出 + 1 条本人垫付流水
            assertEquals(2, event.transactions.size)
            assertEquals(2, balancesOf(db, eventId).size)
            assertEquals(10_000L, activeSummary(db).netExpenseCents)
            assertEquals(30_000L, activeSummary(db).excludedCents)
            assertSelfCheckClean(db, repo)
        }
    }

    @Test
    fun eventEdit_updatesStructureInPlace_preservesPostingAndSettlement_andVoidSettlementRecomputes() {
        runWithRepo { db, repo ->
            val catMeal = firstExpenseCategory(db)
            val catTaxi = secondExpenseCategory(db, catMeal)
            val ledger = defaultLedger(db)
            val accounts = db.paymentAccountDao().getAllAccounts()
            val acc1 = accounts[0].id
            val acc2 = accounts[1].id
            val initial = repo.saveEvent(
                selfFrontedDraft(
                    db = db,
                    categoryId = catMeal,
                    totalCents = 30_000L,
                    occurredAt = at(2026, 12, 20),
                    accountId = acc1,
                    sourceDraftId = "evt-edit-in-place",
                    title = "三人火锅"
                ).copy(ledgerIds = listOf(ledger))
            )
            val before = eventDetails(db, initial.eventId)
            val oldItem = before.orderedItems.single()
            val oldPosting = before.transactions.first { it.eventItemId == oldItem.id }
            val self = before.orderedParticipants.first()
            val jia = before.orderedParticipants.first { it.name == "甲" }
            val yi = before.orderedParticipants.first { it.name == "乙" }
            // 先登记甲的 100 元回款（已结清）；随后把分摊改小到 50，多出的 50 应转为我应付甲。
            repo.settleEventBalance(
                eventId = initial.eventId,
                participantId = jia.id,
                amountCents = 10_000L,
                accountId = acc2,
                occurredAtMillis = at(2026, 12, 21),
                note = "回款"
            )
            val editDraft = EventDraft(
                id = initial.eventId,
                title = "三人火锅（改）",
                occurredAtMillis = at(2026, 12, 20),
                note = "改成 150 元并新增打车",
                ledgerIds = listOf(ledger),
                participants = listOf(
                    EventParticipantDraft(self.name, personId = self.personId, isSelf = true, id = self.id),
                    EventParticipantDraft("甲改", personId = jia.personId, id = jia.id),
                    EventParticipantDraft("乙", personId = yi.personId, id = yi.id)
                ),
                items = listOf(
                    EventItemDraft(
                        categoryId = catMeal,
                        title = "火锅改",
                        totalCents = 15_000L,
                        payerIndex = 0,
                        shares = listOf(5_000L, 5_000L, 5_000L),
                        note = "修改后的火锅",
                        id = oldItem.id
                    ),
                    EventItemDraft(
                        categoryId = catTaxi,
                        title = "打车",
                        totalCents = 2_000L,
                        payerIndex = 2,
                        shares = listOf(500L, 500L, 1_000L),
                        note = "乙代垫打车",
                        id = 0L
                    )
                ),
                selfPaymentAccountId = acc1
            )
            val updatedResult = repo.saveEvent(editDraft)
            assertEquals(initial.eventId, updatedResult.eventId)
            val after = eventDetails(db, initial.eventId)
            assertEquals("三人火锅（改）", after.event.title)
            assertEquals(2, after.orderedItems.size)
            assertEquals("甲改", after.orderedParticipants.first { it.id == jia.id }.name)
            assertEquals(oldItem.id, after.orderedItems.first().id)
            // 已有分项支出流水原地更新：ID/stableId 不变，金额/分类/商户同步。
            val updatedPosting = db.transactionDao().getById(oldPosting.id)!!
            assertEquals(oldPosting.stableId, updatedPosting.stableId)
            assertEquals(5_000L, updatedPosting.amountCents)
            assertEquals(catMeal, updatedPosting.categoryId)
            assertEquals("三人火锅（改）", updatedPosting.merchant)
            val newItem = after.orderedItems.first { it.title == "打车" }
            val taxiPosting = after.transactions.first { it.eventItemId == newItem.id }
            assertEquals(RootType.EXPENSE, taxiPosting.rootType)
            assertEquals(500L, taxiPosting.amountCents)
            // 已有结算流水和关联不计收支流水保留；旧垫付流水被重建。
            val settlements = after.payments.filter { it.kind == EventPaymentKind.SETTLEMENT }
            assertEquals(1, settlements.size)
            val preservedSettlementTx = db.transactionDao().getById(settlements.single().linkedTransactionId!!)!!
            assertEquals(10_000L, preservedSettlementTx.amountCents)
            assertEquals(RootType.EXCLUDED, preservedSettlementTx.rootType)
            val advances = after.payments.filter { it.kind == EventPaymentKind.ADVANCE }
            assertEquals(2, advances.size)
            assertEquals(listOf(15_000L, 2_000L), advances.map { it.amountCents })
            // 甲原应收 50 已收 100 -> 超出 50 自动转为应付（挂回同一活动继续可结算）。
            val balances = EventAccounting.computeBalances(after).associateBy { it.participantName }
            val jiaBalance = balances.getValue("甲改")
            assertEquals(EventBalanceDirection.PAYABLE, jiaBalance.direction)
            assertEquals(5_000L, jiaBalance.openCents)
            assertEquals(EventBalanceStatus.OPEN, jiaBalance.status)
            val yiBalance = balances.getValue("乙")
            assertEquals(EventBalanceDirection.RECEIVABLE, yiBalance.direction)
            assertEquals(4_500L, yiBalance.openCents)
            val summary = activeSummary(db)
            assertEquals(5_500L, summary.netExpenseCents)
            assertEquals(25_000L, summary.excludedCents) // 垫付 15000 + 保留结算 10000
            assertSelfCheckClean(db, repo)
            BackupManager.parseAndValidate(repo.exportBackupJson())

            // 有结算流水的参与者不能直接移除（需先撤销结算）。
            val removeJiaDraft = EventDraft(
                id = initial.eventId,
                title = "移除甲测试",
                occurredAtMillis = at(2026, 12, 20),
                ledgerIds = listOf(ledger),
                participants = listOf(
                    EventParticipantDraft(self.name, personId = self.personId, isSelf = true, id = self.id),
                    EventParticipantDraft("乙", personId = yi.personId, id = yi.id)
                ),
                items = listOf(
                    EventItemDraft(
                        categoryId = catMeal,
                        title = "火锅改",
                        totalCents = 15_000L,
                        payerIndex = 0,
                        shares = listOf(7_500L, 7_500L),
                        id = oldItem.id
                    ),
                    EventItemDraft(
                        categoryId = catTaxi,
                        title = "打车",
                        totalCents = 2_000L,
                        payerIndex = 1,
                        shares = listOf(1_000L, 1_000L),
                        id = newItem.id
                    )
                ),
                selfPaymentAccountId = acc1
            )
            assertTrue(failureOf { repo.saveEvent(removeJiaDraft) } is IllegalStateException)
            assertEquals("三人火锅（改）", eventDetails(db, initial.eventId).event.title)

            // 撤销结算：删除结算支付记录与不计收支流水，往来回到修改后的应收 50。
            repo.voidEventSettlement(initial.eventId, settlements.single().id)
            assertNull(db.transactionDao().getById(settlements.single().linkedTransactionId!!))
            val afterVoid = eventDetails(db, initial.eventId)
            assertTrue(afterVoid.payments.none { it.kind == EventPaymentKind.SETTLEMENT })
            val jiaAfterVoid = EventAccounting.computeBalances(afterVoid).first { it.participantName == "甲改" }
            assertEquals(EventBalanceDirection.RECEIVABLE, jiaAfterVoid.direction)
            assertEquals(5_000L, jiaAfterVoid.openCents)
            assertEquals(EventBalanceStatus.OPEN, jiaAfterVoid.status)
            assertSelfCheckClean(db, repo)
            BackupManager.parseAndValidate(repo.exportBackupJson())

            // 撤销结算后即可移除甲，结构与统计同步更新。
            val removed = repo.saveEvent(removeJiaDraft)
            assertEquals(initial.eventId, removed.eventId)
            val afterRemove = eventDetails(db, initial.eventId)
            assertEquals(0, afterRemove.orderedParticipants.count { it.name == "甲改" })
            assertEquals(0, afterRemove.shares.count { it.participantId == jia.id })
            assertEquals(2, afterRemove.orderedItems.size)
            assertEquals(8_500L, activeSummary(db).netExpenseCents)
            assertSelfCheckClean(db, repo)
            BackupManager.parseAndValidate(repo.exportBackupJson())
        }
    }

    @Test
    fun demoData_seedsEventScenariosForManualReview() {
        runWithRepo { db, repo ->
            repo.populateDemoData()
            val events = db.eventDao().getAllWithDetailsIncludingDeleted()
            assertEquals(3, events.size)
            val userExample = events.first { it.event.title == "聚餐+打车 AA" }
            assertEquals(2, userExample.orderedItems.size)
            assertEquals(listOf("252元券+额外付32元", "去9.3元+回12.2元"), userExample.payments.map { it.note })
            val exampleBalance = EventAccounting.computeBalances(userExample).single()
            assertEquals(EventBalanceDirection.PAYABLE, exampleBalance.direction)
            assertEquals(10_167L, exampleBalance.openCents)
            val hotpot = events.first { it.event.title == "三人火锅 AA" }
            val hotpotBalances = EventAccounting.computeBalances(hotpot)
            assertEquals(EventBalanceStatus.SETTLED, hotpotBalances.first { it.participantName == "甲" }.status)
            assertEquals(EventBalanceStatus.OPEN, hotpotBalances.first { it.participantName == "乙" }.status)
            val solo = events.first { it.event.title == "周末超市采购" }
            assertEquals(2, solo.orderedItems.size)
            assertEquals(22_550L, EventAccounting.selfExpenseCents(solo))
            assertSelfCheckClean(db, repo)
        }
    }

    @Test
    fun stress_largeLedgerSelfCheckAndBackupRoundtripStaysWithinBudget() {
        runWithRepo { db, repo ->
            val cat = firstExpenseCategory(db)
            val incomeCat = db.categoryDao().getAllCategories().first {
                it.rootType == RootType.INCOME && it.id > 0 && it.parentId != null
            }.id
            val ledger = defaultLedger(db)
            val base = at(2026, 1, 1)
            val insertElapsed = kotlin.system.measureTimeMillis {
                db.withTransaction {
                    for (i in 1..2000) {
                        db.transactionDao().insertTransaction(
                            TransactionEntity(
                                rootType = if (i % 50 == 0) RootType.INCOME else RootType.EXPENSE,
                                amountCents = 100L + i,
                                categoryId = if (i % 50 == 0) incomeCat else cat,
                                occurredAtMillis = base + i * 60_000L,
                                merchant = "压力商户$i",
                                note = if (i % 100 == 0) "长备注".repeat(20) else "",
                                stableId = "stress-$i",
                                sourceDraftId = if (i % 100 == 0) "stress-draft-$i" else null
                            )
                        )
                    }
                }
            }
            // 追加 100 个活动（每个：1 条本人份额支出 + 1 条本人垫付不计收支 = 200 条流水）
            val accounts = db.paymentAccountDao().getAllAccounts()
            val eventIds = (1..100).map { i ->
                repo.saveEvent(
                    selfFrontedDraft(
                        db = db,
                        categoryId = cat,
                        totalCents = 30_000L,
                        occurredAt = base + i * 3_600_000L,
                        accountId = accounts.first().id,
                        sourceDraftId = "stress-event-$i",
                        title = "压力活动$i",
                        otherNames = listOf("A", "B")
                    ).copy(ledgerIds = listOf(ledger))
                ).eventId
            }
            assertEquals(100, eventIds.distinct().size)
            assertEquals(100, db.eventDao().getAllEvents().size)
            assertEquals(2, balancesOf(db, eventIds.first()).size)
            val ids = db.transactionDao().getAllActiveEntities().map { it.id }
            val selfCheckElapsed = kotlin.system.measureTimeMillis {
                val allTx = db.transactionDao().getAllEntitiesIncludingDeleted()
                val allCats = db.categoryDao().getAllCategories()
                val allEvents = db.eventDao().getAllWithDetailsIncludingDeleted()
                val report = com.tuanji.bookkeeping.domain.LedgerSelfCheck.check(
                    transactions = allTx,
                    categories = allCats,
                    checkCategories = true,
                    events = allEvents
                )
                assertTrue("大账本自检发现差异: ${report.anomalies.take(3)}", report.isClean)
            }
            val spotChecked = ids.filter { it % 500 == 0L }.mapNotNull { db.transactionDao().getById(it) }
            assertTrue(spotChecked.isNotEmpty())

            var json = ""
            val exportElapsed = kotlin.system.measureTimeMillis { json = repo.exportBackupJson() }
            assertTrue(json.length > 100_000)
            val importElapsed = kotlin.system.measureTimeMillis {
                val payload = BackupManager.parseAndValidate(json)
                val summary = BackupManager.importPayload(db, payload)
                assertEquals(2200, summary.transactionCount) // 2000 普通 + 100 活动 × 2 条子流水
                assertEquals(100, summary.eventCount)
            }
            assertSelfCheckClean(db, repo)
            assertTrue("插入 2000 笔耗时过长: ${insertElapsed}ms", insertElapsed < 10_000L)
            assertTrue("自检 2200+ 笔耗时过长: ${selfCheckElapsed}ms", selfCheckElapsed < 5_000L)
            assertTrue("导出大备份耗时过长: ${exportElapsed}ms", exportElapsed < 15_000L)
            assertTrue("导入大备份耗时过长: ${importElapsed}ms", importElapsed < 15_000L)
        }
    }
}

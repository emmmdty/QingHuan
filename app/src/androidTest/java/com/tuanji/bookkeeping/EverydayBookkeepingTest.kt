package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiMessageCodec
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.ai.AiBookkeepingAgent
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiDraftUndoGuard
import com.tuanji.bookkeeping.domain.SnapshotAction
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.ai.DraftCorrection
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueAction
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class EverydayBookkeepingTest {
    @Test fun replaySpokenAmountsAndCategories() {
        val categories = listOf(
            CategoryEntity(1, RootType.EXPENSE, name = "餐饮美食", iconKey = "food", colorHex = 0),
            CategoryEntity(2, RootType.EXPENSE, 1, "奶茶咖啡", "coffee", 0),
            CategoryEntity(3, RootType.EXPENSE, 1, "三餐正餐", "food", 0),
            CategoryEntity(4, RootType.INCOME, name = "工资薪水", iconKey = "salary", colorHex = 0),
            CategoryEntity(5, RootType.EXPENSE, name = "交通出行", iconKey = "car", colorHex = 0),
            CategoryEntity(6, RootType.EXPENSE, 5, "打车网约车", "car", 0)
        )
        val ledgers = listOf(LedgerEntity(1, "日常账本", "book", 0, isDefault = true))
        val spoken = listOf(
            Triple("星港午饭31", 3100L, "三餐正餐"),
            Triple("咖啡二十一块七", 2170L, "奶茶咖啡"),
            Triple("买了三杯奶茶一共39", 3900L, "奶茶咖啡"),
            Triple("环月社工资到账7312", 731200L, "工资薪水"),
            Triple("晚饭原价86，用了九块优惠券，实付77", 7700L, "三餐正餐"),
            Triple("云帆车社打车花了46.7", 4670L, "打车网约车"),
            Triple("星港点外卖二十三块六", 2360L, "三餐正餐"),
            Triple("给妈妈转了361生活费", 36100L, "")
        )
        val ownTransfers = listOf("从微信转了八百到银行卡", "从支付宝转了461元到自己的银行卡")
        var amounts = 0
        var labels = 0
        var expectedLabels = 0
        var clarifications = 0
        var transfersRejected = 0
        val start = android.os.SystemClock.elapsedRealtimeNanos()
        for ((text, cents, category) in spoken) {
            val result = com.tuanji.bookkeeping.ai.LocalConversation.handle(
                text, categories, ledgers, emptyList(), emptyList(), emptyList(), "2025-03-18"
            ).outcome
            val draft = result.drafts.singleOrNull()
            if (draft?.amountCents == cents) amounts++
            if (category.isNotEmpty()) {
                expectedLabels++
                if (draft?.categoryName == category) labels++
            }
            if (result.action == DialogueAction.ASK_CLARIFICATION) clarifications++
        }
        for (text in ownTransfers) {
            val result = com.tuanji.bookkeeping.ai.LocalConversation.handle(
                text, categories, ledgers, emptyList(), emptyList(), emptyList(), "2025-03-18"
            ).outcome
            if (result.action == DialogueAction.REJECTED && result.drafts.isEmpty()) transfersRejected++
            if (result.action == DialogueAction.ASK_CLARIFICATION) clarifications++
        }
        val elapsed = (android.os.SystemClock.elapsedRealtimeNanos() - start) / 1000
        val total = spoken.size + ownTransfers.size
        android.util.Log.i(
            "QHReplay",
            "samples=$total spoken=${spoken.size} amounts=$amounts categories=$labels/$expectedLabels transfers=$transfersRejected/${ownTransfers.size} clarify=$clarifications parseUs=$elapsed"
        )
        assertEquals(spoken.size, amounts)
        assertEquals(expectedLabels, labels)
        assertEquals(ownTransfers.size, transfersRejected)
        assertEquals(0, clarifications)
    }

    @Test fun snapshotChatConfirmsAtomicallyAndOnlyUndoesUnchangedPeriods() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val agent = AiBookkeepingAgent(repo)
            val sid = repo.createChatSession("资产盘点测试")
            val dao = db.assetSnapshotDao()
            repo.grantLocalHarnessAccess()
            db.paymentAccountDao().insert(PaymentAccountEntity(id = 7, name = "Visa 外币/双标卡",
                groupType = AccountGroupType.CREDIT, institution = "Visa", iconKey = "card", colorHex = 0, isLiability = true))
            val text = "资产盘点 11月20日微信120.50，Visa210.00，12月1日微信80.00，Visa沿用，12月14日微信150.00，Visa0"
            val response = agent.handleUserPrompt(text, null, allowNetwork = false, chatSessionId = sid)
            repo.insertChatMessage(response.message.copy(sessionId = sid))
            val message = repo.getMessagesForSession(sid).single()
            suspend fun rows() = checkNotNull(AiDraftPayloadCodec.decode(repo.getMessagesForSession(sid).single().payloadJson)) {
                message.content
            }.snapshots
            val initial = rows()
            assertEquals(3, initial.size)
            assertEquals(setOf("Visa"), initial.first().liabilities)
            assertTrue(dao.getPeriodsWithEntries().isEmpty())
            repo.applySnapshotDrafts(message, initial.take(1), SnapshotAction.CONFIRM)
            assertEquals(1, dao.getPeriodsWithEntries().size)
            assertTrue(runCatching { repo.applySnapshotDrafts(message, initial, SnapshotAction.CONFIRM) }.isFailure)
            repo.applySnapshotDrafts(message, initial.drop(1), SnapshotAction.CONFIRM)
            val saved = rows()
            val periods = dao.getPeriodsWithEntries().sortedBy { it.period.recordedAtMillis }
            assertEquals(listOf(21000L, 21000L, 0L), periods.map { p ->
                p.entries.single { it.accountId == 7L && it.isLiability }.balanceCents
            })
            assertTrue(repo.getEntitiesInRange(0, Long.MAX_VALUE).isEmpty())
            repo.revokeLocalHarnessAccess()
            // 关闭外部 AI 仍可手动撤销，手工修改过的期间依旧受版本检查保护。
            dao.updatePeriod(periods.last().period.copy(title = "手工修改"))
            assertTrue(runCatching { repo.applySnapshotDrafts(message, saved, SnapshotAction.UNDO) }.isFailure)
            assertEquals(3, dao.getPeriodsWithEntries().size)
            repo.applySnapshotDrafts(message, saved.take(2), SnapshotAction.UNDO)
            assertEquals("手工修改", dao.getPeriodsWithEntries().single().period.title)
            repo.applySnapshotDrafts(message, rows().take(2), SnapshotAction.CANCEL)
            assertEquals(1, rows().size)
        } finally {
            db.close()
        }
    }

    @Test fun digitalPaymentAndPurchaseLookupUseTheRealChatRoute() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val agent = AiBookkeepingAgent(repo)
            val postal = PaymentAccountEntity(id = 1, name = "邮储储蓄卡", groupType = AccountGroupType.DEBIT_CARD,
                institution = "中国邮政储蓄银行", iconKey = "bank", colorHex = 0)
            db.paymentAccountDao().insertAll(listOf(postal, postal.copy(id = 2, name = "数字人民币",
                institution = "现金", groupType = AccountGroupType.CASH)))
            db.categoryDao().insertAll(listOf(CategoryEntity(1, RootType.EXPENSE, null, "数码产品", "digital", 0)))
            for ((source, expected) in listOf("邮政数币" to "邮储储蓄卡", "数字人民币" to "数字人民币")) {
                val result = agent.handleUserPrompt("瑞幸咖啡18元，用$source", null, allowNetwork = false)
                val draft = checkNotNull(AiDraftPayloadCodec.decode(result.message.payloadJson)) { result.message.content }.drafts.single()
                assertEquals(expected, draft.paymentAccountName)
                assertTrue("瑞幸" in draft.merchant)
                assertTrue("数币" !in draft.platformName && "数字人民币" !in draft.platformName)
            }
            for (note in listOf("买电脑", "手机", "电脑包")) {
                db.transactionDao().insertTransaction(TransactionEntity(rootType = RootType.EXPENSE, amountCents = 600000L,
                    categoryId = 1, occurredAtMillis = System.currentTimeMillis(), merchant = "京东", note = note))
            }
            val ask = agent.handleUserPrompt("查今年买的电脑", null, allowNetwork = false)
            val report = checkNotNull(AiMessageCodec.decodeAnalysis(ask.message.payloadJson)) { ask.message.content }
            assertEquals("买电脑", checkNotNull(report.lookup).load(repo).single().note)
            assertTrue(report.lookup!!.showDetails)
        } finally {
            db.close()
        }
    }

    @Test fun largeLedgerOfflineLookupStaysFast() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val agent = AiBookkeepingAgent(repo)
            val cats = listOf(
                CategoryEntity(1, RootType.EXPENSE, name = "餐饮美食", iconKey = "food", colorHex = 0),
                CategoryEntity(2, RootType.EXPENSE, 1, "三餐正餐", "food", 0),
                CategoryEntity(3, RootType.EXPENSE, name = "交通出行", iconKey = "car", colorHex = 0)
            )
            val ledger = LedgerEntity(1, "日常账本", "book", 0, isDefault = true)
            db.categoryDao().insertAll(cats)
            db.ledgerDao().insert(ledger)
            val zone = ZoneId.systemDefault()
            val monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli() + 3_600_000L
            var expectedFoodCents = 0L
            db.withTransaction {
                for (i in 0 until 2000) {
                    val isFood = i % 2 == 0
                    val amount = if (isFood) 1500L else 800L
                    if (isFood) expectedFoodCents += amount
                    db.transactionDao().insertTransaction(
                        TransactionEntity(
                            rootType = RootType.EXPENSE,
                            amountCents = amount,
                            categoryId = if (isFood) 2L else 3L,
                            occurredAtMillis = monthStart + (i % 1000) * 60_000L,
                            merchant = if (isFood) "快餐店" else "地铁"
                        )
                    )
                }
            }
            val beforeCount = repo.getEntitiesInRange(0, Long.MAX_VALUE).size
            assertEquals(2000, beforeCount)
            val startNs = android.os.SystemClock.elapsedRealtimeNanos()
            val ask = agent.handleUserPrompt("这个月餐饮美食花了多少", null, allowNetwork = false)
            val elapsedMs = (android.os.SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L
            android.util.Log.i("QHReplay", "largeLedgerLookupMs=$elapsedMs rows=$beforeCount")
            val report = checkNotNull(AiMessageCodec.decodeAnalysis(ask.message.payloadJson))
            assertEquals(com.tuanji.bookkeeping.domain.FormatUtils.formatYuan(expectedFoodCents), report.highlights.single().value)
            assertEquals(beforeCount, repo.getEntitiesInRange(0, Long.MAX_VALUE).size)
            assertTrue("2000 笔离线查账耗时 ${elapsedMs}ms 超过 500ms", elapsedMs < 500L)
        } finally {
            db.close()
        }
    }

    @Test fun correctionAndQueryUseTheSameRows() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val agent = AiBookkeepingAgent(repo)
            val cats = listOf(
                CategoryEntity(1, RootType.EXPENSE, name = "餐饮美食", iconKey = "food", colorHex = 0),
                CategoryEntity(2, RootType.EXPENSE, 1, "奶茶咖啡", "coffee", 0),
                CategoryEntity(3, RootType.EXPENSE, 1, "三餐正餐", "food", 0)
            )
            val ledger = LedgerEntity(1, "日常账本", "book", 0, isDefault = true)
            db.categoryDao().insertAll(cats)
            db.ledgerDao().insert(ledger)
            val catalog = DraftCatalog(cats, listOf(ledger), emptyList(), emptyList(), emptyList())
            val session = repo.createChatSession("合成测试")
            val turn = agent.handleUserPrompt("午餐28，咖啡19", null, allowNetwork = false)
            val drafts = checkNotNull(AiDraftPayloadCodec.decode(turn.message.payloadJson)).drafts
            assertEquals(2, drafts.size)
            val saved = drafts.map {
                val id = repo.saveDraft(TransactionDraftFactory.fromAi(it, catalog))
                val row = checkNotNull(repo.getTransactionById(id))
                it.copy(saved = true, savedStableUid = row.stableId, savedTransactionId = id,
                    savedLedgerEpoch = repo.currentLedgerEpoch(),
                    savedTxSignature = AiDraftUndoGuard.signature(row, repo.getLedgerIdsForTransaction(id)))
            }
            repo.insertChatMessage(turn.message.copy(sessionId = session, payloadJson = AiDraftPayloadCodec.encodeDrafts(saved)))
            val msg = repo.getMessagesForSession(session).single()
            val today = LocalDate.now()
            fun propose(text: String) = DraftCorrection.resolve(text, session, msg, today)
            val revised = (propose("刚才第二笔改成16.50") as DraftCorrection.Preview).proposed
            assertEquals(saved[1].draftId, revised.draftId)
            assertTrue(propose("第三笔改成8") is DraftCorrection.Clarify)
            assertTrue(DraftCorrection.resolve("第二笔改成9", session + 1, msg, today) is DraftCorrection.Clarify)
            assertEquals(today.minusDays(1).toString(), (propose("午餐是昨天的") as DraftCorrection.Preview).proposed.occurredDate)
            assertEquals(1900L, repo.getTransactionById(saved[1].savedTransactionId!!)?.amountCents)
            val result = repo.editChatDraft(msg, revised, catalog)
            assertEquals(saved[1].savedStableUid, result.savedStableUid)
            try {
                repo.editChatDraft(msg, revised.copy(amountYuan = 99.0), catalog)
                throw AssertionError("旧卡片覆盖了新版本")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("账单已变化"))
            }
            val before = repo.getEntitiesInRange(0, Long.MAX_VALUE)
            assertEquals(listOf(1650L, 2800L), before.map { it.amountCents }.sorted())
            val startNs = android.os.SystemClock.elapsedRealtimeNanos()
            val ask = agent.handleUserPrompt("这个月咖啡花了多少", null, allowNetwork = false)
            val elapsedUs = (android.os.SystemClock.elapsedRealtimeNanos() - startNs) / 1000
            android.util.Log.i("QHReplay", "offlineLookupUs=$elapsedUs rows=${before.size}")
            val report = checkNotNull(AiMessageCodec.decodeAnalysis(ask.message.payloadJson))
            assertEquals("¥16.50", report.highlights.single().value)
            assertEquals(1, before.count(checkNotNull(report.lookup)::matches))
            assertEquals(before, repo.getEntitiesInRange(0, Long.MAX_VALUE))
            val learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
            val saves = List(2) { index -> async {
                val receipt = TransactionDraftFactory.fromAi(
                    drafts.first().copy(draftId = "photo-$index", amountYuan = 45.00), catalog
                )
                repo.saveReceiptUnlessPossibleDuplicate(receipt, learning)
            } }.awaitAll()
            assertEquals(1, saves.count { it != null })
            assertEquals(1, repo.getEntitiesInRange(0, Long.MAX_VALUE).count { it.amountCents == 4500L })
            val latest = repo.getMessagesForSession(session).single()
            val booked = checkNotNull(AiDraftPayloadCodec.decode(latest.payloadJson)).drafts
            booked.map { async { repo.undoChatDraft(latest, it) } }.awaitAll()
            val card = repo.getMessagesForSession(session).single()
            val pending = checkNotNull(AiDraftPayloadCodec.decode(card.payloadJson)).drafts
            assertTrue(pending.none { it.saved })
            assertEquals(1, repo.getEntitiesInRange(0, Long.MAX_VALUE).size)
            val id = repo.saveDraft(TransactionDraftFactory.fromAi(pending.last(), catalog))
            assertTrue(id != result.savedTransactionId)
            assertEquals(1650L, repo.getEntitiesInRange(0, Long.MAX_VALUE).single { it.id == id }.amountCents)
        } finally {
            db.close()
        }
    }
}

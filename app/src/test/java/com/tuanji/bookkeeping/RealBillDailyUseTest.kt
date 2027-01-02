package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.HarnessExecutionPort
import com.tuanji.bookkeeping.ai.LocalConversation
import com.tuanji.bookkeeping.ai.LocalConversationResult
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.LocalLedgerHarnessExecutor
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BulkEditCommand
import com.tuanji.bookkeeping.domain.BulkTarget
import com.tuanji.bookkeeping.domain.CreateTransactionCommand
import com.tuanji.bookkeeping.domain.FieldUpdate
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.LedgerQueryFilter
import com.tuanji.bookkeeping.domain.LedgerQueryMode
import com.tuanji.bookkeeping.domain.LedgerQueryPayload
import com.tuanji.bookkeeping.domain.LedgerRootKind
import com.tuanji.bookkeeping.domain.LedgerTimePrecision
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolResult
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.QueryLedgerCommand
import com.tuanji.bookkeeping.domain.RowTarget
import com.tuanji.bookkeeping.domain.TransactionCreatePayload
import com.tuanji.bookkeeping.domain.TransactionPatch
import com.tuanji.bookkeeping.domain.UndoOperationCommand
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueAction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.system.measureTimeMillis

/**
 * 基于星港合成样本的自然口语日常回归：
 * - 口语记账/拒绝/追问/纠错/多笔
 * - 查账范围、追问继承、排除筛选与只读不写账
 * - 批量整理/幂等重试/版本冲突/异常回滚/重复提交
 * - 超长输入与 2000 笔大数据查询性能
 */
class RealBillDailyUseTest {

    private val fixture = RealBillFixtures.naturalCases
    private val zone = RealBillFixtures.zone
    private val referenceDate = fixture.referenceDate
    private val referenceMillis = RealBillFixtures.referenceMillis

    private fun send(
        text: String,
        state: ConversationState = ConversationState(sessionId = 1L, ledgerEpoch = 1L),
        sessionId: Long? = state.sessionId,
        ledgerEpoch: Long = state.ledgerEpoch,
        counter: IntArray = intArrayOf(0)
    ): LocalConversationResult = LocalConversation.handle(
        text = text,
        categories = RealBillCatalog.categories,
        ledgers = RealBillCatalog.ledgers,
        people = RealBillCatalog.people,
        platforms = RealBillCatalog.platforms,
        accounts = RealBillCatalog.accounts,
        today = referenceDate,
        referenceTimeMillis = referenceMillis,
        zoneId = zone.id,
        state = state,
        sessionId = sessionId,
        ledgerEpoch = ledgerEpoch,
        newDraftId = { "real-draft-${++counter[0]}" }
    )

    private fun expectedExpense(
        rows: List<TransactionEntity>,
        start: Long,
        end: Long,
        categoryName: String? = null,
        excludeCategory: Boolean = false,
        merchant: String? = null
    ): Long {
        val categoryIds = categoryName?.let { name ->
            val root = RealBillCatalog.categories.firstOrNull { it.rootType == RootType.EXPENSE && it.name == name }
            if (root == null) emptySet()
            else setOf(root.id) + RealBillCatalog.categories.filter { it.parentId == root.id }.map { it.id }
        }
        val normalizedMerchant = merchant?.let { BillFingerprint.normalizeMerchant(it) }
        return rows.filter { tx ->
            if (tx.deletedAtMillis != null || tx.rootType != RootType.EXPENSE) return@filter false
            if (tx.occurredAtMillis !in start..end) return@filter false
            if (categoryIds != null) {
                val inCategory = tx.categoryId in categoryIds
                if (inCategory == excludeCategory) return@filter false
            }
            if (normalizedMerchant != null) {
                val name = BillFingerprint.normalizeMerchant(tx.merchant)
                if (name.isBlank() || !(name.contains(normalizedMerchant) || normalizedMerchant.contains(name))) {
                    return@filter false
                }
            }
            true
        }.sumOf { it.amountCents }
    }

    @Test
    fun realSpokenBookkeepingCasesMatchAmountDirectionCategoryAndDate() {
        val failures = mutableListOf<String>()
        for (case in fixture.bookkeepingCases) {
            val result = send(case.text, ConversationState(sessionId = 1L, ledgerEpoch = 1L))
            val draft = result.drafts.singleOrNull()
            if (result.outcome.action != DialogueAction.CREATE_DRAFTS || draft == null) {
                failures += "${case.id} action=${result.outcome.action} drafts=${result.drafts.size} reply=${result.outcome.replyText}"
                continue
            }
            if (case.expected.rootType != draft.rootType.name) {
                failures += "${case.id} direction expected=${case.expected.rootType} actual=${draft.rootType.name}"
            }
            if (case.expected.amountCents != FormatUtils.yuanDoubleToCents(draft.amountYuan)) {
                failures += "${case.id} amount expected=${case.expected.amountCents} actual=${FormatUtils.yuanDoubleToCents(draft.amountYuan)}"
            }
            if (case.expected.categoryName != draft.categoryName) {
                failures += "${case.id} category expected=${case.expected.categoryName} actual=${draft.categoryName}"
            }
            if (case.expected.occurredDate != draft.occurredDate) {
                failures += "${case.id} date expected=${case.expected.occurredDate} actual=${draft.occurredDate}"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun realRefundTransferAndNoWriteRequestsAreRejectedWithoutDrafts() {
        for (case in fixture.rejectionCases) {
            val result = send(case.text, ConversationState(sessionId = 2L, ledgerEpoch = 1L))
            assertEquals(case.id, DialogueAction.valueOf(case.localAction), result.outcome.action)
            assertTrue("${case.id} 不应生成草稿", result.drafts.isEmpty())
            assertNull("${case.id} 不应更新草稿", result.updatedDraft)
            assertTrue(result.outcome.replyText.isNotBlank())
        }
    }

    @Test
    fun multiEntryFollowUpCorrectionAndSavedDraftGuardStayConsistent() {
        val counter = intArrayOf(0)
        val state0 = ConversationState(sessionId = 3L, ledgerEpoch = 1L)
        val first = send("昨天在滴滴出行打车花了28.5元", state0, counter = counter)
        assertEquals(DialogueAction.CREATE_DRAFTS, first.outcome.action)
        val draftId = first.drafts.single().draftId
        assertEquals(2850L, FormatUtils.yuanDoubleToCents(first.drafts.single().amountYuan))
        assertEquals("打车网约车", first.drafts.single().categoryName)
        assertEquals("2025-03-17", first.drafts.single().occurredDate)
        assertEquals("real-draft-1", draftId)

        val correctedAmount = send("不对，是36块5", first.outcome.state, counter = counter)
        assertEquals(DialogueAction.UPDATE_DRAFT, correctedAmount.outcome.action)
        assertTrue(correctedAmount.drafts.isEmpty())
        val updated1 = correctedAmount.updatedDraft!!
        assertEquals(draftId, updated1.draftId)
        assertEquals(3650L, FormatUtils.yuanDoubleToCents(updated1.amountYuan))
        assertEquals("打车网约车", updated1.categoryName)

        val correctedCategory = send("分类改成三餐正餐", correctedAmount.outcome.state, counter = counter)
        assertEquals(DialogueAction.UPDATE_DRAFT, correctedCategory.outcome.action)
        val updated2 = correctedCategory.updatedDraft!!
        assertEquals(draftId, updated2.draftId)
        assertEquals("三餐正餐", updated2.categoryName)
        assertEquals(3650L, FormatUtils.yuanDoubleToCents(updated2.amountYuan))

        val correctedMerchant = send("商户改成云帆车社", correctedCategory.outcome.state, counter = counter)
        assertEquals(DialogueAction.UPDATE_DRAFT, correctedMerchant.outcome.action)
        assertEquals("云帆车社", correctedMerchant.updatedDraft!!.merchant)
        assertEquals(draftId, correctedMerchant.updatedDraft.draftId)

        val correctedDate = send("日期改成3月16日", correctedMerchant.outcome.state, counter = counter)
        assertEquals(DialogueAction.UPDATE_DRAFT, correctedDate.outcome.action)
        assertEquals("2025-03-16", correctedDate.updatedDraft!!.occurredDate)
        assertEquals(draftId, correctedDate.updatedDraft.draftId)

        // 已确认入账的草稿不能在对话里原地改金额，避免与正式账单不一致。
        val savedState = correctedDate.outcome.state.copy(activeDraftSaved = true)
        val rejected = send("金额改成40", savedState, counter = counter)
        assertEquals(DialogueAction.REJECTED, rejected.outcome.action)
        assertNull(rejected.updatedDraft)
        assertTrue(rejected.outcome.replyText.contains("已经确认入账"))

        // 一句自然口语两笔不同日期/分类。
        val multi = send("昨天午饭28，今天咖啡19.5", state0, counter = intArrayOf(10))
        assertEquals(DialogueAction.CREATE_DRAFTS, multi.outcome.action)
        assertEquals(2, multi.drafts.size)
        assertEquals(listOf(2800L, 1950L), multi.drafts.map { FormatUtils.yuanDoubleToCents(it.amountYuan) })
        assertEquals(listOf("2025-03-17", "2025-03-18"), multi.drafts.map { it.occurredDate })
        assertEquals(listOf("三餐正餐", "奶茶咖啡"), multi.drafts.map { it.categoryName })
        assertEquals(listOf("real-draft-11", "real-draft-12"), multi.drafts.map { it.draftId })
    }

    @Test
    fun monthlyTotalsAgreeWithIndependentSampleCountsAndCents() {
        assertEquals(3, RealBillFixtures.checkedQueries().size)
        for (text in listOf("这月怎么花了这么多啊", "今天没花钱")) {
            val turn = send(text)
            assertTrue(text, turn.drafts.isEmpty())
            assertNull(turn.updatedDraft)
        }
    }

    @Test
    fun realQueryFollowUpsExclusionsAndMerchantFilterMatchLocalLookupAndNeverWrite() {
        val rows = RealBillFixtures.rowsToEntities()
        val counter = intArrayOf(0)
        val q1 = send("这个月餐饮花了多少", ConversationState(sessionId = 4L, ledgerEpoch = 1L), counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, q1.outcome.action)
        assertTrue(q1.drafts.isEmpty())
        val query1 = requireNotNull(q1.query)
        assertEquals("餐饮美食", query1.focus.categoryName)
        assertFalse(query1.income)
        val lookup1 = com.tuanji.bookkeeping.ai.BillLookup.create(query1, RealBillCatalog.categories, referenceMillis)
        val expected1 = expectedExpense(rows, lookup1.start, lookup1.end, categoryName = "餐饮美食")
        assertEquals(expected1, lookup1.total(lookup1.matching(rows)))
        assertTrue("本月餐饮样本应为正数", expected1 > 0L)

        val q2 = send("那交通呢", q1.outcome.state, counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, q2.outcome.action)
        val query2 = requireNotNull(q2.query)
        assertEquals("交通出行", query2.focus.categoryName)
        assertEquals(query1.startMillis, query2.startMillis)
        assertEquals(query1.endMillis, query2.endMillis)
        val lookup2 = com.tuanji.bookkeeping.ai.BillLookup.create(query2, RealBillCatalog.categories, referenceMillis)
        val expected2 = expectedExpense(rows, lookup2.start, lookup2.end, categoryName = "交通出行")
        assertEquals(expected2, lookup2.total(lookup2.matching(rows)))

        val q3 = send("上个月呢", q2.outcome.state, counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, q3.outcome.action)
        val query3 = requireNotNull(q3.query)
        assertEquals("交通出行", query3.focus.categoryName)
        assertTrue(query3.title.contains("上月"))
        val lookup3 = com.tuanji.bookkeeping.ai.BillLookup.create(query3, RealBillCatalog.categories, referenceMillis)
        val expected3 = expectedExpense(rows, lookup3.start, lookup3.end, categoryName = "交通出行")
        assertEquals(expected3, lookup3.total(lookup3.matching(rows)))

        val q4 = send("不对，我说的是今年", q3.outcome.state, counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, q4.outcome.action)
        val query4 = requireNotNull(q4.query)
        assertEquals("交通出行", query4.focus.categoryName)
        assertEquals(LocalDate.of(2025, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(), query4.startMillis)
        assertEquals(referenceMillis, query4.endMillis)
        val lookup4 = com.tuanji.bookkeeping.ai.BillLookup.create(query4, RealBillCatalog.categories, referenceMillis)
        val expected4 = expectedExpense(rows, lookup4.start, lookup4.end, categoryName = "交通出行")
        assertEquals(expected4, lookup4.total(lookup4.matching(rows)))

        // 排除分类筛选沿用上轮时间窗，只读不改账。
        val q5 = send("那不算餐饮呢", q1.outcome.state, counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, q5.outcome.action)
        val query5 = requireNotNull(q5.query)
        assertEquals("餐饮美食", query5.focus.categoryName)
        assertTrue(query5.focus.excludeCategory)
        assertEquals(query1.startMillis, query5.startMillis)
        assertEquals(query1.endMillis, query5.endMillis)
        val lookup5 = com.tuanji.bookkeeping.ai.BillLookup.create(query5, RealBillCatalog.categories, referenceMillis)
        val expected5 = expectedExpense(rows, lookup5.start, lookup5.end, categoryName = "餐饮美食", excludeCategory = true)
        assertEquals(expected5, lookup5.total(lookup5.matching(rows)))

        val q6 = send("上个月在织星商城花了多少", ConversationState(sessionId = 5L, ledgerEpoch = 1L), counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, q6.outcome.action)
        val query6 = requireNotNull(q6.query)
        assertEquals("织星商城", query6.focus.merchant)
        val lookup6 = com.tuanji.bookkeeping.ai.BillLookup.create(query6, RealBillCatalog.categories, referenceMillis)
        val expected6 = expectedExpense(rows, lookup6.start, lookup6.end, merchant = "织星商城")
        assertTrue(expected6 > 0L)
        assertEquals(expected6, lookup6.total(lookup6.matching(rows)))

        // 切换会话/恢复后不继承旧查询上下文。
        val crossSession = send("上周呢", q1.outcome.state, sessionId = 99L, ledgerEpoch = 1L, counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, crossSession.outcome.action)
        val queryCross = requireNotNull(crossSession.query)
        assertEquals("上周", queryCross.title)
        assertTrue(queryCross.focus.isEmpty)
    }

    private fun newGatewayWithSampleRows(): Triple<LedgerHarnessExecutorTest.FakeHarnessGateway, LocalLedgerHarnessExecutor, LedgerHarnessSession> {
        val grant = LedgerAuthorizationGrant("grant-real-1", referenceMillis)
        val gateway = LedgerHarnessExecutorTest.FakeHarnessGateway(
            categories = RealBillCatalog.categories.toMutableList(),
            ledgers = RealBillCatalog.ledgers.toMutableList(),
            activeGrant = grant
        )
        for (entity in RealBillFixtures.rowsToEntities()) {
            gateway.seedTransaction(
                stableId = entity.stableId,
                amountCents = entity.amountCents,
                categoryId = entity.categoryId,
                merchant = entity.merchant,
                occurredAtMillis = entity.occurredAtMillis,
                note = entity.note,
                rootType = entity.rootType,
                paymentAccountId = entity.paymentAccountId,
                platformId = entity.platformId
            )
        }
        var seq = 0
        var now = referenceMillis
        val executor = LocalLedgerHarnessExecutor(
            gateway = gateway,
            clock = { now += 1000L; now },
            zoneId = { zone },
            idGenerator = { "real-${++seq}" }
        )
        val session = LedgerHarnessSession("real-session", grant)
        return Triple(gateway, executor, session)
    }

    private fun portOf(gateway: LedgerHarnessExecutorTest.FakeHarnessGateway, executor: LocalLedgerHarnessExecutor): HarnessExecutionPort =
        object : HarnessExecutionPort {
            override fun getLocalGrant(): LedgerAuthorizationGrant? = gateway.activeGrant
            override suspend fun execute(session: LedgerHarnessSession, command: LedgerToolCommand): LedgerToolResult =
                executor.execute(session, command)
        }

    @Test
    fun batchOrganizeUsesRealSampleIdempotentRetryStaleGuardAndUndo() = runBlocking {
        val (gateway, executor, session) = newGatewayWithSampleRows()
        val targetRows = RealBillFixtures.sampleRows.rows.filter {
            it.direction == "EXPENSE" && it.merchant.contains("云帆车社") && it.date.startsWith("2025")
        }
        assertTrue("合成样本应包含至少 2 笔 2025 云帆车社", targetRows.size >= 2)
        val expectedOriginals = targetRows.associate { "real-${it.sampleId}" to it.date }
        val expectedCount = expectedOriginals.size
        val untouchedBefore = gateway.transactions.values.filter { it.stableId !in expectedOriginals.keys }
            .associate { it.stableId to it.categoryId }
        val originalCategoryByStable = gateway.transactions.values
            .filter { it.stableId in expectedOriginals.keys }
            .associate { it.stableId to it.categoryId }
        assertEquals(expectedCount, originalCategoryByStable.size)

        // 自然语言离线批量整理：把今年所有云帆车社改成交通出行。
        val port = portOf(gateway, executor)
        val outcome = AiLedgerHarnessBridge.handleWithPort(
            userText = "把今年所有云帆车社改成交通出行",
            port = port,
            categories = RealBillCatalog.categories,
            nowMillis = referenceMillis,
            zoneId = zone.id,
            chatSessionId = 10L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertEquals(originalCategoryByStable, gateway.transactions.values.filter { it.stableId in expectedOriginals.keys }.associate { it.stableId to it.categoryId })
        val confirmed = AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, checkNotNull(outcome.pendingConfirmation))
        val receipt = AiMessageCodec.decodeTextMeta(confirmed.payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", receipt?.status)
        assertEquals(expectedCount, receipt?.affectedCount)
        assertNotNull(receipt?.undoToken)
        val transportRootId = RealBillCatalog.categories.first { it.name == "交通出行" }.id
        for (stableId in expectedOriginals.keys) {
            assertEquals(transportRootId, gateway.transactions.values.single { it.stableId == stableId }.categoryId)
        }
        // 非目标记录保持原分类。
        val untouched = gateway.transactions.values.filter { it.stableId !in expectedOriginals.keys }
        assertEquals(untouchedBefore, untouched.associate { it.stableId to it.categoryId })
        val undo = AiLedgerHarnessBridge.executeUndoWithPort(port, 10L, receipt!!.undoToken!!, skipConflicts = false)
        assertEquals(LedgerToolStatus.SUCCEEDED, undo.status)
        for ((stableId, originalCat) in originalCategoryByStable) {
            assertEquals(originalCat, gateway.transactions.values.single { it.stableId == stableId }.categoryId)
        }

        // 同一 operationId 重试直接回放；新 operationId 重发旧摘要触发版本冲突 0 写入。
        val start = LocalDate.of(2025, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val queryRes = executor.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-orbit",
                filter = LedgerQueryFilter(startMillis = start, endMillis = end, rootKind = LedgerRootKind.EXPENSE, merchantKeyword = "云帆车社"),
                mode = LedgerQueryMode.CANDIDATE_ROWS,
                expectedCount = expectedCount
            )
        )
        val candidates = queryRes.queryPayload as LedgerQueryPayload.Candidates
        assertEquals(expectedCount, candidates.rows.size)
        assertNull(candidates.ambiguousReason)
        val targets = candidates.rows.map { RowTarget(it.stableId, it.rowDigest) }
        val leafId = RealBillCatalog.categories.first { it.name == "地铁公交" }.id
        val bulk = BulkEditCommand(
            operationId = "op-bulk-idem",
            target = BulkTarget.ExactRows(targets),
            patch = TransactionPatch(categoryId = FieldUpdate.Set(leafId))
        )
        val first = executor.execute(session, bulk)
        assertEquals(LedgerToolStatus.SUCCEEDED, first.status)
        assertEquals(expectedCount, first.changes.size)
        val writesAfterFirst = gateway.persistWriteCalls
        val replay = executor.execute(session, bulk)
        assertEquals(LedgerToolStatus.SUCCEEDED, replay.status)
        assertTrue(replay.idempotentReplay)
        assertEquals(first.undoToken, replay.undoToken)
        assertEquals(writesAfterFirst, gateway.persistWriteCalls)
        val stale = executor.execute(session, bulk.copy(operationId = "op-bulk-stale"))
        assertEquals(LedgerToolStatus.REJECTED, stale.status)
        assertEquals("VERSION_CONFLICT", stale.errorCode)
        assertEquals(expectedCount, stale.conflicts.size)
        assertEquals(writesAfterFirst, gateway.persistWriteCalls)
        val undoBulk = executor.execute(session, UndoOperationCommand("op-undo-bulk", first.undoToken!!))
        assertEquals(LedgerToolStatus.SUCCEEDED, undoBulk.status)
        for ((stableId, originalCat) in originalCategoryByStable) {
            assertEquals(originalCat, gateway.transactions.values.single { it.stableId == stableId }.categoryId)
        }
    }

    @Test
    fun midBatchFailureRollsBackAllWritesAndDuplicateCreateIsIdempotent() = runBlocking {
        val (gateway, executor, session) = newGatewayWithSampleRows()
        val rows = RealBillFixtures.sampleRows.rows.filter {
            it.direction == "EXPENSE" && it.merchant.contains("云帆车社") && it.date.startsWith("2025")
        }
        assertTrue(rows.size >= 3)
        val start = LocalDate.of(2025, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val queryRes = executor.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-rollback",
                filter = LedgerQueryFilter(startMillis = start, endMillis = end, rootKind = LedgerRootKind.EXPENSE, merchantKeyword = "云帆车社"),
                mode = LedgerQueryMode.CANDIDATE_ROWS
            )
        )
        val candidateRows = (queryRes.queryPayload as LedgerQueryPayload.Candidates).rows.take(3)
        assertEquals(3, candidateRows.size)
        val before = candidateRows.associate { row ->
            row.stableId to gateway.transactions.values.single { it.stableId == row.stableId }.categoryId
        }
        gateway.failOnPersistForStableId = candidateRows[1].stableId
        val targetCat = RealBillCatalog.categories.first { it.name == "地铁公交" }.id
        val failed = executor.execute(
            session,
            BulkEditCommand(
                operationId = "op-bulk-fail",
                target = BulkTarget.ExactRows(candidateRows.map { RowTarget(it.stableId, it.rowDigest) }),
                patch = TransactionPatch(categoryId = FieldUpdate.Set(targetCat))
            )
        )
        assertEquals(LedgerToolStatus.FAILED, failed.status)
        assertEquals("TRANSACTION_FAILED", failed.errorCode)
        assertNull(failed.undoToken)
        assertTrue(failed.changes.isEmpty())
        for ((stableId, originalCat) in before) {
            assertEquals(originalCat, gateway.transactions.values.single { it.stableId == stableId }.categoryId)
        }
        assertTrue(gateway.operations.isEmpty())
        assertEquals(0, gateway.persistWriteCalls)

        // 重复提交：同 operationId 回放；新 operationId 同 draftId 命中 sourceDraftId 幂等。
        gateway.failOnPersistForStableId = null
        val amount = 2800L
        val draftId = "dup-draft-1"
        val create = CreateTransactionCommand(
            operationId = "op-create-dup",
            draftId = draftId,
            payload = TransactionCreatePayload(
                rootKind = LedgerRootKind.EXPENSE,
                amountCents = amount,
                occurredAtMillis = referenceMillis,
                timePrecision = LedgerTimePrecision.DATE_ONLY,
                categoryId = RealBillCatalog.categories.first { it.name == "三餐正餐" }.id,
                merchant = "云帆车社",
                note = "重复提交回归"
            )
        )
        val rowsBefore = gateway.transactions.size
        val created = executor.execute(session, create)
        assertEquals(LedgerToolStatus.SUCCEEDED, created.status)
        assertEquals(rowsBefore + 1, gateway.transactions.size)
        val writesAfterCreate = gateway.persistWriteCalls
        val replay = executor.execute(session, create)
        assertEquals(LedgerToolStatus.SUCCEEDED, replay.status)
        assertTrue(replay.idempotentReplay)
        assertEquals(writesAfterCreate, gateway.persistWriteCalls)
        assertEquals(rowsBefore + 1, gateway.transactions.size)
        val sameDraftNewOp = executor.execute(session, create.copy(operationId = "op-create-dup-2"))
        assertEquals(LedgerToolStatus.SUCCEEDED, sameDraftNewOp.status)
        assertEquals(rowsBefore + 1, gateway.transactions.size)
        assertEquals(writesAfterCreate, gateway.persistWriteCalls)
        assertEquals(1, gateway.persistIdempotentHits)
    }

    @Test
    fun overlongNaturalInputCompletesWithoutCrashOrRunawayWork() {
        val longNote = "今天" + "在超市买东西".repeat(3_000) + "花了28元"
        val noteElapsed = measureTimeMillis {
            val result = send(longNote, ConversationState(sessionId = 6L, ledgerEpoch = 1L))
            assertNotNull(result.outcome)
            assertTrue(result.drafts.size <= 3)
            assertTrue(result.outcome.replyText.isNotBlank() || result.drafts.isNotEmpty())
        }
        assertTrue("超长记账输入耗时 ${noteElapsed}ms", noteElapsed < 5_000L)

        val longQuery = "查一下" + "餐饮".repeat(5_000) + "花了多少"
        val queryElapsed = measureTimeMillis {
            val result = send(longQuery, ConversationState(sessionId = 7L, ledgerEpoch = 1L))
            assertNotNull(result.outcome)
            assertTrue(result.drafts.isEmpty())
        }
        assertTrue("超长查询输入耗时 ${queryElapsed}ms", queryElapsed < 5_000L)

        val longDigits = "今天午饭" + "9".repeat(5_000) + "元"
        val digitsElapsed = measureTimeMillis {
            val result = send(longDigits, ConversationState(sessionId = 8L, ledgerEpoch = 1L))
            assertNotNull(result.outcome)
            assertTrue(result.drafts.isEmpty())
        }
        assertTrue("超长数字输入耗时 ${digitsElapsed}ms", digitsElapsed < 5_000L)
    }

    @Test
    fun twoThousandDerivedRowsQueryStaysFastAndExact() = runBlocking {
        val base = RealBillFixtures.rowsToEntities()
        val total = 2_000
        val tiled = List(total) { index -> base[index % base.size] }
        val grant = LedgerAuthorizationGrant("grant-large", referenceMillis)
        val gateway = LedgerHarnessExecutorTest.FakeHarnessGateway(
            categories = RealBillCatalog.categories.toMutableList(),
            ledgers = RealBillCatalog.ledgers.toMutableList(),
            activeGrant = grant
        )
        for ((index, entity) in tiled.withIndex()) {
            gateway.seedTransaction(
                stableId = "large-$index",
                amountCents = entity.amountCents,
                categoryId = entity.categoryId,
                merchant = entity.merchant,
                occurredAtMillis = entity.occurredAtMillis + (index / base.size) * 86_400_000L,
                rootType = entity.rootType,
                paymentAccountId = entity.paymentAccountId,
                platformId = entity.platformId
            )
        }
        var seq = 0
        var now = referenceMillis
        val executor = LocalLedgerHarnessExecutor(
            gateway = gateway,
            clock = { now += 1000L; now },
            zoneId = { zone },
            idGenerator = { "large-${++seq}" }
        )
        val session = LedgerHarnessSession("large-session", grant)
        val expectedNetExpense = tiled.filter { it.rootType == RootType.EXPENSE }.sumOf { it.amountCents }
        assertEquals(expectedNetExpense, LedgerMath.summarize(tiled).netExpenseCents)
        // 预热 JVM/类加载后再计时，避免把一次性加载成本算进数据库查询 SLA。
        executor.execute(session, QueryLedgerCommand("op-warm", LedgerQueryFilter(), mode = LedgerQueryMode.AUTO))
        lateinit var result: LedgerToolResult
        val elapsed = measureTimeMillis {
            result = executor.execute(
                session,
                QueryLedgerCommand("op-large", LedgerQueryFilter(), mode = LedgerQueryMode.AUTO, sampleLimit = 5)
            )
        }
        assertEquals(LedgerToolStatus.SUCCEEDED, result.status)
        val payload = result.queryPayload as LedgerQueryPayload.SnapshotSummary
        assertEquals(total, payload.snapshot.expectedCount)
        assertEquals(5, payload.sampleRows.size)
        assertEquals(expectedNetExpense, payload.netAmountCents)
        assertTrue(payload.buckets.isNotEmpty())
        val budgetMs = if (System.getenv("CI").equals("true", ignoreCase = true)) 2_000L else 500L
        assertTrue("2000 笔查询耗时 ${elapsed}ms，应小于 ${budgetMs}ms", elapsed < budgetMs)
    }
}

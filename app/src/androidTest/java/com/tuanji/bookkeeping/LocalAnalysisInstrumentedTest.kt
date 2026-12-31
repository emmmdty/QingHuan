package com.tuanji.bookkeeping

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.ai.AiBookkeepingAgent
import com.tuanji.bookkeeping.ai.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiPromptBuilder
import com.tuanji.bookkeeping.ai.AiSendScope
import com.tuanji.bookkeeping.ai.AiSendScopes
import com.tuanji.bookkeeping.ai.LocalAnalysis
import com.tuanji.bookkeeping.ai.MemoryCommandExecutor
import com.tuanji.bookkeeping.ai.SpendChange
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueDraft
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LocalAnalysisInstrumentedTest {
    private val zone = ZoneId.systemDefault()
    private val categories = listOf(
        CategoryEntity(1, RootType.EXPENSE, null, "餐饮美食", "food", 0),
        CategoryEntity(2, RootType.EXPENSE, 1, "午餐", "food", 0),
        CategoryEntity(3, RootType.EXPENSE, null, "出行", "taxi", 0),
        CategoryEntity(4, RootType.EXPENSE, null, "购物", "shop", 0)
    )
    private fun ms(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test fun digitalQueryAndReviewShareLocalRowsAndRespectRevocation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            db.categoryDao().insertAll(categories + listOf(
                CategoryEntity(10, RootType.EXPENSE, null, "通讯数码", "test", 0),
                CategoryEntity(11, RootType.EXPENSE, 10, "数码产品", "test", 0)))
            val original = TransactionEntity(1, RootType.EXPENSE, 100000, 11, ms(LocalDate.now()))
            val dao = db.transactionDao()
            dao.insertTransaction(original)
            dao.insertTransaction(original.copy(id = 2, amountCents = 3500))
            dao.insertTransaction(original.copy(id = 3, amountCents = 200000, categoryId = 2))
            dao.insertTransaction(original.copy(id = 4, amountCents = 700, offsetTargetId = 1))
            val before = repo.getEntitiesInRange(0, Long.MAX_VALUE)
            val agent = AiBookkeepingAgent(repo)
            val fake = AiProviderEntity(name = "回环测试", category = AiProviderCategory.CUSTOM, apiKey = "合成",
                protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local", baseUrl = "http://127.0.0.1:1/v1")
            for ((provider, allow) in listOf(null to false, fake to false, fake to true)) {
                if (allow) {
                    val blocked = agent.handleUserPrompt("本月1000元以上的数码消费多少", null,
                        approvedProvider = provider, allowNetwork = true)
                    assertTrue(AiDraftPayloadCodec.decodeTextMeta(blocked.message.payloadJson)?.retrySuggested == true)
                    assertNull(AiDraftPayloadCodec.decodeAnalysis(blocked.message.payloadJson)?.lookup)
                    continue
                }
                suspend fun ask(text: String, state: ConversationState = ConversationState()) =
                    agent.handleUserPrompt(text, null, allowNetwork = allow, approvedProvider = provider, conversationState = state)
                val first = ask("本月1000元以上的数码消费多少")
                assertEquals("已按记录查询", first.message.content)
                val result = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(first.message.payloadJson))
                assertEquals(listOf("分类 数码产品", "原单 1000元以上"), result.filterLabels)
                assertEquals(setOf(1L, 4L), result.lookup!!.load(repo).map { it.id }.toSet())
                assertEquals(FormatUtils.formatYuan(99300), result.highlights.single().value)
                assertTrue(result.reset != null)
                val total = ask("本月一共消费了多少钱", first.conversationState)
                val all = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(total.message.payloadJson))
                assertTrue(all.filterLabels.isEmpty())
                assertNull(all.reset)
                assertEquals(FormatUtils.formatYuan(302800), all.highlights.single().value)
                val review = ask("帮我复盘本月1000元以上的数码消费")
                val payload = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(review.message.payloadJson))
                assertEquals(first.conversationState.lastQuery!!.copy(review = true), review.conversationState.lastQuery)
                assertEquals(result.filterLabels, payload.filterLabels)
                assertEquals(result.highlights.single().value, payload.highlights.first().value)
                val prompt = AiPromptBuilder.buildAnalysisSystemPrompt(payload, AiSendScopes.minimal(),
                    review.conversationState.lastQuery!!.title, filtered = true)
                assertTrue("仅统计筛选范围内" in prompt && result.highlights.single().value in prompt)
                assertFalse("数码产品" in prompt)
            }
            assertEquals(before, repo.getEntitiesInRange(0, Long.MAX_VALUE))
        } finally {
            db.close()
        }
    }

    @Test fun localAmountsKeepQueryAndDraftRoutesSeparate() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            db.categoryDao().insertAll(categories)
            val agent = AiBookkeepingAgent(repo)
            suspend fun send(text: String) = agent.handleUserPrompt(text, null, allowNetwork = false).message
            for ((text, amount) in mapOf("7-11 28" to 28.0, "昨天在7-11 28" to 28.0, "12-25 午饭 28" to 28.0,
                "2-3点打车花了30" to 30.0, "3-201室水费50" to 50.0)) {
                val draft = checkNotNull(AiDraftPayloadCodec.decode(send(text).payloadJson)) { text }.drafts.single()
                assertEquals(text, amount, draft.amountYuan, 0.0)
            }
            for ((text, minimum) in mapOf("上月支出1,000元以上" to 100000L, "上月支出1万元以上" to 1000000L,
                "2025-12-01 50块以上的支出" to 5000L, "在 7-11 50元以上花了多少" to 5000L)) {
                val report = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(send(text).payloadJson)) { text }
                assertTrue(text, report.noMatches)
                assertEquals(text, minimum, report.lookup?.minOriginal)
            }
            assertTrue(repo.getEntitiesInRange(0, Long.MAX_VALUE).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun filteredRecallReadsOtherSessionsBillsAndKeepsThePendingDraft() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            db.categoryDao().insertAll(categories)
            db.paymentAccountDao().insertAll(listOf(PaymentAccountEntity(1, "蚂蚁花呗", AccountGroupType.CREDIT, "支付宝", "card", 0)))
            db.platformDao().insertAll(listOf(PlatformEntity(2, "美团", "shop", 0)))
            val original = TransactionEntity(1, RootType.EXPENSE, 12345, 2, ms(LocalDate.of(2024, 12, 31)),
                "合成小店", platformId = 2, paymentAccountId = 1, stableId = "old")
            db.transactionDao().insertTransaction(original)
            db.transactionDao().insertTransaction(original.copy(id = 2, occurredAtMillis = ms(LocalDate.of(2025, 1, 1)),
                amountCents = 501, offsetTargetId = 1, merchant = "退回", paymentAccountId = null, platformId = null,
                categoryId = 3, stableId = "refund"))
            db.transactionDao().insertTransaction(original.copy(id = 3, occurredAtMillis = ms(LocalDate.of(2025, 1, 2)),
                amountCents = 10000, merchant = "另一家", stableId = "other"))
            val before = repo.getEntitiesInRange(0, Long.MAX_VALUE)
            val agent = AiBookkeepingAgent(repo)
            val one = repo.createChatSession("旧会话")
            val two = repo.createChatSession("新会话")
            val first = agent.handleUserPrompt("2025年1月在美团上用花呗付的超过100元的支出", null,
                conversationState = ConversationState(sessionId = one), allowNetwork = false)
            val report = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(first.message.payloadJson))
            assertEquals("-¥5.01", report.highlights.single().value)
            assertEquals(listOf(2L), report.lookup!!.load(repo).map { it.id })
            assertEquals(3, report.filterLabels.size)
            val pending = DialogueDraft(merchant = "未发的草稿")
            val second = agent.handleUserPrompt("上次在合成小店花了多少", null,
                conversationState = ConversationState(sessionId = two, pendingDraft = pending), allowNetwork = false,
                approvedProvider = AiProviderEntity(name = "本机", category = AiProviderCategory.CUSTOM, apiKey = "测试",
                    protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local", baseUrl = "http://127.0.0.1:1/v1"))
            val recall = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(second.message.payloadJson))
            assertEquals(pending, second.conversationState.pendingDraft)
            assertEquals(two, second.conversationState.sessionId)
            assertEquals("¥118.44", recall.highlights.single().value)
            assertTrue(recall.highlights.single().subtext.contains("2024-12-31 · 合成小店 · 午餐"))
            assertEquals(listOf(1L, 2L), recall.lookup!!.load(repo).map { it.id })
            assertEquals(setOf(1L, 2L), db.transactionDao().getPurchaseStats(0L, Long.MAX_VALUE, 1L)
                .map { it.attributed().id }.toSet())
            assertTrue(recall.lookup.copy(purchaseUid = "replaced").load(repo).isEmpty())
            val none = agent.handleUserPrompt("再看超过500的", null, conversationState = second.conversationState)
            assertTrue(AiDraftPayloadCodec.decodeAnalysis(none.message.payloadJson)!!.noMatches)
            assertEquals(before, repo.getEntitiesInRange(0, Long.MAX_VALUE))
        } finally {
            db.close()
        }
    }

    @Test fun localCustomShopUsesAliasAndRulesAndUndoRemovesTheirBasis() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            db.ledgerDao().insert(com.tuanji.bookkeeping.data.local.entity.LedgerEntity(1, "日常账本", "book", 0, isDefault = true))
            db.platformDao().insert(PlatformEntity(1, "美团", "shop", 0))
            val agent = AiBookkeepingAgent(repo)
            suspend fun send(text: String) = agent.handleUserPrompt(text, null, allowNetwork = false)
            suspend fun bill() = AiDraftPayloadCodec.decode(send("老王家 28").message.payloadJson)!!.drafts.single()
            val rule = checkNotNull(send("以后老王家都在美团").memoryUndoSnapshot)
            assertEquals("老王家", bill().merchant)
            assertEquals(listOf("平台 → 美团（固定规则）"), bill().memoryBasis)
            assertTrue(MemoryCommandExecutor.undo(rule, repo))
            assertTrue(bill().merchant.isBlank())
            val alias = checkNotNull(send("把老王家改成老王面馆").memoryUndoSnapshot)
            assertEquals("老王面馆", bill().merchant)
            assertEquals(listOf("个人词典 · 老王家 → 老王面馆"), bill().memoryBasis)
            val raw = com.tuanji.bookkeeping.ai.AiTransactionDraft("external", amountYuan = 28.0, note = "老王家")
            assertEquals(raw, repo.prefillAiDraftsWithMemory(listOf(raw)).single())
            assertTrue(MemoryCommandExecutor.undo(alias, repo))
            assertTrue(bill().memoryBasis.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun filteredReviewAndResetStayInDirectionEvenAfterSessionChange() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            db.categoryDao().insertAll(categories + listOf(CategoryEntity(5, RootType.INCOME, null, "工资", "salary", 0),
                CategoryEntity(6, RootType.EXCLUDED, null, "还款", "credit", 0)))
            val day = ms(LocalDate.of(2025, 1, 12))
            val dao = db.transactionDao()
            dao.insertTransaction(TransactionEntity(1, RootType.INCOME, 12000, 5, day))
            dao.insertTransaction(TransactionEntity(2, RootType.INCOME, 8000, 5, day))
            dao.insertTransaction(TransactionEntity(3, RootType.EXCLUDED, 50000, 6, day))
            val agent = AiBookkeepingAgent(repo)
            suspend fun ask(text: String) = AiDraftPayloadCodec.decodeAnalysis(
                agent.handleUserPrompt(text, null, allowNetwork = false).message.payloadJson)!!
            val expense = ask("帮我复盘2025年1月超过100元的支出")
            assertTrue(expense.noMatches)
            assertNull(expense.localInsights)
            val income = ask("帮我复盘2025年1月超过100元的收入")
            assertEquals("周期收入", income.highlights.single().label)
            assertEquals("¥120", income.highlights.single().value)
            val count = ask("2025年1月超过100元的收入有几笔")
            assertEquals("1 笔", count.highlights.single().value)
            val turn = agent.handleUserPrompt("取消筛选", null, allowNetwork = false,
                conversationState = ConversationState(sessionId = 7), clearFilters = checkNotNull(count.reset))
            val reset = AiDraftPayloadCodec.decodeAnalysis(turn.message.payloadJson)!!
            assertEquals("2 笔", reset.highlights.single().value)
            assertTrue(reset.lookup!!.income)
            assertEquals(count.lookup!!.start, reset.lookup.start)
            assertEquals(count.lookup.end, reset.lookup.end)
            assertTrue(reset.filterLabels.isEmpty())
            assertNull(reset.reset)
        } finally {
            db.close()
        }
    }

    @Test fun paymentChoiceKeepsReviewAndOnlyTotalsLoadComparison() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            db.categoryDao().insertAll(categories)
            db.paymentAccountDao().insertAll(listOf("微信零钱", "微信零钱通").mapIndexed { i, name ->
                PaymentAccountEntity(i + 1L, name, AccountGroupType.E_WALLET, "微信支付", "card", 0)
            })
            val start = LocalDate.now().withDayOfMonth(1)
            for (i in 0L..1L) db.transactionDao().insertTransaction(
                TransactionEntity(i + 1, RootType.EXPENSE, 12345, 2, ms(start.minusMonths(i)), paymentAccountId = 1))
            val agent = AiBookkeepingAgent(repo)
            suspend fun select(text: String): com.tuanji.bookkeeping.ai.AiAnalysisPayload {
                val pending = agent.handleUserPrompt(text, null, allowNetwork = false).conversationState
                checkNotNull(pending.pendingQuery)
                return AiDraftPayloadCodec.decodeAnalysis(agent.handleUserPrompt("用微信零钱付的", null,
                    allowNetwork = false, conversationState = pending).message.payloadJson)!!
            }
            val review = select("帮我复盘本月用微信付的消费")
            assertTrue(review.localInsights != null)
            assertNull(review.lookup)
            assertEquals("¥123.45", select("本月用微信付的花了多少").highlights.single().value)
            val compare = select("本月用微信付的比上月同期多花了吗")
            assertEquals("上月同期", compare.patterns.single().title)
            assertTrue(select("本月用微信付的几笔，比上月同期多吗").patterns.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun appliedHabitAppearsOnLocalDraftAndStopsAfterUndo() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val agent = AiBookkeepingAgent(repo)
            db.platformDao().insert(PlatformEntity(1, "美团", "shop", 0))
            val saved = agent.handleUserPrompt("以后瑞幸咖啡都在美团", null, allowNetwork = false)
            val undo = checkNotNull(saved.memoryUndoSnapshot) { saved.message.content }
            suspend fun coffee() = AiDraftPayloadCodec.decode(
                agent.handleUserPrompt("瑞幸咖啡18", null, allowNetwork = false).message.payloadJson
            )!!.drafts.single()
            val draft = coffee()
            assertEquals("美团", draft.platformName)
            assertEquals(listOf("平台 → 美团（固定规则）"), draft.memoryBasis)
            assertTrue(MemoryCommandExecutor.undo(undo, repo))
            val after = coffee()
            assertTrue(after.memoryBasis.isEmpty())
            assertEquals("", after.platformName)
            assertTrue(repo.getEntitiesInRange(0, Long.MAX_VALUE).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun incomeReviewSkipsExpenseAnalysisAndPromptEvenWithSpendingInRoom() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            db.categoryDao().insertAll(categories + CategoryEntity(5, RootType.INCOME, null, "工资", "salary", 0))
            val start = ms(LocalDate.now().withDayOfMonth(1))
            db.transactionDao().insertTransaction(TransactionEntity(1, RootType.EXPENSE, 1200, 2, start))
            db.transactionDao().insertTransaction(TransactionEntity(2, RootType.INCOME, 90000, 5, start))
            var calls = 0
            val agent = AiBookkeepingAgent(BookkeepingRepository(context, db)) { period, rows, cats ->
                calls++
                LocalAnalysis.analyze(period, rows, cats)
            }
            for (query in listOf("帮我复盘本月收入", "帮我复盘本月工资收入")) {
                val turn = agent.handleUserPrompt(query, null, allowNetwork = false)
                val report = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(turn.message.payloadJson))
                assertTrue(report.highlights.any { it.label == "周期收入" && it.value == "¥900" })
                assertNull(report.localInsights)
                assertFalse("本机深度分析" in AiPromptBuilder.buildAnalysisSystemPrompt(report, AiSendScopes(sendMerchants = true)))
            }
            assertEquals(0, calls)
        } finally {
            db.close()
        }
    }

    @Test fun categoryAndMerchantSettingsAreIndependent() = runBlocking {
        val prefs = ThemePreferences(InstrumentationRegistry.getInstrumentation().targetContext)
        val initial = prefs.userPrefs.first().aiSendScopes
        try {
            prefs.setAiSendScope(AiSendScope.CATEGORIES, true)
            prefs.setAiSendScope(AiSendScope.MERCHANTS, false)
            val categories = prefs.userPrefs.first().aiSendScopes
            assertTrue(categories.sendCategories)
            assertFalse(categories.sendMerchants)
            prefs.setAiSendScope(AiSendScope.MERCHANTS, true)
            prefs.setAiSendScope(AiSendScope.CATEGORIES, false)
            val merchants = prefs.userPrefs.first().aiSendScopes
            assertFalse(merchants.sendCategories)
            assertTrue(merchants.sendMerchants)
        } finally {
            prefs.setAiSendScope(AiSendScope.CATEGORIES, initial.sendCategories)
            prefs.setAiSendScope(AiSendScope.MERCHANTS, initial.sendMerchants)
        }
    }

    @Test fun offlineAndDeclinedReviewShareRefundAttributionWithTheReport() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val agent = AiBookkeepingAgent(repo)
            val query = "帮我复盘本月收支"
            val empty = agent.handleUserPrompt(query, null)
            val emptyInsights = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(empty.message.payloadJson)?.localInsights)
            assertTrue(emptyInsights.weekdays.isEmpty())
            assertNull(emptyInsights.deltaCents)
            db.categoryDao().insertAll(categories)
            val start = LocalDate.now().withDayOfMonth(1)
            val original = TransactionEntity(1, RootType.EXPENSE, 3000, 2, ms(start.minusMonths(1)), merchant = "小店")
            db.transactionDao().insertTransaction(original)
            db.transactionDao().insertTransaction(original.copy(id = 2, amountCents = 500, categoryId = 3,
                occurredAtMillis = ms(start), offsetTargetId = 1, merchant = "退款"))
            val simple = agent.handleUserPrompt("本月餐饮美食花了多少", null, allowNetwork = false)
            val lookup = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(simple.message.payloadJson)?.lookup)
            val matches = lookup.matching(repo.getStatsInRange(lookup.start, lookup.end))
            assertEquals("小店", matches.single().merchant)
            assertEquals(-500L, lookup.total(matches))
            val fake = AiProviderEntity(name = "本机测试", category = AiProviderCategory.CUSTOM,
                protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "local", baseUrl = "http://127.0.0.1:1/v1")
            for (allow in listOf(false, true)) {
                val turn = agent.handleUserPrompt(query, null, allowNetwork = allow,
                    approvedProvider = if (allow) null else fake.copy(apiKey = "拒绝外发"))
                assertEquals(ChatPayloadType.ANALYSIS_REPORT, turn.message.payloadType)
                assertTrue((if (allow) "配置服务商密钥" else "本次未发送给服务商") in turn.message.content)
                val report = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(turn.message.payloadJson))
                assertEquals(FormatUtils.formatYuan(-500), report.highlights.first().value)
                val insights = checkNotNull(report.localInsights)
                assertEquals(SpendChange("餐饮美食", -3500), insights.categoryChanges.single())
                assertEquals(SpendChange("小店", -3500), insights.merchantChanges.single())
                assertTrue(insights.largeExpenses.isEmpty())
                assertNull(insights.forecast)
                assertNull(report.usage)
            }
        } finally {
            db.close()
        }
    }

    @Test fun analysisFailureKeepsOriginalReportAndCancellationPropagates() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val query = "帮我复盘本月收支"
            val failed = AiBookkeepingAgent(repo) { _, _, _ -> error("合成异常") }
                .handleUserPrompt(query, null, allowNetwork = false)
            val report = checkNotNull(AiDraftPayloadCodec.decodeAnalysis(failed.message.payloadJson))
            assertNull(report.localInsights)
            assertTrue(report.highlights.isNotEmpty())
            try {
                AiBookkeepingAgent(repo) { _, _, _ -> throw CancellationException("取消复盘") }
                    .handleUserPrompt(query, null, allowNetwork = false)
                error("未传播取消")
            } catch (e: CancellationException) {
                assertEquals("取消复盘", e.message)
            }
        } finally {
            db.close()
        }
    }
}

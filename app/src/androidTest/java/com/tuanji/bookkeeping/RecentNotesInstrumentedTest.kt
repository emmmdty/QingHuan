package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.ai.*
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.*
import com.tuanji.bookkeeping.data.model.*
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.PersonalMemoryStore
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Instant
import java.time.ZoneId

class RecentNotesInstrumentedTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val db = Room.inMemoryDatabaseBuilder(instrument.targetContext, TuanJiDatabase::class.java).build()
    private val repo = BookkeepingRepository(instrument.targetContext, db)
    private val agent = AiBookkeepingAgent(repo)

    private suspend fun exchange(answer: String, send: suspend (AiProviderEntity) -> AiAgentTurn) = coroutineScope {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val provider = AiProviderEntity(name = "测试", category = AiProviderCategory.CUSTOM, apiKey = "fake",
                protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "test", baseUrl = "http://127.0.0.1:${server.localPort}/v1")
            val body = async(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val reader = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val n = headers.first { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                    val text = ByteArray(n) { reader.read().toByte() }.decodeToString()
                    val bytes = """{"choices":[{"message":{"content":${Json.encodeToString(answer)}}}]}""".toByteArray()
                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.flush()
                    text
                }
            }
            val previouslyEnabled = repo.getLocalHarnessGrant() != null
            try {
                if (!previouslyEnabled) repo.grantLocalHarnessAccess()
                send(provider) to body.await()
            } finally {
                if (!previouslyEnabled) repo.revokeLocalHarnessAccess()
            }
        }
    }

    @Test fun conflictingModelBatchAndLocalDuplicateChecks() = runBlocking {
        try {
            val category = CategoryEntity(1, RootType.EXPENSE, null, "餐饮美食", "food", 0)
            val ledger = LedgerEntity(1, "日常账本", "book", 0, isDefault = true)
            val accounts = listOf("零钱", "储蓄卡", "其他").mapIndexed { index, name ->
                PaymentAccountEntity(index + 1L, name, AccountGroupType.E_WALLET, "", "card", 0)
            }
            db.categoryDao().insertAll(listOf(category))
            db.ledgerDao().insert(ledger)
            db.paymentAccountDao().insertAll(accounts)
            val catalog = DraftCatalog(listOf(category), listOf(ledger), emptyList(), accounts, emptyList())
            val response = AiStructuredResponse(action = "create_drafts",
                drafts = listOf(AiRawDraft(amountYuan = 47.0, categoryName = category.name)))
            val turn = exchange(Json.encodeToString(response)) {
                agent.handleUserPrompt("午餐28，咖啡19", null, sendScopes = AiSendScopes.minimal(), approvedProvider = it)
            }.first
            val mismatch = checkNotNull(AiDraftPayloadCodec.decode(turn.message.payloadJson))
            assertTrue(mismatch.reviewReason, "2 笔" in mismatch.reviewReason && "1 笔" in mismatch.reviewReason)
            assertEquals(0, repo.countActiveTransactions())
            val original = mismatch.drafts.single()
            val drafts = listOf("早饭", "咖啡", "午餐").mapIndexed { index, name ->
                original.copy(draftId = "row-$index", merchant = name, amountYuan = 15.0 + index)
            }
            val sid = repo.createChatSession("合成测试")
            repo.insertChatMessage(turn.message.copy(sessionId = sid,
                payloadJson = AiDraftPayloadCodec.encode(AiDraftPayload(drafts))))
            val message = repo.getMessagesForSession(sid).single()
            val plan = checkNotNull(planBatchEdit("第二笔改成零钱，最后一笔删掉，剩下的确认", drafts, accounts))
            assertNull(plan.error)
            val revised = repo.checkedBatchMessage(message, plan)
            assertTrue(runCatching { repo.checkedBatchMessage(message, plan) }.isFailure)
            val pending = checkNotNull(AiDraftPayloadCodec.decode(revised.payloadJson)).drafts
            val booked = DraftBookingService.bookBatch(repo, catalog, pending)
            assertEquals(2, booked.savedCount)
            assertEquals(1L, booked.savedTransactions.last().paymentAccountId)
            val replay = pending.first().copy(draftId = "replay")
            assertTrue(DraftBookingService.bookSingle(repo, catalog, replay, autoText = true).checkReceiptDuplicate)
            assertTrue(DraftBookingService.bookSingle(repo, catalog, replay.copy(merchant = "另一家"), autoText = true).succeeded)
            assertEquals(3, repo.countActiveTransactions())
            val affected = db.transactionDao().accountMergeRows(listOf(1L))
            assertEquals(1, affected.size)
            val transfer = affected.single().copy(id = 0L, stableId = "transfer", sourceDraftId = "transfer",
                rootType = RootType.EXCLUDED, transferAccountId = 2L)
            db.transactionDao().insertTransaction(transfer)
            assertTrue(runCatching { repo.mergePaymentAccounts(listOf(1L), 2L, affected) }.isFailure)
            val current = db.transactionDao().accountMergeRows(listOf(1L))
            assertTrue(runCatching { repo.mergePaymentAccounts(listOf(1L), 2L, current) }.isFailure)
            assertEquals(current, db.transactionDao().accountMergeRows(listOf(1L)))
            repo.mergePaymentAccounts(listOf(1L), 3L, current)
            assertTrue(db.transactionDao().accountMergeRows(listOf(1L)).isEmpty())
            assertEquals(2, db.transactionDao().accountMergeRows(listOf(3L)).size)
            assertTrue(repo.getAllAccountsForAi().single { it.id == 1L }.isArchived)
        } finally {
            db.close()
        }
    }

    @Test fun pastedNotesRequireReviewAndSaveExactlyOnce() = runBlocking {
        try {
            val notes = instrument.context.assets.open("recent-notes.txt").bufferedReader().use { it.readText() }
                .replace("\r", "").trim().split("\n\n")
            fun directory(name: String) = instrument.context.assets.open("recent-$name.txt")
                .bufferedReader().use { it.readLines() }.map { it.split(" ") }
            val categories = buildList {
                for (names in directory("categories")) {
                    val root = size + 1L
                    val type = RootType.valueOf(names.first())
                    add(CategoryEntity(root, type, null, names[1], "test", 0))
                    for (name in names.drop(2)) add(CategoryEntity(size + 1L, type, root, name, "test", 0))
                }
            }
            val accounts = buildList {
                for (group in directory("accounts")) for (name in group.drop(1)) {
                    add(PaymentAccountEntity(size + 1L, name, AccountGroupType.valueOf(group.first()), "", "card", 0))
                }
            }
            val people = listOf(PersonEntity(1, null, "朋友", "test", 0), PersonEntity(2, 1, "阿弦", "test", 0))
            val platforms = listOf(PlatformEntity(1, "微信支付", "test", 0), PlatformEntity(2, "支付宝", "test", 0))
            val ledger = LedgerEntity(1, "日常账本", "book", 0, isDefault = true)
            db.categoryDao().insertAll(categories)
            db.paymentAccountDao().insertAll(accounts)
            db.personDao().insertAll(people)
            db.platformDao().insertAll(platforms)
            db.ledgerDao().insert(ledger)
            val catalog = DraftCatalog(categories, listOf(ledger), platforms, accounts, people)
            val expected = listOf(3700L, 8126, 73500, 2386, 73, 426, 9852, 31500, 4236, 88, 1207, 2163, 2644, 4567, 1382)
            val icbc = "星港工商银行储蓄卡(0914)"
            val ccb = "星港建设银行储蓄卡(0913)"
            val payments = listOf("", "", icbc, "", ccb, ccb, "", "", "星港招商银行万事达信用卡", ccb, ccb,
                "星港京东超市卡", "星港京东超市卡", "", "星港花呗")
            for ((i, note) in notes.withIndex()) {
                fun draft(turn: AiAgentTurn): AiTransactionDraft {
                    val card = checkNotNull(AiDraftPayloadCodec.decode(turn.message.payloadJson)) { "card $i" }
                    assertTrue("review $i", card.reviewReason.isNotBlank())
                    if (i in setOf(1, 3, 6, 7, 13)) {
                        assertTrue("abc candidates $i", "星港农业银行储蓄卡(0911)" in card.reviewReason && "星港农业银行储蓄卡(0912)" in card.reviewReason)
                    }
                    return card.drafts.single()
                }
                val local = draft(agent.handleUserPrompt(note, null, allowNetwork = false))
                assertEquals("account $i", payments[i], local.paymentAccountName)
                if (i == 1) assertEquals("AI工具", local.categoryName)
                if (i == 12) {
                    assertEquals("预制代餐", local.categoryName)
                    assertEquals("", local.platformName)
                    assertEquals("20:22", local.occurredTime)
                }
                val raw = AiRawDraft(rootType = local.rootType.name, amountYuan = expected[i] / 100.0,
                    categoryName = local.categoryName, merchant = local.merchant, paymentAccountName = local.paymentAccountName,
                    platformName = local.platformName, personName = local.personName, occurredDate = local.occurredDate,
                    occurredTime = local.occurredTime, note = "合成说明")
                // 模拟把商品和运费拆成两笔、补错日期和强行选择歧义卡。
                val proposed = when (i) {
                    0 -> listOf(raw.copy(amountYuan = 34.20), raw.copy(amountYuan = 2.80))
                    1 -> listOf(raw.copy(paymentAccountName = accounts.first().name, occurredDate = "2025-01-01"))
                    2 -> listOf(raw.copy(amountYuan = 7.35))
                    else -> listOf(raw)
                }
                val response = AiStructuredResponse("create_drafts", drafts = proposed)
                val (online, body) = exchange(Json.encodeToString(response)) {
                    agent.handleUserPrompt(note, null, sendScopes = AiSendScopes.minimal(), approvedProvider = it)
                }
                assertFalse("catalog $i", accounts.first().name in body)
                val confirmed = draft(online)
                assertTrue("fields $i", local.amountYuan == confirmed.amountYuan && local.rootType == confirmed.rootType &&
                    local.personId == confirmed.personId && local.categoryName == confirmed.categoryName &&
                    local.paymentAccountName == confirmed.paymentAccountName && local.platformName == confirmed.platformName &&
                    local.occurredTime == confirmed.occurredTime && local.occurredDate == confirmed.occurredDate)
                assertEquals(i, repo.getEntitiesInRange(0, Long.MAX_VALUE).size)
                val transaction = TransactionDraftFactory.fromAi(confirmed, catalog)
                val id = repo.saveDraft(transaction)
                assertEquals(id, repo.saveDraft(transaction))
                val row = checkNotNull(repo.getTransactionById(id))
                assertEquals(expected[i], row.amountCents)
                assertEquals(if (i == 2) RootType.INCOME else RootType.EXPENSE, row.rootType)
                assertEquals(if (i == 7) 2L else null, row.personId)
                assertEquals(categories.single { it.name == local.categoryName }.id, row.categoryId)
                assertEquals(local.merchant, row.merchant)
                assertEquals(accounts.singleOrNull { it.name == local.paymentAccountName }?.id, row.paymentAccountId)
                assertEquals(platforms.singleOrNull { it.name == local.platformName }?.id, row.platformId)
                assertEquals(local.occurredDate + "T" + local.occurredTime,
                    Instant.ofEpochMilli(row.occurredAtMillis).atZone(ZoneId.systemDefault()).toLocalDateTime().toString())
            }
            assertEquals(15, repo.getEntitiesInRange(0, Long.MAX_VALUE).size)
            // 非粘贴口语：工行卡默认储蓄卡直接命中；农行双储蓄卡留空并在草稿提示选择。
            val spokenIcbc = checkNotNull(AiDraftPayloadCodec.decode(
                agent.handleUserPrompt("买牛奶18元，微信工行卡支付", null, allowNetwork = false).message.payloadJson
            ))
            assertEquals(icbc, spokenIcbc.drafts.single().paymentAccountName)
            assertEquals("", spokenIcbc.reviewReason)
            val spokenAbc = checkNotNull(AiDraftPayloadCodec.decode(
                agent.handleUserPrompt("买牛奶18元，微信农行卡支付", null, allowNetwork = false).message.payloadJson
            ))
            assertEquals("", spokenAbc.drafts.single().paymentAccountName)
            assertEquals("微信支付", spokenAbc.drafts.single().platformName)
            assertTrue("星港农业银行储蓄卡(0911)" in spokenAbc.reviewReason && "星港农业银行储蓄卡(0912)" in spokenAbc.reviewReason)
        } finally {
            db.close()
        }
    }

    @Test fun explicitOfflineLookupRespectsProviderAndOnlineFailureDoesNotFallBack() = runBlocking {
        try {
            db.categoryDao().insertAll(listOf(CategoryEntity(1, RootType.EXPENSE, null, "数码产品", "test", 0)))
            val row = TransactionEntity(1, RootType.EXPENSE, 123456, 1, System.currentTimeMillis() - 1000,
                merchant = "隐私店名", note = "保密备注")
            db.transactionDao().insertTransaction(row)
            fun report(turn: AiAgentTurn) = checkNotNull(AiMessageCodec.decodeAnalysis(turn.message.payloadJson))
            val unreachableProvider = AiProviderEntity(name = "回环", category = AiProviderCategory.CUSTOM, apiKey = "fake",
                protocol = AiProtocol.OPENAI_COMPATIBLE, modelId = "test", baseUrl = "http://127.0.0.1:1/v1")
            for (text in listOf("查一下我今年1000元以上的数码消费", "今年数码产平花多少", "今年支初几笔", "今年平均每笔多少")) {
                val local = report(agent.handleUserPrompt(text, null, allowNetwork = false))
                val withProvider = report(agent.handleUserPrompt(
                    text, null,
                    approvedProvider = unreachableProvider,
                    allowNetwork = false,
                    recentHistory = listOf(LlmHistoryTurn("user", "历史隐私")),
                    sendScopes = AiSendScopes(sendHistory = true)
                ))
                assertFalse(local.noMatches)
                assertEquals(local.highlights, withProvider.highlights)
                assertEquals(local.filterLabels, withProvider.filterLabels)
                assertTrue(withProvider.suggestions.isEmpty())
                val refused = agent.handleUserPrompt(text, null, approvedProvider = unreachableProvider, allowNetwork = true)
                assertTrue(AiMessageCodec.decodeTextMeta(refused.message.payloadJson)?.retrySuggested == true)
            }
            assertEquals(listOf(row), repo.getEntitiesInRange(0, Long.MAX_VALUE))
        } finally {
            db.close()
        }
    }

    @Test fun userMemoryRulesAndAliasesWorkInAiChatAndRevertWhenDisabled() = runBlocking {
        try {
            fun directory(name: String) = instrument.context.assets.open("recent-$name.txt")
                .bufferedReader().use { it.readLines() }.map { it.split(" ") }
            val categories = buildList {
                for (names in directory("categories")) {
                    val root = size + 1L
                    val type = RootType.valueOf(names.first())
                    add(CategoryEntity(root, type, null, names[1], "test", 0))
                    for (name in names.drop(2)) add(CategoryEntity(size + 1L, type, root, name, "test", 0))
                }
            }
            val accounts = buildList {
                for (group in directory("accounts")) for (name in group.drop(1)) {
                    add(PaymentAccountEntity(size + 1L, name, AccountGroupType.valueOf(group.first()), "", "card", 0))
                }
            }
            val platforms = listOf(PlatformEntity(1, "微信支付", "test", 0), PlatformEntity(2, "支付宝", "test", 0))
            val ledger = LedgerEntity(1, "日常账本", "book", 0, isDefault = true)
            db.categoryDao().insertAll(categories)
            db.paymentAccountDao().insertAll(accounts)
            db.platformDao().insertAll(platforms)
            db.ledgerDao().insert(ledger)

            val store = PersonalMemoryStore(db)
            val aiToolId = categories.single { it.name == "AI工具" }.id
            val preMealId = categories.single { it.name == "预制代餐" }.id
            val huabeiId = accounts.single { it.name == "星港花呗" }.id
            val plainGift = "2025年02月04日 09:21\n淘宝买星绘礼品卡花了81.26元，支付宝农行卡支付"

            suspend fun localCard(text: String) = checkNotNull(AiDraftPayloadCodec.decode(
                agent.handleUserPrompt(text, null, allowNetwork = false).message.payloadJson
            ))

            // 1) 无用途线索且无用户规则时，不硬编码猜测，保留待分类；农行双储蓄卡仍留空待选。
            val initial = localCard(plainGift).drafts.single()
            assertEquals("待分类", initial.categoryName)
            assertEquals("淘宝", initial.merchant)
            assertEquals("", initial.paymentAccountName)

            // 2) 用户通过「记账习惯」添加固定规则后，智记自动命中 AI工具 并展示依据，商户保留淘宝。
            val ruleId = store.saveRule(
                PreferenceRule(
                    ledgerId = ledger.id,
                    direction = "EXPENSE",
                    merchantKey = MemoryEngine.normalizeKey("星绘礼品卡"),
                    field = MemoryField.CATEGORY,
                    targetValue = aiToolId
                )
            )
            val withRule = localCard(plainGift).drafts.single()
            assertEquals("AI工具", withRule.categoryName)
            assertEquals("淘宝", withRule.merchant)
            assertTrue(withRule.memoryBasis.any { "AI工具" in it && "固定规则" in it })

            // 3) 停用或删除固定规则后，立即回退待分类。
            store.setRuleEnabled(ruleId, false)
            assertEquals("待分类", localCard(plainGift).drafts.single().categoryName)
            store.deleteRule(ruleId)
            assertEquals("待分类", localCard(plainGift).drafts.single().categoryName)

            // 4) 用户通过个人词典别名 + 规则也可生效，停用后回退。
            val aliasId = store.saveAlias(
                AliasEntry(
                    ledgerId = ledger.id,
                    alias = "星绘礼品卡",
                    aliasKey = MemoryEngine.normalizeKey("星绘礼品卡")!!,
                    targetMerchant = "ChatGPT",
                    targetMerchantKey = "chatgpt"
                )
            )
            val chatRuleId = store.saveRule(
                PreferenceRule(
                    ledgerId = ledger.id,
                    direction = "EXPENSE",
                    merchantKey = "chatgpt",
                    field = MemoryField.CATEGORY,
                    targetValue = aiToolId
                )
            )
            val withAlias = localCard(plainGift).drafts.single()
            assertEquals("AI工具", withAlias.categoryName)
            assertEquals("ChatGPT", withAlias.merchant)
            assertTrue(withAlias.memoryBasis.any { "个人词典" in it })
            store.deleteAlias(aliasId)
            store.deleteRule(chatRuleId)
            assertEquals("待分类", localCard(plainGift).drafts.single().categoryName)

            // 5) 食品支持通用关键词（全麦面包）与用户固定规则（自定义轻食短语）双路径。
            assertEquals("预制代餐", localCard("买全麦面包花了26.44元，用星港京东超市卡").drafts.single().categoryName)
            assertEquals("待分类", localCard("买能量棒花费 15 元").drafts.single().categoryName)
            val foodRuleId = store.saveRule(
                PreferenceRule(
                    ledgerId = ledger.id, direction = "EXPENSE",
                    merchantKey = "能量棒", field = MemoryField.CATEGORY, targetValue = preMealId
                )
            )
            assertEquals("预制代餐", localCard("买能量棒花费 15 元").drafts.single().categoryName)
            store.deleteRule(foodRuleId)

            // 6) 银行默认储蓄卡与多储蓄卡待选属于通用账户匹配，不被无关用户账户规则覆盖。
            store.saveRule(
                PreferenceRule(
                    ledgerId = ledger.id, direction = "EXPENSE",
                    merchantKey = "淘宝", field = MemoryField.PAYMENT_ACCOUNT, targetValue = huabeiId
                )
            )
            val icbc = localCard("淘宝买书籍 30 元，工行卡支付").drafts.single()
            assertEquals("星港工商银行储蓄卡(0914)", icbc.paymentAccountName)
            val abcCard = localCard(plainGift)
            assertEquals("", abcCard.drafts.single().paymentAccountName)
            assertTrue("星港农业银行储蓄卡(0911)" in abcCard.reviewReason && "星港农业银行储蓄卡(0912)" in abcCard.reviewReason)
        } finally {
            db.close()
        }
    }
}

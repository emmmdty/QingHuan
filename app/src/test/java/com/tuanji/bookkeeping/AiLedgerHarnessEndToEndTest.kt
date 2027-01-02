package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.AiRequestPolicy
import com.tuanji.bookkeeping.ai.AiTurnRouter
import com.tuanji.bookkeeping.ai.ChatTurnRoute
import com.tuanji.bookkeeping.ai.HarnessExecutionPort
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.ai.PreTurnDecision
import com.tuanji.bookkeeping.ai.TextConsent
import com.tuanji.bookkeeping.ai.TurnPlanner
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import com.tuanji.bookkeeping.data.repository.LocalLedgerHarnessExecutor
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolResult
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.QueryLedgerCommand
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections

/**
 * H4 端到端回归测试（纯离线 + 127.0.0.1 回环模拟服务）：
 * - 复用 LedgerHarnessExecutorTest.FakeHarnessGateway 与真实 LocalLedgerHarnessExecutor
 * - 整本操作权显式开关门禁与在线模型首次一次性告知
 * - 离线 4 笔歧义澄清、3/4 笔批量改分类、整批撤销与手动编辑后部分撤销
 * - 12 笔大范围批量整理走快照引用并支持撤销
 * - 破坏性清空回收站原生二次确认门禁（在线模型无法绕过）
 * - 回环 OpenAI 模拟服务多步工具调用闭环（按需返候选行含商户/备注，API Key 永不进正文）
 */
class AiLedgerHarnessEndToEndTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val zone = ZoneId.of("Asia/Shanghai")
    // 2026-12-29 (Tuesday) -> 上周为 2026-12-21..2026-12-27
    private val nowMillis = LocalDate.of(2026, 12, 29).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private val catDining = CategoryEntity(1L, RootType.EXPENSE, null, "餐饮美食", "food", 0xFFFF8A65)
    private val catTransport = CategoryEntity(2L, RootType.EXPENSE, null, "交通出行", "car", 0xFF42A5F5)
    private val catDrink = CategoryEntity(3L, RootType.EXPENSE, 1L, "饮品", "coffee", 0xFF8D6E63)
    private val defaultLedger = LedgerEntity(1L, "日常账本", "book", 0xFF4F8A7B, isDefault = true)
    private val categories = listOf(catDining, catTransport, catDrink)

    private fun dateMillis(date: LocalDate): Long =
        date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    private fun newGateway(grant: LedgerAuthorizationGrant?) =
        LedgerHarnessExecutorTest.FakeHarnessGateway(
            categories = categories.toMutableList(),
            ledgers = mutableListOf(defaultLedger),
            activeGrant = grant
        )

    private fun portFor(gateway: LedgerHarnessExecutorTest.FakeHarnessGateway): HarnessExecutionPort {
        val executor = LocalLedgerHarnessExecutor(gateway = gateway, clock = { nowMillis }, zoneId = { zone })
        return object : HarnessExecutionPort {
            override fun getLocalGrant(): LedgerAuthorizationGrant? = gateway.activeGrant
            override suspend fun execute(session: LedgerHarnessSession, command: LedgerToolCommand): LedgerToolResult =
                executor.execute(session, command)
            override suspend fun executePlan(session: LedgerHarnessSession, commands: List<LedgerToolCommand>) =
                commands.map { executor.execute(session, it) }
        }
    }

    @Test
    fun unauthorizedRequestIsBlockedWithoutTouchingDataOrNetwork() = runBlocking {
        val gateway = newGateway(grant = null)
        gateway.seedTransaction("tx-1", 2800, catDining.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 23)))
        var networkCalls = 0
        val outcome = AiLedgerHarnessBridge.handleWithPort(
            userText = "把上周打车改成交通出行",
            port = portFor(gateway),
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 1L,
            onlineProvider = null,
            allowNetwork = true,
            llmCaller = { _, _, _, _ ->
                networkCalls++
                error("should not call network when unauthorized")
            }
        )
        assertEquals(0, networkCalls)
        val receipt = AiMessageCodec.decodeTextMeta(outcome.message.payloadJson)?.harnessReceipt
        assertEquals("UNAUTHORIZED", receipt?.status)
        assertEquals(catDining.id, gateway.transactions.values.single().categoryId)
    }

    @Test
    fun offlineAmbiguousCountClarifiesWithoutMutatingThenBulkEditsAndPartiallyUndoes() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-offline", nowMillis)
        val gateway = newGateway(grant)
        val tx1 = gateway.seedTransaction("taxi-1", 2100, catDining.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 22)))
        val tx2 = gateway.seedTransaction("taxi-2", 3400, catDining.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 24)))
        val tx3 = gateway.seedTransaction("taxi-3", 1900, catDining.id, "高德打车", dateMillis(LocalDate.of(2026, 12, 26)))
        val tx4 = gateway.seedTransaction("taxi-4", 4200, catDining.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 27)))
        val port = portFor(gateway)

        // 1. 4 笔打车 vs 预期 3 笔 -> 仅澄清，不改账
        val ambiguous = AiLedgerHarnessBridge.handleWithPort(
            userText = "把上周三笔打车改成交通出行",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 2L,
            onlineProvider = null,
            allowNetwork = false
        )
        val ambiguousReceipt = AiMessageCodec.decodeTextMeta(ambiguous.message.payloadJson)?.harnessReceipt
        assertEquals("AMBIGUOUS", ambiguousReceipt?.status)
        assertEquals(4, ambiguousReceipt?.affectedCount)
        assertEquals(setOf(tx1.stableId, tx2.stableId, tx3.stableId, tx4.stableId), ambiguousReceipt?.candidateRows?.map { it.stableId }?.toSet())
        assertEquals("滴滴打车", ambiguousReceipt?.candidateRows?.first()?.merchant)
        assertEquals("2026-12-27", ambiguousReceipt?.candidateRows?.first()?.occurredDate)
        assertTrue(ambiguous.message.content.contains("4 笔"))
        assertTrue(gateway.transactions.values.all { it.categoryId == catDining.id })

        // 2. 改为全部 4 笔 -> 单事务修改并签发 undoToken
        val applied = AiLedgerHarnessBridge.handleWithPort(
            userText = "把上周全部打车改成交通出行",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 2L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertTrue(gateway.transactions.values.all { it.categoryId == catDining.id })
        val appliedReceipt = AiMessageCodec.decodeTextMeta(AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, checkNotNull(applied.pendingConfirmation)).payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", appliedReceipt?.status)
        assertEquals(4, appliedReceipt?.affectedCount)
        val undoToken = appliedReceipt?.undoToken
        assertNotNull(undoToken)
        assertTrue(gateway.transactions.values.all { it.categoryId == catTransport.id })

        // 3. 用户手动编辑第 2 笔备注 -> 默认整批撤销冲突中止，保护用户新值
        gateway.transactions[tx2.id] = gateway.transactions[tx2.id]!!.copy(note = "加班报销单")
        val conflictUndo = AiLedgerHarnessBridge.executeUndoWithPort(port, 2L, undoToken!!, skipConflicts = false)
        assertEquals(LedgerToolStatus.REJECTED, conflictUndo.status)
        assertTrue(conflictUndo.canPartiallyUndo)
        assertEquals(listOf(tx2.stableId), conflictUndo.conflicts.map { it.entityId })
        assertTrue(gateway.transactions.values.all { it.categoryId == catTransport.id })

        // 4. 用户选择「仅撤销未改动的其余 3 笔」 -> 第 2 笔保留新值，其余 3 笔回退原分类
        val partialUndo = AiLedgerHarnessBridge.executeUndoWithPort(port, 2L, undoToken, skipConflicts = true)
        assertEquals(LedgerToolStatus.SUCCEEDED, partialUndo.status)
        assertEquals(3, partialUndo.changes.size)
        assertEquals(listOf(tx2.stableId), partialUndo.skippedConflictIds)
        assertEquals(catDining.id, gateway.transactions[tx1.id]!!.categoryId)
        assertEquals(catTransport.id, gateway.transactions[tx2.id]!!.categoryId)
        assertEquals("加班报销单", gateway.transactions[tx2.id]!!.note)
        assertEquals(catDining.id, gateway.transactions[tx3.id]!!.categoryId)
        assertEquals(catDining.id, gateway.transactions[tx4.id]!!.categoryId)
    }

    @Test
    fun offlineNaturalLanguageCanBulkEditNotesWithoutProductSpecificRules() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-note", nowMillis)
        val gateway = newGateway(grant)
        val first = gateway.seedTransaction(
            "note-1", 2500, catDining.id, "滴滴出行", dateMillis(LocalDate.of(2026, 12, 22)), note = "原始平台备注"
        )
        val second = gateway.seedTransaction(
            "note-2", 3100, catDining.id, "滴滴出行", dateMillis(LocalDate.of(2026, 12, 24)), note = "另一个原始备注"
        )

        val outcome = AiLedgerHarnessBridge.handleWithPort(
            userText = "把上周全部滴滴出行记录备注改成虹桥机场接送",
            port = portFor(gateway),
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 10L,
            onlineProvider = null,
            allowNetwork = false
        )

        assertTrue(gateway.transactions[first.id]!!.note != "虹桥机场接送")
        val confirmed = AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(portFor(gateway), checkNotNull(outcome.pendingConfirmation))
        val receipt = AiMessageCodec.decodeTextMeta(confirmed.payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", receipt?.status)
        assertEquals(2, receipt?.affectedCount)
        assertEquals("虹桥机场接送", gateway.transactions[first.id]!!.note)
        assertEquals("虹桥机场接送", gateway.transactions[second.id]!!.note)
    }

    @Test
    fun singleNoteEditByNoteKeywordWithoutTimeWordClarifiesMultiAndSupportsClearUndo() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-note-single", nowMillis)
        val gateway = newGateway(grant)
        val mouse = gateway.seedTransaction(
            "note-mouse", 8900, catDining.id, "京东", dateMillis(LocalDate.of(2026, 6, 10)), note = "联想无线鼠标"
        )
        val pad = gateway.seedTransaction(
            "note-pad", 2900, catDining.id, "京东", dateMillis(LocalDate.of(2026, 6, 11)), note = "鼠标垫"
        )
        val port = portFor(gateway)

        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("把联想鼠标那笔的备注改成无线办公鼠标", hasPendingDraft = false))
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("把鼠标的备注改成电脑配件", hasPendingDraft = false))
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("把联想无线鼠标的备注清空", hasPendingDraft = false))
        assertFalse(AiLedgerHarnessBridge.isHarnessIntent("把联想鼠标那笔的备注改成无线办公鼠标", hasPendingDraft = true))

        // 命中多笔且未说“全部”时必须先澄清，不擅自改写
        val ambiguous = AiLedgerHarnessBridge.handleWithPort(
            userText = "把鼠标的备注改成电脑配件",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 11L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertEquals("AMBIGUOUS", AiMessageCodec.decodeTextMeta(ambiguous.message.payloadJson)?.harnessReceipt?.status)
        assertEquals("联想无线鼠标", gateway.transactions[mouse.id]!!.note)
        assertEquals("鼠标垫", gateway.transactions[pad.id]!!.note)

        // 仅凭备注关键词单笔命中（无时间词、商户为“京东”）直接改备注并支持撤销
        val updated = AiLedgerHarnessBridge.handleWithPort(
            userText = "把联想无线鼠标那笔的备注改成无线办公鼠标",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 11L,
            onlineProvider = null,
            allowNetwork = false
        )
        val updateReceipt = AiMessageCodec.decodeTextMeta(updated.message.payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", updateReceipt?.status)
        assertEquals(1, updateReceipt?.affectedCount)
        assertEquals("无线办公鼠标", gateway.transactions[mouse.id]!!.note)

        val undone = AiLedgerHarnessBridge.executeUndoWithPort(port, 11L, updateReceipt!!.undoToken!!, skipConflicts = false)
        assertEquals(LedgerToolStatus.SUCCEEDED, undone.status)
        assertEquals("联想无线鼠标", gateway.transactions[mouse.id]!!.note)

        // 支持清空备注并撤销
        val cleared = AiLedgerHarnessBridge.handleWithPort(
            userText = "把联想无线鼠标的备注清空",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 11L,
            onlineProvider = null,
            allowNetwork = false
        )
        val clearReceipt = AiMessageCodec.decodeTextMeta(cleared.message.payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", clearReceipt?.status)
        assertEquals("", gateway.transactions[mouse.id]!!.note)
    }

    @Test
    fun onlineHarnessPromptRespectsUserAccountSettingsAndRoutesItemQueriesToDbToolLoop() = runBlocking {
        val masterDebit = com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity(
            id = 31L,
            name = "招商银行万事达信用卡",
            groupType = com.tuanji.bookkeeping.data.model.AccountGroupType.DEBIT_CARD,
            institution = "招商银行",
            iconKey = "bank",
            colorHex = 0xFF000000L,
            isLiability = false
        )
        val prompt = AiLedgerHarnessBridge.buildOnlineHarnessPrompt(
            today = "2026-12-30",
            zoneId = zone.id,
            categories = categories,
            accounts = listOf(masterDebit),
            ledgers = listOf(defaultLedger),
            sendScopes = com.tuanji.bookkeeping.domain.AiSendScopes(sendAccounts = true, sendPeople = false)
        )
        assertFalse(prompt.contains("招商银行万事达信用卡"))
        assertTrue(prompt.contains("MANAGE_CATALOG"))
        assertFalse(prompt.contains("可用关联人"))

        val minimalPrompt = AiLedgerHarnessBridge.buildOnlineHarnessPrompt(
            today = "2026-12-30",
            zoneId = zone.id,
            categories = categories,
            accounts = listOf(masterDebit),
            sendScopes = com.tuanji.bookkeeping.domain.AiSendScopes.minimal()
        )
        assertFalse(minimalPrompt.contains("招商银行万事达信用卡"))

        // QUERY_LEDGER 兼容 keyword / noteKeyword 别名
        val decoded = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "QUERY_LEDGER",
            operationId = "op-kw",
            args = kotlinx.serialization.json.Json.parseToJsonElement("""{"keyword":"电脑","mode":"CANDIDATE_ROWS"}""")
                as kotlinx.serialization.json.JsonObject,
            zoneId = zone.id
        ) as com.tuanji.bookkeeping.domain.QueryLedgerCommand
        assertEquals("电脑", decoded.filter.merchantKeyword)

        // 已配置在线模型时，查账（含基础月度汇总）默认路由到整本数据库工具回路
        val detailRoute = TurnPlanner.previewLocalTurnRoute(
            userText = "查今年买的电脑",
            state = ConversationState(),
            categories = categories,
            ledgers = listOf(defaultLedger),
            people = emptyList(),
            platforms = emptyList(),
            accounts = listOf(masterDebit),
            nowMillis = nowMillis,
            zoneId = zone.id
        )
        assertEquals(ChatTurnRoute.HARNESS_ONLINE, detailRoute)
        // 本地金额口语规则没解析出“6 千多”时，在线模型应接管，而不是直接返回本地澄清
        val approximateRoute = TurnPlanner.previewLocalTurnRoute(
            userText = "查一下我今年 6 千多的电脑",
            state = ConversationState(),
            categories = categories,
            ledgers = listOf(defaultLedger),
            people = emptyList(),
            platforms = emptyList(),
            accounts = listOf(masterDebit),
            nowMillis = nowMillis,
            zoneId = zone.id
        )
        assertEquals(ChatTurnRoute.HARNESS_ONLINE, approximateRoute)
        val summaryRoute = TurnPlanner.previewLocalTurnRoute(
            userText = "本月花了多少",
            state = ConversationState(),
            categories = categories,
            ledgers = listOf(defaultLedger),
            people = emptyList(),
            platforms = emptyList(),
            accounts = listOf(masterDebit),
            nowMillis = nowMillis,
            zoneId = zone.id
        )
        assertEquals(ChatTurnRoute.HARNESS_ONLINE, summaryRoute)

        // 在线查账工具回路可读取真实备注行，离线时返回 null 交给本地兜底
        val grant = LedgerAuthorizationGrant("grant-online-q", nowMillis)
        val gateway = newGateway(grant)
        gateway.seedTransaction("pc-1", 429900, catDining.id, "京东", dateMillis(LocalDate.of(2026, 3, 12)), note = "联想小新笔记本电脑")
        gateway.seedTransaction("ms-1", 8900, catDining.id, "京东", dateMillis(LocalDate.of(2026, 4, 2)), note = "电脑鼠标")
        val port = portFor(gateway)
        assertNull(
            AiLedgerHarnessBridge.handleOnlineQueryWithPortOrNull(
                userText = "查今年买的电脑",
                port = port,
                categories = categories,
                nowMillis = nowMillis,
                zoneId = zone.id,
                chatSessionId = 12L,
                onlineProvider = null,
                allowNetwork = false
            )
        )
        var step = 0
        val fakeProvider = AiProviderEntity(
            id = 99L,
            name = "Test",
            category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "sk-test",
            modelId = "test-model",
            isActive = true
        )
        val onlineAnswer = AiLedgerHarnessBridge.handleOnlineQueryWithPortOrNull(
            userText = "查今年买的电脑",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 12L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = listOf(masterDebit),
            llmCaller = { _, _, input, _ ->
                step++
                if (step == 1) {
                    com.tuanji.bookkeeping.ai.LlmCallResult(
                        success = true,
                        text = """{"type":"tool_call","tool":"QUERY_LEDGER","operationId":"op-q1","args":{"startDate":"2026-01-01","endDate":"2026-12-30","keyword":"电脑","mode":"CANDIDATE_ROWS"}}"""
                    )
                } else {
                    assertTrue(input.contains("联想小新笔记本电脑"))
                    assertTrue(input.contains("电脑鼠标"))
                    com.tuanji.bookkeeping.ai.LlmCallResult(
                        success = true,
                        text = """{"type":"final","reply":"今年买电脑主机 1 笔：2026-03-12 联想小新笔记本电脑 ¥4299.00（另有一笔电脑鼠标 ¥89.00 为配件）。"}"""
                    )
                }
            }
        )
        assertNotNull(onlineAnswer)
        assertTrue(onlineAnswer!!.message.content.contains("联想小新笔记本电脑"))
        val onlineReceipt = AiMessageCodec.decodeTextMeta(onlineAnswer.message.payloadJson)?.harnessReceipt
        assertEquals(2, onlineReceipt?.candidateRows?.size)
        assertTrue(onlineReceipt?.candidateRows?.any { it.note == "联想小新笔记本电脑" } == true)
    }

    @Test
    fun createTransactionDecodesOffsetTargetAndKind() {
        val args = Json.parseToJsonElement(
            """{"rootKind":"EXPENSE","amountCents":5453,"occurredDate":"2026-12-31","offsetTargetStableId":"orig-1","offsetKind":"REIMBURSEMENT"}"""
        ).jsonObject
        val decoded = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "CREATE_TRANSACTION",
            operationId = "op-offset-decode",
            args = args,
            zoneId = zone.id
        ) as com.tuanji.bookkeeping.domain.CreateTransactionCommand
        assertEquals("orig-1", decoded.payload.offsetTargetStableId)
        assertEquals("REIMBURSEMENT", decoded.payload.offsetKind)
        assertEquals(5453L, decoded.payload.amountCents)
        // 冲减必须使用支出类型；非法组合在构造命令时即被拒绝
        val invalid = Json.parseToJsonElement(
            """{"rootKind":"INCOME","amountCents":100,"occurredDate":"2026-12-31","offsetTargetStableId":"orig-1"}"""
        ).jsonObject
        assertNull(
            AiLedgerHarnessBridge.decodeToolCommand(
                tool = "CREATE_TRANSACTION",
                operationId = "op-offset-invalid",
                args = invalid,
                zoneId = zone.id
            )
        )
    }

    @Test
    fun readOnlyQueryWithoutToolCallIsFlaggedSoLocalQueryCanFallback() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("grant-readonly-fallback", nowMillis))
        gateway.seedTransaction("autodl-1", 10_000, catDining.id, "中科视拓", dateMillis(LocalDate.of(2026, 4, 1)), note = "AutoDL服务器租赁")
        val provider = AiProviderEntity(
            id = 99L, name = "test", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "test", modelId = "test", isActive = true
        )
        val out = AiLedgerHarnessBridge.handleOnlineQueryWithPortOrNull(
            userText = "找一下 AutoDL 的历史订单",
            port = portFor(gateway),
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 4L,
            onlineProvider = provider,
            allowNetwork = true,
            llmCaller = { _, _, _, _ ->
                com.tuanji.bookkeeping.ai.LlmCallResult(success = true, text = """{"type":"final","reply":"请到账本中查看本月支出"}""")
            }
        )
        assertNotNull(out)
        assertTrue(out!!.answeredWithoutTools)
        assertEquals("请到账本中查看本月支出", out.message.content)
    }

    @Test
    fun managementRequestsCannotBeTurnedIntoExpenses() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("scope", nowMillis))
        val provider = AiProviderEntity(id = 10, name = "test", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "test", modelId = "test", isActive = true)
        for (prompt in listOf("加个订阅叫云盘，每月12.99元", "耳机88元，加到物品里", "存个名叫早餐的模板，6.5元")) {
            val outcome = AiLedgerHarnessBridge.handleWithPort(
                prompt, portFor(gateway), categories, nowMillis, zone.id, 42, provider, true,
                llmCaller = { _, _, _, _ -> com.tuanji.bookkeeping.ai.LlmCallResult(
                    success = true,
                    text = """{"type":"tool_call","tool":"CREATE_TRANSACTION","args":{"rootKind":"EXPENSE","amountCents":1299,"occurredDate":"2026-12-31"}}"""
                ) }
            )
            assertTrue(outcome.message.content, outcome.message.content.contains("未执行更改"))
            assertTrue(gateway.transactions.isEmpty())
        }
    }

    @Test
    fun queryOnlyCannotExecuteWritesAndSnapshotObeysPrivacy() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("grant-query-only", nowMillis))
        gateway.customCapabilityPort = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gateway)
        gateway.seedTransaction("test", 1000, catDining.id, "secret shop", dateMillis(LocalDate.of(2025, 3, 2)))
        val provider = AiProviderEntity(id = 99L, name = "test", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "test", modelId = "test", isActive = true)
        var step = 0
        val out = AiLedgerHarnessBridge.handleOnlineQueryWithPortOrNull(
            userText = "上个月花了多少", port = portFor(gateway), categories = categories,
            nowMillis = nowMillis, zoneId = zone.id, chatSessionId = 4, onlineProvider = provider,
            allowNetwork = true, sendScopes = com.tuanji.bookkeeping.domain.AiSendScopes.minimal(),
            llmCaller = { _, _, input, _ ->
                val text = when (++step) {
                    1 -> """{"type":"tool_call","tool":"QUERY_LEDGER","args":{"startDate":"2025-03-01","endDate":"2025-03-31","mode":"SNAPSHOT_SUMMARY"}}"""
                    else -> {
                        assertTrue(input, input.contains("sampleRows") && input.contains("amountCents"))
                        assertFalse(input, listOf("secret shop", "merchant", "categoryName", "note", "scopeLabel").any { it in input })
                        """{"type":"tool_call","tool":"BULK_EDIT","args":{"useLastQuery":true,"patch":{"categoryId":${catTransport.id}}}}"""
                    }
                }
                com.tuanji.bookkeeping.ai.LlmCallResult(success = true, text = text)
            }
        )
        assertEquals(2, step)
        assertNull(out?.pendingConfirmation)
        assertTrue(out!!.message.content.contains("未授权修改"))
        assertEquals(catDining.id, gateway.transactions.values.single().categoryId)
    }

    @Test
    fun catalogLookupKeepsEarlierCandidatesAndRedactsDisabledFields() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-query-context", nowMillis)
        val gateway = newGateway(grant)
        gateway.customCapabilityPort = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gateway)
        repeat(2) { gateway.seedTransaction("row-$it", 1000, catDining.id, "不应发送", dateMillis(LocalDate.of(2025, 3, 2))) }
        val provider = AiProviderEntity(id = 99L, name = "test", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "test", modelId = "test", isActive = true)
        var step = 0
        val out = AiLedgerHarnessBridge.handleWithPort(
            userText = "把这两笔改为交通", port = portFor(gateway), categories = categories,
            nowMillis = nowMillis, zoneId = zone.id, chatSessionId = 3, onlineProvider = provider,
            allowNetwork = true, sendScopes = com.tuanji.bookkeeping.domain.AiSendScopes(sendMerchants = false),
            llmCaller = { _, _, input, _ ->
                val text = when (++step) {
                    1 -> """{"type":"tool_call","tool":"QUERY_LEDGER","args":{"startDate":"2025-03-01","endDate":"2025-03-31","mode":"CANDIDATE_ROWS"}}"""
                    2 -> {
                        assertFalse(input, input.contains("不应发送"))
                        assertTrue(input.contains("totalMatchedCount"))
                        """{"type":"tool_call","tool":"MANAGE_CATALOG","args":{"action":"LIST","kind":"CATEGORY"}}"""
                    }
                    else -> """{"type":"tool_call","tool":"BULK_EDIT","args":{"useLastQuery":true,"patch":{"categoryId":${catTransport.id}}}}"""
                }
                com.tuanji.bookkeeping.ai.LlmCallResult(success = true, text = text)
            }
        )
        assertEquals(out.message.content, 2, out.pendingConfirmation?.challenge?.affectedCount)
        assertTrue(gateway.transactions.values.all { it.categoryId == catDining.id })
    }

    @Test
    fun offlineLargeBatchUsesSnapshotAndSupportsFullUndo() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-snap", nowMillis)
        val gateway = newGateway(grant)
        for (i in 1..12) {
            gateway.seedTransaction("sb-$i", 3200, catDining.id, "星巴克", dateMillis(LocalDate.of(2025, 3, i)))
        }
        val port = portFor(gateway)

        val applied = AiLedgerHarnessBridge.handleWithPort(
            userText = "把去年所有星巴克改成饮品",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 3L,
            onlineProvider = null,
            allowNetwork = false
        )
        val receipt = AiMessageCodec.decodeTextMeta(AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, checkNotNull(applied.pendingConfirmation)).payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", receipt?.status)
        assertEquals(12, receipt?.affectedCount)
        assertEquals(1, gateway.snapshots.size)
        assertTrue(gateway.transactions.values.all { it.categoryId == catDrink.id })

        val undone = AiLedgerHarnessBridge.executeUndoWithPort(port, 3L, receipt!!.undoToken!!, skipConflicts = false)
        assertEquals(LedgerToolStatus.SUCCEEDED, undone.status)
        assertTrue(gateway.transactions.values.all { it.categoryId == catDining.id })
    }

    @Test
    fun destructivePurgeTrashRequiresNativeConfirmationThenExecutes() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-purge", nowMillis)
        val gateway = newGateway(grant)
        gateway.seedTransaction("keep-1", 1500, catDining.id, "沙县小吃", dateMillis(LocalDate.of(2026, 12, 28)), deletedAtMillis = null)
        gateway.seedTransaction("trash-1", 2000, catDining.id, "旧记录A", dateMillis(LocalDate.of(2026, 12, 20)), deletedAtMillis = nowMillis - 1000L)
        gateway.seedTransaction("trash-2", 3000, catDining.id, "旧记录B", dateMillis(LocalDate.of(2026, 12, 21)), deletedAtMillis = nowMillis - 1000L)
        val port = portFor(gateway)

        // 不应被 AiTurnRouter.blockedReason 误杀
        assertNull(AiTurnRouter.blockedReason("清空回收站"))
        assertNotNull(AiTurnRouter.blockedReason("帮我马上转账500给张三"))

        // 首次调用返回 REQUIRES_CONFIRMATION，回收站两笔记录仍原样保留
        val first = AiLedgerHarnessBridge.handleWithPort(
            userText = "清空回收站",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 4L,
            onlineProvider = null,
            allowNetwork = false
        )
        val pending = first.pendingConfirmation
        assertNotNull(pending)
        assertEquals(2, pending!!.challenge.affectedCount)
        assertTrue(pending.challenge.irreversible)
        assertEquals(3, gateway.transactions.size)

        // 用户在原生弹窗确认后执行
        val confirmedMsg = AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, pending)
        val receipt = AiMessageCodec.decodeTextMeta(confirmedMsg.payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", receipt?.status)
        assertEquals(1, gateway.transactions.size)
        assertEquals("keep-1", gateway.transactions.values.single().stableId)
    }

    @Test
    fun loopbackOnlineToolLoopUsesRealHttpClientAndNeverLeaksApiKey() = runBlocking {
        val secretKey = "sk-harness-secret-never-in-body-98765"
        val grant = LedgerAuthorizationGrant("grant-online", nowMillis)
        val gateway = newGateway(grant)
        val tx1 = gateway.seedTransaction("loop-1", 2500, catDining.id, "滴滴出行", dateMillis(LocalDate.of(2026, 12, 23)), note = "虹桥打车")
        val tx2 = gateway.seedTransaction("loop-2", 3100, catDining.id, "滴滴出行", dateMillis(LocalDate.of(2026, 12, 24)), note = "浦东打车")
        val port = portFor(gateway)

        val capturedBodies = Collections.synchronizedList(mutableListOf<String>())
        val capturedAuth = Collections.synchronizedList(mutableListOf<String>())
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            var step = 0
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { s ->
                    val input = s.getInputStream()
                    var contentLength = 0
                    while (true) {
                        val line = readHttpLine(input) ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            val name = line.substring(0, colon).trim()
                            val value = line.substring(colon + 1).trim()
                            if (name.equals("Content-Length", ignoreCase = true)) contentLength = value.toIntOrNull() ?: 0
                            if (name.equals("Authorization", ignoreCase = true)) capturedAuth += value
                        }
                    }
                    val bodyBytes = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(bodyBytes, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    val bodyText = String(bodyBytes, Charsets.UTF_8)
                    capturedBodies += bodyText
                    step++
                    val assistantContent = when (step) {
                        1 -> """{"type":"tool_call","tool":"QUERY_LEDGER","operationId":"op_q1","args":{"merchantKeyword":"滴滴","mode":"CANDIDATE_ROWS"}}"""
                        2 -> {
                            val messages = json.parseToJsonElement(bodyText).jsonObject["messages"]!!.jsonArray
                            val lastUser = messages.last().jsonObject["content"]!!.jsonPrimitive.content
                            val jsonStart = lastUser.indexOf('{')
                            val jsonEnd = lastUser.lastIndexOf('}')
                            val toolRes = json.parseToJsonElement(lastUser.substring(jsonStart, jsonEnd + 1)).jsonObject
                            val rows = toolRes["candidates"]!!.jsonObject["rows"]!!.jsonArray
                            val targetsJson = buildJsonArray {
                                rows.forEach { el ->
                                    val r = el.jsonObject
                                    add(buildJsonObject {
                                        put("stableId", r["stableId"]!!.jsonPrimitive.content)
                                        put("expectedRowDigest", r["rowDigest"]!!.jsonPrimitive.content)
                                    })
                                }
                            }
                            buildJsonObject {
                                put("type", "tool_call")
                                put("tool", "BULK_EDIT")
                                put("operationId", "op_edit1")
                                put("args", buildJsonObject {
                                    put("targets", targetsJson)
                                    put("patch", buildJsonObject { put("categoryId", catTransport.id) })
                                })
                            }.toString()
                        }
                        else -> """{"type":"final","reply":"已将 2 笔滴滴出行改为交通出行。"}"""
                    }
                    val responseJson = buildJsonObject {
                        put("choices", buildJsonArray {
                            add(buildJsonObject {
                                put("message", buildJsonObject {
                                    put("role", "assistant")
                                    put("content", assistantContent)
                                })
                            })
                        })
                        put("usage", buildJsonObject {
                            put("prompt_tokens", 120)
                            put("completion_tokens", 45)
                            put("total_tokens", 165)
                        })
                    }.toString()
                    val respBytes = responseJson.toByteArray(Charsets.UTF_8)
                    val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                    s.getOutputStream().write(headers.toByteArray(Charsets.UTF_8))
                    s.getOutputStream().write(respBytes)
                    s.getOutputStream().flush()
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val provider = AiProviderEntity(
                id = 99L,
                name = "LoopbackTest",
                category = AiProviderCategory.CUSTOM,
                protocol = AiProtocol.OPENAI_COMPATIBLE,
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
                apiKey = secretKey,
                modelId = "mock-harness-v1",
                supportsVision = false,
                thinkingEffort = ThinkingEffort.OFF,
                isEnabled = true,
                isActive = true
            )

            // 验证在线模型首次一次性告知策略
            val preview = AiRequestPolicy.previewHarnessNotice(provider)
            assertTrue(preview.isOneTimeNotice)
            val consent1 = TextConsent.forHarnessNotice(provider)
            val consent2 = TextConsent.forHarnessNotice(provider.copy(modelId = "other-model"))
            assertEquals(TextConsent.forProviderNotice(provider), consent1)
            assertNotEquals(consent1.key, consent2.key)
            assertTrue(consent1.coveredBy(setOf(TextConsent.PROVIDER_NOTICE_FIELD)))

            // 真实 LlmHttpClient 走 127.0.0.1 回环完成 3 步闭环
            val outcome = AiLedgerHarnessBridge.handleWithPort(
                userText = "把所有滴滴出行改成交通出行",
                port = port,
                categories = categories,
                nowMillis = nowMillis,
                zoneId = zone.id,
                chatSessionId = 5L,
                onlineProvider = provider,
                allowNetwork = true,
                llmCaller = { p, sys, usr, hist ->
                    LlmHttpClient.chatCompletion(
                        provider = p,
                        systemPrompt = sys,
                        userText = usr,
                        history = hist,
                        allowLocalCleartext = true
                    )
                }
            )
            assertEquals(2, capturedBodies.size)
            assertTrue(capturedAuth.all { it == "Bearer $secretKey" })
            assertTrue("API Key 绝不能出现在任何请求正文中", capturedBodies.none { it.contains(secretKey) })
            assertTrue("候选行应保留商户与备注以供语义判断", capturedBodies[1].contains("虹桥打车"))

            val batchPreview = AiMessageCodec.decodeTextMeta(outcome.message.payloadJson)
            assertEquals("REQUIRES_CONFIRMATION", batchPreview?.harnessReceipt?.status)
            assertEquals(catDining.id, gateway.transactions[tx1.id]!!.categoryId)
            val confirmed = AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, checkNotNull(outcome.pendingConfirmation))
            val meta = AiMessageCodec.decodeTextMeta(confirmed.payloadJson)
            assertEquals("SUCCEEDED", meta?.harnessReceipt?.status)
            assertEquals(2, meta?.harnessReceipt?.affectedCount)
            assertNotNull(meta?.harnessReceipt?.undoToken)
            assertEquals(330, batchPreview?.usage?.safeTotalTokens)
            assertEquals(catTransport.id, gateway.transactions[tx1.id]!!.categoryId)
            assertEquals(catTransport.id, gateway.transactions[tx2.id]!!.categoryId)

            // 验证整本回执轮次被排除出后续在线历史
            val historyFiltered = AiChatHistoryFilter.buildOnlineHistory(
                listOf(
                    AiChatMessageEntity(id = 1, sessionId = 5L, role = ChatRole.USER, content = "把所有滴滴出行改成交通出行", payloadType = ChatPayloadType.TEXT),
                    outcome.message.copy(id = 2, sessionId = 5L)
                )
            )
            assertTrue(historyFiltered.isEmpty())
        } finally {
            runCatching { server.close() }
            runCatching { serverThread.interrupt() }
        }
    }

    @Test
    fun bulkLedgerEditPrompts_areNotHijackedByMemoryCommandParser_andMatchHarnessIntent() {
        val bulkPrompts = listOf(
            "把上周三笔打车改成交通出行",
            "把上周打车改成交通出行",
            "把去年所有星巴克改成饮品",
            "把本月全部外卖改到餐饮美食",
            "清空回收站"
        )
        for (prompt in bulkPrompts) {
            assertNull("批量整理指令不应被 MemoryCommandParser 截胡: $prompt",
                com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse(prompt))
            assertTrue("批量整理指令应命中 Harness 意图: $prompt",
                AiLedgerHarnessBridge.isHarnessIntent(prompt, hasPendingDraft = false))
        }
        // 真正的永久习惯指令仍归 MemoryCommandParser；裸“记住午饭20”不截胡普通记账；多子句不污染习惯
        assertNotNull(com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("以后打车都记交通出行"))
        assertNotNull(com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("把以后所有咖啡都记餐饮"))
        assertNotNull(com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("把星巴克改成饮品"))
        assertNotNull(com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("忘掉星巴克习惯"))
        assertNull(com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("记住午饭20"))
        assertNull(com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("记住，明天还信用卡2000"))
        assertTrue(
            com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("把上周所有星巴克改成饮品，以后都这样记")
                is com.tuanji.bookkeeping.engine.memory.MemoryCommand.RejectedHighRisk
        )
        assertTrue(
            com.tuanji.bookkeeping.engine.memory.MemoryCommandParser.parse("以后咖啡都记餐饮，打车默认用支付宝")
                is com.tuanji.bookkeeping.engine.memory.MemoryCommand.RejectedHighRisk
        )
    }

    @Test
    fun offTopicPromptsAreInterceptedLocallyWithoutNetworkAndExcludedFromHistory() {
        val offTopicPrompts = listOf(
            "帮我用Python写一个快速排序算法",
            "把这句话翻译成英语：今天很开心",
            "帮我写一篇800字的秋游作文",
            "明天北京天气怎么样",
            "唐朝是什么时候建立的",
            "好无聊啊陪我聊聊天吧",
            "帮我推荐几只值得买的股票"
        )
        for (prompt in offTopicPrompts) {
            val pre = TurnPlanner.planPreTurn(prompt, hasImage = false, hasPendingDraft = false)
            assertTrue("域外请求应被本地拦截: $prompt", pre is PreTurnDecision.OffTopic)
            assertTrue((pre as PreTurnDecision.OffTopic).reply.contains("清欢智记"))

            val route = TurnPlanner.previewLocalTurnRoute(
                userText = prompt,
                state = ConversationState(),
                categories = categories,
                ledgers = listOf(defaultLedger),
                people = emptyList(),
                platforms = emptyList(),
                accounts = emptyList(),
                nowMillis = nowMillis,
                zoneId = zone.id
            )
            assertEquals("无在线模型时域外请求保持 LOCAL_ONLY 绝不触网: $prompt", ChatTurnRoute.LOCAL_ONLY, route)
            val onlineRoute = TurnPlanner.previewLocalTurnRoute(
                userText = prompt,
                state = ConversationState(),
                categories = categories,
                ledgers = listOf(defaultLedger),
                people = emptyList(),
                platforms = emptyList(),
                accounts = emptyList(),
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
            assertNotEquals("已配置在线模型时域外请求也交给模型按系统指令拒答: $prompt", ChatTurnRoute.LOCAL_ONLY, onlineRoute)

            val localOnlyMeta = AiMessageCodec.encodeTextMeta(
                com.tuanji.bookkeeping.ai.AiTextMessagePayload(localOnly = true)
            )
            val history = AiChatHistoryFilter.buildOnlineHistory(
                listOf(
                    AiChatMessageEntity(
                        id = 1,
                        sessionId = 1L,
                        role = ChatRole.USER,
                        content = prompt,
                        payloadType = ChatPayloadType.TEXT,
                        payloadJson = localOnlyMeta
                    ),
                    AiChatMessageEntity(
                        id = 2,
                        sessionId = 1L,
                        role = ChatRole.ASSISTANT,
                        content = pre.reply,
                        payloadType = ChatPayloadType.TEXT,
                        payloadJson = localOnlyMeta
                    )
                )
            )
            assertTrue("离线域外拦截轮次（localOnly=true）不应进入后续在线历史: $prompt", history.isEmpty())

            // 在线放行对话（未标记 localOnly）不应被历史过滤器剪断
            val onlineHistory = AiChatHistoryFilter.buildOnlineHistory(
                listOf(
                    AiChatMessageEntity(id = 3, sessionId = 1L, role = ChatRole.USER, content = prompt, payloadType = ChatPayloadType.TEXT),
                    AiChatMessageEntity(id = 4, sessionId = 1L, role = ChatRole.ASSISTANT, content = "清欢智记仅支持记账与账本管理。", payloadType = ChatPayloadType.TEXT)
                )
            )
            assertEquals("在线模式放行的对话不应被历史过滤器剪断: $prompt", 2, onlineHistory.size)
        }

        // 正常记账与账本管理绝不被误杀
        val bookkeepingPrompts = listOf(
            "午饭28",
            "ChatGPT Plus 145元/月",
            "花了50买咖啡",
            "本月花了多少",
            "账本自检"
        )
        for (prompt in bookkeepingPrompts) {
            val pre = TurnPlanner.planPreTurn(prompt, hasImage = false, hasPendingDraft = false)
            assertFalse("记账请求绝不能被域外守卫误杀: $prompt", pre is PreTurnDecision.OffTopic)
        }
    }

    @Test
    fun harnessIntentCoversFullProjectCapabilitiesWithoutHijackingNormalBookkeeping() {
        val shouldMatch = listOf(
            "账本自检",
            "检查账本",
            "数据自检",
            "创建快照",
            "做个备份检查点",
            "新建分类 宠物用品",
            "查看分类",
            "列出账本",
            "查看支付账户",
            "查看资产盘点",
            "查看订阅列表",
            "Switch使用次数加一",
            "咖啡机用了一次",
            "查看周期账单",
            "查看模板",
            "套用模板 工作日午饭",
            "查看AA活动",
            "发起AA活动 周末火锅 300元",
            "加个订阅叫青松云盘，一个月十二块九毛九",
            "我买的青松耳机算耐用品，八十八块钱，帮我加到物品里",
            "耳机用的次数加一",
            "每月五号交宽带费六十六块，建个周期账单",
            "青松宽带费这期先跳过去，后面的还得留着",
            "取消以后每个月的青松宽带费这条规则",
            "把青松外勤账本挪到历史里，流水留着",
            "帮我把刚才蓝铃试饮那笔改成十二块八",
            "把备注青松校正的那笔移到回收站",
            "帮我存个叫青松早餐的常用模板，早餐六块五",
            "用青松早餐模板记一笔",
            "建个AA活动叫青松露营",
            "帮我查一查不同渠道导进来的流水有没有对不上的",
            "给我开个叫青松差旅的新账本",
            "加个消费平台，名称青松商城",
            "帮我看下我账本里有多少个支付账户，别列出账号和名字。",
            "跨源对账"
        )
        for (prompt in shouldMatch) {
            assertTrue("应命中全项目工具意图: $prompt", AiLedgerHarnessBridge.isHarnessIntent(prompt, hasPendingDraft = false))
            assertEquals(PreTurnDecision.Harness, TurnPlanner.planPreTurn(prompt, hasImage = false, hasPendingDraft = false))
        }

        val mustNotMatch = listOf(
            "午饭28",
            "ChatGPT Plus 145元/月",
            "会员续费了十五块，记一笔",
            "昨天我买了个耳机88元",
            "花了50买咖啡",
            "本月花了多少",
            "查餐饮",
            "上周打车花了多少",
            "帮我复盘本月消费",
            "以后打车都记交通出行"
        )
        for (prompt in mustNotMatch) {
            assertFalse("普通记账/查账/习惯绝不能被 Harness 误抢: $prompt", AiLedgerHarnessBridge.isHarnessIntent(prompt, hasPendingDraft = false))
        }
    }

    @Test
    fun pastedAssetSnapshotTableUsesTheSameMultiRecordFlowAsBatchBookkeeping() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("grant-assets", nowMillis + 86_400_000L))
        val capabilityPort = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gateway)
        gateway.customCapabilityPort = capabilityPort
        val table = listOf(
            listOf("盘点日", "微信", "支付宝", "云闪付", "Visa", "万事达", "理财通", "合计"),
            listOf("2026-11-20", "120.50", "15.20", "1500.00", "210.00", "240.00", "8000.00", "10085.70"),
            listOf("2026-12-01", "80.00", "10.00", "1600.00", "210.00（沿用）", "240.00（沿用）", "3500.00", "5640.00"),
            listOf("2026-12-14", "150.00", "20.00", "400.00", "0.00", "180.00", "3800.00", "4550.00")
        ).joinToString("\n") { it.joinToString("\t") }

        assertEquals(PreTurnDecision.Harness, TurnPlanner.planPreTurn(table, false, false))
        assertTrue(TurnPlanner.canReviewSnapshotLocally(table))
        val outcome = AiLedgerHarnessBridge.handleWithPort(
            userText = table,
            port = portFor(gateway),
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 99L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertTrue(capabilityPort.snapshots.isEmpty())
        val rows = requireNotNull(AiDraftPayloadCodec.decode(outcome.message.payloadJson)).snapshots
        assertEquals(listOf("2026-11-20", "2026-12-01", "2026-12-14"), rows.map { it.day })
        assertEquals(listOf(21000L, 21000L, 0L), rows.map { it.entries["Visa"] })
        assertEquals(setOf("Visa", "万事达"), rows[1].inherited)
        assertEquals(listOf(1008570L, 564000L, 455000L), rows.map { it.entries.values.sum() })
        assertTrue(rows.all { it.periodId == null })
    }

    @Test fun appRequestsRefuseWrongToolsAndFakeSuccess() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("app-only", nowMillis))
        val provider = AiProviderEntity(id = 99L, name = "test", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "test", modelId = "test", isActive = true)
        for ((input, response) in listOf(
            "把本月总预算设为3000元" to """{"type":"tool_call","tool":"MANAGE_CATALOG","args":{"kind":"CATEGORY","action":"CREATE","name":"其他"}}""",
            "主题切换到玄天星象" to """{"type":"final","reply":"已切换到玄天星象"}""",
            "隐藏资产金额" to """{"type":"final","reply":"已隐藏资产金额"}"""
        )) {
            val result = AiLedgerHarnessBridge.handleWithPort(input, portFor(gateway), categories, nowMillis,
                zone.id, 9L, provider, true, llmCaller = { _, _, _, _ ->
                    com.tuanji.bookkeeping.ai.LlmCallResult(true, response)
                })
            assertTrue(AiMessageCodec.decodeTextMeta(result.message.payloadJson)?.retrySuggested == true)
            assertNull(result.pendingConfirmation)
        }
    }

    @Test fun spokenInstallmentsCanOnlyResumeAnUnfinishedMerge() {
        val request = AiChatMessageEntity(role = ChatRole.USER, content = "将测试分期二期和测试分期四期合并并保留到测试钱包")
        val reply = AiChatMessageEntity(role = ChatRole.ASSISTANT, content = "合并未执行，请提供要保留的目标账户")
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent(request.content, false))
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("将测试分期的账户都改为测试钱包", false))
        val resumed = AiLedgerHarnessBridge.resumeMerge("确认", listOf(request, reply))
        assertTrue(resumed?.contains("仅生成预览") == true)
        assertNull(AiLedgerHarnessBridge.resumeMerge("确认", listOf(request, reply.copy(content = "已合并"))))
        assertNull(AiLedgerHarnessBridge.resumeMerge("确认", listOf(request, reply.copy(sessionId = 7))))
        assertNull(AiLedgerHarnessBridge.resumeMerge("确认", emptyList()))
    }

    @Test fun spokenSnapshotAcceptsTodayAndDoesNotCreatePhantomAccounts() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("grant-balances", nowMillis))
        val input = "盘点一下我今天的资产，零钱有12.34元，出行卡有6元，其他都是0元。"
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent(input, false))
        val provider = AiProviderEntity(id = 99L, name = "test", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "test", modelId = "test", isActive = true)
        val out = AiLedgerHarnessBridge.handleWithPort(input, portFor(gateway), categories, nowMillis, zone.id, 77L,
            provider, true, llmCaller = { _, _, _, _ ->
                com.tuanji.bookkeeping.ai.LlmCallResult(true,
                    """{"type":"tool_call","tool":"MANAGE_ASSET","args":{"action":"CREATE_SNAPSHOT","startDateIso":"今天","snapshotEntries":{"零钱":1234,"出行卡":600,"其余账户":0},"totalCents":null}}""")
            })
        val draft = requireNotNull(AiDraftPayloadCodec.decode(out.message.payloadJson)) { out.message.content }.snapshots.single()
        assertEquals(mapOf("零钱" to 1234L, "出行卡" to 600L), draft.entries)
        assertNull(draft.periodId)
    }

    @Test fun freeFormAssetToolCreatesReviewablePeriodsAndRejectsInvalidTotals() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("assets", nowMillis))
        val capabilities = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gateway)
        gateway.customCapabilityPort = capabilities
        val provider = AiProviderEntity(name = "test", category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "https://example.invalid/v1", apiKey = "fake",
            modelId = "fake", isActive = true, isEnabled = true)
        val input = "帮忙做个资产盘点，十一月二十日微信还有十元，十二月一号和上次一样"
        assertEquals(PreTurnDecision.Harness, TurnPlanner.planPreTurn(input, false, false))
        suspend fun ask(total: Int) = AiLedgerHarnessBridge.handleWithPort(
            input, portFor(gateway), categories, nowMillis, zone.id, 99L, provider, true,
            llmCaller = { _, prompt, _, _ ->
                assertTrue("periods" in prompt)
                com.tuanji.bookkeeping.ai.LlmCallResult(true,
                    """{"type":"tool_call","tool":"MANAGE_ASSET","operationId":"op_periods","args":{"action":"CREATE_SNAPSHOT","periods":[{"startDateIso":"2026-11-20","snapshotEntries":{"微信":1000}},{"startDateIso":"2026-12-01","snapshotEntries":{"微信":"沿用"},"totalCents":$total}]}}""")
            })
        assertFalse(TurnPlanner.canReviewSnapshotLocally(input))
        val draft = ask(1000).message
        val rows = requireNotNull(AiDraftPayloadCodec.decode(draft.payloadJson)) { draft.content }.snapshots
        assertEquals(listOf(1000L, 1000L), rows.map { it.entries["微信"] })
        assertTrue("请核对" in ask(2000).message.content)
        assertTrue(capabilities.snapshots.isEmpty())
    }

    @Test
    fun decodeToolCommandRespectsPassedZoneIdAndFallsBackGracefully() {
        val args = buildJsonObject {
            put("startDate", "2026-12-29")
            put("endDate", "2026-12-29")
        }
        val shanghaiCmd = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "QUERY_LEDGER",
            operationId = "op_tz_sh",
            args = args,
            zoneId = "Asia/Shanghai"
        ) as QueryLedgerCommand
        val utcCmd = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "QUERY_LEDGER",
            operationId = "op_tz_utc",
            args = args,
            zoneId = "UTC"
        ) as QueryLedgerCommand

        val expectedShanghaiStart = LocalDate.of(2026, 12, 29).atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
        val expectedUtcStart = LocalDate.of(2026, 12, 29).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        assertEquals(expectedShanghaiStart, shanghaiCmd.filter.startMillis)
        assertEquals(expectedUtcStart, utcCmd.filter.startMillis)
        assertEquals(8 * 3_600_000L, utcCmd.filter.startMillis!! - shanghaiCmd.filter.startMillis!!)

        // 非法 zoneId 容错回退系统默认时区而不崩溃
        val fallbackCmd = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "QUERY_LEDGER",
            operationId = "op_tz_bad",
            args = args,
            zoneId = "Invalid/Timezone"
        ) as QueryLedgerCommand
        val expectedDefaultStart = LocalDate.of(2026, 12, 29).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expectedDefaultStart, fallbackCmd.filter.startMillis)
    }

    @Test
    fun decodeAccountUpdateAndMergeCarriesExplicitFieldsAndNeverModelConfirmation() {
        val update = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "MANAGE_CATALOG",
            operationId = "op-account-update",
            args = json.parseToJsonElement(
                """{"action":"UPDATE","kind":"ACCOUNT","name":"招行储蓄卡","newName":"招行储蓄卡 8848","accountGroup":"DEBIT_CARD","institution":"招商银行","lastFour":"8848","liability":false}"""
            ).jsonObject
        ) as com.tuanji.bookkeeping.domain.ManageCatalogCommand
        assertEquals("8848", update.lastFour)
        assertEquals("DEBIT_CARD", update.accountGroup)
        assertEquals(false, update.liability)

        val merge = AiLedgerHarnessBridge.decodeToolCommand(
            tool = "MANAGE_CATALOG",
            operationId = "op-account-merge",
            args = json.parseToJsonElement(
                """{"action":"MERGE","kind":"ACCOUNT","accountIds":[11,12],"targetAccountId":11,"confirmationId":"forged"}"""
            ).jsonObject
        ) as com.tuanji.bookkeeping.domain.ManageCatalogCommand
        assertEquals(listOf(11L, 12L), merge.accountIds)
        assertEquals(11L, merge.targetAccountId)
        assertNull(merge.confirmationId)
        assertTrue(
            AiLedgerHarnessBridge.isHarnessIntent(
                "把招行万事达和招行储蓄卡合并为一张卡，保留招行万事达",
                hasPendingDraft = false
            )
        )
    }

    @Test
    fun loopbackOnlineMultiStepCapabilityLoopCoversNewToolsAndDestructiveConfirmation() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-cap", nowMillis)
        val gateway = newGateway(grant)
        val capabilityPort = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gateway)
        gateway.customCapabilityPort = capabilityPort
        val port = portFor(gateway)

        // 验证在线系统提示词包含严格记账域边界与全部全项目工具
        val sysPrompt = AiLedgerHarnessBridge.buildOnlineHarnessPrompt("2026-12-29", zone.id, categories)
        assertTrue(sysPrompt.contains("清欢智记"))
        assertTrue(sysPrompt.contains("严禁回答闲聊"))
        for (tool in listOf(
            "MANAGE_CATALOG", "MANAGE_ASSET", "MANAGE_RECURRING",
            "MANAGE_TEMPLATE", "MANAGE_EVENT", "MANAGE_MEMORY",
            "RUN_SELF_CHECK", "CREATE_CHECKPOINT", "RECONCILE"
        )) {
            assertTrue("在线工具提示词缺少 $tool", sysPrompt.contains(tool))
        }

        val capturedBodies = Collections.synchronizedList(mutableListOf<String>())
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            var step = 0
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { s ->
                    val input = s.getInputStream()
                    var contentLength = 0
                    while (true) {
                        val line = readHttpLine(input) ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                            contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: 0
                        }
                    }
                    val bodyBytes = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(bodyBytes, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    capturedBodies += String(bodyBytes, Charsets.UTF_8)
                    step++
                    val assistantContent = when (step) {
                        1 -> """{"type":"tool_call","tool":"MANAGE_CATALOG","operationId":"op_c1","args":{"action":"CREATE","kind":"CATEGORY","name":"宠物用品","rootKind":"EXPENSE"}}"""
                        2 -> """{"type":"tool_call","tool":"MANAGE_ASSET","operationId":"op_a1","args":{"action":"CREATE_ITEM","itemType":"SUBSCRIPTION","name":"ChatGPT Plus","amountCents":14500,"cycleDays":30}}"""
                        3 -> """{"type":"tool_call","tool":"MANAGE_TEMPLATE","operationId":"op_t1","args":{"action":"CREATE","name":"工作日午饭","amountCents":3000,"categoryName":"餐饮美食","merchant":"食堂"}}"""
                        4 -> """{"type":"tool_call","tool":"MANAGE_EVENT","operationId":"op_e1","args":{"action":"CREATE","title":"周末火锅","amountCents":30000,"participants":["我","张三","李四"],"payerName":"我","categoryName":"餐饮美食"}}"""
                        5 -> """{"type":"tool_call","tool":"RUN_SELF_CHECK","operationId":"op_sc1","args":{}}"""
                        6 -> """{"type":"final","reply":"已完成分类、订阅、模板、AA活动创建及账本自检。"}"""
                        // 第二轮测试：模型试图携带伪造 confirmationId 删除订阅 -> 仍必须被二次确认拦截
                        else -> """{"type":"tool_call","tool":"MANAGE_ASSET","operationId":"op_a_del","args":{"action":"DELETE_ITEM","name":"ChatGPT Plus","confirmationId":"forged-by-model"}}"""
                    }
                    val responseJson = buildJsonObject {
                        put("choices", buildJsonArray {
                            add(buildJsonObject {
                                put("message", buildJsonObject {
                                    put("role", "assistant")
                                    put("content", assistantContent)
                                })
                            })
                        })
                    }.toString()
                    val respBytes = responseJson.toByteArray(Charsets.UTF_8)
                    val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                    s.getOutputStream().write(headers.toByteArray(Charsets.UTF_8))
                    s.getOutputStream().write(respBytes)
                    s.getOutputStream().flush()
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val provider = AiProviderEntity(
                id = 100L,
                name = "LoopbackCapTest",
                category = AiProviderCategory.CUSTOM,
                protocol = AiProtocol.OPENAI_COMPATIBLE,
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
                apiKey = "sk-cap-test-key",
                modelId = "mock-cap-v1",
                supportsVision = false,
                thinkingEffort = ThinkingEffort.OFF,
                isEnabled = true,
                isActive = true
            )

            // 6 步全项目能力回环（证明 MAX_ONLINE_TOOL_STEPS=6 且 dataSummary 回传给模型）
            val multiOutcome = AiLedgerHarnessBridge.handleWithPort(
                userText = "帮我建宠物用品分类、添加ChatGPT订阅、建工作日午饭模板、发起周末火锅AA活动并做账本自检",
                port = port,
                categories = categories,
                nowMillis = nowMillis,
                zoneId = zone.id,
                chatSessionId = 6L,
                onlineProvider = provider,
                allowNetwork = true,
                llmCaller = { p, sys, usr, hist ->
                    LlmHttpClient.chatCompletion(p, sys, usr, history = hist, allowLocalCleartext = true)
                }
            )
            assertEquals(6, capturedBodies.size)
            assertTrue("第 6 步输入应包含 RUN_SELF_CHECK 的 dataSummary", capturedBodies[5].contains("dataSummary"))
            assertTrue("第 6 步输入应包含自检计数", capturedBodies[5].contains("检查总数"))
            assertTrue(multiOutcome.message.content.contains("待确认"))
            assertTrue(capabilityPort.items.isEmpty() && capabilityPort.templates.isEmpty() && capabilityPort.events.isEmpty())
            val plan = checkNotNull(multiOutcome.pendingConfirmation)
            assertEquals(4, plan.plan.size)
            AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, plan)
            assertTrue(gateway.categories.any { it.name == "宠物用品" })
            assertEquals(1, capabilityPort.items.size)
            assertEquals(1, capabilityPort.templates.size)
            assertEquals(1, capabilityPort.events.size)

            // 破坏性确认拦截：在线模型伪造 confirmationId 无法绕过原生弹窗
            val deleteOutcome = AiLedgerHarnessBridge.handleWithPort(
                userText = "删除订阅 ChatGPT Plus",
                port = port,
                categories = categories,
                nowMillis = nowMillis,
                zoneId = zone.id,
                chatSessionId = 6L,
                onlineProvider = provider,
                allowNetwork = true,
                llmCaller = { p, sys, usr, hist ->
                    LlmHttpClient.chatCompletion(p, sys, usr, history = hist, allowLocalCleartext = true)
                }
            )
            val pending = deleteOutcome.pendingConfirmation
            assertNotNull("删除订阅必须触发原生二次确认", pending)
            assertEquals(1, capabilityPort.items.size)

            // 原生确认后执行删除
            val confirmedMsg = AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, pending!!)
            val receipt = AiMessageCodec.decodeTextMeta(confirmedMsg.payloadJson)?.harnessReceipt
            assertEquals("SUCCEEDED", receipt?.status)
            assertTrue(capabilityPort.items.isEmpty())
        } finally {
            runCatching { server.close() }
            runCatching { serverThread.interrupt() }
        }
    }

    @Test
    fun offlineDeterministicCapabilitiesWorkWithoutOnlineProvider() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-offline-cap", nowMillis)
        val gateway = newGateway(grant)
        val capabilityPort = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gateway)
        gateway.customCapabilityPort = capabilityPort
        val port = portFor(gateway)

        val selfCheck = AiLedgerHarnessBridge.handleWithPort(
            userText = "账本自检",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 7L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertTrue(selfCheck.message.content.contains("账本自检通过"))
        assertTrue(selfCheck.message.content.contains("检查总数"))

        val checkpoint = AiLedgerHarnessBridge.handleWithPort(
            userText = "创建安全快照 整理前备份",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 7L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertTrue(checkpoint.message.content.contains("整理前备份"))
        assertEquals(1, capabilityPort.checkpoints.size)

        val catList = AiLedgerHarnessBridge.handleWithPort(
            userText = "查看分类",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 7L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertTrue(catList.message.content.contains("餐饮美食"))
    }

    @Test
    fun deleteAndRestoreRoutingRespectsMemoryAndPendingDraftBoundaries() {
        // 单笔/批量删除与恢复账单必须命中 Harness 路由
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("把今天1.23元那笔测试咖啡删掉", hasPendingDraft = false))
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("删掉刚才那笔咖啡", hasPendingDraft = false))
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("删除今天那笔1.23元的支出", hasPendingDraft = false))
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("把测试咖啡移入回收站", hasPendingDraft = false))
        assertTrue(AiLedgerHarnessBridge.isHarnessIntent("恢复刚才删掉的账单", hasPendingDraft = false))
        // 不可抢走记忆指令或正在追问补全的待定草稿
        assertFalse(AiLedgerHarnessBridge.isHarnessIntent("删除老王家的别名", hasPendingDraft = false))
        assertFalse(AiLedgerHarnessBridge.isHarnessIntent("删掉瑞幸的分类习惯", hasPendingDraft = false))
        assertFalse(AiLedgerHarnessBridge.isHarnessIntent("把刚才那笔删掉", hasPendingDraft = true))
        // 记账记忆仍落在 PreTurnDecision.Memory
        assertTrue(TurnPlanner.planPreTurn("删除老王家的别名", hasImage = false, hasPendingDraft = false) is PreTurnDecision.Memory)
        assertEquals(PreTurnDecision.Harness, TurnPlanner.planPreTurn("把今天1.23元那笔测试咖啡删掉", hasImage = false, hasPendingDraft = false))
    }

    @Test
    fun offlineDeleteSoftDeletesSingleMatchClarifiesAmbiguousAndUndoesCleanly() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-offline-delete", nowMillis)
        val gateway = newGateway(grant)
        val coffee = gateway.seedTransaction("coffee-1", 123, catDrink.id, "测试咖啡", dateMillis(LocalDate.of(2026, 12, 29)))
        val taxi1 = gateway.seedTransaction("taxi-d1", 2100, catTransport.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 23)))
        val taxi2 = gateway.seedTransaction("taxi-d2", 2600, catTransport.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 25)))
        val port = portFor(gateway)

        // 1) 多笔模糊删除不误删，先列候选澄清
        val ambiguous = AiLedgerHarnessBridge.handleWithPort(
            userText = "把上周滴滴打车删掉",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 8L,
            onlineProvider = null,
            allowNetwork = false
        )
        val ambReceipt = AiMessageCodec.decodeTextMeta(ambiguous.message.payloadJson)?.harnessReceipt
        assertEquals("AMBIGUOUS", ambReceipt?.status)
        assertNull(gateway.transactions[taxi1.id]?.deletedAtMillis)
        assertNull(gateway.transactions[taxi2.id]?.deletedAtMillis)

        // 2) 单笔精准删除：仅移入 30 天回收站并签发撤销令牌
        val deleted = AiLedgerHarnessBridge.handleWithPort(
            userText = "把今天1.23元那笔测试咖啡删掉",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 8L,
            onlineProvider = null,
            allowNetwork = false
        )
        val delReceipt = AiMessageCodec.decodeTextMeta(deleted.message.payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", delReceipt?.status)
        assertNotNull("删除后必须返回撤销令牌", delReceipt?.undoToken)
        assertNotNull("测试咖啡应进入回收站", gateway.transactions[coffee.id]?.deletedAtMillis)
        assertNull("无关账单不能被误删", gateway.transactions[taxi1.id]?.deletedAtMillis)
        assertNull("无关账单不能被误删", gateway.transactions[taxi2.id]?.deletedAtMillis)

        // 3) 点击撤销从回收站恢复
        val undoResult = AiLedgerHarnessBridge.executeUndoWithPort(
            port = port,
            chatSessionId = 8L,
            undoToken = delReceipt!!.undoToken!!,
            skipConflicts = false
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, undoResult.status)
        assertNull("撤销后账单应恢复生效", gateway.transactions[coffee.id]?.deletedAtMillis)

        // 4) 明确范围“全部”允许批量软删
        val bulkDeleted = AiLedgerHarnessBridge.handleWithPort(
            userText = "把上周全部滴滴打车移入回收站",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 8L,
            onlineProvider = null,
            allowNetwork = false
        )
        assertNull(gateway.transactions[taxi1.id]?.deletedAtMillis)
        val bulkReceipt = AiMessageCodec.decodeTextMeta(AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, checkNotNull(bulkDeleted.pendingConfirmation)).payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", bulkReceipt?.status)
        assertNotNull(gateway.transactions[taxi1.id]?.deletedAtMillis)
        assertNotNull(gateway.transactions[taxi2.id]?.deletedAtMillis)
        assertNull(gateway.transactions[coffee.id]?.deletedAtMillis)
    }

    @Test
    fun onlineLoopDeletesMatchedTransactionAndCanRestoreFromTrash() = runBlocking {
        val grant = LedgerAuthorizationGrant("grant-online-delete", nowMillis)
        val gateway = newGateway(grant)
        val coffee = gateway.seedTransaction("coffee-online-1", 123, catDrink.id, "测试咖啡", dateMillis(LocalDate.of(2026, 12, 29)))
        val keepTx = gateway.seedTransaction("lunch-keep-1", 2800, catDining.id, "沙县小吃", dateMillis(LocalDate.of(2026, 12, 29)))
        val port = portFor(gateway)
        val provider = AiProviderEntity(
            id = 88L,
            name = "LoopbackDelete",
            category = AiProviderCategory.CUSTOM,
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "http://127.0.0.1:1/v1",
            apiKey = "sk-test-delete-only",
            modelId = "mock",
            thinkingEffort = ThinkingEffort.OFF,
            isActive = true,
            isEnabled = true
        )

        var step = 0
        var capturedRowDigest = ""
        val deleteOutcome = AiLedgerHarnessBridge.handleWithPort(
            userText = "把今天1.23元那笔测试咖啡删掉",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 9L,
            onlineProvider = provider,
            allowNetwork = true,
            llmCaller = { _, _, usr, _ ->
                step++
                val text = when (step) {
                    1 -> """{"type":"tool_call","tool":"QUERY_LEDGER","operationId":"op_q_del_1","args":{"startDate":"2026-12-29","endDate":"2026-12-29","keyword":"测试咖啡","mode":"CANDIDATE_ROWS"}}"""
                    2 -> {
                        val m = Regex(""""rowDigest":"([^"]+)"""").find(usr)
                        capturedRowDigest = m?.groupValues?.get(1).orEmpty()
                        assertTrue("回执中应包含 rowDigest", capturedRowDigest.isNotBlank())
                        """{"type":"tool_call","tool":"DELETE_TO_TRASH","operationId":"op_do_del_1","args":{"targets":[{"stableId":"${coffee.stableId}","expectedRowDigest":"$capturedRowDigest"}]}}"""
                    }
                    else -> """{"type":"final","reply":"已把今天 1.23 元的测试咖啡移入 30 天回收站。"}"""
                }
                com.tuanji.bookkeeping.ai.LlmCallResult(success = true, text = text)
            }
        )
        assertEquals(2, step)
        assertNotNull(gateway.transactions[coffee.id]?.deletedAtMillis)
        assertNull(gateway.transactions[keepTx.id]?.deletedAtMillis)
        assertTrue(deleteOutcome.message.content.contains("回收站"))

        var restoreStep = 0
        val restoreOutcome = AiLedgerHarnessBridge.handleWithPort(
            userText = "恢复刚才删掉的测试咖啡账单",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 9L,
            onlineProvider = provider,
            allowNetwork = true,
            llmCaller = { _, _, _, _ ->
                restoreStep++
                val text = when (restoreStep) {
                    1 -> """{"type":"tool_call","tool":"RESTORE_TRANSACTION","operationId":"op_res_1","args":{"stableIds":["${coffee.stableId}"]}}"""
                    else -> """{"type":"final","reply":"已从回收站恢复测试咖啡账单。"}"""
                }
                com.tuanji.bookkeeping.ai.LlmCallResult(success = true, text = text)
            }
        )
        assertEquals(1, restoreStep)
        assertNull(gateway.transactions[coffee.id]?.deletedAtMillis)
        assertTrue(restoreOutcome.message.content.contains("恢复"))
    }

    @Test
    fun answeredWithoutToolsBroadReviewReturnsModelReplyWithSingleHttpCall() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("grant-broad-review", nowMillis))
        gateway.seedTransaction("rev-1", 3200, catDining.id, "星巴克", dateMillis(LocalDate.of(2026, 12, 20)))
        val port = portFor(gateway)
        val httpCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { s ->
                    val input = s.getInputStream()
                    var contentLength = 0
                    while (true) {
                        val line = readHttpLine(input) ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    val body = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(body, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    httpCalls.incrementAndGet()
                    val chunk = kotlinx.serialization.json.JsonPrimitive("""{"type":"final","reply":"本月正常"}""")
                    val sse = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":$chunk}}]}\n\n" +
                        "data: [DONE]\n\n"
                    s.getOutputStream().write(sse.toByteArray(Charsets.UTF_8))
                    s.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val provider = AiProviderEntity(
                id = 101L,
                name = "LoopbackReview",
                category = AiProviderCategory.CUSTOM,
                protocol = AiProtocol.OPENAI_COMPATIBLE,
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
                apiKey = "sk-loopback-review",
                modelId = "mock-review",
                isActive = true
            )
            val prompt = "帮我复盘本月收支"
            val local = com.tuanji.bookkeeping.ai.LocalConversation.handle(
                text = prompt,
                categories = categories,
                ledgers = listOf(defaultLedger),
                people = emptyList(),
                platforms = emptyList(),
                accounts = emptyList(),
                today = "2026-12-29",
                referenceTimeMillis = nowMillis,
                zoneId = zone.id
            )
            val query = local.query ?: com.tuanji.bookkeeping.engine.bookkeeping.DialogueEngine.resolveQuery(
                input = com.tuanji.bookkeeping.engine.bookkeeping.DialogueInput(
                    text = prompt,
                    referenceDate = LocalDate.of(2026, 12, 29),
                    referenceTimeMillis = nowMillis,
                    zoneId = zone.id
                ),
                catalog = com.tuanji.bookkeeping.ai.LocalConversation.buildCatalog(
                    categories, listOf(defaultLedger), emptyList(), emptyList(), emptyList()
                )
            ).query!!

            val harnessReply = AiLedgerHarnessBridge.handleOnlineQueryWithPortOrNull(
                userText = prompt,
                port = port,
                categories = categories,
                nowMillis = nowMillis,
                zoneId = zone.id,
                chatSessionId = 21L,
                onlineProvider = provider,
                allowNetwork = true,
                llmCaller = { p, sys, usr, hist ->
                    LlmHttpClient.chatCompletionStreaming(
                        provider = p,
                        systemPrompt = sys,
                        userText = usr,
                        history = hist,
                        allowLocalCleartext = true
                    ) {}
                }
            )
            assertNotNull(harnessReply)
            assertTrue(harnessReply!!.answeredWithoutTools)

            var fallbackCalled = false
            val turn = com.tuanji.bookkeeping.ai.AiBookkeepingAgent.resolveOnlineQueryTurn(
                userText = prompt,
                query = query,
                conversationState = local.outcome.state,
                harnessReply = harnessReply,
                hasOnlineProvider = true,
                defaultLocalOnly = false
            ) { _, _ ->
                fallbackCalled = true
                error("泛化复盘已有模型回复时不应再降级或发二次请求")
            }

            assertEquals("仅应发起 1 次在线 HTTP 请求", 1, httpCalls.get())
            assertFalse(fallbackCalled)
            assertEquals("本月正常", turn.message.content)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun answeredWithoutToolsFocusedQueryFallsBackLocallyWithSingleHttpCall() = runBlocking {
        val gateway = newGateway(LedgerAuthorizationGrant("grant-focused-fallback", nowMillis))
        val autoDlTx = gateway.seedTransaction(
            "autodl-1",
            10_000,
            catDining.id,
            "中科视拓",
            dateMillis(LocalDate.of(2026, 4, 1)),
            note = "AutoDL服务器租赁"
        )
        val port = portFor(gateway)
        val httpCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { s ->
                    val input = s.getInputStream()
                    var contentLength = 0
                    while (true) {
                        val line = readHttpLine(input) ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    val body = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(body, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    httpCalls.incrementAndGet()
                    val chunk = kotlinx.serialization.json.JsonPrimitive("""{"type":"final","reply":"请到账本中查看历史支出"}""")
                    val sse = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":$chunk}}]}\n\n" +
                        "data: [DONE]\n\n"
                    s.getOutputStream().write(sse.toByteArray(Charsets.UTF_8))
                    s.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val provider = AiProviderEntity(
                id = 102L,
                name = "LoopbackFocused",
                category = AiProviderCategory.CUSTOM,
                protocol = AiProtocol.OPENAI_COMPATIBLE,
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
                apiKey = "sk-loopback-focused",
                modelId = "mock-focused",
                isActive = true
            )
            val prompt = "找一下 AutoDL 的历史订单"
            val local = com.tuanji.bookkeeping.ai.LocalConversation.handle(
                text = prompt,
                categories = categories,
                ledgers = listOf(defaultLedger),
                people = emptyList(),
                platforms = emptyList(),
                accounts = emptyList(),
                today = "2026-12-29",
                referenceTimeMillis = nowMillis,
                zoneId = zone.id
            )
            val query = local.query ?: com.tuanji.bookkeeping.engine.bookkeeping.DialogueEngine.resolveQuery(
                input = com.tuanji.bookkeeping.engine.bookkeeping.DialogueInput(
                    text = prompt,
                    referenceDate = LocalDate.of(2026, 12, 29),
                    referenceTimeMillis = nowMillis,
                    zoneId = zone.id
                ),
                catalog = com.tuanji.bookkeeping.ai.LocalConversation.buildCatalog(
                    categories, listOf(defaultLedger), emptyList(), emptyList(), emptyList()
                )
            ).query!!

            val harnessReply = AiLedgerHarnessBridge.handleOnlineQueryWithPortOrNull(
                userText = prompt,
                port = port,
                categories = categories,
                nowMillis = nowMillis,
                zoneId = zone.id,
                chatSessionId = 22L,
                onlineProvider = provider,
                allowNetwork = true,
                llmCaller = { p, sys, usr, hist ->
                    LlmHttpClient.chatCompletionStreaming(
                        provider = p,
                        systemPrompt = sys,
                        userText = usr,
                        history = hist,
                        allowLocalCleartext = true
                    ) {}
                }
            )
            assertNotNull(harnessReply)
            assertTrue(harnessReply!!.answeredWithoutTools)

            var fallbackCalled = false
            var fallbackUsedOnlineProvider = true
            var fallbackLocalOnly = false
            val turn = com.tuanji.bookkeeping.ai.AiBookkeepingAgent.resolveOnlineQueryTurn(
                userText = prompt,
                query = query,
                conversationState = local.outcome.state,
                harnessReply = harnessReply,
                hasOnlineProvider = true,
                defaultLocalOnly = false
            ) { useOnlineProvider, localOnly ->
                fallbackCalled = true
                fallbackUsedOnlineProvider = useOnlineProvider
                fallbackLocalOnly = localOnly
                val lookup = com.tuanji.bookkeeping.ai.BillLookup.create(query, categories, nowMillis)
                val report = lookup.report(query.title, listOf(autoDlTx), null)
                AiChatMessageEntity(
                    role = ChatRole.ASSISTANT,
                    content = "已按记录查询",
                    payloadType = ChatPayloadType.ANALYSIS_REPORT,
                    payloadJson = com.tuanji.bookkeeping.domain.chatPayloadJson.encodeToString(
                        com.tuanji.bookkeeping.ai.AiAnalysisPayload.serializer(),
                        report
                    )
                )
            }

            assertEquals("聚焦查账降级时也仅应发起 1 次在线 HTTP 请求", 1, httpCalls.get())
            assertTrue("聚焦查账未调工具时必须降级为本机确定性查询", fallbackCalled)
            assertFalse("降级查询绝不能再次传入 onlineProvider", fallbackUsedOnlineProvider)
            assertTrue("降级查询必须强制 localOnly = true", fallbackLocalOnly)
            assertEquals(ChatPayloadType.ANALYSIS_REPORT, turn.message.payloadType)
            assertEquals("已按记录查询", turn.message.content)

            // 同时验证 needsClarification 分支在模型已返回有效文本时直接返回，不再二次请求
            val clarificationTurn = com.tuanji.bookkeeping.ai.AiBookkeepingAgent.resolveOnlineClarificationTurn(
                clarification = "请指定明确时间范围",
                pendingQuery = null,
                baseState = ConversationState(),
                harnessReply = harnessReply
            )
            assertEquals("请到账本中查看历史支出", clarificationTurn.message.content)
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    private fun readHttpLine(input: java.io.InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString("UTF-8")
    }
}

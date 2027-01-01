package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.ChatTurnRoute
import com.tuanji.bookkeeping.ai.HarnessExecutionPort
import com.tuanji.bookkeeping.ai.LlmCallResult
import com.tuanji.bookkeeping.ai.PreTurnDecision
import com.tuanji.bookkeeping.ai.RefundCandidate
import com.tuanji.bookkeeping.ai.RefundFlow
import com.tuanji.bookkeeping.ai.RefundMatchOutcome
import com.tuanji.bookkeeping.ai.TurnPlanner
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.LocalLedgerHarnessExecutor
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerQueryFilter
import com.tuanji.bookkeeping.domain.LedgerQueryMode
import com.tuanji.bookkeeping.domain.LedgerQueryPayload
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolResult
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.QueryLedgerCommand
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * 全链路端到端回归测试（覆盖真实入口 TurnPlanner + 脏账本夹具 + UI 候选回调 + 多轮连续上下文）：
 * 防止评测绕过入口或仅使用干净单轮数据，漏掉路由截胡、单字商户污染、选单拒答与退款断链问题。
 */
class AiFullPipelineMultiTurnTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2027, 1, 2)
    private val nowMillis = today.atTime(1, 0).atZone(zone).toInstant().toEpochMilli()

    private val catSoftware = CategoryEntity(1L, RootType.EXPENSE, null, "软件服务", "laptop", 0xFF7E57C2)
    private val catDining = CategoryEntity(2L, RootType.EXPENSE, null, "餐饮美食", "food", 0xFFFF8A65)
    private val catUnknown = CategoryEntity(3L, RootType.EXPENSE, null, "其他支出", "other", 0xFF90A4AE)
    private val categories = listOf(catSoftware, catDining, catUnknown)

    private val defaultLedger = LedgerEntity(1L, "日常账本", "book", 0xFF4F8A7B, isDefault = true)
    private val ledgers = listOf(defaultLedger)

    private val acctWechat = PaymentAccountEntity(
        id = 1L, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信",
        iconKey = "wechat", colorHex = 0xFF07C160, isLiability = false
    )
    private val accounts = listOf(acctWechat)

    private val fakeProvider = AiProviderEntity(
        id = 99L,
        name = "TestOnline",
        protocol = AiProtocol.OPENAI_COMPATIBLE,
        category = AiProviderCategory.CUSTOM,
        baseUrl = "http://127.0.0.1:18080/v1",
        apiKey = "test",
        modelId = "test-model",
        isActive = true
    )

    private fun dateMillis(iso: String): Long =
        LocalDate.parse(iso).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    /** 构造脱敏脏账本：含单字/符号商户、长备注、历史净额注记、多笔小额支出。 */
    private fun dirtyGateway(): LedgerHarnessExecutorTest.FakeHarnessGateway {
        val grant = LedgerAuthorizationGrant("grant-dirty-e2e", nowMillis)
        val gw = LedgerHarnessExecutorTest.FakeHarnessGateway(
            categories = categories.toMutableList(),
            ledgers = ledgers.toMutableList(),
            activeGrant = grant
        )
        gw.seedTransaction(
            stableId = "tx-autodl-100",
            amountCents = 10_000L,
            categoryId = catSoftware.id,
            merchant = "算力云服务商A",
            occurredAtMillis = dateMillis("2026-04-01"),
            note = "AutoDL服务器租赁；autodl预充值",
            paymentAccountId = acctWechat.id
        )
        gw.seedTransaction(
            stableId = "tx-dirty-single-a",
            amountCents = 2_000L,
            categoryId = catUnknown.id,
            merchant = "A",
            occurredAtMillis = dateMillis("2021-09-13"),
            note = "收款方备注:二维码收款",
            paymentAccountId = acctWechat.id
        )
        gw.seedTransaction(
            stableId = "tx-dirty-symbol-o",
            amountCents = 131L,
            categoryId = catUnknown.id,
            merchant = "º",
            occurredAtMillis = dateMillis("2020-01-24"),
            note = "原始类型=微信红包",
            paymentAccountId = acctWechat.id
        )
        gw.seedTransaction(
            stableId = "tx-dirty-slash",
            amountCents = 800L,
            categoryId = catUnknown.id,
            merchant = "/",
            occurredAtMillis = dateMillis("2023-02-19"),
            note = "原始类型=商户消费",
            paymentAccountId = acctWechat.id
        )
        gw.seedTransaction(
            stableId = "tx-starbucks",
            amountCents = 3_200L,
            categoryId = catDining.id,
            merchant = "星巴克",
            occurredAtMillis = dateMillis("2026-12-10"),
            note = "拿铁",
            paymentAccountId = acctWechat.id
        )
        return gw
    }

    private fun portFor(gw: LedgerHarnessExecutorTest.FakeHarnessGateway): HarnessExecutionPort {
        val executor = LocalLedgerHarnessExecutor(gateway = gw, clock = { nowMillis }, zoneId = { zone })
        return object : HarnessExecutionPort {
            override fun getLocalGrant(): LedgerAuthorizationGrant? = gw.activeGrant
            override suspend fun execute(session: LedgerHarnessSession, command: LedgerToolCommand): LedgerToolResult =
                executor.execute(session, command)
            override suspend fun executePlan(session: LedgerHarnessSession, commands: List<LedgerToolCommand>) =
                commands.map { executor.execute(session, it) }
        }
    }

    @Test
    fun dirtyLedgerSearch_doesNotPolluteWithSingleCharOrSymbolMerchants() = runBlocking {
        val gw = dirtyGateway()
        val port = portFor(gw)
        val session = LedgerHarnessSession("s-dirty", gw.activeGrant!!)

        val autoDl = port.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-autodl",
                filter = LedgerQueryFilter(merchantKeyword = "AutoDL"),
                mode = LedgerQueryMode.CANDIDATE_ROWS,
                sampleLimit = 20
            )
        )
        assertEquals(LedgerToolStatus.SUCCEEDED, autoDl.status)
        val rows = (autoDl.queryPayload as LedgerQueryPayload.Candidates).rows
        assertEquals(listOf("tx-autodl-100"), rows.map { it.stableId })

        // 合法的中文商户反向包含（查“星巴克咖啡”命中“星巴克”）仍然有效
        val sbux = port.execute(
            session,
            QueryLedgerCommand(
                operationId = "op-q-sbux",
                filter = LedgerQueryFilter(merchantKeyword = "星巴克咖啡"),
                mode = LedgerQueryMode.CANDIDATE_ROWS,
                sampleLimit = 20
            )
        )
        assertEquals(listOf("tx-starbucks"), (sbux.queryPayload as LedgerQueryPayload.Candidates).rows.map { it.stableId })
    }

    @Test
    fun candidateSelectionCallback_routesToHarnessAndContinuesWithHistory() = runBlocking {
        val gw = dirtyGateway()
        val port = portFor(gw)
        val callbackText = "选择账单 tx-autodl-100（2026-04-01 算力云服务商A ¥100），请继续执行刚才的操作。"

        // 真实入口路由校验：不能再落进写作模型被判“不是新增记账”
        assertEquals(PreTurnDecision.Harness, TurnPlanner.planPreTurn(callbackText, hasImage = false, hasPendingDraft = false))
        assertEquals(
            ChatTurnRoute.HARNESS_ONLINE,
            TurnPlanner.previewLocalTurnRoute(
                userText = callbackText,
                state = ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = accounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
        )

        var step = 0
        val outcome = AiLedgerHarnessBridge.handleWithPort(
            userText = callbackText,
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 201L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, _, _ ->
                step++
                val text = if (step == 1) {
                    """{"type":"tool_call","tool":"GET_TRANSACTION","args":{"stableId":"tx-autodl-100"}}"""
                } else {
                    """{"type":"final","reply":"已选中 2026-04-01 算力云服务商A ¥100，请告诉我你想登记退款、改备注还是删除这笔账单？"}"""
                }
                LlmCallResult(true, text, usage = AiUsageMetrics(promptTokens = 100, completionTokens = 40, totalTokens = 140, usageReported = true))
            }
        )
        assertEquals(2, step)
        assertTrue(outcome.message.content.contains("算力云服务商A"))
        assertFalse(outcome.message.content.contains("不是新增记账"))
    }

    @Test
    fun multiTurnQuerySelectAndRefund_preservesContextAndBooksOffset() = runBlocking {
        val gw = dirtyGateway()
        val port = portFor(gw)
        val transcript = mutableListOf<AiChatMessageEntity>()

        // 第 1 轮：查 AutoDL 订单
        val q1 = "帮我查一下 AutoDL 的订单"
        transcript += AiChatMessageEntity(id = 1, sessionId = 300L, role = ChatRole.USER, content = q1, payloadType = ChatPayloadType.TEXT)
        var t1Step = 0
        val r1 = AiLedgerHarnessBridge.handleWithPort(
            userText = q1,
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 300L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, _, _ ->
                t1Step++
                val text = if (t1Step == 1) {
                    """{"type":"tool_call","tool":"QUERY_LEDGER","args":{"keyword":"AutoDL","mode":"CANDIDATE_ROWS","sampleLimit":20}}"""
                } else {
                    """{"type":"final","reply":"查到 1 笔 AutoDL 订单：2026-04-01 算力云服务商A ¥100（tx-autodl-100）。"}"""
                }
                LlmCallResult(true, text, usage = AiUsageMetrics(promptTokens = 120, completionTokens = 45, totalTokens = 165, usageReported = true))
            }
        )
        transcript += r1.message.copy(id = 2, sessionId = 300L)

        // 历史过滤必须保留在线只读查账的可见问答文本，供下一轮选单与追问承接
        val historyAfterTurn1 = AiChatHistoryFilter.buildOnlineHistory(transcript)
        assertEquals(2, historyAfterTurn1.size)
        assertEquals(q1, historyAfterTurn1[0].text)
        assertTrue(historyAfterTurn1[1].text.contains("tx-autodl-100"))

        // 第 2 轮：用户点击候选账单
        val q2 = "选择账单 tx-autodl-100（2026-04-01 算力云服务商A ¥100），请继续执行刚才的操作。"
        transcript += AiChatMessageEntity(id = 3, sessionId = 300L, role = ChatRole.USER, content = q2, payloadType = ChatPayloadType.TEXT)
        transcript += AiChatMessageEntity(
            id = 4, sessionId = 300L, role = ChatRole.ASSISTANT,
            content = "已选中 2026-04-01 算力云服务商A ¥100，请问要对这笔账单执行什么操作？",
            payloadType = ChatPayloadType.TEXT
        )

        // 第 3 轮：用户口语提出退款 54.53 元（依赖前文选中账单）
        val q3 = "这个有一个退款，退款 54.53 元 你帮我记录一下"
        assertEquals(
            ChatTurnRoute.HARNESS_ONLINE,
            TurnPlanner.previewLocalTurnRoute(
                userText = q3,
                state = ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = accounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
        )
        val historyForTurn3 = AiChatHistoryFilter.buildOnlineHistory(transcript)
        assertTrue(historyForTurn3.any { it.text.contains("tx-autodl-100") })

        var sawSelectedInHistory = false
        val r3 = AiLedgerHarnessBridge.handleWithPort(
            userText = q3,
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 300L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            recentHistory = historyForTurn3,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, _, hist ->
                sawSelectedInHistory = hist.any { it.text.contains("tx-autodl-100") }
                LlmCallResult(
                    true,
                    """{"type":"tool_call","tool":"CREATE_TRANSACTION","args":{"rootKind":"EXPENSE","amountCents":5453,"occurredDate":"2027-01-02","offsetTargetStableId":"tx-autodl-100","offsetKind":"REFUND"}}""",
                    usage = AiUsageMetrics(promptTokens = 150, completionTokens = 60, totalTokens = 210, usageReported = true)
                )
            }
        )
        assertTrue("第 3 轮模型必须能从历史看到已选中的账单", sawSelectedInHistory)
        val receipt3 = AiMessageCodec.decodeTextMeta(r3.message.payloadJson)?.harnessReceipt
        assertEquals("SUCCEEDED", receipt3?.status)
        assertNotNull(receipt3?.undoToken)

        val offsetRow = gw.transactions.values.firstOrNull { it.offsetTargetId != null }
        assertNotNull("应落库一笔退款冲减记录", offsetRow)
        assertEquals(5_453L, offsetRow!!.amountCents)
        assertEquals(RootType.EXPENSE, offsetRow.rootType)
    }

    @Test
    fun doubleAmountRefundPhrase_worksBothOnlineAndOffline() = runBlocking {
        val text = "AutoDL 微信 100 块那一笔，有一个 54.53 的退款"
        assertTrue(TurnPlanner.isRefundRequest(text))
        assertEquals(
            ChatTurnRoute.HARNESS_ONLINE,
            TurnPlanner.previewLocalTurnRoute(
                userText = text,
                state = ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = accounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
        )
        assertEquals(
            ChatTurnRoute.LOCAL_ONLY,
            TurnPlanner.previewLocalTurnRoute(
                userText = text,
                state = ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = accounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = false
            )
        )

        // 离线兜底：同时解析退款额 54.53 与原单参考额 100.00，并用 100.00 从多笔 AutoDL 中精准锁定原单
        val parsed = RefundFlow.parse(text, today, nowMillis, zone.id, listOf("微信零钱"))
        assertEquals(5_453L, parsed.amountCents)
        assertEquals(10_000L, parsed.originalAmountCents)
        assertEquals(listOf("autodl"), parsed.tokens)

        val pool = listOf(
            RefundCandidate(1L, "tx-a-100", "算力云服务商A", "AutoDL服务器租赁", 1L, 10_000L, dateMillis("2026-04-01"), 10_000L, 1L, null, null),
            RefundCandidate(2L, "tx-a-200", "算力云服务商A", "AutoDL预充值", 1L, 20_000L, dateMillis("2026-05-01"), 20_000L, 1L, null, null)
        )
        val matched = RefundFlow.match(parsed.amountCents!!, parsed.tokens, parsed.date, pool, zone, parsed.originalAmountCents)
        assertTrue(matched is RefundMatchOutcome.Ready)
        assertEquals("tx-a-100", (matched as RefundMatchOutcome.Ready).target.stableId)

        // 在线工具回路：requestsChange 允许双金额口语退款触发 CREATE_TRANSACTION
        val gw = dirtyGateway()
        val port = portFor(gw)
        var step = 0
        val out = AiLedgerHarnessBridge.handleWithPort(
            userText = text,
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 301L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, _, _ ->
                step++
                val payload = if (step == 1) {
                    """{"type":"tool_call","tool":"QUERY_LEDGER","args":{"keyword":"AutoDL","rootKind":"EXPENSE","mode":"CANDIDATE_ROWS"}}"""
                } else {
                    """{"type":"tool_call","tool":"CREATE_TRANSACTION","args":{"rootKind":"EXPENSE","amountCents":5453,"occurredDate":"2027-01-02","offsetTargetStableId":"tx-autodl-100","offsetKind":"REFUND"}}"""
                }
                LlmCallResult(true, payload, usage = AiUsageMetrics(promptTokens = 100, completionTokens = 50, totalTokens = 150, usageReported = true))
            }
        )
        assertEquals("SUCCEEDED", AiMessageCodec.decodeTextMeta(out.message.payloadJson)?.harnessReceipt?.status)
    }

    @Test
    fun offlineRefund_ignoresRecordStopWordAndPrioritizesEligibleCandidates() {
        val parsed = RefundFlow.parse("这个有一个退款，退款 54.53 元 你帮我记录一下", today, nowMillis, zone.id)
        assertEquals(5_453L, parsed.amountCents)
        assertTrue("不应把“记录”等动作词当作商户关键词: ${parsed.tokens}", parsed.tokens.isEmpty())

        val pool = listOf(
            RefundCandidate(1L, "tx-small-1", "测试商铺", "按净值记录", 1L, 579L, dateMillis("2026-09-05"), 579L, 1L, null, null),
            RefundCandidate(2L, "tx-small-2", "测试商铺", "按净值记录", 1L, 1_300L, dateMillis("2026-08-14"), 1_300L, 1L, null, null),
            RefundCandidate(3L, "tx-big-1", "测试商铺", "服务器租赁记录", 1L, 10_000L, dateMillis("2026-04-01"), 10_000L, 1L, null, null)
        )
        // 无关键词时按金额匹配，绝不乱返回备注含“记录”的 5.79 / 13.00
        assertEquals(RefundMatchOutcome.None, RefundFlow.match(5_453L, parsed.tokens, null, pool, zone))

        // 同商户多笔候选时，可冲减余额足够的排在最前
        val multi = RefundFlow.match(5_453L, listOf("测试商铺"), null, pool, zone) as RefundMatchOutcome.Multiple
        assertEquals("tx-big-1", multi.candidates.first().stableId)
    }

    @Test
    fun onlineAiFullAuthority_noLocalRegexHijackForStandardLedgerTasks() {
        val onlineMustHandle = listOf(
            "帮我查一下 AutoDL 的订单",
            "选择账单 tx-autodl-100（2026-04-01 算力云服务商A ¥100），请继续执行刚才的操作。",
            "这个有一个退款，退款 54.53 元 你帮我记录一下",
            "AutoDL 微信 100 块那一笔，有一个 54.53 的退款",
            "昨天公司报销差旅费 650 元到账",
            "把今年买的电脑备注改成公司报销",
            "删掉刚才那笔咖啡",
            "列出我的所有支付账户",
            "加个订阅叫云盘，每月15元"
        )
        for (prompt in onlineMustHandle) {
            val route = TurnPlanner.previewLocalTurnRoute(
                userText = prompt,
                state = ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = accounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
            assertNotEquals("在线模式开启时不应被前置本地规则截胡: $prompt", ChatTurnRoute.LOCAL_ONLY, route)
        }

        // 安全底线与纯本机个人记忆仍保持 LOCAL_ONLY
        val mustStayLocal = listOf(
            "帮我立刻转账给张三500元",
            "帮我覆盖恢复备份",
            "以后星巴克都记餐饮美食"
        )
        for (prompt in mustStayLocal) {
            val route = TurnPlanner.previewLocalTurnRoute(
                userText = prompt,
                state = ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = accounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
            assertEquals("安全越界与纯本机记忆必须保持 LOCAL_ONLY: $prompt", ChatTurnRoute.LOCAL_ONLY, route)
        }
    }
}

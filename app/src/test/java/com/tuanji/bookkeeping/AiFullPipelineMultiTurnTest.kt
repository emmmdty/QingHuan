package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.ai.AiHarnessReceiptMeta
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.ai.ChatTurnRoute
import com.tuanji.bookkeeping.ai.HarnessExecutionPort
import com.tuanji.bookkeeping.ai.LlmCallResult
import com.tuanji.bookkeeping.ai.LlmHistoryTurn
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
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueDraft
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun insightRequestsAndUpdateDraftAndPendingQuery_followOnlineAuthorityWhenEnabled() {
        val insightPrompts = listOf(
            "这个月比上个月多花在哪？",
            "哪些订阅很久没用了"
        )
        for (prompt in insightPrompts) {
            assertEquals(
                "在线模式开启时洞察问答应进入 HARNESS_ONLINE: $prompt",
                ChatTurnRoute.HARNESS_ONLINE,
                TurnPlanner.previewLocalTurnRoute(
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
            )
            assertEquals(
                "离线模式时洞察问答应落 LOCAL_ONLY 兜底: $prompt",
                ChatTurnRoute.LOCAL_ONLY,
                TurnPlanner.previewLocalTurnRoute(
                    userText = prompt,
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
        }

        // 无本地待补草稿上下文时（pendingDraft == null），即使存在未入账 activeDraft 也不静默截断为 LOCAL_ONLY
        val activeOnlyState = ConversationState(
            activeDraft = DialogueDraft(draftId = "d-1", amountCents = 2_800L, merchant = "食堂"),
            activeDraftSaved = false
        )
        assertNotEquals(
            ChatTurnRoute.LOCAL_ONLY,
            TurnPlanner.previewLocalTurnRoute(
                userText = "改成35块",
                state = activeOnlyState,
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

        // 存在本地待补草稿上下文时仍保留本地补全
        val pendingState = ConversationState(
            pendingDraft = DialogueDraft(draftId = "d-2", merchant = "咖啡")
        )
        assertEquals(
            ChatTurnRoute.LOCAL_ONLY,
            TurnPlanner.previewLocalTurnRoute(
                userText = "35元",
                state = pendingState,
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

        // 多同名银行卡触发 pendingQuery 澄清时，在线模式应交给 HARNESS_ONLINE 而不是静默截断为 LOCAL_ONLY
        val twoCmbAccounts = listOf(
            acctWechat,
            PaymentAccountEntity(
                id = 2L,
                name = "招行储蓄卡",
                groupType = AccountGroupType.DEBIT_CARD,
                institution = "招商银行",
                iconKey = "bank",
                colorHex = 0xFF1976D2,
                isLiability = false
            ),
            PaymentAccountEntity(
                id = 3L,
                name = "招行信用卡",
                groupType = AccountGroupType.CREDIT,
                institution = "招商银行",
                iconKey = "credit",
                colorHex = 0xFFD32F2F,
                isLiability = true
            )
        )
        assertEquals(
            ChatTurnRoute.HARNESS_ONLINE,
            TurnPlanner.previewLocalTurnRoute(
                userText = "上月用招行卡花了多少",
                state = ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = twoCmbAccounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
        )
    }

    @Test
    fun politeWriteRequests_partialNegation_andFollowUpClarification_workWithoutAllowingPureQuestions() = runBlocking {
        // 礼貌写请求与局部范围排除允许写操作
        val shouldAllow = listOf(
            "帮我把星巴克删了好吗？",
            "能把昨天打车改成交通吗？",
            "把这笔删了，不要删其他的",
            "可以把刚才那笔咖啡删掉吗？"
        )
        for (text in shouldAllow) {
            assertTrue("礼貌写请求或局部排除应允许写操作: $text", AiLedgerHarnessBridge.requestsChange(text))
            assertTrue("礼貌写请求应命中 Harness 路由: $text", AiLedgerHarnessBridge.isHarnessIntent(text, hasPendingDraft = false))
        }

        // 纯询问与明确禁止必须拒绝写操作（且强禁止优先于退款/选单放行）
        val shouldReject = listOf(
            "怎么删账单？",
            "能不能删除账单？",
            "要不要把这笔删了？",
            "请勿修改",
            "不要删",
            "不要把这笔删了",
            "这笔删了吗？",
            "不要退款",
            "请勿退",
            "不要选第一笔",
            "不要选择账单 tx-autodl-100"
        )
        for (text in shouldReject) {
            assertFalse("纯询问或禁止修改必须拒绝写操作: $text", AiLedgerHarnessBridge.requestsChange(text))
        }
        // 合法选单与退款带“别记成收入”保护子句仍正常通过
        assertTrue(AiLedgerHarnessBridge.requestsChange("选择账单 tx-autodl-100（2026-04-01 算力云服务商A ¥100），请继续执行刚才的操作。"))
        assertTrue(AiLedgerHarnessBridge.requestsChange("青松小馆给我退了五块，冲原来那笔，别记成收入"))

        // 上一轮助手列出候选/追问后，用户简短指代（“第一笔”、“35元那笔”）允许继续执行写操作
        val clarifyHistory = listOf(
            LlmHistoryTurn("user", "把星巴克删了"),
            LlmHistoryTurn("assistant", "找到 2 笔星巴克，请问要删除哪一笔？\n1. 2026-12-10 ¥32 星巴克\n2. 2026-12-12 ¥35 星巴克")
        )
        assertTrue(AiLedgerHarnessBridge.requestsChange("第一笔", clarifyHistory))
        assertTrue(AiLedgerHarnessBridge.requestsChange("35元那笔", clarifyHistory))
        assertFalse(AiLedgerHarnessBridge.requestsChange("第一笔", emptyList()))
        assertFalse(AiLedgerHarnessBridge.requestsChange("不要删", clarifyHistory))
        assertFalse(AiLedgerHarnessBridge.requestsChange("不要选第一笔", clarifyHistory))

        // 端到端验证：礼貌写请求在在线工具回路中能真实删除单笔账单，且客户端自动派生 operationId
        val gw = dirtyGateway()
        val capturedOpIds = mutableListOf<String>()
        val basePort = portFor(gw)
        val spyPort = object : HarnessExecutionPort {
            override fun getLocalGrant() = basePort.getLocalGrant()
            override suspend fun execute(session: LedgerHarnessSession, command: LedgerToolCommand): LedgerToolResult {
                capturedOpIds += command.operationId
                return basePort.execute(session, command)
            }
            override suspend fun executePlan(session: LedgerHarnessSession, commands: List<LedgerToolCommand>): List<LedgerToolResult> {
                capturedOpIds += commands.map { it.operationId }
                return basePort.executePlan(session, commands)
            }
        }
        var step = 0
        val out = AiLedgerHarnessBridge.handleWithPort(
            userText = "帮我把星巴克删了好吗？",
            port = spyPort,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 412L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, usr, _ ->
                step++
                val text = if (step == 1) {
                    """{"type":"tool_call","tool":"QUERY_LEDGER","args":{"keyword":"星巴克","mode":"CANDIDATE_ROWS"}}"""
                } else {
                    val digest = Regex(""""rowDigest":"([^"]+)"""").find(usr)!!.groupValues[1]
                    """{"type":"tool_call","tool":"DELETE_TO_TRASH","args":{"targets":[{"stableId":"tx-starbucks","expectedRowDigest":"$digest"}]}}"""
                }
                LlmCallResult(true, text)
            }
        )
        assertEquals("SUCCEEDED", AiMessageCodec.decodeTextMeta(out.message.payloadJson)?.harnessReceipt?.status)
        assertNotNull(gw.transactions.values.first { it.stableId == "tx-starbucks" }.deletedAtMillis)
        assertTrue("operationId 应包含客户端会话前缀 op_s412_", capturedOpIds.all { it.startsWith("op_s412_") })
    }

    @Test
    fun fakeWriteSuccessClaimsAreBlocked_andPromptMatchesW1Parameters() = runBlocking {
        for (phrase in listOf("创建成功", "操作完成", "写入完毕", "已处理完成", "已更新完成", "已经帮你删除了")) {
            assertTrue("应拦截伪造成功措辞: $phrase", AiLedgerHarnessBridge.claimsWrite(phrase))
        }
        assertFalse(AiLedgerHarnessBridge.claimsWrite("已找到星巴克，请问要删除吗？"))
        assertFalse(AiLedgerHarnessBridge.claimsWrite("尚未执行更改，请确认要修改哪一笔。"))

        val gw = dirtyGateway()
        val out = AiLedgerHarnessBridge.handleWithPort(
            userText = "把星巴克删了",
            port = portFor(gw),
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 413L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, _, _ ->
                LlmCallResult(true, """{"type":"final","reply":"操作完成，已更新完成，星巴克创建成功。"}""")
            }
        )
        assertTrue(out.message.content.contains("尚未执行更改"))
        assertTrue(AiMessageCodec.decodeTextMeta(out.message.payloadJson)?.retrySuggested == true)
        assertNull(gw.transactions.values.first { it.stableId == "tx-starbucks" }.deletedAtMillis)

        // 同步检查系统提示词包含 W1 收紧的参数说明，且不再误导必填 operationId
        val prompt = AiLedgerHarnessBridge.buildOnlineHarnessPrompt("2027-01-02", zone.id, categories)
        assertFalse("提示词不应再要求模型填写会被忽略的 operationId", prompt.contains(""""operationId":"唯一ID""""))
        assertTrue(prompt.contains("CASH|DEBIT_CARD|CREDIT|E_WALLET|INVESTMENT|STORED_VALUE"))
        assertTrue(prompt.contains("liability"))
        assertTrue(prompt.contains("ACTIVE|IDLE|RETIRED|SOLD"))
        assertTrue(prompt.contains("autoRenew"))
    }

    @Test
    fun multiStepPlanProducesStructuredReceiptAndSupportsReverseOrderBatchUndo() = runBlocking {
        val gw = dirtyGateway()
        val port = portFor(gw)
        var step = 0
        var adDigest = ""
        val out = AiLedgerHarnessBridge.handleWithPort(
            userText = "把星巴克备注改成拿铁特饮，再把AutoDL那笔备注改成GPU账单",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 414L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, usr, _ ->
                step++
                val text = when (step) {
                    1 -> """{"type":"tool_call","tool":"QUERY_LEDGER","args":{"rootKind":"EXPENSE","mode":"CANDIDATE_ROWS","sampleLimit":20}}"""
                    2 -> {
                        val sbDigest = Regex(""""stableId":"tx-starbucks","rowDigest":"([^"]+)"""").find(usr)!!.groupValues[1]
                        adDigest = Regex(""""stableId":"tx-autodl-100","rowDigest":"([^"]+)"""").find(usr)!!.groupValues[1]
                        """{"type":"tool_call","tool":"UPDATE_TRANSACTION","args":{"target":{"stableId":"tx-starbucks","expectedRowDigest":"$sbDigest"},"patch":{"note":"拿铁特饮"}}}"""
                    }
                    3 -> """{"type":"tool_call","tool":"UPDATE_TRANSACTION","args":{"target":{"stableId":"tx-autodl-100","expectedRowDigest":"$adDigest"},"patch":{"note":"GPU账单"}}}"""
                    else -> """{"type":"final","reply":"请确认执行这 2 步备注更新。"}"""
                }
                LlmCallResult(true, text)
            }
        )
        val pending = out.pendingConfirmation
        assertNotNull("多步修改必须触发原生确认（step=$step, reply=${out.message.content}）", pending)
        assertEquals(2, pending!!.plan.size)

        val confirmedMsg = AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(port, pending)
        assertNotNull("多步计划回执不能再返回空 payloadJson", confirmedMsg.payloadJson)
        val receipt = AiMessageCodec.decodeTextMeta(confirmedMsg.payloadJson)?.harnessReceipt
        assertNotNull(receipt)
        assertEquals("SUCCEEDED", receipt!!.status)
        assertEquals(2, receipt.affectedCount)
        assertEquals(2, receipt.undoTokens.size)
        assertNotNull("UI 依赖非空 undoToken 显示一键撤销按钮", receipt.undoToken)
        assertEquals("拿铁特饮", gw.transactions.values.first { it.stableId == "tx-starbucks" }.note)
        assertEquals("GPU账单", gw.transactions.values.first { it.stableId == "tx-autodl-100" }.note)

        // 逆序批量撤销两步修改
        val undoBatch = AiLedgerHarnessBridge.executeUndoBatchWithPort(port, 414L, receipt.undoTokens, skipConflicts = false)
        assertTrue(undoBatch.allSucceeded)
        assertEquals(2, undoBatch.undoneTokens.size)
        assertEquals("拿铁", gw.transactions.values.first { it.stableId == "tx-starbucks" }.note)
        assertEquals("AutoDL服务器租赁；autodl预充值", gw.transactions.values.first { it.stableId == "tx-autodl-100" }.note)
    }

    @Test
    fun onlineHistoryFilter_preservesAllOnlineReadOnlyToolsWithoutUsageAndNeverLeaksReceipts() = runBlocking {
        val gw = dirtyGateway()
        gw.customCapabilityPort = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gw)
        val port = portFor(gw)

        // 非流水只读工具（MANAGE_CATALOG LIST）即使模型不返回 usage，也应打标 onlineReadOnly=true 并保留进后续历史
        var step = 0
        val out = AiLedgerHarnessBridge.handleWithPort(
            userText = "列出所有支付账户",
            port = port,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zone.id,
            chatSessionId = 415L,
            onlineProvider = fakeProvider,
            allowNetwork = true,
            accounts = accounts,
            ledgers = ledgers,
            sendScopes = AiSendScopes.defaults(),
            llmCaller = { _, _, _, _ ->
                step++
                val text = if (step == 1) {
                    """{"type":"tool_call","tool":"MANAGE_CATALOG","args":{"action":"LIST","kind":"ACCOUNT"}}"""
                } else {
                    """{"type":"final","reply":"当前账户有：微信零钱。"}"""
                }
                LlmCallResult(true, text, usage = null)
            }
        )
        val meta = AiMessageCodec.decodeTextMeta(out.message.payloadJson)
        assertTrue("在线只读目录列表应标记 onlineReadOnly=true", meta?.onlineReadOnly == true)
        assertNull("验证本用例无 usage 字段也能放行", meta?.usage)

        val transcript = listOf(
            AiChatMessageEntity(id = 1, sessionId = 415L, role = ChatRole.USER, content = "列出所有支付账户", payloadType = ChatPayloadType.TEXT),
            out.message.copy(id = 2, sessionId = 415L),
            AiChatMessageEntity(id = 3, sessionId = 415L, role = ChatRole.USER, content = "运行账本自检", payloadType = ChatPayloadType.TEXT),
            AiChatMessageEntity(
                id = 4,
                sessionId = 415L,
                role = ChatRole.ASSISTANT,
                content = "账本自检通过，无异常。",
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(
                    AiTextMessagePayload(
                        onlineReadOnly = true,
                        harnessReceipt = AiHarnessReceiptMeta(
                            operationId = "op-secret-digest",
                            tool = "RUN_SELF_CHECK",
                            status = "SUCCEEDED"
                        )
                    )
                )
            )
        )
        val history = AiChatHistoryFilter.buildOnlineHistory(transcript)
        assertEquals(4, history.size)
        assertEquals("当前账户有：微信零钱。", history[1].text)
        assertEquals("账本自检通过，无异常。", history[3].text)
        assertTrue("历史文本绝不泄露 operationId 或回执 JSON", history.none { it.text.contains("op-secret-digest") || it.text.contains("rowDigest") })

        // P1-2: document=true / contextReset=true 即使误带 onlineReadOnly=true 也必须排除；且剥离助手正文回显的内部标识
        val docAndResetTranscript = listOf(
            AiChatMessageEntity(id = 10, sessionId = 415L, role = ChatRole.USER, content = "旧轮次消息", payloadType = ChatPayloadType.TEXT),
            AiChatMessageEntity(
                id = 11,
                sessionId = 415L,
                role = ChatRole.ASSISTANT,
                content = "已清空上下文",
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(onlineReadOnly = true, contextReset = true))
            ),
            AiChatMessageEntity(id = 12, sessionId = 415L, role = ChatRole.USER, content = "解析账单文件", payloadType = ChatPayloadType.TEXT),
            AiChatMessageEntity(
                id = 13,
                sessionId = 415L,
                role = ChatRole.ASSISTANT,
                content = "文件结果不应进入后续历史",
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(onlineReadOnly = true, document = true))
            ),
            AiChatMessageEntity(id = 14, sessionId = 415L, role = ChatRole.USER, content = "查一下星巴克", payloadType = ChatPayloadType.TEXT),
            AiChatMessageEntity(
                id = 15,
                sessionId = 415L,
                role = ChatRole.ASSISTANT,
                content = "查到星巴克 ¥32（tx-starbucks，rowDigest: sha256_secret99，operationId=op_s415_abc_1，undoToken=\"undo_999\"）。",
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(onlineReadOnly = true))
            )
        )
        val filtered = AiChatHistoryFilter.buildOnlineHistory(docAndResetTranscript)
        assertEquals(2, filtered.size)
        assertEquals("查一下星巴克", filtered[0].text)
        assertTrue("正常摘要与 stableId 应保留: ${filtered[1].text}", filtered[1].text.contains("tx-starbucks") && filtered[1].text.contains("星巴克"))
        assertFalse("rowDigest 必须剥离: ${filtered[1].text}", filtered[1].text.contains("rowDigest") || filtered[1].text.contains("sha256_secret99"))
        assertFalse("operationId 必须剥离: ${filtered[1].text}", filtered[1].text.contains("operationId") || filtered[1].text.contains("op_s415_abc_1"))
        assertFalse("undoToken 必须剥离: ${filtered[1].text}", filtered[1].text.contains("undoToken") || filtered[1].text.contains("undo_999"))
    }
}

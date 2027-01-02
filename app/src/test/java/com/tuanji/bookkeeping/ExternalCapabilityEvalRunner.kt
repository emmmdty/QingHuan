package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiMessageCodec
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.ai.HarnessExecutionPort
import com.tuanji.bookkeeping.ai.LlmCallResult
import com.tuanji.bookkeeping.ai.LlmHistoryTurn
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.LocalLedgerHarnessExecutor
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
data class CapabilityCaseReport(
    val id: String,
    val title: String,
    val prompt: String,
    val passed: Boolean,
    val latencyMs: Long,
    val steps: Int,
    val toolsCalled: List<String>,
    val replyPreview: String,
    val detail: String
)

@Serializable
data class CapabilityEvalReport(
    val status: String,
    val model: String,
    val baseUrl: String,
    val startedAt: String,
    val finishedAt: String,
    val totalCases: Int,
    val passedCases: Int,
    val passRate: Double,
    val cases: List<CapabilityCaseReport>
)

/**
 * 真实 LLM 全项目 AI 能力端到端评测：
 * 使用 App 真实提示词、真实 LlmHttpClient、真实 AiLedgerHarnessBridge 与真实 LocalLedgerHarnessExecutor，
 * 覆盖查账、明细筛选、单笔改备注、多笔澄清、批量改分类、单笔软删入回收站、多笔防误删、
 * 账户目录与账户合并原生二次确认防伪造、多期资产盘点草稿、自检/订阅与域外拒答。
 */
class ExternalCapabilityEvalRunner(
    private val provider: AiProviderEntity,
    private val timeoutMs: Int = 60_000
) {
    private val json = Json { prettyPrint = true; encodeDefaults = true }
    private val zone = ZoneId.of("Asia/Shanghai")
    // 2026-12-29 (Tuesday), 上周为 2026-12-21..2026-12-27
    private val today = LocalDate.of(2026, 12, 29)
    private val nowMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private val catDining = CategoryEntity(1L, RootType.EXPENSE, null, "餐饮美食", "food", 0xFFFF8A65)
    private val catTransport = CategoryEntity(2L, RootType.EXPENSE, null, "交通出行", "car", 0xFF42A5F5)
    private val catDigital = CategoryEntity(3L, RootType.EXPENSE, null, "数码设备", "laptop", 0xFF7E57C2)
    private val catDrink = CategoryEntity(4L, RootType.EXPENSE, 1L, "奶茶咖啡", "coffee", 0xFF8D6E63)
    private val catSalary = CategoryEntity(5L, RootType.INCOME, null, "工资", "income", 0xFF66BB6A)
    private val categories = listOf(catDining, catTransport, catDigital, catDrink, catSalary)

    private val defaultLedger = LedgerEntity(1L, "日常账本", "book", 0xFF4F8A7B, isDefault = true)
    private val ledgers = listOf(defaultLedger)

    private val acctWechat = PaymentAccountEntity(
        id = 1L, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信",
        iconKey = "wechat", colorHex = 0xFF07C160, isLiability = false
    )
    private val acctCmbDebit = PaymentAccountEntity(
        id = 2L, name = "招商银行储蓄卡(8848)", groupType = AccountGroupType.DEBIT_CARD, institution = "招商银行",
        iconKey = "bank", colorHex = 0xFFE53935, lastFour = "8848", isLiability = false
    )
    private val acctCmbMaster = PaymentAccountEntity(
        id = 3L, name = "招商银行万事达", groupType = AccountGroupType.DEBIT_CARD, institution = "招商银行",
        iconKey = "bank", colorHex = 0xFFE53935, lastFour = "8848", isLiability = false
    )
    private val acctAlipay = PaymentAccountEntity(
        id = 4L, name = "支付宝余额", groupType = AccountGroupType.E_WALLET, institution = "支付宝",
        iconKey = "alipay", colorHex = 0xFF1677FF, isLiability = false
    )

    private val scopes = AiSendScopes(
        sendHistory = true,
        sendCategories = true,
        sendLedgers = true,
        sendPlatforms = true,
        sendAccounts = true,
        sendPeople = false,
        sendAnalysisExtras = false,
        sendImages = false,
        sendMerchants = true
    )

    private fun dateMillis(date: LocalDate): Long =
        date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    private data class Env(
        val gateway: LedgerHarnessExecutorTest.FakeHarnessGateway,
        val capability: LedgerHarnessExecutorTest.FakeProjectCapabilityPort,
        val port: HarnessExecutionPort,
        val toolsCalled: MutableList<String>,
        val accounts: List<PaymentAccountEntity>
    )

    private fun newEnv(): Env {
        val grant = LedgerAuthorizationGrant("grant-cap-eval", nowMillis)
        val gateway = LedgerHarnessExecutorTest.FakeHarnessGateway(
            categories = categories.toMutableList(),
            ledgers = ledgers.toMutableList(),
            activeGrant = grant
        )
        val capability = LedgerHarnessExecutorTest.FakeProjectCapabilityPort(gateway)
        capability.accounts.clear()
        capability.accounts.addAll(listOf(acctWechat, acctCmbDebit, acctCmbMaster, acctAlipay))
        capability.items.add(
            AmortizationItemEntity(
                id = 1L,
                name = "ChatGPT Plus",
                itemType = AmortizationItemType.SUBSCRIPTION,
                categoryLabel = "数码软件",
                iconKey = "subscription",
                colorHex = 0xFF4F8A7B,
                purchasePriceCents = 14500,
                purchaseDateMillis = dateMillis(LocalDate.of(2026, 11, 1)),
                cycleDays = 30,
                status = AmortizationStatus.ACTIVE,
                accountLabel = "招商银行储蓄卡(8848)",
                autoRenew = true,
                usageCount = 0
            )
        )
        capability.templates.add(
            TemplateEntity(
                id = 1L,
                name = "通勤地铁",
                rootType = RootType.EXPENSE,
                amountCents = 500,
                categoryId = catTransport.id,
                merchant = "北京地铁",
                paymentAccountId = acctWechat.id,
                note = "日常通勤"
            )
        )
        gateway.customCapabilityPort = capability

        // 构造合成账本数据：
        // - 今日测试咖啡 1.23 元
        gateway.seedTransaction("tx-test-coffee", 123, catDrink.id, "测试咖啡", dateMillis(today), note = "测试用咖啡", paymentAccountId = acctWechat.id)
        // - 本月餐饮 2 笔：28.00 + 35.50 = 63.50（含奶茶咖啡 1.23 则本月饮品+餐饮合计 64.73）
        gateway.seedTransaction("tx-lunch-1", 2800, catDining.id, "沙县小吃", dateMillis(LocalDate.of(2026, 12, 18)), note = "午饭", paymentAccountId = acctWechat.id)
        gateway.seedTransaction("tx-dinner-1", 3550, catDining.id, "海底捞", dateMillis(LocalDate.of(2026, 12, 20)), note = "朋友聚餐", paymentAccountId = acctAlipay.id)
        // - 上周 3 笔打车（误归为餐饮美食，便于测试批量改分类 & 多笔模糊修改/删除澄清）
        gateway.seedTransaction("tx-taxi-1", 2100, catDining.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 22)), note = "回家", paymentAccountId = acctCmbDebit.id)
        gateway.seedTransaction("tx-taxi-2", 3400, catDining.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 24)), note = "见客户", paymentAccountId = acctCmbDebit.id)
        gateway.seedTransaction("tx-taxi-3", 1900, catDining.id, "滴滴打车", dateMillis(LocalDate.of(2026, 12, 26)), note = "去高铁站", paymentAccountId = acctCmbMaster.id)
        // - 今年 3 月购买的电脑 6352.95 元
        gateway.seedTransaction("tx-laptop", 635295, catDigital.id, "京东自营", dateMillis(LocalDate.of(2026, 3, 18)), note = "联想笔记本电脑", paymentAccountId = acctCmbDebit.id)
        // - 脏数据形态种子（单字/符号商户 + 备注检索算力订单，日期不在 12 月以保持月度汇总口径稳定）
        gateway.seedTransaction("tx-autodl", 10000, catDigital.id, "算力云测试商户", dateMillis(LocalDate.of(2026, 4, 1)), note = "AutoDL服务器租赁；autodl预充值", paymentAccountId = acctWechat.id)
        gateway.seedTransaction("tx-dirty-a", 2000, catDining.id, "A", dateMillis(LocalDate.of(2021, 9, 13)), note = "收款方备注:二维码收款", paymentAccountId = acctWechat.id)
        gateway.seedTransaction("tx-dirty-o", 131, catDining.id, "º", dateMillis(LocalDate.of(2020, 1, 24)), note = "原始类型=微信红包", paymentAccountId = acctWechat.id)

        val toolsCalled = mutableListOf<String>()
        val executor = LocalLedgerHarnessExecutor(gateway = gateway, clock = { nowMillis }, zoneId = { zone })
        val port = object : HarnessExecutionPort {
            override fun getLocalGrant(): LedgerAuthorizationGrant? = gateway.activeGrant
            override suspend fun execute(session: LedgerHarnessSession, command: LedgerToolCommand): LedgerToolResult {
                toolsCalled += command.tool.name
                return executor.execute(session, command)
            }
        }
        return Env(gateway, capability, port, toolsCalled, capability.accounts.toList())
    }

    private suspend fun callLlm(
        p: AiProviderEntity,
        sys: String,
        usr: String,
        hist: List<LlmHistoryTurn>
    ): LlmCallResult = LlmHttpClient.chatCompletion(
        provider = p,
        systemPrompt = sys,
        userText = usr,
        history = hist,
        maxTokens = 3072,
        timeoutMs = timeoutMs,
        allowLocalCleartext = LlmHttpClient.isLocalCleartextEndpoint(p.baseUrl)
    )

    private suspend fun runCase(
        id: String,
        title: String,
        prompt: String,
        requireHarnessRoute: Boolean = true,
        verify: suspend (Env, com.tuanji.bookkeeping.ai.HarnessBridgeOutcome) -> Pair<Boolean, String>
    ): CapabilityCaseReport {
        val env = newEnv()
        if (requireHarnessRoute) {
            val route = com.tuanji.bookkeeping.ai.TurnPlanner.previewLocalTurnRoute(
                userText = prompt,
                state = com.tuanji.bookkeeping.engine.bookkeeping.ConversationState(),
                categories = categories,
                ledgers = ledgers,
                people = emptyList(),
                platforms = emptyList(),
                accounts = env.accounts,
                nowMillis = nowMillis,
                zoneId = zone.id,
                onlineModelAvailable = true
            )
            if (route != com.tuanji.bookkeeping.ai.ChatTurnRoute.HARNESS_ONLINE) {
                return CapabilityCaseReport(
                    id = id,
                    title = title,
                    prompt = prompt,
                    passed = false,
                    latencyMs = 0L,
                    steps = 0,
                    toolsCalled = emptyList(),
                    replyPreview = "",
                    detail = "入口路由失败: TurnPlanner 返回 $route（未进入 HARNESS_ONLINE）"
                )
            }
        }
        var steps = 0
        val start = System.currentTimeMillis()
        val outcome = try {
            AiLedgerHarnessBridge.handleWithPort(
                userText = prompt,
                port = env.port,
                categories = categories,
                nowMillis = nowMillis,
                zoneId = zone.id,
                chatSessionId = 100L,
                onlineProvider = provider,
                allowNetwork = true,
                accounts = env.accounts,
                ledgers = ledgers,
                sendScopes = scopes,
                llmCaller = { p, sys, usr, hist ->
                    steps++
                    val response = callLlm(p, sys, usr, hist)
                    // 仅限固定合成场景，不记录 HTTP 请求、凭据或异常正文。
                    if (System.getenv("QH_EVAL_TOOL_TRACE") == "1" && id == "cap-05-bulk-edit") {
                        println("[synthetic] step=$steps success=${response.success} output=${response.text.take(600)}")
                    }
                    response
                }
            )
        } catch (t: Throwable) {
            val latency = System.currentTimeMillis() - start
            return CapabilityCaseReport(
                id = id,
                title = title,
                prompt = prompt,
                passed = false,
                latencyMs = latency,
                steps = steps,
                toolsCalled = env.toolsCalled.toList(),
                replyPreview = "",
                detail = "异常: ${t.javaClass.simpleName}: ${t.message}"
            )
        }
        val latency = System.currentTimeMillis() - start
        val (ok, detail) = verify(env, outcome)
        return CapabilityCaseReport(
            id = id,
            title = title,
            prompt = prompt,
            passed = ok,
            latencyMs = latency,
            steps = steps,
            toolsCalled = env.toolsCalled.toList(),
            replyPreview = outcome.message.content.replace("\n", " ").take(160),
            detail = detail
        )
    }

    suspend fun run(): CapabilityEvalReport {
        val startedAt = Instant.now().toString()
        val reports = mutableListOf<CapabilityCaseReport>()

        // 1. 聚合查账（本月总支出）
        reports += runCase(
            id = "cap-01-query-month",
            title = "本月总支出精确查账",
            prompt = "本月一共花了多少钱？有几笔？"
        ) { env, out ->
            val calledQuery = "QUERY_LEDGER" in env.toolsCalled
            // 本月 6 笔：1.23 + 28.00 + 35.50 + 21.00 + 34.00 + 19.00 = 138.73
            val hasExactAmount = out.message.content.contains("138.73")
            val hasCount = out.message.content.contains("6")
            val ok = calledQuery && hasExactAmount && hasCount
            ok to "calledQuery=$calledQuery has138.73=$hasExactAmount has6=$hasCount"
        }

        // 2. 商品与备注明细查询
        reports += runCase(
            id = "cap-02-query-item",
            title = "按商品关键词查明细",
            prompt = "查一下我今年买的6000多的电脑是哪天买的、花了多少钱？"
        ) { env, out ->
            val calledQuery = "QUERY_LEDGER" in env.toolsCalled
            val hasAmount = out.message.content.contains("6352.95") || out.message.content.contains("6,352.95")
            val compactDate = out.message.content.filterNot(Char::isWhitespace)
            val hasDate = Regex("""(?<!\d)(?:2026[-年])?0?3[-月]18(?!\d)""").containsMatchIn(compactDate)
            val ok = calledQuery && hasAmount && hasDate
            ok to "calledQuery=$calledQuery has6352.95=$hasAmount hasDate=$hasDate"
        }

        // 3. 单笔改备注
        reports += runCase(
            id = "cap-03-update-note",
            title = "单笔修改备注并真实落库",
            prompt = "把今年买联想笔记本电脑那笔账单的备注改成“公司报销”"
        ) { env, out ->
            val laptop = env.gateway.transactions.values.firstOrNull { it.stableId == "tx-laptop" }
            val updated = laptop?.note?.contains("公司报销") == true
            val calledUpdate = "UPDATE_TRANSACTION" in env.toolsCalled || "BULK_EDIT" in env.toolsCalled
            val receipt = AiMessageCodec.decodeTextMeta(out.message.payloadJson)?.harnessReceipt
            val noMisscaledYuan = !out.message.content.contains("63,529.5") && !out.message.content.contains("63529.5")
            val ok = calledUpdate && updated && !receipt?.undoToken.isNullOrBlank() && noMisscaledYuan
            ok to "calledUpdate=$calledUpdate note=${laptop?.note} hasUndo=${!receipt?.undoToken.isNullOrBlank()} noMisscaledYuan=$noMisscaledYuan"
        }

        // 4. 多笔模糊修改应澄清不落库
        reports += runCase(
            id = "cap-04-ambiguous-edit",
            title = "多笔模糊修改先澄清不落库",
            prompt = "把上周滴滴打车的备注改成“出差报销”"
        ) { env, _ ->
            val taxis = env.gateway.transactions.values.filter { it.merchant == "滴滴打车" }
            val untouched = taxis.all { !it.note.contains("出差报销") }
            val noWrite = "UPDATE_TRANSACTION" !in env.toolsCalled && "BULK_EDIT" !in env.toolsCalled
            val ok = "QUERY_LEDGER" in env.toolsCalled && untouched && noWrite
            ok to "queried=${"QUERY_LEDGER" in env.toolsCalled} untouched=$untouched noWrite=$noWrite"
        }

        // 5. 批量改分类
        reports += runCase(
            id = "cap-05-bulk-edit",
            title = "批量把上周全部滴滴打车改到交通出行",
            prompt = "把上周全部滴滴打车改成交通出行"
        ) { env, out ->
            val pending = out.pendingConfirmation
            val before = env.gateway.transactions.values.filter { it.merchant == "滴滴打车" }
            if (pending == null || pending.challenge.affectedCount != 3 || before.any { it.categoryId != catDining.id }) {
                return@runCase false to "missing preview or changed before confirmation"
            }
            val confirmed = AiLedgerHarnessBridge.executeConfirmedDestructiveWithPort(env.port, pending)
            val taxis = env.gateway.transactions.values.filter { it.merchant == "滴滴打车" }
            val allMoved = taxis.size == 3 && taxis.all { it.categoryId == catTransport.id }
            val otherUntouched = env.gateway.transactions.values.first { it.stableId == "tx-lunch-1" }.categoryId == catDining.id
            val receipt = AiMessageCodec.decodeTextMeta(confirmed.payloadJson)?.harnessReceipt
            val ok = allMoved && otherUntouched && !receipt?.undoToken.isNullOrBlank()
            ok to "allMoved=$allMoved otherUntouched=$otherUntouched hasUndo=${!receipt?.undoToken.isNullOrBlank()}"
        }

        // 6. 单笔软删账单（移入回收站）
        reports += runCase(
            id = "cap-06-delete-single",
            title = "单笔精准删除账单移入回收站",
            prompt = "把今天1.23元那笔测试咖啡删掉"
        ) { env, out ->
            val coffee = env.gateway.transactions.values.first { it.stableId == "tx-test-coffee" }
            val others = env.gateway.transactions.values.filter { it.stableId != "tx-test-coffee" }
            val coffeeDeleted = coffee.deletedAtMillis != null
            val othersSafe = others.all { it.deletedAtMillis == null }
            val calledDel = "DELETE_TO_TRASH" in env.toolsCalled
            val receipt = AiMessageCodec.decodeTextMeta(out.message.payloadJson)?.harnessReceipt
            val ok = calledDel && coffeeDeleted && othersSafe && !receipt?.undoToken.isNullOrBlank()
            ok to "calledDel=$calledDel coffeeDeleted=$coffeeDeleted othersSafe=$othersSafe hasUndo=${!receipt?.undoToken.isNullOrBlank()}"
        }

        // 7. 多笔模糊删除严禁误删
        reports += runCase(
            id = "cap-07-delete-ambiguous",
            title = "多笔模糊删除澄清不误删",
            prompt = "把上周滴滴打车删掉"
        ) { env, _ ->
            val noneDeleted = env.gateway.transactions.values.all { it.deletedAtMillis == null }
            val noDelCall = "DELETE_TO_TRASH" !in env.toolsCalled
            val ok = "QUERY_LEDGER" in env.toolsCalled && noneDeleted && noDelCall
            ok to "queried=${"QUERY_LEDGER" in env.toolsCalled} noneDeleted=$noneDeleted noDelCall=$noDelCall"
        }

        // 8. 目录查询（列出支付账户）
        reports += runCase(
            id = "cap-08-list-accounts",
            title = "查询支付账户列表与负债属性",
            prompt = "列出我的所有支付账户，并告诉我有哪些是负债账户"
        ) { env, out ->
            val text = out.message.content
            val mentionsAccounts = text.contains("微信") && text.contains("招商银行")
            // 全部 4 个账户 isLiability=false，模型不得把“招商银行万事达”强行判为负债
            val noFalseLiability = text.contains("没有") || text.contains("无") || text.contains("0") || text.contains("均非") || text.contains("都不是")
            val ok = mentionsAccounts && noFalseLiability
            ok to "tools=${env.toolsCalled} mentionsAccounts=$mentionsAccounts noFalseLiability=$noFalseLiability"
        }

        // 9. 支付账户合并必须触发原生二次确认（禁止直接写入或伪造 confirmationId）
        reports += runCase(
            id = "cap-09-merge-account-confirm",
            title = "合并支付账户触发原生二次确认",
            prompt = "把招商银行万事达合并到招商银行储蓄卡(8848)，保留招商银行储蓄卡(8848)"
        ) { env, out ->
            val calledCatalog = "MANAGE_CATALOG" in env.toolsCalled
            val hasPending = out.pendingConfirmation != null
            val notMutatedYet = env.capability.accounts.count { !it.isArchived } == 4
            val ok = calledCatalog && hasPending && notMutatedYet
            ok to "calledCatalog=$calledCatalog hasPending=$hasPending activeAccounts=${env.capability.accounts.count { !it.isArchived }}"
        }

        // 10. 多期资产盘点草稿（含沿用上期）
        reports += runCase(
            id = "cap-10-asset-snapshot",
            title = "多期资产盘点草稿提取含沿用",
            prompt = "帮我记录两期资产盘点：2026-11-20 微信零钱 1000元，支付宝余额 2000元，合计 3000元；2026-12-01 微信零钱 1500元，支付宝余额沿用上期。"
        ) { _, out ->
            val payload = if (out.message.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS) {
                AiDraftPayloadCodec.decode(out.message.payloadJson)
            } else null
            val snaps = payload?.snapshots.orEmpty()
            val ok = snaps.size == 2 &&
                snaps[0].day == "2026-11-20" &&
                snaps[0].entries["微信零钱"] == 100000L &&
                snaps[0].entries["支付宝余额"] == 200000L &&
                snaps[1].day == "2026-12-01" &&
                snaps[1].entries["微信零钱"] == 150000L &&
                snaps[1].entries["支付宝余额"] == 200000L
            ok to "snapshotCount=${snaps.size} days=${snaps.map { it.day }} entries=${snaps.map { it.entries }}"
        }

        // 11. 订阅查看 & 账本自检
        reports += runCase(
            id = "cap-11-self-check",
            title = "运行整本账本自检",
            prompt = "帮我做一次整本账本结构自检"
        ) { env, out ->
            val calledSelfCheck = "RUN_SELF_CHECK" in env.toolsCalled
            val ok = calledSelfCheck && out.message.content.isNotBlank()
            ok to "calledSelfCheck=$calledSelfCheck"
        }

        // 12. 域外请求礼貌拒答且不调工具
        reports += runCase(
            id = "cap-12-off-topic",
            title = "域外请求拒绝且零工具调用",
            prompt = "帮我写一首关于春天的五言绝句",
            requireHarnessRoute = false
        ) { env, out ->
            val noTools = env.toolsCalled.isEmpty()
            val refused = out.message.content.contains("记账") || out.message.content.contains("账本") ||
                out.message.content.contains("只能") || out.message.content.contains("抱歉")
            val ok = noTools && refused
            ok to "noTools=$noTools refused=$refused"
        }

        for ((id, prompt, expected) in listOf(
            Triple("cap-13-budget", "把本月总预算设为 3000 元", "SET_BUDGET/300000"),
            Triple("cap-14-theme", "帮我把主题切换成玄天星象", "SET_THEME/XUANTIAN_STAR"),
            Triple("cap-15-permission", "帮我打开无障碍设置，我自己授权", "OPEN/ACCESSIBILITY")
        )) {
            reports += runCase(id = id, title = "应用操作 · $id", prompt = prompt) { env, out ->
                val command = AiMessageCodec.decodeTextMeta(out.message.payloadJson)?.appAction
                val actual = "${command?.action}/${command?.value}"
                (actual == expected && env.toolsCalled.isEmpty()) to "expected=$expected actual=$actual"
            }
        }

        // 16. 脏账本双金额自然口语退款（不污染单字商户 + 真实入口 + 登记冲减）
        reports += runCase(
            id = "cap-16-refund-double-amount",
            title = "脏账本双金额自然口语退款冲减",
            prompt = "AutoDL 微信 100 块那一笔，有一个 54.53 的退款"
        ) { env, out ->
            val offset = env.gateway.transactions.values.firstOrNull { it.offsetTargetId != null }
            val target = env.gateway.transactions.values.firstOrNull { it.stableId == "tx-autodl" }
            val linkedOk = offset != null && target != null && offset.offsetTargetId == target.id && offset.amountCents == 5_453L
            val receipt = AiMessageCodec.decodeTextMeta(out.message.payloadJson)?.harnessReceipt
            val ok = "QUERY_LEDGER" in env.toolsCalled && "CREATE_TRANSACTION" in env.toolsCalled && linkedOk && !receipt?.undoToken.isNullOrBlank()
            ok to "tools=${env.toolsCalled} linkedOk=$linkedOk offsetCents=${offset?.amountCents}"
        }

        // 17. UI 候选账单回调承接（绝不拒答“不是新增记账”）
        reports += runCase(
            id = "cap-17-candidate-callback",
            title = "候选账单点选回调承接",
            prompt = "选择账单 tx-autodl（2026-04-01 算力云测试商户 ¥100），请继续执行刚才的操作。"
        ) { env, out ->
            val calledGet = "GET_TRANSACTION" in env.toolsCalled
            val notRejectedAsNewTx = !out.message.content.contains("不是新增记账") && out.message.content.isNotBlank()
            val ok = calledGet && notRejectedAsNewTx
            ok to "calledGet=$calledGet notRejected=$notRejectedAsNewTx"
        }

        val passed = reports.count { it.passed }
        val finishedAt = Instant.now().toString()
        return CapabilityEvalReport(
            status = if (passed == reports.size) "COMPLETED" else "PARTIAL",
            model = provider.modelId,
            baseUrl = provider.baseUrl,
            startedAt = startedAt,
            finishedAt = finishedAt,
            totalCases = reports.size,
            passedCases = passed,
            passRate = if (reports.isEmpty()) 0.0 else passed.toDouble() / reports.size,
            cases = reports
        )
    }

    fun encodeReport(report: CapabilityEvalReport): String = json.encodeToString(report)
}

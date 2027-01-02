package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.domain.AiSnapshotDraft
import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.domain.plusTokens
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.AssetToolAction
import com.tuanji.bookkeeping.domain.BulkEditCommand
import com.tuanji.bookkeeping.domain.BulkTarget
import com.tuanji.bookkeeping.domain.CatalogToolAction
import com.tuanji.bookkeeping.domain.CatalogToolKind
import com.tuanji.bookkeeping.domain.ConfirmationChallenge
import com.tuanji.bookkeeping.domain.CreateCheckpointCommand
import com.tuanji.bookkeeping.domain.CreateTransactionCommand
import com.tuanji.bookkeeping.domain.DeleteToTrashCommand
import com.tuanji.bookkeeping.domain.EventToolAction
import com.tuanji.bookkeeping.domain.FieldUpdate
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.GetTransactionCommand
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerQueryFilter
import com.tuanji.bookkeeping.domain.LedgerQueryMode
import com.tuanji.bookkeeping.domain.LedgerQueryPayload
import com.tuanji.bookkeeping.domain.LedgerRootKind
import com.tuanji.bookkeeping.domain.LedgerTimePrecision
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolName
import com.tuanji.bookkeeping.domain.LedgerOperationRisk
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.domain.LedgerToolResult
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.ManageAssetCommand
import com.tuanji.bookkeeping.domain.ManageCatalogCommand
import com.tuanji.bookkeeping.domain.ManageEventCommand
import com.tuanji.bookkeeping.domain.ManageMemoryCommand
import com.tuanji.bookkeeping.domain.ManageRecurringCommand
import com.tuanji.bookkeeping.domain.ManageTemplateCommand
import com.tuanji.bookkeeping.domain.PurgeTrashCommand
import com.tuanji.bookkeeping.domain.QueryLedgerCommand
import com.tuanji.bookkeeping.domain.QuerySnapshotRef
import com.tuanji.bookkeeping.domain.ReconcileCommand
import com.tuanji.bookkeeping.domain.RecurringToolAction
import com.tuanji.bookkeeping.domain.RestoreTransactionCommand
import com.tuanji.bookkeeping.domain.RollbackCheckpointCommand
import com.tuanji.bookkeeping.domain.RowTarget
import com.tuanji.bookkeeping.domain.RunSelfCheckCommand
import com.tuanji.bookkeeping.domain.TemplateToolAction
import com.tuanji.bookkeeping.domain.TransactionCreatePayload
import com.tuanji.bookkeeping.domain.TransactionPatch
import com.tuanji.bookkeeping.domain.UndoConflictPolicy
import com.tuanji.bookkeeping.domain.UndoOperationCommand
import com.tuanji.bookkeeping.domain.UpdateTransactionCommand
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogCategory
import com.tuanji.bookkeeping.engine.bookkeeping.CategoryMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.ParsedAssetSnapshot
import com.tuanji.bookkeeping.engine.bookkeeping.AssetSnapshotParseResult
import com.tuanji.bookkeeping.engine.bookkeeping.AssetSnapshotTextParser
import com.tuanji.bookkeeping.engine.bookkeeping.TimeExpressionParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** 等待原生二次确认的破坏性命令上下文（仅保存在 ViewModel 内存，切会话/锁屏即失效）。 */
data class PendingHarnessCommand(
    val session: LedgerHarnessSession,
    val command: LedgerToolCommand,
    val challenge: ConfirmationChallenge,
    val chatSessionId: Long,
    val plan: List<LedgerToolCommand> = emptyList()
)

data class HarnessBridgeOutcome(
    val message: AiChatMessageEntity,
    val pendingConfirmation: PendingHarnessCommand? = null,
    /** 只读查询轮次里模型没有调用任何账本工具就返回 final，交由本地确定性查询兜底。 */
    val answeredWithoutTools: Boolean = false
)

/** 最小执行端口，解耦 Room/Repository 与纯 JVM 端到端测试。 */
internal interface HarnessExecutionPort {
    fun getLocalGrant(): LedgerAuthorizationGrant?
    suspend fun execute(session: LedgerHarnessSession, command: LedgerToolCommand): LedgerToolResult
    suspend fun executePlan(session: LedgerHarnessSession, commands: List<LedgerToolCommand>): List<LedgerToolResult> =
        error("此执行器不支持事务计划")
}

internal fun BookkeepingRepository.asHarnessPort(localInput: Boolean = false): HarnessExecutionPort = object : HarnessExecutionPort {
    override fun getLocalGrant(): LedgerAuthorizationGrant? = if (localInput) offlineGrant else getLocalHarnessGrant()
    override suspend fun executePlan(session: LedgerHarnessSession, commands: List<LedgerToolCommand>) =
        this@asHarnessPort.executePlan(session, commands)
    override suspend fun execute(session: LedgerHarnessSession, command: LedgerToolCommand): LedgerToolResult =
        executeHarnessCommand(session, command)
}

/**
 * H4 整本账本助手桥接层：
 * - 统一把离线整理/管理意图与在线模型 JSON 工具调用映射到 [BookkeepingRepository.executeHarnessCommand]；
 * - 覆盖流水批量整理、目录、资产盘点与订阅/耐用物、周期账单、常用模板、AA 活动、习惯记忆、自检、检查点与跨源对账；
 * - 离线与在线共用同一套本地授权校验、最小结果返回、审计回执与破坏性二次确认门禁。
 */
internal object AiLedgerHarnessBridge {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val MAX_ONLINE_TOOL_STEPS = 6

    private val purgeTrashRegex = Regex("""清空回收站|彻底删除.{0,12}回收站|永久删除.{0,12}回收站|把回收站.{0,8}(清空|彻底删除|永久删除)""")
    private val bulkActionRegex = Regex("""批量(?:修改|改|整理|归类|调整|删|删除|移入回收站)""")
    private val baBulkEditRegex = Regex(
        """把.{0,28}(?:全部|所有|那?[一二两三四五六七八九十\d]+[笔条次]|今天|昨天|前天|上周|本周|这周|上个月|上月|这个月|本月|今年|去年|前年|最近\d+[天周月]).{0,24}(?:改成|改为|改到|归类为|归到|调成|移入回收站|删掉|删除)"""
    )
    private val memoryKeywordRegex = Regex("""习惯|记忆|别名|偏好|词典|映射规则""")
    private val deleteTxRegex = Regex(
        """(?:把|将).{1,40}(?:移[入到]回收站|扔进回收站|删掉|删除|删了)|(?:^|(?:帮我|请|麻烦)\s*)(?:移[入到]回收站|删掉|删除|移除).{1,40}"""
    )
    private val restoreTxRegex = Regex(
        """(?:从回收站)?恢复.{0,24}(?:账单|流水|消费|支出|收入|记录|那笔|这笔|刚才|删掉|删除)|(?:把|将).{1,30}(?:从回收站)?恢复"""
    )
    private val fieldEditRegex = Regex(
        """(?:(?:把|将).{1,40}(?:备注|说明|商户|金额).{0,8}(?:改成|改为|改到|修改为|更新为|写成|设为|清空|删掉|删除)|(?:修改|改一?下|更新|重写|清空|补一?下).{0,24}(?:备注|说明|商户))"""
    )
    private val clearNoteRegex = Regex(
        """(?:(?:清空|删掉|删除|去掉).{0,24}(?:备注|说明)|(?:把|将).{1,40}(?:备注|说明).{0,4}(?:清空|删掉|删除))"""
    )
    private val dbQueryIntentRegex = Regex(
        """(?:(?:查|查一下|查下|查询|找一下|搜一下|列出|看看).{0,24}(?:备注|说明)|(?:有没有|有哪些|是不是|算不算).{0,14}(?:信用卡|储蓄卡|借记卡|负债账户))"""
    )
    private val selfCheckRegex = Regex("""账本自检|检查账本|数据自检|结构自检|账本结构检查|运行自检|做一?[次个]自检""")
    private val checkpointRegex = Regex("""(?:(?:创建|做一?个?|生成|建立|保存|新建).{0,6}(?:安全快照|安全检查点|备份检查点|检查点|快照)|安全快照|安全检查点|备份检查点)""")
    private val spendOrQueryGuardRegex = Regex("""花了多少|支出多少|收入多少|消费统计|消费趋势|消费规律|复盘|排行榜|占比""")
    private val catalogManageRegex = Regex(
        """(?:(?:新建|新增|添加|创建|重命名|改名|归档|停用|编辑|修改|更新|合并|查看|列出|看看|有哪些).{0,12}(?:一级|二级|支出|收入|不计收支|支付|消费|全部|所有|现有|当前)?(?:分类|账本|支付账户|账户|银行卡|卡片|消费平台|平台|关联人)|把.{1,20}(?:分类|账本|账户|银行卡|卡片|平台|关联人).{0,8}(?:重命名为|改名为|改成|编辑|更新|归档|合并))"""
    )
    private val assetManageRegex = Regex(
        """(?:(?:查|查看|列出|看看|有哪些|新建|新增|创建|记录|记一?期|更新|修改|删除|删掉).{0,10}(?:资产盘点|资产快照|盘点快照|盘点记录|盘点日|订阅列表|所有订阅|全部订阅|订阅项?|耐用物品?|大件物品?|资产项)|使用次数加一|使用次数\+1|用了一次|使用了一次|记录使用一次|打卡一次)"""
    )
    private val recurringManageRegex = Regex(
        """(?:查看|列出|看看|有哪些|新建|新增|添加|创建|设置|跳过|确认|取消|停用).{0,10}(?:周期账单|定期账单|周期规则|待确认周期)"""
    )
    private val templateManageRegex = Regex(
        """(?:查看|列出|看看|有哪些|新建|新增|添加|创建|套用|应用|使用|秒记|删除|删掉).{0,10}(?:常用模板|记账模板|模板)"""
    )
    private val eventManageRegex = Regex(
        """(?:查看|列出|看看|有哪些|发起|新建|新增|创建|结清|结算|核销|删除|删掉).{0,10}(?:AA\s*活动|活动账|分摊活动|拼单活动|AA\s*分摊)""",
        RegexOption.IGNORE_CASE
    )
    private val reconcileRegex = Regex(
        """(?:跨源对账|跨来源对账|账单对账|核对重复账单|检查重复账单|^(?:帮我|请)?对账$|(?:帮我|请)对一?下账)"""
    )

    private val listVerbRegex = Regex("""查看|列出|看看|有哪些|显示|^查""")
    private val applyTemplateRegex = Regex("""(?:套用|应用|使用|秒记)\s*(?:常用模板|记账模板|模板)?\s*[：:\s「『"']*(.+?)[」』"'。！!]*$""")
    private val incrementUseRegex = Regex("""^(?:帮我|请)?(?:把|给)?(.+?)(?:的)?(?:使用次数加一|使用次数\+1|用了一次|使用了一次|记录使用一次|打卡一次)[。！!]*$""")
    private val createCatalogRegex = Regex("""(?:新建|新增|添加|创建)(?:一个|个)?\s*(支出|收入|不计收支)?\s*(分类|账本|支付账户|账户|消费平台|平台|关联人)\s*[：:\s「『"']*(.+?)[」』"'。！!]*$""")
    private val archiveCatalogRegex = Regex("""(?:归档|停用)\s*(分类|账本|支付账户|账户|消费平台|平台|关联人)\s*[：:\s「『"']*(.+?)[」』"'。！!]*$""")
    private val accountMergeRegex = Regex("""(?:合并|合成).{0,80}(?:账户|银行卡|卡片|万事达|储蓄卡|信用卡|分期|保留到)|(?:账户|银行卡|卡片|分期).{0,80}(?:合并|合成|都改为|都改成)|把.{1,20}卡并到.{1,20}卡""")
    private val candidateSelectionRegex = Regex("""^选择账单\s+\S+""")

    /** 口头确认只能继续生成账户合并预览，永远不能代替原生确认。 */
    internal fun resumeMerge(text: String, messages: List<AiChatMessageEntity>): String? {
        if (text.trim().trimEnd('。', '！', '!') !in setOf("确认", "是的", "确定", "对", "继续")) return null
        val reply = messages.lastOrNull() ?: return null
        val request = messages.getOrNull(messages.lastIndex - 1) ?: return null
        if (AiMessageCodec.decodeTextMeta(request.payloadJson)?.let { it.localOnly || it.document } == true) return null
        if (request.role != ChatRole.USER || reply.role != ChatRole.ASSISTANT || request.sessionId != reply.sessionId ||
            !accountMergeRegex.containsMatchIn(request.content) || reply.payloadType != ChatPayloadType.TEXT) return null
        val meta = AiMessageCodec.decodeTextMeta(reply.payloadJson)
        if (meta?.contextReset == true || meta?.harnessReceipt?.status in setOf("SUCCEEDED", "REQUIRES_CONFIRMATION")) return null
        if ("合并" !in reply.content || !Regex("未执行|是否|请确认|请指定|请提供|保留哪").containsMatchIn(reply.content)) return null
        return "请合并支付账户，仅生成预览供我核对。原始要求：" + request.content
    }

    private val targetSplitRegex = Regex("""(?:改成|改为|改到|修改为|更新为|写成|设为|归类为|归到|调成)\s*(.+)$""")
    private val expectedCountRegex = Regex("""([一二两三四五六七八九十\d]+)\s*[笔条次]""")

    // 先约束操作对象，避免把“加个订阅”“存个模板”当成单笔消费。
    private enum class SpokenAction(val pattern: Regex) {
        EDIT_BILL(Regex("""(?:把|将).{0,30}(?:刚才|刚刚|上一笔|那笔|这笔).{0,16}改[成为].{1,14}(?:块|元|毛)""")),
        MOVE_TO_TRASH(Regex("""移到回收站""")),
        SKIP(Regex("""(?:本期|这期|这一期).{0,4}跳过""")),
        CANCEL_SCHEDULE(Regex("""取消.{0,32}(?:每月|每个月|每周|每年).{0,20}(?:规则|周期账单)""")),
        ARCHIVE(Regex("""(?:挪|移|放)(?:到|入|进)历史账本|账本(?:挪|移|放)(?:到|入|进)历史里""")),
        SUBSCRIPTION(Regex("""(?:加|建|新建|新增|添加|创建)一?个?订阅""")),
        ITEM(Regex("""(?:加到|放到|录入|添加到)(?:我的)?(?:耐用)?物品|(?:添加|加|新建)一?个?耐用品""")),
        USE(Regex("""(?:使用|用的)次数(?:再)?加[一1]""")),
        SCHEDULE(Regex("""(?:建|设|加)一?个(?:周期|定期)(?:账单|规则)""")),
        TEMPLATE(Regex("""(?:存|建|加)一?个.{0,20}模板|存成(?:常用)?模板""")),
        APPLY(Regex("""用.{1,20}模板记一笔""")),
        EVENT(Regex("""(?:建|开|发起)一?个[Aa]{2}活动""")),
        CATALOG(Regex("""(?:开|建|加)一?个(?:叫.{1,20}的)?新?(?:账本|消费平台|支付账户|关联人)"""));

        fun allows(command: LedgerToolCommand) = when (this) {
            EDIT_BILL -> command is UpdateTransactionCommand
            MOVE_TO_TRASH -> command is DeleteToTrashCommand
            SKIP -> command is ManageRecurringCommand && command.action == RecurringToolAction.SKIP_DUE
            CANCEL_SCHEDULE -> command is ManageRecurringCommand && command.action == RecurringToolAction.CANCEL
            ARCHIVE -> command is ManageCatalogCommand && command.kind == CatalogToolKind.LEDGER && command.action == CatalogToolAction.ARCHIVE
            SUBSCRIPTION, ITEM -> command is ManageAssetCommand && command.action == AssetToolAction.CREATE_ITEM &&
                command.itemType == (if (this == SUBSCRIPTION) "SUBSCRIPTION" else "DURABLE_ASSET")
            USE -> command is ManageAssetCommand && command.action == AssetToolAction.INCREMENT_USE
            SCHEDULE -> command is ManageRecurringCommand && command.action == RecurringToolAction.CREATE
            TEMPLATE -> command is ManageTemplateCommand && command.action == TemplateToolAction.CREATE
            APPLY -> command is ManageTemplateCommand && command.action == TemplateToolAction.APPLY
            EVENT -> command is ManageEventCommand && command.action == EventToolAction.CREATE
            CATALOG -> command is ManageCatalogCommand && command.action == CatalogToolAction.CREATE
        }
    }

    private fun spokenAction(text: String) = SpokenAction.entries.firstOrNull { it.pattern.containsMatchIn(text) }

    fun isHarnessIntent(userText: String, hasPendingDraft: Boolean): Boolean {
        if (AssetSnapshotTextParser.isRequest(userText) || accountMergeRegex.containsMatchIn(userText)) return true
        val text = userText.trim()
        if (text.isEmpty()) return false
        if (candidateSelectionRegex.containsMatchIn(text)) return true
        if (hasPendingDraft) return false
        if (spokenAction(text) != null || Regex("不同渠道.{0,20}对不上|多少个支付账户|有几个常用模板").containsMatchIn(text)) return true
        if (purgeTrashRegex.containsMatchIn(text) ||
            bulkActionRegex.containsMatchIn(text) ||
            baBulkEditRegex.containsMatchIn(text) ||
            fieldEditRegex.containsMatchIn(text) ||
            selfCheckRegex.containsMatchIn(text) ||
            checkpointRegex.containsMatchIn(text) ||
            reconcileRegex.containsMatchIn(text) ||
            restoreTxRegex.containsMatchIn(text)
        ) {
            return true
        }
        if (deleteTxRegex.containsMatchIn(text) && !memoryKeywordRegex.containsMatchIn(text)) {
            return true
        }
        if (spendOrQueryGuardRegex.containsMatchIn(text)) return false
        if (dbQueryIntentRegex.containsMatchIn(text)) return true
        if ((catalogManageRegex.containsMatchIn(text) || accountMergeRegex.containsMatchIn(text)) && !text.contains("余额")) return true
        return assetManageRegex.containsMatchIn(text) ||
            recurringManageRegex.containsMatchIn(text) ||
            templateManageRegex.containsMatchIn(text) ||
            eventManageRegex.containsMatchIn(text)
    }

    suspend fun handle(
        userText: String,
        repo: BookkeepingRepository,
        categories: List<CategoryEntity>,
        nowMillis: Long,
        zoneId: String,
        chatSessionId: Long,
        onlineProvider: AiProviderEntity?,
        allowNetwork: Boolean,
        accounts: List<PaymentAccountEntity> = emptyList(),
        ledgers: List<LedgerEntity> = emptyList(),
        platforms: List<PlatformEntity> = emptyList(),
        people: List<PersonEntity> = emptyList(),
        recentHistory: List<LlmHistoryTurn> = emptyList(),
        sendScopes: AiSendScopes = AiSendScopes(),
        onProgress: (AiProgressUpdate) -> Unit = {},
        llmCaller: (suspend (AiProviderEntity, String, String, List<LlmHistoryTurn>) -> LlmCallResult)? = null
    ): HarnessBridgeOutcome = handleWithPort(
        userText = userText,
        port = repo.asHarnessPort(localInput = !allowNetwork || onlineProvider == null),
        categories = categories,
        nowMillis = nowMillis,
        zoneId = zoneId,
        chatSessionId = chatSessionId,
        onlineProvider = onlineProvider,
        allowNetwork = allowNetwork,
        accounts = accounts,
        ledgers = ledgers,
        platforms = platforms,
        people = people,
        recentHistory = recentHistory,
        sendScopes = sendScopes,
        onProgress = onProgress,
        llmCaller = llmCaller
    )

    /** 仅在线工具查询模式：供查账路径在已配在线模型与授权时调用；模型不可用则返回 null 交给本地查询兜底。 */
    suspend fun handleOnlineQueryOrNull(
        userText: String,
        repo: BookkeepingRepository,
        categories: List<CategoryEntity>,
        nowMillis: Long,
        zoneId: String,
        chatSessionId: Long,
        onlineProvider: AiProviderEntity?,
        allowNetwork: Boolean,
        accounts: List<PaymentAccountEntity> = emptyList(),
        ledgers: List<LedgerEntity> = emptyList(),
        platforms: List<PlatformEntity> = emptyList(),
        people: List<PersonEntity> = emptyList(),
        recentHistory: List<LlmHistoryTurn> = emptyList(),
        sendScopes: AiSendScopes = AiSendScopes(),
        onProgress: (AiProgressUpdate) -> Unit = {},
        llmCaller: (suspend (AiProviderEntity, String, String, List<LlmHistoryTurn>) -> LlmCallResult)? = null
    ): HarnessBridgeOutcome? = handleOnlineQueryWithPortOrNull(
        userText = userText,
        port = repo.asHarnessPort(),
        categories = categories,
        nowMillis = nowMillis,
        zoneId = zoneId,
        chatSessionId = chatSessionId,
        onlineProvider = onlineProvider,
        allowNetwork = allowNetwork,
        accounts = accounts,
        ledgers = ledgers,
        platforms = platforms,
        people = people,
        recentHistory = recentHistory,
        sendScopes = sendScopes,
        onProgress = onProgress,
        llmCaller = llmCaller
    )

    internal suspend fun handleOnlineQueryWithPortOrNull(
        userText: String,
        port: HarnessExecutionPort,
        categories: List<CategoryEntity>,
        nowMillis: Long,
        zoneId: String,
        chatSessionId: Long,
        onlineProvider: AiProviderEntity?,
        allowNetwork: Boolean,
        accounts: List<PaymentAccountEntity> = emptyList(),
        ledgers: List<LedgerEntity> = emptyList(),
        platforms: List<PlatformEntity> = emptyList(),
        people: List<PersonEntity> = emptyList(),
        recentHistory: List<LlmHistoryTurn> = emptyList(),
        sendScopes: AiSendScopes = AiSendScopes(),
        onProgress: (AiProgressUpdate) -> Unit = {},
        llmCaller: (suspend (AiProviderEntity, String, String, List<LlmHistoryTurn>) -> LlmCallResult)? = null
    ): HarnessBridgeOutcome? {
        val grant = port.getLocalGrant() ?: return null
        if (!AiRequestPolicy.shouldCallOnline(onlineProvider, allowNetwork)) return null
        val session = LedgerHarnessSession(sessionId = "chat_$chatSessionId", authorization = grant)
        return runOnlineToolLoop(
            userText = userText,
            port = port,
            session = session,
            chatSessionId = chatSessionId,
            categories = categories,
            accounts = accounts,
            ledgers = ledgers,
            platforms = platforms,
            people = people,
            recentHistory = recentHistory,
            sendScopes = sendScopes,
            nowMillis = nowMillis,
            zoneId = zoneId,
            provider = onlineProvider!!,
            readOnly = true,
            onProgress = onProgress,
            llmCaller = llmCaller
        )
    }

    internal suspend fun handleWithPort(
        userText: String,
        port: HarnessExecutionPort,
        categories: List<CategoryEntity>,
        nowMillis: Long,
        zoneId: String,
        chatSessionId: Long,
        onlineProvider: AiProviderEntity?,
        allowNetwork: Boolean,
        accounts: List<PaymentAccountEntity> = emptyList(),
        ledgers: List<LedgerEntity> = emptyList(),
        platforms: List<PlatformEntity> = emptyList(),
        people: List<PersonEntity> = emptyList(),
        recentHistory: List<LlmHistoryTurn> = emptyList(),
        sendScopes: AiSendScopes = AiSendScopes(),
        onProgress: (AiProgressUpdate) -> Unit = {},
        llmCaller: (suspend (AiProviderEntity, String, String, List<LlmHistoryTurn>) -> LlmCallResult)? = null
    ): HarnessBridgeOutcome {
        val grant = port.getLocalGrant()
        if (grant == null) {
            val meta = AiTextMessagePayload(
                harnessReceipt = AiHarnessReceiptMeta(
                    status = "UNAUTHORIZED",
                    scopeLabel = "外部 AI 未开启"
                )
            )
            return HarnessBridgeOutcome(
                message = AiChatMessageEntity(
                    role = ChatRole.ASSISTANT,
                    content = "外部 AI 未开启，本次未执行。可在「AI 与语音」中开启，或主动改用本地指令。",
                    payloadType = ChatPayloadType.TEXT,
                    payloadJson = AiMessageCodec.encodeTextMeta(meta)
                )
            )
        }

        val session = LedgerHarnessSession(
            sessionId = "chat_$chatSessionId",
            authorization = grant
        )
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(ZoneId.of(zoneId)).toLocalDate()
        // 外部模型的失败结果直接交还用户，不重新解释原话。
        if (AiRequestPolicy.shouldCallOnline(onlineProvider, allowNetwork)) {
            val activeOnline = onlineProvider!!
            val online = runOnlineToolLoop(
                userText = userText,
                port = port,
                session = session,
                chatSessionId = chatSessionId,
                categories = categories,
                accounts = accounts,
                ledgers = ledgers,
                platforms = platforms,
                people = people,
                recentHistory = recentHistory,
                sendScopes = sendScopes,
                nowMillis = nowMillis,
                zoneId = zoneId,
                provider = activeOnline,
                onProgress = onProgress,
                llmCaller = llmCaller
            )
            return online ?: onlineFailure()
        }
        val local = AssetSnapshotTextParser.parse(userText, today)
        if (local is AssetSnapshotParseResult.Success) return snapshotDrafts(local.snapshots, localInput = true)
        if (local is AssetSnapshotParseResult.NeedsClarification) return buildErrorOutcome(local.reply, null)
        onProgress(AiProgressUpdate(AiProgressPhase.TOOL_CALL, "正在本机执行账本工具…"))
        AiAppTool.page(userText)?.let { AiAppTool.open(it) }?.let { return HarnessBridgeOutcome(it) }
        return runOffline(
            userText = userText,
            port = port,
            session = session,
            chatSessionId = chatSessionId,
            categories = categories,
            nowMillis = nowMillis,
            zoneId = zoneId
        )
    }

    /** 用户在原生确认弹窗中同意后，携带 confirmationId 重调执行器。 */
    suspend fun executeConfirmedDestructive(
        repo: BookkeepingRepository,
        pending: PendingHarnessCommand
    ): AiChatMessageEntity = executeConfirmedDestructiveWithPort(repo.asHarnessPort(), pending)

    internal suspend fun executeConfirmedDestructiveWithPort(
        port: HarnessExecutionPort,
        pending: PendingHarnessCommand
    ): AiChatMessageEntity {
        if (pending.plan.isNotEmpty()) {
            val results = port.executePlan(pending.session, pending.plan)
            val allUndoTokens = results.mapNotNull { it.undoToken?.takeIf(String::isNotBlank) }.distinct()
            val allSucceeded = results.isNotEmpty() && results.all { it.status == LedgerToolStatus.SUCCEEDED }
            val status = if (allSucceeded) {
                LedgerToolStatus.SUCCEEDED.name
            } else {
                results.firstOrNull { it.status != LedgerToolStatus.SUCCEEDED }?.status?.name ?: "FAILED"
            }
            val affectedCount = results.sumOf { r ->
                when {
                    r.changes.isNotEmpty() -> r.changes.size
                    r.status == LedgerToolStatus.SUCCEEDED -> 1
                    else -> 0
                }
            }
            val receipt = AiHarnessReceiptMeta(
                operationId = results.firstOrNull()?.operationId ?: pending.command.operationId,
                tool = if (results.size > 1) "PLAN" else results.firstOrNull()?.tool?.name ?: pending.command.tool.name,
                status = status,
                scopeLabel = pending.challenge.title,
                affectedCount = affectedCount,
                changes = results.flatMap { it.changes }.take(8).map { AiHarnessChangeItem(it.entityId, it.summary) },
                conflicts = results.flatMap { it.conflicts }.take(8).map { AiHarnessConflictItem(it.entityId, it.reason) },
                undoToken = allUndoTokens.lastOrNull(),
                undoTokens = allUndoTokens
            )
            val summary = results.joinToString("\n") { formatToolReply(it, "已完成", "未执行") }
                .ifBlank { "已完成多步操作。" }
            return AiChatMessageEntity(
                sessionId = pending.chatSessionId,
                role = ChatRole.ASSISTANT,
                content = summary,
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(harnessReceipt = receipt))
            )
        }
        val confirmOpId = "op_confirm_${UUID.randomUUID()}"
        val confirmId = pending.challenge.confirmationId
        val confirmedCommand: LedgerToolCommand = when (val cmd = pending.command) {
            is PurgeTrashCommand -> cmd.copy(operationId = confirmOpId, confirmationId = confirmId)
            is RollbackCheckpointCommand -> cmd.copy(operationId = confirmOpId, confirmationId = confirmId)
            is ManageAssetCommand -> cmd.copy(operationId = confirmOpId, confirmationId = confirmId)
            is ManageRecurringCommand -> cmd.copy(operationId = confirmOpId, confirmationId = confirmId)
            is ManageTemplateCommand -> cmd.copy(operationId = confirmOpId, confirmationId = confirmId)
            is ManageEventCommand -> cmd.copy(operationId = confirmOpId, confirmationId = confirmId)
            is ManageCatalogCommand -> cmd.copy(operationId = confirmOpId, confirmationId = confirmId)
            else -> cmd
        }
        val result = port.execute(pending.session, confirmedCommand)
        val receipt = toReceiptMeta(result, scopeLabel = pending.challenge.title)
        val text = formatToolReply(result, defaultSuccess = "已完成确认操作。", defaultFail = "操作未执行。")
        return AiChatMessageEntity(
            sessionId = pending.chatSessionId,
            role = ChatRole.ASSISTANT,
            content = text,
            payloadType = ChatPayloadType.TEXT,
            payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(harnessReceipt = receipt))
        )
    }

    internal data class HarnessUndoBatchOutcome(
        val status: LedgerToolStatus,
        val undoneTokens: List<String>,
        val remainingTokens: List<String>,
        val changesCount: Int,
        val conflicts: List<com.tuanji.bookkeeping.domain.LedgerConflict>,
        val canPartiallyUndo: Boolean,
        val summary: String
    ) {
        val allSucceeded: Boolean get() = status == LedgerToolStatus.SUCCEEDED && remainingTokens.isEmpty()
    }

    /** 兼容单/多 undoToken 的撤销：多步计划按逆序逐个撤销，遇冲突保留未撤令牌以支持后续处理。 */
    suspend fun executeUndoBatch(
        repo: BookkeepingRepository,
        chatSessionId: Long,
        undoTokens: List<String>,
        skipConflicts: Boolean
    ): HarnessUndoBatchOutcome = executeUndoBatchWithPort(
        port = repo.asHarnessPort(localInput = true),
        chatSessionId = chatSessionId,
        undoTokens = undoTokens,
        skipConflicts = skipConflicts
    )

    internal suspend fun executeUndoBatchWithPort(
        port: HarnessExecutionPort,
        chatSessionId: Long,
        undoTokens: List<String>,
        skipConflicts: Boolean
    ): HarnessUndoBatchOutcome {
        val tokens = undoTokens.filter { it.isNotBlank() }.distinct()
        if (tokens.isEmpty()) {
            return HarnessUndoBatchOutcome(
                status = LedgerToolStatus.REJECTED,
                undoneTokens = emptyList(),
                remainingTokens = emptyList(),
                changesCount = 0,
                conflicts = emptyList(),
                canPartiallyUndo = false,
                summary = "没有可撤销的操作记录"
            )
        }
        if (tokens.size == 1) {
            val single = executeUndoWithPort(port, chatSessionId, tokens.single(), skipConflicts)
            val ok = single.status == LedgerToolStatus.SUCCEEDED
            return HarnessUndoBatchOutcome(
                status = single.status,
                undoneTokens = if (ok) tokens else emptyList(),
                remainingTokens = if (ok) emptyList() else tokens,
                changesCount = single.changes.size,
                conflicts = single.conflicts,
                canPartiallyUndo = single.canPartiallyUndo,
                summary = single.message ?: if (ok) "已撤销本次变更" else "撤销失败"
            )
        }
        val undone = mutableListOf<String>()
        var totalChanges = 0
        val reversed = tokens.asReversed()
        for ((idx, token) in reversed.withIndex()) {
            val res = executeUndoWithPort(port, chatSessionId, token, skipConflicts)
            if (res.status == LedgerToolStatus.SUCCEEDED) {
                undone += token
                totalChanges += res.changes.size
            } else {
                val remaining = reversed.drop(idx).asReversed()
                val prefix = if (undone.isNotEmpty()) "已撤销 ${undone.size} 步，其余 ${remaining.size} 步未撤销：" else ""
                return HarnessUndoBatchOutcome(
                    status = res.status,
                    undoneTokens = undone.toList(),
                    remainingTokens = remaining,
                    changesCount = totalChanges,
                    conflicts = res.conflicts,
                    canPartiallyUndo = res.canPartiallyUndo,
                    summary = "$prefix${res.message ?: "撤销被拦截"}"
                )
            }
        }
        return HarnessUndoBatchOutcome(
            status = LedgerToolStatus.SUCCEEDED,
            undoneTokens = undone.toList(),
            remainingTokens = emptyList(),
            changesCount = totalChanges,
            conflicts = emptyList(),
            canPartiallyUndo = false,
            summary = "已逆序撤销全部 ${undone.size} 步变更"
        )
    }

    /** 整批撤销或跳过冲突行部分撤销。 */
    suspend fun executeUndo(
        repo: BookkeepingRepository,
        chatSessionId: Long,
        undoToken: String,
        skipConflicts: Boolean
    ): LedgerToolResult = executeUndoWithPort(repo.asHarnessPort(localInput = true), chatSessionId, undoToken, skipConflicts)

    internal suspend fun executeUndoWithPort(
        port: HarnessExecutionPort,
        chatSessionId: Long,
        undoToken: String,
        skipConflicts: Boolean
    ): LedgerToolResult {
        val grant = port.getLocalGrant()
            ?: return LedgerToolResult(
                operationId = "op_undo_${UUID.randomUUID()}",
                tool = LedgerToolName.UNDO_OPERATION,
                status = LedgerToolStatus.REJECTED,
                errorCode = "UNAUTHORIZED",
                message = "当前操作未获授权。"
            )
        val session = LedgerHarnessSession(sessionId = "chat_$chatSessionId", authorization = grant)
        return port.execute(
            session = session,
            command = UndoOperationCommand(
                operationId = "op_undo_${UUID.randomUUID()}",
                undoToken = undoToken,
                conflictPolicy = if (skipConflicts) UndoConflictPolicy.SKIP_CONFLICTS else UndoConflictPolicy.ABORT_ON_CONFLICT
            )
        )
    }

    // === 在线受控 JSON 工具回路（兼容 OpenAI/Anthropic 与回环模拟服务） ===

    private suspend fun runOnlineToolLoop(
        userText: String,
        port: HarnessExecutionPort,
        session: LedgerHarnessSession,
        chatSessionId: Long,
        categories: List<CategoryEntity>,
        accounts: List<PaymentAccountEntity>,
        ledgers: List<LedgerEntity>,
        platforms: List<PlatformEntity>,
        people: List<PersonEntity>,
        recentHistory: List<LlmHistoryTurn>,
        sendScopes: AiSendScopes,
        nowMillis: Long,
        zoneId: String,
        provider: AiProviderEntity,
        readOnly: Boolean = false,
        onProgress: (AiProgressUpdate) -> Unit,
        llmCaller: (suspend (AiProviderEntity, String, String, List<LlmHistoryTurn>) -> LlmCallResult)?
    ): HarnessBridgeOutcome? {
        val today = FormatUtils.formatFullDate(nowMillis)
        val systemPrompt = buildOnlineHarnessPrompt(
            today = today,
            zoneId = zoneId,
            categories = categories,
            accounts = accounts,
            ledgers = ledgers,
            platforms = platforms,
            people = people,
            sendScopes = sendScopes
        )
        val history = if (sendScopes.sendHistory) recentHistory.takeLast(6).toMutableList() else mutableListOf()
        var currentInput = userText
        val staged = mutableListOf<LedgerToolCommand>()
        var lastResult: LedgerToolResult? = null
        var lastCommandWasReadOnly = false
        var hasSuccessfulLocalWrite = false
        var lastLedgerQuery: LedgerQueryPayload? = null
        val appOnly = AiAppTool.page(userText) != null
        val mergeOnly = accountMergeRegex.containsMatchIn(userText)
        val snapshotOnly = AssetSnapshotTextParser.isRequest(userText)
        val requestedAction = spokenAction(userText)
        val explicitWrite = !readOnly && requestsChange(userText, recentHistory)
        val multiAction = Regex("然后|再把|再将|并且|同时|顺便|接着|(?:再|并|以及|和|[，,；;、])(?:帮我)?(?:改|新建|建|更新|添加|删|移|清|恢复|撤销|设置|合并)").containsMatchIn(userText)
        var lastScope = ""
        var totalUsage: AiUsageMetrics? = null
        val turnRunId = UUID.randomUUID().toString().replace("-", "").take(12)

        for (step in 1..MAX_ONLINE_TOOL_STEPS) {
            onProgress(
                AiProgressUpdate(
                    phase = AiProgressPhase.THINKING,
                    label = if (step == 1) "正在规划账本操作…" else "第 $step 步 · 正在核对下一步操作…",
                    stepIndex = step,
                    stepTotal = MAX_ONLINE_TOOL_STEPS
                )
            )
            if (port.getLocalGrant() != session.authorization) return onlineFailure()
            val call = if (llmCaller != null) {
                llmCaller(provider, systemPrompt, currentInput, history.toList())
            } else {
                LlmHttpClient.chatCompletionStreaming(
                    provider = provider,
                    systemPrompt = systemPrompt,
                    userText = currentInput,
                    maxTokens = AiPromptBuilder.harnessMaxTokens(provider),
                    history = history.toList(),
                    timeoutMs = 90_000,
                    onReasoning = {
                        onProgress(
                            AiProgressUpdate(
                                phase = AiProgressPhase.THINKING,
                                label = "第 $step 步 · 深度思考中…",
                                stepIndex = step,
                                stepTotal = MAX_ONLINE_TOOL_STEPS
                            )
                        )
                    },
                    onDelta = {}
                )
            }
            totalUsage = mergeUsage(totalUsage, call.usage)
            if (!call.success) return onlineFailure()
            val envelope = runCatching { parseModelEnvelope(call.text) }.getOrNull() ?: return onlineFailure()
            when (envelope) {
                is ModelEnvelope.Final -> {
                    onProgress(AiProgressUpdate(AiProgressPhase.COMMITTING, "正在整理最终结果…"))
                    if (staged.isNotEmpty()) return finishWrites(staged, port, session, chatSessionId, totalUsage, lastScope, categories)
                    val receipt = lastResult?.let { toReceiptMeta(it, lastScope) }
                    if (lastResult == null && envelope.reply.isBlank()) return onlineFailure()
                    if (appOnly || (explicitWrite && !hasSuccessfulLocalWrite && (lastResult == null || claimsWrite(envelope.reply)))) {
                        return buildErrorOutcome("尚未执行更改。请核对目标和操作后重试。", totalUsage)
                    }
                    // 所有写入均由本机产生回执。模型只能解释查询、提问或说明能力边界。
                    if (!hasSuccessfulLocalWrite && claimsWrite(envelope.reply)) {
                        return buildErrorOutcome("尚未执行更改。请核对目标和操作后重试。", totalUsage)
                    }
                    val isOnlineReadOnly = lastResult != null && lastCommandWasReadOnly && !hasSuccessfulLocalWrite
                    val meta = AiTextMessagePayload(
                        usage = totalUsage,
                        harnessReceipt = receipt,
                        onlineReadOnly = isOnlineReadOnly
                    )
                    return HarnessBridgeOutcome(
                        message = AiChatMessageEntity(
                            role = ChatRole.ASSISTANT,
                            content = envelope.reply.ifBlank {
                                lastResult?.let { formatToolReply(it, defaultSuccess = "已完成整本整理检查。", defaultFail = "操作未执行。") }
                                    ?: "已完成整本整理检查。"
                            },
                            payloadType = ChatPayloadType.TEXT,
                            payloadJson = AiMessageCodec.encodeTextMeta(meta)
                        ),
                        answeredWithoutTools = readOnly && lastResult == null
                    )
                }
                is ModelEnvelope.ToolCall -> {
                    if (envelope.tool == "MANAGE_APP") {
                        if (requestedAction != null) return onlineFailure()
                        if (staged.isNotEmpty() || lastResult != null || readOnly || multiAction || mergeOnly || snapshotOnly) return onlineFailure()
                        val month = java.time.YearMonth.from(java.time.Instant.ofEpochMilli(nowMillis).atZone(ZoneId.of(zoneId)))
                        val reply = AiAppTool.decode(envelope.args, userText, month, totalUsage)
                            ?: return buildErrorOutcome("没有更改设置。请单独说明希望调整的项目和目标值。", totalUsage)
                        return HarnessBridgeOutcome(reply)
                    }
                    if (appOnly) return buildErrorOutcome("设置请求没有执行，账本未更改。请核对目标后重试。", totalUsage)
                    val clientOpId = "op_s${chatSessionId}_${turnRunId}_$step"
                    val command = decodeToolCommand(envelope.tool, clientOpId, envelope.args, zoneId, categories, lastLedgerQuery)
                        ?: return buildErrorOutcome("模型生成的整理命令参数无效，未执行任何修改。", totalUsage)
                    if (mergeOnly && (command !is ManageCatalogCommand || command.kind != CatalogToolKind.ACCOUNT ||
                            command.action !in setOf(CatalogToolAction.LIST, CatalogToolAction.MERGE))) {
                        return buildErrorOutcome("请说明要合并的账户与最后保留的账户。没有修改流水。", totalUsage)
                    }
                    val readingAccounts = command is ManageCatalogCommand && command.action == CatalogToolAction.LIST &&
                        command.kind == CatalogToolKind.ACCOUNT && sendScopes.sendAccounts
                    val draftingSnapshot = command is ManageAssetCommand && command.action == AssetToolAction.CREATE_SNAPSHOT
                    if (snapshotOnly && !readingAccounts && !draftingSnapshot) {
                        return buildErrorOutcome("请补充每期盘点日期和各账户余额。", totalUsage)
                    }
                    if (command.risk != LedgerOperationRisk.READ_ONLY && !explicitWrite) {
                        return buildErrorOutcome("本次请求未授权修改，未写入任何数据。", totalUsage)
                    }
                    if (command.risk != LedgerOperationRisk.READ_ONLY && requestedAction != null &&
                        (!requestedAction.allows(command) || staged.isNotEmpty())) {
                        return buildErrorOutcome("操作与请求不一致，未执行更改。请单独说明要处理的项目。", totalUsage)
                    }
                    if (command is ManageAssetCommand && command.action == AssetToolAction.CREATE_SNAPSHOT)
                        return modelSnapshots(envelope.args, today, totalUsage)
                    val toolLabel = toolDisplayLabel(command.tool)
                    onProgress(
                        AiProgressUpdate(
                            phase = AiProgressPhase.TOOL_CALL,
                            label = "第 $step 步 · $toolLabel…",
                            stepIndex = step,
                            stepTotal = MAX_ONLINE_TOOL_STEPS
                        )
                    )
                    if (command is ManageCatalogCommand && !sendScopes.allows(command.kind)) {
                        return buildErrorOutcome("该目录未获外发授权，请检查隐私设置。", totalUsage)
                    }
                    if (command.risk == LedgerOperationRisk.REVERSIBLE) {
                        if (!multiAction && (command is BulkEditCommand || command is DeleteToTrashCommand || command is RestoreTransactionCommand ||
                            command is UpdateTransactionCommand || command is UndoOperationCommand || command is CreateTransactionCommand)) {
                            return finishWrites(staged + command, port, session, chatSessionId, totalUsage, lastScope, categories)
                        }
                        staged += command
                        history += LlmHistoryTurn("user", currentInput)
                        history += LlmHistoryTurn("assistant", call.text.trim())
                        currentInput = "该动作已加入计划，尚未执行。继续添加尚未计划的动作，全部列出后返回 final。不要重复调用。"
                        continue
                    }
                    if ((staged.isNotEmpty() || multiAction) && command.risk == LedgerOperationRisk.DESTRUCTIVE) {
                        return buildErrorOutcome("高风险操作请单独发送，原计划未执行。", totalUsage)
                    }
                    val result = port.execute(session, command)
                    lastResult = result
                    if (result.tool == LedgerToolName.QUERY_LEDGER) lastLedgerQuery = result.queryPayload
                    result.queryPayload?.scopeLabel?.takeIf { it.isNotBlank() }?.let { lastScope = it }
                    if (result.status == LedgerToolStatus.REQUIRES_CONFIRMATION && result.confirmation != null) {
                        val challenge = result.confirmation!!
                        val receipt = toReceiptMeta(result, challenge.title)
                        return HarnessBridgeOutcome(
                            message = AiChatMessageEntity(
                                role = ChatRole.ASSISTANT,
                                content = "${challenge.title}：${challenge.summary}",
                                payloadType = ChatPayloadType.TEXT,
                                payloadJson = AiMessageCodec.encodeTextMeta(
                                    AiTextMessagePayload(usage = totalUsage, harnessReceipt = receipt)
                                )
                            ),
                            pendingConfirmation = PendingHarnessCommand(session, command, challenge, chatSessionId)
                        )
                    }
                    if (result.status != LedgerToolStatus.SUCCEEDED) return buildErrorOutcome(result.message ?: "执行失败", totalUsage)
                    if (command.risk == LedgerOperationRisk.READ_ONLY) {
                        lastCommandWasReadOnly = true
                    } else {
                        lastCommandWasReadOnly = false
                        hasSuccessfulLocalWrite = true
                    }
                    if (!sendScopes.canShareSummary(command)) {
                        if (staged.isNotEmpty()) return onlineFailure()
                        return buildCapabilityOutcome(result, command, session, chatSessionId, toolLabel, totalUsage)
                    }
                    history += LlmHistoryTurn("user", currentInput)
                    history += LlmHistoryTurn("assistant", call.text.trim())
                    currentInput = "【本机工具回执】\n${encodeMinimalToolResult(result, sendScopes)}\n请根据以上真实回执继续下一步 tool_call 或返回 final 结论。"
                }
            }
        }
        if (staged.isNotEmpty()) return onlineFailure()
        val fallback = lastResult ?: return onlineFailure()
        val receipt = toReceiptMeta(fallback, lastScope)
        return HarnessBridgeOutcome(
            message = AiChatMessageEntity(
                role = ChatRole.ASSISTANT,
                content = formatToolReply(fallback, defaultSuccess = "已完成本轮工具执行，请核对下方回执。", defaultFail = "操作未执行。"),
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(
                    AiTextMessagePayload(
                        usage = totalUsage,
                        harnessReceipt = receipt,
                        onlineReadOnly = lastCommandWasReadOnly && !hasSuccessfulLocalWrite
                    )
                )
            )
        )
    }

    private fun AiSendScopes.allows(kind: CatalogToolKind) = when (kind) {
        CatalogToolKind.CATEGORY -> sendCategories
        CatalogToolKind.ACCOUNT -> sendAccounts
        CatalogToolKind.PLATFORM -> sendPlatforms
        CatalogToolKind.LEDGER -> sendLedgers
        CatalogToolKind.PERSON -> sendPeople
    }

    private val pureQuestionPrefixRegex = Regex("""怎么|如何|是否|要不要|该不该|是不是(?:要|已经|可以)|有没有|假如|如果|假设|举例|先看|试算""")
    private val capabilityQuestionRegex = Regex(
        """^(?:请问)?(?:你)?(?:能不?能|可不可以|可以|能否|支持)(?:支持)?(?:直接|帮我)?(?:删除|删掉|修改|编辑|清空|恢复|合并|归档|新建|创建|添加|撤销|记|管理)(?:账单|流水|记录|分类|账户|账本|订阅|模板|周期账单|活动)?[吗么呢？?。！!]*$"""
    )
    private val statusQuestionRegex = Regex(
        """(?:删掉?|改|清空|恢复|合并|入账|记|更新|归档|撤销|取消|设置)(?:了|过|好|完|成功)(?:吗|没|没有)[？?。！!]*$"""
    )
    private val politeRequestPattern = Regex(
        """(?:(?:帮我|请|麻烦|能|能否|能不能|可以)(?:帮我|替我)?(?:把|将).{1,40}(?:改成|改为|改到|调整|修改|更新|清空|删除|删了|删掉|移除|移入|移到|扔进|清除|恢复|合并|合成|归类|归到|归档|停用|重命名|重写)|(?:帮我|请|麻烦)(?:把|将)?.{0,40}(?:改成|改为|改到|调整|修改|更新|清空|删除|删了|删掉|移除|移入|移到|扔进|清除|恢复|合并|合成|归类|归到|新增|添加|新建|创建|记录|记一|记入|设置|设为|归档|停用|跳过|发起|结清|结算|套用|回滚|还原|重命名|重写)).*?(?:好吗|行吗|可以吗|吗|么|好不好|行不行)?[？?。！!]*$"""
    )
    private val otherScopeExclusionRegex = Regex(
        """[，,；;]\s*(?:不要|不用|别|勿)(?:删|删除|删掉|改|修改|动|影响|碰)(?:其他的?|别的|其他账单|其余的?|剩下的?|外面的?)[。！!？?]*$"""
    )
    private val scheduleNoImmediateDebitRegex = Regex(
        """[，,]别(?:现在|直接|今天|就)*(?:扣钱|扣款|记成今天的消费|入账)[。！! ]*$"""
    )
    private val refundNotIncomeClauseRegex = Regex(
        """[，,；;]\s*(?:不要|别|勿)记成收入[。！!？?]*$"""
    )
    private val prohibitionRegex = Regex(
        """请勿|不准|别帮|暂不|(?:^|[，,；;。！!\s])(?:不要|不用|别)(?:帮我|替我)?(?:把|将|删|删除|删掉|改|修改|动|移|清|记|入账|合并|恢复|取消|撤销|执行|操作|处理|设置|归档|停用|退|退款|报销|选|选择)"""
    )
    private val assistantClarifyHintRegex = Regex(
        """哪一?笔|哪一?条|哪一?个|请(?:说明|确认|选择|补充|告诉我|指定)|候选|匹配.{0,8}多笔|命中\s*\d+\s*笔|(?:^|\n)\s*[1-9][.、）)]"""
    )
    private val shortFollowUpReferenceRegex = Regex(
        """^(?:我选|选|就|要|确认|改|删|用|是)?(?:第)?[1-9一二三四五六七八九十](?:个|笔|条|项|号)?$|^(?:就|选|要|是)?(?:这|那)?(?:一)?(?:笔|条|个)$|^(?:就|选|要|是)?(?:\d+(?:\.\d{1,2})?\s*(?:块|元|块钱|圆)|今天|昨天|前天|\d{1,2}[-/.月]\d{1,2}[日号]?|[^\s？?！!。，,]{1,10})(?:的)?(?:那|这)?一?(?:笔|条|个)$"""
    )

    /** 上一轮助手列出候选或追问目标时，识别用户的简短指代回复（如“第一笔”“35元那笔”）。 */
    internal fun isFollowUpReference(text: String, recentHistory: List<LlmHistoryTurn>): Boolean {
        val lastAssistant = recentHistory.lastOrNull()?.takeIf { it.role == "assistant" }?.text ?: return false
        if (!assistantClarifyHintRegex.containsMatchIn(lastAssistant)) return false
        val compact = text.trim().trimEnd('。', '！', '!').replace(Regex("""\s+"""), "")
        if (compact.isEmpty() || compact.length > 24) return false
        if (prohibitionRegex.containsMatchIn(compact) || pureQuestionPrefixRegex.containsMatchIn(compact)) return false
        if (compact.contains('？') || compact.contains('?') || compact.endsWith("吗")) return false
        return RefundFlow.selectionIndex(compact) != null || shortFollowUpReferenceRegex.matches(compact)
    }

    internal fun requestsChange(text: String, recentHistory: List<LlmHistoryTurn> = emptyList()): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        // 先剥离“，不要删其他的”“，别记成收入”等局部范围/方向保护子句，再优先拦截强禁止与纯询问。
        val core = trimmed
            .replace(otherScopeExclusionRegex, "")
            .replace(scheduleNoImmediateDebitRegex, "")
            .replace(refundNotIncomeClauseRegex, "")
            .trim()
        if (core.isEmpty()) return false
        if (prohibitionRegex.containsMatchIn(core)) return false
        if (pureQuestionPrefixRegex.containsMatchIn(core)) return false
        if (capabilityQuestionRegex.matches(core)) return false
        if (statusQuestionRegex.containsMatchIn(core)) return false
        if (candidateSelectionRegex.containsMatchIn(core)) return true
        if (TurnPlanner.isRefundRequest(core)) return true
        if (isFollowUpReference(core, recentHistory)) return true
        val hasQuestionTone = core.contains('？') || core.contains('?') || Regex("""吗[。！!？?]*$""").containsMatchIn(core)
        if (hasQuestionTone) {
            return politeRequestPattern.containsMatchIn(core)
        }
        val action = spokenAction(core)
        if (action != null) {
            return !Regex("别|不(?!变)|假如|如果|举例|假设|先看|试算").containsMatchIn(core) &&
                (action == SpokenAction.CANCEL_SCHEDULE || !core.contains("取消"))
        }
        if (accountMergeRegex.containsMatchIn(core) && core.contains("并到")) return !core.contains("别")
        return AssetSnapshotTextParser.isRequest(core) || Regex(
            "改成|改为|改到|调整|修改|更新|清空|删除|删了|删掉|移除|移入|移到|扔进|清除|恢复|合并|合成|撤销|归类|归到|新增|添加|新建|创建|建[个一]|记录|记一|记入|设置|设为|建.*分类|归档|停用|使用一次|打卡|加一|跳过|确认|发起|结清|结算|套用|应用模板|回滚|还原|重命名|重写|保存.*快照|购买"
        ).containsMatchIn(core)
    }

    private fun AiSendScopes.canShareSummary(command: LedgerToolCommand): Boolean = when (command) {
        is ManageAssetCommand -> sendAnalysisExtras && sendAccounts
        is ManageMemoryCommand -> false
        is ManageEventCommand -> sendPeople && sendAnalysisExtras
        is ManageRecurringCommand, is ManageTemplateCommand -> sendCategories && sendAccounts && sendMerchants && sendLedgers
        is ManageCatalogCommand -> allows(command.kind)
        else -> true
    }

    private fun affected(command: LedgerToolCommand) = when (command) {
        is BulkEditCommand -> when (val target = command.target) {
            is BulkTarget.ExactRows -> target.targets.size
            is BulkTarget.Snapshot -> target.ref.expectedCount
        }
        is DeleteToTrashCommand -> command.targets.size
        is RestoreTransactionCommand -> command.stableIds.size
        else -> 1
    }

    private fun describe(command: LedgerToolCommand, categories: List<CategoryEntity>): String {
        val detail = when (command) {
            is BulkEditCommand -> buildList {
                val patch = command.patch
                (patch.categoryId as? FieldUpdate.Set)?.value?.let { id ->
                    add("分类改为 " + (categories.find { it.id == id }?.name ?: id))
                }
                (patch.amountCents as? FieldUpdate.Set)?.value?.let { add("金额改为 " + FormatUtils.formatYuan(it)) }
                if (patch.note !is FieldUpdate.Unchanged) add("备注改为 " + ((patch.note as? FieldUpdate.Set)?.value ?: "空"))
                if (patch.merchant !is FieldUpdate.Unchanged) add("商户改为 " + ((patch.merchant as? FieldUpdate.Set)?.value ?: "空"))
            }.joinToString("，")
            is ManageCatalogCommand -> listOf(command.name, command.newName).filter { it.isNotBlank() }.joinToString(" → ")
            is ManageAssetCommand -> command.name
            is ManageTemplateCommand -> command.name
            is ManageRecurringCommand -> command.name
            is ManageEventCommand -> command.title
            else -> ""
        }
        return (toolDisplayLabel(command.tool) + " " + detail).trim()
    }

    private suspend fun finishWrites(
        commands: List<LedgerToolCommand>, port: HarnessExecutionPort, session: LedgerHarnessSession,
        chatSessionId: Long, usage: AiUsageMetrics?, scope: String, categories: List<CategoryEntity>
    ): HarnessBridgeOutcome {
        val command = commands.first()
        val count = commands.sumOf { affected(it) }
        if (commands.size > 1 || count > 1) {
            if (commands.size > 1 && commands.any { it is ManageMemoryCommand || it is CreateCheckpointCommand || it is UndoOperationCommand }) {
                return buildErrorOutcome("记忆、检查点与撤销请单独操作。原计划未执行。", usage)
            }
            val title = if (commands.size > 1) "确认执行 ${commands.size} 步操作" else "确认处理 $count 笔记录"
            val summary = (listOf(scope) + commands.mapIndexed { i, c -> "${i + 1}. ${describe(c, categories)}" })
                .filter(String::isNotBlank).joinToString("\n")
            val challenge = ConfirmationChallenge(UUID.randomUUID().toString(), title, summary, count, false)
            val receipt = AiHarnessReceiptMeta(operationId = command.operationId, tool = command.tool.name,
                status = "REQUIRES_CONFIRMATION", scopeLabel = title, affectedCount = count)
            return HarnessBridgeOutcome(
                AiChatMessageEntity(role = ChatRole.ASSISTANT, content = "待确认，尚未执行\n$summary",
                    payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(usage = usage, harnessReceipt = receipt))),
                PendingHarnessCommand(session, command, challenge, chatSessionId, commands.takeIf { it.size > 1 }.orEmpty())
            )
        }
        // 只有本地执行回执能声明成功。提交后不再发起可能超时的模型请求。
        val result = port.execute(session, command)
        return buildCapabilityOutcome(result, command, session, chatSessionId, scope.ifBlank { toolDisplayLabel(command.tool) }, usage)
    }

    private fun toolDisplayLabel(tool: LedgerToolName): String = when (tool) {
        LedgerToolName.QUERY_LEDGER -> "查询账单明细"
        LedgerToolName.GET_TRANSACTION -> "读取单笔账单详情"
        LedgerToolName.CREATE_TRANSACTION -> "创建账单记录"
        LedgerToolName.UPDATE_TRANSACTION -> "更新单笔账单"
        LedgerToolName.BULK_EDIT -> "批量修改账单"
        LedgerToolName.DELETE_TO_TRASH -> "移入回收站"
        LedgerToolName.RESTORE_TRANSACTION -> "恢复回收站账单"
        LedgerToolName.PURGE_TRASH -> "校验清空回收站"
        LedgerToolName.CREATE_CHECKPOINT -> "创建账本安全检查点"
        LedgerToolName.ROLLBACK_CHECKPOINT -> "校验回滚检查点"
        LedgerToolName.UNDO_OPERATION -> "撤销上一批操作"
        LedgerToolName.IMPORT_CSV -> "导入账单记录"
        LedgerToolName.RECONCILE -> "核对账单重复与异常"
        LedgerToolName.MANAGE_MEMORY -> "更新个人记账习惯"
        LedgerToolName.MANAGE_CATALOG -> "管理分类、账户与账本"
        LedgerToolName.MANAGE_ASSET -> "处理资产盘点与订阅折旧"
        LedgerToolName.MANAGE_RECURRING -> "处理周期固定账单"
        LedgerToolName.MANAGE_TEMPLATE -> "管理快捷记账模板"
        LedgerToolName.MANAGE_EVENT -> "处理 AA 与报销事件"
        LedgerToolName.RUN_SELF_CHECK -> "运行整本账本自检"
    }

    // === 离线通用结构化整理与全项目能力确定性解析（无网络同样完整走 LocalLedgerHarnessExecutor） ===

    private suspend fun runOffline(
        userText: String,
        port: HarnessExecutionPort,
        session: LedgerHarnessSession,
        chatSessionId: Long,
        categories: List<CategoryEntity>,
        nowMillis: Long,
        zoneId: String
    ): HarnessBridgeOutcome {
        val text = userText.trim()

        if (purgeTrashRegex.containsMatchIn(text)) {
            val cmd = PurgeTrashCommand(operationId = "op_purge_${UUID.randomUUID()}", purgeAll = true)
            val result = port.execute(session, cmd)
            return buildCapabilityOutcome(result, cmd, session, chatSessionId, defaultScope = "清空回收站")
        }

        if (selfCheckRegex.containsMatchIn(text)) {
            val cmd = RunSelfCheckCommand(operationId = "op_selfcheck_${UUID.randomUUID()}")
            val result = port.execute(session, cmd)
            return buildCapabilityOutcome(result, cmd, session, chatSessionId, defaultScope = "账本结构自检")
        }

        if (checkpointRegex.containsMatchIn(text)) {
            val label = text
                .replace(Regex("""^(?:请|帮我|麻烦)?\s*(?:创建|做一?个?|生成|建立|保存|新建)?\s*(?:安全快照|安全检查点|备份检查点|检查点|快照)\s*[：:\s]*"""), "")
                .trim()
                .trimEnd('。', '！', '!')
                .ifBlank { "手动安全检查点" }
            val cmd = CreateCheckpointCommand(operationId = "op_cp_${UUID.randomUUID()}", label = label)
            val result = port.execute(session, cmd)
            return buildCapabilityOutcome(result, cmd, session, chatSessionId, defaultScope = "安全检查点")
        }

        // 确定性只读列表与简单指令
        if (listVerbRegex.containsMatchIn(text)) {
            if (text.contains("模板")) {
                val cmd = ManageTemplateCommand(operationId = "op_tpl_list_${UUID.randomUUID()}", action = TemplateToolAction.LIST)
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "常用模板")
            }
            if (text.contains("周期") || text.contains("定期账单")) {
                val cmd = ManageRecurringCommand(operationId = "op_rec_list_${UUID.randomUUID()}", action = RecurringToolAction.LIST)
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "周期账单")
            }
            if (text.contains("盘点") || text.contains("资产快照")) {
                val cmd = ManageAssetCommand(operationId = "op_snap_list_${UUID.randomUUID()}", action = AssetToolAction.LIST_SNAPSHOTS)
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "资产盘点")
            }
            if (text.contains("订阅") || text.contains("耐用") || text.contains("大件")) {
                val cmd = ManageAssetCommand(operationId = "op_item_list_${UUID.randomUUID()}", action = AssetToolAction.LIST_ITEMS)
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "订阅与物品")
            }
            if (text.contains("AA", ignoreCase = true) || text.contains("活动账") || text.contains("分摊活动")) {
                val cmd = ManageEventCommand(operationId = "op_ev_list_${UUID.randomUUID()}", action = EventToolAction.LIST)
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "AA 活动")
            }
            inferCatalogKind(text)?.let { kind ->
                val rootKind = when {
                    text.contains("收入") -> LedgerRootKind.INCOME
                    text.contains("不计收支") -> LedgerRootKind.EXCLUDED
                    text.contains("支出") -> LedgerRootKind.EXPENSE
                    else -> null
                }
                val cmd = ManageCatalogCommand(
                    operationId = "op_cat_list_${UUID.randomUUID()}",
                    action = CatalogToolAction.LIST,
                    kind = kind,
                    rootKind = rootKind
                )
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "目录查询")
            }
        }

        // 账户合并必须明确保留账户，且在执行器中再次原生确认。
        if (text.contains("合并") && (text.contains("账户") || text.contains("银行卡") || text.contains("卡片"))) {
            return buildErrorOutcome(
                "账户合并会把流水和转账指向同一个账户，并归档其余账户。请明确写出“保留哪张卡”，例如“合并账户 A 和 B，保留 A”。",
                null
            )
        }

        // 物品使用次数 +1
        incrementUseRegex.find(text)?.let { m ->
            val itemName = m.groupValues[1].trim()
            if (itemName.isNotEmpty()) {
                val cmd = ManageAssetCommand(
                    operationId = "op_item_use_${UUID.randomUUID()}",
                    action = AssetToolAction.INCREMENT_USE,
                    name = itemName
                )
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "物品使用打卡")
            }
        }

        // 套用常用模板秒记
        if (text.contains("模板") && Regex("""套用|应用|使用|秒记""").containsMatchIn(text)) {
            val name = applyTemplateRegex.find(text)?.groupValues?.get(1)?.trim().orEmpty()
            if (name.isNotEmpty()) {
                val cmd = ManageTemplateCommand(
                    operationId = "op_tpl_apply_${UUID.randomUUID()}",
                    action = TemplateToolAction.APPLY,
                    name = name
                )
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "套用模板")
            }
        }

        // 简单目录新建/归档
        createCatalogRegex.find(text)?.let { m ->
            val kind = inferCatalogKind(m.groupValues[2])
            val name = m.groupValues[3].trim()
            if (kind != null && name.isNotEmpty()) {
                val rootKind = when (m.groupValues[1]) {
                    "收入" -> LedgerRootKind.INCOME
                    "不计收支" -> LedgerRootKind.EXCLUDED
                    "支出" -> LedgerRootKind.EXPENSE
                    else -> null
                }
                val cmd = ManageCatalogCommand(
                    operationId = "op_cat_add_${UUID.randomUUID()}",
                    action = CatalogToolAction.CREATE,
                    kind = kind,
                    name = name,
                    rootKind = rootKind
                )
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "目录管理")
            }
        }

        archiveCatalogRegex.find(text)?.let { m ->
            val kind = inferCatalogKind(m.groupValues[1])
            val name = m.groupValues[2].trim()
            if (kind != null && name.isNotEmpty()) {
                val cmd = ManageCatalogCommand(
                    operationId = "op_cat_arc_${UUID.randomUUID()}",
                    action = CatalogToolAction.ARCHIVE,
                    kind = kind,
                    name = name
                )
                return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "目录管理")
            }
        }

        if (Regex("""(?:有没有|有哪些|是不是|算不算).{0,14}(?:信用卡|储蓄卡|借记卡|负债账户)""").containsMatchIn(text)) {
            val cmd = ManageCatalogCommand(
                operationId = "op_acct_list_${UUID.randomUUID()}",
                action = CatalogToolAction.LIST,
                kind = CatalogToolKind.ACCOUNT
            )
            return buildCapabilityOutcome(port.execute(session, cmd), cmd, session, chatSessionId, defaultScope = "支付账户")
        }

        val clearNote = clearNoteRegex.containsMatchIn(text) && targetSplitRegex.find(text) == null
        val targetMatch = targetSplitRegex.find(text)
        if (targetMatch != null || clearNote) {
            val rawTarget = if (clearNote) "" else targetMatch!!.groupValues[1].trim().trimEnd('。', '！', '!').removeSuffix("分类").trim()
            val prefix = if (clearNote) text else text.substring(0, targetMatch!!.range.first).trim()
            // 备注是流水字段，和分类一样走同一套查询、冲突保护与撤销链路。
            // 目标文本完全来自用户自然语言，不为具体商品名增加本地特调。
            val noteEdit = clearNote || Regex("(?:备注|说明)\\s*$").containsMatchIn(prefix) ||
                Regex("(?:修改|改一?下|更新|重写|清空|补一?下).{0,16}(?:备注|说明)").containsMatchIn(prefix)
            val targetCategory = if (noteEdit) null else resolveCategory(rawTarget, categories)
            if (targetCategory == null && !noteEdit) {
                return buildErrorOutcome("未在现有分类中找到「$rawTarget」，请确认目标分类名称后再试。", null)
            }
            val window = TimeExpressionParser.queryWindow(prefix, nowMillis, zoneId)
            val expectedCount = parseExpectedCount(prefix)
            val explicitAll = prefix.contains("全部") || prefix.contains("所有")
            val keyword = extractFilterKeyword(prefix, window?.title)
            val matchedSourceCat = keyword?.let { kw ->
                categories.firstOrNull { !it.isArchived && it.name.equals(kw, ignoreCase = true) }
            }
            val baseFilter = LedgerQueryFilter(
                startMillis = window?.startMillis,
                endMillis = window?.endMillis,
                rootKind = when {
                    targetCategory?.rootType == RootType.EXPENSE || prefix.contains("支出") -> LedgerRootKind.EXPENSE
                    targetCategory?.rootType == RootType.INCOME || prefix.contains("收入") -> LedgerRootKind.INCOME
                    targetCategory?.rootType == RootType.EXCLUDED || prefix.contains("不计收支") -> LedgerRootKind.EXCLUDED
                    else -> null
                },
                merchantKeyword = keyword?.takeIf { matchedSourceCat == null },
                categoryIds = matchedSourceCat?.let { setOf(it.id) }
            )
            var queryResult = port.execute(
                session = session,
                command = QueryLedgerCommand(
                    operationId = "op_query_${UUID.randomUUID()}",
                    filter = baseFilter,
                    mode = LedgerQueryMode.AUTO,
                    expectedCount = expectedCount
                )
            )
            // 关键词既可能是商户也可能是旧分类名，按商户/备注查无结果时回退按分类匹配一次
            if (isZeroQueryResult(queryResult) && !keyword.isNullOrBlank() && matchedSourceCat == null) {
                val catFallback = resolveCategory(keyword, categories)
                if (catFallback != null) {
                    queryResult = port.execute(
                        session = session,
                        command = QueryLedgerCommand(
                            operationId = "op_query_fb_${UUID.randomUUID()}",
                            filter = baseFilter.copy(merchantKeyword = null, categoryIds = setOf(catFallback.id)),
                            mode = LedgerQueryMode.AUTO,
                            expectedCount = expectedCount
                        )
                    )
                }
            }
            val payload = queryResult.queryPayload
                ?: return buildErrorOutcome(queryResult.message ?: "查询失败，未修改任何账单。", null)
            val patch = if (noteEdit) {
                TransactionPatch(note = if (clearNote) FieldUpdate.Clear else FieldUpdate.Set(rawTarget))
            } else {
                TransactionPatch(categoryId = FieldUpdate.Set(targetCategory!!.id))
            }
            return when (payload) {
                is LedgerQueryPayload.Aggregate -> {
                    val scope = payload.scopeLabel.ifBlank { "当前条件" }
                    HarnessBridgeOutcome(
                        message = AiChatMessageEntity(
                            role = ChatRole.ASSISTANT,
                            content = "在「$scope」下没有找到符合条件的有效账单，未做任何修改。",
                            payloadType = ChatPayloadType.TEXT,
                            payloadJson = AiMessageCodec.encodeTextMeta(
                                AiTextMessagePayload(harnessReceipt = toReceiptMeta(queryResult, scope))
                            )
                        )
                    )
                }
                is LedgerQueryPayload.Candidates -> {
                    if (payload.rows.isEmpty()) {
                        return buildErrorOutcome("在「${payload.scopeLabel}」下未找到符合条件的账单，未做任何修改。", null)
                    }
                    val editableRows = payload.rows.filter { !it.isOffset && !it.isEventChild }
                    val multiNoteNeedsClarification = noteEdit && editableRows.size > 1 && !explicitAll && expectedCount == null
                    val clarifyReason = payload.ambiguousReason ?: if (multiNoteNeedsClarification) {
                        "在「${payload.scopeLabel}」下命中 ${editableRows.size} 笔账单，请说明要修改哪一笔，或加上「全部」/具体笔数再改备注。"
                    } else null
                    if (!clarifyReason.isNullOrBlank()) {
                        val previewLines = payload.rows.take(8).mapIndexed { idx, row ->
                            val date = FormatUtils.formatShortDate(row.occurredAtMillis)
                            val label = row.merchant.ifBlank { row.note.ifBlank { row.categoryName } }
                            val notePart = row.note.takeIf { it.isNotBlank() && it != label }?.let { " · 备注：$it" }.orEmpty()
                            "${idx + 1}. $date ${FormatUtils.formatYuan(row.amountCents)} · $label$notePart（现分类：${row.categoryName}）"
                        }.joinToString("\n")
                        val meta = AiTextMessagePayload(
                            harnessReceipt = toReceiptMeta(queryResult, payload.scopeLabel).copy(
                                status = "AMBIGUOUS",
                                affectedCount = payload.rows.size
                            )
                        )
                        return HarnessBridgeOutcome(
                            message = AiChatMessageEntity(
                                role = ChatRole.ASSISTANT,
                                content = "$clarifyReason\n$previewLines",
                                payloadType = ChatPayloadType.TEXT,
                                payloadJson = AiMessageCodec.encodeTextMeta(meta)
                            )
                        )
                    }
                    val editableTargets = editableRows.map { RowTarget(it.stableId, it.rowDigest) }
                    if (editableTargets.isEmpty()) {
                        return buildErrorOutcome("命中的记录均为活动子单或冲减单，无法直接修改。", null)
                    }
                    val edit = if (editableTargets.size == 1)
                        UpdateTransactionCommand("op_upd_${UUID.randomUUID()}", editableTargets.single(), patch)
                    else BulkEditCommand("op_bulk_${UUID.randomUUID()}", BulkTarget.ExactRows(editableTargets), patch)
                    return finishWrites(listOf(edit), port, session, chatSessionId, null, payload.scopeLabel, categories)
                }
                is LedgerQueryPayload.SnapshotSummary -> {
                    if (noteEdit && !explicitAll && expectedCount == null) {
                        return buildErrorOutcome(
                            "在「${payload.scopeLabel}」下命中 ${payload.snapshot.expectedCount} 笔账单，请加上「全部」或更具体条件后再批量改备注。",
                            null
                        )
                    }
                    val edit = BulkEditCommand("op_bulk_snap_${UUID.randomUUID()}", BulkTarget.Snapshot(payload.snapshot), patch)
                    finishWrites(listOf(edit), port, session, chatSessionId, null, payload.scopeLabel, categories)
                }
            }
        }

        if (deleteTxRegex.containsMatchIn(text) && !clearNote && !memoryKeywordRegex.containsMatchIn(text)) {
            val window = TimeExpressionParser.queryWindow(text, nowMillis, zoneId)
            val expectedCount = parseExpectedCount(text)
            val explicitAll = text.contains("全部") || text.contains("所有")
            val amountCents = extractExactAmountCents(text)
            val keyword = extractDeleteFilterKeyword(text, window?.title)
            val matchedSourceCat = keyword?.let { kw ->
                categories.firstOrNull { !it.isArchived && it.name.equals(kw, ignoreCase = true) }
            }
            val baseFilter = LedgerQueryFilter(
                startMillis = window?.startMillis,
                endMillis = window?.endMillis,
                rootKind = when {
                    text.contains("收入") -> LedgerRootKind.INCOME
                    text.contains("不计收支") -> LedgerRootKind.EXCLUDED
                    text.contains("支出") -> LedgerRootKind.EXPENSE
                    else -> null
                },
                merchantKeyword = keyword?.takeIf { matchedSourceCat == null },
                categoryIds = matchedSourceCat?.let { setOf(it.id) },
                minOriginalCents = amountCents,
                maxOriginalCents = amountCents
            )
            var queryResult = port.execute(
                session = session,
                command = QueryLedgerCommand(
                    operationId = "op_del_query_${UUID.randomUUID()}",
                    filter = baseFilter,
                    mode = LedgerQueryMode.CANDIDATE_ROWS,
                    expectedCount = expectedCount,
                    sampleLimit = 20
                )
            )
            if (isZeroQueryResult(queryResult) && !keyword.isNullOrBlank() && matchedSourceCat == null) {
                val catFallback = resolveCategory(keyword, categories)
                if (catFallback != null) {
                    queryResult = port.execute(
                        session = session,
                        command = QueryLedgerCommand(
                            operationId = "op_del_query_fb_${UUID.randomUUID()}",
                            filter = baseFilter.copy(merchantKeyword = null, categoryIds = setOf(catFallback.id)),
                            mode = LedgerQueryMode.CANDIDATE_ROWS,
                            expectedCount = expectedCount,
                            sampleLimit = 20
                        )
                    )
                }
            }
            val payload = queryResult.queryPayload
                ?: return buildErrorOutcome(queryResult.message ?: "查询失败，未删除任何账单。", null)
            val rows = when (payload) {
                is LedgerQueryPayload.Candidates -> payload.rows
                is LedgerQueryPayload.Aggregate -> emptyList()
                is LedgerQueryPayload.SnapshotSummary -> {
                    return buildErrorOutcome(
                        "在「${payload.scopeLabel}」下命中 ${payload.snapshot.expectedCount} 笔账单，单次离线删除请缩小范围或指定具体商户/日期。",
                        null
                    )
                }
            }
            val scopeLabel = when (payload) {
                is LedgerQueryPayload.Candidates -> payload.scopeLabel
                is LedgerQueryPayload.Aggregate -> payload.scopeLabel.ifBlank { "当前条件" }
                is LedgerQueryPayload.SnapshotSummary -> payload.scopeLabel
            }
            if (rows.isEmpty()) {
                return buildErrorOutcome("在「$scopeLabel」下未找到符合条件的账单，未执行删除。", null)
            }
            val deletableRows = rows.filter { !it.isOffset && !it.isEventChild }
            val ambiguousFromQuery = (payload as? LedgerQueryPayload.Candidates)?.ambiguousReason
            val multiNeedsClarification = deletableRows.size > 1 && !explicitAll && expectedCount == null
            val clarifyReason = ambiguousFromQuery ?: if (multiNeedsClarification) {
                "在「$scopeLabel」下命中 ${deletableRows.size} 笔账单，请说明要删除哪一笔，或加上「全部」/具体笔数再移入回收站。"
            } else null
            if (!clarifyReason.isNullOrBlank()) {
                val previewLines = rows.take(8).mapIndexed { idx, row ->
                    val date = FormatUtils.formatShortDate(row.occurredAtMillis)
                    val label = row.merchant.ifBlank { row.note.ifBlank { row.categoryName } }
                    val notePart = row.note.takeIf { it.isNotBlank() && it != label }?.let { " · 备注：$it" }.orEmpty()
                    "${idx + 1}. $date ${FormatUtils.formatYuan(row.amountCents)} · $label$notePart（分类：${row.categoryName}）"
                }.joinToString("\n")
                val meta = AiTextMessagePayload(
                    harnessReceipt = toReceiptMeta(queryResult, scopeLabel).copy(
                        status = "AMBIGUOUS",
                        affectedCount = rows.size
                    )
                )
                return HarnessBridgeOutcome(
                    message = AiChatMessageEntity(
                        role = ChatRole.ASSISTANT,
                        content = "$clarifyReason\n$previewLines",
                        payloadType = ChatPayloadType.TEXT,
                        payloadJson = AiMessageCodec.encodeTextMeta(meta)
                    )
                )
            }
            val targets = deletableRows.map { RowTarget(it.stableId, it.rowDigest) }
            if (targets.isEmpty()) {
                return buildErrorOutcome("命中的记录均为活动子单或冲减单，无法直接删除。", null)
            }
            val command = DeleteToTrashCommand("op_del_${UUID.randomUUID()}", targets)
            return finishWrites(listOf(command), port, session, chatSessionId, null, scopeLabel, categories)
        }

        return buildErrorOutcome(
            "纯离线模式支持「账本自检」「创建安全快照」「查看分类/账本/账户/模板/周期账单/订阅/AA活动」「套用模板 <名称>」「<物品>使用次数加一」「把上周三笔打车改成交通」「把今天某笔账单删掉」「清空回收站」等确定性指令；更复杂的多步骤管理请配置在线 AI 模型或在对应功能页操作。",
            null
        )
    }

    internal suspend fun executeLocalCommandOutcome(
        port: HarnessExecutionPort,
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        chatSessionId: Long,
        defaultScope: String
    ): HarnessBridgeOutcome {
        val result = port.execute(session, command)
        return buildCapabilityOutcome(result, command, session, chatSessionId, defaultScope)
    }

    private fun buildCapabilityOutcome(
        result: LedgerToolResult,
        command: LedgerToolCommand,
        session: LedgerHarnessSession,
        chatSessionId: Long,
        defaultScope: String,
        usage: AiUsageMetrics? = null
    ): HarnessBridgeOutcome {
        val challenge = result.confirmation
        val scope = challenge?.title ?: defaultScope
        val receipt = toReceiptMeta(result, scope)
        val content = if (challenge != null) {
            "${challenge.title}：${challenge.summary}"
        } else {
            formatToolReply(result, defaultSuccess = "已完成「$defaultScope」。", defaultFail = "操作未执行。")
        }
        return HarnessBridgeOutcome(
            message = AiChatMessageEntity(
                role = ChatRole.ASSISTANT,
                content = content,
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(usage = usage, harnessReceipt = receipt))
            ),
            pendingConfirmation = challenge?.let { PendingHarnessCommand(session, command, it, chatSessionId) }
        )
    }

    private fun snapshotDrafts(rows: List<ParsedAssetSnapshot>, usage: AiUsageMetrics? = null, localInput: Boolean = false): HarnessBridgeOutcome {
        val drafts = rows.map {
            AiSnapshotDraft(UUID.randomUUID().toString(), it.date.toString(), it.entries, it.inherited, localInput = localInput)
        }
        return HarnessBridgeOutcome(AiChatMessageEntity(
            role = ChatRole.ASSISTANT,
            content = "已整理 ${rows.size} 期资产盘点，请核对账户和余额。",
            payloadType = ChatPayloadType.DRAFT_TRANSACTIONS,
            payloadJson = AiDraftPayloadCodec.encode(AiDraftPayload(snapshots = drafts, usage = usage))
        ))
    }

    private fun modelSnapshots(args: JsonObject, today: String, usage: AiUsageMetrics?): HarnessBridgeOutcome {
        val invalid = "请核对盘点日期、账户、沿用金额和合计。"
        val rows = runCatching {
            val source = if ("periods" in args) args.getValue("periods").jsonArray else listOf(args)
            require(source.isNotEmpty())
            val parsed = mutableListOf<ParsedAssetSnapshot>()
            for (row in source) {
                val obj = row.jsonObject
                val date = obj["startDateIso"]?.jsonPrimitive?.contentOrNull?.trim()
                val day = LocalDate.parse(if (date.isNullOrEmpty() || date == "今天") today else date)
                require(parsed.none { it.date == day })
                val inherited = mutableSetOf<String>()
                val entries = obj.getValue("snapshotEntries").jsonObject.filterNot { (key, value) ->
                    key in setOf("其余", "其余账户", "其他账户", "剩余账户") && value.jsonPrimitive.longOrNull == 0L
                }.mapValues { (key, value) ->
                    require(key.isNotBlank() && key == key.trim() && key !in listOf("合计", "总计", "净资产"))
                    if (value.jsonPrimitive.content.trim() in setOf("沿用", "沿用上期", "沿用上一期")) {
                        require(parsed.last().date.isBefore(day))
                        inherited.add(key)
                        parsed.last().entries.getValue(key)
                    } else requireNotNull(value.jsonPrimitive.longOrNull)
                }
                require(entries.isNotEmpty() && entries.values.all { it in 0..com.tuanji.bookkeeping.core.model.MoneyParser.MAX_CENTS })
                if ("totalCents" in obj && obj["totalCents"] !is JsonNull) require(obj["totalCents"]?.jsonPrimitive?.longOrNull == entries.values.fold(0L, Math::addExact))
                parsed.add(ParsedAssetSnapshot(day, entries, inherited = inherited))
            }
            parsed
        }.getOrNull() ?: return buildErrorOutcome(invalid, usage)
        return snapshotDrafts(rows, usage)
    }

    private fun formatToolReply(
        result: LedgerToolResult,
        defaultSuccess: String,
        defaultFail: String
    ): String {
        val head = result.message?.takeIf { it.isNotBlank() }
            ?: if (result.status == LedgerToolStatus.SUCCEEDED) defaultSuccess else defaultFail
        val summary = result.dataSummary?.takeIf { it.isNotBlank() }
        return if (summary != null) "$head\n$summary" else head
    }

    private fun inferCatalogKind(text: String): CatalogToolKind? = when {
        text.contains("分类") -> CatalogToolKind.CATEGORY
        text.contains("账本") -> CatalogToolKind.LEDGER
        text.contains("账户") -> CatalogToolKind.ACCOUNT
        text.contains("平台") -> CatalogToolKind.PLATFORM
        text.contains("关联人") -> CatalogToolKind.PERSON
        else -> null
    }

    internal fun claimsWrite(reply: String): Boolean {
        val explicitSuccess = Regex(
            """(?:创建|删除|记账|入账|修改|保存|恢复|合并|更新|添加|新建|归档|设置)成功|(?:操作|修改|删除|更新|创建|写入|处理)(?:已)?完成|写入完毕|已处理完成|已更新完成|已完成(?:修改|删除|更新|创建|写入|入账|操作|合并|恢复|归档|清空)"""
        )
        if (explicitSuccess.containsMatchIn(reply)) return true
        if (Regex("""(?:尚未|未|没有|并未)(?:执行|修改|删除|保存|入账|创建|更新|写入|更改)""").containsMatchIn(reply)) {
            return false
        }
        return Regex(
            """记好了|已(?:经)?[^，,。？！?!\n]{0,14}(?:设为|扣除|入账|记下|记账|删除|删掉|移入回收站|清空|修改|调整为|合并|添加|设置为|归档|恢复|新建|创建|更新|保存|记了|改为|记入|写入)"""
        ).containsMatchIn(reply)
    }

    internal fun onlineFailure() = buildErrorOutcome("外部 AI 未能完成这次请求，未自动切换到本地。可重新发送、关闭外部 AI 后重试，或点键盘手工记账。", null)

    private fun buildErrorOutcome(message: String, usage: AiUsageMetrics?): HarnessBridgeOutcome =
        HarnessBridgeOutcome(
            message = AiChatMessageEntity(
                role = ChatRole.ASSISTANT,
                content = message,
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(usage = usage, retrySuggested = true))
            )
        )

    private fun isZeroQueryResult(result: LedgerToolResult): Boolean =
        when (val p = result.queryPayload) {
            is LedgerQueryPayload.Aggregate -> p.matchedOriginalCount == 0 && p.matchedOffsetCount == 0
            is LedgerQueryPayload.Candidates -> p.rows.isEmpty()
            is LedgerQueryPayload.SnapshotSummary -> p.snapshot.expectedCount == 0
            null -> false
        }

    private fun resolveCategory(raw: String, categories: List<CategoryEntity>): CategoryEntity? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        val active = categories.filter { !it.isArchived }
        active.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }?.let { return it }
        val catalog = active.map { CatalogCategory(it.id, it.rootType.name, it.parentId, it.name, it.isArchived) }
        val matched = CategoryMatcher.match(RootType.EXPENSE.name, listOf(cleaned), catalog)
            ?: CategoryMatcher.match(RootType.INCOME.name, listOf(cleaned), catalog)
            ?: CategoryMatcher.match(RootType.EXCLUDED.name, listOf(cleaned), catalog)
        return matched?.let { hit -> active.firstOrNull { it.id == hit.id } }
    }

    private fun parseExpectedCount(text: String): Int? {
        val token = expectedCountRegex.find(text)?.groupValues?.get(1) ?: return null
        token.toIntOrNull()?.let { return it }
        return when (token) {
            "一" -> 1
            "二", "两" -> 2
            "三" -> 3
            "四" -> 4
            "五" -> 5
            "六" -> 6
            "七" -> 7
            "八" -> 8
            "九" -> 9
            "十" -> 10
            else -> null
        }
    }

    private fun extractExactAmountCents(text: String): Long? {
        val m = Regex("""(\d+(?:\.\d{1,2})?)\s*(?:块钱|块|元|圆)""").find(text) ?: return null
        return FormatUtils.yuanDoubleToCentsExact(m.groupValues[1].toDoubleOrNull() ?: return null)
    }

    private fun extractDeleteFilterKeyword(text: String, windowTitle: String?): String? {
        var s = text
            .replace(Regex("""\d+(?:\.\d{1,2})?\s*(?:块钱|块|元|圆)"""), " ")
            .replace(Regex("""移入回收站|扔进回收站|回收站|刚才|刚刚|记的|删了|移除"""), " ")
        s = extractFilterKeyword(s, windowTitle).orEmpty()
        return s.takeIf { it.isNotBlank() }
    }

    private fun extractFilterKeyword(prefix: String, windowTitle: String?): String? {
        var s = prefix
            .replace(Regex("""^(请|帮我|麻烦)?\s*(批量)?\s*(?:把|将|修改|改一?下|更新|重写|清空|删掉|删除|去掉|补一?下)"""), "")
            .replace(Regex("""上周|本周|这周|上个月|上月|这个月|本月|去年|今年|前年|今天|昨天|前天|最近\d+天"""), " ")
            .replace(expectedCountRegex, " ")
            .replace(Regex("""全部|所有|那笔|这笔|该笔|那条|这条|那|这|的|分类|账单|流水|消费|记录|备注|说明|商户|支出|收入|清空|删掉|删除"""), " ")
            .trim()
        if (!windowTitle.isNullOrBlank()) s = s.replace(windowTitle, " ").trim()
        s = s.replace(Regex("""\s+"""), " ")
        return s.takeIf { it.isNotBlank() }
    }

    // === 协议编解码 ===

    internal fun buildOnlineHarnessPrompt(
        today: String,
        zoneId: String,
        categories: List<CategoryEntity>,
        accounts: List<PaymentAccountEntity> = emptyList(),
        ledgers: List<LedgerEntity> = emptyList(),
        platforms: List<PlatformEntity> = emptyList(),
        people: List<PersonEntity> = emptyList(),
        sendScopes: AiSendScopes = AiSendScopes()
    ): String {
        // 目录只通过本轮明确需要的工具获取，不能在首个请求中附带全部资料。
        val schemaLines = "用 MANAGE_CATALOG 的 LIST 按需获取指定目录，不猜测 ID。"
        return """
            你是「清欢智记」整本账本数据库助手：负责把用户的自然语言转换成结构化查询/修改命令，由本机数据库精确执行并统计结果；只能处理本应用的设置、记账、查账、改账与账本管理任务（流水、目录、资产/订阅、周期、模板、AA 活动、习惯记忆、自检与检查点）。今天 $today（时区 $zoneId）。
            严禁回答闲聊、写代码、翻译、写作、百科、天气、情感陪聊或投资理财建议；遇到非记账问题必须直接返回 {"type":"final","reply":"..."} 简短拒绝并引导回记账，不调用任何工具。
            你只能通过本地工具读写账本，绝不自己估算金额或伪造成功；每次只返回一个合法 JSON 对象（不要 markdown 代码块）：
            1) 调用工具：{"type":"tool_call","tool":"<工具名>","args":{...}}（operationId 由本机自动生成，无需填写）
            2) 结束回复：{"type":"final","reply":"简明中文总结（仅陈述本机回执中的真实结果）"}
            可用工具与 args（金额统一按分 amountCents，日期 yyyy-MM-dd）：
            - QUERY_LEDGER: {"startDate":"yyyy-MM-dd","endDate":"yyyy-MM-dd","rootKind":"EXPENSE|INCOME|EXCLUDED","keyword":"...","categoryIds":[1],"paymentAccountId":1,"platformId":1,"ledgerId":1,"minOriginalCents":0,"maxOriginalCents":100000,"expectedCount":3,"sampleLimit":20,"mode":"AUTO|AGGREGATE_ONLY|CANDIDATE_ROWS|SNAPSHOT_SUMMARY"}
            QUERY_LEDGER 的 startDate/endDate 可省略；省略表示查询全部历史记录。用户说“历史/全部/所有/以前”或没有提到时间时，不要默认只查本月，也不要自行缩窄日期；仅当用户明确说本月、上月、某年某月或具体起止日期时才传日期。不确定就按全量查。
            QUERY_LEDGER 的 keyword（或 merchantKeyword）会同时模糊匹配商户与备注；不传 keyword 则按时间/分类/账户/平台返回记录。查某类商品、某家商户的历史订单、明细或需根据备注甄别记录时，必须调用 QUERY_LEDGER（先用 CANDIDATE_ROWS，sampleLimit 可设为 20）读取真实流水，必要时结合 MANAGE_ASSET(LIST_ITEMS) 查耐用物品，再依据返回的真实日期、金额、商户和备注回答；不得只让用户自己到账本里查看，不得仅凭关键词猜金额或笔数。候选行里 isOffset=true 是退款/报销冲减，不是原支出；统计净额已自动扣减冲减。
            每轮查询以当前用户输入为准：只有“那上周呢”“再看看交通”这类明显追问才沿用上一轮条件；新问题不要带入上一轮的商户关键词、分类或时间过滤。日期必须是真实存在的 yyyy-MM-dd；用户给的日期不存在时不要编造日期去查，返回 final 请用户确认具体日期。
            - MANAGE_APP: {"action":"OPEN","value":"${AiAppTool.pages.keys.joinToString("|")}"} 打开应用设置或引导用户手工授权。明确要求切换主题时 action=SET_THEME 且 value=云岫玉露|玄天星象|素笺道卷|青碧琉璃。设置本月总预算用 SET_BUDGET，value 为元的数字字符串。隐藏资产金额用 HIDE_ASSETS，value="true"。其他设置只打开对应页面，不能代替授权或称已修改。
            - GET_TRANSACTION: {"stableId":"..."}
            当用户发送“选择账单 <stableId>…”（或通过上下文指代刚选中的账单如“这笔/刚才那笔”）时，必须先调用 GET_TRANSACTION 读取该笔详情：若上文已有明确待执行操作（如改备注、改分类、移入回收站或登记退款/报销），直接继续执行对应工具；若上文仅为查账，核对详情后返回 final 简洁列出该笔信息并询问用户想执行什么操作（如登记退款、修改备注/分类或删除），严禁回复“不是新增记账”。
            - CREATE_TRANSACTION: {"draftId":"...","rootKind":"EXPENSE|INCOME|EXCLUDED","amountCents":2800,"occurredDate":"yyyy-MM-dd","categoryId":1,"merchant":"...","note":"...","ledgerIds":[1],"paymentAccountId":1,"platformId":1,"personId":1,"offsetTargetStableId":"原支出stableId","offsetKind":"REFUND|REIMBURSEMENT"}
            收到退款/报销时：先用 QUERY_LEDGER（rootKind=EXPENSE、keyword=商户或商品、不传日期或按用户明确时间、mode=CANDIDATE_ROWS、sampleLimit=20）查找未删除且 isOffset=false 的原支出；命中唯一或用户已明确指定原单后，用 CREATE_TRANSACTION 登记冲减（rootKind=EXPENSE、amountCents=退款/报销金额、occurredDate=到账日（未说明用今天）、offsetTargetStableId=原支出 stableId、offsetKind=REFUND 或 REIMBURSEMENT，categoryId/merchant 等可留空由本机沿用原单）。原单不唯一或找不到时必须返回 final 列候选或请用户补充商户/日期，严禁乱猜；不要只回复“去详情页点退款”。
            - UPDATE_TRANSACTION: {"target":{"stableId":"...","expectedRowDigest":"..."},"patch":{"categoryId":2,"amountCents":3000,"merchant":"...","note":"..."}}
            用户要求将符合条件的全部流水归到某分类时，必须先 QUERY_LEDGER，再发 BULK_EDIT。不得在分类修改前返回 final，不允许用文字代替调用；若目录缺失先调用 MANAGE_CATALOG(LIST,CATEGORY)。
            - BULK_EDIT: {"useLastQuery":true,"patch":{"categoryName":"目标分类原名"}}。对本轮最后一次完整候选集全部操作时使用 useLastQuery，无需抄写摘要。部分行只传 targets 数组，每项含 stableId、expectedRowDigest。批量必经本机确认。
            用户要求修改或清空备注、商户、分类或金额时，先用 QUERY_LEDGER 的 CANDIDATE_ROWS 读取命中的真实记录，再根据每行商户和备注决定 UPDATE_TRANSACTION（单笔）或 BULK_EDIT（多笔）的 patch（清空某字段可传 null）。备注内容完全由用户自然语言决定，不要根据商品词猜测或写死规则。命中多笔且用户没有说“全部”或明确笔数时先列出候选项澄清，不要擅自修改。
            - DELETE_TO_TRASH: {"targets":[{"stableId":"...","expectedRowDigest":"..."}]}
            用户要求删除/删掉/移入回收站账单时，先用 QUERY_LEDGER(mode=CANDIDATE_ROWS) 查出真实账单的 stableId 与 rowDigest；命中唯一记录，或用户明确说了“全部”/具体笔数且数量吻合时，再调用 DELETE_TO_TRASH；命中多笔且未明确目标时必须返回 final 列出候选项澄清，严禁擅自删除。
            - RESTORE_TRANSACTION: {"stableIds":["..."]}
            - UNDO_OPERATION: {"undoToken":"...","skipConflicts":false}
            - PURGE_TRASH: {"purgeAll":true,"stableIds":[]}
            - MANAGE_CATALOG: {"action":"LIST|CREATE|RENAME|ARCHIVE|UPDATE|MERGE","kind":"CATEGORY|LEDGER|ACCOUNT|PLATFORM|PERSON","name":"...","newName":"...","rootKind":"EXPENSE|INCOME|EXCLUDED","parentName":"...","accountGroup":"CASH|DEBIT_CARD|CREDIT|E_WALLET|INVESTMENT|STORED_VALUE","institution":"招商银行","lastFour":"8848","liability":false,"accountIds":[1,2],"targetAccountId":1,"accountNames":["账户A","账户B"],"targetName":"账户A"}
            创建 ACCOUNT（action=CREATE, kind=ACCOUNT）时必须明确传入 accountGroup（CASH|DEBIT_CARD|CREDIT|E_WALLET|INVESTMENT|STORED_VALUE）与可选 liability（布尔值），绝不按名称猜测账户类型；若用户未明确说明账户类型，先用 final 澄清。
            “把所有某分期账户都改为基础账户”表示账户合并，禁止用流水修改代替。先查询 ACCOUNT 目录，分期期数可用中文或阿拉伯数字表示，目录可确认时使用真实 ID。口头确认只继续生成合并预览。
            账户属性修改使用 UPDATE。账户合并使用 MERGE：当用户已明确来源账户与保留账户时，直接调用 MANAGE_CATALOG(action=MERGE, ...)，用 accountNames 列出全部来源和目标的完整名称、targetName 填保留项，或 accountIds 列出全部来源和目标的 ID、targetAccountId 填保留项，由 App 本机自动弹出原生二次确认弹窗，不要先用纯文字询问确认；若未明确保留账户则先用 final 澄清。
            回复中的金额必须直接引用回执中的 amountYuan / netAmountYuan，不要自行把 amountCents 除以 100 换算。
            账户是储蓄卡还是信用卡、是否计入负债，严格以 MANAGE_CATALOG(LIST, ACCOUNT) 返回的用户设置为准，绝不按 Visa/万事达等卡组织品牌擅自推断。
            - MANAGE_ASSET: {"action":"LIST_SNAPSHOTS|CREATE_SNAPSHOT|LIST_ITEMS|CREATE_ITEM|UPDATE_ITEM|INCREMENT_USE|DELETE_ITEM","itemType":"SUBSCRIPTION|DURABLE_ASSET","name":"...","amountCents":14500,"cycleDays":30,"startDateIso":"yyyy-MM-dd","categoryLabel":"...","accountLabel":"...","autoRenew":true,"status":"ACTIVE|IDLE|RETIRED|SOLD","note":"...","snapshotEntries":{"微信零钱":500000}}
            MANAGE_ASSET 的 UPDATE_ITEM 支持可选 autoRenew（不修改则省略，勿传默认值覆盖原设置）与 status（ACTIVE|IDLE|RETIRED|SOLD）。
            用户要求加订阅或把购买的东西加到物品里，用 MANAGE_ASSET 的 CREATE_ITEM。登记模板、周期规则、AA 活动分别用对应管理工具，不能因句子带有金额改记普通流水。查询订阅数量以本机回执的订阅中、已停用计数为准，不根据耐用物品数量推断实际扣费。
            创建盘点时从口述、列表、混合文字中提取全部日期和账户。一次返回 {"action":"CREATE_SNAPSHOT","periods":[{"startDateIso":"2026-11-20","snapshotEntries":{"微信":1234,"Visa":266},"totalCents":1500},{"startDateIso":"2026-12-01","snapshotEntries":{"微信":100,"Visa":"沿用"}}]}。所有余额和合计均为整数分。今天使用 $today。尾号只辅助辨认账户，不是金额。补充说明两种名称指同一卡时只列一个账户。其余为零表示未列出的账户，不要生成名为“其余”或“其他”的虚拟账户。只有用户明确提供合计时才填 totalCents，沿用上期写字符串“沿用”。未提供的合计省略该字段，沿用指上期同一账户。只生成待核对草稿，不调用流水工具。
            - MANAGE_RECURRING: {"action":"LIST|CREATE|CONFIRM_DUE|SKIP_DUE|CANCEL","name":"...","amountCents":300000,"frequency":"DAILY|WEEKLY|MONTHLY|YEARLY","intervalDays":30,"variableAmount":false,"categoryName":"...","accountLabel":"...","note":"..."}
            - MANAGE_TEMPLATE: {"action":"LIST|CREATE|APPLY|DELETE","name":"...","amountCents":3000,"rootKind":"EXPENSE|INCOME|EXCLUDED","categoryName":"...","merchant":"...","accountName":"...","note":"..."}
            - MANAGE_EVENT: {"action":"LIST|CREATE|SETTLE|DELETE","title":"...","amountCents":30000,"participants":["我","张三"],"payerName":"我","categoryName":"...","occurredDateIso":"yyyy-MM-dd","settleAmountCents":15000,"counterpartName":"张三","waiveUnsettled":false}
            - MANAGE_MEMORY: {"instruction":"自然语言习惯或词典指令"}
            - RUN_SELF_CHECK: {}
            - CREATE_CHECKPOINT: {"label":"检查点说明"}
            - RECONCILE: {"sourceStableIds":["..."]}
            若 QUERY_LEDGER 返回 ambiguousReason（命中数量与预期不符），必须直接返回 type=final 向用户澄清，严禁擅自修改。
            $schemaLines
        """.trimIndent()
    }

    private sealed interface ModelEnvelope {
        data class Final(val reply: String) : ModelEnvelope
        data class ToolCall(val tool: String, val operationId: String, val args: JsonObject) : ModelEnvelope
    }

    private fun parseModelEnvelope(raw: String): ModelEnvelope? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject }.getOrNull()
            ?: return null
        val type = obj["type"]?.jsonPrimitive?.contentOrNull?.lowercase()
        return when (type) {
            "tool_call" -> {
                val tool = obj["tool"]?.jsonPrimitive?.contentOrNull ?: return null
                val opId = obj["operationId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "op_${UUID.randomUUID()}"
                val args = obj["args"] as? JsonObject ?: buildJsonObject {}
                ModelEnvelope.ToolCall(tool, opId, args)
            }
            "final" -> ModelEnvelope.Final(obj["reply"]?.jsonPrimitive?.contentOrNull.orEmpty())
            else -> obj["reply"]?.jsonPrimitive?.contentOrNull?.let { ModelEnvelope.Final(it) }
        }
    }

    internal fun decodeToolCommand(
        tool: String,
        operationId: String,
        args: JsonObject,
        zoneId: String = ZoneId.systemDefault().id,
        categories: List<CategoryEntity> = emptyList(),
        lastQuery: LedgerQueryPayload? = null
    ): LedgerToolCommand? =
        runCatching {
            val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
            when (LedgerToolName.valueOf(tool.trim().uppercase())) {
                LedgerToolName.QUERY_LEDGER -> {
                    val startMillis = args["startMillis"]?.jsonPrimitive?.longOrNull
                        ?: args["startDate"]?.jsonPrimitive?.contentOrNull?.let { parseStartOfDay(it, zone) }
                    val endMillis = args["endMillis"]?.jsonPrimitive?.longOrNull
                        ?: args["endDate"]?.jsonPrimitive?.contentOrNull?.let { parseEndOfDay(it, zone) }
                    val rootKind = args["rootKind"]?.jsonPrimitive?.contentOrNull?.let { LedgerRootKind.valueOf(it.uppercase()) }
                    val catIds = (args["categoryIds"] as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.longOrNull }
                        ?.toSet()
                        ?.takeIf { it.isNotEmpty() }
                    val mode = args["mode"]?.jsonPrimitive?.contentOrNull
                        ?.let { LedgerQueryMode.valueOf(it.uppercase()) }
                        ?: LedgerQueryMode.AUTO
                    QueryLedgerCommand(
                        operationId = operationId,
                        filter = LedgerQueryFilter(
                            startMillis = startMillis,
                            endMillis = endMillis,
                            rootKind = rootKind,
                            categoryIds = catIds,
                            excludeCategories = args["excludeCategories"]?.jsonPrimitive?.booleanOrNull ?: false,
                            merchantKeyword = (
                                args["merchantKeyword"]?.jsonPrimitive?.contentOrNull
                                    ?: args["keyword"]?.jsonPrimitive?.contentOrNull
                                    ?: args["noteKeyword"]?.jsonPrimitive?.contentOrNull
                                )?.takeIf { it.isNotBlank() },
                            exactMerchant = args["exactMerchant"]?.jsonPrimitive?.booleanOrNull ?: false,
                            ledgerId = args["ledgerId"]?.jsonPrimitive?.longOrNull,
                            paymentAccountId = args["paymentAccountId"]?.jsonPrimitive?.longOrNull,
                            platformId = args["platformId"]?.jsonPrimitive?.longOrNull,
                            personId = args["personId"]?.jsonPrimitive?.longOrNull,
                            minOriginalCents = args["minOriginalCents"]?.jsonPrimitive?.longOrNull,
                            maxOriginalCents = args["maxOriginalCents"]?.jsonPrimitive?.longOrNull
                        ),
                        mode = mode,
                        expectedCount = args["expectedCount"]?.jsonPrimitive?.intOrNull,
                        sampleLimit = (args["sampleLimit"]?.jsonPrimitive?.intOrNull ?: 5).coerceIn(1, 20)
                    )
                }
                LedgerToolName.GET_TRANSACTION -> GetTransactionCommand(
                    operationId = operationId,
                    stableId = args["stableId"]!!.jsonPrimitive.content
                )
                LedgerToolName.CREATE_TRANSACTION -> {
                    val p = args["payload"]?.jsonObject ?: args
                    val occurred = p["occurredAtMillis"]?.jsonPrimitive?.longOrNull
                        ?: parseStartOfDay(p["occurredDate"]!!.jsonPrimitive.content, zone)
                    val ledgerIds = (p["ledgerIds"] as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.longOrNull }
                        .orEmpty()
                    CreateTransactionCommand(
                        operationId = operationId,
                        draftId = args["draftId"]?.jsonPrimitive?.contentOrNull ?: "h_${UUID.randomUUID()}",
                        payload = TransactionCreatePayload(
                            rootKind = LedgerRootKind.valueOf((p["rootKind"]?.jsonPrimitive?.contentOrNull ?: "EXPENSE").uppercase()),
                            amountCents = p["amountCents"]!!.jsonPrimitive.longOrNull!!,
                            occurredAtMillis = occurred,
                            timePrecision = p["timePrecision"]?.jsonPrimitive?.contentOrNull
                                ?.let { LedgerTimePrecision.valueOf(it.uppercase()) } ?: LedgerTimePrecision.DATE_ONLY,
                            categoryId = p["categoryId"]?.jsonPrimitive?.longOrNull,
                            merchant = p["merchant"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            note = p["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            ledgerIds = ledgerIds,
                            paymentAccountId = p["paymentAccountId"]?.jsonPrimitive?.longOrNull,
                            transferAccountId = p["transferAccountId"]?.jsonPrimitive?.longOrNull,
                            platformId = p["platformId"]?.jsonPrimitive?.longOrNull,
                            personId = p["personId"]?.jsonPrimitive?.longOrNull,
                            offsetTargetStableId = p["offsetTargetStableId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                            offsetKind = (p["offsetKind"] ?: args["offsetKind"])
                                ?.jsonPrimitive?.contentOrNull?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                        )
                    )
                }
                LedgerToolName.UPDATE_TRANSACTION -> UpdateTransactionCommand(
                    operationId = operationId,
                    target = decodeRowTarget(args["target"]!!.jsonObject),
                    patch = decodePatch(args["patch"]!!.jsonObject, categories)
                )
                LedgerToolName.BULK_EDIT -> {
                    val snapObj = (args["snapshot"] as? JsonObject)?.takeIf { it.isNotEmpty() }
                    val bulkTarget = if (args["useLastQuery"]?.jsonPrimitive?.booleanOrNull == true) {
                        require(snapObj == null && "targets" !in args)
                        when (lastQuery) {
                            is LedgerQueryPayload.Candidates -> {
                                require(lastQuery.ambiguousReason == null && lastQuery.rows.size == lastQuery.totalMatchedCount)
                                BulkTarget.ExactRows(lastQuery.rows.map { RowTarget(it.stableId, it.rowDigest) })
                            }
                            is LedgerQueryPayload.SnapshotSummary -> BulkTarget.Snapshot(lastQuery.snapshot)
                            else -> error("完整的候选集不存在")
                        }
                    } else if (snapObj != null) {
                        BulkTarget.Snapshot(
                            QuerySnapshotRef(
                                snapshotId = snapObj["snapshotId"]!!.jsonPrimitive.content,
                                expectedCount = snapObj["expectedCount"]!!.jsonPrimitive.intOrNull!!,
                                setDigest = snapObj["setDigest"]!!.jsonPrimitive.content
                            )
                        )
                    } else {
                        BulkTarget.ExactRows(args["targets"]!!.jsonArray.map { decodeRowTarget(it.jsonObject) })
                    }
                    BulkEditCommand(operationId, bulkTarget, decodePatch(args["patch"]!!.jsonObject, categories))
                }
                LedgerToolName.DELETE_TO_TRASH -> DeleteToTrashCommand(
                    operationId = operationId,
                    targets = args["targets"]!!.jsonArray.map { decodeRowTarget(it.jsonObject) }
                )
                LedgerToolName.RESTORE_TRANSACTION -> RestoreTransactionCommand(
                    operationId = operationId,
                    stableIds = args["stableIds"]!!.jsonArray.map { it.jsonPrimitive.content }
                )
                LedgerToolName.UNDO_OPERATION -> UndoOperationCommand(
                    operationId = operationId,
                    undoToken = args["undoToken"]!!.jsonPrimitive.content,
                    conflictPolicy = if (args["skipConflicts"]?.jsonPrimitive?.booleanOrNull == true) {
                        UndoConflictPolicy.SKIP_CONFLICTS
                    } else {
                        UndoConflictPolicy.ABORT_ON_CONFLICT
                    }
                )
                LedgerToolName.PURGE_TRASH -> PurgeTrashCommand(
                    operationId = operationId,
                    stableIds = (args["stableIds"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty(),
                    purgeAll = args["purgeAll"]?.jsonPrimitive?.booleanOrNull ?: false,
                    // 严禁模型直接伪造 confirmationId，必须由原生确认流签发
                    confirmationId = null
                )
                LedgerToolName.MANAGE_CATALOG -> ManageCatalogCommand(
                    operationId = operationId,
                    action = CatalogToolAction.valueOf(args["action"]!!.jsonPrimitive.content.trim().uppercase()),
                    kind = CatalogToolKind.valueOf(args["kind"]!!.jsonPrimitive.content.trim().uppercase()),
                    name = args["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    newName = args["newName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    rootKind = args["rootKind"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?.let { LedgerRootKind.valueOf(it.trim().uppercase()) },
                    parentName = args["parentName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    accountGroup = args["accountGroup"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    institution = args["institution"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    lastFour = args["lastFour"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    liability = args["liability"]?.jsonPrimitive?.booleanOrNull,
                    accountIds = (args["accountIds"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.longOrNull }.orEmpty(),
                    targetAccountId = args["targetAccountId"]?.jsonPrimitive?.longOrNull,
                    accountNames = (args["accountNames"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                    targetName = args["targetName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
                LedgerToolName.MANAGE_ASSET -> {
                    val entriesObj = args["snapshotEntries"] as? JsonObject
                    val entries = entriesObj?.entries?.mapNotNull { (k, v) ->
                        val cents = v.jsonPrimitive.longOrNull ?: return@mapNotNull null
                        k to cents
                    }?.toMap().orEmpty()
                    ManageAssetCommand(
                        operationId = operationId,
                        action = AssetToolAction.valueOf(args["action"]!!.jsonPrimitive.content.trim().uppercase()),
                        itemType = args["itemType"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "SUBSCRIPTION",
                        name = args["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        amountCents = args["amountCents"]?.jsonPrimitive?.longOrNull,
                        cycleDays = args["cycleDays"]?.jsonPrimitive?.intOrNull,
                        startDateIso = args["startDateIso"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                        categoryLabel = args["categoryLabel"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        accountLabel = args["accountLabel"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        autoRenew = args["autoRenew"]?.jsonPrimitive?.booleanOrNull,
                        status = args["status"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() },
                        note = args["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        snapshotEntries = entries,
                        // 严禁模型伪造破坏性删除确认令牌
                        confirmationId = null
                    )
                }
                LedgerToolName.MANAGE_RECURRING -> ManageRecurringCommand(
                    operationId = operationId,
                    action = RecurringToolAction.valueOf(args["action"]!!.jsonPrimitive.content.trim().uppercase()),
                    name = args["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    amountCents = args["amountCents"]?.jsonPrimitive?.longOrNull,
                    frequency = args["frequency"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "MONTHLY",
                    intervalDays = args["intervalDays"]?.jsonPrimitive?.intOrNull,
                    variableAmount = args["variableAmount"]?.jsonPrimitive?.booleanOrNull ?: false,
                    categoryName = args["categoryName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    accountLabel = args["accountLabel"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    note = args["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    // 严禁模型伪造取消确认令牌
                    confirmationId = null
                )
                LedgerToolName.MANAGE_TEMPLATE -> ManageTemplateCommand(
                    operationId = operationId,
                    action = TemplateToolAction.valueOf(args["action"]!!.jsonPrimitive.content.trim().uppercase()),
                    name = args["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    amountCents = args["amountCents"]?.jsonPrimitive?.longOrNull,
                    rootKind = args["rootKind"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?.let { LedgerRootKind.valueOf(it.trim().uppercase()) }
                        ?: LedgerRootKind.EXPENSE,
                    categoryName = args["categoryName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    merchant = args["merchant"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    accountName = args["accountName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    note = args["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    // 严禁模型伪造删除确认令牌
                    confirmationId = null
                )
                LedgerToolName.MANAGE_EVENT -> ManageEventCommand(
                    operationId = operationId,
                    action = EventToolAction.valueOf(args["action"]!!.jsonPrimitive.content.trim().uppercase()),
                    title = args["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    amountCents = args["amountCents"]?.jsonPrimitive?.longOrNull,
                    participants = (args["participants"] as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { s -> s.isNotBlank() } }
                        .orEmpty(),
                    payerName = args["payerName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "我",
                    categoryName = args["categoryName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    occurredDateIso = args["occurredDateIso"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                    settleAmountCents = args["settleAmountCents"]?.jsonPrimitive?.longOrNull,
                    counterpartName = args["counterpartName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    waiveUnsettled = args["waiveUnsettled"]?.jsonPrimitive?.booleanOrNull ?: false,
                    // 严禁模型伪造删除确认令牌
                    confirmationId = null
                )
                LedgerToolName.MANAGE_MEMORY -> ManageMemoryCommand(
                    operationId = operationId,
                    instruction = args["instruction"]!!.jsonPrimitive.content
                )
                LedgerToolName.RUN_SELF_CHECK -> RunSelfCheckCommand(
                    operationId = operationId
                )
                LedgerToolName.CREATE_CHECKPOINT -> CreateCheckpointCommand(
                    operationId = operationId,
                    label = args["label"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "手动安全检查点"
                )
                LedgerToolName.RECONCILE -> ReconcileCommand(
                    operationId = operationId,
                    sourceStableIds = args["sourceStableIds"]!!.jsonArray.map { it.jsonPrimitive.content }
                )
                else -> null
            }
        }.getOrNull()

    private fun decodeRowTarget(obj: JsonObject): RowTarget = RowTarget(
        stableId = obj["stableId"]!!.jsonPrimitive.content,
        expectedRowDigest = (obj["expectedRowDigest"] ?: obj["rowDigest"])!!.jsonPrimitive.content
    )

    private fun decodePatch(obj: JsonObject, categories: List<CategoryEntity>): TransactionPatch = TransactionPatch(
        categoryId = when {
            "categoryName" in obj -> {
                val name = obj.getValue("categoryName").jsonPrimitive.content.trim()
                val category = categories.single { !it.isArchived && it.name == name }
                require("categoryId" !in obj || obj["categoryId"]?.jsonPrimitive?.longOrNull == category.id)
                FieldUpdate.Set(category.id)
            }
            "categoryId" in obj -> FieldUpdate.Set(requireNotNull(obj["categoryId"]?.jsonPrimitive?.longOrNull))
            else -> FieldUpdate.Unchanged
        },
        amountCents = obj["amountCents"]?.jsonPrimitive?.longOrNull?.let { FieldUpdate.Set(it) } ?: FieldUpdate.Unchanged,
        occurredAtMillis = obj["occurredAtMillis"]?.jsonPrimitive?.longOrNull?.let { FieldUpdate.Set(it) } ?: FieldUpdate.Unchanged,
        merchant = decodeNullableStringPatch(obj, "merchant"),
        note = decodeNullableStringPatch(obj, "note"),
        paymentAccountId = decodeNullableLongPatch(obj, "paymentAccountId"),
        platformId = decodeNullableLongPatch(obj, "platformId"),
        personId = decodeNullableLongPatch(obj, "personId")
    )

    private fun decodeNullableStringPatch(obj: JsonObject, key: String): FieldUpdate<String> {
        if (key !in obj) return FieldUpdate.Unchanged
        val el: JsonElement = obj[key] ?: return FieldUpdate.Unchanged
        return if (el is JsonNull) FieldUpdate.Clear else FieldUpdate.Set(el.jsonPrimitive.content)
    }

    private fun decodeNullableLongPatch(obj: JsonObject, key: String): FieldUpdate<Long> {
        if (key !in obj) return FieldUpdate.Unchanged
        val el: JsonElement = obj[key] ?: return FieldUpdate.Unchanged
        return if (el is JsonNull) FieldUpdate.Clear
        else el.jsonPrimitive.longOrNull?.let { FieldUpdate.Set(it) } ?: FieldUpdate.Unchanged
    }

    private fun parseStartOfDay(isoDate: String, zone: ZoneId): Long =
        LocalDate.parse(isoDate.trim()).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun parseEndOfDay(isoDate: String, zone: ZoneId): Long =
        LocalDate.parse(isoDate.trim()).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L

    /** 严格遵循最小返回原则：仅序列化聚合、少量候选行、快照或工具汇总，绝不返回全库数据或敏感密钥。 */
    internal fun encodeMinimalToolResult(result: LedgerToolResult, scopes: AiSendScopes): String = buildJsonObject {
        put("operationId", result.operationId)
        put("tool", result.tool.name)
        put("status", result.status.name)
        if (result.queryPayload == null) {
            result.message?.let { put("message", it) }
            result.dataSummary?.takeIf { it.isNotBlank() }?.let { put("dataSummary", it) }
        }
        result.checkpointId?.let { put("checkpointId", it) }
        result.errorCode?.let { put("errorCode", it) }
        result.undoToken?.let { put("undoToken", it) }
        if (result.changes.isNotEmpty()) {
            put("changesCount", result.changes.size)
            put("changesSample", buildJsonArray {
                result.changes.take(5).forEach { c ->
                    add(buildJsonObject {
                        put("entityId", c.entityId)
                        // 原值和新值仅在本机回执中展示，不追加到发给模型的工具结果。
                        put("summary", if (c.entityType == "transaction") "已处理流水" else c.summary)
                    })
                }
            })
        }
        if (result.conflicts.isNotEmpty()) {
            put("canPartiallyUndo", result.canPartiallyUndo)
            put("conflicts", buildJsonArray {
                result.conflicts.take(5).forEach { c ->
                    add(buildJsonObject {
                        put("entityId", c.entityId)
                        put("reason", c.reason)
                    })
                }
            })
        }
        when (val q = result.queryPayload) {
            is LedgerQueryPayload.Aggregate -> put("aggregate", buildJsonObject {
                if (scopes.sendMerchants && scopes.sendCategories && scopes.sendAccounts && scopes.sendLedgers && scopes.sendPlatforms && scopes.sendPeople) put("scopeLabel", q.scopeLabel)
                put("matchedOriginalCount", q.matchedOriginalCount)
                put("matchedOffsetCount", q.matchedOffsetCount)
                put("netAmountCents", q.netAmountCents)
                put("netAmountYuan", FormatUtils.formatYuan(q.netAmountCents))
            })
            is LedgerQueryPayload.Candidates -> put("candidates", buildJsonObject {
                if (scopes.sendMerchants && scopes.sendCategories && scopes.sendAccounts && scopes.sendLedgers && scopes.sendPlatforms && scopes.sendPeople) put("scopeLabel", q.scopeLabel)
                put("totalMatchedCount", q.totalMatchedCount)
                q.ambiguousReason?.let { put("ambiguousReason", it) }
                put("rows", buildJsonArray {
                    q.rows.take(20).forEach { r ->
                        add(buildJsonObject {
                            put("stableId", r.stableId)
                            put("rowDigest", r.rowDigest)
                            put("amountCents", r.amountCents)
                            put("amountYuan", FormatUtils.formatYuan(r.amountCents))
                            put("date", FormatUtils.formatFullDate(r.occurredAtMillis))
                            if (scopes.sendCategories) {
                                put("categoryId", r.categoryId)
                                put("categoryName", r.categoryName)
                            }
                            if (scopes.sendMerchants) {
                                put("merchant", r.merchant)
                                put("note", r.note)
                            }
                            put("isOffset", r.isOffset)
                            put("isEventChild", r.isEventChild)
                        })
                    }
                })
            })
            is LedgerQueryPayload.SnapshotSummary -> put("snapshotSummary", buildJsonObject {
                if (scopes.sendMerchants && scopes.sendCategories && scopes.sendAccounts && scopes.sendLedgers && scopes.sendPlatforms && scopes.sendPeople) put("scopeLabel", q.scopeLabel)
                put("snapshot", buildJsonObject {
                    put("snapshotId", q.snapshot.snapshotId)
                    put("expectedCount", q.snapshot.expectedCount)
                    put("setDigest", q.snapshot.setDigest)
                })
                put("netAmountCents", q.netAmountCents)
                put("netAmountYuan", FormatUtils.formatYuan(q.netAmountCents))
                put("sampleRows", buildJsonArray {
                    q.sampleRows.take(5).forEach { r ->
                        add(buildJsonObject {
                            put("stableId", r.stableId)
                            put("amountCents", r.amountCents)
                            put("amountYuan", FormatUtils.formatYuan(r.amountCents))
                            put("date", FormatUtils.formatFullDate(r.occurredAtMillis))
                            if (scopes.sendCategories) put("categoryName", r.categoryName)
                            if (scopes.sendMerchants) {
                                put("merchant", r.merchant)
                                put("note", r.note)
                            }
                        })
                    }
                })
            })
            null -> Unit
        }
    }.toString()

    internal fun toReceiptMeta(result: LedgerToolResult, scopeLabel: String): AiHarnessReceiptMeta =
        AiHarnessReceiptMeta(
            operationId = result.operationId,
            tool = result.tool.name,
            status = result.status.name,
            scopeLabel = scopeLabel.ifBlank { result.queryPayload?.scopeLabel.orEmpty() },
            affectedCount = when {
                result.changes.isNotEmpty() -> result.changes.size
                result.confirmation != null -> result.confirmation!!.affectedCount
                result.queryPayload is LedgerQueryPayload.Aggregate ->
                    (result.queryPayload as LedgerQueryPayload.Aggregate).matchedOriginalCount
                result.queryPayload is LedgerQueryPayload.Candidates ->
                    (result.queryPayload as LedgerQueryPayload.Candidates).totalMatchedCount
                result.queryPayload is LedgerQueryPayload.SnapshotSummary ->
                    (result.queryPayload as LedgerQueryPayload.SnapshotSummary).snapshot.expectedCount
                else -> 0
            },
            changes = result.changes.take(8).map { AiHarnessChangeItem(it.entityId, it.summary) },
            conflicts = result.conflicts.take(8).map { AiHarnessConflictItem(it.entityId, it.reason) },
            candidateRows = (result.queryPayload as? LedgerQueryPayload.Candidates)?.rows?.take(20)?.map { row ->
                AiHarnessCandidateItem(
                    stableId = row.stableId,
                    rowDigest = row.rowDigest,
                    amountCents = row.amountCents,
                    occurredDate = FormatUtils.formatFullDate(row.occurredAtMillis),
                    categoryName = row.categoryName,
                    merchant = row.merchant,
                    note = row.note,
                    isOffset = row.isOffset,
                    isEventChild = row.isEventChild
                )
            }.orEmpty(),
            undoToken = result.undoToken,
            undoTokens = listOfNotNull(result.undoToken?.takeIf(String::isNotBlank))
        )

    private fun mergeUsage(a: AiUsageMetrics?, b: AiUsageMetrics?): AiUsageMetrics? {
        if (a == null) return b
        if (b == null) return a
        return a.copy(
            promptTokens = a.safePromptTokens.plusTokens(b.safePromptTokens),
            cachedTokens = a.safeCachedTokens.plusTokens(b.safeCachedTokens),
            completionTokens = a.safeCompletionTokens.plusTokens(b.safeCompletionTokens),
            totalTokens = a.safeTotalTokens.plusTokens(b.safeTotalTokens),
            reasoningTokens = a.safeReasoningTokens.plusTokens(b.safeReasoningTokens),
            latencyMs = a.latencyMs + b.latencyMs,
            usageReported = a.usageReported || b.usageReported
        )
    }
}

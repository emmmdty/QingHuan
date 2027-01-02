package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.CatalogAdapters
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.engine.bookkeeping.AssetAndSubscriptionParser
import com.tuanji.bookkeeping.engine.bookkeeping.AssetParseResult
import com.tuanji.bookkeeping.engine.bookkeeping.AssetSnapshotTextParser
import com.tuanji.bookkeeping.engine.bookkeeping.AssetSnapshotParseResult
import com.tuanji.bookkeeping.engine.bookkeeping.BookkeepingDomainGuard
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogCategory
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueAction
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueEngine
import com.tuanji.bookkeeping.engine.bookkeeping.IntentClassifier
import com.tuanji.bookkeeping.engine.bookkeeping.ParseIntent
import com.tuanji.bookkeeping.engine.memory.MemoryCommand
import com.tuanji.bookkeeping.engine.memory.MemoryCommandParser
import java.time.LocalDate
import java.time.ZoneId

/**
 * 对话前置路由决策：由 ViewModel 预览与 AiBookkeepingAgent 执行共用，
 * 保证本地拦截、整本工具路由与在线发送判定 100% 一致。
 */
internal sealed interface PreTurnDecision {
    data class NoWrite(val reply: String) : PreTurnDecision
    data class Blocked(val reason: String) : PreTurnDecision
    data class OffTopic(val reply: String) : PreTurnDecision
    data object Harness : PreTurnDecision
    data class Memory(val command: MemoryCommand) : PreTurnDecision
    data object Continue : PreTurnDecision
}

internal object TurnPlanner {

    const val REFUND_GUIDANCE_REPLY =
        "退款/报销不计入收入啦～请到对应支出账单的详情页点「退款 / 报销」，关联原支出做冲减，这样真实支出会准确减少。"

    /** 草稿取消属于本地账本操作，不能交给外部模型猜测或改写。 */
    fun cancellationCount(text: String): Int? {
        val count = Regex("""这([一二两三四五六七八九十\d]+)笔""").find(text.filterNot(Char::isWhitespace))
            ?.groupValues?.get(1) ?: return null
        return count.toIntOrNull() ?: "零一二三四五六七八九十".indexOf(count.replace('两', '二'))
    }

    fun isCancelPendingDraftsIntent(text: String): Boolean {
        val compact = text.filterNot(Char::isWhitespace).trimEnd('。', '！', '!')
        if (compact.isBlank() || compact.contains("筛选") || Regex("(?:别|不要|不想|不用)(?:取消|放弃)").containsMatchIn(compact)) return false
        if (Regex("""(?:算了[，,]?)?这(?:些|几|[两二三四五六七八九十\d]+)笔(?:草稿)?先?都?(?:别|不要)记了?""").matches(compact)) return true
        val asksCancel = compact.contains("取消") || compact.contains("放弃") || compact.contains("不用了")
        if (!asksCancel) return false
        return compact.contains("草稿") ||
            Regex("这(?:两|几|几笔|些)笔|这些账|这几笔账").containsMatchIn(compact)
    }

    /**
     * 第一阶段前置判定（无状态、极速、纯本机）：
     * 顺序严格固定：NoWrite -> Blocked -> OffTopic -> Harness -> Memory -> Continue。
     */
    fun planPreTurn(
        userText: String,
        hasImage: Boolean,
        hasPendingDraft: Boolean
    ): PreTurnDecision {
        DialogueEngine.noWriteReply(userText)?.let { return PreTurnDecision.NoWrite(it) }
        AiTurnRouter.blockedReason(userText)?.let { return PreTurnDecision.Blocked(it) }
        if (!hasImage && AiAppTool.page(userText) != null) return PreTurnDecision.Harness
        BookkeepingDomainGuard.checkOffTopic(userText, hasPendingDraft)?.let { return PreTurnDecision.OffTopic(it) }
        if (!hasImage && AiLedgerHarnessBridge.isHarnessIntent(userText, hasPendingDraft)) {
            return PreTurnDecision.Harness
        }
        MemoryCommandParser.parse(userText)?.let { return PreTurnDecision.Memory(it) }
        return PreTurnDecision.Continue
    }

    fun canReviewSnapshotLocally(text: String): Boolean =
        when (val parsed = AssetSnapshotTextParser.parse(text)) {
            is AssetSnapshotParseResult.Success -> true
            is AssetSnapshotParseResult.NeedsClarification -> !parsed.needsLanguageModel
            null -> false
        }

    /** 文本轮次资产/订阅解析判定（仅在无待补充草稿/待选账户上下文时触发）。 */
    fun planAssetSubscription(
        userText: String,
        hadPendingContext: Boolean,
        today: String,
        accounts: List<PaymentAccountEntity>,
        activeCategories: List<CategoryEntity>
    ): AssetParseResult? {
        if (hadPendingContext) return null
        val todayDate = runCatching { LocalDate.parse(today) }.getOrElse { LocalDate.now() }
        val catalogAccounts = CatalogAdapters.accounts(accounts)
        val catalogCategories = activeCategories.map {
            CatalogCategory(it.id, it.rootType.name, it.parentId, it.name, it.isArchived)
        }
        return AssetAndSubscriptionParser.parse(userText, todayDate, catalogAccounts, catalogCategories)
    }

    /** 判断文本是否明确在说「收到退款/报销款」（而非先垫付消费或待报销计划）。 */
    fun looksLikeReceivedRefundOrReimbursement(text: String): Boolean {
        val hasRefund = listOf("退款", "退钱", "退回", "报销", "返现", "退费", "退还", "已退").any { text.contains(it) }
        if (!hasRefund) return false
        if (Regex("""待报销|要报销|去报销|申请报销|之后报销|以后报销|再报销|没报销|未报销|还没报销""").containsMatchIn(text)) return false
        val hasIncoming = listOf(
            "收到", "到账", "退回", "退了", "返现", "报了", "报销了", "给报", "已报", "退款", "退钱", "退费", "已退", "报销"
        ).any { text.contains(it) }
        val hasPurchase = listOf(
            "买了", "花了", "消费", "垫付", "支付", "付款", "住宿", "打车", "吃饭", "聚餐", "购物", "充值"
        ).any { text.contains(it) }
        return hasIncoming && !hasPurchase
    }

    /** 退款/报销由本地确定性匹配原支出并登记冲减，不走在线写作模型或旧的纯引导回复。 */
    fun isRefundRequest(text: String): Boolean {
        val trimmed = text.trim()
        if (Regex("""撤销|取消|假如|假设|如果|申请|还没|没有收到|没收到|未收到|还未|没到账|未到账|待退款|待报销|别退|不要退|退了多少|[?？]|吗[。！!]*$""").containsMatchIn(trimmed)) return false
        if (Regex("""(?:给我|那笔|这笔|商家)退了\s*[¥￥\d零一二两三四五六七八九十百千万]""").containsMatchIn(trimmed)) return true
        // “退款到账了吗/退款多少”是查账询问，不是要立即登记冲减。
        if (Regex("""(?:退款|退费|报销).{0,6}(?:到账)?(?:了)?(?:吗|没|没有)[？?]?$|有没有.{0,6}(?:退款|退费|报销)|(?:退款|退费|报销).{0,4}多少""")
                .containsMatchIn(trimmed)
        ) return false
        return looksLikeReceivedRefundOrReimbursement(text) || IntentClassifier.classify(text) == ParseIntent.REFUND
    }

    /**
     * 完整纯文本路由预览：与 [AiBookkeepingAgent.handleUserPrompt] 共享全部前置规则。
     * 传入 [onlineModelAvailable] 表示已配置且允许联网的在线模型：除了不记账/越权/记忆等
     * 本地硬边界，其余自然语言（含域外请求、查账、资产）默认放行给 AI，本地规则仅作离线兜底。
     */
    fun previewLocalTurnRoute(
        userText: String,
        state: ConversationState,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        people: List<PersonEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: String = ZoneId.systemDefault().id,
        onlineModelAvailable: Boolean = false
    ): ChatTurnRoute {
        when (planPreTurn(userText, hasImage = false, hasPendingDraft = state.pendingDraft != null)) {
            is PreTurnDecision.NoWrite,
            is PreTurnDecision.Blocked,
            is PreTurnDecision.Memory -> return ChatTurnRoute.LOCAL_ONLY
            is PreTurnDecision.OffTopic -> if (!onlineModelAvailable) return ChatTurnRoute.LOCAL_ONLY
            PreTurnDecision.Harness -> return ChatTurnRoute.HARNESS_ONLINE
            PreTurnDecision.Continue -> Unit
        }
        // 消费变化与长期未用订阅洞察：在线 AI 开启时统一交由在线工具回路，离线时走本地确定性洞察兜底。
        if (InsightRequest.parse(userText) != null) {
            return if (onlineModelAvailable) ChatTurnRoute.HARNESS_ONLINE else ChatTurnRoute.LOCAL_ONLY
        }
        val activeCategories = categories.filter { !it.isArchived }
        val activeAccounts = accounts.filter { !it.isArchived }
        val hadPending = state.pendingDraft != null || state.awaitingAccountCandidates.isNotEmpty()
        // 在线模型开启时，退款/报销统一交由在线工具回路结合上下文查原单并登记冲减；离线时由本地 RefundFlow 兜底。
        if (!hadPending && isRefundRequest(userText)) {
            return if (onlineModelAvailable) ChatTurnRoute.HARNESS_ONLINE else ChatTurnRoute.LOCAL_ONLY
        }
        val resolvedZone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(resolvedZone).toLocalDate().toString()
        // 本函数在已配置在线模型的路径上使用：资产/订阅、查账和未解析的查账澄清默认交给 AI，
        // 本地规则只在无 AI、未授权或 AI 调用失败时作为兜底。
        if (planAssetSubscription(userText, hadPending, today, activeAccounts, activeCategories) != null) {
            return ChatTurnRoute.HARNESS_ONLINE
        }
        val local = LocalConversation.handle(
            text = userText,
            categories = activeCategories,
            ledgers = ledgers.filter { !it.isArchived },
            people = people.filter { !it.isArchived },
            platforms = platforms.filter { !it.isArchived },
            accounts = accounts,
            today = today,
            referenceTimeMillis = nowMillis,
            zoneId = zoneId,
            state = state
        )
        if (local.query != null) return ChatTurnRoute.HARNESS_ONLINE
        if (local.outcome.action == DialogueAction.ASK_CLARIFICATION &&
            local.outcome.state.pendingQuery == null &&
            (local.outcome.delegateToAi || IntentClassifier.classify(userText) == ParseIntent.QUERY)
        ) {
            return ChatTurnRoute.HARNESS_ONLINE
        }
        if (onlineModelAvailable && !hadPending) {
            // 在线 AI 开启且无本地待补草稿/待选账户上下文时，不再把 UPDATE_DRAFT 或 pendingQuery 澄清静默截断为 LOCAL_ONLY。
            return if (local.outcome.state.pendingQuery != null ||
                IntentClassifier.classify(userText) == ParseIntent.QUERY ||
                AiQueryHeuristics.isAnalysisIntent(userText)
            ) {
                ChatTurnRoute.HARNESS_ONLINE
            } else {
                ChatTurnRoute.WRITE_ONLINE
            }
        }
        val looksLikeAnalysis = AiQueryHeuristics.isAnalysisIntent(userText)
        if (local.outcome.action == DialogueAction.CHAT &&
            !looksLikeAnalysis &&
            isRefundRequest(userText)
        ) {
            return ChatTurnRoute.LOCAL_ONLY
        }
        return AiTurnRouter.route(
            localAction = local.outcome.action,
            hadPendingContext = hadPending,
            looksLikeAnalysisFallback = looksLikeAnalysis
        )
    }
}

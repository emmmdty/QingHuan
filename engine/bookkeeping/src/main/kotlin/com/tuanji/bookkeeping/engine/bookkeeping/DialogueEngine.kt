package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.core.model.TimePrecision
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class CatalogLedger(
    val id: Long,
    val name: String,
    val isDefault: Boolean = false,
    val archived: Boolean = false
)

data class CatalogPerson(
    val id: Long,
    val name: String,
    val parentId: Long? = null,
    val parentName: String? = null,
    val archived: Boolean = false
) {
    /** 同名歧义时展示的完整标签，例如“朋友·小王”。 */
    val label: String
        get() = if (!parentName.isNullOrBlank()) "$parentName·$name" else name
}

data class DialogueCatalog(
    val categories: List<CatalogCategory> = emptyList(),
    val ledgers: List<CatalogLedger> = emptyList(),
    val people: List<CatalogPerson> = emptyList(),
    val platforms: List<CatalogPlatform> = emptyList(),
    val accounts: List<CatalogAccount> = emptyList()
)

/**
 * 会话内的草稿镜像。字段与落库草稿一致，但用字符串/ID 记录，便于纯引擎重放。
 * 未补全的草稿（缺金额）存放在 [ConversationState.pendingDraft]，不会直接展示确认卡片。
 */
data class DialogueDraft(
    val draftId: String? = null,
    val rootType: String = "EXPENSE",
    val amountCents: Long? = null,
    val categoryName: String = "待分类",
    val ledgerNames: List<String> = emptyList(),
    val merchant: String = "",
    val platformName: String = "",
    val paymentAccountName: String = "",
    val personId: Long? = null,
    val personName: String = "",
    val personCandidates: List<CatalogPerson> = emptyList(),
    val occurredDate: String = "",
    /** 显式时分（HH:mm 或 HH:mm:ss）；只有日期时为空，不伪造时刻（A11）。 */
    val occurredTime: String = "",
    val note: String = "",
    val sourceText: String = ""
) {
    val hasPositiveAmount: Boolean get() = amountCents != null && amountCents > 0L
}

data class QueryFocus(
    val categoryId: Long? = null,
    val categoryName: String? = null,
    val personId: Long? = null,
    val personName: String? = null,
    val merchant: String? = null,
    val excludeCategory: Boolean = false,
    val accountId: Long? = null,
    val accountName: String? = null,
    val platformId: Long? = null,
    val platformName: String? = null,
    val amount: QueryAmount? = null,
    val item: String? = null
) {
    val isEmpty: Boolean
        get() = categoryId == null && categoryName == null && personId == null && personName == null &&
            item == null && merchant == null && accountId == null && platformId == null && amount == null

    fun labels(): List<String> = buildList {
        if (item != null) add("商品 $item") else categoryName?.takeIf { it.isNotBlank() }?.let { add(if (excludeCategory) "排除 $it" else "分类 $it") }
        personName?.takeIf { it.isNotBlank() }?.let { add("关联人 $it") }
        merchant?.takeIf { it.isNotBlank() }?.let { add("商户 $it") }
        accountName?.let { add("账户 $it") }
        platformName?.let { add("平台 $it") }
        amount?.let { add("原单 ${it.label}") }
    }

    fun describe(): String = labels().joinToString("，")
}

data class QueryContext(
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val windowExplicit: Boolean = true,
    val focus: QueryFocus = QueryFocus(),
    val income: Boolean = false,
    val metric: QueryMetric = QueryMetric.TOTAL,
    val review: Boolean = false,
    val compare: Boolean = false
) {
    fun describe(): String =
        if (focus.isEmpty) title else "$title（${focus.describe()}）"
}

/** 仅保留在当前会话，下一轮补齐有歧义的查询条件。 */
data class PendingQuery(
    val base: QueryContext,
    val candidates: List<CatalogPerson> = emptyList(),
    val payments: List<PaymentChoice> = emptyList()
)

data class ConversationState(
    val sessionId: Long? = null,
    val ledgerEpoch: Long = 0L,
    /** 正在追问缺项的草稿（例如已说“昨天和小王吃饭”，等待金额/同名选择）。 */
    val pendingDraft: DialogueDraft? = null,
    /** 最近一次展示给用户的草稿；只有唯一草稿时才能承接“改成支付宝”“他转了93”。 */
    val activeDraft: DialogueDraft? = null,
    val activeDraftSaved: Boolean = false,
    /** 最近一次展示多笔草稿，没有唯一指代对象。 */
    val activeDraftAmbiguous: Boolean = false,
    /** 支付渠道已确定但资金账户有多个候选，等待用户选择（不自动猜）。 */
    val awaitingAccountCandidates: List<String> = emptyList(),
    /** 最近一次查询的时间窗与筛选条件，供“上周呢”“那餐饮呢”承接。 */
    val lastQuery: QueryContext? = null,
    /** 查询因同名关联人待选择（不自动选定，等待下一轮选人后续接）。 */
    val pendingQuery: PendingQuery? = null
) {
    fun isQueryCorrection(text: String) = lastQuery != null && pendingDraft == null &&
        activeDraft == null && QueryTerms.isCorrection(text.trim())

    /** 跨会话、切换会话、恢复备份（账本纪元变化）或锁定后清空悬空指代。 */
    fun forSession(sessionId: Long?, ledgerEpoch: Long): ConversationState =
        if (this.sessionId == sessionId && this.ledgerEpoch == ledgerEpoch) this
        else ConversationState(sessionId = sessionId, ledgerEpoch = ledgerEpoch)
}

data class DialogueInput(
    val text: String,
    val referenceDate: LocalDate,
    val referenceTimeMillis: Long,
    val zoneId: String = "Asia/Shanghai",
    val sessionId: Long? = null,
    val ledgerEpoch: Long = 0L
)

enum class DialogueAction {
    /** 生成了可确认的草稿卡片。 */
    CREATE_DRAFTS,
    /** 原地更新已有草稿（不改 draftId，不新增账单）。 */
    UPDATE_DRAFT,
    /** 追问缺项/选择歧义/不支持的范围，不创建草稿。 */
    ASK_CLARIFICATION,
    /** 查询意图，只返回查询上下文，不写账。 */
    ANSWER_QUERY,
    /** 明确拒绝（退款/AA/应收/已入账草稿修改等），不写账。 */
    REJECTED,
    /** 没有识别到记账/查询/修正意图，可由上层交给在线模型或给出默认引导。 */
    CHAT
}

data class DialogueOutcome(
    val action: DialogueAction,
    val replyText: String,
    val state: ConversationState,
    val drafts: List<DialogueDraft> = emptyList(),
    val updatedDraft: DialogueDraft? = null,
    val query: QueryContext? = null,
    /** 用户取消草稿时要随回复一起失效的卡片 draftId（不包含已入账草稿）。 */
    val cancelledDraftId: String? = null,
    /** 本地规则没能解析的自然语言查账请求；在线模型可用时应交给数据库工具回路继续理解。 */
    val delegateToAi: Boolean = false
)

data class QueryResolution(
    val query: QueryContext? = null,
    val needsClarification: String? = null,
    val pendingQuery: PendingQuery? = null,
    /** 规则无法确定条件（而非日期/金额明确非法）时，允许在线模型接管解释。 */
    val delegateToAi: Boolean = false
)

/**
 * A09 多轮对话与指代纯引擎：
 * - 同一会话内承接缺项补充（“昨天和小王吃饭” → “186”）、修正（“不对，是支付宝”）、
 *   “再记一笔/一样的”与查询上下文（“昨天花了多少” → “上周呢”）；
 * - 同名关联人、渠道词对应多个扣款账户时只列候选，不自动选定；
 * - AA/分摊/代收等复杂交易明确说明暂不支持，不伪装入账；查询不创建草稿。
 * 引擎无状态副作用，会话状态由调用方保存并在锁屏/切换会话/恢复后重置。
 */
object DialogueEngine {

    private const val wallet = "(?:微信(?:零钱通|零钱)?|支付宝(?:余额)?|银行卡|储蓄卡|余额宝)"
    private const val transferAmount = "[0-9一二两三四五六七八九十百千万零点.]+(?:元|块钱|块)?"
    private val unconfirmedReceipt = Regex("""(?:没(?:有)?|未(?:能)?|尚未)(?:收到|到账|入账|收款)""")
    private val unspecifiedTransfer = Regex("""(?:今天|昨天|刚才)?转入(?:了)?[¥￥]?${transferAmount}[。！!]?""")
    // 只拦明确的单笔本人划转，带人名、用途或混合多笔的句子不能整句忽略。
    private val internalTransfer = Regex(
        """(?:今天|昨天|刚才)?(?:我)?(?:从|把)?(?:自己的?|我的)?${wallet}(?:里|上)?转(?:了|账)?(?:${transferAmount})?(?:到|入|至)(?:自己的?|我的|本人)?${wallet}(?:里|上)?(?:${transferAmount})?[。！!]?"""
    )
    private val declineWrite = Regex("""(?:不要|别|不用|无需|禁止|请勿|暂不)(?:帮我|给我|自动|再)?(?:记账|记帐|记入|记录|入账|新增账单|记(?:下)?(?:这|那)笔)""")
    private val undoBill = Regex("""^(?:请|帮我)?撤销(?:刚才的?|上一|上|这|那)?(?:一?笔)?(?:账单|记录|交易)?[。！!？?]*$""")

    /** 即使同句带金额或附件，明确拒绝记账的请求也不能生成草稿或转交在线模型。 */
    fun noWriteReply(text: String): String? = when {
        declineWrite.containsMatchIn(text) -> "本次未记账，也没有发送给在线模型。"
        undoBill.matches(text.trim()) -> "请在对应的记账卡片点「撤销」。本次没有改动账单。"
        else -> null
    }

    fun handle(
        input: DialogueInput,
        catalog: DialogueCatalog,
        state: ConversationState = ConversationState(),
        newDraftId: () -> String = { UUID.randomUUID().toString().take(8) }
    ): DialogueOutcome {
        val text = input.text.trim()
        var working = state.forSession(input.sessionId, input.ledgerEpoch)
            .copy(sessionId = input.sessionId, ledgerEpoch = input.ledgerEpoch)
        if (text.isEmpty()) {
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "要记一笔还是查账呢？可以说“午饭 25”或“昨天花了多少”。",
                state = working
            )
        }

        noWriteReply(text)?.let { reply ->
            // 拒绝写入仍可在本机查账。只解析明确的查询子句，不回到记账、记忆或工具路由。
            val lookup = declineWrite.replace(text, "").removePrefix("先").trim(' ', '，', ',', '。', '！')
                .substringBefore('？').substringBefore('?')
                .replace(Regex("""^(?:先)?(?:请|帮我)?(?:光|只|就)?(?:查|看)(?:一下|一查|一看|查|看|下)?"""), "")
                .replace("一整年", "")
            if (declineWrite.containsMatchIn(text) &&
                Regex("收入|支出|消费|花了|花费|账单").containsMatchIn(lookup) &&
                IntentClassifier.classify(lookup) == ParseIntent.QUERY &&
                !Regex("删除|修改|清空|新增|忽略|假如|举例").containsMatchIn(text)
            ) {
                val resolved = resolveQuery(input.copy(text = lookup), catalog)
                resolved.query?.let { query ->
                    return DialogueOutcome(
                        DialogueAction.ANSWER_QUERY, "已在本机查询，未记账。",
                        working.copy(lastQuery = query, pendingQuery = null), query = query
                    )
                }
                resolved.needsClarification?.let {
                    return DialogueOutcome(DialogueAction.ASK_CLARIFICATION, it, working)
                }
            }
            return DialogueOutcome(action = DialogueAction.REJECTED, replyText = reply, state = working)
        }

        if (PastedOrder.isTable(text)) {
            val payment = PastedOrder.asPayment(text)
                ?: return DialogueOutcome(DialogueAction.ASK_CLARIFICATION, "请一起粘贴同一时间的商品与费用表，或直接说整单实付金额。", working)
            return handle(input.copy(text = payment), catalog, working, newDraftId)
        }

        if (internalTransfer.matches(text.filterNot(Char::isWhitespace))) {
            return DialogueOutcome(
                action = DialogueAction.REJECTED,
                replyText = "看起来是自己的账户间转账，未计入收支。需要保留流水时，可在手记中选择「不计收支」。",
                state = working
            )
        }

        val parseInput = ParseInput(
            text = text,
            referenceDate = input.referenceDate,
            referenceTimeMillis = input.referenceTimeMillis,
            zoneId = input.zoneId
        )
        val intent = if (working.isQueryCorrection(text)) ParseIntent.QUERY
        else IntentClassifier.classify(text)
        if (intent != ParseIntent.QUERY && unconfirmedReceipt.containsMatchIn(text)) {
            return DialogueOutcome(
                action = DialogueAction.REJECTED,
                replyText = "款项还没到账，本次没有记账。",
                state = working
            )
        }
        if (unspecifiedTransfer.matches(text.filterNot(Char::isWhitespace))) {
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "这笔转入是收入，还是自己账户间的转账？如果是收入，请说“收入”和金额。",
                state = working
            )
        }
        val amountFillCents = parseAmountFillCents(text)
        val correctionInput = intent == ParseIntent.UPDATE || isCorrectionLike(text)
        val personContext = working.activeDraft?.personName?.takeIf { it.isNotBlank() }
            ?: working.pendingDraft?.personName?.takeIf { it.isNotBlank() }
        val splitFollowUp = looksLikeSplitOrTransferFollowUp(text, personContext)
        val newCreateWithAmount = intent == ParseIntent.CREATE && amountFillCents == null
        val interruptingIntent = intent == ParseIntent.QUERY || intent == ParseIntent.REFUND ||
            correctionInput || splitFollowUp || newCreateWithAmount

        // 0. 明确取消待补/待确认草稿
        if (isCancelCommand(text) && hasContext(working)) {
            if (working.pendingQuery != null) {
                return DialogueOutcome(DialogueAction.ASK_CLARIFICATION, "已取消本次查询。", working.copy(pendingQuery = null))
            }
            val cancelledId = working.activeDraft?.draftId?.takeIf { !working.activeDraftSaved }
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "好的，已取消这笔还没处理的草稿（卡片不再可确认入账，已入账的账单不受影响）。",
                state = working.copy(
                    pendingDraft = null,
                    activeDraft = null,
                    activeDraftSaved = false,
                    activeDraftAmbiguous = false,
                    awaitingAccountCandidates = emptyList(),
                    pendingQuery = null
                ),
                cancelledDraftId = cancelledId
            )
        }

        // 0.5 “再来一笔”“一样的”优先于待选择状态，不能被同名选人拦截
        if (isAnotherCommand(text)) {
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "好的，另起一笔。直接说要记什么（例如“午饭 25”），上一笔草稿不会被改动。",
                state = working.copy(
                    pendingDraft = null,
                    activeDraft = null,
                    activeDraftSaved = false,
                    activeDraftAmbiguous = false,
                    awaitingAccountCandidates = emptyList(),
                    pendingQuery = null
                )
            )
        }
        if (isSameAsLastCommand(text)) {
            val last = working.activeDraft
            if (last == null || !last.hasPositiveAmount) {
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = "还没有可参照的上一笔草稿。直接说这次的金额和用途就行。",
                    state = working
                )
            }
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "上一笔是：${describeDraft(last)}。如果要再记一笔，请说出这次的金额和日期（不会自动再记一笔）。",
                state = working
            )
        }

        // 0.6 查询因同名关联人待选择：下一轮选人后继续完成查询
        val pendingQuery = working.pendingQuery
        if (pendingQuery != null && pendingQuery.payments.isNotEmpty()) {
            val choice = QueryTerms.selection(text, pendingQuery.payments)
            if (choice != null) {
                val query = pendingQuery.base.copy(focus = choice.applyTo(pendingQuery.base.focus))
                return DialogueOutcome(DialogueAction.ANSWER_QUERY, "已按「${query.describe()}」查询。",
                    working.copy(pendingQuery = null, lastQuery = query), query = query)
            }
            if (!interruptingIntent) return askPaymentChoice(working, pendingQuery)
            working = working.copy(pendingQuery = null)
        } else if (pendingQuery != null && !interruptingIntent) {
            when (val selection = resolvePersonSelection(text, pendingQuery.candidates)) {
                is PersonSelection.Resolved -> {
                    val query = pendingQuery.base.copy(
                        focus = pendingQuery.base.focus.copy(
                            personId = selection.person.id,
                            personName = selection.person.name
                        )
                    )
                    return DialogueOutcome(
                        action = DialogueAction.ANSWER_QUERY,
                        replyText = "已按「${query.describe()}」查询，不会改动账本。",
                        state = working.copy(pendingQuery = null, lastQuery = query),
                        query = query
                    )
                }
                is PersonSelection.Ambiguous ->
                    return askQueryPersonChoice(working, pendingQuery)
                is PersonSelection.None -> {
                    if (intent != ParseIntent.UNKNOWN || amountFillCents != null) {
                        working = working.copy(pendingQuery = null)
                    } else {
                        return askQueryPersonChoice(working, pendingQuery, prefix = "没听清是哪位。")
                    }
                }
            }
        }

        // 1. 待补草稿的同名关联人选择（金额已补齐但关联人有多位同名）
        val pendingChoice = working.pendingDraft?.takeIf { it.personCandidates.size > 1 && it.personId == null }
        if (pendingChoice != null && (amountFillCents != null || !interruptingIntent)) {
            if (amountFillCents != null && pendingChoice.amountCents == null) {
                val updatedPending = pendingChoice.copy(amountCents = amountFillCents)
                return askPersonChoice(
                    working.copy(pendingDraft = updatedPending),
                    updatedPending,
                    pending = true,
                    prefix = "已记下金额 ${yuanText(amountFillCents)}。"
                )
            }
            when (val selection = resolvePersonSelection(text, pendingChoice.personCandidates)) {
                is PersonSelection.Resolved -> {
                    val updated = pendingChoice.copy(
                        personId = selection.person.id,
                        personName = selection.person.name,
                        personCandidates = emptyList()
                    )
                    return finalizePending(
                        working.copy(pendingDraft = updated),
                        updated,
                        catalog,
                        newDraftId
                    )
                }
                is PersonSelection.Ambiguous ->
                    return askPersonChoice(working, pendingChoice, pending = true, prefix = "")
                is PersonSelection.None -> {
                    if (isSkipPersonCommand(text)) {
                        val updated = pendingChoice.copy(personCandidates = emptyList())
                        return finalizePending(working.copy(pendingDraft = updated), updated, catalog, newDraftId)
                    }
                    return askPersonChoice(working, pendingChoice, pending = true, prefix = "没听清是哪位。")
                }
            }
        }

        // 2. 已展示草稿的同名关联人待选择（例如修正“改成小王”后出现两位同名）
        val activeChoice = working.activeDraft?.takeIf {
            it.personCandidates.size > 1 && it.personId == null && !working.activeDraftSaved
        }
        if (activeChoice != null && !interruptingIntent && amountFillCents == null) {
            when (val selection = resolvePersonSelection(text, activeChoice.personCandidates)) {
                is PersonSelection.Resolved -> {
                    val updated = activeChoice.copy(
                        personId = selection.person.id,
                        personName = selection.person.name,
                        personCandidates = emptyList()
                    )
                    val ledgers = computeLedgers(
                        catalog,
                        updated.sourceText.ifBlank { activeChoice.sourceText },
                        updated.personName
                    )
                    val finalDraft = updated.copy(ledgerNames = ledgers)
                    return DialogueOutcome(
                        action = DialogueAction.UPDATE_DRAFT,
                        replyText = "已把关联人设为「${selection.person.label}」。",
                        state = working.copy(activeDraft = finalDraft, awaitingAccountCandidates = emptyList()),
                        updatedDraft = finalDraft
                    )
                }
                is PersonSelection.Ambiguous ->
                    return askPersonChoice(working, activeChoice, pending = false, prefix = "")
                is PersonSelection.None -> {
                    if (isSkipPersonCommand(text)) {
                        val updated = activeChoice.copy(personCandidates = emptyList())
                        return DialogueOutcome(
                            action = DialogueAction.UPDATE_DRAFT,
                            replyText = "好的，这笔不关联到具体的人。",
                            state = working.copy(activeDraft = updated),
                            updatedDraft = updated
                        )
                    }
                    return askPersonChoice(working, activeChoice, pending = false, prefix = "没听清是哪位。")
                }
            }
        }

        // 3. 扣款账户候选选择（渠道词有多个账户时不自动猜）
        if (intent != ParseIntent.QUERY && working.awaitingAccountCandidates.isNotEmpty() && working.activeDraft != null) {
            val active = working.activeDraft
            val chosen = resolveAccountSelection(text, working.awaitingAccountCandidates, catalog)
            if (chosen != null) {
                if (working.activeDraftSaved) return rejectSavedDraft(working)
                val updated = active.copy(paymentAccountName = chosen)
                return DialogueOutcome(
                    action = DialogueAction.UPDATE_DRAFT,
                    replyText = "已把扣款账户设为「$chosen」。",
                    state = working.copy(
                        activeDraft = updated,
                        awaitingAccountCandidates = emptyList()
                    ),
                    updatedDraft = updated
                )
            }
            if (amountFillCents != null) {
                // 纯金额交给后续分支；保留待选账户
            } else if (!interruptingIntent) {
                val labels = working.awaitingAccountCandidates.joinToString("、")
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = "没认出是哪个扣款账户，请直接回复：$labels（不会自动猜扣款卡）。",
                    state = working
                )
            } else {
                working = working.copy(awaitingAccountCandidates = emptyList())
            }
        }

        // 4. 查询意图：只带查询上下文，不创建或丢弃草稿
        if (intent == ParseIntent.QUERY) {
            val resolution = resolveQuery(input, catalog, working.lastQuery)
            val clarification = resolution.needsClarification
            if (clarification != null) {
                val stateWithPendingQuery = resolution.pendingQuery?.let { working.copy(pendingQuery = it) } ?: working
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = clarification,
                    state = stateWithPendingQuery,
                    delegateToAi = resolution.delegateToAi && resolution.pendingQuery == null
                )
            }
            val query = resolution.query!!
            val newState = working.copy(
                lastQuery = query,
                pendingQuery = null
            )
            return DialogueOutcome(
                action = DialogueAction.ANSWER_QUERY,
                replyText = "已按「${query.describe()}」查询，不会改动账本。",
                state = newState,
                query = query
            )
        }

        // 5. 退款/报销引导：不计入收入、不新增草稿
        if (intent == ParseIntent.REFUND) {
            return DialogueOutcome(
                action = DialogueAction.REJECTED,
                replyText = "退款/报销不计入收入啦～请到对应支出账单的详情页点「退款 / 报销」，关联原支出做冲减。",
                state = working
            )
        }

        // 6. AA/分摊/代收（“他转了93”“小王转我93”“三人aa”）：只解释和引导，不伪装入账
        if (splitFollowUp) {
            val resolvedPerson = personContext ?: when (val pr = resolvePersonFromText(text, catalog)) {
                is PersonResolution.Unique -> pr.person.name
                else -> null
            }
            val amount = parseLooseAmountCents(text)
            val amountPart = amount?.let { " ${yuanText(it)}" } ?: ""
            val reply = if (resolvedPerson == null) {
                "你说的「他/她」指的是谁？另外，AA/代付收回、借出与还款目前还不能自动入账，这笔${amountPart}先不会写入账本。"
            } else {
                "「$resolvedPerson」转的$amountPart 看起来是 AA/代付收回或还款。当前版本不支持自动登记应收/分摊，这笔先不写入账本，也不会当成新收入。若是对刚才原支出的退款/报销，请到那笔账单详情页点「退款 / 报销」做冲减。"
            }
            return DialogueOutcome(
                action = DialogueAction.REJECTED,
                replyText = reply,
                state = working
            )
        }

        // 8. 修正/更正（“不对，是支付宝”“改成昨天”“金额改成200”）
        if (correctionInput) {
            return handleCorrection(text, parseInput, working, catalog, newDraftId)
        }

        // 8.5 显式日期无效（如 2月30日）：在进入新增解析前就追问，不按今天兜底
        if (TimeExpressionParser.hasDateExpression(text) &&
            TimeExpressionParser.parseDate(text, parseInput) == null
        ) {
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "这个日期不存在或格式不对，请确认具体日期后再记（不会自动按今天入账）。",
                state = working
            )
        }

        // 9. 纯金额补充（“186”“38块5”“一百八十六”）：只承接待补草稿，绝不凭空新建或覆盖已展示草稿
        if (amountFillCents != null) {
            val pending = working.pendingDraft
            if (pending != null) {
                val updated = pending.copy(amountCents = amountFillCents)
                return finalizePending(working.copy(pendingDraft = updated), updated, catalog, newDraftId)
            }
            if (working.activeDraft != null) {
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = "这 ${yuanText(amountFillCents)} 是要修改刚才草稿的金额，还是另记一笔？修改请说“改成 ${yuanText(amountFillCents)}”，新记请说清用途（例如“午饭 ${yuanText(amountFillCents)}”）。",
                    state = working
                )
            }
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "这 ${yuanText(amountFillCents)} 是要记什么？请补充用途，例如“午饭 ${yuanText(amountFillCents)}”（我不会只凭一个数字自动入账）。",
                state = working
            )
        }

        // 10. 普通新增：先走统一解析引擎
        val parsed = BookkeepingTextParser.parse(parseInput)
        if (parsed.intent == ParseIntent.CREATE) {
            val built = buildDraftsFromParsed(parsed, catalog)
            val ambiguousDraft = built.firstOrNull { it.personCandidates.size > 1 && it.personId == null }
            if (ambiguousDraft != null) {
                val pendingWithCandidates = ambiguousDraft.copy(draftId = null)
                return askPersonChoice(
                    working.copy(
                        pendingDraft = pendingWithCandidates,
                        activeDraft = null,
                        activeDraftSaved = false,
                        activeDraftAmbiguous = false,
                        awaitingAccountCandidates = emptyList(),
                        pendingQuery = null
                    ),
                    pendingWithCandidates,
                    pending = true,
                    prefix = "提到了同名关联人，先确认是哪一位。"
                )
            }
            if (built.isNotEmpty()) {
                val finalDrafts = built.map { it.copy(draftId = it.draftId ?: newDraftId()) }
                val ambiguousAccounts = if (finalDrafts.size == 1 && finalDrafts.single().paymentAccountName.isEmpty()) {
                    AccountMatcher.ambiguousBankCandidates(finalDrafts.single().sourceText, catalog.accounts)
                        .map { it.name }
                } else emptyList()
                val newState = working.copy(
                    pendingDraft = null,
                    activeDraft = if (finalDrafts.size == 1) finalDrafts.first() else null,
                    activeDraftSaved = false,
                    activeDraftAmbiguous = finalDrafts.size > 1,
                    awaitingAccountCandidates = ambiguousAccounts,
                    pendingQuery = null
                )
                val accountNote = if (ambiguousAccounts.isNotEmpty()) {
                    " 该银行有多张可选账户（${ambiguousAccounts.joinToString("、")}），请在草稿中选择扣款账户，或直接回复账户名。"
                } else ""
                val reply = if (finalDrafts.size == 1) {
                    "已帮你整理出 1 笔草稿，核对无误点「确认入账」即可 👇$accountNote"
                } else {
                    "已帮你整理出 ${finalDrafts.size} 笔草稿，核对无误点「确认入账」即可 👇"
                }
                return DialogueOutcome(
                    action = DialogueAction.CREATE_DRAFTS,
                    replyText = reply,
                    state = newState,
                    drafts = finalDrafts
                )
            }
            // 解析到 CREATE 但金额冲突/缺少实付：提示核对，不静默取最大数字
            val warning = parsed.warnings.firstOrNull { it.contains("多个不同") || it.contains("缺少实付") || it.contains("原价") }
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = warning?.let { "$it，请补充或确认实付金额。" }
                    ?: "这笔的金额还没确定，请告诉我是多少钱？",
                state = working
            )
        }

        // 11. 提到消费/收入但没给金额：只问最关键的缺项（金额优先）
        val looksIncomplete = looksLikeIncompleteBookkeeping(text, parseInput, catalog)
        if (looksIncomplete) {
            val pending = buildPendingDraft(text, parseInput, catalog)
            val newState = working.copy(
                pendingDraft = pending,
                activeDraft = null,
                activeDraftSaved = false,
                activeDraftAmbiguous = false,
                awaitingAccountCandidates = emptyList(),
                pendingQuery = null
            )
            val summary = describeDraft(pending)
            val reply = "好的，$summary。${askAmountText(pending)}"
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = reply,
                state = newState
            )
        }

        return DialogueOutcome(
            action = DialogueAction.CHAT,
            replyText = "",
            state = working
        )
    }

    /**
     * 仅短追问、查询纠正和清除筛选承接上轮时间。新问题默认本月，无法定位的条件先追问。
     */
    fun resolveQuery(
        input: DialogueInput,
        catalog: DialogueCatalog,
        previous: QueryContext? = null
    ): QueryResolution {
        val raw = input.text.trim()
        val text = QueryTerms.normalize(raw, input.referenceDate.year)
        if (QueryTerms.isDimension(raw)) {
            return QueryResolution(needsClarification = "请说出要查的账户或平台名称，例如“那用花呗呢”。")
        }
        if (Regex("不计收支|退款|报销|转了|转账|帮我记").containsMatchIn(text)) {
            return QueryResolution(needsClarification = "暂不支持这样合并查询。请单独问收入或净支出，退款和报销已冲减支出。")
        }
        if (containsUnsupportedRangeCue(text)) {
            return QueryResolution(
                needsClarification = "暂时不支持这个时间范围，可以试试昨天、本周、上周、本月、上月、今年或具体日期。"
            )
        }
        val clear = listOf("清除筛选", "取消筛选", "全部分类", "所有分类", "不限制分类").any(text::contains)
        val explicitMetric = QueryTerms.metric(text)
        // “那上个月有几笔呢”仍是上一轮的账户/分类追问，指标变化不应丢掉已有筛选；
        // “那2026年一共消费了多少钱呢”这类带汇总词的新口径问题不沿用上轮筛选。
        val followUp = QueryTerms.isCorrection(raw) ||
            (previous != null &&
                (text.startsWith("那") || text.startsWith("再看") || text.trimEnd('？', '?', '。').endsWith("呢")) &&
                !Regex("一共|总共|合计|多少|复盘|分析").containsMatchIn(text))
        val metric = explicitMetric ?: if (clear || (followUp && !text.contains("多少"))) previous?.metric ?: QueryMetric.TOTAL
            else QueryMetric.TOTAL
        val prior = previous.takeIf { clear || followUp }
        val parsed = QueryTerms.splitAmount(text)
            ?: return QueryResolution(needsClarification = "请用数字分开说金额的上下限，例如“50元以上、100元以内”。")
        val token = QueryTerms.platformToken(parsed.rest, catalog)
        val platform = token?.let { ChannelMatcher.match(listOf(it), catalog.platforms) }
        if (token != null && platform == null) {
            return QueryResolution(needsClarification = "请说明消费平台的完整名称。", delegateToAi = true)
        }
        val terms = if (token == null) parsed.rest else QueryTerms.withoutPlatform(parsed.rest, token)
        val compareMonths = Regex("本月|这个月").containsMatchIn(terms) && Regex("上个?月").containsMatchIn(terms) &&
            Regex("比|同期|多花|少花").containsMatchIn(terms)
        val timeText = QueryTerms.latest.replace(terms, "").replace("全部分类", "").replace("所有分类", "")
        val explicitWindow = TimeExpressionParser.queryWindow(if (compareMonths) "本月" else timeText, input.referenceTimeMillis, input.zoneId)
        val isReview = Regex("分析|复盘|报告|预测|收支|结余|消费规律|消费习惯|消费模式|消费趋势|规律|趋势").containsMatchIn(text)
        val bareRecentReview = explicitWindow?.title?.contains("范围未识别") == true &&
            isReview && Regex("最近|近期").containsMatchIn(timeText)
        val dates = QueryTerms.dateCount(timeText)
        if (dates > (if (compareMonths) 2 else 1) || QueryTerms.invalidDate(timeText) ||
            (dates > 0 && explicitWindow == null) ||
            (explicitWindow?.title?.contains("范围未识别") == true && !bareRecentReview)) {
            return QueryResolution(needsClarification = "请指定一个明确的时间范围，例如“最近7天”或“2026-08-01”。")
        }
        val window = when {
            bareRecentReview -> {
                val zone = ZoneId.of(input.zoneId)
                val start = input.referenceDate.minusDays(89).atStartOfDay(zone).toInstant().toEpochMilli()
                QueryContext("近 90 天", start, input.referenceTimeMillis, false)
            }
            explicitWindow != null -> QueryContext(explicitWindow.title, explicitWindow.startMillis, explicitWindow.endMillis)
            prior != null -> prior.copy(windowExplicit = false)
            metric == QueryMetric.LATEST -> QueryContext("全部历史记录", 0L, input.referenceTimeMillis, false)
            metric == QueryMetric.FREQUENT_MERCHANT -> {
                val zone = ZoneId.of(input.zoneId)
                val start = input.referenceDate.minusDays(89).atStartOfDay(zone).toInstant().toEpochMilli()
                QueryContext("近 90 天", start, input.referenceTimeMillis, false)
            }
            else -> defaultMonthWindow(input.referenceTimeMillis, input.zoneId)
        }
        val exclude = Regex("不算|除去|排除|去掉|不含").containsMatchIn(text)
        val asksIncome = Regex("收入|赚了|收款(?!方|码)|到账").containsMatchIn(text) ||
            DirectionClassifier.infer(text).rootTypeKey == "INCOME"
        val asksExpense = Regex("支出|消费|花费|花了|多花|少花|花得|花最多").containsMatchIn(text)
        if (asksIncome && asksExpense) return QueryResolution(needsClarification = "想查收入还是支出？请分开问。")
        val income = asksIncome || (!asksExpense && (followUp || clear) && prior?.income == true)
        val prev = if (!clear && prior?.income == income) prior.focus else QueryFocus()
        val rest = QueryTerms.withoutDates(timeText).filterNot(Char::isWhitespace)
        val channel = QueryTerms.unspecifiedChannel(rest, catalog)
        val payments = QueryTerms.payments(rest, channel, catalog)
        if (payments.isEmpty() && (channel != null || AccountMatcher.hasAccountHint(rest))) {
            return QueryResolution(needsClarification = "没找到对应账户，请说出支付账户或消费平台的完整名称。")
        }
        val subject = QueryTerms.withoutPayments(rest, payments, channel)
        val direction = if (income) "INCOME" else "EXPENSE"
        val named = Regex("""(?<!现)在(?!用|花了|消费|付了|买|上|呢|多少|的|有几笔|支出|收入)([^，。？?]{1,32}?)(?=(?<!应)用|花了|消费|付了|买|花多少|是什么时候|呢|的?支出|的?收入|有?几笔|[，。？?]|$)""")
            .find(subject)?.groupValues?.get(1)
            ?.takeUnless { MerchantNormalizer.canonicalMerchant(it).isBlank() &&
                CategoryMatcher.isCategoryWord(direction, it, catalog.categories) }
        val merchant = named ?: MerchantNormalizer.canonicalMerchant(subject).ifBlank { null }
        val other = when {
            named != null -> subject.replaceFirst("在" + named, "")
            merchant != null -> subject.replace(merchant, "").replace(merchant.removeSuffix("咖啡").removeSuffix("出行"), "")
            else -> subject
        }
        val personResult = resolvePersonFromText(other, catalog)
        val person = (personResult as? PersonResolution.Unique)?.person
        val owner = person ?: (personResult as? PersonResolution.Ambiguous)?.candidates?.firstOrNull()
        val remaining = if (owner == null) other else other.replace(owner.label, "")
            .replace(owner.parentName.orEmpty() + owner.name, "").replace(owner.name, "")
        val word = QueryTerms.subject(remaining, payments.isNotEmpty())
        val directionWord = if (income) "收入" else "支出"
        val categoryWord = word.removeSuffix(directionWord).removePrefix(directionWord).trim('的')
        val purchaseSubject = categoryWord.replace(Regex("^购?买(?:过|了|的)?"), "").trim('的')
        val category = CategoryMatcher.queryCategory(direction, word, catalog.categories)
            ?: CategoryMatcher.queryCategory(direction, purchaseSubject.trimStart('喝', '去'), catalog.categories)
        if (exclude && category == null) {
            return QueryResolution(needsClarification = "要排除哪个分类？请说出分类名称。", delegateToAi = true)
        }
        val item = purchaseSubject.takeIf {
            !exclude && !income && it.isNotBlank() &&
                (it in listOf("电脑", "笔记本电脑") ||
                    (metric == QueryMetric.DETAIL && merchant == null && it != categoryWord &&
                        (it == "手机" || category == null && it.length >= 2)))
        }
        // “找一下 AutoDL 的历史订单”“搜一下海底捞的历史订单”这类明确找店问订单的请求，
        // 未知店名按商户关键词查询，不再被当成未知分类卡住；普通“未知分类花多少”仍先澄清。
        val latinMerchant = categoryWord.takeIf {
            !exclude && !income && category == null && item == null && merchant == null &&
                it.length >= 2 && Regex("[A-Za-z]").containsMatchIn(it)
        }
        val orderLookup = Regex("""订单|(?:找一下|找下|找找|搜一下|搜下|搜搜|翻一下).{0,24}(?:历史|记录|账单)""")
            .containsMatchIn(raw)
        val chineseMerchant = categoryWord.takeIf {
            !exclude && !income && category == null && item == null && merchant == null &&
                it.length >= 2 && orderLookup
        }
        val effectiveMerchant = merchant ?: latinMerchant ?: chineseMerchant
        if (item == null && category == null && latinMerchant == null && chineseMerchant == null &&
            categoryWord.isNotBlank() && categoryWord !in listOf("发薪", "资产盘点", "资产", "净值", "预算")) {
            return QueryResolution(
                needsClarification = "没能确定全部查询条件，请说出一个分类全名或用“在某家店”指定商户。",
                delegateToAi = true
            )
        }
        val keepCategory = category == null && effectiveMerchant == null && item == null
        var focus = prev.copy(
            item = if (keepCategory) prev.item else item,
            categoryId = if (keepCategory) prev.categoryId else category?.id,
            categoryName = if (keepCategory) prev.categoryName else category?.name,
            excludeCategory = if (keepCategory) prev.excludeCategory else exclude,
            personId = person?.id ?: prev.personId,
            personName = person?.name ?: prev.personName,
            merchant = effectiveMerchant ?: prev.merchant.takeIf { keepCategory },
            platformId = platform?.id ?: prev.platformId,
            platformName = platform?.name ?: prev.platformName,
            amount = parsed.amount ?: prev.amount
        )
        val needsPayment = payments.size > 1 || channel != null
        if (!needsPayment && payments.size == 1) focus = payments.single().applyTo(focus)
        val query = window.copy(focus = focus, income = income, metric = metric,
            review = isReview,
            compare = Regex("上个?月同期|同期|多花|少花|为什么|对比|比较").containsMatchIn(text) || compareMonths)
        if (personResult is PersonResolution.Ambiguous) {
            if (needsPayment) return QueryResolution(needsClarification = "请同时说出关联人分组和支付账户的完整名称。")
            val labels = personResult.candidates.joinToString(" / ") { it.label }
            return QueryResolution(needsClarification = "有同名关联人，请说明是哪一位，$labels。",
                pendingQuery = PendingQuery(query, personResult.candidates))
        }
        if (needsPayment) {
            val pending = PendingQuery(query, payments = payments)
            return QueryResolution(needsClarification = paymentQuestion(pending), pendingQuery = pending)
        }
        if (metric == QueryMetric.LATEST && focus.isEmpty &&
            !Regex("最近一笔|上一笔|(?:上次|最近一次)(?:消费|支出|收入|发薪|收款|到账|花了|是什么时候)").containsMatchIn(text)) {
            return QueryResolution(needsClarification = "请说出分类，或问“上次在某家店花了多少”。", delegateToAi = true)
        }
        return QueryResolution(query = query)
    }

    private fun paymentQuestion(pending: PendingQuery) =
        "想按哪个账户或平台查？请回复" + pending.payments.joinToString("、") { "「${it.label}」" } + "。"

    private fun askPaymentChoice(state: ConversationState, pending: PendingQuery) =
        DialogueOutcome(DialogueAction.ASK_CLARIFICATION, paymentQuestion(pending), state)

    private fun askQueryPersonChoice(
        state: ConversationState,
        pending: PendingQuery,
        prefix: String = ""
    ): DialogueOutcome {
        val name = pending.candidates.firstOrNull()?.name.orEmpty()
        val labels = pending.candidates.joinToString(" / ") { it.label }
        val reply = buildString {
            if (prefix.isNotBlank()) append("$prefix ")
            append("有 ${pending.candidates.size} 位同名关联人「$name」：$labels。请回复是哪一位（不会自动选定）。")
        }
        return DialogueOutcome(
            action = DialogueAction.ASK_CLARIFICATION,
            replyText = reply,
            state = state.copy(pendingQuery = pending)
        )
    }

    // ---------------------------------------------------------------------
    // 修正处理
    // ---------------------------------------------------------------------

    private fun handleCorrection(
        rawText: String,
        parseInput: ParseInput,
        working: ConversationState,
        catalog: DialogueCatalog,
        newDraftId: () -> String
    ): DialogueOutcome {
        val active = working.activeDraft
        val pending = working.pendingDraft
        val target: DialogueDraft
        val isActive: Boolean
        when {
            active != null -> {
                if (working.activeDraftSaved) return rejectSavedDraft(working)
                target = active
                isActive = true
            }
            pending != null -> {
                target = pending
                isActive = false
            }
            working.activeDraftAmbiguous -> {
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = "上次生成了多笔草稿，没法确定你要改哪一笔。请点对应草稿卡片的「修改」，或每次只留一笔再改。",
                    state = working
                )
            }
            else -> {
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = "目前没有可修改的草稿。请先说要记哪一笔（例如“昨天午饭 25”），再说“改成支付宝”。",
                    state = working
                )
            }
        }

        val core = stripCorrectionPrefix(rawText).trim()
        if (core.isEmpty()) {
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "想把哪一项改成什么？例如“改成支付宝”“日期改昨天”“金额改成 186”。",
                state = working
            )
        }

        val field = explicitCorrectionField(rawText)
        val allowAll = field == null
        var updated = target
        val changes = mutableListOf<String>()

        // 日期：只有未点名字段（自由修正）或明确“日期/时间改…”时才处理
        if (allowAll || field == CorrectionField.DATE) {
            val parsedDate = TimeExpressionParser.parseDate(core, parseInput.forText(core))
            if (parsedDate == null && TimeExpressionParser.hasDateExpression(core)) {
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = "这个日期不存在或格式不对，请确认具体日期（草稿没有被改动）。",
                    state = working
                )
            }
            if (parsedDate != null) {
                val newDate = parsedDate.date.toString()
                if (newDate != updated.occurredDate) {
                    updated = updated.copy(occurredDate = newDate)
                    changes += "日期→$newDate"
                }
                if (parsedDate.precision != TimePrecision.DATE_ONLY) {
                    val newTime = timeLabelFromEpoch(parsedDate.epochMillis, parsedDate.precision, parseInput.zoneId)
                    if (newTime.isNotBlank() && newTime != updated.occurredTime) {
                        updated = updated.copy(occurredTime = newTime)
                        changes += "时间→$newTime"
                    }
                }
            }
        }

        // 收支方向
        var directionChanged = false
        if (allowAll || field == CorrectionField.DIRECTION) {
            val newRootType = inferCorrectionRootType(core)
            if (newRootType != null && newRootType != updated.rootType) {
                updated = updated.copy(rootType = newRootType)
                directionChanged = true
                changes += "收支→${rootTypeLabel(newRootType)}"
            }
        }

        // 分类
        if (allowAll || field == CorrectionField.CATEGORY) {
            val matchedCategory = CategoryMatcher.match(
                rootType = updated.rootType,
                hints = listOf(core),
                categories = catalog.categories
            )
            if (matchedCategory != null && matchedCategory.name != updated.categoryName) {
                updated = updated.copy(categoryName = matchedCategory.name)
                changes += "分类→${matchedCategory.name}"
            } else if (directionChanged) {
                updated = updated.copy(categoryName = "待分类")
                changes += "分类→待分类（请点修改选择）"
            }
        } else if (directionChanged) {
            // 仅改方向时旧分类可能不属于新方向，避免落库时找不到分类
            updated = updated.copy(categoryName = "待分类")
            changes += "分类→待分类（请点修改选择）"
        }

        // 金额
        if (allowAll || field == CorrectionField.AMOUNT) {
            val amounts = AmountExtractor.extract(core)
                .filter {
                    it.precisionOk && it.cents != null &&
                        (it.role == AmountRole.ACTUAL_PAID || it.role == AmountRole.UNKNOWN)
                }
                .mapNotNull { it.cents }
                .distinct()
            if (amounts.size == 1) {
                val newAmount = amounts.first()
                if (newAmount > 0L && newAmount <= MoneyParser.MAX_CENTS && newAmount != updated.amountCents) {
                    updated = updated.copy(amountCents = newAmount)
                    changes += "金额→${yuanText(newAmount)}"
                }
            } else if (amounts.size > 1) {
                return DialogueOutcome(
                    action = DialogueAction.ASK_CLARIFICATION,
                    replyText = "金额有多个候选，请明确要改成多少（例如“金额改成 186”）。",
                    state = working
                )
            }
        }

        // 关联人（同名时只列候选；支持“朋友·小王”完整标签唯一确定）
        var personAmbiguous: List<CatalogPerson>? = null
        if (allowAll || field == CorrectionField.PERSON) {
            when (val personResult = resolvePersonFromText(core, catalog)) {
                is PersonResolution.Unique -> {
                    val p = personResult.person
                    if (updated.personId != p.id) {
                        updated = updated.copy(
                            personId = p.id,
                            personName = p.name,
                            personCandidates = emptyList()
                        )
                        changes += "关联人→${p.name}"
                    }
                }
                is PersonResolution.Ambiguous -> personAmbiguous = personResult.candidates
                PersonResolution.None -> Unit
            }
        }

        // 账本
        if (allowAll || field == CorrectionField.LEDGER) {
            val matchedLedger = catalog.ledgers
                .filter { !it.archived && it.name.length >= 2 && core.contains(it.name) }
                .maxByOrNull { it.name.length }
            if (matchedLedger != null && updated.ledgerNames != listOf(matchedLedger.name)) {
                updated = updated.copy(ledgerNames = listOf(matchedLedger.name))
                changes += "账本→${matchedLedger.name}"
            }
        }

        // 商户（品牌规范名）
        if (field == CorrectionField.MERCHANT) {
            if (core.isNotEmpty() && core != updated.merchant) {
                val merchant = MerchantNormalizer.canonicalMerchant(core).ifEmpty { core }
                updated = updated.copy(merchant = merchant)
                changes += "商户→$merchant"
            }
        } else if (allowAll) {
            val canonicalMerchant = MerchantNormalizer.canonicalMerchant(core)
            if (canonicalMerchant.isNotEmpty() && canonicalMerchant != updated.merchant) {
                updated = updated.copy(merchant = canonicalMerchant)
                changes += "商户→$canonicalMerchant"
            }
        }

        // 支付渠道与扣款账户（渠道词≠具体账户；点名账户时不改渠道，点名渠道时才联动账户候选）
        var awaitingAccounts = emptyList<String>()
        if (allowAll || field == CorrectionField.CHANNEL || field == CorrectionField.ACCOUNT) {
            val setPlatformAllowed = allowAll || field == CorrectionField.CHANNEL
            val setAccountAllowed = allowAll || field == CorrectionField.CHANNEL || field == CorrectionField.ACCOUNT
            val accountMatch = AccountMatcher.match(core, null, catalog.accounts)
            val platformMatch = ChannelMatcher.match(listOf(core), catalog.platforms, null)
            if (setAccountAllowed && accountMatch != null) {
                if (accountMatch.name != updated.paymentAccountName) {
                    updated = updated.copy(paymentAccountName = accountMatch.name)
                    changes += "扣款账户→${accountMatch.name}"
                }
                if (setPlatformAllowed && platformMatch != null && platformMatch.name != updated.platformName) {
                    updated = updated.copy(platformName = platformMatch.name)
                    changes += "支付渠道→${platformMatch.name}"
                }
            } else if (platformMatch != null) {
                if (setPlatformAllowed && platformMatch.name != updated.platformName) {
                    updated = updated.copy(platformName = platformMatch.name)
                    changes += "支付渠道→${platformMatch.name}"
                }
                if (setAccountAllowed) {
                    val candidateAccounts = AccountMatcher.ambiguousBankCandidates(core, catalog.accounts)
                        .ifEmpty { channelAccountCandidates(core, catalog) }
                    if (candidateAccounts.isNotEmpty()) {
                        awaitingAccounts = candidateAccounts.map { it.name }
                        if (updated.paymentAccountName.isNotEmpty()) {
                            updated = updated.copy(paymentAccountName = "")
                            changes += "扣款账户→待选择"
                        }
                    }
                }
            } else if (setAccountAllowed && AccountMatcher.ambiguousBankCandidates(core, catalog.accounts).isNotEmpty()) {
                val candidateAccounts = AccountMatcher.ambiguousBankCandidates(core, catalog.accounts)
                if (updated.paymentAccountName.isNotEmpty()) {
                    updated = updated.copy(paymentAccountName = "")
                    changes += "扣款账户→待选择"
                }
                awaitingAccounts = candidateAccounts.map { it.name }
            } else if (setAccountAllowed && channelWords.any { core.contains(it) }) {
                val candidateAccounts = genericChannelAccountCandidates(core, catalog)
                if (updated.paymentAccountName.isNotEmpty()) {
                    updated = updated.copy(paymentAccountName = "")
                    changes += "扣款账户→待选择"
                }
                if (candidateAccounts.isNotEmpty()) awaitingAccounts = candidateAccounts.map { it.name }
            }
        }

        // 备注
        if (allowAll || field == CorrectionField.NOTE) {
            val noteIntent = field == CorrectionField.NOTE ||
                Regex("""备注(?:改成|改为|换成|改)""").containsMatchIn(rawText)
            if (noteIntent && updated.note != core) {
                updated = updated.copy(note = core)
                changes += "备注→$core"
            }
        }

        if (personAmbiguous != null) {
            val ambiguousDraft = updated.copy(
                personId = null,
                personName = "",
                personCandidates = personAmbiguous,
                ledgerNames = computeLedgers(catalog, updated.sourceText.ifBlank { rawText }, "")
            )
            val stateWithTarget = if (isActive) {
                working.copy(activeDraft = ambiguousDraft, awaitingAccountCandidates = awaitingAccounts)
            } else {
                working.copy(pendingDraft = ambiguousDraft, awaitingAccountCandidates = awaitingAccounts)
            }
            return askPersonChoice(
                stateWithTarget,
                ambiguousDraft,
                pending = !isActive,
                prefix = if (changes.isEmpty()) "" else "已更新：${changes.joinToString("；")}。"
            )
        }

        if (changes.isEmpty() && awaitingAccounts.isEmpty()) {
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = if (field != null) {
                    "没识别到要修改的字段内容。可以说“改成支付宝”“日期改昨天”“分类改打车”或“金额改成 186”。"
                } else {
                    "没识别到要修改的字段。可以说“改成支付宝”“日期改昨天”“分类改打车”或“金额改成 186”。"
                },
                state = working
            )
        }

        val reply = buildString {
            if (changes.isNotEmpty()) append("已更新草稿：${changes.joinToString("；")}。")
            if (awaitingAccounts.isNotEmpty()) {
                if (isNotEmpty()) append(" ")
                append("扣款账户有多个候选：${awaitingAccounts.joinToString("、")}，请直接回复账户名选择（不会自动猜扣款卡）。")
            }
        }

        if (isActive) {
            val newState = working.copy(
                activeDraft = updated,
                awaitingAccountCandidates = awaitingAccounts
            )
            return DialogueOutcome(
                action = DialogueAction.UPDATE_DRAFT,
                replyText = reply,
                state = newState,
                updatedDraft = updated
            )
        }

        // 待补草稿：保留扣款账户候选，金额补齐生成卡片后继续等待选择
        val stateWithPending = working.copy(
            pendingDraft = updated,
            awaitingAccountCandidates = awaitingAccounts
        )
        val prefix = if (changes.isEmpty()) "" else "已更新：${changes.joinToString("；")}。"
        return finalizePending(stateWithPending, updated, catalog, newDraftId, prefix = prefix)
    }

    // ---------------------------------------------------------------------
    // 上下文辅助
    // ---------------------------------------------------------------------

    private fun rejectSavedDraft(working: ConversationState): DialogueOutcome =
        DialogueOutcome(
            action = DialogueAction.REJECTED,
            replyText = "这笔草稿已经确认入账，对话里不能再改；请到账单详情里修改，避免账目不一致。",
            state = working
        )

    private fun finalizePending(
        state: ConversationState,
        pending: DialogueDraft,
        catalog: DialogueCatalog,
        newDraftId: () -> String,
        prefix: String = ""
    ): DialogueOutcome {
        val awaiting = state.awaitingAccountCandidates.ifEmpty {
            if (pending.paymentAccountName.isEmpty()) {
                AccountMatcher.ambiguousBankCandidates(pending.sourceText, catalog.accounts).map { it.name }
            } else emptyList()
        }
        val awaitingNote = if (awaiting.isNotEmpty()) {
            " 扣款账户有多个候选：${awaiting.joinToString("、")}，请直接回复账户名选择（不会自动猜扣款卡）。"
        } else ""
        if (!pending.hasPositiveAmount) {
            val summary = describeDraft(pending)
            return DialogueOutcome(
                action = DialogueAction.ASK_CLARIFICATION,
                replyText = "${if (prefix.isNotBlank()) "$prefix " else ""}好的，$summary。${askAmountText(pending)}$awaitingNote",
                state = state.copy(pendingDraft = pending, awaitingAccountCandidates = awaiting)
            )
        }
        if (pending.personCandidates.size > 1 && pending.personId == null) {
            return askPersonChoice(
                state.copy(pendingDraft = pending, awaitingAccountCandidates = awaiting),
                pending,
                pending = true,
                prefix = prefix
            )
        }
        val ledgers = computeLedgers(
            catalog,
            pending.sourceText.ifBlank { pending.note },
            pending.personName
        )
        // 用户显式修正账本后保留其选择；自动账本随关联人变化重算，但不再叠加覆盖显式选择。
        val ledgerBase = computeLedgers(catalog, pending.sourceText.ifBlank { pending.note }, "")
        val resolvedLedgers = when {
            pending.ledgerNames.isEmpty() -> ledgers
            pending.ledgerNames == ledgerBase -> ledgers
            else -> pending.ledgerNames.distinct()
        }
        val finalDraft = pending.copy(
            draftId = pending.draftId ?: newDraftId(),
            ledgerNames = resolvedLedgers,
            personCandidates = emptyList()
        )
        return DialogueOutcome(
            action = DialogueAction.CREATE_DRAFTS,
            replyText = "${if (prefix.isNotBlank()) "$prefix " else ""}已帮你整理出草稿，核对无误点「确认入账」即可 👇$awaitingNote",
            state = state.copy(
                pendingDraft = null,
                activeDraft = finalDraft,
                activeDraftSaved = false,
                activeDraftAmbiguous = false,
                awaitingAccountCandidates = awaiting,
                pendingQuery = null
            ),
            drafts = listOf(finalDraft)
        )
    }

    private fun askPersonChoice(
        state: ConversationState,
        draft: DialogueDraft,
        pending: Boolean,
        prefix: String
    ): DialogueOutcome {
        val name = draft.personCandidates.firstOrNull()?.name.orEmpty()
        val labels = draft.personCandidates.joinToString(" / ") { it.label }
        val reply = buildString {
            if (prefix.isNotBlank()) append("$prefix ")
            append("有 ${draft.personCandidates.size} 位同名关联人「$name」：$labels。请回复是哪一位（不会自动选定）。")
        }
        val newState = if (pending) {
            state.copy(pendingDraft = draft)
        } else {
            state.copy(activeDraft = draft)
        }
        return DialogueOutcome(
            action = DialogueAction.ASK_CLARIFICATION,
            replyText = reply,
            state = newState
        )
    }

    private fun buildPendingDraft(
        text: String,
        parseInput: ParseInput,
        catalog: DialogueCatalog
    ): DialogueDraft {
        val parsedDate = TimeExpressionParser.parseDate(text, parseInput)
        val occurredDate = (parsedDate?.date ?: parseInput.referenceDate).toString()
        val occurredTime = timeLabelFromEpoch(
            parsedDate?.epochMillis,
            parsedDate?.precision ?: TimePrecision.DATE_ONLY,
            parseInput.zoneId
        )
        val direction = DirectionClassifier.infer(text)
        val rootType = direction.rootTypeKey
        val categoryName = CategoryMatcher.match(rootType, listOf(text), catalog.categories)?.name ?: "待分类"
        val merchant = MerchantNormalizer.canonicalMerchant(text)
        val platformName = ChannelMatcher.match(listOf(text), catalog.platforms, null)?.name.orEmpty()
        val paymentAccountName = AccountMatcher.match(text, null, catalog.accounts)?.name.orEmpty()
        val person = resolvePersonFromText(text, catalog)
        val personCandidates = if (person is PersonResolution.Ambiguous) person.candidates else emptyList()
        val personId = (person as? PersonResolution.Unique)?.person?.id
        val personName = (person as? PersonResolution.Unique)?.person?.name.orEmpty()
        return DialogueDraft(
            draftId = null,
            rootType = rootType,
            amountCents = null,
            categoryName = categoryName,
            ledgerNames = computeLedgers(catalog, text, personName),
            merchant = merchant,
            platformName = platformName,
            paymentAccountName = paymentAccountName,
            personId = personId,
            personName = personName,
            personCandidates = personCandidates,
            occurredDate = occurredDate,
            occurredTime = occurredTime,
            note = text,
            sourceText = text
        )
    }

    private fun buildDraftsFromParsed(
        output: ParseOutput,
        catalog: DialogueCatalog
    ): List<DialogueDraft> {
        val result = mutableListOf<DialogueDraft>()
        for (segment in output.segments) {
            val amountCents = segment.amountCents
            if (amountCents == null || amountCents <= 0L) continue
            val occurredDate = segment.occurredAt?.toString() ?: continue
            val occurredTime = timeLabelFromEpoch(segment.occurredAtMillis, segment.precision, output.input.zoneId)
            val rootType = segment.rootType ?: output.rootType ?: "EXPENSE"
            val categoryName = CategoryMatcher.match(rootType, listOf(segment.text), catalog.categories)?.name
                ?: "待分类"
            val merchant = MerchantNormalizer.canonicalMerchant(segment.text)
            val platformName = ChannelMatcher.match(listOf(segment.text), catalog.platforms, null)?.name.orEmpty()
            val paymentAccountName = AccountMatcher.match(segment.text, null, catalog.accounts)?.name.orEmpty()
            val person = resolvePersonFromText(segment.text, catalog)
            val personCandidates = if (person is PersonResolution.Ambiguous) person.candidates else emptyList()
            val personId = (person as? PersonResolution.Unique)?.person?.id
            val personName = (person as? PersonResolution.Unique)?.person?.name.orEmpty()
            result += DialogueDraft(
                draftId = null,
                rootType = rootType,
                amountCents = amountCents,
                categoryName = categoryName,
                ledgerNames = computeLedgers(catalog, segment.text, personName),
                merchant = merchant,
                platformName = platformName,
                paymentAccountName = paymentAccountName,
                personId = personId,
                personName = personName,
                personCandidates = personCandidates,
                occurredDate = occurredDate,
                occurredTime = occurredTime,
                note = segment.text,
                sourceText = segment.text
            )
        }
        return result
    }

    private fun timeLabelFromEpoch(epochMillis: Long?, precision: TimePrecision, zoneId: String): String {
        if (precision == TimePrecision.DATE_ONLY || epochMillis == null) return ""
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
        val time = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime()
        val pattern = if (precision == TimePrecision.SECOND) "HH:mm:ss" else "HH:mm"
        return time.format(DateTimeFormatter.ofPattern(pattern))
    }

    private fun computeLedgers(catalog: DialogueCatalog, sourceText: String, personName: String): List<String> {
        val activeLedgers = catalog.ledgers.filter { !it.archived }
        val matched = mutableListOf<String>()
        activeLedgers.firstOrNull { it.isDefault }?.let { matched.add(it.name) }
        activeLedgers.filter { !it.isDefault && it.name.take(2).isNotBlank() && sourceText.contains(it.name.take(2)) }
            .forEach { if (it.name !in matched) matched.add(it.name) }
        if (personName.isNotEmpty() && activeLedgers.any { it.name == "人情往来" } && "人情往来" !in matched) {
            matched.add("人情往来")
        }
        if (matched.isNotEmpty()) return matched
        val fallback = activeLedgers.firstOrNull { it.isDefault }?.name ?: "日常账本"
        return listOf(fallback)
    }

    private sealed interface PersonResolution {
        data object None : PersonResolution
        data class Unique(val person: CatalogPerson) : PersonResolution
        data class Ambiguous(val candidates: List<CatalogPerson>) : PersonResolution
    }

    private fun resolvePersonFromText(text: String, catalog: DialogueCatalog): PersonResolution {
        val active = catalog.people.filter { !it.archived && it.parentId != null && it.name.isNotBlank() }
        // 1) 完整标签（如“同事·小王”）或父级+姓名同时出现，优先按最长标签唯一消歧
        val labelHits = active.filter { p ->
            val parent = p.parentName.orEmpty()
            text.contains(p.label) || (parent.isNotBlank() && text.contains(parent) && text.contains(p.name))
        }
        if (labelHits.isNotEmpty()) {
            val longest = labelHits.maxOf { it.label.length }
            val best = labelHits.filter { it.label.length == longest }.distinctBy { it.id }
            return when (best.size) {
                1 -> PersonResolution.Unique(best.first())
                0 -> PersonResolution.None
                else -> PersonResolution.Ambiguous(best)
            }
        }
        // 2) 仅姓名出现：多人同名时返回歧义候选，不自动取第一人
        val matches = active.filter { text.contains(it.name) }
        if (matches.isEmpty()) return PersonResolution.None
        val longest = matches.maxOf { it.name.length }
        val candidates = matches.filter { it.name.length == longest }.distinctBy { it.id }
        return when (candidates.size) {
            1 -> PersonResolution.Unique(candidates.first())
            0 -> PersonResolution.None
            else -> PersonResolution.Ambiguous(candidates)
        }
    }

    private sealed interface PersonSelection {
        data object None : PersonSelection
        data class Resolved(val person: CatalogPerson) : PersonSelection
        data class Ambiguous(val candidates: List<CatalogPerson>) : PersonSelection
    }

    private fun resolvePersonSelection(text: String, candidates: List<CatalogPerson>): PersonSelection {
        if (candidates.isEmpty()) return PersonSelection.None
        val folded = foldForSelection(text)
        if (folded.isEmpty()) return PersonSelection.None

        val fullLabelHits = candidates.filter { foldForSelection(it.label) == folded }
        if (fullLabelHits.size == 1) return PersonSelection.Resolved(fullLabelHits.first())
        val containedLabelHits = candidates.filter {
            val label = foldForSelection(it.label)
            label.isNotEmpty() && folded.contains(label)
        }
        if (containedLabelHits.size == 1) return PersonSelection.Resolved(containedLabelHits.first())
        if (containedLabelHits.size > 1) return PersonSelection.Ambiguous(containedLabelHits)

        val parentHits = candidates.filter {
            val parent = foldForSelection(it.parentName.orEmpty())
            parent.isNotEmpty() && folded.contains(parent)
        }
        if (parentHits.size == 1) return PersonSelection.Resolved(parentHits.first())
        if (parentHits.size > 1) return PersonSelection.Ambiguous(parentHits)

        val nameHits = candidates.filter {
            val name = foldForSelection(it.name)
            name.isNotEmpty() && folded.contains(name)
        }
        return when (nameHits.size) {
            1 -> PersonSelection.Resolved(nameHits.first())
            else -> PersonSelection.None
        }
    }

    private fun resolveAccountSelection(
        text: String,
        candidates: List<String>,
        catalog: DialogueCatalog
    ): String? {
        val trimmed = text.trim().trim('，', ',', '。', '.', ' ', '！', '!')
        if (trimmed.isEmpty()) return null
        val folded = foldForSelection(trimmed)
        candidates.firstOrNull { foldForSelection(it) == folded }?.let { return it }
        val contained = candidates.filter { folded.contains(foldForSelection(it)) }
        if (contained.size == 1) return contained.first()
        val matched = AccountMatcher.match(trimmed, null, catalog.accounts)?.name ?: return null
        return matched
    }

    // ---------------------------------------------------------------------
    // 查询辅助
    // ---------------------------------------------------------------------

    private fun defaultMonthWindow(referenceTimeMillis: Long, zoneId: String): QueryContext {
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.of("Asia/Shanghai") }
        val today = Instant.ofEpochMilli(referenceTimeMillis).atZone(zone).toLocalDate()
        val ym = YearMonth.from(today)
        val start = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = ym.atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        return QueryContext(
            title = "${ym.year}年${ym.monthValue}月（本月）",
            startMillis = start,
            endMillis = end,
            windowExplicit = false
        )
    }

    private fun containsUnsupportedRangeCue(text: String): Boolean {
        val cues = listOf(
            "上上个月", "上上月", "上上周", "上上个星期", "上上星期", "上上个礼拜", "上上礼拜", "上上周末",
            "大前年", "这两周", "这两月", "那两周", "那两个月",
            "前阵子", "下个月", "下月", "下星期", "下礼拜", "下个星期",
            "明年", "过几天", "未来", "之后",
            "季度", "上上季度", "本季度", "下季度", "年初", "年底"
        )
        return cues.any { text.contains(it) }
    }

    // ---------------------------------------------------------------------
    // 文本判断与格式
    // ---------------------------------------------------------------------

    private fun hasContext(state: ConversationState): Boolean =
        state.pendingDraft != null || state.activeDraft != null ||
            state.awaitingAccountCandidates.isNotEmpty() || state.activeDraftAmbiguous ||
            state.pendingQuery != null

    private fun isCancelCommand(text: String): Boolean {
        val t = text.trim().trim('。', '！', '!', '，', ',', ' ')
        return t in setOf("取消", "算了", "不用记了", "不记了", "不用了", "算了不记了", "取消吧", "放弃")
    }

    private fun isSkipPersonCommand(text: String): Boolean {
        val t = text.trim().trim('。', '！', '!', '，', ',', ' ')
        return t in setOf("不关联", "不用关联", "不认识", "没谁", "不用", "不选", "算了", "不加")
    }

    private fun isAnotherCommand(text: String): Boolean {
        val t = text.trim().trim('。', '！', '!', '，', ',', ' ')
        return t in setOf("再来一笔", "再记一笔", "再记一个", "新记一笔", "记一笔新的")
    }

    private fun isSameAsLastCommand(text: String): Boolean {
        val t = text.trim().trim('。', '！', '!', '，', ',', ' ')
        return t in setOf("一样的", "一样", "照旧", "老样子", "和上次一样", "和上次一样吧", "跟上次一样")
    }

    private enum class CorrectionField {
        DATE, AMOUNT, CATEGORY, ACCOUNT, CHANNEL, PERSON, LEDGER, DIRECTION, NOTE, MERCHANT
    }

    private val correctionRegex = Regex(
        """^(?:不对|说错(?:了)?|错了|说错了|写错了|记错了|更正(?:一下)?|修正(?:一下)?)(?:[，,、\s]|$)|(?:改成|改为|换成|更改|更正|修正|应该是|应当是)|不是.+是|(?:日期|时间|金额|分类|账户|扣款账户|支付方式|支付渠道|付款方式|平台|渠道|关联人|账本|方向|备注|商户)(?:改成|改为|换成|改到|改)"""
    )

    private fun isCorrectionLike(text: String): Boolean = correctionRegex.containsMatchIn(text.trim())

    private fun explicitCorrectionField(raw: String): CorrectionField? {
        var s = raw.trim().trim('，', ',', '。', '.', '！', '!', '？', '?', ' ')
        for (marker in listOf("不对", "说错了", "写错了", "记错了", "错了", "更正一下", "修正一下", "更正", "修正")) {
            if (s.startsWith(marker)) {
                s = s.removePrefix(marker).trimStart('，', ',', '、', '。', ' ', ':', '：')
                break
            }
        }
        if (s.startsWith("把")) s = s.removePrefix("把").trim()
        val rules = listOf(
            CorrectionField.DATE to Regex("""^(?:日期|时间)(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.AMOUNT to Regex("""^金额(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.CATEGORY to Regex("""^分类(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.ACCOUNT to Regex("""^(?:扣款账户|账户)(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.CHANNEL to Regex("""^(?:支付方式|支付渠道|付款方式|平台|渠道)(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.PERSON to Regex("""^(?:关联人|人情)(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.LEDGER to Regex("""^账本(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.DIRECTION to Regex("""^(?:方向|收支)(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.NOTE to Regex("""^备注(?:改成|改为|换成|改到|改|换)?"""),
            CorrectionField.MERCHANT to Regex("""^商户(?:改成|改为|换成|改到|改|换)?""")
        )
        return rules.firstOrNull { (_, regex) -> regex.containsMatchIn(s) }?.first
    }

    private fun stripCorrectionPrefix(raw: String): String {
        var s = raw.trim().trim('，', ',', '。', '.', '！', '!', '？', '?', ' ')
        var changed = true
        var guard = 0
        while (changed && guard < 12) {
            changed = false
            guard++
            val markers = listOf(
                "说错了", "写错了", "记错了", "更正一下", "修正一下", "不对", "错了", "更正", "修正",
                "改成是", "改成", "改为", "换成", "更改为", "应该是", "应当是", "应为", "是"
            )
            for (m in markers) {
                if (s.startsWith(m)) {
                    s = s.removePrefix(m).trimStart('，', ',', '、', '。', ' ', ':', '：')
                    changed = true
                    break
                }
            }
            if (!changed && s.startsWith("不是")) {
                val idx = s.indexOf("是", startIndex = 2)
                if (idx > 0) {
                    s = s.substring(idx + 1).trimStart('，', ',', '、', ' ', ':', '：')
                    changed = true
                }
            }
            if (!changed) {
                val fieldPrefix = Regex(
                    """^(?:日期|时间|金额|分类|账户|扣款账户|支付方式|支付渠道|付款方式|平台|渠道|关联人|人情|账本|方向|收支|备注|商户)(?:改成|改为|换成|改到|改|换)?"""
                ).find(s)
                if (fieldPrefix != null && fieldPrefix.value.isNotEmpty()) {
                    s = s.substring(fieldPrefix.range.last + 1).trimStart('，', ',', '、', ' ', ':', '：')
                    changed = true
                }
            }
        }
        return s.trim()
    }

    private fun inferCorrectionRootType(core: String): String? = when {
        core.contains("不计收支") || core.contains("转账") || core.contains("还款") -> "EXCLUDED"
        core.contains("收入") -> "INCOME"
        core.contains("支出") -> "EXPENSE"
        else -> null
    }

    private fun rootTypeLabel(rootType: String): String = when (rootType) {
        "INCOME" -> "收入"
        "EXCLUDED" -> "不计收支"
        else -> "支出"
    }

    private val pureAmountRegex = Regex(
        """^(?:花了|是|就|应该是|一共|总共)?\s*[¥￥]?\s*(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d{1,2}))?\s*(?:元|块钱|块|圆)?\s*(?:吧|啊|呀|哦|了)?$"""
    )

    private fun parsePureAmountCents(text: String): Long? {
        val trimmed = text.trim()
        val match = pureAmountRegex.matchEntire(trimmed) ?: return null
        val whole = match.groupValues[1].replace(",", "")
        val frac = match.groupValues[2]
        val decimalText = if (frac.isBlank()) whole else "$whole.${frac.padEnd(2, '0')}"
        val cents = runCatching {
            BigDecimal(decimalText).movePointRight(2).longValueExact()
        }.getOrNull() ?: return null
        if (cents <= 0L || cents > MoneyParser.MAX_CENTS) return null
        return cents
    }

    private val amountFillAllowedChars: Set<Char> = buildSet {
        addAll(('0'..'9'))
        addAll(".,¥￥ 元块钱圆角毛分零〇一二两三四五六七八九十百千万亿吧啊呀哦了的共是花".toList())
    }

    /**
     * 补充金额的“纯金额句”：186、38块5、38块5毛、一百八十六 等；
     * 必须全部由数字/货币/中文数字/语气词组成，避免把“今天打车20”当成补金额。
     */
    private fun parseAmountFillCents(text: String): Long? {
        val trimmed = text.trim().trim('，', ',', '。', '！', '!', '？', '?', ' ')
        if (trimmed.isEmpty()) return null
        parsePureAmountCents(trimmed)?.let { return it }
        if (!trimmed.all { it in amountFillAllowedChars }) return null
        if (trimmed.none { it.isDigit() || it in "零〇一二两三四五六七八九十百千万亿" }) return null
        val values = AmountExtractor.extract(trimmed)
            .filter {
                it.precisionOk && it.cents != null &&
                    it.role != AmountRole.QUANTITY && it.role != AmountRole.UNIT_PRICE &&
                    it.role != AmountRole.DISCOUNT && it.role != AmountRole.ORIGINAL_PRICE &&
                    it.role != AmountRole.BALANCE
            }
            .mapNotNull { it.cents }
            .distinct()
        if (values.size != 1) return null
        val cents = values.first()
        return if (cents in 1..MoneyParser.MAX_CENTS) cents else null
    }

    private fun parseLooseAmountCents(text: String): Long? {
        val values = AmountExtractor.extract(text)
            .filter {
                it.precisionOk && it.cents != null &&
                    (it.role == AmountRole.ACTUAL_PAID || it.role == AmountRole.UNKNOWN || it.role == AmountRole.REFUND)
            }
            .mapNotNull { it.cents }
            .distinct()
        return if (values.size == 1) values.first() else null
    }

    private fun hasAmountLike(text: String): Boolean =
        parseLooseAmountCents(text) != null || Regex("""\d""").containsMatchIn(text)

    private fun looksLikeSplitOrTransferFollowUp(text: String, personContext: String? = null): Boolean {
        val t = text.trim()
        val upper = t.uppercase(Locale.ROOT)
        val incomeWords = listOf("工资", "发薪", "奖金", "收到", "进账", "收益", "分红", "卖出")
        if (incomeWords.any { t.contains(it) }) return false
        if (upper.contains("AA") || t.contains("分摊") || t.contains("均摊")) return true
        val repaymentPatterns = listOf(
            "转我", "转给我", "给我转", "转回", "还我", "还给我", "退我", "退给我",
            "转给", "转钱给", "转账给", "收回", "欠我"
        )
        if (repaymentPatterns.any { t.contains(it) }) return hasAmountLike(t)
        val pronoun = listOf("他", "她", "对方", "人家").any { t.contains(it) }
        if (pronoun) {
            val pronounVerb = listOf("转了", "转给", "转我", "还了", "还欠", "退了", "发我").any { t.contains(it) }
            if (pronounVerb && hasAmountLike(t)) return true
        }
        // 上下文里已有关联人时，“小王转了93”同样按代收/还款澄清
        if (!personContext.isNullOrBlank() && t.contains(personContext) && t.contains("转了") && hasAmountLike(t)) {
            return true
        }
        return false
    }

    private val consumptionCueWords = listOf(
        "买", "吃", "喝", "点", "外卖", "咖啡", "奶茶", "饭", "餐", "水果", "超市", "买菜",
        "打车", "地铁", "公交", "房租", "消费", "花", "充", "药", "书", "票", "酒店", "加油",
        "购物", "工资", "奖金", "收到", "进账", "理发", "看病", "挂号", "猫粮", "学费",
        "订阅", "会员", "请客", "送礼", "红包", "交费", "缴费", "还款"
    )

    private fun looksLikeIncompleteBookkeeping(
        text: String,
        parseInput: ParseInput,
        catalog: DialogueCatalog
    ): Boolean {
        if (consumptionCueWords.any { text.contains(it) }) return true
        if (CategoryMatcher.match("EXPENSE", listOf(text), catalog.categories) != null) return true
        if (MerchantNormalizer.canonicalMerchant(text).isNotEmpty()) return true
        if (ChannelMatcher.match(listOf(text), catalog.platforms, null) != null) return true
        if (AccountMatcher.match(text, null, catalog.accounts) != null) return true
        if (resolvePersonFromText(text, catalog) !is PersonResolution.None &&
            TimeExpressionParser.parseDate(text, parseInput) != null
        ) return true
        return false
    }

    private fun askAmountText(draft: DialogueDraft): String = when (draft.rootType) {
        "INCOME" -> "收入是多少元？"
        "EXCLUDED" -> "金额是多少元？"
        else -> "花了多少钱？"
    }

    private val channelWords = listOf("支付宝", "微信", "银行卡", "信用卡", "现金", "储值卡")

    private fun channelAccountCandidates(core: String, catalog: DialogueCatalog): List<CatalogAccount> {
        val foldedCore = foldForSelection(core)
        val active = catalog.accounts.filter { !it.archived }
        return active.filter { acc ->
            val name = acc.name
            val foldedName = foldForSelection(name)
            val foldedInst = foldForSelection(acc.institution)
            val nameHit = foldedName.isNotEmpty() && (
                foldedCore.contains(foldedName) ||
                    (foldedCore.length >= 2 && foldedName.contains(foldedCore))
                )
            val instHit = foldedInst.isNotEmpty() && (
                foldedCore.contains(foldedInst) || foldedInst.contains(foldedCore)
                )
            nameHit || instHit
        }.filter { acc ->
            val n = acc.name
            !n.contains("理财") && !n.contains("基金") && !n.contains("投资")
        }.sortedBy { it.id }
    }

    private fun genericChannelAccountCandidates(core: String, catalog: DialogueCatalog): List<CatalogAccount> {
        val active = catalog.accounts.filter { !it.archived }
        return when {
            core.contains("银行卡") || core.contains("信用卡") ->
                active.filter { it.name.contains("信用卡") || it.name.contains("储蓄卡") || it.name.contains("银行卡") }
            core.contains("现金") -> active.filter { it.name.contains("现金") }
            core.contains("储值卡") -> active.filter { it.name.contains("储值卡") }
            else -> emptyList()
        }
    }

    private fun describeDraft(draft: DialogueDraft): String = buildList {
        draft.occurredDate.takeIf { it.isNotBlank() }?.let { add(it) }
        draft.categoryName.takeIf { it.isNotBlank() && it != "待分类" }?.let { add(it) }
        draft.personName.takeIf { it.isNotBlank() }?.let { add("与$it") }
        draft.merchant.takeIf { it.isNotBlank() }?.let { add(it) }
        draft.platformName.takeIf { it.isNotBlank() }?.let { add("渠道：$it") }
        draft.paymentAccountName.takeIf { it.isNotBlank() }?.let { add("账户：$it") }
        draft.amountCents?.takeIf { it > 0L }?.let { add(yuanText(it)) }
        if (draft.personCandidates.size > 1) add("关联人待确认（同名${draft.personCandidates.size}位）")
    }.joinToString(" · ").ifBlank { draft.note.ifBlank { draft.sourceText } }

    private fun yuanText(cents: Long): String =
        BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString() + " 元"

    private fun foldForSelection(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "")

    private fun ParseInput.forText(text: String): ParseInput = copy(text = text)
}

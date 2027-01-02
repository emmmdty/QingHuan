package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.core.model.Sha256
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.CatalogAdapters
import com.tuanji.bookkeeping.domain.CreateTransactionCommand
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerRootKind
import com.tuanji.bookkeeping.domain.LedgerTimePrecision
import com.tuanji.bookkeeping.domain.TransactionCreatePayload
import com.tuanji.bookkeeping.engine.bookkeeping.AccountMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.AmountExtractor
import com.tuanji.bookkeeping.engine.bookkeeping.AmountRole
import com.tuanji.bookkeeping.engine.bookkeeping.ParseInput
import com.tuanji.bookkeeping.engine.bookkeeping.TimeExpressionParser
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal enum class RefundKind { REFUND, REIMBURSEMENT }

internal data class RefundCandidate(
    val id: Long,
    val stableId: String,
    val merchant: String,
    val note: String,
    val categoryId: Long,
    val amountCents: Long,
    val occurredAtMillis: Long,
    val remainingCents: Long,
    val paymentAccountId: Long?,
    val platformId: Long?,
    val personId: Long?
)

internal sealed interface RefundMatchOutcome {
    data class Ready(val target: RefundCandidate) : RefundMatchOutcome
    data class Multiple(val candidates: List<RefundCandidate>) : RefundMatchOutcome
    data class NotEnough(val candidates: List<RefundCandidate>) : RefundMatchOutcome
    data object None : RefundMatchOutcome
}

/**
 * 退款/报销冲减：先按金额、商户/商品关键词和日期匹配原支出，唯一命中单笔可撤销直接登记，
 * 多笔候选列候选澄清并支持回复“第 N 笔”选择，不猜测、不拆分、不写入收入。
 */
internal object RefundFlow {

    data class ParsedRefund(
        val kind: RefundKind,
        val amountCents: Long?,
        val date: LocalDate?,
        val tokens: List<String>,
        val originalAmountCents: Long? = null
    )

    private val amountWithUnit = Regex(
        """(?:[¥￥]\s*\d+(?:[.,]\d+)?(?:\s*(?:块钱|块|元|圆|角|分))?|\d+(?:[.,]\d+)?\s*(?:块钱|块|元|圆|角|分))"""
    )
    private val postRefundAmountRegex = Regex(
        """(?:[¥￥]\s*)?(\d+(?:\.\d{1,2})?)\s*(?:块钱|块|元|圆)?\s*(?:的)?\s*(?:退款|退费|退还|退回|返现|报销)"""
    )
    private val preRefundAmountRegex = Regex(
        """(?:退款|退费|退还|退回|退了|退钱|返现|报销(?:到账|了)?)\s*(?:了|金额|共|约|为|是)?\s*[¥￥]?\s*(\d+(?:\.\d{1,2})?)\s*(?:块钱|块|元|圆)?"""
    )
    private val dateExpression = Regex(
        """\d{4}\s*[-/.]\s*\d{1,2}\s*[-/.]\s*\d{1,2}|\d{4}\s*年(?:\s*\d{1,2}\s*月(?:\s*\d{1,2}\s*[日号]?)?)?|\d{1,2}\s*月(?:\s*\d{1,2}\s*[日号]?)?|\d{1,2}[-/]\d{1,2}"""
    )
    private val stopWords = listOf(
        "微信零钱通", "微信零钱", "零钱通", "支付宝余额", "余额宝", "银行卡", "储蓄卡", "信用卡",
        "收到", "已收到", "退款", "退费", "退还", "退回", "退钱", "已退", "返现", "报销到账", "报销",
        "冲原来那笔", "别记成收入", "不要记成收入", "记录一下", "记一下", "帮我记", "登记一下",
        "已报", "报了", "给报", "到账", "收款", "入账", "原路退回", "原路", "微信", "支付宝",
        "余额", "零钱", "现金", "账户", "平台", "账单", "支出", "消费", "付款", "支付", "交易",
        "订单", "商品", "东西", "一下", "帮我", "帮你", "麻烦", "给我", "记录", "登记", "冲减", "扣减",
        "今天", "昨天", "前天", "大前天",
        "今日", "昨日", "刚才", "刚刚", "本周", "这周", "上周", "本月", "这个月", "上月", "上个月",
        "今年", "去年", "前年", "最近", "近期", "这一笔", "那一笔", "这笔", "那笔", "这个", "那个",
        "有一个", "有一笔", "一个", "有个", "对应", "原来", "之前", "当时",
        "买了", "花了", "请", "从", "在", "用", "给", "和", "与", "及", "把", "被", "的", "了",
        "吧", "呢", "啊", "呀", "元", "块", "钱", "笔", "次", "共", "退", "还", "已", "再", "就",
        "都", "也", "吗", "么", "是", "有", "该", "那", "这", "个", "一", "我", "你"
    ).sortedByDescending { it.length }

    private fun parseYuanToken(raw: String): Long? =
        raw.toDoubleOrNull()?.let { FormatUtils.yuanDoubleToCentsExact(it) }?.takeIf { it > 0L }

    fun parse(
        text: String,
        referenceDate: LocalDate,
        referenceTimeMillis: Long,
        zoneId: String,
        accountNames: List<String> = emptyList()
    ): ParsedRefund {
        val kind = if (text.contains("报销") && !text.contains("退款")) RefundKind.REIMBURSEMENT else RefundKind.REFUND
        val amounts = AmountExtractor.extract(text).filter { it.precisionOk }
        val allPositive = amounts.mapNotNull { p -> p.cents?.takeIf { it > 0L } }.distinct()
        val refundSpecific = amounts.filter { it.role == AmountRole.REFUND }
            .mapNotNull { it.cents }.filter { it > 0L }.distinct()
        val patternRefunds = buildList {
            postRefundAmountRegex.findAll(text).forEach { m -> parseYuanToken(m.groupValues[1])?.let(::add) }
            preRefundAmountRegex.findAll(text).forEach { m -> parseYuanToken(m.groupValues[1])?.let(::add) }
        }.distinct()
        val amountCents = when {
            refundSpecific.size == 1 -> refundSpecific.single()
            refundSpecific.size > 1 -> null
            patternRefunds.size == 1 -> patternRefunds.single()
            patternRefunds.size > 1 -> null
            else -> allPositive.singleOrNull()
        }
        val unitAmounts = amountWithUnit.findAll(text)
            .mapNotNull { m -> Regex("""\d+(?:[.,]\d{1,2})?""").find(m.value)?.value?.replace(",", "")?.let(::parseYuanToken) }
            .distinct()
            .toList()
        val originalAmountCents = if (amountCents != null) {
            unitAmounts.filter { it != amountCents }.singleOrNull()
                ?: allPositive.filter { it != amountCents }.singleOrNull()
        } else null
        val date = TimeExpressionParser.parseDate(
            text,
            ParseInput(
                text = text,
                referenceDate = referenceDate,
                referenceTimeMillis = referenceTimeMillis,
                zoneId = zoneId
            )
        )?.date
        var cleaned = text
        for (name in accountNames.filter { it.isNotBlank() }.sortedByDescending { it.length }) {
            cleaned = cleaned.replace(name, " ", ignoreCase = true)
        }
        cleaned = amountWithUnit.replace(cleaned, " ")
        cleaned = Regex("""\b\d+(?:\.\d{1,2})\b""").replace(cleaned, " ")
        cleaned = Regex("""[零〇一二两三四五六七八九十百千万点]+(?:元|块钱|块)(?:[零一二三四五六七八九]毛?)?""").replace(cleaned, " ")
        cleaned = dateExpression.replace(cleaned, " ")
        cleaned = Regex("""\b\d{1,2}[:：]\d{2}(?:[:：]\d{2})?\b""").replace(cleaned, " ")
        val stopRegex = Regex(stopWords.joinToString("|") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
        cleaned = stopRegex.replace(cleaned, " ")
        val tokens = cleaned.split(Regex("""[^\p{L}\p{N}]+"""))
            .map { it.lowercase() }
            .filter { it.length >= 2 }
            .distinct()
        return ParsedRefund(kind, amountCents, date, tokens, originalAmountCents)
    }

    fun match(
        amountCents: Long,
        tokens: List<String>,
        date: LocalDate?,
        candidates: List<RefundCandidate>,
        zone: ZoneId,
        originalAmountCents: Long? = null
    ): RefundMatchOutcome {
        val keywordPool = if (tokens.isNotEmpty()) candidates.filter { matchesTokens(it, tokens) } else emptyList()
        val pool = when {
            tokens.isEmpty() -> candidates.filter { it.amountCents == (originalAmountCents ?: amountCents) }
            keywordPool.isNotEmpty() -> keywordPool
            else -> return RefundMatchOutcome.None
        }
        if (pool.isEmpty()) return RefundMatchOutcome.None
        var narrowed = pool
        if (originalAmountCents != null && narrowed.size > 1) {
            val byOriginalAmount = narrowed.filter { it.amountCents == originalAmountCents }
            if (byOriginalAmount.isNotEmpty()) narrowed = byOriginalAmount
        }
        if (date != null && narrowed.size > 1) {
            val byDate = narrowed.filter {
                Instant.ofEpochMilli(it.occurredAtMillis).atZone(zone).toLocalDate() == date
            }
            if (byDate.isNotEmpty()) narrowed = byDate
        }
        if (narrowed.size == 1) {
            val target = narrowed.single()
            return if (target.remainingCents >= amountCents) RefundMatchOutcome.Ready(target)
            else RefundMatchOutcome.NotEnough(listOf(target))
        }
        // 多条关键词候选必须让用户确认，即使其中只有一笔余额足够，也不自动替用户挑原单。
        val eligible = narrowed.filter { it.remainingCents >= amountCents }
        return if (eligible.isEmpty()) {
            RefundMatchOutcome.NotEnough(narrowed.sortedByDescending { it.occurredAtMillis }.take(5))
        } else {
            val prioritized = narrowed.sortedWith(
                compareByDescending<RefundCandidate> { it.remainingCents >= amountCents }
                    .thenByDescending { it.occurredAtMillis }
            )
            RefundMatchOutcome.Multiple(prioritized.take(5))
        }
    }

    private fun normalizeToken(value: String): String =
        value.lowercase().filter { it.isLetterOrDigit() }

    private fun matchesTokens(candidate: RefundCandidate, tokens: List<String>): Boolean {
        val merchant = normalizeToken(candidate.merchant)
        val note = normalizeToken(candidate.note)
        val haystack = "$merchant|$note"
        // 只要求账本里的商户/备注包含用户说出的关键词，避免“咖啡”命中“松林咖啡”这类泛词误配。
        return tokens.any { raw ->
            val token = normalizeToken(raw)
            token.length >= 2 && haystack.contains(token)
        }
    }

    /** 计算候选原支出的状态摘要，用于选择登记前的乐观锁校验（防候选展示后原单被改或新增冲减）。 */
    internal fun candidateDigest(candidate: RefundCandidate): String {
        val offsetCents = candidate.amountCents - candidate.remainingCents
        val payload = listOf(
            "refund-v1",
            candidate.stableId,
            candidate.amountCents.toString(),
            candidate.occurredAtMillis.toString(),
            candidate.merchant,
            candidate.note,
            candidate.categoryId.toString(),
            offsetCents.toString()
        ).joinToString("\u001F")
        return Sha256.hex(payload)
    }

    /** 查找最近一条带有有效 refundPrompt 的助手消息，遇清空上下文边界或已完成写入/草稿即终止。 */
    internal fun findLatestRefundPrompt(messages: List<AiChatMessageEntity>): AiRefundPromptMeta? {
        for (i in messages.lastIndex downTo 0) {
            val msg = messages[i]
            if (msg.role != ChatRole.ASSISTANT) continue
            if (msg.payloadType == ChatPayloadType.DRAFT_TRANSACTIONS) return null
            val meta = AiMessageCodec.decodeTextMeta(msg.payloadJson)
            if (meta?.contextReset == true) return null
            val prompt = meta?.refundPrompt
            if (prompt != null && prompt.stableIds.isNotEmpty()) return prompt
            if (meta?.harnessReceipt?.status == "SUCCEEDED" &&
                meta.harnessReceipt.tool in setOf("CREATE_TRANSACTION", "UPDATE_TRANSACTION", "DELETE_TO_TRASH", "BULK_EDIT")
            ) {
                return null
            }
        }
        return null
    }

    /** 解析“1 / 第一笔 / 选第2个”这类候选选择回复。 */
    fun selectionIndex(text: String): Int? {
        val compact = text.trim().trimEnd('。', '！', '!', '？', '?')
            .replace(Regex("""\s+"""), "")
        val match = Regex("""^(?:我选|选|就|要|确认)?(?:第)?([1-9一二三四五六七八九])(?:个|笔|条|项|号)?$""")
            .matchEntire(compact) ?: return null
        return when (val token = match.groupValues[1]) {
            "一" -> 1
            "二" -> 2
            "三" -> 3
            "四" -> 4
            "五" -> 5
            "六" -> 6
            "七" -> 7
            "八" -> 8
            "九" -> 9
            else -> token.toIntOrNull()
        }
    }

    suspend fun handle(
        userText: String,
        repo: BookkeepingRepository,
        accounts: List<PaymentAccountEntity>,
        nowMillis: Long,
        zoneId: String,
        chatSessionId: Long
    ): HarnessBridgeOutcome {
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
        val referenceDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val activeAccounts = accounts.filter { !it.isArchived }
        val parsed = parse(
            text = userText,
            referenceDate = referenceDate,
            referenceTimeMillis = nowMillis,
            zoneId = zoneId,
            accountNames = activeAccounts.map { it.name }
        )
        val amountCents = parsed.amountCents
            ?: return clarify("请告诉我要冲减的退款/报销金额（例如“收到退款 20 元”），我再帮你匹配原支出。")
        val candidates = loadCandidates(repo)
        val outcome = match(amountCents, parsed.tokens, parsed.date, candidates, zone, parsed.originalAmountCents)
        val kindLabel = if (parsed.kind == RefundKind.REIMBURSEMENT) "报销" else "退款"
        return when (outcome) {
            RefundMatchOutcome.None -> clarify(
                buildString {
                    append("没有找到可冲减的原支出")
                    if (parsed.tokens.isNotEmpty()) append("（关键词：${parsed.tokens.joinToString("、")}）")
                    append("。请补充原支出的商户或日期；也可以到原支出详情页点「退款 / 报销」手工冲减。")
                }
            )
            is RefundMatchOutcome.NotEnough -> clarify(
                "找到的原支出可冲减余额不足：\n" + outcome.candidates.joinToString("\n") { candidateLine(it) } +
                    "\n本次未登记${kindLabel}。"
            )
            is RefundMatchOutcome.Multiple -> clarify(
                "找到多笔匹配的原支出，请补充是哪一笔（可说明日期/金额，或直接回复“第1笔”）：\n" +
                    outcome.candidates.mapIndexed { index, c -> "${index + 1}. ${candidateLine(c)}" }.joinToString("\n"),
                refundPrompt = AiRefundPromptMeta(
                    amountCents = amountCents,
                    kind = parsed.kind.name,
                    parsedDate = parsed.date?.toString(),
                    paymentAccountId = matchAccountId(userText, activeAccounts),
                    stableIds = outcome.candidates.map { it.stableId },
                    candidateDigests = outcome.candidates.associate { it.stableId to candidateDigest(it) }
                )
            )
            is RefundMatchOutcome.Ready -> executeCandidate(
                kind = parsed.kind,
                amountCents = amountCents,
                target = outcome.target,
                explicitDate = parsed.date,
                accountIdOverride = matchAccountId(userText, activeAccounts),
                repo = repo,
                referenceDate = referenceDate,
                zone = zone,
                chatSessionId = chatSessionId
            )
        }
    }

    /** 用户回复“第 N 笔”时沿用上一轮候选列表完成登记；列表过期或原单已被修改会拒绝并要求重发。 */
    suspend fun handleSelection(
        index: Int,
        prompt: AiRefundPromptMeta,
        repo: BookkeepingRepository,
        nowMillis: Long,
        zoneId: String,
        chatSessionId: Long
    ): HarnessBridgeOutcome = handleSelectionWith(
        index = index,
        prompt = prompt,
        nowMillis = nowMillis,
        zoneId = zoneId,
        loadCandidates = { loadCandidates(repo) },
        execute = { kind, amountCents, target, explicitDate, accountIdOverride, referenceDate, zone ->
            executeCandidate(
                kind = kind,
                amountCents = amountCents,
                target = target,
                explicitDate = explicitDate,
                accountIdOverride = accountIdOverride,
                repo = repo,
                referenceDate = referenceDate,
                zone = zone,
                chatSessionId = chatSessionId
            )
        }
    )

    internal suspend fun handleSelectionWith(
        index: Int,
        prompt: AiRefundPromptMeta,
        nowMillis: Long,
        zoneId: String,
        loadCandidates: suspend () -> List<RefundCandidate>,
        execute: suspend (
            kind: RefundKind,
            amountCents: Long,
            target: RefundCandidate,
            explicitDate: LocalDate?,
            accountIdOverride: Long?,
            referenceDate: LocalDate,
            zone: ZoneId
        ) -> HarnessBridgeOutcome
    ): HarnessBridgeOutcome {
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
        val referenceDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val stableId = prompt.stableIds.getOrNull(index - 1)
            ?: return clarify(
                "没有第 $index 个候选，请回复 1–${prompt.stableIds.size} 之间的序号，或重新说明要冲减的原支出。",
                refundPrompt = prompt
            )
        val kind = runCatching { RefundKind.valueOf(prompt.kind) }.getOrDefault(RefundKind.REFUND)
        val target = loadCandidates().firstOrNull { it.stableId == stableId }
            ?: return clarify("候选的原支出已变化或不存在，请重新发送退款/报销请求。")
        val kindLabel = if (kind == RefundKind.REIMBURSEMENT) "报销" else "退款"
        val expectedDigest = prompt.candidateDigests[stableId]
        if (expectedDigest != null && candidateDigest(target) != expectedDigest) {
            return clarify(
                "候选的原支出在展示后已被修改或已有新的冲减：\n${candidateLine(target)}\n本次未登记${kindLabel}，请重新发送退款/报销请求核对后再试。"
            )
        }
        if (target.remainingCents < prompt.amountCents) {
            return clarify(
                "这笔原支出的可冲减余额不足：\n${candidateLine(target)}\n本次未登记${kindLabel}，可选其他候选或重新说明。",
                refundPrompt = prompt
            )
        }
        val explicitDate = prompt.parsedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return execute(
            kind,
            prompt.amountCents,
            target,
            explicitDate,
            prompt.paymentAccountId,
            referenceDate,
            zone
        )
    }

    private suspend fun loadCandidates(repo: BookkeepingRepository): List<RefundCandidate> {
        val rows = repo.getStatsInRange(0L, Long.MAX_VALUE)
        val offsetSums = rows
            .filter { it.offsetTargetId != null }
            .groupBy { it.offsetTargetId!! }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
        return rows
            .filter {
                it.rootType == RootType.EXPENSE && it.offsetTargetId == null &&
                    it.eventId == null && it.deletedAtMillis == null
            }
            .map { tx ->
                RefundCandidate(
                    id = tx.id,
                    stableId = tx.stableId,
                    merchant = tx.merchant,
                    note = tx.note,
                    categoryId = tx.categoryId,
                    amountCents = tx.amountCents,
                    occurredAtMillis = tx.occurredAtMillis,
                    remainingCents = tx.amountCents - (offsetSums[tx.id] ?: 0L),
                    paymentAccountId = tx.paymentAccountId,
                    platformId = tx.platformId,
                    personId = tx.personId
                )
            }
    }

    private fun matchAccountId(userText: String, activeAccounts: List<PaymentAccountEntity>): Long? =
        AccountMatcher.match(
            rawHint = userText,
            sourceChannel = null,
            accounts = CatalogAdapters.accounts(activeAccounts)
        )?.id

    private suspend fun executeCandidate(
        kind: RefundKind,
        amountCents: Long,
        target: RefundCandidate,
        explicitDate: LocalDate?,
        accountIdOverride: Long?,
        repo: BookkeepingRepository,
        referenceDate: LocalDate,
        zone: ZoneId,
        chatSessionId: Long
    ): HarnessBridgeOutcome {
        val targetDate = Instant.ofEpochMilli(target.occurredAtMillis).atZone(zone).toLocalDate()
        // 若日期正好命中账单发生日，更像是在指认原单日期，退款发生日按今天记；否则按用户说出的退款日。
        val occurredDate = when {
            explicitDate == null -> referenceDate
            explicitDate == targetDate -> referenceDate
            else -> explicitDate
        }
        val occurredAtMillis = occurredDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val ledgerIds = repo.getLedgerIdsForTransaction(target.id)
        val port = repo.asHarnessPort(localInput = true)
        val kindLabel = if (kind == RefundKind.REIMBURSEMENT) "报销" else "退款"
        val grant = port.getLocalGrant()
            ?: return clarify("本地账本操作授权未开启，本次未登记${kindLabel}。")
        val session = LedgerHarnessSession("chat_$chatSessionId", grant)
        val command = CreateTransactionCommand(
            operationId = "op_refund_${UUID.randomUUID()}",
            draftId = "refund_${UUID.randomUUID()}",
            payload = TransactionCreatePayload(
                rootKind = LedgerRootKind.EXPENSE,
                amountCents = amountCents,
                occurredAtMillis = occurredAtMillis,
                timePrecision = LedgerTimePrecision.DATE_ONLY,
                categoryId = target.categoryId,
                merchant = target.merchant,
                note = "",
                ledgerIds = ledgerIds,
                paymentAccountId = accountIdOverride ?: target.paymentAccountId,
                platformId = target.platformId,
                personId = target.personId,
                offsetTargetStableId = target.stableId,
                offsetKind = kind.name
            )
        )
        return AiLedgerHarnessBridge.executeLocalCommandOutcome(
            port = port,
            session = session,
            command = command,
            chatSessionId = chatSessionId,
            defaultScope = "${kindLabel}冲减"
        )
    }

    private fun candidateLine(candidate: RefundCandidate): String {
        val date = FormatUtils.formatFullDate(candidate.occurredAtMillis)
        val name = candidate.merchant.ifBlank { candidate.note.ifBlank { "未命名支出" } }
        return "$date ${FormatUtils.formatYuan(candidate.amountCents)} $name（可再冲减 ${FormatUtils.formatYuan(candidate.remainingCents)}）"
    }

    private fun clarify(
        message: String,
        refundPrompt: AiRefundPromptMeta? = null
    ): HarnessBridgeOutcome = HarnessBridgeOutcome(
        AiChatMessageEntity(
            role = ChatRole.ASSISTANT,
            content = message,
            payloadType = ChatPayloadType.TEXT,
            payloadJson = AiMessageCodec.encodeTextMeta(
                AiTextMessagePayload(localQuery = true, refundPrompt = refundPrompt)
            )
        )
    )
}

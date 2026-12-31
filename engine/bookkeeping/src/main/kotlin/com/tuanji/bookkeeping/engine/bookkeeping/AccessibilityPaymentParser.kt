package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.Sha256

/**
 * 无障碍页面快照：只保留当前窗口可见文本与必要元信息，不保存节点树/截图原文。
 * 解析纯函数不依赖 Android，便于穷举支付成功页/失败页/优惠页等过滤规则。
 */
data class AccessibilityPageSnapshot(
    val packageName: String,
    val appLabel: String = "",
    val visibleTexts: List<String>,
    val capturedAtMillis: Long,
    val windowTitle: String = "",
    /** Only labels whose visible occurrences are all actionable. Never persisted. */
    val actionLabels: Set<String> = emptySet()
)

/** 无障碍自动记账策略：默认关闭；仅白名单包名允许进入解析；旧详情页补录默认关闭。 */
data class AccessibilityCapturePolicy(
    val enabled: Boolean = false,
    val allowedPackages: Set<String> = emptySet(),
    val allowDetailPage: Boolean = false
)

enum class AccessibilityPaymentFilterReason {
    NOT_ENABLED,
    PACKAGE_NOT_ALLOWED,
    EMPTY_PAGE,
    NON_PAYMENT_PAGE,
    FAILURE_OR_PENDING,
    REFUND_OR_CANCEL,
    NO_SUCCESS_MARKER,
    NO_AMOUNT,
    TRANSFER_NEEDS_CONFIRMATION
}

/** 解析出的自动入账支付事实；已确定金额/时间/方向/商户/去重键，可直接进入统一草稿。 */
data class ParsedAccessibilityPayment(
    val draftId: String,
    val packageName: String,
    val appLabel: String,
    val amountCents: Long,
    /** EXPENSE / INCOME；AI 可在保存前进一步判断为 EXCLUDED 或纠正。 */
    val direction: String,
    val merchant: String,
    val occurredAtMillis: Long,
    val orderRef: String? = null,
    val dedupKey: String,
    val summary: String = "",
    val confidence: Float = 0.8f,
    val lowConfidenceFields: List<String> = emptyList(),
    /** 转账页提取的转出账户提示（如“招商银行储蓄卡(1234)”），仅用于本地账户匹配。 */
    val transferFromHint: String? = null,
    /** 转账页提取的转入账户提示，仅用于本地账户匹配。 */
    val transferToHint: String? = null,
    val platformHint: String? = null,
    val paymentMethod: String? = null,
    val hasPaymentTime: Boolean = false,
    val paymentMinuteOnly: Boolean = false
)

internal data class PaymentTimestamp(val millis: Long, val minuteOnly: Boolean)

data class AccessibilityParseResult(
    val draft: ParsedAccessibilityPayment? = null,
    val filterReason: AccessibilityPaymentFilterReason? = null,
    val message: String? = null
) {
    val accepted: Boolean get() = draft != null
}

/**
 * 无障碍支付结果页解析器：
 * - 只接受显式“支付成功/付款成功/收款成功/交易成功”等成功页，过滤付款确认页、失败/处理中、退款/取消；
 * - 偏好“实付/支付金额/收款金额/到账金额”等带标签金额，避开优惠/余额/积分等干扰；
 * - 商户优先取显式字段，否则从页面候选行中挑选；找不到时留空并由本地规则兜底；
 * - 订单号和明确支付时刻优先。缺少两者才按短时访问去重。
 */
object AccessibilityPaymentParser {

    private val successRegex = Regex(
        """支付成功|付款成功|付款完成|支付完成|消费成功|缴费成功|缴费完成|还款成功|充值成功|充值到账|交易成功|转账成功|转账完成|已转账|转出成功|转入成功|转账受理成功|受理成功|收款成功|收款到账|收钱成功|你已收款|你已收钱|已收款|已收钱|已支付|已付款|已扣款|扣款成功|代扣成功|碰一下支付成功|碰一碰支付成功|扫码支付成功|刷脸支付成功|免密支付成功|发红包成功|红包已发出|红包发送成功|已发出红包|红包已领取|已存入零钱|已存入微信零钱|已存入余额|转入零钱成功|购票成功|出票成功"""
    )
    private val paymentHeading = Regex("""(?:碰一下|碰一碰|扫码|刷脸|免密)?(?:支付|付款)(?:成功|完成)""")
    private val refundActions = setOf("退款", "申请退款")
    private val splitRefundStatus = Regex("""(?:已|部分|发起|正在|取消|全额)退款|(?<!申请)退款完成|退款(?:成功|失败|到账|中|进度|金额|已|待|处理中|[¥￥0-9])""")
    private val singleDetailPageRegex = Regex("""账单详情|交易详情|订单详情|转账详情|交易凭证|电子回单|红包详情""")
    private val listDetailPageRegex = Regex("""转账记录|全部账单|交易记录|收支明细|消费记录|交易明细|账单明细|账单记录|零钱明细|资金明细""")
    private val hardFailureRegex = Regex(
        """支付失败|付款失败|交易失败|扣款失败|付款未成功|支付未成功|退款|退回|退费|冲正|冲减|已取消|交易取消|订单取消|已撤销|交易关闭|订单关闭|余额不足|支付超时|付款超时|手慢了|已抢完|已领完|已过期|已退还|退回零钱"""
    )
    private val pendingOrButtonRegex = Regex(
        """支付中|付款中|处理中|等待付款|等待支付|待支付|待付款|未支付|未付款|确认付款|确认支付|立即付款|立即支付|去支付|请输入支付密码|支付密码"""
    )
    private val refundRegex = Regex("""退款|退回|退费|已退还""")
    private val excludedActionRegex = Regex("""还款|提现|购买理财|赎回|充值与提现|转入零钱通|转出到银行卡""")
    private val explicitCollectionRegex = Regex("""收款成功|收款到账|收钱成功|你已收款|你已收钱|红包已领取|已存入零钱|已存入微信零钱|已存入余额|转入零钱成功""")
    private val receivedWordRegex = Regex("""已收款|已收钱""")
    internal val counterpartyReceivedRegex = Regex("""(?:对方|商家|商户|收款方|卖家)\s*[:：]?\s*(?:已收款|已收钱|已领取)""")
    private val redPacketSendRegex = Regex("""发红包成功|红包已发出|红包发送成功|已发出红包""")
    private val redPacketSenderRegex = Regex("""^(.{1,20})的(?:微信|支付宝)?红包$""")
    private val selfTransferMarkerRegex = Regex("""本人账户|同名卡|同名账户|账户互转|银行卡互转""")
    private val selfTransferLabelRegex = Regex("""转出账户|转入账户|转出卡|转入卡""")
    internal val transferSuccessRegex = Regex("""转账成功|转账完成|已转账|转账受理成功|转出成功|转入成功""")
    private val transferHintLabelRegex = Regex("""转出账户|转入账户|转出卡|转入卡|转账金额|转出金额|转入金额""")
    private val incomeRegex = Regex(
        """收款成功|收款到账|收钱成功|你已收款|你已收钱|(?<!对方)已收款|(?<!对方)已收钱|到账|收入|收到转账|转入成功|收款码|二维码收款|收钱码|向你付款|收到一笔|红包已领取|已存入零钱|已存入微信零钱|已存入余额|收到红包"""
    )
    private val expenseRegex = Regex(
        """支付成功|付款成功|已支付|已付款|已扣款|扣款成功|代扣成功|付款完成|支付完成|消费成功|碰一下支付成功|碰一碰支付成功|扫码支付成功|刷脸支付成功|免密支付成功|发红包成功|红包已发出|红包发送成功|已发出红包|向.+付款|付款给|扣款|购票成功|出票成功"""
    )
    private val promoLineRegex = Regex(
        """优惠|立减|满减|折扣|红包抵扣|抵扣|已省|节省|积分|余额|可用额度|原价|券"""
    )
    private val merchantLabelRegex = Regex(
        """^(?>收款方|收款人姓名|收款人|收款商户|收款商家|交易商户|商户名称|商户全称|商户简称|商户|商家|付款给|付款方|付款人|交易对方|交易对象|对方账户|对方姓名|对方名称|对方|转账对象|已转账给|转账给|转给|商品名称|商品说明|商品|服务名称|消费项目|店铺|门店|红包来自)\s*[:：]?\s*(.*)$"""
    )
    // 同一行既可能是「付款方 张三」，也可能只是「付款方式」。完整字段名优先于前缀。
    private val methodLabel = Regex("""^(?:支付方式|付款方式|交易方式|扣款方式|支付账户|付款账户|付款卡)\s*[:：]?\s*(.*)$""")
    private val bankCard = Regex("""^(?:[\u4e00-\u9fa5]{2,10}银行|招行|工行|建行|农行|中行)?(?:储蓄卡|借记卡|信用卡|银行卡)(?:[（(\s*]*(?:尾号)?\s*\d{4}[）)]?)?$""")
    private val paymentTimeLabel = Regex("""(?:交易|支付|付款|转账|到账|扣款|完成|收款)时间\s*[:：]?\s*$""")
    private val transactionMetadata = Regex("""^(?:付款方式|支付方式|交易方式|商家服务|商户单号|商户订单号|商品金额)""")
    private val transferObjectLabelRegex = Regex(
        """^(?>已转账给|转账给|转给|转账对象|对方姓名|对方账户|对方|收款人姓名|收款人)\s*[:：]?\s*(.+)$"""
    )
    private val strongTransferObjectLabelRegex = Regex(
        """^(?>已转账给|转账给|转给|转账对象|对方姓名|对方账户|对方)\s*[:：]?\s*(.+)$"""
    )
    private val fromAccountLabelRegex = Regex(
        """^(?:转出账户|付款账户|付款卡号|付款卡|转出卡)\s*[:：]?\s*(.*)$"""
    )
    private val toAccountLabelRegex = Regex(
        """^(?:转入账户|收款账户|收款卡号|收款卡|转入卡)\s*[:：]?\s*(.*)$"""
    )
    private val orderLabel = Regex("""(?:订单号|订单编号|交易单号|商户单号|交易号|流水号|账单号|转账单号|转账流水号|交易流水号|凭证号|回单号|回单编号)[ ]*[:：]?[ ]*""")
    private val orderValue = Regex("""[A-Za-z0-9_-]{6,64}""")
    private val currencyRegexes = listOf(
        Regex("""[¥￥]\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""),
        Regex("""(?i)(?:RMB|CNY|人民币)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""),
        Regex("""([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:元|块钱|块)""")
    )
    private val labeledAmountRegex = Regex(
        """(实付金额|实付总额|实付款|实付|实际(?:支付|付款|扣款)(?:金额)?|付款金额|支付金额|交易金额|消费金额|扣款金额|收款金额|到账金额|入账金额|转账金额|转出金额|转入金额|红包金额|金额|合计)\s*[:：]?\s*(?:[¥￥]|RMB|CNY|人民币)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    )
    private val orderSubtotal = Regex("""(?:订单|商品)金额\s*[:：]?\s*(?:[¥￥]|RMB|CNY|人民币)?\s*[0-9][0-9,.]*\s*元?""")
    private val unfinishedAmount = Regex("""(?:实付(?:金额|款|总额)?|实际(?:支付|付款|扣款)(?:金额)?|支付金额|付款金额)\s*[:：]?\s*[¥￥]?$|[0-9]\.$""")
    private val amountLabelPriority = mapOf(
        "实付金额" to 0, "实付总额" to 0, "实付款" to 0, "实付" to 0, "实际支付" to 0,
        "付款金额" to 1, "支付金额" to 1, "转账金额" to 1, "转出金额" to 1,
        "转入金额" to 1, "收款金额" to 1, "到账金额" to 1, "入账金额" to 1,
        "扣款金额" to 1, "消费金额" to 1, "红包金额" to 1,
        "交易金额" to 2,
        "金额" to 4, "合计" to 4
    )
    private val signedAmountLineRegex = Regex("""^([+-])\s*[¥￥]?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元?$""")
    private val detailDateTimeRegex = Regex(
        """(20\d{2})\s*[-/年.]\s*(\d{1,2})\s*[-/月.]\s*(\d{1,2})\s*[日号]?\s+(\d{1,2})[:：](\d{2})(?:[:：](\d{2}))?"""
    )
    private val standaloneAmountRegex = Regex("""^[-+]?[¥￥]?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元?$""")
    private val protectedRegex = Regex(
        """\d{4}\s*[-/年.]\s*\d{1,2}\s*[-/月.]\s*\d{1,2}\s*[日号]?|\d{1,2}\s*[:：]\s*\d{2}(?:\s*[:：]\s*\d{2})?|(?:订单号|订单编号|交易单号|单号|流水号|卡号|尾号|账号)\s*[：:#]?\s*[A-Za-z0-9*-]{2,}"""
    )
    private val genericMerchantBlacklist = setOf(
        "支付成功", "付款成功", "交易成功", "付款完成", "支付完成", "收款成功", "收款到账", "收钱成功", "你已收款", "你已收钱", "已收款", "已收钱", "已支付", "已付款",
        "发红包成功", "红包已发出", "红包发送成功", "红包已领取", "已存入零钱", "已存入微信零钱", "已存入余额", "已存入零钱，可直接消费", "恭喜发财，大吉大利", "恭喜发财",
        "回首页", "完成", "确定", "知道了", "返回", "返回商家", "查看订单", "查看账单", "账单详情", "交易详情", "订单详情", "红包详情", "全部账单",
        "支付方式", "付款方式", "零钱", "零钱通", "储蓄卡", "银行卡", "信用卡", "花呗", "余额", "余额宝", "常见问题",
        "对此订单有疑问", "商家服务", "账单分类", "交易单号", "商户单号", "订单号", "创建时间", "支付时间", "付款时间", "到账时间",
        "微信支付", "支付宝", "云闪付", "微信", "银行", "付款账户", "收款账户", "转出账户", "转入账户", "付款卡", "收款卡",
        "转出卡", "转入卡", "转账人", "付款人", "微信红包", "支付宝红包", "收钱码"
    )

    fun hasTerminalStatus(status: String): Boolean =
        successRegex.containsMatchIn(status) && !failedPaymentStatus.containsMatchIn(status) &&
            !hardFailureRegex.containsMatchIn(status) && !pendingOrButtonRegex.containsMatchIn(status) &&
            !Regex("待收款|待对方|等待对方|受理成功|支付成功后|付款成功后").containsMatchIn(status)

    fun parse(
        snapshot: AccessibilityPageSnapshot,
        policy: AccessibilityCapturePolicy,
        nowMillis: Long = snapshot.capturedAtMillis,
        dedupSalt: String? = null
    ): AccessibilityParseResult {
        if (!policy.enabled) {
            return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.NOT_ENABLED)
        }
        if (snapshot.packageName.isBlank() || snapshot.packageName !in policy.allowedPackages) {
            return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.PACKAGE_NOT_ALLOWED)
        }
        val lines = snapshot.visibleTexts
            .flatMap { it.lines() }
            .map { it.replace(Regex("""\s+"""), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .replace(Regex("""(?m)^((?:碰一下|碰一碰|扫码|刷脸|免密)?(?:支付|付款))\n(成功|完成)$"""), "$1$2")
            .lines()
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.EMPTY_PAGE)
        }
        val content = lines.joinToString("\n")
        // 只豁免实时付款成功页的独立操作节点。相同文字的状态行、旧详情和列表仍要拦截。
        val page = (snapshot.windowTitle + "\n" + content).filterNot(Char::isWhitespace)
        val isListPage = listDetailPageRegex.containsMatchIn(page)
        val isSingleDetailPage = singleDetailPageRegex.containsMatchIn(page)
        val realtime = !isListPage && !isSingleDetailPage && lines.any(paymentHeading::matches) &&
            !splitRefundStatus.containsMatchIn(page)
        val status = if (realtime && snapshot.actionLabels.any { it in refundActions }) {
            (snapshot.windowTitle + lines.filterNot { it in refundActions && it in snapshot.actionLabels }
                .joinToString("")).filterNot(Char::isWhitespace)
        } else page
        if (failedPaymentStatus.containsMatchIn(status) || hardFailureRegex.containsMatchIn(status)) {
            return AccessibilityParseResult(
                filterReason = if (refundRegex.containsMatchIn(status)) {
                    AccessibilityPaymentFilterReason.REFUND_OR_CANCEL
                } else {
                    AccessibilityPaymentFilterReason.FAILURE_OR_PENDING
                }
            )
        }
        if (pendingOrButtonRegex.containsMatchIn(status)) {
            return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.FAILURE_OR_PENDING)
        }
        // 多笔列表页永远拒绝；单笔旧账单详情页仅在 policy.allowDetailPage 开启时放行补录。
        if (isListPage) {
            return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.NON_PAYMENT_PAGE)
        }
        val allowAsDetailPage = policy.allowDetailPage && isSingleDetailPage
        if (isSingleDetailPage && !allowAsDetailPage) {
            return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.NON_PAYMENT_PAGE)
        }
        val signedSign = lines.firstNotNullOfOrNull { signedAmountLineRegex.matchEntire(it)?.groupValues?.getOrNull(1) }
        val hasSuccessMarker = successRegex.containsMatchIn(content)
        if (!hasSuccessMarker && !(allowAsDetailPage && signedSign != null)) {
            return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.NO_SUCCESS_MARKER)
        }
        val amountCents = extractAmountCents(lines)
            ?: return AccessibilityParseResult(filterReason = AccessibilityPaymentFilterReason.NO_AMOUNT)
        val paymentMethod = lines.firstNotNullOfOrNull { line ->
            methodLabel.matchEntire(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
        } ?: lines.zipWithNext().firstOrNull { (label, _) ->
            methodLabel.matchEntire(label)?.groupValues?.get(1) == ""
        }?.second?.takeUnless { successRegex.containsMatchIn(it) || merchantLabelRegex.matches(it) }
            ?: lines.singleOrNull(bankCard::matches)
        val transferFromHint = extractAccountHint(lines, fromAccountLabelRegex)
        val transferToHint = extractAccountHint(lines, toAccountLabelRegex)
        val hasBothTransferHints = transferFromHint != null && transferToHint != null
        val isTransferSuccessPage = transferSuccessRegex.containsMatchIn(content)
        // “收款人/收款人姓名”在普通收款到账页也可能出现，只有转账成功页才当作明确收款对象。
        val objectLabel = if (isTransferSuccessPage) transferObjectLabelRegex else strongTransferObjectLabelRegex
        val hasTransferObjectLabel = lines.any {
            !counterpartyReceivedRegex.containsMatchIn(it) && objectLabel.matches(it)
        }
        // 只有明确互转标识，或“转出账户/转出卡 + 转入账户/转入卡”两端都使用专用标签且没有第三方收款对象时，
        // 才认定为本人互转；单边专用标签、通用付款/收款账户或出现收款人姓名都不能证明是本人互转。
        val hasSelfFromLabel = lines.any { Regex("""^(?:转出账户|转出卡)\s*[:：]?""").containsMatchIn(it) }
        val hasSelfToLabel = lines.any { Regex("""^(?:转入账户|转入卡)\s*[:：]?""").containsMatchIn(it) }
        val explicitSelfTransfer = selfTransferMarkerRegex.containsMatchIn(content) ||
            (hasBothTransferHints && hasSelfFromLabel && hasSelfToLabel && !hasTransferObjectLabel)
        val counterpartyReceived = counterpartyReceivedRegex.containsMatchIn(content)
        val hasExpenseMarker = expenseRegex.containsMatchIn(content)
        val explicitCollection = explicitCollectionRegex.containsMatchIn(content) ||
            (receivedWordRegex.containsMatchIn(content) && !counterpartyReceived)
        val isTransferPage = explicitSelfTransfer ||
            isTransferSuccessPage ||
            // 只有对方收款状态和金额时，没有付款标题也不能默认记为支出。
            (counterpartyReceived && !hasExpenseMarker) ||
            hasTransferObjectLabel ||
            transferHintLabelRegex.containsMatchIn(content) ||
            (transferFromHint != null && !hasExpenseMarker) || transferToHint != null
        val selfTransferNeedsHints = explicitSelfTransfer && !hasBothTransferHints
        if (selfTransferNeedsHints ||
            (!explicitCollection && !explicitSelfTransfer && !hasTransferObjectLabel && isTransferPage)
        ) {
            // 转账页信息不足（缺双方账户或个人对象）：不自动猜成支出/不计收支。
            return AccessibilityParseResult(
                filterReason = AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION,
                message = "转账页信息不足，未自动入账"
            )
        }
        val direction = when {
            // 明确本人账户互转优先于到账/收款词，避免同名卡到账页“收款成功”翻成收入。
            explicitSelfTransfer -> "EXCLUDED"
            // 发红包成功优先判支出（避免页面其他零钱/红包词误判）。
            redPacketSendRegex.containsMatchIn(content) -> "EXPENSE"
            // 收款/到账/领红包页按收入规则判 INCOME；“对方已收款”不算本人收款。
            explicitCollection -> "INCOME"
            // 转账给明确个人对象：按支出记录，商户取对象名。
            hasTransferObjectLabel -> "EXPENSE"
            // 只按明确的不计收支动作判断；“花呗/余额宝/信用卡”等支付方式词不再单独判为 EXCLUDED。
            excludedActionRegex.containsMatchIn(content) -> "EXCLUDED"
            // 详情页补录时，显式 +/- 金额符号优先于兜底支出。
            allowAsDetailPage && signedSign == "+" -> "INCOME"
            allowAsDetailPage && signedSign == "-" -> "EXPENSE"
            incomeRegex.containsMatchIn(content) && !hasExpenseMarker && !counterpartyReceived -> "INCOME"
            else -> "EXPENSE"
        }
        val merchant = extractMerchant(lines.filterNot { it == paymentMethod || bankCard.matches(it) || methodLabel.matches(it) })
        val orderRef = extractOrderRef(lines)
        val appLabel = snapshot.appLabel.trim().ifEmpty { snapshot.packageName }
        val lowConfidence = buildList {
            if (merchant.isBlank()) add("merchant")
        }
        // 结果页也可能带完整交易时间。保留到秒，让复访和通知能共用稳定身份。
        val timestamp = extractDetailTimestamp(lines, allowAsDetailPage)
        val detailTimeMillis = timestamp?.millis
        val occurredAt = detailTimeMillis ?: snapshot.capturedAtMillis.takeIf { it > 0L } ?: nowMillis
        val effectiveDedupSalt = if (allowAsDetailPage || detailTimeMillis != null) null else dedupSalt
        val dedupKey = computeDedupKey(
            packageName = snapshot.packageName,
            amountCents = amountCents,
            direction = direction,
            merchant = merchant,
            orderRef = orderRef,
            occurredAtMillis = occurredAt,
            dedupSalt = effectiveDedupSalt,
            detailPage = allowAsDetailPage,
            stableTimestamp = detailTimeMillis != null,
            minuteOnly = timestamp?.minuteOnly == true
        )
        val draftId = "a11y_" + Sha256.hex(snapshot.packageName + "|" + dedupKey).take(32)
        val summary = lines
            .filterNot { it == merchant }
            .take(8)
            .joinToString(" · ")
            .take(160)
        return AccessibilityParseResult(
            draft = ParsedAccessibilityPayment(
                draftId = draftId,
                packageName = snapshot.packageName,
                appLabel = appLabel,
                amountCents = amountCents,
                direction = direction,
                merchant = merchant,
                occurredAtMillis = occurredAt,
                orderRef = orderRef,
                dedupKey = dedupKey,
                summary = summary,
                confidence = if (merchant.isBlank()) 0.62f else 0.88f,
                lowConfidenceFields = lowConfidence,
                transferFromHint = transferFromHint,
                transferToHint = transferToHint,
                paymentMethod = paymentMethod?.take(48),
                hasPaymentTime = detailTimeMillis != null,
                paymentMinuteOnly = timestamp?.minuteOnly == true,
                platformHint = ChannelMatcher.capturePlatform(snapshot.packageName, content)
                    .takeUnless { explicitSelfTransfer && it == "微信/支付宝直转" }
            )
        )
    }

    private fun extractAmountCents(rawLines: List<String>): Long? {
        // A label and its amount (or currency symbol and digits, or digits and 元) are often split across TextViews.
        val lines = maskInformationalAmounts(rawLines.joinToString("\n"))
            // 首帧可能只有优惠前原价。它不能参与标签、货币符号或纯数字兜底。
            .replace(orderSubtotal, " ")
            .replace(Regex("""((?:(?:实际(?:支付|付款|扣款)|实付|红包)(?:金额)?|支付金额|付款金额)[:：]?)\n(?=[¥￥0-9])"""), "$1 ")
            .replace(Regex("""([¥￥])\n(?=[0-9])"""), "$1")
            .replace(Regex("""([0-9][0-9,]*(?:\.[0-9]{1,2})?)\n(?=元(?:\s|$))"""), "$1")
            .lines()
        if (lines.any(unfinishedAmount::containsMatchIn)) return null
        // 1) 标签金额按优先级排序：实付 > 付款/支付/转账/收款 > 交易金额 > 金额/合计。
        //    同级保持页面出现顺序，避免“交易金额 ¥100 + 实付 ¥80”取到 100。
        val labeled = mutableListOf<Pair<Int, Long>>()
        lines.forEach { line ->
            if (promoLineRegex.containsMatchIn(line) &&
                !Regex("实付|付款金额|支付金额|收款金额|到账金额|交易金额|转账金额|转出金额|转入金额|红包金额|订单金额|消费金额|扣款金额").containsMatchIn(line)
            ) return@forEach
            labeledAmountRegex.findAll(line).forEach matchLoop@{ match ->
                val label = match.groupValues[1]
                val cents = parsePaymentCents(match.groupValues[2]) ?: return@matchLoop
                val priority = if (label.startsWith("实际")) 0 else amountLabelPriority[label] ?: 4
                labeled.add(priority to cents)
            }
        }
        labeled.minByOrNull { it.first }?.let { return it.second }

        // 2) 货币符号/元金额，排除优惠/余额等行。
        val currency = mutableListOf<Long>()
        val protectedLines = lines.map { protectedRegex.replace(it, " ") }
        protectedLines.forEachIndexed { index, line ->
            val raw = lines[index]
            if (promoLineRegex.containsMatchIn(raw) &&
                !Regex("实付|付款|支付|消费|扣款|收款|到账|转账|转出|转入|合计").containsMatchIn(raw)
            ) return@forEachIndexed
            currencyRegexes.forEach { regex ->
                regex.findAll(line).forEach { match ->
                    parsePaymentCents(match.groupValues[1])?.let { currency.add(it) }
                }
            }
        }
        currency.firstOrNull()?.let { return it }

        // 3) 纯数字页面大金额（如支付成功页的 “28.50”）。
        protectedLines.forEach { line ->
            if (promoLineRegex.containsMatchIn(line)) return@forEach
            val match = standaloneAmountRegex.matchEntire(line) ?: return@forEach
            val raw = match.groupValues[1]
            if (raw.length > 12) return@forEach
            parsePaymentCents(raw)?.let { return it }
        }
        return null
    }

    private fun extractMerchant(lines: List<String>): String {
        // 1) 显式字段优先。
        for ((index, line) in lines.withIndex()) {
            if (transactionMetadata.containsMatchIn(line) || counterpartyReceivedRegex.containsMatchIn(line)) continue
            val match = merchantLabelRegex.matchEntire(line) ?: continue
            val field = match.groupValues[1]
            val value = if (field.isBlank()) {
                val next = lines.getOrNull(index + 1) ?: continue
                if (merchantLabelRegex.matches(next) || !isMerchantCandidate(next)) continue
                next
            } else field
            val name = value.trim('，', ',', '。', '：', ':', ' ').take(40)
            if (name.isNotEmpty() && name !in genericMerchantBlacklist &&
                !Regex("""^[¥￥]?\s*\d""").containsMatchIn(name)
            ) return name
        }
        // 1.5) 红包页常见 “张三的红包 / 张三的微信红包”。
        for (line in lines) {
            val sender = redPacketSenderRegex.matchEntire(line.trim())
                ?.groupValues?.getOrNull(1)
                ?.trim()
                ?.take(40)
            if (!sender.isNullOrEmpty() && sender !in genericMerchantBlacklist) return sender
        }
        // 2) 页面候选行：排除状态、金额、时间、订单号、按钮与支付方式等。
        for (line in lines) {
            val candidate = line.trim().trim('·', '-', '•', ' ')
            if (!merchantLabelRegex.matches(candidate) && !ChannelMatcher.isPlatformLabel(candidate) && isMerchantCandidate(candidate)) return candidate
        }
        return ""
    }

    private fun isMerchantCandidate(candidate: String): Boolean {
        if (transactionMetadata.containsMatchIn(candidate) || counterpartyReceivedRegex.containsMatchIn(candidate)) return false
        if (candidate.length !in 2..28) return false
        if (candidate in genericMerchantBlacklist) return false
        if (successRegex.containsMatchIn(candidate)) return false
        if (hardFailureRegex.containsMatchIn(candidate) || pendingOrButtonRegex.containsMatchIn(candidate)) return false
        if (promoLineRegex.containsMatchIn(candidate)) return false
        if (Regex("""^[¥￥+\-\d\s.,元块%]+$""").matches(candidate)) return false
        if (Regex("""[¥￥]|\d+\.\d+|\d+\s*元|实付|付款金额|支付金额|交易金额|转账金额|转出金额|转入金额|订单金额|消费金额|收款金额|到账金额|金额|原价|合计""").containsMatchIn(candidate)) return false
        if (Regex("""\d{1,2}[:：]\d{2}""").containsMatchIn(candidate)) return false
        if (Regex("""\d{4}[-/.年]\d{1,2}""").containsMatchIn(candidate)) return false
        if (Regex("""^(?:订单|交易|商户|流水|账单).*(?:号|编号)""").containsMatchIn(candidate)) return false
        if (Regex("""^(?:付款账户|收款账户|转出账户|转入账户|付款卡|收款卡|转账人|付款人)""").containsMatchIn(candidate)) return false
        if (candidate.any { it in "，。；;:：/|·•@" }) return false
        if (!candidate.any { it.isLetter() }) return false
        return true
    }

    private fun extractAccountHint(lines: List<String>, labelRegex: Regex): String? {
        for ((index, line) in lines.withIndex()) {
            val match = labelRegex.matchEntire(line) ?: continue
            var value = sanitizeAccountHint(match.groupValues[1])
            if (value == null) {
                val nextRaw = lines.getOrNull(index + 1)?.trim().orEmpty()
                if (nextRaw.isNotEmpty() &&
                    !fromAccountLabelRegex.matches(nextRaw) &&
                    !toAccountLabelRegex.matches(nextRaw) &&
                    !labeledAmountRegex.containsMatchIn(nextRaw) &&
                    !successRegex.containsMatchIn(nextRaw) &&
                    !pendingOrButtonRegex.containsMatchIn(nextRaw) &&
                    !Regex("""^[¥￥+\-]?\d""").containsMatchIn(nextRaw)
                ) {
                    value = sanitizeAccountHint(nextRaw)
                }
            }
            if (value != null) return value
        }
        return null
    }

    private fun sanitizeAccountHint(raw: String): String? {
        val cleaned = raw
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('，', ',', '。', '：', ':')
            .take(48)
        if (cleaned.isEmpty()) return null
        if (cleaned in genericMerchantBlacklist) return null
        if (successRegex.containsMatchIn(cleaned) ||
            hardFailureRegex.containsMatchIn(cleaned) ||
            pendingOrButtonRegex.containsMatchIn(cleaned)
        ) return null
        if (fromAccountLabelRegex.matches(cleaned) ||
            toAccountLabelRegex.matches(cleaned) ||
            merchantLabelRegex.matches(cleaned) ||
            transferObjectLabelRegex.matches(cleaned)
        ) return null
        if (Regex("""^(?:转账金额|转出金额|转入金额|实付金额|付款金额|支付金额|交易金额|订单金额|金额|合计|余额|可用额度)$""").matches(cleaned)) {
            return null
        }
        if (Regex("""^[¥￥].*|\d+\.\d{1,2}.*|.*元$""").matches(cleaned)) return null
        if (!cleaned.any { it.isLetterOrDigit() }) return null
        return cleaned
    }

    private fun extractOrderRef(lines: List<String>): String? {
        for ((i, line) in lines.withIndex()) {
            val label = orderLabel.find(line) ?: continue
            val inline = line.substring(label.range.last + 1)
            val value = if (inline.isEmpty()) {
                // 分行只接受紧邻的完整单号节点。
                lines.getOrNull(i + 1)?.takeIf(orderValue::matches)
            } else inline.takeWhile { !it.isWhitespace() && it !in "，,；;" }.takeIf(orderValue::matches)
            if (value != null && !CrossSourceReconciler.isDateToken(value)) return value
        }
        return null
    }

    internal fun paymentTimestamp(text: String): PaymentTimestamp? =
        extractDetailTimestamp(listOf(text), detail = false)

    internal fun notificationMethod(text: String): String? =
        Regex("""(?:支付方式|付款方式|扣款方式|付款账户)\s*[:：]?\s*([^\s，。,；;]{2,40})""").find(text)?.groupValues?.get(1)
            ?: Regex("""(?:招商银行|工商银行|建设银行|农业银行|中国银行|交通银行|招行|工行|建行|农行|中行|交行)?(?:储蓄卡|借记卡|信用卡|银行卡)(?:[（( *]*(?:尾号)?\d{4}[）)]?)?""")
                .find(text)?.value

    private fun extractDetailTimestamp(lines: List<String>, detail: Boolean): PaymentTimestamp? {
        var unlabeled: PaymentTimestamp? = null
        for ((i, line) in lines.withIndex()) {
            val m = detailDateTimeRegex.find(line) ?: continue
            val label = line.take(m.range.first).ifBlank { lines.getOrNull(i - 1).orEmpty() }
            val paymentTime = paymentTimeLabel.containsMatchIn(label)
            if (!paymentTime && (!detail || m.range.first != 0 || label.endsWith("时间"))) continue
            val year = m.groupValues[1].toIntOrNull() ?: continue
            val month = m.groupValues[2].toIntOrNull() ?: continue
            val day = m.groupValues[3].toIntOrNull() ?: continue
            val hour = m.groupValues[4].toIntOrNull() ?: continue
            val minute = m.groupValues[5].toIntOrNull() ?: continue
            val second = m.groupValues[6].toIntOrNull() ?: 0
            if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) continue
            val millis = runCatching {
                java.time.LocalDateTime.of(year, month, day, hour, minute, second)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
            val timestamp = PaymentTimestamp(millis ?: continue, m.groups[6] == null)
            if (paymentTime) return timestamp
            unlabeled = timestamp
        }
        return unlabeled
    }

    fun computeDedupKey(
        packageName: String,
        amountCents: Long,
        direction: String,
        merchant: String,
        orderRef: String?,
        occurredAtMillis: Long,
        dedupSalt: String? = null,
        detailPage: Boolean = false,
        stableTimestamp: Boolean = false,
        minuteOnly: Boolean = false
    ): String {
        val normalizedOrder = CrossSourceReconciler.normalizeSourceRef(orderRef)
        val salt = dedupSalt?.trim()?.takeIf { it.isNotEmpty() }
        val identity = when {
            normalizedOrder != null -> "order|$packageName|$normalizedOrder|$amountCents|$direction"
            stableTimestamp && minuteOnly ->
                "minute|$packageName|$amountCents|$direction|${occurredAtMillis / 60_000L}|${CrossSourceReconciler.merchantKey(merchant)}"
            stableTimestamp -> {
                val second = Math.floorDiv(occurredAtMillis, 1_000L)
                "time|$packageName|$amountCents|$direction|$second|${CrossSourceReconciler.merchantKey(merchant)}"
            }
            detailPage -> {
                // 详情页补录无订单号时，按发生时间分钟精度 + 商户 + 金额 + 方向生成稳定去重键，跨天再次查看也不重复入账。
                val minuteBucket = Math.floorDiv(occurredAtMillis, 60_000L)
                "detail|$packageName|$amountCents|$direction|${CrossSourceReconciler.merchantKey(merchant)}|$minuteBucket"
            }
            // 同一短窗口可发生同额但收款方不同的支付。
            salt != null -> "visit|$packageName|$salt|$amountCents|$direction|${CrossSourceReconciler.merchantKey(merchant)}"
            else -> {
                // 无订单号且没有页面时间时，只在短窗口内合并，避免把两个同额新交易永久吞掉。
                val bucket = Math.floorDiv(occurredAtMillis, 120_000L)
                "page|$packageName|$amountCents|$direction|${CrossSourceReconciler.merchantKey(merchant)}|$bucket"
            }
        }
        return Sha256.hex(identity)
    }

}

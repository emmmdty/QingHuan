package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.Sha256
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/** 已有草稿的轻量去重记录（仅含去重键与时间戳，不含原文），用于跨时间桶滑动窗口去重。 */
data class NotificationDedupRecord(
    val dedupKey: String,
    val occurredAtMillis: Long
)

/** 通知快照：只含系统回调里当前内存可见的字段，不包含原始通知的持久化路径。 */
data class NotificationSnapshot(
    val packageName: String,
    val appLabel: String? = null,
    val title: String = "",
    val text: String = "",
    val bigText: String? = null,
    val subText: String? = null,
    val postedAtMillis: Long,
    val isOngoing: Boolean = false,
    val isGroupSummary: Boolean = false,
    val isClearable: Boolean = true,
    val isSecret: Boolean = false,
    val notificationKey: String = ""
)

/** 通知捕获总开关与白名单：默认关闭且白名单为空，任何通知都不会进入解析持久化。 */
data class NotificationCapturePolicy(
    val enabled: Boolean = false,
    val allowedPackages: Set<String> = emptySet()
)

enum class NotificationFilterReason {
    NOT_ENABLED,
    PACKAGE_NOT_ALLOWED,
    HIDDEN_OR_EMPTY,
    GROUP_SUMMARY,
    VERIFICATION_CODE,
    FAILURE_OR_CANCEL,
    NON_PAYMENT,
    NO_AMOUNT,
    DUPLICATE
}

data class ParsedNotificationDraft(
    val draftId: String,
    val packageName: String,
    val appLabel: String,
    val amountCents: Long,
    val direction: String,
    val merchant: String,
    val occurredAtMillis: Long,
    val hasExplicitTime: Boolean = true,
    val orderRef: String? = null,
    val dedupKey: String,
    val confidence: Float,
    val lowConfidenceFields: List<String> = emptyList(),
    val requiresReview: Boolean = true,
    val paymentMethod: String? = null,
    val paymentTimeMillis: Long? = null,
    val paymentMinuteOnly: Boolean = false,
    val platformHint: String? = null
)

data class NotificationParseResult(
    val draft: ParsedNotificationDraft? = null,
    val filterReason: NotificationFilterReason? = null,
    val message: String? = null
) {
    val accepted: Boolean get() = draft != null
}

/**
 * 纯通知解析器：与 Android NotificationListenerService 分离，方便 JVM 单测与穷举过滤规则。
 * - 默认关闭；只接受用户白名单内的包名；
 * - 隐藏/空内容、验证码、支付失败/取消/退款、非支付类通知在内存直接丢弃，原文不落盘；
 * - 只输出解析后的待核对草稿字段，不返回也不保存原始通知正文。
 */
object NotificationCaptureParser {

    const val DEDUP_BUCKET_MILLIS: Long = 600_000L

    private val verificationRegex = Regex(
        """(?i)(验证码|校验码|动态码|安全码|验证代码|verification\s*code|one[- ]time|passcode|\botp\b)""",
        RegexOption.IGNORE_CASE
    )
    private val failureRegex = Regex(
        """支付失败|付款失败|扣款失败|交易失败|支付未成功|未支付|已取消|交易取消|订单取消|已撤销|退款失败|余额不足|交易关闭|支付超时|付款超时|退款|退回|退费|已退款|冲正|冲减|待支付|待付款|请付款|请支付|支付处理中|交易处理中|(?:即将|将于|预计|明日将|将要).{0,15}(?:扣款|支付|代扣|续费)"""
    )
    private val expenseKeywords = Regex(
        """付款|支付|消费|扣款|支出|已付|交易成功|付款成功|支付成功|消费成功|自动续费|代扣|账单支付|转出"""
    )
    private val incomeKeywords = Regex(
        """收款|到账|入账|收入|收到转账|转入|工资"""
    )
    // 明确到账信号优先于“支付方式/支付”等泛词；收款方/付款给等交易对手词不算到账。
    private val incomeStrongRegex = Regex(
        """收款到账|收款成功|已收款|到账|入账|收到转账|收到一笔|向你付款|向你转账|收款码|二维码收款"""
    )
    // 明确支出动作优先于“对方已收款”等描述；`向你付款/转账` 属于到账，不当作支出。
    private val expenseActionRegex = Regex(
        """向(?!你).{1,24}(?:付款|支付|转账)|付款给|消费|扣款|支出|已支付|已付款|付款成功|支付成功|交易成功|付款完成|支付完成|消费成功|自动续费|代扣"""
    )
    private val promoRegex = Regex(
        """优惠券|红包|满\s*\d+\s*减|消费满|立减|满减|抽奖|低至|限时|待领取|点击领取|活动|折扣|已省|送\s*\d"""
    )
    private val genericTitleWords = listOf(
        "银行", "支付", "钱包", "账单", "通知", "短信", "消息", "服务号", "公众号", "提醒", "账户", "交易"
    )

    private val paymentRequest = Regex("""待扣款|预约扣款|等待确认|请确认付款|未付款|签约成功|付款码有效期|还款提醒""")
    private val paidAmount = Regex("""(?:实际支付|实付|实际扣款|实际付款)(?:金额|为)?[：:\s]*$""")
    private val actionAmount = Regex("""(?:消费|支出|支付|付款|扣款|转入|转出|到账|收款|入账)(?:成功|金额|为)?[：:\s]*$""")

    private val currencyAmountRegexes = listOf(
        Regex("""[¥￥]\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""),
        Regex("""(?i)(?:RMB|CNY|人民币)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""),
        Regex("""([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:元|块钱|块)""")
    )
    private val keywordAmountRegex = Regex(
        """(?:实付|实际支付|付款|支付|消费|扣款|支出|收款|到账|合计|共付|转账|转入|转出)\s*[：:]?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)(?![\d./-])"""
    )
    private val merchantPatterns = listOf(
        Regex("""向(.{1,24}?)(?:付款|支付|转账)"""),
        Regex("""在(.{1,24}?)(?:消费|支付|付款|扣款)"""),
        Regex("""(?:商户|商家|收款方|交易对象|对方|店铺|付款给)\s*[：:\s]*([^\s，,。;；]{1,24})""")
    )

    fun parse(
        snapshot: NotificationSnapshot,
        policy: NotificationCapturePolicy,
        existingDedupKeys: Set<String> = emptySet(),
        nowMillis: Long = snapshot.postedAtMillis,
        zoneId: String = ZoneId.systemDefault().id,
        recentRecords: List<NotificationDedupRecord> = emptyList()
    ): NotificationParseResult {
        if (!policy.enabled) {
            return NotificationParseResult(filterReason = NotificationFilterReason.NOT_ENABLED)
        }
        if (snapshot.packageName.isBlank() || snapshot.packageName !in policy.allowedPackages) {
            return NotificationParseResult(filterReason = NotificationFilterReason.PACKAGE_NOT_ALLOWED)
        }
        if (snapshot.isSecret) {
            return NotificationParseResult(
                filterReason = NotificationFilterReason.HIDDEN_OR_EMPTY,
                message = "隐藏通知不解析"
            )
        }
        if (snapshot.isGroupSummary) {
            return NotificationParseResult(filterReason = NotificationFilterReason.GROUP_SUMMARY)
        }
        val parts = listOf(
            snapshot.title,
            snapshot.text,
            snapshot.bigText.orEmpty(),
            snapshot.subText.orEmpty()
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (parts.isEmpty()) {
            return NotificationParseResult(filterReason = NotificationFilterReason.HIDDEN_OR_EMPTY)
        }
        val content = parts.joinToString(" ")
        if (verificationRegex.containsMatchIn(content)) {
            return NotificationParseResult(filterReason = NotificationFilterReason.VERIFICATION_CODE)
        }
        if (failedPaymentStatus.containsMatchIn(content) || failureRegex.containsMatchIn(content) || paymentRequest.containsMatchIn(content)) {
            return NotificationParseResult(filterReason = NotificationFilterReason.FAILURE_OR_CANCEL)
        }
        if (promoRegex.containsMatchIn(content) && !Regex("支付成功|付款成功|扣款成功|消费成功").containsMatchIn(content)) {
            return NotificationParseResult(filterReason = NotificationFilterReason.NON_PAYMENT)
        }
        val direction = when {
            expenseActionRegex.containsMatchIn(content) -> "EXPENSE"
            AccessibilityPaymentParser.counterpartyReceivedRegex.containsMatchIn(content) ->
                return NotificationParseResult(filterReason = NotificationFilterReason.NON_PAYMENT)
            incomeStrongRegex.containsMatchIn(content) -> "INCOME"
            expenseKeywords.containsMatchIn(content) -> "EXPENSE"
            incomeKeywords.containsMatchIn(content) -> "INCOME"
            else -> return NotificationParseResult(filterReason = NotificationFilterReason.NON_PAYMENT)
        }
        val amountCents = extractAmountCents(maskInformationalAmounts(content))
            ?: return NotificationParseResult(filterReason = NotificationFilterReason.NO_AMOUNT)
        val merchantResult = extractMerchant(snapshot)
        val orderRef = CrossSourceReconciler.extractOrderRef(content)
        val appLabel = snapshot.appLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: snapshot.packageName
        val lowConfidence = buildList {
            if (merchantResult.first.isBlank()) add("merchant")
            if (amountCents.second) add("amount")
        }
        val confidence = (if (merchantResult.first.isBlank()) 0.55f else 0.86f) -
            (if (amountCents.second) 0.12f else 0f) -
            (if (orderRef == null) 0.04f else 0f)
        val paymentTime = AccessibilityPaymentParser.paymentTimestamp(content)
        val occurredAt = paymentTime?.millis ?: snapshot.postedAtMillis.takeIf { it > 0L } ?: nowMillis
        val dedupKey = if (paymentTime != null) AccessibilityPaymentParser.computeDedupKey(
            snapshot.packageName, amountCents.first, direction, merchantResult.first, orderRef,
            occurredAt, stableTimestamp = true, minuteOnly = paymentTime.minuteOnly
        ) else computeDedupKey(
            packageName = snapshot.packageName,
            amountCents = amountCents.first,
            direction = direction,
            merchant = merchantResult.first,
            orderRef = orderRef,
            content = content,
            postedAtMillis = occurredAt
        )
        if (dedupKey in existingDedupKeys) {
            return NotificationParseResult(filterReason = NotificationFilterReason.DUPLICATE)
        }
        // 无订单号时按 10 分钟滑动窗口检查相邻时间桶，避免 10:09:59 与 10:10:01 跨整点重投产生重复草稿。
        if (paymentTime == null && CrossSourceReconciler.normalizeSourceRef(orderRef) == null && recentRecords.isNotEmpty()) {
            val bucket = Math.floorDiv(occurredAt, DEDUP_BUCKET_MILLIS)
            val adjacentKeys = setOf(
                dedupKey,
                computeContentBucketDedupKey(
                    packageName = snapshot.packageName,
                    amountCents = amountCents.first,
                    direction = direction,
                    merchant = merchantResult.first,
                    content = content,
                    bucket = bucket - 1L
                ),
                computeContentBucketDedupKey(
                    packageName = snapshot.packageName,
                    amountCents = amountCents.first,
                    direction = direction,
                    merchant = merchantResult.first,
                    content = content,
                    bucket = bucket + 1L
                )
            )
            val crossBucketDup = recentRecords.any { record ->
                record.dedupKey in adjacentKeys &&
                    abs(occurredAt - record.occurredAtMillis) <= DEDUP_BUCKET_MILLIS
            }
            if (crossBucketDup) {
                return NotificationParseResult(filterReason = NotificationFilterReason.DUPLICATE)
            }
        }
        val draftId = "notif_" + Sha256.hex("${snapshot.packageName}|$dedupKey|${snapshot.notificationKey}").take(16)
        val draft = ParsedNotificationDraft(
            draftId = draftId,
            paymentMethod = AccessibilityPaymentParser.notificationMethod(content),
            paymentTimeMillis = paymentTime?.millis,
            paymentMinuteOnly = paymentTime?.minuteOnly == true,
            platformHint = ChannelMatcher.capturePlatform(snapshot.packageName, content),
            packageName = snapshot.packageName,
            appLabel = appLabel,
            amountCents = amountCents.first,
            direction = direction,
            merchant = merchantResult.first,
            occurredAtMillis = occurredAt,
            hasExplicitTime = true,
            orderRef = orderRef,
            dedupKey = dedupKey,
            confidence = confidence.coerceIn(0.1f, 0.99f),
            lowConfidenceFields = lowConfidence,
            requiresReview = true
        )
        return NotificationParseResult(draft = draft)
    }

    /** 返回金额（分）与是否为“仅按关键词猜出”的低可信候选。 */
    private fun extractAmountCents(content: String): Pair<Long, Boolean>? {
        // 先避开日期/订单号/时间里的数字：用空格替换这些片段后再做关键词兜底。
        val protectedRegex = Regex(
            """\d{4}\s*[-/年.]\s*\d{1,2}\s*[-/月.]\s*\d{1,2}\s*[日号]?|\d{1,2}\s*[:：]\s*\d{2}(?:\s*[:：]\s*\d{2})?|(?:订单号|订单编号|交易单号|单号|流水号|卡号|尾号|账号)\s*[：:#]?\s*[A-Za-z0-9*-]{2,}"""
        )
        val masked = protectedRegex.replace(content, " ")
        // A currency prefix and a 元 suffix can describe the same amount. Use each
        // number once and score only its adjacent label, never the entire notification.
        val seen = mutableSetOf<Int>()
        val candidates = mutableListOf<Pair<Long, Int>>()
        for (regex in currencyAmountRegexes) {
            for (match in regex.findAll(masked)) {
                val number = match.groups[1] ?: continue
                if (!seen.add(number.range.first)) continue
                val cents = parsePaymentCents(number.value) ?: continue
                val start = match.range.first
                val label = masked.substring((start - 18).coerceAtLeast(0), start)
                val score = when {
                    paidAmount.containsMatchIn(label) -> 2
                    actionAmount.containsMatchIn(label) -> 1
                    else -> 0
                }
                candidates.add(cents to score)
            }
        }
        val best = candidates.maxByOrNull { it.second }
        if (best != null) return best.first to candidates.any { it.first != best.first }
        val keywordMatch = keywordAmountRegex.find(masked) ?: return null
        val cents = parsePaymentCents(keywordMatch.groupValues[1]) ?: return null
        return cents to true
    }

    private fun extractMerchant(snapshot: NotificationSnapshot): Pair<String, Boolean> {
        val text = listOf(snapshot.title, snapshot.text, snapshot.bigText.orEmpty(), snapshot.subText.orEmpty())
            .filter { it.isNotBlank() }.joinToString(" ")
        for (pattern in merchantPatterns) {
            val hit = pattern.find(text)?.groupValues?.getOrNull(1)?.trim()?.trim('，', ',', '。', '：', ':', ' ')
            if (!hit.isNullOrEmpty() && hit !in setOf("/", "-", "你", "您", "对方")) {
                return hit.take(40) to false
            }
        }
        val title = snapshot.title.trim().trim('，', ',', '。', '：', ':')
        if (title.isNotEmpty() && title.length <= 24 && !ChannelMatcher.isPlatformLabel(title) && genericTitleWords.none { title.contains(it) } &&
            title.none { it.isDigit() } && !Regex("""(?:^|\s)[¥￥]?\d""").containsMatchIn(title)
        ) {
            return title to false
        }
        return "" to true
    }

    fun computeDedupKey(
        packageName: String,
        amountCents: Long,
        direction: String,
        merchant: String,
        orderRef: String?,
        content: String,
        postedAtMillis: Long
    ): String {
        val normalizedOrder = CrossSourceReconciler.normalizeSourceRef(orderRef)
        if (normalizedOrder != null) {
            return Sha256.hex("order|$packageName|$normalizedOrder|$amountCents|$direction")
        }
        val bucket = Math.floorDiv(postedAtMillis, DEDUP_BUCKET_MILLIS)
        return computeContentBucketDedupKey(
            packageName = packageName,
            amountCents = amountCents,
            direction = direction,
            merchant = merchant,
            content = content,
            bucket = bucket
        )
    }

    private fun computeContentBucketDedupKey(
        packageName: String,
        amountCents: Long,
        direction: String,
        merchant: String,
        content: String,
        bucket: Long
    ): String {
        val normalizedContent = content.trim().replace(Regex("""\s+"""), " ").lowercase(Locale.ROOT)
        val identity = "content|$packageName|$amountCents|$direction|${CrossSourceReconciler.merchantKey(merchant)}|${Sha256.hex(normalizedContent)}|$bucket"
        return Sha256.hex(identity)
    }

}

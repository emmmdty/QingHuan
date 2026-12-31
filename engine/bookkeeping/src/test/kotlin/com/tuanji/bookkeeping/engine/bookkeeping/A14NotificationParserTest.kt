package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A14/T09：通知捕获纯解析器过滤与去重。 */
class A14NotificationParserTest {
    @Test
    fun notificationPlatformRequiresPackageOrOrderOrCardFormat() {
        fun message(pkg: String, text: String) = NotificationCaptureParser.parse(
            snap(pkg, "交易提醒", text), NotificationCapturePolicy(true, setOf(pkg))
        ).draft
        assertNull(message("com.tencent.mm", "对方已收款¥1.00"))
        assertNull(message("com.tencent.mm", "支付成功 13.20元")!!.platformHint)
        assertEquals("淘宝/天猫", message("com.eg.android.AlipayGphone", "淘宝订单支付成功 13.20元")!!.platformHint)
        assertEquals("银行卡", message("com.example.bank", "储蓄卡尾号1234消费人民币12.80元")!!.platformHint)
        assertEquals("云闪付", message("com.unionpay", "消费成功 12.80元")!!.platformHint)
    }

    @Test
    fun bankRemindersMustNotBookFuturePaymentsOrAvailableCredit() {
        val allowed = NotificationCapturePolicy(true, setOf("com.example.bank"))
        for (body in listOf("信用卡还款提醒，本期应还人民币202.00元", "支付提醒，当前可用额度为500元",
            "您有一笔待扣款20元", "预约扣款10元，等待确认", "请确认付款￥88.00", "未付款 20元",
            "代扣签约成功，单笔限额100元", "付款码有效期60秒，付款上限1000元")) {
            assertNull(body, NotificationCaptureParser.parse(snap("com.example.bank", "支付提醒", body), allowed).draft)
        }
        val debit = snap("com.example.bank", "交易提醒", "尾号1234消费人民币12.80元，当前余额人民币901.00元")
        assertEquals(1280L, NotificationCaptureParser.parse(debit, allowed).draft?.amountCents)
    }


    @Test
    fun paymentSourcesPreferActualAmountOverBalanceOrListPrice() {
        val samples = listOf(
            Triple("com.tencent.mm", "微信支付成功，向小店付款 18.50元", 1850L),
            Triple("com.eg.android.AlipayGphone", "支付成功 原价￥32.00，实付￥28.00", 2800L),
            Triple("com.unionpay", "云闪付 消费成功 52.30元，余额￥770.00", 5230L),
            Triple("com.example.bank", "可用余额人民币9,990.00元，尾号1234消费人民币10.00元", 1000L)
        )
        val allow = NotificationCapturePolicy(true, samples.map { it.first }.toSet())
        for ((pkg, text, expected) in samples) {
            val message = snap(pkg, "交易提醒", text)
            val draft = NotificationCaptureParser.parse(message, allow).draft
            assertEquals(pkg, expected, draft?.amountCents)
            assertEquals("EXPENSE", draft?.direction)
            assertEquals(NotificationFilterReason.DUPLICATE, NotificationCaptureParser.parse(
                message.copy(notificationKey = "second"), allow, setOf(requireNotNull(draft).dedupKey)
            ).filterReason)
        }
    }

    @Test
    fun balancesPaymentRequestsAndReversalsAreNotPayments() {
        listOf("账户可用余额￥98.00", "待支付 88.00元", "请付款 20元", "支付处理中 30元",
            "退款到账 10.00元", "冲正入账 20.00元", "原交易已冲减 20.00元", "自动续费提醒，明日将扣款 18元"
        ).forEach {
            assertNull(it, NotificationCaptureParser.parse(snap(title = "微信支付", text = it), policy).draft)
        }
    }

    private val policy = NotificationCapturePolicy(
        enabled = true,
        allowedPackages = setOf("com.example.pay", "com.example.bank")
    )

    private fun snap(
        pkg: String = "com.example.pay",
        title: String = "瑞幸咖啡",
        text: String = "您已支付 ¥18.50",
        bigText: String? = null,
        subText: String? = null,
        postedAt: Long = 1_766_000_000_000L,
        isSecret: Boolean = false,
        isGroupSummary: Boolean = false,
        key: String = "0|com.example.pay|1|null|0"
    ) = NotificationSnapshot(
        packageName = pkg,
        appLabel = "示例支付",
        title = title,
        text = text,
        bigText = bigText,
        subText = subText,
        postedAtMillis = postedAt,
        isGroupSummary = isGroupSummary,
        isSecret = isSecret,
        notificationKey = key
    )

    @Test
    fun defaultOffAndPackageWhitelistRejectBeforeParsing() {
        val disabled = NotificationCaptureParser.parse(
            snap(),
            NotificationCapturePolicy(enabled = false, allowedPackages = setOf("com.example.pay"))
        )
        assertEquals(NotificationFilterReason.NOT_ENABLED, disabled.filterReason)
        assertNull(disabled.draft)

        val notAllowed = NotificationCaptureParser.parse(
            snap(pkg = "com.other.app"),
            policy
        )
        assertEquals(NotificationFilterReason.PACKAGE_NOT_ALLOWED, notAllowed.filterReason)
        assertNull(notAllowed.draft)
    }

    @Test
    fun parsesMerchantAmountAndNeverReturnsRawContentField() {
        val result = NotificationCaptureParser.parse(snap(), policy)
        val draft = result.draft
        assertNotNull(draft)
        assertEquals(1850L, draft!!.amountCents)
        assertEquals("EXPENSE", draft.direction)
        assertEquals("瑞幸咖啡", draft.merchant)
        assertEquals("com.example.pay", draft.packageName)
        assertEquals("示例支付", draft.appLabel)
        assertTrue(draft.requiresReview)
        assertTrue(draft.confidence > 0.8f)
        assertTrue(draft.lowConfidenceFields.isEmpty())
    }

    @Test
    fun filtersVerificationFailureHiddenGroupSummaryAndNonPayment() {
        val code = NotificationCaptureParser.parse(
            snap(title = "银行", text = "验证码 123456，您正在支付 ¥100.00，请勿泄露"),
            policy
        )
        assertEquals(NotificationFilterReason.VERIFICATION_CODE, code.filterReason)

        val failed = NotificationCaptureParser.parse(
            snap(title = "银行", text = "支付失败 ¥18.50 余额不足"),
            policy
        )
        assertEquals(NotificationFilterReason.FAILURE_OR_CANCEL, failed.filterReason)

        val refund = NotificationCaptureParser.parse(
            snap(title = "银行", text = "退款成功 ¥18.50 已退回零钱"),
            policy
        )
        assertEquals(NotificationFilterReason.FAILURE_OR_CANCEL, refund.filterReason)

        val hidden = NotificationCaptureParser.parse(snap(title = "", text = ""), policy)
        assertEquals(NotificationFilterReason.HIDDEN_OR_EMPTY, hidden.filterReason)

        val secret = NotificationCaptureParser.parse(snap(isSecret = true), policy)
        assertEquals(NotificationFilterReason.HIDDEN_OR_EMPTY, secret.filterReason)

        val summary = NotificationCaptureParser.parse(snap(isGroupSummary = true), policy)
        assertEquals(NotificationFilterReason.GROUP_SUMMARY, summary.filterReason)

        val promo = NotificationCaptureParser.parse(
            snap(title = "活动", text = "周末消费满 100 元减 20 元"),
            policy
        )
        assertEquals(NotificationFilterReason.NON_PAYMENT, promo.filterReason)

        val noAmount = NotificationCaptureParser.parse(
            snap(title = "银行", text = "支付成功，感谢使用"),
            policy
        )
        assertEquals(NotificationFilterReason.NO_AMOUNT, noAmount.filterReason)
    }

    @Test
    fun extractsPayerMerchantFromSentenceAndSupportsIncome() {
        val expense = NotificationCaptureParser.parse(
            snap(title = "银行短信", text = "向老王面馆付款25.50元，订单号：ORD2026122001"),
            policy
        )
        val draft = expense.draft!!
        assertEquals(2550L, draft.amountCents)
        assertEquals("老王面馆", draft.merchant)
        assertEquals("ORD2026122001", draft.orderRef)
        assertTrue(draft.confidence > 0.8f)

        val income = NotificationCaptureParser.parse(
            snap(title = "银行短信", text = "收款到账 88.00 元，支付方式：零钱/微信支付"),
            policy
        )
        assertEquals("INCOME", income.draft!!.direction)
        assertEquals(8800L, income.draft!!.amountCents)

        val income2 = NotificationCaptureParser.parse(
            snap(title = "银行短信", text = "收款到账 88.00 元，对方： Alice"),
            policy
        )
        assertEquals("INCOME", income2.draft!!.direction)
        assertEquals(8800L, income2.draft!!.amountCents)

        val incomingTransfer = NotificationCaptureParser.parse(
            snap(title = "微信支付", text = "张三向你付款 66.00 元"),
            policy
        )
        assertEquals("INCOME", incomingTransfer.draft!!.direction)
        assertEquals(6600L, incomingTransfer.draft!!.amountCents)

        val incomingTransfer2 = NotificationCaptureParser.parse(
            snap(title = "支付宝", text = "李四向你转账 50.00 元"),
            policy
        )
        assertEquals("INCOME", incomingTransfer2.draft!!.direction)
        assertEquals(5000L, incomingTransfer2.draft!!.amountCents)

        val incomingTransfer3 = NotificationCaptureParser.parse(
            snap(title = "支付宝", text = "李四向你转账 50"),
            policy
        )
        assertEquals("INCOME", incomingTransfer3.draft!!.direction)
        assertEquals(5000L, incomingTransfer3.draft!!.amountCents)

        val expenseWithCounterpartyReceived = NotificationCaptureParser.parse(
            snap(title = "银行短信", text = "付款成功 ¥88.00，对方已收款"),
            policy
        )
        assertEquals("EXPENSE", expenseWithCounterpartyReceived.draft!!.direction)
        assertEquals(8800L, expenseWithCounterpartyReceived.draft!!.amountCents)
    }

    @Test
    fun duplicateNotificationIsRejectedByDedupKey() {
        val first = NotificationCaptureParser.parse(snap(), policy)
        assertNotNull(first.draft)
        val second = NotificationCaptureParser.parse(
            snap(key = "0|com.example.pay|2|other|0"),
            policy,
            existingDedupKeys = setOf(first.draft!!.dedupKey)
        )
        assertEquals(NotificationFilterReason.DUPLICATE, second.filterReason)
        assertNull(second.draft)

        // 同一订单号跨时间窗口也按订单号去重
        val order1 = NotificationCaptureParser.parse(
            snap(text = "向老王面馆付款25.50元，订单号：ORD-1", postedAt = 1000L),
            policy
        ).draft!!
        val order2 = NotificationCaptureParser.parse(
            snap(text = "向老王面馆付款25.50元，订单号：ORD-1", postedAt = 9_000_000L),
            policy
        ).draft!!
        assertEquals(order1.dedupKey, order2.dedupKey)
    }

    @Test
    fun largeNotificationFloodStillFiltersDeterministically() {
        val noisy = (0 until 1500).map { idx ->
            when (idx % 5) {
                0 -> snap(title = "银行", text = "验证码 ${100000 + idx}，支付 ¥12.00")
                1 -> snap(title = "银行", text = "支付失败 ¥12.00")
                2 -> snap(title = "活动", text = "消费满100减20")
                3 -> snap(title = "", text = "")
                else -> snap(title = "瑞幸咖啡", text = "您已支付 ¥18.50", postedAt = 1_700_000_000_000L + idx)
            }
        }
        var accepted = 0
        val seenKeys = mutableSetOf<String>()
        noisy.forEach { snapshot ->
            val result = NotificationCaptureParser.parse(snapshot, policy, existingDedupKeys = seenKeys)
            if (result.accepted) {
                accepted++
                seenKeys.add(result.draft!!.dedupKey)
            }
            if (idxCondition(snapshot)) {
                assertFalse(result.accepted)
            }
        }
        // 第 4 类在同一 10 分钟窗口内内容一致，只有第一条通过；按 postedAt 不同桶可能多条。
        assertTrue(accepted in 1..3)
    }

    private fun idxCondition(snapshot: NotificationSnapshot): Boolean =
        snapshot.title == "银行" && snapshot.text.contains("验证码") ||
            snapshot.title == "银行" && snapshot.text.contains("失败") ||
            snapshot.title == "活动" || snapshot.title.isEmpty()

    @Test
    fun crossBucketRedeliveryWithinTenMinutes_isDeduplicated_andLaterOrDifferentPaymentsAreAccepted() {
        // 10:09:59 vs 10:10:01（跨 10 分钟固定时间桶边界，间隔仅 2 秒）
        val boundary = 1_766_000_400_000L // 恰好是 600_000 的整数倍
        assertEquals(0L, boundary % NotificationCaptureParser.DEDUP_BUCKET_MILLIS)
        val atBefore = boundary - 1_000L
        val atAfter = boundary + 1_000L

        val first = NotificationCaptureParser.parse(
            snap(title = "微信支付", text = "向小店付款 1.00元", postedAt = atBefore, key = "k1"),
            policy
        )
        val firstDraft = requireNotNull(first.draft)
        val existingKeys = setOf(firstDraft.dedupKey)
        val recent = listOf(NotificationDedupRecord(firstDraft.dedupKey, firstDraft.occurredAtMillis))

        // 跨桶 2 秒后重投：滑动窗口去重命中
        val redelivered = NotificationCaptureParser.parse(
            snap(title = "微信支付", text = "向小店付款 1.00元", postedAt = atAfter, key = "k2"),
            policy,
            existingDedupKeys = existingKeys,
            recentRecords = recent
        )
        assertEquals(NotificationFilterReason.DUPLICATE, redelivered.filterReason)
        assertNull(redelivered.draft)

        // 乱序重投（先到 10:10:01 再到 10:09:59）：同样去重
        val laterFirst = NotificationCaptureParser.parse(
            snap(title = "微信支付", text = "向小店付款 2.00元", postedAt = atAfter, key = "k3"),
            policy
        ).draft!!
        val outOfOrder = NotificationCaptureParser.parse(
            snap(title = "微信支付", text = "向小店付款 2.00元", postedAt = atBefore, key = "k4"),
            policy,
            existingDedupKeys = setOf(laterFirst.dedupKey),
            recentRecords = listOf(NotificationDedupRecord(laterFirst.dedupKey, laterFirst.occurredAtMillis))
        )
        assertEquals(NotificationFilterReason.DUPLICATE, outOfOrder.filterReason)

        // 跨桶且不同商户/内容：不误合并
        val differentMerchant = NotificationCaptureParser.parse(
            snap(title = "微信支付", text = "向瑞幸咖啡付款 1.00元", postedAt = atAfter, key = "k5"),
            policy,
            existingDedupKeys = existingKeys,
            recentRecords = recent
        )
        assertNotNull(differentMerchant.draft)

        // 超过 10 分钟窗口的相同内容：视为新交易，不误合并
        val afterWindow = NotificationCaptureParser.parse(
            snap(
                title = "微信支付",
                text = "向小店付款 1.00元",
                postedAt = atBefore + NotificationCaptureParser.DEDUP_BUCKET_MILLIS + 4_000L,
                key = "k6"
            ),
            policy,
            existingDedupKeys = existingKeys,
            recentRecords = recent
        )
        assertNotNull(afterWindow.draft)
    }
}

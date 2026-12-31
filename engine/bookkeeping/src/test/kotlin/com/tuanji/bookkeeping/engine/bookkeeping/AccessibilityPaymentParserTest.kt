package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityPaymentParserTest {
    @Test fun partiallyRenderedAmountsCannotBookTheSubtotal() {
        for (lines in listOf(
            listOf("支付成功", "订单金额 ￥30.00"),
            listOf("支付成功", "商品金额", "￥", "30.00", "支付金额"),
            listOf("支付成功", "交易金额 ￥30", "实付金额", "￥"),
            listOf("支付成功", "实付金额 ￥18."),
            listOf("支付", "实付金额 ￥18.50")
        )) assertNull(lines.toString(), parse(texts = lines).draft)
        assertEquals(1850L, parse(texts = listOf("支付成功", "订单金额 ￥30", "￥18.50")).draft?.amountCents)
    }

    @Test fun ordinaryShopIsNotPersonalAndTransferMarkersMatchTheParser() {
        val shop = parse(texts = listOf("回首页", "支付成功", "￥1.00", "商户名称 青禾", "交易方式", "完成")).draft!!
        assertEquals("青禾", shop.merchant)
        assertNull(shop.platformHint)
        for (status in listOf("已转账", "转出成功", "转入成功", "转账受理成功")) {
            for (wallet in listOf("com.tencent.mm", "com.eg.android.AlipayGphone")) {
                val result = parse(wallet, listOf(status, "￥1.00", "收款人 王五"))
                assertEquals(status, "微信/支付宝直转", result.draft?.platformHint)
                assertNull(parse(wallet, listOf(status, "￥1.00")).draft)
            }
        }
    }

    @Test fun walletRequiresSpecificChannelEvidence() {
        fun platform(text: String) = parse(texts = listOf("扫码支付成功", "¥1.20", "收款方 小店", text)).draft!!.platformHint
        assertNull(platform("完成"))
        assertNull(platform("付款方式 银行卡"))
        assertNull(platform("淘宝订单 京东订单"))
        assertEquals("淘宝/天猫", platform("天猫订单"))
        val sparse = parse(texts = listOf("支付成功", "¥1.20", "天猫订单", "完成")).draft!!
        assertEquals("淘宝/天猫", sparse.platformHint)
        assertTrue(sparse.merchant.isBlank())
        assertTrue("merchant" in sparse.lowConfidenceFields)
        assertEquals("线下门店", platform("到店付"))
        assertEquals("淘宝/天猫", ChannelMatcher.capturePlatform("com.taobao.taobao", "付款成功"))
        assertEquals("淘宝/天猫", ChannelMatcher.capturePlatform("com.tmall.wireless", "付款成功"))
        assertEquals("美团", ChannelMatcher.capturePlatform("com.sankuai.meituan.takeoutnew", "付款成功"))
        assertEquals("云闪付", ChannelMatcher.capturePlatform("com.unionpay", "转账成功"))
        val transfer = parse("com.tencent.mm", listOf("转账成功", "￥1.00", "收款人 王五")).draft!!
        assertEquals("微信/支付宝直转", transfer.platformHint)
        assertEquals("微信直转", ChannelMatcher.captureScene(transfer.packageName, transfer.platformHint))
    }

    @Test fun alipayResultWithRefundActionUsesSplitActualAmount() {
        assertEquals(1850L, parse(texts = listOf("支付成功", "¥18.50", "申请退款", "完成"),
            actions = setOf("申请退款")).draft?.amountCents)
        for (action in listOf("退款", "申请退款")) {
            val result = parse(texts = listOf("支付", "成功", "订单金额 ￥30", "支付金额", "￥", "18.50", action),
                actions = setOf(action))
            assertEquals(action, 1850L, result.draft?.amountCents)
            assertEquals("EXPENSE", result.draft?.direction)
            assertEquals(1850L, parse(texts = listOf("付款成功\n实付 18.50元", action),
                actions = setOf(action)).draft?.amountCents)
        }
    }

    @Test fun refundStatusesAndConfirmationsStillVetoPayment() {
        for (status in listOf("退款成功", "已申请退款", "退款中", "部分退款", "退款金额 ¥3", "已退回",
            "退款\n成功", "已\n退款", "退款\n处理中", "退\n款成功", "交易\n关闭", "付款失败",
            "确认付款", "支付密码", "支付中", "待支付", "确认支付", "已取消", "退款\n¥3", "退款", "申请退款")) {
            val lines = listOf("支付成功", "实付 ¥18.50") + status.lines()
            assertNull(status, parse(texts = lines).draft)
        }
    }

    @Test fun clickableRefundStatusStillBlocksWhenSplitAcrossNodes() {
        for (status in listOf("退款\n成功", "退款\n完成", "部分\n退款", "退款\n金额", "退款\n¥3", "已\n退款", "退款\n处理中")) {
            assertNull(status, parse(texts = listOf("支付成功", "¥18.50") + status.lines(),
                actions = setOf("退款")).draft)
        }
    }

    @Test fun refundEntryOnDetailOrWeakSuccessIsNotARealtimePayment() {
        for (header in listOf("账单详情", "交易记录", "订单详情", "交易详情")) {
            val page = AccessibilityPageSnapshot("com.eg.android.AlipayGphone",
                visibleTexts = listOf(header, "支付成功", "-18.50", "申请退款"), capturedAtMillis = 1L,
                actionLabels = setOf("申请退款"))
            assertNull(header, AccessibilityPaymentParser.parse(page, policy.copy(allowDetailPage = true)).draft)
        }
        for (status in listOf("已付款", "交易成功", "确认付款", "支付成功后可领取")) {
            assertNull(status, parse(texts = listOf(status, "¥18.50", "退款"), actions = setOf("退款")).draft)
        }
    }

    @Test fun merchantReceiptDoesNotReverseExpense() {
        for (who in listOf("商家", "收款方", "商户", "对方")) {
            assertEquals("EXPENSE", parse(texts = listOf("支付成功", "${who}已收款", "¥100")).draft?.direction)
        }
    }

    @Test fun actualPaidWinsAcrossRowsAndLabels() {
        for (label in listOf("实际支付金额", "实际付款金额", "实际扣款金额", "实付金额")) {
            assertEquals(8000L, parse(texts = listOf("支付成功", "付款金额 ¥90", "$label ¥80")).draft?.amountCents)
            assertEquals(8000L, parse(texts = listOf("支付成功", "付款金额 ¥90", label, "¥80")).draft?.amountCents)
        }
    }

    @Test fun negativeStatusNeverProducesNotificationOrPageDraft() {
        val pkg = "com.tencent.mm"
        val capture = NotificationCapturePolicy(true, setOf(pkg))
        val random = kotlin.random.Random(42)
        repeat(200) {
            val amount = random.nextInt(1, 99999)
            val status = listOf("扣款", "付款", "支付", "交易", "转账", "收款").random(random) +
                listOf("未成功", "不成功", "失败").random(random)
            val message = "$status，金额¥$amount.01"
            val snapshot = NotificationSnapshot(pkg, title = "银行", text = message, postedAtMillis = 1_800_000_000_000)
            assertEquals(message, NotificationFilterReason.FAILURE_OR_CANCEL,
                NotificationCaptureParser.parse(snapshot, capture).filterReason)
            assertNull(message, parse(pkg, listOf("支付成功", message)).draft)
        }
    }
    @Test
    fun amountsBesideBalanceOrDiscountAreNotPayments() {
        for (pkg in listOf("com.tencent.mm", "com.eg.android.AlipayGphone", "com.unionpay")) {
            for (lines in listOf(
                listOf("支付成功，账户余额￥901.00"),
                listOf("支付成功", "可用余额", "￥901.00"),
                listOf("支付成功", "原价", "901.00"),
                listOf("支付成功", "订单号", "12345678"),
                listOf("支付成功", "转账冲正 18元")
            )) assertNull(lines.toString(), parse(pkg, lines).draft)
            assertEquals(1280L, parse(pkg, listOf("支付成功", "余额", "￥901.00", "实付", "￥12.80")).draft?.amountCents)
            assertEquals(1280L, parse(pkg, listOf("支付成功，原价￥30.00，支付￥12.80")).draft?.amountCents)
        }
    }


    private val policy = AccessibilityCapturePolicy(
        enabled = true,
        allowedPackages = setOf("com.eg.android.AlipayGphone", "com.tencent.mm", "com.unionpay")
    )

    private fun parse(
        pkg: String = "com.eg.android.AlipayGphone",
        texts: List<String>,
        at: Long = 1_800_000_000_000L,
        label: String = "支付宝",
        salt: String? = null,
        actions: Set<String> = emptySet()
    ) = AccessibilityPaymentParser.parse(
        snapshot = AccessibilityPageSnapshot(
            packageName = pkg,
            appLabel = label,
            visibleTexts = texts,
            capturedAtMillis = at,
            actionLabels = actions
        ),
        policy = policy,
        nowMillis = at,
        dedupSalt = salt
    )

    @Test
    fun alipaySuccess_extractsAmountMerchantOrderRefAndExpense() {
        val result = parse(
            texts = listOf(
                "支付成功",
                "¥28.50",
                "收款方 瑞幸咖啡",
                "付款方式 余额宝",
                "订单号 2026122022001456789",
                "完成"
            )
        )
        val draft = result.draft!!
        assertEquals(2850L, draft.amountCents)
        assertEquals("EXPENSE", draft.direction)
        assertEquals("瑞幸咖啡", draft.merchant)
        assertEquals("2026122022001456789", draft.orderRef)
        assertEquals("支付宝", draft.appLabel)
        assertEquals("com.eg.android.AlipayGphone", draft.packageName)
        assertTrue(draft.draftId.startsWith("a11y_"))
        assertTrue(draft.dedupKey.isNotBlank())
    }

    @Test
    fun wechatSuccess_handlesLabelWithColonAndYuanText() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "支付成功",
                "实付：18.5元",
                "商户：星巴克",
                "优惠 3.5元",
                "交易单号 42000012345678901234",
                "完成"
            )
        )
        val draft = result.draft!!
        assertEquals(1850L, draft.amountCents)
        assertEquals("星巴克", draft.merchant)
        assertEquals("EXPENSE", draft.direction)
        assertEquals("42000012345678901234", draft.orderRef)
    }

    @Test
    fun incomeCollectionPage_isIncome() {
        val result = parse(
            texts = listOf(
                "收款成功",
                "¥88.00",
                "到账账户 零钱",
                "付款方 张三"
            )
        )
        val draft = result.draft!!
        assertEquals(8800L, draft.amountCents)
        assertEquals("INCOME", draft.direction)
        assertEquals("张三", draft.merchant)
    }

    @Test
    fun nonSuccessOrFailureOrRefundOrConfirmPages_areFiltered() {
        assertEquals(
            AccessibilityPaymentFilterReason.FAILURE_OR_PENDING,
            parse(texts = listOf("订单详情", "¥19.90", "确认付款")).filterReason
        )
        assertEquals(
            AccessibilityPaymentFilterReason.FAILURE_OR_PENDING,
            parse(texts = listOf("支付失败", "¥19.90", "请重试")).filterReason
        )
        assertEquals(
            AccessibilityPaymentFilterReason.REFUND_OR_CANCEL,
            parse(texts = listOf("退款成功", "¥19.90", "原路退回")).filterReason
        )
        assertEquals(
            AccessibilityPaymentFilterReason.NO_AMOUNT,
            parse(texts = listOf("支付成功", "商家 瑞幸咖啡", "完成")).filterReason
        )
    }

    @Test
    fun detailBillPageWithTransactionSuccess_isNotTreatedAsRealTimePayment() {
        val result = parse(
            texts = listOf(
                "账单详情",
                "交易成功",
                "瑞幸咖啡",
                "-¥28.50",
                "交易单号 2026122022001456789"
            )
        )
        assertNull(result.draft)
        assertEquals(AccessibilityPaymentFilterReason.NON_PAYMENT_PAGE, result.filterReason)
    }

    @Test
    fun promoAndBalanceAmounts_doNotOverrideActualPaidAmount() {
        val result = parse(
            texts = listOf(
                "支付成功",
                "原价 ¥120.00",
                "优惠 ¥30.00",
                "实付 ¥90.00",
                "消费金额",
                "海底捞火锅"
            )
        )
        val draft = result.draft!!
        assertEquals(9000L, draft.amountCents)
        assertEquals("海底捞火锅", draft.merchant)
    }

    @Test
    fun dedup_sameOrderStableAcrossPages_andSamePageWithinBucketStable() {
        val a = parse(
            texts = listOf("支付成功", "¥28.50", "收款方 瑞幸咖啡", "订单号 ORD-ABCDEF123", "完成"),
            at = 1000L
        ).draft!!
        val b = parse(
            texts = listOf("支付成功", "¥28.50", "收款方 瑞幸咖啡", "订单号 ORD-ABCDEF123", "完成"),
            at = 999_000L
        ).draft!!
        assertEquals(a.draftId, b.draftId)

        val c = parse(
            texts = listOf("支付成功", "¥28.50", "收款方 全家便利店"),
            at = 10_000L
        ).draft!!
        val d = parse(
            texts = listOf("支付成功", "¥28.50", "收款方 全家便利店"),
            at = 100_000L
        ).draft!!
        assertEquals(c.draftId, d.draftId)

        val nextBucket = parse(
            texts = listOf("支付成功", "¥28.50", "收款方 全家便利店"),
            at = 130_000L
        ).draft!!
        assertFalse(c.draftId == nextBucket.draftId)
    }

    @Test
    fun actualPaidLabelWinsOverOrderAmountLabel() {
        val result = parse(
            texts = listOf(
                "支付成功",
                "订单金额 ¥100.00",
                "商品金额 ¥100.00",
                "优惠 ¥20.00",
                "实付金额 ¥80.00",
                "收款方 海底捞火锅"
            )
        )
        val draft = result.draft!!
        assertEquals(8000L, draft.amountCents)
        assertEquals("EXPENSE", draft.direction)
    }

    @Test
    fun paymentMethodWordsDoNotTurnNormalPaymentIntoExcluded() {
        val card = parse(
            texts = listOf("支付成功", "¥66.00", "已付款", "付款方式 花呗", "收款方 美团")
        )
        assertEquals("EXPENSE", card.draft!!.direction)
        val balance = parse(
            texts = listOf("交易成功", "¥28.50", "付款方式 余额宝", "收款方 瑞幸咖啡")
        )
        assertEquals("EXPENSE", balance.draft!!.direction)
        val repay = parse(
            texts = listOf("还款成功", "¥1,200.00", "信用卡还款", "招商银行")
        )
        assertEquals("EXCLUDED", repay.draft!!.direction)
    }

    @Test
    fun disabledOrNotAllowedPackage_isRejected() {
        val disabled = AccessibilityPaymentParser.parse(
            snapshot = AccessibilityPageSnapshot("com.tencent.mm", "微信", listOf("支付成功", "¥1.00"), 1L),
            policy = AccessibilityCapturePolicy(enabled = false, allowedPackages = setOf("com.tencent.mm"))
        )
        assertEquals(AccessibilityPaymentFilterReason.NOT_ENABLED, disabled.filterReason)

        val other = parse(pkg = "com.other.app", texts = listOf("支付成功", "¥1.00"))
        assertEquals(AccessibilityPaymentFilterReason.PACKAGE_NOT_ALLOWED, other.filterReason)
    }

    @Test
    fun wechatTransferToPersonSuccess_isExpenseWithObjectNameAndAmount() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "转账成功",
                "转账给 张三",
                "转账金额 ¥1.00",
                "完成"
            )
        )
        val draft = result.draft!!
        assertEquals("EXPENSE", draft.direction)
        assertEquals(100L, draft.amountCents)
        assertEquals("张三", draft.merchant)
        assertNull(draft.transferFromHint)
        assertNull(draft.transferToHint)
    }

    @Test
    fun wechatTransferObjectWithoutSpace_isStillExpense() {
        val draft = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf("转账成功", "转账给张三", "转账金额：¥2.00", "完成")
        ).draft!!
        assertEquals("EXPENSE", draft.direction)
        assertEquals("张三", draft.merchant)
        assertEquals(200L, draft.amountCents)
    }

    @Test
    fun cloudQuickPassSelfTransferBetweenOwnCards_isExcludedWithBothHints() {
        val result = parse(
            pkg = "com.unionpay",
            label = "云闪付",
            texts = listOf(
                "转账成功",
                "转出账户 招商银行储蓄卡(1234)",
                "转入账户 工商银行储蓄卡(5678)",
                "转账金额 ¥1.00",
                "完成"
            )
        )
        val draft = result.draft!!
        assertEquals("EXCLUDED", draft.direction)
        assertEquals(100L, draft.amountCents)
        assertEquals("招商银行储蓄卡(1234)", draft.transferFromHint)
        assertEquals("工商银行储蓄卡(5678)", draft.transferToHint)

        val cardLabels = parse(
            pkg = "com.unionpay",
            label = "云闪付",
            texts = listOf(
                "转账成功",
                "银行卡互转",
                "付款卡 招商银行储蓄卡(1234)",
                "收款卡 工商银行储蓄卡(5678)",
                "¥1.00"
            )
        ).draft!!
        assertEquals("EXCLUDED", cardLabels.direction)
        assertEquals("招商银行储蓄卡(1234)", cardLabels.transferFromHint)
        assertEquals("工商银行储蓄卡(5678)", cardLabels.transferToHint)
    }

    @Test
    fun confirmationWithResidualSuccessText_isRejected() {
        val result = parse(
            texts = listOf(
                "支付成功",
                "¥28.50",
                "收款方 瑞幸咖啡",
                "确认付款"
            )
        )
        assertEquals(AccessibilityPaymentFilterReason.FAILURE_OR_PENDING, result.filterReason)
    }

    @Test
    fun confirmPageWithoutSuccessMarker_isStillRejected() {
        assertEquals(
            AccessibilityPaymentFilterReason.FAILURE_OR_PENDING,
            parse(texts = listOf("确认付款", "¥19.90", "立即支付")).filterReason
        )
        assertEquals(
            AccessibilityPaymentFilterReason.FAILURE_OR_PENDING,
            parse(texts = listOf("支付中", "¥19.90")).filterReason
        )
    }

    @Test
    fun oldBillDetailWithStrongSuccessMarker_isStillRejected() {
        // 旧账单详情页可能同时带“转账成功/支付成功”与详情字段，不能重新自动入账。
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "账单详情",
                "交易记录",
                "转账成功",
                "转账给 张三",
                "转账金额 ¥1.00"
            )
        )
        assertNull(result.draft)
        assertEquals(AccessibilityPaymentFilterReason.NON_PAYMENT_PAGE, result.filterReason)
    }

    @Test
    fun payerPageWithCounterpartyReceivedText_isStillExpense() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "转账成功",
                "转账给 张三",
                "对方已收款",
                "转账金额 ¥1.00"
            )
        )
        val draft = result.draft!!
        assertEquals("EXPENSE", draft.direction)
        assertEquals(100L, draft.amountCents)
        assertEquals("张三", draft.merchant)
    }

    @Test
    fun genericPayeeAndPayerAccounts_withPersonName_isExpenseNotExcluded() {
        val result = parse(
            pkg = "com.unionpay",
            label = "云闪付",
            texts = listOf(
                "转账成功",
                "付款账户 招商银行储蓄卡(1234)",
                "收款账户 工商银行储蓄卡(5678)",
                "收款人 张三",
                "转账金额 ¥1.00"
            )
        )
        val draft = result.draft!!
        assertEquals("EXPENSE", draft.direction)
        assertEquals("张三", draft.merchant)
        assertEquals(100L, draft.amountCents)
    }

    @Test
    fun genericAccountLabelsWithoutPersonNeedConfirmation() {
        val result = parse(
            pkg = "com.unionpay",
            label = "云闪付",
            texts = listOf(
                "转账成功",
                "付款账户 招商银行储蓄卡(1234)",
                "收款账户 工商银行储蓄卡(5678)",
                "转账金额 ¥1.00"
            )
        )
        assertNull(result.draft)
        assertEquals(AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION, result.filterReason)
    }

    @Test
    fun transferDetailPage_isRejectedEvenWithTransferOrderNo() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "转账详情",
                "转账成功",
                "转账给 张三",
                "转账单号 420000999988887777",
                "转账金额 ¥3.00"
            )
        )
        assertNull(result.draft)
        assertEquals(AccessibilityPaymentFilterReason.NON_PAYMENT_PAGE, result.filterReason)
    }

    @Test
    fun transferSuccessPageWithTransferOrderNo_extractsOrderRef() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "转账成功",
                "转账给 张三",
                "转账单号 420000999988887777",
                "转账金额 ¥3.00"
            )
        )
        val draft = result.draft!!
        assertEquals("420000999988887777", draft.orderRef)
    }

    @Test
    fun splitCounterpartyReceivedText_doesNotFlipPayerTransferToIncome() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "转账成功",
                "转账给 张三",
                "对方",
                "已收款",
                "转账金额 ¥1.00"
            )
        )
        val draft = result.draft!!
        assertEquals("EXPENSE", draft.direction)
        assertEquals("张三", draft.merchant)
    }

    @Test
    fun transferToOtherPersonWithTransferOutLabels_isExpenseNotExcluded() {
        val result = parse(
            pkg = "com.unionpay",
            label = "云闪付",
            texts = listOf(
                "转账成功",
                "转出账户 招商银行储蓄卡(1234)",
                "转入账户 工商银行储蓄卡(5678)",
                "收款人 张三",
                "转账金额 ¥1.00"
            )
        )
        val draft = result.draft!!
        assertEquals("EXPENSE", draft.direction)
        assertEquals("张三", draft.merchant)
    }

    @Test
    fun transferAmountVsActualPaid_usesActualPaidLabel() {
        val draft = parse(
            texts = listOf(
                "支付成功",
                "交易金额 ¥100.00",
                "实付 ¥80.00",
                "收款方 海底捞火锅"
            )
        ).draft!!
        assertEquals(8000L, draft.amountCents)
    }

    @Test
    fun sameSalt_distinctNamedRecipientsAreDifferentPayments() {
        val base = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf("转账成功", "转账金额 ¥1.00"),
            at = 10_000L
        )
        assertEquals(AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION, base.filterReason)
        val a = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf("转账成功", "转账给 张三", "转账金额 ¥1.00"),
            at = 10_000L,
            salt = "visit-same"
        ).draft!!
        val b = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf("转账成功", "转账给 李四", "转账金额 ¥1.00"),
            at = 20_000L,
            salt = "visit-same"
        ).draft!!
        assertTrue(a.draftId != b.draftId)
    }

    @Test
    fun transferSuccessWithoutObjectOrAccounts_needsConfirmation() {
        val result = parse(texts = listOf("转账成功", "¥1.00"))
        assertNull(result.draft)
        assertEquals(AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION, result.filterReason)

        val oneSided = parse(
            texts = listOf("转账成功", "转出账户 招商银行储蓄卡(1234)", "转账金额 ¥1.00")
        )
        assertNull(oneSided.draft)
        assertEquals(AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION, oneSided.filterReason)
    }

    @Test
    fun dedupSalt_distinguishesTwoTransfersWithinSameBucket_andKeepsSameSaltStable() {
        val texts = listOf("转账成功", "转账给 张三", "转账金额 ¥1.00", "完成")
        val a = parse(pkg = "com.tencent.mm", label = "微信", texts = texts, at = 10_000L, salt = "visit-1").draft!!
        val b = parse(pkg = "com.tencent.mm", label = "微信", texts = texts, at = 20_000L, salt = "visit-2").draft!!
        val aAgain = parse(pkg = "com.tencent.mm", label = "微信", texts = texts, at = 90_000L, salt = "visit-1").draft!!
        assertFalse(a.draftId == b.draftId)
        assertEquals(a.draftId, aAgain.draftId)
    }

    @Test
    fun dedupSalt_isIgnoredWhenOrderRefPresent() {
        val texts = listOf(
            "转账成功",
            "转账给 张三",
            "转账金额 ¥1.00",
            "订单号 ORD-SALT-123456",
            "完成"
        )
        val a = parse(pkg = "com.tencent.mm", label = "微信", texts = texts, at = 10_000L, salt = "visit-1").draft!!
        val b = parse(pkg = "com.tencent.mm", label = "微信", texts = texts, at = 999_000L, salt = "visit-2").draft!!
        assertEquals(a.draftId, b.draftId)
    }

    @Test
    fun arrivalPageWithPayeeNameField_staysIncome() {
        val result = parse(
            texts = listOf(
                "交易成功",
                "到账",
                "收款人姓名 李四",
                "¥66.00",
                "付款方 张三"
            )
        )
        val draft = result.draft!!
        assertEquals("INCOME", draft.direction)
        assertEquals(6600L, draft.amountCents)
    }

    @Test
    fun transferAmountLabelWinsOverBalanceAndOtherDistractors() {
        val draft = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "转账成功",
                "转账给 张三",
                "余额 ¥999.00",
                "可用额度 ¥888.00",
                "转账金额 ¥1.00",
                "完成"
            )
        ).draft!!
        assertEquals(100L, draft.amountCents)
    }

    @Test
    fun orderlessCrossProcessReplay_reusesSaltAndDeduplicates_whileNewPaymentGetsFreshDraftId() {
        val texts = listOf("转账成功", "转账给 张三", "转账金额 ¥1.00", "完成")
        val pageKey = "com.tencent.mm\n" + texts.joinToString("\n")
        val t1 = 1_800_000_000_000L

        // 进程 1 首次入账并持久化页面哈希与 visitSalt
        val firstDecision = OrderlessReplayPolicy.resolve(
            persisted = null,
            currentPageKey = pageKey,
            nowMillis = t1
        ) { "visit_proc1_1" }
        assertFalse(firstDecision.isCrossProcessReplay)
        val firstDraft = parse(pkg = "com.tencent.mm", label = "微信", texts = texts, at = t1, salt = firstDecision.visitSalt).draft!!
        val persisted = OrderlessReplayState(pageKey, firstDecision.visitSalt, t1)

        // 进程被杀后进程 2 重启并在 30 秒内重现同一无订单号页面：复用 salt -> draftId 一致，不重复记账
        val replayDecision = OrderlessReplayPolicy.resolve(
            persisted = persisted,
            currentPageKey = pageKey,
            nowMillis = t1 + 30_000L
        ) { "visit_proc2_1" }
        assertTrue(replayDecision.isCrossProcessReplay)
        assertEquals(firstDecision.visitSalt, replayDecision.visitSalt)
        val replayedDraft = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = texts,
            at = t1 + 30_000L,
            salt = replayDecision.visitSalt
        ).draft!!
        assertEquals(firstDraft.draftId, replayedDraft.draftId)

        // 实际发生另一笔同额支付（页面时间或文本变化 -> pageKey 改变）：签发新 salt -> 不误合并
        val secondTexts = listOf("转账成功", "转账给 张三", "转账金额 ¥1.00", "10:12", "完成")
        val secondPageKey = "com.tencent.mm\n" + secondTexts.joinToString("\n")
        val newPaymentDecision = OrderlessReplayPolicy.resolve(
            persisted = persisted,
            currentPageKey = secondPageKey,
            nowMillis = t1 + 45_000L
        ) { "visit_proc2_2" }
        assertFalse(newPaymentDecision.isCrossProcessReplay)
        val newPaymentDraft = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = secondTexts,
            at = t1 + 45_000L,
            salt = newPaymentDecision.visitSalt
        ).draft!!
        assertFalse(firstDraft.draftId == newPaymentDraft.draftId)

        // 超过 TTL（5 分钟）后的同页新支付：签发新 salt -> 不误合并
        val afterTtlDecision = OrderlessReplayPolicy.resolve(
            persisted = persisted,
            currentPageKey = pageKey,
            nowMillis = t1 + OrderlessReplayPolicy.DEFAULT_TTL_MILLIS + 1_000L
        ) { "visit_proc2_3" }
        assertFalse(afterTtlDecision.isCrossProcessReplay)
        val afterTtlDraft = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = texts,
            at = t1 + OrderlessReplayPolicy.DEFAULT_TTL_MILLIS + 1_000L,
            salt = afterTtlDecision.visitSalt
        ).draft!!
        assertFalse(firstDraft.draftId == afterTtlDraft.draftId)
    }

    @Test
    fun sameOrderAccessibilityAndNotification_reconcileAsExactDuplicateInBothOrders() {
        val t0 = 1_800_000_000_000L
        val a11y = parse(
            pkg = "com.eg.android.AlipayGphone",
            label = "支付宝",
            texts = listOf("支付成功", "¥18.50", "收款方 瑞幸咖啡", "订单号 QH20261225001", "完成"),
            at = t0
        ).draft!!
        val notif = NotificationCaptureParser.parse(
            snapshot = NotificationSnapshot(
                packageName = "com.eg.android.AlipayGphone",
                appLabel = "支付宝",
                title = "支付宝",
                text = "向瑞幸咖啡付款18.50元，订单号：QH20261225001",
                postedAtMillis = t0 + 300_000L // 即使通知延迟 5 分钟仍按订单号匹配
            ),
            policy = NotificationCapturePolicy(true, setOf("com.eg.android.AlipayGphone"))
        ).draft!!

        val a11yNote = CrossSourceReconciler.appendOrderRefToNote("无障碍自动记账 · 支付宝", a11y.orderRef)
        assertEquals("QH20261225001", CrossSourceReconciler.extractOrderRef(a11yNote))
        assertEquals(a11yNote, CrossSourceReconciler.appendOrderRefToNote(a11yNote, a11y.orderRef))

        val a11yConfirmed = ReconciliationEntry(
            key = "tx:101",
            source = com.tuanji.bookkeeping.core.model.DraftSource.ACCESSIBILITY,
            sourceRef = CrossSourceReconciler.extractOrderRef(a11yNote),
            occurredAtMillis = a11y.occurredAtMillis,
            amountCents = a11y.amountCents,
            direction = a11y.direction,
            merchant = a11y.merchant,
            confirmed = true
        )
        val notifCandidate = ReconciliationEntry(
            key = "review:${notif.draftId}",
            source = com.tuanji.bookkeeping.core.model.DraftSource.NOTIFICATION,
            sourceRef = notif.orderRef,
            occurredAtMillis = notif.occurredAtMillis,
            amountCents = notif.amountCents,
            direction = notif.direction,
            merchant = notif.merchant,
            confirmed = false
        )
        // 顺序 1：无障碍先入账 -> 通知确认候选命中精确重复
        assertEquals("tx:101", CrossSourceReconciler.findExactDuplicateConfirmed(notifCandidate, listOf(a11yConfirmed))?.key)

        // 顺序 2：通知先确认入账 -> 无障碍后到达命中精确重复
        val notifConfirmed = notifCandidate.copy(key = "tx:202", confirmed = true)
        val a11yCandidate = a11yConfirmed.copy(key = "a11y:${a11y.draftId}", confirmed = false)
        assertEquals("tx:202", CrossSourceReconciler.findExactDuplicateConfirmed(a11yCandidate, listOf(notifConfirmed))?.key)

        // 不同订单号即使同秒同额同商户也不误合并
        val otherOrder = notifCandidate.copy(key = "review:other", sourceRef = "QH20261225002", occurredAtMillis = t0)
        assertNull(CrossSourceReconciler.findExactDuplicateConfirmed(otherOrder, listOf(a11yConfirmed)))
    }

    @Test
    fun wechatRedPacketReceive_extractsSplitAmountIncomeAndSender() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf(
                "张三的红包",
                "恭喜发财，大吉大利",
                "8.88",
                "元",
                "已存入零钱，可直接消费"
            )
        )
        val draft = result.draft!!
        assertEquals(888L, draft.amountCents)
        assertEquals("INCOME", draft.direction)
        assertEquals("张三", draft.merchant)
    }

    @Test
    fun wechatRedPacketSendAndExpiredStates_handledSafely() {
        val sent = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf("发红包成功", "红包金额", "¥50.00", "完成")
        ).draft!!
        assertEquals(5000L, sent.amountCents)
        assertEquals("EXPENSE", sent.direction)

        assertNull(parse(pkg = "com.tencent.mm", texts = listOf("手慢了，红包派完了", "8.88元")).draft)
        assertNull(parse(pkg = "com.tencent.mm", texts = listOf("红包已过期", "¥20.00")).draft)
        assertNull(parse(pkg = "com.tencent.mm", texts = listOf("转账已退还", "¥50.00")).draft)
    }

    @Test
    fun alipayTapPayAndCollectionVariants_areRecognized() {
        val tapPay = parse(
            texts = listOf("碰一下支付成功", "¥", "16.80", "收款方 全家便利店", "完成")
        ).draft!!
        assertEquals(1680L, tapPay.amountCents)
        assertEquals("EXPENSE", tapPay.direction)
        assertEquals("全家便利店", tapPay.merchant)

        val collected = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf("你已收款", "¥120.00", "付款人 李四")
        ).draft!!
        assertEquals(12000L, collected.amountCents)
        assertEquals("INCOME", collected.direction)
        assertEquals("李四", collected.merchant)
    }

    @Test
    fun detailPageBackfill_respectsPolicyFlagExtractsTimeAndDedupsAcrossDays() {
        val detailTexts = listOf(
            "账单详情",
            "瑞幸咖啡",
            "-¥28.50",
            "交易成功",
            "支付时间 2026-12-20 09:15:30",
            "交易单号 420000888877776666"
        )
        // 默认策略仍拦截详情页
        assertNull(parse(texts = detailTexts).draft)

        val detailPolicy = AccessibilityCapturePolicy(
            enabled = true,
            allowedPackages = setOf("com.eg.android.AlipayGphone"),
            allowDetailPage = true
        )
        val day1 = AccessibilityPaymentParser.parse(
            snapshot = AccessibilityPageSnapshot("com.eg.android.AlipayGphone", "支付宝", detailTexts, 1_800_000_000_000L),
            policy = detailPolicy,
            nowMillis = 1_800_000_000_000L
        ).draft!!
        val day2 = AccessibilityPaymentParser.parse(
            snapshot = AccessibilityPageSnapshot("com.eg.android.AlipayGphone", "支付宝", detailTexts, 1_800_900_000_000L),
            policy = detailPolicy,
            nowMillis = 1_800_900_000_000L
        ).draft!!
        assertEquals(2850L, day1.amountCents)
        assertEquals("EXPENSE", day1.direction)
        assertEquals("瑞幸咖啡", day1.merchant)
        assertEquals("420000888877776666", day1.orderRef)
        assertEquals(day1.draftId, day2.draftId)
        assertTrue(day1.occurredAtMillis < 1_800_000_000_000L)

        // 即使开启详情页补录，多笔列表页（全部账单/零钱明细）也必须拒绝
        val listResult = AccessibilityPaymentParser.parse(
            snapshot = AccessibilityPageSnapshot(
                "com.eg.android.AlipayGphone",
                "支付宝",
                listOf("全部账单", "账单详情", "交易成功", "-¥28.50"),
                1_800_000_000_000L
            ),
            policy = detailPolicy
        )
        assertNull(listResult.draft)
        assertEquals(AccessibilityPaymentFilterReason.NON_PAYMENT_PAGE, listResult.filterReason)
    }

    @Test
    fun screenTriggerPolicy_matchesWechatResultPagesAndBlocksSensitiveWindows() {
        val basePolicy = AccessibilityCapturePolicy(
            enabled = true,
            allowedPackages = setOf("com.tencent.mm", "com.eg.android.AlipayGphone"),
            allowDetailPage = false
        )
        assertTrue(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.tencent.mm",
                "com.tencent.mm.plugin.wallet_core.ui.WalletOrderInfoNewUI",
                basePolicy
            ).shouldTrigger
        )
        assertTrue(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.tencent.mm",
                "com.tencent.mm.plugin.remittance.ui.RemittanceDetailUI",
                basePolicy
            ).shouldTrigger
        )
        assertTrue(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.tencent.mm",
                "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyDetailUI",
                basePolicy
            ).shouldTrigger
        )
        assertFalse(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.tencent.mm",
                "com.tencent.mm.ui.MMRecordUI",
                basePolicy
            ).shouldTrigger
        )
        // 敏感输入与普通聊天页严格拒绝
        assertFalse(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.tencent.mm",
                "com.tencent.mm.ui.LauncherUI",
                basePolicy
            ).shouldTrigger
        )
        assertFalse(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.tencent.mm",
                "com.tencent.mm.plugin.wallet_core.ui.WalletPayPwdUI",
                basePolicy
            ).shouldTrigger
        )
        // 详情页类名默认关闭，开启 allowDetailPage 后放行
        assertFalse(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.eg.android.AlipayGphone",
                "com.alipay.mobile.bill.detail.BillDetailActivity",
                basePolicy
            ).shouldTrigger
        )
        assertTrue(
            AccessibilityScreenTriggerPolicy.evaluate(
                "com.eg.android.AlipayGphone",
                "com.alipay.mobile.bill.detail.BillDetailActivity",
                basePolicy.copy(allowDetailPage = true)
            ).shouldTrigger
        )
    }

    @Test
    fun alipayPersonalQrResultPage_skipsNavAndChannelAndExtractsPayee() {
        val draft = parse(
            texts = listOf(
                "回首页",
                "完成",
                "支付成功￥0.01",
                "支付成功",
                "0.01",
                "￥0.01",
                "王五",
                "交易方式",
                "余额宝(转出资金付款)"
            ),
            // 真机另有一处同名非点击描述，不能将「回首页」整体视作按钮。
            actions = setOf("完成")
        ).draft!!
        assertEquals(1L, draft.amountCents)
        assertEquals("EXPENSE", draft.direction)
        assertEquals("王五", draft.merchant)
        assertEquals("微信/支付宝直转", draft.platformHint)

        // 带支付有礼/附近神券/外贸收款广告卡的个人收款码结果页仍准确提取金额与收款方
        val withAds = parse(
            texts = listOf(
                "回首页",
                "完成",
                "支付成功￥0.01",
                "支付成功",
                "0.01",
                "￥0.01",
                "王五",
                "交易方式",
                "余额宝(转出资金付款)",
                "去看看",
                "已领取",
                "支付有礼",
                "0.68元",
                "免费领",
                "外贸B2B收款账户",
                "附近神券",
                "¥ 19.8",
                "团购神券减3元"
            )
        ).draft!!
        assertEquals(1L, withAds.amountCents)
        assertEquals("EXPENSE", withAds.direction)
        assertEquals("王五", withAds.merchant)

        // 无收款方名时也不应把“回首页”“交易方式”“余额宝(转出资金付款)”当商户
        val noPayee = parse(
            texts = listOf("回首页", "支付成功", "￥1.00", "交易方式", "余额宝(转出资金付款)", "完成")
        ).draft!!
        assertEquals(100L, noPayee.amountCents)
        assertEquals("", noPayee.merchant)
    }

    @Test
    fun merchantLabelPrefixCollisions_doNotExtractPartialLabelWords() {
        // “付款方式”不得撞上“付款方”抽出“式”；“商品金额”“商家服务”“商户单号”同理
        val detailPolicy = policy.copy(allowDetailPage = true)
        val detail = AccessibilityPaymentParser.parse(
            snapshot = AccessibilityPageSnapshot(
                packageName = "com.eg.android.AlipayGphone",
                appLabel = "支付宝",
                visibleTexts = listOf(
                    "账单详情",
                    "某测试面馆",
                    "-17.00",
                    "交易成功",
                    "付款方式",
                    "余额宝",
                    "商家服务",
                    "创建时间",
                    "2026-12-26 11:57:00"
                ),
                capturedAtMillis = 1_800_000_000_000L
            ),
            policy = detailPolicy
        ).draft!!
        assertEquals(1700L, detail.amountCents)
        assertEquals("EXPENSE", detail.direction)
        assertEquals("某测试面馆", detail.merchant)

        val withPaymentMethod = parse(
            texts = listOf("支付成功", "¥66.00", "付款方式 花呗", "商品金额 ¥66.00", "商户单号 12345678", "收款方", "美团外卖")
        ).draft!!
        assertEquals("美团外卖", withPaymentMethod.merchant)

        val splitProductFallback = parse(
            texts = listOf("支付成功", "¥12.50", "付款方式", "零钱", "商品说明", "地铁单程票")
        ).draft!!
        assertEquals("地铁单程票", splitProductFallback.merchant)
    }

    @Test
    fun transferSuccessWithCounterpartyReceivedOnly_stillRequiresConfirmation() {
        val result = parse(
            pkg = "com.tencent.mm",
            label = "微信",
            texts = listOf("转账成功", "对方已收款", "¥1.00", "完成")
        )
        assertNull(result.draft)
        assertEquals(AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION, result.filterReason)
    }

    @Test
    fun mergedReceiptStatusIsNotATransferRecipient() {
        for (receivedLine in listOf("对方已收款¥1.00", "对方已收款 1.00元", "对方 已收钱￥1.00")) {
            val result = parse(
                pkg = "com.tencent.mm",
                label = "微信",
                texts = listOf("转账成功", receivedLine, "完成")
            )
            assertNull(receivedLine, result.draft)
            assertEquals(receivedLine, AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION, result.filterReason)
        }
    }

    @Test
    fun counterpartyStatusAndAmountAloneAreNotProofOfPayment() {
        for (status in listOf("对方已收款¥1.00", "对方已收款 1.00元", "对方：已收款¥1.00")) {
            val result = parse(texts = listOf(status))
            assertEquals(status, AccessibilityPaymentFilterReason.TRANSFER_NEEDS_CONFIRMATION, result.filterReason)
            assertNull(status, result.draft)
        }
    }

    @Test
    fun mergedReceiptStatusDoesNotHideActualPayeeOrPersonalCollection() {
        val transfer = parse(texts = listOf("转账成功", "对方已收款¥1.00", "转账给 张三")).draft!!
        assertEquals("EXPENSE", transfer.direction)
        assertEquals("张三", transfer.merchant)
        val payment = parse(texts = listOf("支付成功", "商户已收款¥1.00", "商户名称 春风面馆")).draft!!
        assertEquals("春风面馆", payment.merchant)
        assertEquals("EXPENSE", payment.direction)
        val income = parse(texts = listOf("收款成功", "你已收款¥1.00", "付款方 李四")).draft!!
        assertEquals("INCOME", income.direction)
        assertEquals("李四", income.merchant)
    }

    @Test
    fun wechatResultEventRequiresKnownWindowAndTerminalAmount() {
        val pkg = "com.tencent.mm"
        val allowed = AccessibilityCapturePolicy(true, setOf(pkg))
        fun event(cls: String, lines: List<String>, visible: List<String> = emptyList()) =
            AccessibilityPaymentParser.parse(AccessibilityPageSnapshot(pkg, "微信",
                AccessibilityScreenTriggerPolicy.wechatResultTexts(cls, allowed, visible, lines), 1234567L), allowed).draft
        val pay = listOf("微信支付", "支付成功", "￥", "26.50", "收款方", "街角小店", "支付方式", "零钱", "完成")
        for (window in listOf("WalletPaidOrderUI", "WalletOrderInfoNewUI")) {
            val result = event(window, pay)!!
            assertEquals(2650L, result.amountCents)
            assertEquals("街角小店", result.merchant)
            assertEquals("零钱", result.paymentMethod)
            assertNull(event(window, listOf("支付成功", "完成")))
            assertNull(event(window, listOf("支付成功", "订单号", "123456789")))
            assertNull(event(window, listOf("商品金额 ￥26.50")))
            assertNull(event(window, pay, listOf("支付失败", "￥26.50")))
            for (bad in listOf("退款成功", "待付款", "支付失败", "等待对方收款", "请输入支付密码")) {
                assertNull(event(window, pay + bad))
            }
        }
        for (other in listOf("LauncherUI", "ChattingUI", "ScanQRCodeUI", "WalletPayPwdUI",
            "WalletPaidOrderUIProxy", "FakePaySuccess", "CollectMainUI", "MMRecordUI")) {
            assertNull(event(other, pay))
            assertNull(event(other, emptyList(), pay))
        }
        val transfer = event("RemittanceResultUI", listOf("转账成功", "转账给 张三", "转账金额 ￥8.00"))!!
        assertEquals("微信/支付宝直转", transfer.platformHint)
        assertEquals(800L, transfer.amountCents)
    }

    @Test
    fun explicitPaymentTimeAndMethodFromNotificationShareCaptureFields() {
        val pkg = "com.eg.android.AlipayGphone"
        val result = NotificationCaptureParser.parse(
            NotificationSnapshot(packageName = pkg, title = "支付宝", postedAtMillis = 1_900_000_000_001L,
                text = "向瑞幸咖啡付款18.50元，支付方式：花呗，支付时间 2026-12-28 18:20:31"),
            NotificationCapturePolicy(true, setOf(pkg))
        ).draft!!
        assertEquals("花呗", result.paymentMethod)
        assertEquals(result.paymentTimeMillis, result.occurredAtMillis)
        assertEquals(31L, result.occurredAtMillis / 1000 % 60)
        val accounts = listOf(CatalogAccount(1, "蚂蚁花呗"), CatalogAccount(2, "余额宝"), CatalogAccount(3, "支付宝余额"))
        assertEquals(1L, AccountMatcher.matchCapture("花呗", accounts)?.id)
        assertEquals(2L, AccountMatcher.matchCapture("余额宝(转出资金付款)", accounts)?.id)
        assertNull(AccountMatcher.matchCapture("支付宝", accounts))
        assertNull(AccountMatcher.matchCapture("银行卡", accounts))
        assertNull(AccountMatcher.matchCapture("花呗", accounts + CatalogAccount(4, "家庭花呗")))
    }

    @Test
    fun resultPageTimestampKeepsDedupStableAcrossRevisits() {
        val texts = listOf("支付成功", "￥18.00", "收款方 小店", "支付时间 2026-12-28 18:20:31")
        val first = parse("com.tencent.mm", texts).draft!!
        val second = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot("com.tencent.mm", "微信", texts, 1_900_000_000_000L),
            policy,
            nowMillis = 1_900_000_005_000L,
            dedupSalt = "a-different-visit"
        ).draft!!
        assertEquals(first.draftId, second.draftId)
        assertEquals(first.occurredAtMillis, second.occurredAtMillis)
    }

    @Test
    fun sameAmountWithoutOrderAndTimestampStillUsesVisitSalt() {
        val texts = listOf("支付成功", "￥18.00", "收款方 小店")
        val first = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot("com.tencent.mm", "微信", texts, 1_900_000_000_000L),
            policy,
            nowMillis = 1_900_000_000_000L,
            dedupSalt = "visit-a"
        ).draft!!
        val second = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot("com.tencent.mm", "微信", texts, 1_900_000_000_000L),
            policy,
            nowMillis = 1_900_000_000_000L,
            dedupSalt = "visit-b"
        ).draft!!
        assertTrue(first.draftId != second.draftId)
    }

    @Test
    fun orderRequiresOneValueAndNeverConsumesDates() {
        val pkg = "com.tencent.mm"
        fun order(vararg lines: String) = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot(pkg, "", listOf("支付成功", "¥15.20", *lines), 1234567L),
            AccessibilityCapturePolicy(true, setOf(pkg))
        ).draft!!.orderRef
        assertEquals("ABC-1234", order("订单号：", "ABC-1234"))
        assertEquals("ABC-1234", order("交易单号 ABC-1234"))
        assertNull(order("订单号", "2026-12-28 18:20:31"))
        assertNull(order("订单号", "2026-12-28"))
        assertNull(order("订单号：2026-12-28 18:20"))
        assertNull(order("订单号", "其他字段", "ABC-1234"))
        assertNull(CrossSourceReconciler.extractOrderRef("订单号 2026-12-28 18:20"))
        assertEquals("ABC-1234", order("订单号", "2026-12-28", "交易单号 ABC-1234"))
    }
}

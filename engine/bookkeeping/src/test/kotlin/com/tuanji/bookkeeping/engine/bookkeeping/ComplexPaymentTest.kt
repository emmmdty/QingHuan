package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComplexPaymentTest {

    private fun assertReview(text: String, vararg expectedParts: String) {
        val actual = ComplexPayment.review(text)
        assertNotNull("原句：$text；预期：返回核对引导；实际：null", actual)
        expectedParts.forEach { part ->
            assertTrue(
                "原句：$text；预期：引导包含「$part」；实际：$actual",
                actual!!.contains(part)
            )
        }
    }

    private fun assertReviewNull(text: String) {
        val actual = ComplexPayment.review(text)
        assertNull("原句：$text；预期：null（简单文本或单一实付无需额外核对）；实际：$actual", actual)
    }

    private fun assertPaid(text: String, expectedCents: Long) {
        val actual = ComplexPayment.paidCents(text)
        assertEquals("原句：$text；预期：${expectedCents}分；实际：$actual", expectedCents, actual)
    }

    private data class PaidRejection(val text: String, val reason: String)

    private fun assertAllPaidNull(rows: List<PaidRejection>) {
        rows.forEach { row ->
            val actual = ComplexPayment.paidCents(row.text)
            assertNull("原句：${row.text}；预期：null（${row.reason}）；实际：$actual", actual)
        }
    }

    // ---------- review：复杂场景应返回具体核对引导 ----------

    @Test
    fun review_refundArrivalGuidesOffsetNotIncome() {
        // 原句：退款到账80元。预期：非空，提示找原支出冲减、不计收入。
        assertReview("退款到账80元", "退款", "不计入收入", "冲减", "实际到账金额")
    }

    @Test
    fun review_reimbursementArrivalStillGuidesWhenPaidExists() {
        // 原句：昨天午餐实付35元，今天报销到账35元。预期：非空，报销到账属于冲减，不能因有实付就放行。
        assertReview("昨天午餐实付35元，今天报销到账35元", "报销", "冲减", "原支出", "实付")
    }

    @Test
    fun review_refundAfterDiscountedPaymentCombinesGuidance() {
        // 原句：原价100元，优惠20元，实付80元，后来退款到账10元。预期：非空，同时提示退款冲减和优惠组合。
        assertReview(
            "原价100元，优惠20元，实付80元，后来退款到账10元",
            "退款", "冲减", "折扣优惠组合", "实付 / 实际支付"
        )
    }

    @Test
    fun review_pendingReimbursementGuidesAdvanceFirst() {
        // 原句：出差打车实付120元，公司说之后报销。预期：非空，提示待报销按垫付记往来。
        assertReview("出差打车实付120元，公司说之后报销", "退款/报销", "待报销", "垫付", "不计入收入")
    }

    @Test
    fun review_payForColleagueGuidesReceivable() {
        // 原句：帮同事代付午饭38元。预期：非空，提示代付不是自己的消费，记往来。
        assertReview("帮同事代付午饭38元", "代付", "往来", "实付")
    }

    @Test
    fun review_friendPaidForMeGuidesPayable() {
        // 原句：朋友帮我付了电影票60元。预期：非空，别人替我付应记应付款。
        assertReview("朋友帮我付了电影票60元", "代付", "应付款", "不要重复记支出")
    }

    @Test
    fun review_advanceTripGuidesTracking() {
        // 原句：出差垫付住宿费600元。预期：非空，提示垫付按往来登记、到账只冲减。
        assertReview("出差垫付住宿费600元", "垫付", "往来", "只冲减", "不计入收入")
    }

    @Test
    fun review_behalfAdvanceCombinesBehalfAndAdvance() {
        // 原句：先帮客户垫了样品费150元。预期：非空，同时提示代付和垫付。
        assertReview("先帮客户垫了样品费150元", "代付", "垫付", "往来")
    }

    @Test
    fun review_aaHotpotWithDiscountAndAdvance() {
        // 原句：三人AA吃火锅，原价360元，优惠60元，实付300元，我先垫付。预期：非空，AA/分摊、垫付、优惠组合都要提示。
        assertReview(
            "三人AA吃火锅，原价360元，优惠60元，实付300元，我先垫付",
            "AA/多人分摊", "每人应付", "折扣优惠组合", "垫付", "实付总额"
        )
    }

    @Test
    fun review_fourPeopleDinnerGuidesPerPersonShare() {
        // 原句：部门聚餐4个人花了480元，每人120元。预期：非空，提示确认人数、每人应付和垫付人。
        assertReview("部门聚餐4个人花了480元，每人120元", "AA/多人分摊", "参与人数", "每人应付", "实付总额")
    }

    @Test
    fun review_severalPeopleGroupBuy() {
        // 原句：我们几个人合买水果礼盒花了200元。预期：非空，多人合买按分摊核对。
        assertReview("我们几个人合买水果礼盒花了200元", "AA/多人分摊", "参与人数", "实付总额")
    }

    @Test
    fun review_xiaowangTransferIsSplitSettlement() {
        // 原句：小王转我93元。预期：非空，按AA/代付回款核对，不记为收入。
        assertReview("小王转我93元", "AA/多人分摊", "往来", "不计入收入")
    }

    @Test
    fun review_heTransferredAmountIsSplitSettlement() {
        // 原句：他转了93。预期：非空，提示这是回款/分摊结算而不是新收入。
        assertReview("他转了93", "AA/多人分摊", "实付总额", "不计入收入")
    }

    @Test
    fun review_discountStackWithoutPaidNeedsFinalAmount() {
        // 原句：原价100元，打8折，再用10元优惠券。预期：非空，要求补充优惠后唯一实付。
        assertReview("原价100元，打8折，再用10元优惠券", "折扣优惠组合", "实付 / 实际支付", "优惠券", "原价")
    }

    @Test
    fun review_fullReductionCouponRedPacketCombination() {
        // 原句：满200减30，优惠券再减20，还有红包抵扣10元。预期：非空，逐项核对满减、券和红包。
        assertReview("满200减30，优惠券再减20，还有红包抵扣10元", "折扣优惠组合", "满减", "优惠券", "红包抵扣", "实付 / 实际支付")
    }

    @Test
    fun review_secondItemHalfPriceWithoutClearPaid() {
        // 原句：第二件半价，买一送一，实付金额待定。预期：非空，优惠组合缺金额。
        assertReview("第二件半价，买一送一，实付金额待定", "折扣优惠组合", "实付 / 实际支付")
    }

    @Test
    fun review_afterDiscountWithoutActualMarker() {
        // 原句：优惠后80元。预期：非空，只有优惠后价格但没有明确实付标记。
        assertReview("优惠后80元", "折扣优惠组合", "实付 / 实际支付")
    }

    @Test
    fun review_aaWithExplicitSinglePaidStillGuides() {
        // 原句：午餐原价100元，优惠20元，实付80元，AA每人40元。预期：非空，存在分摊，不适用单一实付放行。
        assertReview("午餐原价100元，优惠20元，实付80元，AA每人40元", "AA/多人分摊", "折扣优惠组合", "每人应付")
    }

    @Test
    fun review_groupOrderFivePeopleStillGuides() {
        // 原句：团购拼单5人，实付400元。预期：非空，多人拼单即使有单一实付也要核对份额。
        assertReview("团购拼单5人，实付400元", "AA/多人分摊", "参与人数", "实付总额")
    }

    @Test
    fun review_behalfBuyForColleagueAndSplit() {
        // 原句：给同事代买咖啡实付130元，3个人分摊。预期：非空，代付/代买和多人分摊都要提示。
        assertReview("给同事代买咖啡实付130元，3个人分摊", "代付", "AA/多人分摊", "每人应付")
    }

    @Test
    fun review_extraPaymentMakesPaidAmountAmbiguous() {
        // 原句：实付80元，另付运费10元。预期：非空，提示存在另一笔付款、整单实付不唯一。
        assertReview("实付80元，另付运费10元", "多笔付款", "无法确定唯一整单实付")
    }

    @Test
    fun review_multiplePaidMarkersNeedSeparation() {
        // 原句：实付80元，实际支付90元。预期：非空，提示多个实付标记需拆笔或只留一个整单实付。
        assertReview("实付80元，实际支付90元", "多笔付款", "拆成每笔", "唯一实付金额")
    }

    // ---------- review：简单文本或单一实付无冲减分摊时应返回 null ----------

    @Test
    fun review_simpleLunchReturnsNull() {
        // 原句：午饭25元。预期：null。
        assertReviewNull("午饭25元")
    }

    @Test
    fun review_simpleTaxiReturnsNull() {
        // 原句：打车35.5元。预期：null。
        assertReviewNull("打车35.5元")
    }

    @Test
    fun review_blankTextReturnsNull() {
        // 原句：（空白）。预期：null。
        assertReviewNull("   ")
    }

    @Test
    fun review_singlePaidReturnsNull() {
        // 原句：实付80元。预期：null。
        assertReviewNull("实付80元")
    }

    @Test
    fun review_singleActualPaidReturnsNull() {
        // 原句：实际支付80.00元。预期：null。
        assertReviewNull("实际支付80.00元")
    }

    @Test
    fun review_discountWithSinglePaidReturnsNull() {
        // 原句：午餐原价28元，优惠9元，实付19元。预期：null，有明确单一实付且无冲减分摊。
        assertReviewNull("午餐原价28元，优惠9元，实付19元")
    }

    @Test
    fun review_discountCombinationWithSinglePaidReturnsNull() {
        // 原句：火锅原价360元，满减60元，优惠券20元，实际支付280元。预期：null。
        assertReviewNull("火锅原价360元，满减60元，优惠券20元，实际支付280元")
    }

    @Test
    fun review_multipleDiscountsWithSinglePaidReturnsNull() {
        // 原句：原价100元，打8折，优惠券减10元，实付70元。预期：null。
        assertReviewNull("原价100元，打8折，优惠券减10元，实付70元")
    }

    @Test
    fun review_salaryArrivalReturnsNull() {
        // 原句：工资到账8000元。预期：null，普通到账不是退款/报销。
        assertReviewNull("工资到账8000元")
    }

    @Test
    fun review_transferToMotherReturnsNull() {
        // 原句：给妈妈转账2000元。预期：null，不是代付/垫付/AA。
        assertReviewNull("给妈妈转账2000元")
    }

    @Test
    fun review_redPacketGiftReturnsNull() {
        // 原句：发红包200元。预期：null，社交红包不是优惠抵扣组合。
        assertReviewNull("发红包200元")
    }

    @Test
    fun review_creditCardRepaymentReturnsNull() {
        // 原句：信用卡还款3000元。预期：null。
        assertReviewNull("信用卡还款3000元")
    }

    @Test
    fun review_aaBatteryReturnsNull() {
        // 原句：AA电池两节5元。预期：null，AA是电池型号不是AA制。
        assertReviewNull("AA电池两节5元")
    }

    @Test
    fun review_fourPersonMealSetReturnsNull() {
        // 原句：4人份家庭套餐实付99元。预期：null，4人份是规格不是多人分摊。
        assertReviewNull("4人份家庭套餐实付99元")
    }

    @Test
    fun review_returnShippingFeeReturnsNull() {
        // 原句：退货运费我付了12元。预期：null，退货运费不是退款到账。
        assertReviewNull("退货运费我付了12元")
    }

    @Test
    fun review_bossTransferReturnsNull() {
        // 原句：老板转我5000元。预期：null，老板转款不按同事AA回款处理。
        assertReviewNull("老板转我5000元")
    }

    @Test
    fun review_specialOfferMilkReturnsNull() {
        // 原句：特价牛奶30元。预期：null，普通特价商品没有优惠组合或分摊。
        assertReviewNull("特价牛奶30元")
    }

    @Test
    fun review_phoneCaseWithSinglePaidReturnsNull() {
        // 原句：买了新手机壳实付19.9元。预期：null。
        assertReviewNull("买了新手机壳实付19.9元")
    }

    // ---------- paidCents：唯一、清晰的实付/实际支付金额 ----------

    @Test
    fun paid_lunchPaid() {
        // 原句：午餐实付28元。预期：2800分。
        assertPaid("午餐实付28元", 2800L)
    }

    @Test
    fun paid_symbolBeforeAmount() {
        // 原句：实际支付￥80.00。预期：8000分。
        assertPaid("实际支付￥80.00", 8000L)
    }

    @Test
    fun paid_afterDiscount() {
        // 原句：原价100元，优惠20元，实付80元。预期：8000分，取实付不取原价或优惠额。
        assertPaid("原价100元，优惠20元，实付80元", 8000L)
    }

    @Test
    fun paid_afterMultiDiscount() {
        // 原句：原价100元，打8折，再用10元优惠券，实付金额：70元。预期：7000分。
        assertPaid("原价100元，打8折，再用10元优惠券，实付金额：70元", 7000L)
    }

    @Test
    fun paid_afterFullReductionAndCoupon() {
        // 原句：火锅原价360，满减60，优惠券20，实际支付了280元。预期：28000分。
        assertPaid("火锅原价360，满减60，优惠券20，实际支付了280元", 28000L)
    }

    @Test
    fun paid_thousandsSeparator() {
        // 原句：实付 1,234.56 元。预期：123456分。
        assertPaid("实付 1,234.56 元", 123456L)
    }

    @Test
    fun paid_rmbPrefixAndOneDecimal() {
        // 原句：实际支付RMB 80.5元。预期：8050分。
        assertPaid("实际支付RMB 80.5元", 8050L)
    }

    @Test
    fun paid_kuaiUnit() {
        // 原句：实付80块。预期：8000分。
        assertPaid("实付80块", 8000L)
    }

    @Test
    fun paid_yuanZhengSuffix() {
        // 原句：实付80元整。预期：8000分。
        assertPaid("实付80元整", 8000L)
    }

    @Test
    fun paid_zeroAfterFullDiscount() {
        // 原句：实付款：¥0.00。预期：0分，零元实付是合法金额。
        assertPaid("实付款：¥0.00", 0L)
    }

    @Test
    fun paid_bracketUnitBeforeColon() {
        // 原句：实付金额（元）：80。预期：8000分。
        assertPaid("实付金额（元）：80", 8000L)
    }

    @Test
    fun paid_finalActualAmountWithRenminbi() {
        // 原句：最终实际支付金额为人民币88.8元。预期：8880分。
        assertPaid("最终实际支付金额为人民币88.8元", 8880L)
    }

    @Test
    fun paid_parentheticalPriceBreakdown() {
        // 原句：实付80元（原价100元，优惠20元）。预期：8000分。
        assertPaid("实付80元（原价100元，优惠20元）", 8000L)
    }

    @Test
    fun paid_perPersonExplicitMarkerStillExtractsLabeledAmount() {
        // 原句：3人AA，每人实付40元。预期：4000分，提取“每人实付”标记的金额，分摊判断交给review。
        assertPaid("3人AA，每人实付40元", 4000L)
    }

    @Test
    fun paid_maxMoneyParserAmount() {
        // 原句：实付99999999999.99元。预期：9999999999999分，等于MoneyParser上限。
        assertPaid("实付99999999999.99元", 9_999_999_999_999L)
    }

    @Test
    fun paid_largeAmountWithMultipleCommaGroups() {
        // 原句：实付1,234,567.89元。预期：123456789分。
        assertPaid("实付1,234,567.89元", 123_456_789L)
    }

    @Test
    fun paid_refundMentionDoesNotChangeExtractedPaidAmount() {
        // 原句：实付80元，退款20元。预期：8000分，只取实付；退款冲减由review/integration处理。
        assertPaid("实付80元，退款20元", 8000L)
    }

    @Test
    fun paid_aaMentionDoesNotChangeExtractedPaidAmount() {
        // 原句：实付80元，AA每人40元。预期：8000分，只取实付；分摊由review/integration处理。
        assertPaid("实付80元，AA每人40元", 8000L)
    }

    // ---------- paidCents：拒绝无标记、多笔、歧义、负数、多位小数和格式异常 ----------

    @Test
    fun paidRejects_missingActualMarker() {
        assertAllPaidNull(
            listOf(
                PaidRejection("午饭25元", "没有实付/实际支付标记"),
                PaidRejection("原价100元，优惠20元", "只有原价和优惠，没有实付标记"),
                PaidRejection("优惠后80元", "优惠后价格不等同于明确实付标记"),
                PaidRejection("应付80元", "应付不是实付"),
                PaidRejection("付款金额80元", "付款金额可能是优惠前金额"),
                PaidRejection("支付金额80元", "支付金额可能是优惠前金额")
            )
        )
    }

    @Test
    fun paidRejects_multiplePayments() {
        assertAllPaidNull(
            listOf(
                PaidRejection("实付80元，实付90元", "两个实付金额"),
                PaidRejection("实付80元，实际支付90元", "实付与实际支付不一致"),
                PaidRejection("实付80元，实付80元", "出现多个实付标记，不能确认是单笔"),
                PaidRejection("实付80元，另付20元", "存在另一笔付款，整单实付不唯一"),
                PaidRejection("实付80元，又付了20元", "存在追加付款"),
                PaidRejection("实付80元，还要付20元", "仍有未付金额，整单实付不完整")
            )
        )
    }

    @Test
    fun paidRejects_negativeAmounts() {
        assertAllPaidNull(
            listOf(
                PaidRejection("实付-80元", "负数"),
                PaidRejection("实付 -80.00 元", "带空格负数"),
                PaidRejection("实付-0.01元", "负一分"),
                PaidRejection("实付￥-80元", "货币符号后负数"),
                PaidRejection("实付-¥80元", "负号在货币符号前"),
                PaidRejection("实付-0元", "显式负号零")
            )
        )
    }

    @Test
    fun paidRejects_moreThanTwoDecimalPlacesWithoutTruncation() {
        assertAllPaidNull(
            listOf(
                PaidRejection("实付12.345元", "三位小数，禁止截断为12.34"),
                PaidRejection("实付12.340元", "文本写了三位小数，按多位小数拒绝"),
                PaidRejection("实付0.001元", "三位小数，禁止截断为0.00"),
                PaidRejection("实付80.50.0元", "多个小数点"),
                PaidRejection("实付1.234.56元", "多个小数点且小数位异常"),
                PaidRejection("实付12.34.5元", "多个小数点")
            )
        )
    }

    @Test
    fun paidRejects_malformedSeparatorsAndScientificNotation() {
        assertAllPaidNull(
            listOf(
                PaidRejection("实付1,23.45元", "千分位分组不足三位"),
                PaidRejection("实付12,34元", "千分位分组不足三位"),
                PaidRejection("实付1，234.56元", "全角逗号不是千分位分隔符"),
                PaidRejection("实付1e3元", "科学计数法不是固定金额写法"),
                PaidRejection("实付USD 80", "非人民币标记且没有实付数值紧跟"),
                PaidRejection("实付80%元", "百分号不是固定金额写法")
            )
        )
    }

    @Test
    fun paidRejects_ambiguousOrApproximateAmounts() {
        assertAllPaidNull(
            listOf(
                PaidRejection("预计实付80元", "预计金额不是已实际支付"),
                PaidRejection("约实付80元", "约数前缀"),
                PaidRejection("实付约80元", "约数在标记和金额之间"),
                PaidRejection("实付80元左右", "约数后缀"),
                PaidRejection("实付80元起", "起步价不是确定金额"),
                PaidRejection("实付80或90元", "两个候选金额"),
                PaidRejection("实付80-90元", "金额区间"),
                PaidRejection("实付80元+运费10元", "仍有附加金额，整单不唯一"),
                PaidRejection("实付80元×2", "金额后面还有倍数"),
                PaidRejection("实付80元/人", "每人金额不是整单实付")
            )
        )
    }

    @Test
    fun paidRejects_ratesQuantitiesAndUnitsThatAreNotMoney() {
        assertAllPaidNull(
            listOf(
                PaidRejection("实付8折", "折扣率不是金额"),
                PaidRejection("实付80积分", "积分不是金额"),
                PaidRejection("实付80人", "数量不是金额"),
                PaidRejection("实付80元券", "优惠券面额不是实付"),
                PaidRejection("实付80券", "券数量/面额不是金额")
            )
        )
    }

    @Test
    fun paidRejects_invalidMarkersMissingValuesAndOverflow() {
        assertAllPaidNull(
            listOf(
                PaidRejection("实际支付方式：微信，金额80元", "实付标记后没有直接跟金额"),
                PaidRejection("实付金额待定", "标记后缺少金额"),
                PaidRejection("实付八十元", "非十进制数字写法，不猜中文数字"),
                PaidRejection("不是实付80元", "被否定的实付标记"),
                PaidRejection("实付999999999999.99元", "超过MoneyParser允许上限"),
                PaidRejection("实付99999999999999999999999元", "数值远超Long范围")
            )
        )
    }
}

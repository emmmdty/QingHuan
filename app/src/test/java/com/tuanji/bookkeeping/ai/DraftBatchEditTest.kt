package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.BatchEditPlan
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.RootType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftBatchEditTest {

    private fun account(
        id: Long,
        name: String,
        institution: String,
        group: AccountGroupType = AccountGroupType.E_WALLET,
        archived: Boolean = false,
        liability: Boolean = false
    ): PaymentAccountEntity = PaymentAccountEntity(
        id = id,
        name = name,
        groupType = group,
        institution = institution,
        iconKey = "pay_$id",
        colorHex = 0xFF07C160,
        isLiability = liability,
        isArchived = archived
    )

    private val accounts: List<PaymentAccountEntity> = listOf(
        account(1, "支付宝余额", "支付宝"),
        account(2, "微信零钱", "微信支付"),
        account(3, "招商银行储蓄卡", "招商银行", AccountGroupType.DEBIT_CARD),
        account(4, "现金", "现金", AccountGroupType.CASH)
    )

    private fun draft(
        id: String,
        amount: Double = 20.0,
        accountName: String = "支付宝余额",
        accountId: Long? = 1L,
        saved: Boolean = false,
        cancelled: Boolean = false,
        revision: Int = 1
    ): AiTransactionDraft = AiTransactionDraft(
        draftId = id,
        revision = revision,
        rootType = RootType.EXPENSE,
        amountYuan = amount,
        categoryName = "餐饮美食",
        ledgerNames = listOf("日常账本"),
        merchant = "商户-$id",
        paymentAccountName = accountName,
        paymentAccountId = accountId,
        personName = "小王",
        note = "原备注-$id",
        occurredDate = "2026-12-31",
        occurredTime = "12:30",
        saved = saved,
        cancelled = cancelled
    )

    private fun threeDrafts(): List<AiTransactionDraft> = listOf(
        draft("d1", amount = 18.0),
        draft("d2", amount = 25.5),
        draft("d3", amount = 100.0)
    )

    private fun assertRejected(
        plan: BatchEditPlan?,
        original: List<AiTransactionDraft>,
        vararg messageParts: String
    ) {
        assertNotNull(plan)
        val actual = plan!!
        assertFalse("拒绝计划不能要求确认", actual.confirm)
        assertNotNull("拒绝计划必须带错误提示", actual.error)
        assertEquals("拒绝计划必须原样返回草稿，不能部分执行", original, actual.drafts)
        assertTrue("拒绝计划 summary 应说明未执行", actual.summary.startsWith("未执行："))
        val error = actual.error.orEmpty()
        for (part in messageParts) {
            assertTrue("错误提示应包含「$part」，实际为：$error", error.contains(part))
        }
    }

    @Test
    fun spokenTenthsAndUnchangedRowsRespectOriginalOrdinals() {
        val drafts = threeDrafts()
        val plan = checkNotNull(planBatchEdit("第二笔改成二十九块八，第一笔不变。", drafts, accounts))
        assertNull(plan.error)
        assertEquals(29.8, plan.drafts[1].amountYuan, 0.0)
        assertEquals(drafts[0], plan.drafts[0])
        assertEquals(drafts[2], plan.drafts[2])
        assertFalse(plan.confirm)
        assertRejected(planBatchEdit("第二笔改成二十九块八，第二笔不变", drafts, accounts), drafts)
        assertRejected(planBatchEdit("第一笔不变，第二笔改成12块345", drafts, accounts), drafts)
        assertRejected(planBatchEdit("第一笔不变，其余确认", drafts, accounts), drafts)
    }

    @Test
    fun accountEdit_cancelLast_andConfirmRest() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成微信，最后一笔删掉，剩下的确认", original, accounts)

        assertNotNull(plan)
        plan!!
        assertNull(plan.error)
        assertTrue(plan.confirm)
        assertEquals(3, plan.drafts.size)
        assertEquals(original[0], plan.drafts[0])

        val edited = plan.drafts[1]
        assertEquals("微信零钱", edited.paymentAccountName)
        assertEquals(2L, edited.paymentAccountId)
        assertEquals(original[1].amountYuan, edited.amountYuan, 0.0)
        assertEquals(original[1].merchant, edited.merchant)
        assertEquals(original[1].categoryName, edited.categoryName)
        assertEquals(original[1].occurredDate, edited.occurredDate)
        assertEquals("d2", edited.draftId)
        assertEquals(2, edited.revision)
        assertFalse(edited.cancelled)

        val cancelled = plan.drafts[2]
        assertEquals("d3", cancelled.draftId)
        assertTrue(cancelled.cancelled)
        assertFalse(cancelled.saved)
        assertEquals(2, cancelled.revision)
        assertEquals(original[2].amountYuan, cancelled.amountYuan, 0.0)
        assertEquals(original[2].paymentAccountName, cancelled.paymentAccountName)

        assertTrue(plan.summary.contains("第2笔"))
        assertTrue(plan.summary.contains("支付宝余额"))
        assertTrue(plan.summary.contains("微信零钱"))
        assertTrue(plan.summary.contains("第3笔"))
        assertTrue(plan.summary.contains("已取消"))
        assertTrue(plan.summary.contains("确认剩余 2 笔"))
        assertTrue(plan.summary.contains("第1、2笔"))
    }

    @Test
    fun multiSentence_withConnectorsAndChineseOrdinal() {
        val original = (1..12).map { n -> draft("d$n", amount = 10.0 + n) }
        val plan = planBatchEdit(
            "第一笔改成微信。然后把第十一笔改成25元；最后1笔删掉，其余的确认",
            original,
            accounts
        )

        assertNotNull(plan)
        plan!!
        assertNull(plan.error)
        assertTrue(plan.confirm)
        assertEquals("微信零钱", plan.drafts[0].paymentAccountName)
        assertEquals(2L, plan.drafts[0].paymentAccountId)
        assertEquals(25.0, plan.drafts[10].amountYuan, 0.0)
        assertEquals(original[10].paymentAccountName, plan.drafts[10].paymentAccountName)
        assertTrue(plan.drafts[11].cancelled)
        assertFalse(plan.drafts[11].saved)
        assertEquals(original[1], plan.drafts[1])
        assertTrue(plan.summary.contains("第1笔"))
        assertTrue(plan.summary.contains("第11笔"))
        assertTrue(plan.summary.contains("第12笔"))
        assertTrue(plan.summary.contains("21.0元"))
        assertTrue(plan.summary.contains("25.0元"))
        assertTrue(plan.summary.contains("确认剩余 11 笔"))
    }

    @Test
    fun chineseOrdinal_twelfthTargetsCardTwelve() {
        val original = (1..12).map { n -> draft("d$n", amount = 10.0 + n) }
        val plan = planBatchEdit("第十二笔改成微信", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals("微信零钱", plan.drafts[11].paymentAccountName)
        assertEquals(2L, plan.drafts[11].paymentAccountId)
        assertEquals(original[10], plan.drafts[10])
        assertTrue(plan.summary.contains("第12笔"))
    }

    @Test
    fun amountEdit_arabicDecimal_keepsAccountAndOthers() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成12.5元", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals(12.5, plan.drafts[1].amountYuan, 0.0)
        assertEquals("支付宝余额", plan.drafts[1].paymentAccountName)
        assertEquals(1L, plan.drafts[1].paymentAccountId)
        assertEquals(2, plan.drafts[1].revision)
        assertEquals(original[0], plan.drafts[0])
        assertEquals(original[2], plan.drafts[2])
        assertTrue(plan.summary.contains("第2笔"))
        assertTrue(plan.summary.contains("25.5元"))
        assertTrue(plan.summary.contains("12.5元"))
    }

    @Test
    fun amountEdit_acceptsChineseNumeralsAndDecimals() {
        val original = threeDrafts()

        val integerPlan = planBatchEdit("第二笔改成二十五元", original, accounts)!!
        assertEquals(25.0, integerPlan.drafts[1].amountYuan, 0.0)

        val decimalPlan = planBatchEdit("第三笔改成十二点五元", original, accounts)!!
        assertEquals(12.5, decimalPlan.drafts[2].amountYuan, 0.0)

        val hundredsPlan = planBatchEdit("第一笔改成两百零五元", original, accounts)!!
        assertEquals(205.0, hundredsPlan.drafts[0].amountYuan, 0.0)

        val fractionPlan = planBatchEdit("第一笔改成零点五元", original, accounts)!!
        assertEquals(0.5, fractionPlan.drafts[0].amountYuan, 0.0)

        val thousandPlan = planBatchEdit("第一笔改成两千零二十元", original, accounts)!!
        assertEquals(2020.0, thousandPlan.drafts[0].amountYuan, 0.0)

        val tenThousandPlan = planBatchEdit("第一笔改成十二万三千四百五十六元", original, accounts)!!
        assertEquals(123456.0, tenThousandPlan.drafts[0].amountYuan, 0.0)
    }

    @Test
    fun amountEdit_acceptsThousandsCommaAndBlockAlias() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成1,200块钱", original, accounts)!!

        assertNull(plan.error)
        assertEquals(1200.0, plan.drafts[1].amountYuan, 0.0)
        assertTrue(plan.summary.contains("1200.0元"))
    }

    @Test
    fun confirmOnly_skipsCancelledButKeepsOriginalNumbering() {
        val original = listOf(
            draft("d1"),
            draft("d2", cancelled = true),
            draft("d3")
        )
        val plan = planBatchEdit("剩下的确认", original, accounts)!!

        assertNull(plan.error)
        assertTrue(plan.confirm)
        assertEquals(original, plan.drafts)
        assertTrue(plan.summary.contains("确认剩余 2 笔"))
        assertTrue(plan.summary.contains("第1、3笔"))
    }

    @Test
    fun editOnly_doesNotConfirmRemainingDrafts() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成微信", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals(original[0], plan.drafts[0])
        assertEquals(original[2], plan.drafts[2])
        assertEquals("微信零钱", plan.drafts[1].paymentAccountName)
        assertFalse(plan.summary.contains("确认剩余"))
    }

    @Test
    fun cancelVariants_onlyMarkCancelledAndNeverRemove() {
        val original = threeDrafts()
        val plan = planBatchEdit("取消第一笔，删掉最后一笔", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals(3, plan.drafts.size)
        assertTrue(plan.drafts[0].cancelled)
        assertFalse(plan.drafts[0].saved)
        assertEquals(original[1], plan.drafts[1])
        assertTrue(plan.drafts[2].cancelled)
        assertFalse(plan.drafts[2].saved)
        assertEquals(original[2].draftId, plan.drafts[2].draftId)
        assertTrue(plan.summary.contains("第1笔"))
        assertTrue(plan.summary.contains("第3笔"))
        assertTrue(plan.summary.contains("已取消"))
    }

    @Test
    fun existingCancelledDraft_isSkippedByConfirm_withoutRenumbering() {
        val original = listOf(
            draft("d1"),
            draft("d2", cancelled = true),
            draft("d3")
        )
        val plan = planBatchEdit("第三笔改成微信，剩下的确认", original, accounts)!!

        assertNull(plan.error)
        assertTrue(plan.confirm)
        assertEquals("微信零钱", plan.drafts[2].paymentAccountName)
        assertEquals(original[1], plan.drafts[1])
        assertTrue(plan.drafts[1].cancelled)
        assertTrue(plan.summary.contains("第3笔"))
        assertTrue(plan.summary.contains("确认剩余 2 笔"))
        assertTrue(plan.summary.contains("第1、3笔"))
    }

    @Test
    fun cancelledDraft_cannotBeTargeted() {
        val original = listOf(
            draft("d1"),
            draft("d2", cancelled = true),
            draft("d3")
        )
        val plan = planBatchEdit("第二笔改成微信", original, accounts)
        assertRejected(plan, original, "已取消")
    }

    @Test
    fun savedDraft_anywhereRejectsWholePlan() {
        val original = listOf(
            draft("d1"),
            draft("d2", saved = true),
            draft("d3")
        )
        val plan = planBatchEdit("第一笔改成微信，剩下的确认", original, accounts)
        assertRejected(plan, original, "已保存", "已入账")
    }

    @Test
    fun outOfBounds_rejectsWithoutPartialApply() {
        val original = threeDrafts()

        val single = planBatchEdit("第四笔改成微信", original, accounts)
        assertRejected(single, original, "超出范围", "3")

        val mixed = planBatchEdit("第一笔改成微信，第五笔删掉", original, accounts)
        assertRejected(mixed, original, "超出范围")
        assertEquals(original, mixed!!.drafts)
        assertEquals("支付宝余额", mixed.drafts[0].paymentAccountName)
    }

    @Test
    fun outOfBounds_lastOnEmptyDrafts() {
        val original = emptyList<AiTransactionDraft>()
        val last = planBatchEdit("最后一笔删掉", original, accounts)
        assertRejected(last, original, "没有可修改")

        val first = planBatchEdit("第一笔改成微信", original, accounts)
        assertRejected(first, original, "超出范围", "0")
    }

    @Test
    fun zeroOrdinal_isRejected() {
        val original = threeDrafts()
        val plan = planBatchEdit("第零笔改成微信", original, accounts)
        assertRejected(plan, original, "从 1 开始")
    }

    @Test
    fun malformedChineseOrdinal_isRejected() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二十十笔改成微信", original, accounts)
        assertRejected(plan, original, "无法识别序号")
    }

    @Test
    fun duplicateSameTarget_isRejected() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成微信，第二笔删掉", original, accounts)
        assertRejected(plan, original, "重复")
    }

    @Test
    fun duplicateTarget_viaLastExpression_isRejected() {
        val original = listOf(draft("d1"), draft("d2"))
        val plan = planBatchEdit("第二笔改成微信，最后一笔删掉", original, accounts)
        assertRejected(plan, original, "重复", "第2笔")
    }

    @Test
    fun ambiguousAccount_rejectsWithoutApplyingEarlierCommand() {
        val original = threeDrafts()
        val ambiguousAccounts = accounts + account(5, "微信零钱通", "微信支付")
        val plan = planBatchEdit("第一笔改成25元，第二笔改成微信", original, ambiguousAccounts)

        assertRejected(plan, original, "歧义", "微信零钱", "微信零钱通")
        assertEquals(original, plan!!.drafts)
        assertEquals(18.0, plan.drafts[0].amountYuan, 0.0)
    }

    @Test
    fun missingAccount_isRejected() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成不存在银行", original, accounts)
        assertRejected(plan, original, "找不到", "不存在银行")
    }

    @Test
    fun archivedExactNameCannotResolveToAnActivePrefix() {
        val original = threeDrafts()
        val options = listOf(account(5, "旧钱包备用", "测试"), account(6, "旧钱包", "测试", archived = true))
        val plan = planBatchEdit("第二笔改成旧钱包", original, options)
        assertRejected(plan, original, "已归档", "旧钱包")
    }

    @Test
    fun archivedAccount_isRejected() {
        val original = threeDrafts()
        val withArchived = accounts + account(6, "旧钱包", "旧钱包", archived = true)
        val plan = planBatchEdit("第一笔改成旧钱包", original, withArchived)
        assertRejected(plan, original, "归档", "旧钱包")
    }

    @Test
    fun unconsumedTrailingFragment_rejectsWholePlan() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成微信，谢谢", original, accounts)
        assertRejected(plan, original, "未能识别", "谢谢")
        assertEquals(original, plan!!.drafts)
        assertEquals("支付宝余额", plan.drafts[1].paymentAccountName)
    }

    @Test
    fun unconsumedLeadingFragment_isRejectedNotIgnored() {
        val original = threeDrafts()
        val plan = planBatchEdit("好的，第二笔改成微信", original, accounts)
        assertRejected(plan, original, "未能识别", "好的")
    }

    @Test
    fun accountTrailingGarbage_isNotPrefixMatched() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成微信谢谢", original, accounts)
        assertRejected(plan, original, "找不到", "微信谢谢")
    }

    @Test
    fun invalidAmount_zeroAndNoUnit_areRejected() {
        val original = threeDrafts()
        assertRejected(planBatchEdit("第二笔改成0元", original, accounts), original, "金额", "无效")
        assertRejected(planBatchEdit("第二笔改成25", original, accounts), original, "金额", "无效")
    }

    @Test
    fun invalidAmount_negativeAndTooManyDecimals_areRejected() {
        val original = threeDrafts()
        assertRejected(planBatchEdit("第二笔改成-5元", original, accounts), original, "金额", "无效")
        assertRejected(planBatchEdit("第二笔改成1.234元", original, accounts), original, "金额", "无效")
        assertRejected(planBatchEdit("第二笔改成1.2.3元", original, accounts), original, "金额", "无效")
    }

    @Test
    fun invalidChineseAmount_isRejected() {
        val original = threeDrafts()
        assertRejected(planBatchEdit("第二笔改成三二十元", original, accounts), original, "金额", "无效")
        assertRejected(planBatchEdit("第二笔改成十十元", original, accounts), original, "金额", "无效")
    }

    @Test
    fun conflictingFieldAndValue_areRejected() {
        val original = threeDrafts()
        assertRejected(
            planBatchEdit("第二笔的金额改成微信", original, accounts),
            original,
            "金额",
            "微信"
        )
        assertRejected(
            planBatchEdit("第二笔的账户改成25元", original, accounts),
            original,
            "账户",
            "金额"
        )
    }

    @Test
    fun noBatchInstruction_returnsNull() {
        val original = threeDrafts()
        val unrelated = listOf(
            "",
            "   ",
            "今天天气怎么样",
            "帮我记一杯咖啡",
            "第二笔是什么",
            "第二笔是多少钱",
            "全部确认",
            "取消",
            "删除"
        )
        for (text in unrelated) {
            assertNull("不应拦截无批量编辑意图的输入：<$text>", planBatchEdit(text, original, accounts))
        }
    }

    @Test
    fun multipleCommandsWithoutConfirm_applyEditsAndCancelOnly() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成25元，第三笔取消", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals(original[0], plan.drafts[0])
        assertEquals(25.0, plan.drafts[1].amountYuan, 0.0)
        assertTrue(plan.drafts[2].cancelled)
        assertTrue(plan.summary.contains("第2笔"))
        assertTrue(plan.summary.contains("第3笔"))
        assertFalse(plan.summary.contains("确认剩余"))
    }

    @Test
    fun noOpAccountEdit_reportsUnchanged() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成支付宝余额", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals("支付宝余额", plan.drafts[1].paymentAccountName)
        assertEquals(1L, plan.drafts[1].paymentAccountId)
        assertTrue(plan.summary.contains("第2笔"))
        assertTrue(plan.summary.contains("不变"))
    }

    @Test
    fun exactAccountName_winsOverLongerPartialName() {
        val original = threeDrafts()
        val withLonger = accounts + account(5, "微信零钱通", "微信支付")
        val plan = planBatchEdit("第一笔改成微信零钱", original, withLonger)!!

        assertNull(plan.error)
        assertEquals("微信零钱", plan.drafts[0].paymentAccountName)
        assertEquals(2L, plan.drafts[0].paymentAccountId)
    }

    @Test
    fun institutionAndBankAlias_resolveUniqueAccount() {
        val original = threeDrafts()

        val byChannel = planBatchEdit("第一笔改成微信支付", original, accounts)!!
        assertNull(byChannel.error)
        assertEquals("微信零钱", byChannel.drafts[0].paymentAccountName)
        assertEquals(2L, byChannel.drafts[0].paymentAccountId)

        val byBankAlias = planBatchEdit("第二笔改成招行", original, accounts)!!
        assertNull(byBankAlias.error)
        assertEquals("招商银行储蓄卡", byBankAlias.drafts[1].paymentAccountName)
        assertEquals(3L, byBankAlias.drafts[1].paymentAccountId)
        assertTrue(byBankAlias.summary.contains("招商银行储蓄卡"))
    }

    @Test
    fun bankAliasWithCardType_isMoreSpecificThanPlainBankAlias() {
        val original = threeDrafts()
        val withCredit = accounts + account(
            5,
            "招商银行信用卡",
            "招商银行",
            AccountGroupType.CREDIT,
            liability = true
        )
        val plan = planBatchEdit("第一笔改成招行信用卡", original, withCredit)!!

        assertNull(plan.error)
        assertEquals("招商银行信用卡", plan.drafts[0].paymentAccountName)
        assertEquals(5L, plan.drafts[0].paymentAccountId)
    }

    @Test
    fun commaBetweenTargetAndVerb_isAccepted() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔，改成微信", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals("微信零钱", plan.drafts[1].paymentAccountName)
        assertEquals(2L, plan.drafts[1].paymentAccountId)
    }

    @Test
    fun reverseOrdinal_resolvesToOriginalCardNumber() {
        val original = threeDrafts()
        val plan = planBatchEdit("倒数第二笔改成微信", original, accounts)!!

        assertNull(plan.error)
        assertEquals("微信零钱", plan.drafts[1].paymentAccountName)
        assertTrue(plan.summary.contains("第2笔"))
    }

    @Test
    fun connectorWithoutPunctuation_separatesCommands() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔改成微信然后最后一笔删掉", original, accounts)!!

        assertNull(plan.error)
        assertFalse(plan.confirm)
        assertEquals("微信零钱", plan.drafts[1].paymentAccountName)
        assertTrue(plan.drafts[2].cancelled)
        assertTrue(plan.summary.contains("第2笔"))
        assertTrue(plan.summary.contains("第3笔"))
    }

    @Test
    fun rangeInstruction_isRejectedWithPromptInsteadOfNull() {
        val original = threeDrafts()
        val plan = planBatchEdit("前两笔改成微信", original, accounts)
        assertRejected(plan, original, "未能识别", "前两笔")
    }

    @Test
    fun multipleTargetsInOneSentence_areRejected() {
        val original = threeDrafts()
        val plan = planBatchEdit("第二笔和第三笔改成微信", original, accounts)
        assertRejected(plan, original, "未能识别")
    }
}

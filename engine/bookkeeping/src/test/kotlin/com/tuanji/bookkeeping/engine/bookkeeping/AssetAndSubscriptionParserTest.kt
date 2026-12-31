package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AssetAndSubscriptionParserTest {

    private val today = LocalDate.of(2026, 12, 28)
    private val accounts = listOf(
        CatalogAccount(1L, "工商银行储蓄卡(6218)", "中国工商银行", isLiability = false, archived = false),
        CatalogAccount(2L, "招商银行万事达信用卡", "招商银行", isLiability = true, archived = false),
        CatalogAccount(3L, "支付宝余额", "支付宝", isLiability = false, archived = false)
    )
    private val categories = listOf(
        CatalogCategory(10L, "EXPENSE", 1L, "AI工具", archived = false),
        CatalogCategory(11L, "EXPENSE", 1L, "数码产品", archived = false)
    )

    @Test
    fun parsesMainstreamAiSubscriptionsWithAccountAndMonthlyDefault() {
        val usdCase = AssetAndSubscriptionParser.parse("ChatGPT Plus 20 美元/月 账号A", today, accounts, categories)
        assertTrue(usdCase is AssetParseResult.Draft)
        val usdDraft = (usdCase as AssetParseResult.Draft).draft
        assertEquals(ParsedAssetKind.SUBSCRIPTION, usdDraft.kind)
        assertEquals("ChatGPT Plus", usdDraft.name)
        assertEquals(14_400L, usdDraft.amountCents)
        assertEquals(30, usdDraft.cycleDays)
        assertEquals("按月", usdDraft.billingCycleLabel)
        assertEquals("账号A", usdDraft.accountLabel)
        assertEquals("AI工具", usdDraft.categoryLabel)
        assertTrue(usdDraft.note.contains("$20"))

        val claudeCase = AssetAndSubscriptionParser.parse("Claude Pro 150元 每月 工作号 每月15号续费 招商银行万事达信用卡", today, accounts, categories)
        assertTrue(claudeCase is AssetParseResult.Draft)
        val claude = (claudeCase as AssetParseResult.Draft).draft
        assertEquals("Claude Pro", claude.name)
        assertEquals(15_000L, claude.amountCents)
        assertEquals(30, claude.cycleDays)
        assertEquals("工作号", claude.accountLabel)
        assertEquals("2026-12-15", claude.startDateIso)
        assertEquals("招商银行万事达信用卡", claude.paymentAccountName)

        val emailCase = AssetAndSubscriptionParser.parse("Cursor Pro 144元/月 dev***@example.com", today, accounts, categories)
        assertTrue(emailCase is AssetParseResult.Draft)
        val cursor = (emailCase as AssetParseResult.Draft).draft
        assertEquals("Cursor Pro", cursor.name)
        assertEquals("dev***@example.com", cursor.accountLabel)

        val geminiCase = AssetAndSubscriptionParser.parse("Google AI Pro 145元 按月 主号 到期不续", today, accounts, categories)
        assertTrue(geminiCase is AssetParseResult.Draft)
        val gemini = (geminiCase as AssetParseResult.Draft).draft
        assertEquals("Google AI Pro", gemini.name)
        assertEquals("主号", gemini.accountLabel)
        assertFalse(gemini.autoRenew)

        val copilotCase = AssetAndSubscriptionParser.parse("GitHub Copilot Pro 72元/月 副号", today, accounts, categories)
        assertTrue(copilotCase is AssetParseResult.Draft)
        assertEquals("GitHub Copilot Pro", (copilotCase as AssetParseResult.Draft).draft.name)

        val perplexityCase = AssetAndSubscriptionParser.parse("Perplexity Pro 145元/月 研究号", today, accounts, categories)
        assertTrue(perplexityCase is AssetParseResult.Draft)
        assertEquals("Perplexity Pro", (perplexityCase as AssetParseResult.Draft).draft.name)
    }

    @Test
    fun clarifiesWhenAmountMissingForAiSubscription() {
        val bare = AssetAndSubscriptionParser.parse("ChatGPT", today, accounts, categories)
        assertTrue(bare is AssetParseResult.NeedsClarification)

        val named = AssetAndSubscriptionParser.parse("记一个 Claude Max 订阅 主号", today, accounts, categories)
        assertTrue(named is AssetParseResult.NeedsClarification)
    }

    @Test
    fun rejectsOrIgnoresApiAndRelaySubscriptions() {
        val relaySub = AssetAndSubscriptionParser.parse("订阅 OpenAI API 中转站 50元/月", today, accounts, categories)
        assertTrue(relaySub is AssetParseResult.Rejected)

        val apiSub = AssetAndSubscriptionParser.parse("Claude API 月卡 100元", today, accounts, categories)
        assertTrue(apiSub is AssetParseResult.Rejected)

        // 普通 API 充值不作为 AI 订阅，交回普通消费流水
        val apiSpend = AssetAndSubscriptionParser.parse("OpenAI API 充值 100元", today, accounts, categories)
        assertNull(apiSpend)
    }

    @Test
    fun parsesHighValueDigitalItemsAndSkipsLowValueWithoutCue() {
        val laptop = AssetAndSubscriptionParser.parse(
            "买了一台 MacBook Pro 14999元 预计用4年 工商银行储蓄卡(6218)",
            today,
            accounts,
            categories
        )
        assertTrue(laptop is AssetParseResult.Draft)
        val d = (laptop as AssetParseResult.Draft).draft
        assertEquals(ParsedAssetKind.DURABLE_ASSET, d.kind)
        assertTrue(d.name.contains("MacBook Pro", ignoreCase = true))
        assertEquals(1_499_900L, d.amountCents)
        assertEquals(1460, d.cycleDays)
        assertEquals("预期 4 年", d.billingCycleLabel)
        assertEquals("数码产品", d.categoryLabel)
        assertEquals("工商银行储蓄卡(6218)", d.paymentAccountName)
        assertTrue(d.alsoRecordTransaction)

        // 低于 1000 且未要求记入物品 -> 交给普通流水
        val cheap = AssetAndSubscriptionParser.parse("买了个耳机 299元", today, accounts, categories)
        assertNull(cheap)
    }

    @Test
    fun leavesAssetSnapshotMutationForTheAssetCommandRoute() {
        val bal = AssetAndSubscriptionParser.parse("把微信零钱余额改成 3200", today, accounts, categories)
        assertNull(bal)

        val snap = AssetAndSubscriptionParser.parse("记一期资产盘点 微信零钱 3200", today, accounts, categories)
        assertNull(snap)

        // 查询意图绝不拦截
        assertNull(AssetAndSubscriptionParser.parse("今年 AI 工具花了多少", today, accounts, categories))
        assertNull(AssetAndSubscriptionParser.parse("这个月买手机花了多少钱", today, accounts, categories))
    }
}

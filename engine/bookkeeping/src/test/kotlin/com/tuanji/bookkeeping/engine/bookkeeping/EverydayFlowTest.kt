package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class EverydayFlowTest {
    private val day = LocalDate.of(2026, 12, 19)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val catalog = DialogueCatalog(
        categories = listOf(
            CatalogCategory(1, "EXPENSE", null, "餐饮美食"),
            CatalogCategory(2, "EXPENSE", 1, "奶茶咖啡"),
            CatalogCategory(3, "EXPENSE", 1, "三餐正餐"),
            CatalogCategory(4, "INCOME", null, "工资薪水")
        ),
        ledgers = listOf(CatalogLedger(1, "日常账本", isDefault = true))
    )
    private fun turn(text: String) = DialogueEngine.handle(
        DialogueInput(text, day, day.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(), zone.id),
        catalog, ConversationState()
    )

    @Test fun singleEntryNeedsNoAccount() {
        val cases = mapOf(
            "午饭28" to 2800L, "买了两杯奶茶一共26" to 2600L,
            "原价58，用了十块优惠券，实付48" to 4800L,
            "给妈妈转了500生活费" to 50000L, "中午吃了个黄焖鸡十八块五" to 1850L
        )
        val actual = cases.mapValues { (text, _) ->
            turn(text).drafts.singleOrNull()?.takeIf { it.rootType == "EXPENSE" }?.amountCents
        }
        assertEquals(cases, actual)
    }

    @Test fun ownTransfersNeverBecomeExpense() {
        for (text in listOf("从微信转了两千到银行卡", "从支付宝转了200元到自己的银行卡", "银行卡转到微信零钱500元")) {
            val result = turn(text)
            assertEquals(text, DialogueAction.REJECTED, result.action)
            assertEquals(text, emptyList<DialogueDraft>(), result.drafts)
        }
    }

    @Test fun explicitIncomeDoesNotDefaultToAnExpense() {
        for (text in listOf("收入100元", "今天收入一百块", "兼职收入100元", "收款100元", "到账100元",
            "今天赚了100元", "收到100元", "进账100元", "工资100元")) {
            val draft = turn(text).drafts.singleOrNull()
            assertEquals(text, "INCOME", draft?.rootType)
            assertEquals(text, 10000L, draft?.amountCents)
        }
        for (text in listOf("收款方便利店支出28元", "付款28元对方已收款", "买收款码贴纸28元")) {
            assertEquals(text, "EXPENSE", turn(text).drafts.singleOrNull()?.rootType)
        }
        for (text in listOf("退款到账100元", "从支付宝转入自己的银行卡100元", "收入100元不要记账")) {
            assertEquals(text, emptyList<DialogueDraft>(), turn(text).drafts)
        }
    }

    @Test fun unsettledIncomeAndMixedSpokenAmounts() {
        for (text in listOf("我没收到100元", "今天未到账100元", "兼职收入100元还没到账", "转入100元")) {
            assertEquals(text, emptyList<DialogueDraft>(), turn(text).drafts)
        }
        for (text in listOf("收入18块五", "咖啡18块五。", "收款18元五角")) {
            assertEquals(text, 1850L, turn(text).drafts.singleOrNull()?.amountCents)
        }
        assertEquals(1800L, AmountExtractor.extract("18块五杯").first().cents)
        assertEquals(1800L, AmountExtractor.extract("18块一共五杯").first().cents)
        assertEquals(listOf("INCOME", "EXPENSE"), turn("收入100元，午饭28元").drafts.map { it.rootType })
    }

    @Test fun followUpCanExcludeAndResetAFilter() {
        val first = turn("这个月比上个月多花多少")
        assertEquals(day.withDayOfMonth(1), java.time.Instant.ofEpochMilli(first.query!!.startMillis).atZone(zone).toLocalDate())
        fun ask(text: String, prior: DialogueOutcome) = DialogueEngine.handle(
            DialogueInput(text, day, day.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(), zone.id),
            catalog, prior.state
        )
        val next = ask("那不算咖啡呢", first)
        assertEquals(2L, next.query?.focus?.categoryId)
        assertEquals(true, next.query?.focus?.excludeCategory)
        assertEquals(true, ask("清除筛选", next).query?.focus?.isEmpty)
        assertEquals(DialogueAction.ASK_CLARIFICATION, ask("那不算xyz呢", first).action)
    }

    @Test fun incomeFollowUpKeepsDirectionUntilAskedForExpenses() {
        val first = turn("本月工资收入多少")
        assertEquals(4L, first.query?.focus?.categoryId)
        val next = DialogueEngine.handle(
            DialogueInput("上个月呢", day, day.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(), zone.id),
            catalog, first.state
        )
        assertEquals(true, next.query?.income)
        assertEquals(4L, next.query?.focus?.categoryId)
        val expense = DialogueEngine.handle(
            DialogueInput("支出呢", day, day.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(), zone.id),
            catalog, next.state
        )
        assertEquals(false, expense.query?.income)
        assertEquals(null, expense.query?.focus?.categoryId)
        assertEquals(DialogueAction.ANSWER_QUERY, turn("为什么这个月比上个月多花了").action)
    }

    @Test fun coffeeQueryHasAnExplicitFilter() {
        val result = turn("我这个月喝咖啡花了多少钱")
        assertEquals(DialogueAction.ANSWER_QUERY, result.action)
        assertEquals(2L, result.query?.focus?.categoryId)
        assertEquals(null, result.query?.focus?.merchant)
    }
}

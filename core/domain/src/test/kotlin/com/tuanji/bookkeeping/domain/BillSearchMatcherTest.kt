package com.tuanji.bookkeeping.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BillSearchMatcherTest {

    private val hotpot = BillSearchMatcher.SearchableBill(
        amountCents = 26800L,
        rootTypeLabel = "支出",
        isExpense = true,
        isIncome = false,
        titleOrMerchant = "海底捞火锅",
        categoryName = "饭店",
        parentCategoryName = "餐饮食品",
        note = "和朋友聚餐",
        accountName = "微信零钱通",
        platformName = "微信支付",
        personName = "朋友A",
        personGroupName = "朋友",
        ledgerNames = listOf("2026实习"),
        dateIso = "2026-12-23",
        timeText = "20:18",
        sourceLabel = "智记"
    )

    private val bankCardBill = BillSearchMatcher.SearchableBill(
        amountCents = 9900L,
        rootTypeLabel = "支出",
        isExpense = true,
        isIncome = false,
        titleOrMerchant = "OpenCode Go",
        categoryName = "AI工具",
        parentCategoryName = "通讯数码",
        note = "月度订阅",
        accountName = "工商银行储蓄卡(6218)",
        accountLastFour = "6218",
        platformName = "支付宝",
        ledgerNames = listOf("日常账本"),
        dateIso = "2026-12-20",
        timeText = "09:12",
        sourceLabel = "手动"
    )

    @Test
    fun fullDateKeepsYearWhileMonthDaySearchesAcrossYears() {
        val sameDay = hotpot.copy(dateIso = "2018-07-22")
        val otherYear = sameDay.copy(dateIso = "2019-07-22")
        listOf("2018-07-22", "2018年7月22日", "2018/7/22", "2018.7.22").forEach { query ->
            val terms = BillSearchMatcher.parseTerms("$query 朋友A")
            assertTrue(query, BillSearchMatcher.matchesBill(terms, sameDay))
            assertFalse(query, BillSearchMatcher.matchesBill(terms, otherYear))
            assertFalse(query, BillSearchMatcher.matchesTextFields(terms, listOf("朋友A", "2019年7月22日")))
        }
        listOf("07-22", "7月22日").forEach { query ->
            val terms = BillSearchMatcher.parseTerms(query)
            assertTrue(BillSearchMatcher.matchesBill(terms, sameDay))
            assertTrue(BillSearchMatcher.matchesBill(terms, otherYear))
        }
    }

    @Test
    fun matchesMultiFieldAndAmountExact() {
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("微信 餐饮 268"), hotpot))
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("聚餐 朋友a 饭店 智记 支出 2026实习 20:18"), hotpot))
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("2026-12-23 ¥268.00"), hotpot))
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("12月23日 微信零钱通 268元"), hotpot))
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("-268"), hotpot))
        assertFalse(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("+268"), hotpot))
    }

    @Test
    fun rejectsSubstringNumericFalsePositive() {
        assertFalse(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("68"), hotpot))
        assertFalse(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("26"), hotpot))
        assertFalse(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("饭店 34"), hotpot))
    }

    @Test
    fun matchesCardLastFourDigits() {
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("6218 AI"), bankCardBill))
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("支付宝 99元"), bankCardBill))
        assertFalse(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("218"), bankCardBill))
    }

    @Test
    fun normalizeFastPath_preservesFullWidthNfkcAndMatchesSyntheticQhseekDataset() {
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("２６８ ＨＯＴ".replace("ＨＯＴ", "海底捞")), hotpot))
        assertTrue(BillSearchMatcher.matchesBill(BillSearchMatcher.parseTerms("６２１８ ａｉ"), bankCardBill))
        val terms = BillSearchMatcher.parseTerms("QHSEEK")
        var hits = 0
        for (i in 0 until 14563) {
            val isSeek = i % 100 == 0
            val bill = BillSearchMatcher.SearchableBill(
                amountCents = 1000L + (i % 2050),
                rootTypeLabel = "支出",
                isExpense = true,
                isIncome = false,
                titleOrMerchant = if (isSeek) "QHSEEK商户$i" else "合成商户${i % 97}",
                note = if (isSeek) "QHSEEK标记-$i" else "日常消费-${i % 31}"
            )
            if (BillSearchMatcher.matchesBill(terms, bill)) hits++
        }
        org.junit.Assert.assertEquals(146, hits)
    }
}

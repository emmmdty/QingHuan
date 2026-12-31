package com.tuanji.bookkeeping.engine.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryCommandParserTest {

    @Test
    fun parsesCategoryAndAccountAndLedgerUpserts() {
        val catCmd = MemoryCommandParser.parse("以后咖啡都记餐饮") as? MemoryCommand.UpsertPreference
        assertNotNull(catCmd)
        assertEquals("咖啡", catCmd!!.subject)
        assertEquals("餐饮", catCmd.targetHint)
        assertNull(catCmd.fieldHint)

        val explicitCatCmd = MemoryCommandParser.parse("以后咖啡分类都记餐饮") as? MemoryCommand.UpsertPreference
        assertNotNull(explicitCatCmd)
        assertEquals("咖啡", explicitCatCmd!!.subject)
        assertEquals("餐饮", explicitCatCmd.targetHint)
        assertEquals(MemoryField.CATEGORY, explicitCatCmd.fieldHint)

        val accCmd = MemoryCommandParser.parse("以后星巴克默认用微信零钱付") as? MemoryCommand.UpsertPreference
        assertNotNull(accCmd)
        assertEquals("星巴克", accCmd!!.subject)
        assertEquals("微信零钱", accCmd.targetHint)
        assertEquals(MemoryField.PAYMENT_ACCOUNT, accCmd.fieldHint)

        val ledgerCmd = MemoryCommandParser.parse("以后出差打车都记到差旅账本") as? MemoryCommand.UpsertPreference
        assertNotNull(ledgerCmd)
        assertEquals("出差打车", ledgerCmd!!.subject)
        assertEquals("差旅账本", ledgerCmd.targetHint)
        assertEquals(MemoryField.LEDGER, ledgerCmd.fieldHint)
    }

    @Test
    fun parsesAliasNormalizationAndUpdates() {
        val aliasCmd = MemoryCommandParser.parse("把星巴克改成咖啡") as? MemoryCommand.UpsertPreference
        assertNotNull(aliasCmd)
        assertEquals("星巴克", aliasCmd!!.subject)
        assertEquals("咖啡", aliasCmd.targetHint)
        assertTrue(aliasCmd.preferAliasIfNoCatalogMatch)

        val explicitAlias = MemoryCommandParser.parse("把老王家简称设为老王面馆") as? MemoryCommand.UpsertPreference
        assertNotNull(explicitAlias)
        assertEquals("老王家", explicitAlias!!.subject)
        assertEquals("老王面馆", explicitAlias.targetHint)
        assertTrue(explicitAlias.explicitAlias)
    }

    @Test
    fun parsesDeleteAndForgetCommands() {
        val delCat = MemoryCommandParser.parse("忘掉瑞幸的分类习惯") as? MemoryCommand.DeleteMemory
        assertNotNull(delCat)
        assertEquals("瑞幸", delCat!!.subject)
        assertEquals(MemoryField.CATEGORY, delCat.fieldHint)

        val delContextual = MemoryCommandParser.parse("别再记这个习惯") as? MemoryCommand.DeleteMemory
        assertNotNull(delContextual)
        assertNull(delContextual!!.subject)

        val delAlias = MemoryCommandParser.parse("删除老王家的别名") as? MemoryCommand.DeleteMemory
        assertNotNull(delAlias)
        assertEquals("老王家", delAlias!!.subject)
        assertTrue(delAlias.aliasOnly)
    }

    @Test
    fun rejectsHighRiskFields() {
        val amountReject = MemoryCommandParser.parse("以后咖啡默认记28元")
        assertTrue(amountReject is MemoryCommand.RejectedHighRisk)

        val directionReject = MemoryCommandParser.parse("以后报销都记成收入")
        assertTrue(directionReject is MemoryCommand.RejectedHighRisk)

        val splitReject = MemoryCommandParser.parse("以后聚餐都自动AA分摊")
        assertTrue(splitReject is MemoryCommand.RejectedHighRisk)
    }

    @Test
    fun doesNotHijackNormalExpensesOrSingleBillEdits() {
        assertNull(MemoryCommandParser.parse("午餐28 咖啡19"))
        assertNull(MemoryCommandParser.parse("把这笔星巴克改成交通"))
        assertNull(MemoryCommandParser.parse("把上一笔金额改成35"))
        assertNull(MemoryCommandParser.parse("瑞幸咖啡28元微信付"))
        assertNull(MemoryCommandParser.parse("这个月花了多少"))
    }

    @Test
    fun privateOrUnsafeInstructionsStayLocalWithoutMutation() {
        for (input in listOf("把退款归到餐饮", "把咖啡改成28元", "以后咖啡都记餐饮还是饮料？",
            "暂停学习记账习惯", "撤销刚才的习惯修改", "以后" + "甲".repeat(10000) + "都记餐饮")) {
            assertTrue(input.take(20), MemoryCommandParser.parse(input) is MemoryCommand.RejectedHighRisk)
        }
    }

    @Test
    fun dictionaryNamesAndDeletionAreNotTruncated() {
        val cmd = MemoryCommandParser.parse("以后打车默认用云闪付") as MemoryCommand.UpsertPreference
        assertEquals("云闪付", cmd.targetHint)
        assertEquals("咖啡", (MemoryCommandParser.parse("清除咖啡的记账习惯") as MemoryCommand.DeleteMemory).subject)
    }
}

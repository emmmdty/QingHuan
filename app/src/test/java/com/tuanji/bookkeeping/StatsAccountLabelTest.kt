package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ui.screens.statsAccountLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsAccountLabelTest {
    @Test
    fun accountNameAlreadyContainingLastFourIsNotRepeated() {
        assertEquals("工商银行储蓄卡(6218)", statsAccountLabel("工商银行储蓄卡(6218)", "6218"))
        assertEquals("工商银行储蓄卡尾号6218", statsAccountLabel("工商银行储蓄卡尾号6218", "6218"))
    }

    @Test
    fun differentDigitsStillAppendTheLastFour() {
        assertEquals("银行卡(1234) · 6218", statsAccountLabel("银行卡(1234)", "6218"))
        assertEquals("银行卡2 · 6218", statsAccountLabel("银行卡2", "6218"))
    }

    @Test
    fun emptyLastFourAndOrdinaryNamesKeepExpectedLabels() {
        assertEquals("微信", statsAccountLabel("微信", ""))
        assertEquals("支付宝 · 1234", statsAccountLabel("支付宝", "1234"))
    }
}

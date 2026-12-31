package com.tuanji.bookkeeping.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.random.Random

class MoneyParserPropertyTest {
    @Test
    fun parseToCents_roundTripsEveryGeneratedAmount() {
        val random = Random(20261222)
        repeat(500) {
            val cents = random.nextLong(1L, 99_999_999_99L)
            val plain = BigDecimal(cents).movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY).toPlainString()
            val result = MoneyParser.parseToCents(plain)
            assertTrue("expected Ok for $plain, got $result", result is MoneyParseResult.Ok)
            assertEquals(cents, (result as MoneyParseResult.Ok).cents)
            assertTrue(MoneyParser.parseToCents("1,234.56") is MoneyParseResult.Rejected)
        }
    }

    @Test
    fun parseToCents_rejectsMoreThanTwoDecimalsOverflowAndNegatives() {
        val random = Random(7)
        repeat(100) {
            val cents = random.nextLong(1L, 10_000_000L)
            val tooPrecise = BigDecimal(cents).movePointLeft(2).toPlainString() +
                random.nextInt(1, 10).toString()
            assertTrue(MoneyParser.parseToCents(tooPrecise) is MoneyParseResult.Rejected)
        }
        assertTrue(MoneyParser.parseToCents("-1.00") is MoneyParseResult.Rejected)
        assertTrue(MoneyParser.parseToCents("99999999999999999999999") is MoneyParseResult.Rejected)
        assertTrue(MoneyParser.parseToCents("") is MoneyParseResult.Rejected)
    }
}

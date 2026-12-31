package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class PaymentAmountParserTest {
    @Test
    fun parsePaymentCents_matchesMoneyParserForCommaAmountsAndRejectsInvalid() {
        val random = Random(1234)
        repeat(300) {
            val cents = random.nextLong(1L, 1_000_000L)
            val plain = "%d.%02d".format(cents / 100, cents % 100)
            val withComma = "%d,%03d.%02d".format(cents / 100_000, (cents / 100) % 1000, cents % 100)
            assertEquals(cents, parsePaymentCents(plain))
            assertEquals(cents, parsePaymentCents(withComma))
            assertEquals(cents, (MoneyParser.parseToCents(plain) as MoneyParseResult.Ok).cents)
        }
        assertNull(parsePaymentCents(""))
        assertNull(parsePaymentCents("0.00"))
        assertNull(parsePaymentCents("-1.00"))
        assertNull(parsePaymentCents("1.234"))
        assertNull(parsePaymentCents("abc"))
    }
}

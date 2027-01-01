package com.tuanji.bookkeeping.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsPeriodTest {
    @Test
    fun leapDayComparisonStopsAtTheSameDayOfThePreviousMonth() {
        val month = StatsPeriod(StatsGranularity.MONTH, 0, LocalDate.of(2024, 2, 29))
        assertEquals(LocalDate.of(2024, 1, 29), month.previousEnd)
        assertEquals(29, month.bucketCount)
        assertEquals(2L, month.average(44))
    }

    @Test
    fun missingOrZeroBaseDoesNotProduceAPercentage() {
        assertNull(AmountChange(10, null).percent)
        assertNull(AmountChange(10, 0).percent)
        assertNull(AmountChange(null, 10).difference)
    }

    @Test
    fun negativeNetBaseKeepsDirectionAndPercentRoundsOnce() {
        assertEquals("0.0", AmountChange(20, 20).percent.toString())
        assertEquals("-33.3", AmountChange(200, 300).percent.toString())
        assertEquals("16.7", AmountChange(350, 300).percent.toString())
        assertEquals("150.0", AmountChange(50, -100).percent.toString())
    }
}

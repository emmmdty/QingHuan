package com.tuanji.bookkeeping.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.Random

class InvariantPropertyTest {
    @Test
    fun splitEqual_alwaysPreservesTotalAndBoundsDifferenceToZeroOrOne() {
        val random = Random(20261222)
        repeat(300) {
            val count = random.nextInt(1, 21)
            val total = count.toLong() + random.nextLong(0L, 500_000L)
            val shares = EventSplitCalculator.splitEqual(total, count)
            assertEquals(count, shares.size)
            assertEquals(total, shares.sum())
            assertTrue("shares must be positive", shares.all { it > 0L })
            val base = total / count
            val remainder = total - base * count
            assertTrue("remainder must be less than participant count and all added to self", remainder in 0 until count)
            assertEquals(base + remainder, shares.first())
            assertEquals(List(count - 1) { base }, shares.drop(1))
        }
    }

    @Test
    fun backupCipher_randomPayloadsRoundTripAndRejectWrongPassword() {
        val random = Random(99)
        repeat(3) { index ->
            val payload = buildString {
                append("payload-$index:")
                repeat(200) { append(('a'.code + random.nextInt(26)).toChar()) }
            }
            val password = "pass-${index}-${random.nextInt(1000, 9999)}"
            val encrypted = BackupCipher.encrypt(payload, password)
            assertTrue(BackupCipher.isEncryptedBackup(encrypted))
            val ok = BackupCipher.decrypt(encrypted, password)
            assertTrue(ok is BackupDecryptResult.Success)
            assertEquals(payload, (ok as BackupDecryptResult.Success).plainText)
            assertTrue(BackupCipher.decrypt(encrypted, "$password-x") is BackupDecryptResult.WrongPassword)
        }
    }

    @Test
    fun calculatorEvaluator_exactDecimalArithmeticAndCounterexamples() {
        // 明确反例：超过两位小数、科学计数法、大额精度边界与非正结果必须被拒绝或保持精确
        assertNull(CalculatorEvaluator.evaluateToCents("10.005"))
        assertNull(CalculatorEvaluator.evaluateToCents("0.009"))
        assertNull(CalculatorEvaluator.evaluateToCents("1e2"))
        assertNull(CalculatorEvaluator.evaluateToCents("100.1+200.2-300.3"))
        assertEquals(10_000_000_000_002L, CalculatorEvaluator.evaluateToCents("100000000000.01+0.01"))
        assertEquals(1999L, CalculatorEvaluator.evaluateToCents("19.990"))

        val random = Random(20261224)
        repeat(300) {
            val termCount = random.nextInt(1, 7)
            var expectedCents = 0L
            val expr = buildString {
                repeat(termCount) { idx ->
                    val term = random.nextLong(1L, 500_000L)
                    val sign = if (idx == 0 || random.nextBoolean()) 1 else -1
                    if (idx > 0) append(if (sign > 0) '+' else '-')
                    append(FormatUtils.formatPlainYuan(term))
                    expectedCents += sign * term
                }
            }
            val actual = CalculatorEvaluator.evaluateToCents(expr)
            if (expectedCents > 0L) {
                assertEquals("expr=$expr", expectedCents, actual)
            } else {
                assertNull("non-positive expr=$expr", actual)
            }
        }
    }

    @Test
    fun formatUtils_parseYuanToCentsExactDecimalAndCounterexamples() {
        assertNull(FormatUtils.parseYuanToCents("19.995"))
        assertNull(FormatUtils.parseYuanToCents("1e2"))
        assertNull(FormatUtils.parseYuanToCents("1e309"))
        assertNull(FormatUtils.parseYuanToCents("NaN"))
        assertNull(FormatUtils.parseYuanToCents("Infinity"))
        assertEquals(1999L, FormatUtils.parseYuanToCents("¥19.990"))
        assertEquals(-5025L, FormatUtils.parseYuanToCents("-50.25"))

        val random = Random(20261225)
        repeat(300) {
            val cents = random.nextLong(-50_000_000L, 50_000_000L)
            val text = FormatUtils.formatPlainYuan(cents)
            assertEquals("text=$text", cents, FormatUtils.parseYuanToCents(text))
        }
    }

    @Test
    fun recurringBillMath_monotonicDueDatesAndUniquePeriodKeys() {
        val random = Random(20261226)
        val cycles = RecurringCycleKind.entries
        repeat(300) {
            val year = random.nextInt(2020, 2028)
            val month = random.nextInt(1, 13)
            val maxDay = YearMonth.of(year, month).lengthOfMonth()
            val day = if (random.nextBoolean()) maxDay else random.nextInt(1, maxDay + 1)
            val anchor = LocalDate.of(year, month, day)
            val cycle = cycles[random.nextInt(cycles.size)]
            val interval = when (cycle) {
                RecurringCycleKind.CUSTOM_DAYS -> random.nextInt(1, 400)
                RecurringCycleKind.YEARLY -> random.nextInt(1, 4)
                else -> random.nextInt(1, 6)
            }
            val upTo = anchor.plusDays(random.nextLong(0L, 1200L))
            val instances = RecurringBillMath.dueInstances(anchor, cycle, interval, upTo)
            assertTrue("bounded by MAX_INSTANCES", instances.size <= RecurringBillMath.MAX_INSTANCES)
            assertTrue("all dueDates <= upTo", instances.all { !it.dueDate.isAfter(upTo) })
            for (i in 1 until instances.size) {
                assertTrue("strictly increasing dueDate", instances[i].dueDate.isAfter(instances[i - 1].dueDate))
            }
            assertEquals("periodKeys must be unique", instances.size, instances.map { it.periodKey }.toSet().size)
            val next = RecurringBillMath.nextDueDateAfter(anchor, cycle, interval, upTo)
            assertTrue("nextDueDateAfter must be strictly after upTo", next.isAfter(upTo))
        }
    }

    @Test
    fun budgetMath_conservationAndMonotonicStatus() {
        val random = Random(20261227)
        val today = LocalDate.of(2026, 12, 15)
        val month = YearMonth.of(2026, 12)
        repeat(300) {
            val budget = random.nextLong(1L, 10_000_000L)
            val spentA = random.nextLong(-50_000L, budget * 2)
            val spentB = spentA + random.nextLong(0L, 500_000L)
            val pA = BudgetMath.progress(budget, spentA, today, month)
            val pB = BudgetMath.progress(budget, spentB, today, month)
            assertNotNull(pA)
            assertNotNull(pB)
            pA!!
            pB!!
            assertEquals(budget, pA.spentCents + pA.remainingCents)
            assertEquals(pA.remainingCents < 0L, pA.overBudget)
            assertTrue(pA.ratio in 0f..1f)
            assertTrue("ratio monotonic", pB.ratio >= pA.ratio)
            assertTrue("status monotonic", pB.status.ordinal >= pA.status.ordinal)
        }
    }
}

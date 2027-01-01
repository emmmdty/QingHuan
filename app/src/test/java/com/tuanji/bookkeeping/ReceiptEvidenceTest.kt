package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiRawDraft
import com.tuanji.bookkeeping.ai.AiStructuredResponse
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.ai.ReceiptEvidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptEvidenceTest {
    private val today = "2026-12-26"

    private fun check(total: String, stamp: String = "", amount: Double = 194.59, parts: List<Double> = listOf(100.0, 94.59)) =
        ReceiptEvidence.check(
            AiStructuredResponse(drafts = listOf(AiRawDraft(amountYuan = amount)),
                receiptTotalLine = total, receiptDateLine = stamp, receiptAmounts = parts),
            listOf(AiTransactionDraft("test", amountYuan = amount)), today
        )

    @Test
    fun itemPricesDiscountsMissingTotalsAndMismatchesRequireReview() {
        for (line in listOf("", "实付 ¥194.59", "优惠 ¥194.59", "商品小计 ¥195.79", "实付合计 ¥195.79")) {
            val pending = check(line)
            assertTrue(pending.reviewReason.isNotBlank())
            assertEquals(pending, AiDraftPayloadCodec.decode(AiDraftPayloadCodec.encode(pending)))
        }
    }

    @Test
    fun receiptTimestampOverridesTodayButProductionAndInvalidDatesDoNot() {
        val payload = check("实付合计 ¥194.59", "下单时间 2026-06-13 17:03:23")
        assertEquals("", payload.reviewReason)
        assertEquals("2026-06-13", payload.drafts.single().occurredDate)
        assertEquals("17:03:23", payload.drafts.single().occurredTime)
        for (stamp in listOf("生产日期 2026-11-25", "支付时间 2026-02-30", "下单时间 2026-06-13 24:11")) {
            assertTrue(check("实付款 ¥194.59", stamp).reviewReason.isNotBlank())
        }
        assertEquals("", check("共4件商品 实付：￥36.95(免运费)", amount = 36.95, parts = listOf(9.98, 3.99, 3.99, 18.99)).reviewReason)
    }

    @Test
    fun misreadTotalDoesNotPassWhenDraftRepeatsTheSameMistake() {
        val prices = listOf(9.98, 3.99, 3.99, 18.99)
        assertTrue(check("共4件商品 实付 ¥86.95", amount = 86.95, parts = prices).reviewReason.isNotBlank())
        assertTrue(check("共4件商品 实付 ¥86.95", amount = 86.95, parts = listOf(86.95)).reviewReason.isNotBlank())
        assertTrue(check("实付合计 ¥194.59", parts = emptyList()).reviewReason.isNotBlank())
        assertEquals("", check("实付款 ¥29.18", amount = 29.18, parts = listOf(2.52, 16.47, 4.73, 4.46, 1.0)).reviewReason)
        assertEquals("", check("实付款 ¥29.18", amount = 29.18, parts = listOf(45.7, -5.52, -11.0)).reviewReason)
    }

    @Test
    fun orderDateSurvivesLabelSpacingAndReviewDoesNotReplaceAnOlderCandidate() {
        val response = AiStructuredResponse(
            drafts = listOf(AiRawDraft(amountYuan = 20.0, occurredDate = "2025-07-11", occurredTime = "09:15")),
            receiptTotalLine = "实付款 ¥20", receiptAmounts = listOf(12.0, 8.0)
        )
        val drafts = listOf(AiTransactionDraft("test", amountYuan = 20.0))
        for (stamp in listOf("下单时间 ： 2025-07-11 09：15", "支付时间2025-07-1109:15", "2025-07-11T09:15")) {
            val checked = ReceiptEvidence.check(response.copy(receiptDateLine = stamp), drafts, today)
            assertEquals("", checked.reviewReason)
            assertEquals("2025-07-11", checked.drafts.single().occurredDate)
            assertEquals("09:15", checked.drafts.single().occurredTime)
        }
        val pending = ReceiptEvidence.check(response.copy(receiptDateLine = "未读清"), drafts, today)
        assertTrue(pending.reviewReason.isNotBlank())
        assertEquals("2025-07-11", pending.drafts.single().occurredDate)
        assertEquals("09:15", pending.drafts.single().occurredTime)
    }

    @Test
    fun longReceiptKeepsReadableWidthWithinPixelBudget() {
        assertEquals(2, ReceiptEvidence.sampleSize(1152, 6192))
        assertEquals(4, ReceiptEvidence.sampleSize(4000, 6000))
        assertEquals(1, ReceiptEvidence.sampleSize(800, 1800))
    }
}

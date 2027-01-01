package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.ai.AiProtocolCodec
import com.tuanji.bookkeeping.data.model.RootType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI 返回协议的宽松解析：纯 JVM 逻辑，不依赖网络或 Android。 */
class AiProtocolRegressionTest {

    @Test
    fun parseStructured_extractsJsonFromProseAndKeepsDrafts() {
        val raw = """
            好的，我已经理解你的账单。
            ```json
            {"action":"create_drafts","reply":"已生成两笔草稿","drafts":[
              {"rootType":"EXPENSE","amountYuan":36.5,"categoryName":"奶茶咖啡","merchant":"奶茶店","occurredDate":"2026-12-19"},
              {"rootType":"INCOME","amountYuan":100.0,"categoryName":"工资薪水"}
            ],"unknownField":123}
            ```
            请确认后入账。
        """.trimIndent()

        val parsed = AiProtocolCodec.parseStructured(raw)
        assertEquals("create_drafts", parsed?.action)
        assertEquals("已生成两笔草稿", parsed?.reply)
        assertEquals(2, parsed?.drafts?.size)
        assertEquals(RootType.EXPENSE.name, parsed?.drafts?.first()?.rootType)
        assertEquals(36.5, parsed?.drafts?.first()?.amountYuan ?: 0.0, 0.0001)
        assertEquals("奶茶咖啡", parsed?.drafts?.first()?.categoryName)
        assertEquals("2026-12-19", parsed?.drafts?.first()?.occurredDate)
        assertEquals(RootType.INCOME.name, parsed?.drafts?.last()?.rootType)
    }

    @Test
    fun parseStructured_handlesChatOnlyResponse() {
        val parsed = AiProtocolCodec.parseStructured(
            """前言 {"action":"chat","reply":"本月餐饮支出最多","drafts":[]} 后记"""
        )
        assertEquals("chat", parsed?.action)
        assertEquals("本月餐饮支出最多", parsed?.reply)
        assertTrue(parsed?.drafts.isNullOrEmpty())
    }

    @Test
    fun parseStructured_returnsNullForMissingOrBrokenJson() {
        assertNull(AiProtocolCodec.parseStructured(""))
        assertNull(AiProtocolCodec.parseStructured("没有 JSON 的纯文本回复"))
        assertNull(AiProtocolCodec.parseStructured("{ this is not json }"))
        assertNull(AiProtocolCodec.parseStructured("}{"))
    }

    @Test
    fun legacyDraftPayload_decodesWithDefaultsForNewFields() {
        // A04 旧消息兼容样例：旧版本保存的 payloadJson 没有 revision/savedStableUid 等字段。
        val legacyJson = """
            {"drafts":[{
              "draftId":"legacy-1","rootType":"EXPENSE","amountYuan":18.0,
              "categoryName":"三餐正餐","ledgerNames":["日常账本"],"merchant":"老王家",
              "platformName":"","paymentAccountName":"","personName":"","note":"午饭",
              "occurredDate":"2026-12-19","saved":true,"savedTransactionId":7
            }]}
        """.trimIndent()
        val payload = Json { ignoreUnknownKeys = true; encodeDefaults = true }
            .decodeFromString<AiDraftPayload>(legacyJson)
        val draft = payload.drafts.single()
        assertEquals("legacy-1", draft.draftId)
        assertEquals(1, draft.revision)
        assertNull(draft.savedTxSignature)
        assertNull(draft.savedLedgerEpoch)
        assertNull(draft.savedStableUid)
        assertEquals(7L, draft.savedTransactionId)
        assertTrue(draft.saved)
    }

    @Test
    fun parseStructured_rejectsNonNumericAmount() {
        // 宽松解析允许数字字符串，但绝不是数字的内容必须整条失败，不能静默变成 0 入账。
        val coerced = AiProtocolCodec.parseStructured(
            """{"action":"create_drafts","drafts":[{"amountYuan":"36.5"}]}"""
        )
        assertEquals(36.5, coerced?.drafts?.first()?.amountYuan ?: 0.0, 0.0001)
        assertNull(
            AiProtocolCodec.parseStructured(
                """{"action":"create_drafts","drafts":[{"amountYuan":"abc"}]}"""
            )
        )
    }
}

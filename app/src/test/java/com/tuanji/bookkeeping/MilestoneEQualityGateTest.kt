package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.ai.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiMemoryActionMeta
import com.tuanji.bookkeeping.ai.AiPromptBuilder
import com.tuanji.bookkeeping.ai.AiPromptCatalogs
import com.tuanji.bookkeeping.ai.AiSendScopes
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.ai.AiUsageMetrics
import com.tuanji.bookkeeping.ai.AiUsageParser
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BackupCategoryDto
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.BackupTransactionDto
import com.tuanji.bookkeeping.data.repository.TuanJiBackupPayload
import com.tuanji.bookkeeping.domain.BackupCipher
import com.tuanji.bookkeeping.domain.BackupDecryptResult
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.EventSplitCalculator
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPageSnapshot
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPaymentParser
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCaptureParser
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationSnapshot
import com.tuanji.bookkeeping.engine.memory.MemoryCommand
import com.tuanji.bookkeeping.engine.memory.MemoryCommandParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Milestone E 最终质量门禁补强测试：
 * 覆盖恶意/畸形 CSV、加密备份单字节篡改与结构异常、超长/注入记忆指令隔离、
 * Token 累加溢出饱和与非标量 JSON、20 人分摊守恒与支付/通知解析负面模糊输入。
 */
class MilestoneEQualityGateTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun adversarialCsvCells_formulaPrefixesZeroAndNegativeAmountsStaySafe() {
        val bom = "\uFEFF"
        val csv = buildString {
            append(bom)
            append("日期时间,收支类型,金额(元),商户,备注,记录ID,冲减自ID\r\n")
            append("2026-12-25 10:00:00,支出,12.34,=SUM(A1),@cmd|'+calc,101,\r\n")
            append("2026-12-25 10:05:00,支出,0,零元店,零元行,102,\r\n")
            append("2026-12-25 10:10:00,支出,-50,负额店,负额行,103,\r\n")
            append("2026-12-25 10:15:00,支出,NaN,坏额店,非数字,104,\r\n")
            append("2026-12-25 10:20:00,支出,999999999999999999,溢出店,超大金额,105,\r\n")
        }
        val parsed = ExternalBillImporter.parseCsv(
            rawText = csv,
            preferredSource = BillImportSource.GENERIC,
            categories = listOf(
                CategoryEntity(id = 1, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "food", colorHex = 0xFFFF8A65)
            ),
            accounts = emptyList(),
            platforms = emptyList()
        )
        assertNull(parsed.errorMessage)
        // 合法正额与银行常见负号支出行(-50 -> 5000分)进入预览，零/NaN/溢出全部跳过不崩溃
        assertEquals(2, parsed.items.size)
        assertEquals(listOf(1_234L, 5_000L), parsed.items.map { it.amountCents })
        assertTrue(parsed.items.all { it.amountCents > 0L })
        assertEquals(3, parsed.skippedCount)
        // 指纹跨次解析严格确定
        val parsedAgain = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, emptyList(), emptyList(), emptyList())
        assertEquals(
            parsed.items.map { BillFingerprint.compute(it) },
            parsedAgain.items.map { BillFingerprint.compute(it) }
        )

        // 未闭合引号 CSV 返回可读错误提示，不崩溃也不吞半截行
        val unclosedCsv = "日期时间,收支类型,金额(元),商户\r\n2026-12-25 10:00:00,支出,12.34,\"未闭合商户"
        val unclosedRes = ExternalBillImporter.parseCsv(unclosedCsv, BillImportSource.GENERIC, emptyList(), emptyList(), emptyList())
        assertTrue(unclosedRes.items.isEmpty())
        assertTrue(unclosedRes.errorMessage?.contains("引号") == true)
    }

    @Test
    fun backupCipher_tamperTruncationAndBadIterationsRejected() {
        val plain = """{"schemaVersion":2,"transactions":[{"id":1,"amountCents":500}]}"""
        val encrypted = BackupCipher.encrypt(plain, "GatePass#2026")
        assertTrue(BackupCipher.isEncryptedBackup(encrypted))

        // 1. 错误密码
        assertTrue(BackupCipher.decrypt(encrypted, "WrongPass#999") is BackupDecryptResult.WrongPassword)

        // 2. 截断密文
        val truncated = encrypted.dropLast(12)
        val truncRes = BackupCipher.decrypt(truncated, "GatePass#2026")
        assertTrue(truncRes is BackupDecryptResult.Incomplete || truncRes is BackupDecryptResult.Corrupted)

        // 3. 单字节篡改 data 载荷 -> SHA-256 或 GCM 必须拒绝
        val lines = encrypted.lines().toMutableList()
        val dataIdx = lines.indexOfFirst { it.startsWith("data=") }
        assertTrue(dataIdx >= 0)
        val rawData = lines[dataIdx].removePrefix("data=")
        val flippedChar = if (rawData.first() == 'A') 'B' else 'A'
        lines[dataIdx] = "data=$flippedChar${rawData.drop(1)}"
        val tampered = lines.joinToString("\n")
        val tamperRes = BackupCipher.decrypt(tampered, "GatePass#2026")
        assertFalse(tamperRes is BackupDecryptResult.Success)

        // 4. 非法 KDF 迭代次数（过低或过高）必须拒绝
        val badIterLow = encrypted.replace(Regex("iterations=\\d+"), "iterations=100")
        assertTrue(BackupCipher.decrypt(badIterLow, "GatePass#2026") is BackupDecryptResult.Corrupted)
        val badIterHigh = encrypted.replace(Regex("iterations=\\d+"), "iterations=99999999")
        assertTrue(BackupCipher.decrypt(badIterHigh, "GatePass#2026") is BackupDecryptResult.Corrupted)
    }

    @Test
    fun backupValidator_rejectsSelfOffsetOverRefundAndNegativeAmount() {
        val baseCats = listOf(BackupCategoryDto(1L, "EXPENSE", null, "餐饮美食", "food", 0xFFFF8A65))

        // 负金额拒绝
        val negativeTx = BackupTransactionDto(
            id = 1L, rootType = "EXPENSE", amountCents = -100L, categoryId = 1L, occurredAtMillis = 1_700_000_000_000L
        )
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(TuanJiBackupPayload(schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION, categories = baseCats, transactions = listOf(negativeTx)))
        }

        // 自引用冲减拒绝
        val selfOffset = BackupTransactionDto(
            id = 1L, rootType = "EXPENSE", amountCents = 1000L, categoryId = 1L, occurredAtMillis = 1_700_000_000_000L,
            offsetTargetId = 1L, offsetKind = "REFUND"
        )
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(TuanJiBackupPayload(schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION, categories = baseCats, transactions = listOf(selfOffset)))
        }

        // 累计有效冲减超过原支出拒绝
        val orig = BackupTransactionDto(id = 10L, rootType = "EXPENSE", amountCents = 1000L, categoryId = 1L, occurredAtMillis = 1_700_000_000_000L)
        val ref1 = BackupTransactionDto(id = 11L, rootType = "EXPENSE", amountCents = 600L, categoryId = 1L, occurredAtMillis = 1_700_000_001_000L, offsetTargetId = 10L, offsetKind = "REFUND")
        val ref2 = BackupTransactionDto(id = 12L, rootType = "EXPENSE", amountCents = 500L, categoryId = 1L, occurredAtMillis = 1_700_000_002_000L, offsetTargetId = 10L, offsetKind = "REFUND")
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.validate(TuanJiBackupPayload(schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION, categories = baseCats, transactions = listOf(orig, ref1, ref2)))
        }
    }

    @Test
    fun memoryCommands_longInputAndPromptInjectionStaySafeAndIsolated() {
        // 超长带习惯词输入在进入正则前直接被本地拦下，既不触发回溯也不外发在线模型
        val hugeInput = "以后" + "咖啡".repeat(200) + "都记奶茶咖啡"
        assertTrue(MemoryCommandParser.parse(hugeInput) is MemoryCommand.RejectedHighRisk)

        // 含注入字符的记忆指令轮次被严格排除在在线历史与提示词之外
        val injectedMsg = "以后\"; DROP TABLE transactions; --都记奶茶咖啡"
        val meta = AiDraftPayloadCodec.encodeTextMeta(
            AiTextMessagePayload(memoryAction = AiMemoryActionMeta(summary = "已记住习惯", undoToken = "u1"))
        )
        val history = AiChatHistoryFilter.buildOnlineHistory(
            listOf(
                AiChatMessageEntity(id = 1, sessionId = 1, role = ChatRole.USER, content = injectedMsg, payloadType = ChatPayloadType.TEXT),
                AiChatMessageEntity(id = 2, sessionId = 1, role = ChatRole.ASSISTANT, content = "已记住习惯", payloadType = ChatPayloadType.TEXT, payloadJson = meta),
                AiChatMessageEntity(id = 3, sessionId = 1, role = ChatRole.USER, content = "午饭28", payloadType = ChatPayloadType.TEXT)
            )
        )
        assertEquals(1, history.size)
        assertEquals("午饭28", history.single().text)

        val prompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-26", AiSendScopes.defaults(), AiPromptCatalogs())
        assertFalse(prompt.contains("DROP TABLE"))
    }

    @Test
    fun tokenUsage_extremeOverflowAndNonScalarJsonDegradeSafely() {
        val weirdJson = """
            {
              "prompt_tokens": [1, 2, 3],
              "completion_tokens": {"nested": 5},
              "total_tokens": true,
              "cost": "1e309",
              "opencode": { "list_cost": "Infinity", "tokens": { "input": "bad" } }
            }
        """.trimIndent()
        val parsed = AiUsageParser.parseOpenAiUsage(json.parseToJsonElement(weirdJson).jsonObject, modelId = "weird", latencyMs = 500L)
        assertFalse(parsed.usageReported)
        assertEquals(0, parsed.safeTotalTokens)
        assertFalse(parsed.hasExplicitCostEstimate)

        // 极大用量累加饱和，不回绕成负数
        val huge = AiUsageMetrics(
            promptTokens = Int.MAX_VALUE - 10,
            cachedTokens = 100,
            completionTokens = 1_000,
            totalTokens = Int.MAX_VALUE - 5,
            usageReported = true,
            modelId = "huge-model",
            latencyMs = 100L
        )
        val msgs = listOf(1L, 2L).map { id ->
            AiChatMessageEntity(
                id = id,
                sessionId = 1,
                role = ChatRole.ASSISTANT,
                content = "ok",
                payloadType = ChatPayloadType.TEXT,
                payloadJson = AiDraftPayloadCodec.encodeTextMeta(AiTextMessagePayload(usage = huge))
            )
        }
        val summary = AiUsageParser.summarizeSessionUsage(msgs)
        assertTrue("totalTokens 不得溢出为负数", summary.totalTokens >= 0)
        assertTrue("promptTokens 不得溢出为负数", summary.promptTokens >= 0)
    }

    @Test
    fun eventSplit_twentyParticipantsConservesExactTotal() {
        for (total in listOf(20L, 21L, 999L, 100_001L, 9_999_999L)) {
            val shares = EventSplitCalculator.splitEqual(total, 20)
            assertEquals(20, shares.size)
            assertEquals(total, shares.sum())
            assertTrue(shares.all { it > 0L })
        }
    }

    @Test
    fun paymentAndNotificationParsers_adversarialFailureAndNoiseNeverBook() {
        val notifPolicy = NotificationCapturePolicy(
            enabled = true,
            allowedPackages = setOf("com.tencent.mm")
        )
        val accPolicy = AccessibilityCapturePolicy(
            enabled = true,
            allowedPackages = setOf("com.tencent.mm")
        )
        val noiseSamples = listOf(
            "" to "",
            "微信支付" to "验证码：839201，5分钟内有效",
            "微信支付" to "支付失败，余额不足，应还 ¥128.00",
            "支付宝" to "已取消订单 ¥59.90，原价 ¥99.00",
            "招商银行" to "您尾号1234信用卡本月应还总额 8888.00 元，请按时还款",
            "微信支付" to "交易退款成功 ¥32.50 已原路退回",
            "支付宝" to "密码输入错误，请重试 123456"
        )
        for ((title, body) in noiseSamples) {
            val notif = NotificationCaptureParser.parse(
                snapshot = NotificationSnapshot(
                    packageName = "com.tencent.mm",
                    appLabel = "微信",
                    title = title,
                    text = body,
                    postedAtMillis = 1_700_000_000_000L
                ),
                policy = notifPolicy
            )
            assertFalse("不应误捕获噪音/失败通知: $body", notif.accepted)

            val acc = AccessibilityPaymentParser.parse(
                snapshot = AccessibilityPageSnapshot(
                    packageName = "com.tencent.mm",
                    appLabel = "微信",
                    visibleTexts = listOf(title, body),
                    capturedAtMillis = 1_700_000_000_000L
                ),
                policy = accPolicy
            )
            assertFalse("不应误捕获噪音/失败页面: $body", acc.accepted)
        }

        // 未启用或未在白名单内的包即使包含真实支付成功文案也必须被拒
        val blockedNotif = NotificationCaptureParser.parse(
            snapshot = NotificationSnapshot(
                packageName = "com.evil.unlisted",
                appLabel = "未知应用",
                title = "微信支付",
                text = "已支付¥66.00，收款方星巴克",
                postedAtMillis = 1_700_000_000_000L
            ),
            policy = notifPolicy
        )
        assertFalse(blockedNotif.accepted)

        val disabledAcc = AccessibilityPaymentParser.parse(
            snapshot = AccessibilityPageSnapshot(
                packageName = "com.tencent.mm",
                appLabel = "微信",
                visibleTexts = listOf("支付成功", "实付 ¥66.00", "星巴克"),
                capturedAtMillis = 1_700_000_000_000L
            ),
            policy = AccessibilityCapturePolicy(enabled = false, allowedPackages = setOf("com.tencent.mm"))
        )
        assertFalse(disabledAcc.accepted)
    }
}

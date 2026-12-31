package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.repository.BackupAttachmentDto
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.BackupTransactionDto
import com.tuanji.bookkeeping.data.repository.TuanJiBackupPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数据层纯逻辑回归：不依赖 Android / Room，只验证备份文本的格式与校验约束。
 * 附件文件字节的往返见 app/src/androidTest 下的仪器化测试。
 */
class DataLayerRegressionTest {

    private fun txWithAttachment(
        fileName: String,
        base64: String = "aGVsbG8=",
        deleted: Long? = null
    ) = BackupTransactionDto(
        id = 1L,
        rootType = "EXPENSE",
        amountCents = 1_234L,
        categoryId = 11L,
        occurredAtMillis = 1_700_000_000_000L,
        merchant = "测试商户",
        deletedAtMillis = deleted,
        attachments = listOf(BackupAttachmentDto(fileName = fileName, caption = "小票", base64 = base64))
    )

    private fun payloadOf(vararg txs: BackupTransactionDto) = TuanJiBackupPayload(
        schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION,
        transactions = txs.toList()
    )

    @Test
    fun backupJson_roundTripPreservesAttachmentBytesAndRecycleState() {
        val original = payloadOf(txWithAttachment("receipt.jpg", deleted = 1_700_000_100_000L))
        val json = BackupManager.parseAndValidate(encode(original))

        val dto = json.transactions.single()
        assertEquals("receipt.jpg", dto.attachments.single().fileName)
        assertEquals("aGVsbG8=", dto.attachments.single().base64)
        assertEquals(1_700_000_100_000L, dto.deletedAtMillis)
    }

    @Test
    fun backupValidation_rejectsPathTraversalInAttachmentFileName() {
        val bad = payloadOf(txWithAttachment("../secret.txt"))
        val err = assertThrows(IllegalArgumentException::class.java) { BackupManager.validate(bad) }
        assertTrue(err.message.orEmpty().contains("附件文件名无效"))
    }

    @Test
    fun backupValidation_rejectsCorruptAttachmentBase64() {
        val bad = payloadOf(txWithAttachment("receipt.jpg", base64 = "@@@not-base64@@@"))
        val err = assertThrows(IllegalArgumentException::class.java) { BackupManager.validate(bad) }
        assertTrue(err.message.orEmpty().contains("Base64"))
    }

    @Test
    fun backupValidation_rejectsMissingAttachmentData() {
        val bad = payloadOf(txWithAttachment("receipt.jpg", base64 = ""))
        val err = assertThrows(IllegalArgumentException::class.java) { BackupManager.validate(bad) }
        assertTrue(err.message.orEmpty().contains("缺少文件数据"))
    }

    @Test
    fun encryptedBackup_rejectsWrongPasswordAndTruncationBeforeParsing() {
        val json = encode(payloadOf(txWithAttachment("receipt.jpg")))
        val encrypted = BackupManager.encodeEncryptedBackup(json, "secret123")
        assertEquals(json, BackupManager.decodeImportText(encrypted, "secret123"))
        val wrong = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.decodeImportText(encrypted, "wrong999")
        }
        assertTrue(wrong.message.orEmpty().contains("密码错误"))
        val missingPassword = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.decodeImportText(encrypted, null)
        }
        assertTrue(missingPassword.message.orEmpty().contains("请输入备份密码"))
        val truncated = encrypted.lines().filterNot { it.startsWith("data=") }.joinToString("\n")
        val incomplete = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.decodeImportText(truncated, "secret123")
        }
        assertTrue(incomplete.message.orEmpty().contains("不完整"))
        // 明文 JSON 仍可经风险确认后显式恢复
        assertEquals(json, BackupManager.decodeImportText(json, null))
    }

    private fun encode(payload: TuanJiBackupPayload): String =
        kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(payload)
}

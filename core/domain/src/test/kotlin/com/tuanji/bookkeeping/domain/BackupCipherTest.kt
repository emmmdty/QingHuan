package com.tuanji.bookkeeping.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCipherTest {

    @Test
    fun encryptDecrypt_roundTripAndNotPlaintext() {
        val plain = """{"schemaVersion":2,"note":"完整账单"}"""
        val encrypted = BackupCipher.encrypt(plain, "secret123")
        assertTrue(BackupCipher.isEncryptedBackup(encrypted))
        // 经 Windows 文本工具转存为 CRLF 后仍应识别为加密信封，而不是误当明文 JSON。
        assertTrue(BackupCipher.isEncryptedBackup(encrypted.replace("\n", "\r\n")))
        assertTrue(encrypted.startsWith(BackupCipher.MAGIC))
        assertFalse(encrypted.contains("schemaVersion"))
        val result = BackupCipher.decrypt(encrypted, "secret123")
        assertTrue(result is BackupDecryptResult.Success)
        assertEquals(plain, (result as BackupDecryptResult.Success).plainText)
    }

    @Test
    fun wrongPassword_isDistinctFromCorruptedAndIncomplete() {
        val encrypted = BackupCipher.encrypt("payload", "secret123")
        val wrong = BackupCipher.decrypt(encrypted, "wrong999")
        assertTrue(wrong is BackupDecryptResult.WrongPassword)

        val truncated = encrypted.lineSequence().filter { !it.startsWith("data=") }.joinToString("\n")
        assertTrue(BackupCipher.decrypt(truncated, "secret123") is BackupDecryptResult.Incomplete)

        val lines = encrypted.trim().split('\n')
        val dataLine = lines.first { it.startsWith("data=") }
        val tamperedData = dataLine.dropLast(4) + "AAAA"
        val tampered = lines.map { if (it == dataLine) tamperedData else it }.joinToString("\n")
        assertTrue(BackupCipher.decrypt(tampered, "secret123") is BackupDecryptResult.Incomplete)

        val tamperedShaLine = lines.first { it.startsWith("cipherSha256=") }
        val badSha = lines.map { line ->
            if (line == tamperedShaLine) "cipherSha256=" + "0".repeat(64) else line
        }.joinToString("\n")
        assertTrue(BackupCipher.decrypt(badSha, "secret123") is BackupDecryptResult.Incomplete)
    }

    @Test
    fun shortPassword_andEmptyInputAreRejected() {
        val short = runCatching { BackupCipher.encrypt("x", "123") }
        assertTrue(short.isFailure)
        // 纯空白 6 位也不能加密，否则恢复端按空白丢弃后永远无法输入同一密码
        assertTrue(runCatching { BackupCipher.encrypt("x", "      ") }.isFailure)
        assertTrue(BackupCipher.decrypt("", "secret123") is BackupDecryptResult.Incomplete)
        assertTrue(BackupCipher.decrypt("not-a-backup", "secret123") is BackupDecryptResult.Corrupted)
    }
}

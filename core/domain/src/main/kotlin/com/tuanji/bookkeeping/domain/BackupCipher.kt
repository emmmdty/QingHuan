package com.tuanji.bookkeeping.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

sealed interface BackupDecryptResult {
    data class Success(val plainText: String) : BackupDecryptResult
    data class WrongPassword(val message: String = "备份密码错误") : BackupDecryptResult
    data class Incomplete(val message: String = "备份文件不完整或已中断，请重新导出") : BackupDecryptResult
    data class Corrupted(val message: String = "备份文件已损坏或格式不受支持") : BackupDecryptResult
}

/**
 * 换机加密备份信封：密码经 PBKDF2-HMAC-SHA256 派生 AES-256 密钥，AES-GCM 加密并认证明文。
 * 纯 Kotlin/JVM 实现，不依赖 Android Keystore，便于换机导入与单测；错误密码与截断/损坏可区分。
 *
 * 信封（UTF-8 文本，逐行 key=value）：
 * TJBACKUP1
 * version=1
 * kdf=PBKDF2WithHmacSHA256
 * iterations=120000
 * salt=<base64>
 * iv=<base64>
 * cipherLength=<字节数>
 * cipherSha256=<密文字节 SHA-256>
 * verifier=<HMAC-SHA256(派生密钥, verifier 标签)>
 * data=<base64 密文（含 GCM tag）>
 */
object BackupCipher {
    const val MAGIC = "TJBACKUP1"
    const val VERSION = 1
    const val DEFAULT_ITERATIONS = 120_000
    const val MIN_PASSWORD_LENGTH = 6
    private const val KDF = "PBKDF2WithHmacSHA256"
    private const val VERIFIER_LABEL = "tjbak-key-verifier-v1"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    fun isEncryptedBackup(rawText: String): Boolean {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trim()
        return normalized == MAGIC || normalized.startsWith("$MAGIC\n")
    }

    fun encrypt(plainText: String, password: String): String {
        require(password.isNotBlank() && password.length >= MIN_PASSWORD_LENGTH) {
            "备份密码至少 $MIN_PASSWORD_LENGTH 位且不能为空白"
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val key = deriveKey(password, salt, DEFAULT_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val verifier = hmac(key, VERIFIER_LABEL.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return buildString {
            appendLine(MAGIC)
            appendLine("version=$VERSION")
            appendLine("kdf=$KDF")
            appendLine("iterations=$DEFAULT_ITERATIONS")
            appendLine("salt=${encoder.encodeToString(salt)}")
            appendLine("iv=${encoder.encodeToString(iv)}")
            appendLine("cipherLength=${encrypted.size}")
            appendLine("cipherSha256=${sha256Hex(encrypted)}")
            appendLine("verifier=${encoder.encodeToString(verifier)}")
            appendLine("data=${encoder.encodeToString(encrypted)}")
        }
    }

    fun decrypt(envelopeText: String, password: String): BackupDecryptResult {
        val normalized = envelopeText.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return BackupDecryptResult.Incomplete("备份文件为空或不完整")
        val lines = normalized.split('\n')
        if (lines.firstOrNull() != MAGIC) return BackupDecryptResult.Corrupted("不是有效的加密备份文件")
        if (lines.size < 10) return BackupDecryptResult.Incomplete()
        val fields = LinkedHashMap<String, String>()
        for (line in lines.drop(1)) {
            val idx = line.indexOf('=')
            if (idx <= 0) return BackupDecryptResult.Incomplete()
            fields[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
        }
        if (fields["version"] != VERSION.toString() || fields["kdf"] != KDF) {
            return BackupDecryptResult.Corrupted("备份文件版本或加密格式不受支持")
        }
        val iterations = fields["iterations"]?.toIntOrNull()
            ?: return BackupDecryptResult.Incomplete()
        if (iterations !in 10_000..1_000_000) return BackupDecryptResult.Corrupted()
        val salt = decodeBase64(fields["salt"]) ?: return BackupDecryptResult.Incomplete()
        val iv = decodeBase64(fields["iv"]) ?: return BackupDecryptResult.Incomplete()
        val expectedLength = fields["cipherLength"]?.toIntOrNull() ?: return BackupDecryptResult.Incomplete()
        val expectedSha = fields["cipherSha256"]?.takeIf { it.length == 64 } ?: return BackupDecryptResult.Incomplete()
        val verifier = decodeBase64(fields["verifier"]) ?: return BackupDecryptResult.Incomplete()
        val encrypted = decodeBase64(fields["data"]) ?: return BackupDecryptResult.Incomplete()
        if (encrypted.size != expectedLength || sha256Hex(encrypted) != expectedSha) {
            return BackupDecryptResult.Incomplete()
        }
        if (salt.size != SALT_BYTES || iv.size != IV_BYTES) return BackupDecryptResult.Corrupted()

        val key = deriveKey(password, salt, iterations)
        val actualVerifier = hmac(key, VERIFIER_LABEL.toByteArray(Charsets.UTF_8))
        if (!MessageDigest.isEqual(actualVerifier, verifier)) {
            return BackupDecryptResult.WrongPassword()
        }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(encrypted)
            BackupDecryptResult.Success(String(plain, Charsets.UTF_8))
        } catch (err: AEADBadTagException) {
            BackupDecryptResult.Corrupted()
        } catch (err: Exception) {
            BackupDecryptResult.Corrupted()
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun decodeBase64(raw: String?): ByteArray? {
        if (raw.isNullOrBlank()) return null
        return runCatching { Base64.getDecoder().decode(raw) }.getOrNull()
    }
}

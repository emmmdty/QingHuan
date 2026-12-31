package com.tuanji.bookkeeping.data.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Pure JVM salted PBKDF2-HMAC-SHA256 PIN hashing and constant-time verification.
 * Stored format: "v1:<iterations>:<saltHex>:<hashHex>"
 */
object PinHash {
    private const val VERSION = "v1"
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private val PIN_REGEX = Regex("^\\d{4,6}$")

    fun isValidPinFormat(pin: String): Boolean = PIN_REGEX.matches(pin)

    fun hashPin(pin: String, salt: ByteArray = randomSalt()): String {
        require(isValidPinFormat(pin)) { "PIN 需为 4 至 6 位数字" }
        val derived = derive(pin, salt, ITERATIONS)
        return "$VERSION:$ITERATIONS:${salt.toHex()}:${derived.toHex()}"
    }

    fun verifyPin(pin: String, encoded: String): Boolean {
        if (!isValidPinFormat(pin) || encoded.isBlank()) return false
        val parts = encoded.split(":")
        if (parts.size != 4 || parts[0] != VERSION) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it >= 10_000 } ?: return false
        val salt = hexToBytes(parts[2]) ?: return false
        val expected = hexToBytes(parts[3]) ?: return false
        val actual = derive(pin, salt, iterations)
        return MessageDigest.isEqual(actual, expected)
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun randomSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return runCatching {
            ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }
}

package com.tuanji.bookkeeping.data.security

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit

/**
 * Stores the salted PBKDF2-SHA256 PIN hash wrapped with AndroidKeyStore AES-256-GCM,
 * plus a synchronous lock-enabled mirror flag so cold start never flashes unlocked data.
 */
class AppLockStore internal constructor(
    private val prefs: SharedPreferences,
    private val encrypt: (String) -> String = KeystoreCrypto::encryptStringToBase64,
    private val decrypt: (String) -> String? = KeystoreCrypto::decryptStringFromBase64
) {
    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    fun isLockEnabledSync(): Boolean =
        prefs.getBoolean(KEY_LOCK_ENABLED_MIRROR, false) && hasPin()

    fun setLockEnabledMirror(enabled: Boolean) {
        prefs.edit(commit = true) { putBoolean(KEY_LOCK_ENABLED_MIRROR, enabled) }
    }

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN_HASH_ENC, null).isNullOrBlank()

    @Synchronized
    fun savePin(pin: String) {
        val hashed = PinHash.hashPin(pin)
        val encrypted = encrypt(hashed)
        prefs.edit(commit = true) {
            putString(KEY_PIN_HASH_ENC, encrypted)
            remove(KEY_FAILED_ATTEMPTS)
            remove(KEY_LOCKOUT_UNTIL)
        }
    }

    private fun verifyPin(pin: String): Boolean {
        val encrypted = prefs.getString(KEY_PIN_HASH_ENC, null) ?: return false
        val hashed = decrypt(encrypted) ?: return false
        return PinHash.verifyPin(pin, hashed)
    }

    /**
     * 带失败退避的 PIN 校验：连续输错 5 次后锁 30 秒，之后继续失败逐次翻倍（最长 10 分钟）。
     * 锁定期内直接返回剩余等待时间，不再消耗尝试次数。
     */
    @Synchronized
    fun verifyPinWithBackoff(pin: String, now: Long = SystemClock.elapsedRealtime()): PinVerifyResult {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        // 锁定时长不应超过退避上限（重启后 elapsedRealtime 变小也不能把旧截止时间当未来而永久锁死）。
        val remaining = lockoutUntil - now
        if (remaining > PinAttemptLimiter.MAX_LOCKOUT_MILLIS) {
            prefs.edit {
                remove(KEY_LOCKOUT_UNTIL)
                remove(KEY_FAILED_ATTEMPTS)
            }
        } else if (remaining > 0L) {
            return PinVerifyResult(
                success = false,
                failedAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0),
                lockoutRemainingMillis = remaining
            )
        }
        if (verifyPin(pin)) {
            resetAttempts()
            return PinVerifyResult(success = true)
        }
        val failed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val wait = PinAttemptLimiter.lockoutMillisFor(failed)
        prefs.edit {
            putInt(KEY_FAILED_ATTEMPTS, failed)
            putLong(KEY_LOCKOUT_UNTIL, if (wait > 0L) now + wait else 0L)
        }
        return PinVerifyResult(success = false, failedAttempts = failed, lockoutRemainingMillis = wait)
    }

    @Synchronized
    fun resetAttempts() {
        prefs.edit {
            remove(KEY_FAILED_ATTEMPTS)
            remove(KEY_LOCKOUT_UNTIL)
        }
    }

    @Synchronized
    fun clearPin() {
        prefs.edit(commit = true) {
            remove(KEY_PIN_HASH_ENC)
            putBoolean(KEY_LOCK_ENABLED_MIRROR, false)
            remove(KEY_FAILED_ATTEMPTS)
            remove(KEY_LOCKOUT_UNTIL)
        }
    }

    companion object {
        private const val PREFS_NAME = "tuanji_app_lock_vault"
        private const val KEY_PIN_HASH_ENC = "pin_hash_enc_v1"
        private const val KEY_LOCK_ENABLED_MIRROR = "lock_enabled_mirror_v1"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts_v1"
        private const val KEY_LOCKOUT_UNTIL = "pin_lockout_until_v1"
    }
}

package com.tuanji.bookkeeping.data.security

data class PinVerifyResult(
    val success: Boolean,
    val failedAttempts: Int = 0,
    val lockoutRemainingMillis: Long = 0L
)

/**
 * PIN 连续输错退避：前 5 次失败不计锁，第 5 次失败后锁 30 秒；之后每次继续失败等待翻倍
 * （60s、120s、240s、480s），最长 10 分钟。
 */
object PinAttemptLimiter {
    const val MAX_FREE_ATTEMPTS = 5
    const val BASE_LOCKOUT_MILLIS = 30_000L
    const val MAX_LOCKOUT_MILLIS = 10 * 60_000L

    fun lockoutMillisFor(failedAttempts: Int): Long {
        if (failedAttempts < MAX_FREE_ATTEMPTS) return 0L
        val over = (failedAttempts - MAX_FREE_ATTEMPTS).coerceIn(0, 10)
        return (BASE_LOCKOUT_MILLIS shl over).coerceAtMost(MAX_LOCKOUT_MILLIS)
    }

    fun freeAttemptsRemaining(failedAttempts: Int): Int =
        (MAX_FREE_ATTEMPTS - failedAttempts).coerceAtLeast(0)
}

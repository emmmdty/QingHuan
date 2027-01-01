package com.tuanji.bookkeeping.data.security

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Isolated encrypted storage for AI provider API keys.
 * Keys are encrypted with AndroidKeyStore AES-256-GCM and stored outside the SQLite database,
 * ensuring API keys never enter DB files, JSON/CSV backups, or logs.
 */
class ApiKeyVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    // 内存缓存已解密的 Key，避免每次读取都走 AndroidKeyStore 解密（尤其 provider 列表刷新时）
    private val cache = ConcurrentHashMap<Long, String>()

    fun getKey(providerId: Long): String {
        if (providerId <= 0L) return ""
        cache[providerId]?.let { return it }
        val encoded = prefs.getString(keyName(providerId), null) ?: return ""
        // 解密失败（Keystore 暂时不可用/密文损坏）不能缓存成空串，否则后续不再重试解密。
        val decoded = KeystoreCrypto.decryptStringFromBase64(encoded) ?: return ""
        cache[providerId] = decoded
        return decoded
    }

    fun setKey(providerId: Long, rawKey: String) {
        if (providerId <= 0L) return
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            prefs.edit { remove(keyName(providerId)) }
            cache.remove(providerId)
        } else {
            val encoded = KeystoreCrypto.encryptStringToBase64(trimmed)
            prefs.edit { putString(keyName(providerId), encoded) }
            cache[providerId] = trimmed
        }
        _version.value = _version.value + 1L
    }

    fun deleteKey(providerId: Long) {
        if (providerId <= 0L) return
        prefs.edit { remove(keyName(providerId)) }
        cache.remove(providerId)
        _version.value = _version.value + 1L
    }

    /** 锁屏时清掉内存中的明文 Key；下次读取仍可按需从 Keystore 解密。 */
    fun clearCache() {
        cache.clear()
    }

    private fun keyName(providerId: Long): String = "provider_key_$providerId"

    companion object {
        private const val PREFS_NAME = "tuanji_api_keys_vault"
    }
}

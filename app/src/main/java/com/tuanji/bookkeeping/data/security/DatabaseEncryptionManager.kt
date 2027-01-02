package com.tuanji.bookkeeping.data.security

import android.content.Context
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DatabaseBootstrapResult(
    val passphraseBytes: ByteArray,
    val quarantinedCorruptFile: String? = null
)

/**
 * Manages the SQLCipher database key in AndroidKeyStore:
 * 1. Fresh encrypted database key generation
 * 2. Safe quarantine (.corrupt-<timestamp>) if an encrypted file cannot be decrypted or is corrupted
 */
object DatabaseEncryptionManager {
    private const val PREFS_NAME = "tuanji_keystore_vault"
    private const val KEY_DB_PASSPHRASE = "db_passphrase_v1"

    @Volatile
    var lastQuarantineNotice: String? = null
        private set

    fun consumeQuarantineNotice(): String? {
        val current = lastQuarantineNotice
        lastQuarantineNotice = null
        return current
    }

    @Synchronized
    fun prepareEncryptedDatabase(context: Context, dbName: String): DatabaseBootstrapResult {
        System.loadLibrary("sqlcipher")

        val appCtx = context.applicationContext
        val dbFile = appCtx.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val existingPassphrase = loadStoredPassphrase(appCtx)

        // Existing database file: probe before handing it to Room.
        if (dbFile.exists() && dbFile.length() > 0L) {
            if (existingPassphrase == null) {
                val quarantined = quarantineCorruptDatabase(dbFile, "missing_key")
                val freshPassphrase = generateAndStorePassphrase(appCtx)
                lastQuarantineNotice = "检测到旧加密库密钥缺失，原文件已安全隔离为 $quarantined，已初始化新库。"
                return DatabaseBootstrapResult(
                    passphraseBytes = freshPassphrase.toByteArray(Charsets.UTF_8),
                    quarantinedCorruptFile = quarantined
                )
            }
            // 不再单独 probe：SQLCipher 每次打开连接都要重跑 KDF（默认 256k 次），
            // 先 probe 再由 Room 打开会让启动多花约 0.5s。交由 Room 打开时校验：
            // 打开失败由调用方调用 quarantineAfterOpenFailure 隔离后重试。
            return DatabaseBootstrapResult(
                passphraseBytes = existingPassphrase.toByteArray(Charsets.UTF_8)
            )
        }

        // Fresh install (no DB file yet).
        val passphrase = existingPassphrase ?: generateAndStorePassphrase(appCtx)
        return DatabaseBootstrapResult(
            passphraseBytes = passphrase.toByteArray(Charsets.UTF_8)
        )
    }

    /** Room/SQLCipher 首次打开失败时隔离损坏库；保留原文件不删除，并确保下一次打开有可用密钥。 */
    @Synchronized
    fun quarantineAfterOpenFailure(context: Context, dbName: String): String? {
        val appCtx = context.applicationContext
        val dbFile = appCtx.getDatabasePath(dbName)
        if (loadStoredPassphrase(appCtx) == null) {
            generateAndStorePassphrase(appCtx)
        }
        if (!dbFile.exists() || dbFile.length() <= 0L) return null
        val quarantined = runCatching { quarantineCorruptDatabase(dbFile, "corrupt") }.getOrNull()
        if (quarantined != null) {
            lastQuarantineNotice = "本机加密库校验失败，原文件已安全隔离为 $quarantined（未删除），已新建账本库。"
        }
        return quarantined
    }

    /** 区分密钥错误/加密库损坏与迁移/Schema 校验错误，避免误隔离仍可修复的账本。 */
    fun isEncryptedDatabaseOpenFailure(error: Throwable): Boolean {
        val chain = mutableListOf<Throwable>()
        val visited = HashSet<Throwable>()
        var current: Throwable? = error
        while (current != null && visited.add(current)) {
            chain += current
            current = current.cause
        }
        // 显式排除 Room 迁移、Schema 完整性校验及表结构 SQL 错误，防止误隔离成新空库。
        for (item in chain) {
            val message = item.message.orEmpty().lowercase(Locale.ROOT)
            if (isRoomMigrationOrSchemaError(message)) {
                return false
            }
        }
        for (item in chain) {
            val message = item.message.orEmpty().lowercase(Locale.ROOT)
            val className = item.javaClass.simpleName
            val isSqliteCorruptClass = className.equals("SQLiteDatabaseCorruptException", ignoreCase = true)
            val hasDbCorruptMessage = message.contains("corrupt") && (
                message.contains("database") ||
                    message.contains("sqlite") ||
                    message.contains("sqlcipher")
                )
            if (
                isSqliteCorruptClass ||
                hasDbCorruptMessage ||
                message.contains("file is not a database") ||
                message.contains("file is encrypted") ||
                message.contains("database disk image is malformed") ||
                message.contains("hmac")
            ) {
                return true
            }
        }
        return false
    }

    private fun isRoomMigrationOrSchemaError(lowerMessage: String): Boolean {
        if (lowerMessage.isEmpty()) return false
        return lowerMessage.contains("migration didn't properly handle") ||
            lowerMessage.contains("room cannot verify the data integrity") ||
            lowerMessage.contains("a migration from") ||
            lowerMessage.contains("pre-packaged database has an invalid schema") ||
            lowerMessage.contains("duplicate column name") ||
            lowerMessage.contains("no such table") ||
            lowerMessage.contains("no such column")
    }

    fun isDatabaseEncryptedFile(context: Context, dbName: String): Boolean {
        val dbFile = context.applicationContext.getDatabasePath(dbName)
        if (!dbFile.exists() || dbFile.length() < 16L) return false
        return runCatching {
            val header = ByteArray(16)
            dbFile.inputStream().use { input ->
                if (input.read(header) < 16) return@use
            }
            !String(header, Charsets.US_ASCII).startsWith("SQLite format 3")
        }.getOrDefault(false)
    }

    private fun loadStoredPassphrase(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encoded = prefs.getString(KEY_DB_PASSPHRASE, null) ?: return null
        return KeystoreCrypto.decryptStringFromBase64(encoded)?.takeIf { it.length >= 32 }
    }

    private fun generateAndStorePassphrase(context: Context): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val hex = bytes.joinToString("") { "%02x".format(it) }
        val encoded = KeystoreCrypto.encryptStringToBase64(hex)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // 必须同步落盘：如果口令尚未写入就被系统杀死，下次启动会把仍在的加密库当作缺密钥隔离。
        val saved = prefs.edit().putString(KEY_DB_PASSPHRASE, encoded).commit()
        check(saved) { "无法安全保存数据库密钥，已中止打开数据库" }
        return hex
    }

    private fun quarantineCorruptDatabase(dbFile: File, tag: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val quarantinedName = "${dbFile.name}.corrupt-${tag}-$stamp"
        val target = File(dbFile.parentFile, quarantinedName)
        // 隔离失败时必须中止，不能继续用新口令/新库覆盖仍在原位的旧库。
        check(dbFile.renameTo(target)) { "加密库无法解密且无法隔离原文件，请检查存储空间后重试" }
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            val side = File("${dbFile.absolutePath}$suffix")
            if (side.exists()) {
                side.renameTo(File(dbFile.parentFile, "$quarantinedName$suffix"))
            }
        }
        return quarantinedName
    }
}

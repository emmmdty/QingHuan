package com.tuanji.bookkeeping.data.security

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SafetySnapshotInfo(
    val fileName: String,
    val reason: String,
    val createdAtMillis: Long,
    val sizeBytes: Long
)

/**
 * Automatic silent local safety snapshots stored in app-private storage (encrypted via AndroidKeyStore).
 * Protects against accidental restore/clear/upgrade failures without requiring manual backups from users.
 */
object LocalSafetySnapshotManager {
    private const val SNAPSHOT_DIR = "safety_snapshots"
    private const val MAX_JSON_SNAPSHOTS = 3
    private const val MAX_PRE_ENCRYPT_COPIES = 2

    fun snapshotDir(context: Context): File =
        File(context.applicationContext.filesDir, SNAPSHOT_DIR).apply { mkdirs() }

    /**
     * Encrypts and writes a rolling JSON safety snapshot before destructive operations
     * (e.g. backup import overwrite, clear all records).
     * Throws on failure so the caller aborts the destructive operation.
     */
    fun writeEncryptedJsonSnapshot(context: Context, reason: String, plainJson: String): File {
        val dir = snapshotDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeReason = reason.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24)
        val outFile = File(dir, "snap_${stamp}_${safeReason}.tjenc")
        val tmpFile = File(dir, "${outFile.name}.tmp")
        val encryptedBytes = KeystoreCrypto.encrypt(plainJson.toByteArray(Charsets.UTF_8))
        tmpFile.writeBytes(encryptedBytes)
        if (!tmpFile.renameTo(outFile)) {
            outFile.writeBytes(encryptedBytes)
            tmpFile.delete()
        }
        pruneOldSnapshots(dir, prefix = "snap_", suffix = ".tjenc", keepCount = MAX_JSON_SNAPSHOTS)
        return outFile
    }

    /**
     * Reads and decrypts the latest silent safety snapshot (if any).
     */
    fun readLatestEncryptedJsonSnapshot(context: Context): Pair<SafetySnapshotInfo, String>? {
        val latest = listJsonSnapshots(context).firstOrNull() ?: return null
        val file = File(snapshotDir(context), latest.fileName)
        if (!file.exists()) return null
        val plainBytes = runCatching { KeystoreCrypto.decrypt(file.readBytes()) }.getOrNull() ?: return null
        return latest to String(plainBytes, Charsets.UTF_8)
    }

    fun listJsonSnapshots(context: Context): List<SafetySnapshotInfo> {
        val dir = snapshotDir(context)
        return dir.listFiles { f -> f.isFile && f.name.startsWith("snap_") && f.name.endsWith(".tjenc") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                val reason = f.name
                    .removePrefix("snap_")
                    .removeSuffix(".tjenc")
                    .substringAfter("_", missingDelimiterValue = "auto")
                    .substringAfter("_", missingDelimiterValue = "auto")
                SafetySnapshotInfo(
                    fileName = f.name,
                    reason = reason,
                    createdAtMillis = f.lastModified(),
                    sizeBytes = f.length()
                )
            }
            .orEmpty()
    }

    /**
     * Copies plaintext DB files into an encrypted blob before one-time SQLCipher migration,
     * so the original plaintext is never left unencrypted on disk after migration finishes.
     */
    fun saveEncryptedPreMigrationBackup(context: Context, dbFile: File) {
        if (!dbFile.exists() || dbFile.length() == 0L) return
        val dir = snapshotDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(dir, "pre_encrypt_${stamp}.db.tjenc")
        runCatching {
            val encrypted = KeystoreCrypto.encrypt(dbFile.readBytes())
            outFile.writeBytes(encrypted)
            pruneOldSnapshots(dir, prefix = "pre_encrypt_", suffix = ".db.tjenc", keepCount = MAX_PRE_ENCRYPT_COPIES)
        }
    }

    internal fun pruneOldSnapshots(dir: File, prefix: String, suffix: String, keepCount: Int) {
        val matching = dir.listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(suffix) }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        if (matching.size > keepCount) {
            matching.drop(keepCount).forEach { it.delete() }
        }
    }
}

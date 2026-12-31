package com.tuanji.bookkeeping.data.security

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 可注入的附件加解密接口：生产默认走 AndroidKeyStore，JVM 单测可注入本地 AES-GCM 密钥。 */
interface AttachmentCipher {
    fun encrypt(plainBytes: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

object KeystoreAttachmentCipher : AttachmentCipher {
    override fun encrypt(plainBytes: ByteArray): ByteArray = KeystoreCrypto.encrypt(plainBytes)
    override fun decrypt(blob: ByteArray): ByteArray = KeystoreCrypto.decrypt(blob)
}

data class AttachmentMigrationReport(
    val migrated: Int = 0,
    val alreadyEncrypted: Int = 0,
    val failed: Int = 0,
    val cleanedTempFiles: Int = 0
)

/**
 * 私有目录 `files/attachments` 的静态加密读写与幂等迁移工具：
 * - 新写入与备份恢复的附件一律以 `TJATT01\0` 魔数头 + AES-256-GCM 密文原子落盘；
 * - 读取时按魔数头区分：带魔数头必须解密（损坏/篡改直接抛错，不静默回退），不带魔数头按旧版明文兼容读取；
 * - 迁移采用「写 `.mig.tmp` -> fsync -> 原子替换原路径」，不改动数据库中的 `localPath`；
 *   任何一步中断时原明文文件完好无损，下次启动先清残留 `.mig.tmp`/`.enc.tmp` 再继续幂等迁移。
 */
object AttachmentStorage {
    private val MAGIC = byteArrayOf(
        'T'.code.toByte(),
        'J'.code.toByte(),
        'A'.code.toByte(),
        'T'.code.toByte(),
        'T'.code.toByte(),
        '0'.code.toByte(),
        '1'.code.toByte(),
        0
    )
    private const val TMP_ENC_SUFFIX = ".enc.tmp"
    private const val TMP_MIG_SUFFIX = ".mig.tmp"

    /** 魔数(8) + 版本(1) + GCM IV(12) + GCM Tag(16) 的固定封装开销。 */
    const val OVERHEAD_BYTES: Int = 8 + 1 + 12 + 16

    fun isEncrypted(raw: ByteArray): Boolean {
        if (raw.size < MAGIC.size) return false
        for (i in MAGIC.indices) {
            if (raw[i] != MAGIC[i]) return false
        }
        return true
    }

    fun isEncryptedFile(file: File): Boolean {
        if (!file.isFile || file.length() < MAGIC.size) return false
        val header = ByteArray(MAGIC.size)
        val read = FileInputStream(file).use { it.read(header) }
        return read == MAGIC.size && isEncrypted(header)
    }

    fun isTempFile(file: File): Boolean {
        val name = file.name
        return name.endsWith(TMP_ENC_SUFFIX) || name.endsWith(TMP_MIG_SUFFIX)
    }

    fun encryptBytes(
        plainBytes: ByteArray,
        cipher: AttachmentCipher = KeystoreAttachmentCipher
    ): ByteArray {
        val encrypted = cipher.encrypt(plainBytes)
        return ByteArray(MAGIC.size + encrypted.size).apply {
            System.arraycopy(MAGIC, 0, this, 0, MAGIC.size)
            System.arraycopy(encrypted, 0, this, MAGIC.size, encrypted.size)
        }
    }

    fun decryptOrPlainBytes(
        raw: ByteArray,
        cipher: AttachmentCipher = KeystoreAttachmentCipher
    ): ByteArray {
        if (!isEncrypted(raw)) return raw
        require(raw.size > MAGIC.size) { "加密附件内容不完整" }
        val payload = raw.copyOfRange(MAGIC.size, raw.size)
        return cipher.decrypt(payload)
    }

    fun readPlainBytes(
        file: File,
        cipher: AttachmentCipher = KeystoreAttachmentCipher
    ): ByteArray = decryptOrPlainBytes(file.readBytes(), cipher)

    fun writeEncryptedAtomic(
        target: File,
        plainBytes: ByteArray,
        cipher: AttachmentCipher = KeystoreAttachmentCipher
    ) {
        val encrypted = encryptBytes(plainBytes, cipher)
        writeBytesAtomic(target, encrypted, TMP_ENC_SUFFIX)
    }

    /**
     * 将单个旧明文附件原地迁移为静态加密格式。
     * @return true 表示本轮完成加密迁移，false 表示原文件已加密（幂等跳过）。
     */
    fun migrateFile(
        file: File,
        cipher: AttachmentCipher = KeystoreAttachmentCipher
    ): Boolean {
        if (!file.isFile || isTempFile(file)) return false
        if (isEncryptedFile(file)) return false
        val plain = file.readBytes()
        if (isEncrypted(plain)) return false
        val encrypted = encryptBytes(plain, cipher)
        writeBytesAtomic(file, encrypted, TMP_MIG_SUFFIX)
        return true
    }

    /**
     * 清理上次中断遗留的临时文件，并逐个把 `dir` 内的旧明文附件幂等迁移为静态加密格式。
     * 单文件失败不会中断其余文件，且保留该文件原内容以便下次启动重试。
     */
    fun migrateDirectory(
        dir: File,
        cipher: AttachmentCipher = KeystoreAttachmentCipher
    ): AttachmentMigrationReport {
        if (!dir.isDirectory) return AttachmentMigrationReport()
        val children = dir.listFiles()?.filter { it.isFile }.orEmpty()
        var cleaned = 0
        var migrated = 0
        var alreadyEncrypted = 0
        var failed = 0
        // 第一遍先清理上次中断遗留的临时文件，避免与本轮同名 `.mig.tmp` 冲突。
        val (tempFiles, regularFiles) = children.partition { isTempFile(it) }
        tempFiles.forEach { file ->
            if (runCatching { file.delete() }.getOrDefault(false)) cleaned++
        }
        regularFiles.forEach { file ->
            if (runCatching { isEncryptedFile(file) }.getOrDefault(false)) {
                alreadyEncrypted++
                return@forEach
            }
            val ok = runCatching { migrateFile(file, cipher) }.isSuccess
            if (ok) migrated++ else failed++
        }
        return AttachmentMigrationReport(
            migrated = migrated,
            alreadyEncrypted = alreadyEncrypted,
            failed = failed,
            cleanedTempFiles = cleaned
        )
    }

    private fun writeBytesAtomic(target: File, bytes: ByteArray, suffix: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}$suffix")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                runCatching { out.fd.sync() }
            }
            moveReplacing(tmp, target)
        } catch (err: Throwable) {
            runCatching { tmp.delete() }
            throw err
        }
    }

    private fun moveReplacing(source: File, target: File) {
        val movedAtomically = runCatching {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
            true
        }.getOrDefault(false)
        if (movedAtomically) return
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING
        )
    }
}

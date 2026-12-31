package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.data.security.AttachmentCipher
import com.tuanji.bookkeeping.data.security.AttachmentStorage
import com.tuanji.bookkeeping.data.security.LocalSafetySnapshotManager
import com.tuanji.bookkeeping.data.security.PinHash
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class SecurityLogicTest {

    @Test
    fun pinHash_validatesFormatAndVerifiesSaltedPbkdf2() {
        assertFalse(PinHash.isValidPinFormat("123"))
        assertFalse(PinHash.isValidPinFormat("1234567"))
        assertFalse(PinHash.isValidPinFormat("12ab"))
        assertTrue(PinHash.isValidPinFormat("1234"))
        assertTrue(PinHash.isValidPinFormat("098765"))

        val h1 = PinHash.hashPin("2468")
        val h2 = PinHash.hashPin("2468")
        // Random salt ensures distinct hashes for identical PINs
        assertFalse(h1 == h2)
        assertTrue(PinHash.verifyPin("2468", h1))
        assertTrue(PinHash.verifyPin("2468", h2))
        assertFalse(PinHash.verifyPin("2469", h1))
        assertFalse(PinHash.verifyPin("2468", "v1:100:deadbeef:deadbeef"))
    }

    @Test
    fun llmEndpointValidation_enforcesHttpsInReleaseAndAllowsLoopbackOnlyInDebug() {
        // Release mode: HTTPS only, local HTTP endpoints are also blocked
        assertNull(LlmHttpClient.validateEndpointUrl("https://api.deepseek.com/v1", allowLocalCleartext = false))
        assertNull(LlmHttpClient.validateEndpointUrl("https://opencode.ai/inference/go/openai/v1", allowLocalCleartext = false))
        assertNotNull(LlmHttpClient.validateEndpointUrl("http://127.0.0.1:11434/v1", allowLocalCleartext = false))
        assertNotNull(LlmHttpClient.validateEndpointUrl("http://localhost:11434/v1", allowLocalCleartext = false))
        assertNotNull(LlmHttpClient.validateEndpointUrl("http://10.0.2.2:11434/v1", allowLocalCleartext = false))
        assertNotNull(LlmHttpClient.validateEndpointUrl("http://api.deepseek.com/v1", allowLocalCleartext = false))

        // Debug mode: loopback / emulator host HTTP allowed, public/LAN HTTP still blocked
        assertNull(LlmHttpClient.validateEndpointUrl("http://127.0.0.1:11434/v1", allowLocalCleartext = true))
        assertNull(LlmHttpClient.validateEndpointUrl("http://localhost:11434/v1", allowLocalCleartext = true))
        assertNull(LlmHttpClient.validateEndpointUrl("http://10.0.2.2:11434/v1", allowLocalCleartext = true))
        assertNotNull(LlmHttpClient.validateEndpointUrl("http://api.deepseek.com/v1", allowLocalCleartext = true))
        assertNotNull(LlmHttpClient.validateEndpointUrl("http://192.168.1.10:8080/v1", allowLocalCleartext = true))
        assertNotNull(LlmHttpClient.validateEndpointUrl("ftp://example.com/v1", allowLocalCleartext = true))
        assertNotNull(LlmHttpClient.validateEndpointUrl("", allowLocalCleartext = true))

        assertTrue(LlmHttpClient.isLocalCleartextEndpoint("http://localhost:11434/v1"))
        assertTrue(LlmHttpClient.isLocalCleartextEndpoint("http://127.0.0.1:8080/v1"))
        assertTrue(LlmHttpClient.isLocalCleartextEndpoint("http://10.0.2.2:11434/v1"))
        assertFalse(LlmHttpClient.isLocalCleartextEndpoint("https://localhost:11434/v1"))
        assertFalse(LlmHttpClient.isLocalCleartextEndpoint("http://192.168.1.10:8080/v1"))
        assertTrue(LlmHttpClient.isNonLocalHttpEndpoint("http://192.168.1.10:8080/v1"))
        assertFalse(LlmHttpClient.isNonLocalHttpEndpoint("http://localhost:11434/v1"))
        assertFalse(LlmHttpClient.isNonLocalHttpEndpoint("https://api.deepseek.com/v1"))
    }

    @Test
    fun networkSecurityConfig_forbidsCleartextInMainAndIsolatesLoopbackToDebug() {
        val mainConfig = java.io.File("src/main/res/xml/network_security_config.xml").readText()
        assertTrue(mainConfig.contains("""cleartextTrafficPermitted="false""""))
        assertFalse("Main/release config must not allow cleartext traffic", mainConfig.contains("""cleartextTrafficPermitted="true""""))
        assertFalse(mainConfig.contains("localhost"))
        assertFalse(mainConfig.contains("127.0.0.1"))
        assertFalse(mainConfig.contains("10.0.2.2"))

        val debugConfig = java.io.File("src/debug/res/xml/network_security_config.xml").readText()
        assertTrue(debugConfig.contains("""cleartextTrafficPermitted="false""""))
        assertTrue(debugConfig.contains("""cleartextTrafficPermitted="true""""))
        assertTrue(debugConfig.contains("localhost"))
        assertTrue(debugConfig.contains("127.0.0.1"))
        assertTrue(debugConfig.contains("10.0.2.2"))
    }

    @Test
    fun safetySnapshotPruning_keepsLatestNFiles() {
        val dir = Files.createTempDirectory("tuanji_snap_test").toFile()
        try {
            val files = (1..5).map { idx ->
                val f = dir.resolve("snap_20261216_00000$idx.tjenc")
                f.writeText("payload-$idx")
                f.setLastModified(1_000_000L + idx * 1000L)
                f
            }
            LocalSafetySnapshotManager.pruneOldSnapshots(dir, prefix = "snap_", suffix = ".tjenc", keepCount = 3)
            val remaining = dir.listFiles()?.map { it.name }?.sorted().orEmpty()
            assertEquals(3, remaining.size)
            assertFalse(files[0].exists())
            assertFalse(files[1].exists())
            assertTrue(files[2].exists())
            assertTrue(files[3].exists())
            assertTrue(files[4].exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun testAesGcmCipher(): AttachmentCipher {
        val key = SecretKeySpec(ByteArray(32) { (it * 7 + 3).toByte() }, "AES")
        val rng = SecureRandom()
        return object : AttachmentCipher {
            override fun encrypt(plainBytes: ByteArray): ByteArray {
                val iv = ByteArray(12).also { rng.nextBytes(it) }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
                val out = c.doFinal(plainBytes)
                return byteArrayOf(1) + iv + out
            }

            override fun decrypt(blob: ByteArray): ByteArray {
                require(blob.size > 13 && blob[0] == 1.toByte())
                val iv = blob.copyOfRange(1, 13)
                val ct = blob.copyOfRange(13, blob.size)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                return c.doFinal(ct)
            }
        }
    }

    @Test
    fun attachmentStorage_encryptsAtRest_readsLegacyPlaintext_andFailsClosedOnTamper() {
        val cipher = testAesGcmCipher()
        val dir = Files.createTempDirectory("tuanji_att_test").toFile()
        try {
            val plainJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4, 5)
            val encryptedFile = dir.resolve("new_receipt.jpg")
            AttachmentStorage.writeEncryptedAtomic(encryptedFile, plainJpeg, cipher)

            val diskBytes = encryptedFile.readBytes()
            assertTrue(AttachmentStorage.isEncrypted(diskBytes))
            assertTrue(AttachmentStorage.isEncryptedFile(encryptedFile))
            assertFalse(diskBytes.contentEquals(plainJpeg))
            assertArrayEquals(plainJpeg, AttachmentStorage.readPlainBytes(encryptedFile, cipher))

            // 兼容读取旧明文附件
            val legacyFile = dir.resolve("legacy_receipt.jpg")
            legacyFile.writeBytes(plainJpeg)
            assertFalse(AttachmentStorage.isEncryptedFile(legacyFile))
            assertArrayEquals(plainJpeg, AttachmentStorage.readPlainBytes(legacyFile, cipher))

            // 篡改密文必须抛错，不能静默当作明文返回
            val tampered = diskBytes.copyOf()
            tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
            encryptedFile.writeBytes(tampered)
            val failed = runCatching { AttachmentStorage.readPlainBytes(encryptedFile, cipher) }.isFailure
            assertTrue("Tampered encrypted attachment must fail closed", failed)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun attachmentStorage_migrationIsIdempotentAndRecoversFromInterruption() {
        val realCipher = testAesGcmCipher()
        val dir = Files.createTempDirectory("tuanji_att_mig_test").toFile()
        try {
            val bytesA = "receipt-a-bytes".toByteArray()
            val bytesB = "receipt-b-bytes".toByteArray()
            val bytesC = "receipt-c-already-encrypted".toByteArray()
            val fileA = dir.resolve("a.jpg").apply { writeBytes(bytesA) }
            val fileB = dir.resolve("b.jpg").apply { writeBytes(bytesB) }
            val fileC = dir.resolve("c.jpg").also { AttachmentStorage.writeEncryptedAtomic(it, bytesC, realCipher) }
            // 模拟上次崩溃遗留的半成品临时文件
            val staleTmp = dir.resolve("a.jpg.mig.tmp").apply { writeBytes(byteArrayOf(1, 2, 3)) }

            // 模拟迁移中途第 2 个明文文件加密失败（例如 Keystore 暂时不可用/中断）
            var encryptCalls = 0
            val flakyCipher = object : AttachmentCipher {
                override fun encrypt(plainBytes: ByteArray): ByteArray {
                    encryptCalls++
                    if (encryptCalls == 2) error("simulated mid-migration crash")
                    return realCipher.encrypt(plainBytes)
                }
                override fun decrypt(blob: ByteArray): ByteArray = realCipher.decrypt(blob)
            }

            val firstRun = AttachmentStorage.migrateDirectory(dir, flakyCipher)
            assertEquals(1, firstRun.cleanedTempFiles)
            assertFalse(staleTmp.exists())
            assertEquals(1, firstRun.alreadyEncrypted)
            assertEquals(1, firstRun.migrated)
            assertEquals(1, firstRun.failed)
            // 无论成功还是失败的文件，内容都保持完整可读
            assertArrayEquals(bytesA, AttachmentStorage.readPlainBytes(fileA, realCipher))
            assertArrayEquals(bytesB, AttachmentStorage.readPlainBytes(fileB, realCipher))
            assertArrayEquals(bytesC, AttachmentStorage.readPlainBytes(fileC, realCipher))

            // 重试恢复：只迁移上次失败的 1 个文件，其余幂等跳过
            val secondRun = AttachmentStorage.migrateDirectory(dir, realCipher)
            assertEquals(1, secondRun.migrated)
            assertEquals(2, secondRun.alreadyEncrypted)
            assertEquals(0, secondRun.failed)
            assertTrue(AttachmentStorage.isEncryptedFile(fileA))
            assertTrue(AttachmentStorage.isEncryptedFile(fileB))
            assertTrue(AttachmentStorage.isEncryptedFile(fileC))
            assertArrayEquals(bytesA, AttachmentStorage.readPlainBytes(fileA, realCipher))
            assertArrayEquals(bytesB, AttachmentStorage.readPlainBytes(fileB, realCipher))
            assertArrayEquals(bytesC, AttachmentStorage.readPlainBytes(fileC, realCipher))

            // 第三次运行：全部已加密，0 迁移
            val thirdRun = AttachmentStorage.migrateDirectory(dir, realCipher)
            assertEquals(0, thirdRun.migrated)
            assertEquals(3, thirdRun.alreadyEncrypted)
            assertEquals(0, thirdRun.failed)
        } finally {
            dir.deleteRecursively()
        }
    }
}

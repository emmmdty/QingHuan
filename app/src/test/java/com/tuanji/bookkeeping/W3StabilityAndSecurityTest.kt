package com.tuanji.bookkeeping

import android.content.SharedPreferences
import com.tuanji.bookkeeping.accessibility.CapturePrivacyGate
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.dao.TransactionDao
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.security.AppLockStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class W3StabilityAndSecurityTest {

    private fun localProvider(port: Int): AiProviderEntity = AiProviderEntity(
        id = 1L,
        name = "本地测试模型",
        category = AiProviderCategory.CUSTOM,
        protocol = AiProtocol.OPENAI_COMPATIBLE,
        baseUrl = "http://127.0.0.1:$port/v1",
        apiKey = "sk-local-test-123456",
        modelId = "fake-model",
        isActive = true,
        isEnabled = true,
        isBuiltIn = false
    )

    @Test
    fun llmHttpClient_blocksCleartextInNonDebugEvenWhenCallerPassesTrue() = runBlocking {
        LlmHttpClient.allowDebugCleartextInTests = false
        try {
            assertFalse(LlmHttpClient.effectiveAllowLocalCleartext(requested = true))
            assertNotNull(
                LlmHttpClient.validateEndpointUrl(
                    "http://127.0.0.1:11434/v1",
                    allowLocalCleartext = true
                )
            )
            assertNotNull(
                LlmHttpClient.validateEndpointUrl(
                    "http://localhost:11434/v1",
                    allowLocalCleartext = true
                )
            )
            val provider = localProvider(port = 11434)
            val chatRes = LlmHttpClient.chatCompletion(
                provider = provider,
                systemPrompt = "sys",
                userText = "hi",
                allowLocalCleartext = true
            )
            assertFalse(chatRes.success)
            assertTrue(chatRes.errorMessage.contains("HTTPS"))

            val streamRes = LlmHttpClient.chatCompletionStreaming(
                provider = provider,
                systemPrompt = "sys",
                userText = "hi",
                allowLocalCleartext = true,
                onDelta = {}
            )
            assertFalse(streamRes.success)
            assertTrue(streamRes.errorMessage.contains("HTTPS"))

            val modelsRes = LlmHttpClient.fetchAvailableModels(
                provider = provider,
                allowLocalCleartext = true
            )
            assertFalse(modelsRes.success)
            assertTrue(modelsRes.errorMessage.contains("HTTPS"))
        } finally {
            LlmHttpClient.allowDebugCleartextInTests = true
        }
    }

    @Test
    fun llmHttpClient_fetchAvailableModelsParsesSuccessAndCancelsPromptlyOnStall() = runBlocking {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val requestCount = AtomicInteger(0)
        val stallConnected = CompletableDeferred<Unit>()
        val releaseStall = CountDownLatch(1)
        val thread = Thread {
            while (!server.isClosed) {
                try {
                    val socket = server.accept()
                    val idx = requestCount.incrementAndGet()
                    if (idx == 1) {
                        socket.use { s ->
                            val input = s.getInputStream().bufferedReader(Charsets.UTF_8)
                            while (true) {
                                val line = input.readLine() ?: break
                                if (line.isEmpty()) break
                            }
                            val body = """{"data":[{"id":"model-b"},{"id":"model-a"}]}""".toByteArray(Charsets.UTF_8)
                            val out = s.getOutputStream()
                            out.write(
                                ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n")
                                    .toByteArray(Charsets.US_ASCII)
                            )
                            out.write(body)
                            out.flush()
                        }
                    } else {
                        stallConnected.complete(Unit)
                        releaseStall.await(10, TimeUnit.SECONDS)
                        runCatching { socket.close() }.getOrNull()
                    }
                } catch (_: Throwable) {
                    if (server.isClosed) break
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val provider = localProvider(server.localPort)
            val ok = LlmHttpClient.fetchAvailableModels(provider, allowLocalCleartext = true)
            assertTrue(ok.success)
            assertEquals(listOf("model-a", "model-b"), ok.models)

            val job = async(Dispatchers.IO) {
                LlmHttpClient.fetchAvailableModels(provider, allowLocalCleartext = true)
            }
            withTimeout(3_000L) { stallConnected.await() }
            val cancelStart = System.currentTimeMillis()
            job.cancel()
            var cancelled = false
            try {
                withTimeout(4_000L) { job.await() }
            } catch (_: CancellationException) {
                cancelled = true
            }
            val elapsedMs = System.currentTimeMillis() - cancelStart
            assertTrue("GET 请求取消后应及时中止", cancelled)
            assertTrue("GET 取消不应等到 30s 读超时，实际 ${elapsedMs}ms", elapsedMs < 3_500L)
        } finally {
            releaseStall.countDown()
            runCatching { server.close() }.getOrNull()
            runCatching { thread.interrupt() }.getOrNull()
        }
    }

    @Test
    fun capturePrivacyGate_cleansStaleAndResidualTempFilesWithoutTouchingUserAttachments() {
        val root = Files.createTempDirectory("w3_capture_gate_test").toFile()
        try {
            val tempDir = CapturePrivacyGate.tempScreenshotDir(root).apply { mkdirs() }
            val attachmentDir = File(root, "attachments").apply { mkdirs() }

            val now = 1_000_000_000L
            val staleShot = File(tempDir, "${CapturePrivacyGate.TEMP_SCREENSHOT_PREFIX}100${CapturePrivacyGate.TEMP_SCREENSHOT_SUFFIX}")
                .apply { writeBytes(byteArrayOf(1, 2, 3)); setLastModified(now - 10 * 60 * 1000L) }
            val freshShot = File(tempDir, "${CapturePrivacyGate.TEMP_SCREENSHOT_PREFIX}200${CapturePrivacyGate.TEMP_SCREENSHOT_SUFFIX}")
                .apply { writeBytes(byteArrayOf(4, 5, 6)); setLastModified(now - 1_000L) }
            val unrelatedFile = File(tempDir, "keep_me.jpg")
                .apply { writeBytes(byteArrayOf(7, 8)); setLastModified(now - 10 * 60 * 1000L) }
            val userAttachment = File(attachmentDir, "${CapturePrivacyGate.TEMP_SCREENSHOT_PREFIX}user${CapturePrivacyGate.TEMP_SCREENSHOT_SUFFIX}")
                .apply { writeBytes(byteArrayOf(9, 10)); setLastModified(now - 10 * 60 * 1000L) }

            // 常规清理只删专属目录中超阈值的临时截图，不碰近期截图与非目标文件
            val removedStale = CapturePrivacyGate.cleanupStaleTempScreenshots(
                dir = tempDir,
                nowMillis = now,
                staleThresholdMillis = CapturePrivacyGate.DEFAULT_STALE_THRESHOLD_MILLIS
            )
            assertEquals(1, removedStale)
            assertFalse(staleShot.exists())
            assertTrue(freshShot.exists())
            assertTrue(unrelatedFile.exists())

            // 超时/取消兜底清理包含本次任务开始后的残留截图
            val removedResidual = CapturePrivacyGate.cleanupStaleTempScreenshots(
                dir = tempDir,
                nowMillis = now,
                staleThresholdMillis = CapturePrivacyGate.DEFAULT_STALE_THRESHOLD_MILLIS,
                includeNewerThanMillis = now - 5_000L
            )
            assertEquals(1, removedResidual)
            assertFalse(freshShot.exists())
            assertTrue(unrelatedFile.exists())

            // 非专属目录（例如用户附件目录）必须绝对免疫，拒绝清理
            val removedFromAttachments = CapturePrivacyGate.cleanupStaleTempScreenshots(
                dir = attachmentDir,
                nowMillis = now,
                staleThresholdMillis = 0L,
                includeNewerThanMillis = 0L
            )
            assertEquals(0, removedFromAttachments)
            assertTrue(userAttachment.exists())

            // deleteTempFile：专属目录内正常文件返回 true 并删除；目录外/越界路径一律拒绝删除
            val single = File(tempDir, "single.jpg").apply { writeBytes(byteArrayOf(1)) }
            assertTrue(CapturePrivacyGate.deleteTempFile(single, allowedDir = tempDir))
            assertFalse(single.exists())

            // 直接指向用户附件目录的文件不得被删除
            assertFalse(CapturePrivacyGate.deleteTempFile(userAttachment, allowedDir = tempDir))
            assertTrue(userAttachment.exists())

            // 通过 ../ 路径穿越指向用户附件目录的越界路径必须拒绝删除
            val traversalFile = File(tempDir, "../attachments/${userAttachment.name}")
            assertFalse(CapturePrivacyGate.deleteTempFile(traversalFile, allowedDir = tempDir))
            assertTrue(userAttachment.exists())

            // 允许目录本身不可被删除
            assertFalse(CapturePrivacyGate.deleteTempFile(tempDir, allowedDir = tempDir))
            assertTrue(tempDir.exists())

            val nonEmptyDir = File(tempDir, "undeletable_dir").apply { mkdirs() }
            File(nonEmptyDir, "child.txt").writeText("x")
            assertFalse(CapturePrivacyGate.deleteTempFile(nonEmptyDir, allowedDir = tempDir))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun appLockStore_hidesVerifyPinAndSerializesConcurrentBackoffAttempts() {
        val verifyMethod = AppLockStore::class.java.declaredMethods.single { it.name == "verifyPin" }
        assertTrue("verifyPin 必须降为 private 防止绕过退避", Modifier.isPrivate(verifyMethod.modifiers))

        val prefs = InMemorySharedPreferences()
        val store = AppLockStore(
            prefs = prefs,
            encrypt = { it },
            decrypt = { it }
        )
        store.savePin("123456")

        // 5 线程并发输错密码，@Synchronized 必须保证失败计数 1..5 不丢失且第 5 次触发 30 秒退避
        val threads = 5
        val ready = CountDownLatch(threads)
        val go = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val futures = (1..threads).map { idx ->
                pool.submit<com.tuanji.bookkeeping.data.security.PinVerifyResult> {
                    ready.countDown()
                    go.await(3, TimeUnit.SECONDS)
                    store.verifyPinWithBackoff("00000$idx", now = 10_000L)
                }
            }
            assertTrue(ready.await(3, TimeUnit.SECONDS))
            go.countDown()
            val results = futures.map { it.get(5, TimeUnit.SECONDS) }
            assertTrue(results.all { !it.success })
            assertEquals(setOf(1, 2, 3, 4, 5), results.map { it.failedAttempts }.toSet())
            assertEquals(30_000L, results.maxOf { it.lockoutRemainingMillis })
        } finally {
            pool.shutdownNow()
        }

        // 锁定期内即使输入正确 PIN 也不得绕过退避
        val blockedEvenWithRightPin = store.verifyPinWithBackoff("123456", now = 15_000L)
        assertFalse(blockedEvenWithRightPin.success)
        assertEquals(25_000L, blockedEvenWithRightPin.lockoutRemainingMillis)

        // 锁定期结束后正确 PIN 应解锁并清零计数
        val unlocked = store.verifyPinWithBackoff("123456", now = 40_001L)
        assertTrue(unlocked.success)
        assertEquals(0, unlocked.failedAttempts)
        assertEquals(0L, unlocked.lockoutRemainingMillis)
    }

    @Test
    fun widgetDaoCountMethodExistsAndDatabaseResetIsIdempotent() {
        val countMethod = TransactionDao::class.java.declaredMethods.firstOrNull {
            it.name == "countActiveInRange"
        }
        assertNotNull("TransactionDao 须提供 countActiveInRange SQL 聚合方法", countMethod)
        // 空单例时重复 resetInstance 不应抛异常
        TuanJiDatabase.resetInstance()
        TuanJiDatabase.resetInstance()
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = HashMap<String, Any?>()

        @Synchronized
        override fun getAll(): MutableMap<String, *> = HashMap(data)

        @Synchronized
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        @Synchronized
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? MutableSet<String>) ?: defValues

        @Synchronized
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue

        @Synchronized
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue

        @Synchronized
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue

        @Synchronized
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue

        @Synchronized
        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = EditorImpl()

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class EditorImpl : SharedPreferences.Editor {
            private val updates = HashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) updates[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) updates[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) updates[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) updates[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) updates[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) updates[key] = value }
            override fun remove(key: String?) = apply { if (key != null) updates[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                synchronized(this@InMemorySharedPreferences) {
                    if (clearAll) data.clear()
                    for ((k, v) in updates) {
                        if (v == null) data.remove(k) else data[k] = v
                    }
                }
            }
        }
    }
}

package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 用 127.0.0.1 OpenAI-compatible 模拟服务验证真实模型评测器自身：
 * 串行与有限并发、超时重试、HTTP 错误/解析失败统计、金额方向分类正确率、写入幂等性与 Key 不泄漏。
 * 不访问外部网络，不需要真实 API Key。
 */
class ExternalModelEvalHarnessTest {

    private data class MockResponse(val status: Int = 200, val body: String, val delayMs: Long = 0)

    private class LoopbackEvalServer(
        private val handler: (userText: String, attempt: Int) -> MockResponse
    ) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val pool = Executors.newCachedThreadPool()
        private val attempts = ConcurrentHashMap<String, AtomicInteger>()
        private val active = AtomicInteger(0)
        val maxActive = AtomicInteger(0)
        val bodies: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val authHeaders: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val port: Int get() = socket.localPort

        private val acceptThread = Thread {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute {
                    try {
                        client.use { s ->
                            val input = s.getInputStream()
                            val requestLine = readHttpLine(input) ?: return@use
                            var contentLength = 0
                            while (true) {
                                val line = readHttpLine(input) ?: break
                                if (line.isEmpty()) break
                                val colon = line.indexOf(':')
                                if (colon > 0) {
                                    val name = line.substring(0, colon).trim()
                                    val value = line.substring(colon + 1).trim()
                                    if (name.equals("Content-Length", ignoreCase = true)) {
                                        contentLength = value.toIntOrNull() ?: 0
                                    } else if (name.equals("Authorization", ignoreCase = true)) {
                                        authHeaders += value
                                    }
                                }
                            }
                            val bodyBytes = ByteArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val n = input.read(bodyBytes, read, contentLength - read)
                                if (n < 0) break
                                read += n
                            }
                            val body = String(bodyBytes, 0, read, Charsets.UTF_8)
                            bodies += body
                            val userText = extractUserText(body)
                            val attempt = attempts.computeIfAbsent(userText) { AtomicInteger(0) }.incrementAndGet()
                            val response = handler(userText, attempt)
                            val nowActive = active.incrementAndGet()
                            maxActive.updateAndGet { current -> maxOf(current, nowActive) }
                            try {
                                if (response.delayMs > 0) Thread.sleep(response.delayMs)
                                val wireBody = if (response.status in 200..299) openAiEnvelope(response.body) else response.body
                                val responseBytes = wireBody.toByteArray(Charsets.UTF_8)
                                val reason = if (response.status in 200..299) "OK" else "Error"
                                val headers = "HTTP/1.1 ${response.status} $reason\r\n" +
                                    "Content-Type: application/json\r\n" +
                                    "Content-Length: ${responseBytes.size}\r\n" +
                                    "Connection: close\r\n\r\n"
                                s.getOutputStream().write(headers.toByteArray(Charsets.UTF_8))
                                s.getOutputStream().write(responseBytes)
                                s.getOutputStream().flush()
                            } finally {
                                active.decrementAndGet()
                            }
                            check(requestLine.contains("POST"))
                        }
                    } catch (_: java.net.SocketException) {
                        // The timeout test closes the client before the delayed response.
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        override fun close() {
            socket.close()
            pool.shutdownNow()
            pool.awaitTermination(2, TimeUnit.SECONDS)
            acceptThread.interrupt()
        }

        private fun readHttpLine(input: java.io.InputStream): String? {
            val buf = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
                if (b == '\n'.code) break
                if (b != '\r'.code) buf.write(b)
            }
            return buf.toString("UTF-8")
        }

        private fun extractUserText(body: String): String {
            val messages = Json.parseToJsonElement(body).jsonObject["messages"]!!.jsonArray
            return messages.last().jsonObject["content"]!!.jsonPrimitive.content
        }

        private fun openAiEnvelope(content: String): String = buildJsonObject {
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("message", buildJsonObject {
                        put("role", "assistant")
                        put("content", content)
                    })
                })
            })
            put("usage", buildJsonObject {
                put("prompt_tokens", 100)
                put("completion_tokens", 40)
                put("total_tokens", 140)
            })
        }.toString()
    }

    private fun provider(port: Int, key: String = "sk-eval-secret-never-in-report-12345"): AiProviderEntity =
        AiProviderEntity(
            id = 9001L,
            name = "Loopback Eval",
            category = AiProviderCategory.TOKEN_PLAN,
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "http://127.0.0.1:$port/v1",
            apiKey = key,
            modelId = "deepseek-v4.1-flash",
            thinkingEffort = ThinkingEffort.OFF,
            supportsVision = false,
            isActive = true,
            isEnabled = true,
            isBuiltIn = false
        )

    private fun draftJson(
        rootType: String,
        amountCents: Long,
        categoryName: String,
        occurredDate: String,
        merchant: String = "云帆车社"
    ): String = buildJsonObject {
        put("action", "create_drafts")
        put("reply", "已识别")
        put("drafts", buildJsonArray {
            add(buildJsonObject {
                put("rootType", rootType)
                put("amountYuan", amountCents / 100.0)
                put("categoryName", categoryName)
                put("merchant", merchant)
                put("note", "mock")
                put("occurredDate", occurredDate)
                put("occurredTime", "")
            })
        })
    }.toString()

    private fun chatJson(): String =
        """{"action":"chat","reply":"退款请走原支出冲减","drafts":[]}"""

    @Test
    fun invalidResourcesBlockNormalAndLimitsBeforeAnyRequest() {
        val original = RealBillFixtures.naturalCases.bookkeepingCases.first().text
        val manifest = "real-bill/synthetic_manifest.json"
        val changes = listOf(
            "real-bill/natural_cases.json" to RealBillFixtures.resourceText("real-bill/natural_cases.json")
                .replaceFirst(original, "SYNTHETIC_CHECK_ONLY"),
            "real-bill/sample_rows.json" to "{}",
            "real-bill/dataset_stats.json" to "{}",
            manifest to RealBillFixtures.resourceText(manifest).replace("73019", "73020"),
            manifest to null
        )
        LoopbackEvalServer { _, _ -> MockResponse(status = 400, body = "{}") }.use { server ->
            for ((name, changed) in changes) {
                for (limits in listOf(false, true)) {
                    val failure = assertThrows(IllegalArgumentException::class.java) {
                        val runner = ExternalModelEvalRunner(provider(server.port), ExternalEvalConfig(caseLimit = 1),
                            readResource = { if (it == name) changed else RealBillFixtures.resourceText(it) })
                        runBlocking { if (limits) runner.probeLimits() else runner.run() }
                    }
                    assertTrue(failure.message.orEmpty().contains(name.substringAfterLast('/')))
                    assertFalse(failure.message.orEmpty().contains("SYNTHETIC_CHECK_ONLY"))
                    assertEquals(0, server.bodies.size)
                    assertEquals(0, server.authHeaders.size)
                }
            }
        }
    }

    private fun casesFromRealFixture(count: Int): List<BookkeepingCase> =
        RealBillFixtures.naturalCases.bookkeepingCases.take(count)

    @Test
    fun serialModeMeasuresAccuracyLatencyAndDatabaseWriteIdempotencyWithoutLeakingKey() = runBlocking {
        val cases = casesFromRealFixture(2)
        val rejection = RealBillFixtures.naturalCases.rejectionCases.take(1)
        val responses = buildMap {
            cases.forEach { c ->
                put(c.text, draftJson(c.expected.rootType, c.expected.amountCents, c.expected.categoryName, c.expected.occurredDate, c.source.merchant))
            }
            rejection.forEach { put(it.text, chatJson()) }
        }
        val secret = "sk-eval-secret-never-in-report-12345"
        LoopbackEvalServer { userText, _ ->
            MockResponse(body = responses[userText] ?: error("unknown test input"), delayMs = 60)
        }.use { server ->
            val runner = ExternalModelEvalRunner(
                provider = provider(server.port, secret),
                config = ExternalEvalConfig(concurrency = 1, timeoutMs = 5_000, maxRetries = 1, retryDelayMs = 10),
                caseIds = (cases.map { it.id } + rejection.map { it.id }).toSet()
            )
            val report = runner.run()
            assertEquals(report.accuracy.toString(), "COMPLETED", report.status)
            assertEquals(3, report.totalCases)
            assertEquals(3, report.httpSuccessCases)
            assertEquals(3, report.parseSuccessCount)
            assertEquals(1.0, report.parseSuccessRate, 0.0001)
            assertEquals(3, report.totalAttempts)
            assertEquals(0, report.attemptErrors)
            assertEquals(1, server.maxActive.get())
            assertEquals(1, report.config.concurrency)
            assertEquals(2, report.accuracy.bookkeepingCases)
            assertEquals(1.0, report.accuracy.amountAccuracy, 0.0001)
            assertEquals(1.0, report.accuracy.directionAccuracy, 0.0001)
            assertEquals(1.0, report.accuracy.categoryAccuracy, 0.0001)
            assertEquals(1.0, report.accuracy.dateAccuracy, 0.0001)
            assertEquals(1.0, report.accuracy.rejectionAccuracy, 0.0001)
            assertEquals(2, report.idempotency.parsedValidDrafts)
            assertEquals(6, report.idempotency.writeSubmissionAttempts)
            assertEquals(4, report.idempotency.duplicateSubmissions)
            assertEquals(4, report.idempotency.duplicateSuppressed)
            assertEquals(2, report.idempotency.uniqueDatabaseRows)
            assertEquals(2, report.idempotency.persistWriteCalls)
            assertEquals(2, report.idempotency.persistSourceDraftDedupeHits)
            assertEquals(1.0, report.idempotency.idempotencyRate!!, 0.0001)
            assertTrue(report.latency.p95Ms >= 0)
            val encoded = runner.encodeReport(report)
            assertFalse(encoded.contains(secret))
            assertFalse(encoded.contains("sk-eval-secret"))
            assertTrue(server.bodies.none { it.contains(secret) })
            assertTrue(server.authHeaders.all { it == "Bearer $secret" })
        }
    }

    @Test
    fun limitedConcurrencyRunsInParallelWithoutExceedingCap() = runBlocking {
        val cases = casesFromRealFixture(4)
        val responses = cases.associate { c ->
            c.text to draftJson(c.expected.rootType, c.expected.amountCents, c.expected.categoryName, c.expected.occurredDate, c.source.merchant)
        }
        LoopbackEvalServer { userText, _ ->
            MockResponse(body = responses[userText] ?: error("unknown test input"), delayMs = 250)
        }.use { server ->
            val runner = ExternalModelEvalRunner(
                provider = provider(server.port),
                config = ExternalEvalConfig(concurrency = 2, timeoutMs = 5_000, maxRetries = 0, retryDelayMs = 0),
                caseIds = cases.map { it.id }.toSet()
            )
            val report = runner.run()
            assertEquals(4, report.httpSuccessCases)
            assertEquals(2, report.config.concurrency)
            assertTrue("并发应受上限 2 约束，实际 ${server.maxActive.get()}", server.maxActive.get() <= 2)
            assertTrue("应实际发生并发，实际 ${server.maxActive.get()}", server.maxActive.get() >= 2)
            assertEquals(1.0, report.accuracy.amountAccuracy, 0.0001)
        }
    }

    @Test
    fun timeoutThenRetrySuccessIsCountedSeparatelyFromFinalSuccess() = runBlocking {
        val case = casesFromRealFixture(1).single()
        val body = with(case.expected) { draftJson(rootType, amountCents, categoryName, occurredDate, case.source.merchant) }
        LoopbackEvalServer { _, attempt ->
            if (attempt == 1) MockResponse(body = body, delayMs = 1_500)
            else MockResponse(body = body)
        }.use { server ->
            val runner = ExternalModelEvalRunner(
                provider = provider(server.port),
                config = ExternalEvalConfig(concurrency = 1, timeoutMs = 600, maxRetries = 1, retryDelayMs = 10),
                caseIds = setOf(case.id)
            )
            val report = runner.run()
            assertEquals(1, report.httpSuccessCases)
            assertEquals(2, report.totalAttempts)
            assertEquals(1, report.attemptErrors)
            assertEquals(0.5, report.attemptErrorRate, 0.0001)
            assertEquals(1, report.retryCount)
            assertEquals(1, report.parseSuccessCount)
            assertEquals(1.0, report.accuracy.amountAccuracy, 0.0001)
            assertEquals(2, report.latency.count)
            assertTrue(report.latency.p95Ms >= 500)
            assertEquals(2, report.results.single().attempts)
            assertEquals(1, report.idempotency.uniqueDatabaseRows)
        }
    }

    @Test
    fun httpErrorAndParseFailureAreReportedWithoutFakePass() = runBlocking {
        val cases = casesFromRealFixture(2)
        LoopbackEvalServer { userText, _ ->
            if (userText == cases.first().text) MockResponse(status = 500, body = """{"error":"server busy"}""")
            else MockResponse(status = 200, body = "这不是 JSON")
        }.use { server ->
            val runner = ExternalModelEvalRunner(
                provider = provider(server.port),
                config = ExternalEvalConfig(concurrency = 1, timeoutMs = 5_000, maxRetries = 1, retryDelayMs = 10),
                caseIds = cases.map { it.id }.toSet()
            )
            val report = runner.run()
            assertEquals("FAILED", report.status)
            assertEquals(2, report.totalCases)
            assertEquals(1, report.httpSuccessCases)
            assertEquals(1, report.httpFailedCases)
            assertEquals(3, report.totalAttempts)
            assertEquals(2, report.attemptErrors)
            assertEquals(0, report.parseSuccessCount)
            assertEquals(0.0, report.parseSuccessRate, 0.0001)
            assertEquals(0.0, report.accuracy.amountAccuracy, 0.0001)
            assertEquals(0.0, report.accuracy.categoryAccuracy, 0.0001)
            val httpFailure = report.results.single { it.id == cases.first().id }
            assertFalse(httpFailure.httpSuccess)
            assertTrue(httpFailure.error!!.contains("HTTP 500"))
            val parseFailure = report.results.single { it.id == cases.last().id }
            assertTrue(parseFailure.httpSuccess)
            assertFalse(parseFailure.parseSuccess)
            assertNull(report.idempotency.idempotencyRate)
            assertEquals(0, report.idempotency.uniqueDatabaseRows)
            assertNotNull(runner.encodeReport(report))
        }
    }
}

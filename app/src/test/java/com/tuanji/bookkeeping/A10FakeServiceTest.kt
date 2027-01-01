package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiAnalysisPayload
import com.tuanji.bookkeeping.ai.AiCategorySlice
import com.tuanji.bookkeeping.ai.AiDraftCatalogAdapter
import com.tuanji.bookkeeping.ai.AiMetricHighlight
import com.tuanji.bookkeeping.ai.AiPromptBuilder
import com.tuanji.bookkeeping.ai.AiPromptCatalogs
import com.tuanji.bookkeeping.ai.AiProtocolCodec
import com.tuanji.bookkeeping.ai.AiRequestPolicy
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.domain.AiSendScope
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.ai.AnalyticsQueryEngine
import com.tuanji.bookkeeping.ai.LargeExpense
import com.tuanji.bookkeeping.ai.LocalInsights
import com.tuanji.bookkeeping.ai.MonthForecast
import com.tuanji.bookkeeping.ai.SpendChange
import com.tuanji.bookkeeping.ai.WeekdaySpend
import com.tuanji.bookkeeping.ai.LlmHistoryTurn
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.ai.PeriodWindow
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import com.tuanji.bookkeeping.engine.bookkeeping.QueryFocus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.Collections

/**
 * A10：用本地假 HTTP 服务核对实际发出的请求字段、历史/图片/目录授权和调用次数。
 * 只访问 127.0.0.1，绝不访问真实外部服务商（真实外部请求另行授权）。
 */
class A10FakeServiceTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private class FakeServer(
        val port: Int,
        val bodies: MutableList<String>,
        val authHeaders: MutableList<String>,
        val socket: ServerSocket,
        val thread: Thread
    ) : AutoCloseable {
        override fun close() {
            runCatching { socket.close() }
            runCatching { thread.interrupt() }
        }
    }

    private fun readLineBytes(input: java.io.InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString("UTF-8")
    }

    private fun startFakeServer(
        protocol: AiProtocol = AiProtocol.OPENAI_COMPATIBLE,
        thinkingOnly: Boolean = false,
        respond: ((Socket, Int) -> Unit)? = null
    ): FakeServer {
        val modelContent = """{"action":"create_drafts","reply":"已生成候选草稿","drafts":[{"rootType":"EXPENSE","amountYuan":18.0,"merchant":"瑞幸咖啡","note":"拿铁"}]}"""
        val openAiBody = buildJsonObject {
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("message", buildJsonObject { put("content", modelContent) })
                })
            })
        }.toString()
        val anthropicBody = buildJsonObject {
            put("content", buildJsonArray {
                add(buildJsonObject {
                    if (thinkingOnly) {
                        put("type", "thinking")
                        put("thinking", "处理中")
                    } else {
                        put("type", "text")
                        put("text", "已收到，仅作解读")
                    }
                })
            })
        }.toString()
        val responseBody = (if (protocol == AiProtocol.ANTHROPIC_COMPATIBLE) anthropicBody else openAiBody)
            .toByteArray(Charsets.UTF_8)

        val bodies = Collections.synchronizedList(mutableListOf<String>())
        val authHeaders = Collections.synchronizedList(mutableListOf<String>())
        val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val thread = Thread {
            while (!serverSocket.isClosed) {
                try {
                    val s = serverSocket.accept()
                    s.use { socket ->
                        socket.soTimeout = 5000
                        val input = socket.getInputStream()
                        val requestLine = readLineBytes(input) ?: return@use
                        var contentLength = 0
                        var authHeader = ""
                        while (true) {
                            val line = readLineBytes(input) ?: break
                            if (line.isEmpty()) break
                            val lower = line.lowercase()
                            if (lower.startsWith("content-length:")) {
                                contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                            } else if (lower.startsWith("authorization:")) {
                                authHeader = line.substringAfter(":").trim()
                            }
                        }
                        val bodyBytes = ByteArray(contentLength)
                        var offset = 0
                        while (offset < contentLength) {
                            val n = input.read(bodyBytes, offset, contentLength - offset)
                            if (n < 0) break
                            offset += n
                        }
                        bodies.add(String(bodyBytes, 0, offset, Charsets.UTF_8))
                        authHeaders.add(authHeader)
                        if (respond != null) return@use respond(socket, bodies.size)
                        val out = socket.getOutputStream()
                        out.write(
                            ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                                "Content-Length: ${responseBody.size}\r\nConnection: close\r\n\r\n")
                                .toByteArray(Charsets.US_ASCII)
                        )
                        out.write(responseBody)
                        out.flush()
                        // requestLine 只用于确认读取到了请求行
                        check(requestLine.contains("POST"))
                    }
                } catch (_: Exception) {
                    if (serverSocket.isClosed) break
                }
            }
        }
        thread.isDaemon = true
        thread.start()
        return FakeServer(serverSocket.localPort, bodies, authHeaders, serverSocket, thread)
    }

    private fun provider(
        port: Int,
        key: String = "sk-fake-secret-123456",
        protocol: AiProtocol = AiProtocol.OPENAI_COMPATIBLE
    ) = AiProviderEntity(
        id = 1,
        name = "假服务",
        category = AiProviderCategory.CUSTOM,
        protocol = protocol,
        baseUrl = "http://127.0.0.1:$port/v1",
        apiKey = key,
        modelId = "fake-model",
        isActive = true,
        isEnabled = true,
        isBuiltIn = false
    )

    private val catalogs = AiPromptCatalogs(
        categorySummary = "EXPENSE(支出): 三餐正餐、奶茶咖啡",
        ledgerNames = listOf("日常账本"),
        peopleNames = listOf("朋友 · 小王"),
        platformNames = listOf("美团"),
        accountNames = listOf("微信零钱")
    )

    private fun bodyMessages(body: String): List<String> {
        val root = json.parseToJsonElement(body).jsonObject
        return root["messages"]!!.jsonArray.map { it.jsonObject["content"]!!.jsonPrimitive.content }
    }

    private fun Socket.sendEvents(events: String) {
        val out = getOutputStream()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
        // 分开写每个字节，包括汉字的 UTF-8 序列和 CRLF。
        for (byte in events.toByteArray()) out.write(byte.toInt())
        out.flush()
        // Graceful half-close: let the client read all event bytes before the server socket closes.
        runCatching { shutdownOutput() }
        runCatching {
            soTimeout = 2000
            val input = getInputStream()
            val drain = ByteArray(64)
            while (input.read(drain) >= 0) {
                // Wait for the client to close its side (Connection: close).
            }
        }
    }

    @Test
    fun hyFlashExplicitlyDisablesDefaultThinkingOnlyWhenOff() = runBlocking {
        startFakeServer().use { server ->
            val hy = provider(server.port).copy(modelId = "hy4-flash", thinkingEffort = ThinkingEffort.OFF)
            for (model in listOf(hy, hy.copy(thinkingEffort = ThinkingEffort.LOW), hy.copy(modelId = "other"))) {
                assertTrue(LlmHttpClient.chatCompletion(model, "记账", "午饭18", allowLocalCleartext = true).success)
            }
            val bodies = server.bodies.map { json.parseToJsonElement(it).jsonObject }
            assertEquals("disabled", bodies.first()["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
            assertTrue(bodies.drop(1).none { "thinking" in it })
        }
    }

    @Test
    fun openAiStreamingPreservesTextAndReadsUsageAfterFinish() = runBlocking {
        val events = """
            : ping

            data: {"choices":[{"delta":{"reasoning_content":"不可见"}}]}

            data: {"choices":[{"delta":{
            data: "content":"餐饮"}}]}

            data:{"choices":[{"delta":{"content":" 28 元"},"finish_reason":"stop"}]}

            data: {"choices":[],"usage":{"prompt_tokens":11,"completion_tokens":5}}

            data: [DONE]

            data: {"choices":[{"delta":{"content":"多余"}}]}
        """.trimIndent().replace("\n", "\r\n")
        startFakeServer { socket, _ -> socket.sendEvents(events) }.use { server ->
            val parts = mutableListOf<String>()
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port), "仅解读", "本月复盘", allowLocalCleartext = true, onDelta = parts::add
            )
            assertTrue(result.errorMessage, result.success)
            assertEquals(listOf("餐饮", " 28 元"), parts)
            assertEquals(parts.joinToString(""), result.text)
            assertEquals(16, result.usage?.totalTokens)
            val request = json.parseToJsonElement(server.bodies.single()).jsonObject
            assertEquals("true", request["stream"].toString())
            assertEquals("true", request["stream_options"]!!.jsonObject["include_usage"].toString())
            assertEquals(listOf("仅解读", "本月复盘"), bodyMessages(server.bodies.single()))
        }
    }

    @Test
    fun anthropicStreamingCombinesStartAndFinalUsageWithoutThinking() = runBlocking {
        val events = """
            event: message_start
            data: {"message":{"usage":{"input_tokens":10,"cache_read_input_tokens":2,"output_tokens":1}}}

            data: {"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"不可见"}}

            event: content_block_delta
            data: {"delta":{"type":"text_delta","text":"本月"}}

            data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"节省了 8 元"}}

            event: message_delta
            data: {"delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":6}}

            event: message_stop
            data: {"type":"message_stop"}
        """.trimIndent() + "\n\n"
        startFakeServer { socket, _ -> socket.sendEvents(events) }.use { server ->
            val parts = mutableListOf<String>()
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port, protocol = AiProtocol.ANTHROPIC_COMPATIBLE),
                "仅解读", "本月复盘", allowLocalCleartext = true, onDelta = parts::add
            )
            assertTrue(result.errorMessage, result.success)
            assertEquals(listOf("本月", "节省了 8 元"), parts)
            assertEquals("本月节省了 8 元", result.text)
            assertEquals(18, result.usage?.totalTokens)
            assertEquals(2, result.usage?.cachedTokens)
            assertEquals("true", json.parseToJsonElement(server.bodies.single()).jsonObject["stream"].toString())
        }
    }

    @Test
    fun ignoredStreamUsesNormalJsonWithoutInventingUsage() = runBlocking {
        for (protocol in AiProtocol.entries) startFakeServer(protocol).use { server ->
            val parts = mutableListOf<String>()
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port, protocol = protocol), "仅解读", "复盘", allowLocalCleartext = true, onDelta = parts::add
            )
            assertTrue(result.errorMessage, result.success)
            assertEquals(result.text, parts.single())
            assertEquals(false, result.usage?.usageReported)
        }
    }

    private val firstEvent = "data: {\"choices\":[{\"delta\":{\"content\":\"合成\"}}]}\n\n"

    @Test
    fun reasoningRetryRetainsStreamingAndMissingUsage() = runBlocking {
        startFakeServer { socket, attempt ->
            if (attempt == 1) socket.getOutputStream().write(
                "HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\nunsupported reasoning_effort".toByteArray()
            ) else socket.sendEvents(firstEvent + "data: [DONE]\n\n")
        }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port).copy(thinkingEffort = ThinkingEffort.LOW), "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertTrue(result.errorMessage, result.success)
            assertEquals("合成", result.text)
            assertEquals(false, result.usage?.usageReported)
            assertEquals(listOf(true, false), server.bodies.map { "reasoning_effort" in it })
            assertTrue(server.bodies.all { "\"stream\":true" in it })
        }
    }

    @Test
    fun interruptedOrInvalidStreamNeverReturnsPartialSuccessOrSecret() = runBlocking {
        for (end in listOf(
            "",
            "data: invalid\n\n",
            "event: error\ndata: {\"message\":\"sk-fake-secret-123456\"}\n\n",
            "data: {\"error\":\"rate_limit\"}\n\ndata: [DONE]\n\n",
            "data: {\"choices\":[{\"delta\":{\"content\":\"截断\"}}]}\n"
        )) {
            startFakeServer { socket, _ -> socket.sendEvents(firstEvent + end) }.use { server ->
                val parts = mutableListOf<String>()
                val result = LlmHttpClient.chatCompletionStreaming(
                    provider(server.port), "仅解读", "复盘", allowLocalCleartext = true, onDelta = parts::add
                )
                assertEquals(listOf("合成"), parts)
                assertFalse(result.success)
                assertEquals("", result.text)
                assertFalse(result.errorMessage.contains("sk-fake"))
            }
        }
    }

    @Test
    fun eofTerminalFramesWithoutTrailingBlankLineAndEmptyAnthropicStopSucceed() = runBlocking {
        // OpenAI data: [DONE]\n without trailing blank line (and {"error":null} must not false-fail)
        val openAiNoBlank = "data: {\"error\":null,\"choices\":[{\"delta\":{\"content\":\"尾帧正常\"}}]}\n\ndata: [DONE]\n"
        startFakeServer { socket, _ -> socket.sendEvents(openAiNoBlank) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port), "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertTrue(result.errorMessage, result.success)
            assertEquals("尾帧正常", result.text)
        }

        // Anthropic event: message_stop with no trailing blank line
        val anthropicNoBlank = """
            event: content_block_delta
            data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"安克尾帧"}}

            event: message_stop
            data: {"type":"message_stop"}
        """.trimIndent() + "\n"
        startFakeServer { socket, _ -> socket.sendEvents(anthropicNoBlank) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port, protocol = AiProtocol.ANTHROPIC_COMPATIBLE),
                "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertTrue(result.errorMessage, result.success)
            assertEquals("安克尾帧", result.text)
        }

        // Anthropic empty-payload event: message_stop\n\n
        val anthropicEmptyStop = """
            event: content_block_delta
            data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"空载荷结束"}}

            event: message_stop
        """.trimIndent() + "\n\n"
        startFakeServer { socket, _ -> socket.sendEvents(anthropicEmptyStop) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port, protocol = AiProtocol.ANTHROPIC_COMPATIBLE),
                "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertTrue(result.errorMessage, result.success)
            assertEquals("空载荷结束", result.text)
        }
    }

    @Test
    fun streamingUsageMergePreservesInputAndCacheAgainstNullOrZeroOverwrites() = runBlocking {
        val anthropicEvents = """
            event: message_start
            data: {"type":"message_start","message":{"usage":{"input_tokens":10,"cache_read_input_tokens":2,"cache_creation_input_tokens":3,"output_tokens":1}}}

            event: content_block_delta
            data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"合并正确"}}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"input_tokens":0,"cache_read_input_tokens":null,"cache_creation_input_tokens":0,"output_tokens":6}}

            event: message_stop
            data: {"type":"message_stop"}
        """.trimIndent() + "\n\n"
        startFakeServer { socket, _ -> socket.sendEvents(anthropicEvents) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port, protocol = AiProtocol.ANTHROPIC_COMPATIBLE),
                "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertTrue(result.errorMessage, result.success)
            assertEquals(15, result.usage?.promptTokens)
            assertEquals(2, result.usage?.cachedTokens)
            assertEquals(6, result.usage?.completionTokens)
            assertEquals(21, result.usage?.totalTokens)
        }

        val openAiEvents = """
            data: {"choices":[{"delta":{"content":"保留缓存"}}],"usage":{"prompt_tokens":50,"prompt_tokens_details":{"cached_tokens":12}}}

            data: {"choices":[],"usage":{"prompt_tokens":0,"prompt_tokens_details":null,"completion_tokens":8,"total_tokens":58}}

            data: [DONE]
        """.trimIndent() + "\n\n"
        startFakeServer { socket, _ -> socket.sendEvents(openAiEvents) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port), "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertTrue(result.errorMessage, result.success)
            assertEquals(50, result.usage?.promptTokens)
            assertEquals(12, result.usage?.cachedTokens)
            assertEquals(8, result.usage?.completionTokens)
            assertEquals(58, result.usage?.totalTokens)
        }
    }

    @Test
    fun streamOptionsAndReasoningEffortBothFallBackOnHttp400() = runBlocking {
        startFakeServer { socket, attempt ->
            when (attempt) {
                1 -> socket.getOutputStream().write(
                    "HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\nunknown field reasoning_effort".toByteArray()
                )
                2 -> socket.getOutputStream().write(
                    "HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\nunsupported stream_options".toByteArray()
                )
                else -> socket.sendEvents(firstEvent + "data: [DONE]\n\n")
            }
        }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port).copy(thinkingEffort = ThinkingEffort.LOW),
                "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertTrue(result.errorMessage, result.success)
            assertEquals("合成", result.text)
            assertEquals(3, server.bodies.size)
            assertTrue("reasoning_effort" in server.bodies[0] && "stream_options" in server.bodies[0])
            assertTrue("reasoning_effort" !in server.bodies[1] && "stream_options" in server.bodies[1])
            assertTrue("reasoning_effort" !in server.bodies[2] && "stream_options" !in server.bodies[2])
            assertTrue(server.bodies.all { "\"stream\":true" in it })
        }
    }

    @Test
    fun streamingThinkingLimitGivesConsistentHintAndWhitespaceOnlyFails() = runBlocking {
        val openAiThinkingLimit = """
            data: {"choices":[{"delta":{"reasoning_content":"长时间思考"}}]}

            data: {"choices":[{"delta":{},"finish_reason":"length"}]}

            data: [DONE]
        """.trimIndent() + "\n\n"
        startFakeServer { socket, _ -> socket.sendEvents(openAiThinkingLimit) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port), "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertFalse(result.success)
            assertTrue(result.errorMessage, result.errorMessage.contains("思考强度"))
        }

        val anthropicThinkingLimit = """
            event: content_block_delta
            data: {"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"长时间思考"}}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"max_tokens"}}

            event: message_stop
            data: {"type":"message_stop"}
        """.trimIndent() + "\n\n"
        startFakeServer { socket, _ -> socket.sendEvents(anthropicThinkingLimit) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port, protocol = AiProtocol.ANTHROPIC_COMPATIBLE),
                "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertFalse(result.success)
            assertTrue(result.errorMessage, result.errorMessage.contains("思考强度"))
        }

        val blankStream = "data: {\"choices\":[{\"delta\":{\"content\":\"   \\n  \"}}]}\n\ndata: [DONE]\n\n"
        startFakeServer { socket, _ -> socket.sendEvents(blankStream) }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port), "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertFalse(result.success)
            assertTrue(result.errorMessage, result.errorMessage.contains("未返回有效文本内容"))
        }
    }

    @Test
    fun errorBodyRedactsSecretBeforeTruncationAndStreamBufferIsBounded() = runBlocking {
        val secret = "sk-boundary-secret-987654321"
        val padded = "x".repeat(230) + secret + "-tail"
        startFakeServer { socket, _ ->
            socket.getOutputStream().write(
                ("HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n$padded").toByteArray()
            )
        }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port, key = secret), "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertFalse(result.success)
            assertFalse(result.errorMessage, result.errorMessage.contains("sk-boundary"))
            assertTrue(result.errorMessage, result.errorMessage.contains("***"))
        }

        // Stream exceeding total character limit must abort cleanly instead of growing unboundedly
        val chunk = "data: {\"choices\":[{\"delta\":{\"content\":\"${"a".repeat(20_000)}\"}}]}\n\n"
        startFakeServer { socket, _ ->
            val out = socket.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
            try {
                repeat(15) {
                    out.write(chunk.toByteArray())
                    out.flush()
                }
                out.write("data: [DONE]\n\n".toByteArray())
                out.flush()
            } catch (_: Exception) {
                // 客户端达到上限主动断连是预期行为
            }
        }.use { server ->
            val result = LlmHttpClient.chatCompletionStreaming(
                provider(server.port), "仅解读", "复盘", allowLocalCleartext = true
            ) {}
            assertFalse(result.success)
            assertTrue(result.errorMessage, result.errorMessage.contains("过长"))
        }
    }

    @Test
    fun cancellationDuringPingOnlyStreamUnblocksImmediately() = runBlocking {
        val sentPing = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Boolean>()
        startFakeServer { socket, _ ->
            val out = socket.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
            val disconnected = try {
                repeat(200) { idx ->
                    out.write(": ping\n\n".toByteArray())
                    out.flush()
                    if (idx == 1) sentPing.complete(Unit)
                    Thread.sleep(20)
                }
                false
            } catch (_: Exception) {
                true
            }
            closed.complete(disconnected)
        }.use { server ->
            val call = async {
                LlmHttpClient.chatCompletionStreaming(
                    provider(server.port), "仅解读", "复盘", timeoutMs = 15_000, allowLocalCleartext = true
                ) {}
            }
            withTimeout(3_000) { sentPing.await() }
            call.cancel()
            withTimeout(2_000) {
                assertTrue(closed.await())
                try {
                    call.await()
                    error("取消后不应返回结果")
                } catch (_: CancellationException) {
                    // expected
                }
            }
        }
    }

    @Test
    fun cancellationClosesBothStreamingAndDraftConnections() = runBlocking {
        for (stream in listOf(true, false)) {
            val ready = CompletableDeferred<Unit>()
            val closed = CompletableDeferred<Boolean>()
            startFakeServer { socket, _ ->
                if (stream) socket.sendEvents(firstEvent) else ready.complete(Unit)
                closed.complete(try {
                    socket.getInputStream().read() == -1
                } catch (_: SocketException) {
                    true
                })
            }.use { server ->
                val returned = CompletableDeferred<Unit>()
                val call = async {
                    val p = provider(server.port)
                    if (stream) {
                        LlmHttpClient.chatCompletionStreaming(p, "仅解读", "复盘", allowLocalCleartext = true) {
                            ready.complete(Unit)
                        }
                    } else LlmHttpClient.chatCompletion(p, "草稿", "午饭28", allowLocalCleartext = true)
                    returned.complete(Unit)
                }
                withTimeout(3_000) { ready.await() }
                call.cancel()
                withTimeout(2_000) {
                    assertTrue(closed.await())
                    try {
                        call.await()
                        error("取消后不应返回结果")
                    } catch (_: CancellationException) {
                        assertFalse(returned.isCompleted)
                    }
                }
            }
        }
    }

    @Test
    fun defaultMinimalRequestSendsOnlyCurrentTextAndReturnsCandidateDraft() = runBlocking {
        startFakeServer().use { fake ->
            val scopes = AiSendScopes.minimal()
            val history = listOf(LlmHistoryTurn("user", "上一轮历史标记-不能外发"))
            val systemPrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-19", scopes, catalogs)
            val historyToSend = AiPromptBuilder.historyForRequest(history, scopes)

            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port),
                systemPrompt = systemPrompt,
                userText = "瑞幸咖啡18元",
                imageLocalPath = null,
                history = historyToSend,
                allowLocalCleartext = true
            )
            assertTrue(result.success)
            assertEquals(1, fake.bodies.size)
            assertTrue(fake.authHeaders.single().startsWith("Bearer sk-fake-secret"))

            val body = fake.bodies.single()
            val messages = bodyMessages(body)
            assertEquals(2, messages.size) // 仅 system + 当前 user，不含历史
            assertFalse(body.contains("上一轮历史标记"))
            assertFalse(body.contains("sk-fake-secret-123456"))
            for (privateName in listOf("三餐正餐", "奶茶咖啡", "日常账本", "小王", "美团", "微信零钱")) {
                assertFalse("最小请求不应包含目录：$privateName", body.contains(privateName))
            }
            assertEquals("瑞幸咖啡18元", messages.last())

            // 模型返回解析为未确认候选草稿；不自动入账
            val parsed = AiProtocolCodec.parseStructured(result.text)
            assertNotNull(parsed)
            assertEquals("create_drafts", parsed!!.action)
            val draft = AiDraftCatalogAdapter.normalize(
                raw = parsed.drafts.single(),
                categories = listOf(
                    CategoryEntity(id = 100, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "i", colorHex = 1L),
                    CategoryEntity(id = 102, rootType = RootType.EXPENSE, parentId = 100, name = "奶茶咖啡", iconKey = "i", colorHex = 1L)
                ),
                ledgers = listOf(LedgerEntity(id = 1, name = "日常账本", iconKey = "i", colorHex = 1L, isDefault = true)),
                people = listOf(PersonEntity(id = 11, parentId = null, name = "小王", iconKey = "i", colorHex = 1L)),
                platforms = listOf(PlatformEntity(id = 2, name = "美团", iconKey = "i", colorHex = 1L)),
                accounts = listOf(
                    PaymentAccountEntity(id = 1, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信支付", iconKey = "i", colorHex = 1L)
                ),
                today = "2026-12-19"
            )
            assertFalse(draft.saved)
            assertNull(draft.savedTransactionId)
            assertEquals("瑞幸咖啡", draft.merchant)
            assertEquals(18.0, draft.amountYuan, 0.0001)
            assertEquals(1, fake.bodies.size) // 只请求一次
        }
    }

    @Test
    fun authorizedScopesIncludeOnlyEnabledCatalogHistoryAndImage() = runBlocking {
        startFakeServer().use { fake ->
            val scopes = AiSendScopes(
                sendHistory = true,
                sendCategories = true,
                sendLedgers = true,
                sendPlatforms = true,
                sendAccounts = true,
                sendPeople = true,
                sendAnalysisExtras = false,
                sendImages = false
            )
            val systemPrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-19", scopes, catalogs)
            val history = listOf(LlmHistoryTurn("user", "上一轮历史标记-已授权"))
            val historyToSend = AiPromptBuilder.historyForRequest(history, scopes)
            assertEquals(1, historyToSend.size)

            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port),
                systemPrompt = systemPrompt,
                userText = "午饭25",
                imageLocalPath = null,
                history = historyToSend,
                allowLocalCleartext = true
            )
            assertTrue(result.success)
            assertEquals(1, fake.bodies.size)
            val body = fake.bodies.single()
            val messages = bodyMessages(body)
            assertEquals(3, messages.size) // system + 历史 + 当前输入
            assertTrue(body.contains("上一轮历史标记-已授权"))
            for (allowed in listOf("三餐正餐", "日常账本", "小王", "美团", "微信零钱")) {
                assertTrue("已授权提示词应包含：$allowed", body.contains(allowed))
            }
        }
    }

    @Test
    fun authorizingHistoryWithoutCatalogsStillSendsNoDirectories() = runBlocking {
        startFakeServer().use { fake ->
            val scopes = AiSendScopes.minimal().with(AiSendScope.HISTORY, true)
            val systemPrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-19", scopes, catalogs)
            val history = listOf(LlmHistoryTurn("user", "上一轮历史标记"))
            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port),
                systemPrompt = systemPrompt,
                userText = "继续",
                imageLocalPath = null,
                history = AiPromptBuilder.historyForRequest(history, scopes),
                allowLocalCleartext = true
            )
            assertTrue(result.success)
            val body = fake.bodies.single()
            assertTrue(body.contains("上一轮历史标记"))
            for (privateName in listOf("三餐正餐", "日常账本", "小王", "美团", "微信零钱")) {
                assertFalse(body.contains(privateName))
            }
        }
    }

    @Test
    fun analysisRequestOmitsPersonalExtrasUnlessAuthorized() = runBlocking {
        startFakeServer().use { fake ->
            val payload = AiAnalysisPayload(
                periodTitle = "昨天",
                highlights = listOf(AiMetricHighlight("周期支出", "¥36", "1 笔")),
                topCategories = listOf(AiCategorySlice("餐饮美食", 36.0, 1.0f)),
                personHighlights = listOf("朋友 · 小王：¥36"),
                assetSummary = "敏感资产盘点汇总标记",
                amortizationSummary = "敏感损耗订阅汇总标记",
                localInsights = LocalInsights(
                    comparison = "较上期净支出", deltaCents = 1200,
                    categoryChanges = listOf(SpendChange("专属分类", 1200)),
                    merchantChanges = listOf(SpendChange("专属商户", -300), SpendChange("转账给小林", 1500)),
                    weekdays = listOf(WeekdaySpend(2, 2800, 3)),
                    largeExpenses = listOf(LargeExpense("2026-01-12", "单笔明细标记", 987654,
                        "单笔商户", "私密备注", BillLookup(0, 10, false, purchaseId = 7, purchaseUid = "原单编号"))),
                    forecast = MonthForecast(65100, 8, 31, 8)
                )
            )
            val filtered = payload.copy(periodTitle = "昨天 · 继承的筛选姓名")
            val provider = provider(fake.port)
            val selections = listOf(
                AiSendScopes.minimal(),
                AiSendScopes.minimal().with(AiSendScope.CATEGORIES, true),
                AiSendScopes.minimal().with(AiSendScope.MERCHANTS, true),
                AiSendScopes.minimal().with(AiSendScope.MERCHANTS, true).with(AiSendScope.CATEGORIES, true),
                AiSendScopes.minimal().with(AiSendScope.ANALYSIS_EXTRAS, true).with(AiSendScope.PEOPLE, true)
            )
            for ((index, scopes) in selections.withIndex()) {
                val noticePreview = AiRequestPolicy.preview(provider, scopes, false, true, isQuery = true)
                assertTrue(noticePreview.isOneTimeNotice)
                val result = LlmHttpClient.chatCompletion(
                    provider = provider,
                    systemPrompt = AiPromptBuilder.buildAnalysisSystemPrompt(filtered, scopes),
                    userText = "昨天花了多少",
                    imageLocalPath = null,
                    history = AiPromptBuilder.historyForRequest(listOf(LlmHistoryTurn("user", "历史标记")), scopes),
                    allowLocalCleartext = true
                )
                assertTrue(result.success)
                assertEquals(index + 1, fake.bodies.size)
                val body = fake.bodies.last()
                for (field in listOf("统计周期：昨天", "仅统计筛选范围", "¥36", "本机深度分析", "+¥12", "周二合计 ¥28",
                    "仅含已记录账单，集中大额或漏记会导致偏差，仅供参考")) {
                    assertTrue(field, field in body)
                }
                for (field in listOf("历史标记", "继承的筛选姓名", "单笔明细标记", "2026-01-12", "9,876.54",
                    "单笔商户", "私密备注", "原单编号")) {
                    assertFalse(field, field in body)
                }
                for (field in listOf(LocalInsights.MERCHANT_TITLE, "专属商户", "小林")) {
                    assertEquals(field, scopes.sendMerchants, field in body)
                }
                for (field in listOf(LocalInsights.CATEGORY_TITLE, "餐饮美食", "专属分类")) {
                    assertEquals(field, scopes.sendCategories, field in body)
                }
                assertEquals(scopes.sendCategories && scopes.sendMerchants, LocalInsights.CHANGE_NOTE in body)
                assertEquals(scopes.sendAnalysisExtras, "敏感资产盘点汇总标记" in body)
                assertEquals(scopes.sendAnalysisExtras, "敏感损耗订阅汇总标记" in body)
                assertEquals(scopes.sendAnalysisExtras && scopes.sendPeople, "朋友 · 小王" in body)
            }
        }
    }

    @Test
    fun realAnalysisPayloadWithFocusAndAmortizationDoesNotLeakByDefault() = runBlocking {
        startFakeServer().use { fake ->
            val zone = java.time.ZoneId.of("Asia/Shanghai")
            val now = java.time.LocalDateTime.of(2026, 12, 19, 15, 30).atZone(zone).toInstant().toEpochMilli()
            val dayStart = java.time.LocalDateTime.of(2026, 12, 18, 0, 0).atZone(zone).toInstant().toEpochMilli()
            val categories = listOf(
                CategoryEntity(id = 100, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "i", colorHex = 1L),
                CategoryEntity(id = 101, rootType = RootType.EXPENSE, parentId = 100, name = "三餐正餐", iconKey = "i", colorHex = 1L)
            )
            val people = listOf(
                PersonEntity(id = 1, parentId = null, name = "朋友", iconKey = "i", colorHex = 1L),
                PersonEntity(id = 11, parentId = 1, name = "小王", iconKey = "i", colorHex = 1L)
            )
            val transactions = listOf(
                TransactionEntity(
                    id = 1,
                    rootType = RootType.EXPENSE,
                    amountCents = 3_600L,
                    categoryId = 101L,
                    occurredAtMillis = dayStart + 3_600_000L,
                    personId = 11L,
                    merchant = "海底捞"
                )
            )
            val amortization = listOf(
                AmortizationItemEntity(
                    id = 1,
                    name = "云盘订阅",
                    itemType = AmortizationItemType.SUBSCRIPTION,
                    categoryLabel = "订阅",
                    iconKey = "i",
                    colorHex = 1L,
                    purchasePriceCents = 1_200L,
                    purchaseDateMillis = now - 86_400_000L,
                    cycleDays = 30
                )
            )
            val window = PeriodWindow("昨天", dayStart, dayStart + 86_400_000L - 1L)
            val payload = AnalyticsQueryEngine.buildAnalysisPayload(
                window = window,
                allTransactions = transactions,
                categories = categories,
                people = people,
                snapshotPeriods = emptyList(),
                amortizationItems = amortization,
                nowMillis = now
            )
            val query = QueryContext(
                title = "昨天",
                startMillis = window.startMillis,
                endMillis = window.endMillis,
                focus = QueryFocus(personId = 11L, personName = "小王")
            )
            // 本地复盘卡片标题可以展示筛选对象，但外发提示词必须用基础时间窗标题且不泄露未授权字段
            val localTitle = AnalyticsQueryEngine.displayTitle(query)
            assertEquals("昨天 · 小王", localTitle)
            // 默认配置开启有用上下文，但关联人仍严格不外发；关闭上下文时分类/损耗/历史也一并隔离
            val defaultPrompt = AiPromptBuilder.buildAnalysisSystemPrompt(
                payload = payload.copy(periodTitle = localTitle),
                scopes = AiSendScopes.defaults(),
                basePeriodTitle = query.title
            )
            assertFalse(defaultPrompt.contains("小王"))
            val scopes = AiSendScopes.minimal()
            val prompt = AiPromptBuilder.buildAnalysisSystemPrompt(
                payload = payload.copy(periodTitle = localTitle),
                scopes = scopes,
                basePeriodTitle = query.title
            )
            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port),
                systemPrompt = prompt,
                userText = "上周呢",
                imageLocalPath = null,
                history = AiPromptBuilder.historyForRequest(listOf(LlmHistoryTurn("user", "历史里的朋友·小王")), scopes),
                allowLocalCleartext = true
            )
            assertTrue(result.success)
            assertEquals(1, fake.bodies.size)
            val body = fake.bodies.single()
            assertTrue(body.contains("统计周期：昨天"))
            assertTrue(body.contains("¥36"))
            assertFalse(body.contains("小王"))
            assertFalse(body.contains("餐饮美食"))
            assertFalse(body.contains("每日均摊损耗"))
            assertFalse(body.contains("云盘订阅"))
            assertFalse(body.contains("资产损耗与订阅"))
            assertFalse(body.contains("历史里的朋友"))
        }
    }

    @Test
    fun missingOrUndecodableImageFailsBeforeAnyRequest() = runBlocking {
        startFakeServer().use { fake ->
            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port),
                systemPrompt = "system",
                userText = "看这张小票",
                imageLocalPath = "C:/definitely-not-exists/opencode-missing-receipt.jpg",
                allowLocalCleartext = true
            )
            assertFalse(result.success)
            assertTrue(result.errorMessage.contains("图片"))
            assertEquals(0, fake.bodies.size)
            assertEquals(0, fake.authHeaders.size)
        }
    }

    @Test
    fun missingApiKeyMakesNoNetworkCall() = runBlocking {
        startFakeServer().use { fake ->
            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port, key = ""),
                systemPrompt = "system",
                userText = "瑞幸咖啡18元"
            )
            assertFalse(result.success)
            assertTrue(result.errorMessage.contains("未填写"))
            assertEquals(0, fake.bodies.size)
            assertEquals(0, fake.authHeaders.size)
        }
    }

    @Test
    fun anthropicThinkingWithoutTextIsNotASuccessfulReply() = runBlocking {
        startFakeServer(AiProtocol.ANTHROPIC_COMPATIBLE, thinkingOnly = true).use { fake ->
            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port, protocol = AiProtocol.ANTHROPIC_COMPATIBLE),
                systemPrompt = "测试", userText = "午饭", imageLocalPath = null,
                history = emptyList(), allowLocalCleartext = true
            )
            assertFalse(result.success)
            assertTrue(result.errorMessage.isNotBlank())
        }
    }

    @Test
    fun anthropicProtocolAlsoReceivesMinimalPromptOnly() = runBlocking {
        startFakeServer(AiProtocol.ANTHROPIC_COMPATIBLE).use { fake ->
            val scopes = AiSendScopes.minimal()
            val systemPrompt = AiPromptBuilder.buildWriteSystemPrompt("2026-12-19", scopes, catalogs)
            val result = LlmHttpClient.chatCompletion(
                provider = provider(fake.port, protocol = AiProtocol.ANTHROPIC_COMPATIBLE),
                systemPrompt = systemPrompt,
                userText = "瑞幸咖啡18元",
                imageLocalPath = null,
                history = AiPromptBuilder.historyForRequest(listOf(LlmHistoryTurn("user", "历史标记")), scopes),
                allowLocalCleartext = true
            )
            assertTrue(result.success)
            assertEquals(1, fake.bodies.size)
            val body = fake.bodies.single()
            assertTrue(body.contains("瑞幸咖啡18元"))
            assertFalse(body.contains("历史标记"))
            for (privateName in listOf("三餐正餐", "日常账本", "小王", "美团", "微信零钱")) {
                assertFalse(body.contains(privateName))
            }
        }
    }
}

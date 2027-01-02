package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiUsageMetrics
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.tuanji.bookkeeping.BuildConfig
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import com.tuanji.bookkeeping.data.security.AttachmentStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.coroutineContext
import kotlin.math.max

data class LlmCallResult(
    val success: Boolean,
    val text: String = "",
    val errorMessage: String = "",
    val latencyMs: Long = 0L,
    val usage: AiUsageMetrics? = null
)

data class ModelFetchResult(
    val success: Boolean,
    val models: List<String> = emptyList(),
    val errorMessage: String = "",
    val latencyMs: Long = 0L
)

data class LlmHistoryTurn(
    val role: String, // "user" or "assistant"
    val text: String
)

object LlmHttpClient {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile
    internal var allowDebugCleartextInTests: Boolean = true

    internal fun effectiveAllowLocalCleartext(requested: Boolean): Boolean =
        BuildConfig.DEBUG && allowDebugCleartextInTests && requested

    suspend fun chatCompletion(
        provider: AiProviderEntity,
        systemPrompt: String,
        userText: String,
        imageLocalPath: String? = null,
        maxTokens: Int = 3072,
        history: List<LlmHistoryTurn> = emptyList(),
        timeoutMs: Int? = null,
        allowLocalCleartext: Boolean = BuildConfig.DEBUG,
        statementPages: List<ByteArray> = emptyList(),
        onReasoning: (() -> Unit)? = null
    ): LlmCallResult = complete(
        provider, systemPrompt, userText, imageLocalPath, maxTokens, history, timeoutMs,
        allowLocalCleartext, statementPages, onDelta = null, onReasoning = onReasoning
    )

    suspend fun chatCompletionStreaming(
        provider: AiProviderEntity,
        systemPrompt: String,
        userText: String,
        imageLocalPath: String? = null,
        maxTokens: Int = 3072,
        history: List<LlmHistoryTurn> = emptyList(),
        timeoutMs: Int? = null,
        allowLocalCleartext: Boolean = BuildConfig.DEBUG,
        statementPages: List<ByteArray> = emptyList(),
        onReasoning: (() -> Unit)? = null,
        onDelta: (String) -> Unit
    ): LlmCallResult = complete(
        provider, systemPrompt, userText, imageLocalPath, maxTokens, history, timeoutMs,
        allowLocalCleartext, statementPages, onDelta = onDelta, onReasoning = onReasoning
    )

    private suspend fun complete(
        provider: AiProviderEntity,
        systemPrompt: String,
        userText: String,
        imageLocalPath: String?,
        maxTokens: Int,
        history: List<LlmHistoryTurn>,
        timeoutMs: Int?,
        allowLocalCleartext: Boolean,
        statementPages: List<ByteArray>,
        onDelta: ((String) -> Unit)?,
        onReasoning: (() -> Unit)?
    ): LlmCallResult = withContext(Dispatchers.IO) {
        if (provider.apiKey.isBlank()) {
            return@withContext LlmCallResult(false, errorMessage = "未填写 API Key")
        }
        val allowCleartext = effectiveAllowLocalCleartext(allowLocalCleartext)
        validateEndpointUrl(provider.baseUrl, allowLocalCleartext = allowCleartext)?.let { urlErr ->
            return@withContext LlmCallResult(false, errorMessage = urlErr)
        }
        if (statementPages.isNotEmpty() && (!provider.supportsVision || imageLocalPath != null)) {
            return@withContext LlmCallResult(false, errorMessage = "当前服务商无法接收 PDF 图片")
        }
        val imageBase64 = if (imageLocalPath != null && provider.supportsVision) {
            readFileAsCompressedJpegBase64(imageLocalPath)
        } else null
        if (imageLocalPath != null && provider.supportsVision && imageBase64 == null) {
            return@withContext LlmCallResult(
                success = false,
                errorMessage = "图片读取或解码失败，未上传；请重新选择图片或改用文字记账"
            )
        }
        val images = listOfNotNull(imageBase64) + statementPages.map { Base64.encodeToString(it, Base64.NO_WRAP) }
        val autoTimeoutMs = timeoutMs ?: if (onDelta != null || userText.length > 400 || images.isNotEmpty()) 90_000 else null
        val started = System.currentTimeMillis()
        runCatchingCancellable {
            when (provider.protocol) {
                AiProtocol.OPENAI_COMPATIBLE -> callOpenAiCompatible(
                    provider = provider,
                    systemPrompt = systemPrompt,
                    userText = userText,
                    images = images,
                    maxTokens = maxTokens,
                    history = history,
                    timeoutMs = autoTimeoutMs,
                    onDelta = onDelta,
                    onReasoning = onReasoning
                )
                AiProtocol.ANTHROPIC_COMPATIBLE -> callAnthropicCompatible(
                    provider = provider,
                    systemPrompt = systemPrompt,
                    userText = userText,
                    images = images,
                    maxTokens = maxTokens,
                    history = history,
                    timeoutMs = autoTimeoutMs,
                    onDelta = onDelta,
                    onReasoning = onReasoning
                )
            }
        }.fold(
            onSuccess = { (text, rawUsage) ->
                val elapsed = System.currentTimeMillis() - started
                val finalUsage = rawUsage
                    .copy(modelId = provider.modelId.trim(), latencyMs = elapsed, providerName = provider.name)
                LlmCallResult(
                    success = true,
                    text = text,
                    latencyMs = elapsed,
                    usage = finalUsage
                )
            },
            onFailure = { err ->
                LlmCallResult(
                    false,
                    errorMessage = friendlyError(err, provider.apiKey),
                    latencyMs = System.currentTimeMillis() - started
                )
            }
        )
    }

    suspend fun testConnection(provider: AiProviderEntity): LlmCallResult {
        // Disable extended thinking on lightweight ping so small maxTokens never triggers HTTP 400
        return chatCompletion(
            provider = provider.copy(thinkingEffort = ThinkingEffort.OFF),
            systemPrompt = "你是连通性检测服务，只回复 OK。",
            userText = "请只回复：连接成功",
            imageLocalPath = null,
            maxTokens = 64
        )
    }

    suspend fun fetchAvailableModels(
        provider: AiProviderEntity,
        allowLocalCleartext: Boolean = BuildConfig.DEBUG
    ): ModelFetchResult = withContext(Dispatchers.IO) {
        if (provider.apiKey.isBlank()) {
            return@withContext ModelFetchResult(false, errorMessage = "请先填写 API Key")
        }
        if (provider.baseUrl.isBlank()) {
            return@withContext ModelFetchResult(false, errorMessage = "请先填写接口地址")
        }
        val allowCleartext = effectiveAllowLocalCleartext(allowLocalCleartext)
        validateEndpointUrl(provider.baseUrl, allowLocalCleartext = allowCleartext)?.let { urlErr ->
            return@withContext ModelFetchResult(false, errorMessage = urlErr)
        }
        val started = System.currentTimeMillis()
        runCatchingCancellable {
            val rawBase = provider.baseUrl.trim().trimEnd('/')
                .removeSuffix("/chat/completions")
                .removeSuffix("/messages")
            val endpoint = when (provider.protocol) {
                AiProtocol.OPENAI_COMPATIBLE -> if (rawBase.endsWith("/models")) rawBase else "$rawBase/models"
                AiProtocol.ANTHROPIC_COMPATIBLE -> when {
                    rawBase.endsWith("/models") -> rawBase
                    rawBase.endsWith("/v1") -> "$rawBase/models"
                    else -> "$rawBase/v1/models"
                }
            }
            val headers = buildMap {
                put("Authorization", "Bearer ${provider.apiKey.trim()}")
                put("Accept", "application/json")
                put("User-Agent", "TuanJi-Android/1.0")
                if (provider.protocol == AiProtocol.ANTHROPIC_COMPATIBLE) {
                    put("x-api-key", provider.apiKey.trim())
                    put("anthropic-version", "2023-06-01")
                }
                if (rawBase.contains("opencode.ai", ignoreCase = true)) {
                    put("x-opencode-session", "ses_tuanji_android_001")
                }
            }
            val responseBody = executeGet(endpoint, headers, secretToRedact = provider.apiKey)
            parseModelIds(responseBody)
        }.fold(
            onSuccess = { ids ->
                if (ids.isEmpty()) {
                    ModelFetchResult(false, errorMessage = "接口未返回可用模型列表，可手动输入模型名称", latencyMs = System.currentTimeMillis() - started)
                } else {
                    ModelFetchResult(true, models = ids, latencyMs = System.currentTimeMillis() - started)
                }
            },
            onFailure = { err ->
                ModelFetchResult(
                    false,
                    errorMessage = friendlyError(err, provider.apiKey),
                    latencyMs = System.currentTimeMillis() - started
                )
            }
        )
    }

    internal fun isLocalCleartextEndpoint(rawUrl: String): Boolean {
        val parsed = runCatching { URL(rawUrl.trim()) }.getOrNull() ?: return false
        return parsed.protocol.equals("http", ignoreCase = true) &&
            parsed.host.lowercase() in LOCAL_CLEARTEXT_HOSTS
    }

    internal fun isNonLocalHttpEndpoint(rawUrl: String): Boolean {
        val parsed = runCatching { URL(rawUrl.trim()) }.getOrNull() ?: return false
        val host = parsed.host.lowercase()
        return parsed.protocol.equals("http", ignoreCase = true) &&
            host.isNotBlank() &&
            host !in LOCAL_CLEARTEXT_HOSTS
    }

    internal fun validateEndpointUrl(
        rawUrl: String,
        allowLocalCleartext: Boolean = BuildConfig.DEBUG
    ): String? {
        val effectiveAllowLocalCleartext = effectiveAllowLocalCleartext(allowLocalCleartext)
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "请先填写接口地址"
        val parsed = runCatching { URL(trimmed) }.getOrNull() ?: return "接口地址格式不正确"
        val scheme = parsed.protocol.lowercase()
        val host = parsed.host.lowercase()
        if (host.isBlank()) return "接口地址缺少域名或主机"
        if (scheme == "https") return null
        if (scheme == "http" && host in LOCAL_CLEARTEXT_HOSTS) {
            return if (effectiveAllowLocalCleartext) {
                null
            } else {
                "正式版仅允许 HTTPS 接口；如需连接本机模型服务，请配置 HTTPS 或使用调试版"
            }
        }
        if (scheme == "http") {
            return if (effectiveAllowLocalCleartext) {
                "为保护密钥安全，公网接口仅允许 HTTPS（调试版仅 localhost / 127.0.0.1 / 10.0.2.2 允许 HTTP）"
            } else {
                "为保护密钥安全，接口仅允许 HTTPS"
            }
        }
        return "仅支持 HTTPS 接口协议"
    }

    private val LOCAL_CLEARTEXT_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

    private fun redactSecret(text: String, secretToRedact: String): String {
        val secret = secretToRedact.trim()
        return if (secret.length >= 6) text.replace(secret, "***") else text
    }

    private fun readErrorStreamBounded(
        reader: BufferedReader,
        maxChars: Int = 65_536,
        checkCancelled: () -> Unit = {}
    ): String {
        val sb = StringBuilder()
        val buf = CharArray(2048)
        while (sb.length < maxChars) {
            checkCancelled()
            val toRead = minOf(buf.size, maxChars - sb.length)
            val n = reader.read(buf, 0, toRead)
            if (n < 0) break
            sb.append(buf, 0, n)
        }
        return sb.toString()
    }

    private fun friendlyError(err: Throwable, secretToRedact: String = ""): String {
        val base = when (err) {
            is UnknownHostException -> "无法连接服务器，请检查网络或接口地址"
            is SocketTimeoutException -> "请求超时，请稍后再试"
            is SSLException -> "安全连接失败（SSL），请检查接口地址或代理"
            else -> err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName
        }
        return redactSecret(base, secretToRedact)
    }

    private fun parseModelIds(responseBody: String): List<String> {
        val root = json.parseToJsonElement(responseBody)
        val arr = when (root) {
            is JsonArray -> root
            is JsonObject -> root["data"] as? JsonArray ?: root["models"] as? JsonArray
            else -> null
        } ?: return emptyList()
        return arr.mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull
                is JsonObject -> el["id"]?.jsonPrimitive?.contentOrNull
                    ?: el["name"]?.jsonPrimitive?.contentOrNull
                else -> null
            }
        }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    private suspend fun callOpenAiCompatible(
        provider: AiProviderEntity,
        systemPrompt: String,
        userText: String,
        images: List<String>,
        maxTokens: Int,
        history: List<LlmHistoryTurn>,
        timeoutMs: Int?,
        onDelta: ((String) -> Unit)?,
        onReasoning: (() -> Unit)?
    ): Pair<String, AiUsageMetrics> {
        val base = provider.baseUrl.trim().trimEnd('/')
        val endpoint = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"

        val userContentElement = if (images.isNotEmpty()) {
            buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", userText)
                })
                for (imageBase64 in images) add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject {
                        put("url", "data:image/jpeg;base64,$imageBase64")
                    })
                })
            }
        } else {
            JsonPrimitive(userText)
        }

        fun buildBody(includeReasoningEffort: Boolean, includeStreamOptions: Boolean): String = buildJsonObject {
            put("model", provider.modelId.trim())
            put("temperature", 0.2)
            put("max_tokens", maxTokens)
            if (onDelta != null) {
                put("stream", true)
                if (includeStreamOptions) {
                    put("stream_options", buildJsonObject { put("include_usage", true) })
                }
            }
            // Hy4 Flash defaults to thinking even when reasoning_effort is omitted.
            if (provider.modelId.trim() == "hy4-flash" && provider.thinkingEffort == ThinkingEffort.OFF) {
                put("thinking", buildJsonObject { put("type", "disabled") })
            } else if (includeReasoningEffort && provider.thinkingEffort != ThinkingEffort.OFF) {
                put("reasoning_effort", provider.thinkingEffort.apiValue)
            }
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                history.forEach { turn ->
                    add(buildJsonObject {
                        put("role", turn.role)
                        put("content", turn.text)
                    })
                }
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userContentElement)
                })
            })
        }.toString()

        val headers = buildMap {
            put("Authorization", "Bearer ${provider.apiKey.trim()}")
            put("Content-Type", "application/json")
            put("User-Agent", "TuanJi-Android/1.0")
            if (base.contains("opencode.ai", ignoreCase = true)) {
                put("x-opencode-session", "ses_tuanji_android_001")
            }
        }

        var includeReasoningEffort = provider.thinkingEffort != ThinkingEffort.OFF
        var includeStreamOptions = onDelta != null
        while (true) {
            try {
                return executePost(
                    endpoint,
                    buildBody(includeReasoningEffort, includeStreamOptions),
                    headers,
                    timeoutMs,
                    provider.protocol,
                    onDelta,
                    onReasoning = onReasoning,
                    secretToRedact = provider.apiKey
                )
            } catch (err: HttpError) {
                if (err.code != 400) throw err
                val detail = err.redactedDetail
                val dropReasoning = includeReasoningEffort && detail.contains("reasoning_effort", ignoreCase = true)
                val dropStreamOptions = includeStreamOptions && (
                    detail.contains("stream_options", ignoreCase = true) ||
                        detail.contains("include_usage", ignoreCase = true)
                    )
                if (!dropReasoning && !dropStreamOptions) throw err
                if (dropReasoning) includeReasoningEffort = false
                if (dropStreamOptions) includeStreamOptions = false
            }
        }
    }

    private fun parseOpenAi(responseBody: String): Pair<String, AiUsageMetrics> {
        val root = json.parseToJsonElement(responseBody).jsonObject
        val choices = root["choices"]?.jsonArray
            ?: error("返回体缺少 choices 字段：${responseBody.take(180)}")
        val firstChoice = choices.firstOrNull()?.jsonObject
        val finishReason = firstChoice?.get("finish_reason")?.jsonPrimitive?.contentOrNull.orEmpty()
        val firstMsg = firstChoice?.get("message")?.jsonObject
        val contentEl = firstMsg?.get("content")
        val contentText = when (contentEl) {
            is JsonPrimitive -> contentEl.contentOrNull.orEmpty()
            is JsonArray -> contentEl.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("\n")
            else -> ""
        }
        val usage = AiUsageParser.parseOpenAiUsage(root["usage"] as? JsonObject)
        if (contentText.isBlank()) {
            val hasReasoning = !firstMsg?.get("reasoning_content")?.jsonPrimitive?.contentOrNull.isNullOrBlank() ||
                usage.safeReasoningTokens > 0
            if (hasReasoning && finishReason == "length") {
                error(THINKING_LIMIT_ERROR)
            }
            error("模型未返回有效文本内容（finish_reason=${finishReason.ifBlank { "unknown" }}）")
        }
        return contentText to usage
    }

    private suspend fun callAnthropicCompatible(
        provider: AiProviderEntity,
        systemPrompt: String,
        userText: String,
        images: List<String>,
        maxTokens: Int,
        history: List<LlmHistoryTurn>,
        timeoutMs: Int?,
        onDelta: ((String) -> Unit)?,
        onReasoning: (() -> Unit)?
    ): Pair<String, AiUsageMetrics> {
        val base = provider.baseUrl.trim().trimEnd('/')
        val endpoint = when {
            base.endsWith("/v1/messages") -> base
            base.endsWith("/v1") -> "$base/messages"
            else -> "$base/v1/messages"
        }

        val userContent = buildJsonArray {
            for (imageBase64 in images) {
                add(buildJsonObject {
                    put("type", "image")
                    put("source", buildJsonObject {
                        put("type", "base64")
                        put("media_type", "image/jpeg")
                        put("data", imageBase64)
                    })
                })
            }
            add(buildJsonObject {
                put("type", "text")
                put("text", userText)
            })
        }

        val thinkingBudget = when (provider.thinkingEffort) {
            ThinkingEffort.LOW -> 1024
            ThinkingEffort.MEDIUM -> 4096
            ThinkingEffort.HIGH -> 8192
            ThinkingEffort.OFF -> 0
        }
        // Anthropic requires max_tokens > budget_tokens whenever thinking is enabled
        val effectiveMaxTokens = if (thinkingBudget > 0) {
            max(maxTokens, thinkingBudget + 1024)
        } else {
            maxTokens
        }

        // Ensure strict alternating user/assistant history for Anthropic Messages API
        val normalizedHistory = mutableListOf<LlmHistoryTurn>()
        for (turn in history) {
            if (normalizedHistory.isEmpty() && turn.role != "user") continue
            if (normalizedHistory.lastOrNull()?.role == turn.role) {
                val prev = normalizedHistory.removeAt(normalizedHistory.lastIndex)
                normalizedHistory.add(prev.copy(text = "${prev.text}\n${turn.text}"))
            } else {
                normalizedHistory.add(turn)
            }
        }
        if (normalizedHistory.lastOrNull()?.role == "user") {
            normalizedHistory.removeAt(normalizedHistory.lastIndex)
        }

        val body = buildJsonObject {
            put("model", provider.modelId.trim())
            put("max_tokens", effectiveMaxTokens)
            if (onDelta != null) put("stream", true)
            if (thinkingBudget > 0) {
                put("thinking", buildJsonObject {
                    put("type", "enabled")
                    put("budget_tokens", thinkingBudget)
                })
            }
            put("system", systemPrompt)
            put("messages", buildJsonArray {
                normalizedHistory.forEach { turn ->
                    add(buildJsonObject {
                        put("role", turn.role)
                        put("content", turn.text)
                    })
                }
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userContent)
                })
            })
        }.toString()

        val headers = buildMap {
            put("x-api-key", provider.apiKey.trim())
            put("Authorization", "Bearer ${provider.apiKey.trim()}")
            put("anthropic-version", "2023-06-01")
            put("Content-Type", "application/json")
            put("User-Agent", "TuanJi-Android/1.0")
            if (base.contains("opencode.ai", ignoreCase = true)) {
                put("x-opencode-session", "ses_tuanji_android_001")
            }
        }

        return executePost(
            endpoint,
            body,
            headers,
            timeoutMs,
            provider.protocol,
            onDelta,
            onReasoning = onReasoning,
            secretToRedact = provider.apiKey
        )
    }

    private fun parseAnthropic(responseBody: String): Pair<String, AiUsageMetrics> {
        val root = json.parseToJsonElement(responseBody).jsonObject
        val contentArr = root["content"]?.jsonArray
            ?: error("返回体缺少 content 字段：${responseBody.take(180)}")
        val contentText = contentArr.mapNotNull { item ->
            val obj = item as? JsonObject
            if (obj?.get("type")?.jsonPrimitive?.contentOrNull == "text") {
                obj["text"]?.jsonPrimitive?.contentOrNull
            } else null
        }.joinToString("\n")
        val usage = AiUsageParser.parseAnthropicUsage(root["usage"] as? JsonObject)
        if (contentText.isBlank()) error("模型未返回有效文本内容，请稍后重试")
        return contentText to usage
    }

    private suspend fun executeGet(
        urlStr: String,
        headers: Map<String, String>,
        secretToRedact: String = ""
    ): String {
        coroutineContext.ensureActive()
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        val cancelled = AtomicBoolean(false)
        return try {
            suspendCancellableCoroutine { call ->
                fun checkCancelled() {
                    if (cancelled.get() || !call.isActive) {
                        conn.disconnectQuietly()
                        throw CancellationException("请求已取消")
                    }
                    call.context.ensureActive()
                }
                call.invokeOnCancellation {
                    cancelled.set(true)
                    Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                        conn.disconnectQuietly()
                    }
                }
                val outcome = try {
                    checkCancelled()
                    val code = conn.responseCode
                    checkCancelled()
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val text = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        if (code in 200..299) {
                            readBoundedText(reader, MAX_FALLBACK_BODY_CHARS, ::checkCancelled)
                        } else {
                            readErrorStreamBounded(reader, checkCancelled = ::checkCancelled)
                        }
                    }.orEmpty()
                    checkCancelled()
                    if (code !in 200..299) {
                        error("HTTP $code：${redactSecret(text, secretToRedact).take(200)}")
                    }
                    Result.success(text)
                } catch (ce: CancellationException) {
                    conn.disconnectQuietly()
                    if (call.isActive) call.cancel(ce)
                    return@suspendCancellableCoroutine
                } catch (err: Throwable) {
                    if (cancelled.get() || !call.isActive) {
                        conn.disconnectQuietly()
                        if (call.isActive) call.cancel(CancellationException("请求已取消", err))
                        return@suspendCancellableCoroutine
                    }
                    Result.failure(err)
                }
                if (call.isActive) call.resumeWith(outcome)
            }
        } finally {
            conn.disconnectQuietly()
        }
    }

    private class HttpError(val code: Int, detail: String, secretToRedact: String) :
        Exception("HTTP $code：${redactSecret(detail, secretToRedact).take(240)}") {
        val redactedDetail: String = redactSecret(detail, secretToRedact)
    }

    private fun HttpURLConnection.disconnectQuietly() {
        try {
            disconnect()
        } catch (_: Throwable) {
            // 关闭连接失败不影响取消/收尾流程
        }
    }

    private suspend fun executePost(
        urlStr: String,
        body: String,
        headers: Map<String, String>,
        timeoutMs: Int?,
        protocol: AiProtocol,
        onDelta: ((String) -> Unit)?,
        onReasoning: (() -> Unit)? = null,
        secretToRedact: String = ""
    ): Pair<String, AiUsageMetrics> {
        coroutineContext.ensureActive()
        val effectiveTimeout = timeoutMs?.coerceAtLeast(500) ?: 60_000
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = if (timeoutMs != null) effectiveTimeout else 20_000
            readTimeout = effectiveTimeout
            doOutput = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (onDelta != null) setRequestProperty("Accept", "text/event-stream, application/json")
        }
        val cancelled = AtomicBoolean(false)
        return try {
            suspendCancellableCoroutine { call ->
                fun checkCancelled() {
                    if (cancelled.get() || !call.isActive) {
                        conn.disconnectQuietly()
                        throw CancellationException("请求已取消")
                    }
                    call.context.ensureActive()
                }
                // 阻塞读不会响应协程取消。断开连接也可能阻塞，不能在点击停止的主线程执行。
                call.invokeOnCancellation {
                    cancelled.set(true)
                    Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                        conn.disconnectQuietly()
                    }
                }
                val outcome = try {
                    checkCancelled()
                    val payloadBytes = body.toByteArray(Charsets.UTF_8)
                    val output = conn.outputStream
                    checkCancelled()
                    output.use { it.write(payloadBytes) }
                    checkCancelled()
                    val code = conn.responseCode
                    checkCancelled()
                    if (code !in 200..299) {
                        val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use {
                            readErrorStreamBounded(it)
                        }.orEmpty()
                        throw HttpError(code, errText, secretToRedact)
                    }
                    fun parseBody(bodyText: String) = when (protocol) {
                        AiProtocol.OPENAI_COMPATIBLE -> parseOpenAi(bodyText)
                        AiProtocol.ANTHROPIC_COMPATIBLE -> parseAnthropic(bodyText)
                    }
                    val result = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        if (onDelta == null) {
                            val fullText = readBoundedText(reader, MAX_FALLBACK_BODY_CHARS, ::checkCancelled)
                            checkCancelled()
                            parseBody(fullText)
                        } else {
                            readStreamingReply(
                                reader = reader,
                                protocol = protocol,
                                parseBody = ::parseBody,
                                checkCancelled = ::checkCancelled,
                                onReasoning = onReasoning
                            ) { delta ->
                                checkCancelled()
                                onDelta(delta)
                            }
                        }
                    }
                    Result.success(result)
                } catch (ce: CancellationException) {
                    conn.disconnectQuietly()
                    if (call.isActive) call.cancel(ce)
                    return@suspendCancellableCoroutine
                } catch (err: Throwable) {
                    if (cancelled.get() || !call.isActive) {
                        conn.disconnectQuietly()
                        if (call.isActive) call.cancel(CancellationException("请求已取消", err))
                        return@suspendCancellableCoroutine
                    }
                    Result.failure(err)
                }
                if (call.isActive) call.resumeWith(outcome)
            }
        } finally {
            conn.disconnectQuietly()
        }
    }

    private fun readFileAsCompressedJpegBase64(path: String): String? {
        val f = File(path)
        if (!f.exists()) return null
        return runCatching {
            val bytes = AttachmentStorage.readPlainBytes(f)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val sampleSize = ReceiptEvidence.sampleSize(bounds.outWidth, bounds.outHeight)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return@runCatching null
            try {
                val baos = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }
}

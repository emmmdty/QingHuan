package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import kotlin.system.exitProcess

/**
 * 真实外部模型评测入口（仅通过 scripts/run_external_model_eval.ps1 / Gradle 专项任务运行）。
 * API Key 只从环境变量 QH_REAL_LLM_API_KEY 读取，不写入文件、不打印、不进入报告。
 */
private val outputJson = Json { prettyPrint = true }

fun main() {
    val apiKey = System.getenv("QH_REAL_LLM_API_KEY")?.trim().orEmpty()
    val reportPath = System.getenv("QH_REAL_LLM_REPORT_PATH")?.trim()?.takeIf { it.isNotEmpty() }
        ?: "build/reports/external-model-eval/report.json"
    if (apiKey.isEmpty()) {
        val notRun = buildJsonObject {
            put("status", "NOT_RUN")
            put("reason", "缺少环境变量 QH_REAL_LLM_API_KEY，未发起任何网络请求")
            put("command", "pwsh -NoProfile -File scripts/run_external_model_eval.ps1")
            put("reportPath", reportPath)
        }
        println(outputJson.encodeToString(JsonObject.serializer(), notRun))
        exitProcess(2)
    }

    val baseUrl = System.getenv("QH_REAL_LLM_BASE_URL")?.trim()?.takeIf { it.isNotEmpty() }
        ?: "https://opencode.ai/inference/go/openai/v1"
    val modelId = System.getenv("QH_REAL_LLM_MODEL")?.trim()?.takeIf { it.isNotEmpty() }
        ?: "hy4-flash"
    val concurrency = envInt("QH_REAL_LLM_CONCURRENCY", 1, 1, 8)
    val timeoutMs = envInt("QH_REAL_LLM_TIMEOUT_MS", 30_000, 500, 180_000)
    val maxRetries = envInt("QH_REAL_LLM_MAX_RETRIES", 0, 0, 6)
    val retryDelayMs = envLong("QH_REAL_LLM_RETRY_DELAY_MS", 300L, 0L, 10_000L)
    val caseLimit = System.getenv("QH_REAL_LLM_CASE_LIMIT")?.trim()?.toIntOrNull()?.takeIf { it > 0 }

    val provider = AiProviderEntity(
        id = 9001L,
        name = "OpenCode Go",
        category = AiProviderCategory.TOKEN_PLAN,
        protocol = AiProtocol.OPENAI_COMPATIBLE,
        baseUrl = baseUrl,
        apiKey = apiKey,
        modelId = modelId,
        thinkingEffort = ThinkingEffort.OFF,
        supportsVision = false,
        isActive = true,
        isEnabled = true,
        isBuiltIn = false
    )
    val config = ExternalEvalConfig(
        concurrency = concurrency,
        timeoutMs = timeoutMs,
        maxRetries = maxRetries,
        retryDelayMs = retryDelayMs,
        caseLimit = caseLimit
    )
    // Validate before any mode can create its first request, including the capabilities runner.
    val runner = try {
        ExternalModelEvalRunner(provider = provider, config = config)
    } catch (_: IllegalArgumentException) {
        System.err.println("评测夹具缺失或与受信合成清单不符，未发送请求")
        exitProcess(2)
    }
    if (System.getenv("QH_REAL_LLM_CAPABILITIES") == "1") {
        val capRunner = ExternalCapabilityEvalRunner(provider = provider, timeoutMs = timeoutMs.coerceAtLeast(60_000))
        val capReport = runBlocking { capRunner.run() }
        val outFile = File(reportPath)
        outFile.parentFile?.mkdirs()
        outFile.writeText(capRunner.encodeReport(capReport) + "\n", Charsets.UTF_8)
        val summary = buildJsonObject {
            put("status", capReport.status)
            put("model", capReport.model)
            put("baseUrl", capReport.baseUrl)
            put("reportPath", outFile.path)
            put("totalCases", capReport.totalCases)
            put("passedCases", capReport.passedCases)
            put("passRate", capReport.passRate)
        }
        println(outputJson.encodeToString(JsonObject.serializer(), summary))
        capReport.cases.forEach { c ->
            val mark = if (c.passed) "PASS" else "FAIL"
            println("[$mark] ${c.id} (${c.latencyMs}ms, steps=${c.steps}, tools=${c.toolsCalled}): ${c.detail} | reply=${c.replyPreview}")
        }
        if (capReport.status != "COMPLETED") {
            exitProcess(3)
        }
        return
    }
    if (System.getenv("QH_REAL_LLM_LIMITS") == "1") {
        val results = runBlocking { runner.probeLimits() }
        val file = File(reportPath)
        file.parentFile?.mkdirs()
        file.writeText(outputJson.encodeToString(results))
        results.forEach(::println)
        return
    }
    val report = runBlocking { runner.run() }
    val reportJson = runner.encodeReport(report)
    val outFile = File(reportPath)
    outFile.parentFile?.mkdirs()
    outFile.writeText(reportJson + "\n", Charsets.UTF_8)

    val summary = buildJsonObject {
        put("status", report.status)
        put("model", report.model)
        put("baseUrl", report.baseUrl)
        put("reportPath", outFile.path)
        put("totalCases", report.totalCases)
        put("httpSuccessCases", report.httpSuccessCases)
        put("httpFailedCases", report.httpFailedCases)
        put("caseSuccessRate", report.caseSuccessRate)
        put("totalAttempts", report.totalAttempts)
        put("attemptErrors", report.attemptErrors)
        put("attemptErrorRate", report.attemptErrorRate)
        put("retryCount", report.retryCount)
        put("parseSuccessCount", report.parseSuccessCount)
        put("parseSuccessRate", report.parseSuccessRate)
        put("amountAccuracy", report.accuracy.amountAccuracy)
        put("directionAccuracy", report.accuracy.directionAccuracy)
        put("categoryAccuracy", report.accuracy.categoryAccuracy)
        put("dateAccuracy", report.accuracy.dateAccuracy)
        put("fullFieldMatchRate", report.accuracy.fullFieldMatchRate)
        put("rejectionAccuracy", report.accuracy.rejectionAccuracy)
        put("idempotencyRate", report.idempotency.idempotencyRate?.toString() ?: "n/a")
        put("uniqueDatabaseRows", report.idempotency.uniqueDatabaseRows)
        put("p95LatencyMs", report.latency.p95Ms)
    }
    println(outputJson.encodeToString(JsonObject.serializer(), summary))
    if (report.status != "COMPLETED") {
        exitProcess(3)
    }
}

private fun envInt(name: String, default: Int, min: Int, max: Int): Int =
    System.getenv(name)?.trim()?.toIntOrNull()?.coerceIn(min, max) ?: default

private fun envLong(name: String, default: Long, min: Long, max: Long): Long =
    System.getenv(name)?.trim()?.toLongOrNull()?.coerceIn(min, max) ?: default

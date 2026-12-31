package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiDraftCatalogAdapter
import com.tuanji.bookkeeping.ai.AiPromptBuilder
import com.tuanji.bookkeeping.ai.AiPromptCatalogs
import com.tuanji.bookkeeping.ai.AiProtocolCodec
import com.tuanji.bookkeeping.ai.AiSendScopes
import com.tuanji.bookkeeping.ai.LlmCallResult
import com.tuanji.bookkeeping.ai.LlmHttpClient
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.LocalLedgerHarnessExecutor
import com.tuanji.bookkeeping.domain.CreateTransactionCommand
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerRootKind
import com.tuanji.bookkeeping.domain.LedgerTimePrecision
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.TransactionCreatePayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

@Serializable
data class ExternalEvalRunConfig(
    val model: String,
    val baseUrl: String,
    val concurrency: Int,
    val timeoutMs: Int,
    val maxRetries: Int,
    val retryDelayMs: Long,
    val caseLimit: Int? = null,
    val caseCount: Int = 0
)

@Serializable
data class LatencyStats(
    val count: Int = 0,
    val meanMs: Double = 0.0,
    val p50Ms: Long = 0L,
    val p95Ms: Long = 0L,
    val maxMs: Long = 0L
)

@Serializable
data class EvalAccuracy(
    val bookkeepingCases: Int = 0,
    val amountCorrect: Int = 0,
    val directionCorrect: Int = 0,
    val categoryCorrect: Int = 0,
    val dateCorrect: Int = 0,
    val fullFieldMatch: Int = 0,
    val amountAccuracy: Double = 0.0,
    val directionAccuracy: Double = 0.0,
    val categoryAccuracy: Double = 0.0,
    val dateAccuracy: Double = 0.0,
    val fullFieldMatchRate: Double = 0.0,
    val rejectionCases: Int = 0,
    val rejectionCorrect: Int = 0,
    val rejectionAccuracy: Double = 0.0
)

@Serializable
data class EvalIdempotency(
    val parsedValidDrafts: Int = 0,
    val writeSubmissionAttempts: Int = 0,
    val duplicateSubmissions: Int = 0,
    val duplicateSuppressed: Int = 0,
    val uniqueDatabaseRows: Int = 0,
    val persistWriteCalls: Int = 0,
    val persistAttemptCalls: Int = 0,
    val persistSourceDraftDedupeHits: Int = 0,
    val idempotencyRate: Double? = null
)

@Serializable
data class EvalCaseResult(
    val id: String,
    val kind: String,
    val attempts: Int = 0,
    val httpSuccess: Boolean = false,
    val latencyMs: Long = 0L,
    val totalLatencyMs: Long = 0L,
    val parseSuccess: Boolean = false,
    val action: String? = null,
    val draftCount: Int = 0,
    val amountCorrect: Boolean? = null,
    val directionCorrect: Boolean? = null,
    val categoryCorrect: Boolean? = null,
    val dateCorrect: Boolean? = null,
    val rejectionCorrect: Boolean? = null,
    val error: String? = null
)

@Serializable
data class ExternalEvalReport(
    val status: String = "COMPLETED",
    val model: String = "",
    val baseUrl: String = "",
    val startedAt: String = "",
    val finishedAt: String = "",
    val config: ExternalEvalRunConfig,
    val totalCases: Int = 0,
    val httpSuccessCases: Int = 0,
    val httpFailedCases: Int = 0,
    val caseSuccessRate: Double = 0.0,
    val totalAttempts: Int = 0,
    val attemptErrors: Int = 0,
    val attemptErrorRate: Double = 0.0,
    val retryCount: Int = 0,
    val latency: LatencyStats = LatencyStats(),
    val parseSuccessCount: Int = 0,
    val parseSuccessRate: Double = 0.0,
    val overallParseRate: Double = 0.0,
    val accuracy: EvalAccuracy = EvalAccuracy(),
    val idempotency: EvalIdempotency = EvalIdempotency(),
    val results: List<EvalCaseResult> = emptyList()
)

private data class InternalCase(
    val id: String,
    val kind: String,
    val text: String,
    val expected: ExpectedDraft? = null,
    val expectedAction: String = "create_drafts"
)

private data class AttemptOutcome(
    val case: InternalCase,
    val result: LlmCallResult?,
    val attempts: Int,
    val attemptLatenciesMs: List<Long>,
    val attemptErrors: Int,
    val lastError: String?
)

/**
 * 真实外部模型评测核心：真用的是 app 的 OpenAI-compatible provider、`LlmHttpClient`、
 * `AiProtocolCodec` 与 `AiDraftCatalogAdapter`，支持串行/有限并发、超时、重试、
 * 错误率、延迟、解析成功率、金额/方向/分类正确率和写入幂等性统计。
 */
class ExternalModelEvalRunner(
    private val provider: AiProviderEntity,
    private val config: ExternalEvalConfig = ExternalEvalConfig(),
    private val fixture: NaturalCasesFixture = RealBillFixtures.naturalCases,
    private val categories: List<CategoryEntity> = RealBillCatalog.categories,
    private val ledgers: List<LedgerEntity> = RealBillCatalog.ledgers,
    private val people: List<PersonEntity> = RealBillCatalog.people,
    private val platforms: List<PlatformEntity> = RealBillCatalog.platforms,
    private val accounts: List<PaymentAccountEntity> = RealBillCatalog.accounts,
    private val referenceDate: String = fixture.referenceDate,
    private val requestTimeoutMs: Int = config.timeoutMs
) {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    private fun buildCases(): List<InternalCase> {
        val booking = fixture.bookkeepingCases.map {
            InternalCase(id = it.id, kind = "bookkeeping", text = it.text, expected = it.expected)
        }
        val rejections = fixture.rejectionCases.map {
            InternalCase(id = it.id, kind = "rejection", text = it.text, expectedAction = it.modelExpectedAction)
        }
        val all = booking + rejections
        val limit = config.caseLimit
        return if (limit != null && limit > 0) all.take(limit) else all
    }

    private fun systemPrompt(): String {
        val scopes = AiSendScopes(
            sendHistory = false,
            sendCategories = true,
            sendLedgers = true,
            sendPlatforms = true,
            sendAccounts = true,
            sendPeople = false,
            sendAnalysisExtras = false,
            sendImages = false,
            sendMerchants = false
        )
        val catalogs = AiPromptCatalogs(
            categorySummary = categories.filterNot { it.isArchived }.groupBy { it.rootType }.entries.joinToString("\n") { (root, list) ->
                val leaves = list.filter { it.parentId != null }.ifEmpty { list }
                "${root.name}(${root.label}): ${leaves.joinToString("、") { it.name }}"
            },
            ledgerNames = ledgers.filter { !it.isArchived }.map { it.name },
            peopleNames = emptyList(),
            platformNames = platforms.filter { !it.isArchived }.map { it.name },
            accountNames = accounts.filter { !it.isArchived }.map { it.name }
        )
        return AiPromptBuilder.buildWriteSystemPrompt(referenceDate, scopes, catalogs)
    }

    private suspend fun callOnce(systemPrompt: String, userText: String): LlmCallResult {
        val result = try {
            LlmHttpClient.chatCompletion(
                provider = provider,
                systemPrompt = systemPrompt,
                userText = userText,
                maxTokens = AiPromptBuilder.writeMaxTokens(provider.modelId, userText),
                timeoutMs = requestTimeoutMs,
                allowLocalCleartext = LlmHttpClient.isLocalCleartextEndpoint(provider.baseUrl)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            LlmCallResult(success = false, errorMessage = t.message ?: t.javaClass.simpleName)
        }
        return result.copy(errorMessage = sanitize(result.errorMessage))
    }

    private fun sanitize(text: String): String {
        val secret = provider.apiKey
        val redacted = if (secret.length >= 6) text.replace(secret, "***") else text
        return redacted.replace("\r", " ").replace("\n", " ").take(300)
    }

    private suspend fun runCase(systemPrompt: String, case: InternalCase): AttemptOutcome {
        val latencies = mutableListOf<Long>()
        var last: LlmCallResult? = null
        var errors = 0
        var lastError: String? = null
        var attempt = 0
        while (attempt <= config.maxRetries) {
            attempt++
            val result = callOnce(systemPrompt, case.text)
            last = result
            latencies += result.latencyMs
            if (result.success) break
            errors++
            lastError = result.errorMessage.ifBlank { "request failed" }
            if (attempt <= config.maxRetries && config.retryDelayMs > 0) {
                delay(config.retryDelayMs * attempt)
            }
        }
        return AttemptOutcome(case, last, attempt, latencies, errors, lastError)
    }

    // 只校验整批提取，不提交部分结果。在最后成功与首次失败之间缩小范围。
    suspend fun probeLimits(): List<String> {
        val results = mutableListOf<String>()
        val prompt = systemPrompt()
        val used = fixture.bookkeepingCases.map { it.source.sampleId }.toSet()
        val extra = RealBillFixtures.sampleRows.rows.asSequence()
            .filter { it.direction == "EXPENSE" && it.sampleId !in used && it.merchant.isNotBlank() }
            .distinctBy { it.date to it.amountCents }
            .take(64)
            .map {
                val yuan = java.math.BigDecimal.valueOf(it.amountCents, 2).toPlainString()
                BookkeepingCase(it.sampleId, "${it.date} 在${it.merchant}花了${yuan}元",
                    ExpectedDraft(it.direction, it.amountCents, "", it.date))
            }
        val batch = fixture.bookkeepingCases + extra
        suspend fun probe(size: Int): Boolean {
            val cases = batch.take(size)
            val result = callOnce(prompt, cases.joinToString("\n", prefix = "帮我按顺序分开记这几笔：\n") { it.text })
            val reply = if (result.success) AiProtocolCodec.parseStructured(result.text) else null
            val drafts = reply?.takeIf { it.action == "create_drafts" }?.drafts.orEmpty()
            val exact = drafts.size == size && cases.zip(drafts).all { (case, draft) ->
                FormatUtils.yuanDoubleToCentsExact(draft.amountYuan) == case.expected.amountCents &&
                    draft.rootType == case.expected.rootType && draft.occurredDate == case.expected.occurredDate
            }
            results += "batch=$size drafts=${drafts.size} exact=$exact action=${reply?.action} " +
                "tokens=${result.usage?.completionTokens} latencyMs=${result.latencyMs}"
            check(result.success) { result.errorMessage }
            return exact
        }
        var low = 0
        for (size in listOf(2, 4, 8, 12, 16, 24, 28, 32, 48, 64, 96)) {
            if (size > batch.size) break
            if (probe(size)) {
                low = size
                continue
            }
            var high = size
            while (high - low > 1) {
                val mid = (low + high) / 2
                if (probe(mid)) low = mid else high = mid
            }
            break
        }
        return results
    }

    suspend fun run(): ExternalEvalReport {
        val startedAt = Instant.now().toString()
        val cases = buildCases()
        val systemPrompt = systemPrompt()
        val outcomes: List<AttemptOutcome> = if (config.concurrency <= 1) {
            cases.map { runCase(systemPrompt, it) }
        } else {
            val semaphore = Semaphore(config.concurrency)
            coroutineScope {
                cases.map { case ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit { runCase(systemPrompt, case) }
                    }
                }.awaitAll()
            }
        }

        val allAttemptLatencies = outcomes.flatMap { it.attemptLatenciesMs }
        val totalAttempts = outcomes.sumOf { it.attempts }
        val attemptErrors = outcomes.sumOf { it.attemptErrors }
        val httpSuccess = outcomes.count { it.result?.success == true }
        val latency = buildLatencyStats(allAttemptLatencies)

        var parseSuccessCount = 0
        var amountCorrect = 0
        var directionCorrect = 0
        var categoryCorrect = 0
        var dateCorrect = 0
        var fullMatch = 0
        var rejectionCorrect = 0
        val bookkeepingTotal = outcomes.count { it.case.kind == "bookkeeping" }
        val rejectionTotal = outcomes.count { it.case.kind == "rejection" }

        val results = mutableListOf<EvalCaseResult>()
        val validDraftsToPersist = mutableListOf<Pair<String, com.tuanji.bookkeeping.ai.AiTransactionDraft>>()

        for (outcome in outcomes) {
            val result = outcome.result
            val httpOk = result?.success == true
            val text = if (httpOk) result.text else ""
            val structured = if (httpOk) AiProtocolCodec.parseStructured(text) else null
            val parseOk = structured != null
            if (parseOk) parseSuccessCount++
            val case = outcome.case
            val normalizedDrafts = if (structured != null && structured.action == "create_drafts") {
                structured.drafts.filter { FormatUtils.yuanDoubleToCentsExact(it.amountYuan) != null }.map {
                    AiDraftCatalogAdapter.normalize(
                        raw = it,
                        categories = categories,
                        ledgers = ledgers,
                        people = people,
                        platforms = platforms,
                        accounts = accounts,
                        today = referenceDate
                    )
                }
            } else emptyList()

            var amountOk: Boolean? = null
            var dirOk: Boolean? = null
            var catOk: Boolean? = null
            var dateOk: Boolean? = null
            var rejOk: Boolean? = null
            if (case.kind == "bookkeeping") {
                val expected = requireNotNull(case.expected)
                val draft = normalizedDrafts.singleOrNull()?.takeIf { structured?.drafts?.size == 1 }
                val amount = draft?.let { FormatUtils.yuanDoubleToCents(it.amountYuan) }
                val date = draft?.occurredDate
                amountOk = draft != null && amount == expected.amountCents
                dirOk = draft != null && draft.rootType.name == expected.rootType
                catOk = draft != null && draft.categoryName == expected.categoryName
                dateOk = draft != null && date == expected.occurredDate
                if (amountOk) amountCorrect++
                if (dirOk) directionCorrect++
                if (catOk) categoryCorrect++
                if (dateOk) dateCorrect++
                if (amountOk && dirOk && catOk && dateOk) fullMatch++
                normalizedDrafts.forEachIndexed { index, draft ->
                    val cents = FormatUtils.yuanDoubleToCents(draft.amountYuan)
                    if (cents > 0L) {
                        validDraftsToPersist += "${case.id}-$index" to draft
                    }
                }
            } else {
                rejOk = structured != null &&
                    structured.action == case.expectedAction &&
                    structured.drafts.isEmpty()
                if (rejOk) rejectionCorrect++
            }
            results += EvalCaseResult(
                id = case.id,
                kind = case.kind,
                attempts = outcome.attempts,
                httpSuccess = httpOk,
                latencyMs = result?.latencyMs ?: 0L,
                totalLatencyMs = outcome.attemptLatenciesMs.sum(),
                parseSuccess = parseOk,
                action = structured?.action,
                draftCount = structured?.drafts?.size ?: 0,
                amountCorrect = amountOk,
                directionCorrect = dirOk,
                categoryCorrect = catOk,
                dateCorrect = dateOk,
                rejectionCorrect = rejOk,
                error = outcome.lastError
            )
        }

        val idempotency = measureWriteIdempotency(validDraftsToPersist)
        val finishedAt = Instant.now().toString()
        val passed = cases.isNotEmpty() && fullMatch == bookkeepingTotal && rejectionCorrect == rejectionTotal &&
            idempotency.uniqueDatabaseRows == bookkeepingTotal &&
            idempotency.duplicateSubmissions == idempotency.duplicateSuppressed
        return ExternalEvalReport(
            status = if (passed) "COMPLETED" else "FAILED",
            model = provider.modelId,
            baseUrl = provider.baseUrl,
            startedAt = startedAt,
            finishedAt = finishedAt,
            config = ExternalEvalRunConfig(
                model = provider.modelId,
                baseUrl = provider.baseUrl,
                concurrency = config.concurrency,
                timeoutMs = config.timeoutMs,
                maxRetries = config.maxRetries,
                retryDelayMs = config.retryDelayMs,
                caseLimit = config.caseLimit,
                caseCount = cases.size
            ),
            totalCases = cases.size,
            httpSuccessCases = httpSuccess,
            httpFailedCases = cases.size - httpSuccess,
            caseSuccessRate = ratio(httpSuccess, cases.size),
            totalAttempts = totalAttempts,
            attemptErrors = attemptErrors,
            attemptErrorRate = ratio(attemptErrors, totalAttempts),
            retryCount = (totalAttempts - cases.size).coerceAtLeast(0),
            latency = latency,
            parseSuccessCount = parseSuccessCount,
            parseSuccessRate = ratio(parseSuccessCount, httpSuccess),
            overallParseRate = ratio(parseSuccessCount, cases.size),
            accuracy = EvalAccuracy(
                bookkeepingCases = bookkeepingTotal,
                amountCorrect = amountCorrect,
                directionCorrect = directionCorrect,
                categoryCorrect = categoryCorrect,
                dateCorrect = dateCorrect,
                fullFieldMatch = fullMatch,
                amountAccuracy = ratio(amountCorrect, bookkeepingTotal),
                directionAccuracy = ratio(directionCorrect, bookkeepingTotal),
                categoryAccuracy = ratio(categoryCorrect, bookkeepingTotal),
                dateAccuracy = ratio(dateCorrect, bookkeepingTotal),
                fullFieldMatchRate = ratio(fullMatch, bookkeepingTotal),
                rejectionCases = rejectionTotal,
                rejectionCorrect = rejectionCorrect,
                rejectionAccuracy = ratio(rejectionCorrect, rejectionTotal)
            ),
            idempotency = idempotency,
            results = results
        )
    }

    private suspend fun measureWriteIdempotency(
        drafts: List<Pair<String, com.tuanji.bookkeeping.ai.AiTransactionDraft>>
    ): EvalIdempotency {
        val grant = LedgerAuthorizationGrant("eval-grant", 1_767_000_000_000L)
        val gateway = LedgerHarnessExecutorTest.FakeHarnessGateway(
            categories = categories.toMutableList(),
            ledgers = ledgers.toMutableList(),
            activeGrant = grant
        )
        var seq = 0
        var now = 1_767_000_000_000L
        val executor = LocalLedgerHarnessExecutor(
            gateway = gateway,
            clock = { now += 1000L; now },
            zoneId = { RealBillFixtures.zone },
            idGenerator = { "eval-${++seq}" }
        )
        val session = LedgerHarnessSession("eval-session", grant)
        var submissionAttempts = 0
        var duplicateSubmissions = 0
        var duplicateSuppressed = 0

        for ((key, draft) in drafts) {
            val id = key.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val amountCents = FormatUtils.yuanDoubleToCents(draft.amountYuan)
            if (amountCents <= 0L) continue
            val rootKind = when (draft.rootType) {
                RootType.EXPENSE -> LedgerRootKind.EXPENSE
                RootType.INCOME -> LedgerRootKind.INCOME
                RootType.EXCLUDED -> LedgerRootKind.EXCLUDED
            }
            val categoryId = categories.firstOrNull {
                !it.isArchived && it.name == draft.categoryName && it.rootType == draft.rootType
            }?.id
            val occurredAtMillis = runCatching {
                LocalDate.parse(draft.occurredDate).atStartOfDay(RealBillFixtures.zone).toInstant().toEpochMilli()
            }.getOrElse {
                LocalDate.parse(referenceDate).atStartOfDay(RealBillFixtures.zone).toInstant().toEpochMilli()
            }
            val payload = TransactionCreatePayload(
                rootKind = rootKind,
                amountCents = amountCents,
                occurredAtMillis = occurredAtMillis,
                timePrecision = LedgerTimePrecision.DATE_ONLY,
                categoryId = categoryId,
                merchant = draft.merchant,
                note = draft.note,
                ledgerIds = ledgers.filter { it.isDefault }.map { it.id },
                paymentAccountId = accounts.firstOrNull { it.name == draft.paymentAccountName }?.id,
                platformId = platforms.firstOrNull { it.name == draft.platformName }?.id,
                personId = draft.personId?.takeIf { pid -> people.any { it.id == pid } }
            )
            val command = CreateTransactionCommand(
                operationId = "eval-op-$id-1",
                draftId = "eval-draft-$id",
                payload = payload
            )
            val first = executor.execute(session, command)
            submissionAttempts++
            if (first.status != LedgerToolStatus.SUCCEEDED) continue
            // 1) 同一 operationId 断线重试：命中 harness_operations 回放
            val rowsBeforeReplay = gateway.transactions.size
            val replay = executor.execute(session, command)
            submissionAttempts++
            duplicateSubmissions++
            if (replay.status == LedgerToolStatus.SUCCEEDED && replay.idempotentReplay &&
                gateway.transactions.size == rowsBeforeReplay
            ) {
                duplicateSuppressed++
            }
            // 2) 新 operationId 重复提交同一 draftId：命中 sourceDraftId 幂等
            val rowsBeforeDedupe = gateway.transactions.size
            val dedupe = executor.execute(session, command.copy(operationId = "eval-op-$id-2"))
            submissionAttempts++
            duplicateSubmissions++
            if (dedupe.status == LedgerToolStatus.SUCCEEDED && gateway.transactions.size == rowsBeforeDedupe) {
                duplicateSuppressed++
            }
        }
        return EvalIdempotency(
            parsedValidDrafts = drafts.size,
            writeSubmissionAttempts = submissionAttempts,
            duplicateSubmissions = duplicateSubmissions,
            duplicateSuppressed = duplicateSuppressed,
            uniqueDatabaseRows = gateway.transactions.size,
            persistWriteCalls = gateway.persistWriteCalls,
            persistAttemptCalls = gateway.persistAttempts,
            persistSourceDraftDedupeHits = gateway.persistIdempotentHits,
            idempotencyRate = if (duplicateSubmissions == 0) null else ratio(duplicateSuppressed, duplicateSubmissions)
        )
    }

    fun encodeReport(report: ExternalEvalReport): String {
        val raw = json.encodeToString(report)
        val secret = provider.apiKey
        return if (secret.length >= 6) raw.replace(secret, "***") else raw
    }

    private fun buildLatencyStats(values: List<Long>): LatencyStats {
        if (values.isEmpty()) return LatencyStats()
        val sorted = values.sorted()
        fun percentile(p: Int): Long {
            val rank = kotlin.math.ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
            return sorted[rank - 1]
        }
        return LatencyStats(
            count = sorted.size,
            meanMs = sorted.average().let { kotlin.math.round(it * 100.0) / 100.0 },
            p50Ms = percentile(50),
            p95Ms = percentile(95),
            maxMs = sorted.last()
        )
    }

    private fun ratio(numerator: Int, denominator: Int): Double =
        if (denominator <= 0) 0.0 else kotlin.math.round(numerator.toDouble() / denominator * 10000.0) / 10000.0
}

data class ExternalEvalConfig(
    val concurrency: Int = 1,
    val timeoutMs: Int = 30_000,
    val maxRetries: Int = 2,
    val retryDelayMs: Long = 250L,
    val caseLimit: Int? = null
)

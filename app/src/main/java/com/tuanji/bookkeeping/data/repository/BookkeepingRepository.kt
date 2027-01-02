package com.tuanji.bookkeeping.data.repository

import com.tuanji.bookkeeping.runCatchingCancellable

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.room.withTransaction
import com.tuanji.bookkeeping.data.local.DemoData
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.SeedData
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.domain.AccessibilityAiClassification
import com.tuanji.bookkeeping.domain.AiAssetDraft
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiSnapshotDraft
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.domain.SnapshotAction
import com.tuanji.bookkeeping.domain.chatSignature
import com.tuanji.bookkeeping.domain.AiDraftUndoGuard
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiChatSessionEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotEntryEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.BudgetEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.security.ApiKeyVault
import com.tuanji.bookkeeping.data.security.AttachmentStorage
import com.tuanji.bookkeeping.data.security.LocalSafetySnapshotManager
import com.tuanji.bookkeeping.data.security.SafetySnapshotInfo
import com.tuanji.bookkeeping.core.model.TransactionDraft
import com.tuanji.bookkeeping.core.model.TransactionUid
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventBalance
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.LedgerAuthorizationGrant
import com.tuanji.bookkeeping.domain.LedgerHarness
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolResult
import com.tuanji.bookkeeping.domain.RecurringBillMath
import com.tuanji.bookkeeping.domain.RecurringCycleKind
import com.tuanji.bookkeeping.domain.SavedAccessibilityPayment
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.domain.TransactionWriteApi
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.toRootType
import com.tuanji.bookkeeping.engine.bookkeeping.ParsedAccessibilityPayment
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.domain.BillImportOutcome
import com.tuanji.bookkeeping.domain.BillImportPlanner
import com.tuanji.bookkeeping.domain.BillImportTarget
import com.tuanji.bookkeeping.domain.DraftSnapshotEntry
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.MemoryPrefill
import com.tuanji.bookkeeping.domain.MemoryPrefillCatalog
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.LedgerOverview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.TimeUnit

class BookkeepingRepository(
    private val context: Context,
    private val db: TuanJiDatabase
) : TransactionWriteApi, MemoryCommandGateway {
    private val apiKeyVault = ApiKeyVault(context)
    private val personalMemory = PersonalMemoryStore(db)
    private val draftWriter = TransactionDraftWriter(context, db, personalMemory)
    private val eventRepository = EventRepository(db, draftWriter, personalMemory, ::deleteStaleAttachmentFiles)
    internal val capturePersistenceRepository = CapturePersistenceRepository(db, personalMemory, draftWriter)
    private val attachmentsDir: File get() = File(context.filesDir, "attachments")
    private val ledgerMetaPrefs =
        context.applicationContext.getSharedPreferences("tuanji_ledger_meta_v1", Context.MODE_PRIVATE)
    @Volatile
    private var inMemoryPreserveCategories = false
    @Volatile
    private var inMemoryHarnessGrant: LedgerAuthorizationGrant? = null

    // 本机指令由用户主动发起。临时凭证不落盘，也不作为联网依据。
    internal val offlineGrant = LedgerAuthorizationGrant("local_${UUID.randomUUID()}", System.currentTimeMillis())

    private val localHarness: LedgerHarness by lazy {
        LocalLedgerHarnessExecutor(
            gateway = RoomLedgerHarnessGateway(
                db = db,
                draftWriter = draftWriter,
                personalMemory = personalMemory,
                grantChecker = { grant ->
                    val active = getLocalHarnessGrant()
                    grant === offlineGrant || (active != null && active == grant)
                },
                attachmentCleaner = { paths -> deleteStaleAttachmentFiles(paths) },
                capabilityPort = createProjectCapabilityPort()
            )
        )
    }

    /**
     * 事务内能力端口：所有会被 Harness 写事务调用的读写操作均直接执行当前 Room 事务线程上的 DAO，
     * 严禁在 `db.withTransaction` 内切 `withContext(Dispatchers.IO)` 以免脱离事务线程或触发 SQLCipher 死锁。
     */
    private fun createProjectCapabilityPort(): ProjectCapabilityPort = object : ProjectCapabilityPort {
        override suspend fun getAllCategories(): List<CategoryEntity> = db.categoryDao().getAllCategories()
        override suspend fun saveCategory(entity: CategoryEntity): Long = saveCategoryInTransaction(entity)
        override suspend fun archiveCategory(id: Long) = db.categoryDao().archiveWithChildren(id)

        override suspend fun getAllLedgers(): List<LedgerEntity> = db.ledgerDao().getAllLedgers()
        override suspend fun saveLedger(entity: LedgerEntity): Long = saveLedgerInTransaction(entity)
        override suspend fun archiveLedger(id: Long) = archiveLedgerInTransaction(id)

        override suspend fun getAllAccounts(): List<PaymentAccountEntity> = db.paymentAccountDao().getAllAccounts()
        override suspend fun savePaymentAccount(entity: PaymentAccountEntity): Long =
            savePaymentAccountInTransaction(entity)
        override suspend fun archivePaymentAccount(id: Long) = db.paymentAccountDao().archive(id)
        override suspend fun mergeRows(sourceIds: List<Long>) = db.transactionDao().accountMergeRows(sourceIds)
        override suspend fun mergePaymentAccounts(sourceIds: List<Long>, targetId: Long, expected: List<TransactionEntity>) =
            mergePaymentAccountsInTransaction(sourceIds, targetId, expected)

        override suspend fun getAllPlatforms(): List<PlatformEntity> = db.platformDao().getAllPlatforms()
        override suspend fun savePlatform(entity: PlatformEntity): Long = savePlatformInTransaction(entity)
        override suspend fun archivePlatform(id: Long) = db.platformDao().archive(id)

        override suspend fun getAllPeople(): List<PersonEntity> = db.personDao().getAllPeople()
        override suspend fun savePerson(entity: PersonEntity): Long = savePersonInTransaction(entity)
        override suspend fun archivePerson(id: Long) = db.personDao().archiveWithChildren(id)

        override suspend fun getSnapshotPeriods(): List<SnapshotPeriodWithEntries> =
            db.assetSnapshotDao().getPeriodsWithEntries()
        override suspend fun saveSnapshotPeriod(
            periodId: Long?,
            title: String,
            recordedAtMillis: Long,
            note: String,
            entries: List<DraftSnapshotEntry>
        ): Long = saveSnapshotPeriodInTransaction(periodId, title, recordedAtMillis, note, entries)

        override suspend fun getAmortizationItems(): List<AmortizationItemEntity> = db.amortizationDao().getAll()
        override suspend fun saveAmortizationItem(item: AmortizationItemEntity): Long =
            saveAmortizationItemInTransaction(item)
        override suspend fun deleteAmortizationItem(item: AmortizationItemEntity) =
            db.amortizationDao().delete(item)
        override suspend fun incrementAmortizationUsage(id: Long) =
            db.amortizationDao().incrementUsage(id)

        override suspend fun getRecurringBills(): List<RecurringBillEntity> = db.recurringDao().getAllBills()
        override suspend fun getRecurringOccurrences(): List<RecurringOccurrenceEntity> =
            db.recurringDao().getAllOccurrences()
        override suspend fun saveRecurringBill(rule: RecurringBillEntity, nowMillis: Long): Long =
            saveRecurringBillInTransaction(rule, nowMillis)
        override suspend fun generateDueRecurringOccurrences(nowMillis: Long, zoneId: ZoneId): Int =
            generateDueRecurringOccurrencesInTransaction(nowMillis, zoneId)
        override suspend fun confirmRecurringOccurrence(
            occurrenceId: Long,
            nowMillis: Long,
            actualAmountCents: Long?
        ): Long = confirmRecurringOccurrenceInTransaction(occurrenceId, nowMillis, actualAmountCents)
        override suspend fun skipRecurringOccurrence(occurrenceId: Long, nowMillis: Long) =
            skipRecurringOccurrenceInTransaction(occurrenceId, nowMillis)
        override suspend fun cancelRecurringBill(ruleId: Long, nowMillis: Long) =
            cancelRecurringBillInTransaction(ruleId, nowMillis)

        override suspend fun getTemplates(): List<TemplateEntity> = db.templateDao().getAll()
        override suspend fun saveTemplate(template: TemplateEntity): Long = saveTemplateInTransaction(template)
        override suspend fun deleteTemplate(id: Long) = db.templateDao().deleteById(id)
        override suspend fun markTemplateUsed(id: Long) =
            db.templateDao().markUsed(id, System.currentTimeMillis())

        override suspend fun getAllEventsWithDetails(): List<EventWithDetails> =
            db.eventDao().getAllWithDetailsIncludingDeleted()
        override suspend fun saveEvent(draft: EventDraft, nowMillis: Long): Long =
            eventRepository.saveEventInTransaction(draft, nowMillis).eventId
        override suspend fun settleEventBalance(
            eventId: Long,
            participantId: Long,
            amountCents: Long,
            accountId: Long,
            occurredAtMillis: Long,
            note: String,
            nowMillis: Long
        ): Long = eventRepository.settleEventBalanceInTransaction(
            eventId = eventId,
            participantId = participantId,
            amountCents = amountCents,
            accountId = accountId,
            occurredAtMillis = occurredAtMillis,
            platformId = null,
            note = note,
            nowMillis = nowMillis
        )
        override suspend fun deleteEvent(eventId: Long, waiveUnsettled: Boolean) =
            eventRepository.deleteEventInTransaction(eventId, waiveUnsettled)

        override val memoryGateway: MemoryCommandGateway = object : MemoryCommandGateway {
            override suspend fun <T> memoryTransaction(block: suspend () -> T): T = db.withTransaction(block)
            override suspend fun getMemorySettings(): MemorySettings = personalMemory.getSettings()
            override suspend fun getAllMemoryRules(): List<PreferenceRule> = personalMemory.getAllRules()
            override suspend fun getAllMemoryAliases(): List<AliasEntry> = personalMemory.getAllAliases()
            override suspend fun getAllMemoryEvidence(): List<EvidenceRecord> = personalMemory.getAllEvidence()
            override suspend fun saveMemoryRule(rule: PreferenceRule): Long = personalMemory.saveRule(rule)
            override suspend fun deleteMemoryRule(id: Long): Int = personalMemory.deleteRule(id)
            override suspend fun saveMemoryAlias(entry: AliasEntry): Long = personalMemory.saveAlias(entry)
            override suspend fun deleteMemoryAlias(id: Long): Int = personalMemory.deleteAlias(id)
            override suspend fun deleteMemoryEvidenceRecords(records: List<EvidenceRecord>) =
                personalMemory.deleteEvidenceRecords(records)
            override suspend fun restoreMemoryEvidenceRecords(records: List<EvidenceRecord>) =
                personalMemory.restoreEvidenceRecords(records)
        }
        override suspend fun runLedgerSelfCheck(): com.tuanji.bookkeeping.domain.LedgerSelfCheckReport =
            this@BookkeepingRepository.runLedgerSelfCheck()
        override suspend fun createSafetyCheckpoint(label: String): SafetySnapshotInfo =
            this@BookkeepingRepository.createSafetyCheckpoint(label)
    }

    /** 手动/工具显式创建本地加密安全快照检查点。 */
    suspend fun createSafetyCheckpoint(label: String): SafetySnapshotInfo = withContext(Dispatchers.IO) {
        val reason = label.trim().ifBlank { "checkpoint" }
        val jsonPayload = BackupManager.exportJson(db, attachmentsDir)
        val file = LocalSafetySnapshotManager.writeEncryptedJsonSnapshot(context, reason, jsonPayload)
        SafetySnapshotInfo(
            fileName = file.name,
            reason = reason,
            createdAtMillis = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
            sizeBytes = file.length()
        )
    }

    /** 查询当前有效的本地整本操作授权凭证（未开启返回 null）。 */
    fun getLocalHarnessGrant(): LedgerAuthorizationGrant? {
        if (db.openHelper.databaseName == null) return inMemoryHarnessGrant
        val grantId = ledgerMetaPrefs.getString(KEY_HARNESS_GRANT_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        val grantedAt = ledgerMetaPrefs.getLong(KEY_HARNESS_GRANT_AT, 0L).takeIf { it > 0L } ?: return null
        return LedgerAuthorizationGrant(grantId = grantId, grantedAtMillis = grantedAt)
    }

    /** 显式开启本地整本操作权，返回最新签发的授权凭证。 */
    fun grantLocalHarnessAccess(nowMillis: Long = System.currentTimeMillis()): LedgerAuthorizationGrant {
        val grant = LedgerAuthorizationGrant(
            grantId = "grant_${UUID.randomUUID()}",
            grantedAtMillis = nowMillis.coerceAtLeast(1L)
        )
        if (db.openHelper.databaseName == null) {
            inMemoryHarnessGrant = grant
        } else {
            ledgerMetaPrefs.edit {
                putString(KEY_HARNESS_GRANT_ID, grant.grantId)
                putLong(KEY_HARNESS_GRANT_AT, grant.grantedAtMillis)
            }
        }
        return grant
    }

    /** 撤销本地整本操作权，已有会话凭证立即失效。 */
    fun revokeLocalHarnessAccess() {
        if (db.openHelper.databaseName == null) {
            inMemoryHarnessGrant = null
        } else {
            ledgerMetaPrefs.edit {
                remove(KEY_HARNESS_GRANT_ID)
                remove(KEY_HARNESS_GRANT_AT)
            }
        }
    }

    /** 只在用户确认后执行。任一步拒绝、过期或出错都回滚同一 Room 事务。 */
    internal suspend fun executePlan(session: LedgerHarnessSession, commands: List<LedgerToolCommand>): List<LedgerToolResult> =
        db.withTransaction {
            commands.map { command ->
                val result = localHarness.execute(session, command)
                check(result.status == com.tuanji.bookkeeping.domain.LedgerToolStatus.SUCCEEDED)
                result
            }
        }

    /** 统一本地整本账本工具执行入口。 */
    suspend fun executeHarnessCommand(
        session: LedgerHarnessSession,
        command: LedgerToolCommand
    ): LedgerToolResult = withContext(Dispatchers.IO) {
        localHarness.execute(session, command)
    }

    private fun isCustomCategoryCatalogPreserved(): Boolean =
        if (db.openHelper.databaseName != null) {
            ledgerMetaPrefs.getBoolean(KEY_PRESERVE_IMPORTED_CATEGORIES, false)
        } else {
            inMemoryPreserveCategories
        }

    private fun setCustomCategoryCatalogPreserved(value: Boolean) {
        if (db.openHelper.databaseName != null) {
            ledgerMetaPrefs.edit { putBoolean(KEY_PRESERVE_IMPORTED_CATEGORIES, value) }
        } else {
            inMemoryPreserveCategories = value
        }
    }

    /** 账本纪元：覆盖恢复/快照恢复后递增，旧 AI 草稿的撤销关联随之失效（T02）。 */
    fun currentLedgerEpoch(): Long = ledgerMetaPrefs.getLong(KEY_LEDGER_EPOCH, 0L)

    private fun bumpLedgerEpoch() {
        ledgerMetaPrefs.edit { putLong(KEY_LEDGER_EPOCH, currentLedgerEpoch() + 1L) }
    }

    // Active dictionaries for form pickers (系统“待分类”分类只用于落库/展示，不进选择器与预算)
    val categories: Flow<List<CategoryEntity>> = db.categoryDao().observeActiveCategories()
        .map { list -> list.filterNot { PendingCategories.isPendingCategoryId(it.id) } }
        .distinctUntilChanged()
    val ledgers: Flow<List<LedgerEntity>> = db.ledgerDao().observeActiveLedgers().distinctUntilChanged()
    val people: Flow<List<PersonEntity>> = db.personDao().observeActivePeople().distinctUntilChanged()
    val platforms: Flow<List<PlatformEntity>> = db.platformDao().observeActivePlatforms().distinctUntilChanged()
    val paymentAccounts: Flow<List<PaymentAccountEntity>> = db.paymentAccountDao().observeActiveAccounts().distinctUntilChanged()

    // Full dictionaries (including archived) so historical bills never turn into "未分类"
    val allCategories: Flow<List<CategoryEntity>> = db.categoryDao().observeAllCategories().distinctUntilChanged()
    val allLedgers: Flow<List<LedgerEntity>> = db.ledgerDao().observeAllLedgers().distinctUntilChanged()
    val allPeople: Flow<List<PersonEntity>> = db.personDao().observeAllPeople().distinctUntilChanged()
    val allPlatforms: Flow<List<PlatformEntity>> = db.platformDao().observeAllPlatforms().distinctUntilChanged()
    val allPaymentAccounts: Flow<List<PaymentAccountEntity>> = db.paymentAccountDao().observeAllAccounts().distinctUntilChanged()

    val deletedTransactions: Flow<List<TransactionWithDetails>> = db.transactionDao().observeDeletedWithDetails()
        .map { list -> list.filter { it.transaction.eventId == null } }
        .distinctUntilChanged()
    val snapshotPeriods: Flow<List<SnapshotPeriodWithEntries>> = db.assetSnapshotDao().observePeriodsWithEntries().distinctUntilChanged()
    val amortizationItems: Flow<List<AmortizationItemEntity>> = db.amortizationDao().observeAll().distinctUntilChanged()
    val budgets: Flow<List<BudgetEntity>> = db.budgetDao().observeAll().distinctUntilChanged()
    val templates: Flow<List<TemplateEntity>> = db.templateDao().observeAll().distinctUntilChanged()
    val recurringBills: Flow<List<RecurringBillEntity>> = db.recurringDao().observeBills().distinctUntilChanged()
    val recurringOccurrences: Flow<List<RecurringOccurrenceEntity>> = db.recurringDao().observeOccurrences().distinctUntilChanged()
    val events: Flow<List<EventWithDetails>> = eventRepository.observeEventsWithDetails()
    val eventBalances: Flow<List<EventBalance>> = events.map { list ->
        list.flatMap { EventAccounting.computeBalances(it) }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)
    val deletedEvents: Flow<List<EventWithDetails>> = eventRepository.observeDeletedEventsWithDetails()

    fun observeEventsWithDetails(): Flow<List<EventWithDetails>> = eventRepository.observeEventsWithDetails()

    suspend fun getEventWithDetails(eventId: Long): EventWithDetails? = eventRepository.getEventWithDetails(eventId)
    val recentTransactions: Flow<List<TransactionWithDetails>> = db.transactionDao().observeRecentWithDetails(6).distinctUntilChanged()
    val aiProviders: Flow<List<AiProviderEntity>> = combine(
        db.aiProviderDao().observeAll(),
        apiKeyVault.version
    ) { providers, _ ->
        providers.mapNotNull(::configuredProvider)
    }.flowOn(Dispatchers.IO)

    // 旧版内置预设可能保留旧提示。预览与发起请求必须使用同一个配置映射。
    private fun configuredProvider(p: AiProviderEntity): AiProviderEntity? {
        val key = apiKeyVault.getKey(p.id)
        val current = SeedData.presets.firstOrNull { it.name == p.name }
        return when {
            current != null && p.isBuiltIn -> p.copy(apiKey = key, helperHint = current.helperHint)
            !p.isBuiltIn && p.baseUrl != "https://your-api-endpoint.example.com/v1" -> p.copy(apiKey = key)
            key.isNotBlank() || p.isActive || p.isEnabled -> p.copy(apiKey = key, isBuiltIn = false,
                category = com.tuanji.bookkeeping.data.model.AiProviderCategory.CUSTOM,
                helperHint = "已有配置，升级后保留。请核对接口与模型。")
            else -> null
        }
    }

    val chatSessions: Flow<List<AiChatSessionEntity>> = db.aiChatDao().observeSessions()

    /** UI 只订阅当前会话，不再把全库聊天消息拉进 UiState 每帧过滤。 */
    fun observeMessagesForSession(sessionId: Long): Flow<List<AiChatMessageEntity>> =
        db.aiChatDao().observeMessagesForSession(sessionId)

    /** 锁屏时清掉内存缓存的明文 Key。 */
    fun clearApiKeyCache() = apiKeyVault.clearCache()

    /** 跨零点后触发一次重算，避免 App 常驻时"今日/本月"停留在昨天。 */
    private val midnightTick: Flow<Long> = flow {
        while (true) {
            val now = ZonedDateTime.now()
            val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            delay(maxOf(1L, ChronoUnit.MILLIS.between(now, next)))
            emit(System.currentTimeMillis())
        }
    }

    /**
     * 全库概览（SQL 聚合 + 仅 occurredAtMillis 轻量时间流）：替代把全部账单明细常驻 UiState。
     * 月份区间在每次发射时重算，不随 flow 创建时冻结。
     */
    val ledgerOverview: Flow<LedgerOverview> = flow {
        val monthRange = midnightTick
            .map { FormatUtils.currentMonthRange() }
            .onStart { emit(FormatUtils.currentMonthRange()) }
        emitAll(
            monthRange.flatMapLatest { (monthStart, monthEnd) ->
                // midnightTick 不能作为 combine 的输入：它要到下一个零点才发射，
                // 会让整个 UI state 一直停在初始值。它由上面的 monthRange 消费：
                // 零点一到就重新算月份区间并重新订阅这三条 Room flow。
                combine(
                    db.transactionDao().observeActiveOccurredAt(),
                    db.transactionDao().observeTotals(),
                    db.transactionDao().observeRangeSummary(monthStart, monthEnd)
                ) { times, totals, month ->
                    val zone = ZoneId.systemDefault()
                    val today = LocalDate.now(zone)
                    val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
                    val todayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
                    val dates = HashSet<LocalDate>(minOf(times.size, 366))
                    var todayCount = 0
                    for (ms in times) {
                        dates.add(Instant.ofEpochMilli(ms).atZone(zone).toLocalDate())
                        if (ms in todayStart..todayEnd) todayCount++
                    }
                    LedgerOverview(
                        activeCount = times.size,
                        trackedDays = dates.size,
                        recordedDates = dates,
                        todayCount = todayCount,
                        currentMonthCount = month.count,
                        currentMonthNetExpenseCents = month.netExpenseCents,
                        currentMonthIncomeCents = month.incomeCents,
                        currentMonthExcludedCents = month.excludedCents,
                        totalNetExpenseCents = totals.netExpenseCents,
                        totalIncomeCents = totals.incomeCents
                    )
                }
            }
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    // === Scoped queries for lists / stats (no full-ledger load into UI state) ===
    fun observeTransactionsInRange(startMillis: Long, endMillis: Long): Flow<List<TransactionWithDetails>> =
        db.transactionDao().observeWithDetailsInRange(startMillis, endMillis)

    fun observeEntitiesInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<TransactionEntity>> =
        db.transactionDao().observeEntitiesInRange(startMillis, endMillis, ledgerId)

    fun observeStatsInRange(startMillis: Long, endMillis: Long, ledgerId: Long?): Flow<List<TransactionEntity>> =
        db.transactionDao().observeStatsInRange(startMillis, endMillis, ledgerId)
            .map { rows -> rows.map { it.attributed() } }

    fun observeOffsetTotalForTarget(targetId: Long, excludeOffsetId: Long?): Flow<Long> =
        db.transactionDao().observeOffsetTotalForTarget(targetId, excludeOffsetId ?: -1L)

    suspend fun getTransactionWithDetails(id: Long): TransactionWithDetails? = withContext(Dispatchers.IO) {
        db.transactionDao().getWithDetailsById(id)
    }

    suspend fun getTransactionById(id: Long): TransactionEntity? = withContext(Dispatchers.IO) {
        db.transactionDao().getById(id)
    }

    suspend fun getLedgerIdsForTransaction(txId: Long): List<Long> = withContext(Dispatchers.IO) {
        db.transactionDao().getLedgerIdsForTransaction(txId)
    }

    // === AI/领域只读快照（收回 AI 对 DAO 的直接访问，A05） ===
    suspend fun getAllCategoriesForAi(): List<CategoryEntity> = withContext(Dispatchers.IO) {
        db.categoryDao().getAllCategories()
    }

    suspend fun getAllLedgersForAi(): List<LedgerEntity> = withContext(Dispatchers.IO) {
        db.ledgerDao().getAllLedgers()
    }

    suspend fun getAllPeopleForAi(): List<PersonEntity> = withContext(Dispatchers.IO) {
        db.personDao().getAllPeople()
    }

    suspend fun getAllPlatformsForAi(): List<PlatformEntity> = withContext(Dispatchers.IO) {
        db.platformDao().getAllPlatforms()
    }

    suspend fun getAllAccountsForAi(): List<PaymentAccountEntity> = withContext(Dispatchers.IO) {
        db.paymentAccountDao().getAllAccounts()
    }

    suspend fun getStatsInRange(
        startMillis: Long, endMillis: Long, purchaseId: Long? = null,
        include: (TransactionEntity, Long?) -> Boolean = { _, _ -> true }
    ): List<TransactionEntity> = withContext(Dispatchers.IO) {
        val dao = db.transactionDao()
        val rows = if (purchaseId == null) dao.getStatsInRange(startMillis, endMillis)
            else dao.getPurchaseStats(startMillis, endMillis, purchaseId)
        rows.mapNotNull { row ->
            row.attributed().takeIf { include(it, if (it.offsetTargetId == null) it.amountCents else row.originalAmount) }
        }
    }

    suspend fun getSnapshotPeriodsWithEntriesForAi(): List<SnapshotPeriodWithEntries> = withContext(Dispatchers.IO) {
        db.assetSnapshotDao().getPeriodsWithEntries()
    }

    suspend fun getAmortizationItemsForAi(): List<AmortizationItemEntity> = withContext(Dispatchers.IO) {
        db.amortizationDao().getAll()
    }

    suspend fun getActiveOffsetsForTarget(targetId: Long): List<TransactionEntity> = withContext(Dispatchers.IO) {
        db.transactionDao().getActiveOffsetsForTarget(targetId)
    }

    suspend fun getEntitiesInRange(startMillis: Long, endMillis: Long): List<TransactionEntity> = withContext(Dispatchers.IO) {
        db.transactionDao().getEntitiesInRange(startMillis, endMillis)
    }

    suspend fun getAllDraftPayloadMessages(): List<AiChatMessageEntity> = withContext(Dispatchers.IO) {
        db.aiChatDao().getDraftPayloadMessages()
    }

    /** 账本结构自检：加载全部（含回收站）账单、分类与活动后只返回差异项。 */
    suspend fun runLedgerSelfCheck(): com.tuanji.bookkeeping.domain.LedgerSelfCheckReport = withContext(Dispatchers.IO) {
        val transactions = db.transactionDao().getAllEntitiesIncludingDeleted()
        val categories = db.categoryDao().getAllCategories()
        val events = db.eventDao().getAllWithDetailsIncludingDeleted()
        com.tuanji.bookkeeping.domain.LedgerSelfCheck.check(
            transactions = transactions,
            categories = categories,
            checkCategories = true,
            events = events
        )
    }

    /** 计算所有有效账单的去重指纹（SQL 只取 5 个轻量字段，计算放到 Default 线程）。 */
    suspend fun getActiveFingerprints(): Set<String> = withContext(Dispatchers.IO) {
        val rows = db.transactionDao().getActiveFingerprintRows()
        withContext(Dispatchers.Default) {
            rows.map { row ->
                val kind = row.offsetKind?.takeIf { it.isNotBlank() }
                BillFingerprint.compute(row.occurredAtMillis, row.amountCents, row.merchant, kind ?: row.rootType)
            }.toSet()
        }
    }

    suspend fun getActiveAiProvider(): AiProviderEntity? = withContext(Dispatchers.IO) {
        db.aiProviderDao().getActive()?.let(::configuredProvider)
    }

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val preserveImportedCategories = isCustomCategoryCatalogPreserved()
        db.withTransaction {
            SeedData.ensureSeeded(db, preserveCustomCategories = preserveImportedCategories)
            // 旧演示/历史记录缺少稳定标识时补齐，避免账本自检长期报缺字段且备份/撤销无法识别。
            db.transactionDao().getTransactionsMissingStableId().forEach { tx ->
                db.transactionDao().updateTransaction(tx.copy(stableId = TransactionUid.random().value))
            }
        }
        purgeExpiredRecycleBin()
        cleanupOrphanAttachmentFiles()
        runCatchingCancellable { AttachmentStorage.migrateDirectory(attachmentsDir) }
    }

    /** 清理私有附件目录中已无任何数据库引用的文件（取消编辑/进程被杀遗留的临时附件）。 */
    private suspend fun cleanupOrphanAttachmentFiles() {
        val dir = attachmentsDir
        val root = runCatching { dir.canonicalFile }.getOrNull() ?: return
        val files = runCatching { dir.listFiles()?.filter { it.isFile }.orEmpty() }.getOrDefault(emptyList())
        if (files.isEmpty()) return
        val referenced = db.transactionDao().getAllAttachmentPaths()
            .mapNotNull { path -> runCatching { File(path).canonicalPath }.getOrNull() }
            .toSet()
        files.forEach { file ->
            runCatchingCancellable {
                val canonical = file.canonicalFile
                if (canonical.parentFile == root && canonical.path !in referenced) {
                    canonical.delete()
                }
            }
        }
    }

    /** 删除本次编辑新复制但未保存/已移除的附件文件（仅限应用私有 attachments 目录）。 */
    suspend fun deleteUnsavedAttachment(path: String) = withContext(Dispatchers.IO) {
        if (path.isNotBlank()) deleteStaleAttachmentFiles(listOf(path))
    }

    suspend fun upsertBudget(yearMonth: String, categoryId: Long, amountCents: Long) = withContext(Dispatchers.IO) {
        db.budgetDao().upsert(
            BudgetEntity(
                yearMonth = yearMonth,
                categoryId = categoryId,
                amountCents = amountCents.coerceAtLeast(0L),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBudget(yearMonth: String, categoryId: Long) = withContext(Dispatchers.IO) {
        db.budgetDao().delete(yearMonth, categoryId)
    }

    /** 把上个月的预算复制到目标月份；目标月已存在的行会被覆盖，返回复制的条数 */
    suspend fun copyBudgetsFromPreviousMonth(targetYearMonth: String): Int = withContext(Dispatchers.IO) {
        val previousMonth = YearMonth.parse(targetYearMonth).minusMonths(1).toString()
        db.withTransaction {
            val source = db.budgetDao().getForMonth(previousMonth).filter { it.amountCents > 0L }
            if (source.isEmpty()) {
                0
            } else {
                val now = System.currentTimeMillis()
                db.budgetDao().upsertAll(
                    source.map {
                        BudgetEntity(
                            yearMonth = targetYearMonth,
                            categoryId = it.categoryId,
                            amountCents = it.amountCents,
                            updatedAtMillis = now
                        )
                    }
                )
                source.size
            }
        }
    }

    private suspend fun purgeExpiredRecycleBin() {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(RECYCLE_BIN_RETENTION_DAYS)
        val expiredPaths = db.transactionDao().getExpiredAttachmentPaths(cutoff)
        db.withTransaction {
            val expiredEventIds = db.eventDao().getExpiredDeletedIds(cutoff)
            expiredEventIds.forEach { eventId ->
                db.transactionDao().hardDeleteByEvent(eventId)
                db.eventDao().hardDeleteEvent(eventId)
            }
            db.transactionDao().purgeDeletedBefore(cutoff)
            db.eventDao().purgeDeletedBefore(cutoff)
        }
        // 路径收集与清理事务之间可能发生恢复：只删已不被引用的文件。
        deleteStaleAttachmentFiles(expiredPaths)
    }

    suspend fun populateDemoData() = withContext(Dispatchers.IO) {
        db.withTransaction {
            DemoData.populateDemoData(db)
        }
        eventRepository.seedDemoEventsIfNeeded()
    }

    suspend fun clearUserRecordsOnly() = withContext(Dispatchers.IO) {
        writeSilentSafetySnapshotIfNonEmpty("before_clear")
        val oldAttachmentPaths = db.transactionDao().getAllAttachmentPaths()
        db.withTransaction {
            val now = System.currentTimeMillis()
            db.eventDao().deleteAllEvents()
            db.recurringDao().deleteAllOccurrences()
            db.recurringDao().deleteAllBills()
            db.templateDao().deleteAll()
            db.transactionDao().deleteAllTransactions()
            db.assetSnapshotDao().deleteAllPeriods()
            db.amortizationDao().deleteAll()
            db.aiChatDao().deleteAllMessages()
            db.aiChatDao().deleteAllSessions()
            db.harnessDao().deleteAllOperations()
            db.harnessDao().deleteAllSnapshots()
            personalMemory.deleteAllInTransaction(now)
        }
        deleteAttachmentFiles(oldAttachmentPaths)
    }

    // === Personal memory (A08) ===
    val memorySettings: Flow<MemorySettings> = personalMemory.observeSettings()
    val memoryAliases: Flow<List<AliasEntry>> = personalMemory.observeAliases()
    val memoryRules: Flow<List<PreferenceRule>> = personalMemory.observeRules()
    val memoryEvidence: Flow<List<EvidenceRecord>> = personalMemory.observeEvidence()

    suspend fun updateMemorySettings(settings: MemorySettings) = withContext(Dispatchers.IO) {
        personalMemory.updateSettings(settings)
    }

    override suspend fun saveMemoryAlias(entry: AliasEntry): Long = withContext(Dispatchers.IO) {
        personalMemory.saveAlias(entry)
    }

    suspend fun setMemoryAliasEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        personalMemory.setAliasEnabled(id, enabled)
    }

    override suspend fun deleteMemoryAlias(id: Long) = withContext(Dispatchers.IO) {
        personalMemory.deleteAlias(id)
    }

    override suspend fun saveMemoryRule(rule: PreferenceRule): Long = withContext(Dispatchers.IO) {
        personalMemory.saveRule(rule)
    }

    suspend fun setMemoryRuleEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        personalMemory.setRuleEnabled(id, enabled)
    }

    override suspend fun deleteMemoryRule(id: Long) = withContext(Dispatchers.IO) {
        personalMemory.deleteRule(id)
    }

    suspend fun deleteMemoryEvidenceGroup(groupKey: GroupKey) = withContext(Dispatchers.IO) {
        personalMemory.deleteEvidenceForGroup(groupKey)
    }

    override suspend fun <T> memoryTransaction(block: suspend () -> T): T = db.withTransaction(block)

    override suspend fun getMemorySettings(): MemorySettings = withContext(Dispatchers.IO) {
        personalMemory.getSettings()
    }

    override suspend fun getAllMemoryRules(): List<PreferenceRule> = withContext(Dispatchers.IO) {
        personalMemory.getAllRules()
    }

    override suspend fun getAllMemoryAliases(): List<AliasEntry> = withContext(Dispatchers.IO) {
        personalMemory.getAllAliases()
    }

    override suspend fun getAllMemoryEvidence(): List<EvidenceRecord> = withContext(Dispatchers.IO) {
        personalMemory.getAllEvidence()
    }

    override suspend fun deleteMemoryEvidenceRecords(records: List<EvidenceRecord>) = withContext(Dispatchers.IO) {
        personalMemory.deleteEvidenceRecords(records)
    }

    override suspend fun restoreMemoryEvidenceRecords(records: List<EvidenceRecord>) = withContext(Dispatchers.IO) {
        personalMemory.restoreEvidenceRecords(records)
    }

    suspend fun recommendFromMemory(
        query: PreferenceQuery,
        nowMillis: Long = System.currentTimeMillis(),
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        isValid: (MemoryField, Long) -> Boolean = { _, _ -> true }
    ): MemoryRecommendation = withContext(Dispatchers.IO) {
        personalMemory.recommend(query, nowMillis, zone, isValid)
    }

    private suspend fun loadMemoryPrefillCatalog(): MemoryPrefillCatalog =
        capturePersistenceRepository.loadMemoryPrefillCatalog()

    /**
     * 本地习惯/词典预填 AI 草稿：只在本机读取并填空，不进入任何在线提示词；未匹配或空字段才处理。
     */
    suspend fun prefillAiDraftsWithMemory(drafts: List<AiTransactionDraft>, fromLocalText: Boolean = false): List<AiTransactionDraft> =
        withContext(Dispatchers.IO) {
            if (drafts.isEmpty()) return@withContext drafts
            val catalog = loadMemoryPrefillCatalog()
            drafts.map { draft ->
                val recommendation = personalMemory.recommend(
                    PreferenceQuery(
                        ledgerId = if (draft.ledgerNames.isEmpty()) catalog.ledgers.singleOrNull { it.isDefault }?.id
                            else MemoryPrefill.ledgerScopeId(draft.ledgerNames, catalog),
                        direction = draft.rootType.name,
                        scene = draft.platformName,
                        merchant = draft.merchant,
                        localNote = draft.note.takeIf { fromLocalText }
                    )
                )
                MemoryPrefill.applyToAiDraft(draft, recommendation, catalog)
            }
        }

    /** 通知只预填本地待核对字段，不改变确认方式。 */
    suspend fun prefillNotification(draft: ReviewDraft, platformHint: String?, paymentMethod: String? = null): ReviewDraft =
        capturePersistenceRepository.prefillNotification(draft, platformHint, paymentMethod)

    /** 本地习惯/词典预填 CSV 预览行：补空分类/平台/账户/账本，并规范商户别名。 */
    suspend fun prefillCsvPreviewsWithMemory(previews: List<ImportedBillPreview>): List<ImportedBillPreview> =
        withContext(Dispatchers.IO) {
            if (previews.isEmpty()) return@withContext previews
            val catalog = loadMemoryPrefillCatalog()
            previews.map { preview ->
                var working = preview
                val ledgerId = MemoryPrefill.ledgerScopeId(working.ledgerNames, catalog)
                val first = personalMemory.recommend(
                    PreferenceQuery(
                        ledgerId = ledgerId,
                        direction = working.rootType.name,
                        merchant = working.merchant,
                        scene = null
                    )
                )
                val canonical = MemoryPrefill.canonicalMerchant(first, working.merchant)
                val recommendation = if (canonical != null) {
                    working = working.copy(merchant = canonical)
                    working = working.copy(fingerprint = BillFingerprint.compute(working))
                    personalMemory.recommend(
                        PreferenceQuery(
                            ledgerId = ledgerId,
                            direction = working.rootType.name,
                            merchant = canonical,
                            scene = null
                        )
                    )
                } else {
                    first
                }
                MemoryPrefill.applyToCsvPreview(working, recommendation, catalog)
            }
        }

    suspend fun clearPersonalMemory() = withContext(Dispatchers.IO) {
        db.withTransaction {
            personalMemory.clearPersonalMemoryInTransaction()
        }
    }

    private suspend fun writeSilentSafetySnapshotIfNonEmpty(reason: String) {
        val hasRecords = db.transactionDao().count() > 0 ||
            db.assetSnapshotDao().getPeriodsWithEntries().isNotEmpty() ||
            db.amortizationDao().getAll().isNotEmpty() ||
            db.templateDao().getAll().isNotEmpty() ||
            db.recurringDao().getAllBills().isNotEmpty() ||
            db.eventDao().getAllEvents().isNotEmpty()
        if (!hasRecords) return
        val jsonPayload = BackupManager.exportJson(db, attachmentsDir)
        LocalSafetySnapshotManager.writeEncryptedJsonSnapshot(context, reason, jsonPayload)
    }

    // === Backup & Export ===
    /** 明文 JSON 导出负载：仅供显式风险确认后的明文导出、加密备份封装与自动快照复用。 */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        BackupManager.exportJson(db, attachmentsDir)
    }

    /** 换机加密备份：默认换机导出路径，密码错误/截断/缺附件均在恢复前拦截。 */
    suspend fun exportEncryptedBackupJson(password: String): String = withContext(Dispatchers.IO) {
        BackupManager.encodeEncryptedBackup(BackupManager.exportJson(db, attachmentsDir), password)
    }

    suspend fun importBackupJson(rawJson: String, password: String? = null): BackupImportSummary = withContext(Dispatchers.IO) {
        // 先解密并解析校验，校验失败不写快照也不碰现有数据
        val plainJson = BackupManager.decodeImportText(rawJson, password)
        val payload = BackupManager.parseAndValidate(plainJson)
        writeSilentSafetySnapshotIfNonEmpty("before_restore")
        val oldAttachmentPaths = db.transactionDao().getAllAttachmentPaths()
        val summary = BackupManager.importPayload(db, payload, attachmentsDir)
        if (payload.completeCatalogs && payload.categories.isNotEmpty()) {
            setCustomCategoryCatalogPreserved(true)
        }
        db.withTransaction {
            db.harnessDao().deleteAllOperations()
            db.harnessDao().deleteAllSnapshots()
            personalMemory.reconcileAfterRestore()
        }
        deleteStaleAttachmentFiles(oldAttachmentPaths)
        bumpLedgerEpoch()
        summary
    }

    suspend fun listSafetySnapshots(): List<SafetySnapshotInfo> = withContext(Dispatchers.IO) {
        LocalSafetySnapshotManager.listJsonSnapshots(context)
    }

    suspend fun restoreLatestSafetySnapshot(): Pair<SafetySnapshotInfo, BackupImportSummary>? = withContext(Dispatchers.IO) {
        val (info, plainJson) = LocalSafetySnapshotManager.readLatestEncryptedJsonSnapshot(context) ?: return@withContext null
        val payload = BackupManager.parseAndValidate(plainJson)
        // 回滚前先保留当前数据的安全快照，避免误点回滚后无法找回刚被覆盖的内容。
        writeSilentSafetySnapshotIfNonEmpty("before_snapshot_restore")
        val oldAttachmentPaths = db.transactionDao().getAllAttachmentPaths()
        val summary = BackupManager.importPayload(db, payload, attachmentsDir)
        if (payload.completeCatalogs && payload.categories.isNotEmpty()) {
            setCustomCategoryCatalogPreserved(true)
        }
        db.withTransaction {
            db.harnessDao().deleteAllOperations()
            db.harnessDao().deleteAllSnapshots()
            personalMemory.reconcileAfterRestore()
        }
        deleteStaleAttachmentFiles(oldAttachmentPaths)
        bumpLedgerEpoch()
        info to summary
    }

    suspend fun exportBillsCsv(): String = withContext(Dispatchers.IO) {
        BackupManager.exportBillsCsv(db)
    }

    suspend fun writeTextToUri(uri: Uri, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val os = context.contentResolver.openOutputStream(uri)
                ?: error("无法打开目标文件")
            os.bufferedWriter(Charsets.UTF_8).use { it.write(content) }
        }
    }

    suspend fun readTextFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val ins = context.contentResolver.openInputStream(uri)
                ?: error("无法读取所选文件")
            ins.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    suspend fun readBytesFromUri(uri: Uri): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val ins = context.contentResolver.openInputStream(uri)
                ?: error("无法读取所选文件")
            ins.use { it.readBytes() }
        }
    }

    /**
     * 外部 CSV 导入：先写入普通账单，再按 记录ID → 冲减自ID 还原冲减关联；
     * 每行都经统一 TransactionDraft 与唯一写入器落库，无法关联/超额的冲减行跳过并计数。
     */
    suspend fun importBillPreviews(
        previews: List<ImportedBillPreview>,
        targetLedgerIds: List<Long>
    ): BillImportOutcome = withContext(Dispatchers.IO) {
        db.withTransaction {
            // 规划器只需要 7 列；不要把整库账单实体（含备注/附件维度等）全部载入内存。
            val existingActive = db.transactionDao().getActiveImportRows().map { row ->
                TransactionEntity(
                    id = row.id,
                    rootType = runCatchingCancellable { RootType.valueOf(row.rootType) }.getOrDefault(RootType.EXPENSE),
                    amountCents = row.amountCents,
                    categoryId = 0L,
                    occurredAtMillis = row.occurredAtMillis,
                    merchant = row.merchant,
                    offsetTargetId = row.offsetTargetId,
                    offsetKind = row.offsetKind?.let { k -> runCatchingCancellable { OffsetKind.valueOf(k) }.getOrNull() }
                )
            }
            val plan = BillImportPlanner.plan(previews, existingActive)
            val ledgerIds = targetLedgerIds.distinct()
            val ledgerIdByName = db.ledgerDao().getAllLedgers().associate { it.name to it.id }

            val sourceToNewId = mutableMapOf<Long, Long>()
            var importedNormals = 0
            plan.normalToInsert.forEach { p ->
                // 应用自己导出的 CSV 带「所属账本」，优先按名称还原；否则落到导入向导选择的账本
                val rowLedgerIds = p.ledgerNames.mapNotNull { ledgerIdByName[it] }.distinct()
                    .ifEmpty { ledgerIds }
                val draft = TransactionDraftFactory.fromCsvNormal(p, rowLedgerIds)
                val savedId = draftWriter.persistInTransaction(draft, learning = null).transactionId
                p.sourceRecordId?.let { sourceToNewId[it] = savedId }
                importedNormals++
            }

            var importedOffsets = 0
            var skippedOffsets = plan.skippedOffsets.size
            for (planned in plan.offsetsToInsert) {
                val preview = planned.preview
                if (preview.offsetKind == null) {
                    skippedOffsets++
                    continue
                }
                val targetId = when (val plannedTarget = planned.target) {
                    is BillImportTarget.Existing -> plannedTarget.transactionId
                    is BillImportTarget.NewInBatch -> sourceToNewId[plannedTarget.sourceRecordId]
                }
                val target = targetId?.let { db.transactionDao().getById(it) }
                if (target == null || target.deletedAtMillis != null || target.rootType != RootType.EXPENSE || target.offsetTargetId != null) {
                    skippedOffsets++
                    continue
                }
                val activeOffsets = db.transactionDao().getActiveOffsetsForTarget(target.id)
                val remaining = LedgerMath.remainingRefundableCents(target.amountCents, activeOffsets)
                if (preview.amountCents > remaining) {
                    skippedOffsets++
                    continue
                }
                val targetLedgers = db.transactionDao().getLedgerIdsForTransaction(target.id).distinct().ifEmpty { ledgerIds }
                val draft = TransactionDraftFactory.fromCsvOffset(preview, target, targetLedgers)
                draftWriter.persistInTransaction(draft, learning = null)
                importedOffsets++
            }

            BillImportOutcome(
                importedCount = importedNormals + importedOffsets,
                importedOffsetCount = importedOffsets,
                skippedOffsetCount = skippedOffsets
            )
        }
    }

    // === Categories CRUD ===
    suspend fun saveCategory(entity: CategoryEntity): Long = withContext(Dispatchers.IO) {
        saveCategoryInTransaction(entity)
    }

    private suspend fun saveCategoryInTransaction(entity: CategoryEntity): Long =
        if (entity.id == 0L) db.categoryDao().insert(entity) else {
            db.categoryDao().update(entity)
            entity.id
        }

    suspend fun archiveCategory(id: Long) = withContext(Dispatchers.IO) {
        db.categoryDao().archiveWithChildren(id)
    }

    // === Ledgers CRUD ===
    suspend fun saveLedger(entity: LedgerEntity): Long = withContext(Dispatchers.IO) {
        saveLedgerInTransaction(entity)
    }

    private suspend fun saveLedgerInTransaction(entity: LedgerEntity): Long = db.withTransaction {
        require(!entity.isArchived) { "请先启用该账本" }
        require(entity.id == 0L || db.ledgerDao().getActiveLedgers().any { it.id == entity.id }) {
            "账本已停用或不存在"
        }
        val savedId = if (entity.id == 0L) {
            db.ledgerDao().insert(entity)
        } else {
            db.ledgerDao().update(entity)
            entity.id
        }
        if (entity.isDefault) {
            db.ledgerDao().setDefaultLedger(savedId)
        } else {
            // Ensure at least one active ledger remains default
            val active = db.ledgerDao().getActiveLedgers()
            if (active.isNotEmpty() && active.none { it.isDefault }) {
                db.ledgerDao().setDefaultLedger(active.first().id)
            }
        }
        savedId
    }

    suspend fun setDefaultLedger(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            require(db.ledgerDao().getActiveLedgers().any { it.id == id }) { "请选择正在使用的账本" }
            db.ledgerDao().setDefaultLedger(id)
        }
    }

    suspend fun archiveLedger(id: Long) = withContext(Dispatchers.IO) {
        archiveLedgerInTransaction(id)
    }

    private suspend fun archiveLedgerInTransaction(id: Long) {
        db.withTransaction {
            val active = db.ledgerDao().getActiveLedgers()
            require(active.any { it.id == id }) { "账本已停用或不存在" }
            require(active.any { it.id != id && it.isDefault }) { "请先将其他账本设为默认" }
            db.ledgerDao().archive(id)
        }
    }

    suspend fun unarchiveLedger(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val dao = db.ledgerDao()
            dao.unarchive(id)
            if (dao.getActiveLedgers().none { it.isDefault }) {
                dao.getActiveLedgers().firstOrNull()?.let { dao.setDefaultLedger(it.id) }
            }
        }
    }

    fun observeTransactionsForLedger(ledgerId: Long): Flow<List<TransactionWithDetails>> =
        db.transactionDao().observeWithDetailsForLedger(ledgerId)

    // === Two-Level People CRUD ===
    suspend fun savePerson(entity: PersonEntity): Long = withContext(Dispatchers.IO) {
        savePersonInTransaction(entity)
    }

    private suspend fun savePersonInTransaction(entity: PersonEntity): Long =
        if (entity.id == 0L) db.personDao().insert(entity) else {
            db.personDao().update(entity)
            entity.id
        }

    suspend fun archivePerson(id: Long) = withContext(Dispatchers.IO) {
        db.personDao().archiveWithChildren(id)
    }

    // === Platforms CRUD ===
    suspend fun savePlatform(entity: PlatformEntity): Long = withContext(Dispatchers.IO) {
        savePlatformInTransaction(entity)
    }

    private suspend fun savePlatformInTransaction(entity: PlatformEntity): Long =
        if (entity.id == 0L) db.platformDao().insert(entity) else {
            db.platformDao().update(entity)
            entity.id
        }

    suspend fun archivePlatform(id: Long) = withContext(Dispatchers.IO) {
        db.platformDao().archive(id)
    }

    // === Payment Accounts CRUD ===
    suspend fun savePaymentAccount(entity: PaymentAccountEntity): Long = withContext(Dispatchers.IO) {
        savePaymentAccountInTransaction(entity)
    }

    private suspend fun savePaymentAccountInTransaction(entity: PaymentAccountEntity): Long =
        if (entity.id == 0L) db.paymentAccountDao().insert(entity) else {
            db.paymentAccountDao().update(entity)
            entity.id
        }

    suspend fun archivePaymentAccount(id: Long) = withContext(Dispatchers.IO) {
        db.paymentAccountDao().archive(id)
    }

    /** 将来源账户的流水/转账引用原子地改指向目标账户，再归档来源账户。历史资产盘点保留快照字段。 */
    internal suspend fun mergePaymentAccounts(
        sourceIds: List<Long>, targetId: Long, expected: List<TransactionEntity>
    ) = withContext(Dispatchers.IO) {
        mergePaymentAccountsInTransaction(sourceIds, targetId, expected)
    }

    private suspend fun mergePaymentAccountsInTransaction(
        sourceIds: List<Long>, targetId: Long, expected: List<TransactionEntity>
    ) {
        val sources = sourceIds.distinct().filter { it != targetId }
        require(sources.isNotEmpty()) { "来源账户不能为空" }
        db.withTransaction {
            val allAccounts = db.paymentAccountDao().getAllAccounts()
            require(allAccounts.any { it.id == targetId && !it.isArchived }) { "目标账户不存在或已归档" }
            require(sources.all { id -> allAccounts.any { it.id == id && !it.isArchived } }) { "来源账户不存在或已归档" }
            val rows = db.transactionDao().accountMergeRows(sources)
            require(rows == expected) { "流水已变化，请重新确认合并" }
            require(rows.none { it.collapsesTransfer(sources, targetId) }) { "合并后转出与转入账户不能相同" }
            rows.forEach { tx ->
                val payment = tx.paymentAccountId?.takeIf { it in sources }?.let { targetId } ?: tx.paymentAccountId
                val transfer = tx.transferAccountId?.takeIf { it in sources }?.let { targetId } ?: tx.transferAccountId
                if (payment != tx.paymentAccountId || transfer != tx.transferAccountId) {
                    db.transactionDao().updateTransaction(tx.copy(paymentAccountId = payment, transferAccountId = transfer))
                }
            }
            sources.forEach { db.paymentAccountDao().archive(it) }
        }
    }

    // === Transactions CRUD (with multi-ledgers + photo attachments, atomic transaction) ===

    /** 票据没有可靠订单号。同日同方向同金额只提示核对，不能据此把两笔真实消费合并。 */
    internal suspend fun saveReceiptUnlessPossibleDuplicate(
        draft: TransactionDraft, learning: LearningOptions, textInput: Boolean = false
    ): Long? {
        require(draft.existingTransactionId == null)
        val zone = ZoneId.of(draft.occurredAt.zoneId)
        val date = Instant.ofEpochMilli(draft.occurredAt.resolvedEpochMillis()).atZone(zone).toLocalDate()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        val candidate = com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry(
            key = "ai:${draft.draftId}", source = draft.source,
            sourceRef = draft.sourceRef ?: CrossSourceReconciler.extractOrderRef(draft.note),
            occurredAtMillis = draft.occurredAt.resolvedEpochMillis(),
            hasExplicitTime = draft.occurredAt.epochMillis != null,
            amountCents = requireNotNull(draft.amountCents.value),
            direction = requireNotNull(draft.effectiveRootType).toRootType().name,
            merchant = draft.merchant.value.orEmpty()
        )
        return db.withTransaction {
            val matches = db.transactionDao().getEntitiesInRange(start, end).any {
                it.rootType.name == candidate.direction && it.amountCents == candidate.amountCents &&
                    it.deletedAtMillis == null && !LedgerMath.isOffset(it) &&
                    (!textInput || CrossSourceReconciler.needsReview(candidate, ReconciliationAdapters.fromTransaction(it), zone))
            }
            if (matches) null else draftWriter.persistInTransaction(draft, learning).transactionId
        }
    }

    /** 普通流水唯一公开写入口：草稿交给 TransactionDraftWriter 落库。 */
    override suspend fun saveDraft(draft: TransactionDraft, learning: LearningOptions): Long =
        draftWriter.saveDraft(draft, learning)

    /**
     * 通知待核对草稿确认入账：委托 [CapturePersistenceRepository] 在同一 Room 写事务内幂等去重。
     */
    suspend fun saveConfirmedReviewDraft(
        draft: TransactionDraft,
        orderRef: String?,
        learning: LearningOptions
    ): Pair<Long, Boolean> = capturePersistenceRepository.saveConfirmedReviewDraft(draft, orderRef, learning)

    suspend fun findAccessibilityTransactionId(sourceDraftId: String): Long? =
        capturePersistenceRepository.findAccessibilityTransactionId(sourceDraftId)

    /**
     * 无障碍自动记账：委托 [CapturePersistenceRepository] 直接落库。
     */
    suspend fun saveAccessibilityPayment(
        parsed: ParsedAccessibilityPayment,
        ai: AccessibilityAiClassification? = null,
        aiUsed: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): SavedAccessibilityPayment =
        capturePersistenceRepository.saveAccessibilityPayment(parsed, ai, aiUsed, nowMillis)

    suspend fun deleteTransaction(tx: TransactionEntity) = withContext(Dispatchers.IO) {
        if (tx.eventId != null) {
            throw IllegalStateException("活动账单不能单独删除，请在活动详情中整笔删除")
        }
        val linkedCount = db.transactionDao().countActiveOffsetsForTarget(tx.id)
        if (linkedCount > 0) {
            throw IllegalStateException("该支出有 $linkedCount 笔退款/报销冲减，请先删除冲减记录")
        }
        db.withTransaction {
            db.transactionDao().softDeleteTransaction(tx.id, System.currentTimeMillis())
            val stableId = tx.stableId.ifBlank {
                db.transactionDao().getById(tx.id)?.stableId.orEmpty()
            }
            personalMemory.removeEvidenceForTransaction(stableId)
        }
    }

    suspend fun restoreTransaction(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            // 恢复只还原本地账单，不补票、不重建已撤回或已清除的学习贡献。
            val tx = requireNotNull(db.transactionDao().getById(id)) { "账单不存在或已被彻底删除" }
            if (tx.eventId != null) {
                throw IllegalStateException("活动账单需在回收站中整笔恢复活动")
            }
            val targetId = tx.offsetTargetId
            if (targetId != null) {
                val target = db.transactionDao().getById(targetId)
                if (target == null || target.deletedAtMillis != null ||
                    target.offsetTargetId != null || target.rootType != RootType.EXPENSE || target.eventId != null
                ) {
                    throw IllegalStateException("冲减对应的原支出不在有效账单中，无法恢复")
                }
                val activeOffsetSum = db.transactionDao().getActiveOffsetsForTarget(targetId).sumOf { it.amountCents }
                if (activeOffsetSum + tx.amountCents > target.amountCents) {
                    throw IllegalStateException("恢复后将超过原支出可冲减额度")
                }
            }
            db.transactionDao().restoreTransaction(id)
        }
    }

    suspend fun permanentlyDeleteTransaction(id: Long) = withContext(Dispatchers.IO) {
        val tx = db.transactionDao().getById(id)
        if (tx?.eventId != null) {
            throw IllegalStateException("活动账单不能在回收站单独彻底删除，请按活动整笔处理")
        }
        val attachmentPaths = db.transactionDao().getAttachmentsForTransaction(id).map { it.localPath }
        db.withTransaction {
            val stableId = db.transactionDao().getById(id)?.stableId.orEmpty()
            db.transactionDao().hardDeleteById(id)
            personalMemory.removeEvidenceForTransaction(stableId)
        }
        deleteStaleAttachmentFiles(attachmentPaths)
    }

    suspend fun emptyRecycleBin(): Int = withContext(Dispatchers.IO) {
        val attachmentPaths = db.transactionDao().getAttachmentPathsInRecycleBin()
        val count = db.withTransaction {
            val deletedEventIds = db.eventDao().getDeletedIds()
            deletedEventIds.forEach { eventId ->
                db.transactionDao().getAllByEvent(eventId).forEach { tx ->
                    personalMemory.removeEvidenceForTransaction(tx.stableId)
                }
                db.transactionDao().hardDeleteByEvent(eventId)
                db.eventDao().hardDeleteEvent(eventId)
            }
            db.transactionDao().getDeletedStableIds().forEach { personalMemory.removeEvidenceForTransaction(it) }
            db.transactionDao().emptyRecycleBin() + deletedEventIds.size
        }
        deleteStaleAttachmentFiles(attachmentPaths)
        count
    }

    /**
     * 恢复后只删除已经不被任何附件行引用的旧文件。
     * 备份里带回来的附件会被写成新文件名，因此不会被误删。
     */
    private suspend fun deleteStaleAttachmentFiles(oldPaths: List<String>) {
        if (oldPaths.isEmpty()) return
        val stillReferenced = db.transactionDao().getAllAttachmentPaths().toSet()
        deleteAttachmentFiles(oldPaths.filterNot { it in stillReferenced })
    }

    /** 只删除位于应用私有 attachments 目录下的附件文件。 */
    private fun deleteAttachmentFiles(paths: Iterable<String>) {
        if (paths.none { it.isNotBlank() }) return
        val rootDir = File(context.filesDir, "attachments").canonicalFile
        paths.forEach { path ->
            runCatchingCancellable {
                val file = File(path).canonicalFile
                if (file.parentFile == rootDir && file.exists()) {
                    file.delete()
                }
            }
        }
    }

    // === 活动账单元 / Transfer / Recurring ===

    suspend fun countActiveTransactions(): Int = withContext(Dispatchers.IO) {
        db.transactionDao().count()
    }

    data class EventSaveResult(
        val eventId: Long,
        val transactionIds: List<Long>
    )

    /** 活动账单元保存：委托 [EventRepository]。 */
    suspend fun saveEvent(draft: EventDraft, nowMillis: Long = System.currentTimeMillis()): EventSaveResult =
        eventRepository.saveEvent(draft, nowMillis)

    /** 登记活动往来结算：委托 [EventRepository]。 */
    suspend fun settleEventBalance(
        eventId: Long,
        participantId: Long,
        amountCents: Long,
        accountId: Long,
        occurredAtMillis: Long = System.currentTimeMillis(),
        platformId: Long? = null,
        note: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): Long = eventRepository.settleEventBalance(
        eventId = eventId,
        participantId = participantId,
        amountCents = amountCents,
        accountId = accountId,
        occurredAtMillis = occurredAtMillis,
        platformId = platformId,
        note = note,
        nowMillis = nowMillis
    )

    /** 撤销一笔活动结算：委托 [EventRepository]。 */
    suspend fun voidEventSettlement(eventId: Long, paymentId: Long) =
        eventRepository.voidEventSettlement(eventId, paymentId)

    suspend fun deleteEvent(eventId: Long, waiveUnsettled: Boolean = false) =
        eventRepository.deleteEvent(eventId, waiveUnsettled)

    suspend fun restoreEvent(eventId: Long) = eventRepository.restoreEvent(eventId)

    suspend fun permanentlyDeleteEvent(eventId: Long) = eventRepository.permanentlyDeleteEvent(eventId)

    suspend fun saveTemplate(template: TemplateEntity): Long = withContext(Dispatchers.IO) {
        saveTemplateInTransaction(template)
    }

    private suspend fun saveTemplateInTransaction(template: TemplateEntity): Long {
        require(template.name.isNotBlank()) { "模板名称不能为空" }
        require(template.amountCents > 0L) { "模板金额必须大于 0" }
        return if (template.id == 0L) {
            db.templateDao().insert(template.copy(createdAtMillis = System.currentTimeMillis()))
        } else {
            db.templateDao().update(template)
            template.id
        }
    }

    suspend fun deleteTemplate(id: Long) = withContext(Dispatchers.IO) {
        db.templateDao().deleteById(id)
    }

    suspend fun markTemplateUsed(id: Long) = withContext(Dispatchers.IO) {
        db.templateDao().markUsed(id, System.currentTimeMillis())
    }

    suspend fun saveRecurringBill(
        rule: RecurringBillEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        saveRecurringBillInTransaction(rule, nowMillis)
    }

    private suspend fun saveRecurringBillInTransaction(
        rule: RecurringBillEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        require(rule.title.isNotBlank()) { "周期账单名称不能为空" }
        if (rule.variableAmount) {
            require(rule.amountCents == 0L) { "可变金额规则的预期金额应保持待填写（0）" }
        } else {
            require(rule.amountCents > 0L) { "周期账单金额必须大于 0" }
        }
        if (rule.cycle == RecurringCycle.CUSTOM_DAYS) {
            require(rule.intervalCount in 1..3660) { "自定义天数需在 1-3660 天之间" }
        } else {
            require(rule.intervalCount in 1..99) { "周期间隔需在 1-99 之间" }
        }
        require(rule.categoryId != 0L) { "请选择周期账单分类" }
        val savedId = db.withTransaction {
            if (rule.id == 0L) {
                // 同一订阅只允许存在一条生效周期规则，重复点击返回已有规则。
                val linkedSourceId = rule.sourceAmortizationItemId
                val existingForSource = linkedSourceId?.let {
                    db.recurringDao().getActiveBillBySourceAmortization(it)
                }
                if (existingForSource != null) {
                    return@withTransaction existingForSource.id
                }
                db.recurringDao().insertBill(
                    rule.copy(
                        createdAtMillis = nowMillis,
                        updatedAtMillis = nowMillis,
                        enabled = true,
                        cancelledAtMillis = null
                    )
                )
            } else {
                val existing = db.recurringDao().getBill(rule.id)
                    ?: throw IllegalStateException("周期账单规则不存在")
                require(existing.cancelledAtMillis == null) { "已取消的周期账单不能再修改" }
                db.recurringDao().updateBill(
                    rule.copy(
                        createdAtMillis = existing.createdAtMillis,
                        updatedAtMillis = nowMillis,
                        enabled = true,
                        cancelledAtMillis = null,
                        lastGeneratedPeriodKey = existing.lastGeneratedPeriodKey
                    )
                )
                rule.id
            }
        }
        generateDueRecurringOccurrencesInTransaction(nowMillis)
        return savedId
    }

    /**
     * 按规则生成到期“预期”记录：只插入待确认 occurrence，不自动写正式账本；
     * 唯一索引 (ruleId, periodKey) 与已存在 key 集合双重去重，重复启动不会重复生成。
     */
    suspend fun generateDueRecurringOccurrences(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int = withContext(Dispatchers.IO) {
        generateDueRecurringOccurrencesInTransaction(nowMillis, zoneId)
    }

    private suspend fun generateDueRecurringOccurrencesInTransaction(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int = db.withTransaction {
        val today = RecurringBillMath.localDateOf(nowMillis, zoneId)
        var inserted = 0
        db.recurringDao().getActiveBills().forEach { rule ->
            val anchorDate = RecurringBillMath.localDateOf(rule.startAtMillis, zoneId)
            val cycleKind = rule.cycle.toCycleKind()
            val existingKeys = db.recurringDao().getOccurrenceKeysForRule(rule.id).toMutableSet()
            val instances = RecurringBillMath.dueInstances(
                anchorDate = anchorDate,
                cycle = cycleKind,
                interval = rule.intervalCount.coerceAtLeast(1),
                upToDate = today
            )
            var lastKey = rule.lastGeneratedPeriodKey
            instances.forEach { inst ->
                if (inst.periodKey !in existingKeys) {
                    val id = db.recurringDao().insertOccurrence(
                        RecurringOccurrenceEntity(
                            ruleId = rule.id,
                            periodKey = inst.periodKey,
                            dueAtMillis = RecurringBillMath.dueAtMillis(inst.dueDate, rule.startAtMillis, zoneId),
                            title = rule.merchant.ifBlank { rule.title },
                            rootType = rule.rootType,
                            amountCents = if (rule.variableAmount) 0L else rule.amountCents,
                            categoryId = rule.categoryId,
                            status = RecurringOccurrenceStatus.PENDING,
                            createdAtMillis = nowMillis
                        )
                    )
                    if (id != -1L) {
                        existingKeys += inst.periodKey
                        inserted++
                    }
                }
                if (lastKey == null || inst.periodKey > lastKey) lastKey = inst.periodKey
            }
            if (lastKey != rule.lastGeneratedPeriodKey) {
                db.recurringDao().updateBill(rule.copy(lastGeneratedPeriodKey = lastKey))
            }
        }
        inserted
    }

    /**
     * 确认预期入账：同一 (ruleId, periodKey) 固定 sourceDraftId，重复确认返回原交易；
     * 撤销后再次确认会恢复原交易而不是新建第二笔。
     */
    suspend fun confirmRecurringOccurrence(
        occurrenceId: Long,
        nowMillis: Long = System.currentTimeMillis(),
        actualAmountCents: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        confirmRecurringOccurrenceInTransaction(occurrenceId, nowMillis, actualAmountCents)
    }

    private suspend fun confirmRecurringOccurrenceInTransaction(
        occurrenceId: Long,
        nowMillis: Long = System.currentTimeMillis(),
        actualAmountCents: Long? = null
    ): Long = db.withTransaction {
        val occ = db.recurringDao().getOccurrence(occurrenceId)
            ?: throw IllegalStateException("预期记录不存在")
        if (occ.status == RecurringOccurrenceStatus.CONFIRMED) {
            val linked = occ.transactionId?.let { db.transactionDao().getById(it) }
            if (linked != null && linked.deletedAtMillis == null) return@withTransaction linked.id
        }
        require(occ.status == RecurringOccurrenceStatus.PENDING) { "只有待确认的预期可以入账" }
        val rule = db.recurringDao().getBill(occ.ruleId)
            ?: throw IllegalStateException("周期账单规则已不存在")
        require(rule.enabled && rule.cancelledAtMillis == null) { "周期规则已取消，不能确认入账" }
        val resolvedAmount = if (rule.variableAmount) {
            val actual = actualAmountCents ?: occ.amountCents.takeIf { it > 0L }
                ?: throw IllegalArgumentException("请填写本期实际金额")
            require(actual > 0L) { "本期实际金额必须大于 0" }
            actual
        } else {
            require(actualAmountCents == null || actualAmountCents == occ.amountCents) {
                "固定金额规则请按预期金额确认"
            }
            occ.amountCents
        }
        val sourceDraftId = "recurring:${rule.id}:${occ.periodKey}"
        val existing = db.transactionDao().getBySourceDraftId(sourceDraftId)
        val txId = if (existing != null) {
            if (rule.variableAmount && existing.amountCents != resolvedAmount) {
                // 撤销后按新实际金额重新确认：回收站里保留的旧交易需同步金额，不能沿用旧值。
                val updated = existing.copy(amountCents = resolvedAmount)
                db.transactionDao().updateTransaction(
                    updated.copy(dedupFingerprint = BillFingerprint.compute(updated))
                )
            }
            if (existing.deletedAtMillis != null) {
                db.transactionDao().restoreTransaction(existing.id)
            }
            existing.id
        } else {
            val catExists = db.categoryDao().getAllCategories().any { it.id == occ.categoryId }
            val activeLedgers = db.ledgerDao().getActiveLedgers()
            val ledgerId = rule.ledgerId?.takeIf { id -> db.ledgerDao().getAllLedgers().any { it.id == id } }
                ?: activeLedgers.firstOrNull { it.isDefault }?.id
                ?: activeLedgers.firstOrNull()?.id
            val draft = TransactionDraftFactory.fromRecurring(
                occurrence = occ.copy(amountCents = resolvedAmount),
                rule = rule,
                categoryExists = catExists,
                ledgerId = ledgerId,
                nowMillis = nowMillis
            )
            draftWriter.persistInTransaction(draft, learning = null).transactionId
        }
        val confirmedAmount = if (rule.variableAmount) {
            resolvedAmount
        } else {
            occ.amountCents
        }
        db.recurringDao().updateOccurrence(
            occ.copy(
                amountCents = confirmedAmount,
                status = RecurringOccurrenceStatus.CONFIRMED,
                transactionId = txId,
                resolvedAtMillis = nowMillis
            )
        )
        txId
    }

    /**
     * 撤销周期预期入账：只允许规则仍生效、原交易未被修改且没有有效冲减时撤回回收站，
     * 并把预期恢复为待确认；原交易已被删除时仍先校验未被修改。
     */
    suspend fun undoRecurringOccurrence(
        occurrenceId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = withContext(Dispatchers.IO) {
        db.withTransaction {
            val occ = db.recurringDao().getOccurrence(occurrenceId) ?: return@withTransaction false
            if (occ.status != RecurringOccurrenceStatus.CONFIRMED) return@withTransaction false
            val rule = db.recurringDao().getBill(occ.ruleId)
                ?: throw IllegalStateException("周期账单规则已不存在")
            if (!rule.enabled || rule.cancelledAtMillis != null) {
                throw IllegalStateException("周期规则已取消，请直接在账单中删除这笔交易")
            }
            val txId = occ.transactionId ?: return@withTransaction false
            val tx = db.transactionDao().getById(txId)
                ?: throw IllegalStateException("原交易已被彻底删除，无法撤销")
            val unchanged = tx.sourceDraftId == "recurring:${occ.ruleId}:${occ.periodKey}" &&
                tx.amountCents == occ.amountCents &&
                tx.categoryId == occ.categoryId &&
                tx.rootType == occ.rootType &&
                tx.merchant == occ.title
            if (!unchanged) {
                throw IllegalStateException("该预期入账后已被修改，不能自动撤销")
            }
            if (tx.deletedAtMillis == null) {
                val linkedOffsets = db.transactionDao().countActiveOffsetsForTarget(txId)
                if (linkedOffsets > 0) {
                    throw IllegalStateException("该笔预期入账已有 $linkedOffsets 笔退款/报销冲减，请先处理冲减")
                }
                db.transactionDao().softDeleteTransaction(txId, nowMillis)
            }
            db.recurringDao().updateOccurrence(
                occ.copy(
                    status = RecurringOccurrenceStatus.PENDING,
                    amountCents = if (rule.variableAmount) 0L else occ.amountCents,
                    transactionId = null,
                    resolvedAtMillis = null
                )
            )
            true
        }
    }

    suspend fun skipRecurringOccurrence(
        occurrenceId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        skipRecurringOccurrenceInTransaction(occurrenceId, nowMillis)
    }

    private suspend fun skipRecurringOccurrenceInTransaction(
        occurrenceId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        db.withTransaction {
            val occ = db.recurringDao().getOccurrence(occurrenceId) ?: return@withTransaction
            if (occ.status == RecurringOccurrenceStatus.PENDING) {
                db.recurringDao().updateOccurrence(
                    occ.copy(status = RecurringOccurrenceStatus.SKIPPED, resolvedAtMillis = nowMillis)
                )
            }
        }
    }

    /** 取消续费/周期规则：停止后续生成并把未确认预期标记为已取消，已入账交易保留。 */
    suspend fun cancelRecurringBill(
        ruleId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        cancelRecurringBillInTransaction(ruleId, nowMillis)
    }

    private suspend fun cancelRecurringBillInTransaction(
        ruleId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        db.withTransaction {
            db.recurringDao().cancelBill(ruleId, nowMillis)
            db.recurringDao().cancelPendingForRule(ruleId, nowMillis)
        }
    }

    private fun RecurringCycle.toCycleKind(): RecurringCycleKind = when (this) {
        RecurringCycle.DAILY -> RecurringCycleKind.DAILY
        RecurringCycle.WEEKLY -> RecurringCycleKind.WEEKLY
        RecurringCycle.MONTHLY -> RecurringCycleKind.MONTHLY
        RecurringCycle.QUARTERLY -> RecurringCycleKind.QUARTERLY
        RecurringCycle.YEARLY -> RecurringCycleKind.YEARLY
        RecurringCycle.CUSTOM_DAYS -> RecurringCycleKind.CUSTOM_DAYS
    }

    // 和流水草稿一样，重新读取消息，盘点与卡片状态在同一事务内更新。
    internal suspend fun applySnapshotDrafts(
        message: AiChatMessageEntity, selected: List<AiSnapshotDraft>, action: SnapshotAction
    ) = db.withTransaction {
        val stale = "盘点已修改，请刷新后核对"
        val chat = db.aiChatDao()
        val current = requireNotNull(chat.messageInSession(message.id, message.sessionId)) { stale }
        val payload = requireNotNull(AiDraftPayloadCodec.decode(current.payloadJson)) { stale }
        require(selected.isNotEmpty() && selected.all { it in payload.snapshots }) { stale }
        if (action == SnapshotAction.CONFIRM && selected.any { !it.localInput }) require(getLocalHarnessGrant() != null) { "请先开启外部 AI" }
        val dao = db.assetSnapshotDao()
        val accounts = if (action == SnapshotAction.CONFIRM) db.paymentAccountDao().getAllAccounts() else emptyList()
        val before = if (action == SnapshotAction.UNDO) dao.getPeriodsWithEntries().associateBy { it.period.id } else emptyMap()
        val epoch = currentLedgerEpoch()
        val updated = payload.snapshots.mapNotNull { draft ->
            when {
                draft !in selected -> draft
                action == SnapshotAction.UNDO -> {
                    val saved = requireNotNull(before[draft.periodId]) { stale }
                    require(epoch == draft.savedEpoch && saved.chatSignature() == draft.savedSignature) { stale }
                    dao.deletePeriod(saved.period)
                    draft.copy(draftId = UUID.randomUUID().toString(), periodId = null, savedEpoch = null, savedSignature = null)
                }
                draft.periodId != null -> error(stale)
                action == SnapshotAction.CANCEL -> null
                else -> {
                    val id = saveSnapshotPeriod(null, draft.title, draft.recordedAt(), "", draft.resolve(accounts))
                    draft.copy(periodId = id, savedEpoch = epoch)
                }
            }
        }
        val saved = if (action == SnapshotAction.CONFIRM) dao.getPeriodsWithEntries().associateBy { it.period.id } else emptyMap()
        val rows = updated.map { draft ->
            if (draft.periodId != null && draft.savedSignature == null)
                draft.copy(savedSignature = saved.getValue(draft.periodId).chatSignature()) else draft
        }
        chat.update(current.copy(
            content = if (rows.isEmpty()) "已取消盘点" else "资产盘点共 ${rows.size} 期，已记入 ${rows.count { it.periodId != null }} 期。",
            payloadJson = AiDraftPayloadCodec.encode(payload.copy(snapshots = rows))
        ))
    }

    // === Asset Snapshots CRUD (atomic transaction) ===
    suspend fun saveSnapshotPeriod(
        periodId: Long?,
        title: String,
        recordedAtMillis: Long,
        note: String,
        entries: List<DraftSnapshotEntry>
    ): Long = withContext(Dispatchers.IO) {
        saveSnapshotPeriodInTransaction(periodId, title, recordedAtMillis, note, entries)
    }

    private suspend fun saveSnapshotPeriodInTransaction(
        periodId: Long?,
        title: String,
        recordedAtMillis: Long,
        note: String,
        entries: List<DraftSnapshotEntry>
    ): Long = db.withTransaction {
        val id = if (periodId == null || periodId == 0L) {
            db.assetSnapshotDao().insertPeriod(
                AssetSnapshotPeriodEntity(
                    title = title,
                    recordedAtMillis = recordedAtMillis,
                    note = note
                )
            )
        } else {
            db.assetSnapshotDao().updatePeriod(
                AssetSnapshotPeriodEntity(
                    id = periodId,
                    title = title,
                    recordedAtMillis = recordedAtMillis,
                    note = note
                )
            )
            db.assetSnapshotDao().deleteEntriesForPeriod(periodId)
            periodId
        }
        db.assetSnapshotDao().insertEntries(
            entries.map {
                AssetSnapshotEntryEntity(
                    periodId = id,
                    accountId = it.accountId,
                    accountNameSnapshot = it.accountName,
                    groupTypeSnapshot = it.groupType,
                    iconKeySnapshot = it.iconKey,
                    colorHexSnapshot = it.colorHex,
                    balanceCents = it.balanceCents,
                    isLiability = it.isLiability,
                    note = it.note
                )
            }
        )
        id
    }

    suspend fun deleteSnapshotPeriod(period: AssetSnapshotPeriodEntity) = withContext(Dispatchers.IO) {
        db.assetSnapshotDao().deletePeriod(period)
    }

    // === Amortization / Depreciation CRUD ===
    suspend fun saveAmortizationItem(item: AmortizationItemEntity): Long = withContext(Dispatchers.IO) {
        saveAmortizationItemInTransaction(item)
    }

    private suspend fun saveAmortizationItemInTransaction(item: AmortizationItemEntity): Long =
        if (item.id == 0L) db.amortizationDao().insert(item) else {
            db.amortizationDao().update(item)
            item.id
        }

    suspend fun getAmortizationItemById(id: Long): AmortizationItemEntity? = withContext(Dispatchers.IO) {
        db.amortizationDao().getById(id)
    }

    suspend fun deleteAmortizationItem(item: AmortizationItemEntity) = withContext(Dispatchers.IO) {
        db.amortizationDao().delete(item)
    }

    suspend fun incrementAmortizationUsage(id: Long) = withContext(Dispatchers.IO) {
        db.amortizationDao().incrementUsage(id)
    }

    data class AssetDraftConfirmResult(
        val savedItemId: Long,
        val savedTransactionId: Long?,
        val updatedDraft: AiAssetDraft
    )

    data class ChatDraftConfirmResult(
        val bookedDraft: AiTransactionDraft,
        val savedTransaction: TransactionEntity,
        val epoch: Long,
        val alreadySaved: Boolean = false
    )

    data class CancelDraftsOutcome(
        val cancelledCount: Int,
        val mismatch: Boolean,
        val inserted: Boolean
    )

    /** 单事务原子确认资产/订阅草稿：保存资产项 + 可选关联支出流水 + 更新聊天卡片状态。 */
    suspend fun confirmAssetDraftInTransaction(
        message: AiChatMessageEntity,
        draftId: String,
        entity: AmortizationItemEntity,
        transactionDraftFactory: (Long) -> TransactionDraft?
    ): AssetDraftConfirmResult = withContext(Dispatchers.IO) {
        db.withTransaction {
            val stale = "草稿已变化，请重新核对"
            val chatDao = db.aiChatDao()
            val currentMsg = requireNotNull(chatDao.messageInSession(message.id, message.sessionId)) { stale }
            val payload = requireNotNull(AiDraftPayloadCodec.decode(currentMsg.payloadJson)) { stale }
            val current = requireNotNull(payload.assetDraft?.takeIf { it.draftId == draftId }) { stale }
            require(!current.saved && !current.cancelled) { stale }
            val savedItemId = saveAmortizationItemInTransaction(entity)
            val txDraft = transactionDraftFactory(savedItemId)
            val savedTxId = txDraft?.let {
                draftWriter.persistInTransaction(
                    draft = it,
                    learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
                ).transactionId
            }
            val updated = current.copy(
                saved = true,
                savedItemId = savedItemId,
                savedTransactionId = savedTxId
            )
            chatDao.update(
                currentMsg.copy(
                    payloadJson = AiDraftPayloadCodec.encode(payload.copy(assetDraft = updated))
                )
            )
            AssetDraftConfirmResult(
                savedItemId = savedItemId,
                savedTransactionId = savedTxId,
                updatedDraft = updated
            )
        }
    }

    /** 单事务取消资产/订阅草稿：核对未入账且未取消后标记 cancelled。 */
    suspend fun cancelAssetDraftInTransaction(
        message: AiChatMessageEntity,
        draftId: String
    ): Boolean = withContext(Dispatchers.IO) {
        db.withTransaction {
            val chatDao = db.aiChatDao()
            val currentMsg = chatDao.messageInSession(message.id, message.sessionId) ?: return@withTransaction false
            val payload = AiDraftPayloadCodec.decode(currentMsg.payloadJson) ?: return@withTransaction false
            val current = payload.assetDraft?.takeIf { it.draftId == draftId } ?: return@withTransaction false
            if (current.saved || current.cancelled) return@withTransaction false
            chatDao.update(
                currentMsg.copy(
                    payloadJson = AiDraftPayloadCodec.encode(payload.copy(assetDraft = current.copy(cancelled = true)))
                )
            )
            true
        }
    }

    /** 单事务撤销资产/订阅草稿：先校验关联流水未被修改且无有效冲减，再原子删除资产 + 软删流水 + 更新聊天卡片。 */
    suspend fun undoAssetDraftInTransaction(
        message: AiChatMessageEntity,
        draftId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): AiAssetDraft = withContext(Dispatchers.IO) {
        db.withTransaction {
            val stale = "草稿已变化，请重新核对"
            val chatDao = db.aiChatDao()
            val currentMsg = requireNotNull(chatDao.messageInSession(message.id, message.sessionId)) { stale }
            val payload = requireNotNull(AiDraftPayloadCodec.decode(currentMsg.payloadJson)) { stale }
            val current = requireNotNull(payload.assetDraft?.takeIf { it.draftId == draftId && it.saved }) { stale }

            val savedItem = current.savedItemId?.let { db.amortizationDao().getById(it) }
            val savedTxId = current.savedTransactionId
            var txToSoftDelete: TransactionEntity? = null
            if (savedTxId != null) {
                val tx = db.transactionDao().getById(savedTxId)
                    ?: throw IllegalStateException("关联支出记录已不存在，请到账单与物品页手动核对")
                if (tx.deletedAtMillis != null) {
                    throw IllegalStateException("关联支出已在回收站中，请到账单与物品页手动核对")
                }
                val linkedOffsets = db.transactionDao().countActiveOffsetsForTarget(savedTxId)
                if (linkedOffsets > 0) {
                    throw IllegalStateException("关联支出已有 $linkedOffsets 笔退款/报销冲减，请先处理冲减后再撤销")
                }
                val expectedPurchaseMillis = FormatUtils.parseIsoDateTime(current.startDateIso, "")
                val unchanged = tx.rootType == RootType.EXPENSE &&
                    tx.eventId == null &&
                    tx.offsetTargetId == null &&
                    tx.amortizationItemId == current.savedItemId &&
                    tx.amountCents == current.amountCents &&
                    tx.merchant == current.name.trim() &&
                    tx.note == current.note.trim() &&
                    (current.startDateIso.isBlank() || tx.occurredAtMillis == expectedPurchaseMillis)
                if (!unchanged) {
                    throw IllegalStateException("关联支出入账后已被修改，不能自动撤销，请手动处理")
                }
                txToSoftDelete = tx
            }

            if (savedItem != null) {
                db.amortizationDao().delete(savedItem)
            }
            if (txToSoftDelete != null) {
                db.transactionDao().softDeleteTransaction(txToSoftDelete.id, nowMillis)
                personalMemory.removeEvidenceForTransaction(txToSoftDelete.stableId)
            }
            val reverted = current.copy(saved = false, savedItemId = null, savedTransactionId = null)
            chatDao.update(
                currentMsg.copy(
                    payloadJson = AiDraftPayloadCodec.encode(payload.copy(assetDraft = reverted))
                )
            )
            reverted
        }
    }

    /** 单事务批量取消草稿并写入用户指令与助手回执消息。 */
    suspend fun cancelDraftsWithMessagesInTransaction(
        sessionId: Long,
        targetMessageIds: List<Long>,
        expectedCount: Int?,
        userMessage: AiChatMessageEntity,
        assistantReplyFactory: (cancelledCount: Int, mismatch: Boolean) -> AiChatMessageEntity
    ): CancelDraftsOutcome = withContext(Dispatchers.IO) {
        db.withTransaction {
            val chatDao = db.aiChatDao()
            if (chatDao.getSession(sessionId) == null) {
                return@withTransaction CancelDraftsOutcome(0, mismatch = false, inserted = false)
            }
            val targetSet = targetMessageIds.toSet()
            val targets = chatDao.getMessagesForSession(sessionId).filter { it.id in targetSet }
            var cancelledCount = 0
            var mismatch = false
            val updates = mutableListOf<AiChatMessageEntity>()
            targets.forEach { message ->
                val payload = AiDraftPayloadCodec.decode(message.payloadJson) ?: return@forEach
                if (expectedCount != null && payload.drafts.count { !it.saved && !it.cancelled } != expectedCount) {
                    mismatch = true
                    return@forEach
                }
                var changed = false
                val drafts = payload.drafts.map { draft ->
                    if (!draft.saved && !draft.cancelled) {
                        changed = true
                        cancelledCount += 1
                        draft.copy(cancelled = true, revision = draft.revision + 1)
                    } else draft
                }
                if (changed) {
                    updates += message.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(drafts = drafts)))
                }
            }
            if (!mismatch) {
                updates.forEach { chatDao.update(it) }
            } else {
                cancelledCount = 0
            }
            chatDao.insert(userMessage.copy(sessionId = sessionId))
            val assistantMessage = assistantReplyFactory(cancelledCount, mismatch).copy(sessionId = sessionId)
            chatDao.insert(assistantMessage)
            chatDao.touchSession(sessionId, assistantMessage.createdAtMillis)
            CancelDraftsOutcome(cancelledCount, mismatch, inserted = true)
        }
    }

    /** 单事务取消单张草稿卡片内全部未入账草稿。 */
    suspend fun cancelDraftCardInTransaction(message: AiChatMessageEntity): Int = withContext(Dispatchers.IO) {
        db.withTransaction {
            val chatDao = db.aiChatDao()
            val latest = chatDao.messageInSession(message.id, message.sessionId) ?: return@withTransaction 0
            val payload = AiDraftPayloadCodec.decode(latest.payloadJson) ?: return@withTransaction 0
            var count = 0
            val drafts = payload.drafts.map { draft ->
                if (!draft.saved && !draft.cancelled) {
                    count += 1
                    draft.copy(cancelled = true, revision = draft.revision + 1)
                } else draft
            }
            if (count == 0) return@withTransaction 0
            chatDao.update(latest.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(drafts = drafts))))
            count
        }
    }

    /** 单事务确认普通流水草稿：核对版本/取消状态 + 幂等落库 + 更新聊天卡片状态，避免已落库却卡片未同步。 */
    suspend fun confirmChatDraftInTransaction(
        message: AiChatMessageEntity,
        proposedDraft: AiTransactionDraft,
        transactionDraft: TransactionDraft,
        learning: LearningOptions
    ): ChatDraftConfirmResult = withContext(Dispatchers.IO) {
        db.withTransaction {
            val chatDao = db.aiChatDao()
            val txDao = db.transactionDao()
            val epoch = currentLedgerEpoch()
            val currentMsg = requireNotNull(chatDao.messageInSession(message.id, message.sessionId)) {
                "草稿已不存在，请重新核对"
            }
            val currentPayload = requireNotNull(AiDraftPayloadCodec.decode(currentMsg.payloadJson)) {
                "草稿数据异常，请重新核对"
            }
            val currentDraft = currentPayload.drafts.firstOrNull { it.draftId == proposedDraft.draftId }
                ?: throw IllegalStateException("草稿已不存在，请重新核对")
            if (proposedDraft.revision != currentDraft.revision) {
                throw IllegalStateException("草稿已更新，请重新确认")
            }
            if (currentDraft.cancelled) {
                throw IllegalStateException("草稿已取消，请重新输入")
            }
            if (currentDraft.saved) {
                val existingTx = currentDraft.savedTransactionId?.let { txDao.getById(it) }
                    ?: txDao.getBySourceDraftId(currentDraft.draftId)
                    ?: throw IllegalStateException("该草稿已入账，请勿重复确认")
                return@withTransaction ChatDraftConfirmResult(
                    bookedDraft = currentDraft,
                    savedTransaction = existingTx,
                    epoch = currentDraft.savedLedgerEpoch ?: epoch,
                    alreadySaved = true
                )
            }
            val txId = draftWriter.persistInTransaction(transactionDraft, learning).transactionId
            val savedTx = requireNotNull(txDao.getById(txId)) { "账单落库后读取失败" }
            val ledgerIds = txDao.getLedgerIdsForTransaction(savedTx.id)
            val signature = AiDraftUndoGuard.signature(savedTx, ledgerIds)
            val bookedDraft = proposedDraft.copy(
                bookingIssue = "",
                saved = true,
                savedTransactionId = savedTx.id,
                savedTxSignature = signature,
                savedLedgerEpoch = epoch,
                savedStableUid = savedTx.stableId
            )
            val updatedDrafts = currentPayload.drafts.map {
                if (it.draftId == proposedDraft.draftId) bookedDraft else it
            }
            chatDao.update(
                currentMsg.copy(
                    payloadJson = AiDraftPayloadCodec.encode(currentPayload.copy(drafts = updatedDrafts))
                )
            )
            ChatDraftConfirmResult(
                bookedDraft = bookedDraft,
                savedTransaction = savedTx,
                epoch = epoch,
                alreadySaved = false
            )
        }
    }

    /** 异常回读补偿：若草稿流水已按 sourceDraftId 落库但卡片尚未更新，幂等补齐卡片已入账状态。 */
    suspend fun reconcileSavedDraftCardIfPersisted(
        message: AiChatMessageEntity,
        draftId: String
    ): ChatDraftConfirmResult? = withContext(Dispatchers.IO) {
        db.withTransaction {
            val txDao = db.transactionDao()
            val savedTx = txDao.getBySourceDraftId(draftId)
                ?.takeIf { it.deletedAtMillis == null }
                ?: return@withTransaction null
            val chatDao = db.aiChatDao()
            val currentMsg = chatDao.messageInSession(message.id, message.sessionId) ?: return@withTransaction null
            val currentPayload = AiDraftPayloadCodec.decode(currentMsg.payloadJson) ?: return@withTransaction null
            val currentDraft = currentPayload.drafts.firstOrNull { it.draftId == draftId } ?: return@withTransaction null
            val epoch = currentLedgerEpoch()
            if (currentDraft.saved) {
                return@withTransaction ChatDraftConfirmResult(
                    bookedDraft = currentDraft,
                    savedTransaction = savedTx,
                    epoch = currentDraft.savedLedgerEpoch ?: epoch,
                    alreadySaved = true
                )
            }
            val ledgerIds = txDao.getLedgerIdsForTransaction(savedTx.id)
            val signature = AiDraftUndoGuard.signature(savedTx, ledgerIds)
            val syncedDraft = currentDraft.copy(
                bookingIssue = "",
                saved = true,
                savedTransactionId = savedTx.id,
                savedTxSignature = signature,
                savedLedgerEpoch = epoch,
                savedStableUid = savedTx.stableId
            )
            val updatedDrafts = currentPayload.drafts.map {
                if (it.draftId == draftId) syncedDraft else it
            }
            chatDao.update(
                currentMsg.copy(
                    payloadJson = AiDraftPayloadCodec.encode(currentPayload.copy(drafts = updatedDrafts))
                )
            )
            ChatDraftConfirmResult(
                bookedDraft = syncedDraft,
                savedTransaction = savedTx,
                epoch = epoch,
                alreadySaved = true
            )
        }
    }

    // === AI Providers CRUD (API keys stored exclusively in AndroidKeyStore-backed ApiKeyVault) ===
    suspend fun saveAiProvider(provider: AiProviderEntity): Long = withContext(Dispatchers.IO) {
        val hasKey = provider.apiKey.isNotBlank()
        val effectiveActive = provider.isActive && hasKey
        val sanitized = provider.copy(apiKey = "", isActive = effectiveActive)
        val id = db.withTransaction {
            val savedId = if (sanitized.id == 0L) db.aiProviderDao().insert(sanitized) else {
                db.aiProviderDao().update(sanitized)
                sanitized.id
            }
            if (effectiveActive) {
                db.aiProviderDao().setActive(savedId)
            }
            savedId
        }
        apiKeyVault.setKey(id, provider.apiKey)
        id
    }

    suspend fun setActiveAiProvider(id: Long): Boolean = withContext(Dispatchers.IO) {
        db.withTransaction {
            val target = db.aiProviderDao().getAll().firstOrNull { it.id == id } ?: return@withTransaction false
            if (apiKeyVault.getKey(target.id).isBlank()) return@withTransaction false
            db.aiProviderDao().setActive(id)
            true
        }
    }

    suspend fun clearActiveAiProvider() = withContext(Dispatchers.IO) {
        db.aiProviderDao().clearActive()
    }

    suspend fun setAiProviderEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val target = db.aiProviderDao().getAll().firstOrNull { it.id == id } ?: return@withTransaction
            db.aiProviderDao().setEnabled(id, enabled)
            if (!enabled && target.isActive) {
                db.aiProviderDao().update(target.copy(isEnabled = false, isActive = false))
            }
        }
    }

    suspend fun deleteAiProvider(provider: AiProviderEntity) = withContext(Dispatchers.IO) {
        db.aiProviderDao().delete(provider)
        apiKeyVault.deleteKey(provider.id)
    }

    // === AI Chat Sessions & History ===
    suspend fun createChatSession(title: String): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        db.aiChatDao().insertSession(AiChatSessionEntity(title = title, createdAtMillis = now, updatedAtMillis = now))
    }

    suspend fun createChatSessionWithMessage(title: String, firstMessage: AiChatMessageEntity): Long =
        withContext(Dispatchers.IO) {
            db.withTransaction {
                val now = firstMessage.createdAtMillis
                val sid = db.aiChatDao().insertSession(
                    AiChatSessionEntity(title = title, createdAtMillis = now, updatedAtMillis = now)
                )
                db.aiChatDao().insert(firstMessage.copy(sessionId = sid))
                sid
            }
        }

    suspend fun deleteChatSession(sessionId: Long) = withContext(Dispatchers.IO) {
        val paths = db.withTransaction {
            val dao = db.aiChatDao()
            val candidates = dao.getSessionImagePaths(sessionId)
            dao.deleteMessagesForSession(sessionId)
            dao.deleteSession(sessionId)
            candidates
        }
        deleteStaleAttachmentFiles(paths)
    }

    suspend fun renameChatSession(sessionId: Long, title: String) = withContext(Dispatchers.IO) {
        val clean = title.trim().ifBlank { "未命名对话" }
        val existing = db.aiChatDao().getSession(sessionId) ?: return@withContext
        db.aiChatDao().updateSessionMeta(sessionId, clean, existing.updatedAtMillis)
    }

    suspend fun insertChatMessage(msg: AiChatMessageEntity): Long = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (db.aiChatDao().getSession(msg.sessionId) == null) return@withTransaction -1L
            val id = db.aiChatDao().insert(msg)
            db.aiChatDao().touchSession(msg.sessionId, msg.createdAtMillis)
            id
        }
    }

    /** 每次从库里读最新一张卡。连点两笔撤销不能互相覆盖，重新确认也不能命中回收站的来源 ID。 */
    internal suspend fun undoChatDraft(message: AiChatMessageEntity, draft: AiTransactionDraft): AiTransactionDraft =
        db.withTransaction {
            val stale = "账单已变化，请重新打开核对"
            val chat = db.aiChatDao()
            val current = requireNotNull(chat.messageInSession(message.id, message.sessionId)) { stale }
            val payload = requireNotNull(AiDraftPayloadCodec.decode(current.payloadJson)) { stale }
            require(payload.drafts.singleOrNull { it.draftId == draft.draftId } == draft && draft.saved) { stale }
            val id = requireNotNull(draft.savedTransactionId) { stale }
            val row = requireNotNull(db.transactionDao().getWithDetailsById(id)) { stale }
            val check = AiDraftUndoGuard.check(draft, row.transaction, currentLedgerEpoch(), row.ledgers.map { it.id })
            if (check is AiDraftUndoGuard.UndoCheck.Rejected) throw IllegalArgumentException(check.reason)
            deleteTransaction(row.transaction)
            val pending = draft.copy(
                draftId = UUID.randomUUID().toString(), revision = draft.revision + 1, saved = false,
                savedTransactionId = null, savedTxSignature = null, savedLedgerEpoch = null, savedStableUid = null
            )
            val drafts = payload.drafts.map { if (it.draftId == draft.draftId) pending else it }
            chat.update(current.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(drafts = drafts))))
            pending
        }

    /** 在同一事务里核对版本、更新原流水和卡片，旧会话不能覆盖新修改。 */
    suspend fun editChatDraft(
        message: AiChatMessageEntity,
        proposed: AiTransactionDraft,
        catalog: DraftCatalog
    ): AiTransactionDraft = db.withTransaction {
        val stale = "账单已变化，请重新打开核对"
        val current = requireNotNull(db.aiChatDao().messageInSession(message.id, message.sessionId)) { stale }
        require(current.payloadJson == message.payloadJson) { stale }
        val payload = requireNotNull(AiDraftPayloadCodec.decode(current.payloadJson)) { stale }
        val old = requireNotNull(payload.drafts.singleOrNull { it.draftId == proposed.draftId }) { stale }
        require(!old.cancelled && old.revision == proposed.revision && old.saved == proposed.saved) { stale }
        var revised = proposed.copy(
            memoryBasis = emptyList(),
            revision = old.revision + 1, savedTransactionId = old.savedTransactionId,
            savedLedgerEpoch = old.savedLedgerEpoch, savedTxSignature = old.savedTxSignature,
            savedStableUid = old.savedStableUid, cancelled = false
        )
        if (old.saved) {
            val id = requireNotNull(old.savedTransactionId) { stale }
            val dao = db.transactionDao()
            val row = requireNotNull(dao.getWithDetailsById(id)) { stale }
            val ledgerIds = row.ledgers.map { it.id }
            val check = AiDraftUndoGuard.check(old, row.transaction, currentLedgerEpoch(), ledgerIds)
            require(check == AiDraftUndoGuard.UndoCheck.Allowed) { stale }
            val mapped = TransactionDraftFactory.fromAi(revised, catalog)
            val draft = mapped.copy(
                existingTransactionId = id, mood = row.transaction.mood,
                ledgerIds = mapped.ledgerIds.copy(value = ledgerIds),
                attachmentPaths = row.attachments.map { it.localPath }
            )
            draftWriter.persistInTransaction(draft, LearningOptions(origin = EvidenceOrigin.USER_CORRECTION))
            val updated = requireNotNull(dao.getById(id)) { stale }
            revised = revised.copy(savedTxSignature = AiDraftUndoGuard.signature(updated, dao.getLedgerIdsForTransaction(id)))
        }
        val drafts = payload.drafts.map { if (it.draftId == old.draftId) revised else it }
        db.aiChatDao().update(current.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(drafts = drafts))))
        revised
    }

    internal suspend fun checkedBatchMessage(
        message: AiChatMessageEntity, plan: com.tuanji.bookkeeping.domain.BatchEditPlan?
    ): AiChatMessageEntity = db.withTransaction {
        val stale = "草稿已变化，请重新核对"
        val current = requireNotNull(db.aiChatDao().messageInSession(message.id, message.sessionId)) { stale }
        require(current.payloadJson == message.payloadJson) { stale }
        if (plan == null) return@withTransaction current
        val payload = requireNotNull(AiDraftPayloadCodec.decode(current.payloadJson)) { stale }
        require(plan.error == null && payload.drafts.none { it.saved } &&
            payload.drafts.map { it.draftId } == plan.drafts.map { it.draftId }) { stale }
        val accounts = db.paymentAccountDao().getAllAccounts().associateBy { it.id }
        plan.drafts.filterNot { it.cancelled }.forEach { draft ->
            draft.paymentAccountId?.let { id ->
                val account = accounts[id]
                require(account != null && !account.isArchived && account.name == draft.paymentAccountName) {
                    "支付账户已变化，请重新核对草稿"
                }
            }
        }
        val changed = current.copy(payloadJson = AiDraftPayloadCodec.encode(payload.copy(drafts = plan.drafts)))
        db.aiChatDao().update(changed)
        changed
    }

    suspend fun updateChatMessage(msg: AiChatMessageEntity) = withContext(Dispatchers.IO) {
        db.aiChatDao().update(msg)
    }

    suspend fun getMessagesForSession(sessionId: Long): List<AiChatMessageEntity> = withContext(Dispatchers.IO) {
        db.aiChatDao().getMessagesForSession(sessionId)
    }

    suspend fun getAllChatMessagesForHistory(): List<AiChatMessageEntity> = withContext(Dispatchers.IO) {
        db.aiChatDao().getAllMessages()
    }

    suspend fun getChatSession(sessionId: Long): AiChatSessionEntity? = withContext(Dispatchers.IO) {
        db.aiChatDao().getSession(sessionId)
    }

    // === Attachment Image Storage ===
    suspend fun copyUriToPrivateAttachment(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("无法读取所选图片")
            val dir = File(context.filesDir, "attachments").apply { mkdirs() }
            val outFile = File(dir, "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            try {
                val plainBytes = input.use { source ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = source.read(chunk)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_ATTACHMENT_BYTES) {
                            error("图片体积超过 25 MB 上限")
                        }
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toByteArray()
                }
                if (plainBytes.isEmpty()) error("所选图片内容为空")
                AttachmentStorage.writeEncryptedAtomic(outFile, plainBytes)
            } catch (err: Throwable) {
                outFile.delete()
                throw err
            }
            outFile.absolutePath
        }.getOrNull()
    }

    companion object {
        const val RECYCLE_BIN_RETENTION_DAYS = 30L
        const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024
        private const val KEY_LEDGER_EPOCH = "ledger_epoch_v1"
        private const val KEY_PRESERVE_IMPORTED_CATEGORIES = "preserve_imported_categories_v1"
        private const val KEY_HARNESS_GRANT_ID = "external_ai_grant_id_v2"
        private const val KEY_HARNESS_GRANT_AT = "external_ai_grant_at_v2"

        @Volatile
        private var sharedInstance: Pair<TuanJiDatabase, BookkeepingRepository>? = null

        /**
         * 进程级线程安全缓存实例：供通知监听、无障碍捕获等后台服务复用，
         * 避免每次系统回调重复创建 BookkeepingRepository；当 TuanJiDatabase 重置实例时自动刷新。
         */
        fun getSharedInstance(context: Context): BookkeepingRepository {
            val appCtx = context.applicationContext
            val db = TuanJiDatabase.getInstance(appCtx)
            sharedInstance?.takeIf { it.first === db }?.let { return it.second }
            return synchronized(this) {
                val latestDb = TuanJiDatabase.getInstance(appCtx)
                sharedInstance?.takeIf { it.first === latestDb }?.second
                    ?: BookkeepingRepository(appCtx, latestDb).also {
                        sharedInstance = latestDb to it
                    }
            }
        }
    }
}

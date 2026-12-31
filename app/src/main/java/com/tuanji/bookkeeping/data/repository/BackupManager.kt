package com.tuanji.bookkeeping.data.repository

import com.tuanji.bookkeeping.domain.legacyCaptureFields
import androidx.room.withTransaction
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotEntryEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.BudgetEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemShareEntity
import com.tuanji.bookkeeping.data.local.entity.EventLedgerCrossRef
import com.tuanji.bookkeeping.data.local.entity.EventParticipantEntity
import com.tuanji.bookkeeping.data.local.entity.EventPaymentEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringBillEntity
import com.tuanji.bookkeeping.data.local.entity.RecurringOccurrenceEntity
import com.tuanji.bookkeeping.data.local.entity.TemplateEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionAttachmentEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.security.AttachmentStorage
import com.tuanji.bookkeeping.domain.BackupCipher
import com.tuanji.bookkeeping.domain.BackupDecryptResult
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillsCsvCodec
import com.tuanji.bookkeeping.domain.FormatUtils
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64

@Serializable
data class BackupCategoryDto(
    val id: Long,
    val rootType: String,
    val parentId: Long? = null,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Serializable
data class BackupLedgerDto(
    val id: Long,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val description: String = "",
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Serializable
data class BackupPersonDto(
    val id: Long,
    val parentId: Long? = null,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val note: String = "",
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Serializable
data class BackupPlatformDto(
    val id: Long,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Serializable
data class BackupAccountDto(
    val id: Long,
    val name: String,
    val groupType: String,
    val institution: String,
    val iconKey: String,
    val colorHex: Long,
    val lastFour: String = "",
    val isLiability: Boolean = false,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

@Serializable
data class BackupAttachmentDto(
    /** 仅文件名，不含路径；恢复时在私有 attachments 目录下重新落盘。 */
    val fileName: String,
    val caption: String = "",
    val sortOrder: Int = 0,
    /** 原文件字节的 Base64；保证 JSON 单文件备份可完整往返。 */
    val base64: String = ""
)

@Serializable
data class BackupTransactionDto(
    val id: Long,
    val rootType: String,
    val amountCents: Long,
    val categoryId: Long,
    val occurredAtMillis: Long,
    val merchant: String = "",
    val platformId: Long? = null,
    val paymentAccountId: Long? = null,
    val personId: Long? = null,
    val note: String = "",
    val mood: String = "",
    val amortizationItemId: Long? = null,
    val createdByAi: Boolean = false,
    val createdAtMillis: Long = 0L,
    val ledgerIds: List<Long> = emptyList(),
    val offsetTargetId: Long? = null,
    val offsetKind: String? = null,
    val dedupFingerprint: String? = null,
    /** 非空表示这笔账单在回收站中；恢复时保留软删除状态。 */
    val deletedAtMillis: Long? = null,
    val attachments: List<BackupAttachmentDto> = emptyList(),
    /** 跨库稳定标识；旧备份没有该字段时恢复阶段重新生成。 */
    val stableId: String = "",
    /** 来源草稿 ID（幂等键），旧备份为空。 */
    val sourceDraftId: String? = null,
    val paymentTimeMillis: Long? = null,
    val paymentMinuteOnly: Boolean = false,
    val captureScene: String? = null,
    val orderRef: String? = null,
    /** A16 转账转入账户。 */
    val transferAccountId: Long? = null,
    /** 活动账单元关联。 */
    val eventId: Long? = null,
    val eventItemId: Long? = null,
    val eventPaymentId: Long? = null
)

@Serializable
data class BackupBudgetDto(
    val categoryId: Long,
    val amountCents: Long,
    val updatedAtMillis: Long = 0L,
    val yearMonth: String = ""
)

@Serializable
data class BackupSnapshotEntryDto(
    val accountId: Long,
    val accountNameSnapshot: String,
    val groupTypeSnapshot: String,
    val iconKeySnapshot: String,
    val colorHexSnapshot: Long,
    val balanceCents: Long,
    val isLiability: Boolean = false,
    val note: String = ""
)

@Serializable
data class BackupSnapshotPeriodDto(
    val id: Long,
    val title: String,
    val recordedAtMillis: Long,
    val note: String = "",
    val entries: List<BackupSnapshotEntryDto> = emptyList()
)

@Serializable
data class BackupAmortizationDto(
    val id: Long,
    val name: String,
    val itemType: String,
    val categoryLabel: String,
    val iconKey: String,
    val colorHex: Long,
    val purchasePriceCents: Long,
    val extraCostCents: Long = 0L,
    val resaleValueCents: Long = 0L,
    val purchaseDateMillis: Long,
    val endDateMillis: Long? = null,
    val cycleDays: Int = 30,
    val billingCycleLabel: String = "按月",
    val usageCount: Int = 0,
    val autoRenew: Boolean = true,
    val status: String = "ACTIVE",
    val note: String = "",
    val accountLabel: String = ""
)

@Serializable
data class BackupTemplateDto(
    val id: Long,
    val name: String,
    val rootType: String,
    val amountCents: Long,
    val categoryId: Long,
    val merchant: String = "",
    val platformId: Long? = null,
    val paymentAccountId: Long? = null,
    val personId: Long? = null,
    val note: String = "",
    val ledgerId: Long? = null,
    val useCount: Int = 0,
    val createdAtMillis: Long = 0L,
    val lastUsedAtMillis: Long? = null
)

@Serializable
data class BackupRecurringBillDto(
    val id: Long,
    val title: String,
    val rootType: String,
    val amountCents: Long,
    val categoryId: Long,
    val merchant: String = "",
    val platformId: Long? = null,
    val paymentAccountId: Long? = null,
    val personId: Long? = null,
    val note: String = "",
    val ledgerId: Long? = null,
    val cycle: String = "MONTHLY",
    val intervalCount: Int = 1,
    val startAtMillis: Long,
    val enabled: Boolean = true,
    val cancelledAtMillis: Long? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val lastGeneratedPeriodKey: String? = null,
    val sourceAmortizationItemId: Long? = null,
    val variableAmount: Boolean = false,
    val accountLabel: String = ""
)

@Serializable
data class BackupRecurringOccurrenceDto(
    val id: Long,
    val ruleId: Long,
    val periodKey: String,
    val dueAtMillis: Long,
    val title: String,
    val rootType: String,
    val amountCents: Long,
    val categoryId: Long,
    val status: String = "PENDING",
    val transactionId: Long? = null,
    val createdAtMillis: Long = 0L,
    val resolvedAtMillis: Long? = null
)

@Serializable
data class BackupEventShareDto(
    val id: Long,
    val itemId: Long,
    val participantId: Long,
    val amountCents: Long
)

@Serializable
data class BackupEventItemDto(
    val id: Long,
    val categoryId: Long,
    val title: String,
    val totalCents: Long,
    val payerParticipantId: Long,
    val note: String = "",
    val sortOrder: Int = 0,
    val rootType: String = "EXPENSE"
)

@Serializable
data class BackupEventParticipantDto(
    val id: Long,
    val name: String,
    val personId: Long? = null,
    val isSelf: Boolean = false,
    val sortOrder: Int = 0
)

@Serializable
data class BackupEventPaymentDto(
    val id: Long,
    val kind: String,
    val fromParticipantId: Long,
    val toParticipantId: Long? = null,
    val amountCents: Long,
    val paymentAccountId: Long? = null,
    val platformId: Long? = null,
    val occurredAtMillis: Long,
    val note: String = "",
    val linkedTransactionId: Long? = null,
    val createdAtMillis: Long = 0L
)

@Serializable
data class BackupEventDto(
    val id: Long,
    val title: String,
    val occurredAtMillis: Long,
    val note: String = "",
    val createdAtMillis: Long = 0L,
    val deletedAtMillis: Long? = null,
    val sourceDraftId: String? = null,
    val ledgerIds: List<Long> = emptyList(),
    val participants: List<BackupEventParticipantDto> = emptyList(),
    val items: List<BackupEventItemDto> = emptyList(),
    val shares: List<BackupEventShareDto> = emptyList(),
    val payments: List<BackupEventPaymentDto> = emptyList()
)

@Serializable
data class TuanJiBackupPayload(
    val schemaVersion: Int = 2,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val categories: List<BackupCategoryDto> = emptyList(),
    val ledgers: List<BackupLedgerDto> = emptyList(),
    val people: List<BackupPersonDto> = emptyList(),
    val platforms: List<BackupPlatformDto> = emptyList(),
    val accounts: List<BackupAccountDto> = emptyList(),
    val transactions: List<BackupTransactionDto> = emptyList(),
    val snapshotPeriods: List<BackupSnapshotPeriodDto> = emptyList(),
    val amortizationItems: List<BackupAmortizationDto> = emptyList(),
    val budgets: List<BackupBudgetDto> = emptyList(),
    val templates: List<BackupTemplateDto> = emptyList(),
    val recurringBills: List<BackupRecurringBillDto> = emptyList(),
    val recurringOccurrences: List<BackupRecurringOccurrenceDto> = emptyList(),
    val events: List<BackupEventDto> = emptyList(),
    // 旧版可以省略目录，只有完整导出才能把空列表解释为清空。
    val completeCatalogs: Boolean = false
)

data class BackupImportSummary(
    val transactionCount: Int,
    val snapshotCount: Int,
    val amortizationCount: Int,
    val templateCount: Int = 0,
    val recurringBillCount: Int = 0,
    val eventCount: Int = 0
)

object BackupManager {
    const val CURRENT_SCHEMA_VERSION = 2
    private const val MAX_ATTACHMENT_BYTES = 64L * 1024 * 1024

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    /** 只允许备份应用私有 attachments 目录内的普通文件，避免把任意路径或目录写进备份。 */
    private fun resolveAttachmentFile(attachmentsDir: File?, localPath: String): File? {
        if (localPath.isBlank()) return null
        val name = File(localPath).name
        if (name.isBlank() || name == "." || name == "..") return null
        val file = attachmentsDir?.let { File(it, name) } ?: File(localPath)
        val root = attachmentsDir?.canonicalFile
        if (root != null && file.canonicalFile.parentFile != root) return null
        return file.takeIf { it.isFile }
    }

    suspend fun exportJson(db: TuanJiDatabase, attachmentsDir: File? = null): String = db.withTransaction {
        val categories = db.categoryDao().getAllCategories().map {
            BackupCategoryDto(it.id, it.rootType.name, it.parentId, it.name, it.iconKey, it.colorHex, it.sortOrder, it.isArchived)
        }
        val ledgers = db.ledgerDao().getAllLedgers().map {
            BackupLedgerDto(it.id, it.name, it.iconKey, it.colorHex, it.description, it.isDefault, it.sortOrder, it.isArchived)
        }
        val people = db.personDao().getAllPeople().map {
            BackupPersonDto(it.id, it.parentId, it.name, it.iconKey, it.colorHex, it.note, it.sortOrder, it.isArchived)
        }
        val platforms = db.platformDao().getAllPlatforms().map {
            BackupPlatformDto(it.id, it.name, it.iconKey, it.colorHex, it.sortOrder, it.isArchived)
        }
        val accounts = db.paymentAccountDao().getAllAccounts().map {
            BackupAccountDto(it.id, it.name, it.groupType.name, it.institution, it.iconKey, it.colorHex, it.lastFour, it.isLiability, it.sortOrder, it.isArchived)
        }
        val transactions = db.transactionDao().getAllIncludingDeletedWithDetails().map { twd ->
            val t = twd.transaction
            val attachments = twd.attachments.map { att ->
                val file = resolveAttachmentFile(attachmentsDir, att.localPath)
                    ?: throw IllegalStateException(
                        "账单附件文件缺失（账单 ID ${t.id}）：${File(att.localPath).name.ifBlank { "附件" }}，请先处理后再备份"
                    )
                require(file.length() <= MAX_ATTACHMENT_BYTES + AttachmentStorage.OVERHEAD_BYTES + 64L) {
                    "附件 ${file.name} 超过 ${MAX_ATTACHMENT_BYTES / (1024 * 1024)}MB，无法写入 JSON 备份"
                }
                val plainBytes = AttachmentStorage.readPlainBytes(file)
                require(plainBytes.size <= MAX_ATTACHMENT_BYTES) {
                    "附件 ${file.name} 超过 ${MAX_ATTACHMENT_BYTES / (1024 * 1024)}MB，无法写入 JSON 备份"
                }
                BackupAttachmentDto(
                    fileName = file.name,
                    caption = att.caption,
                    sortOrder = att.sortOrder,
                    base64 = Base64.getEncoder().encodeToString(plainBytes)
                )
            }
            BackupTransactionDto(
                id = t.id,
                rootType = t.rootType.name,
                amountCents = t.amountCents,
                categoryId = t.categoryId,
                occurredAtMillis = t.occurredAtMillis,
                merchant = t.merchant,
                platformId = t.platformId,
                paymentAccountId = t.paymentAccountId,
                personId = t.personId,
                note = t.note,
                mood = t.mood,
                amortizationItemId = t.amortizationItemId,
                createdByAi = t.createdByAi,
                createdAtMillis = t.createdAtMillis,
                ledgerIds = twd.ledgers.map { it.id },
                offsetTargetId = t.offsetTargetId,
                offsetKind = t.offsetKind?.name,
                dedupFingerprint = t.dedupFingerprint,
                deletedAtMillis = t.deletedAtMillis,
                attachments = attachments,
                stableId = t.stableId,
                sourceDraftId = t.sourceDraftId,
                paymentTimeMillis = t.paymentTimeMillis,
                paymentMinuteOnly = t.paymentMinuteOnly,
                captureScene = t.captureScene,
                orderRef = t.orderRef,
                transferAccountId = t.transferAccountId,
                eventId = t.eventId,
                eventItemId = t.eventItemId,
                eventPaymentId = t.eventPaymentId
            )
        }
        val periods = db.assetSnapshotDao().getPeriodsWithEntries().map { sp ->
            BackupSnapshotPeriodDto(
                id = sp.period.id,
                title = sp.period.title,
                recordedAtMillis = sp.period.recordedAtMillis,
                note = sp.period.note,
                entries = sp.entries.map { e ->
                    BackupSnapshotEntryDto(
                        accountId = e.accountId,
                        accountNameSnapshot = e.accountNameSnapshot,
                        groupTypeSnapshot = e.groupTypeSnapshot.name,
                        iconKeySnapshot = e.iconKeySnapshot,
                        colorHexSnapshot = e.colorHexSnapshot,
                        balanceCents = e.balanceCents,
                        isLiability = e.isLiability,
                        note = e.note
                    )
                }
            )
        }
        val items = db.amortizationDao().getAll().map { a ->
            BackupAmortizationDto(
                id = a.id,
                name = a.name,
                itemType = a.itemType.name,
                categoryLabel = a.categoryLabel,
                iconKey = a.iconKey,
                colorHex = a.colorHex,
                purchasePriceCents = a.purchasePriceCents,
                extraCostCents = a.extraCostCents,
                resaleValueCents = a.resaleValueCents,
                purchaseDateMillis = a.purchaseDateMillis,
                endDateMillis = a.endDateMillis,
                cycleDays = a.cycleDays,
                billingCycleLabel = a.billingCycleLabel,
                usageCount = a.usageCount,
                autoRenew = a.autoRenew,
                status = a.status.name,
                note = a.note,
                accountLabel = a.accountLabel
            )
        }

        val budgets = db.budgetDao().getAll().map { b ->
            BackupBudgetDto(
                categoryId = b.categoryId,
                amountCents = b.amountCents,
                updatedAtMillis = b.updatedAtMillis,
                yearMonth = b.yearMonth
            )
        }

        val templates = db.templateDao().getAll().map { t ->
            BackupTemplateDto(
                id = t.id,
                name = t.name,
                rootType = t.rootType.name,
                amountCents = t.amountCents,
                categoryId = t.categoryId,
                merchant = t.merchant,
                platformId = t.platformId,
                paymentAccountId = t.paymentAccountId,
                personId = t.personId,
                note = t.note,
                ledgerId = t.ledgerId,
                useCount = t.useCount,
                createdAtMillis = t.createdAtMillis,
                lastUsedAtMillis = t.lastUsedAtMillis
            )
        }
        val recurringBills = db.recurringDao().getAllBills().map { r ->
            BackupRecurringBillDto(
                id = r.id,
                title = r.title,
                rootType = r.rootType.name,
                amountCents = r.amountCents,
                categoryId = r.categoryId,
                merchant = r.merchant,
                platformId = r.platformId,
                paymentAccountId = r.paymentAccountId,
                personId = r.personId,
                note = r.note,
                ledgerId = r.ledgerId,
                cycle = r.cycle.name,
                intervalCount = r.intervalCount,
                startAtMillis = r.startAtMillis,
                enabled = r.enabled,
                cancelledAtMillis = r.cancelledAtMillis,
                createdAtMillis = r.createdAtMillis,
                updatedAtMillis = r.updatedAtMillis,
                lastGeneratedPeriodKey = r.lastGeneratedPeriodKey,
                sourceAmortizationItemId = r.sourceAmortizationItemId,
                variableAmount = r.variableAmount,
                accountLabel = r.accountLabel
            )
        }
        val recurringOccurrences = db.recurringDao().getAllOccurrences().map { o ->
            BackupRecurringOccurrenceDto(
                id = o.id,
                ruleId = o.ruleId,
                periodKey = o.periodKey,
                dueAtMillis = o.dueAtMillis,
                title = o.title,
                rootType = o.rootType.name,
                amountCents = o.amountCents,
                categoryId = o.categoryId,
                status = o.status.name,
                transactionId = o.transactionId,
                createdAtMillis = o.createdAtMillis,
                resolvedAtMillis = o.resolvedAtMillis
            )
        }
        val events = db.eventDao().getAllWithDetailsIncludingDeleted().map { details ->
            val e = details.event
            BackupEventDto(
                id = e.id,
                title = e.title,
                occurredAtMillis = e.occurredAtMillis,
                note = e.note,
                createdAtMillis = e.createdAtMillis,
                deletedAtMillis = e.deletedAtMillis,
                sourceDraftId = e.sourceDraftId,
                ledgerIds = details.ledgers.map { it.id }.sorted(),
                participants = details.participants.sortedBy { it.sortOrder }.map { p ->
                    BackupEventParticipantDto(
                        id = p.id,
                        name = p.name,
                        personId = p.personId,
                        isSelf = p.isSelf,
                        sortOrder = p.sortOrder
                    )
                },
                items = details.orderedItems.map { item ->
                    BackupEventItemDto(
                        id = item.id,
                        categoryId = item.categoryId,
                        title = item.title,
                        totalCents = item.totalCents,
                        payerParticipantId = item.payerParticipantId,
                        note = item.note,
                        sortOrder = item.sortOrder,
                        rootType = item.rootType.name
                    )
                },
                shares = details.shares.sortedBy { it.id }.map { s ->
                    BackupEventShareDto(
                        id = s.id,
                        itemId = s.itemId,
                        participantId = s.participantId,
                        amountCents = s.amountCents
                    )
                },
                payments = details.payments.sortedBy { it.id }.map { p ->
                    BackupEventPaymentDto(
                        id = p.id,
                        kind = p.kind.name,
                        fromParticipantId = p.fromParticipantId,
                        toParticipantId = p.toParticipantId,
                        amountCents = p.amountCents,
                        paymentAccountId = p.paymentAccountId,
                        platformId = p.platformId,
                        occurredAtMillis = p.occurredAtMillis,
                        note = p.note,
                        linkedTransactionId = p.linkedTransactionId,
                        createdAtMillis = p.createdAtMillis
                    )
                }
            )
        }

        val payload = TuanJiBackupPayload(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            completeCatalogs = true,
            exportedAtMillis = System.currentTimeMillis(),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            transactions = transactions,
            snapshotPeriods = periods,
            amortizationItems = items,
            budgets = budgets,
            templates = templates,
            recurringBills = recurringBills,
            recurringOccurrences = recurringOccurrences,
            events = events
        )
        json.encodeToString(payload)
    }

    /** 换机加密备份：先按完整校验生成明文负载，再用用户密码加密封装。 */
    fun encodeEncryptedBackup(payloadJson: String, password: String): String =
        BackupCipher.encrypt(payloadJson, password)

    /**
     * 恢复文本解码：加密信封要求正确密码并按完整性校验，明文 JSON 直接返回。
     * 密码错误、文件截断/损坏与明文负载校验分别报错，错误不会触碰现有数据。
     */
    fun decodeImportText(rawText: String, password: String?): String {
        if (!BackupCipher.isEncryptedBackup(rawText)) return rawText
        val pwd = password?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("该备份已加密，请输入备份密码")
        return when (val result = BackupCipher.decrypt(rawText, pwd)) {
            is BackupDecryptResult.Success -> result.plainText
            is BackupDecryptResult.WrongPassword -> throw IllegalArgumentException(result.message)
            is BackupDecryptResult.Incomplete -> throw IllegalArgumentException(result.message)
            is BackupDecryptResult.Corrupted -> throw IllegalArgumentException(result.message)
        }
    }

    fun parseAndValidate(rawJson: String): TuanJiBackupPayload {
        val payload = try {
            json.decodeFromString<TuanJiBackupPayload>(rawJson)
        } catch (err: Exception) {
            throw IllegalArgumentException("备份文件不是有效的 JSON 或格式不匹配：${err.message?.take(100) ?: "解析失败"}")
        }
        validate(payload)
        return payload
    }

    /**
     * 恢复前校验：版本、账单金额/ID、冲减关联与额度、预算月份格式。
     * 校验不通过直接抛 [IllegalArgumentException]，不会删改现有数据。
     */
    fun validate(payload: TuanJiBackupPayload) {
        require(payload.schemaVersion == CURRENT_SCHEMA_VERSION) {
            "备份文件版本不兼容（v${payload.schemaVersion}），当前仅支持 v$CURRENT_SCHEMA_VERSION"
        }
        require(
            payload.categories.isNotEmpty() || payload.transactions.isNotEmpty() ||
                payload.snapshotPeriods.isNotEmpty() || payload.amortizationItems.isNotEmpty()
        ) { "备份文件内容为空或格式不匹配" }

        // 恢复前拒绝会被 REPLACE 静默覆盖的目录行，旧备份允许省略目录。
        fun <T> checkIds(label: String, entries: List<T>, id: (T) -> Long) {
            val seen = HashSet<Long>()
            require(entries.all { id(it) != 0L && seen.add(id(it)) }) { "备份文件存在重复或无效的$label ID" }
        }
        checkIds("分类", payload.categories) { it.id }
        checkIds("账户", payload.accounts) { it.id }
        checkIds("关联人", payload.people) { it.id }
        checkIds("平台", payload.platforms) { it.id }
        checkIds("模板", payload.templates) { it.id }
        checkIds("盘点期", payload.snapshotPeriods) { it.id }
        checkIds("物品", payload.amortizationItems) { it.id }
        val ledgerIds = HashSet<Long>()
        require(payload.ledgers.all { it.id > 0 && ledgerIds.add(it.id) }) { "备份文件存在重复或无效的账本 ID" }
        require(payload.ledgers.isEmpty() || payload.ledgers.any { !it.isArchived }) {
            "备份文件中没有正在使用的账本"
        }

        val txById = HashMap<Long, BackupTransactionDto>()
        val seenStableIds = HashSet<String>()
        val seenDraftIds = HashSet<String>()
        for (dto in payload.transactions) {
            require(dto.id > 0L) { "备份文件存在无效的账单 ID：${dto.id}" }
            require(ledgerIds.isEmpty() || dto.ledgerIds.all { it in ledgerIds }) {
                "账单引用的账本不在备份中"
            }
            require(txById.put(dto.id, dto) == null) { "备份文件存在重复的账单记录 ID：${dto.id}" }
            if (dto.stableId.isNotBlank()) {
                require(seenStableIds.add(dto.stableId)) { "备份文件存在重复的稳定标识：${dto.stableId}" }
            }
            dto.sourceDraftId?.takeIf { it.isNotBlank() }?.let { draftId ->
                require(seenDraftIds.add(draftId)) { "备份文件存在重复的来源草稿 ID：$draftId" }
            }
            require(dto.amountCents > 0L) { "备份文件存在金额无效的账单（ID ${dto.id}）" }
            val rootType = runCatching { RootType.valueOf(dto.rootType) }.getOrNull()
                ?: throw IllegalArgumentException("账单（ID ${dto.id}）的收支类型无效：${dto.rootType}")
            val kind = dto.offsetKind?.let { k -> runCatching { OffsetKind.valueOf(k) }.getOrNull() }
            if (dto.offsetKind != null && kind == null) {
                throw IllegalArgumentException("账单（ID ${dto.id}）的冲减类型无效：${dto.offsetKind}")
            }
            if (dto.offsetTargetId != null) {
                require(rootType == RootType.EXPENSE) { "冲减记录（ID ${dto.id}）的收支类型必须是支出" }
                require(kind != null) { "冲减记录（ID ${dto.id}）缺少有效的冲减类型" }
            }
            if (dto.transferAccountId != null) {
                require(rootType == RootType.EXCLUDED) { "转账记录（ID ${dto.id}）必须归为不计收支" }
                require(dto.offsetTargetId == null) { "转账记录（ID ${dto.id}）不能同时作为冲减" }
                require(dto.paymentAccountId != null && dto.paymentAccountId != dto.transferAccountId) {
                    "转账记录（ID ${dto.id}）的转出与转入账户不能相同或缺失"
                }
            }
            if (dto.eventId == null) {
                require(dto.eventItemId == null && dto.eventPaymentId == null) {
                    "账单（ID ${dto.id}）缺少活动 ID 却携带了活动项目/流水引用"
                }
            } else {
                require(dto.offsetTargetId == null && dto.transferAccountId == null) {
                    "活动子账单（ID ${dto.id}）不能同时是冲减或转账"
                }
                require((dto.eventItemId == null) != (dto.eventPaymentId == null)) {
                    "活动子账单（ID ${dto.id}）必须且只能关联一个项目或一条流水"
                }
                if (dto.eventItemId != null) {
                    require(rootType == RootType.EXPENSE || rootType == RootType.INCOME) {
                        "活动项目流水（ID ${dto.id}）必须是支出或收入"
                    }
                }
                if (dto.eventPaymentId != null) {
                    require(rootType == RootType.EXCLUDED) { "活动实付/结算流水（ID ${dto.id}）必须归为不计收支" }
                }
            }
        }

        payload.templates.forEach { t ->
            require(t.id > 0L) { "备份文件存在无效的模板 ID：${t.id}" }
            require(t.name.isNotBlank()) { "模板（ID ${t.id}）缺少名称" }
            require(t.amountCents > 0L) { "模板（ID ${t.id}）金额必须大于 0" }
            require(t.categoryId != 0L) { "模板（ID ${t.id}）缺少分类" }
            require(runCatching { RootType.valueOf(t.rootType) }.isSuccess) { "模板（ID ${t.id}）收支类型无效" }
        }
        require(payload.templates.map { it.id }.distinct().size == payload.templates.size) { "备份文件存在重复的模板记录 ID" }

        val billIds = HashSet<Long>()
        payload.recurringBills.forEach { b ->
            require(b.id > 0L) { "备份文件存在无效的周期账单 ID：${b.id}" }
            require(billIds.add(b.id)) { "备份文件存在重复的周期账单记录 ID：${b.id}" }
            require(b.title.isNotBlank()) { "周期账单（ID ${b.id}）缺少名称" }
            if (b.variableAmount) {
                require(b.amountCents >= 0L) { "周期账单（ID ${b.id}）金额不能为负" }
            } else {
                require(b.amountCents > 0L) { "周期账单（ID ${b.id}）金额必须大于 0" }
            }
            require(b.categoryId != 0L) { "周期账单（ID ${b.id}）缺少分类" }
            val billCycle = runCatching { RecurringCycle.valueOf(b.cycle) }.getOrNull()
                ?: throw IllegalArgumentException("周期账单（ID ${b.id}）周期类型无效")
            if (billCycle == RecurringCycle.CUSTOM_DAYS) {
                require(b.intervalCount in 1..3660) { "周期账单（ID ${b.id}）自定义天数无效" }
            } else {
                require(b.intervalCount in 1..99) { "周期账单（ID ${b.id}）周期间隔无效" }
            }
            require(runCatching { RootType.valueOf(b.rootType) }.isSuccess) { "周期账单（ID ${b.id}）收支类型无效" }
        }

        val rulesById = payload.recurringBills.associateBy { it.id }
        val seenOccurrenceKeys = HashSet<String>()
        val seenOccurrenceIds = HashSet<Long>()
        payload.recurringOccurrences.forEach { o ->
            require(o.id > 0L) { "备份文件存在无效的周期预期 ID：${o.id}" }
            require(seenOccurrenceIds.add(o.id)) { "备份文件存在重复的周期预期记录 ID：${o.id}" }
            require(o.ruleId in billIds) { "周期预期（ID ${o.id}）关联的规则不存在：${o.ruleId}" }
            require(o.periodKey.isNotBlank()) { "周期预期（ID ${o.id}）缺少周期键" }
            require(seenOccurrenceKeys.add("${o.ruleId}:${o.periodKey}")) { "周期预期（ID ${o.id}）在同一规则下周期键重复" }
            val ruleVariable = rulesById[o.ruleId]?.variableAmount == true
            require(o.amountCents > 0L || (ruleVariable && o.status == RecurringOccurrenceStatus.PENDING.name)) {
                "周期预期（ID ${o.id}）金额必须大于 0"
            }
            require(o.categoryId != 0L) { "周期预期（ID ${o.id}）缺少分类" }
            require(runCatching { RootType.valueOf(o.rootType) }.isSuccess) { "周期预期（ID ${o.id}）收支类型无效" }
            require(runCatching { RecurringOccurrenceStatus.valueOf(o.status) }.isSuccess) { "周期预期（ID ${o.id}）状态无效" }
        }

        val eventById = HashMap<Long, BackupEventDto>()
        val itemIdsByEvent = HashMap<Long, Set<Long>>()
        // 子表主键与活动 sourceDraftId 在库内全局唯一，跨活动重复会在 REPLACE 导入时静默覆盖数据。
        val seenEventDraftIds = HashSet<String>()
        val seenParticipantIds = HashSet<Long>()
        val seenEventItemIds = HashSet<Long>()
        val seenShareIds = HashSet<Long>()
        val seenPaymentIds = HashSet<Long>()
        payload.events.forEach { e ->
            require(ledgerIds.isEmpty() || e.ledgerIds.all { it in ledgerIds }) { "活动引用的账本不在备份中" }
            require(e.id > 0L) { "备份文件存在无效的活动 ID：${e.id}" }
            require(eventById.put(e.id, e) == null) { "备份文件存在重复的活动记录 ID：${e.id}" }
            e.sourceDraftId?.takeIf { it.isNotBlank() }?.let { draftId ->
                require(seenEventDraftIds.add(draftId)) { "备份文件存在重复的活动来源草稿 ID：$draftId" }
            }
            require(e.title.isNotBlank()) { "活动（ID ${e.id}）缺少名称" }
            require(e.occurredAtMillis > 0L) { "活动（ID ${e.id}）时间无效" }
            require(e.participants.isNotEmpty()) { "活动（ID ${e.id}）缺少参与者" }
            val participantIds = HashSet<Long>()
            e.participants.forEach { p ->
                require(p.id > 0L) { "活动（ID ${e.id}）存在无效的参与者 ID：${p.id}" }
                require(participantIds.add(p.id)) { "活动（ID ${e.id}）存在重复的参与者 ID：${p.id}" }
                require(seenParticipantIds.add(p.id)) { "备份文件存在跨活动重复的参与者 ID：${p.id}" }
                require(p.name.isNotBlank()) { "活动（ID ${e.id}）参与者（ID ${p.id}）缺少姓名" }
            }
            require(e.participants.count { it.isSelf } == 1) { "活动（ID ${e.id}）必须且只能有一个“我”参与者" }
            require(e.participants.map { it.name.trim() }.distinct().size == e.participants.size) {
                "活动（ID ${e.id}）参与者姓名重复"
            }
            val selfId = e.participants.first { it.isSelf }.id
            val itemIds = HashSet<Long>()
            e.items.forEach { item ->
                require(item.id > 0L) { "活动（ID ${e.id}）存在无效的项目 ID：${item.id}" }
                require(itemIds.add(item.id)) { "活动（ID ${e.id}）存在重复的项目 ID：${item.id}" }
                require(seenEventItemIds.add(item.id)) { "备份文件存在跨活动重复的项目 ID：${item.id}" }
                require(item.categoryId != 0L) { "活动项目（ID ${item.id}）缺少分类" }
                require(item.rootType == RootType.EXPENSE.name || item.rootType == RootType.INCOME.name) {
                    "活动项目（ID ${item.id}）只能是支出或收入"
                }
                require(item.title.isNotBlank()) { "活动项目（ID ${item.id}）缺少名称" }
                require(item.totalCents > 0L) { "活动项目（ID ${item.id}）金额必须大于 0" }
                require(item.payerParticipantId in participantIds) {
                    "活动项目（ID ${item.id}）的付款人不存在：${item.payerParticipantId}"
                }
            }
            val shareSlots = HashSet<String>()
            e.shares.forEach { s ->
                require(s.id > 0L) { "活动（ID ${e.id}）存在无效的分摊 ID：${s.id}" }
                require(seenShareIds.add(s.id)) { "备份文件存在重复或跨活动重复的分摊 ID：${s.id}" }
                require(s.itemId in itemIds) { "活动分摊（ID ${s.id}）关联的项目不存在：${s.itemId}" }
                require(s.participantId in participantIds) { "活动分摊（ID ${s.id}）关联的参与者不存在：${s.participantId}" }
                require(s.amountCents >= 0L) { "活动分摊（ID ${s.id}）金额不能为负" }
                require(shareSlots.add("${s.itemId}:${s.participantId}")) { "活动分摊（ID ${s.id}）重复" }
            }
            e.items.forEach { item ->
                val shares = e.shares.filter { it.itemId == item.id }
                require(shares.size == e.participants.size) { "活动项目（ID ${item.id}）的分摊人数与参与者不一致" }
                val remaining = shares.fold(item.totalCents) { left, share ->
                    require(share.amountCents <= left) { "活动项目分摊超过项目总额" }
                    left - share.amountCents
                }
                require(remaining == 0L) {
                    "活动项目（ID ${item.id}）分摊合计与项目总额不一致"
                }
            }
            val paymentIds = HashSet<Long>()
            e.payments.forEach { p ->
                require(p.id > 0L) { "活动（ID ${e.id}）存在无效的流水 ID：${p.id}" }
                require(paymentIds.add(p.id)) { "活动（ID ${e.id}）存在重复的流水 ID：${p.id}" }
                require(seenPaymentIds.add(p.id)) { "备份文件存在跨活动重复的流水 ID：${p.id}" }
                require(p.amountCents > 0L) { "活动流水（ID ${p.id}）金额必须大于 0" }
                val kind = runCatching { EventPaymentKind.valueOf(p.kind) }.getOrNull()
                    ?: throw IllegalArgumentException("活动流水（ID ${p.id}）类型无效：${p.kind}")
                require(p.fromParticipantId in participantIds) { "活动流水（ID ${p.id}）的付款人不存在" }
                if (kind == EventPaymentKind.ADVANCE) {
                    require(p.toParticipantId == null) { "活动垫付流水（ID ${p.id}）不应指定收款人" }
                } else {
                    val to = p.toParticipantId
                    require(to != null && to in participantIds) { "活动结算流水（ID ${p.id}）的收款人不存在" }
                    require(to != p.fromParticipantId) { "活动结算流水（ID ${p.id}）的付款人与收款人相同" }
                }
                val involvesSelf = when (kind) {
                    EventPaymentKind.ADVANCE -> p.fromParticipantId == selfId
                    EventPaymentKind.SETTLEMENT -> p.fromParticipantId == selfId || p.toParticipantId == selfId
                }
                val linked = p.linkedTransactionId?.let { txById[it] }
                if (involvesSelf) {
                    require(linked != null) { "活动流水（ID ${p.id}）涉及本人但缺少关联流水" }
                    require(linked.rootType == RootType.EXCLUDED.name) {
                        "活动流水（ID ${p.id}）的关联流水必须归为不计收支"
                    }
                    require(linked.amountCents == p.amountCents) {
                        "活动流水（ID ${p.id}）与关联流水金额不一致"
                    }
                    require(linked.eventId == e.id && linked.eventPaymentId == p.id) {
                        "活动流水（ID ${p.id}）与关联流水引用不一致"
                    }
                } else {
                    require(p.linkedTransactionId == null) { "活动流水（ID ${p.id}）不涉及本人，不应关联账本流水" }
                }
            }
            itemIdsByEvent[e.id] = itemIds
        }
        val paymentById = HashMap<Long, BackupEventPaymentDto>()
        payload.events.forEach { e -> e.payments.forEach { paymentById[it.id] = it } }
        payload.transactions.forEach { dto ->
            val eventId = dto.eventId ?: return@forEach
            val event = eventById[eventId]
                ?: throw IllegalArgumentException("账单（ID ${dto.id}）关联的活动不存在：$eventId")
            if (dto.eventItemId != null) {
                require(dto.eventItemId in itemIdsByEvent.getValue(eventId)) {
                    "账单（ID ${dto.id}）关联的活动项目不存在：${dto.eventItemId}"
                }
            } else if (dto.eventPaymentId != null) {
                val payment = paymentById[dto.eventPaymentId]
                    ?: throw IllegalArgumentException("账单（ID ${dto.id}）关联的活动流水不存在：${dto.eventPaymentId}")
                require(payment.linkedTransactionId == dto.id) {
                    "账单（ID ${dto.id}）未被活动流水（ID ${payment.id}）回指"
                }
                require(event.id == eventId)
            }
        }

        val offsetSumByTarget = HashMap<Long, Long>()
        for (dto in payload.transactions) {
            val targetId = dto.offsetTargetId ?: continue
            val target = txById[targetId]
                ?: throw IllegalArgumentException("冲减记录（ID ${dto.id}）关联的原支出（ID $targetId）不存在")
            require(target.offsetTargetId == null && target.rootType == RootType.EXPENSE.name) {
                "冲减记录（ID ${dto.id}）只能关联普通支出（ID $targetId）"
            }
            // T01：回收站里的冲减不计入有效额度，但结构仍需指向有效普通支出。
            if (dto.deletedAtMillis != null) continue
            val previous = offsetSumByTarget[targetId] ?: 0L
            require(dto.amountCents <= target.amountCents - previous) { "原支出（ID $targetId）的冲减合计超过原金额" }
            offsetSumByTarget[targetId] = previous + dto.amountCents
        }

        payload.transactions.forEach { dto ->
            dto.attachments.forEach { att ->
                require(
                    att.fileName.isNotBlank() && att.fileName != "." && att.fileName != ".." &&
                        !att.fileName.contains('/') && !att.fileName.contains('\\')
                ) { "账单（ID ${dto.id}）的附件文件名无效：${att.fileName}" }
                require(att.base64.isNotBlank()) {
                    "账单（ID ${dto.id}）的附件缺少文件数据：${att.fileName}"
                }
                val decoded = runCatching { Base64.getDecoder().decode(att.base64) }.getOrNull()
                    ?: throw IllegalArgumentException("账单（ID ${dto.id}）的附件数据不是有效的 Base64")
                require(decoded.size <= MAX_ATTACHMENT_BYTES) { "账单（ID ${dto.id}）的附件超过大小上限" }
            }
        }

        payload.budgets.forEach { b ->
            require(b.amountCents >= 0L) { "备份文件存在负数预算" }
            if (b.yearMonth.isNotBlank()) {
                val validMonth = runCatching { java.time.YearMonth.parse(b.yearMonth) }.isSuccess
                require(validMonth) { "备份文件的预算月份格式无效：${b.yearMonth}" }
            }
        }
    }

    suspend fun importPayload(
        db: TuanJiDatabase,
        payload: TuanJiBackupPayload,
        attachmentsDir: File? = null
    ): BackupImportSummary {
        validate(payload)
        val hasAttachments = payload.transactions.any { it.attachments.isNotEmpty() }
        require(!hasAttachments || attachmentsDir != null) { "导入包含附件的备份时必须提供附件目录，不能静默丢弃附件" }
        val writtenFiles = ArrayList<File>()
        try {
        db.withTransaction {
            db.eventDao().deleteAllEvents()
            db.recurringDao().deleteAllOccurrences()
            db.recurringDao().deleteAllBills()
            db.templateDao().deleteAll()
            db.transactionDao().deleteAllTransactions()
            db.assetSnapshotDao().deleteAllPeriods()
            db.amortizationDao().deleteAll()
            db.budgetDao().deleteAll()

            if (payload.categories.isNotEmpty()) {
                db.categoryDao().deleteAll()
                db.categoryDao().insertAll(payload.categories.map {
                    CategoryEntity(
                        id = it.id,
                        rootType = runCatching { RootType.valueOf(it.rootType) }.getOrDefault(RootType.EXPENSE),
                        parentId = it.parentId,
                        name = it.name,
                        iconKey = it.iconKey,
                        colorHex = it.colorHex,
                        sortOrder = it.sortOrder,
                        isArchived = it.isArchived
                    )
                })
            }
            // 旧备份不含系统“待分类”分类：恢复后补齐固定 ID，避免待分类记录失去映射。
            PendingCategories.ensure(db)
            if (payload.ledgers.isNotEmpty()) {
                // Older backups may contain stale default flags. Use the same order as LedgerDao.
                val defaultId = payload.ledgers.filterNot { it.isArchived }
                    .minWith(compareByDescending<BackupLedgerDto> { it.isDefault }.thenBy { it.sortOrder }.thenBy { it.id }).id
                db.ledgerDao().deleteAll()
                db.ledgerDao().insertAll(payload.ledgers.map {
                    LedgerEntity(it.id, it.name, it.iconKey, it.colorHex, it.description, it.id == defaultId, it.sortOrder, it.isArchived)
                })
            }
            if (payload.completeCatalogs || payload.people.isNotEmpty()) {
                db.personDao().deleteAll()
                db.personDao().insertAll(payload.people.map {
                    PersonEntity(it.id, it.parentId, it.name, it.iconKey, it.colorHex, it.note, it.sortOrder, it.isArchived)
                })
            }
            if (payload.completeCatalogs || payload.platforms.isNotEmpty()) {
                db.platformDao().deleteAll()
                db.platformDao().insertAll(payload.platforms.map {
                    PlatformEntity(it.id, it.name, it.iconKey, it.colorHex, it.sortOrder, it.isArchived)
                })
            }
            if (payload.completeCatalogs || payload.accounts.isNotEmpty()) {
                db.paymentAccountDao().deleteAll()
                db.paymentAccountDao().insertAll(payload.accounts.map {
                    PaymentAccountEntity(
                        id = it.id,
                        name = it.name,
                        groupType = runCatching { AccountGroupType.valueOf(it.groupType) }.getOrDefault(AccountGroupType.E_WALLET),
                        institution = it.institution,
                        iconKey = it.iconKey,
                        colorHex = it.colorHex,
                        lastFour = it.lastFour,
                        isLiability = it.isLiability,
                        sortOrder = it.sortOrder,
                        isArchived = it.isArchived
                    )
                })
            }

            val validLedgerIds = db.ledgerDao().getAllLedgers().map { it.id }.toSet()
            val txIdsInBackup = payload.transactions.map { it.id }.toSet()

            payload.events.forEach { e ->
                db.eventDao().insertEvent(
                    EventEntity(
                        id = e.id,
                        title = e.title,
                        occurredAtMillis = e.occurredAtMillis,
                        note = e.note,
                        createdAtMillis = if (e.createdAtMillis > 0L) e.createdAtMillis else e.occurredAtMillis,
                        deletedAtMillis = e.deletedAtMillis,
                        sourceDraftId = e.sourceDraftId?.takeIf { it.isNotBlank() }
                    )
                )
                val ledgerRefs = e.ledgerIds.distinct().filter { it in validLedgerIds }
                    .map { EventLedgerCrossRef(e.id, it) }
                if (ledgerRefs.isNotEmpty()) db.eventDao().insertLedgerRefs(ledgerRefs)
                if (e.participants.isNotEmpty()) {
                    db.eventDao().insertParticipants(
                        e.participants.map {
                            EventParticipantEntity(
                                id = it.id,
                                eventId = e.id,
                                name = it.name,
                                personId = it.personId,
                                isSelf = it.isSelf,
                                sortOrder = it.sortOrder
                            )
                        }
                    )
                }
                if (e.items.isNotEmpty()) {
                    db.eventDao().insertItems(
                        e.items.map {
                            EventItemEntity(
                                id = it.id,
                                eventId = e.id,
                                categoryId = it.categoryId,
                                title = it.title,
                                totalCents = it.totalCents,
                                payerParticipantId = it.payerParticipantId,
                                note = it.note,
                                sortOrder = it.sortOrder,
                                rootType = runCatching { RootType.valueOf(it.rootType) }
                                    .getOrDefault(RootType.EXPENSE)
                            )
                        }
                    )
                }
                if (e.shares.isNotEmpty()) {
                    db.eventDao().insertShares(
                        e.shares.map {
                            EventItemShareEntity(
                                id = it.id,
                                eventId = e.id,
                                itemId = it.itemId,
                                participantId = it.participantId,
                                amountCents = it.amountCents
                            )
                        }
                    )
                }
                if (e.payments.isNotEmpty()) {
                    db.eventDao().insertPayments(
                        e.payments.map {
                            EventPaymentEntity(
                                id = it.id,
                                eventId = e.id,
                                kind = runCatching { EventPaymentKind.valueOf(it.kind) }.getOrDefault(EventPaymentKind.ADVANCE),
                                fromParticipantId = it.fromParticipantId,
                                toParticipantId = it.toParticipantId,
                                amountCents = it.amountCents,
                                paymentAccountId = it.paymentAccountId,
                                platformId = it.platformId,
                                occurredAtMillis = it.occurredAtMillis,
                                note = it.note,
                                linkedTransactionId = it.linkedTransactionId,
                                createdAtMillis = if (it.createdAtMillis > 0L) it.createdAtMillis else it.occurredAtMillis
                            )
                        }
                    )
                }
            }

            payload.transactions.forEach { dto ->
                val legacy = if (dto.captureScene == null && dto.orderRef == null) {
                    legacyCaptureFields(dto.sourceDraftId, dto.note)
                } else null
                val base = TransactionEntity(
                    id = dto.id,
                    rootType = runCatching { RootType.valueOf(dto.rootType) }.getOrDefault(RootType.EXPENSE),
                    amountCents = dto.amountCents,
                    categoryId = dto.categoryId,
                    occurredAtMillis = dto.occurredAtMillis,
                    merchant = dto.merchant,
                    platformId = dto.platformId,
                    paymentAccountId = dto.paymentAccountId,
                    personId = dto.personId,
                    note = if (legacy == null) dto.note else "",
                    mood = dto.mood,
                    amortizationItemId = dto.amortizationItemId,
                    createdByAi = dto.createdByAi,
                    createdAtMillis = if (dto.createdAtMillis > 0L) dto.createdAtMillis else dto.occurredAtMillis,
                    offsetTargetId = dto.offsetTargetId,
                    offsetKind = dto.offsetKind?.let { k -> runCatching { OffsetKind.valueOf(k) }.getOrNull() },
                    deletedAtMillis = dto.deletedAtMillis,
                    stableId = dto.stableId.ifBlank { java.util.UUID.randomUUID().toString() },
                    sourceDraftId = dto.sourceDraftId?.takeIf { it.isNotBlank() },
                    paymentTimeMillis = dto.paymentTimeMillis,
                    paymentMinuteOnly = dto.paymentMinuteOnly,
                    captureScene = dto.captureScene ?: legacy?.scene,
                    orderRef = dto.orderRef ?: legacy?.order,
                    transferAccountId = dto.transferAccountId,
                    eventId = dto.eventId,
                    eventItemId = dto.eventItemId,
                    eventPaymentId = dto.eventPaymentId
                )
                val txId = db.transactionDao().insertTransaction(
                    base.copy(dedupFingerprint = BillFingerprint.compute(base))
                )
                val refs = dto.ledgerIds.distinct().filter { it in validLedgerIds }.map {
                    TransactionLedgerCrossRef(txId, it)
                }
                if (refs.isNotEmpty()) db.transactionDao().insertLedgerRefs(refs)

                if (dto.attachments.isNotEmpty()) {
                    val dir = requireNotNull(attachmentsDir) { "缺少附件目录" }
                    dir.mkdirs()
                    val restored = dto.attachments.mapIndexedNotNull { index, att ->
                        // 校验阶段已拒绝缺失附件数据的备份，这里只解码已校验的 Base64。
                        val bytes = Base64.getDecoder().decode(att.base64)
                        // 唯一文件名避免覆盖旧文件；只取文件名部分阻止 ../ 路径穿越。
                        val safeName = File(att.fileName).name.ifBlank { "attachment_$index" }
                        val storedName = "restore_${txId}_${index}_${java.util.UUID.randomUUID().toString().take(8)}_$safeName"
                        val outFile = File(dir, storedName)
                        writtenFiles += outFile
                        AttachmentStorage.writeEncryptedAtomic(outFile, bytes)
                        TransactionAttachmentEntity(
                            transactionId = txId,
                            localPath = outFile.absolutePath,
                            caption = att.caption,
                            sortOrder = if (att.sortOrder != 0) att.sortOrder else index
                        )
                    }
                    if (restored.isNotEmpty()) db.transactionDao().insertAttachments(restored)
                }
            }

            payload.budgets.forEach { b ->
                val monthKey = b.yearMonth.ifBlank {
                    java.time.YearMonth.now(java.time.ZoneId.systemDefault()).toString()
                }
                db.budgetDao().upsert(
                    BudgetEntity(
                        yearMonth = monthKey,
                        categoryId = b.categoryId,
                        amountCents = b.amountCents,
                        updatedAtMillis = if (b.updatedAtMillis > 0L) b.updatedAtMillis else System.currentTimeMillis()
                    )
                )
            }

            payload.snapshotPeriods.forEach { sp ->
                val pid = db.assetSnapshotDao().insertPeriod(
                    AssetSnapshotPeriodEntity(
                        id = sp.id,
                        title = sp.title,
                        recordedAtMillis = sp.recordedAtMillis,
                        note = sp.note
                    )
                )
                db.assetSnapshotDao().insertEntries(sp.entries.map { e ->
                    AssetSnapshotEntryEntity(
                        periodId = pid,
                        accountId = e.accountId,
                        accountNameSnapshot = e.accountNameSnapshot,
                        groupTypeSnapshot = runCatching { AccountGroupType.valueOf(e.groupTypeSnapshot) }.getOrDefault(AccountGroupType.E_WALLET),
                        iconKeySnapshot = e.iconKeySnapshot,
                        colorHexSnapshot = e.colorHexSnapshot,
                        balanceCents = e.balanceCents,
                        isLiability = e.isLiability,
                        note = e.note
                    )
                })
            }

            payload.amortizationItems.forEach { a ->
                db.amortizationDao().insert(
                    AmortizationItemEntity(
                        id = a.id,
                        name = a.name,
                        itemType = runCatching { AmortizationItemType.valueOf(a.itemType) }.getOrDefault(AmortizationItemType.DURABLE_ASSET),
                        categoryLabel = a.categoryLabel,
                        iconKey = a.iconKey,
                        colorHex = a.colorHex,
                        purchasePriceCents = a.purchasePriceCents,
                        extraCostCents = a.extraCostCents,
                        resaleValueCents = a.resaleValueCents,
                        purchaseDateMillis = a.purchaseDateMillis,
                        endDateMillis = a.endDateMillis,
                        cycleDays = a.cycleDays,
                        billingCycleLabel = a.billingCycleLabel,
                        usageCount = a.usageCount,
                        autoRenew = a.autoRenew,
                        status = runCatching { AmortizationStatus.valueOf(a.status) }.getOrDefault(AmortizationStatus.ACTIVE),
                        note = a.note,
                        accountLabel = a.accountLabel
                    )
                )
            }

            payload.templates.forEach { t ->
                db.templateDao().insert(
                    TemplateEntity(
                        id = t.id,
                        name = t.name,
                        rootType = runCatching { RootType.valueOf(t.rootType) }.getOrDefault(RootType.EXPENSE),
                        amountCents = t.amountCents,
                        categoryId = t.categoryId,
                        merchant = t.merchant,
                        platformId = t.platformId,
                        paymentAccountId = t.paymentAccountId,
                        personId = t.personId,
                        note = t.note,
                        ledgerId = t.ledgerId,
                        useCount = t.useCount,
                        createdAtMillis = if (t.createdAtMillis > 0L) t.createdAtMillis else System.currentTimeMillis(),
                        lastUsedAtMillis = t.lastUsedAtMillis
                    )
                )
            }

            payload.recurringBills.forEach { b ->
                db.recurringDao().insertBill(
                    RecurringBillEntity(
                        id = b.id,
                        title = b.title,
                        rootType = runCatching { RootType.valueOf(b.rootType) }.getOrDefault(RootType.EXPENSE),
                        amountCents = b.amountCents,
                        categoryId = b.categoryId,
                        merchant = b.merchant,
                        platformId = b.platformId,
                        paymentAccountId = b.paymentAccountId,
                        personId = b.personId,
                        note = b.note,
                        ledgerId = b.ledgerId,
                        cycle = runCatching { RecurringCycle.valueOf(b.cycle) }.getOrDefault(RecurringCycle.MONTHLY),
                        intervalCount = b.intervalCount,
                        startAtMillis = b.startAtMillis,
                        enabled = b.enabled,
                        cancelledAtMillis = b.cancelledAtMillis,
                        createdAtMillis = if (b.createdAtMillis > 0L) b.createdAtMillis else b.startAtMillis,
                        updatedAtMillis = if (b.updatedAtMillis > 0L) b.updatedAtMillis else b.startAtMillis,
                        lastGeneratedPeriodKey = b.lastGeneratedPeriodKey,
                        sourceAmortizationItemId = b.sourceAmortizationItemId,
                        variableAmount = b.variableAmount,
                        accountLabel = b.accountLabel
                    )
                )
            }

            payload.recurringOccurrences.forEach { o ->
                db.recurringDao().insertOccurrence(
                    RecurringOccurrenceEntity(
                        id = o.id,
                        ruleId = o.ruleId,
                        periodKey = o.periodKey,
                        dueAtMillis = o.dueAtMillis,
                        title = o.title,
                        rootType = runCatching { RootType.valueOf(o.rootType) }.getOrDefault(RootType.EXPENSE),
                        amountCents = o.amountCents,
                        categoryId = o.categoryId,
                        status = runCatching { RecurringOccurrenceStatus.valueOf(o.status) }.getOrDefault(RecurringOccurrenceStatus.PENDING),
                        transactionId = o.transactionId?.takeIf { it in txIdsInBackup },
                        createdAtMillis = if (o.createdAtMillis > 0L) o.createdAtMillis else o.dueAtMillis,
                        resolvedAtMillis = o.resolvedAtMillis
                    )
                )
            }

        }
        } catch (err: Throwable) {
            // 事务回滚时清理本次已写出的新附件，避免私有目录留下孤儿文件。
            writtenFiles.forEach { file -> runCatching { file.delete() } }
            throw err
        }
        return BackupImportSummary(
            transactionCount = payload.transactions.size,
            snapshotCount = payload.snapshotPeriods.size,
            amortizationCount = payload.amortizationItems.size,
            templateCount = payload.templates.size,
            recurringBillCount = payload.recurringBills.size,
            eventCount = payload.events.size
        )
    }

    suspend fun exportBillsCsv(db: TuanJiDatabase): String = db.withTransaction {
        val catMap = db.categoryDao().getAllCategories().associateBy { it.id }
        val accMap = db.paymentAccountDao().getAllAccounts().associateBy { it.id }
        val platMap = db.platformDao().getAllPlatforms().associateBy { it.id }
        val personMap = db.personDao().getAllPeople().associateBy { it.id }
        val txs = db.transactionDao().getAllWithDetails()

        val sb = StringBuilder()
        // UTF-8 BOM for Excel on Windows
        sb.append('\uFEFF')
        sb.appendLine(BillsCsvCodec.HEADER)
        txs.forEach { twd ->
            val tx = twd.transaction
            val cat = catMap[tx.categoryId]
            val parentCat = cat?.parentId?.let { catMap[it] }
            val l1Name = parentCat?.name ?: cat?.name ?: "待分类"
            val l2Name = if (parentCat != null) cat.name else ""
            val accountName = tx.paymentAccountId?.let { accMap[it]?.name }.orEmpty()
            val platName = tx.platformId?.let { platMap[it]?.name }.orEmpty()
            val personName = tx.personId?.let { personMap[it]?.name }.orEmpty()
            val ledgerNames = twd.ledgers.joinToString("/") { it.name }
            sb.appendLine(
                BillsCsvCodec.encodeRow(
                    occurredAtMillis = tx.occurredAtMillis,
                    typeLabel = tx.offsetKind?.label ?: tx.rootType.label,
                    l1Name = l1Name,
                    l2Name = l2Name,
                    amountPlainYuan = FormatUtils.formatPlainYuan(tx.amountCents),
                    accountName = accountName,
                    platformName = platName,
                    merchant = tx.merchant,
                    personName = personName,
                    ledgerNames = ledgerNames,
                    note = tx.note,
                    recordId = tx.id,
                    offsetTargetId = tx.offsetTargetId
                )
            )
        }
        sb.toString()
    }
}

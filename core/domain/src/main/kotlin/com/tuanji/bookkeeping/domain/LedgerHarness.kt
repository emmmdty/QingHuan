package com.tuanji.bookkeeping.domain

import java.security.MessageDigest

/**
 * AI 整本账本助手（Harness）的纯领域契约。
 *
 * 该层只定义显式授权凭证、强类型命令、行/集合摘要算法与结构化回执，
 * 不引入 Android、Room 或具体模型服务。App 层负责映射到底层查询、事务写入与审计表。
 */
enum class LedgerToolName {
    QUERY_LEDGER,
    GET_TRANSACTION,
    CREATE_TRANSACTION,
    UPDATE_TRANSACTION,
    BULK_EDIT,
    DELETE_TO_TRASH,
    RESTORE_TRANSACTION,
    UNDO_OPERATION,
    IMPORT_CSV,
    RECONCILE,
    MANAGE_MEMORY,
    CREATE_CHECKPOINT,
    ROLLBACK_CHECKPOINT,
    PURGE_TRASH,
    MANAGE_CATALOG,
    MANAGE_ASSET,
    MANAGE_RECURRING,
    MANAGE_TEMPLATE,
    MANAGE_EVENT,
    RUN_SELF_CHECK
}

enum class CatalogToolAction {
    LIST,
    CREATE,
    RENAME,
    ARCHIVE,
    UPDATE,
    MERGE
}

enum class CatalogToolKind {
    CATEGORY,
    LEDGER,
    ACCOUNT,
    PLATFORM,
    PERSON
}

enum class AssetToolAction {
    LIST_SNAPSHOTS,
    CREATE_SNAPSHOT,
    LIST_ITEMS,
    CREATE_ITEM,
    UPDATE_ITEM,
    INCREMENT_USE,
    DELETE_ITEM
}

enum class RecurringToolAction {
    LIST,
    CREATE,
    CONFIRM_DUE,
    SKIP_DUE,
    CANCEL
}

enum class TemplateToolAction {
    LIST,
    CREATE,
    APPLY,
    DELETE
}

enum class EventToolAction {
    LIST,
    CREATE,
    SETTLE,
    DELETE
}

enum class LedgerOperationRisk {
    READ_ONLY,
    REVERSIBLE,
    DESTRUCTIVE
}

enum class LedgerToolStatus {
    SUCCEEDED,
    REQUIRES_CONFIRMATION,
    REJECTED,
    FAILED
}

enum class LedgerRootKind {
    EXPENSE,
    INCOME,
    EXCLUDED
}

enum class LedgerTimePrecision {
    DATE_ONLY,
    MINUTE,
    SECOND
}

enum class LedgerQueryMode {
    AUTO,
    AGGREGATE_ONLY,
    CANDIDATE_ROWS,
    SNAPSHOT_SUMMARY
}

enum class UndoConflictPolicy {
    /** 默认策略：只要任意一行已被后续修改或删除，整批中止并标出冲突行。 */
    ABORT_ON_CONFLICT,

    /** 用户二次确认后的部分撤销：跳过冲突行保留用户新值，仅恢复未改动行。 */
    SKIP_CONFLICTS
}

/**
 * 由 App 持久化授权状态显式签发的本地整本操作凭证。
 * 契约层不提供默认放行值，避免调用方绕过真实授权直接构造会话。
 */
data class LedgerAuthorizationGrant(
    val grantId: String,
    val grantedAtMillis: Long
) {
    init {
        require(grantId.isNotBlank()) { "grantId must not be blank" }
        require(grantedAtMillis > 0L) { "grantedAtMillis must be positive" }
    }
}

/** 持有显式本地整本操作凭证的助手会话。与在线模型外发配置彼此独立。 */
data class LedgerHarnessSession(
    val sessionId: String,
    val authorization: LedgerAuthorizationGrant,
    val userId: String = "local-user"
) {
    init {
        require(sessionId.isNotBlank()) { "sessionId must not be blank" }
        require(userId.isNotBlank()) { "userId must not be blank" }
    }
}

/** 三态字段补丁：区分「未修改」「显式清空」与「设为指定值」。 */
sealed interface FieldUpdate<out T> {
    data object Unchanged : FieldUpdate<Nothing>
    data object Clear : FieldUpdate<Nothing>
    data class Set<T>(val value: T) : FieldUpdate<T>
}

/** 精确单行目标，携带行摘要用于乐观锁校验。 */
data class RowTarget(
    val stableId: String,
    val expectedRowDigest: String
) {
    init {
        require(stableId.isNotBlank()) { "stableId must not be blank" }
        require(expectedRowDigest.isNotBlank()) { "expectedRowDigest must not be blank" }
    }
}

/** 大范围查询产出的结果集快照引用，用于本地事务一次批量执行而无需搬运全部明细。 */
data class QuerySnapshotRef(
    val snapshotId: String,
    val expectedCount: Int,
    val setDigest: String
) {
    init {
        require(snapshotId.isNotBlank()) { "snapshotId must not be blank" }
        require(expectedCount > 0) { "expectedCount must be positive" }
        require(setDigest.isNotBlank()) { "setDigest must not be blank" }
    }
}

/** 批量操作的目标定位：小范围走精确行列表，大范围走结果集快照引用。 */
sealed interface BulkTarget {
    data class ExactRows(val targets: List<RowTarget>) : BulkTarget {
        init {
            require(targets.isNotEmpty()) { "targets must not be empty" }
            require(targets.map { it.stableId }.distinct().size == targets.size) {
                "targets must not contain duplicate stableIds"
            }
        }
    }

    data class Snapshot(val ref: QuerySnapshotRef) : BulkTarget
}

/** 结构化只读查询筛选条件。 */
data class LedgerQueryFilter(
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val rootKind: LedgerRootKind? = null,
    val categoryIds: Set<Long>? = null,
    val excludeCategories: Boolean = false,
    val merchantKeyword: String? = null,
    val exactMerchant: Boolean = false,
    val ledgerId: Long? = null,
    val paymentAccountId: Long? = null,
    val platformId: Long? = null,
    val personId: Long? = null,
    val minOriginalCents: Long? = null,
    val maxOriginalCents: Long? = null,
    val includeOffsets: Boolean = true,
    val includeEventChildren: Boolean = false
) {
    init {
        if (startMillis != null && endMillis != null) {
            require(startMillis <= endMillis) { "startMillis must be <= endMillis" }
        }
        if (minOriginalCents != null) {
            require(minOriginalCents >= 0L) { "minOriginalCents must be >= 0" }
        }
        if (maxOriginalCents != null) {
            require(maxOriginalCents >= 0L) { "maxOriginalCents must be >= 0" }
        }
        if (minOriginalCents != null && maxOriginalCents != null) {
            require(minOriginalCents <= maxOriginalCents) { "minOriginalCents must be <= maxOriginalCents" }
        }
    }
}

/** 强类型新建普通流水载荷（金额按分）。 */
data class TransactionCreatePayload(
    val rootKind: LedgerRootKind,
    val amountCents: Long,
    val occurredAtMillis: Long,
    val timePrecision: LedgerTimePrecision = LedgerTimePrecision.DATE_ONLY,
    val categoryId: Long? = null,
    val merchant: String = "",
    val note: String = "",
    val ledgerIds: List<Long> = emptyList(),
    val paymentAccountId: Long? = null,
    val transferAccountId: Long? = null,
    val platformId: Long? = null,
    val personId: Long? = null,
    val offsetTargetStableId: String? = null,
    /** 冲减类型：REFUND（退款，默认）或 REIMBURSEMENT（报销）；仅关联原支出时有效。 */
    val offsetKind: String? = null
) {
    init {
        require(amountCents > 0L) { "amountCents must be positive" }
        if (offsetTargetStableId != null) {
            require(rootKind == LedgerRootKind.EXPENSE) { "offset must use EXPENSE rootKind" }
            require(offsetKind == null || offsetKind in setOf("REFUND", "REIMBURSEMENT")) {
                "offsetKind must be REFUND or REIMBURSEMENT"
            }
        } else {
            require(offsetKind == null) { "offsetKind requires offsetTargetStableId" }
        }
        if (transferAccountId != null) {
            require(rootKind == LedgerRootKind.EXCLUDED) { "transfer must use EXCLUDED rootKind" }
            require(offsetTargetStableId == null) { "transfer cannot also be an offset" }
            require(paymentAccountId != null && paymentAccountId != transferAccountId) {
                "transfer requires distinct source and destination accounts"
            }
        }
    }
}

/**
 * 强类型流水修改补丁。
 * 必填核心字段（分类、金额、发生时间）禁止 Clear，且至少包含一项变更。
 */
data class TransactionPatch(
    val categoryId: FieldUpdate<Long> = FieldUpdate.Unchanged,
    val amountCents: FieldUpdate<Long> = FieldUpdate.Unchanged,
    val occurredAtMillis: FieldUpdate<Long> = FieldUpdate.Unchanged,
    val timePrecision: FieldUpdate<LedgerTimePrecision> = FieldUpdate.Unchanged,
    val merchant: FieldUpdate<String> = FieldUpdate.Unchanged,
    val note: FieldUpdate<String> = FieldUpdate.Unchanged,
    val ledgerIds: FieldUpdate<List<Long>> = FieldUpdate.Unchanged,
    val paymentAccountId: FieldUpdate<Long> = FieldUpdate.Unchanged,
    val platformId: FieldUpdate<Long> = FieldUpdate.Unchanged,
    val personId: FieldUpdate<Long> = FieldUpdate.Unchanged
) {
    init {
        require(categoryId !is FieldUpdate.Clear) { "categoryId cannot be cleared" }
        require(amountCents !is FieldUpdate.Clear) { "amountCents cannot be cleared" }
        require(occurredAtMillis !is FieldUpdate.Clear) { "occurredAtMillis cannot be cleared" }
        require(timePrecision !is FieldUpdate.Clear) { "timePrecision cannot be cleared" }
        if (amountCents is FieldUpdate.Set) {
            require(amountCents.value > 0L) { "amountCents must be positive" }
        }
        val fields = listOf<FieldUpdate<*>>(
            categoryId,
            amountCents,
            occurredAtMillis,
            timePrecision,
            merchant,
            note,
            ledgerIds,
            paymentAccountId,
            platformId,
            personId
        )
        require(fields.any { it !is FieldUpdate.Unchanged }) {
            "patch must modify at least one field"
        }
    }
}

sealed interface LedgerToolCommand {
    val tool: LedgerToolName
    val operationId: String
    val risk: LedgerOperationRisk
}

data class QueryLedgerCommand(
    override val operationId: String,
    val filter: LedgerQueryFilter,
    val mode: LedgerQueryMode = LedgerQueryMode.AUTO,
    val expectedCount: Int? = null,
    val sampleLimit: Int = 5
) : LedgerToolCommand {
    override val tool = LedgerToolName.QUERY_LEDGER
    override val risk = LedgerOperationRisk.READ_ONLY

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(expectedCount == null || expectedCount >= 0) { "expectedCount must be >= 0" }
        require(sampleLimit in 1..20) { "sampleLimit must be in 1..20" }
    }
}

data class GetTransactionCommand(
    override val operationId: String,
    val stableId: String
) : LedgerToolCommand {
    override val tool = LedgerToolName.GET_TRANSACTION
    override val risk = LedgerOperationRisk.READ_ONLY

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(stableId.isNotBlank()) { "stableId must not be blank" }
    }
}

data class CreateTransactionCommand(
    override val operationId: String,
    val draftId: String,
    val payload: TransactionCreatePayload
) : LedgerToolCommand {
    override val tool = LedgerToolName.CREATE_TRANSACTION
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(draftId.isNotBlank()) { "draftId must not be blank" }
    }
}

data class UpdateTransactionCommand(
    override val operationId: String,
    val target: RowTarget,
    val patch: TransactionPatch
) : LedgerToolCommand {
    override val tool = LedgerToolName.UPDATE_TRANSACTION
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
    }
}

data class BulkEditCommand(
    override val operationId: String,
    val target: BulkTarget,
    val patch: TransactionPatch
) : LedgerToolCommand {
    override val tool = LedgerToolName.BULK_EDIT
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
    }
}

data class DeleteToTrashCommand(
    override val operationId: String,
    val targets: List<RowTarget>
) : LedgerToolCommand {
    override val tool = LedgerToolName.DELETE_TO_TRASH
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(targets.isNotEmpty()) { "targets must not be empty" }
        require(targets.map { it.stableId }.distinct().size == targets.size) {
            "targets must not contain duplicate stableIds"
        }
    }
}

data class RestoreTransactionCommand(
    override val operationId: String,
    val stableIds: List<String>
) : LedgerToolCommand {
    override val tool = LedgerToolName.RESTORE_TRANSACTION
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(stableIds.isNotEmpty()) { "stableIds must not be empty" }
        require(stableIds.all { it.isNotBlank() }) { "stableIds must not contain blank entries" }
        require(stableIds.distinct().size == stableIds.size) {
            "stableIds must not contain duplicates"
        }
    }
}

data class UndoOperationCommand(
    override val operationId: String,
    val undoToken: String,
    val conflictPolicy: UndoConflictPolicy = UndoConflictPolicy.ABORT_ON_CONFLICT
) : LedgerToolCommand {
    override val tool = LedgerToolName.UNDO_OPERATION
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(undoToken.isNotBlank()) { "undoToken must not be blank" }
    }
}

data class ImportCsvCommand(
    override val operationId: String,
    val sourceName: String,
    val contentDigest: String
) : LedgerToolCommand {
    override val tool = LedgerToolName.IMPORT_CSV
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(sourceName.isNotBlank()) { "sourceName must not be blank" }
        require(contentDigest.isNotBlank()) { "contentDigest must not be blank" }
    }
}

data class ReconcileCommand(
    override val operationId: String,
    val sourceStableIds: List<String>
) : LedgerToolCommand {
    override val tool = LedgerToolName.RECONCILE
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(sourceStableIds.isNotEmpty()) { "sourceStableIds must not be empty" }
        require(sourceStableIds.all { it.isNotBlank() }) { "sourceStableIds must not contain blank entries" }
    }
}

data class ManageMemoryCommand(
    override val operationId: String,
    val instruction: String
) : LedgerToolCommand {
    override val tool = LedgerToolName.MANAGE_MEMORY
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(instruction.isNotBlank()) { "instruction must not be blank" }
    }
}

data class CreateCheckpointCommand(
    override val operationId: String,
    val label: String
) : LedgerToolCommand {
    override val tool = LedgerToolName.CREATE_CHECKPOINT
    override val risk = LedgerOperationRisk.REVERSIBLE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(label.isNotBlank()) { "label must not be blank" }
    }
}

/** 回滚到历史检查点会覆盖该点之后的全部变更，属于破坏性操作，必须经过原生二次确认。 */
data class RollbackCheckpointCommand(
    override val operationId: String,
    val checkpointId: String,
    val confirmationId: String? = null
) : LedgerToolCommand {
    override val tool = LedgerToolName.ROLLBACK_CHECKPOINT
    override val risk = LedgerOperationRisk.DESTRUCTIVE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(checkpointId.isNotBlank()) { "checkpointId must not be blank" }
        require(confirmationId == null || confirmationId.isNotBlank()) {
            "confirmationId must not be blank when provided"
        }
    }
}

/** 彻底删除回收站记录或清空回收站，不可逆，必须经过原生二次确认。 */
data class PurgeTrashCommand(
    override val operationId: String,
    val stableIds: List<String> = emptyList(),
    val purgeAll: Boolean = false,
    val confirmationId: String? = null
) : LedgerToolCommand {
    override val tool = LedgerToolName.PURGE_TRASH
    override val risk = LedgerOperationRisk.DESTRUCTIVE

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(purgeAll || stableIds.isNotEmpty()) {
            "purge requires purgeAll=true or non-empty stableIds"
        }
        require(stableIds.all { it.isNotBlank() }) { "stableIds must not contain blank entries" }
        require(confirmationId == null || confirmationId.isNotBlank()) {
            "confirmationId must not be blank when provided"
        }
    }
}

/** 分类、账本、支付账户、消费平台与关联人目录管理。 */
data class ManageCatalogCommand(
    override val operationId: String,
    val action: CatalogToolAction,
    val kind: CatalogToolKind,
    val name: String = "",
    val newName: String = "",
    val rootKind: LedgerRootKind? = null,
    val parentName: String = "",
    /** 账户属性编辑使用，保持为字符串以免领域模块依赖 App 层枚举。 */
    val accountGroup: String = "",
    val institution: String = "",
    val lastFour: String = "",
    val liability: Boolean? = null,
    /** 合并账户时可传稳定的本地账户 ID，优先于名称解析。 */
    val accountIds: List<Long> = emptyList(),
    val targetAccountId: Long? = null,
    val accountNames: List<String> = emptyList(),
    val targetName: String = "",
    val confirmationId: String? = null
) : LedgerToolCommand {
    override val tool = LedgerToolName.MANAGE_CATALOG
    override val risk = when (action) {
        CatalogToolAction.LIST -> LedgerOperationRisk.READ_ONLY
        CatalogToolAction.MERGE -> LedgerOperationRisk.DESTRUCTIVE
        else -> LedgerOperationRisk.REVERSIBLE
    }

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(confirmationId == null || confirmationId.isNotBlank()) {
            "confirmationId must not be blank when provided"
        }
    }
}

/** 资产盘点快照与订阅/耐用物折旧摊销管理；删除物品/订阅属于破坏性操作，必须二次确认。 */
data class ManageAssetCommand(
    override val operationId: String,
    val action: AssetToolAction,
    val itemType: String = "SUBSCRIPTION",
    val name: String = "",
    val amountCents: Long? = null,
    val cycleDays: Int? = null,
    val startDateIso: String? = null,
    val categoryLabel: String = "",
    val accountLabel: String = "",
    val autoRenew: Boolean? = null,
    val status: String? = null,
    val note: String = "",
    val snapshotEntries: Map<String, Long> = emptyMap(),
    val confirmationId: String? = null
) : LedgerToolCommand {
    override val tool = LedgerToolName.MANAGE_ASSET
    override val risk = when (action) {
        AssetToolAction.LIST_SNAPSHOTS,
        AssetToolAction.LIST_ITEMS -> LedgerOperationRisk.READ_ONLY
        AssetToolAction.DELETE_ITEM -> LedgerOperationRisk.DESTRUCTIVE
        AssetToolAction.CREATE_SNAPSHOT,
        AssetToolAction.CREATE_ITEM,
        AssetToolAction.UPDATE_ITEM,
        AssetToolAction.INCREMENT_USE -> LedgerOperationRisk.REVERSIBLE
    }

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(confirmationId == null || confirmationId.isNotBlank()) {
            "confirmationId must not be blank when provided"
        }
    }
}

/** 周期账单规则与待确认预期管理；取消周期规则属于破坏性操作，必须二次确认。 */
data class ManageRecurringCommand(
    override val operationId: String,
    val action: RecurringToolAction,
    val name: String = "",
    val amountCents: Long? = null,
    val frequency: String = "MONTHLY",
    val intervalDays: Int? = null,
    val variableAmount: Boolean = false,
    val categoryName: String = "",
    val accountLabel: String = "",
    val note: String = "",
    val confirmationId: String? = null
) : LedgerToolCommand {
    override val tool = LedgerToolName.MANAGE_RECURRING
    override val risk = when (action) {
        RecurringToolAction.LIST -> LedgerOperationRisk.READ_ONLY
        RecurringToolAction.CANCEL -> LedgerOperationRisk.DESTRUCTIVE
        RecurringToolAction.CREATE,
        RecurringToolAction.CONFIRM_DUE,
        RecurringToolAction.SKIP_DUE -> LedgerOperationRisk.REVERSIBLE
    }

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(confirmationId == null || confirmationId.isNotBlank()) {
            "confirmationId must not be blank when provided"
        }
    }
}

/** 常用记账模板管理；删除模板属于破坏性操作，必须二次确认。 */
data class ManageTemplateCommand(
    override val operationId: String,
    val action: TemplateToolAction,
    val name: String = "",
    val amountCents: Long? = null,
    val rootKind: LedgerRootKind = LedgerRootKind.EXPENSE,
    val categoryName: String = "",
    val merchant: String = "",
    val accountName: String = "",
    val note: String = "",
    val confirmationId: String? = null
) : LedgerToolCommand {
    override val tool = LedgerToolName.MANAGE_TEMPLATE
    override val risk = when (action) {
        TemplateToolAction.LIST -> LedgerOperationRisk.READ_ONLY
        TemplateToolAction.DELETE -> LedgerOperationRisk.DESTRUCTIVE
        TemplateToolAction.CREATE,
        TemplateToolAction.APPLY -> LedgerOperationRisk.REVERSIBLE
    }

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(confirmationId == null || confirmationId.isNotBlank()) {
            "confirmationId must not be blank when provided"
        }
    }
}

/** 活动账单元（AA 分摊/往来结算）管理；删除且放弃未结清往来（或存在未结清往来时）属于破坏性操作。 */
data class ManageEventCommand(
    override val operationId: String,
    val action: EventToolAction,
    val title: String = "",
    val amountCents: Long? = null,
    val participants: List<String> = emptyList(),
    val payerName: String = "我",
    val categoryName: String = "",
    val occurredDateIso: String? = null,
    val settleAmountCents: Long? = null,
    val counterpartName: String = "",
    val waiveUnsettled: Boolean = false,
    val confirmationId: String? = null
) : LedgerToolCommand {
    override val tool = LedgerToolName.MANAGE_EVENT
    override val risk = when {
        action == EventToolAction.LIST -> LedgerOperationRisk.READ_ONLY
        action == EventToolAction.DELETE && waiveUnsettled -> LedgerOperationRisk.DESTRUCTIVE
        else -> LedgerOperationRisk.REVERSIBLE
    }

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        require(confirmationId == null || confirmationId.isNotBlank()) {
            "confirmationId must not be blank when provided"
        }
    }
}

/** 只读账本结构自检。 */
data class RunSelfCheckCommand(
    override val operationId: String
) : LedgerToolCommand {
    override val tool = LedgerToolName.RUN_SELF_CHECK
    override val risk = LedgerOperationRisk.READ_ONLY

    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
    }
}

/** 只读查询返回的结构化单笔摘要行。 */
data class LedgerQueryRow(
    val stableId: String,
    val rowDigest: String,
    val rootKind: LedgerRootKind,
    val amountCents: Long,
    val occurredAtMillis: Long,
    val timePrecision: LedgerTimePrecision,
    val categoryId: Long,
    val categoryName: String,
    val merchant: String,
    val note: String,
    val isOffset: Boolean = false,
    val isEventChild: Boolean = false,
    val linkedOffsetCount: Int = 0
) {
    init {
        require(stableId.isNotBlank()) { "stableId must not be blank" }
        require(rowDigest.isNotBlank()) { "rowDigest must not be blank" }
        require(linkedOffsetCount >= 0) { "linkedOffsetCount must be >= 0" }
    }
}

/** 聚合统计的维度分桶。 */
data class LedgerAggregateBucket(
    val key: String,
    val label: String,
    val count: Int,
    val netAmountCents: Long
) {
    init {
        require(key.isNotBlank()) { "key must not be blank" }
        require(count >= 0) { "count must be >= 0" }
    }
}

/**
 * 查询结果三形态：
 * - [Aggregate]：查账/统计，只返本机算出的聚合数字与维度分布；
 * - [Candidates]：小范围语义核对，返候选行及 rowDigest；
 * - [SnapshotSummary]：大范围整理，返统计汇总、少量样本与快照引用，避免向模型搬运成批明细。
 */
sealed interface LedgerQueryPayload {
    val scopeLabel: String

    data class Aggregate(
        override val scopeLabel: String,
        val matchedOriginalCount: Int,
        val matchedOffsetCount: Int,
        val netAmountCents: Long,
        val buckets: List<LedgerAggregateBucket> = emptyList()
    ) : LedgerQueryPayload {
        init {
            require(matchedOriginalCount >= 0) { "matchedOriginalCount must be >= 0" }
            require(matchedOffsetCount >= 0) { "matchedOffsetCount must be >= 0" }
        }
    }

    data class Candidates(
        override val scopeLabel: String,
        val totalMatchedCount: Int,
        val rows: List<LedgerQueryRow>,
        val ambiguousReason: String? = null
    ) : LedgerQueryPayload {
        init {
            require(totalMatchedCount >= rows.size) { "totalMatchedCount must be >= rows.size" }
        }
    }

    data class SnapshotSummary(
        override val scopeLabel: String,
        val snapshot: QuerySnapshotRef,
        val netAmountCents: Long,
        val sampleRows: List<LedgerQueryRow>,
        val buckets: List<LedgerAggregateBucket> = emptyList()
    ) : LedgerQueryPayload {
        init {
            require(sampleRows.size <= snapshot.expectedCount) {
                "sampleRows cannot exceed snapshot.expectedCount"
            }
        }
    }
}

data class LedgerChange(
    val entityType: String,
    val entityId: String,
    val beforeDigest: String?,
    val afterDigest: String?,
    val summary: String = ""
)

data class LedgerConflict(
    val entityType: String,
    val entityId: String,
    val expectedDigest: String,
    val actualDigest: String?,
    val reason: String
)

data class ConfirmationChallenge(
    val confirmationId: String,
    val title: String,
    val summary: String,
    val affectedCount: Int,
    val irreversible: Boolean
) {
    init {
        require(confirmationId.isNotBlank()) { "confirmationId must not be blank" }
        require(title.isNotBlank()) { "title must not be blank" }
        require(affectedCount >= 0) { "affectedCount must be >= 0" }
    }
}

data class LedgerToolResult(
    val operationId: String,
    val tool: LedgerToolName,
    val status: LedgerToolStatus,
    val idempotentReplay: Boolean = false,
    val queryPayload: LedgerQueryPayload? = null,
    val changes: List<LedgerChange> = emptyList(),
    val conflicts: List<LedgerConflict> = emptyList(),
    val skippedConflictIds: List<String> = emptyList(),
    val canPartiallyUndo: Boolean = false,
    val confirmation: ConfirmationChallenge? = null,
    val checkpointId: String? = null,
    val undoToken: String? = null,
    val errorCode: String? = null,
    val message: String? = null,
    val dataSummary: String? = null
) {
    init {
        require(operationId.isNotBlank()) { "operationId must not be blank" }
        if (status == LedgerToolStatus.REQUIRES_CONFIRMATION) {
            require(confirmation != null) { "REQUIRES_CONFIRMATION must carry a confirmation challenge" }
            require(changes.isEmpty()) { "REQUIRES_CONFIRMATION must not report applied changes" }
            require(undoToken == null) { "REQUIRES_CONFIRMATION must not issue an undoToken" }
        }
        if (status == LedgerToolStatus.REJECTED || status == LedgerToolStatus.FAILED) {
            require(changes.isEmpty()) { "failed or rejected operation must not report applied changes" }
            require(undoToken == null) { "failed or rejected operation must not issue an undoToken" }
        }
        if (idempotentReplay) {
            require(status == LedgerToolStatus.SUCCEEDED) {
                "idempotentReplay is only valid for SUCCEEDED results"
            }
        }
        if (canPartiallyUndo) {
            require(status == LedgerToolStatus.REJECTED && conflicts.isNotEmpty()) {
                "canPartiallyUndo requires REJECTED status with non-empty conflicts"
            }
        }
    }
}

/** 用于计算乐观锁行摘要的规范化行状态，覆盖行核心字段、关联账本与有效冲减摘要。 */
data class LedgerRowDigestInput(
    val stableId: String,
    val rootKind: LedgerRootKind,
    val amountCents: Long,
    val categoryId: Long,
    val occurredAtMillis: Long,
    val merchant: String,
    val note: String,
    val ledgerIds: List<Long>,
    val paymentAccountId: Long?,
    val transferAccountId: Long?,
    val platformId: Long?,
    val personId: Long?,
    val deletedAtMillis: Long?,
    val eventId: Long?,
    val offsetTargetStableId: String?,
    val offsetKind: String?,
    val linkedOffsetDigests: List<String> = emptyList()
)

object LedgerDigests {
    private const val HEX = "0123456789abcdef"

    fun rowDigest(input: LedgerRowDigestInput): String {
        val canonical = buildString {
            appendField("v1")
            appendField(input.stableId)
            appendField(input.rootKind.name)
            appendField(input.amountCents.toString())
            appendField(input.categoryId.toString())
            appendField(input.occurredAtMillis.toString())
            appendField(input.merchant)
            appendField(input.note)
            appendField(input.ledgerIds.distinct().sorted().joinToString(","))
            appendField(input.paymentAccountId?.toString().orEmpty())
            appendField(input.transferAccountId?.toString().orEmpty())
            appendField(input.platformId?.toString().orEmpty())
            appendField(input.personId?.toString().orEmpty())
            appendField(input.deletedAtMillis?.toString().orEmpty())
            appendField(input.eventId?.toString().orEmpty())
            appendField(input.offsetTargetStableId.orEmpty())
            appendField(input.offsetKind.orEmpty())
            appendField(input.linkedOffsetDigests.sorted().joinToString(","))
        }
        return sha256Hex(canonical)
    }

    fun setDigest(targets: List<RowTarget>): String {
        require(targets.isNotEmpty()) { "targets must not be empty" }
        val canonical = buildString {
            appendField("set-v1")
            targets.sortedBy { it.stableId }.forEach { target ->
                appendField(target.stableId)
                appendField(target.expectedRowDigest)
            }
        }
        return sha256Hex(canonical)
    }

    private fun StringBuilder.appendField(value: String) {
        append(value.length).append(':').append(value).append('|')
    }

    private fun sha256Hex(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }
}

/**
 * AI 唯一的账本操作入口。实现必须把命令映射到本机只读查询、单事务写入与审计恢复逻辑，并返回完整回执。
 */
interface LedgerHarness {
    suspend fun execute(
        session: LedgerHarnessSession,
        command: LedgerToolCommand
    ): LedgerToolResult
}

fun LedgerToolCommand.requiresDestructiveConfirmation(): Boolean =
    risk == LedgerOperationRisk.DESTRUCTIVE

fun LedgerToolCommand.isReadOnly(): Boolean =
    risk == LedgerOperationRisk.READ_ONLY

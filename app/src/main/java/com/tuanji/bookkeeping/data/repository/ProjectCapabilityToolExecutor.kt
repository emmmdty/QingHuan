package com.tuanji.bookkeeping.data.repository

import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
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
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.RecurringCycle
import com.tuanji.bookkeeping.data.model.RecurringOccurrenceStatus
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.security.SafetySnapshotInfo
import com.tuanji.bookkeeping.domain.AssetSnapshotEngine
import com.tuanji.bookkeeping.domain.AssetToolAction
import com.tuanji.bookkeeping.domain.CatalogToolAction
import com.tuanji.bookkeeping.domain.CatalogToolKind
import com.tuanji.bookkeeping.domain.ConfirmationChallenge
import com.tuanji.bookkeeping.domain.CreateCheckpointCommand
import com.tuanji.bookkeeping.domain.DraftSnapshotEntry
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventItemDraft
import com.tuanji.bookkeeping.domain.EventParticipantDraft
import com.tuanji.bookkeeping.domain.EventSplitCalculator
import com.tuanji.bookkeeping.domain.EventToolAction
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerChange
import com.tuanji.bookkeeping.domain.LedgerHarnessSession
import com.tuanji.bookkeeping.domain.LedgerRootKind
import com.tuanji.bookkeeping.domain.LedgerSelfCheckReport
import com.tuanji.bookkeeping.domain.LedgerTimePrecision
import com.tuanji.bookkeeping.domain.LedgerToolCommand
import com.tuanji.bookkeeping.domain.LedgerToolName
import com.tuanji.bookkeeping.domain.LedgerToolResult
import com.tuanji.bookkeeping.domain.LedgerToolStatus
import com.tuanji.bookkeeping.domain.ManageAssetCommand
import com.tuanji.bookkeeping.domain.ManageCatalogCommand
import com.tuanji.bookkeeping.domain.ManageEventCommand
import com.tuanji.bookkeeping.domain.ManageMemoryCommand
import com.tuanji.bookkeeping.domain.ManageRecurringCommand
import com.tuanji.bookkeeping.domain.ManageTemplateCommand
import com.tuanji.bookkeeping.domain.ReconcileCommand
import com.tuanji.bookkeeping.domain.RecurringToolAction
import com.tuanji.bookkeeping.domain.RunSelfCheckCommand
import com.tuanji.bookkeeping.domain.TemplateToolAction
import com.tuanji.bookkeeping.domain.TransactionCreatePayload
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry
import com.tuanji.bookkeeping.engine.memory.MemoryCommand
import com.tuanji.bookkeeping.engine.memory.MemoryCommandParser
import com.tuanji.bookkeeping.runCatchingCancellable
import java.time.ZoneId
import java.util.Locale

/**
 * 全项目能力端口：把目录、资产盘点、物品/订阅折旧、周期账单、模板、AA 活动、
 * 本地习惯记忆、账本自检与安全检查点统一暴露给 [ProjectCapabilityToolExecutor]。
 */
internal interface ProjectCapabilityPort {
    // 目录
    suspend fun getAllCategories(): List<CategoryEntity>
    suspend fun saveCategory(entity: CategoryEntity): Long
    suspend fun archiveCategory(id: Long)

    suspend fun getAllLedgers(): List<LedgerEntity>
    suspend fun saveLedger(entity: LedgerEntity): Long
    suspend fun archiveLedger(id: Long)

    suspend fun getAllAccounts(): List<PaymentAccountEntity>
    suspend fun savePaymentAccount(entity: PaymentAccountEntity): Long
    suspend fun archivePaymentAccount(id: Long)
    suspend fun mergeRows(sourceIds: List<Long>): List<TransactionEntity>
    suspend fun mergePaymentAccounts(sourceIds: List<Long>, targetId: Long, expected: List<TransactionEntity>)

    suspend fun getAllPlatforms(): List<PlatformEntity>
    suspend fun savePlatform(entity: PlatformEntity): Long
    suspend fun archivePlatform(id: Long)

    suspend fun getAllPeople(): List<PersonEntity>
    suspend fun savePerson(entity: PersonEntity): Long
    suspend fun archivePerson(id: Long)

    // 资产盘点与物品/订阅
    suspend fun getSnapshotPeriods(): List<SnapshotPeriodWithEntries>
    suspend fun saveSnapshotPeriod(
        periodId: Long?,
        title: String,
        recordedAtMillis: Long,
        note: String,
        entries: List<DraftSnapshotEntry>
    ): Long

    suspend fun getAmortizationItems(): List<AmortizationItemEntity>
    suspend fun saveAmortizationItem(item: AmortizationItemEntity): Long
    suspend fun deleteAmortizationItem(item: AmortizationItemEntity)
    suspend fun incrementAmortizationUsage(id: Long)

    // 周期账单
    suspend fun getRecurringBills(): List<RecurringBillEntity>
    suspend fun getRecurringOccurrences(): List<RecurringOccurrenceEntity>
    suspend fun saveRecurringBill(rule: RecurringBillEntity, nowMillis: Long): Long
    suspend fun generateDueRecurringOccurrences(nowMillis: Long, zoneId: ZoneId): Int
    suspend fun confirmRecurringOccurrence(
        occurrenceId: Long,
        nowMillis: Long,
        actualAmountCents: Long?
    ): Long
    suspend fun skipRecurringOccurrence(occurrenceId: Long, nowMillis: Long)
    suspend fun cancelRecurringBill(ruleId: Long, nowMillis: Long)

    // 常用模板
    suspend fun getTemplates(): List<TemplateEntity>
    suspend fun saveTemplate(template: TemplateEntity): Long
    suspend fun deleteTemplate(id: Long)
    suspend fun markTemplateUsed(id: Long)

    // AA 活动
    suspend fun getAllEventsWithDetails(): List<EventWithDetails>
    suspend fun saveEvent(draft: EventDraft, nowMillis: Long): Long
    suspend fun settleEventBalance(
        eventId: Long,
        participantId: Long,
        amountCents: Long,
        accountId: Long,
        occurredAtMillis: Long,
        note: String,
        nowMillis: Long
    ): Long
    suspend fun deleteEvent(eventId: Long, waiveUnsettled: Boolean)

    // 记忆 / 自检 / 检查点
    val memoryGateway: MemoryCommandGateway
    suspend fun runLedgerSelfCheck(): LedgerSelfCheckReport
    suspend fun createSafetyCheckpoint(label: String): SafetySnapshotInfo
}

/** 复用 [LocalLedgerHarnessExecutor] 的破坏性操作二次确认挑战门禁。 */
internal interface HarnessConfirmationGate {
    fun issueConfirmation(
        tool: LedgerToolName,
        scopeKey: String,
        title: String,
        summary: String,
        affectedCount: Int
    ): ConfirmationChallenge

    fun consumeConfirmation(
        confirmationId: String,
        tool: LedgerToolName,
        scopeKey: String
    ): Boolean
}

/** 模板套用原子执行预备结果：在单事务内先校验并组装草稿载荷，再与 markTemplateUsed 原子提交。 */
internal sealed interface TemplateApplyPreparation {
    data class Rejected(val result: LedgerToolResult) : TemplateApplyPreparation
    data class Ready(
        val draftId: String,
        val payload: TransactionCreatePayload,
        val successMessage: String,
        val onAfterPersist: suspend () -> Unit
    ) : TemplateApplyPreparation
}

/**
 * 全项目能力本地确定性执行器：
 * 所有读写、统计汇总、分摊、折旧、习惯更新、自检与对账均由本机代码确定性执行，
 * 破坏性操作统一经过 [HarnessConfirmationGate] 二次确认拦截，
 * 写操作统一接入 harness_operations 的 operationId 幂等事务与结果回放。
 */
internal class ProjectCapabilityToolExecutor(
    private val gateway: LedgerHarnessGateway,
    private val confirmationGate: HarnessConfirmationGate,
    private val clock: () -> Long,
    private val zoneId: () -> ZoneId,
    private val runIdempotentWrite: suspend (
        session: LedgerHarnessSession,
        command: LedgerToolCommand,
        block: suspend () -> LedgerToolResult
    ) -> LedgerToolResult,
    private val runTemplateApply: suspend (
        session: LedgerHarnessSession,
        command: ManageTemplateCommand,
        prepare: suspend (nowMillis: Long) -> TemplateApplyPreparation
    ) -> LedgerToolResult
) {

    // === 1. 目录管理（分类 / 账本 / 支付账户 / 消费平台 / 关联人） ===

    suspend fun executeCatalog(
        session: LedgerHarnessSession,
        command: ManageCatalogCommand
    ): LedgerToolResult {
        val port = gateway.capabilityPort
            ?: return unavailable(command)
        val body: suspend () -> LedgerToolResult = {
            when (command.kind) {
                CatalogToolKind.CATEGORY -> handleCategoryCatalog(port, command)
                CatalogToolKind.LEDGER -> handleLedgerCatalog(port, command)
                CatalogToolKind.ACCOUNT -> handleAccountCatalog(port, command)
                CatalogToolKind.PLATFORM -> handlePlatformCatalog(port, command)
                CatalogToolKind.PERSON -> handlePersonCatalog(port, command)
            }
        }
        return if (command.action == CatalogToolAction.LIST) {
            runSafely(command, body)
        } else {
            runIdempotentWrite(session, command, body)
        }
    }

    private suspend fun handleCategoryCatalog(
        port: ProjectCapabilityPort,
        command: ManageCatalogCommand
    ): LedgerToolResult {
        val all = port.getAllCategories().filterNot { PendingCategories.isPendingCategoryId(it.id) }
        val active = all.filterNot { it.isArchived }
        return when (command.action) {
            CatalogToolAction.LIST -> {
                val filtered = command.rootKind?.toEntityRootType()?.let { rt ->
                    active.filter { it.rootType == rt }
                } ?: active
                val parents = filtered.filter { it.parentId == null }
                val parentIds = parents.map { it.id }.toSet()
                val childrenByParent = filtered.filter { it.parentId != null }.groupBy { it.parentId }
                val orphanChildren = filtered.filter { it.parentId != null && it.parentId !in parentIds }
                val summary = if (filtered.isEmpty()) {
                    "暂无可用分类"
                } else {
                    buildList {
                        parents.forEach { p ->
                            val subs = childrenByParent[p.id].orEmpty().joinToString("、") { it.name }
                            add(
                                if (subs.isNotEmpty()) "[${p.rootType.label}] ${p.name}：$subs"
                                else "[${p.rootType.label}] ${p.name}"
                            )
                        }
                        orphanChildren.forEach { child ->
                            add("[${child.rootType.label}] ${child.name}")
                        }
                    }.joinToString("\n")
                }
                succeeded(
                    command = command,
                    message = "共查询到 ${filtered.size} 个可用分类",
                    dataSummary = summary
                )
            }

            CatalogToolAction.CREATE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "分类名称不能为空。")
                val rootType = command.rootKind?.toEntityRootType() ?: RootType.EXPENSE
                val parent = if (command.parentName.isNotBlank()) {
                    val pName = command.parentName.trim()
                    active.firstOrNull {
                        it.parentId == null && it.rootType == rootType && it.name.equals(pName, ignoreCase = true)
                    } ?: return rejected(command, "PARENT_NOT_FOUND", "未找到上级分类「$pName」。")
                } else {
                    null
                }
                if (active.any {
                        it.rootType == rootType && it.parentId == parent?.id && it.name.equals(name, ignoreCase = true)
                    }
                ) {
                    return rejected(command, "ALREADY_EXISTS", "分类「$name」已存在。")
                }
                val id = port.saveCategory(
                    CategoryEntity(
                        rootType = rootType,
                        parentId = parent?.id,
                        name = name,
                        iconKey = parent?.iconKey ?: "category",
                        colorHex = parent?.colorHex ?: DEFAULT_COLOR_HEX
                    )
                )
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("category", id.toString(), null, null, "新建分类「$name」")),
                    message = "已新建${rootType.label}分类「$name」"
                )
            }

            CatalogToolAction.RENAME -> {
                val oldName = command.name.trim()
                val newName = command.newName.trim()
                if (oldName.isEmpty() || newName.isEmpty()) {
                    return rejected(command, "INVALID_ARGUMENT", "重命名分类需同时提供原名称与新名称。")
                }
                val pool = command.rootKind?.toEntityRootType()?.let { rt ->
                    active.filter { it.rootType == rt }
                } ?: active
                val target = resolveUniqueByName(pool, oldName) { it.name }
                    ?: return ambiguousOrNotFound(command, "分类", oldName, pool.filter { it.name.contains(oldName, ignoreCase = true) }.map { it.name })
                if (active.any {
                        it.id != target.id && it.rootType == target.rootType &&
                            it.parentId == target.parentId && it.name.equals(newName, ignoreCase = true)
                    }
                ) {
                    return rejected(command, "ALREADY_EXISTS", "同级已存在分类「$newName」。")
                }
                port.saveCategory(target.copy(name = newName))
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("category", target.id.toString(), oldName, newName, "分类「$oldName」改名为「$newName」")),
                    message = "已将分类「$oldName」重命名为「$newName」"
                )
            }

            CatalogToolAction.ARCHIVE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要归档的分类名称。")
                val pool = command.rootKind?.toEntityRootType()?.let { rt ->
                    active.filter { it.rootType == rt }
                } ?: active
                val target = resolveUniqueByName(pool, name) { it.name }
                    ?: return ambiguousOrNotFound(command, "分类", name, pool.filter { it.name.contains(name, ignoreCase = true) }.map { it.name })
                port.archiveCategory(target.id)
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("category", target.id.toString(), target.name, "archived", "归档分类「${target.name}」")),
                    message = "已归档分类「${target.name}」（历史账单保持显示不受影响）"
                )
            }
            CatalogToolAction.UPDATE, CatalogToolAction.MERGE ->
                rejected(command, "UNSUPPORTED_KIND_ACTION", "该目录类型暂不支持此账户专用操作。")
        }
    }

    private suspend fun handleLedgerCatalog(
        port: ProjectCapabilityPort,
        command: ManageCatalogCommand
    ): LedgerToolResult {
        val active = port.getAllLedgers().filterNot { it.isArchived }
        return when (command.action) {
            CatalogToolAction.LIST -> {
                val summary = if (active.isEmpty()) "暂无可用账本" else active.joinToString("\n") { l ->
                    "${l.name}${if (l.isDefault) "（默认）" else ""}"
                }
                succeeded(command, message = "共查询到 ${active.size} 个可用账本", dataSummary = summary)
            }

            CatalogToolAction.CREATE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "账本名称不能为空。")
                if (active.any { it.name.equals(name, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "账本「$name」已存在。")
                }
                val id = port.saveLedger(
                    LedgerEntity(
                        name = name,
                        iconKey = "book",
                        colorHex = DEFAULT_COLOR_HEX,
                        isDefault = active.isEmpty()
                    )
                )
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("ledger", id.toString(), null, null, "新建账本「$name」")),
                    message = "已新建账本「$name」"
                )
            }

            CatalogToolAction.RENAME -> {
                val oldName = command.name.trim()
                val newName = command.newName.trim()
                if (oldName.isEmpty() || newName.isEmpty()) {
                    return rejected(command, "INVALID_ARGUMENT", "重命名账本需同时提供原名称与新名称。")
                }
                val target = resolveUniqueByName(active, oldName) { it.name }
                    ?: return ambiguousOrNotFound(command, "账本", oldName, active.filter { it.name.contains(oldName, ignoreCase = true) }.map { it.name })
                if (active.any { it.id != target.id && it.name.equals(newName, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "账本「$newName」已存在。")
                }
                port.saveLedger(target.copy(name = newName))
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("ledger", target.id.toString(), oldName, newName, "账本「$oldName」改名为「$newName」")),
                    message = "已将账本「$oldName」重命名为「$newName」"
                )
            }

            CatalogToolAction.ARCHIVE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要归档的账本名称。")
                val target = resolveUniqueByName(active, name) { it.name }
                    ?: return ambiguousOrNotFound(command, "账本", name, active.filter { it.name.contains(name, ignoreCase = true) }.map { it.name })
                port.archiveLedger(target.id)
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("ledger", target.id.toString(), target.name, "archived", "归档账本「${target.name}」")),
                    message = "已归档账本「${target.name}」"
                )
            }
            CatalogToolAction.UPDATE, CatalogToolAction.MERGE ->
                rejected(command, "UNSUPPORTED_KIND_ACTION", "账本暂不支持该账户专用操作。")
        }
    }

    private suspend fun handleAccountCatalog(
        port: ProjectCapabilityPort,
        command: ManageCatalogCommand
    ): LedgerToolResult {
        val active = port.getAllAccounts().filterNot { it.isArchived }
        return when (command.action) {
            CatalogToolAction.LIST -> {
                val summary = if (active.isEmpty()) "暂无可用支付账户" else active.joinToString("\n") { a ->
                    val tail = a.lastFour.takeIf { it.isNotBlank() }?.let { "（尾号 $it）" }.orEmpty()
                    val role = if (a.isLiability) "计入负债" else "资产账户"
                    val inst = a.institution.takeIf { it.isNotBlank() }?.let { " · 说明：$it" }.orEmpty()
                    "[${a.groupType.label}] ${a.name}$tail（$role$inst）"
                }
                succeeded(command, message = "共查询到 ${active.size} 个可用支付账户", dataSummary = summary)
            }

            CatalogToolAction.CREATE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "支付账户名称不能为空。")
                if (active.any { it.name.equals(name, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "支付账户「$name」已存在。")
                }
                val explicitGroup = command.accountGroup.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                    runCatching { AccountGroupType.valueOf(raw.uppercase(Locale.ROOT)) }.getOrNull()
                        ?: return rejected(command, "INVALID_ARGUMENT", "未知账户类型「$raw」。")
                }
                val explicitLiability = command.liability
                val (group, isLiability) = when {
                    explicitGroup != null -> explicitGroup to (explicitLiability ?: explicitGroup.defaultLiability)
                    explicitLiability != null -> {
                        val resolvedGroup = if (explicitLiability) {
                            AccountGroupType.CREDIT
                        } else {
                            inferNonLiabilityAccountGroup(name)
                        }
                        resolvedGroup to explicitLiability
                    }
                    else -> {
                        // 遵守 docs/ai-capability-audit.md：严禁仅凭卡组织、银行或信用等易歧义名称线索自行推断借记/信用属性
                        if (ambiguousAccountTypeRegex.containsMatchIn(name)) {
                            return rejected(
                                command,
                                "AMBIGUOUS_ACCOUNT_TYPE",
                                "账户名称「$name」含银行/卡组织/信用等线索，无法自动推断借记或信用属性，请明确提供 accountGroup（如 DEBIT_CARD / CREDIT）或 liability。"
                            )
                        }
                        val inferred = inferUnambiguousAccountGroup(name)
                        inferred to inferred.defaultLiability
                    }
                }
                val id = port.savePaymentAccount(
                    PaymentAccountEntity(
                        name = name,
                        groupType = group,
                        institution = command.institution.trim(),
                        lastFour = command.lastFour.trim(),
                        iconKey = "wallet",
                        colorHex = DEFAULT_COLOR_HEX,
                        isLiability = isLiability
                    )
                )
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("payment_account", id.toString(), null, null, "新建支付账户「$name」")),
                    message = "已新建支付账户「$name」（${group.label}）"
                )
            }

            CatalogToolAction.RENAME -> {
                val oldName = command.name.trim()
                val newName = command.newName.trim()
                if (oldName.isEmpty() || newName.isEmpty()) {
                    return rejected(command, "INVALID_ARGUMENT", "重命名支付账户需同时提供原名称与新名称。")
                }
                val target = resolveUniqueByName(active, oldName) { it.name }
                    ?: return ambiguousOrNotFound(command, "支付账户", oldName, active.filter { it.name.contains(oldName, ignoreCase = true) }.map { it.name })
                if (active.any { it.id != target.id && it.name.equals(newName, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "支付账户「$newName」已存在。")
                }
                port.savePaymentAccount(target.copy(name = newName))
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("payment_account", target.id.toString(), oldName, newName, "账户「$oldName」改名为「$newName」")),
                    message = "已将支付账户「$oldName」重命名为「$newName」"
                )
            }

            CatalogToolAction.UPDATE -> {
                val selector = command.name.trim().ifBlank { command.targetName.trim() }
                if (selector.isEmpty()) {
                    return rejected(command, "INVALID_ARGUMENT", "编辑支付账户需提供账户名称或 targetName。")
                }
                val target = resolveUniqueAccount(active, selector, command.lastFour)
                    ?: return ambiguousOrNotFound(
                        command,
                        "支付账户",
                        selector,
                        active.filter { it.name.contains(selector, ignoreCase = true) || it.lastFour == selector }.map { it.name }
                    )
                val group = command.accountGroup.trim().takeIf { it.isNotEmpty() }?.let {
                    runCatching { AccountGroupType.valueOf(it.uppercase()) }.getOrNull()
                        ?: return rejected(command, "INVALID_ARGUMENT", "未知账户类型「$it」。")
                }
                val updated = target.copy(
                    name = command.newName.trim().ifBlank { target.name },
                    groupType = group ?: target.groupType,
                    institution = command.institution.trim().ifBlank { target.institution },
                    lastFour = command.lastFour.trim().ifBlank { target.lastFour },
                    isLiability = command.liability ?: group?.defaultLiability ?: target.isLiability
                )
                if (active.any { it.id != target.id && it.name.equals(updated.name, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "支付账户「${updated.name}」已存在。")
                }
                port.savePaymentAccount(updated)
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("payment_account", target.id.toString(), target.name, updated.name, "更新支付账户「${target.name}」")),
                    message = "已更新支付账户「${updated.name}」"
                )
            }

            CatalogToolAction.MERGE -> {
                val candidates = if (command.accountIds.isNotEmpty()) {
                    command.accountIds.distinct().mapNotNull { id -> active.firstOrNull { it.id == id } }
                } else {
                    command.accountNames.mapNotNull { raw ->
                        resolveUniqueAccount(active, raw.trim(), "")
                    }.distinctBy { it.id }
                }
                val requested = if (command.accountIds.isNotEmpty()) command.accountIds.distinct().size
                    else command.accountNames.distinct().size
                val target = if (command.targetAccountId != null) active.firstOrNull { it.id == command.targetAccountId }
                    else command.targetName.trim().takeIf { it.isNotEmpty() }?.let { resolveUniqueAccount(active, it, "") }
                if (candidates.size != requested || candidates.size < 2 || target == null || candidates.none { it.id == target.id }) {
                    return rejected(
                        command,
                        "AMBIGUOUS_ACCOUNT_MERGE",
                        "账户合并需要至少两张明确账户，并指定要保留的目标账户。请提供账户 ID 或完整名称。"
                    )
                }
                val sourceIds = candidates.map { it.id }.filter { it != target.id }
                if (sourceIds.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "目标账户不能与来源账户相同。")
                val rows = port.mergeRows(sourceIds)
                val collisions = rows.count { it.collapsesTransfer(sourceIds, target.id) }
                if (collisions > 0) return rejected(command, "SELF_TRANSFER",
                    "合并会让 $collisions 笔转账的转出和转入账户相同。请先核对这些转账（含回收站），本次未合并。")
                val scopeKey = "account_merge:${target.id}:${sourceIds.sorted()}:" +
                    mergeFingerprint(candidates, rows)
                val confirmationId = command.confirmationId
                if (confirmationId == null) {
                    val sourceText = candidates.filter { it.id != target.id }.joinToString("、") { it.name }
                    val challenge = confirmationGate.issueConfirmation(
                        tool = command.tool,
                        scopeKey = scopeKey,
                        title = "合并支付账户",
                        summary = "将把 $sourceText 的 ${rows.size} 笔流水（含转账 ${rows.count { it.transferAccountId != null }} 笔，回收站 ${rows.count { it.deletedAtMillis != null }} 笔）改指向「${target.name}」，并归档来源账户。历史资产盘点保留原快照。",
                        affectedCount = sourceIds.size
                    )
                    return LedgerToolResult(
                        operationId = command.operationId,
                        tool = command.tool,
                        status = LedgerToolStatus.REQUIRES_CONFIRMATION,
                        confirmation = challenge,
                        message = "账户合并会改动多笔历史流水，需要用户在原生弹窗中二次确认。"
                    )
                }
                if (!confirmationGate.consumeConfirmation(confirmationId, command.tool, scopeKey)) {
                    return rejected(command, "INVALID_CONFIRMATION", "账户合并确认凭证无效、已过期或与当前账户不匹配。")
                }
                port.mergePaymentAccounts(sourceIds, target.id, rows)
                succeeded(
                    command = command,
                    changes = sourceIds.map { id -> LedgerChange("payment_account", id.toString(), "active", "archived", "合并到账户「${target.name}」") },
                    message = "已将 ${sourceIds.size} 个支付账户合并到「${target.name}」，相关流水和转账已改指向目标账户。"
                )
            }

            CatalogToolAction.ARCHIVE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要归档的支付账户名称。")
                val target = resolveUniqueByName(active, name) { it.name }
                    ?: return ambiguousOrNotFound(command, "支付账户", name, active.filter { it.name.contains(name, ignoreCase = true) }.map { it.name })
                port.archivePaymentAccount(target.id)
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("payment_account", target.id.toString(), target.name, "archived", "归档支付账户「${target.name}」")),
                    message = "已归档支付账户「${target.name}」"
                )
            }
        }
    }

    private suspend fun handlePlatformCatalog(
        port: ProjectCapabilityPort,
        command: ManageCatalogCommand
    ): LedgerToolResult {
        val active = port.getAllPlatforms().filterNot { it.isArchived }
        return when (command.action) {
            CatalogToolAction.LIST -> {
                val summary = if (active.isEmpty()) "暂无可用消费平台" else active.joinToString("、") { it.name }
                succeeded(command, message = "共查询到 ${active.size} 个可用消费平台", dataSummary = summary)
            }

            CatalogToolAction.CREATE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "消费平台名称不能为空。")
                if (active.any { it.name.equals(name, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "消费平台「$name」已存在。")
                }
                val id = port.savePlatform(
                    PlatformEntity(name = name, iconKey = "store", colorHex = DEFAULT_COLOR_HEX)
                )
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("platform", id.toString(), null, null, "新建消费平台「$name」")),
                    message = "已新建消费平台「$name」"
                )
            }

            CatalogToolAction.RENAME -> {
                val oldName = command.name.trim()
                val newName = command.newName.trim()
                if (oldName.isEmpty() || newName.isEmpty()) {
                    return rejected(command, "INVALID_ARGUMENT", "重命名消费平台需同时提供原名称与新名称。")
                }
                val target = resolveUniqueByName(active, oldName) { it.name }
                    ?: return ambiguousOrNotFound(command, "消费平台", oldName, active.filter { it.name.contains(oldName, ignoreCase = true) }.map { it.name })
                if (active.any { it.id != target.id && it.name.equals(newName, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "消费平台「$newName」已存在。")
                }
                port.savePlatform(target.copy(name = newName))
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("platform", target.id.toString(), oldName, newName, "消费平台「$oldName」改名为「$newName」")),
                    message = "已将消费平台「$oldName」重命名为「$newName」"
                )
            }

            CatalogToolAction.ARCHIVE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要归档的消费平台名称。")
                val target = resolveUniqueByName(active, name) { it.name }
                    ?: return ambiguousOrNotFound(command, "消费平台", name, active.filter { it.name.contains(name, ignoreCase = true) }.map { it.name })
                port.archivePlatform(target.id)
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("platform", target.id.toString(), target.name, "archived", "归档消费平台「${target.name}」")),
                    message = "已归档消费平台「${target.name}」"
                )
            }
            CatalogToolAction.UPDATE, CatalogToolAction.MERGE ->
                rejected(command, "UNSUPPORTED_KIND_ACTION", "消费平台暂不支持该账户专用操作。")
        }
    }

    private suspend fun handlePersonCatalog(
        port: ProjectCapabilityPort,
        command: ManageCatalogCommand
    ): LedgerToolResult {
        val active = port.getAllPeople().filterNot { it.isArchived }
        return when (command.action) {
            CatalogToolAction.LIST -> {
                val parents = active.filter { it.parentId == null }
                val children = active.filter { it.parentId != null }.groupBy { it.parentId }
                val summary = if (active.isEmpty()) {
                    "暂无可用关联人"
                } else {
                    parents.joinToString("\n") { p ->
                        val subs = children[p.id].orEmpty().joinToString("、") { it.name }
                        if (subs.isNotEmpty()) "${p.name}：$subs" else p.name
                    }
                }
                succeeded(command, message = "共查询到 ${active.size} 个可用关联人", dataSummary = summary)
            }

            CatalogToolAction.CREATE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "关联人名称不能为空。")
                val parent = if (command.parentName.isNotBlank()) {
                    val pName = command.parentName.trim()
                    active.firstOrNull { it.parentId == null && it.name.equals(pName, ignoreCase = true) }
                        ?: return rejected(command, "PARENT_NOT_FOUND", "未找到关联人分组「$pName」。")
                } else {
                    null
                }
                if (active.any { it.parentId == parent?.id && it.name.equals(name, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "关联人「$name」已存在。")
                }
                val id = port.savePerson(
                    PersonEntity(
                        parentId = parent?.id,
                        name = name,
                        iconKey = parent?.iconKey ?: "person",
                        colorHex = parent?.colorHex ?: DEFAULT_COLOR_HEX
                    )
                )
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("person", id.toString(), null, null, "新建关联人「$name」")),
                    message = "已新建关联人「$name」"
                )
            }

            CatalogToolAction.RENAME -> {
                val oldName = command.name.trim()
                val newName = command.newName.trim()
                if (oldName.isEmpty() || newName.isEmpty()) {
                    return rejected(command, "INVALID_ARGUMENT", "重命名关联人需同时提供原名称与新名称。")
                }
                val target = resolveUniqueByName(active, oldName) { it.name }
                    ?: return ambiguousOrNotFound(command, "关联人", oldName, active.filter { it.name.contains(oldName, ignoreCase = true) }.map { it.name })
                if (active.any { it.id != target.id && it.parentId == target.parentId && it.name.equals(newName, ignoreCase = true) }) {
                    return rejected(command, "ALREADY_EXISTS", "关联人「$newName」已存在。")
                }
                port.savePerson(target.copy(name = newName))
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("person", target.id.toString(), oldName, newName, "关联人「$oldName」改名为「$newName」")),
                    message = "已将关联人「$oldName」重命名为「$newName」"
                )
            }

            CatalogToolAction.ARCHIVE -> {
                val name = command.name.trim()
                if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要归档的关联人名称。")
                val target = resolveUniqueByName(active, name) { it.name }
                    ?: return ambiguousOrNotFound(command, "关联人", name, active.filter { it.name.contains(name, ignoreCase = true) }.map { it.name })
                port.archivePerson(target.id)
                succeeded(
                    command = command,
                    changes = listOf(LedgerChange("person", target.id.toString(), target.name, "archived", "归档关联人「${target.name}」")),
                    message = "已归档关联人「${target.name}」"
                )
            }
            CatalogToolAction.UPDATE, CatalogToolAction.MERGE ->
                rejected(command, "UNSUPPORTED_KIND_ACTION", "关联人暂不支持该账户专用操作。")
        }
    }

    // === 2. 资产盘点与订阅/耐用物折旧管理 ===

    suspend fun executeAsset(
        session: LedgerHarnessSession,
        command: ManageAssetCommand
    ): LedgerToolResult {
        val port = gateway.capabilityPort ?: return unavailable(command)
        val body: suspend () -> LedgerToolResult = {
            when (command.action) {
                AssetToolAction.LIST_SNAPSHOTS -> {
                    val periods = port.getSnapshotPeriods()
                    if (periods.isEmpty()) {
                        succeeded(command, message = "暂无资产盘点记录", dataSummary = "尚未创建任何资产盘点快照")
                    } else {
                        val lines = periods.take(10).map { p ->
                            val v = AssetSnapshotEngine.evaluatePeriod(p.entries)
                            val date = FormatUtils.formatFullDate(p.period.recordedAtMillis)
                            "$date ${p.period.title}：净资产 ${FormatUtils.formatYuan(v.netWorthCents)}（资产 ${FormatUtils.formatYuan(v.totalAssetsCents)} / 负债 ${FormatUtils.formatYuan(v.totalLiabilitiesCents)}，${v.activeAccountCount} 个在用账户）"
                        }
                        succeeded(
                            command = command,
                            message = "共查询到 ${periods.size} 期资产盘点",
                            dataSummary = lines.joinToString("\n")
                        )
                    }
                }

                AssetToolAction.CREATE_SNAPSHOT -> handleCreateSnapshot(port, command)

                AssetToolAction.LIST_ITEMS -> {
                    val items = port.getAmortizationItems()
                    val subscriptions = items.filter { it.itemType == AmortizationItemType.SUBSCRIPTION }
                    val active = subscriptions.count { it.status == AmortizationStatus.ACTIVE }
                    val counts = "订阅中 $active 项，已停用 ${subscriptions.size - active} 项，耐用物品 ${items.size - subscriptions.size} 项"
                    if (items.isEmpty()) {
                        succeeded(command, message = "暂无订阅或耐用物品记录", dataSummary = counts)
                    } else {
                        val lines = items.map { item ->
                            val acct = item.accountLabel.takeIf { it.isNotBlank() }?.let { "[$it]" }.orEmpty()
                            val dailyCents = if (item.cycleDays > 0) item.purchasePriceCents / item.cycleDays else 0L
                            val useStr = if (item.usageCount > 0) "，已用 ${item.usageCount} 次" else ""
                            "[${item.itemType.label}] ${item.name}$acct · ${FormatUtils.formatYuan(item.purchasePriceCents)} / ${item.billingCycleLabel}（日均约 ${FormatUtils.formatYuan(dailyCents)}，${item.status.label}$useStr）"
                        }
                        succeeded(
                            command = command,
                            message = counts,
                            dataSummary = lines.joinToString("\n", prefix = "$counts\n")
                        )
                    }
                }

                AssetToolAction.CREATE_ITEM -> handleCreateItem(port, command)
                AssetToolAction.UPDATE_ITEM -> handleUpdateItem(port, command)
                AssetToolAction.INCREMENT_USE -> handleIncrementUse(port, command)
                AssetToolAction.DELETE_ITEM -> handleDeleteItem(port, command)
            }
        }
        return when (command.action) {
            AssetToolAction.LIST_SNAPSHOTS,
            AssetToolAction.LIST_ITEMS -> runSafely(command, body)
            AssetToolAction.CREATE_SNAPSHOT,
            AssetToolAction.CREATE_ITEM,
            AssetToolAction.UPDATE_ITEM,
            AssetToolAction.INCREMENT_USE,
            AssetToolAction.DELETE_ITEM -> runIdempotentWrite(session, command, body)
        }
    }

    private suspend fun handleCreateSnapshot(
        port: ProjectCapabilityPort,
        command: ManageAssetCommand
    ): LedgerToolResult {
        if (command.snapshotEntries.isEmpty()) {
            return rejected(command, "INVALID_ARGUMENT", "创建资产盘点至少需要提供一个账户余额条目。")
        }
        if (command.snapshotEntries.values.any { it < 0L }) {
            return rejected(command, "INVALID_ARGUMENT", "账户盘点余额不能为负数（负债账户请填正数金额）。")
        }
        val now = clock()
        val recordedAt = parseOptionalIsoDate(command.startDateIso, now)
        val accounts = port.getAllAccounts().filterNot { it.isArchived }
        val seenAccountIds = mutableSetOf<Long>()
        val draftEntries = mutableListOf<DraftSnapshotEntry>()
        for ((rawName, cents) in command.snapshotEntries) {
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) {
                return rejected(command, "INVALID_ARGUMENT", "资产盘点账户名称不能为空。")
            }
            val matched = resolveUniqueByName(accounts, trimmed) { it.name }
                ?: return ambiguousOrNotFound(
                    command,
                    "支付账户",
                    trimmed,
                    accounts.filter { it.name.contains(trimmed, ignoreCase = true) }.map { it.name }
                )
            if (!seenAccountIds.add(matched.id)) {
                return rejected(command, "INVALID_ARGUMENT", "资产盘点中存在重复指向账户「${matched.name}」的条目。")
            }
            draftEntries += DraftSnapshotEntry(
                accountId = matched.id,
                accountName = matched.name,
                groupType = matched.groupType,
                iconKey = matched.iconKey,
                colorHex = matched.colorHex,
                balanceCents = cents,
                isLiability = matched.isLiability,
                note = ""
            )
        }
        val title = command.name.trim().ifBlank { "${FormatUtils.formatShortDate(recordedAt)} 资产盘点" }
        val periodId = port.saveSnapshotPeriod(
            periodId = null,
            title = title,
            recordedAtMillis = recordedAt,
            note = command.note.trim(),
            entries = draftEntries
        )
        val assets = draftEntries.filterNot { it.isLiability }.sumOf { it.balanceCents }
        val liabilities = draftEntries.filter { it.isLiability }.sumOf { it.balanceCents }
        val net = assets - liabilities
        val summary = "总资产 ${FormatUtils.formatYuan(assets)}，总负债 ${FormatUtils.formatYuan(liabilities)}，净资产 ${FormatUtils.formatYuan(net)}（${draftEntries.size} 个账户）"
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("asset_snapshot", periodId.toString(), null, null, "新建资产盘点「$title」")),
            message = "已创建资产盘点「$title」，净资产 ${FormatUtils.formatYuan(net)}",
            dataSummary = summary
        )
    }

    private suspend fun handleCreateItem(
        port: ProjectCapabilityPort,
        command: ManageAssetCommand
    ): LedgerToolResult {
        val name = command.name.trim()
        val amount = command.amountCents
        if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "物品/订阅名称不能为空。")
        if (amount == null || amount <= 0L) {
            return rejected(command, "INVALID_ARGUMENT", "物品/订阅金额必须大于 0。")
        }
        val parsedStatus = command.status?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            parseAmortizationStatus(raw)
                ?: return rejected(command, "INVALID_ARGUMENT", "不支持的物品/订阅状态「$raw」，可选：ACTIVE / IDLE(PAUSED) / RETIRED / SOLD。")
        } ?: AmortizationStatus.ACTIVE
        val now = clock()
        val type = parseAmortizationType(command.itemType)
        val cycleDays = command.cycleDays?.takeIf { it > 0 }
            ?: if (type == AmortizationItemType.DURABLE_ASSET) 1095 else 30
        val cycleLabel = formatCycleLabel(type, cycleDays)
        val purchaseDate = parseOptionalIsoDate(command.startDateIso, now)
        val entity = AmortizationItemEntity(
            name = name,
            itemType = type,
            categoryLabel = command.categoryLabel.trim().ifBlank {
                if (type == AmortizationItemType.DURABLE_ASSET) "数码产品" else "软件服务"
            },
            iconKey = if (type == AmortizationItemType.DURABLE_ASSET) "devices" else "subscriptions",
            colorHex = DEFAULT_COLOR_HEX,
            purchasePriceCents = amount,
            purchaseDateMillis = purchaseDate,
            endDateMillis = if (parsedStatus == AmortizationStatus.RETIRED || parsedStatus == AmortizationStatus.SOLD) now else null,
            cycleDays = cycleDays,
            billingCycleLabel = cycleLabel,
            autoRenew = if (type == AmortizationItemType.DURABLE_ASSET) false else (command.autoRenew ?: true),
            status = parsedStatus,
            note = command.note.trim(),
            accountLabel = command.accountLabel.trim()
        )
        val savedId = port.saveAmortizationItem(entity)
        val dailyCents = amount / cycleDays.coerceAtLeast(1)
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("amortization_item", savedId.toString(), null, null, "新建${type.label}「$name」")),
            message = "已添加${type.label}「$name」（${FormatUtils.formatYuan(amount)} / $cycleLabel）",
            dataSummary = "日均摊销约 ${FormatUtils.formatYuan(dailyCents)}"
        )
    }

    private suspend fun handleUpdateItem(
        port: ProjectCapabilityPort,
        command: ManageAssetCommand
    ): LedgerToolResult {
        val target = findAmortizationItem(port, command)
            ?: return notFoundOrAmbiguousItem(port, command)
        val nextStatus = command.status?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            parseAmortizationStatus(raw)
                ?: return rejected(command, "INVALID_ARGUMENT", "不支持的物品/订阅状态「$raw」，可选：ACTIVE / IDLE(PAUSED) / RETIRED / SOLD。")
        } ?: target.status
        val nextCycle = command.cycleDays?.takeIf { it > 0 } ?: target.cycleDays
        val nextEndDate = when {
            nextStatus == AmortizationStatus.RETIRED || nextStatus == AmortizationStatus.SOLD ->
                target.endDateMillis ?: clock()
            nextStatus == AmortizationStatus.ACTIVE -> null
            else -> target.endDateMillis
        }
        val nextAutoRenew = if (target.itemType == AmortizationItemType.DURABLE_ASSET) {
            false
        } else {
            command.autoRenew ?: target.autoRenew
        }
        val updated = target.copy(
            purchasePriceCents = command.amountCents?.takeIf { it > 0L } ?: target.purchasePriceCents,
            cycleDays = nextCycle,
            billingCycleLabel = if (command.cycleDays != null) formatCycleLabel(target.itemType, nextCycle) else target.billingCycleLabel,
            purchaseDateMillis = command.startDateIso?.takeIf { it.isNotBlank() }?.let {
                parseOptionalIsoDate(it, target.purchaseDateMillis)
            } ?: target.purchaseDateMillis,
            endDateMillis = nextEndDate,
            categoryLabel = command.categoryLabel.trim().ifBlank { target.categoryLabel },
            accountLabel = command.accountLabel.trim().ifBlank { target.accountLabel },
            autoRenew = nextAutoRenew,
            status = nextStatus,
            note = command.note.trim().ifBlank { target.note }
        )
        port.saveAmortizationItem(updated)
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("amortization_item", target.id.toString(), null, null, "更新「${target.name}」")),
            message = "已更新「${target.name}」（${FormatUtils.formatYuan(updated.purchasePriceCents)} / ${updated.billingCycleLabel}，${updated.status.label}）"
        )
    }

    private suspend fun handleIncrementUse(
        port: ProjectCapabilityPort,
        command: ManageAssetCommand
    ): LedgerToolResult {
        val target = findAmortizationItem(port, command)
            ?: return notFoundOrAmbiguousItem(port, command)
        port.incrementAmortizationUsage(target.id)
        val nextCount = target.usageCount + 1
        val perUseCents = target.purchasePriceCents / nextCount
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("amortization_item", target.id.toString(), target.usageCount.toString(), nextCount.toString(), "使用次数 +1")),
            message = "已为「${target.name}」记录使用 1 次（累计 $nextCount 次）",
            dataSummary = "单次使用成本约 ${FormatUtils.formatYuan(perUseCents)}"
        )
    }

    private suspend fun handleDeleteItem(
        port: ProjectCapabilityPort,
        command: ManageAssetCommand
    ): LedgerToolResult {
        val target = findAmortizationItem(port, command)
            ?: return notFoundOrAmbiguousItem(port, command)
        val scopeKey = "asset_item:${target.id}"
        val confirmationId = command.confirmationId
        if (confirmationId == null) {
            val challenge = confirmationGate.issueConfirmation(
                tool = command.tool,
                scopeKey = scopeKey,
                title = "删除物品/订阅",
                summary = "将永久删除「${target.name}」（${target.itemType.label}，${FormatUtils.formatYuan(target.purchasePriceCents)}），删除后无法恢复。",
                affectedCount = 1
            )
            return LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.REQUIRES_CONFIRMATION,
                confirmation = challenge,
                message = "删除物品/订阅不可逆，需要用户在原生弹窗中二次确认。"
            )
        }
        if (!confirmationGate.consumeConfirmation(confirmationId, command.tool, scopeKey)) {
            return rejected(command, "INVALID_CONFIRMATION", "确认凭证无效、已过期或与当前删除对象不匹配。")
        }
        port.deleteAmortizationItem(target)
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("amortization_item", target.id.toString(), target.name, null, "删除「${target.name}」")),
            message = "已删除${target.itemType.label}「${target.name}」"
        )
    }

    // === 3. 周期账单管理 ===

    suspend fun executeRecurring(
        session: LedgerHarnessSession,
        command: ManageRecurringCommand
    ): LedgerToolResult {
        val port = gateway.capabilityPort ?: return unavailable(command)
        val body: suspend () -> LedgerToolResult = {
            val now = clock()
            when (command.action) {
                RecurringToolAction.LIST -> {
                    port.generateDueRecurringOccurrences(now, zoneId())
                    val activeBills = port.getRecurringBills().filter { it.enabled && it.cancelledAtMillis == null }
                    val pending = port.getRecurringOccurrences().filter { it.status == RecurringOccurrenceStatus.PENDING }
                    val billLines = activeBills.map { b ->
                        val amt = if (b.variableAmount) "可变金额" else FormatUtils.formatYuan(b.amountCents)
                        "• ${b.title}（${b.cycle.label}，$amt）"
                    }
                    val dueLines = pending.map { o ->
                        val amt = if (o.amountCents > 0L) FormatUtils.formatYuan(o.amountCents) else "待填金额"
                        "• [待确认] ${o.title}（${o.periodKey}，$amt）"
                    }
                    val summary = buildString {
                        append("生效规则（${activeBills.size} 条）：")
                        if (billLines.isEmpty()) append("无") else append("\n").append(billLines.joinToString("\n"))
                        append("\n待确认预期（${pending.size} 笔）：")
                        if (dueLines.isEmpty()) append("无") else append("\n").append(dueLines.joinToString("\n"))
                    }
                    succeeded(
                        command = command,
                        message = "当前有 ${activeBills.size} 条生效周期规则，${pending.size} 笔待确认预期",
                        dataSummary = summary
                    )
                }

                RecurringToolAction.CREATE -> handleCreateRecurring(port, command, now)
                RecurringToolAction.CONFIRM_DUE -> handleConfirmDueRecurring(port, command, now)
                RecurringToolAction.SKIP_DUE -> handleSkipDueRecurring(port, command, now)
                RecurringToolAction.CANCEL -> handleCancelRecurring(port, command, now)
            }
        }
        return if (command.action == RecurringToolAction.LIST) {
            runSafely(command, body)
        } else {
            runIdempotentWrite(session, command, body)
        }
    }

    private suspend fun handleCreateRecurring(
        port: ProjectCapabilityPort,
        command: ManageRecurringCommand,
        now: Long
    ): LedgerToolResult {
        val name = command.name.trim()
        if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "周期账单名称不能为空。")
        val fixedAmountCents = command.amountCents
        if (!command.variableAmount && (fixedAmountCents == null || fixedAmountCents <= 0L)) {
            return rejected(command, "INVALID_ARGUMENT", "固定金额周期账单需提供大于 0 的金额。")
        }
        val (cycle, interval) = parseRecurringCycle(command.frequency, command.intervalDays)
            ?: return rejected(
                command,
                "INVALID_ARGUMENT",
                "不支持的周期频率「${command.frequency}」，可选：DAILY / WEEKLY / MONTHLY / QUARTERLY / YEARLY / CUSTOM_DAYS（或提供正整数 intervalDays）。"
            )
        val categories = port.getAllCategories().filterNot {
            it.isArchived || PendingCategories.isPendingCategoryId(it.id)
        }
        val expenseCategories = categories.filter { it.rootType == RootType.EXPENSE }
        val categoryId = if (command.categoryName.isNotBlank()) {
            val cn = command.categoryName.trim()
            val matched = resolveUniqueByName(expenseCategories, cn) { it.name }
                ?: return ambiguousOrNotFound(
                    command,
                    "分类",
                    cn,
                    expenseCategories.filter { it.name.contains(cn, ignoreCase = true) }.map { it.name }
                )
            matched.id
        } else {
            PendingCategories.idFor(RootType.EXPENSE)
        }
        val defaultLedgerId = port.getAllLedgers().filterNot { it.isArchived }
            .firstOrNull { it.isDefault }?.id
        val rule = RecurringBillEntity(
            title = name,
            rootType = RootType.EXPENSE,
            amountCents = if (command.variableAmount) 0L else command.amountCents!!,
            categoryId = categoryId,
            merchant = name,
            note = command.note.trim(),
            ledgerId = defaultLedgerId,
            cycle = cycle,
            intervalCount = interval,
            startAtMillis = now,
            variableAmount = command.variableAmount,
            accountLabel = command.accountLabel.trim()
        )
        val ruleId = port.saveRecurringBill(rule, now)
        val amtLabel = if (command.variableAmount) "可变金额" else FormatUtils.formatYuan(rule.amountCents)
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("recurring_bill", ruleId.toString(), null, null, "新建周期账单「$name」")),
            message = "已创建周期账单「$name」（${cycle.label}，$amtLabel）"
        )
    }

    private suspend fun handleConfirmDueRecurring(
        port: ProjectCapabilityPort,
        command: ManageRecurringCommand,
        now: Long
    ): LedgerToolResult {
        port.generateDueRecurringOccurrences(now, zoneId())
        val billsById = port.getRecurringBills().associateBy { it.id }
        val pending = port.getRecurringOccurrences().filter { it.status == RecurringOccurrenceStatus.PENDING }
        val target = resolvePendingOccurrence(pending, billsById, command.name, command.accountLabel)
            ?: return rejected(
                command,
                "NOT_FOUND_OR_AMBIGUOUS",
                if (pending.isEmpty()) "当前没有待确认的周期账单预期。"
                else "未能唯一匹配待确认周期账单「${command.name}」，请指定具体名称。"
            )
        val rule = billsById[target.ruleId]
        val actualCents = if (rule?.variableAmount == true) command.amountCents else null
        val txId = port.confirmRecurringOccurrence(target.id, now, actualCents)
        val finalAmt = actualCents ?: target.amountCents
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("recurring_occurrence", target.id.toString(), "PENDING", "CONFIRMED", "确认入账 tx#$txId")),
            message = "已确认周期账单「${target.title}」（${target.periodKey}，${FormatUtils.formatYuan(finalAmt)}）入账"
        )
    }

    private suspend fun handleSkipDueRecurring(
        port: ProjectCapabilityPort,
        command: ManageRecurringCommand,
        now: Long
    ): LedgerToolResult {
        port.generateDueRecurringOccurrences(now, zoneId())
        val billsById = port.getRecurringBills().associateBy { it.id }
        val pending = port.getRecurringOccurrences().filter { it.status == RecurringOccurrenceStatus.PENDING }
        val target = resolvePendingOccurrence(pending, billsById, command.name, command.accountLabel)
            ?: return rejected(
                command,
                "NOT_FOUND_OR_AMBIGUOUS",
                if (pending.isEmpty()) "当前没有待确认的周期账单预期。"
                else "未能唯一匹配要跳过的周期账单「${command.name}」，请指定具体名称。"
            )
        port.skipRecurringOccurrence(target.id, now)
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("recurring_occurrence", target.id.toString(), "PENDING", "SKIPPED", "跳过本期预期")),
            message = "已跳过本期周期账单「${target.title}」（${target.periodKey}）"
        )
    }

    private suspend fun handleCancelRecurring(
        port: ProjectCapabilityPort,
        command: ManageRecurringCommand,
        now: Long
    ): LedgerToolResult {
        val activeBills = port.getRecurringBills().filter { it.enabled && it.cancelledAtMillis == null }
        val name = command.name.trim()
        if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要取消的周期账单名称。")
        val pool = if (command.accountLabel.isNotBlank()) {
            activeBills.filter { it.accountLabel.equals(command.accountLabel.trim(), ignoreCase = true) }
                .ifEmpty { activeBills }
        } else activeBills
        val rule = resolveUniqueByName(pool, name) { it.title }
            ?: return ambiguousOrNotFound(command, "周期账单", name, pool.filter { it.title.contains(name, ignoreCase = true) }.map { it.title })
        val scopeKey = "recurring_rule:${rule.id}"
        val confirmationId = command.confirmationId
        if (confirmationId == null) {
            val pendingCount = port.getRecurringOccurrences()
                .count { it.ruleId == rule.id && it.status == RecurringOccurrenceStatus.PENDING }
            val challenge = confirmationGate.issueConfirmation(
                tool = command.tool,
                scopeKey = scopeKey,
                title = "取消周期账单规则",
                summary = "将停用周期规则「${rule.title}」（${rule.cycle.label}）并取消 $pendingCount 笔待确认预期，已入账历史流水保持不变。",
                affectedCount = pendingCount.coerceAtLeast(1)
            )
            return LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.REQUIRES_CONFIRMATION,
                confirmation = challenge,
                message = "取消周期账单规则不可逆，需要用户在原生弹窗中二次确认。"
            )
        }
        if (!confirmationGate.consumeConfirmation(confirmationId, command.tool, scopeKey)) {
            return rejected(command, "INVALID_CONFIRMATION", "确认凭证无效、已过期或与当前取消对象不匹配。")
        }
        port.cancelRecurringBill(rule.id, now)
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("recurring_bill", rule.id.toString(), "ENABLED", "CANCELLED", "取消周期规则「${rule.title}」")),
            message = "已取消周期账单规则「${rule.title}」"
        )
    }

    // === 4. 常用记账模板管理 ===

    suspend fun executeTemplate(
        session: LedgerHarnessSession,
        command: ManageTemplateCommand
    ): LedgerToolResult {
        val port = gateway.capabilityPort ?: return unavailable(command)
        return when (command.action) {
            TemplateToolAction.LIST -> runSafely(command) {
                val templates = port.getTemplates()
                val cats = port.getAllCategories().associateBy { it.id }
                val summary = if (templates.isEmpty()) {
                    "暂无常用记账模板"
                } else {
                    templates.joinToString("\n") { t ->
                        val catName = cats[t.categoryId]?.name ?: PendingCategories.NAME
                        "• ${t.name}：${t.rootType.label} ${FormatUtils.formatYuan(t.amountCents)} · $catName（已用 ${t.useCount} 次）"
                    }
                }
                succeeded(
                    command = command,
                    message = "共查询到 ${templates.size} 个常用模板",
                    dataSummary = summary
                )
            }

            TemplateToolAction.CREATE -> runIdempotentWrite(session, command) {
                handleCreateTemplate(port, command)
            }

            TemplateToolAction.APPLY -> runTemplateApply(session, command) { now ->
                val name = command.name.trim()
                if (name.isEmpty()) {
                    return@runTemplateApply TemplateApplyPreparation.Rejected(
                        rejected(command, "INVALID_ARGUMENT", "请提供要使用的模板名称。")
                    )
                }
                val templates = port.getTemplates()
                val tpl = resolveUniqueByName(templates, name) { it.name }
                    ?: return@runTemplateApply TemplateApplyPreparation.Rejected(
                        ambiguousOrNotFound(
                            command,
                            "模板",
                            name,
                            templates.filter { it.name.contains(name, ignoreCase = true) }.map { it.name }
                        )
                    )
                val amount = command.amountCents?.takeIf { it > 0L } ?: tpl.amountCents
                val payload = TransactionCreatePayload(
                    rootKind = tpl.rootType.toLedgerRootKind(),
                    amountCents = amount,
                    occurredAtMillis = now,
                    timePrecision = LedgerTimePrecision.MINUTE,
                    categoryId = tpl.categoryId.takeUnless { PendingCategories.isPendingCategoryId(it) },
                    merchant = command.merchant.trim().ifBlank { tpl.merchant.ifBlank { tpl.name } },
                    note = command.note.trim().ifBlank { tpl.note },
                    ledgerIds = listOfNotNull(tpl.ledgerId),
                    paymentAccountId = tpl.paymentAccountId,
                    platformId = tpl.platformId,
                    personId = tpl.personId
                )
                TemplateApplyPreparation.Ready(
                    draftId = "tpl_${tpl.id}_${command.operationId}",
                    payload = payload,
                    successMessage = "已按模板「${tpl.name}」记账 ${FormatUtils.formatYuan(amount)}",
                    onAfterPersist = { port.markTemplateUsed(tpl.id) }
                )
            }

            TemplateToolAction.DELETE -> runIdempotentWrite(session, command) {
                handleDeleteTemplate(port, command)
            }
        }
    }

    private suspend fun handleCreateTemplate(
        port: ProjectCapabilityPort,
        command: ManageTemplateCommand
    ): LedgerToolResult {
        val name = command.name.trim()
        val amount = command.amountCents
        if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "模板名称不能为空。")
        if (amount == null || amount <= 0L) {
            return rejected(command, "INVALID_ARGUMENT", "模板金额必须大于 0。")
        }
        val rootType = command.rootKind.toEntityRootType()
        val categories = port.getAllCategories().filterNot {
            it.isArchived || PendingCategories.isPendingCategoryId(it.id)
        }
        val scopedCategories = categories.filter { it.rootType == rootType }
        val categoryId = if (command.categoryName.isNotBlank()) {
            val cn = command.categoryName.trim()
            val matched = resolveUniqueByName(scopedCategories, cn) { it.name }
                ?: return ambiguousOrNotFound(
                    command,
                    "分类",
                    cn,
                    scopedCategories.filter { it.name.contains(cn, ignoreCase = true) }.map { it.name }
                )
            matched.id
        } else {
            PendingCategories.idFor(rootType)
        }
        val accountId = command.accountName.trim().takeIf { it.isNotEmpty() }?.let { an ->
            resolveUniqueByName(port.getAllAccounts().filterNot { it.isArchived }, an) { it.name }?.id
        }
        val ledgerId = port.getAllLedgers().filterNot { it.isArchived }.firstOrNull { it.isDefault }?.id
        val savedId = port.saveTemplate(
            TemplateEntity(
                name = name,
                rootType = rootType,
                amountCents = amount,
                categoryId = categoryId,
                merchant = command.merchant.trim().ifBlank { name },
                paymentAccountId = accountId,
                note = command.note.trim(),
                ledgerId = ledgerId,
                createdAtMillis = clock()
            )
        )
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("template", savedId.toString(), null, null, "新建模板「$name」")),
            message = "已创建常用模板「$name」（${FormatUtils.formatYuan(amount)}）"
        )
    }

    private suspend fun handleDeleteTemplate(
        port: ProjectCapabilityPort,
        command: ManageTemplateCommand
    ): LedgerToolResult {
        val templates = port.getTemplates()
        val name = command.name.trim()
        if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要删除的模板名称。")
        val tpl = resolveUniqueByName(templates, name) { it.name }
            ?: return ambiguousOrNotFound(command, "模板", name, templates.filter { it.name.contains(name, ignoreCase = true) }.map { it.name })
        val scopeKey = "template:${tpl.id}"
        val confirmationId = command.confirmationId
        if (confirmationId == null) {
            val challenge = confirmationGate.issueConfirmation(
                tool = command.tool,
                scopeKey = scopeKey,
                title = "删除常用模板",
                summary = "将永久删除模板「${tpl.name}」（${FormatUtils.formatYuan(tpl.amountCents)}），不影响已记账单。",
                affectedCount = 1
            )
            return LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.REQUIRES_CONFIRMATION,
                confirmation = challenge,
                message = "删除常用模板不可逆，需要用户在原生弹窗中二次确认。"
            )
        }
        if (!confirmationGate.consumeConfirmation(confirmationId, command.tool, scopeKey)) {
            return rejected(command, "INVALID_CONFIRMATION", "确认凭证无效、已过期或与当前删除模板不匹配。")
        }
        port.deleteTemplate(tpl.id)
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("template", tpl.id.toString(), tpl.name, null, "删除模板「${tpl.name}」")),
            message = "已删除常用模板「${tpl.name}」"
        )
    }

    // === 5. AA 活动账单元管理 ===

    suspend fun executeEvent(
        session: LedgerHarnessSession,
        command: ManageEventCommand
    ): LedgerToolResult {
        val port = gateway.capabilityPort ?: return unavailable(command)
        val body: suspend () -> LedgerToolResult = {
            val now = clock()
            val activeEvents = port.getAllEventsWithDetails().filter { it.event.deletedAtMillis == null }
            when (command.action) {
                EventToolAction.LIST -> {
                    if (activeEvents.isEmpty()) {
                        succeeded(command, message = "暂无 AA 活动记录", dataSummary = "当前没有进行中或历史活动")
                    } else {
                        val lines = activeEvents.take(15).map { ev ->
                            val date = FormatUtils.formatShortDate(ev.event.occurredAtMillis)
                            val selfExpense = EventAccounting.selfExpenseCents(ev)
                            val open = EventAccounting.computeBalances(ev).filter { it.openCents > 0L }
                            val openStr = if (open.isEmpty()) {
                                "已全部结清"
                            } else {
                                open.joinToString("、") { b ->
                                    "${b.direction.label}${b.participantName} ${FormatUtils.formatYuan(b.openCents)}"
                                }
                            }
                            "• $date ${ev.event.title}（${ev.participants.size} 人，我的支出 ${FormatUtils.formatYuan(selfExpense)}；$openStr）"
                        }
                        succeeded(
                            command = command,
                            message = "共查询到 ${activeEvents.size} 个 AA 活动",
                            dataSummary = lines.joinToString("\n")
                        )
                    }
                }

                EventToolAction.CREATE -> handleCreateEvent(port, command, now)
                EventToolAction.SETTLE -> handleSettleEvent(port, command, activeEvents, now)
                EventToolAction.DELETE -> handleDeleteEvent(port, command, activeEvents)
            }
        }
        return if (command.action == EventToolAction.LIST) {
            runSafely(command, body)
        } else {
            runIdempotentWrite(session, command, body)
        }
    }

    private suspend fun handleCreateEvent(
        port: ProjectCapabilityPort,
        command: ManageEventCommand,
        now: Long
    ): LedgerToolResult {
        val title = command.title.trim()
        val amount = command.amountCents
        if (title.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "活动标题不能为空。")
        if (amount == null || amount <= 0L) {
            return rejected(command, "INVALID_ARGUMENT", "活动总金额必须大于 0。")
        }
        val rawNames = command.participants.map { it.trim() }.filter { it.isNotEmpty() }.distinct().toMutableList()
        if ("我" !in rawNames) rawNames.add(0, "我")
        val payerName = command.payerName.trim().ifBlank { "我" }
        if (payerName !in rawNames) rawNames.add(payerName)
        if (rawNames.size !in EventSplitCalculator.MIN_PARTICIPANTS..EventSplitCalculator.MAX_PARTICIPANTS) {
            return rejected(command, "INVALID_ARGUMENT", "参与人数需在 1-20 人之间。")
        }
        val participantDrafts = rawNames.map { n ->
            EventParticipantDraft(name = n, isSelf = (n == "我"))
        }
        val payerIndex = participantDrafts.indexOfFirst { it.name == payerName }.coerceAtLeast(0)
        val shares = EventSplitCalculator.splitEqual(amount, participantDrafts.size)

        val activeCategories = port.getAllCategories().filterNot {
            it.isArchived || PendingCategories.isPendingCategoryId(it.id)
        }
        val expenseCats = activeCategories.filter { it.rootType == RootType.EXPENSE }
        val categoryId = command.categoryName.trim().takeIf { it.isNotEmpty() }?.let { cn ->
            resolveUniqueByName(expenseCats, cn) { it.name }?.id
        } ?: expenseCats.firstOrNull { it.parentId != null }?.id
            ?: expenseCats.firstOrNull()?.id
            ?: return rejected(command, "NO_EXPENSE_CATEGORY", "当前缺少可用支出分类，无法创建 AA 活动。")

        val defaultLedgerIds = listOfNotNull(
            port.getAllLedgers().filterNot { it.isArchived }.firstOrNull { it.isDefault }?.id
                ?: port.getAllLedgers().filterNot { it.isArchived }.firstOrNull()?.id
        )
        val selfAccountId = port.getAllAccounts().filterNot { it.isArchived }.firstOrNull()?.id
        val occurredAt = parseOptionalIsoDate(command.occurredDateIso, now)

        val draft = EventDraft(
            sourceDraftId = "harness_event_${command.operationId}",
            title = title,
            occurredAtMillis = occurredAt,
            ledgerIds = defaultLedgerIds,
            participants = participantDrafts,
            items = listOf(
                EventItemDraft(
                    categoryId = categoryId,
                    title = title,
                    totalCents = amount,
                    payerIndex = payerIndex,
                    shares = shares
                )
            ),
            selfPaymentAccountId = selfAccountId
        )
        val eventId = port.saveEvent(draft, now)
        val splitDesc = participantDrafts.indices.joinToString("、") { i ->
            "${participantDrafts[i].name} ${FormatUtils.formatYuan(shares[i])}"
        }
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("event", eventId.toString(), null, null, "新建 AA 活动「$title」")),
            message = "已创建 AA 活动「$title」（总额 ${FormatUtils.formatYuan(amount)}，由 $payerName 垫付）",
            dataSummary = "分摊明细：$splitDesc"
        )
    }

    private suspend fun handleSettleEvent(
        port: ProjectCapabilityPort,
        command: ManageEventCommand,
        activeEvents: List<EventWithDetails>,
        now: Long
    ): LedgerToolResult {
        val event = if (command.title.isNotBlank()) {
            resolveUniqueByName(activeEvents, command.title.trim()) { it.event.title }
        } else {
            val withOpen = activeEvents.filter { ev ->
                EventAccounting.computeBalances(ev).any { it.openCents > 0L }
            }
            withOpen.singleOrNull()
        } ?: return rejected(
            command,
            "NOT_FOUND_OR_AMBIGUOUS",
            "未能唯一确定要结算的 AA 活动，请提供具体活动名称。"
        )
        val openBalances = EventAccounting.computeBalances(event).filter { it.openCents > 0L }
        if (openBalances.isEmpty()) {
            return rejected(command, "ALREADY_SETTLED", "活动「${event.event.title}」的往来已全部结清。")
        }
        val balance = if (command.counterpartName.isNotBlank()) {
            resolveUniqueByName(openBalances, command.counterpartName.trim()) { it.participantName }
        } else {
            openBalances.singleOrNull()
        } ?: return rejected(
            command,
            "COUNTERPART_AMBIGUOUS",
            "未能唯一确定结算对象，当前未结清：${openBalances.joinToString("、") { "${it.participantName}(${FormatUtils.formatYuan(it.openCents)})" }}"
        )
        val settleCents = command.settleAmountCents?.takeIf { it > 0L } ?: balance.openCents
        val accountId = port.getAllAccounts().filterNot { it.isArchived }.firstOrNull()?.id
            ?: return rejected(command, "NO_ACCOUNT", "缺少可用收/付款账户，请先新增支付账户。")
        val txId = port.settleEventBalance(
            eventId = event.event.id,
            participantId = balance.participantId,
            amountCents = settleCents,
            accountId = accountId,
            occurredAtMillis = parseOptionalIsoDate(command.occurredDateIso, now),
            note = "",
            nowMillis = now
        )
        val dirWord = if (balance.direction == EventBalanceDirection.PAYABLE) "付款结算给" else "收到回款自"
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("event_settlement", txId.toString(), null, null, "活动「${event.event.title}」结算")),
            message = "已登记活动「${event.event.title}」$dirWord${balance.participantName} ${FormatUtils.formatYuan(settleCents)}"
        )
    }

    private suspend fun handleDeleteEvent(
        port: ProjectCapabilityPort,
        command: ManageEventCommand,
        activeEvents: List<EventWithDetails>
    ): LedgerToolResult {
        val title = command.title.trim()
        if (title.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供要删除的活动名称。")
        val event = resolveUniqueByName(activeEvents, title) { it.event.title }
            ?: return ambiguousOrNotFound(command, "AA 活动", title, activeEvents.filter { it.event.title.contains(title, ignoreCase = true) }.map { it.event.title })
        val openBalances = EventAccounting.computeBalances(event).filter { it.openCents > 0L }
        val needsConfirmation = openBalances.isNotEmpty() || command.waiveUnsettled
        if (needsConfirmation) {
            val scopeKey = "event_delete:${event.event.id}"
            val confirmationId = command.confirmationId
            if (confirmationId == null) {
                val openDesc = if (openBalances.isNotEmpty()) {
                    "仍有 ${openBalances.size} 笔未结清往来（${openBalances.joinToString("、") { "${it.direction.label}${it.participantName} ${FormatUtils.formatYuan(it.openCents)}" }}）"
                } else {
                    "已标记放弃未结清往来"
                }
                val challenge = confirmationGate.issueConfirmation(
                    tool = command.tool,
                    scopeKey = scopeKey,
                    title = "删除未结清 AA 活动",
                    summary = "活动「${event.event.title}」$openDesc，确认删除将放弃未结清往来并将活动及关联子账单移入回收站。",
                    affectedCount = openBalances.size.coerceAtLeast(1)
                )
                return LedgerToolResult(
                    operationId = command.operationId,
                    tool = command.tool,
                    status = LedgerToolStatus.REQUIRES_CONFIRMATION,
                    confirmation = challenge,
                    message = "该 AA 活动存在未结清往来，删除需要用户在原生弹窗中二次确认。"
                )
            }
            if (!confirmationGate.consumeConfirmation(confirmationId, command.tool, scopeKey)) {
                return rejected(command, "INVALID_CONFIRMATION", "确认凭证无效、已过期或与当前删除活动不匹配。")
            }
            port.deleteEvent(event.event.id, waiveUnsettled = true)
        } else {
            port.deleteEvent(event.event.id, waiveUnsettled = false)
        }
        return succeeded(
            command = command,
            changes = listOf(LedgerChange("event", event.event.id.toString(), event.event.title, "trashed", "移入回收站")),
            message = "已将 AA 活动「${event.event.title}」移入 30 天回收站"
        )
    }

    // === 6. 本地记账习惯 / 个人词典管理 ===

    suspend fun executeMemory(
        session: LedgerHarnessSession,
        command: ManageMemoryCommand
    ): LedgerToolResult {
        val port = gateway.capabilityPort ?: return unavailable(command)
        return runIdempotentWrite(session, command) {
            val parsed = MemoryCommandParser.parse(command.instruction)
                ?: return@runIdempotentWrite rejected(
                    command,
                    "UNRECOGNIZED_MEMORY_COMMAND",
                    "未识别为有效的本地习惯或词典指令，例如「以后瑞幸都归到奶茶咖啡」或「忘掉瑞幸的分类习惯」。"
                )
            val memResult = MemoryCommandExecutor.execute(
                command = parsed,
                repo = port.memoryGateway,
                categories = port.getAllCategories(),
                ledgers = port.getAllLedgers(),
                platforms = port.getAllPlatforms(),
                accounts = port.getAllAccounts()
            )
            if (parsed is MemoryCommand.RejectedHighRisk) {
                return@runIdempotentWrite rejected(command, "HIGH_RISK_MEMORY_REJECTED", memResult.replyText)
            }
            if (memResult.undoSnapshot != null) {
                succeeded(
                    command = command,
                    changes = listOf(
                        LedgerChange(
                            entityType = "memory",
                            entityId = memResult.subject ?: "memory",
                            beforeDigest = null,
                            afterDigest = null,
                            summary = memResult.summary
                        )
                    ),
                    message = memResult.replyText,
                    dataSummary = memResult.summary
                )
            } else if (memResult.summary.contains("已存在")) {
                succeeded(
                    command = command,
                    message = memResult.replyText,
                    dataSummary = memResult.summary
                )
            } else {
                rejected(command, "MEMORY_NOT_APPLIED", memResult.replyText)
            }
        }
    }

    // === 7. 创建本地加密安全检查点 ===

    suspend fun executeCreateCheckpoint(
        session: LedgerHarnessSession,
        command: CreateCheckpointCommand
    ): LedgerToolResult {
        val port = gateway.capabilityPort ?: return unavailable(command)
        return runIdempotentWrite(session, command) {
            val info = port.createSafetyCheckpoint(command.label.trim())
            LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.SUCCEEDED,
                changes = listOf(
                    LedgerChange(
                        entityType = "checkpoint",
                        entityId = info.fileName,
                        beforeDigest = null,
                        afterDigest = null,
                        summary = "创建加密安全检查点「${command.label.trim()}」"
                    )
                ),
                checkpointId = info.fileName,
                message = "已创建本地加密安全检查点「${command.label.trim()}」",
                dataSummary = "快照文件：${info.fileName}（${info.sizeBytes} 字节）"
            )
        }
    }

    // === 8. 账本结构自检 ===

    suspend fun executeRunSelfCheck(command: RunSelfCheckCommand): LedgerToolResult {
        val port = gateway.capabilityPort ?: return unavailable(command)
        return runSafely(command) {
            val report = port.runLedgerSelfCheck()
            if (report.isClean) {
                succeeded(
                    command = command,
                    message = "账本自检通过：共检查 ${report.checkedCount} 笔流水，未发现结构异常。",
                    dataSummary = "检查总数：${report.checkedCount}；异常数：0"
                )
            } else {
                val lines = report.anomalies.take(15).map { a ->
                    "[${a.severity.name}] #${a.transactionId} ${a.code}：${a.message}"
                }
                val extra = if (report.anomalies.size > 15) "\n… 另有 ${report.anomalies.size - 15} 项异常" else ""
                succeeded(
                    command = command,
                    message = "账本自检完成：共检查 ${report.checkedCount} 笔流水，发现 ${report.anomalies.size} 项异常。",
                    dataSummary = "检查总数：${report.checkedCount}；异常数：${report.anomalies.size}\n" + lines.joinToString("\n") + extra
                )
            }
        }
    }

    // === 9. 跨来源对账（纯只读诊断，不擅自合并或删单） ===

    suspend fun executeReconcile(command: ReconcileCommand): LedgerToolResult {
        return runSafely(command) {
            val targetRows = command.sourceStableIds.distinct()
                .mapNotNull { gateway.getTransactionWithDetailsByStableId(it) }
                .filter { it.transaction.deletedAtMillis == null }
            if (targetRows.isEmpty()) {
                return@runSafely rejected(command, "NOT_FOUND", "未找到指定的有效账单，无法执行对账。")
            }
            val minTime = targetRows.minOf { it.transaction.occurredAtMillis } - 86_400_000L
            val maxTime = targetRows.maxOf { it.transaction.occurredAtMillis } + 86_400_000L
            val nearbyRows = gateway.getTransactionsInRange(minTime, maxTime)
                .filter { it.transaction.deletedAtMillis == null }
            val merged = LinkedHashMap<Long, TransactionWithDetails>()
            nearbyRows.forEach { merged[it.transaction.id] = it }
            targetRows.forEach { merged[it.transaction.id] = it }

            val categories = gateway.getAllCategories().associateBy { it.id }
            val entries = merged.values.map { details -> toReconciliationEntry(details, categories) }
            val result = CrossSourceReconciler.reconcile(entries, zoneId = zoneId().id)
            val targetKeySet = targetRows.map { "tx:${it.transaction.stableId}" }.toSet()
            val relevantMatches = result.matches.filter { m -> m.keys.any { it in targetKeySet } }

            if (relevantMatches.isEmpty()) {
                succeeded(
                    command = command,
                    message = "对账完成：检查 ${targetRows.size} 笔指定账单（比对附近 ${entries.size} 笔），未发现重复或冲突。",
                    dataSummary = "重复组数：0；唯一记录：${targetRows.size} 笔"
                )
            } else {
                val lines = relevantMatches.mapIndexed { idx, m ->
                    val kind = if (m.exact) "高置信重复" else "疑似重复"
                    val conflictDesc = if (m.conflicts.isNotEmpty()) {
                        "；冲突：${m.conflicts.joinToString(" / ") { it.message }}"
                    } else ""
                    "${idx + 1}. [$kind] ${m.keys.joinToString(" ↔ ")}（${m.reason}$conflictDesc）"
                }
                succeeded(
                    command = command,
                    message = "对账完成：发现 ${relevantMatches.size} 组疑似/精确重复账单，请核对后决定是否清理。",
                    dataSummary = lines.joinToString("\n")
                )
            }
        }
    }

    // === 内部辅助 ===

    private suspend fun findAmortizationItem(
        port: ProjectCapabilityPort,
        command: ManageAssetCommand
    ): AmortizationItemEntity? {
        val name = command.name.trim()
        if (name.isEmpty()) return null
        val all = port.getAmortizationItems()
        val scoped = if (command.accountLabel.isNotBlank()) {
            all.filter { it.accountLabel.equals(command.accountLabel.trim(), ignoreCase = true) }
                .ifEmpty { all }
        } else all
        return resolveUniqueByName(scoped, name) { it.name }
    }

    private fun resolveUniqueAccount(
        accounts: List<PaymentAccountEntity>,
        selector: String,
        lastFour: String
    ): PaymentAccountEntity? {
        val trimmed = selector.trim()
        val exact = accounts.filter {
            (trimmed.isNotEmpty() && it.name.equals(trimmed, ignoreCase = true)) ||
                (lastFour.isNotBlank() && it.lastFour == lastFour) ||
                (trimmed.isNotEmpty() && it.lastFour == trimmed)
        }
        return exact.singleOrNull()
    }

    private suspend fun notFoundOrAmbiguousItem(
        port: ProjectCapabilityPort,
        command: ManageAssetCommand
    ): LedgerToolResult {
        val name = command.name.trim()
        if (name.isEmpty()) return rejected(command, "INVALID_ARGUMENT", "请提供物品/订阅名称。")
        val hits = port.getAmortizationItems()
            .filter { it.name.contains(name, ignoreCase = true) }
            .map { item ->
                if (item.accountLabel.isNotBlank()) "${item.name}(${item.accountLabel})" else item.name
            }
        return ambiguousOrNotFound(command, "物品/订阅", name, hits)
    }

    private fun resolvePendingOccurrence(
        pending: List<RecurringOccurrenceEntity>,
        billsById: Map<Long, RecurringBillEntity>,
        name: String,
        accountLabel: String
    ): RecurringOccurrenceEntity? {
        if (pending.isEmpty()) return null
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return pending.singleOrNull()
        val scoped = if (accountLabel.isNotBlank()) {
            pending.filter { occ ->
                billsById[occ.ruleId]?.accountLabel.equals(accountLabel.trim(), ignoreCase = true)
            }.ifEmpty { pending }
        } else pending
        val exact = scoped.filter { occ ->
            occ.title.equals(trimmedName, ignoreCase = true) ||
                billsById[occ.ruleId]?.title.equals(trimmedName, ignoreCase = true)
        }
        if (exact.size == 1) return exact.single()
        if (exact.size > 1) return null
        val contains = scoped.filter { occ ->
            occ.title.contains(trimmedName, ignoreCase = true) ||
                (billsById[occ.ruleId]?.title?.contains(trimmedName, ignoreCase = true) == true)
        }
        return contains.singleOrNull()
    }

    private fun <T> resolveUniqueByName(
        items: List<T>,
        query: String,
        selector: (T) -> String
    ): T? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        val exact = items.filter { selector(it).trim().equals(trimmed, ignoreCase = true) }
        if (exact.size == 1) return exact.single()
        if (exact.size > 1) return null
        val partial = items.filter { selector(it).trim().contains(trimmed, ignoreCase = true) }
        return partial.singleOrNull()
    }

    private fun ambiguousOrNotFound(
        command: LedgerToolCommand,
        kindLabel: String,
        name: String,
        candidates: List<String>
    ): LedgerToolResult = if (candidates.size > 1) {
        rejected(
            command,
            "AMBIGUOUS_TARGET",
            "「$name」匹配到多个$kindLabel：${candidates.take(6).joinToString("、")}，请指定更准确的名称。"
        )
    } else {
        rejected(command, "NOT_FOUND", "未找到名为「$name」的$kindLabel。")
    }

    private fun toReconciliationEntry(
        details: TransactionWithDetails,
        categories: Map<Long, CategoryEntity>
    ): ReconciliationEntry {
        val tx = details.transaction
        val source = when {
            tx.sourceDraftId?.startsWith("a11y_") == true -> DraftSource.ACCESSIBILITY
            tx.sourceDraftId?.startsWith("notif_") == true -> DraftSource.NOTIFICATION
            tx.sourceDraftId?.startsWith("recurring:") == true -> DraftSource.RECURRING
            tx.sourceDraftId?.startsWith("tpl_") == true -> DraftSource.TEMPLATE
            tx.createdByAi -> DraftSource.AI_TEXT
            else -> DraftSource.MANUAL
        }
        return ReconciliationEntry(
            key = "tx:${tx.stableId}",
            source = source,
            sourceRef = tx.orderRef ?: CrossSourceReconciler.extractOrderRef(tx.note),
            occurredAtMillis = tx.occurredAtMillis,
            hasExplicitTime = tx.paymentTimeMillis != null || (tx.occurredAtMillis % 60_000L != 0L),
            amountCents = tx.amountCents,
            direction = tx.offsetKind?.name ?: tx.rootType.name,
            merchant = tx.merchant,
            categoryKey = categories[tx.categoryId]?.name.orEmpty(),
            accountKey = tx.paymentAccountId?.toString().orEmpty(),
            note = tx.note,
            confirmed = true,
            ledgerId = details.ledgers.firstOrNull()?.id,
            paymentTimeMillis = tx.paymentTimeMillis,
            paymentMinuteOnly = tx.paymentMinuteOnly
        )
    }

    private suspend fun runSafely(
        command: LedgerToolCommand,
        block: suspend () -> LedgerToolResult
    ): LedgerToolResult = runCatchingCancellable {
        block()
    }.getOrElse { ex ->
        when (ex) {
            is IllegalArgumentException, is IllegalStateException -> rejected(
                command,
                "DOMAIN_REJECTED",
                ex.message?.takeIf { it.isNotBlank() } ?: "参数或当前状态不满足业务约束。"
            )
            else -> LedgerToolResult(
                operationId = command.operationId,
                tool = command.tool,
                status = LedgerToolStatus.FAILED,
                errorCode = "EXECUTION_FAILED",
                message = ex.message?.takeIf { it.isNotBlank() } ?: "工具执行失败。"
            )
        }
    }

    private fun unavailable(command: LedgerToolCommand): LedgerToolResult =
        rejected(command, "CAPABILITY_UNAVAILABLE", "当前执行环境未挂载项目能力端口：${command.tool.name}")

    private fun succeeded(
        command: LedgerToolCommand,
        changes: List<LedgerChange> = emptyList(),
        message: String? = null,
        dataSummary: String? = null
    ): LedgerToolResult = LedgerToolResult(
        operationId = command.operationId,
        tool = command.tool,
        status = LedgerToolStatus.SUCCEEDED,
        changes = changes,
        message = message,
        dataSummary = dataSummary
    )

    private fun rejected(
        command: LedgerToolCommand,
        errorCode: String,
        message: String
    ): LedgerToolResult = LedgerToolResult(
        operationId = command.operationId,
        tool = command.tool,
        status = LedgerToolStatus.REJECTED,
        errorCode = errorCode,
        message = message
    )

    companion object {
        private const val DEFAULT_COLOR_HEX = 0xFF1F6959L

        private val ambiguousAccountTypeRegex = Regex(
            """信用|银行|储蓄|借记|工行|招行|建行|农行|中行|交行|邮储|中信|光大|广发|浦发|民生|平安|兴业|华夏|万事达|mastercard|visa|维萨|运通|amex|jcb|银联|unionpay""",
            RegexOption.IGNORE_CASE
        )

        private fun LedgerRootKind.toEntityRootType(): RootType = when (this) {
            LedgerRootKind.EXPENSE -> RootType.EXPENSE
            LedgerRootKind.INCOME -> RootType.INCOME
            LedgerRootKind.EXCLUDED -> RootType.EXCLUDED
        }

        private fun RootType.toLedgerRootKind(): LedgerRootKind = when (this) {
            RootType.EXPENSE -> LedgerRootKind.EXPENSE
            RootType.INCOME -> LedgerRootKind.INCOME
            RootType.EXCLUDED -> LedgerRootKind.EXCLUDED
        }

        private fun inferUnambiguousAccountGroup(name: String): AccountGroupType = when {
            name.contains("花呗") || name.contains("白条") || name.contains("月付") ->
                AccountGroupType.CREDIT
            name.contains("现金") -> AccountGroupType.CASH
            name.contains("理财") || name.contains("基金") || name.contains("股票") || name.contains("余额宝") ->
                AccountGroupType.INVESTMENT
            name.contains("储值") || name.contains("校园卡") || name.contains("公交") || name.contains("饭卡") ->
                AccountGroupType.STORED_VALUE
            else -> AccountGroupType.E_WALLET
        }

        private fun inferNonLiabilityAccountGroup(name: String): AccountGroupType = when {
            name.contains("现金") -> AccountGroupType.CASH
            name.contains("理财") || name.contains("基金") || name.contains("股票") || name.contains("余额宝") ->
                AccountGroupType.INVESTMENT
            name.contains("储值") || name.contains("校园卡") || name.contains("公交") || name.contains("饭卡") ->
                AccountGroupType.STORED_VALUE
            ambiguousAccountTypeRegex.containsMatchIn(name) -> AccountGroupType.DEBIT_CARD
            else -> AccountGroupType.E_WALLET
        }

        private fun parseAmortizationType(raw: String): AmortizationItemType =
            when (raw.trim().uppercase(Locale.ROOT)) {
                "DURABLE_ASSET", "DURABLE", "ITEM", "ASSET", "大件", "耐用物" -> AmortizationItemType.DURABLE_ASSET
                else -> AmortizationItemType.SUBSCRIPTION
            }

        private fun parseAmortizationStatus(raw: String): AmortizationStatus? =
            when (raw.trim().uppercase(Locale.ROOT)) {
                "ACTIVE", "RUNNING", "ENABLED", "服役中", "订阅中", "启用", "恢复" -> AmortizationStatus.ACTIVE
                "IDLE", "PAUSED", "SUSPENDED", "闲置中", "暂停", "已暂停", "挂起" -> AmortizationStatus.IDLE
                "RETIRED", "STOPPED", "CANCELLED", "CANCELED", "INACTIVE", "DISABLED", "已退役", "已停用", "停用", "已结束" -> AmortizationStatus.RETIRED
                "SOLD", "已出二手", "已售", "已卖出" -> AmortizationStatus.SOLD
                else -> null
            }

        private fun formatCycleLabel(type: AmortizationItemType, cycleDays: Int): String =
            if (type == AmortizationItemType.DURABLE_ASSET) {
                when {
                    cycleDays % 365 == 0 -> "预期 ${cycleDays / 365} 年"
                    cycleDays % 30 == 0 -> "预期 ${cycleDays / 30} 个月"
                    else -> "预期 $cycleDays 天"
                }
            } else {
                when (cycleDays) {
                    7 -> "按周"
                    30, 31 -> "按月"
                    90, 91 -> "按季"
                    365, 366 -> "按年"
                    else -> "每 $cycleDays 天"
                }
            }

        private fun parseRecurringCycle(frequency: String, intervalDays: Int?): Pair<RecurringCycle, Int>? {
            if (intervalDays != null) {
                if (intervalDays <= 0) return null
                return RecurringCycle.CUSTOM_DAYS to intervalDays.coerceIn(1, 3660)
            }
            return when (frequency.trim().uppercase(Locale.ROOT)) {
                "", "MONTHLY", "每月", "按月" -> RecurringCycle.MONTHLY to 1
                "DAILY", "每天", "按天" -> RecurringCycle.DAILY to 1
                "WEEKLY", "每周", "按周" -> RecurringCycle.WEEKLY to 1
                "QUARTERLY", "每季", "按季" -> RecurringCycle.QUARTERLY to 1
                "YEARLY", "每年", "按年" -> RecurringCycle.YEARLY to 1
                "CUSTOM_DAYS" -> RecurringCycle.CUSTOM_DAYS to 30
                else -> null
            }
        }

        private fun parseOptionalIsoDate(isoDate: String?, fallbackMillis: Long): Long {
            val cleaned = isoDate?.trim().orEmpty()
            if (cleaned.isEmpty()) return fallbackMillis
            return FormatUtils.parseIsoDateKeepingTime(cleaned, fallbackMillis)
        }
    }
}

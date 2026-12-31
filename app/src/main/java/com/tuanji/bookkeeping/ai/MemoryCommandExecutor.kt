package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.repository.PersonalMemoryStore
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.MemoryCommand
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.components.displayLabel
import java.util.UUID

/** 本地记忆指令执行器所需的数据访问契约，便于仓储接入与纯 JVM 边界单测。 */
interface MemoryCommandGateway {
    suspend fun <T> memoryTransaction(block: suspend () -> T): T = block()
    suspend fun getMemorySettings(): MemorySettings
    suspend fun getAllMemoryRules(): List<PreferenceRule>
    suspend fun getAllMemoryAliases(): List<AliasEntry>
    suspend fun getAllMemoryEvidence(): List<EvidenceRecord>
    suspend fun saveMemoryRule(rule: PreferenceRule): Long
    suspend fun deleteMemoryRule(id: Long): Int
    suspend fun saveMemoryAlias(entry: AliasEntry): Long
    suspend fun deleteMemoryAlias(id: Long): Int
    suspend fun deleteMemoryEvidenceRecords(records: List<EvidenceRecord>)
    suspend fun restoreMemoryEvidenceRecords(records: List<EvidenceRecord>)
}

/** 一次对话自动修改本地记忆后的无损撤销快照，仅驻留内存，清除记忆/锁屏/恢复备份时清空。 */
data class MemoryUndoSnapshot(
    val token: String,
    val subject: String,
    val addedRuleIds: List<Long> = emptyList(),
    val restoredRules: List<PreferenceRule> = emptyList(),
    val addedAliasIds: List<Long> = emptyList(),
    val restoredAliases: List<AliasEntry> = emptyList(),
    val restoredEvidence: List<EvidenceRecord> = emptyList(),
    val expectedRules: Set<PreferenceRule> = emptySet(),
    val expectedAliases: Set<AliasEntry> = emptySet(),
    val expectedEvidence: Set<EvidenceRecord>? = null
)

data class MemoryCommandResult(
    val replyText: String,
    val summary: String,
    val subject: String? = null,
    val undoSnapshot: MemoryUndoSnapshot? = null
)

/**
 * 在本地安全执行 AI 对话中的自然语言记忆指令（写入/更新/删除/撤销）。
 * 严守 docs/design.md §4 边界：
 * - 纯本机执行，绝不外发到在线模型或进入提示词/历史上下文。
 * - 遵守启用偏好、暂停学习、分字段开关、关联人不自动预填、歧义不猜与有界容量。
 * - 暂停学习时拒绝新增/更新，但始终允许删除/忘记已有偏好。
 */
object MemoryCommandExecutor {

    private sealed interface TargetResolution {
        data class Unique(val field: MemoryField, val targetId: Long, val targetName: String, val direction: String?) : TargetResolution
        data class Ambiguous(val candidates: List<String>) : TargetResolution
        data object NotFound : TargetResolution
    }

    suspend fun execute(
        command: MemoryCommand,
        repo: MemoryCommandGateway,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>,
        fallbackSubject: String? = null
    ): MemoryCommandResult = repo.memoryTransaction {
        val result = when (command) {
            is MemoryCommand.RejectedHighRisk -> MemoryCommandResult(
                replyText = command.reason,
                summary = "已拒绝高危自动习惯"
            )
            is MemoryCommand.DeleteMemory -> executeDelete(command, repo, fallbackSubject)
            is MemoryCommand.UpsertPreference -> executeUpsert(
                command = command,
                repo = repo,
                categories = categories.filter { !it.isArchived && !PendingCategories.isPendingCategoryId(it.id) },
                ledgers = ledgers.filter { !it.isArchived },
                platforms = platforms.filter { !it.isArchived },
                accounts = accounts.filter { !it.isArchived }
            )
        }
        val undo = result.undoSnapshot ?: return@memoryTransaction result
        result.copy(undoSnapshot = undo.copy(
            expectedRules = repo.getAllMemoryRules().toSet(),
            expectedAliases = repo.getAllMemoryAliases().toSet(),
            expectedEvidence = if (undo.restoredEvidence.isEmpty()) null else repo.getAllMemoryEvidence().toSet()
        ))
    }

    private fun ambiguous() = MemoryCommandResult(
        "匹配到多个账本、规则或别名，未做修改。请在「我的 → 记账习惯」中选择具体条目。",
        "记忆对象不唯一"
    )

    private suspend fun executeUpsert(
        command: MemoryCommand.UpsertPreference,
        repo: MemoryCommandGateway,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>
    ): MemoryCommandResult {
        val settings = repo.getMemorySettings()
        if (!settings.preferencesEnabled) {
            return MemoryCommandResult(
                replyText = "当前已关闭「启用本地偏好」，未保存该习惯。如需启用，请前往「我的 → 记账习惯」。",
                summary = "本地偏好已关闭"
            )
        }
        if (settings.learningPaused) {
            return MemoryCommandResult(
                replyText = "当前处于「暂停学习」状态，未新增或修改本地习惯（忘记/删除已有习惯仍可直接说）。",
                summary = "已暂停学习"
            )
        }
        if (command.fieldHint == MemoryField.PERSON) {
            return MemoryCommandResult(
                replyText = "关联人仅支持推荐候选，不会自动预填，因此不支持设为自动习惯。",
                summary = "关联人不支持自动预填"
            )
        }

        val defaultLedgerId = ledgers.firstOrNull { it.isDefault }?.id ?: ledgers.firstOrNull()?.id
        val normalizedSubject = MemoryEngine.normalizeKey(command.subject)
            ?: return MemoryCommandResult("没看清要记住哪个商户或对象，可以这样说：「以后咖啡都记奶茶咖啡」。", "未识别对象")

        // 1. 显式别名指令直接走词典
        if (command.explicitAlias) {
            return upsertAlias(repo, command.subject, normalizedSubject, command.targetHint, defaultLedgerId)
        }

        // 2. 尝试匹配活跃目录（分类/账本/消费平台/支付账户）
        val resolution = resolveCatalogTarget(
            targetHint = command.targetHint,
            fieldHint = command.fieldHint,
            categories = categories,
            ledgers = ledgers,
            platforms = platforms,
            accounts = accounts
        )
        return when (resolution) {
            is TargetResolution.Ambiguous -> MemoryCommandResult(
                replyText = "「${command.targetHint}」对应多个候选项：${resolution.candidates.joinToString("、")}。为避免记错，请直接说明具体名称。",
                summary = "目标存在歧义，未自动写入"
            )
            TargetResolution.NotFound -> {
                if (command.preferAliasIfNoCatalogMatch) {
                    upsertAlias(repo, command.subject, normalizedSubject, command.targetHint, defaultLedgerId)
                } else {
                    val hintLabel = command.fieldHint?.displayLabel() ?: "分类、账本、平台或账户"
                    MemoryCommandResult(
                        replyText = "在现有$hintLabel 中没找到「${command.targetHint}」，未自动写入习惯。请先核对名称，或先在目录中新增后再说。",
                        summary = "未匹配到有效目录项"
                    )
                }
            }
            is TargetResolution.Unique -> {
                if (!settings.isFieldEnabled(resolution.field)) {
                    return MemoryCommandResult(
                        replyText = "当前未开启「${resolution.field.displayLabel()}学习」，未自动保存该习惯。可在「我的 → 记账习惯」中按需开启。",
                        summary = "${resolution.field.displayLabel()}学习未开启"
                    )
                }
                upsertRule(
                    repo = repo,
                    subjectRaw = command.subject,
                    subjectKey = normalizedSubject,
                    resolution = resolution,
                    defaultLedgerId = defaultLedgerId,
                    categories = categories,
                    ledgers = ledgers,
                    platforms = platforms,
                    accounts = accounts
                )
            }
        }
    }

    private suspend fun upsertAlias(
        repo: MemoryCommandGateway,
        subjectRaw: String,
        subjectKey: String,
        targetMerchant: String,
        defaultLedgerId: Long?
    ): MemoryCommandResult {
        val targetKey = MemoryEngine.normalizeKey(targetMerchant)
            ?: return MemoryCommandResult("目标商户名称不能为空。", "别名目标无效")
        val aliases = repo.getAllMemoryAliases()
        val candidates = aliases.filter {
            it.aliasKey == subjectKey && (it.ledgerId == defaultLedgerId || it.ledgerId == null)
        }
        if (candidates.size > 1) return ambiguous()
        val existing = candidates.singleOrNull()
        if (existing == null && aliases.size >= PersonalMemoryStore.MAX_STORED_ALIASES) {
            return MemoryCommandResult("个人词典已满，请先删除部分别名。", "未新增别名")
        }
        if (existing != null && existing.targetMerchantKey == targetKey && existing.enabled) {
            return MemoryCommandResult(
                replyText = "个人词典里已有「${existing.alias} → ${existing.targetMerchant}」，无需重复添加。",
                summary = "词典别名已存在",
                subject = existing.alias
            )
        }
        val entry = AliasEntry(
            id = existing?.id ?: 0L,
            ledgerId = if (existing == null) defaultLedgerId else existing.ledgerId,
            alias = subjectRaw.trim(),
            aliasKey = subjectKey,
            targetMerchant = targetMerchant.trim(),
            targetMerchantKey = targetKey,
            locked = true,
            enabled = true
        )
        val savedId = repo.saveMemoryAlias(entry)
        val token = UUID.randomUUID().toString()
        val snapshot = MemoryUndoSnapshot(
            token = token,
            subject = subjectRaw.trim(),
            addedAliasIds = if (existing == null) listOf(savedId) else emptyList(),
            restoredAliases = listOfNotNull(existing)
        )
        val verb = if (existing == null) "已记住个人词典" else "已更新个人词典"
        val prevText = existing?.let { "（原为「${it.targetMerchant}」）" }.orEmpty()
        val summary = "$verb：「${entry.alias} → ${entry.targetMerchant}」"
        return MemoryCommandResult(
            replyText = "$summary$prevText，仅保存在本机，后续记账会自动规范商户名。",
            summary = summary,
            subject = entry.alias,
            undoSnapshot = snapshot
        )
    }

    private suspend fun upsertRule(
        repo: MemoryCommandGateway,
        subjectRaw: String,
        subjectKey: String,
        resolution: TargetResolution.Unique,
        defaultLedgerId: Long?,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>
    ): MemoryCommandResult {
        // 如果 subject 已有唯一词典别名，规则挂载在规范商户上，避免别名与规则脱节
        val allAliases = repo.getAllMemoryAliases().filter { it.enabled }
        val aliasMatches = allAliases.filter {
            it.aliasKey == subjectKey && (it.ledgerId == defaultLedgerId || it.ledgerId == null)
        }
        if (aliasMatches.size > 1) return ambiguous()
        val effectiveMerchantKey = if (aliasMatches.size == 1) aliasMatches.single().targetMerchantKey else subjectKey
        val effectiveMerchantLabel = if (aliasMatches.size == 1) aliasMatches.single().targetMerchant else subjectRaw.trim()

        val scopeLedgerId = if (resolution.field == MemoryField.LEDGER) null else defaultLedgerId
        val direction = resolution.direction ?: "EXPENSE"
        val rules = repo.getAllMemoryRules()
        val candidates = rules.filter {
            it.field == resolution.field &&
                it.merchantKey == effectiveMerchantKey &&
                it.ledgerId == scopeLedgerId &&
                MemoryEngine.normalizeDirection(it.direction) == direction
        }
        if (candidates.size > 1 || candidates.any { it.scene != null }) return ambiguous()
        val existing = candidates.singleOrNull()
        if (existing == null && rules.size >= PersonalMemoryStore.MAX_STORED_RULES) {
            return MemoryCommandResult("固定规则已满，请先删除部分规则。", "未新增规则")
        }
        if (existing != null && existing.targetValue == resolution.targetId && existing.enabled) {
            return MemoryCommandResult(
                replyText = "已有相同习惯：「$effectiveMerchantLabel」${resolution.field.displayLabel()}默认记为「${resolution.targetName}」。",
                summary = "相同习惯已存在",
                subject = effectiveMerchantLabel
            )
        }
        val newRule = PreferenceRule(
            id = existing?.id ?: 0L,
            ledgerId = scopeLedgerId,
            direction = direction,
            merchantKey = effectiveMerchantKey,
            scene = null,
            field = resolution.field,
            targetValue = resolution.targetId,
            locked = true,
            enabled = true
        )
        val savedId = repo.saveMemoryRule(newRule)
        val token = UUID.randomUUID().toString()
        val snapshot = MemoryUndoSnapshot(
            token = token,
            subject = effectiveMerchantLabel,
            addedRuleIds = if (existing == null) listOf(savedId) else emptyList(),
            restoredRules = listOfNotNull(existing)
        )
        val oldTargetName = existing?.let {
            resolveTargetName(it.field, it.targetValue, categories, ledgers, platforms, accounts)
        }
        val verb = if (existing == null) "已记住习惯" else "已更新习惯"
        val changeNote = if (oldTargetName != null && oldTargetName != resolution.targetName) {
            "（原为「$oldTargetName」）"
        } else ""
        val summary = "$verb：「$effectiveMerchantLabel」${resolution.field.displayLabel()} → 「${resolution.targetName}」"
        return MemoryCommandResult(
            replyText = "$summary$changeNote，仅保存在本机，不会发送给在线模型。",
            summary = summary,
            subject = effectiveMerchantLabel,
            undoSnapshot = snapshot
        )
    }

    private suspend fun executeDelete(
        command: MemoryCommand.DeleteMemory,
        repo: MemoryCommandGateway,
        fallbackSubject: String?
    ): MemoryCommandResult {
        val rawSubject = command.subject?.takeIf { it.isNotBlank() } ?: fallbackSubject?.takeIf { it.isNotBlank() }
        if (rawSubject == null) {
            return MemoryCommandResult(
                replyText = "请说明要忘记哪个商户或对象的习惯，例如：「忘掉瑞幸的分类习惯」或「删除老王家的别名」。",
                summary = "未指定忘记对象"
            )
        }
        val key = MemoryEngine.normalizeKey(rawSubject)
            ?: return MemoryCommandResult("没识别到有效的商户或对象名称。", "对象无效")

        val allAliases = repo.getAllMemoryAliases()
        val matchedAliases = allAliases.filter { it.aliasKey == key || it.targetMerchantKey == key }
        if (matchedAliases.size > 1) return ambiguous()
        val relatedKeys = buildSet {
            add(key)
            matchedAliases.forEach {
                add(it.aliasKey)
                add(it.targetMerchantKey)
            }
        }

        val matchedRules = if (command.aliasOnly) {
            emptyList()
        } else {
            repo.getAllMemoryRules().filter { rule ->
                rule.merchantKey in relatedKeys && (command.fieldHint == null || rule.field == command.fieldHint)
            }
        }
        val matchedEvidence = if (command.aliasOnly) {
            emptyList()
        } else {
            repo.getAllMemoryEvidence().filter { ev ->
                ev.merchantKey in relatedKeys && (command.fieldHint == null || ev.field == command.fieldHint)
            }
        }
        val aliasesToDelete = if (command.fieldHint == null || command.aliasOnly) matchedAliases else emptyList()

        if (matchedRules.isEmpty() && aliasesToDelete.isEmpty() && matchedEvidence.isEmpty()) {
            val fieldText = command.fieldHint?.displayLabel().orEmpty()
            return MemoryCommandResult(
                replyText = "本机没有找到与「${rawSubject.trim()}」相关的${fieldText}习惯或别名。",
                summary = "未找到匹配习惯",
                subject = rawSubject.trim()
            )
        }

        val ledgers = (matchedRules.map { it.ledgerId } + matchedEvidence.map { it.ledgerId } +
            aliasesToDelete.map { it.ledgerId }).filterNotNull().distinct()
        if (ledgers.size > 1 || matchedRules.groupBy { it.field }.any { it.value.size > 1 }) return ambiguous()

        matchedRules.forEach { repo.deleteMemoryRule(it.id) }
        aliasesToDelete.forEach { repo.deleteMemoryAlias(it.id) }
        if (matchedEvidence.isNotEmpty()) repo.deleteMemoryEvidenceRecords(matchedEvidence)

        val token = UUID.randomUUID().toString()
        val snapshot = MemoryUndoSnapshot(
            token = token,
            subject = rawSubject.trim(),
            restoredRules = matchedRules,
            restoredAliases = aliasesToDelete,
            restoredEvidence = matchedEvidence
        )
        val detailParts = buildList {
            if (matchedRules.isNotEmpty()) add("${matchedRules.size} 条固定规则")
            if (aliasesToDelete.isNotEmpty()) add("${aliasesToDelete.size} 条词典别名")
            if (matchedEvidence.isNotEmpty()) add("${matchedEvidence.size} 条学习记录")
        }.joinToString("、")
        val fieldText = command.fieldHint?.displayLabel().orEmpty()
        val summary = "已忘记「${rawSubject.trim()}」的${fieldText}习惯（清除 $detailParts）"
        return MemoryCommandResult(
            replyText = "$summary，已有账单不受影响。",
            summary = summary,
            subject = rawSubject.trim(),
            undoSnapshot = snapshot
        )
    }

    suspend fun undo(snapshot: MemoryUndoSnapshot, repo: MemoryCommandGateway): Boolean {
        return runCatchingCancellable {
            repo.memoryTransaction {
                if (repo.getAllMemoryRules().toSet() != snapshot.expectedRules ||
                    repo.getAllMemoryAliases().toSet() != snapshot.expectedAliases ||
                    (snapshot.expectedEvidence != null && repo.getAllMemoryEvidence().toSet() != snapshot.expectedEvidence)
                ) return@memoryTransaction false
                snapshot.addedRuleIds.forEach { repo.deleteMemoryRule(it) }
                snapshot.addedAliasIds.forEach { repo.deleteMemoryAlias(it) }
                snapshot.restoredRules.forEach { repo.saveMemoryRule(it) }
                snapshot.restoredAliases.forEach { repo.saveMemoryAlias(it) }
                if (snapshot.restoredEvidence.isNotEmpty()) {
                    repo.restoreMemoryEvidenceRecords(snapshot.restoredEvidence)
                }
                true
            }
        }.getOrDefault(false)
    }

    private fun resolveCatalogTarget(
        targetHint: String,
        fieldHint: MemoryField?,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>
    ): TargetResolution {
        val norm = targetHint.trim().lowercase()
        if (norm.isEmpty()) return TargetResolution.NotFound

        val matches = mutableListOf<TargetResolution.Unique>()

        fun matchCategories() {
            val exact = categories.filter { it.name.trim().lowercase() == norm }
            val candidates = exact.ifEmpty {
                val leaves = categories.filter { it.parentId != null && (it.name.lowercase().contains(norm)) }
                val parents = categories.filter { it.parentId == null && (it.name.lowercase().contains(norm)) }
                // 优先精确匹配，其次唯一一级分类或二级分类
                when {
                    leaves.isNotEmpty() -> leaves + parents
                    else -> parents
                }
            }
            candidates.forEach { c ->
                matches += TargetResolution.Unique(MemoryField.CATEGORY, c.id, c.name, c.rootType.name)
            }
        }

        fun matchLedgers() {
            val exact = ledgers.filter { it.name.trim().lowercase() == norm }
            val candidates = exact.ifEmpty {
                ledgers.filter { it.name.lowercase().contains(norm) }
            }
            candidates.forEach { l -> matches += TargetResolution.Unique(MemoryField.LEDGER, l.id, l.name, null) }
        }

        fun matchPlatforms() {
            val exact = platforms.filter { it.name.trim().lowercase() == norm }
            val candidates = exact.ifEmpty {
                platforms.filter { it.name.lowercase().contains(norm) }
            }
            candidates.forEach { p -> matches += TargetResolution.Unique(MemoryField.PLATFORM, p.id, p.name, null) }
        }

        fun matchAccounts() {
            val exact = accounts.filter { it.name.trim().lowercase() == norm }
            val candidates = exact.ifEmpty {
                accounts.filter { it.name.lowercase().contains(norm) }
            }
            candidates.forEach { a -> matches += TargetResolution.Unique(MemoryField.PAYMENT_ACCOUNT, a.id, a.name, null) }
        }

        when (fieldHint) {
            MemoryField.CATEGORY -> matchCategories()
            MemoryField.LEDGER -> matchLedgers()
            MemoryField.PLATFORM -> matchPlatforms()
            MemoryField.PAYMENT_ACCOUNT -> matchAccounts()
            MemoryField.PERSON -> return TargetResolution.NotFound
            null -> {
                // 未指明字段时，优先匹配精确同名；无精确同名再按分类→账本→平台→账户查找
                matchCategories()
                matchLedgers()
                matchPlatforms()
                matchAccounts()
                val exactOnes = matches.filter { it.targetName.trim().lowercase() == norm }
                if (exactOnes.size == 1) return exactOnes.single()
                if (exactOnes.size > 1) {
                    return TargetResolution.Ambiguous(exactOnes.map { "${it.field.displayLabel()}「${it.targetName}」" }.distinct())
                }
            }
        }

        val distinct = matches.distinctBy { it.field to it.targetId }
        return when {
            distinct.isEmpty() -> TargetResolution.NotFound
            distinct.size == 1 -> distinct.single()
            else -> TargetResolution.Ambiguous(distinct.take(6).map { "${it.field.displayLabel()}「${it.targetName}」" })
        }
    }

    private fun resolveTargetName(
        field: MemoryField,
        id: Long,
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>
    ): String? = when (field) {
        MemoryField.CATEGORY -> categories.firstOrNull { it.id == id }?.name
        MemoryField.LEDGER -> ledgers.firstOrNull { it.id == id }?.name
        MemoryField.PLATFORM -> platforms.firstOrNull { it.id == id }?.name
        MemoryField.PAYMENT_ACCOUNT -> accounts.firstOrNull { it.id == id }?.name
        MemoryField.PERSON -> null
    }
}

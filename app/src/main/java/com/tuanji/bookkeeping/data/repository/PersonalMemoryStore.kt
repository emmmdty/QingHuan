package com.tuanji.bookkeeping.data.repository

import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.local.entity.MemoryAliasEntity
import com.tuanji.bookkeeping.data.local.entity.MemoryEvidenceEntity
import com.tuanji.bookkeeping.data.local.entity.MemoryMetaEntity
import com.tuanji.bookkeeping.data.local.entity.MemoryRuleEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryFacts
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemoryRecommendation
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceQuery
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 本地个人记忆的数据层适配：把 Room 实体映射成纯引擎模型，并保证学习贡献与交易写入同一事务。
 * 备份不导出这些表；清除只删除记忆数据，保留账单。
 */
class PersonalMemoryStore(private val db: TuanJiDatabase) {
    private val dao get() = db.memoryDao()

    private fun MemoryMetaEntity.toSettings() = MemorySettings(
        preferencesEnabled = preferencesEnabled,
        learningPaused = learningPaused,
        categoryLearningEnabled = categoryLearningEnabled,
        platformLearningEnabled = platformLearningEnabled,
        ledgerLearningEnabled = ledgerLearningEnabled,
        accountLearningEnabled = accountLearningEnabled,
        personLearningEnabled = personLearningEnabled
    )

    private fun MemorySettings.applyTo(meta: MemoryMetaEntity) = meta.copy(
        preferencesEnabled = preferencesEnabled,
        learningPaused = learningPaused,
        categoryLearningEnabled = categoryLearningEnabled,
        platformLearningEnabled = platformLearningEnabled,
        ledgerLearningEnabled = ledgerLearningEnabled,
        accountLearningEnabled = accountLearningEnabled,
        personLearningEnabled = personLearningEnabled
    )

    private fun MemoryEvidenceEntity.toRecord(): EvidenceRecord? {
        val field = MemoryField.fromStorage(field) ?: return null
        val origin = runCatching { EvidenceOrigin.valueOf(origin) }.getOrNull() ?: return null
        val date = runCatching { LocalDate.parse(localDate) }.getOrNull() ?: return null
        return EvidenceRecord(
            transactionStableId = transactionStableId,
            field = field,
            ledgerId = ledgerId,
            direction = direction,
            merchantKey = merchantKey,
            scene = scene,
            targetValue = targetValue,
            confirmedAtMillis = confirmedAtMillis,
            localDate = date,
            origin = origin
        )
    }

    private fun EvidenceRecord.toEntity() = MemoryEvidenceEntity(
        transactionStableId = transactionStableId,
        field = field.name,
        ledgerId = ledgerId,
        direction = direction,
        merchantKey = merchantKey,
        scene = scene,
        targetValue = targetValue,
        confirmedAtMillis = confirmedAtMillis,
        localDate = localDate.toString(),
        origin = origin.name
    )

    private fun MemoryAliasEntity.toModel() = AliasEntry(
        id = id,
        ledgerId = ledgerId,
        alias = alias,
        aliasKey = aliasKey,
        targetMerchant = targetMerchant,
        targetMerchantKey = targetMerchantKey,
        locked = locked,
        enabled = enabled,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    private fun MemoryRuleEntity.toModel(): PreferenceRule? {
        val parsedField = MemoryField.fromStorage(field) ?: return null
        return PreferenceRule(
            id = id,
            ledgerId = ledgerId,
            direction = direction,
            merchantKey = merchantKey,
            scene = scene,
            field = parsedField,
            targetValue = targetValue,
            locked = locked,
            enabled = enabled,
            createdAtMillis = createdAtMillis,
            updatedAtMillis = updatedAtMillis
        )
    }

    suspend fun getMeta(): MemoryMetaEntity = dao.getMeta() ?: MemoryMetaEntity()

    suspend fun getSettings(): MemorySettings = getMeta().toSettings()

    /** 供 UI 订阅“我的记账习惯”：设置、词典、固定规则与有效证据。 */
    fun observeSettings(): Flow<MemorySettings> =
        dao.observeMeta().map { (it ?: MemoryMetaEntity()).toSettings() }

    fun observeAliases(): Flow<List<AliasEntry>> =
        dao.observeAliases().map { list -> list.map { it.toModel() } }

    fun observeRules(): Flow<List<PreferenceRule>> =
        dao.observeRules().map { list -> list.mapNotNull { it.toModel() } }

    fun observeEvidence(): Flow<List<EvidenceRecord>> =
        dao.observeAllEvidence().map { list -> list.mapNotNull { it.toRecord() } }

    suspend fun updateSettings(settings: MemorySettings, nowMillis: Long = System.currentTimeMillis()) {
        val current = getMeta()
        dao.upsertMeta(settings.applyTo(current).copy(updatedAtMillis = nowMillis))
    }

    suspend fun getAllEvidence(): List<EvidenceRecord> =
        dao.getAllEvidence().mapNotNull { it.toRecord() }

    suspend fun getAllAliases(): List<AliasEntry> = dao.getAllAliases().map { it.toModel() }

    suspend fun getAllRules(): List<PreferenceRule> = dao.getAllRules().mapNotNull { it.toModel() }

    /** 与交易保存处于同一 Room 事务；先读旧证据，再规划、裁剪并只写变化的行。 */
    suspend fun applyTransactionMutationInTransaction(
        previous: MemoryFacts?,
        current: MemoryFacts,
        options: LearningOptions,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ) {
        val settings = getSettings()
        val existingEntities = dao.getAllEvidence()
        val existing = existingEntities.mapNotNull { it.toRecord() }
        val mutation = MemoryEngine.planTransactionMutation(
            previous = previous,
            current = current,
            options = options,
            settings = settings,
            confirmedAtMillis = nowMillis,
            zone = zone
        )
        val finalRecords = MemoryEngine.applyMutation(
            existing = existing,
            mutation = mutation,
            nowMillis = nowMillis,
            zone = zone,
            settings = settings
        )
        syncEvidence(existingEntities, finalRecords)
    }

    private suspend fun syncEvidence(
        existingEntities: List<MemoryEvidenceEntity>,
        finalRecords: List<EvidenceRecord>
    ) {
        val existingByKey = existingEntities.associateBy { it.transactionStableId to it.field }
        val finalEntities = finalRecords.associate { (it.transactionStableId to it.field.name) to it.toEntity() }
        val changed = finalEntities.filter { (key, entity) -> existingByKey[key] != entity }
        val removed = existingByKey.keys.filter { it !in finalEntities.keys }
        removed.forEach { (stableId, field) -> dao.deleteEvidence(stableId, field) }
        if (changed.isNotEmpty()) dao.upsertEvidence(changed.values.toList())
    }

    /** 删除/撤销交易时撤回其全部学习贡献；即使暂停学习也生效。 */
    suspend fun removeEvidenceForTransaction(stableId: String) {
        if (stableId.isBlank()) return
        dao.deleteEvidenceForTransaction(stableId)
    }

    suspend fun saveAlias(entry: AliasEntry, nowMillis: Long = System.currentTimeMillis()): Long {
        val aliasKey = MemoryEngine.normalizeKey(entry.alias)
            ?: throw IllegalArgumentException("别名不能为空")
        val targetKey = MemoryEngine.normalizeKey(entry.targetMerchant)
            ?: throw IllegalArgumentException("别名目标商户不能为空")
        val all = dao.getAllAliases()
        val existing = entry.id.takeIf { it > 0L }?.let { id -> all.firstOrNull { it.id == id } }
        if (existing == null && all.size >= MAX_STORED_ALIASES) {
            val victim = all.filter { !it.locked }.minWithOrNull(compareBy<MemoryAliasEntity> { it.enabled }.thenBy { it.updatedAtMillis }.thenBy { it.id })
                ?: throw IllegalStateException("个人词典已达上限（$MAX_STORED_ALIASES 条）且均为锁定项，请先删除部分别名")
            dao.deleteAlias(victim.id)
        }
        val row = MemoryAliasEntity(
            id = entry.id,
            ledgerId = entry.ledgerId,
            alias = entry.alias.trim(),
            aliasKey = aliasKey,
            targetMerchant = entry.targetMerchant.trim(),
            targetMerchantKey = targetKey,
            locked = entry.locked,
            enabled = entry.enabled,
            createdAtMillis = existing?.createdAtMillis ?: entry.createdAtMillis.takeIf { it > 0L } ?: nowMillis,
            updatedAtMillis = nowMillis
        )
        return dao.upsertAlias(row)
    }

    suspend fun setAliasEnabled(id: Long, enabled: Boolean, nowMillis: Long = System.currentTimeMillis()) =
        dao.setAliasEnabled(id, enabled, nowMillis)

    suspend fun deleteAlias(id: Long) = dao.deleteAlias(id)

    suspend fun saveRule(rule: PreferenceRule, nowMillis: Long = System.currentTimeMillis()): Long {
        if (rule.targetValue <= 0L) throw IllegalArgumentException("规则目标值无效")
        val all = dao.getAllRules()
        val existing = rule.id.takeIf { it > 0L }?.let { id -> all.firstOrNull { it.id == id } }
        if (existing == null && all.size >= MAX_STORED_RULES) {
            val victim = all.filter { !it.locked }.minWithOrNull(compareBy<MemoryRuleEntity> { it.enabled }.thenBy { it.updatedAtMillis }.thenBy { it.id })
                ?: throw IllegalStateException("固定规则已达上限（$MAX_STORED_RULES 条）且均为锁定项，请先删除部分规则")
            dao.deleteRule(victim.id)
        }
        val row = MemoryRuleEntity(
            id = rule.id,
            ledgerId = rule.ledgerId,
            direction = MemoryEngine.normalizeDirection(rule.direction),
            merchantKey = MemoryEngine.normalizeKey(rule.merchantKey),
            scene = MemoryEngine.normalizeKey(rule.scene),
            field = rule.field.name,
            targetValue = rule.targetValue,
            locked = rule.locked,
            enabled = rule.enabled,
            createdAtMillis = existing?.createdAtMillis ?: rule.createdAtMillis.takeIf { it > 0L } ?: nowMillis,
            updatedAtMillis = nowMillis
        )
        return dao.upsertRule(row)
    }

    suspend fun setRuleEnabled(id: Long, enabled: Boolean, nowMillis: Long = System.currentTimeMillis()) =
        dao.setRuleEnabled(id, enabled, nowMillis)

    suspend fun deleteRule(id: Long) = dao.deleteRule(id)

    /** 批量删除指定证据记录并返回被删记录，用于对话忘记偏好后的无损撤销。 */
    suspend fun deleteEvidenceRecords(records: List<EvidenceRecord>) {
        records.forEach { dao.deleteEvidence(it.transactionStableId, it.field.name) }
    }

    /** 恢复因撤销“忘记偏好”而撤回的证据记录（受有界容量裁剪保护）。 */
    suspend fun restoreEvidenceRecords(
        records: List<EvidenceRecord>,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ) {
        if (records.isEmpty()) return
        val existingEntities = dao.getAllEvidence()
        val merged = existingEntities.mapNotNull { it.toRecord() } + records
        val compacted = MemoryEngine.compactEvidence(merged, nowMillis, zone)
        syncEvidence(existingEntities, compacted)
    }

    /** “查看依据”里按组删除一条自动偏好（只删该组证据，保留账单与显式规则）。 */
    suspend fun deleteEvidenceForGroup(groupKey: GroupKey) {
        val field = groupKey.field
        val ledgerId = groupKey.ledgerId
        val direction = MemoryEngine.normalizeDirection(groupKey.direction)
        val merchantKey = MemoryEngine.normalizeKey(groupKey.merchantKey)
        val scene = MemoryEngine.normalizeKey(groupKey.scene)
        getAllEvidence()
            .filter {
                it.field == field &&
                    it.ledgerId == ledgerId &&
                    MemoryEngine.normalizeDirection(it.direction) == direction &&
                    MemoryEngine.normalizeKey(it.merchantKey) == merchantKey &&
                    MemoryEngine.normalizeKey(it.scene) == scene
            }
            .forEach { dao.deleteEvidence(it.transactionStableId, it.field.name) }
    }

    suspend fun recommend(
        query: PreferenceQuery,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        isValid: (MemoryField, Long) -> Boolean = { _, _ -> true }
    ): MemoryRecommendation {
        val settings = getSettings()
        if (!settings.allowsQuery) return MemoryRecommendation()
        val evidence = getAllEvidence()
        val rules = getAllRules()
        val aliases = getAllAliases()
        if (evidence.isEmpty() && rules.isEmpty() && aliases.isEmpty()) return MemoryRecommendation()
        // 失效或归档目标不参与匹配：以当前未归档字典为准，并与调用方补充校验取交集。
        val activeIds = mapOf(
            MemoryField.CATEGORY to db.categoryDao().getAllCategories()
                .filterNot { it.isArchived || PendingCategories.isPendingCategoryId(it.id) }.map { it.id }.toSet(),
            MemoryField.LEDGER to db.ledgerDao().getAllLedgers()
                .filterNot { it.isArchived }.map { it.id }.toSet(),
            MemoryField.PLATFORM to db.platformDao().getAllPlatforms()
                .filterNot { it.isArchived }.map { it.id }.toSet(),
            MemoryField.PAYMENT_ACCOUNT to db.paymentAccountDao().getAllAccounts()
                .filterNot { it.isArchived }.map { it.id }.toSet(),
            MemoryField.PERSON to db.personDao().getAllPeople()
                .filterNot { it.isArchived }.map { it.id }.toSet()
        )
        return MemoryEngine.recommend(
            query = query,
            nowMillis = nowMillis,
            zone = zone,
            evidence = evidence,
            rules = rules,
            aliases = aliases,
            settings = settings,
            isValid = { field, value -> value in activeIds[field].orEmpty() && isValid(field, value) }
        )
    }

    /**
     * 清除个人记忆：删除证据、规则、词典与可重算摘要，递增清除代数，保留账单。
     * 备份默认不含记忆表，因此恢复旧快照/备份不会带回已清除的偏好。
     */
    suspend fun clearPersonalMemoryInTransaction(nowMillis: Long = System.currentTimeMillis()) {
        val meta = getMeta()
        dao.deleteAllEvidence()
        dao.deleteAllRules()
        dao.deleteAllAliases()
        dao.upsertMeta(
            meta.copy(
                clearedGeneration = meta.clearedGeneration + 1L,
                clearedAtMillis = nowMillis,
                updatedAtMillis = nowMillis
            )
        )
    }

    /**
     * 恢复备份后只保留仍与现有有效账单一致的学习贡献，不补票、不重建已清除偏好。
     */
    suspend fun reconcileAfterRestore(
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ) {
        val existingEntities = dao.getAllEvidence()
        val existing = existingEntities.mapNotNull { it.toRecord() }
        if (existing.isEmpty()) return
        val txByStableId = db.transactionDao().getAllIncludingDeletedWithDetails()
            .associateBy { it.transaction.stableId }
        val valid = existing.filter { record ->
            val twd = txByStableId[record.transactionStableId] ?: return@filter false
            val facts = twd.toMemoryFacts()
            val tx = twd.transaction
            if (tx.deletedAtMillis != null) return@filter false
            val fieldMatches = when (record.field) {
                MemoryField.CATEGORY -> facts.categoryId == record.targetValue
                MemoryField.PLATFORM -> facts.platformId == record.targetValue
                MemoryField.PAYMENT_ACCOUNT -> facts.paymentAccountId == record.targetValue
                MemoryField.PERSON -> facts.personId == record.targetValue
                MemoryField.LEDGER -> record.ledgerId != null && record.ledgerId in facts.ledgerIds
            }
            fieldMatches &&
                MemoryEngine.normalizeDirection(tx.rootType.name) == MemoryEngine.normalizeDirection(record.direction) &&
                MemoryEngine.normalizeKey(tx.merchant) == MemoryEngine.normalizeKey(record.merchantKey) &&
                record.scene == facts.scene
        }
        val finalRecords = MemoryEngine.compactEvidence(valid, nowMillis, zone)
        syncEvidence(existingEntities, finalRecords)
    }

    suspend fun deleteAllInTransaction(nowMillis: Long = System.currentTimeMillis()) =
        clearPersonalMemoryInTransaction(nowMillis)

    companion object {
        const val MAX_STORED_RULES = MemoryEngine.MAX_PREFERENCE_GROUPS
        const val MAX_STORED_ALIASES = MemoryEngine.MAX_PREFERENCE_GROUPS
    }
}

internal const val ACCESSIBILITY_NOTE = "无障碍自动记账"
internal const val NOTIFICATION_NOTE = "通知解析草稿（仅解析字段，原文未保存）"
private val captureScenes = setOf("支付宝", "微信", "支付宝直转", "微信直转", "线下门店", "淘宝/天猫", "美团", "京东", "云闪付", "银行卡")

internal fun TransactionEntity.captureScene(): String? {
    val prefix = when {
        sourceDraftId?.startsWith("a11y_") == true -> ACCESSIBILITY_NOTE
        sourceDraftId?.startsWith("notif_") == true -> NOTIFICATION_NOTE
        else -> return null
    }
    captureScene?.takeIf { it in captureScenes }?.let { return it }
    // 只取来源前缀紧随的第一个标签，单号与用户追加的备注都不改变场景。
    if (!note.startsWith("$prefix · ")) return null
    return note.substringAfter(" · ").substringBefore(" · ").takeIf { it in captureScenes }
}

/** 把 Room 交易详情投影成学习层事实，不携带金额与备注。 */
fun TransactionWithDetails.toMemoryFacts(): MemoryFacts {
    val tx = transaction
    return MemoryFacts(
        scene = tx.captureScene(),
        generated = tx.createdByAi || tx.sourceDraftId != null,
        transactionStableId = tx.stableId,
        direction = tx.rootType.name,
        ledgerIds = ledgers.map { it.id },
        merchant = tx.merchant,
        categoryId = tx.categoryId.takeUnless { PendingCategories.isPendingCategoryId(it) },
        platformId = tx.platformId,
        paymentAccountId = tx.paymentAccountId,
        personId = tx.personId
    )
}

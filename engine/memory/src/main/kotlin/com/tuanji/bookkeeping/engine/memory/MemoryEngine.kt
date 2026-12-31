package com.tuanji.bookkeeping.engine.memory

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 本地个人记忆纯函数引擎：分组、择优、回退、纠错、有界存储、个人词典与显式规则。
 * 所有函数接收固定时钟/时区，不触达数据库或 Android API，结果可重放（设计 §9.2）。
 */
object MemoryEngine {

    const val WINDOW_DAYS = 90L
    const val MAX_EVIDENCE_PER_GROUP = 5
    const val PREFILL_MIN_COUNT = 4
    const val PREFILL_MIN_DISTINCT_DATES = 3
    const val MAX_PREFERENCE_GROUPS = 200

    /** NFKC + trim + lowercase + 去掉全部空白；与账本匹配层的商户归一化口径一致。 */
    fun normalizeKey(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase()
            .replace(Regex("\\s+"), "")
        return normalized.ifEmpty { null }
    }

    fun normalizeDirection(raw: String?): String? {
        val trimmed = raw?.trim()?.uppercase().orEmpty()
        return trimmed.ifEmpty { null }
    }

    fun localDateOf(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    private fun fieldValue(facts: MemoryFacts, field: MemoryField): Long? = when (field) {
        MemoryField.CATEGORY -> facts.categoryId?.takeIf { it > 0L }
        MemoryField.PLATFORM -> facts.platformId?.takeIf { it > 0L }
        MemoryField.LEDGER -> scopeLedgerId(facts)?.takeIf { it > 0L }
        MemoryField.PAYMENT_ACCOUNT -> facts.paymentAccountId?.takeIf { it > 0L }
        MemoryField.PERSON -> facts.personId?.takeIf { it > 0L }
    }

    private fun scopeLedgerId(facts: MemoryFacts): Long? {
        val distinct = facts.ledgerIds.distinct().filter { it > 0L }
        facts.explicitLearningScopeLedgerId?.takeIf { it > 0L && it in distinct }?.let { return it }
        return distinct.singleOrNull()
    }

    private fun hasUnresolvedMultiLedger(facts: MemoryFacts): Boolean {
        val distinct = facts.ledgerIds.distinct().filter { it > 0L }
        if (distinct.size <= 1) return false
        return facts.explicitLearningScopeLedgerId?.takeIf { it > 0L && it in distinct } == null
    }

    /**
     * 规划一次交易保存产生的学习变更。
     * - 只有用户主动选择/纠正且允许学习时才写入；模型回填、批量确认、导入历史不投票。
     * - 新交易按全部可学习字段记一次；修改只替换真正变化的字段，改商户/账本/方向时整体迁移到新组。
     * - “这次不记住”撤回该交易已有贡献且不新增；暂停学习时不新增也不替换。
     */
    fun planTransactionMutation(
        previous: MemoryFacts?,
        current: MemoryFacts,
        options: LearningOptions,
        settings: MemorySettings,
        confirmedAtMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): MemoryMutation {
        val stableId = current.transactionStableId
        if (stableId.isBlank()) return MemoryMutation(stableId)

        if (!options.remember) {
            // 新交易本来就没有贡献；修改时“这次不记住”= 不改写记忆，并撤回该交易原有贡献。
            return if (previous == null) {
                MemoryMutation(stableId)
            } else {
                MemoryMutation(stableId, removeAllForTransaction = true)
            }
        }
        if (!options.origin.countsAsEffectiveEvidence) {
            return MemoryMutation(stableId)
        }

        val date = localDateOf(confirmedAtMillis, zone)

        fun buildIncoming(origin: EvidenceOrigin, fields: Collection<MemoryField>): List<EvidenceRecord> {
            if (hasUnresolvedMultiLedger(current)) return emptyList()
            val scope = scopeLedgerId(current)
            val direction = normalizeDirection(current.direction)
            val merchantKey = normalizeKey(current.merchant)
            val scene = normalizeKey(current.scene)
            return fields.mapNotNull { field ->
                if (!settings.allowsLearning(field)) return@mapNotNull null
                val value = fieldValue(current, field) ?: return@mapNotNull null
                EvidenceRecord(
                    transactionStableId = stableId,
                    field = field,
                    ledgerId = scope,
                    direction = direction,
                    merchantKey = merchantKey,
                    scene = scene,
                    targetValue = value,
                    confirmedAtMillis = confirmedAtMillis,
                    localDate = date,
                    origin = origin
                )
            }
        }

        if (previous == null) {
            if (!settings.preferencesEnabled || settings.learningPaused) return MemoryMutation(stableId)
            if (hasUnresolvedMultiLedger(current)) return MemoryMutation(stableId)
            val fields = MemoryField.entries.filterNot { it in options.excludedFields }
            val incoming = buildIncoming(options.origin, fields)
            return MemoryMutation(stableId, incoming = incoming)
        }

        if (!settings.preferencesEnabled || settings.learningPaused) {
            // 暂停/关闭学习：停止新增和替换，既有证据保留（删除与撤销仍由单独路径生效）。
            return MemoryMutation(stableId)
        }

        val changedFields = MemoryField.entries.filter { field ->
            if (field == MemoryField.LEDGER) {
                previous.ledgerIds.distinct().filter { it > 0L }.toSet() !=
                    current.ledgerIds.distinct().filter { it > 0L }.toSet()
            } else {
                fieldValue(previous, field) != fieldValue(current, field)
            }
        }.toSet()

        val previousScope = scopeLedgerId(previous)
        val currentScope = scopeLedgerId(current)
        val groupMoved = previousScope != currentScope ||
            normalizeDirection(previous.direction) != normalizeDirection(current.direction) ||
            normalizeKey(previous.merchant) != normalizeKey(current.merchant) ||
            normalizeKey(previous.scene) != normalizeKey(current.scene)

        if (!groupMoved && changedFields.isEmpty()) return MemoryMutation(stableId)

        val fieldsToProcess = if (groupMoved) {
            MemoryField.entries.filter { field ->
                fieldValue(previous, field) != null || fieldValue(current, field) != null ||
                    field == MemoryField.LEDGER
            }.toSet()
        } else {
            changedFields
        }

        if (hasUnresolvedMultiLedger(current)) {
            // 改成多账本但未指定学习范围：不猜测作用域，撤回旧贡献。
            return MemoryMutation(stableId, removeFields = fieldsToProcess)
        }

        // 捕获/模型生成的账单换组时，不把未改动的猜测迁移成用户确认。
        val fields = fieldsToProcess.filter { field ->
            field !in options.excludedFields && (!previous.generated || field in changedFields)
        }
        val incoming = buildIncoming(EvidenceOrigin.USER_CORRECTION, fields)
        return MemoryMutation(stableId, removeFields = fieldsToProcess - incoming.map { it.field }.toSet(), incoming = incoming)
    }

    /** 把一次保存的变更应用到全部证据上，并做窗口裁剪、每组截断与容量淘汰。 */
    fun applyMutation(
        existing: List<EvidenceRecord>,
        mutation: MemoryMutation,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        settings: MemorySettings = MemorySettings(),
        maxGroups: Int = MAX_PREFERENCE_GROUPS
    ): List<EvidenceRecord> {
        val stableId = mutation.transactionStableId
        var rows = if (mutation.removeAllForTransaction) {
            existing.filterNot { it.transactionStableId == stableId }
        } else {
            existing.filterNot { it.transactionStableId == stableId && it.field in mutation.removeFields }
        }

        if (settings.preferencesEnabled && !settings.learningPaused) {
            val accepted = mutation.incoming
                .filter { it.origin.countsAsEffectiveEvidence && settings.allowsLearning(it.field) }
                .filter { it.transactionStableId.isNotBlank() && it.targetValue > 0L }
            accepted.forEach { record ->
                val existingSameKey = rows.firstOrNull {
                    it.transactionStableId == record.transactionStableId && it.field == record.field
                }
                // 同一交易重复提交/重试：保留首次主动确认，不重复投票也不推进时间。
                if (existingSameKey != null && record.origin == EvidenceOrigin.USER_ACTIVE) {
                    return@forEach
                }
                rows = rows.filterNot {
                    it.transactionStableId == record.transactionStableId && it.field == record.field
                } + record
            }
        }
        return compactEvidence(rows, nowMillis, zone, maxGroups)
    }

    /**
     * 有界存储：先清 90 天窗口外证据（含第 90 天边界），每组只保留最近 5 条，
     * 超过 200 组时淘汰最久未获有效确认的组；同一交易同一字段去重。
     */
    fun compactEvidence(
        records: List<EvidenceRecord>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        maxGroups: Int = MAX_PREFERENCE_GROUPS
    ): List<EvidenceRecord> {
        if (records.isEmpty()) return emptyList()
        val today = localDateOf(nowMillis, zone)
        val earliest = today.minusDays(WINDOW_DAYS)

        // 同一（交易稳定 ID, 字段）按确认时间与稳定 ID 去重，保留最后一条有效贡献。
        val deduped = records
            .filter { it.origin.countsAsEffectiveEvidence }
            .filter { !it.localDate.isBefore(earliest) && !it.localDate.isAfter(today) }
            .groupBy { it.transactionStableId to it.field }
            .values
            .map { list -> list.maxWithOrNull(evidenceOrder)!! }

        val grouped = deduped.groupBy { it.groupKey() }
        val limited = grouped.mapValues { (_, rows) ->
            rows.sortedWith(evidenceOrder).takeLast(MAX_EVIDENCE_PER_GROUP)
        }.toMutableMap()

        if (limited.size > maxGroups) {
            val evictionOrder = limited.entries.sortedWith(
                compareBy<Map.Entry<GroupKey, List<EvidenceRecord>>> { entry ->
                    entry.value.maxOfOrNull { it.confirmedAtMillis } ?: Long.MIN_VALUE
                }.thenBy { it.key.toString() }
            )
            val removeCount = limited.size - maxGroups
            evictionOrder.take(removeCount).forEach { limited.remove(it.key) }
        }

        return limited.values.flatten().sortedWith(evidenceOrder)
    }

    private val evidenceOrder: Comparator<EvidenceRecord> =
        compareBy<EvidenceRecord> { it.confirmedAtMillis }.thenBy { it.transactionStableId }

    /**
     * 由有效证据重算单个分组的候选与预填值。
     * 推荐条件：近 90 天最近 5 条，按时间再按稳定 ID 排序；获胜值 >=4 次、覆盖 >=3 个不同本地日期、
     * 最近一次仍支持它、无并列。账户需已启用学习；关联人永不自动预填。
     */
    fun summarize(
        groupKey: GroupKey,
        evidence: List<EvidenceRecord>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        settings: MemorySettings = MemorySettings(),
        isValid: (MemoryField, Long) -> Boolean = { _, _ -> true }
    ): PreferenceSummary {
        if (!settings.isFieldEnabled(groupKey.field)) {
            return PreferenceSummary(groupKey = groupKey, reason = "该字段学习未启用")
        }
        val today = localDateOf(nowMillis, zone)
        val earliest = today.minusDays(WINDOW_DAYS)
        val normalizedKey = groupKey.copy(
            direction = normalizeDirection(groupKey.direction),
            merchantKey = normalizeKey(groupKey.merchantKey),
            scene = normalizeKey(groupKey.scene)
        )

        val windowed = evidence
            .filter { it.origin.countsAsEffectiveEvidence }
            .filter { it.field == normalizedKey.field }
            .filter {
                it.ledgerId == normalizedKey.ledgerId &&
                    normalizeDirection(it.direction) == normalizedKey.direction &&
                    normalizeKey(it.merchantKey) == normalizedKey.merchantKey &&
                    normalizeKey(it.scene) == normalizedKey.scene
            }
            .filter { !it.localDate.isBefore(earliest) && !it.localDate.isAfter(today) }
            .filter { isValid(it.field, it.targetValue) }
            .groupBy { it.transactionStableId to it.field }
            .values
            .map { rows -> rows.maxWithOrNull(evidenceOrder)!! }
            .sortedWith(evidenceOrder)
            .takeLast(MAX_EVIDENCE_PER_GROUP)

        if (windowed.isEmpty()) {
            return PreferenceSummary(groupKey = normalizedKey, reason = "没有近 90 天有效证据")
        }

        val latest = windowed.last()
        val byValue = windowed.groupBy { it.targetValue }
        val candidates = byValue.map { (value, rows) ->
            Candidate(
                value = value,
                count = rows.size,
                distinctLocalDates = rows.map { it.localDate }.distinct().size,
                lastConfirmedAtMillis = rows.maxOf { it.confirmedAtMillis },
                supportsLatest = value == latest.targetValue
            )
        }.sortedWith(
            compareByDescending<Candidate> { it.count }
                .thenByDescending { it.lastConfirmedAtMillis }
                .thenBy { it.value }
        )
        val top = candidates.first()
        val tied = candidates.count { it.count == top.count } > 1
        val latestSupportsWinner = latest.targetValue == top.value
        val autoPrefillField = normalizedKey.field != MemoryField.PERSON
        // 仅可辨认的支付场景允许一次纠正生效；普通手记仍需多天一致的选择。
        val key = normalizedKey.merchantKey
        val corrected = latest.origin == EvidenceOrigin.USER_CORRECTION &&
            normalizedKey.scene != null && normalizedKey.ledgerId != null &&
            normalizedKey.direction in setOf("EXPENSE", "INCOME") &&
            normalizedKey.field in setOf(MemoryField.CATEGORY, MemoryField.PLATFORM, MemoryField.PAYMENT_ACCOUNT) &&
            key != null && key.length >= 2 && key.any { it.isLetter() } && '*' !in key &&
            key !in setOf("支付宝", "微信", "微信支付", "云闪付", "银行卡", "商家", "个人", "未知商户") &&
            isValid(normalizedKey.field, latest.targetValue)
        val canPrefill = corrected || (!tied && latestSupportsWinner && autoPrefillField &&
            top.count >= PREFILL_MIN_COUNT && top.distinctLocalDates >= PREFILL_MIN_DISTINCT_DATES &&
            isValid(normalizedKey.field, top.value))

        val status = when {
            canPrefill -> PreferenceStatus.PREFILL
            windowed.size <= 1 -> PreferenceStatus.WEAK_CANDIDATE
            else -> PreferenceStatus.CANDIDATE
        }
        val reason = when {
            corrected -> "你已纠正，下次自动带出"
            canPrefill -> "近 90 天有效选择 ${top.count} 次、覆盖 ${top.distinctLocalDates} 个日期"
            tied -> "候选并列，需用户选择"
            !latestSupportsWinner -> "最近一次选择已改变，降为候选"
            normalizedKey.field == MemoryField.PERSON -> "关联人只推荐不自动预填"
            top.count < PREFILL_MIN_COUNT -> "有效选择仅 ${top.count} 次，未达到 4 次门槛"
            top.distinctLocalDates < PREFILL_MIN_DISTINCT_DATES ->
                "仅覆盖 ${top.distinctLocalDates} 个本地日期，未达到 3 个门槛"
            else -> "候选不满足预填条件"
        }
        return PreferenceSummary(
            groupKey = normalizedKey,
            recentEvidence = windowed,
            candidates = candidates,
            prefillValue = if (canPrefill) latest.targetValue else null,
            status = status,
            lastConfirmedAtMillis = windowed.maxOf { it.confirmedAtMillis },
            reason = reason
        )
    }

    /** 个人词典解析：账本专属优先于全局；同作用域多目标视为歧义，要求用户选择。 */
    fun resolveAlias(alias: String?, ledgerId: Long?, aliases: List<AliasEntry>): AliasResolution {
        val key = normalizeKey(alias) ?: return AliasResolution.None
        val matching = aliases.filter { it.enabled && it.aliasKey == key }
        if (matching.isEmpty()) return AliasResolution.None
        val scoped = matching.filter { it.ledgerId == ledgerId }
        val chosen = if (scoped.isNotEmpty()) {
            scoped
        } else if (ledgerId != null) {
            matching.filter { it.ledgerId == null }
        } else {
            emptyList()
        }
        if (chosen.isEmpty()) return AliasResolution.None
        val distinctTargets = chosen.associateBy { it.targetMerchantKey }.values
        return if (distinctTargets.size == 1) {
            val entry = distinctTargets.single()
            AliasResolution.Resolved(entry.targetMerchant, chosen.any { it.locked })
        } else {
            AliasResolution.Ambiguous(distinctTargets.map { it.targetMerchant }.sorted())
        }
    }

    /**
     * 查询某次输入的字段建议。只返回允许预填的字段候选；不推断金额/方向/退款原单/分摊比例。
     * 优先级：显式规则 > 近期偏好；并列或目标失效时不自动选定。
     */
    fun recommend(
        query: PreferenceQuery,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        evidence: List<EvidenceRecord> = emptyList(),
        rules: List<PreferenceRule> = emptyList(),
        aliases: List<AliasEntry> = emptyList(),
        settings: MemorySettings = MemorySettings(),
        isValid: (MemoryField, Long) -> Boolean = { _, _ -> true }
    ): MemoryRecommendation {
        if (!settings.allowsQuery) return MemoryRecommendation()

        val direction = normalizeDirection(query.direction)
        val scene = normalizeKey(query.scene)
        val rawMerchantKey = normalizeKey(query.merchant)
        val note = normalizeKey(query.localNote)
        val matched = note?.let {
            val today = localDateOf(nowMillis, zone)
            val keys = buildSet {
                aliases.filter { it.enabled && (it.ledgerId == null || it.ledgerId == query.ledgerId) }
                    .forEach { add(it.aliasKey) }
                for (rule in rules) {
                    if (rule.field != MemoryField.PERSON && rule.enabled &&
                        (rule.ledgerId == null || rule.ledgerId == query.ledgerId) &&
                        (rule.direction == null || normalizeDirection(rule.direction) == direction) &&
                        (rule.scene == null || normalizeKey(rule.scene) == scene) && isValid(rule.field, rule.targetValue)) {
                        normalizeKey(rule.merchantKey)?.let(::add)
                    }
                }
                if (rawMerchantKey == null) {
                    for (record in evidence) {
                        if (record.field != MemoryField.PERSON && record.ledgerId == query.ledgerId &&
                            normalizeDirection(record.direction) == direction &&
                            normalizeKey(record.scene) == scene && record.origin.countsAsEffectiveEvidence &&
                            settings.isFieldEnabled(record.field) && record.localDate in today.minusDays(WINDOW_DAYS)..today &&
                            isValid(record.field, record.targetValue)) normalizeKey(record.merchantKey)?.let(::add)
                    }
                }
            }
            val minLen = rawMerchantKey?.length ?: 0
            val hits = keys.filter { key -> key.length > minLen && key in note }
            val longest = hits.maxOfOrNull { key -> key.length }
            hits.singleOrNull { key -> key.length == longest }
        }
        val merchant = matched ?: query.merchant
        val aliasResolution = resolveAlias(merchant, query.ledgerId, aliases)
        if (aliasResolution is AliasResolution.Ambiguous) {
            return MemoryRecommendation(
                canonicalMerchant = null,
                aliasStatus = AliasStatus.AMBIGUOUS,
                aliasCandidates = aliasResolution.candidates
            )
        }
        val resolvedAlias = aliasResolution as? AliasResolution.Resolved
        val canonicalMerchant = resolvedAlias?.canonicalMerchant
            ?: merchant?.trim()?.takeIf { it.isNotEmpty() }
        val canonicalKey = normalizeKey(canonicalMerchant)

        val fields = mutableMapOf<MemoryField, FieldRecommendation>()
        MemoryField.entries.forEach { field ->
            val matchingRules = rules.filter { rule ->
                rule.enabled &&
                    rule.field == field &&
                    isValid(field, rule.targetValue) &&
                    (rule.ledgerId == null || rule.ledgerId == query.ledgerId) &&
                    (rule.direction == null || normalizeDirection(rule.direction) == direction) &&
                    (rule.merchantKey == null || normalizeKey(rule.merchantKey) == canonicalKey) &&
                    (rule.scene == null || normalizeKey(rule.scene) == scene)
            }
            if (matchingRules.isNotEmpty()) {
                val maxSpecificity = matchingRules.maxOf { rule ->
                    listOf(rule.ledgerId, rule.direction, rule.merchantKey, rule.scene).count { it != null }
                }
                val topRules = matchingRules.filter { rule ->
                    listOf(rule.ledgerId, rule.direction, rule.merchantKey, rule.scene).count { it != null } == maxSpecificity
                }
                val distinctValues = topRules.map { it.targetValue }.distinct().sorted()
                if (distinctValues.size > 1) {
                    fields[field] = FieldRecommendation(
                        field = field,
                        value = null,
                        prefill = false,
                        candidates = distinctValues,
                        source = "EXPLICIT_RULE",
                        conflict = true,
                        reason = "显式规则冲突，请选择"
                    )
                } else {
                    val value = distinctValues.single()
                    val canPrefillRule = field != MemoryField.PERSON
                    fields[field] = if (canPrefillRule) {
                        FieldRecommendation(
                            field = field,
                            value = value,
                            prefill = true,
                            candidates = listOf(value),
                            source = "EXPLICIT_RULE",
                            reason = "用户固定规则",
                            matchesNoteMerchant = matched != null && topRules.any { it.merchantKey != null }
                        )
                    } else {
                        FieldRecommendation(
                            field = field,
                            value = null,
                            prefill = false,
                            candidates = listOf(value),
                            source = "EXPLICIT_RULE",
                            reason = "关联人只推荐，不自动预填"
                        )
                    }
                }
                return@forEach
            }

            if (!settings.isFieldEnabled(field)) return@forEach
            // 指定场景的纠正优先，缺少场景证据时仍使用原来的通用习惯。
            fun summaryFor(scope: String?) = summarize(
                groupKey = GroupKey(query.ledgerId, direction, canonicalKey, scope, field),
                evidence = evidence,
                nowMillis = nowMillis,
                zone = zone,
                settings = settings,
                isValid = isValid
            )
            // 目录合并了两个钱包，自动捕获则按来源分开。只有一边有有效依据时才能借用。
            val scoped = if (scene == "微信/支付宝直转") {
                val wallets = listOf("支付宝直转", "微信直转").map(::summaryFor)
                    .filter { it.status != PreferenceStatus.NO_EVIDENCE }
                if (wallets.size > 1) return@forEach
                wallets.singleOrNull() ?: summaryFor(scene)
            } else summaryFor(scene)
            val summary = if (scene != null && scoped.status == PreferenceStatus.NO_EVIDENCE) summaryFor(null) else scoped
            when {
                summary.prefillValue != null -> {
                    fields[field] = FieldRecommendation(
                        field = field,
                        value = summary.prefillValue,
                        prefill = true,
                        candidates = summary.candidates.map { it.value },
                        source = "RECENT_PREFERENCE",
                        reason = summary.reason,
                        matchesNoteMerchant = matched != null
                    )
                }
                summary.candidates.isNotEmpty() -> {
                    val topCount = summary.candidates.maxOf { it.count }
                    val tied = summary.candidates.count { it.count == topCount } > 1
                    fields[field] = FieldRecommendation(
                        field = field,
                        value = null,
                        prefill = false,
                        candidates = summary.candidates.map { it.value },
                        source = "RECENT_PREFERENCE",
                        conflict = tied,
                        reason = summary.reason
                    )
                }
            }
        }
        val supported = resolvedAlias != null || fields.values.any { it.matchesNoteMerchant }
        return MemoryRecommendation(
            canonicalMerchant = canonicalMerchant.takeIf { matched == null || supported },
            matchedMerchant = matched?.takeIf { supported },
            aliasStatus = when (resolvedAlias) {
                null -> AliasStatus.NONE
                else -> AliasStatus.RESOLVED
            },
            fields = fields
        )
    }
}

package com.tuanji.bookkeeping.engine.memory

import java.time.LocalDate

/** 允许本地学习的字段。金额、实际付款、收支方向、原单与分摊比例永远不在此列。 */
enum class MemoryField {
    CATEGORY,
    PLATFORM,
    LEDGER,
    PAYMENT_ACCOUNT,
    PERSON;

    companion object {
        fun fromStorage(raw: String): MemoryField? = entries.firstOrNull { it.name == raw }
    }
}

enum class EvidenceOrigin {
    USER_ACTIVE,
    USER_CORRECTION,
    UNCHANGED_RECOMMENDATION,
    BATCH_CONFIRM,
    IMPORT_HISTORY,
    MODEL_BACKFILL;

    /** 只有用户主动选择/纠正并保存的字段才构成有效证据。 */
    val countsAsEffectiveEvidence: Boolean
        get() = this == USER_ACTIVE || this == USER_CORRECTION
}

/** 本地记忆开关。账户与关联人学习默认关闭；暂停学习不影响查询既有偏好。 */
data class MemorySettings(
    val preferencesEnabled: Boolean = true,
    val learningPaused: Boolean = false,
    val categoryLearningEnabled: Boolean = true,
    val platformLearningEnabled: Boolean = true,
    val ledgerLearningEnabled: Boolean = true,
    val accountLearningEnabled: Boolean = false,
    val personLearningEnabled: Boolean = false
) {
    fun isFieldEnabled(field: MemoryField): Boolean = when (field) {
        MemoryField.CATEGORY -> categoryLearningEnabled
        MemoryField.PLATFORM -> platformLearningEnabled
        MemoryField.LEDGER -> ledgerLearningEnabled
        MemoryField.PAYMENT_ACCOUNT -> accountLearningEnabled
        MemoryField.PERSON -> personLearningEnabled
    }

    /** 是否允许写入/替换学习证据。关闭使用或暂停学习时停止新增与替换。 */
    fun allowsLearning(field: MemoryField): Boolean =
        preferencesEnabled && !learningPaused && isFieldEnabled(field)

    /** 是否允许读取偏好、规则和个人词典。关闭使用后不查询偏好。 */
    val allowsQuery: Boolean
        get() = preferencesEnabled
}

data class GroupKey(
    val ledgerId: Long?,
    val direction: String?,
    val merchantKey: String?,
    val scene: String?,
    val field: MemoryField
)

/**
 * 一条有效学习贡献。主键语义为（transactionStableId, field）：
 * 同一交易的同一字段只保留一条贡献；纠错时替换，改商户/账本时移动到新组。
 */
data class EvidenceRecord(
    val transactionStableId: String,
    val field: MemoryField,
    val ledgerId: Long? = null,
    val direction: String? = null,
    val merchantKey: String? = null,
    val scene: String? = null,
    val targetValue: Long,
    val confirmedAtMillis: Long,
    val localDate: LocalDate,
    val origin: EvidenceOrigin = EvidenceOrigin.USER_ACTIVE
) {
    fun groupKey(): GroupKey = GroupKey(ledgerId, direction, merchantKey, scene, field)
}

/** 用户显式设定的固定规则，与自动偏好分开管理。 */
data class PreferenceRule(
    val id: Long = 0,
    val ledgerId: Long? = null,
    val direction: String? = null,
    val merchantKey: String? = null,
    val scene: String? = null,
    val field: MemoryField,
    val targetValue: Long,
    val locked: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMillis: Long = 0,
    val updatedAtMillis: Long = 0
)

/** 个人词典：别名 -> 规范商户。作用域默认限账本，可锁定、停用或删除。 */
data class AliasEntry(
    val id: Long = 0,
    val ledgerId: Long? = null,
    val alias: String,
    val aliasKey: String,
    val targetMerchant: String,
    val targetMerchantKey: String,
    val locked: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMillis: Long = 0,
    val updatedAtMillis: Long = 0
)

data class Candidate(
    val value: Long,
    val count: Int,
    val distinctLocalDates: Int,
    val lastConfirmedAtMillis: Long,
    val supportsLatest: Boolean
)

enum class PreferenceStatus {
    NO_EVIDENCE,
    WEAK_CANDIDATE,
    CANDIDATE,
    PREFILL
}

/** 由证据重算的摘要，不单独持久化，避免缓存与证据不一致。 */
data class PreferenceSummary(
    val groupKey: GroupKey,
    val recentEvidence: List<EvidenceRecord> = emptyList(),
    val candidates: List<Candidate> = emptyList(),
    val prefillValue: Long? = null,
    val status: PreferenceStatus = PreferenceStatus.NO_EVIDENCE,
    val lastConfirmedAtMillis: Long? = null,
    val reason: String = ""
)

/** 创建/修改交易时映射给学习层的纯事实，不携带金额与备注等隐私内容。 */
data class MemoryFacts(
    val transactionStableId: String,
    val direction: String? = null,
    val ledgerIds: List<Long> = emptyList(),
    val merchant: String? = null,
    val categoryId: Long? = null,
    val platformId: Long? = null,
    val paymentAccountId: Long? = null,
    val personId: Long? = null,
    val scene: String? = null,
    val generated: Boolean = false,
    /** 多账本交易必须明确指定唯一学习范围，否则不产生贡献。 */
    val explicitLearningScopeLedgerId: Long? = null
)

data class LearningOptions(
    val origin: EvidenceOrigin = EvidenceOrigin.USER_ACTIVE,
    val remember: Boolean = true,
    /** 来自未改动推荐的字段不投票（设计 §9.2）：新建交易时从证据中排除这些字段。 */
    val excludedFields: Set<MemoryField> = emptySet()
)

/** 一次保存对记忆产生的变更描述；由数据层与交易写入放在同一事务。 */
data class MemoryMutation(
    val transactionStableId: String,
    val removeAllForTransaction: Boolean = false,
    val removeFields: Set<MemoryField> = emptySet(),
    val incoming: List<EvidenceRecord> = emptyList()
)

data class PreferenceQuery(
    val ledgerId: Long? = null,
    val direction: String? = null,
    val merchant: String? = null,
    val scene: String? = null,
    /** 仅本机解析单笔草稿时临时匹配，不写入学习证据。 */
    val localNote: String? = null
)

enum class AliasStatus {
    NONE,
    RESOLVED,
    AMBIGUOUS
}

sealed interface AliasResolution {
    data object None : AliasResolution
    data class Resolved(
        val canonicalMerchant: String,
        val locked: Boolean
    ) : AliasResolution

    data class Ambiguous(
        val candidates: List<String>
    ) : AliasResolution
}

data class FieldRecommendation(
    val field: MemoryField,
    val value: Long? = null,
    val prefill: Boolean = false,
    val candidates: List<Long> = emptyList(),
    val source: String = "NONE",
    val conflict: Boolean = false,
    val reason: String = "",
    /** 本字段的预填来自备注中匹配到的商户，通用规则不算。 */
    val matchesNoteMerchant: Boolean = false
)

data class MemoryRecommendation(
    val canonicalMerchant: String? = null,
    val aliasStatus: AliasStatus = AliasStatus.NONE,
    val aliasCandidates: List<String> = emptyList(),
    val fields: Map<MemoryField, FieldRecommendation> = emptyMap(),
    val matchedMerchant: String? = null
)

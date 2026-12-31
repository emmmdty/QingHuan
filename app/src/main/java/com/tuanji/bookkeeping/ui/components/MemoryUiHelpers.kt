package com.tuanji.bookkeeping.ui.components

import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.MemoryEngine
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceStatus
import java.time.ZoneId

/** 把学习层 ID 翻译成界面可读名称；找不到时退化为“已删除项”。 */
data class MemoryNameLookup(
    val categories: Map<Long, String> = emptyMap(),
    val platforms: Map<Long, String> = emptyMap(),
    val ledgers: Map<Long, String> = emptyMap(),
    val paymentAccounts: Map<Long, String> = emptyMap(),
    val people: Map<Long, String> = emptyMap()
) {
    fun nameFor(field: MemoryField, value: Long): String = when (field) {
        MemoryField.CATEGORY -> categories[value]
        MemoryField.PLATFORM -> platforms[value]
        MemoryField.LEDGER -> ledgers[value]
        MemoryField.PAYMENT_ACCOUNT -> paymentAccounts[value]
        MemoryField.PERSON -> people[value]
    } ?: "已删除项 #$value"
}

data class MemoryGroupItem(
    val groupKey: GroupKey,
    val fieldLabel: String,
    val scopeLabel: String,
    val targetName: String,
    val prefillName: String?,
    val status: PreferenceStatus,
    val evidenceCount: Int,
    val latestConfirmedAtMillis: Long?,
    val reason: String,
    val nextStepHint: String? = null
)

fun MemoryField.displayLabel(): String = when (this) {
    MemoryField.CATEGORY -> "分类"
    MemoryField.PLATFORM -> "消费平台"
    MemoryField.LEDGER -> "账本"
    MemoryField.PAYMENT_ACCOUNT -> "支付账户"
    MemoryField.PERSON -> "关联人"
}

fun directionDisplayLabel(direction: String?): String = when (direction?.trim()?.uppercase()) {
    "EXPENSE" -> "支出"
    "INCOME" -> "收入"
    "EXCLUDED" -> "不计收支"
    else -> ""
}

/**
 * “我的记账习惯”里的偏好依据摘要：每组只展示可重算的择优结果与原因，
 * 不展示金额、备注等隐私内容。纯函数，便于 JVM 测试固定时钟重放。
 */
fun buildMemoryGroupItems(
    evidence: List<EvidenceRecord>,
    settings: MemorySettings,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    lookup: MemoryNameLookup = MemoryNameLookup(),
    isValid: (MemoryField, Long) -> Boolean = { _, _ -> true }
): List<MemoryGroupItem> {
    if (!settings.allowsQuery) return emptyList()
    val groups = evidence
        .filter { settings.isFieldEnabled(it.field) }
        .map { it.groupKey() }
        .distinct()
    return groups.map { key ->
        val summary = MemoryEngine.summarize(
            groupKey = key,
            evidence = evidence,
            nowMillis = nowMillis,
            zone = zone,
            settings = settings,
            isValid = isValid
        )
        val scopeParts = buildList {
            key.ledgerId?.let { add(lookup.ledgers[it] ?: "已删除账本") }
            directionDisplayLabel(key.direction).takeIf { it.isNotBlank() }?.let { add(it) }
            key.scene?.let { add(it) }
            add(key.merchantKey?.takeIf { it.isNotBlank() } ?: "不限商户")
        }
        val topCandidate = summary.candidates.firstOrNull()
        val nextStepHint = when {
            summary.status == PreferenceStatus.PREFILL && key.scene != null -> summary.reason
            summary.status == PreferenceStatus.PREFILL ->
                "已达到自动预填门槛（有效选择 ${topCandidate?.count ?: summary.recentEvidence.size} 次）"
            key.field == MemoryField.PERSON ->
                "关联人只推荐候选，不会自动预填"
            topCandidate != null && topCandidate.count < MemoryEngine.PREFILL_MIN_COUNT ->
                "再选 ${MemoryEngine.PREFILL_MIN_COUNT - topCandidate.count} 次（覆盖至少 ${MemoryEngine.PREFILL_MIN_DISTINCT_DATES} 天）可达到自动预填门槛"
            topCandidate != null && topCandidate.distinctLocalDates < MemoryEngine.PREFILL_MIN_DISTINCT_DATES ->
                "再在不同日期选 ${MemoryEngine.PREFILL_MIN_DISTINCT_DATES - topCandidate.distinctLocalDates} 天可达到自动预填门槛"
            else -> null
        }
        MemoryGroupItem(
            groupKey = key,
            fieldLabel = key.field.displayLabel(),
            scopeLabel = scopeParts.joinToString(" · ").ifBlank { "全局" },
            targetName = summary.prefillValue?.let { lookup.nameFor(key.field, it) }
                ?: summary.candidates.firstOrNull()?.let { lookup.nameFor(key.field, it.value) }
                ?: "无候选",
            prefillName = summary.prefillValue?.let { lookup.nameFor(key.field, it) },
            status = summary.status,
            evidenceCount = topCandidate?.count ?: 0,
            latestConfirmedAtMillis = summary.lastConfirmedAtMillis,
            reason = summary.reason,
            nextStepHint = nextStepHint
        )
    }.sortedWith(
        compareBy<MemoryGroupItem> { statusOrder(it.status) }
            .thenByDescending { it.latestConfirmedAtMillis ?: Long.MIN_VALUE }
    )
}

private fun statusOrder(status: PreferenceStatus): Int = when (status) {
    PreferenceStatus.PREFILL -> 0
    PreferenceStatus.CANDIDATE -> 1
    PreferenceStatus.WEAK_CANDIDATE -> 2
    PreferenceStatus.NO_EVIDENCE -> 3
}

fun PreferenceStatus.displayLabel(): String = when (this) {
    PreferenceStatus.PREFILL -> "自动预填"
    PreferenceStatus.CANDIDATE -> "候选"
    PreferenceStatus.WEAK_CANDIDATE -> "还在学习"
    PreferenceStatus.NO_EVIDENCE -> "无依据"
}

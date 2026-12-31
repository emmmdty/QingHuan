package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.engine.memory.*

/** 同一作用域内，最近两笔不同流水都由用户改到同一分类，才询问是否固定。 */
internal fun categorySuggestion(
    stableId: String, settings: MemorySettings, evidence: List<EvidenceRecord>, rules: List<PreferenceRule>
): PreferenceRule? {
    if (!settings.preferencesEnabled || settings.learningPaused || !settings.categoryLearningEnabled) return null
    val latest = evidence.singleOrNull {
        it.transactionStableId == stableId && it.field == MemoryField.CATEGORY &&
            it.origin == EvidenceOrigin.USER_CORRECTION && !it.merchantKey.isNullOrBlank()
    } ?: return null
    val recent = evidence.filter { it.groupKey() == latest.groupKey() }
        .sortedByDescending { it.confirmedAtMillis }.distinctBy { it.transactionStableId }.take(2)
    if (recent.size < 2 || latest !in recent || recent.any {
            it.origin != EvidenceOrigin.USER_CORRECTION || it.targetValue != latest.targetValue
        }) return null
    if (rules.any { it.field == latest.field && (it.merchantKey == null || it.merchantKey == latest.merchantKey) &&
            (it.ledgerId == null || it.ledgerId == latest.ledgerId) &&
            (it.direction == null || it.direction == latest.direction) &&
            (it.scene == null || it.scene == latest.scene) }) return null
    return PreferenceRule(ledgerId = latest.ledgerId, merchantKey = latest.merchantKey,
        direction = latest.direction, scene = latest.scene, field = latest.field, targetValue = latest.targetValue)
}

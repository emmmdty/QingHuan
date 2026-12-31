package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationResult

/**
 * A13：把跨来源对账结果标注到 CSV 预览行。只作差异提示/默认勾选建议：
 * - 同批 CSV 之间的重复仍由 BillFingerprint 的 EXISTING/IN_FILE 处理，避免把原始行误标成重复；
 * - 高置信精确匹配其它来源时默认取消勾选并标 CROSS_SOURCE；
 * - 低置信/仅日期候选保留勾选，只显示疑似重复与差异说明。
 */
object CrossSourcePreviewAnnotator {

    fun annotate(
        previews: List<ImportedBillPreview>,
        previewEntries: List<ReconciliationEntry>,
        result: ReconciliationResult,
        sourceLabel: (ReconciliationEntry) -> String
    ): List<ImportedBillPreview> = previews.mapIndexed { idx, preview ->
        val entry = previewEntries.getOrNull(idx) ?: return@mapIndexed preview
        val match = result.matchFor(entry.key) ?: return@mapIndexed preview
        val others = match.entries.filter {
            it.key != entry.key && !(it.source == DraftSource.CSV && !it.confirmed)
        }
        if (others.isEmpty()) return@mapIndexed preview
        val sources = others.map(sourceLabel).distinct()
        val note = if (match.conflicts.isNotEmpty()) {
            "对账差异：${match.conflicts.joinToString("；") { it.message }}"
        } else {
            "与${sources.joinToString("/")}疑似重复：${match.reason}"
        }
        val exact = match.exact
        preview.copy(
            crossSourceSources = sources,
            crossSourceNote = note,
            crossSourceConfidence = match.confidence,
            crossSourceExact = exact,
            duplicateType = if (exact && preview.duplicateType == ImportDuplicateType.NONE) {
                ImportDuplicateType.CROSS_SOURCE
            } else preview.duplicateType,
            selected = if (exact) false else preview.selected
        )
    }
}

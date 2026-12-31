package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType

sealed interface BillImportTarget {
    data class Existing(val transactionId: Long) : BillImportTarget
    data class NewInBatch(val sourceRecordId: Long) : BillImportTarget
}

data class PlannedOffsetImport(
    val preview: ImportedBillPreview,
    val target: BillImportTarget
)

data class BillImportPlan(
    val normalToInsert: List<ImportedBillPreview>,
    val offsetsToInsert: List<PlannedOffsetImport>,
    val skippedOffsets: List<ImportedBillPreview>
)

data class BillImportOutcome(
    val importedCount: Int,
    val importedOffsetCount: Int,
    val skippedOffsetCount: Int
)

data class ExternalBillSelection(
    val itemsForPlanner: List<ImportedBillPreview>,
    val pendingCategoryCount: Int,
    val hasImportableSelected: Boolean
)

/**
 * 预览行进入导入规划前的筛选（A11 起待分类普通行按方向落入系统“待分类”照常导入）：
 * - 所有已勾选的有效行进入规划；
 * - 未勾选的重复原支出仍要保留给 [BillImportPlanner] 按指纹映射冲减目标；
 * - [pendingCategoryCount] 只用于导入完成提示，不再阻止导入。
 */
object ExternalBillSelectionPolicy {
    fun prepare(items: List<ImportedBillPreview>): ExternalBillSelection {
        val selected = items.filter { it.selected && it.amountCents > 0L }
        val pendingCategoryCount = selected.count { it.offsetKind == null && it.categoryId <= 0L }
        val hasImportableSelected = selected.isNotEmpty()
        return ExternalBillSelection(items, pendingCategoryCount, hasImportableSelected)
    }
}

/**
 * 纯逻辑导入规划：决定普通行/冲减行的插入顺序与冲减目标，便于 JVM 单测覆盖 CSV 导出→导入完整还原。
 *
 * 「记录ID / 冲减自ID」只在本次导入文件内部使用：冲减行只能关联
 * 1) 本批一并导入的新原支出（NewInBatch），或
 * 2) 被取消勾选（重复）且按指纹匹配到账本已有原支出的行（Existing）。
 * 不会把导出端记录 ID 直接当作本地数据库 id 兜底，避免跨设备/换库导入时撞 id 挂到无关账单。
 */
object BillImportPlanner {

    fun plan(previews: List<ImportedBillPreview>, existingActive: List<TransactionEntity>): BillImportPlan {
        val activeNormalExpenses = existingActive.filter {
            it.offsetTargetId == null && it.rootType == RootType.EXPENSE && it.deletedAtMillis == null
        }
        val existingByFingerprint = HashMap<String, TransactionEntity>()
        activeNormalExpenses.forEach { tx ->
            existingByFingerprint.putIfAbsent(BillFingerprint.compute(tx), tx)
        }

        val normalToInsert = previews.filter { it.selected && it.amountCents > 0L && it.offsetKind == null }
        // 损坏文件或合并多次导出可能重复使用 ID。保留普通行，但不能猜测退款归属。
        val seenIds = HashSet<Long>()
        val ambiguousIds = HashSet<Long>()
        previews.forEach { row ->
            val id = row.sourceRecordId ?: return@forEach
            if (!seenIds.add(id)) ambiguousIds.add(id)
        }
        val newTargetBySourceId = HashMap<Long, ImportedBillPreview>()
        normalToInsert.forEach { p -> p.sourceRecordId?.let { newTargetBySourceId[it] = p } }

        val remainingNewBySourceId = HashMap<Long, Long>()
        newTargetBySourceId.forEach { (id, p) -> remainingNewBySourceId[id] = p.amountCents }

        // 先按目标聚合已有有效冲减，避免「每个原支出 × 全部账单」的 O(N²) 扫描
        val existingOffsetTotals = LedgerMath.offsetTotalsByTarget(existingActive)
        val remainingExistingById = HashMap<Long, Long>()
        activeNormalExpenses.forEach { target ->
            val used = existingOffsetTotals[target.id] ?: 0L
            remainingExistingById[target.id] = (target.amountCents - used).coerceAtLeast(0L)
        }

        // 被取消勾选（如判定为已有重复）的普通行：只按指纹映射到账本里对应的已有原支出
        val sourceIdToExistingTarget = HashMap<Long, TransactionEntity>()
        previews.forEach { p ->
            if (p.offsetKind != null || p.selected) return@forEach
            val src = p.sourceRecordId ?: return@forEach
            val fp = BillFingerprint.compute(p)
            val match = existingByFingerprint[fp] ?: return@forEach
            sourceIdToExistingTarget[src] = match
        }

        val offsets = mutableListOf<PlannedOffsetImport>()
        val skipped = mutableListOf<ImportedBillPreview>()

        previews.filter { it.selected && it.offsetKind != null }.forEach { preview ->
            if (preview.amountCents <= 0L) {
                skipped.add(preview)
                return@forEach
            }
            val ref = preview.offsetTargetRef
            if (ref == null || ref <= 0 || ref in ambiguousIds) {
                skipped.add(preview)
                return@forEach
            }

            val newTarget = newTargetBySourceId[ref]
            if (newTarget != null) {
                val remain = remainingNewBySourceId[ref] ?: 0L
                if (newTarget.rootType == RootType.EXPENSE && preview.amountCents <= remain) {
                    remainingNewBySourceId[ref] = remain - preview.amountCents
                    offsets.add(PlannedOffsetImport(preview, BillImportTarget.NewInBatch(ref)))
                } else {
                    skipped.add(preview)
                }
                return@forEach
            }

            val existingTarget = sourceIdToExistingTarget[ref]
            if (existingTarget != null) {
                val remain = remainingExistingById[existingTarget.id] ?: 0L
                if (preview.amountCents <= remain) {
                    remainingExistingById[existingTarget.id] = remain - preview.amountCents
                    offsets.add(PlannedOffsetImport(preview, BillImportTarget.Existing(existingTarget.id)))
                } else {
                    skipped.add(preview)
                }
            } else {
                skipped.add(preview)
            }
        }

        return BillImportPlan(
            normalToInsert = normalToInsert,
            offsetsToInsert = offsets,
            skippedOffsets = skipped
        )
    }
}

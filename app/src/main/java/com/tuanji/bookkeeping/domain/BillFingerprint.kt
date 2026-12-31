package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.engine.bookkeeping.MerchantNormalizer
import java.security.MessageDigest

enum class ImportDuplicateType {
    NONE,
    /** 与账本里已有的未删除账单重复 */
    EXISTING,
    /** 与本次文件里前面的行重复 */
    IN_FILE,
    /** 与其它来源（通知/截图/AI 草稿/正式账单）的未确认对账候选重复 */
    CROSS_SOURCE
}

/**
 * CSV 导入去重指纹：发生时间（秒）+ 金额 + 归一化商户 + 收支方向。
 */
object BillFingerprint {

    fun compute(occurredAtMillis: Long, amountCents: Long, merchant: String, direction: String): String {
        val epochSecond = Math.floorDiv(occurredAtMillis, 1_000L)
        val raw = "$epochSecond|$amountCents|${normalizeMerchant(merchant)}|$direction"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun compute(tx: TransactionEntity): String {
        val direction = tx.offsetKind?.name ?: tx.rootType.name
        return compute(tx.occurredAtMillis, tx.amountCents, tx.merchant, direction)
    }

    fun compute(item: ImportedBillPreview): String =
        compute(item.occurredAtMillis, item.amountCents, item.merchant, directionOf(item))

    fun normalizeMerchant(raw: String): String = MerchantNormalizer.normalize(raw)

    fun directionOf(tx: TransactionEntity): String = tx.offsetKind?.name ?: tx.rootType.name

    fun directionOf(item: ImportedBillPreview): String = item.offsetKind?.name ?: item.rootType.name

    /**
     * 解析完成后的首次去重标记：重复行（含与已有账单重复、文件内重复）默认取消勾选。
     */
    fun markInitialDuplicates(
        items: List<ImportedBillPreview>,
        existingFingerprints: Set<String>
    ): List<ImportedBillPreview> {
        val seenInFile = mutableSetOf<String>()
        return items.map { item ->
            val fp = item.fingerprint.ifBlank { compute(item) }
            val repeatedInFile = fp in seenInFile
            seenInFile.add(fp)
            val dup = when {
                fp in existingFingerprints -> ImportDuplicateType.EXISTING
                repeatedInFile -> ImportDuplicateType.IN_FILE
                else -> ImportDuplicateType.NONE
            }
            item.copy(
                fingerprint = fp,
                duplicateType = dup,
                selected = dup == ImportDuplicateType.NONE
            )
        }
    }

    /**
     * 预览某一行被修改后重新计算全部行的重复状态：
     * 被修改行若指纹变唯一则自动勾选，仍重复则取消勾选；其他行保留用户勾选状态。
     */
    fun recheckAfterEdit(
        items: List<ImportedBillPreview>,
        existingFingerprints: Set<String>,
        editedIndex: Int
    ): List<ImportedBillPreview> {
        val seenInFile = mutableSetOf<String>()
        return items.mapIndexed { index, item ->
            val fp = item.fingerprint.ifBlank { compute(item) }
            val repeatedInFile = fp in seenInFile
            seenInFile.add(fp)
            val dup = when {
                fp in existingFingerprints -> ImportDuplicateType.EXISTING
                repeatedInFile -> ImportDuplicateType.IN_FILE
                else -> ImportDuplicateType.NONE
            }
            val selected = if (index == editedIndex) dup == ImportDuplicateType.NONE else item.selected
            item.copy(fingerprint = fp, duplicateType = dup, selected = selected)
        }
    }
}

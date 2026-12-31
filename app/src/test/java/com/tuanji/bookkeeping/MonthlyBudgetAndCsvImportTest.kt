package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportPlanner
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.BillImportTarget
import com.tuanji.bookkeeping.domain.BillsCsvCodec
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.ImportDuplicateType
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MonthlyBudgetAndCsvImportTest {

    private val t1 = LocalDateTime.of(2026, 12, 15, 12, 0, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val t2 = LocalDateTime.of(2026, 12, 16, 9, 30, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val cats = listOf(
        CategoryEntity(id = 1, rootType = RootType.EXPENSE, parentId = null, name = "餐饮美食", iconKey = "food_rice", colorHex = 0xFFFF8A65),
        CategoryEntity(id = 11, rootType = RootType.EXPENSE, parentId = 1, name = "聚餐宵夜", iconKey = "food_hotpot", colorHex = 0xFFEF5350),
        CategoryEntity(id = 12, rootType = RootType.EXPENSE, parentId = 1, name = "三餐正餐", iconKey = "food_bento", colorHex = 0xFFFF8A65)
    )
    private val accounts = listOf(
        PaymentAccountEntity(id = 1, name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信支付", iconKey = "pay_wechat", colorHex = 0xFF07C160),
        PaymentAccountEntity(id = 2, name = "蚂蚁花呗", groupType = AccountGroupType.CREDIT, institution = "支付宝", iconKey = "pay_huabei", colorHex = 0xFF00B0FF, isLiability = true)
    )
    private val platforms = listOf(
        PlatformEntity(id = 8, name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107)
    )

    private fun row(
        occurredAt: Long = t1,
        typeLabel: String = "支出",
        amount: String = "198",
        merchant: String = "海底捞火锅",
        recordId: Long = 12,
        offsetTargetId: Long? = null,
        l2: String = "聚餐宵夜",
        account: String = "蚂蚁花呗",
        note: String = "聚餐"
    ): String = BillsCsvCodec.encodeRow(
        occurredAtMillis = occurredAt,
        typeLabel = typeLabel,
        l1Name = "餐饮美食",
        l2Name = l2,
        amountPlainYuan = amount,
        accountName = account,
        platformName = "美团",
        merchant = merchant,
        personName = "饭搭子",
        ledgerNames = "日常账本",
        note = note,
        recordId = recordId,
        offsetTargetId = offsetTargetId
    )

    private fun exportCsv(): String {
        val sb = StringBuilder()
        sb.append(BillsCsvCodec.HEADER).append('\n')
        sb.append(row()).append('\n')
        sb.append(row(occurredAt = t2, typeLabel = "退款", amount = "50", recordId = 13, offsetTargetId = 12, note = "部分退款")).append('\n')
        return sb.toString()
    }

    private fun preview(
        sourceRecordId: Long?,
        amount: Long,
        offsetKind: OffsetKind? = null,
        offsetTargetRef: Long? = null,
        selected: Boolean = true,
        occurredAt: Long = t1,
        merchant: String = "海底捞火锅",
        categoryId: Long = 11
    ): ImportedBillPreview = ImportedBillPreview(
        occurredAtMillis = occurredAt,
        rootType = RootType.EXPENSE,
        amountCents = amount,
        categoryId = categoryId,
        categoryName = "聚餐宵夜",
        merchant = merchant,
        note = "",
        paymentAccountId = 1,
        paymentAccountName = "微信零钱",
        platformId = null,
        selected = selected,
        offsetKind = offsetKind,
        offsetTargetRef = offsetTargetRef,
        sourceRecordId = sourceRecordId
    )

    @Test
    fun csvCodecAndImporter_roundTripsOffsetRowsWithNewColumns() {
        val csv = exportCsv()
        val result = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, cats, accounts, platforms)
        assertNull(result.errorMessage)
        assertEquals(2, result.items.size)
        assertEquals(0, result.skippedCount)

        val normal = result.items[0]
        assertEquals(t1, normal.occurredAtMillis)
        assertEquals(19_800L, normal.amountCents)
        assertEquals(12L, normal.sourceRecordId)
        assertNull(normal.offsetKind)
        assertNull(normal.offsetTargetRef)
        assertEquals(11L, normal.categoryId)
        assertEquals(8L, normal.platformId)
        assertEquals(listOf("日常账本"), normal.ledgerNames)

        val refund = result.items[1]
        assertEquals(t2, refund.occurredAtMillis)
        assertEquals(5_000L, refund.amountCents)
        assertEquals(13L, refund.sourceRecordId)
        assertEquals(OffsetKind.REFUND, refund.offsetKind)
        assertEquals(12L, refund.offsetTargetRef)
        assertEquals(RootType.EXPENSE, refund.rootType)
        assertEquals(11L, refund.categoryId)
        assertEquals(2L, refund.paymentAccountId)
        assertEquals(8L, refund.platformId)
        assertEquals(listOf("日常账本"), refund.ledgerNames)

        // 指纹方向用 REFUND，与普通支出不同
        assertTrue(refund.fingerprint != BillFingerprint.compute(t2, 5_000L, "海底捞火锅", RootType.EXPENSE.name))
        assertEquals(refund.fingerprint, BillFingerprint.compute(t2, 5_000L, "海底捞火锅", OffsetKind.REFUND.name))

        // 空账本：先建普通支出，再按 记录ID → 冲减自ID 还原冲减
        val marked = BillFingerprint.markInitialDuplicates(result.items, emptySet())
        assertTrue(marked.all { it.selected })
        val plan = BillImportPlanner.plan(marked, emptyList())
        assertEquals(1, plan.normalToInsert.size)
        assertEquals(12L, plan.normalToInsert.first().sourceRecordId)
        assertEquals(1, plan.offsetsToInsert.size)
        assertEquals(BillImportTarget.NewInBatch(12L), plan.offsetsToInsert.first().target)
        assertEquals(OffsetKind.REFUND, plan.offsetsToInsert.first().preview.offsetKind)
        assertTrue(plan.skippedOffsets.isEmpty())
    }

    @Test
    fun csvImport_existingDuplicateOriginalUnselected_stillLinksOffsetToExistingBill() {
        val result = ExternalBillImporter.parseCsv(exportCsv(), BillImportSource.GENERIC, cats, accounts, platforms)
        val existingOriginal = TransactionEntity(
            id = 99L,
            rootType = RootType.EXPENSE,
            amountCents = 19_800L,
            categoryId = 11L,
            occurredAtMillis = t1,
            merchant = "海底捞火锅"
        )
        val existingFingerprint = BillFingerprint.compute(existingOriginal)
        val marked = BillFingerprint.markInitialDuplicates(result.items, setOf(existingFingerprint))
        assertEquals(ImportDuplicateType.EXISTING, marked[0].duplicateType)
        assertFalse(marked[0].selected)
        assertEquals(ImportDuplicateType.NONE, marked[1].duplicateType)
        assertTrue(marked[1].selected)

        // 导出ID 12 在账本里对应的是 ID 99：靠指纹映射到已有原支出，不重复建原支出
        val plan = BillImportPlanner.plan(marked, listOf(existingOriginal))
        assertTrue(plan.normalToInsert.isEmpty())
        assertEquals(1, plan.offsetsToInsert.size)
        assertEquals(BillImportTarget.Existing(99L), plan.offsetsToInsert.first().target)
        assertEquals(12L, plan.offsetsToInsert.first().preview.offsetTargetRef)
        assertTrue(plan.skippedOffsets.isEmpty())
    }

    @Test
    fun csvImport_offsetSkippedWhenTargetMissingOrOverCapacity() {
        // 找不到原支出
        val missing = listOf(
            preview(sourceRecordId = 13L, amount = 5_000L, offsetKind = OffsetKind.REFUND, offsetTargetRef = 777L)
        )
        val missingPlan = BillImportPlanner.plan(missing, emptyList())
        assertTrue(missingPlan.normalToInsert.isEmpty())
        assertTrue(missingPlan.offsetsToInsert.isEmpty())
        assertEquals(1, missingPlan.skippedOffsets.size)

        // 原支出已有大额冲减，剩余额度不足
        val existingOriginal = TransactionEntity(
            id = 12L, rootType = RootType.EXPENSE, amountCents = 19_800L, categoryId = 11L, occurredAtMillis = t1, merchant = "海底捞火锅"
        )
        val existingOffset = TransactionEntity(
            id = 100L, rootType = RootType.EXPENSE, amountCents = 19_000L, categoryId = 11L, occurredAtMillis = t2,
            merchant = "海底捞火锅", offsetTargetId = 12L, offsetKind = OffsetKind.REFUND
        )
        val overCap = listOf(
            preview(sourceRecordId = 13L, amount = 5_000L, offsetKind = OffsetKind.REIMBURSEMENT, offsetTargetRef = 12L, occurredAt = t2)
        )
        val overPlan = BillImportPlanner.plan(overCap, listOf(existingOriginal, existingOffset))
        assertTrue(overPlan.offsetsToInsert.isEmpty())
        assertEquals(1, overPlan.skippedOffsets.size)

        // 同一文件内多笔冲减合计不超过新建原支出金额：第二笔超额被跳过
        val twoOffsets = listOf(
            preview(sourceRecordId = 12L, amount = 3_500L, selected = true, occurredAt = t2, categoryId = 12L, merchant = "测试面馆"),
            preview(sourceRecordId = 101L, amount = 2_000L, offsetKind = OffsetKind.REFUND, offsetTargetRef = 12L, occurredAt = t2, merchant = "测试面馆"),
            preview(sourceRecordId = 102L, amount = 2_000L, offsetKind = OffsetKind.REFUND, offsetTargetRef = 12L, occurredAt = t2 + 60_000L, merchant = "测试面馆")
        )
        val batchPlan = BillImportPlanner.plan(twoOffsets, emptyList())
        assertEquals(1, batchPlan.normalToInsert.size)
        assertEquals(1, batchPlan.offsetsToInsert.size)
        assertEquals(1, batchPlan.skippedOffsets.size)
    }

    @Test
    fun offsetDuplicatesAreDetectedByKindDirection() {
        val parsed = ExternalBillImporter.parseCsv(exportCsv(), BillImportSource.GENERIC, cats, accounts, platforms)
        val refund = parsed.items[1]
        val existingOffset = TransactionEntity(
            id = 200L, rootType = RootType.EXPENSE, amountCents = 5_000L, categoryId = 11L,
            occurredAtMillis = t2, merchant = "海底捞火锅", offsetTargetId = 12L, offsetKind = OffsetKind.REFUND
        )
        val marked = BillFingerprint.markInitialDuplicates(parsed.items, setOf(BillFingerprint.compute(existingOffset)))
        assertEquals(ImportDuplicateType.NONE, marked[0].duplicateType)
        assertEquals(ImportDuplicateType.EXISTING, marked[1].duplicateType)
        assertFalse(marked[1].selected)
        // 同一行导出的指纹与自己重算一致
        assertEquals(BillFingerprint.compute(refund), refund.fingerprint)
    }

    @Test
    fun externalRefundRowsWithoutTargetColumnAreStillSkipped() {
        val csv = """
            日期时间,收支类型,一级分类,二级分类,金额(元),支付账户,商户,备注
            2026-12-15 12:00:00,支出,餐饮美食,聚餐宵夜,198.00,蚂蚁花呗,海底捞火锅,
            2026-12-16 09:30:00,退款,餐饮美食,聚餐宵夜,50.00,微信零钱,海底捞火锅,旧版导出无冲减自ID
        """.trimIndent()
        val result = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, cats, accounts, emptyList())
        assertEquals(1, result.items.size)
        assertEquals(1, result.skippedCount)
        assertNull(result.items.first().offsetKind)
    }

    @Test
    fun csvExportKeepsSecondsAndDedupUsesSecondGranularity() {
        val csv = exportCsv()
        assertTrue(csv.contains("2026-12-15 12:00:05"))
        assertTrue(csv.contains("2026-12-16 09:30:00"))

        val parsed = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, cats, accounts, platforms)
        val normal = parsed.items[0]
        assertEquals(normal.fingerprint, BillFingerprint.compute(t1 + 500L, normal.amountCents, normal.merchant, RootType.EXPENSE.name))
        assertTrue(normal.fingerprint != BillFingerprint.compute(t1 + 1_000L, normal.amountCents, normal.merchant, RootType.EXPENSE.name))

        val marked = BillFingerprint.markInitialDuplicates(parsed.items, setOf(normal.fingerprint))
        assertEquals(ImportDuplicateType.EXISTING, marked[0].duplicateType)
        assertFalse(marked[0].selected)
        assertEquals(ImportDuplicateType.NONE, marked[1].duplicateType)

        // 外部无秒 CSV 仍可解析，秒按 :00 处理
        val minuteOnlyCsv = """
            日期时间,收支类型,一级分类,二级分类,金额(元),支付账户,商户,备注
            2026-12-15 12:00,支出,餐饮美食,聚餐宵夜,198.00,蚂蚁花呗,海底捞火锅,
        """.trimIndent()
        val minuteOnly = ExternalBillImporter.parseCsv(minuteOnlyCsv, BillImportSource.GENERIC, cats, accounts, platforms)
        assertNull(minuteOnly.errorMessage)
        assertEquals(t1 - 5_000L, minuteOnly.items.first().occurredAtMillis)
    }
}

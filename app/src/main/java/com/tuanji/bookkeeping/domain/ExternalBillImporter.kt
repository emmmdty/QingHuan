package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.AccountMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogAccount
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogCategory
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogPlatform
import com.tuanji.bookkeeping.engine.bookkeeping.CategoryMatcher
import com.tuanji.bookkeeping.engine.bookkeeping.ChannelMatcher
import java.nio.charset.Charset

enum class BillImportSource(val label: String, val hint: String) {
    ALIPAY("支付宝账单", "支持支付宝导出的 CSV 账单文件（UTF-8 / GBK 自动识别）"),
    WECHAT("微信账单", "支持微信支付导出的 CSV 账单文件"),
    GENERIC("通用 CSV", "支持本应用导出的 CSV 或包含日期、类型、金额的表格")
}

data class ImportedBillPreview(
    val occurredAtMillis: Long,
    val rootType: RootType,
    val amountCents: Long,
    val categoryId: Long,
    val categoryName: String,
    val merchant: String,
    val note: String,
    val paymentAccountId: Long?,
    val paymentAccountName: String?,
    val platformId: Long?,
    val selected: Boolean = true,
    val fingerprint: String = "",
    val duplicateType: ImportDuplicateType = ImportDuplicateType.NONE,
    val edited: Boolean = false,
    // 仅清欢账本自己导出的冲减行会有值：退款/报销类型 + 关联的原支出导出记录ID
    val offsetKind: OffsetKind? = null,
    val offsetTargetRef: Long? = null,
    // 清欢账本导出的「记录ID」，用于导入时被冲减行引用
    val sourceRecordId: Long? = null,
    // 清欢账本导出的「所属账本」，为空时使用导入向导里选择的账本
    val ledgerNames: List<String> = emptyList(),
    // A13 跨来源对账提示（通知/截图/AI 草稿/正式账单）；只作核对提示，不覆盖用户字段
    val crossSourceSources: List<String> = emptyList(),
    val crossSourceNote: String = "",
    val crossSourceConfidence: Double = 0.0,
    val crossSourceExact: Boolean = false
)

data class BillImportParseResult(
    val detectedSource: BillImportSource,
    val items: List<ImportedBillPreview>,
    val skippedCount: Int,
    val errorMessage: String? = null
)

/**
 * 本地离线外部账单解析器：支持支付宝 CSV、微信支付 CSV 与清欢账本/通用 CSV。
 * 全程在设备本地完成，不上传任何账单数据。
 */
object ExternalBillImporter {

    fun decodeBytesSmart(bytes: ByteArray): String {
        // UTF-8 BOM check
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        // Alipay CSV exports on Windows are often GB18030/GBK; check replacement char or garbled Chinese headers
        val looksLikeUtf8Chinese = utf8.contains("交易时间") || utf8.contains("日期时间") || utf8.contains("金额") || !utf8.contains('\uFFFD')
        if (looksLikeUtf8Chinese) return utf8
        return runCatching { String(bytes, Charset.forName("GB18030")) }.getOrDefault(utf8)
    }

    fun parseCsv(
        rawText: String,
        preferredSource: BillImportSource?,
        categories: List<CategoryEntity>,
        accounts: List<PaymentAccountEntity>,
        platforms: List<PlatformEntity>
    ): BillImportParseResult {
        val iterator = rawText.lineSequence().dropWhile { it.isBlank() }.iterator()
        if (!iterator.hasNext()) {
            return BillImportParseResult(
                detectedSource = preferredSource ?: BillImportSource.GENERIC,
                items = emptyList(),
                skippedCount = 0,
                errorMessage = "文件内容为空，请确认选择了正确的 CSV 账单文件"
            )
        }

        // Find header line
        var preambleSource: BillImportSource? = null
        val header = iterator.asSequence().firstOrNull { line ->
            val isHeader = (line.contains("交易时间") && (line.contains("金额") || line.contains("收/支"))) ||
                (line.contains("日期时间") && line.contains("金额"))
            if (!isHeader && line.contains("支付宝")) preambleSource = BillImportSource.ALIPAY
            if (!isHeader && line.contains("微信支付")) preambleSource = BillImportSource.WECHAT
            isHeader
        }
        if (header == null) {
            return BillImportParseResult(
                detectedSource = preferredSource ?: BillImportSource.GENERIC,
                items = emptyList(),
                skippedCount = 0,
                errorMessage = "未识别到账单表头（需包含「交易时间/日期时间」与「金额」列）"
            )
        }

        val headerCols = parseCsvLine(header).map { it.trim().removePrefix("\uFEFF") }
        val detected = when {
            "交易分类" in headerCols -> BillImportSource.ALIPAY
            "交易类型" in headerCols && "交易对方" in headerCols -> BillImportSource.WECHAT
            else -> preambleSource ?: preferredSource ?: BillImportSource.GENERIC
        }

        fun colIndex(vararg names: String): Int {
            for (name in names) {
                val exact = headerCols.indexOfFirst { it.equals(name, ignoreCase = true) }
                if (exact >= 0) return exact
            }
            for (name in names) {
                val partial = headerCols.indexOfFirst { it.contains(name, ignoreCase = true) }
                if (partial >= 0) return partial
            }
            return -1
        }

        val idxTime = colIndex("交易时间", "日期时间", "日期", "时间")
        val idxDirection = colIndex("收/支", "收支类型", "类型")
        val idxAmount = colIndex("金额(元)", "金额（元）", "金额")
        val idxCat = colIndex("交易分类", "二级分类", "一级分类", "交易类型", "分类")
        val idxParentCat = colIndex("一级分类")
        val idxMerchant = colIndex("交易对方", "商户")
        val idxGoods = colIndex("商品说明", "商品", "备注")
        val idxNote = colIndex("备注", "说明")
        val idxPayMethod = colIndex("收/付款方式", "支付方式", "支付账户", "账户")
        val idxStatus = colIndex("交易状态", "当前状态")
        val idxRecordId = colIndex("记录ID")
        val idxOffsetTarget = colIndex("冲减自ID")
        val idxPlatform = colIndex("消费平台")
        val idxLedger = colIndex("所属账本")

        if (idxTime < 0 || idxAmount < 0) {
            return BillImportParseResult(
                detectedSource = detected,
                items = emptyList(),
                skippedCount = 0,
                errorMessage = "表头缺少「时间」或「金额」列，无法解析"
            )
        }

        val items = mutableListOf<ImportedBillPreview>()
        var skipped = 0

        for (line in iterator) {
            if (line.isBlank() || line.startsWith("---") || line.startsWith("导出")) continue
            val cols = parseCsvLine(line, iterator)
            if (cols.isEmpty()) {
                return BillImportParseResult(detected, emptyList(), skipped + 1, "CSV 引号未闭合，请检查文件后重试")
            }
            if (cols.size <= maxOf(idxTime, idxAmount)) {
                skipped++
                continue
            }

            val statusText = cols.getOrNull(idxStatus)?.trim().orEmpty()
            if (statusText.contains("交易关闭") || statusText.contains("已全额退款") || statusText.contains("失败")) {
                skipped++
                continue
            }

            val rawAmount = cols.getOrNull(idxAmount)?.trim().orEmpty()
            val cents = FormatUtils.parseYuanToCents(rawAmount)?.let { kotlin.math.abs(it) }
            if (cents == null || cents <= 0L) {
                skipped++
                continue
            }

            val dirText = cols.getOrNull(idxDirection)?.trim().orEmpty()
            val offsetKind = when {
                dirText.contains("退款") -> OffsetKind.REFUND
                dirText.contains("报销") -> OffsetKind.REIMBURSEMENT
                else -> null
            }
            val offsetTargetRef = if (offsetKind != null && idxOffsetTarget >= 0) {
                cols.getOrNull(idxOffsetTarget)?.trim()?.toLongOrNull()
            } else null
            if (offsetKind != null && offsetTargetRef == null) {
                // 外部 CSV 或旧版导出没有「冲减自ID」，无法知道关联哪笔原支出，只能跳过避免误记成普通支出
                skipped++
                continue
            }
            val rootType = if (offsetKind != null) RootType.EXPENSE else when {
                dirText.contains("收入") -> RootType.INCOME
                dirText.contains("支出") -> RootType.EXPENSE
                dirText == "/" || dirText.contains("不计") || dirText.contains("中性") || dirText.contains("其他") -> RootType.EXCLUDED
                rawAmount.startsWith("+") -> RootType.INCOME
                else -> RootType.EXPENSE
            }

            val occurredMillis = ImportDateTimeParser.parse(cols.getOrNull(idxTime)?.trim().orEmpty())
            if (occurredMillis == null) {
                skipped++
                continue
            }

            val merchant = cols.getOrNull(idxMerchant)?.trim().orEmpty().takeIf { it != "/" }.orEmpty()
            val goods = cols.getOrNull(idxGoods)?.trim().orEmpty().takeIf { it != "/" }.orEmpty()
            val extraNote = if (idxNote >= 0 && idxNote != idxGoods) {
                cols.getOrNull(idxNote)?.trim().orEmpty().takeIf { it != "/" }.orEmpty()
            } else ""
            val combinedNote = listOf(goods, extraNote).filter { it.isNotBlank() }.distinct().joinToString(" · ")

            val rawCat = cols.getOrNull(idxCat)?.trim().orEmpty()
            val rawParentCat = if (idxParentCat >= 0) cols.getOrNull(idxParentCat)?.trim().orEmpty() else ""
            val matchedCat = matchCategory(
                rootType = rootType,
                hints = listOf(rawCat, rawParentCat, merchant, combinedNote),
                categories = categories
            )

            val rawPay = cols.getOrNull(idxPayMethod)?.trim().orEmpty()
            val matchedAcc = matchAccount(rawPay, detected, accounts)
            val rawPlatform = if (idxPlatform >= 0) cols.getOrNull(idxPlatform)?.trim().orEmpty() else ""
            val matchedPlat = matchPlatform(detected, merchant, combinedNote, rawPlatform, platforms)
            val finalMerchant = merchant.take(40)
            val finalNote = combinedNote.take(80)
            val sourceRecordId = if (idxRecordId >= 0) cols.getOrNull(idxRecordId)?.trim()?.toLongOrNull() else null
            val ledgerNames = if (idxLedger >= 0) {
                cols.getOrNull(idxLedger)?.trim().orEmpty()
                    .split("/")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
            } else emptyList()

            items.add(
                ImportedBillPreview(
                    occurredAtMillis = occurredMillis,
                    rootType = rootType,
                    amountCents = cents,
                    categoryId = matchedCat?.id ?: 0L,
                    categoryName = matchedCat?.name ?: "待分类",
                    merchant = finalMerchant,
                    note = finalNote,
                    paymentAccountId = matchedAcc?.id,
                    paymentAccountName = matchedAcc?.name,
                    platformId = matchedPlat?.id,
                    fingerprint = BillFingerprint.compute(
                        occurredMillis,
                        cents,
                        finalMerchant,
                        offsetKind?.name ?: rootType.name
                    ),
                    offsetKind = offsetKind,
                    offsetTargetRef = offsetTargetRef,
                    sourceRecordId = sourceRecordId,
                    ledgerNames = ledgerNames
                )
            )
        }

        return BillImportParseResult(
            detectedSource = detected,
            items = items,
            skippedCount = skipped,
            errorMessage = if (items.isEmpty()) "未解析到有效账单行（已跳过 $skipped 行）" else null
        )
    }

    internal fun parseCsvLine(first: String, remaining: Iterator<String> = emptyList<String>().iterator()): List<String> {
        var line = first
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (true) {
            if (i == line.length) {
                if (!inQuotes) break
                if (!remaining.hasNext()) return emptyList()
                cur.append('\n')
                line = remaining.next()
                i = 0
                continue
            }
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(cur.toString().trim())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
            i++
        }
        result.add(cur.toString().trim())
        return result
    }

    private fun matchCategory(
        rootType: RootType,
        hints: List<String>,
        categories: List<CategoryEntity>
    ): CategoryEntity? {
        if (categories.isEmpty()) return null
        val catalog = categories.map {
            CatalogCategory(
                id = it.id,
                rootType = it.rootType.name,
                parentId = it.parentId,
                name = it.name,
                archived = it.isArchived
            )
        }
        val matched = CategoryMatcher.match(rootType.name, hints, catalog) ?: return null
        return categories.firstOrNull { it.id == matched.id }
    }

    private fun matchAccount(
        rawPay: String,
        source: BillImportSource,
        accounts: List<PaymentAccountEntity>
    ): PaymentAccountEntity? {
        if (accounts.isEmpty()) return null
        val catalog = accounts.map {
            CatalogAccount(
                id = it.id,
                name = it.name,
                institution = it.institution,
                isLiability = it.isLiability,
                archived = it.isArchived
            )
        }
        val matched = AccountMatcher.match(
            rawHint = rawPay,
            sourceChannel = source.name,
            accounts = catalog
        ) ?: return null
        return accounts.firstOrNull { it.id == matched.id }
    }

    private fun matchPlatform(
        source: BillImportSource,
        merchant: String,
        note: String,
        rawPlatform: String,
        platforms: List<PlatformEntity>
    ): PlatformEntity? {
        if (platforms.isEmpty()) return null
        if (rawPlatform.isNotBlank()) {
            platforms.firstOrNull { !it.isArchived && it.name == rawPlatform }?.let { return it }
        }
        val catalog = platforms.map {
            CatalogPlatform(id = it.id, name = it.name, archived = it.isArchived)
        }
        val hints = buildList {
            add(merchant)
            add(note)
            if (rawPlatform.isNotBlank()) add(rawPlatform)
        }
        val matched = ChannelMatcher.match(
            hints = hints,
            platforms = catalog,
            sourceChannel = source.takeIf { it != BillImportSource.GENERIC }?.name
        ) ?: return null
        return platforms.firstOrNull { it.id == matched.id }
    }
}

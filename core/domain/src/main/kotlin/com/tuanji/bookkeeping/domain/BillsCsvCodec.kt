package com.tuanji.bookkeeping.domain

/**
 * 账单 CSV 导出编码：末尾追加「记录ID」「冲减自ID」两列，供本应用自己的 CSV 导入完整还原冲减关联。
 */
object BillsCsvCodec {
    const val HEADER = "日期时间,收支类型,一级分类,二级分类,金额(元),支付账户,消费平台,商户,关联人,所属账本,备注,记录ID,冲减自ID"

    fun escape(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    fun encodeRow(
        occurredAtMillis: Long,
        typeLabel: String,
        l1Name: String,
        l2Name: String,
        amountPlainYuan: String,
        accountName: String,
        platformName: String,
        merchant: String,
        personName: String,
        ledgerNames: String,
        note: String,
        recordId: Long,
        offsetTargetId: Long?
    ): String {
        val row = listOf(
            FormatUtils.formatFullDateTimeWithSeconds(occurredAtMillis),
            typeLabel,
            l1Name,
            l2Name,
            amountPlainYuan,
            accountName,
            platformName,
            merchant,
            personName,
            ledgerNames,
            note,
            recordId.toString(),
            offsetTargetId?.toString().orEmpty()
        ).joinToString(",") { escape(it) }
        return row
    }
}

package com.tuanji.bookkeeping.domain

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** 一次性预览快照。文件名只显示在本机，确认后不再重读可被替换的 URI。 */
class BillDocument(val name: String, val text: String, val pages: List<ByteArray> = emptyList()) {
    init {
        require(text.isNotBlank() || pages.isNotEmpty()) { "没有可读取的账单内容" }
        require(text.length <= MAX_TEXT) { "内容超过 5 万字，请拆分后再试" }
        require(pages.size <= MAX_PAGES && pages.sumOf { it.size.toLong() } <= MAX_BYTES) {
            "扫描件过大，请拆分后再试"
        }
    }

    val summary get() = if (pages.isEmpty()) "${text.length} 字" else "${pages.size} 页图片"

    companion object {
        const val MAX_BYTES = 12 * 1024 * 1024
        const val MAX_TEXT = 50_000
        const val MAX_PAGES = 6

        fun read(name: String, input: InputStream): BillDocument {
            val extension = name.substringAfterLast('.', "").lowercase()
            val text = when (extension) {
                "txt", "md", "markdown", "csv", "tsv" -> {
                    val bytes = input.bounded(MAX_BYTES)
                    val raw = if (bytes.size > 1 && ((bytes[0].toInt() == -1 && bytes[1].toInt() == -2) ||
                            (bytes[0].toInt() == -2 && bytes[1].toInt() == -1))) {
                        bytes.toString(Charsets.UTF_16).removePrefix("\uFEFF")
                    } else ExternalBillImporter.decodeBytesSmart(bytes)
                    require(raw.none { it == '\u0000' || it == '\uFFFD' }) { "文字无法解码，请另存为 UTF-8" }
                    raw.trim()
                }
                "xlsx" -> ExcelStatement.read(input.bounded(MAX_BYTES))
                "xls" -> error("请将旧版 Excel 另存为 .xlsx 或 CSV")
                else -> error("请选择 TXT、MD、CSV、TSV、XLSX 或 PDF 账单")
            }
            return BillDocument(name, text)
        }
    }
}

private fun InputStream.bounded(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(n <= limit - out.size()) { "文件过大，请拆分后再试" }
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

/** 仅转录工作簿中可见工作表的单元格值。不执行公式、宏或外部链接。 */
private object ExcelStatement {
    private const val UNPACKED_LIMIT = 20 * 1024 * 1024

    fun read(bytes: ByteArray): String {
        val files = mutableMapOf<String, ByteArray>()
        var remaining = UNPACKED_LIMIT
        ZipInputStream(bytes.inputStream()).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= 1024) { "工作簿包含过多文件" }
                val part = zip.bounded(remaining)
                remaining -= part.size
                if (entry.name.startsWith("xl/")) files[entry.name] = part
            }
        }
        val names = mutableMapOf<String, String>()
        val shared = mutableListOf<String>()
        val formats = mutableMapOf<Int, String>()
        val styles = mutableListOf<Int>()
        var base1904 = false
        val result = StringBuilder()
        fun xml(path: String, handler: DefaultHandler) {
            val data = files[path] ?: error("工作簿不完整或已加密")
            require(data.none { it == 0.toByte() } && !data.toString(Charsets.UTF_8).contains("<!DOCTYPE", true)) {
                "工作簿 XML 格式不受支持"
            }
            SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
            }.newSAXParser().parse(data.inputStream(), handler)
        }
        xml("xl/_rels/workbook.xml.rels", object : DefaultHandler() {
            override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                if (local == "Relationship" && a.getValue("Type").orEmpty().endsWith("/worksheet")) {
                    val target = a.getValue("Target")
                    names[a.getValue("Id")] = if (target.startsWith("/")) target.drop(1) else "xl/$target"
                }
            }
        })
        val sheets = mutableListOf<Pair<String, String>>()
        xml("xl/workbook.xml", object : DefaultHandler() {
            override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                if (local == "workbookPr") base1904 = a.getValue("date1904") in setOf("1", "true")
                if (local != "sheet" || a.getValue("state") in setOf("hidden", "veryHidden")) return
                val id = (0 until a.length).firstOrNull { a.getLocalName(it) == "id" } ?: return
                names[a.getValue(id)]?.let { sheets.add(a.getValue("name") to it) }
            }
        })
        if ("xl/sharedStrings.xml" in files) xml("xl/sharedStrings.xml", object : DefaultHandler() {
            var inText = false
            val value = StringBuilder()
            override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                if (local == "t") inText = true
            }
            override fun characters(chars: CharArray, start: Int, n: Int) {
                if (inText) value.append(chars, start, n)
            }
            override fun endElement(uri: String, local: String, q: String) {
                if (local == "t") inText = false
                if (local == "si") {
                    require(shared.size < 100_000) { "工作簿文字过多，请拆分" }
                    shared.add(value.toString())
                    value.clear()
                }
            }
        })
        if ("xl/styles.xml" in files) xml("xl/styles.xml", object : DefaultHandler() {
            var inStyles = false
            override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                if (local == "numFmt") formats[a.getValue("numFmtId").toInt()] = a.getValue("formatCode")
                if (local == "cellXfs") inStyles = true
                if (inStyles && local == "xf") styles.add(a.getValue("numFmtId")?.toIntOrNull() ?: 0)
            }
            override fun endElement(uri: String, local: String, q: String) {
                if (local == "cellXfs") inStyles = false
            }
        })
        for ((title, path) in sheets) {
            val startSize = result.length
            val hidden = BooleanArray(16_385)
            xml(path, object : DefaultHandler() {
                var skip = false
                var column = 0
                var previous = 0
                var reading = false
                var type = ""
                var style = 0
                var formula = false
                val value = StringBuilder()
                override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                    when (local) {
                        "col" -> if (a.getValue("hidden") in setOf("1", "true")) {
                            hidden.fill(true, a.getValue("min").toInt(), a.getValue("max").toInt() + 1)
                        }
                        "row" -> {
                            previous = 0
                            skip = a.getValue("hidden") in setOf("1", "true")
                        }
                        "c" -> {
                            column = a.getValue("r")?.takeWhile { it in 'A'..'Z' }
                                ?.fold(0) { x, c -> x * 26 + (c - 'A' + 1) } ?: previous + 1
                            type = a.getValue("t").orEmpty()
                            style = a.getValue("s")?.toIntOrNull() ?: 0
                            formula = false
                            value.clear()
                        }
                        "f" -> formula = true
                        "t", "v" -> reading = true
                    }
                }
                override fun characters(chars: CharArray, start: Int, n: Int) {
                    if (reading) value.append(chars, start, n)
                }
                override fun endElement(uri: String, local: String, q: String) {
                    when (local) {
                        "t", "v" -> reading = false
                        "row" -> if (previous > 0) result.appendLine()
                        "c" -> {
                            if (skip || hidden[column]) return
                            val cell = value.toString()
                            require(!formula || cell.isNotBlank()) { "公式缺少缓存值，请另存为 CSV" }
                            require(type != "e") { "表格含错误单元格，请检查原文件" }
                            if (cell.isEmpty()) return
                            if (result.length == startSize) result.appendLine("【$title】")
                            repeat((column - maxOf(1, previous)).coerceAtLeast(0)) { result.append('\t') }
                            previous = column
                            result.append(when (type) {
                                "s" -> shared[cell.toInt()]
                                "n", "" -> format(cell, styles.getOrNull(style), formats, base1904)
                                else -> cell
                            })
                            require(result.length <= BillDocument.MAX_TEXT) { "表格超过 5 万字，请拆分工作表" }
                        }
                    }
                }
            })
        }
        return result.toString().trim()
    }

    private fun format(cell: String, id: Int?, formats: Map<Int, String>, base1904: Boolean): String {
        if (id == null) return cell
        val pattern = formats[id].orEmpty().lowercase()
        val date = id in 14..17 || id == 22 || id in 27..36 || id in 50..58 ||
            pattern.contains("yy") || pattern.contains("dd")
        val time = id in 18..22 || id in 45..47 || pattern.contains("h:") || pattern.contains(":s")
        if (!date && !time) return cell
        val day = cell.toDouble()
        val whole = day.toLong()
        val start = if (base1904) LocalDate.of(1904, 1, 1)
            else LocalDate.of(1899, 12, if (whole < 60) 31 else 30)
        return listOfNotNull(
            if (date) start.plusDays(whole).toString() else null,
            if (time) LocalTime.ofSecondOfDay(Math.round((day - whole) * 86400) % 86400).toString() else null
        ).joinToString(" ")
    }
}

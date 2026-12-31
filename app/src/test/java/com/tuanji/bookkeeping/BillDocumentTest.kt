package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiChatHistoryFilter
import com.tuanji.bookkeeping.ai.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.AiTextMessagePayload
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.domain.BillDocument
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BillDocumentTest {
    private fun parse(name: String, data: ByteArray) = BillDocument.read(name, data.inputStream())

    @Test fun textEncodings() {
        val line = "日期,金额\n2026-06-13,194.59"
        for (ext in listOf("txt", "MD", "markdown", "csv", "tsv")) {
            for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16, Charset.forName("GB18030"))) {
                assertEquals(line, parse("账单.$ext", line.toByteArray(charset)).text)
            }
        }
        assertEquals(line, parse("表.csv", "\uFEFF$line".toByteArray()).text)
    }

    @Test fun invalidAttachmentsAreNotTruncatedOrSentAsRawBytes() {
        for ((name, text) in listOf(
            "a.xls" to "binary", "a.xlsx" to "not a zip", "a.csv" to "ab\u0000cd",
            "a.md" to "\n", "a.txt" to "a".repeat(50_001), "a.jpg" to "123"
        )) {
            assertTrue(name, runCatching { parse(name, text.toByteArray()) }.isFailure)
        }
        assertEquals(50_000, parse("a.txt", "a".repeat(50_000).toByteArray()).text.length)
        assertTrue(runCatching { BillDocument("a.pdf", "", List(7) { byteArrayOf(1) }) }.isFailure)
    }

    private fun workbook(rows: String, prolog: String = ""): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun part(path: String, xml: String) {
                zip.putNextEntry(ZipEntry("xl/$path"))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
            part("_rels/workbook.xml.rels", """<Relationships>
                <Relationship Id="a" Type="r/worksheet" Target="/xl/worksheets/sheet1.xml"/>
                <Relationship Id="b" Type="r/worksheet" Target="worksheets/sheet2.xml"/>
            </Relationships>""")
            part("workbook.xml", """<workbook xmlns:r="urn:rels"><sheets>
                <sheet name="流水" r:id="a"/><sheet name="隐藏" r:id="b" state="veryHidden"/>
            </sheets></workbook>""")
            part("sharedStrings.xml", "<sst><si><r><t>支</t></r><r><t>出</t></r></si></sst>")
            part("styles.xml", """<styleSheet><cellXfs><xf numFmtId="0"/><xf numFmtId="22"/></cellXfs></styleSheet>""")
            part("worksheets/sheet1.xml", """$prolog<worksheet><cols>
                <col min="3" max="3" hidden="1"/></cols><sheetData>$rows</sheetData></worksheet>""")
            part("worksheets/sheet2.xml", "<worksheet><sheetData><row><c><v>999</v></c></row></sheetData></worksheet>")
        }
        return output.toByteArray()
    }

    @Test fun excelReadsVisibleValuesDatesAndCachedFormulas() {
        val rows = """<row><c r="A1" t="s"><v>0</v></c><c r="B1" t="inlineStr"><is><t>咖啡</t></is></c>
            <c r="C1"><v>1234</v></c><c r="D1"><f>6+4</f><v>10</v></c></row>
            <row hidden="1"><c r="A2"><v>999</v></c></row><row><c r="A3" s="1"><v>25569.5</v></c></row>"""
        assertEquals("【流水】\n支出\t咖啡\t\t10\n1970-01-01 12:00", parse("a.XLSX", workbook(rows)).text)
    }

    @Test fun excelRefusesUnresolvedFormulaErrorsAndDoctype() {
        for (data in listOf(
            workbook("<row><c><f>1+1</f></c></row>"),
            workbook("""<row><c t="e"><v>#REF!</v></c></row>"""),
            workbook("<row><c><v>12</v></c></row>", "<!DOCTYPE worksheet>")
        )) assertTrue(runCatching { parse("a.xlsx", data) }.isFailure)
    }

    @Test fun fileAndAnswerStayOutOfFutureOnlineHistory() {
        val history = AiChatHistoryFilter.buildOnlineHistory(listOf(
            AiChatMessageEntity(role = ChatRole.USER, content = "午餐"),
            AiChatMessageEntity(role = ChatRole.USER, content = "附件 · 私人.csv",
                payloadJson = AiDraftPayloadCodec.encodeTextMeta(AiTextMessagePayload(document = true))),
            AiChatMessageEntity(role = ChatRole.ASSISTANT, content = "文件分析内容"),
            AiChatMessageEntity(role = ChatRole.USER, content = "晚餐")
        ))
        assertEquals(listOf("午餐", "晚餐"), history.map { it.text })
    }
}

package com.tuanji.bookkeeping.domain

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream

internal object StatementReader {
    fun read(resolver: ContentResolver, uri: Uri): BillDocument {
        require(uri.scheme == "content") { "请选择本机文件" }
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val size = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (size >= 0) require(cursor.getLong(size) <= BillDocument.MAX_BYTES) { "文件超过 12 MB，请拆分" }
                cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            }?.substringAfterLast('/')?.replace(Regex("""[\p{Cc}\p{Cf}]"""), "") ?: error("无法获取文件名")
        if (!name.endsWith(".pdf", ignoreCase = true)) {
            return resolver.openInputStream(uri)?.use { BillDocument.read(name, it) } ?: error("无法读取文件")
        }
        val fd = resolver.openFileDescriptor(uri, "r") ?: error("无法打开 PDF")
        fd.use {
            require(fd.statSize in 1..BillDocument.MAX_BYTES.toLong()) { "请先下载到本机，PDF 不能超过 12 MB" }
            PdfRenderer(fd).use { pdf ->
                val count = pdf.pageCount
                require(count in 1..60) { "PDF 需为 1 至 60 页，请拆分" }
                if (Build.VERSION.SDK_INT >= 35) {
                    val text = StringBuilder()
                    var complete = true
                    for (i in 0 until count) {
                        val pageText = pdf.openPage(i).use { page ->
                            page.textContents.joinToString("\n") { it.text }.trim()
                        }
                        if (pageText.isBlank()) {
                            complete = false
                            break
                        }
                        text.appendLine("第 ${i + 1} 页").appendLine(pageText)
                        require(text.length <= BillDocument.MAX_TEXT) { "PDF 超过 5 万字，请拆分" }
                    }
                    if (complete) return BillDocument(name, text.toString())
                }
                // 任一页缺少文字层时统一按页渲染，避免悄悄丢掉扫描页。
                require(count <= BillDocument.MAX_PAGES) { "图片版 PDF 最多 6 页，请拆分" }
                var bytes = 0
                val pages = List(count) { i ->
                    pdf.openPage(i).use { page ->
                        val scale = 1800.0 / maxOf(page.width, page.height)
                        val bitmap = createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val out = ByteArrayOutputStream()
                            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 87, out))
                            bytes += out.size()
                            require(bytes <= BillDocument.MAX_BYTES) { "扫描件过大，请拆分" }
                            out.toByteArray()
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
                return BillDocument(name, "", pages)
            }
        }
    }
}

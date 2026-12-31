package com.tuanji.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * UI 源码色值守卫（JVM，不依赖模拟器）：
 * 禁止 M3 默认紫与旧品牌珊瑚红/暖粉底出现在 UI / 触点源码与小组件 XML 中。
 * 扫描前剥离 Kotlin 注释、字符串/字符字面量及 package/import 行，避免误报说明文本。
 */
class UiSourceGuardTest {

    private data class MatchHit(
        val line: Int,
        val matched: String,
        val lineText: String
    )

    companion object {
        private val FORBIDDEN_HEX_CODES = listOf(
            "297463" to "旧主色",
            "FF7F6B" to "历史旧品牌珊瑚红",
            "FFFBF8" to "历史旧品牌暖粉底",
            "6750A4" to "M3 默认浅色主紫",
            "D0BCFF" to "M3 默认暗色主紫",
            "ECE6F0" to "M3 默认浅色 surfaceContainerHigh 紫灰",
            "F3EDF7" to "M3 默认浅色 surfaceContainer 紫灰",
            "FEF7FF" to "M3 默认浅色 surface 紫白",
            "2B2930" to "M3 默认暗色 surfaceContainerHigh 紫灰",
            "141218" to "M3 默认暗色 surface 紫黑"
        )

        internal fun findRepoRoot(): File {
            var dir: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
            while (dir != null) {
                if (File(dir, "settings.gradle.kts").isFile &&
                    File(dir, "app/build.gradle.kts").isFile
                ) {
                    return dir
                }
                dir = dir.parentFile
            }
            error("Unable to locate repository root from user.dir=${System.getProperty("user.dir")}")
        }

        /**
         * 剥离 Kotlin 注释（行注释与嵌套块注释）、字符串字面量（普通与三引号）、字符字面量，
         * 以及 package/import 行，同时保留换行符以维持精确行号。
         */
        internal fun stripKotlinCommentsStringsAndImports(source: String): String {
            val normalized = source.replace("\r\n", "\n").replace("\r", "\n")
            val out = StringBuilder(normalized.length)
            var i = 0
            val n = normalized.length
            while (i < n) {
                val c = normalized[i]
                if (c == '/' && i + 1 < n && normalized[i + 1] == '/') {
                    while (i < n && normalized[i] != '\n') {
                        out.append(' ')
                        i++
                    }
                    continue
                }
                if (c == '/' && i + 1 < n && normalized[i + 1] == '*') {
                    var depth = 1
                    out.append("  ")
                    i += 2
                    while (i < n && depth > 0) {
                        if (normalized[i] == '/' && i + 1 < n && normalized[i + 1] == '*') {
                            depth++
                            out.append("  ")
                            i += 2
                        } else if (normalized[i] == '*' && i + 1 < n && normalized[i + 1] == '/') {
                            depth--
                            out.append("  ")
                            i += 2
                        } else {
                            out.append(if (normalized[i] == '\n') '\n' else ' ')
                            i++
                        }
                    }
                    continue
                }
                if (c == '"' && i + 2 < n && normalized[i + 1] == '"' && normalized[i + 2] == '"') {
                    out.append("   ")
                    i += 3
                    while (i < n) {
                        if (normalized[i] == '"' && i + 2 < n && normalized[i + 1] == '"' && normalized[i + 2] == '"') {
                            out.append("   ")
                            i += 3
                            break
                        }
                        out.append(if (normalized[i] == '\n') '\n' else ' ')
                        i++
                    }
                    continue
                }
                if (c == '"') {
                    out.append(' ')
                    i++
                    while (i < n) {
                        if (normalized[i] == '\\' && i + 1 < n) {
                            out.append("  ")
                            i += 2
                            continue
                        }
                        if (normalized[i] == '"') {
                            out.append(' ')
                            i++
                            break
                        }
                        out.append(if (normalized[i] == '\n') '\n' else ' ')
                        i++
                    }
                    continue
                }
                if (c == '\'') {
                    out.append(' ')
                    i++
                    while (i < n) {
                        if (normalized[i] == '\\' && i + 1 < n) {
                            out.append("  ")
                            i += 2
                            continue
                        }
                        if (normalized[i] == '\'') {
                            out.append(' ')
                            i++
                            break
                        }
                        out.append(if (normalized[i] == '\n') '\n' else ' ')
                        i++
                    }
                    continue
                }
                out.append(c)
                i++
            }
            return out.toString()
                .split('\n')
                .joinToString("\n") { line ->
                    val trimmed = line.trimStart()
                    if (trimmed.startsWith("package ") || trimmed.startsWith("import ")) "" else line
                }
        }

        private fun stripXmlComments(source: String): String {
            val normalized = source.replace("\r\n", "\n").replace("\r", "\n")
            return Regex("""<!--[\s\S]*?-->""").replace(normalized) { m ->
                m.value.map { if (it == '\n') '\n' else ' ' }.joinToString("")
            }
        }
    }

    private fun uiAndTouchpointKotlinFiles(repoRoot: File): List<File> {
        val dirs = listOf(
            File(repoRoot, "app/src/main/java/com/tuanji/bookkeeping/ui"),
            File(repoRoot, "app/src/main/java/com/tuanji/bookkeeping/widget"),
            File(repoRoot, "app/src/main/java/com/tuanji/bookkeeping/accessibility")
        )
        val collected = mutableListOf<File>()
        val mainActivity = File(repoRoot, "app/src/main/java/com/tuanji/bookkeeping/MainActivity.kt")
        assertTrue("Missing MainActivity.kt", mainActivity.isFile)
        collected += mainActivity
        for (dir in dirs) {
            assertTrue("Missing expected source directory: ${dir.path}", dir.isDirectory)
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { collected += it }
        }
        return collected.sortedBy { relPath(repoRoot, it) }
    }

    private fun widgetXmlFiles(repoRoot: File): List<File> {
        val dirs = listOf(
            File(repoRoot, "app/src/main/res/drawable"),
            File(repoRoot, "app/src/main/res/layout")
        )
        return dirs.flatMap { dir ->
            dir.listFiles()?.filter { it.isFile && it.extension == "xml" && it.name.startsWith("widget") }.orEmpty()
        }.sortedBy { relPath(repoRoot, it) }
    }

    private fun relPath(repoRoot: File, file: File): String =
        file.canonicalFile.relativeTo(repoRoot.canonicalFile).path.replace('\\', '/')

    private fun findHits(rawSource: String, cleanedSource: String, regex: Regex): List<MatchHit> {
        val rawLines = rawSource.replace("\r\n", "\n").replace("\r", "\n").split('\n')
        val lineStarts = mutableListOf(0)
        cleanedSource.forEachIndexed { index, c -> if (c == '\n') lineStarts += index + 1 }
        return regex.findAll(cleanedSource).map { match ->
            val position = lineStarts.binarySearch(match.range.first)
            val line = if (position >= 0) position else -position - 2
            MatchHit(line + 1, match.value, rawLines[line].trim())
        }.toList()
    }

    @Test
    fun sourceStripper_ignoresCommentsAndStringLiteralsWhileCatchingRealViolations() {
        val sample = """
            package com.tuanji.bookkeeping.ui.screens
            import androidx.compose.ui.graphics.Color

            // 说明注释：不要写 0xFF6750A4
            /* 块注释 /* 嵌套块注释 0xFFFF7F6B */ 0xFFD0BCFF */
            fun demo() {
                val doc = "示例文案：0xFF6750A4 / #FF7F6B"
                val multi = ${"\"\"\""}
                    文档引用：0xFFFFFBF8
                ${"\"\"\""}
                val quoteChar = '"'
                val realColor = Color(0xFF6750A4)
            }
        """.trimIndent()
        val ktRegex = Regex(
            """(?:0x[0-9A-Fa-f]{2}|#)(?:${FORBIDDEN_HEX_CODES.joinToString("|") { it.first }})\b""",
            RegexOption.IGNORE_CASE
        )
        val cleaned = stripKotlinCommentsStringsAndImports(sample)
        val hits = findHits(sample, cleaned, ktRegex)
        assertEquals(1, hits.size)
        assertEquals("0xFF6750A4", hits.single().matched)
        assertTrue(cleaned.contains("val quoteChar"))
    }

    @Test
    fun uiAndTouchpointSources_containZeroLegacyOrDefaultPurpleColors() {
        val repoRoot = findRepoRoot()
        val violations = mutableListOf<String>()
        val ktRegex = Regex(
            """(?:0x[0-9A-Fa-f]{2}|#)(?:${FORBIDDEN_HEX_CODES.joinToString("|") { it.first }})\b""",
            RegexOption.IGNORE_CASE
        )
        for (file in uiAndTouchpointKotlinFiles(repoRoot)) {
            val rel = relPath(repoRoot, file)
            val raw = file.readText(Charsets.UTF_8)
            val cleaned = stripKotlinCommentsStringsAndImports(raw)
            findHits(raw, cleaned, ktRegex).forEach { hit ->
                val code = hit.matched.takeLast(6).uppercase()
                val label = FORBIDDEN_HEX_CODES.firstOrNull { it.first == code }?.second ?: code
                violations += "$rel:${hit.line} 命中禁用色 ${hit.matched}（$label） -> ${hit.lineText}"
            }
        }
        val xmlFiles = widgetXmlFiles(repoRoot)
        assertTrue("Expected widget XML resources to exist", xmlFiles.isNotEmpty())
        val xmlRegex = Regex(
            """#(?:[0-9A-Fa-f]{2})?(?:${FORBIDDEN_HEX_CODES.joinToString("|") { it.first }})\b""",
            RegexOption.IGNORE_CASE
        )
        for (file in xmlFiles) {
            val rel = relPath(repoRoot, file)
            val raw = file.readText(Charsets.UTF_8)
            val cleaned = stripXmlComments(raw)
            findHits(raw, cleaned, xmlRegex).forEach { hit ->
                val code = hit.matched.takeLast(6).uppercase()
                val label = FORBIDDEN_HEX_CODES.firstOrNull { it.first == code }?.second ?: code
                violations += "$rel:${hit.line} 命中禁用色 ${hit.matched}（$label） -> ${hit.lineText}"
            }
        }
        assertTrue(
            "UI/触点源码与小组件 XML 禁止出现 M3 默认紫或旧品牌色：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }
}

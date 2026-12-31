package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.TimePrecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * TSV 驱动的中文记账口语语料回归。
 *
 * 每一行都给出期望金额（分）、方向（或安全拒绝），并直接调用真实的
 * [BookkeepingTextParser.parse]。测试不做模糊匹配或金额近似，也不放宽容错：
 * 金额、逐笔方向、日期、时间精度和顶层字段必须全部符合，否则失败并打印样本明细。
 */
class BookkeepingExpressionCorpusTest {

    private enum class Outcome { BOOK, REJECT }

    private data class CorpusCase(
        val id: String,
        val group: String,
        val text: String,
        val outcome: Outcome,
        val intent: ParseIntent,
        val amountsCents: List<Long>,
        val directions: List<String>,
        val dates: List<String>,
        val precisions: List<TimePrecision>,
        val note: String
    )

    private class GroupStats(val group: String) {
        var bookTotal: Int = 0
        var amountHits: Int = 0
        var fullHits: Int = 0
        var safeTotal: Int = 0
        var safeHits: Int = 0
        var missed: Int = 0
        var misrecorded: Int = 0
        var amountMismatches: Int = 0

        fun add(other: GroupStats) {
            bookTotal += other.bookTotal
            amountHits += other.amountHits
            fullHits += other.fullHits
            safeTotal += other.safeTotal
            safeHits += other.safeHits
            missed += other.missed
            misrecorded += other.misrecorded
            amountMismatches += other.amountMismatches
        }
    }

    private val corpus: List<CorpusCase> by lazy { loadCorpus() }

    @Test
    fun corpusMeetsSizeDistributionAndUniquenessGuards() {
        val cases = corpus
        assertTrue("语料至少 $MIN_CORPUS_SIZE 条，实际 ${cases.size} 条", cases.size >= MIN_CORPUS_SIZE)

        val counts = cases.groupingBy { it.group }.eachCount()
        assertEquals(
            "语料必须恰好覆盖约定分组 ${REQUIRED_GROUPS.toSet()}，实际 ${counts.keys}",
            REQUIRED_GROUPS.toSet(),
            counts.keys
        )
        for (group in REQUIRED_GROUPS) {
            val count = counts[group] ?: 0
            assertTrue("分组 $group 至少 $MIN_PER_GROUP 条，实际 $count 条", count >= MIN_PER_GROUP)
        }

        val bookCount = cases.count { it.outcome == Outcome.BOOK }
        val rejectCount = cases.count { it.outcome == Outcome.REJECT }
        assertTrue("可入账样本至少 $MIN_BOOK_SAMPLES 条，实际 $bookCount 条", bookCount >= MIN_BOOK_SAMPLES)
        assertTrue("安全拒绝样本至少 $MIN_SAFE_REJECT_SAMPLES 条，实际 $rejectCount 条", rejectCount >= MIN_SAFE_REJECT_SAMPLES)

        val quantity = cases.filter { it.group == "quantity" }
        assertTrue(quantity.count { "每" in it.text || "单价" in it.text } >= 15)
        for (word in listOf("每盒", "每瓶", "单价", "合计")) {
            assertTrue("缺少数量表达 $word", quantity.any { word in it.text })
        }
        for (word in listOf("满", "折", "抵扣")) {
            assertTrue("缺少优惠表达 $word", cases.any { it.group == "discount" && word in it.text })
        }
        assertTrue(cases.count { Regex("""\d,\d{3}""").containsMatchIn(it.text) } >= 3)
        val times = cases.filter { it.group == "time" }
        assertTrue(times.count { TimePrecision.MINUTE in it.precisions } >= 21)
        assertTrue(times.any { "点半" in it.text && TimePrecision.MINUTE in it.precisions })
        assertTrue(times.any { TimePrecision.SECOND in it.precisions })

        val rejectIntents = cases.asSequence()
            .filter { it.outcome == Outcome.REJECT }
            .map { it.intent }
            .toSet()
        assertEquals("安全拒绝必须覆盖查询、修正、退款、未知和待核对金额", SAFE_REJECT_INTENTS, rejectIntents)

        val duplicateIds = cases.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys
        assertTrue("样本 id 重复：$duplicateIds", duplicateIds.isEmpty())
        val duplicateTexts = cases.groupingBy { it.text }.eachCount().filterValues { it > 1 }.keys
        assertTrue("样本原文重复，禁止只换金额或商户凑数：$duplicateTexts", duplicateTexts.isEmpty())

        println("语料规模：总计 ${cases.size} 条，可入账 $bookCount 条，安全拒绝 $rejectCount 条")
        for (group in REQUIRED_GROUPS) {
            println("  $group: ${counts[group]}")
        }
    }

    @Test
    fun everyCorpusExpressionMatchesRealParserAndReportsFailures() {
        val cases = corpus
        val statsByGroup = linkedMapOf<String, GroupStats>()
        for (group in REQUIRED_GROUPS) {
            statsByGroup[group] = GroupStats(group)
        }
        val failures = mutableListOf<String>()

        for (case in cases) {
            val output = BookkeepingTextParser.parse(
                ParseInput(
                    text = case.text,
                    referenceDate = REFERENCE_DATE,
                    referenceTimeMillis = REFERENCE_MILLIS,
                    zoneId = ZONE_ID
                )
            )
            val stats = statsByGroup.getValue(case.group)
            val issues = mutableListOf<String>()

            if (case.outcome == Outcome.BOOK) {
                stats.bookTotal++
                val expectedAmounts = case.amountsCents
                val expectedTotal = expectedAmounts.sum()
                val actualAmounts = output.segments.map { it.amountCents }
                val actualTotal = actualAmounts.filterNotNull().sum()
                val amountMatch = output.intent == ParseIntent.CREATE &&
                    actualAmounts.size == expectedAmounts.size &&
                    actualAmounts.indices.all { actualAmounts[it] == expectedAmounts[it] }

                if (amountMatch) {
                    stats.amountHits++
                } else {
                    stats.amountMismatches++
                    issues += "金额序列不匹配：期望 $expectedAmounts，实际 $actualAmounts"
                }
                if (actualTotal < expectedTotal) stats.missed++
                if (actualTotal > expectedTotal) stats.misrecorded++

                if (output.intent != ParseIntent.CREATE) {
                    issues += "意图期望 CREATE，实际 ${output.intent}"
                }
                if (output.segments.size != expectedAmounts.size) {
                    issues += "分录数期望 ${expectedAmounts.size}，实际 ${output.segments.size}"
                }

                val commonSize = minOf(output.segments.size, expectedAmounts.size)
                for (index in 0 until commonSize) {
                    val segment = output.segments[index]
                    val expectedAmount = expectedAmounts[index]
                    if (segment.amountCents != expectedAmount) {
                        issues += "第 ${index + 1} 笔金额期望 $expectedAmount，实际 ${segment.amountCents}"
                    }
                    val expectedDirection = case.directions[index]
                    if (!directionMatches(expectedDirection, segment)) {
                        issues += "第 ${index + 1} 笔方向期望 $expectedDirection，实际 " +
                            "${segment.direction?.name ?: "null"}/rootType=${segment.rootType}"
                    }
                    val expectedDate = case.dates[index]
                    val dateOk = if (expectedDate == INVALID_DATE_TOKEN) {
                        segment.occurredAt == null
                    } else {
                        segment.occurredAt == LocalDate.parse(expectedDate)
                    }
                    if (!dateOk) {
                        issues += "第 ${index + 1} 笔日期期望 $expectedDate，实际 ${segment.occurredAt ?: "null"}"
                    }
                    val expectedPrecision = case.precisions[index]
                    if (segment.precision != expectedPrecision) {
                        issues += "第 ${index + 1} 笔时间精度期望 $expectedPrecision，实际 ${segment.precision}"
                    }
                }
                for (index in expectedAmounts.size until output.segments.size) {
                    val extra = output.segments[index]
                    issues += "多出第 ${index + 1} 笔：amount=${extra.amountCents}，text=${extra.text}"
                }

                if (output.intent == ParseIntent.CREATE) {
                    val firstExpectedDirection = case.directions.first()
                    val expectedTopDirection: Direction? = when (firstExpectedDirection) {
                        "INCOME" -> Direction.INCOME
                        "EXPENSE" -> Direction.EXPENSE
                        else -> null
                    }
                    if (output.direction.value != expectedTopDirection) {
                        issues += "顶层方向期望 $expectedTopDirection，实际 ${output.direction.value}"
                    }
                    if (output.rootType != firstExpectedDirection) {
                        issues += "顶层 rootType 期望 $firstExpectedDirection，实际 ${output.rootType}"
                    }
                }

                if (issues.isEmpty()) {
                    stats.fullHits++
                }
            } else {
                stats.safeTotal++
                val rejectOk: Boolean
                if (case.intent == ParseIntent.CREATE) {
                    // 解析器识别为记账但金额冲突/缺失/精度无效：必须不产出可入账金额，只留待核对。
                    rejectOk = output.intent == ParseIntent.CREATE &&
                        output.segments.isNotEmpty() &&
                        output.segments.all { it.amountCents == null } &&
                        output.toDraftEvidence().value == null &&
                        output.warnings.isNotEmpty()
                    if (!rejectOk) {
                        issues += "期望 CREATE 待核对且所有分录金额为空；实际 intent=${output.intent}，" +
                            "amounts=${output.segments.map { it.amountCents }}，警告数=${output.warnings.size}"
                    }
                } else {
                    rejectOk = output.intent == case.intent &&
                        output.segments.isEmpty() &&
                        output.amounts.isEmpty() &&
                        output.direction.value == null &&
                        output.rootType == null &&
                        output.warnings.isNotEmpty()
                    if (!rejectOk) {
                        issues += "期望安全拒绝为 ${case.intent}；实际 intent=${output.intent}，" +
                            "segments=${output.segments.size}，amounts=${output.amounts.size}，" +
                            "direction=${output.direction.value}，rootType=${output.rootType}，" +
                            "警告数=${output.warnings.size}"
                    }
                }
                if (rejectOk) {
                    stats.safeHits++
                }
                val producedBookableAmount = output.segments.any { it.amountCents != null } ||
                    output.toDraftEvidence().value != null
                if (producedBookableAmount) {
                    stats.misrecorded++
                }
            }

            if (issues.isNotEmpty()) {
                failures += formatFailure(case, output, issues)
            }
        }

        val total = GroupStats("TOTAL")
        for (stats in statsByGroup.values) {
            total.add(stats)
        }
        val report = buildReport(statsByGroup, total)
        println(report)
        if (failures.isNotEmpty()) {
            println("失败样本明细（${failures.size} 条）：")
            for (failure in failures) {
                println("  - $failure")
            }
        }

        assertEquals(
            "语料与真实 BookkeepingTextParser 不一致（${failures.size}/${cases.size} 条），详见测试输出/下列明细：\n" +
                failures.joinToString("\n"),
            emptyList<String>(),
            failures
        )
    }

    private fun loadCorpus(): List<CorpusCase> {
        val stream = BookkeepingExpressionCorpusTest::class.java.classLoader
            .getResourceAsStream(RESOURCE_NAME)
            ?: throw AssertionError("测试资源不存在：$RESOURCE_NAME（应位于 src/test/resources 根目录）")
        val rawLines = stream.bufferedReader(Charsets.UTF_8).use { it.readLines() }

        val cases = mutableListOf<CorpusCase>()
        var headerSeen = false
        rawLines.forEachIndexed { index, line ->
            val lineNo = index + 1
            if (line.isBlank()) return@forEachIndexed
            val cols = line.split('\t')
            if (!headerSeen) {
                if (cols != HEADER) {
                    fail(lineNo, "表头应为 ${HEADER.joinToString("|")}，实际 ${cols.joinToString("|")}")
                }
                headerSeen = true
                return@forEachIndexed
            }
            if (cols.size != HEADER.size) {
                fail(lineNo, "应有 ${HEADER.size} 列，实际 ${cols.size} 列")
            }
            cases += parseCase(lineNo, cols)
        }
        if (!headerSeen) {
            throw AssertionError("$RESOURCE_NAME 缺少表头")
        }
        return cases
    }

    private fun parseCase(lineNo: Int, cols: List<String>): CorpusCase {
        val id = cols[0]
        val group = cols[1]
        val text = cols[2]
        val rawOutcome = cols[3]
        val rawIntent = cols[4]
        val rawAmounts = cols[5]
        val rawDirections = cols[6]
        val rawDates = cols[7]
        val rawPrecisions = cols[8]
        val note = cols[9]

        if (!ID_PATTERN.matches(id)) fail(lineNo, "id 格式应为字母加两位数字：$id")
        if (group !in REQUIRED_GROUPS) fail(lineNo, "未知分组 $group")
        if (text.isBlank()) fail(lineNo, "text 不能为空")
        if (note.isBlank()) fail(lineNo, "note 不能为空")

        val outcome = Outcome.values().firstOrNull { it.name == rawOutcome }
            ?: fail(lineNo, "outcome 只能是 BOOK/REJECT，实际 $rawOutcome")
        val intent = ParseIntent.values().firstOrNull { it.name == rawIntent }
            ?: fail(lineNo, "intent 非法：$rawIntent")

        val amounts = splitMulti(rawAmounts).map { token ->
            token.toLongOrNull() ?: fail(lineNo, "金额（分）不是 Long：$token")
        }
        val directions = splitMulti(rawDirections)
        val dates = splitMulti(rawDates)
        val precisions = splitMulti(rawPrecisions).map { token ->
            TimePrecision.values().firstOrNull { it.name == token }
                ?: fail(lineNo, "precision 非法：$token")
        }

        if (outcome == Outcome.BOOK) {
            if (intent != ParseIntent.CREATE) fail(lineNo, "BOOK 样本的 intent 必须是 CREATE")
            if (amounts.isEmpty()) fail(lineNo, "BOOK 样本至少有一个期望金额")
            if (amounts.size != directions.size || amounts.size != dates.size || amounts.size != precisions.size) {
                fail(
                    lineNo,
                    "BOOK 样本的金额/方向/日期/精度必须逐笔等长：" +
                        "${amounts.size}/${directions.size}/${dates.size}/${precisions.size}"
                )
            }
            if (amounts.any { it <= 0L }) fail(lineNo, "BOOK 样本金额必须为正整数分：$amounts")
            if (directions.any { it !in VALID_DIRECTIONS }) {
                fail(lineNo, "方向只能是 $VALID_DIRECTIONS，实际 $directions")
            }
            for (date in dates) {
                if (date != INVALID_DATE_TOKEN && runCatching { LocalDate.parse(date) }.isFailure) {
                    fail(lineNo, "日期应为 yyyy-MM-dd 或 $INVALID_DATE_TOKEN，实际 $date")
                }
            }
        } else {
            if (rawAmounts != NONE || rawDirections != NONE || rawDates != NONE || rawPrecisions != NONE) {
                fail(lineNo, "REJECT 样本的金额/方向/日期/精度必须全部为 $NONE")
            }
        }

        return CorpusCase(
            id = id,
            group = group,
            text = text,
            outcome = outcome,
            intent = intent,
            amountsCents = amounts,
            directions = directions,
            dates = dates,
            precisions = precisions,
            note = note
        )
    }

    private fun splitMulti(raw: String): List<String> =
        if (raw == NONE) emptyList() else raw.split('|')

    private fun directionMatches(expected: String, segment: ParsedSegment): Boolean =
        if (expected == "EXCLUDED") {
            segment.direction == null && segment.rootType == "EXCLUDED"
        } else {
            segment.direction?.name == expected && segment.rootType == expected
        }

    private fun buildReport(statsByGroup: Map<String, GroupStats>, total: GroupStats): String = buildString {
        appendLine("=== 中文记账口语语料库报告（固定参考时间：2026-12-19 15:30:00 Asia/Shanghai）===")
        appendLine("口径：金额命中=可入账样本逐笔金额序列与总额完全一致；金额准确率=金额命中/可入账样本；")
        appendLine("      全字段通过=金额、逐笔方向、日期、时间精度、顶层方向/rootType 全部一致；")
        appendLine("      漏记=可入账样本解析出的金额合计小于期望；")
        appendLine("      误记=可入账样本解析出的金额合计大于期望，或安全拒绝样本仍产出可入账金额。")
        for (stats in statsByGroup.values) {
            appendLine(formatStats(stats))
        }
        appendLine(formatStats(total))
        val allSamples = total.bookTotal + total.safeTotal
        val allPass = total.fullHits + total.safeHits
        appendLine("总样本通过率（全字段+安全拒绝）：$allPass/$allSamples = ${percentText(allPass, allSamples)}")
        appendLine("总金额准确率（逐笔金额序列）：${total.amountHits}/${total.bookTotal} = ${percentText(total.amountHits, total.bookTotal)}")
        appendLine("总安全拒绝通过率：${total.safeHits}/${total.safeTotal} = ${percentText(total.safeHits, total.safeTotal)}")
        appendLine(
            "合计：漏记=${total.missed}，误记=${total.misrecorded}，金额不一致=${total.amountMismatches}，" +
                "安全拒绝失败=${total.safeTotal - total.safeHits}"
        )
    }

    private fun formatStats(stats: GroupStats): String =
        "${stats.group} | 可入账=${stats.bookTotal} 金额命中=${stats.amountHits} " +
            "金额准确率=${percentText(stats.amountHits, stats.bookTotal)} " +
            "全字段通过=${stats.fullHits}/${stats.bookTotal} | " +
            "安全拒绝=${stats.safeHits}/${stats.safeTotal} " +
            "拒绝通过率=${percentText(stats.safeHits, stats.safeTotal)} | " +
            "漏记=${stats.missed} 误记=${stats.misrecorded} 金额不一致=${stats.amountMismatches}"

    private fun percentText(hits: Int, total: Int): String =
        if (total == 0) "n/a" else String.format(Locale.ROOT, "%.2f%%", hits * 100.0 / total)

    private fun formatFailure(case: CorpusCase, output: ParseOutput, issues: List<String>): String {
        val expectedDescription = if (case.outcome == Outcome.BOOK) {
            "BOOK amounts=${case.amountsCents} directions=${case.directions} dates=${case.dates} " +
                "precisions=${case.precisions.map { it.name }}"
        } else {
            "REJECT intent=${case.intent}"
        }
        val actualSegments = output.segments.joinToString(prefix = "[", postfix = "]") { segment ->
            "{text=${segment.text}; amount=${segment.amountCents}; " +
                "direction=${segment.direction?.name ?: "null"}; rootType=${segment.rootType}; " +
                "date=${segment.occurredAt ?: "null"}; precision=${segment.precision}}"
        }
        val warningText = output.warnings.joinToString(" || ")
        return "[${case.id}/${case.group}] \"${case.text}\" | 期望：$expectedDescription | " +
            "实际：intent=${output.intent} segments=$actualSegments direction=${output.direction.value} " +
            "rootType=${output.rootType} warnings=[$warningText] | 问题：${issues.joinToString("；")}"
    }

    private fun fail(lineNo: Int, message: String): Nothing {
        throw IllegalArgumentException("$RESOURCE_NAME 第 $lineNo 行：$message")
    }

    private companion object {
        const val RESOURCE_NAME = "bookkeeping-expressions.tsv"
        const val NONE = "-"
        const val INVALID_DATE_TOKEN = "INVALID"
        const val MIN_CORPUS_SIZE = 150
        const val MIN_PER_GROUP = 20
        const val MIN_BOOK_SAMPLES = 120
        const val MIN_SAFE_REJECT_SAMPLES = 30
        const val ZONE_ID = "Asia/Shanghai"

        val ID_PATTERN = Regex("[A-Z][0-9]{2}")
        val HEADER = listOf(
            "id", "group", "text", "outcome", "intent",
            "amounts_cents", "directions", "dates", "precisions", "note"
        )
        val REQUIRED_GROUPS = listOf(
            "daily", "income", "time", "quantity", "discount", "multi",
            "colloquial_decimal", "counterexample"
        )
        val VALID_DIRECTIONS = setOf("EXPENSE", "INCOME", "EXCLUDED")
        val SAFE_REJECT_INTENTS = setOf(
            ParseIntent.QUERY, ParseIntent.UPDATE, ParseIntent.REFUND, ParseIntent.UNKNOWN, ParseIntent.CREATE
        )

        val REFERENCE_DATE: LocalDate = LocalDate.of(2026, 12, 19)
        val REFERENCE_MILLIS: Long = LocalDateTime.of(2026, 12, 19, 15, 30, 0)
            .atZone(ZoneId.of(ZONE_ID))
            .toInstant()
            .toEpochMilli()
    }
}

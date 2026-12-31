package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.core.model.PendingCategoryIds
import com.tuanji.bookkeeping.data.model.RootType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * 真实账单派生夹具的契约测试：
 * - 原始 XLSX 不入库；派生统计/最小行样本/口语用例可重复且内部自洽；
 * - 派生字段与当前 Room v8 schema、core/model 金额与根类型、engine/bookkeeping 目录契约对齐。
 */
class RealBillFixtureTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun datasetStatsMatchRealWorkbookShapeAndInternalTotals() {
        val stats = RealBillFixtures.datasetStats
        assertEquals(1, stats.fixtureVersion)
        assertEquals(14563, stats.rowCount)
        assertEquals("synthetic_bill_corpus.xlsx", stats.sourceFile)
        assertEquals(64, stats.sourceSha256.length)
        assertEquals(
            listOf("ID", "交易时间", "方向", "金额", "交易对方", "支付方式/账户", "一级分类", "二级分类", "关联人", "关联人_层级", "账本", "备注"),
            stats.columns.map { it.name }
        )
        assertEquals(12, stats.columns.size)
        val byName = stats.columns.associateBy { it.name }
        assertEquals(13236, byName.getValue("交易对方").filled)
        assertEquals(14563, byName.getValue("支付方式/账户").filled)
        assertEquals(14563, byName.getValue("一级分类").filled)
        assertEquals(14563, byName.getValue("二级分类").filled)
        assertEquals(1006, byName.getValue("关联人").filled)
        assertEquals(14563, byName.getValue("账本").filled)
        assertEquals(14550, byName.getValue("备注").filled)

        assertEquals("2018-07-22 08:41:10", stats.date.min)
        assertEquals("2026-12-24 17:34:00", stats.date.max)
        assertEquals(14563, stats.date.formats["yyyy-MM-dd HH:mm:ss"])
        assertEquals(14563, stats.date.yearCounts.values.sum())

        assertEquals(11755, stats.directions.getValue("支出").count)
        assertEquals(49668805L, stats.directions.getValue("支出").amountCents)
        assertEquals(2806, stats.directions.getValue("收入").count)
        assertEquals(48435316L, stats.directions.getValue("收入").amountCents)
        assertEquals(2, stats.directions.getValue("不计收支").count)
        assertEquals(81900L, stats.directions.getValue("不计收支").amountCents)
        assertEquals(98186021L, stats.directions.values.sumOf { it.amountCents })
        assertEquals(14563, stats.directions.values.sumOf { it.count })

        assertEquals(1L, stats.amount.minCents)
        assertEquals(1300000L, stats.amount.maxCents)
        assertEquals(98186021L, stats.amount.totalCents)
        assertEquals(0, stats.amount.zeroCount)
        assertEquals(0, stats.amount.negativeCount)
        assertEquals(5847, stats.amount.integerCount)
        assertEquals(0, stats.amount.moreThanTwoDecimalsCount)
        assertEquals(14563, stats.amount.buckets.values.sum())

        val directionKey = mapOf("支出" to "EXPENSE", "收入" to "INCOME", "不计收支" to "EXCLUDED")
        assertEquals(14563L, stats.yearly.values.sumOf { it.getValue("count") })
        assertEquals(14563L, stats.monthly.values.sumOf { it.getValue("count") })
        for ((label, key) in directionKey) {
            val expected = stats.directions.getValue(label).amountCents
            assertEquals(expected, stats.yearly.values.sumOf { it[key] ?: 0L })
            assertEquals(expected, stats.monthly.values.sumOf { it[key] ?: 0L })
        }
        assertTrue(stats.monthly.keys.all { Regex("""\d{4}-\d{2}""").matches(it) })
        assertEquals("2026-12", stats.monthly.keys.maxOrNull())
        assertEquals(81900L, stats.monthly.getValue("2026-12").getValue("EXCLUDED"))
        assertEquals(292812L, stats.monthly.getValue("2026-12").getValue("EXPENSE"))
        assertEquals(116100L, stats.monthly.getValue("2026-12").getValue("INCOME"))
        assertEquals(1258190L, stats.monthly.getValue("2026-11").getValue("EXPENSE"))
        assertEquals(111927L, stats.monthly.getValue("2026-11").getValue("INCOME"))

        for ((label, key) in directionKey) {
            val entries = stats.l1ByDirection.getValue(key)
            assertEquals(stats.directions.getValue(label).count, entries.sumOf { it.count })
            assertEquals(stats.directions.getValue(label).amountCents, entries.sumOf { it.amountCents })
        }
        assertEquals(22, stats.l1ByDirection.values.flatten().map { it.name }.distinct().size)
    }

    @Test
    fun derivedSampleRowsAreMinimalDeterministicAndConsistentWithTruth() {
        val fixture = RealBillFixtures.sampleRows
        assertEquals(1, fixture.fixtureVersion)
        assertEquals(20261220L, fixture.seed)
        assertEquals(240, fixture.count)
        assertEquals(240, fixture.rows.size)
        val rows = fixture.rows
        assertEquals("rb-0001", rows.first().sampleId)
        assertEquals("rb-0240", rows.last().sampleId)
        assertEquals(240, rows.map { it.sampleId }.distinct().size)

        // 原始 XLSX 不入库，派生 JSON 行只保留最小字段（无备注/关联人/账本/原始 ID）。
        val rawText = RealBillFixtures.resourceText("real-bill/sample_rows.json")
        val rawRoot = json.parseToJsonElement(rawText).jsonObject
        val firstRow = rawRoot["rows"]!!.jsonArray.first().jsonObject
        assertEquals(
            setOf("sampleId", "date", "direction", "amountCents", "merchant", "account", "channel", "categoryL1", "categoryL2"),
            firstRow.keys
        )
        assertFalse(rawText.contains("\"note\""))
        assertFalse(rawText.contains("\"person\""))
        assertFalse(rawText.contains("\"ledger\""))
        assertFalse(rawText.contains(".xlsx"))
        val fixtureDir = listOf(File("src/test/resources/real-bill"), File("app/src/test/resources/real-bill"))
            .first { it.isDirectory }
        assertTrue(fixtureDir.listFiles().orEmpty().none { it.extension.equals("xlsx", ignoreCase = true) })

        val stats = fixture.stats
        assertEquals(240, stats.count)
        val directionCounts = rows.groupingBy { it.direction }.eachCount()
        assertEquals(stats.directionCounts.filterValues { it > 0 }, directionCounts)
        val directionAmounts = rows.groupBy { it.direction }.mapValues { (_, list) -> list.sumOf { it.amountCents } }
        assertEquals(stats.directionAmountsCents.filterValues { it > 0 }, directionAmounts)
        assertEquals(164, stats.directionCounts["EXPENSE"])
        assertEquals(74, stats.directionCounts["INCOME"])
        assertEquals(2, stats.directionCounts["EXCLUDED"])

        val computedMonthly = mutableMapOf<String, MutableMap<String, Long>>()
        for (row in rows) {
            val month = row.date.substring(0, 7)
            LocalDate.parse(row.date)
            assertTrue(row.amountCents > 0L)
            assertTrue(row.direction in setOf("EXPENSE", "INCOME", "EXCLUDED"))
            val bucket = computedMonthly.getOrPut(month) {
                mutableMapOf("count" to 0L, "EXPENSE" to 0L, "INCOME" to 0L, "EXCLUDED" to 0L)
            }
            bucket["count"] = bucket.getValue("count") + 1L
            bucket[row.direction] = bucket.getValue(row.direction) + row.amountCents
        }
        assertEquals(stats.monthly, computedMonthly)
        assertEquals(rows.groupingBy { it.channel }.eachCount(), stats.channelCounts)
        val computedL1 = rows.groupingBy { "${it.direction}:${it.categoryL1}" }.eachCount()
        assertEquals(stats.l1Counts, computedL1)
        assertEquals(rows.map { it.merchant }.filter { it.isNotBlank() }.distinct().size, stats.merchantDistinct)
        assertEquals(rows.minOf { it.date }, stats.dateMin)
        assertEquals(rows.maxOf { it.date }, stats.dateMax)
        assertEquals(64, stats.rowsSha256.length)

        // 派生行都落在真实数据集日期范围内，并与口语用例来源一一对应。
        assertTrue(rows.all { it.date >= "2018-07-22" && it.date <= "2026-12-24" })
        val sampleIds = rows.map { it.sampleId }.toSet()
        val cases = RealBillFixtures.naturalCases
        assertTrue(cases.bookkeepingCases.all { it.source.sampleId in sampleIds })
        assertTrue(rows.count { it.merchant.contains("高德打车") && it.date.startsWith("2026") } >= 2)
        assertTrue(rows.any { it.date.startsWith("2026-12") && it.categoryL1 == "餐饮食品" })
    }

    @Test
    fun fixturesAlignWithRoomV8CoreModelAndEngineContracts() {
        val schemaFile = listOf(
            File("schemas/com.tuanji.bookkeeping.data.local.TuanJiDatabase/8.json"),
            File("app/schemas/com.tuanji.bookkeeping.data.local.TuanJiDatabase/8.json")
        ).firstOrNull { it.isFile } ?: error("找不到 Room v8 schema")
        val db = json.parseToJsonElement(schemaFile.readText()).jsonObject.getValue("database").jsonObject
        assertEquals(8, db.getValue("version").jsonPrimitive.int)
        val entities = db.getValue("entities").jsonArray.map { it.jsonObject }
        val tableNames = entities.map { it.getValue("tableName").jsonPrimitive.content }.toSet()
        assertTrue(
            tableNames.containsAll(
                listOf(
                    "transactions", "categories", "ledgers", "platforms", "payment_accounts",
                    "harness_operations", "harness_query_snapshots"
                )
            )
        )
        val txTable = entities.single { it.getValue("tableName").jsonPrimitive.content == "transactions" }
        val txColumns = txTable.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content }.toSet()
        assertTrue(
            txColumns.containsAll(
                listOf(
                    "id", "rootType", "amountCents", "categoryId", "occurredAtMillis", "merchant",
                    "platformId", "paymentAccountId", "note", "deletedAtMillis", "offsetTargetId",
                    "offsetKind", "dedupFingerprint", "stableId", "sourceDraftId", "paymentTimeMillis",
                    "paymentMinuteOnly", "transferAccountId", "eventId"
                )
            )
        )
        val uniqueIndexes = txTable.getValue("indices").jsonArray.map { it.jsonObject }.filter {
            it["unique"]?.jsonPrimitive?.content == "true"
        }.flatMap { it.getValue("columnNames").jsonArray.map { c -> c.jsonPrimitive.content } }
        assertTrue(uniqueIndexes.contains("sourceDraftId"))
        val harnessTable = entities.single { it.getValue("tableName").jsonPrimitive.content == "harness_operations" }
        val harnessColumns = harnessTable.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content }.toSet()
        assertTrue(harnessColumns.containsAll(listOf("operationId", "sessionId", "grantId", "tool", "status", "undoToken", "resultJson", "undoPayloadJson")))

        // core/model 金额与根类型契约：分单位往返不漂移，待分类 ID 按方向隔离。
        val sampleEntities = RealBillFixtures.rowsToEntities()
        assertEquals(240, sampleEntities.size)
        val mappedCount = sampleEntities.count { !PendingCategoryIds.isPending(it.categoryId) }
        assertTrue("至少应有多数真实样本可映射到当前分类目录，实际 $mappedCount", mappedCount >= 160)
        for ((row, entity) in RealBillFixtures.sampleRows.rows.zip(sampleEntities)) {
            val yuan = String.format(java.util.Locale.ROOT, "%.2f", row.amountCents / 100.0)
            val parsed = MoneyParser.parseToCents(yuan)
            assertTrue(parsed is MoneyParseResult.Ok)
            assertEquals(row.amountCents, (parsed as MoneyParseResult.Ok).cents)
            assertEquals(RootType.valueOf(row.direction), entity.rootType)
            assertEquals("real-${row.sampleId}", entity.stableId)
            if (PendingCategoryIds.isPending(entity.categoryId)) {
                assertEquals(PendingCategoryIds.idFor(entity.rootType.toDraftRootType()), entity.categoryId)
            }
        }

        // 真实口语用例真值必须落在当前内置目录和模型根类型内。
        for (case in RealBillFixtures.naturalCases.bookkeepingCases) {
            val root = RootType.valueOf(case.expected.rootType)
            assertTrue(case.id, RealBillCatalog.categories.any { it.name == case.expected.categoryName && it.rootType == root })
            LocalDate.parse(case.expected.occurredDate)
            assertTrue(case.expected.amountCents > 0L)
        }
        assertTrue(RealBillFixtures.naturalCases.bookkeepingCases.size >= 30)
        assertEquals(6, RealBillFixtures.naturalCases.rejectionCases.size)
    }

    private fun RootType.toDraftRootType(): com.tuanji.bookkeeping.core.model.DraftRootType = when (this) {
        RootType.EXPENSE -> com.tuanji.bookkeeping.core.model.DraftRootType.EXPENSE
        RootType.INCOME -> com.tuanji.bookkeeping.core.model.DraftRootType.INCOME
        RootType.EXCLUDED -> com.tuanji.bookkeeping.core.model.DraftRootType.EXCLUDED
    }
}

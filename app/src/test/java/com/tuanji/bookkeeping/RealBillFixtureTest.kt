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

/** Recompute the synthetic corpus contract independently of the generator and query code. */
class RealBillFixtureTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun digest(text: String) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(text.replace("\r\n", "\n").toByteArray()).joinToString("") { "%02x".format(it) }

    @Test
    fun datasetStatsMatchSyntheticRowsAndInternalTotals() {
        val stats = RealBillFixtures.datasetStats
        val rows = RealBillFixtures.sampleRows.rows
        assertEquals(2, stats.fixtureVersion)
        assertEquals(240, stats.rowCount)
        assertEquals("synthetic:sample_rows.json", stats.sourceFile)
        assertEquals(digest(RealBillFixtures.resourceText("real-bill/sample_rows.json")), stats.sourceSha256)
        val raw = json.parseToJsonElement(RealBillFixtures.resourceText("real-bill/sample_rows.json"))
            .jsonObject.getValue("rows").jsonArray
        assertEquals(raw.first().jsonObject.keys, stats.columns.map { it.name }.toSet())
        assertEquals(9, stats.columns.size)
        for (column in stats.columns) {
            val values = raw.map { it.jsonObject.getValue(column.name).jsonPrimitive.content }.filter { it.isNotEmpty() }
            assertEquals(values.size, column.filled)
            assertEquals(values.distinct().size, column.distinct)
            assertEquals(values.size, column.types.values.sum())
        }
        assertEquals("2023-06-01", stats.date.min)
        assertEquals("2025-03-18", stats.date.max)
        assertEquals(240, stats.date.formats["yyyy-MM-dd"])
        assertEquals(rows.groupingBy { it.date.take(4) }.eachCount(), stats.date.yearCounts)
        assertEquals(DirectionStat(174, 14399332L), stats.directions.getValue("支出"))
        assertEquals(DirectionStat(24, 2717115L), stats.directions.getValue("收入"))
        assertEquals(DirectionStat(42, 3941637L), stats.directions.getValue("不计收支"))
        assertEquals(21058084L, stats.directions.values.sumOf { it.amountCents })
        assertEquals(240, stats.directions.values.sumOf { it.count })
        val amounts = rows.map { it.amountCents }
        assertEquals(amounts.min(), stats.amount.minCents)
        assertEquals(amounts.max(), stats.amount.maxCents)
        assertEquals(amounts.sum(), stats.amount.totalCents)
        assertEquals(0, stats.amount.zeroCount)
        assertEquals(0, stats.amount.negativeCount)
        assertEquals(amounts.count { it % 100 == 0L }, stats.amount.integerCount)
        assertEquals(0, stats.amount.moreThanTwoDecimalsCount)
        assertEquals(amounts.groupingBy { "10^${it.toString().length - 1} cents" }.eachCount(), stats.amount.buckets)
        assertEquals(RealBillFixtures.sampleRows.stats.monthly, stats.monthly)
        assertEquals(2696889L, stats.monthly.getValue("2025-03").getValue("EXPENSE"))
        assertEquals(1143093L, stats.monthly.getValue("2025-03").getValue("INCOME"))
        assertEquals(279401L, stats.monthly.getValue("2025-03").getValue("EXCLUDED"))
        assertEquals(2593504L, stats.monthly.getValue("2025-02").getValue("EXPENSE"))
        assertEquals(402604L, stats.monthly.getValue("2025-02").getValue("INCOME"))
        assertEquals(240L, stats.yearly.values.sumOf { it.getValue("count") })
        for ((year, bucket) in stats.yearly) {
            val group = rows.filter { it.date.startsWith(year) }
            assertEquals(group.size.toLong(), bucket["count"])
            for (root in RootType.entries) {
                assertEquals(group.filter { it.direction == root.name }.sumOf { it.amountCents }, bucket[root.name])
            }
        }
        for ((key, group) in rows.groupBy { it.direction }) {
            val expected = group.groupBy { it.categoryL1 }.map { (name, entries) ->
                L1Stat(name, entries.size, entries.sumOf { it.amountCents })
            }
            assertEquals(expected.sortedBy { it.name }, stats.l1ByDirection[key])
        }
        assertEquals(19, stats.l1ByDirection.values.flatten().map { it.name }.distinct().size)
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Test
    fun syntheticRowsAreMinimalDeterministicAndConsistentWithTruth() {
        val fixture = RealBillFixtures.sampleRows
        assertEquals(2, fixture.fixtureVersion)
        assertEquals(73019L, fixture.seed)
        assertEquals(240, fixture.count)
        assertEquals(240, fixture.rows.size)
        val rows = fixture.rows
        assertEquals("orbit-001", rows.first().sampleId)
        assertEquals("orbit-240", rows.last().sampleId)
        assertEquals(240, rows.map { it.sampleId }.distinct().size)

        val rawText = RealBillFixtures.resourceText("real-bill/sample_rows.json")
        val rawRoot = json.parseToJsonElement(rawText).jsonObject
        val fields = setOf("sampleId", "date", "direction", "amountCents", "merchant", "account", "channel", "categoryL1", "categoryL2")
        rawRoot.getValue("rows").jsonArray.forEach { assertEquals(fields, it.jsonObject.keys) }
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
        assertEquals(174, stats.directionCounts["EXPENSE"])
        assertEquals(24, stats.directionCounts["INCOME"])
        assertEquals(42, stats.directionCounts["EXCLUDED"])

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
        val nested = rawRoot.getValue("rows").jsonArray
        val formattedRows = Json {
            prettyPrint = true
            prettyPrintIndent = "  "
        }
            .encodeToString(kotlinx.serialization.json.JsonArray.serializer(), nested)
        assertEquals(digest(formattedRows + "\n"), stats.rowsSha256)

        assertTrue(rows.all { it.date in "2023-06-01".."2025-03-18" })
        val cases = RealBillFixtures.naturalCases.bookkeepingCases
        assertEquals(32, cases.size)
        assertEquals(RootType.entries.map { it.name }.toSet(), cases.map { it.expected.rootType }.toSet())
        assertEquals(32, cases.map { it.text }.distinct().size)
        val used = cases.map { it.source.sampleId }.toSet()
        assertTrue(rows.filter { it.direction == "EXPENSE" && it.sampleId !in used && it.merchant.isNotBlank() }
            .distinctBy { it.date to it.amountCents }.size >= 64)
        assertEquals(32, cases.map { it.source.sampleId }.distinct().size)
        for (case in cases) {
            val row = rows.single { it.sampleId == case.source.sampleId }
            assertEquals(CaseSource(row.sampleId, row.merchant, row.categoryL2), case.source)
            assertEquals(ExpectedDraft(row.direction, row.amountCents, row.categoryL2, row.date), case.expected)
        }
        assertTrue(rows.count { it.merchant == "云帆车社" && it.date.startsWith("2025") } >= 3)
        assertTrue(rows.any { it.date.startsWith("2025-03") && it.categoryL1 == "餐饮美食" })
        assertTrue(rows.filter { it.direction == "EXCLUDED" }.map { it.categoryL2 }
            .containsAll(listOf("退款", "报销", "账户互转")))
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
        assertTrue("至少应有多数合成样本可映射到当前分类目录，实际 $mappedCount", mappedCount >= 160)
        assertTrue(sampleEntities.any { PendingCategoryIds.isPending(it.categoryId) })
        for ((row, entity) in RealBillFixtures.sampleRows.rows.zip(sampleEntities)) {
            assertEquals(row.account, RealBillCatalog.accounts.single { it.id == entity.paymentAccountId }.name)
            val expectedPlatform = RealBillCatalog.platforms.singleOrNull { it.name == row.merchant }
            assertEquals(expectedPlatform?.id, entity.platformId)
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

        // 合成口语用例真值必须落在当前内置目录和模型根类型内。
        for (case in RealBillFixtures.naturalCases.bookkeepingCases) {
            val root = RootType.valueOf(case.expected.rootType)
            assertTrue(case.id, RealBillCatalog.categories.any { it.name == case.expected.categoryName && it.rootType == root })
            LocalDate.parse(case.expected.occurredDate)
            assertTrue(case.expected.amountCents > 0L)
        }
        assertTrue(RealBillFixtures.naturalCases.bookkeepingCases.size >= 30)
        val rejections = RealBillFixtures.naturalCases.rejectionCases
        assertEquals(6, rejections.size)
        assertTrue(rejections.all { it.localAction == "REJECTED" && it.modelExpectedAction == "chat" })
    }

    private fun RootType.toDraftRootType(): com.tuanji.bookkeeping.core.model.DraftRootType = when (this) {
        RootType.EXPENSE -> com.tuanji.bookkeeping.core.model.DraftRootType.EXPENSE
        RootType.INCOME -> com.tuanji.bookkeeping.core.model.DraftRootType.INCOME
        RootType.EXCLUDED -> com.tuanji.bookkeeping.core.model.DraftRootType.EXCLUDED
    }
}

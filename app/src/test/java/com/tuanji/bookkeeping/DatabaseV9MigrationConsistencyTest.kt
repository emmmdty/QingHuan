package com.tuanji.bookkeeping

import androidx.sqlite.db.SupportSQLiteDatabase
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/**
 * W4 纵深校验：验证 Room v8→v9 导出的 schema 9.json 与 MIGRATION_8_9 实际执行的索引 DDL 100% 一致。
 */
class DatabaseV9MigrationConsistencyTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun schemaFile(version: Int): File {
        val rel = "schemas/com.tuanji.bookkeeping.data.local.TuanJiDatabase/$version.json"
        return listOf(File(rel), File("app/$rel")).firstOrNull { it.isFile }
            ?: error("找不到 Room schema 文件：$rel (cwd=${File(".").absolutePath})")
    }

    private data class SchemaIndex(
        val tableName: String,
        val name: String,
        val unique: Boolean,
        val columnNames: List<String>,
        val createSql: String
    )

    private fun loadIndices(version: Int): Pair<Int, Map<String, SchemaIndex>> {
        val root = json.parseToJsonElement(schemaFile(version).readText()).jsonObject
        val db = root.getValue("database").jsonObject
        val parsedVersion = db.getValue("version").jsonPrimitive.int
        val indices = linkedMapOf<String, SchemaIndex>()
        for (entityEl in db.getValue("entities").jsonArray) {
            val entity = entityEl.jsonObject
            val tableName = entity.getValue("tableName").jsonPrimitive.content
            for (idxEl in entity["indices"]?.jsonArray.orEmpty()) {
                val idx = idxEl.jsonObject
                val name = idx.getValue("name").jsonPrimitive.content
                val unique = idx.getValue("unique").jsonPrimitive.boolean
                val columns = idx.getValue("columnNames").jsonArray.map { it.jsonPrimitive.content }
                val createSql = idx.getValue("createSql").jsonPrimitive.content
                    .replace("\${TABLE_NAME}", tableName)
                indices["$tableName.$name"] = SchemaIndex(tableName, name, unique, columns, createSql)
            }
        }
        return parsedVersion to indices
    }

    private fun normalizeSql(sql: String): String =
        sql.trim().replace(Regex("\\s+"), " ")

    @Test
    fun schema9DiffMatchesMigration8To9DdlExactly() {
        val (v8, indices8) = loadIndices(8)
        val (v9, indices9) = loadIndices(9)
        assertEquals(8, v8)
        assertEquals(9, v9)

        // v8 的所有索引必须在 v9 中完整保留，无意外删除
        val removed = indices8.keys - indices9.keys
        assertTrue("MIGRATION_8_9 不应删除已有索引：$removed", removed.isEmpty())

        val addedKeys = indices9.keys - indices8.keys
        val expectedAdded = setOf(
            "transactions.index_transactions_stableId",
            "transactions.index_transactions_deletedAtMillis_occurredAtMillis_id",
            "transactions.index_transactions_rootType_amountCents_paymentTimeMillis",
            "ai_chat_messages.index_ai_chat_messages_sessionId_createdAtMillis_id"
        )
        assertEquals(expectedAdded, addedKeys)

        // 明确验证 stableId 为普通索引（非 UNIQUE），避免历史空串 stableId 导致迁移崩溃
        val stableIdIdx = indices9.getValue("transactions.index_transactions_stableId")
        assertFalse(stableIdIdx.unique)
        assertEquals(listOf("stableId"), stableIdIdx.columnNames)

        assertEquals(
            listOf("deletedAtMillis", "occurredAtMillis", "id"),
            indices9.getValue("transactions.index_transactions_deletedAtMillis_occurredAtMillis_id").columnNames
        )
        assertEquals(
            listOf("rootType", "amountCents", "paymentTimeMillis"),
            indices9.getValue("transactions.index_transactions_rootType_amountCents_paymentTimeMillis").columnNames
        )
        assertEquals(
            listOf("sessionId", "createdAtMillis", "id"),
            indices9.getValue("ai_chat_messages.index_ai_chat_messages_sessionId_createdAtMillis_id").columnNames
        )

        // 直接执行 MIGRATION_8_9，捕获每一条 execSQL 并与 9.json 的 createSql 逐条比对
        val executedSql = mutableListOf<String>()
        val recordingDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty() && args[0] is String) {
                executedSql += normalizeSql(args[0] as String)
                return@newProxyInstance null
            }
            error("Unexpected SupportSQLiteDatabase call in MIGRATION_8_9: ${method.name}")
        } as SupportSQLiteDatabase

        TuanJiDatabase.MIGRATION_8_9.migrate(recordingDb)

        val expectedSqlSet = addedKeys.map { normalizeSql(indices9.getValue(it).createSql) }.toSet()
        assertEquals(expectedSqlSet.size, executedSql.size)
        assertEquals(expectedSqlSet, executedSql.toSet())
    }
}

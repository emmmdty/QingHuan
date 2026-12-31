package com.tuanji.bookkeeping.data.preferences

import android.content.Context
import androidx.core.content.edit
import com.tuanji.bookkeeping.engine.bookkeeping.OrderlessReplayState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一条自动记账本地诊断记录：只保存时间、应用、结果与简短原因，
 * 不保存页面文本、订单号、账号或截图。仅保存在本机 SharedPreferences。
 */
data class AccessibilityDiagnosticEntry(
    val timestampMillis: Long,
    val packageName: String,
    val appLabel: String,
    val outcome: String,
    val detail: String = "",
    val amountCents: Long? = null,
    val transactionId: Long? = null
)

/**
 * 最近 20 条自动记账识别记录，供“自动记账”设置页展示与排查漏记原因。
 * 仅内存/本机元数据，不落页面原文，不参与备份或联网。
 */
class AccessibilityDiagnosticsStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _entries = MutableStateFlow(readEntries())
    val entries: StateFlow<List<AccessibilityDiagnosticEntry>> = _entries.asStateFlow()

    init {
        // 历史版本曾在普通 SharedPreferences 里写入金额/交易 ID；读取时丢弃并把旧文件重写为纯元数据。
        if (prefs.contains(KEY_ENTRIES)) {
            runCatching { prefs.edit { putString(KEY_ENTRIES, encode(_entries.value)) } }
        }
    }

    @Synchronized
    fun record(entry: AccessibilityDiagnosticEntry) {
        val next = (listOf(entry) + _entries.value)
            .sortedByDescending { it.timestampMillis }
            .take(MAX_ENTRIES)
        prefs.edit { putString(KEY_ENTRIES, encode(next)) }
        _entries.value = next
    }

    @Synchronized
    fun clear() {
        prefs.edit {
            remove(KEY_ENTRIES)
            remove(KEY_VISIT_PAGE_HASH)
            remove(KEY_VISIT_SALT)
            remove(KEY_VISIT_AT)
        }
        _entries.value = emptyList()
    }

    /** 仅保存无订单号页面的哈希、访问 salt 与时间，供进程被杀重启后识别同一页重放，不含原文/金额/商户。 */
    @Synchronized
    fun loadLastVisitState(): OrderlessReplayState? {
        val pageHash = prefs.getString(KEY_VISIT_PAGE_HASH, null).orEmpty()
        val salt = prefs.getString(KEY_VISIT_SALT, null).orEmpty()
        val at = prefs.getLong(KEY_VISIT_AT, 0L)
        if (pageHash.isBlank() || salt.isBlank() || at <= 0L) return null
        return OrderlessReplayState(
            lastPageKey = pageHash,
            lastVisitSalt = salt,
            lastSuccessAtMillis = at
        )
    }

    @Synchronized
    fun saveLastVisitState(state: OrderlessReplayState) {
        prefs.edit {
            putString(KEY_VISIT_PAGE_HASH, state.lastPageKey)
            putString(KEY_VISIT_SALT, state.lastVisitSalt)
            putLong(KEY_VISIT_AT, state.lastSuccessAtMillis)
        }
    }

    private fun readEntries(): List<AccessibilityDiagnosticEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val timestamp = obj.optLong("ts", 0L)
                    val pkg = obj.optString("pkg", "")
                    val outcome = obj.optString("outcome", "")
                    if (timestamp <= 0L || pkg.isBlank() || outcome.isBlank()) continue
                    add(
                        AccessibilityDiagnosticEntry(
                            timestampMillis = timestamp,
                            packageName = pkg,
                            appLabel = obj.optString("app", pkg),
                            outcome = outcome,
                            detail = readableDiagnosticDetail(obj.optString("detail", ""))
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encode(entries: List<AccessibilityDiagnosticEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("ts", entry.timestampMillis)
                    put("pkg", entry.packageName)
                    put("app", entry.appLabel)
                    put("outcome", entry.outcome)
                    put("detail", entry.detail)
                    // 金额与交易 ID 只在当前进程内存中用于“改一笔”，不写入明文偏好文件。
                }
            )
        }
        return array.toString()
    }

    companion object {
        const val OUTCOME_BOOKED = "已入账"
        const val OUTCOME_DUPLICATE = "重复跳过"
        const val OUTCOME_NEEDS_CONFIRMATION = "待确认"
        const val OUTCOME_SKIPPED = "已跳过"
        const val OUTCOME_NOT_RECOGNIZED = "未识别"
        const val OUTCOME_FAILED = "保存失败"

        private const val PREFS_NAME = "tuanji_accessibility_diagnostics"
        private const val KEY_ENTRIES = "entries"
        private const val KEY_VISIT_PAGE_HASH = "visit_page_hash"
        private const val KEY_VISIT_SALT = "visit_salt"
        private const val KEY_VISIT_AT = "visit_at"
        private const val MAX_ENTRIES = 20

        @Volatile
        private var instance: AccessibilityDiagnosticsStore? = null

        fun getInstance(context: Context): AccessibilityDiagnosticsStore =
            instance ?: synchronized(this) {
                instance ?: AccessibilityDiagnosticsStore(context).also { instance = it }
            }
    }
}

// 旧版把窗口类名附在这两类原因末尾，沿用读入后重写元数据的流程清理。
internal fun readableDiagnosticDetail(detail: String): String = when {
    detail.startsWith("页面内容为空（") -> "未读取到支付文字"
    "截屏失败（" in detail -> detail.substringBefore("截屏失败（") + "截屏失败"
    else -> detail
}

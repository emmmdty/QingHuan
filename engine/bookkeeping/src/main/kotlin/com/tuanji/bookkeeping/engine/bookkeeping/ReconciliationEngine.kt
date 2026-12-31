package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.DraftSource
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * 跨来源对账候选：手动、AI 草稿、CSV、通知统一映射到这一结构。
 * 纯数据契约，不读写数据库；是否落账由上层显式确认。
 */
data class ReconciliationEntry(
    /** 当前对账批次内的唯一键，例如 ai:<draftId> / csv:<index> / review:<id> / tx:<id>。 */
    val key: String,
    val source: DraftSource,
    /** 外部来源编号（订单号/交易流水号）；双方都有且不同则视为两笔独立交易。 */
    val sourceRef: String? = null,
    val occurredAtMillis: Long,
    /** false 表示只知日期（例如口述“昨天午饭 25”），不得伪造具体时刻。 */
    val hasExplicitTime: Boolean = true,
    val amountCents: Long,
    /** EXPENSE / INCOME / EXCLUDED / REFUND / REIMBURSEMENT。 */
    val direction: String = "EXPENSE",
    val merchant: String = "",
    val categoryKey: String = "",
    val accountKey: String = "",
    val note: String = "",
    /** true 表示已经是正式账本记录，而非未确认草稿。 */
    val confirmed: Boolean = false,
    val ledgerId: Long? = null,
    val paymentTimeMillis: Long? = null,
    val paymentMinuteOnly: Boolean = false
) {
    val normalizedDirection: String get() = direction.trim().uppercase(Locale.ROOT)
}

data class ReconciliationConflict(
    val field: String,
    val values: List<String>,
    val message: String
)

data class ReconciliationMatch(
    /** 一组匹配中的主记录键：优先已确认的正式账单，其次最早出现的条目。 */
    val primaryKey: String,
    val entries: List<ReconciliationEntry>,
    /** 组内除主记录外的其它键。 */
    val duplicateKeys: List<String>,
    val confidence: Double,
    val exact: Boolean,
    val reason: String,
    val conflicts: List<ReconciliationConflict>
) {
    val keys: List<String> get() = entries.map { it.key }
    val sources: List<DraftSource> get() = entries.map { it.source }.distinct()
    val hasConflict: Boolean get() = conflicts.isNotEmpty()
}

data class ReconciliationResult(
    val matches: List<ReconciliationMatch>,
    val uniqueKeys: Set<String>
) {
    fun matchesFor(key: String): List<ReconciliationMatch> = matches.filter { key in it.keys }

    fun matchFor(key: String): ReconciliationMatch? = matches.firstOrNull { key in it.keys }

    /** 该键是否与一条已确认的正式账单匹配。 */
    fun isDuplicateOfConfirmed(key: String): Boolean =
        matchFor(key)?.entries?.any { it.key != key && it.confirmed } == true
}

/**
 * 跨来源对账纯算法：
 * - 金额、方向必须一致；
 * - 双方都有订单号时只认订单号：相同即同一笔，不同则明确保留为两笔（T08 同秒同额不同订单）；
 * - 时间在容忍窗口内（双方均有显式时刻）或同一天（一方仅日期）才可能匹配；
 * - 商户双方都非空时必须一致，缺商户只给低置信“疑似重复”，不自动当作重复；
 * - 字段冲突只列差异，不覆盖用户明确值。
 */
object CrossSourceReconciler {

    const val DEFAULT_TIME_TOLERANCE_MILLIS: Long = 120_000L
    const val DUPLICATE_CONFIDENCE_THRESHOLD: Double = 0.85

    private data class PairQuality(
        val confidence: Double,
        val exact: Boolean,
        val reason: String
    )

    fun reconcile(
        entries: List<ReconciliationEntry>,
        timeToleranceMillis: Long = DEFAULT_TIME_TOLERANCE_MILLIS,
        zoneId: String = ZoneId.systemDefault().id
    ): ReconciliationResult {
        val usable = entries.filter { it.key.isNotBlank() && it.amountCents > 0L }
        if (usable.size < 2) {
            return ReconciliationResult(emptyList(), usable.mapTo(LinkedHashSet()) { it.key })
        }
        val zone = runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.systemDefault())
        val buckets = LinkedHashMap<String, MutableList<Int>>()
        usable.forEachIndexed { index, entry ->
            // 只有金额/方向/账本分隔单位相同才可能匹配；避免跨日期全量比较 O(N²)。
            val bucketKey = "${entry.amountCents}|${entry.normalizedDirection}|${entry.ledgerId ?: -1L}"
            buckets.getOrPut(bucketKey) { mutableListOf() }.add(index)
        }

        val parent = IntArray(usable.size) { it }
        val pairQuality = HashMap<Long, PairQuality>()

        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        fun pairIndex(a: Int, b: Int): Long =
            if (a < b) a.toLong() * usable.size.toLong() + b.toLong()
            else b.toLong() * usable.size.toLong() + a.toLong()

        for (indices in buckets.values) {
            if (indices.size < 2) continue
            for (i in 0 until indices.size) {
                val ai = indices[i]
                for (j in i + 1 until indices.size) {
                    val bi = indices[j]
                    val quality = compare(usable[ai], usable[bi], timeToleranceMillis, zone) ?: continue
                    union(ai, bi)
                    pairQuality[pairIndex(ai, bi)] = quality
                }
            }
        }

        val groups = LinkedHashMap<Int, MutableList<Int>>()
        usable.indices.forEach { idx ->
            groups.getOrPut(find(idx)) { mutableListOf() }.add(idx)
        }

        val matches = mutableListOf<ReconciliationMatch>()
        val matchedKeys = HashSet<String>()
        for (group in groups.values) {
            if (group.size < 2) continue
            val sortedEntries = group.map { usable[it] }
                .sortedWith(
                    compareByDescending<ReconciliationEntry> { it.confirmed }
                        .thenBy { it.occurredAtMillis }
                        .thenBy { it.key }
                )
            val primary = sortedEntries.first()
            val keys = sortedEntries.map { it.key }
            val qualities = mutableListOf<PairQuality>()
            for (i in 0 until group.size) {
                for (j in i + 1 until group.size) {
                    pairQuality[pairIndex(group[i], group[j])]?.let { qualities.add(it) }
                }
            }
            val best = qualities.maxByOrNull { it.confidence } ?: continue
            val minConfidence = qualities.minOf { it.confidence }
            // 分钟记录可能同时匹配两条不同秒的记录。只有组内每一对都匹配才能自动合并。
            val allPairs = qualities.size == group.size * (group.size - 1) / 2
            val exact = allPairs && qualities.all { it.exact } && minConfidence >= DUPLICATE_CONFIDENCE_THRESHOLD
            val conflicts = collectConflicts(sortedEntries)
            matches.add(
                ReconciliationMatch(
                    primaryKey = primary.key,
                    entries = sortedEntries,
                    duplicateKeys = keys.filterNot { it == primary.key },
                    confidence = minConfidence,
                    exact = exact,
                    reason = best.reason,
                    conflicts = conflicts
                )
            )
            matchedKeys.addAll(keys)
        }

        return ReconciliationResult(
            matches = matches,
            uniqueKeys = usable.map { it.key }.filterTo(LinkedHashSet()) { it !in matchedKeys }
        )
    }

    /** 自动记入前只拦下可疑项，不据此删除或覆盖任何账单。 */
    fun needsReview(candidate: ReconciliationEntry, existing: ReconciliationEntry, zone: ZoneId): Boolean {
        // 仅填日期的旧流水以当地零点存储。缺少支付时间时只提示核对，绝不据此合并。
        val at = Instant.ofEpochMilli(existing.occurredAtMillis).atZone(zone)
        val dateOnly = existing.paymentTimeMillis == null && at == at.toLocalDate().atStartOfDay(zone)
        val row = if (dateOnly) existing.copy(hasExplicitTime = false) else existing
        return compare(candidate, row, DEFAULT_TIME_TOLERANCE_MILLIS, zone) != null
    }

    private fun compare(
        a: ReconciliationEntry,
        b: ReconciliationEntry,
        toleranceMillis: Long,
        zone: ZoneId
    ): PairQuality? {
        if (a.amountCents != b.amountCents) return null
        if (a.normalizedDirection != b.normalizedDirection) return null
        if (a.ledgerId != null && b.ledgerId != null && a.ledgerId != b.ledgerId) return null

        val refA = normalizeSourceRef(a.sourceRef)
        val refB = normalizeSourceRef(b.sourceRef)
        if (refA != null && refB != null) {
            return if (refA == refB) {
                PairQuality(1.0, exact = true, reason = "订单号一致")
            } else {
                null
            }
        }

        val timeQuality = compareTime(a, b, toleranceMillis, zone) ?: return null
        val merchantQuality = compareMerchant(a.merchant, b.merchant) ?: return null
        val confidence = minOf(timeQuality.first, merchantQuality.first)
        val exact = timeQuality.second && merchantQuality.second && confidence >= DUPLICATE_CONFIDENCE_THRESHOLD
        val reason = when {
            !timeQuality.second -> timeQuality.third
            !merchantQuality.second -> merchantQuality.third
            else -> "${timeQuality.third} · ${merchantQuality.third}"
        }
        return PairQuality(confidence, exact, reason)
    }

    fun samePaymentTime(first: Long, second: Long, minuteOnly: Boolean): Boolean {
        val unit = if (minuteOnly) 60_000L else 1_000L
        return first / unit == second / unit
    }

    private fun compareTime(
        a: ReconciliationEntry,
        b: ReconciliationEntry,
        toleranceMillis: Long,
        zone: ZoneId
    ): Triple<Double, Boolean, String>? {
        if (!a.hasExplicitTime || !b.hasExplicitTime) {
            val dateA = localDate(a.occurredAtMillis, zone)
            val dateB = localDate(b.occurredAtMillis, zone)
            if (dateA != dateB) return null
            // 只有日期时同商户同金额同日可能是两笔（例如一天两杯同价咖啡），只作为待核对候选。
            return Triple(0.80, false, "同日金额/商户一致（仅日期）")
        }
        if (a.paymentTimeMillis != null && b.paymentTimeMillis != null) {
            val minute = a.paymentMinuteOnly || b.paymentMinuteOnly
            if (!samePaymentTime(a.paymentTimeMillis, b.paymentTimeMillis, minute)) return null
            return Triple(1.0, true, if (minute) "支付时间同分钟" else "支付时间同秒")
        }
        val diff = abs(a.occurredAtMillis - b.occurredAtMillis)
        if (diff > toleranceMillis) return null
        val confidence = when {
            diff == 0L -> 1.0
            diff <= 60_000L -> 0.96
            else -> 0.92
        }
        val seconds = (diff + 999L) / 1000L
        val reason = if (diff == 0L) "时间一致" else "时间相差 ${seconds} 秒内"
        return Triple(confidence, true, reason)
    }

    private fun compareMerchant(a: String, b: String): Triple<Double, Boolean, String>? {
        val keyA = merchantKey(a)
        val keyB = merchantKey(b)
        if (keyA.isNotEmpty() && keyB.isNotEmpty() && keyA != keyB) return null
        return when {
            keyA.isNotEmpty() && keyB.isNotEmpty() -> Triple(1.0, true, "商户一致")
            keyA.isEmpty() && keyB.isEmpty() -> Triple(0.60, false, "缺少商户，按时间与金额疑似重复")
            else -> Triple(0.72, false, "一方缺少商户，需人工核对")
        }
    }

    private fun collectConflicts(entries: List<ReconciliationEntry>): List<ReconciliationConflict> {
        val conflicts = mutableListOf<ReconciliationConflict>()
        fun addIfValueDiffers(
            field: String,
            label: String,
            select: (ReconciliationEntry) -> String
        ) {
            val values = entries.map { select(it).trim() }.filter { it.isNotEmpty() }.distinct()
            if (values.size > 1) {
                conflicts.add(
                    ReconciliationConflict(
                        field = field,
                        values = values,
                        message = "$label 不一致：${values.joinToString(" / ")}"
                    )
                )
            }
        }
        addIfValueDiffers("merchant", "商户") { it.merchant }
        addIfValueDiffers("category", "分类") { it.categoryKey }
        addIfValueDiffers("account", "支付账户") { it.accountKey }
        return conflicts
    }

    fun normalizeSourceRef(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)

    fun merchantKey(raw: String): String {
        if (raw.isBlank()) return ""
        val canonical = MerchantNormalizer.canonicalMerchant(raw)
        return MerchantNormalizer.normalize(canonical.ifBlank { raw })
    }

    fun localDate(millis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()

    private val orderRefRegex = Regex(
        """(?:订单号|订单编号|交易单号|商户单号|流水号|单号|编号)\s*[：:#]?\s*([A-Za-z0-9_-]{4,})"""
    )

    private val dateToken = Regex("""20\d{2}-\d{1,2}-\d{1,2}(?:T\d{1,2})?""")
    internal fun isDateToken(value: String) = dateToken.matches(value)

    /** 从文本中提取订单号/流水号，用于区分同秒同额的不同订单；没有则返回 null。 */
    fun extractOrderRef(text: String?): String? {
        if (text.isNullOrBlank()) return null
        return orderRefRegex.findAll(text).map { it.groupValues[1] }.firstOrNull { !isDateToken(it) }
    }

    /** 把订单号规范附加到备注末尾（若已存在同一订单号则不重复追加），供跨来源对账稳定提取。 */
    fun appendOrderRefToNote(baseNote: String, orderRef: String?, maxBaseLength: Int = 80): String {
        val trimmedBase = baseNote.trim().take(maxBaseLength)
        val cleanRef = normalizeSourceRef(orderRef) ?: return trimmedBase
        if (normalizeSourceRef(extractOrderRef(trimmedBase)) == cleanRef) return trimmedBase
        return if (trimmedBase.isEmpty()) "单号 $cleanRef" else "$trimmedBase · 单号 $cleanRef"
    }

    /**
     * 判断候选条目（无障碍/通知草稿）是否与账本中已有已确认账单构成高置信精确重复。
     * 只认 match.exact == true（例如同订单号或同时间窗+同商户）；低置信候选返回 null 交由人工核对。
     */
    fun findExactDuplicateConfirmed(
        candidate: ReconciliationEntry,
        confirmed: List<ReconciliationEntry>,
        timeToleranceMillis: Long = DEFAULT_TIME_TOLERANCE_MILLIS,
        zoneId: String = ZoneId.systemDefault().id
    ): ReconciliationEntry? {
        if (confirmed.isEmpty() || candidate.amountCents <= 0L) return null
        val normalizedConfirmed = confirmed.map { if (it.confirmed) it else it.copy(confirmed = true) }
        val normalizedCandidate = if (candidate.confirmed) candidate.copy(confirmed = false) else candidate
        val result = reconcile(
            entries = normalizedConfirmed + normalizedCandidate,
            timeToleranceMillis = timeToleranceMillis,
            zoneId = zoneId
        )
        val match = result.matchFor(normalizedCandidate.key) ?: return null
        if (!match.exact) return null
        return match.entries.firstOrNull { it.key != normalizedCandidate.key && it.confirmed }
    }
}

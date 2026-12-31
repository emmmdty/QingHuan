package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import com.tuanji.bookkeeping.engine.bookkeeping.QueryMetric
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth
import java.math.BigDecimal
import java.math.RoundingMode

/** 聊天记录只保留本地筛选条件。打开明细重新查询，删除或编辑后的账单不会显示陈旧快照。 */
@Serializable
data class BillLookup(
    val start: Long,
    val end: Long,
    val income: Boolean,
    val categoryIds: Set<Long>? = null,
    val excluded: Boolean = false,
    val personId: Long? = null,
    val merchant: String? = null,
    val exactMerchant: Boolean = false,
    val maxPurchase: Long? = null,
    val exactPurchase: Long? = null,
    val purchaseId: Long? = null,
    val purchaseUid: String = "",
    val accountId: Long? = null,
    val platformId: Long? = null,
    val minOriginal: Long? = null,
    val maxOriginal: Long? = null,
    val itemTerms: List<String> = emptyList(),
    val itemCategoryIds: Set<Long> = emptySet(),
    val showDetails: Boolean = false
) {
    /** Room 联接原单，即使原单在上个月也按它的金额筛选。 */
    suspend fun load(repo: BookkeepingRepository): List<TransactionEntity> =
        checkedPurchase(repo.getStatsInRange(start, end, purchaseId) { tx, original -> matches(tx, original) })

    fun resetScope(query: QueryContext): QueryReset? = if (query.focus.isEmpty) null else
        QueryReset(query.title, start, end, income, query.metric, query.review, query.compare)

    /** 仅用于已带齐关联原单的内存样例。分期读取须用 load 的原单投影。 */
    fun matching(rows: List<TransactionEntity>): List<TransactionEntity> {
        val originals = if (minOriginal == null && maxOriginal == null) emptyMap() else rows.associateBy { it.id }
        return checkedPurchase(rows.filter { tx -> matches(tx, originalAmount(tx, originals)) })
    }

    internal fun originalAmount(tx: TransactionEntity, originals: Map<Long, TransactionEntity>): Long? =
        if (tx.offsetTargetId == null) tx.amountCents else originals[tx.offsetTargetId]?.amountCents

    /** 单笔核对时先确认原单仍在，再展示本期冲减，防止恢复备份后同一个行号指向别的账。 */
    private fun checkedPurchase(rows: List<TransactionEntity>): List<TransactionEntity> {
        if (purchaseId == null) return rows
        val purchase = rows.firstOrNull { it.id == purchaseId && it.stableId == purchaseUid && !LedgerMath.isOffset(it) }
            ?: return emptyList()
        return listOf(purchase) + rows.filter { it.offsetTargetId == purchase.id }
    }

    fun matches(tx: TransactionEntity): Boolean = matches(tx, tx.amountCents.takeUnless { LedgerMath.isOffset(tx) })

    private fun matches(tx: TransactionEntity, original: Long?): Boolean {
        if (tx.deletedAtMillis != null || tx.occurredAtMillis !in start..end) return false
        if (purchaseId != null && tx.id != purchaseId && tx.offsetTargetId != purchaseId) return false
        return matchesFocus(tx, original)
    }

    internal fun matchesFocus(tx: TransactionEntity, original: Long?): Boolean {
        if (tx.rootType != (if (income) RootType.INCOME else RootType.EXPENSE)) return false
        if (accountId != null && tx.paymentAccountId != accountId) return false
        if (platformId != null && tx.platformId != platformId) return false
        if (minOriginal != null && (original == null || original < minOriginal)) return false
        if (maxOriginal != null && (original == null || original > maxOriginal)) return false
        if (categoryIds != null && (tx.categoryId in categoryIds) == excluded) return false
        if (personId != null && personId != tx.personId) return false
        if (maxPurchase != null || exactPurchase != null) {
            if (LedgerMath.isOffset(tx)) return false
            if (maxPurchase != null && tx.amountCents > maxPurchase) return false
            if (exactPurchase != null && tx.amountCents != exactPurchase) return false
        }
        if (itemTerms.isNotEmpty() && tx.categoryId !in itemCategoryIds &&
            !matchesItem(tx.merchant, itemTerms) && !matchesItem(tx.note, itemTerms)) return false
        if (merchant != null) {
            val name = BillFingerprint.normalizeMerchant(tx.merchant)
            if (exactMerchant && name != merchant) return false
            if (name.isBlank() || (!name.contains(merchant) && !merchant.contains(name))) return false
        }
        return true
    }

    /** 物品没有商户、关联人和支付渠道，不能用它满足带这些限制的查询，也不能叠加到流水。 */
    fun matchingItems(items: List<AmortizationItemEntity>): List<AmortizationItemEntity> {
        if (!showDetails || itemTerms.isEmpty() || income || merchant != null || personId != null ||
            accountId != null || platformId != null || purchaseId != null) return emptyList()
        return items.filter {
            it.itemType == AmortizationItemType.DURABLE_ASSET && it.purchaseDateMillis in start..end &&
                it.purchasePriceCents in (minOriginal ?: 0L)..(maxOriginal ?: Long.MAX_VALUE) &&
                (matchesItem(it.name, itemTerms) || matchesItem(it.categoryLabel, itemTerms) || matchesItem(it.note, itemTerms))
        }.sortedByDescending { it.purchaseDateMillis }
    }

    fun total(rows: List<TransactionEntity>): Long {
        val sums = LedgerMath.summarize(rows)
        return if (income) sums.incomeCents else sums.netExpenseCents
    }

    /** 本月截至今天，短月只比较到上月最后一天。 */
    fun previousMonth(now: Long, zone: ZoneId = ZoneId.systemDefault()): BillLookup? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val month = YearMonth.from(today)
        if (start != month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() ||
            end != today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1) return null
        return copy(
            start = month.minusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            end = today.minusMonths(1).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        )
    }

    fun report(title: String, rows: List<TransactionEntity>, prior: List<TransactionEntity>?): AiAnalysisPayload {
        return summary(title, matching(rows), prior)
    }

    internal fun summary(title: String, current: List<TransactionEntity>, prior: List<TransactionEntity>?): AiAnalysisPayload {
        val amount = total(current)
        val purchases = current.filterNot(LedgerMath::isOffset)
        val metric = if (income) "记录收入" else "记录净支出"
        val details = buildList {
            if (current.isEmpty()) {
                add("没有匹配的记录")
            } else {
                add("${purchases.size} 笔")
                if (current.size > purchases.size) add("冲减 ${current.size - purchases.size} 笔")
                else if (purchases.size > 1) add("平均每笔 ${FormatUtils.formatYuan(average(amount, purchases.size))}")
            }
        }
        val insights = buildList {
            if (prior == null || current.isEmpty()) return@buildList
            if (prior.isEmpty()) {
                add("上月同期没有匹配的记录，暂不比较。")
                return@buildList
            }
            val before = total(prior)
            val delta = BigDecimal.valueOf(amount, 2).subtract(BigDecimal.valueOf(before, 2))
            val change = when (delta.signum()) {
                0 -> "与上月同期持平"
                1 -> "比上月同期多 ¥${delta.toPlainString()}"
                else -> "比上月同期少 ¥${delta.abs().toPlainString()}"
            }
            add(change)
            if (!income && current.none(LedgerMath::isOffset) && prior.none(LedgerMath::isOffset)) {
                val previousMean = FormatUtils.formatYuan(average(before, prior.size))
                val mean = FormatUtils.formatYuan(average(amount, current.size))
                add("消费 ${prior.size} → ${current.size} 笔，平均每笔 $previousMean → $mean")
                // 只标出对本次增量有决定作用的单笔，不推断消费动机或长期趋势。
                if (delta.signum() > 0 && current.size >= 2) {
                    val largest = current.maxOf { it.amountCents }
                    if (current.count { it.amountCents == largest } == 1 && amount - largest <= before) {
                        add("最大一笔 ${FormatUtils.formatYuan(largest)}。扣除这笔后，其他支出合计 ${FormatUtils.formatYuan(amount - largest)}，没有超过上月同期。")
                    }
                }
            }
        }
        return AiAnalysisPayload(
            periodTitle = title,
            highlights = listOf(AiMetricHighlight(metric, if (current.isEmpty()) "暂无记录" else FormatUtils.formatYuan(amount), details.joinToString(" · "))),
            suggestions = insights,
            noMatches = current.isEmpty(),
            lookup = this
        )
    }

    /** 只描述当期真实购买，避免将重复扣款直接认作订阅。筛选条件只留在本地。 */
    fun patterns(rows: List<TransactionEntity>, zone: ZoneId = ZoneId.systemDefault()): List<SpendingPattern> {
        if (income) return emptyList()
        val expenses = rows.filter { matches(it) && !LedgerMath.isOffset(it) && it.amountCents > 0 }
        val refunded = rows.filter(LedgerMath::isOffset).mapNotNull { it.offsetTargetId }.toSet()
        fun date(tx: TransactionEntity) = Instant.ofEpochMilli(tx.occurredAtMillis).atZone(zone).toLocalDate()
        val stores = expenses.groupBy { BillFingerprint.normalizeMerchant(it.merchant) }.filterKeys { it.isNotBlank() }
        val fixed = stores.values.mapNotNull { group ->
            val sorted = group.sortedBy { it.occurredAtMillis }
            if (sorted.size < 3 || sorted.any { it.id in refunded || it.amountCents != sorted.first().amountCents }) return@mapNotNull null
            if (sorted.zipWithNext().all { (a, b) -> date(b).toEpochDay() - date(a).toEpochDay() in 25L..35L }) sorted else null
        }.maxByOrNull { it.sumOf(TransactionEntity::amountCents) }
        val small = stores.values.mapNotNull { group ->
            val selected = group.filter { it.amountCents <= SMALL_PURCHASE_CENTS }
            if (selected.any { it.id in refunded } || selected.map(::date).distinct().size < 5) null else selected
        }.maxByOrNull { it.size }
        return buildList {
            fun describe(group: List<TransactionEntity>, recurring: Boolean): SpendingPattern {
                val sample = group.first()
                val name = BillFingerprint.normalizeMerchant(sample.merchant)
                val lookup = copy(merchant = name, exactMerchant = true,
                    exactPurchase = sample.amountCents.takeIf { recurring },
                    maxPurchase = SMALL_PURCHASE_CENTS.takeUnless { recurring })
                val label = if (recurring) "规律支出" else "高频小额"
                val basis = if (recurring) "每隔 25 至 35 天出现相同金额，是否为订阅需核实"
                    else "分布在 ${group.map(::date).distinct().size} 天，每笔不超过 20 元"
                val description = "${sample.merchant.take(24)} · ${group.size} 笔共 ${FormatUtils.formatYuan(lookup.total(group))}。$basis。"
                return SpendingPattern(label, description, lookup)
            }
            if (fixed != null) add(describe(fixed, true))
            if (small != null && (fixed == null || fixed.first().id != small.first().id)) add(describe(small, false))
        }
    }

    companion object {
        private const val SMALL_PURCHASE_CENTS = 2000L
        internal fun average(cents: Long, count: Int) = BigDecimal.valueOf(cents)
            .divide(BigDecimal.valueOf(count.toLong()), 0, RoundingMode.HALF_UP).longValueExact()

        fun isSimple(text: String, query: QueryContext): Boolean {
            if (query.metric != QueryMetric.TOTAL) return true
            if (query.review) return false
            if (query.focus.amount != null || query.focus.accountId != null || query.focus.platformId != null) return true
            if (Regex("资产|损耗|均摊|订阅到期|余额|收支|结余|排行|预算|分析|复盘|报告|预测|退款|报销").containsMatchIn(text)) return false
            if (text.contains("为什么")) return Regex("多花|少花|花得|比上个?月").containsMatchIn(text)
            return !Regex("总结|统计|盘点|净值|折旧|值不值|闲置|花了啥|花哪").containsMatchIn(text)
        }

        // 中文商品名可带前缀（品牌、购买动作）。后面紧连汉字时可能是另一件商品。
        private fun matchesItem(source: String, terms: List<String>): Boolean = terms.any { term ->
            if (term.isBlank()) return@any false
            var start = source.indexOf(term, ignoreCase = true)
            while (start >= 0) {
                val end = start + term.length
                val next = source.getOrNull(end)
                if (next == null || term.last() !in '一'..'龥' || next !in '一'..'龥' ||
                    next in "和与及共花用付在是") return@any true
                start = source.indexOf(term, end, ignoreCase = true)
            }
            false
        }

        fun create(query: QueryContext, categories: List<CategoryEntity>, now: Long): BillLookup {
            val focus = query.focus
            val items = listOfNotNull(focus.item?.trim()?.takeIf { it.isNotEmpty() })
            val ids = focus.categoryId?.takeIf { items.isEmpty() }?.let { id ->
                val group = mutableSetOf(id)
                if (categories.any { it.id == id && it.parentId == null }) {
                    categories.filter { it.parentId == id }.forEach { group.add(it.id) }
                }
                group
            }
            val zone = ZoneId.systemDefault()
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val month = YearMonth.from(today)
            val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val until = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            val end = if (query.startMillis == from && query.endMillis == until) {
                today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            } else query.endMillis
            return BillLookup(
                query.startMillis, end, query.income,
                ids, focus.excludeCategory, focus.personId,
                focus.merchant?.let(BillFingerprint::normalizeMerchant)?.takeIf { it.isNotBlank() },
                accountId = focus.accountId, platformId = focus.platformId,
                minOriginal = focus.amount?.min, maxOriginal = focus.amount?.max,
                itemTerms = items, showDetails = query.metric == QueryMetric.DETAIL,
                itemCategoryIds = if (items.isEmpty()) emptySet() else categories.filter {
                    matchesItem(it.name, items)
                }.map { it.id }.toSet()
            )
        }
    }
}

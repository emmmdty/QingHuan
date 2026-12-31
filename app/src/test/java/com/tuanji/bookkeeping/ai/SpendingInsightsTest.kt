package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.RootType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SpendingInsightsTest {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today = LocalDate.parse("2026-04-01")

    private fun millis(day: String): Long =
        LocalDate.parse(day).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun category(id: Long, name: String, parentId: Long? = null): CategoryEntity =
        CategoryEntity(
            id = id,
            rootType = RootType.EXPENSE,
            parentId = parentId,
            name = name,
            iconKey = "icon",
            colorHex = 0xFF7E57C2
        )

    private fun tx(
        id: Long,
        cents: Long,
        categoryId: Long,
        offsetTargetId: Long? = null,
        rootType: RootType = RootType.EXPENSE,
        deletedAtMillis: Long? = null
    ): TransactionEntity = TransactionEntity(
        id = id,
        rootType = rootType,
        amountCents = cents,
        categoryId = categoryId,
        occurredAtMillis = 1_700_000_000_000L,
        offsetTargetId = offsetTargetId,
        deletedAtMillis = deletedAtMillis
    )

    private fun sub(
        id: Long,
        name: String,
        purchaseDate: String = "2026-01-01",
        usageCount: Int = 0,
        status: AmortizationStatus = AmortizationStatus.ACTIVE,
        endDate: String? = null,
        itemType: AmortizationItemType = AmortizationItemType.SUBSCRIPTION,
        priceCents: Long = 1_500L,
        accountLabel: String = "",
        purchaseAtMillis: Long? = null
    ): AmortizationItemEntity = AmortizationItemEntity(
        id = id,
        name = name,
        itemType = itemType,
        categoryLabel = "软件服务",
        iconKey = "subscriptions",
        colorHex = 0xFF7E57C2,
        purchasePriceCents = priceCents,
        purchaseDateMillis = purchaseAtMillis ?: millis(purchaseDate),
        endDateMillis = endDate?.let { millis(it) },
        cycleDays = 30,
        billingCycleLabel = "按月",
        usageCount = usageCount,
        autoRenew = true,
        status = status,
        accountLabel = accountLabel
    )

    @Test
    fun positiveGrowthRanksTopThreeNetIncreasesAndRollsChildIntoParent() {
        val categories = listOf(
            category(1, "餐饮"),
            category(2, "购物"),
            category(3, "出行"),
            category(4, "娱乐"),
            category(5, "午饭", parentId = 1)
        )
        val prior = listOf(
            tx(1, 1_000, 1),
            tx(2, 1_000, 2),
            tx(3, 1_000, 3),
            tx(4, 1_000, 4)
        )
        val current = listOf(
            tx(11, 4_000, 5),
            tx(12, 3_000, 2),
            tx(13, 2_000, 3),
            tx(14, 1_500, 4)
        )

        val text = spendingChange(current, prior, categories)

        assertEquals(
            "本期净支出 ¥105，上期净支出 ¥40，较上期增加 ¥65。\n" +
                "分类增加额前三：餐饮 +¥30、购物 +¥20、出行 +¥10。",
            text
        )
        assertFalse(text.contains("娱乐"))
    }

    @Test
    fun offsetsAreSubtractedBeforeCategoryRankingAndTotalChange() {
        val categories = listOf(category(1, "餐饮"), category(2, "购物"), category(3, "出行"))
        val prior = listOf(tx(1, 5_000, 1), tx(2, 4_000, 2), tx(3, 1_000, 3))
        val current = listOf(
            tx(11, 9_000, 1),
            tx(12, 3_000, 1, offsetTargetId = 11),
            tx(13, 3_000, 2),
            tx(14, 2_500, 3)
        )

        val text = spendingChange(current, prior, categories)

        assertEquals(
            "本期净支出 ¥115，上期净支出 ¥100，较上期增加 ¥15。\n" +
                "分类增加额前三：出行 +¥15、餐饮 +¥10。",
            text
        )
        assertFalse(text.contains("购物"))
    }

    @Test
    fun totalDeclineStillListsCategoriesThatActuallyIncreased() {
        val categories = listOf(category(1, "餐饮"), category(2, "购物"))
        val prior = listOf(tx(1, 2_000, 1), tx(2, 8_000, 2))
        val current = listOf(tx(3, 3_000, 1), tx(4, 4_000, 2))

        assertEquals(
            "本期净支出 ¥70，上期净支出 ¥100，较上期减少 ¥30。\n" +
                "分类增加额前三：餐饮 +¥10。",
            spendingChange(current, prior, categories)
        )
    }

    @Test
    fun flatTotalCanCoexistWithOffsettingCategoryMoves() {
        val categories = listOf(category(1, "餐饮"), category(2, "购物"))
        val prior = listOf(tx(1, 5_000, 1), tx(2, 5_000, 2))
        val current = listOf(tx(3, 7_000, 1), tx(4, 3_000, 2))

        assertEquals(
            "本期净支出 ¥100，上期净支出 ¥100，与上期持平。\n" +
                "分类增加额前三：餐饮 +¥20。",
            spendingChange(current, prior, categories)
        )
    }

    @Test
    fun declineWithoutAnyGrowingCategorySaysSoInsteadOfInventingATopThree() {
        val categories = listOf(category(1, "餐饮"), category(2, "购物"))
        val prior = listOf(tx(1, 5_000, 1), tx(2, 5_000, 2))
        val current = listOf(tx(3, 4_000, 1), tx(4, 4_000, 2))

        assertEquals(
            "本期净支出 ¥80，上期净支出 ¥100，较上期减少 ¥20。\n" +
                "分类增加额前三：没有正增长分类。",
            spendingChange(current, prior, categories)
        )
    }

    @Test
    fun emptyAndNonExpenseInputsNeverInventAComparison() {
        val expected = "本期和上期均无支出记录，暂不比较。"
        assertEquals(expected, spendingChange(emptyList(), emptyList(), emptyList()))

        val ignoredCurrent = listOf(
            tx(1, 5_000, 1, rootType = RootType.INCOME),
            tx(2, 3_000, 1, deletedAtMillis = 1L)
        )
        val ignoredPrior = listOf(tx(3, 4_000, 1, rootType = RootType.EXCLUDED))
        assertEquals(expected, spendingChange(ignoredCurrent, ignoredPrior, listOf(category(1, "餐饮"))))
    }

    @Test
    fun currentWithoutRecordsDoesNotPretendNetSpendingFellToZero() {
        val prior = listOf(tx(1, 9_000, 1))

        assertEquals(
            "本期暂无支出记录（上期净支出 ¥90），暂不比较变化。",
            spendingChange(emptyList(), prior, listOf(category(1, "餐饮")))
        )
    }

    @Test
    fun priorWithoutRecordsOnlyReportsCurrentNetSpending() {
        val current = listOf(tx(1, 5_000, 1))

        assertEquals(
            "本期净支出 ¥50，上期无支出记录，暂不比较变化。",
            spendingChange(current, emptyList(), listOf(category(1, "餐饮")))
        )
    }

    @Test
    fun tiesSortByNameThenIdAndIgnoreInputOrder() {
        val categories = listOf(category(2, "A"), category(1, "B"), category(3, "C"))
        val prior = listOf(tx(1, 1_000, 2), tx(2, 1_000, 1), tx(3, 1_000, 3))
        val current = listOf(tx(11, 2_000, 2), tx(12, 2_000, 1), tx(13, 1_000, 3))

        val expected = "本期净支出 ¥50，上期净支出 ¥30，较上期增加 ¥20。\n" +
            "分类增加额前三：A +¥10、B +¥10。"
        assertEquals(expected, spendingChange(current, prior, categories))
        assertEquals(expected, spendingChange(current.reversed(), prior.reversed(), categories.reversed()))
    }

    @Test
    fun missingCategoryRowsAreCombinedUnderPendingCategory() {
        val categories = listOf(category(1, "餐饮"))
        val prior = listOf(tx(1, 1_000, 99))
        val current = listOf(tx(2, 3_000, 98))

        assertEquals(
            "本期净支出 ¥30，上期净支出 ¥10，较上期增加 ¥20。\n" +
                "分类增加额前三：待分类 +¥20。",
            spendingChange(current, prior, categories)
        )
    }

    @Test
    fun negativePriorNetExpenseCountsAsAnIncreaseTowardZero() {
        val categories = listOf(category(1, "餐饮"), category(2, "出行"))
        val prior = listOf(
            tx(1, 5_000, 1),
            tx(2, 6_000, 1, offsetTargetId = 1)
        )
        val current = listOf(tx(3, 500, 2))

        assertEquals(
            "本期净支出 ¥5，上期净支出 -¥10，较上期增加 ¥15。\n" +
                "分类增加额前三：餐饮 +¥10、出行 +¥5。",
            spendingChange(current, prior, categories)
        )
    }

    @Test
    fun unusedSubscriptionBoundaryIncludesExactlyThirtyDaysAndExcludesTwentyNine() {
        val exactlyThirty = sub(id = 1, name = "满30天", purchaseDate = "2026-03-02")
        val onlyTwentyNine = sub(id = 2, name = "仅29天", purchaseDate = "2026-03-03")

        val text = unusedSubscriptions(listOf(onlyTwentyNine, exactlyThirty), today)

        assertEquals(
            "至少 30 天无使用记录的订阅共 1 项\n" +
                "- 满30天：¥15，购买于 2026-03-02，已 30 天无使用记录。",
            text
        )
        assertFalse(text.contains("仅29天"))
    }

    @Test
    fun expiryBoundaryAcceptsEndingTodayButExcludesPastAndExpiredUsageIsSilent() {
        val expiredYesterday = sub(
            id = 1,
            name = "昨天已过期",
            endDate = "2026-03-31"
        )
        val expiredWithUsage = sub(
            id = 2,
            name = "过期但用过",
            endDate = "2026-03-31",
            usageCount = 5
        )
        val endsToday = sub(
            id = 3,
            name = "今天到期",
            endDate = "2026-04-01"
        )
        val endsLater = sub(
            id = 4,
            name = "以后到期",
            purchaseDate = "2026-02-01",
            endDate = "2026-05-01"
        )

        val text = unusedSubscriptions(listOf(expiredYesterday, expiredWithUsage, endsToday, endsLater), today)

        assertTrue(text.startsWith("至少 30 天无使用记录的订阅共 2 项\n"))
        assertTrue(text.indexOf("今天到期") < text.indexOf("以后到期"))
        assertTrue(text.contains("已 90 天无使用记录"))
        assertTrue(text.contains("已 59 天无使用记录"))
        assertFalse(text.contains("昨天已过期"))
        assertFalse(text.contains("过期但用过"))
        assertFalse(text.contains("另有"))
    }

    @Test
    fun durableAssetsAndEndedSubscriptionsAreIgnoredWhilePausedOnesRemainEligible() {
        val retired = sub(id = 1, name = "已退役订阅", status = AmortizationStatus.RETIRED)
        val sold = sub(id = 2, name = "已售订阅", status = AmortizationStatus.SOLD)
        val durable = sub(
            id = 3,
            name = "耐用电脑",
            itemType = AmortizationItemType.DURABLE_ASSET,
            purchaseDate = "2024-01-01"
        )
        val paused = sub(
            id = 4,
            name = "暂停但未结束",
            status = AmortizationStatus.IDLE,
            purchaseDate = "2026-01-01"
        )

        val text = unusedSubscriptions(listOf(retired, sold, durable, paused), today)

        assertEquals(
            "至少 30 天无使用记录的订阅共 1 项\n" +
                "- 暂停但未结束：¥15，购买于 2026-01-01，已 90 天无使用记录。",
            text
        )
        assertFalse(text.contains("已退役订阅"))
        assertFalse(text.contains("已售订阅"))
        assertFalse(text.contains("耐用电脑"))
    }

    @Test
    fun usedSubscriptionIsReportedAsUnknownLastUseTimeNotAsLongUnused() {
        val used = sub(
            id = 1,
            name = "常用软件",
            purchaseDate = "2025-01-01",
            usageCount = 8
        )

        val text = unusedSubscriptions(listOf(used), today)

        assertEquals(
            "未发现至少 30 天无使用记录的订阅。\n" +
                "另有 1 项订阅有使用记录，但未保存最后使用时间，无法判断是否很久未用。",
            text
        )
        assertFalse(text.contains("常用软件"))
        assertFalse(text.contains("最后使用于"))
    }

    @Test
    fun invalidOrFuturePurchaseTimeIsUnknownAndNeverCountedAsOld() {
        val zeroMillis = sub(id = 1, name = "零时间订阅", purchaseAtMillis = 0L)
        val negativeMillis = sub(id = 2, name = "负时间订阅", purchaseAtMillis = -86_400_000L)
        val future = sub(id = 3, name = "未来购买订阅", purchaseDate = "2026-04-02")

        val text = unusedSubscriptions(listOf(zeroMillis, negativeMillis, future), today)

        assertEquals(
            "未发现至少 30 天无使用记录的订阅。\n" +
                "另有 3 项订阅购买时间未知或晚于今天，无法判断是否很久未用。",
            text
        )
        assertFalse(text.contains("零时间订阅"))
        assertFalse(text.contains("负时间订阅"))
        assertFalse(text.contains("未来购买订阅"))
    }

    @Test
    fun emptyOrOnlyIgnoredItemsReturnNoCandidateAndNoUnknownHint() {
        val expected = "未发现至少 30 天无使用记录的订阅。"
        assertEquals(expected, unusedSubscriptions(emptyList(), today))
        assertEquals(
            expected,
            unusedSubscriptions(
                listOf(
                    sub(id = 1, name = "电脑", itemType = AmortizationItemType.DURABLE_ASSET),
                    sub(id = 2, name = "已退役", status = AmortizationStatus.RETIRED)
                ),
                today
            )
        )
    }

    @Test
    fun nonPositiveUsageCountIsTreatedAsNoUsageRecord() {
        val corrupted = sub(
            id = 1,
            name = "负数记录",
            purchaseDate = "2026-01-01",
            usageCount = -2
        )

        assertEquals(
            "至少 30 天无使用记录的订阅共 1 项\n" +
                "- 负数记录：¥15，购买于 2026-01-01，已 90 天无使用记录。",
            unusedSubscriptions(listOf(corrupted), today)
        )
    }

    @Test
    fun candidatesSortByDaysThenNameWithAccountAndPriceFormattedDeterministically() {
        val beta = sub(
            id = 2,
            name = "Beta",
            purchaseDate = "2026-01-01",
            priceCents = 2_500,
            accountLabel = "工作号"
        )
        val alpha = sub(id = 1, name = "Alpha", purchaseDate = "2026-02-01", priceCents = 12_000)
        val tieB = sub(id = 4, name = "TieB", purchaseDate = "2026-02-01", priceCents = 100)
        val tieA = sub(id = 3, name = "TieA", purchaseDate = "2026-02-01", priceCents = 100)
        val expected = "至少 30 天无使用记录的订阅共 4 项\n" +
            "- Beta（工作号）：¥25，购买于 2026-01-01，已 90 天无使用记录。\n" +
            "- Alpha：¥120，购买于 2026-02-01，已 59 天无使用记录。\n" +
            "- TieA：¥1，购买于 2026-02-01，已 59 天无使用记录。\n" +
            "- TieB：¥1，购买于 2026-02-01，已 59 天无使用记录。"

        assertEquals(expected, unusedSubscriptions(listOf(alpha, tieB, beta, tieA), today))
        assertEquals(expected, unusedSubscriptions(listOf(tieA, beta, alpha, tieB), today))
    }
}

package com.tuanji.bookkeeping.engine.bookkeeping

import com.tuanji.bookkeeping.core.model.Direction
import com.tuanji.bookkeeping.core.model.DraftId
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.EvidenceSource
import com.tuanji.bookkeeping.core.model.FieldEvidence
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.core.model.TransactionDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class A06TextParserTest {

    private val refDate = LocalDate.of(2026, 12, 19)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val refMillis = millisOf(LocalDateTime.of(2026, 12, 19, 15, 30))
    private val dayMillis = 86_400_000L

    private fun millisOf(dateTime: LocalDateTime): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    private fun input(
        text: String,
        date: LocalDate = refDate,
        millis: Long = refMillis,
        zoneId: String = "Asia/Shanghai",
        defaultDirection: Direction? = null
    ): ParseInput = ParseInput(
        text = text,
        referenceDate = date,
        referenceTimeMillis = millis,
        zoneId = zoneId,
        defaultDirection = defaultDirection
    )

    private fun baseDraft(): TransactionDraft = TransactionDraft(
        draftId = DraftId("draft-a06"),
        revision = 2,
        source = DraftSource.AI_TEXT,
        status = DraftStatus.NEEDS_REVIEW,
        occurredAt = DraftTime.dateOnly(refDate, "Asia/Shanghai")
    )

    @Test
    fun compactStarterEntriesSplitWithoutSplittingPriceOrPaymentCandidates() {
        val result = BookkeepingTextParser.parse(input("午餐28 咖啡19"))
        assertEquals(listOf(2800L, 1900L), result.segments.map { it.amountCents })
        assertEquals(listOf("早餐12.50", "地铁4元"), TextSegmenter.split("早餐12.50  地铁4元"))
        assertEquals(listOf("面条18", "奶茶15"), TextSegmenter.split("面条18 奶茶15"))
        for (text in listOf("午餐28 实付19", "原价28 优惠9", "午餐28 19", "咖啡28 退款19", "午餐28 运费2")) {
            assertEquals(listOf(text), TextSegmenter.split(text))
        }
    }

    @Test
    fun t03_priceCompositionStaysOneSegmentWithRoles() {
        val text = "原价100元，优惠20元，实付80元"
        assertEquals(1, TextSegmenter.split(text).size)

        val extracted = AmountExtractor.extract(text)
        assertEquals(10_000L, extracted.first { it.role == AmountRole.ORIGINAL_PRICE }.cents)
        assertEquals(2_000L, extracted.first { it.role == AmountRole.DISCOUNT }.cents)
        assertEquals(8_000L, extracted.first { it.role == AmountRole.ACTUAL_PAID }.cents)
        assertTrue(extracted.none { it.conflict })

        val output = BookkeepingTextParser.parse(input(text))
        assertEquals(ParseIntent.CREATE, output.intent)
        assertEquals(1, output.segments.size)
        assertEquals(8_000L, output.segments.first().amountCents)
        assertEquals(refDate, output.segments.first().occurredAt)
        assertTrue(output.warnings.none { it.contains("多个不同") })
    }

    @Test
    fun discountRateClauseWithCommaStaysInPriceComposition() {
        val commaSeparated = "星河汽水标价40元，打8折，实付32.0元"
        assertEquals(listOf(commaSeparated), TextSegmenter.split(commaSeparated))
        val output = BookkeepingTextParser.parse(input(commaSeparated))
        assertEquals(1, output.segments.size)
        assertEquals(3_200L, output.segments.single().amountCents)
        assertEquals(4_000L, output.amounts.first { it.role == AmountRole.ORIGINAL_PRICE }.cents)
        assertEquals(800L, output.amounts.first { it.role == AmountRole.DISCOUNT }.cents)
        assertEquals(3_200L, output.amounts.first { it.role == AmountRole.ACTUAL_PAID }.cents)

        val fullWidthComma = BookkeepingTextParser.parse(input("星河汽水标价40元,打8折,实付32.0元"))
        assertEquals(1, fullWidthComma.segments.size)
        assertEquals(3_200L, fullWidthComma.segments.single().amountCents)
    }

    @Test
    fun discountAndMultiPurchaseClausesKeepTheirBoundaries() {
        val fullReduction = BookkeepingTextParser.parse(input("原价40元，满减8元，实付32元"))
        assertEquals(1, fullReduction.segments.size)
        assertEquals(3_200L, fullReduction.segments.single().amountCents)

        val multiplePurchases = BookkeepingTextParser.parse(input("汽水40元，打8折，午餐30元"))
        assertEquals(2, multiplePurchases.segments.size)
        assertEquals(listOf(4_000L, 3_000L), multiplePurchases.segments.map { it.amountCents })

        val noDiscount = BookkeepingTextParser.parse(input("咖啡20元，午餐30元"))
        assertEquals(2, noDiscount.segments.size)
        assertEquals(listOf(2_000L, 3_000L), noDiscount.segments.map { it.amountCents })
    }

    @Test
    fun t03_thousandsSeparator() {
        val output = BookkeepingTextParser.parse(input("房租1,200元"))
        assertEquals(1, output.segments.size)
        assertEquals(120_000L, output.segments.first().amountCents)

        val cents = AmountExtractor.extract("1,234.56").single().cents
        assertEquals(123_456L, cents)
    }

    @Test
    fun t03_chineseNumerals() {
        val output = BookkeepingTextParser.parse(input("中午三十八块五"))
        assertEquals(1, output.segments.size)
        assertEquals(3_850L, output.segments.first().amountCents)

        assertEquals(12_000L, AmountExtractor.extract("一百二十元").single().cents)
        assertEquals(250L, AmountExtractor.extract("两块五").single().cents)
        assertEquals(1_500L, AmountExtractor.extract("十五元").single().cents)
        assertEquals(2_000L, AmountExtractor.extract("二十").single().cents)
    }

    @Test
    fun t03_twoSentencesKeepIndependentDatesAndAmounts() {
        val text = "昨天午饭25，今天地铁4"
        assertEquals(2, TextSegmenter.split(text).size)

        val output = BookkeepingTextParser.parse(input(text))
        assertEquals(ParseIntent.CREATE, output.intent)
        assertEquals(2, output.segments.size)
        assertEquals(LocalDate.of(2026, 12, 18), output.segments[0].occurredAt)
        assertEquals(2_500L, output.segments[0].amountCents)
        assertEquals(LocalDate.of(2026, 12, 19), output.segments[1].occurredAt)
        assertEquals(400L, output.segments[1].amountCents)
        assertEquals(LocalDate.of(2026, 12, 18), output.occurredAt)
        assertEquals(TimePrecision.DATE_ONLY, output.precision)
    }

    @Test
    fun t03_monthDayUsesReferenceYear() {
        val output = BookkeepingTextParser.parse(input("12月3日打车45元"))
        assertEquals(1, output.segments.size)
        assertEquals(LocalDate.of(2026, 12, 3), output.segments.first().occurredAt)
        assertEquals(4_500L, output.segments.first().amountCents)
    }

    @Test
    fun segmenter_handlesAdditionalSeparatorsAndMergesPriceClauses() {
        assertEquals(listOf("午饭25", "打车15"), TextSegmenter.split("午饭25另外打车15"))
        assertEquals(listOf("午饭25", "地铁4"), TextSegmenter.split("午饭25，还有地铁4"))
        assertEquals(listOf("原价100元，优惠20元，实付80元"), TextSegmenter.split("原价100元，优惠20元，实付80元"))
        assertTrue(TextSegmenter.split("  ，； ") .isEmpty())
    }

    @Test
    fun quantity_isNotUsedAsActualPaid() {
        val text = "买了2杯奶茶花了36"
        val amounts = AmountExtractor.extract(text)
        assertEquals(AmountRole.QUANTITY, amounts.first { it.cents == 200L }.role)
        assertEquals(3_600L, amounts.first { it.role == AmountRole.ACTUAL_PAID && it.cents == 3_600L }.cents)

        val output = BookkeepingTextParser.parse(input(text))
        assertEquals(1, output.segments.size)
        assertEquals(3_600L, output.segments.first().amountCents)
    }

    @Test
    fun time_parseExplicitMinuteSecondAndEpoch() {
        val minuteOnly = TimeExpressionParser.parseDate("10:30", input("10:30"))
        assertNotNull(minuteOnly)
        assertEquals(TimePrecision.MINUTE, minuteOnly!!.precision)
        assertEquals(refDate, minuteOnly.date)
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 10, 30)),
            minuteOnly.epochMillis
        )

        val withDate = TimeExpressionParser.parseDate("2026-12-18 10:30", input("2026-12-18 10:30"))
        assertNotNull(withDate)
        assertEquals(LocalDate.of(2026, 12, 18), withDate!!.date)
        assertEquals(TimePrecision.MINUTE, withDate.precision)
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 18, 10, 30)),
            withDate.epochMillis
        )

        val withSecond = TimeExpressionParser.parseDate("2026-12-18 10:30:15", input("2026-12-18 10:30:15"))
        assertNotNull(withSecond)
        assertEquals(TimePrecision.SECOND, withSecond!!.precision)

        val dateOnly = TimeExpressionParser.parseDate("2026-12-18", input("2026-12-18"))
        assertNotNull(dateOnly)
        assertEquals(TimePrecision.DATE_ONLY, dateOnly!!.precision)
        assertNull(dateOnly.epochMillis)

        val parsed = BookkeepingTextParser.parse(input("2026-12-18 10:30 打车45元"))
        assertEquals(1, parsed.segments.size)
        assertEquals(TimePrecision.MINUTE, parsed.segments.first().precision)
        assertEquals(4_500L, parsed.segments.first().amountCents)
        val draft = BookkeepingTextParser.toDraft(parsed, baseDraft())
        assertEquals(TimePrecision.MINUTE, draft.occurredAt.precision)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 18, 10, 30)), draft.occurredAt.epochMillis)
        assertEquals(LocalDate.of(2026, 12, 18), draft.occurredAt.localDate)
    }

    @Test
    fun orderNumberIsNotParsedAsAmount() {
        val onlyOrder = AmountExtractor.extract("订单号 2026121900012345")
        assertTrue(onlyOrder.isEmpty())

        val output = BookkeepingTextParser.parse(input("订单号 2026121900012345 买咖啡花了18元"))
        assertEquals(1, output.segments.size)
        assertEquals(1_800L, output.segments.first().amountCents)
        assertEquals(listOf("18"), output.amounts.filter { it.cents != null }.map { it.rawText })
    }

    @Test
    fun dateAndModelNumbersDoNotPolluteAmount() {
        val output = BookkeepingTextParser.parse(input("2026年12月18日买咖啡花了18元"))
        assertEquals(1, output.segments.size)
        assertEquals(LocalDate.of(2026, 12, 18), output.segments.first().occurredAt)
        assertEquals(1_800L, output.segments.first().amountCents)
        assertTrue(output.amounts.none { it.rawText == "2026" || it.rawText == "12" || it.rawText == "18日" })

        val model = AmountExtractor.extract("买iPhone 15花了5999")
        assertEquals(listOf(599_900L), model.mapNotNull { it.cents })
        val modelOutput = BookkeepingTextParser.parse(input("买iPhone 15花了5999"))
        assertEquals(599_900L, modelOutput.segments.single().amountCents)
    }

    @Test
    fun crossYearMonthDayFallsBackToPreviousYear() {
        val parsed = TimeExpressionParser.parseDate(
            "12月31日",
            input("12月31日", date = LocalDate.of(2027, 1, 2))
        )
        assertNotNull(parsed)
        assertEquals(LocalDate.of(2026, 12, 31), parsed!!.date)
        assertEquals(TimePrecision.DATE_ONLY, parsed.precision)
        assertNull(parsed.epochMillis)
    }

    @Test
    fun overflowAndTooManyDecimalsReturnNullCentsWithoutCrash() {
        val overflow = AmountExtractor.extract("实付999999999999999999999999元").single()
        assertNull(overflow.cents)
        assertFalse(overflow.precisionOk)
        assertTrue(overflow.rawText.contains("999999"))

        val decimals = AmountExtractor.extract("实付12.345元").single()
        assertNull(decimals.cents)
        assertFalse(decimals.precisionOk)
        assertEquals("12.345", decimals.rawText)

        val output = BookkeepingTextParser.parse(input("实付12.345元"))
        assertEquals(ParseIntent.CREATE, output.intent)
        assertEquals(1, output.segments.size)
        assertNull(output.segments.first().amountCents)
        assertTrue(output.warnings.isNotEmpty())
    }

    @Test
    fun conflictingActualPaidAmountsAreFlaggedAndNeverSilentlyChosen() {
        val extracted = AmountExtractor.extract("实付80元支付90元")
            .filter { it.role == AmountRole.ACTUAL_PAID }
        assertEquals(2, extracted.size)
        assertTrue(extracted.all { it.conflict })
        assertEquals(setOf(8_000L, 9_000L), extracted.mapNotNull { it.cents }.toSet())

        val output = BookkeepingTextParser.parse(input("实付80元支付90元"))
        assertEquals(1, output.segments.size)
        assertNull(output.segments.first().amountCents)
        assertTrue(output.amounts.any { it.conflict })
        assertTrue(output.warnings.any { it.contains("多个不同") })
        assertTrue(output.toDraftEvidence().conflict)
        assertNull(output.toDraftEvidence().value)

        val draft = BookkeepingTextParser.toDraft(output, baseDraft())
        assertTrue(draft.amountCents.conflict)
        assertNull(draft.amountCents.value)
    }

    @Test
    fun missingActualPaidKeepsRolesAndWarnsInsteadOfPickingMax() {
        val output = BookkeepingTextParser.parse(input("原价100元，优惠20元"))
        assertEquals(1, output.segments.size)
        assertNull(output.segments.first().amountCents)
        assertEquals(10_000L, output.amounts.first { it.role == AmountRole.ORIGINAL_PRICE }.cents)
        assertEquals(2_000L, output.amounts.first { it.role == AmountRole.DISCOUNT }.cents)
        assertTrue(output.warnings.any { it.contains("缺少实付") })
        assertNull(output.toDraftEvidence().value)
    }

    @Test
    fun intentClassifierSeparatesQueryUpdateRefundCreateUnknown() {
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("昨天花了多少"))
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("上周呢"))
        assertEquals(ParseIntent.UPDATE, IntentClassifier.classify("不对，是支付宝"))
        assertEquals(ParseIntent.REFUND, IntentClassifier.classify("退款80元"))
        assertEquals(ParseIntent.CREATE, IntentClassifier.classify("午饭25"))
        assertEquals(ParseIntent.UNKNOWN, IntentClassifier.classify("喝咖啡"))

        val query = BookkeepingTextParser.parse(input("昨天花了多少"))
        assertEquals(ParseIntent.QUERY, query.intent)
        assertTrue(query.segments.isEmpty())
        assertTrue(query.warnings.isNotEmpty())

        val followUp = BookkeepingTextParser.parse(input("上周呢"))
        assertEquals(ParseIntent.QUERY, followUp.intent)
        assertTrue(followUp.segments.isEmpty())

        val update = BookkeepingTextParser.parse(input("不对，是支付宝"))
        assertEquals(ParseIntent.UPDATE, update.intent)
        assertTrue(update.segments.isEmpty())

        val refund = BookkeepingTextParser.parse(input("退款80元"))
        assertEquals(ParseIntent.REFUND, refund.intent)
        assertTrue(refund.segments.isEmpty())
    }

    @Test
    fun queryWindowYesterdayAndLastWeekBoundaries() {
        val yesterday = TimeExpressionParser.queryWindow("昨天花了多少", refMillis, "Asia/Shanghai")
        assertNotNull(yesterday)
        assertEquals("昨天", yesterday!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 18, 0, 0)), yesterday.startMillis)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 18, 23, 59, 59, 999_000_000)), yesterday.endMillis)

        val lastWeek = TimeExpressionParser.queryWindow("上周呢", refMillis, "Asia/Shanghai")
        assertNotNull(lastWeek)
        assertEquals("上周", lastWeek!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 7, 0, 0)), lastWeek.startMillis)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 13, 23, 59, 59, 999_000_000)), lastWeek.endMillis)

        val today = TimeExpressionParser.queryWindow("今天花了多少", refMillis, "Asia/Shanghai")
        assertEquals("今日", today!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 19, 0, 0)), today.startMillis)
        assertEquals(refMillis, today.endMillis)

        val thisWeek = TimeExpressionParser.queryWindow("本周支出", refMillis, "Asia/Shanghai")
        assertEquals("本周", thisWeek!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 14, 0, 0)), thisWeek.startMillis)
        assertEquals(refMillis, thisWeek.endMillis)

        val recent = TimeExpressionParser.queryWindow("最近7天复盘", refMillis, "Asia/Shanghai")
        assertEquals("近 7 天", recent!!.title)
        assertEquals(refMillis - 7 * dayMillis, recent.startMillis)
        assertEquals(refMillis, recent.endMillis)

        val lastMonth = TimeExpressionParser.queryWindow("上个月统计", refMillis, "Asia/Shanghai")
        assertEquals("2026年11月（上月）", lastMonth!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 11, 1, 0, 0)), lastMonth.startMillis)
        assertEquals(millisOf(LocalDateTime.of(2026, 11, 30, 23, 59, 59, 999_000_000)), lastMonth.endMillis)

        val thisMonth = TimeExpressionParser.queryWindow("本月账单", refMillis, "Asia/Shanghai")
        assertEquals("2026年12月（本月）", thisMonth!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 1, 0, 0)), thisMonth.startMillis)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 31, 23, 59, 59, 999_000_000)), thisMonth.endMillis)

        val thisYear = TimeExpressionParser.queryWindow("今年分析", refMillis, "Asia/Shanghai")
        assertEquals("2026年至今", thisYear!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 1, 1, 0, 0)), thisYear.startMillis)
        assertEquals(refMillis, thisYear.endMillis)

        val lastYear = TimeExpressionParser.queryWindow("去年", refMillis, "Asia/Shanghai")
        assertEquals("去年", lastYear!!.title)
        assertEquals(millisOf(LocalDateTime.of(2025, 1, 1, 0, 0)), lastYear.startMillis)
        assertEquals(millisOf(LocalDateTime.of(2025, 12, 31, 23, 59, 59, 999_000_000)), lastYear.endMillis)

        val all = TimeExpressionParser.queryWindow("全部账本", refMillis, "Asia/Shanghai")
        assertEquals("全部历史记录", all!!.title)
        assertEquals(0L, all.startMillis)
        assertEquals(refMillis, all.endMillis)

        assertNull(TimeExpressionParser.queryWindow("午饭25", refMillis, "Asia/Shanghai"))
    }

    @Test
    fun directionInferenceIncomeExcludedAndDefault() {
        val income = BookkeepingTextParser.parse(input("工资5000"))
        assertEquals(ParseIntent.CREATE, income.intent)
        assertEquals(Direction.INCOME, income.direction.value)
        assertEquals(EvidenceSource.GENERIC_RULE, income.direction.source)
        assertEquals(Direction.INCOME, income.segments.first().direction)

        val expense = BookkeepingTextParser.parse(input("午饭25"))
        assertEquals(Direction.EXPENSE, expense.direction.value)
        assertEquals(EvidenceSource.GENERIC_RULE, expense.direction.source)

        val defaultIncome = BookkeepingTextParser.parse(input("午饭25", defaultDirection = Direction.INCOME))
        assertEquals(Direction.INCOME, defaultIncome.direction.value)

        val excluded = BookkeepingTextParser.parse(input("还款1000元"))
        assertEquals(ParseIntent.CREATE, excluded.intent)
        assertNull(excluded.direction.value)
        assertEquals(EvidenceSource.GENERIC_RULE, excluded.direction.source)
        assertNull(excluded.segments.first().direction)
        assertTrue(excluded.warnings.any { it.contains("不计收支") })
    }

    @Test
    fun paymentMethodClauseIsMergedAsSupplementWithoutWarning() {
        val text = "和饭搭子在美团吃海底捞花了268元，用花呗付的"
        val output = BookkeepingTextParser.parse(input(text))
        assertEquals(ParseIntent.CREATE, output.intent)
        assertEquals(1, output.segments.size)
        assertEquals(26_800L, output.segments[0].amountCents)
        assertTrue(output.segments[0].text.contains("用花呗付的"))
        assertTrue(output.warnings.none { it.contains("缺少实付金额") })
    }

    @Test
    fun leadingDateOnlyClauseMergesIntoFollowingAmountClause() {
        val output = BookkeepingTextParser.parse(input("昨天午饭，25元"))
        assertEquals(ParseIntent.CREATE, output.intent)
        assertEquals(1, output.segments.size)
        assertEquals(LocalDate.of(2026, 12, 18), output.segments[0].occurredAt)
        assertEquals(2_500L, output.segments[0].amountCents)
        assertTrue(output.warnings.none { it.contains("缺少实付金额") })
    }

    @Test
    fun rootTypeKeyMatchesExcludedAndNormalDirections() {
        val excludedInput = ParseInput(
            text = "还信用卡2500元",
            referenceDate = LocalDate.of(2026, 12, 19),
            referenceTimeMillis = 1L
        )
        val excluded = BookkeepingTextParser.parse(excludedInput)
        assertEquals(ParseIntent.CREATE, excluded.intent)
        assertEquals(1, excluded.segments.size)
        assertEquals("EXCLUDED", excluded.segments[0].rootType)
        assertEquals("EXCLUDED", excluded.rootType)
        assertEquals(250_000L, excluded.segments[0].amountCents)
        assertEquals(250_000L, excluded.amounts.first { it.role == AmountRole.ACTUAL_PAID }.cents)
        assertNull(excluded.segments[0].direction)
        assertNull(excluded.direction.value)

        val expense = BookkeepingTextParser.parse(input("昨天午饭25"))
        assertEquals("EXPENSE", expense.segments[0].rootType)
        assertEquals("EXPENSE", expense.rootType)
        assertEquals(Direction.EXPENSE, expense.direction.value)

        val income = BookkeepingTextParser.parse(input("工资5000"))
        assertEquals("INCOME", income.segments[0].rootType)
        assertEquals("INCOME", income.rootType)
        assertEquals(Direction.INCOME, income.direction.value)
    }

    @Test
    fun toDraft_preservesExplicitFieldsAndDraftIdentity() {
        val base = baseDraft().copy(
            amountCents = FieldEvidence(1_234L, EvidenceSource.USER_EXPLICIT),
            direction = FieldEvidence(Direction.INCOME, EvidenceSource.USER_EXPLICIT)
        )
        val output = BookkeepingTextParser.parse(input("昨天午饭25"))
        val next = BookkeepingTextParser.toDraft(output, base)
        assertEquals(base.draftId, next.draftId)
        assertEquals(base.revision, next.revision)
        assertEquals(base.status, next.status)
        assertEquals(base.amountCents, next.amountCents)
        assertEquals(base.direction, next.direction)
    }

    @Test
    fun toDraft_fillsGenericEvidenceFromParseWithoutFabricatingMissing() {
        val output = BookkeepingTextParser.parse(input("昨天午饭25"))
        val draft = BookkeepingTextParser.toDraft(output, baseDraft())
        assertEquals(2_500L, draft.amountCents.value)
        assertEquals(EvidenceSource.GENERIC_RULE, draft.amountCents.source)
        assertFalse(draft.amountCents.conflict)
        assertEquals(Direction.EXPENSE, draft.direction.value)
        assertEquals(EvidenceSource.GENERIC_RULE, draft.direction.source)
        assertEquals(DraftRootType.EXPENSE, draft.rootType.value)
        assertEquals(EvidenceSource.GENERIC_RULE, draft.rootType.source)
        assertEquals(LocalDate.of(2026, 12, 18), draft.occurredAt.localDate)
        assertEquals(TimePrecision.DATE_ONLY, draft.occurredAt.precision)
        assertNull(draft.occurredAt.epochMillis)
        assertEquals(baseDraft().status, draft.status)

        val missing = BookkeepingTextParser.parse(input("原价100元，优惠20元"))
        val missingDraft = BookkeepingTextParser.toDraft(missing, baseDraft())
        assertNull(missingDraft.amountCents.value)
    }

    @Test
    fun arabicJiaoFenAfterYuanOrKuai() {
        assertEquals(3_850L, AmountExtractor.extract("午饭38块5").single().cents)
        assertEquals(3_850L, AmountExtractor.extract("38元5角").single().cents)
        assertEquals(3_850L, AmountExtractor.extract("38块5毛").single().cents)
        assertEquals(3_852L, AmountExtractor.extract("38元5角2分").single().cents)

        val parsed = BookkeepingTextParser.parse(input("午饭38块5"))
        assertEquals(1, parsed.segments.size)
        assertEquals(3_850L, parsed.segments.single().amountCents)

        val cups = AmountExtractor.extract("38元5杯")
        assertEquals(listOf(3_800L), cups.filter { it.role == AmountRole.ACTUAL_PAID }.mapNotNull { it.cents })
        assertTrue(cups.any { it.role == AmountRole.QUANTITY })
        val cupsParsed = BookkeepingTextParser.parse(input("38元5杯"))
        assertEquals(1, cupsParsed.segments.size)
        assertEquals(3_800L, cupsParsed.segments.single().amountCents)
        assertTrue(cupsParsed.warnings.none { it.contains("多个不同") })
    }

    @Test
    fun additionalMeasureWordsPreventQuantityAndPriceCollision() {
        val building = BookkeepingTextParser.parse(input("2楼食堂午饭25"))
        assertEquals(1, building.segments.size)
        assertEquals(2_500L, building.segments.single().amountCents)
        assertTrue(building.warnings.none { it.contains("多个不同") })

        val phase = BookkeepingTextParser.parse(input("第2期物业费500"))
        assertEquals(1, phase.segments.size)
        assertEquals(50_000L, phase.segments.single().amountCents)
    }

    @Test
    fun chineseTimeHoursAndPeriodWords() {
        val parsed = BookkeepingTextParser.parse(input("昨天十二点半买咖啡18元"))
        assertEquals(1, parsed.segments.size)
        assertEquals(1_800L, parsed.segments.single().amountCents)
        assertEquals(LocalDate.of(2026, 12, 18), parsed.segments.single().occurredAt)
        assertEquals(TimePrecision.MINUTE, parsed.segments.single().precision)
        val parsedDate = TimeExpressionParser.parseDate("昨天十二点半买咖啡18元", input("昨天十二点半买咖啡18元"))
        assertNotNull(parsedDate)
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 18, 12, 30)),
            parsedDate!!.epochMillis
        )

        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 11, 30)),
            TimeExpressionParser.parseDate("十一点半", input("十一点半"))!!.epochMillis
        )
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 8, 20)),
            TimeExpressionParser.parseDate("八点二十", input("八点二十"))!!.epochMillis
        )
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 23, 0)),
            TimeExpressionParser.parseDate("二十三点", input("二十三点"))!!.epochMillis
        )

        val afternoon = BookkeepingTextParser.parse(input("下午3点买咖啡18元"))
        assertEquals(1, afternoon.segments.size)
        assertEquals(1_800L, afternoon.segments.single().amountCents)
        assertEquals(TimePrecision.MINUTE, afternoon.segments.single().precision)
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 15, 0)),
            TimeExpressionParser.parseDate("下午3点买咖啡18元", input("下午3点买咖啡18元"))!!.epochMillis
        )
    }

    @Test
    fun chineseMonthDayCrossYearAndInvalidDateWarnings() {
        val dec3 = BookkeepingTextParser.parse(input("十二月三日打车45元"))
        assertEquals(1, dec3.segments.size)
        assertEquals(LocalDate.of(2026, 12, 3), dec3.segments.single().occurredAt)
        assertEquals(4_500L, dec3.segments.single().amountCents)

        assertEquals(
            LocalDate.of(2026, 1, 2),
            TimeExpressionParser.parseDate("一月二日", input("一月二日"))!!.date
        )
        assertEquals(
            LocalDate.of(2026, 12, 3),
            TimeExpressionParser.parseDate("十二月三号", input("十二月三号"))!!.date
        )
        assertEquals(
            LocalDate.of(2026, 12, 31),
            TimeExpressionParser.parseDate(
                "十二月三十一日",
                input("十二月三十一日", date = LocalDate.of(2027, 1, 2))
            )!!.date
        )

        val invalid = BookkeepingTextParser.parse(input("2月30日打车45元"))
        assertEquals(1, invalid.segments.size)
        assertNull(invalid.segments.single().occurredAt)
        assertEquals(4_500L, invalid.segments.single().amountCents)
        assertTrue(invalid.warnings.any { it.contains("日期无效") })
        assertTrue(invalid.warnings.none { it.contains("未提及日期") })
        assertNull(invalid.occurredAt)
    }

    @Test
    fun queryWindowSupportsWeekAliasesChineseNumbersAndRecentFallback() {
        val lastWeekAlias = TimeExpressionParser.queryWindow("上个星期支出", refMillis, "Asia/Shanghai")
        assertNotNull(lastWeekAlias)
        assertEquals("上周", lastWeekAlias!!.title)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 7, 0, 0)), lastWeekAlias.startMillis)
        assertEquals(millisOf(LocalDateTime.of(2026, 12, 13, 23, 59, 59, 999_000_000)), lastWeekAlias.endMillis)
        assertEquals("上周", TimeExpressionParser.queryWindow("上星期", refMillis, "Asia/Shanghai")!!.title)
        assertEquals("上周", TimeExpressionParser.queryWindow("上礼拜", refMillis, "Asia/Shanghai")!!.title)

        val twoWeeks = TimeExpressionParser.queryWindow("最近两周", refMillis, "Asia/Shanghai")
        assertNotNull(twoWeeks)
        assertEquals("近 14 天", twoWeeks!!.title)
        assertEquals(refMillis - 14 * dayMillis, twoWeeks.startMillis)
        assertEquals(refMillis, twoWeeks.endMillis)

        val oneMonth = TimeExpressionParser.queryWindow("近一个月", refMillis, "Asia/Shanghai")
        assertNotNull(oneMonth)
        assertEquals("近 30 天", oneMonth!!.title)
        assertEquals(refMillis - 30 * dayMillis, oneMonth.startMillis)

        val oneYear = TimeExpressionParser.queryWindow("最近一年", refMillis, "Asia/Shanghai")
        assertNotNull(oneYear)
        assertEquals("近 365 天", oneYear!!.title)
        assertEquals(refMillis - 365 * dayMillis, oneYear.startMillis)

        val fallback = TimeExpressionParser.queryWindow("最近支出", refMillis, "Asia/Shanghai")
        assertNotNull(fallback)
        assertTrue(fallback!!.title.contains("近 7 天"))
        assertEquals(refMillis - 7 * dayMillis, fallback.startMillis)
        assertEquals(refMillis, fallback.endMillis)
    }

    @Test
    fun intentClassifierPrefersCreateWhenAmountAndSpendVerbExist() {
        assertEquals(ParseIntent.CREATE, IntentClassifier.classify("打印报告花了20元"))
        val report = BookkeepingTextParser.parse(input("打印报告花了20元"))
        assertEquals(ParseIntent.CREATE, report.intent)
        assertEquals(2_000L, report.segments.single().amountCents)

        assertEquals(ParseIntent.CREATE, IntentClassifier.classify("买统计分析书花了45元"))
        val book = BookkeepingTextParser.parse(input("买统计分析书花了45元"))
        assertEquals(ParseIntent.CREATE, book.intent)
        assertEquals(4_500L, book.segments.single().amountCents)

        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("昨天花了多少"))
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("本月消费多少"))
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("上周呢"))
    }

    @Test
    fun lunchWithRefundSentenceStaysCreateAndKeepsLunchSegment() {
        assertEquals(ParseIntent.CREATE, IntentClassifier.classify("午饭25，退款80元"))
        val output = BookkeepingTextParser.parse(input("午饭25，退款80元"))
        assertEquals(ParseIntent.CREATE, output.intent)
        assertEquals(2, output.segments.size)
        assertEquals(2_500L, output.segments[0].amountCents)
        assertNull(output.segments[1].amountCents)
        assertTrue(output.amounts.any { it.role == AmountRole.REFUND && it.cents == 8_000L })
    }

    @Test
    fun unitPriceTimesQuantityAndSummaryTotals() {
        val unit = BookkeepingTextParser.parse(input("单价20元，数量3"))
        assertEquals(1, unit.segments.size)
        assertEquals(6_000L, unit.segments.single().amountCents)
        assertTrue(unit.amounts.any { it.role == AmountRole.ACTUAL_PAID && it.cents == 6_000L })
        assertTrue(unit.warnings.any { it.contains("按单价×数量计算") && it.contains("2000×3=6000") })
        assertTrue(unit.warnings.none { it.contains("缺少实付金额") })

        val merged = BookkeepingTextParser.parse(input("买了2杯奶茶，花了36元"))
        assertEquals(1, merged.segments.size)
        assertEquals(3_600L, merged.segments.single().amountCents)
        assertTrue(merged.segments.single().text.contains("奶茶"))
        assertTrue(merged.warnings.none { it.contains("缺少实付金额") })

        val splitSummary = TextSegmenter.split("午饭25，晚饭30，一共55")
        assertEquals(3, splitSummary.size)
        assertEquals("一共55", splitSummary.last())

        val consistent = BookkeepingTextParser.parse(input("午饭25，晚饭30，一共55"))
        assertEquals(2, consistent.segments.size)
        assertEquals(listOf(2_500L, 3_000L), consistent.segments.map { it.amountCents })
        assertTrue(consistent.warnings.any { it.contains("合计校验一致") })
        assertTrue(consistent.warnings.none { it.contains("合计不一致") })

        val inconsistent = BookkeepingTextParser.parse(input("午饭25，晚饭30，总共60"))
        assertEquals(2, inconsistent.segments.size)
        assertTrue(inconsistent.warnings.any { it.contains("合计不一致") })
        assertTrue(inconsistent.amounts.none { it.cents == 6_000L })

        val bareSummary = BookkeepingTextParser.parse(input("午饭25，共25"))
        assertEquals(1, bareSummary.segments.size)
        assertEquals(2_500L, bareSummary.segments.single().amountCents)
        assertTrue(bareSummary.warnings.any { it.contains("合计校验一致") })
    }

    @Test
    fun chineseBigNumbersAndColloquialHundredTwo() {
        assertEquals(12_000_000_000L, AmountExtractor.extract("一亿二千万").single().cents)
        assertEquals(1_200_000L, AmountExtractor.extract("一万二千").single().cents)
        assertEquals(12_000L, AmountExtractor.extract("一百二十").single().cents)
        assertEquals(10_200L, AmountExtractor.extract("一百二").single().cents)
    }

    @Test
    fun bareGongDoesNotMergeOrActAsActualClue() {
        val sharedBike = BookkeepingTextParser.parse(input("午饭25，共享单车3元"))
        assertEquals(2, sharedBike.segments.size)
        assertEquals(listOf(2_500L, 300L), sharedBike.segments.map { it.amountCents })
        assertEquals(2_500L, sharedBike.amounts.first { it.cents == 2_500L }.cents)
        assertEquals(AmountRole.ACTUAL_PAID, sharedBike.amounts.first { it.cents == 300L }.role)

        val bus = BookkeepingTextParser.parse(input("午饭25，公共汽车4元"))
        assertEquals(2, bus.segments.size)
        assertEquals(listOf(2_500L, 400L), bus.segments.map { it.amountCents })

        val price = BookkeepingTextParser.parse(input("原价100元，优惠20元，实付80元"))
        assertEquals(1, price.segments.size)
        assertEquals(8_000L, price.segments.single().amountCents)
    }

    @Test
    fun compositionWithTotalUsesTotalAsActualPaid() {
        val withDiscount = BookkeepingTextParser.parse(input("原价100元，优惠20元，一共80元"))
        assertEquals(1, withDiscount.segments.size)
        assertEquals(8_000L, withDiscount.segments.single().amountCents)
        assertTrue(withDiscount.warnings.none { it.contains("合计不一致") })
        assertEquals(10_000L, withDiscount.amounts.first { it.role == AmountRole.ORIGINAL_PRICE }.cents)
        assertEquals(2_000L, withDiscount.amounts.first { it.role == AmountRole.DISCOUNT }.cents)
        assertEquals(8_000L, withDiscount.amounts.first { it.role == AmountRole.ACTUAL_PAID }.cents)

        val originalOnly = BookkeepingTextParser.parse(input("原价100元，一共80元"))
        assertEquals(1, originalOnly.segments.size)
        assertEquals(8_000L, originalOnly.segments.single().amountCents)
        assertTrue(originalOnly.warnings.none { it.contains("合计不一致") })
    }

    @Test
    fun intentClassifierNoVerbReportWordsStillCreate() {
        assertEquals(ParseIntent.CREATE, IntentClassifier.classify("打印报告20元"))
        val report = BookkeepingTextParser.parse(input("打印报告20元"))
        assertEquals(ParseIntent.CREATE, report.intent)
        assertEquals(2_000L, report.segments.single().amountCents)

        assertEquals(ParseIntent.CREATE, IntentClassifier.classify("统计分析书45元"))
        val book = BookkeepingTextParser.parse(input("统计分析书45元"))
        assertEquals(ParseIntent.CREATE, book.intent)
        assertEquals(4_500L, book.segments.single().amountCents)

        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("这个月统计多少"))
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("帮我分析昨天午饭25"))
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("昨天花了多少"))
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("上周呢"))
    }

    @Test
    fun arabicJiaoFenDirectCombinations() {
        assertEquals(52L, AmountExtractor.extract("5角2分").single().cents)
        assertEquals(52L, AmountExtractor.extract("5毛2").single().cents)
        assertEquals(3_852L, AmountExtractor.extract("38块5毛2").single().cents)
        assertEquals(3_852L, AmountExtractor.extract("38元5角2分").single().cents)
        assertEquals(3_850L, AmountExtractor.extract("38块5").single().cents)
        assertEquals(3_800L, AmountExtractor.extract("38元5杯").first { it.role == AmountRole.ACTUAL_PAID }.cents)
    }

    @Test
    fun chineseCurrencyKeepsFollowingMeasureWordAsQuantity() {
        val cups = BookkeepingTextParser.parse(input("三十八块五杯"))
        assertEquals(1, cups.segments.size)
        assertEquals(3_800L, cups.segments.single().amountCents)
        assertEquals(AmountRole.QUANTITY, cups.amounts.first { it.role == AmountRole.QUANTITY }.role)

        val pieces = BookkeepingTextParser.parse(input("三十八块五个"))
        assertEquals(1, pieces.segments.size)
        assertEquals(3_800L, pieces.segments.single().amountCents)

        val two = BookkeepingTextParser.parse(input("两块五个"))
        assertEquals(1, two.segments.size)
        assertEquals(200L, two.segments.single().amountCents)

        assertEquals(3_850L, AmountExtractor.extract("三十八块五").single().cents)
    }

    @Test
    fun periodWordScopeAndEveningTwelve() {
        val threeOClock = TimeExpressionParser.parseDate("3点开会晚上吃饭花了20元", input("3点开会晚上吃饭花了20元"))
        assertNotNull(threeOClock)
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 3, 0)),
            threeOClock!!.epochMillis
        )
        assertEquals(TimePrecision.MINUTE, threeOClock.precision)
        val amount = BookkeepingTextParser.parse(input("3点开会晚上吃饭花了20元"))
        assertEquals(2_000L, amount.segments.single().amountCents)

        val midnight = TimeExpressionParser.parseDate("晚上12点", input("晚上12点"))
        assertNotNull(midnight)
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 0, 0)),
            midnight!!.epochMillis
        )
        val half = TimeExpressionParser.parseDate("晚上十二点半", input("晚上十二点半"))
        assertNotNull(half)
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 0, 30)),
            half!!.epochMillis
        )
        assertEquals(
            millisOf(LocalDateTime.of(2026, 12, 19, 15, 0)),
            TimeExpressionParser.parseDate("下午3点", input("下午3点"))!!.epochMillis
        )
    }
}

package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class QueryTermsTest {
    private val date = LocalDate.of(2026, 1, 2)
    private val now = date.atTime(12, 0).atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
    private val catalog = DialogueCatalog(
        accounts = listOf(CatalogAccount(1, "蚂蚁花呗", "支付宝"), CatalogAccount(2, "微信零钱"),
            CatalogAccount(3, "微信零钱通"), CatalogAccount(4, "招商银行储蓄卡"), CatalogAccount(5, "招行信用卡"),
            CatalogAccount(6, "支付宝余额"), CatalogAccount(7, "旧花呗", archived = true)),
        platforms = listOf(CatalogPlatform(10, "美团"), CatalogPlatform(11, "微信/支付宝直转")),
        categories = listOf(CatalogCategory(21, "EXPENSE", 20, "奶茶咖啡"),
            CatalogCategory(22, "EXPENSE", 23, "加油停车"), CatalogCategory(20, "EXPENSE", null, "餐饮美食"),
            CatalogCategory(24, "EXPENSE", 25, "日用百货"))
    )
    private val t9Catalog = DialogueCatalog(
        categories = listOf(
            CatalogCategory(100, "EXPENSE", null, "通讯数码"),
            CatalogCategory(101, "EXPENSE", 100, "话费"),
            CatalogCategory(102, "EXPENSE", 100, "数码产品"),
            CatalogCategory(103, "EXPENSE", 100, "AI工具"),
            CatalogCategory(110, "EXPENSE", null, "餐饮食品"),
            CatalogCategory(111, "EXPENSE", 110, "饭店"),
            CatalogCategory(112, "EXPENSE", 110, "饮品"),
            CatalogCategory(120, "INCOME", null, "职业收入"),
            CatalogCategory(121, "INCOME", 120, "工资收入")
        )
    )
    private fun ask(text: String, state: ConversationState = ConversationState()) =
        DialogueEngine.handle(DialogueInput(text, date, now), catalog, state)

    @Test fun nonMonetaryDashesLeaveTheActualPaymentForBookkeeping() {
        val entries = mapOf("7-11 28" to 2800L, "昨天在7-11 28" to 2800L, "12-25 午饭 28" to 2800L,
            "2-3点打车花了30" to 3000L, "3-201室水费50" to 5000L)
        for ((text, cents) in entries) {
            assertEquals(text, ParseIntent.CREATE, IntentClassifier.classify(text))
            val result = ask(text)
            assertEquals(text, DialogueAction.CREATE_DRAFTS, result.action)
            assertEquals(text, cents, result.drafts.single().amountCents)
        }
        assertEquals("2025-12-25", ask("12-25 午饭 28").drafts.single().occurredDate)
        assertEquals("2026-01-01", ask("昨天在7-11 28").drafts.single().occurredDate)
        assertEquals("7-11", ask("7-11 28").drafts.single().merchant)
        assertTrue(ask("2-3点打车花了30").drafts.single().occurredTime.isBlank())
    }

    @Test fun groupingAndScaleArePartOfTheBoundNotAnotherPayment() {
        val limits = mapOf(
            "上月支出1,000元以上" to (100000L to null), "上月支出1万元以上" to (1000000L to null),
            "超过1,000元" to (100001L to null), "上月收入低于 1.25 万元" to (null to 1249999L),
            "上月支出 2 千块以内" to (null to 200000L), "1,000.01元以上、2.5千元以下" to (100001L to 250000L),
            "上月支出1，250.50块以上" to (125050L to null),
            "上月支出1,000元以上，2万元以内" to (100000L to 2000000L),
            "上月支出50以上 100以内" to (5000L to 10000L),
            "超过1,000元，2万元以内" to (100001L to 2000000L))
        for ((text, limitsInCents) in limits) {
            assertEquals(text, ParseIntent.QUERY, IntentClassifier.classify(text))
            val answer = ask(text)
            assertTrue(text, answer.drafts.isEmpty())
            val amount = checkNotNull(answer.query?.focus?.amount) { text }
            assertEquals(text, limitsInCents, amount.min to amount.max)
        }
        for (text in listOf("上月支出1,00元以上", "上月支出1, 000元以上", "上月支出1 000元以上",
            "上月支出1,,000元以上", "上月支出1万 2千元以上", "超过1, 000元", "超过1 000元", "上月50-100", "500元以内以上", "上月支出1.2.3万元以上", "上月支出1万2千元以上",
            "上月支出1,000元以上、500元以内", "上月支出1,000到2,000元", "上月支出1万-2万元",
            "50 - 100 元", "50到100元花了多少", "上月支出50到100", "超过1万2千元", "上月支出100000000万元以上")) {
            val answer = ask(text)
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, answer.action)
            assertTrue(text, answer.drafts.isEmpty())
        }
    }

    @Test fun queryAmountKeepsWhitespaceBoundaryWithDateAndShop() {
        for (text in listOf("2025-12-01 50块以上的支出", "2025-12-01 50元以上花了多少")) {
            assertEquals(text, ParseIntent.QUERY, IntentClassifier.classify(text))
            val query = checkNotNull(ask(text).query) { text }
            assertEquals("2025-12-01", query.title)
            assertEquals(5000L, query.focus.amount?.min)
            assertNull(query.focus.merchant)
        }
        val store = ask("在 7-11 50元以上花了多少")
        assertTrue(store.drafts.isEmpty())
        assertEquals("7-11", store.query?.focus?.merchant)
        assertEquals(5000L, store.query?.focus?.amount?.min)
        assertEquals("7-11", ask("上月支出7-11 50元以上").query?.focus?.merchant)
        val combined = ask("2025-12-01 在 美团 上 用 微信零钱 50 元以上的支出").query!!
        assertEquals("2025-12-01", combined.title)
        assertEquals(10L, combined.focus.platformId)
        assertEquals(2L, combined.focus.accountId)
        assertEquals(5000L, combined.focus.amount?.min)
        assertNull(combined.focus.merchant)
    }

    @Test fun paymentVerbBeforeAmountLeavesOnlyTheSelectedPlatformAndAccount() {
        val query = ask("2025年1月在美团上用花呗付的超过100元的支出").query!!
        assertEquals(1L, query.focus.accountId)
        assertEquals(10L, query.focus.platformId)
        assertEquals(10001L, query.focus.amount?.min)
        assertNull(query.focus.merchant)
        assertEquals("2025年1月（指定月份）", query.title)
    }

    @Test fun everydayUsesOfYongAreNotAccountRequests() {
        for (text in listOf("上月用了多少", "这个月用了多少钱", "昨天咖啡用了多少",
            "上月在应用商店花了多少", "日用品花了多少", "本周用餐花了多少")) {
            val answer = ask(text)
            assertEquals(text, DialogueAction.ANSWER_QUERY, answer.action)
            assertNull(text, answer.query!!.focus.accountId)
        }
        assertEquals(20L, ask("本周用餐花了多少").query?.focus?.categoryId)
        for (text in listOf("上月家用花了多少", "用车花了多少", "这笔用途花了多少")) {
            val answer = ask(text)
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, answer.action)
            assertFalse(text, "账户" in answer.replyText)
        }
        assertEquals("应用商店", ask("上月在应用商店花了多少").query?.focus?.merchant)
        assertEquals(21L, ask("昨天咖啡用了多少").query?.focus?.categoryId)
        for (text in listOf("上月用工行信用卡花了多少", "上月用新银行卡扣了多少", "用一张新卡花了多少", "用未知钱包付的有几笔")) {
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, ask(text).action)
        }
    }

    @Test fun actualPaymentsAndRefundsTakePriorityOverQueryTerms() {
        for (text in listOf("上次买鞋退款50", "上次那单到账退款50")) {
            assertEquals(text, ParseIntent.REFUND, IntentClassifier.classify(text))
        }
        for (text in listOf("补记上次午饭28", "最近一次午饭28", "满100以上减20实付85", "咖啡超过50元免运费花了55")) {
            assertEquals(text, ParseIntent.CREATE, IntentClassifier.classify(text))
        }
    }

    @Test fun amountExpressionsStayReadOnlyAndDoNotConsumeDatesOrShops() {
        for (text in listOf("上月50块以上的支出", "50块钱以上花了多少", "¥50以上", "至少￥50")) {
            assertEquals(text, 5000L, ask(text).query?.focus?.amount?.min)
        }
        for (text in listOf("上月50到100元花了多少", "50-100元有几笔", "50~100元", "上月支出50到100元", "超过100元以内", "不超过100元以上")) {
            val result = ask(text)
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, result.action)
            assertTrue(result.drafts.isEmpty())
        }
        val day = ask("2025-12-01超过100元的支出").query!!
        assertEquals("2025-12-01", day.title)
        assertEquals(10001L, day.focus.amount?.min)
        val shop = ask("在7-11超过50元花了多少").query!!
        assertEquals("7-11", shop.focus.merchant)
        assertEquals(5001L, shop.focus.amount?.min)
    }

    @Test fun realAccountNamesDoNotStealPlatformOrArchivedProducts() {
        val seeded = catalog.copy(accounts = catalog.accounts + listOf(
            CatalogAccount(8, "余额宝", "支付宝"), CatalogAccount(9, "Visa 外币/双标卡"),
            CatalogAccount(10, "Mastercard 万事达卡"), CatalogAccount(11, "工商银行储蓄卡"),
            CatalogAccount(12, "京东白条", archived = true)))
        fun parse(text: String, c: DialogueCatalog = seeded) = DialogueEngine.handle(DialogueInput(text, date, now), c, ConversationState())
        for (end in listOf("付的", "花了多少")) {
            val both = parse("在支付宝上用支付宝余额" + end).query!!.focus
            assertEquals(11L, both.platformId)
            assertEquals(6L, both.accountId)
        }
        for ((name, id) in mapOf("支付宝余额宝" to 8L, "vISA 外币/双标卡" to 9L, "MasterCard万事达卡" to 10L)) {
            assertEquals(name, id, parse("上月用" + name + "花了多少").query?.focus?.accountId)
        }
        val archived = seeded.copy(accounts = seeded.accounts.map { if (it.id in setOf(3L, 8L)) it.copy(archived = true) else it })
        for (text in listOf("上月用工行信用卡花了多少", "上月工行信用卡花了多少", "用一张新卡花了多少", "用白条花了多少", "那用余额宝呢", "用微信零钱通花了多少")) {
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, parse(text, archived).action)
        }
    }

    @Test fun subjectsConsumeOnlyTheirOwnWordsAndCanBeReplaced() {
        assertEquals("合成小店", ask("2025年1月在合成小店超过100元花了多少").query?.focus?.merchant)
        assertEquals(DialogueAction.ASK_CLARIFICATION, ask("上次在瑞幸买拿铁花了多少").action)
        for (text in listOf("上月在瑞幸超过50元", "上次在瑞幸花了多少")) {
            assertTrue(text, ask(text).query!!.focus.merchant!!.startsWith("瑞幸"))
            assertNull(ask(text).query!!.focus.categoryId)
        }
        for (text in listOf("在2025年1月花了多少", "在上个月花了多少")) assertTrue(ask(text).query!!.focus.isEmpty)
        for ((text, id) in mapOf("上月在超市花了多少" to 24L, "在餐饮花了多少" to 20L)) {
            val focus = ask(text).query!!.focus
            assertEquals(id, focus.categoryId)
            assertNull(focus.merchant)
        }
        val gas = ask("那加油呢", ask("上次在巷口咖啡馆花了多少").state).query!!.focus
        assertNull(gas.merchant)
        assertEquals(22L, gas.categoryId)
        val meal = ask("那在麦当劳呢", ask("昨天咖啡花了多少").state).query!!.focus
        assertNull(meal.categoryId)
        assertEquals("麦当劳", meal.merchant)
    }

    @Test fun selectionRestoresScopeAndCancellingOnlyDropsTheQuestion() {
        val pending = ask("昨天用微信付的100以上有几笔").state
        for (answer in listOf("「账户微信零钱」", "账户 微信零钱", "选微信零钱", "零钱", "是微信零钱", "用微信零钱付的")) {
            val q = ask(answer, pending).query!!
            assertEquals(answer, 2L, q.focus.accountId)
            assertEquals("昨天", q.title)
            assertEquals(QueryMetric.COUNT, q.metric)
            assertEquals(10000L, q.focus.amount?.min)
        }
        val review = ask("帮我复盘本月用微信付的消费").state
        assertTrue(ask("账户微信零钱", review).query!!.review)
        val comparison = ask("本月用微信付的比上月同期多花了吗").state
        assertTrue(ask("零钱", comparison).query!!.compare)
        assertTrue(ask("算了", pending).replyText.contains("查询"))
        for (word in listOf("发薪", "收款", "到账")) assertTrue(ask("最近一次" + word + "是什么时候").query!!.income)
    }

    @Test fun filtersCombineReplaceAndClearWithoutChangingTheDraft() {
        val state = ConversationState(activeDraft = DialogueDraft(draftId = "pending"),
            awaitingAccountCandidates = listOf("蚂蚁花呗", "支付宝余额"))
        val first = ask("上月在美团上买咖啡一共几笔", state)
        val second = ask("那用花呗呢", first.state)
        val next = ask("再看超过50的", second.state)
        assertEquals(state.activeDraft, next.state.activeDraft)
        assertEquals(state.awaitingAccountCandidates, next.state.awaitingAccountCandidates)
        val query = checkNotNull(next.query)
        assertEquals(QueryMetric.COUNT, query.metric)
        assertEquals("2025年12月（上月）", query.title)
        assertEquals(1L, query.focus.accountId)
        assertEquals(10L, query.focus.platformId)
        assertEquals(21L, query.focus.categoryId)
        assertNull(query.focus.merchant)
        assertEquals(5001L, query.focus.amount?.min)
        val upper = ask("再看500以内", next.state).query!!
        assertNull(upper.focus.amount?.min)
        assertEquals(50000L, upper.focus.amount?.max)
        val reset = ask("取消筛选", next.state)
        assertTrue(reset.query!!.focus.isEmpty)
        assertEquals(QueryMetric.COUNT, reset.query.metric)
        assertEquals(query.title, reset.query.title)
        assertNull(reset.cancelledDraftId)
    }

    @Test fun strictAndInclusiveCentsNeverBecomeNewExpenses() {
        val expected = mapOf(
            "超过100元" to (10001L to null), "100元以上" to (10000L to null),
            "100元以下" to (null to 10000L), "500以内" to (null to 50000L),
            "不超过 0.01 元" to (null to 1L), "超过20.99元、100元以内" to (2100L to 10000L))
        for ((text, limits) in expected) {
            val result = ask(text)
            assertEquals(text, DialogueAction.ANSWER_QUERY, result.action)
            val amount = result.query!!.focus.amount!!
            assertEquals(text, limits, amount.min to amount.max)
            assertTrue(result.drafts.isEmpty())
        }
        for (text in listOf("超过1.009元", "超过100元且100元以内", "超过一百元", "超过1,00元")) {
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, ask(text).action)
        }
        assertEquals(DialogueAction.CREATE_DRAFTS, ask("咖啡18花呗付的").action)
    }

    @Test fun ambiguousChannelsAndBanksRequireChoiceAndResumeSameQuery() {
        val multiDebitCatalog = catalog.copy(accounts = catalog.accounts + listOf(
            CatalogAccount(18, "星港农业银行储蓄卡(0911)"), CatalogAccount(19, "星港农业银行储蓄卡(0912)")))
        fun askMulti(text: String, state: ConversationState = ConversationState()) =
            DialogueEngine.handle(DialogueInput(text, date, now), multiDebitCatalog, state)
        for (name in listOf("微信", "支付宝", "农行")) {
            val result = askMulti("昨天用${name}付的100以上有几笔")
            assertEquals(name, DialogueAction.ASK_CLARIFICATION, result.action)
            assertNull(result.query)
            val choices = result.state.pendingQuery!!.payments
            assertTrue(choices.size >= 2)
            for (choice in choices) {
                val selected = askMulti(choice.label, result.state).query!!
                assertEquals("昨天", selected.title)
                assertEquals(QueryMetric.COUNT, selected.metric)
                assertEquals(10000L, selected.focus.amount?.min)
                assertEquals(choice.id, if (choice.platform) selected.focus.platformId else selected.focus.accountId)
            }
        }
        assertEquals(2L, ask("用微信零钱付的有几笔").query?.focus?.accountId)
        assertEquals(11L, ask("在微信上消费多少").query?.focus?.platformId)
        assertEquals(4L, ask("招行花了多少").query?.focus?.accountId)
        assertEquals(5L, ask("招行信用卡花了多少").query?.focus?.accountId)
    }

    @Test fun recallHasOwnWindowAndKeepsAnExplicitStoreIndependentOfCategory() {
        val earlier = ask("昨天咖啡花了多少")
        val latest = ask("最近一次加油是什么时候", earlier.state).query!!
        assertEquals(QueryMetric.LATEST, latest.metric)
        assertEquals(0L, latest.startMillis)
        assertEquals(now, latest.endMillis)
        assertEquals(22L, latest.focus.categoryId)
        val named = ask("上次在巷口咖啡馆花了多少").query!!
        assertEquals("巷口咖啡馆", named.focus.merchant)
        val byAccount = ask("上次在巷口咖啡馆用花呗付了多少").query!!
        assertEquals("巷口咖啡馆", byAccount.focus.merchant)
        assertEquals(1L, byAccount.focus.accountId)
        assertNull(named.focus.categoryId)
        val frequent = ask("我常去哪家咖啡店").query!!
        assertEquals("近 90 天", frequent.title)
        assertEquals(QueryMetric.FREQUENT_MERCHANT, frequent.metric)
        assertEquals(21L, frequent.focus.categoryId)
        assertEquals("2025年12月（上月）", ask("上月最近一次加油是什么时候").query?.title)
        assertEquals(QueryMetric.AVERAGE, ask("平均每笔").query?.metric)
        assertEquals(QueryMetric.PEAK_DAY, ask("花得最多的一天").query?.metric)
        assertEquals(DialogueAction.ASK_CLARIFICATION, ask("上次某未知用途是什么时候").action)
    }

    @Test fun completeNewYearQueryDropsThePreviousAmountAndCategoryFilters() {
        fun askT9(text: String, state: ConversationState = ConversationState()) =
            DialogueEngine.handle(DialogueInput(text, date, now), t9Catalog, state)

        val filtered = askT9("今年1000元以上的数码消费")
        assertEquals(DialogueAction.ANSWER_QUERY, filtered.action)
        assertEquals("数码产品", filtered.query!!.focus.categoryName)
        assertEquals(100_000L, filtered.query!!.focus.amount!!.min)
        assertEquals(listOf("分类 数码产品", "原单 1000元以上"), filtered.query.focus.labels())

        val wholeYear = askT9("2026年一共消费了多少钱", filtered.state)
        assertEquals(DialogueAction.ANSWER_QUERY, wholeYear.action)
        assertEquals("2026年", wholeYear.query!!.title)
        assertTrue(wholeYear.query!!.focus.isEmpty)
        assertTrue(wholeYear.query!!.focus.labels().isEmpty())
    }

    @Test fun shortFollowUpKeepsWindowAndAddsCategoryFilter() {
        fun askT9(text: String, state: ConversationState = ConversationState()) =
            DialogueEngine.handle(DialogueInput(text, date, now), t9Catalog, state)

        val lastWeek = askT9("上周花了多少")
        val meal = askT9("那餐饮呢", lastWeek.state)
        assertEquals("上周", meal.query!!.title)
        assertEquals("餐饮食品", meal.query!!.focus.categoryName)
        assertTrue(meal.query!!.focus.amount == null)
    }

    @Test fun t9CategoryAliasesResolveOldSeedTargetsWithoutGuessing() {
        assertEquals("数码产品", CategoryMatcher.match("EXPENSE", listOf("数码消费"), t9Catalog.categories)?.name)
        assertEquals("数码产品", CategoryMatcher.match("EXPENSE", listOf("手机"), t9Catalog.categories)?.name)
        assertEquals("AI工具", CategoryMatcher.match("EXPENSE", listOf("AI订阅"), t9Catalog.categories)?.name)
        assertEquals("工资收入", CategoryMatcher.match("INCOME", listOf("工资"), t9Catalog.categories)?.name)
    }

    @Test fun recentSpendingPatternAndTrendQueriesResolveToReviewWithoutFalseClarification() {
        fun resolveT9(text: String) =
            DialogueEngine.resolveQuery(DialogueInput(text, date, now), t9Catalog, previous = null)

        val pattern = resolveT9("分析一下最近的消费规律")
        assertNull(pattern.needsClarification)
        val patternQuery = requireNotNull(pattern.query)
        assertTrue(patternQuery.review)
        assertTrue(patternQuery.focus.isEmpty)
        assertEquals("近 90 天", patternQuery.title)

        val habit30 = resolveT9("看看最近30天的消费习惯")
        assertNull(habit30.needsClarification)
        val habitQuery = requireNotNull(habit30.query)
        assertTrue(habitQuery.review)
        assertTrue(habitQuery.focus.isEmpty)
        assertEquals("近 30 天", habitQuery.title)

        val barePattern = resolveT9("看看最近的消费规律")
        assertNull(barePattern.needsClarification)
        val bareQuery = requireNotNull(barePattern.query)
        assertTrue(bareQuery.review)
        assertTrue(bareQuery.focus.isEmpty)
        assertEquals("近 90 天", bareQuery.title)

        val scopedPattern = resolveT9("分析一下最近的餐饮消费规律")
        assertNull(scopedPattern.needsClarification)
        val scopedQuery = requireNotNull(scopedPattern.query)
        assertTrue(scopedQuery.review)
        assertEquals("餐饮食品", scopedQuery.focus.categoryName)

        // 精确查金额时的模糊“最近”仍要求明确时间范围
        val ambiguousRecent = resolveT9("最近花了多少")
        assertNotNull(ambiguousRecent.needsClarification)
        assertNull(ambiguousRecent.query)
    }

    @Test fun purchaseDetailQueryResolvesToDetailMetricAndCategory() {
        val result = DialogueEngine.resolveQuery(
            DialogueInput("查今年买的电脑", date, now),
            t9Catalog
        )
        assertNull(result.needsClarification)
        assertEquals(QueryMetric.DETAIL, result.query?.metric)
        assertEquals("数码产品", result.query?.focus?.categoryName)
        assertEquals("电脑", result.query?.focus?.item)
        assertTrue(QueryTerms.isQuery("查今年买的电脑"))
        assertFalse(QueryTerms.isQuery("记录午餐28"))
        assertFalse(QueryTerms.isQuery("昨天买的电脑5800"))
        val sum = DialogueEngine.resolveQuery(DialogueInput("今年买电脑花了多少", date, now), t9Catalog)
        assertEquals(QueryMetric.TOTAL, sum.query?.metric)
        assertEquals("电脑", sum.query?.focus?.item)
        val mastercard = DialogueEngine.resolveQuery(
            DialogueInput("今年用万事达花了多少钱", date, now),
            t9Catalog.copy(accounts = t9Catalog.accounts + CatalogAccount(30, "招商银行万事达信用卡", "招商银行万事达储蓄卡", isLiability = true))
        )
        assertNull(mastercard.needsClarification)
        assertEquals(30L, mastercard.query?.focus?.accountId)
        val follow = DialogueEngine.resolveQuery(
            DialogueInput("那上个月有几笔呢", date, now), t9Catalog.copy(accounts = t9Catalog.accounts + CatalogAccount(30, "招商银行万事达信用卡", "招商银行万事达储蓄卡", isLiability = true)),
            previous = mastercard.query
        )
        assertEquals(QueryMetric.COUNT, follow.query?.metric)
        assertEquals(30L, follow.query?.focus?.accountId)
    }

    @Test fun unresolvedFreeFormQueryIsMarkedForOnlineFallback() {
        val unclear = DialogueEngine.handle(
            DialogueInput("查一下我今年 6 千多的电脑", date, now),
            t9Catalog,
            ConversationState()
        )
        assertEquals(DialogueAction.ASK_CLARIFICATION, unclear.action)
        assertTrue(unclear.delegateToAi)

        for (text in listOf("13月房租多少", "上月和本月消费多少", "上月支出50到100元花了多少")) {
            val invalid = DialogueEngine.handle(DialogueInput(text, date, now), t9Catalog, ConversationState())
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, invalid.action)
            assertFalse(text, invalid.delegateToAi)
        }
    }
}

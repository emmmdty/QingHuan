package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiDraftCatalogAdapter
import com.tuanji.bookkeeping.ai.AiRawDraft
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.ai.AnalyticsQueryEngine
import com.tuanji.bookkeeping.ai.LocalBookkeepingParser
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.engine.bookkeeping.AmountRole
import com.tuanji.bookkeeping.engine.bookkeeping.BookkeepingTextParser
import com.tuanji.bookkeeping.engine.bookkeeping.ParseInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** A06/A07 独立对抗性验收：T03/T04/T07 与兼容性边界。 */
class A06A07AdversarialTest {

    private val today = "2026-12-19"

    private fun cat(
        id: Long,
        root: RootType,
        parentId: Long?,
        name: String,
        archived: Boolean = false
    ) = CategoryEntity(
        id = id,
        rootType = root,
        parentId = parentId,
        name = name,
        iconKey = "icon_$id",
        colorHex = 0xFF112233,
        isArchived = archived
    )

    private fun createCategories(): List<CategoryEntity> {
        val list = mutableListOf<CategoryEntity>()
        var nextId = 100L
        fun group(rootName: String, vararg children: String) {
            val rootId = nextId++
            list.add(cat(rootId, RootType.EXPENSE, null, rootName))
            for (child in children) {
                list.add(cat(nextId++, RootType.EXPENSE, rootId, child))
            }
        }
        group("餐饮美食", "三餐正餐", "奶茶咖啡", "零食水果", "聚餐宵夜", "买菜做饭")
        group("交通出行", "地铁公交", "打车网约车", "高铁机票", "加油停车", "车辆养护")
        group("日用购物", "日用百货", "服饰鞋包", "数码电子", "美妆护肤")
        group("居家生活", "房租房贷", "水电燃气", "话费宽带", "物业维修")
        group("数字订阅", "AI 工具订阅", "影音会员", "云盘软件")
        group("休闲娱乐", "电影演出", "游戏充值", "旅行度假", "运动健身")
        group("医疗健康", "看病买药", "体检保健")
        group("人情社交", "请客吃饭", "礼物红包", "孝敬长辈")
        group("宠物育儿", "宠物口粮", "医疗洗护", "宠物医疗")
        group("教育学习", "学费培训", "书籍文具")
        group("育儿成长", "母婴用品", "早教托育")
        group("保险保障", "社保医保", "商业保险")
        return list
    }

    private val categories: List<CategoryEntity> = createCategories()

    private val ledgers: List<LedgerEntity> = listOf(
        LedgerEntity(
            id = 1,
            name = "日常账本",
            iconKey = "ledger_daily",
            colorHex = 0xFFFF7A90,
            isDefault = true
        )
    )

    private val people: List<PersonEntity> = listOf(
        PersonEntity(id = 1, parentId = null, name = "朋友", iconKey = "person_friend", colorHex = 0xFF42A5F5),
        PersonEntity(id = 2, parentId = 1, name = "饭搭子", iconKey = "person_foodbuddy", colorHex = 0xFF42A5F5)
    )

    private val platforms: List<PlatformEntity> = listOf(
        PlatformEntity(id = 1, name = "线下门店", iconKey = "plat_offline", colorHex = 0xFF26A69A),
        PlatformEntity(id = 2, name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107),
        PlatformEntity(id = 3, name = "淘宝/天猫", iconKey = "plat_taobao", colorHex = 0xFFFF6D00),
        PlatformEntity(id = 4, name = "京东", iconKey = "plat_jd", colorHex = 0xFFE53935),
        PlatformEntity(id = 5, name = "拼多多", iconKey = "plat_pdd", colorHex = 0xFFFF5252),
        PlatformEntity(id = 6, name = "抖音商城", iconKey = "plat_douyin", colorHex = 0xFF37474F),
        PlatformEntity(id = 7, name = "山姆/盒马", iconKey = "plat_fresh", colorHex = 0xFF00ACC1),
        PlatformEntity(id = 8, name = "滴滴/高德打车", iconKey = "plat_ride", colorHex = 0xFFFF9800),
        PlatformEntity(id = 9, name = "官网/App订阅", iconKey = "plat_app", colorHex = 0xFF7E57C2),
        PlatformEntity(id = 10, name = "微信/支付宝直转", iconKey = "plat_direct", colorHex = 0xFF4CAF50)
    )

    private fun account(
        id: Long,
        name: String,
        group: AccountGroupType,
        institution: String,
        liability: Boolean = false
    ) = PaymentAccountEntity(
        id = id,
        name = name,
        groupType = group,
        institution = institution,
        iconKey = "pay_$id",
        colorHex = 0xFF07C160,
        isLiability = liability
    )

    private val accounts: List<PaymentAccountEntity> = listOf(
        account(1, "微信零钱", AccountGroupType.E_WALLET, "微信支付"),
        account(2, "微信零钱通", AccountGroupType.E_WALLET, "微信支付"),
        account(3, "支付宝余额", AccountGroupType.E_WALLET, "支付宝"),
        account(4, "余额宝", AccountGroupType.E_WALLET, "支付宝"),
        account(5, "微信理财通", AccountGroupType.INVESTMENT, "腾讯理财通"),
        account(6, "支付宝基金理财", AccountGroupType.INVESTMENT, "蚂蚁财富"),
        account(7, "招商银行储蓄卡", AccountGroupType.DEBIT_CARD, "招商银行"),
        account(8, "工商银行储蓄卡", AccountGroupType.DEBIT_CARD, "中国工商银行"),
        account(9, "建设银行储蓄卡", AccountGroupType.DEBIT_CARD, "中国建设银行"),
        account(10, "农业银行储蓄卡", AccountGroupType.DEBIT_CARD, "中国农业银行"),
        account(11, "中国银行储蓄卡", AccountGroupType.DEBIT_CARD, "中国银行"),
        account(12, "交通银行储蓄卡", AccountGroupType.DEBIT_CARD, "中国交通银行"),
        account(13, "蚂蚁花呗", AccountGroupType.CREDIT, "支付宝", liability = true),
        account(14, "京东白条", AccountGroupType.CREDIT, "京东金融", liability = true),
        account(15, "招行信用卡", AccountGroupType.CREDIT, "招商银行", liability = true),
        account(16, "Visa 外币/双标卡", AccountGroupType.CREDIT, "Visa", liability = true),
        account(17, "Mastercard 万事达卡", AccountGroupType.CREDIT, "Mastercard", liability = true),
        account(18, "超市储值卡", AccountGroupType.STORED_VALUE, "山姆/沃尔玛/商超"),
        account(19, "咖啡/餐饮充值卡", AccountGroupType.STORED_VALUE, "商户储值卡"),
        account(20, "现金钱包", AccountGroupType.CASH, "现金")
    )

    private fun localParse(
        input: String,
        todayDate: String = today,
        cats: List<CategoryEntity> = categories,
        accts: List<PaymentAccountEntity> = accounts
    ): List<AiTransactionDraft> = LocalBookkeepingParser.parse(
        input = input,
        categories = cats,
        ledgers = ledgers,
        people = people,
        platforms = platforms,
        accounts = accts,
        today = todayDate
    )

    private fun localParseOne(input: String, todayDate: String = today): AiTransactionDraft =
        localParse(input, todayDate).single()

    private fun engineInput(
        text: String,
        referenceDate: LocalDate = LocalDate.parse(today)
    ): ParseInput {
        val zone = ZoneId.of("Asia/Shanghai")
        return ParseInput(
            text = text,
            referenceDate = referenceDate,
            referenceTimeMillis = referenceDate.atStartOfDay(zone).toInstant().toEpochMilli(),
            zoneId = zone.id
        )
    }

    private fun normalizeModel(raw: AiRawDraft): AiTransactionDraft =
        AiDraftCatalogAdapter.normalize(
            raw = raw,
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )

    // ================= T03 =================

    @Test
    fun t03_standardFiveSamplesExactAmountDateAndCount() {
        val price = localParse("原价100元，优惠20元，实付80元")
        assertEquals(1, price.size)
        assertEquals(80.0, price.single().amountYuan, 0.001)
        assertEquals(today, price.single().occurredDate)

        val rent = localParse("房租1,200元")
        assertEquals(1, rent.size)
        assertEquals(1200.0, rent.single().amountYuan, 0.001)
        assertEquals(today, rent.single().occurredDate)

        val chinese = localParse("中午三十八块五")
        assertEquals(1, chinese.size)
        assertEquals(38.5, chinese.single().amountYuan, 0.001)
        assertEquals(today, chinese.single().occurredDate)

        val multi = localParse("昨天午饭25，今天地铁4")
        assertEquals(2, multi.size)
        assertEquals(25.0, multi[0].amountYuan, 0.001)
        assertEquals("2026-12-18", multi[0].occurredDate)
        assertEquals(4.0, multi[1].amountYuan, 0.001)
        assertEquals("2026-12-19", multi[1].occurredDate)

        val dated = localParse("12月3日打车45元")
        assertEquals(1, dated.size)
        assertEquals(45.0, dated.single().amountYuan, 0.001)
        assertEquals("2026-12-03", dated.single().occurredDate)
    }

    @Test
    fun t03_decimalAndModelNumberDoNotProduceWrongAmounts() {
        val decimal = localParseOne("花了36.5元")
        assertEquals(36.5, decimal.amountYuan, 0.001)
        assertEquals(today, decimal.occurredDate)

        val iphone = localParse("买iPhone 15花了5999")
        assertEquals(1, iphone.size)
        assertEquals(5999.0, iphone.single().amountYuan, 0.001)
        assertTrue(iphone.none { kotlin.math.abs(it.amountYuan - 15.0) < 0.001 })
    }

    @Test
    fun t03_orderNumberIsIgnoredAndOnlyActualAmountKept() {
        val drafts = localParse("订单号 2026121900012345 外卖35元")
        assertEquals(1, drafts.size)
        assertEquals(35.0, drafts.single().amountYuan, 0.001)
        assertEquals("三餐正餐", drafts.single().categoryName)

        val engine = BookkeepingTextParser.parse(engineInput("订单号 2026121900012345 外卖35元"))
        assertEquals(1, engine.segments.size)
        assertEquals(3500L, engine.segments.single().amountCents)
        assertEquals(listOf(3500L), engine.amounts.mapNotNull { it.cents })
    }

    @Test
    fun t03_overflowAndTooManyDecimalsDoNotCrashOrCreateDraft() {
        val overflowInput = "实付999999999999999999999999元"
        val overflowDrafts = localParse(overflowInput)
        assertTrue("溢出金额不应产生草稿", overflowDrafts.isEmpty())
        val overflowEngine = BookkeepingTextParser.parse(engineInput(overflowInput))
        assertEquals(1, overflowEngine.segments.size)
        assertNull(overflowEngine.segments.single().amountCents)
        assertTrue(overflowEngine.warnings.isNotEmpty())

        val decimalsInput = "实付12.345元"
        assertTrue("三位小数金额不应产生草稿", localParse(decimalsInput).isEmpty())
        val decimalsEngine = BookkeepingTextParser.parse(engineInput(decimalsInput))
        assertEquals(1, decimalsEngine.segments.size)
        assertNull(decimalsEngine.segments.single().amountCents)
        assertTrue(decimalsEngine.warnings.isNotEmpty())
    }

    @Test
    fun t03_conflictingActualAmountsAreFlaggedAndNeverSilentlyChosen() {
        for (text in listOf("付了80又付了90", "原价100实付80付了90")) {
            val output = BookkeepingTextParser.parse(engineInput(text))
            val actualPaid = output.amounts.filter { it.role == AmountRole.ACTUAL_PAID }
            assertEquals("$text 应识别出两个实付候选", 2, actualPaid.size)
            assertTrue("$text 的实付候选应全部标记冲突", actualPaid.all { it.conflict })
            assertNull("$text 不应静默选定一笔金额", output.segments.single().amountCents)
            assertTrue("$text 应把冲突暴露到草稿证据", output.toDraftEvidence().conflict)
            assertTrue("$text 不应向本地入口输出错误草稿", localParse(text).isEmpty())
        }
    }

    @Test
    fun t03_crossYearMonthDayFallsBackToPreviousYear() {
        val newYear = BookkeepingTextParser.parse(engineInput("1月2日午饭25元", LocalDate.of(2026, 1, 1)))
        assertEquals(LocalDate.of(2025, 1, 2), newYear.segments.single().occurredAt)
        assertEquals(2500L, newYear.segments.single().amountCents)
        assertEquals("2025-01-02", localParseOne("1月2日午饭25元", todayDate = "2026-01-01").occurredDate)

        val newYearPlus = BookkeepingTextParser.parse(engineInput("12月31日午饭25元", LocalDate.of(2027, 1, 2)))
        assertEquals(LocalDate.of(2026, 12, 31), newYearPlus.segments.single().occurredAt)
        assertEquals(2500L, newYearPlus.segments.single().amountCents)
    }

    @Test
    fun t03_explicitTimeKeepsMinutePrecisionAndCorrectDate() {
        val text = "2026-12-18 10:30 午饭25"
        val output = BookkeepingTextParser.parse(engineInput(text))
        val segment = output.segments.single()
        assertEquals(LocalDate.of(2026, 12, 18), segment.occurredAt)
        assertEquals(TimePrecision.MINUTE, segment.precision)
        assertEquals(2500L, segment.amountCents)
        assertEquals(TimePrecision.MINUTE, output.precision)

        val draft = localParseOne(text)
        assertEquals("2026-12-18", draft.occurredDate)
        assertEquals(25.0, draft.amountYuan, 0.001)
    }

    @Test
    fun t03_chineseNumeralsIncludingJiaoAndFen() {
        val yuan = localParseOne("一百二十元")
        assertEquals(120.0, yuan.amountYuan, 0.001)

        val jiao = localParseOne("两块五")
        assertEquals(2.5, jiao.amountYuan, 0.001)
    }

    @Test
    fun t03_multiSentenceDatesDoNotBleedAcrossEntries() {
        val drafts = localParse("昨天午饭25，今天地铁4")
        assertEquals(2, drafts.size)
        assertEquals("2026-12-18", drafts[0].occurredDate)
        assertEquals(25.0, drafts[0].amountYuan, 0.001)
        assertEquals("2026-12-19", drafts[1].occurredDate)
        assertEquals(4.0, drafts[1].amountYuan, 0.001)
        assertEquals("三餐正餐", drafts[0].categoryName)
        assertEquals("地铁公交", drafts[1].categoryName)
    }

    // ================= T07 =================

    @Test
    fun t07_queryWindowBoundariesForYesterdayLastWeekAndLastMonth() {
        val zone = ZoneId.systemDefault()
        fun millis(dateTime: LocalDateTime): Long =
            dateTime.atZone(zone).toInstant().toEpochMilli()

        val satNow = millis(LocalDateTime.of(2026, 12, 19, 15, 30))
        val yesterday = AnalyticsQueryEngine.inferPeriodWindow("昨天花了多少", satNow)
        assertEquals("昨天", yesterday.title)
        assertEquals(millis(LocalDateTime.of(2026, 12, 18, 0, 0)), yesterday.startMillis)
        assertEquals(millis(LocalDateTime.of(2026, 12, 18, 23, 59, 59, 999_000_000)), yesterday.endMillis)
        assertTrue(yesterday.endMillis < millis(LocalDateTime.of(2026, 12, 19, 0, 0)))

        // 周三查询“上周呢”：必须是上周一 00:00 到上周日 23:59:59.999，而不是本周或近 7 天。
        val wednesday = LocalDate.of(2026, 12, 16)
        assertEquals(DayOfWeek.WEDNESDAY, wednesday.dayOfWeek)
        val wedNow = millis(LocalDateTime.of(2026, 12, 16, 15, 0))
        val lastWeek = AnalyticsQueryEngine.inferPeriodWindow("上周呢", wedNow)
        assertEquals("上周", lastWeek.title)
        assertEquals(millis(LocalDateTime.of(2026, 12, 7, 0, 0)), lastWeek.startMillis)
        assertEquals(millis(LocalDateTime.of(2026, 12, 13, 23, 59, 59, 999_000_000)), lastWeek.endMillis)
        assertTrue(lastWeek.endMillis < millis(LocalDateTime.of(2026, 12, 14, 0, 0)))
        assertTrue(lastWeek.endMillis < wedNow)

        for (prompt in listOf("上个月花了多少", "上个月和本月比呢")) {
            val lastMonth = AnalyticsQueryEngine.inferPeriodWindow(prompt, satNow)
            assertEquals("$prompt 标题应为上月", "2026年11月（上月）", lastMonth.title)
            assertEquals(millis(LocalDateTime.of(2026, 11, 1, 0, 0)), lastMonth.startMillis)
            assertEquals(millis(LocalDateTime.of(2026, 11, 30, 23, 59, 59, 999_000_000)), lastMonth.endMillis)
            assertTrue("$prompt 不应被吞成本月", lastMonth.endMillis < millis(LocalDateTime.of(2026, 12, 1, 0, 0)))
        }

        val thisMonth = AnalyticsQueryEngine.inferPeriodWindow("本月花了多少", satNow)
        assertEquals("2026年12月（本月）", thisMonth.title)
        assertEquals(millis(LocalDateTime.of(2026, 12, 1, 0, 0)), thisMonth.startMillis)
        assertEquals(millis(LocalDateTime.of(2026, 12, 31, 23, 59, 59, 999_000_000)), thisMonth.endMillis)
    }

    @Test
    fun t07_localParserDoesNotCreateDraftsForQueryOrCorrection() {
        for (input in listOf("昨天花了多少", "上周呢", "上个月花了多少", "不对，是支付宝")) {
            assertTrue(
                "输入「$input」不应产生草稿",
                localParse(input).isEmpty()
            )
        }
    }

    // ================= T04 =================

    @Test
    fun t04_textAndCsvEntriesAgreeOnCategoriesForSameEvidence() {
        val cases = listOf(
            Triple("瑞幸咖啡", "瑞幸咖啡28元", "奶茶咖啡"),
            Triple("滴滴出行", "滴滴出行32元", "打车网约车"),
            Triple("医院挂号", "医院挂号50元", "看病买药"),
            Triple("猫看病", "猫看病200元", "宠物医疗"),
            Triple("天猫买鞋", "天猫买鞋199元", "服饰鞋包"),
            Triple("学费", "学费3000元", "学费培训"),
            Triple("老王杂货铺", "老王杂货铺35元", "待分类")
        )

        val csv = buildString {
            appendLine("日期时间,收支类型,分类,金额(元),支付方式,交易对方,商品说明,备注")
            cases.forEachIndexed { index, (merchant, _, _) ->
                val hour = (index + 1).toString().padStart(2, '0')
                appendLine("2026-12-19 $hour:00:00,支出,,28.00,零钱,$merchant,,")
            }
        }
        val parsed = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, categories, accounts, platforms)
        assertNull(parsed.errorMessage)
        assertEquals(cases.size, parsed.items.size)

        cases.forEachIndexed { index, (merchant, textInput, expected) ->
            val local = localParseOne(textInput)
            val csvItem = parsed.items[index]
            assertEquals("文字入口分类错误：$textInput", expected, local.categoryName)
            assertEquals("CSV 入口分类错误：$merchant", expected, csvItem.categoryName)
            assertEquals("两入口分类应一致：$merchant", local.categoryName, csvItem.categoryName)
            if (expected == "待分类") {
                assertEquals("CSV 未知商户 categoryId 应为 0", 0L, csvItem.categoryId)
            } else {
                assertTrue("CSV 已知商户 categoryId 不应为 0：$merchant", csvItem.categoryId != 0L)
            }
        }
    }

    @Test
    fun t04_channelWordsDoNotMatchPaymentAccountsButExplicitAliasesDo() {
        val textCases = listOf(
            "用微信付的午饭25元" to "",
            "用微信绑卡付的午饭25元" to "",
            "用支付宝付的午饭25元" to "",
            "用银行卡付的午饭25元" to "",
            "用微信零钱付的午饭25元" to "微信零钱",
            "用零钱付的午饭25元" to "微信零钱",
            "用花呗付的午饭25元" to "蚂蚁花呗",
            "用白条付的午饭25元" to "京东白条",
            "用余额宝付的午饭25元" to "余额宝"
        )
        for ((input, expectedAccount) in textCases) {
            val draft = localParseOne(input)
            assertEquals("文字入口账户匹配错误：$input", expectedAccount, draft.paymentAccountName)
        }

        val payMethods = listOf(
            "微信" to "",
            "微信绑卡" to "",
            "支付宝" to "",
            "银行卡" to "",
            "微信零钱" to "微信零钱",
            "零钱" to "微信零钱",
            "花呗" to "蚂蚁花呗",
            "白条" to "京东白条",
            "余额宝" to "余额宝"
        )
        val csv = buildString {
            appendLine("日期时间,收支类型,分类,金额(元),支付方式,交易对方,商品说明,备注")
            payMethods.forEachIndexed { index, (payMethod, _) ->
                val hour = (index + 1).toString().padStart(2, '0')
                appendLine("2026-12-19 $hour:30:00,支出,,25.00,$payMethod,瑞幸咖啡,,")
            }
        }
        val parsed = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, categories, accounts, platforms)
        assertNull(parsed.errorMessage)
        assertEquals(payMethods.size, parsed.items.size)

        payMethods.forEachIndexed { index, (payMethod, expectedAccount) ->
            val item = parsed.items[index]
            if (expectedAccount.isEmpty()) {
                assertNull("CSV 支付方式「$payMethod」不应匹配账户", item.paymentAccountId)
                assertNull("CSV 支付方式「$payMethod」不应有账户名", item.paymentAccountName)
            } else {
                assertNotNull("CSV 支付方式「$payMethod」应匹配账户", item.paymentAccountId)
                assertEquals("CSV 支付方式「$payMethod」账户错误", expectedAccount, item.paymentAccountName)
            }
        }
    }

    @Test
    fun t04_wechatChannelTextDoesNotGuessAccountAndFollowsPlatformRule() {
        val wechat = localParseOne("用微信付的午饭25元")
        assertEquals("微信/支付宝直转", wechat.platformName)
        assertEquals("", wechat.paymentAccountName)
        assertEquals(25.0, wechat.amountYuan, 0.001)
        assertEquals("三餐正餐", wechat.categoryName)
    }

    @Test
    fun t04_aiDraftAdapterNormalizesMerchantCategoryAndChannelAccount() {
        val emptyCategory = normalizeModel(
            AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 28.0,
                categoryName = "",
                merchant = "瑞幸咖啡"
            )
        )
        assertEquals("奶茶咖啡", emptyCategory.categoryName)
        assertEquals("瑞幸咖啡", emptyCategory.merchant)

        val wrongLegalCategory = normalizeModel(
            AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 28.0,
                categoryName = "三餐正餐",
                merchant = "瑞幸咖啡"
            )
        )
        assertEquals("错误合法分类也应被商户证据纠正", "奶茶咖啡", wrongLegalCategory.categoryName)
        assertEquals(emptyCategory.categoryName, wrongLegalCategory.categoryName)

        val unknownNoCategory = normalizeModel(
            AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 35.0,
                categoryName = "",
                merchant = "老王杂货铺"
            )
        )
        assertEquals("待分类", unknownNoCategory.categoryName)

        val wechatAccount = normalizeModel(
            AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 25.0,
                categoryName = "",
                merchant = "瑞幸咖啡",
                paymentAccountName = "微信"
            )
        )
        assertEquals("模型给渠道词「微信」时账户必须留空", "", wechatAccount.paymentAccountName)
        assertEquals("奶茶咖啡", wechatAccount.categoryName)
    }

    @Test
    fun t04_localParserExcludesArchivedCategories() {
        val archivedCategories = categories.map {
            if (it.name == "奶茶咖啡") it.copy(isArchived = true) else it
        }
        val drafts = localParse("瑞幸咖啡28元", cats = archivedCategories)
        assertEquals(1, drafts.size)
        assertEquals(
            "归档的「奶茶咖啡」不应参与匹配，缺少其他匹配时应为待分类",
            "待分类",
            drafts.single().categoryName
        )
    }

    // ================= 兼容性 =================

    @Test
    fun compat_billFingerprintNormalizeMerchantKeepsLegacyRule() {
        assertEquals("瑞幸咖啡", BillFingerprint.normalizeMerchant(" 瑞幸 咖啡 "))
        assertEquals("abc", BillFingerprint.normalizeMerchant("ＡＢＣ"))
        assertEquals("", BillFingerprint.normalizeMerchant("   "))
    }

    @Test
    fun compat_externalBillImporterStillParsesLegacyMinimalCsv() {
        val legacyCsv = """
            交易时间,收/支,金额(元),支付方式,商户
            2026-12-17 08:15:00,支出,12.50,零钱,瑞幸咖啡
        """.trimIndent()
        val parsed = ExternalBillImporter.parseCsv(
            rawText = legacyCsv,
            preferredSource = BillImportSource.GENERIC,
            categories = categories,
            accounts = accounts,
            platforms = platforms
        )
        assertNull(parsed.errorMessage)
        assertEquals(1, parsed.items.size)
        val item = parsed.items.single()
        assertEquals(RootType.EXPENSE, item.rootType)
        assertEquals(1250L, item.amountCents)
        assertEquals("奶茶咖啡", item.categoryName)
        assertEquals(categories.first { it.name == "奶茶咖啡" }.id, item.categoryId)
        assertEquals("微信零钱", item.paymentAccountName)
        assertEquals(accounts.first { it.name == "微信零钱" }.id, item.paymentAccountId)
        assertTrue("CSV 指纹不应为空", item.fingerprint.isNotBlank())
        assertEquals(item.fingerprint, BillFingerprint.compute(item))
    }
}

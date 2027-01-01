package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiDraftCatalogAdapter
import com.tuanji.bookkeeping.ai.AiRawDraft
import com.tuanji.bookkeeping.ai.AnalyticsQueryEngine
import com.tuanji.bookkeeping.ai.LocalBookkeepingParser
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.BillFingerprint
import com.tuanji.bookkeeping.domain.BillImportPlanner
import com.tuanji.bookkeeping.domain.BillImportSource
import com.tuanji.bookkeeping.domain.BillImportTarget
import com.tuanji.bookkeeping.domain.ExternalBillImporter
import com.tuanji.bookkeeping.domain.ExternalBillSelectionPolicy
import com.tuanji.bookkeeping.domain.ImportedBillPreview
import com.tuanji.bookkeeping.ui.components.formatAiDraftConfirmToast
import com.tuanji.bookkeeping.engine.bookkeeping.BookkeepingTextParser
import com.tuanji.bookkeeping.engine.bookkeeping.IntentClassifier
import com.tuanji.bookkeeping.engine.bookkeeping.ParseInput
import com.tuanji.bookkeeping.engine.bookkeeping.ParseIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** A06/A07 引擎接入 app 入口后的 T03/T04/T07 集成回归（纯 JVM）。 */
class A06A07IntegrationTest {

    private fun cat(id: Long, root: RootType, parentId: Long?, name: String) = CategoryEntity(
        id = id,
        rootType = root,
        parentId = parentId,
        name = name,
        iconKey = "icon_$id",
        colorHex = 0xFF112233
    )

    private val categories: List<CategoryEntity> = listOf(
        cat(100, RootType.EXPENSE, null, "餐饮美食"),
        cat(101, RootType.EXPENSE, 100, "三餐正餐"),
        cat(102, RootType.EXPENSE, 100, "奶茶咖啡"),
        cat(103, RootType.EXPENSE, 100, "零食水果"),
        cat(104, RootType.EXPENSE, 100, "聚餐宵夜"),
        cat(105, RootType.EXPENSE, 100, "买菜做饭"),
        cat(110, RootType.EXPENSE, null, "交通出行"),
        cat(111, RootType.EXPENSE, 110, "地铁公交"),
        cat(112, RootType.EXPENSE, 110, "打车网约车"),
        cat(113, RootType.EXPENSE, 110, "高铁机票"),
        cat(114, RootType.EXPENSE, 110, "加油停车"),
        cat(115, RootType.EXPENSE, 110, "车辆养护"),
        cat(120, RootType.EXPENSE, null, "日用购物"),
        cat(121, RootType.EXPENSE, 120, "日用百货"),
        cat(122, RootType.EXPENSE, 120, "服饰鞋包"),
        cat(123, RootType.EXPENSE, 120, "数码电子"),
        cat(124, RootType.EXPENSE, 120, "美妆护肤"),
        cat(130, RootType.EXPENSE, null, "居家生活"),
        cat(131, RootType.EXPENSE, 130, "房租房贷"),
        cat(132, RootType.EXPENSE, 130, "水电燃气"),
        cat(133, RootType.EXPENSE, 130, "话费宽带"),
        cat(134, RootType.EXPENSE, 130, "物业维修"),
        cat(140, RootType.EXPENSE, null, "数字订阅"),
        cat(141, RootType.EXPENSE, 140, "AI 工具订阅"),
        cat(142, RootType.EXPENSE, 140, "影音会员"),
        cat(143, RootType.EXPENSE, 140, "云盘软件"),
        cat(150, RootType.EXPENSE, null, "休闲娱乐"),
        cat(151, RootType.EXPENSE, 150, "电影演出"),
        cat(152, RootType.EXPENSE, 150, "游戏充值"),
        cat(153, RootType.EXPENSE, 150, "旅行度假"),
        cat(154, RootType.EXPENSE, 150, "运动健身"),
        cat(160, RootType.EXPENSE, null, "医疗健康"),
        cat(161, RootType.EXPENSE, 160, "看病买药"),
        cat(162, RootType.EXPENSE, 160, "体检保健"),
        cat(170, RootType.EXPENSE, null, "人情社交"),
        cat(171, RootType.EXPENSE, 170, "请客吃饭"),
        cat(172, RootType.EXPENSE, 170, "礼物红包"),
        cat(173, RootType.EXPENSE, 170, "孝敬长辈"),
        cat(180, RootType.EXPENSE, null, "宠物育儿"),
        cat(181, RootType.EXPENSE, 180, "宠物口粮"),
        cat(182, RootType.EXPENSE, 180, "医疗洗护"),
        cat(183, RootType.EXPENSE, 180, "宠物医疗"),
        cat(190, RootType.EXPENSE, null, "教育学习"),
        cat(191, RootType.EXPENSE, 190, "学费培训"),
        cat(192, RootType.EXPENSE, 190, "书籍文具"),
        cat(200, RootType.EXPENSE, null, "育儿成长"),
        cat(201, RootType.EXPENSE, 200, "母婴用品"),
        cat(202, RootType.EXPENSE, 200, "早教托育"),
        cat(210, RootType.EXPENSE, null, "保险保障"),
        cat(211, RootType.EXPENSE, 210, "社保医保"),
        cat(212, RootType.EXPENSE, 210, "商业保险"),
        cat(300, RootType.INCOME, null, "职业收入"),
        cat(301, RootType.INCOME, 300, "工资薪水"),
        cat(302, RootType.INCOME, 300, "奖金绩效"),
        cat(303, RootType.INCOME, 300, "副业兼职"),
        cat(310, RootType.INCOME, null, "理财收益"),
        cat(311, RootType.INCOME, 310, "余额宝/理财通"),
        cat(312, RootType.INCOME, 310, "利息分红"),
        cat(320, RootType.INCOME, null, "其他进账"),
        cat(321, RootType.INCOME, 320, "红包礼金"),
        cat(322, RootType.INCOME, 320, "闲置二手"),
        cat(400, RootType.EXCLUDED, null, "信用还款"),
        cat(401, RootType.EXCLUDED, 400, "信用卡还款"),
        cat(402, RootType.EXCLUDED, 400, "花呗/白条还款"),
        cat(410, RootType.EXCLUDED, null, "资金划转"),
        cat(411, RootType.EXCLUDED, 410, "账户互转"),
        cat(412, RootType.EXCLUDED, 410, "转入余额宝/理财通"),
        cat(413, RootType.EXCLUDED, 410, "提现充值"),
        cat(420, RootType.EXCLUDED, null, "往来垫付"),
        cat(421, RootType.EXCLUDED, 420, "帮人代付/AA垫付"),
        cat(422, RootType.EXCLUDED, 420, "借出与收回")
    )

    private val ledgers: List<LedgerEntity> = listOf(
        LedgerEntity(id = 1, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, isDefault = true),
        LedgerEntity(id = 2, name = "旅行出行", iconKey = "ledger_travel", colorHex = 0xFF29B6F6),
        LedgerEntity(id = 3, name = "人情往来", iconKey = "ledger_social", colorHex = 0xFFFF8A65),
        LedgerEntity(id = 4, name = "数码与订阅", iconKey = "ledger_tech", colorHex = 0xFF7E57C2),
        LedgerEntity(id = 5, name = "公司报销", iconKey = "ledger_work", colorHex = 0xFF26A69A)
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
        account(13, "蚂蚁花呗", AccountGroupType.CREDIT, "支付宝", liability = true),
        account(14, "京东白条", AccountGroupType.CREDIT, "京东金融", liability = true),
        account(15, "招行信用卡", AccountGroupType.CREDIT, "招商银行", liability = true),
        account(16, "Visa 外币/双标卡", AccountGroupType.CREDIT, "Visa", liability = true),
        account(17, "Mastercard 万事达卡", AccountGroupType.CREDIT, "Mastercard", liability = true),
        account(18, "超市储值卡", AccountGroupType.STORED_VALUE, "山姆/沃尔玛/商超"),
        account(19, "咖啡/餐饮充值卡", AccountGroupType.STORED_VALUE, "商户储值卡"),
        account(20, "现金钱包", AccountGroupType.CASH, "现金")
    )

    private val today = "2026-12-19"

    private fun localParse(input: String, todayDate: String = today): com.tuanji.bookkeeping.domain.AiTransactionDraft =
        LocalBookkeepingParser.parse(
            input = input,
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = todayDate
        ).single()

    // ==== T03 ====
    @Test
    fun t03_localParser_extractsActualAmountsDatesAndSegments() {
        val bundle = localParse("原价100元，优惠20元，实付80元")
        assertEquals(80.0, bundle.amountYuan, 0.001)
        assertEquals(today, bundle.occurredDate)

        val rent = localParse("房租1,200元")
        assertEquals(1200.0, rent.amountYuan, 0.001)
        assertEquals("房租房贷", rent.categoryName)

        val chinese = localParse("中午三十八块五")
        assertEquals(38.5, chinese.amountYuan, 0.001)

        val multi = LocalBookkeepingParser.parse(
            input = "昨天午饭25，今天地铁4",
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals(2, multi.size)
        assertEquals(25.0, multi[0].amountYuan, 0.001)
        assertEquals("2026-12-18", multi[0].occurredDate)
        assertEquals("三餐正餐", multi[0].categoryName)
        assertEquals(4.0, multi[1].amountYuan, 0.001)
        assertEquals("2026-12-19", multi[1].occurredDate)
        assertEquals("地铁公交", multi[1].categoryName)

        val taxi = localParse("12月3日打车45元")
        assertEquals(45.0, taxi.amountYuan, 0.001)
        assertEquals("2026-12-03", taxi.occurredDate)
        assertEquals("打车网约车", taxi.categoryName)
    }

    // ==== T04 文字入口 ====
    @Test
    fun t04_localParser_matchesCategoriesAndNeverGuessesAccounts() {
        val cases = listOf(
            "瑞幸咖啡28元" to "奶茶咖啡",
            "滴滴出行32元" to "打车网约车",
            "医院挂号50元" to "看病买药",
            "猫看病200元" to "宠物医疗",
            "天猫买鞋199元" to "服饰鞋包",
            "学费3000元" to "学费培训",
            "老王杂货铺35元" to "待分类"
        )
        for ((input, expectedCategory) in cases) {
            val draft = localParse(input)
            assertEquals("分类错误：$input", expectedCategory, draft.categoryName)
        }
        assertEquals("瑞幸咖啡", localParse("瑞幸咖啡28元").merchant)
        assertEquals("滴滴出行", localParse("滴滴出行32元").merchant)
        assertEquals("", localParse("老王杂货铺35元").merchant)
        assertEquals("美团", localParse("美团外卖午饭25元").platformName)

        // 微信/微信绑卡是支付渠道词，不等于微信零钱
        assertEquals("", localParse("微信付的午饭25元").paymentAccountName)
        assertEquals("", localParse("微信绑卡付的午饭25元").paymentAccountName)
        assertEquals("微信零钱", localParse("微信零钱付的午饭25元").paymentAccountName)
        assertEquals("蚂蚁花呗", localParse("用花呗付的午饭25元").paymentAccountName)
    }

    // ==== T04 外部 CSV 入口 ====
    @Test
    fun t04_externalBillImporter_matchesSameEvidenceAsTextEntry() {
        val csv = """
            日期时间,收支类型,分类,金额(元),支付方式,交易对方,商品说明,备注
            2026-12-19 09:00:00,支出,,18.00,零钱,瑞幸咖啡,生椰拿铁,
            2026-12-19 10:00:00,支出,,32.00,零钱,滴滴出行,,
            2026-12-19 11:00:00,支出,,50.00,零钱,医院挂号,,
            2026-12-19 12:00:00,支出,,200.00,零钱,猫看病,,
            2026-12-19 13:00:00,支出,,199.00,零钱,天猫买鞋,,
            2026-12-19 14:00:00,支出,,3000.00,零钱,学费,,
            2026-12-19 15:00:00,支出,,35.00,微信,老王杂货铺,,
            2026-12-19 16:00:00,支出,,25.00,,老王杂货铺,,
        """.trimIndent()

        val result = ExternalBillImporter.parseCsv(csv, BillImportSource.GENERIC, categories, accounts, platforms)
        assertNull(result.errorMessage)
        assertEquals(8, result.items.size)

        val localInputs = listOf(
            "瑞幸咖啡28元",
            "滴滴出行32元",
            "医院挂号50元",
            "猫看病200元",
            "天猫买鞋199元",
            "学费3000元",
            "老王杂货铺35元",
            "老王杂货铺25元"
        )
        val expectedNames = listOf(
            "奶茶咖啡", "打车网约车", "看病买药", "宠物医疗",
            "服饰鞋包", "学费培训", "待分类", "待分类"
        )
        for (i in expectedNames.indices) {
            assertEquals("CSV 行 $i 分类应与文字入口一致", expectedNames[i], result.items[i].categoryName)
            assertEquals(expectedNames[i], localParse(localInputs[i]).categoryName)
        }
        assertEquals("待分类", result.items[6].categoryName)
        assertEquals(0L, result.items[6].categoryId)
        assertNull(result.items[6].paymentAccountId) // 支付方式“微信”≠微信零钱
        assertEquals("待分类", result.items[7].categoryName)
        assertNull(result.items[7].paymentAccountId) // 空支付方式 + GENERIC
        assertEquals(1L, result.items[0].paymentAccountId) // “零钱”在明确别名下命中微信零钱

        // WeChat 账单：零钱→微信零钱；微信/微信绑卡 不猜零钱
        val wechatCsv = """
            微信支付账单明细
            ----------------------
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态
            2026-12-19 09:00:00,商户消费,瑞幸咖啡,生椰拿铁,支出,18.00,零钱,支付成功
            2026-12-19 10:00:00,商户消费,瑞幸咖啡,生椰拿铁,支出,18.00,微信,支付成功
            2026-12-19 11:00:00,商户消费,瑞幸咖啡,生椰拿铁,支出,18.00,微信绑卡,支付成功
        """.trimIndent()
        val wx = ExternalBillImporter.parseCsv(wechatCsv, BillImportSource.GENERIC, categories, accounts, platforms)
        assertEquals(BillImportSource.WECHAT, wx.detectedSource)
        assertEquals(3, wx.items.size)
        assertEquals(1L, wx.items[0].paymentAccountId)
        assertEquals("微信零钱", wx.items[0].paymentAccountName)
        assertNull(wx.items[1].paymentAccountId)
        assertNull(wx.items[2].paymentAccountId)
        assertTrue(wx.items.all { it.categoryName == "奶茶咖啡" })
    }

    @Test fun digitalPaymentStaysSeparateFromMerchantAndPlatformEvenWhenTheModelGuessesCash() {
        val postal = account(51, "邮储储蓄卡", AccountGroupType.DEBIT_CARD, "中国邮政储蓄银行")
        val catalog = accounts + postal + account(52, "数字人民币", AccountGroupType.CASH, "现金")
        val raw = AiRawDraft(amountYuan = 18.0, merchant = "瑞幸咖啡", platformName = "邮政数币", paymentAccountName = "现金钱包")
        val normalized = AiDraftCatalogAdapter.normalize(raw, categories, ledgers, people, platforms, catalog, today)
        assertEquals(51L, normalized.paymentAccountId)
        assertEquals("瑞幸咖啡", normalized.merchant)
        assertEquals("", normalized.platformName)
        val wrong = normalized.copy(paymentAccountName = "现金钱包", merchant = "邮政数币")
        val corrected = AiDraftCatalogAdapter.verifyDigitalPayment("用邮政数币在瑞幸买咖啡18元", wrong, catalog)
        assertEquals("瑞幸咖啡", corrected.merchant)
        assertEquals("邮储储蓄卡", corrected.paymentAccountName)
        assertEquals(52L, AiDraftCatalogAdapter.verifyDigitalPayment("数字人民币买咖啡18", wrong, catalog).paymentAccountId)
    }

    // ==== T04 模型草稿夹具 ====
    @Test
    fun t04_aiDraftAdapter_normalizesModelOutputAgainstCatalog() {
        val missingCategory = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 28.0,
                categoryName = "",
                ledgerNames = emptyList(),
                merchant = "瑞幸咖啡",
                note = "生椰拿铁",
                occurredDate = ""
            ),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("奶茶咖啡", missingCategory.categoryName)
        assertEquals("瑞幸咖啡", missingCategory.merchant)
        assertEquals(listOf("日常账本"), missingCategory.ledgerNames)
        assertEquals(today, missingCategory.occurredDate)
        assertEquals(8, missingCategory.draftId.length)
        assertEquals("生椰拿铁", missingCategory.note)

        // 模型显式给了合法分类，但与商户证据冲突时以证据为准
        val conflictingCategory = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 18.0,
                categoryName = "三餐正餐",
                merchant = "瑞幸咖啡",
                note = "早餐"
            ),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("奶茶咖啡", conflictingCategory.categoryName)

        // 商户无证据时保留模型给出的合法显式分类；完全无依据才是待分类
        val explicitOnly = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 15.0, categoryName = "三餐正餐", merchant = "老王杂货铺"),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("三餐正餐", explicitOnly.categoryName)
        val unknown = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 35.0, categoryName = "", merchant = "老王杂货铺"),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("待分类", unknown.categoryName)

        val modelCases = listOf(
            "滴滴出行" to "打车网约车",
            "医院挂号" to "看病买药",
            "猫看病" to "宠物医疗",
            "天猫买鞋" to "服饰鞋包",
            "学费" to "学费培训"
        )
        for ((merchant, expectedCategory) in modelCases) {
            val draft = AiDraftCatalogAdapter.normalize(
                raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 10.0, categoryName = "", merchant = merchant),
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            )
            assertEquals("模型夹具分类错误：$merchant", expectedCategory, draft.categoryName)
        }

        // 商户为空时从备注规范出品牌，并据此证据分类
        val fromNote = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 18.0, categoryName = "", merchant = "", note = "瑞幸咖啡拿铁"),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("瑞幸咖啡", fromNote.merchant)
        assertEquals("奶茶咖啡", fromNote.categoryName)

        // 平台“微信”命中目录平台，但账户仍不猜零钱
        val wechat = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(
                rootType = "EXPENSE",
                amountYuan = 20.0,
                categoryName = "",
                platformName = "微信",
                paymentAccountName = "微信"
            ),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("微信/支付宝直转", wechat.platformName)
        assertEquals("", wechat.paymentAccountName)

        val exactPlatform = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 20.0, platformName = "美团"),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("美团", exactPlatform.platformName)

        // 账户别名与渠道词
        assertEquals(
            "蚂蚁花呗",
            AiDraftCatalogAdapter.normalize(
                raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 20.0, paymentAccountName = "花呗"),
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).paymentAccountName
        )
        assertEquals(
            "微信零钱",
            AiDraftCatalogAdapter.normalize(
                raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 20.0, paymentAccountName = "微信零钱"),
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).paymentAccountName
        )
        for (channelOnly in listOf("微信绑卡", "支付宝", "银行卡", "微信支付")) {
            assertEquals(
                "",
                AiDraftCatalogAdapter.normalize(
                    raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 20.0, paymentAccountName = channelOnly),
                    categories = categories,
                    ledgers = ledgers,
                    people = people,
                    platforms = platforms,
                    accounts = accounts,
                    today = today
                ).paymentAccountName
            )
        }

        // 归档目录项不参与；非法日期回退今天；账本/关联人只保留目录内未归档项
        val archivedCats = categories.map { if (it.name == "奶茶咖啡") it.copy(isArchived = true) else it }
        val archivedResult = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 18.0, categoryName = "奶茶咖啡", merchant = "瑞幸咖啡"),
            categories = archivedCats,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals("待分类", archivedResult.categoryName)

        val meta = AiDraftCatalogAdapter.normalize(
            raw = AiRawDraft(
                rootType = "NOT_A_ROOT",
                amountYuan = 12.0,
                categoryName = "三餐正餐",
                ledgerNames = listOf("不存在账本", "旅行出行", "旅行出行"),
                personName = "饭搭子",
                occurredDate = "2026-02-30"
            ),
            categories = categories,
            ledgers = ledgers,
            people = people,
            platforms = platforms,
            accounts = accounts,
            today = today
        )
        assertEquals(RootType.EXPENSE, meta.rootType)
        assertEquals(listOf("旅行出行"), meta.ledgerNames)
        assertEquals("饭搭子", meta.personName)
        assertEquals(today, meta.occurredDate)
        assertEquals(
            "",
            AiDraftCatalogAdapter.normalize(
                raw = AiRawDraft(rootType = "EXPENSE", amountYuan = 12.0, personName = "不存在的人"),
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).personName
        )
        assertEquals("", AiRawDraft().categoryName)
    }

    // ==== T07 查询时间窗与意图一致性 ====
    @Test
    fun t07_analyticsWindowYesterdayAndLastWeekMatchQueryIntent() {
        val zone = ZoneId.systemDefault()
        fun millis(dateTime: LocalDateTime): Long =
            dateTime.atZone(zone).toInstant().toEpochMilli()

        val now = millis(LocalDateTime.of(2026, 12, 19, 15, 30))

        val yesterday = AnalyticsQueryEngine.inferPeriodWindow("昨天花了多少", now)
        assertEquals("昨天", yesterday.title)
        assertEquals(millis(LocalDateTime.of(2026, 12, 18, 0, 0)), yesterday.startMillis)
        assertEquals(millis(LocalDateTime.of(2026, 12, 18, 23, 59, 59, 999_000_000)), yesterday.endMillis)

        val lastWeek = AnalyticsQueryEngine.inferPeriodWindow("上周呢", now)
        assertEquals("上周", lastWeek.title)
        assertEquals(millis(LocalDateTime.of(2026, 12, 7, 0, 0)), lastWeek.startMillis)
        assertEquals(millis(LocalDateTime.of(2026, 12, 13, 23, 59, 59, 999_000_000)), lastWeek.endMillis)

        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("昨天花了多少"))
        assertEquals(ParseIntent.QUERY, IntentClassifier.classify("上周呢"))
        val engineInput = ParseInput(
            text = "昨天花了多少",
            referenceDate = LocalDate.of(2026, 12, 19),
            referenceTimeMillis = now,
            zoneId = "Asia/Shanghai"
        )
        val parsedQuery = BookkeepingTextParser.parse(engineInput)
        assertEquals(ParseIntent.QUERY, parsedQuery.intent)
        assertTrue(parsedQuery.segments.isEmpty())
        assertEquals(ParseIntent.QUERY, BookkeepingTextParser.parse(engineInput.copy(text = "上周呢")).intent)

        assertTrue(
            LocalBookkeepingParser.parse(
                input = "昨天花了多少",
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).isEmpty()
        )
        assertTrue(
            LocalBookkeepingParser.parse(
                input = "上周呢",
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).isEmpty()
        )
        // 修正/退款不新建草稿
        assertTrue(
            LocalBookkeepingParser.parse(
                input = "不对，是支付宝",
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).isEmpty()
        )
        assertTrue(
            LocalBookkeepingParser.parse(
                input = "退款80元",
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).isEmpty()
        )
        // 显式非法日期不静默冒充今天出草稿
        assertTrue(
            LocalBookkeepingParser.parse(
                input = "2月30日打车45元",
                categories = categories,
                ledgers = ledgers,
                people = people,
                platforms = platforms,
                accounts = accounts,
                today = today
            ).isEmpty()
        )
    }

    // ==== CSV 导入筛选回归（保留未勾选重复原支出给冲减映射） ====
    @Test
    fun importSelection_keepsUnselectedDuplicateOriginalForOffsetMapping() {
        val original = ImportedBillPreview(
            occurredAtMillis = 1_000L,
            rootType = RootType.EXPENSE,
            amountCents = 10_000L,
            categoryId = 104L,
            categoryName = "聚餐宵夜",
            merchant = "海底捞火锅",
            note = "",
            paymentAccountId = 1L,
            paymentAccountName = "微信零钱",
            platformId = null,
            selected = false,
            sourceRecordId = 12L,
            offsetKind = null,
            offsetTargetRef = null
        ).let {
            it.copy(
                fingerprint = BillFingerprint.compute(
                    it.occurredAtMillis,
                    it.amountCents,
                    it.merchant,
                    RootType.EXPENSE.name
                )
            )
        }
        val offset = original.copy(
            occurredAtMillis = 2_000L,
            amountCents = 5_000L,
            selected = true,
            sourceRecordId = 13L,
            offsetKind = OffsetKind.REFUND,
            offsetTargetRef = 12L,
            fingerprint = ""
        )
        val pendingNormal = original.copy(
            occurredAtMillis = 3_000L,
            amountCents = 2_500L,
            categoryId = 0L,
            categoryName = "待分类",
            merchant = "老王杂货铺",
            selected = true,
            sourceRecordId = 14L,
            fingerprint = ""
        )

        val decision = ExternalBillSelectionPolicy.prepare(listOf(original, offset, pendingNormal))
        // A11：待分类普通行照常进入导入规划（落库时按方向映射为系统“待分类”），不再阻断整次导入
        assertEquals(1, decision.pendingCategoryCount)
        assertTrue(decision.hasImportableSelected)
        assertTrue(decision.itemsForPlanner.any { it.sourceRecordId == 14L && it.selected })
        assertTrue(decision.itemsForPlanner.any { it.sourceRecordId == 12L && !it.selected })

        val existing = TransactionEntity(
            id = 99L,
            rootType = RootType.EXPENSE,
            amountCents = 10_000L,
            categoryId = 104L,
            occurredAtMillis = 1_000L,
            merchant = "海底捞火锅"
        )
        val plan = BillImportPlanner.plan(decision.itemsForPlanner, listOf(existing))
        assertEquals(1, plan.normalToInsert.size)
        assertEquals(14L, plan.normalToInsert.single().sourceRecordId)
        assertEquals(1, plan.offsetsToInsert.size)
        assertEquals(BillImportTarget.Existing(99L), plan.offsetsToInsert.first().target)
        assertTrue(plan.skippedOffsets.isEmpty())
    }

    @Test
    fun aiDraftConfirmToast_reportsSavedAndFailedCounts() {
        assertEquals(
            "已一键记入 1 笔账单 ✅",
            formatAiDraftConfirmToast(savedCount = 1, failedCount = 0)
        )
        assertEquals(
            "已一键记入 1 笔，另有 1 笔失败",
            formatAiDraftConfirmToast(savedCount = 1, failedCount = 1)
        )
        assertEquals("入账失败，请稍后重试", formatAiDraftConfirmToast(0, 1))
        assertNull(formatAiDraftConfirmToast(0, 0))
    }
}

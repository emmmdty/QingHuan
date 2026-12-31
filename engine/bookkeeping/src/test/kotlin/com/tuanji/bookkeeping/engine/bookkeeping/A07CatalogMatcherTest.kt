package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A07CatalogMatcherTest {

    private fun categoriesFixture(): List<CatalogCategory> {
        val list = mutableListOf<CatalogCategory>()
        var nextId = 1L

        fun group(rootType: String, name: String, children: List<String>) {
            val rootId = nextId++
            list.add(CatalogCategory(rootId, rootType, null, name))
            children.forEach { child ->
                list.add(CatalogCategory(nextId++, rootType, rootId, child))
            }
        }

        group("EXPENSE", "餐饮美食", listOf("三餐正餐", "奶茶咖啡", "零食水果", "聚餐宵夜", "买菜做饭"))
        group("EXPENSE", "交通出行", listOf("地铁公交", "打车网约车", "高铁机票", "加油停车", "车辆养护"))
        group("EXPENSE", "日用购物", listOf("日用百货", "服饰鞋包", "数码电子", "美妆护肤"))
        group("EXPENSE", "居家生活", listOf("房租房贷", "水电燃气", "话费宽带", "物业维修"))
        group("EXPENSE", "数字订阅", listOf("AI 工具订阅", "影音会员", "云盘软件"))
        group("EXPENSE", "休闲娱乐", listOf("电影演出", "游戏充值", "旅行度假", "运动健身"))
        group("EXPENSE", "医疗健康", listOf("看病买药", "体检保健"))
        group("EXPENSE", "人情社交", listOf("请客吃饭", "礼物红包", "孝敬长辈"))
        group("EXPENSE", "宠物育儿", listOf("宠物口粮", "医疗洗护", "宠物医疗"))
        group("EXPENSE", "教育学习", listOf("学费培训", "书籍文具"))
        group("EXPENSE", "育儿成长", listOf("母婴用品", "早教托育"))
        group("EXPENSE", "保险保障", listOf("社保医保", "商业保险"))

        group("INCOME", "职业收入", listOf("工资薪水", "奖金绩效", "副业兼职"))
        group("INCOME", "理财收益", listOf("余额宝/理财通", "利息分红"))
        group("INCOME", "其他进账", listOf("红包礼金", "闲置二手"))

        group("EXCLUDED", "信用还款", listOf("信用卡还款", "花呗/白条还款"))
        group("EXCLUDED", "资金划转", listOf("账户互转", "转入余额宝/理财通", "提现充值"))
        group("EXCLUDED", "往来垫付", listOf("帮人代付/AA垫付", "借出与收回"))

        return list
    }

    private fun platformsFixture(): List<CatalogPlatform> = listOf(
        CatalogPlatform(1, "线下门店"),
        CatalogPlatform(2, "美团"),
        CatalogPlatform(3, "淘宝/天猫"),
        CatalogPlatform(4, "京东"),
        CatalogPlatform(5, "拼多多"),
        CatalogPlatform(6, "抖音商城"),
        CatalogPlatform(7, "山姆/盒马"),
        CatalogPlatform(8, "滴滴/高德打车"),
        CatalogPlatform(9, "官网/App订阅"),
        CatalogPlatform(10, "微信/支付宝直转")
    )

    private fun accountsFixture(): List<CatalogAccount> = listOf(
        CatalogAccount(1, "微信零钱", "微信支付"),
        CatalogAccount(2, "微信零钱通", "微信支付"),
        CatalogAccount(3, "支付宝余额", "支付宝"),
        CatalogAccount(4, "余额宝", "支付宝"),
        CatalogAccount(5, "微信理财通", "腾讯理财通"),
        CatalogAccount(6, "支付宝基金理财", "蚂蚁财富"),
        CatalogAccount(7, "招商银行储蓄卡", "招商银行"),
        CatalogAccount(8, "工商银行储蓄卡", "中国工商银行"),
        CatalogAccount(9, "建设银行储蓄卡", "中国建设银行"),
        CatalogAccount(10, "农业银行储蓄卡", "中国农业银行"),
        CatalogAccount(11, "中国银行储蓄卡", "中国银行"),
        CatalogAccount(12, "交通银行储蓄卡", "中国交通银行"),
        CatalogAccount(13, "蚂蚁花呗", "支付宝", isLiability = true),
        CatalogAccount(14, "京东白条", "京东金融", isLiability = true),
        CatalogAccount(15, "招行信用卡", "招商银行", isLiability = true),
        CatalogAccount(16, "Visa 外币/双标卡", "Visa", isLiability = true),
        CatalogAccount(17, "Mastercard 万事达卡", "Mastercard", isLiability = true),
        CatalogAccount(18, "超市储值卡", "山姆/沃尔玛/商超"),
        CatalogAccount(19, "咖啡/餐饮充值卡", "商户储值卡"),
        CatalogAccount(20, "现金钱包", "现金")
    )

    private fun cat(rootType: String, text: String, categories: List<CatalogCategory> = categoriesFixture()): String? =
        CategoryMatcher.match(rootType, listOf(text), categories)?.name

    @Test
    fun merchantNormalizer_matchesExistingFingerprintNormalization() {
        assertEquals("星巴克咖啡", MerchantNormalizer.normalize(" 星巴克\u3000咖啡\t"))
        assertEquals("applestore", MerchantNormalizer.normalize("  Ａｐｐｌｅ\tStore  "))
        assertEquals("abc", MerchantNormalizer.normalize("ＡＢＣ"))
        assertEquals("", MerchantNormalizer.normalize("   "))
    }

    @Test
    fun canonicalMerchant_coversKnownBrandsAndUnknownReturnsEmpty() {
        assertEquals("瑞幸咖啡", MerchantNormalizer.canonicalMerchant("瑞幸"))
        assertEquals("瑞幸咖啡", MerchantNormalizer.canonicalMerchant("瑞幸咖啡"))
        assertEquals("星巴克", MerchantNormalizer.canonicalMerchant("星巴克"))
        assertEquals("滴滴出行", MerchantNormalizer.canonicalMerchant("滴滴"))
        assertEquals("滴滴出行", MerchantNormalizer.canonicalMerchant("滴滴出行"))
        assertEquals("美团", MerchantNormalizer.canonicalMerchant("美团外卖"))
        assertEquals("饿了么", MerchantNormalizer.canonicalMerchant("饿了么"))
        assertEquals("天猫", MerchantNormalizer.canonicalMerchant("天猫买鞋"))
        assertEquals("淘宝", MerchantNormalizer.canonicalMerchant("淘宝"))
        assertEquals("京东", MerchantNormalizer.canonicalMerchant("京东商城"))
        assertEquals("拼多多", MerchantNormalizer.canonicalMerchant("拼多多"))
        assertEquals("山姆", MerchantNormalizer.canonicalMerchant("山姆会员商店"))
        assertEquals("盒马", MerchantNormalizer.canonicalMerchant("盒马鲜生"))
        assertEquals("海底捞", MerchantNormalizer.canonicalMerchant("海底捞火锅"))
        assertEquals("麦当劳", MerchantNormalizer.canonicalMerchant("麦当劳"))
        assertEquals("肯德基", MerchantNormalizer.canonicalMerchant("肯德基"))
        assertEquals("霸王茶姬", MerchantNormalizer.canonicalMerchant("霸王茶姬"))
        assertEquals("喜茶", MerchantNormalizer.canonicalMerchant("喜茶"))
        assertEquals("蜜雪冰城", MerchantNormalizer.canonicalMerchant("蜜雪冰城"))
        assertEquals("OpenCode Go", MerchantNormalizer.canonicalMerchant("opencode"))
        assertEquals("OpenCode Go", MerchantNormalizer.canonicalMerchant("OpenCode"))
        assertEquals("苹果商店", MerchantNormalizer.canonicalMerchant("App Store"))
        assertEquals("苹果商店", MerchantNormalizer.canonicalMerchant("苹果商店"))
        assertEquals("", MerchantNormalizer.canonicalMerchant(""))
        assertEquals("", MerchantNormalizer.canonicalMerchant("老王杂货铺"))
    }

    @Test
    fun t04_categoryMatchingCoversRequiredInputs() {
        val categories = categoriesFixture()
        assertEquals("奶茶咖啡", cat("EXPENSE", "瑞幸", categories))
        assertEquals("打车网约车", cat("EXPENSE", "滴滴", categories))
        assertEquals("看病买药", cat("EXPENSE", "医院挂号", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "猫看病", categories))
        assertEquals("服饰鞋包", cat("EXPENSE", "天猫买鞋", categories))
        assertEquals("学费培训", cat("EXPENSE", "学费", categories))
        assertNull(cat("EXPENSE", "微信绑卡", categories))
        assertNull(cat("EXPENSE", "老王杂货铺", categories))
        assertNull(cat("EXPENSE", "未知商户", categories))
    }

    @Test
    fun explicitCategoryNamesTakePriorityAndRootsDoNotFallToFirstLeaf() {
        val categories = categoriesFixture()
        assertEquals("奶茶咖啡", CategoryMatcher.match("EXPENSE", listOf("滴滴", "奶茶咖啡"), categories)?.name)
        assertEquals("餐饮美食", cat("EXPENSE", "餐饮美食", categories))
        assertEquals("交通出行", cat("EXPENSE", "交通出行", categories))
        assertEquals("AI 工具订阅", cat("EXPENSE", "AI 工具订阅", categories))
        assertEquals("奶茶咖啡", CategoryMatcher.match("EXPENSE", listOf("", "", "瑞幸咖啡", ""), categories)?.name)
    }

    @Test
    fun longestOrMostSpecificKeywordWins() {
        val categories = categoriesFixture()
        assertEquals("宠物医疗", cat("EXPENSE", "猫看病", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "猫咪看病", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "宠物医院", categories))
        assertEquals("看病买药", cat("EXPENSE", "医院挂号", categories))
        assertEquals("服饰鞋包", cat("EXPENSE", "运动鞋", categories))
        assertEquals("商业保险", cat("EXPENSE", "车险", categories))
        assertEquals("商业保险", cat("EXPENSE", "医疗保险", categories))
        assertEquals("车辆养护", cat("EXPENSE", "车辆维修", categories))
        assertEquals("车辆养护", cat("EXPENSE", "保养", categories))
        assertEquals("请客吃饭", cat("EXPENSE", "请客吃饭", categories))
        assertEquals("礼物红包", cat("EXPENSE", "请客", categories))
        assertEquals("高铁机票", cat("EXPENSE", "机票", categories))
        assertEquals("旅行度假", cat("EXPENSE", "酒店", categories))
        assertEquals("话费宽带", cat("EXPENSE", "话费充值", categories))
        assertEquals("三餐正餐", cat("EXPENSE", "买面包25元", categories))
        assertEquals("三餐正餐", cat("EXPENSE", "包子", categories))
        assertEquals("三餐正餐", cat("EXPENSE", "买包子", categories))
        assertEquals("三餐正餐", cat("EXPENSE", "馒头", categories))
        assertEquals("三餐正餐", cat("EXPENSE", "早点", categories))
        assertEquals("服饰鞋包", cat("EXPENSE", "买包", categories))
        assertEquals("服饰鞋包", cat("EXPENSE", "双肩包", categories))
        assertEquals("服饰鞋包", cat("EXPENSE", "皮包", categories))
    }

    @Test
    fun petMedicalBeatsHumanHospitalKeywordsForPetContexts() {
        val categories = categoriesFixture()
        assertEquals("宠物医疗", cat("EXPENSE", "带猫去医院200元", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "猫去医院", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "带狗去医院", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "猫住院", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "狗医院", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "宠物药", categories))
        assertEquals("宠物医疗", cat("EXPENSE", "猫看病", categories))
        assertEquals("看病买药", cat("EXPENSE", "医院挂号", categories))
    }

    @Test
    fun socialInsuranceKeywordsMatchSocialInsuranceCategory() {
        val categories = categoriesFixture()
        assertEquals("社保医保", cat("EXPENSE", "交医保500元", categories))
        assertEquals("社保医保", cat("EXPENSE", "社保", categories))
        assertEquals("商业保险", cat("EXPENSE", "车险", categories))
        assertEquals("商业保险", cat("EXPENSE", "医疗险", categories))
    }

    @Test
    fun categoryMatchingCoversAdditionalExpenseKeywords() {
        val categories = categoriesFixture()
        assertEquals("奶茶咖啡", cat("EXPENSE", "霸王茶姬", categories))
        assertEquals("三餐正餐", cat("EXPENSE", "午饭", categories))
        assertEquals("聚餐宵夜", cat("EXPENSE", "海底捞", categories))
        assertEquals("零食水果", cat("EXPENSE", "水果", categories))
        assertEquals("买菜做饭", cat("EXPENSE", "菜市场", categories))
        assertEquals("地铁公交", cat("EXPENSE", "地铁", categories))
        assertEquals("加油停车", cat("EXPENSE", "停车", categories))
        assertEquals("日用百货", cat("EXPENSE", "山姆", categories))
        assertEquals("数码电子", cat("EXPENSE", "iPad", categories))
        assertEquals("美妆护肤", cat("EXPENSE", "护肤品", categories))
        assertEquals("房租房贷", cat("EXPENSE", "房租", categories))
        assertEquals("水电燃气", cat("EXPENSE", "水电", categories))
        assertEquals("物业维修", cat("EXPENSE", "物业", categories))
        assertEquals("AI 工具订阅", cat("EXPENSE", "OpenCode", categories))
        assertEquals("影音会员", cat("EXPENSE", "腾讯视频", categories))
        assertEquals("云盘软件", cat("EXPENSE", "iCloud", categories))
        assertEquals("电影演出", cat("EXPENSE", "电影票", categories))
        assertEquals("游戏充值", cat("EXPENSE", "steam", categories))
        assertEquals("运动健身", cat("EXPENSE", "健身房", categories))
        assertEquals("体检保健", cat("EXPENSE", "体检", categories))
        assertEquals("宠物口粮", cat("EXPENSE", "猫粮", categories))
        assertEquals("孝敬长辈", cat("EXPENSE", "爸妈", categories))
        assertEquals("母婴用品", cat("EXPENSE", "奶粉", categories))
    }

    @Test
    fun categoryMatchingIsDirectionIsolated() {
        val categories = categoriesFixture()
        assertNull(cat("EXPENSE", "工资", categories))
        assertNull(cat("EXPENSE", "收到退款", categories))
        assertNull(cat("EXPENSE", "还信用卡", categories))
        assertNull(cat("INCOME", "瑞幸", categories))
        assertNull(cat("INCOME", "收到退款", categories))
        assertNull(cat("EXCLUDED", "瑞幸", categories))
        assertEquals("奶茶咖啡", cat("expense", "瑞幸", categories))
        assertEquals("奶茶咖啡", cat(" Expense ", "瑞幸", categories))

        assertEquals("工资薪水", cat("INCOME", "工资", categories))
        assertEquals("奖金绩效", cat("INCOME", "奖金", categories))
        assertEquals("副业兼职", cat("INCOME", "兼职", categories))
        assertEquals("余额宝/理财通", cat("INCOME", "余额宝收益", categories))
        assertEquals("利息分红", cat("INCOME", "利息", categories))
        assertEquals("红包礼金", cat("INCOME", "红包", categories))
        assertEquals("闲置二手", cat("INCOME", "闲置卖出", categories))

        assertEquals("信用卡还款", cat("EXCLUDED", "还信用卡", categories))
        assertEquals("花呗/白条还款", cat("EXCLUDED", "还花呗", categories))
        assertEquals("账户互转", cat("EXCLUDED", "转账", categories))
        assertEquals("转入余额宝/理财通", cat("EXCLUDED", "余额宝", categories))
        assertEquals("提现充值", cat("EXCLUDED", "充值", categories))
        assertEquals("帮人代付/AA垫付", cat("EXCLUDED", "AA", categories))
        assertEquals("借出与收回", cat("EXCLUDED", "借出", categories))
        assertNull(cat("EXCLUDED", "还款", categories))
    }

    @Test
    fun unknownAndAmbiguousHintsReturnNullWithoutFirstCategoryFallback() {
        val categories = categoriesFixture()
        assertNull(CategoryMatcher.match("EXPENSE", emptyList(), categories))
        assertNull(CategoryMatcher.match("EXPENSE", listOf("", "   "), categories))
        assertNull(cat("EXPENSE", "装修", categories))
        assertNull(cat("EXPENSE", "转账", categories))
        assertNull(CategoryMatcher.match("EXPENSE", listOf("瑞幸", "滴滴"), categories))
        assertNull(cat("EXPENSE", "房租水电", categories))
        assertNull(CategoryMatcher.match("EXPENSE", listOf("瑞幸"), emptyList()))

        val rootOnly = listOf(CatalogCategory(1, "EXPENSE", null, "教育培训"))
        assertEquals("教育培训", CategoryMatcher.match("EXPENSE", listOf("学费"), rootOnly)?.name)

        val unrelatedRoot = listOf(CatalogCategory(1, "EXPENSE", null, "餐饮美食"))
        assertNull(CategoryMatcher.match("EXPENSE", listOf("瑞幸"), unrelatedRoot))
    }

    @Test
    fun archivedCategoriesAreExcluded() {
        val categories = categoriesFixture()
        val noMilkTea = categories.map { if (it.name == "奶茶咖啡") it.copy(archived = true) else it }
        assertNull(cat("EXPENSE", "瑞幸", noMilkTea))
        assertNull(cat("EXPENSE", "奶茶咖啡", noMilkTea))

        val noTransportRoot = categories.map { if (it.name == "交通出行") it.copy(archived = true) else it }
        assertNull(cat("EXPENSE", "交通出行", noTransportRoot))

        val noShopLeaf = categories.map { if (it.name == "服饰鞋包") it.copy(archived = true) else it }
        assertNull(cat("EXPENSE", "天猫买鞋", noShopLeaf))
    }

    @Test
    fun categoryFallbacksAreStrictAndNeverFallThroughToUnrelatedCategories() {
        val categories = categoriesFixture()
        val noPetMedical = categories.filter { it.name != "宠物医疗" }
        assertEquals("医疗洗护", cat("EXPENSE", "猫看病", noPetMedical))

        val noPetMedicalAtAll = categories.filter { it.name != "宠物医疗" && it.name != "医疗洗护" }
        assertNull(cat("EXPENSE", "猫看病", noPetMedicalAtAll))

        val noVehicleCare = categories.filter { it.name != "车辆养护" }
        assertNull(cat("EXPENSE", "保养", noVehicleCare))

        val noInsurance = categories.filter { it.name != "商业保险" }
        assertNull(cat("EXPENSE", "车险", noInsurance))
    }

    @Test
    fun channelMatcherMatchesPlatformNameFragmentsAndFallbackBySource() {
        val platforms = platformsFixture()
        assertEquals("微信/支付宝直转", ChannelMatcher.match(listOf("微信"), platforms)?.name)
        assertEquals("微信/支付宝直转", ChannelMatcher.match(listOf("微信绑卡"), platforms)?.name)
        assertEquals("微信/支付宝直转", ChannelMatcher.match(listOf("支付宝支付"), platforms)?.name)
        assertEquals("淘宝/天猫", ChannelMatcher.match(listOf("天猫"), platforms)?.name)
        assertEquals("淘宝/天猫", ChannelMatcher.match(listOf("淘宝/天猫"), platforms)?.name)
        assertEquals("滴滴/高德打车", ChannelMatcher.match(listOf("滴滴出行"), platforms)?.name)
        assertEquals("滴滴/高德打车", ChannelMatcher.match(listOf("高德"), platforms)?.name)
        assertEquals("山姆/盒马", ChannelMatcher.match(listOf("山姆"), platforms)?.name)
        assertEquals("山姆/盒马", ChannelMatcher.match(listOf("盒马鲜生"), platforms)?.name)
        assertEquals("官网/App订阅", ChannelMatcher.match(listOf("App订阅"), platforms)?.name)
        assertEquals("美团", ChannelMatcher.match(listOf("美团外卖"), platforms)?.name)
        assertNull(ChannelMatcher.match(listOf("OpenCode"), platforms))
        assertNull(ChannelMatcher.match(listOf("老王杂货铺"), platforms))
        assertNull(ChannelMatcher.match(listOf("淘宝", "京东"), platforms))

        assertEquals("微信/支付宝直转", ChannelMatcher.match(emptyList(), platforms, "WECHAT")?.name)
        assertEquals("微信/支付宝直转", ChannelMatcher.match(listOf("老王"), platforms, "WECHAT")?.name)
        assertEquals("淘宝/天猫", ChannelMatcher.match(emptyList(), platforms, "ALIPAY")?.name)
        assertNull(ChannelMatcher.match(emptyList(), platforms, "GENERIC"))
        assertNull(ChannelMatcher.match(emptyList(), platforms, null))
    }

    @Test
    fun channelMatcherExcludesArchivedAndFallbackDoesNotGuess() {
        val platforms = platformsFixture()
        val noDirect = platforms.map { if (it.name == "微信/支付宝直转") it.copy(archived = true) else it }
        assertNull(ChannelMatcher.match(listOf("微信"), noDirect))
        assertEquals("线下门店", ChannelMatcher.match(emptyList(), noDirect, "WECHAT")?.name)

        val noTaobao = platforms.map { if (it.name == "淘宝/天猫") it.copy(archived = true) else it }
        assertNull(ChannelMatcher.match(listOf("天猫"), noTaobao))
        assertEquals("线下门店", ChannelMatcher.match(emptyList(), noTaobao, "ALIPAY")?.name)

        val noOffline = platforms.map { if (it.name == "线下门店") it.copy(archived = true) else it }
        assertNull(ChannelMatcher.match(emptyList(), platforms.map { if (it.name in setOf("淘宝/天猫", "线下门店")) it.copy(archived = true) else it }, "ALIPAY"))
        assertEquals("微信/支付宝直转", ChannelMatcher.match(emptyList(), noOffline, "WECHAT")?.name)
    }

    @Test
    fun accountMatcherDoesNotTreatChannelWordsAsWalletBalances() {
        val accounts = accountsFixture()
        assertNull(AccountMatcher.match("微信", null, accounts))
        assertNull(AccountMatcher.match("微信", "WECHAT", accounts))
        assertNull(AccountMatcher.match("微信绑卡", null, accounts))
        assertNull(AccountMatcher.match("微信支付", null, accounts))
        assertNull(AccountMatcher.match("绑定银行卡", null, accounts))
        assertNull(AccountMatcher.match("银行卡", null, accounts))
        assertNull(AccountMatcher.match("支付宝", null, accounts))
        assertNull(AccountMatcher.match("支付宝支付", null, accounts))
    }

    @Test
    fun accountMatcherMatchesExplicitAliasesAndFullNames() {
        val accounts = accountsFixture()
        assertEquals("微信零钱", AccountMatcher.match("微信零钱", null, accounts)?.name)
        assertEquals("微信零钱", AccountMatcher.match("零钱", null, accounts)?.name)
        assertEquals("微信零钱", AccountMatcher.match("零钱", "WECHAT", accounts)?.name)
        assertEquals("微信零钱通", AccountMatcher.match("零钱通", null, accounts)?.name)
        assertEquals("微信零钱通", AccountMatcher.match("微信零钱通", null, accounts)?.name)
        assertEquals("微信理财通", AccountMatcher.match("理财通", null, accounts)?.name)
        assertEquals("蚂蚁花呗", AccountMatcher.match("花呗", null, accounts)?.name)
        assertEquals("蚂蚁花呗", AccountMatcher.match("支付宝花呗", null, accounts)?.name)
        assertEquals("蚂蚁花呗", AccountMatcher.match("蚂蚁花呗", null, accounts)?.name)
        assertEquals("京东白条", AccountMatcher.match("白条", null, accounts)?.name)
        assertEquals("余额宝", AccountMatcher.match("余额宝", null, accounts)?.name)
        assertEquals("支付宝余额", AccountMatcher.match("支付宝余额", null, accounts)?.name)
        assertEquals("余额宝", AccountMatcher.match("支付宝余额宝", null, accounts)?.name)
        assertEquals("微信零钱", AccountMatcher.match("微信零钱", null, accounts)?.name)
        assertEquals("现金钱包", AccountMatcher.match("现金", null, accounts)?.name)
        assertEquals("超市储值卡", AccountMatcher.match("储值卡", null, accounts)?.name)
        assertEquals("Visa 外币/双标卡", AccountMatcher.match("Visa", null, accounts)?.name)
        assertEquals("Visa 外币/双标卡", AccountMatcher.match("visa", null, accounts)?.name)
        assertEquals("Mastercard 万事达卡", AccountMatcher.match("万事达", null, accounts)?.name)
        assertEquals("Mastercard 万事达卡", AccountMatcher.match("mastercard", null, accounts)?.name)
    }

    @Test
    fun accountMatcherMatchesBankCardsAndCreditCards() {
        val accounts = accountsFixture()
        assertEquals("招商银行储蓄卡", AccountMatcher.match("招行", null, accounts)?.name)
        assertEquals("招商银行储蓄卡", AccountMatcher.match("招商银行", null, accounts)?.name)
        assertEquals("招商银行储蓄卡", AccountMatcher.match("招行卡", null, accounts)?.name)
        assertEquals("招行信用卡", AccountMatcher.match("招行信用卡", null, accounts)?.name)
        assertEquals("招行信用卡", AccountMatcher.match("招商银行信用卡", null, accounts)?.name)
        assertEquals("招行信用卡", AccountMatcher.match("信用卡", null, accounts)?.name)
        assertEquals("工商银行储蓄卡", AccountMatcher.match("工行", null, accounts)?.name)
        assertEquals("建设银行储蓄卡", AccountMatcher.match("建行", null, accounts)?.name)
        assertEquals("农业银行储蓄卡", AccountMatcher.match("农行", null, accounts)?.name)
        assertEquals("中国银行储蓄卡", AccountMatcher.match("中行", null, accounts)?.name)
        assertEquals("交通银行储蓄卡", AccountMatcher.match("交行", null, accounts)?.name)
        assertNull(AccountMatcher.match("工行信用卡", null, accounts))
        assertNull(AccountMatcher.match("银行", null, accounts))
        assertNull(AccountMatcher.match("老王", null, accounts))

        // 仅存信用卡时，银行简称不得默认匹配信用卡；同银行多张储蓄卡时留空不猜。
        val creditOnlyCmb = accounts.filterNot { it.name == "招商银行储蓄卡" }
        assertNull(AccountMatcher.match("招行卡", null, creditOnlyCmb))
        val twoCmbDebit = accounts + CatalogAccount(98, "星港招商银行储蓄卡(0916)", "招商银行")
        assertNull(AccountMatcher.match("招行卡", null, twoCmbDebit))

        val twoCreditCards = accounts + CatalogAccount(99, "工行信用卡", "中国工商银行", isLiability = true)
        assertNull(AccountMatcher.match("信用卡", null, twoCreditCards))
        assertEquals("工商银行储蓄卡", AccountMatcher.match("工行卡", null, twoCreditCards)?.name)
        assertEquals("招行信用卡", AccountMatcher.match("招行信用卡", null, twoCreditCards)?.name)
        assertEquals("招行信用卡", AccountMatcher.match("招商银行信用卡", null, twoCreditCards)?.name)
        assertEquals("工行信用卡", AccountMatcher.match("工行信用卡", null, twoCreditCards)?.name)
    }

    @Test
    fun accountMatcherBlankHintUsesSourceChannelOnly() {
        val accounts = accountsFixture()
        assertEquals("微信零钱", AccountMatcher.match("", "WECHAT", accounts)?.name)
        assertEquals("微信零钱", AccountMatcher.match("   ", "WECHAT", accounts)?.name)
        assertEquals("微信零钱", AccountMatcher.match("/", "WECHAT", accounts)?.name)
        assertEquals("支付宝余额", AccountMatcher.match("", "ALIPAY", accounts)?.name)
        assertEquals("支付宝余额", AccountMatcher.match("/", "ALIPAY", accounts)?.name)
        assertNull(AccountMatcher.match("", "GENERIC", accounts))
        assertNull(AccountMatcher.match("", null, accounts))
        assertNull(AccountMatcher.match("/", null, accounts))
        assertNull(AccountMatcher.match("", "OTHER", accounts))
    }

    @Test
    fun accountMatcherExcludesArchivedAccountsAndNeverZeroChangeToChangeTong() {
        val accounts = accountsFixture()
        val noWechatBalance = accounts.map { if (it.name == "微信零钱") it.copy(archived = true) else it }
        assertNull(AccountMatcher.match("零钱", null, noWechatBalance))
        assertNull(AccountMatcher.match("", "WECHAT", noWechatBalance))
        assertNull(AccountMatcher.match("微信零钱", null, noWechatBalance))
        assertNull(AccountMatcher.match("/", "WECHAT", noWechatBalance))
        assertEquals("微信零钱通", AccountMatcher.match("零钱通", null, noWechatBalance)?.name)
        assertEquals("微信零钱通", AccountMatcher.match("微信零钱通", null, noWechatBalance)?.name)

        val onlyChangeTong = noWechatBalance.filter { it.name != "微信理财通" }
        assertNull(AccountMatcher.match("", "WECHAT", onlyChangeTong))

        val noHuabei = accounts.map { if (it.name == "蚂蚁花呗") it.copy(archived = true) else it }
        assertNull(AccountMatcher.match("花呗", null, noHuabei))
        assertNull(AccountMatcher.match("支付宝花呗", null, noHuabei))

        val noCreditCard = accounts.map { if (it.name == "招行信用卡") it.copy(archived = true) else it }
        assertNull(AccountMatcher.match("信用卡", null, noCreditCard))
        assertEquals("招商银行储蓄卡", AccountMatcher.match("招行", null, noCreditCard)?.name)

        val noYuebao = accounts.map { if (it.name == "余额宝") it.copy(archived = true) else it }
        assertNull(AccountMatcher.match("余额宝", null, noYuebao))

        val noAlipayBalance = accounts.map { if (it.name == "支付宝余额") it.copy(archived = true) else it }
        assertNull(AccountMatcher.match("", "ALIPAY", noAlipayBalance))
        assertNull(AccountMatcher.match("/", "ALIPAY", noAlipayBalance))
        assertEquals("余额宝", AccountMatcher.match("支付宝余额宝", null, noAlipayBalance)?.name)
    }

    @Test
    fun digitalRmbUsesExistingDigitalAccountAndNeverFallsBackToCash() {
        val accounts = accountsFixture() + listOf(
            CatalogAccount(21, "邮政数币", "中国邮政储蓄银行"),
            CatalogAccount(22, "数字人民币", "数字人民币")
        )
        assertEquals("邮政数币", AccountMatcher.match("邮政数币", null, accounts)?.name)
        assertEquals("数字人民币", AccountMatcher.match("数字人民币", null, accounts)?.name)
        assertNull(AccountMatcher.match("数字人民币", null, accounts.filter { it.id != 22L }))
        val card = CatalogAccount(23, "邮储储蓄卡", "中国邮政储蓄银行")
        val cards = listOf(card, accounts.last())
        assertEquals(card, AccountMatcher.match("用邮政数币买午饭28", null, cards))
        assertEquals(card, AccountMatcher.matchCapture("邮政数字人民币", cards))
        assertEquals(card, AccountMatcher.queryCandidates("查邮政数币支出", cards).single())
        assertNull(AccountMatcher.match("宁波银行数币", null, cards))
        assertNull(AccountMatcher.match("邮政数币", null, cards + card.copy(id = 24)))
        assertNull(AccountMatcher.match("数字人民币", null, accountsFixture()))
        assertNull(AccountMatcher.match("数字人民币", null, accountsFixture().filter { it.name != "现金钱包" }))
    }

    @Test
    fun accountDescriptionCanOverrideBrandBasedCreditInference() {
        val account = CatalogAccount(
            30, "招商银行万事达信用卡", "招商银行万事达储蓄卡", isLiability = true
        )
        assertEquals(account, AccountMatcher.match("万事达", null, listOf(account)))
        assertEquals(account, AccountMatcher.queryCandidates("今年用万事达花了多少", listOf(account)).single())
        assertFalse(AccountMatcher.effectiveLiability(account))
    }

    @Test
    fun userAccountSettingsOverrideVisaAndMastercardLiabilityWithoutBrandHardcoding() {
        val masterDebit = CatalogAccount(
            31, "招商银行万事达信用卡", "招商银行", isLiability = false, groupType = "DEBIT_CARD"
        )
        val visaDebit = CatalogAccount(
            32, "招商银行Visa", "招商银行", isLiability = false, groupType = "DEBIT_CARD"
        )
        val visaCredit = CatalogAccount(
            33, "中信银行Visa", "中信银行", isLiability = true, groupType = "CREDIT"
        )
        assertFalse(AccountMatcher.effectiveLiability(masterDebit))
        assertFalse(AccountMatcher.effectiveLiability(visaDebit))
        assertTrue(AccountMatcher.effectiveLiability(visaCredit))
        assertEquals(masterDebit, AccountMatcher.match("招行万事达储蓄卡", null, listOf(masterDebit)))
        assertEquals(visaDebit, AccountMatcher.match("招行Visa储蓄卡", null, listOf(visaDebit)))
        assertTrue(AccountMatcher.queryCandidates("今年用招行Visa储蓄卡花了多少", listOf(visaDebit)).contains(visaDebit))
        assertTrue(AccountMatcher.queryCandidates("今年用中信Visa储蓄卡花了多少", listOf(visaCredit)).isEmpty())
    }

    @Test
    fun queryCategoryAcceptsCommonDiningAliasForRenamedCatalog() {
        val categories = listOf(CatalogCategory(40, "EXPENSE", null, "餐饮食品"))
        assertEquals("餐饮食品", cat("EXPENSE", "餐饮美食", categories))
    }
}

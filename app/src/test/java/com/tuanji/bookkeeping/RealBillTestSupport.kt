package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.CatalogAdapters
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.ai.LocalConversation
import com.tuanji.bookkeeping.ai.answer
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.CategoryMatcher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@Serializable
data class RealBillRow(
    val sampleId: String,
    val date: String,
    val direction: String,
    val amountCents: Long,
    val merchant: String,
    val account: String,
    val channel: String,
    val categoryL1: String,
    val categoryL2: String
)

@Serializable
data class SampleStats(
    val count: Int = 0,
    val directionCounts: Map<String, Int> = emptyMap(),
    val directionAmountsCents: Map<String, Long> = emptyMap(),
    val monthly: Map<String, Map<String, Long>> = emptyMap(),
    val channelCounts: Map<String, Int> = emptyMap(),
    val l1Counts: Map<String, Int> = emptyMap(),
    val merchantDistinct: Int = 0,
    val dateMin: String = "",
    val dateMax: String = "",
    val rowsSha256: String = ""
)

@Serializable
data class SampleRowsFixture(
    val fixtureVersion: Int = 1,
    val seed: Long = 0,
    val count: Int = 0,
    val stats: SampleStats = SampleStats(),
    val rows: List<RealBillRow> = emptyList()
)

@Serializable
data class DirectionStat(val count: Int = 0, val amountCents: Long = 0)

@Serializable
data class DatasetDate(
    val min: String = "",
    val max: String = "",
    val formats: Map<String, Int> = emptyMap(),
    val yearCounts: Map<String, Int> = emptyMap()
)

@Serializable
data class DatasetAmount(
    val minCents: Long = 0,
    val maxCents: Long = 0,
    val totalCents: Long = 0,
    val zeroCount: Int = 0,
    val negativeCount: Int = 0,
    val integerCount: Int = 0,
    val moreThanTwoDecimalsCount: Int = 0,
    val buckets: Map<String, Int> = emptyMap()
)

@Serializable
data class DatasetColumn(
    val name: String,
    val filled: Int = 0,
    val distinct: Int? = null,
    val types: Map<String, Int> = emptyMap()
)

@Serializable
data class L1Stat(val name: String, val count: Int, val amountCents: Long)

@Serializable
data class DatasetStats(
    val fixtureVersion: Int = 1,
    val sourceFile: String = "",
    val sourceSha256: String = "",
    val rowCount: Int = 0,
    val columns: List<DatasetColumn> = emptyList(),
    val date: DatasetDate = DatasetDate(),
    val directions: Map<String, DirectionStat> = emptyMap(),
    val amount: DatasetAmount = DatasetAmount(),
    val yearly: Map<String, Map<String, Long>> = emptyMap(),
    val monthly: Map<String, Map<String, Long>> = emptyMap(),
    val l1ByDirection: Map<String, List<L1Stat>> = emptyMap()
)

@Serializable
data class ExpectedDraft(
    val rootType: String,
    val amountCents: Long,
    val categoryName: String,
    val occurredDate: String
)

@Serializable
data class CaseSource(
    val sampleId: String = "",
    val merchant: String = "",
    val categoryL2: String = ""
)

@Serializable
data class BookkeepingCase(
    val id: String,
    val text: String,
    val expected: ExpectedDraft,
    val source: CaseSource = CaseSource()
)

@Serializable
data class RejectionCase(
    val id: String,
    val text: String,
    val localAction: String,
    val modelExpectedAction: String,
    val reason: String
)

@Serializable
data class NaturalCasesFixture(
    val fixtureVersion: Int = 1,
    val referenceDate: String,
    val referenceTime: String,
    val timezone: String,
    val bookkeepingCases: List<BookkeepingCase> = emptyList(),
    val rejectionCases: List<RejectionCase> = emptyList()
)

object RealBillFixtures {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun resourceText(name: String): String =
        requireNotNull(RealBillFixtures::class.java.classLoader?.getResourceAsStream(name)) {
            "缺少测试资源 $name，请运行 scripts/derive_real_bill_samples.py 生成"
        }.bufferedReader(Charsets.UTF_8).use { it.readText() }

    val datasetStats: DatasetStats by lazy { json.decodeFromString<DatasetStats>(resourceText("real-bill/dataset_stats.json")) }
    val sampleRows: SampleRowsFixture by lazy { json.decodeFromString<SampleRowsFixture>(resourceText("real-bill/sample_rows.json")) }
    val naturalCases: NaturalCasesFixture by lazy { json.decodeFromString<NaturalCasesFixture>(resourceText("real-bill/natural_cases.json")) }

    val referenceDate: LocalDate by lazy { LocalDate.parse(naturalCases.referenceDate) }
    val zone: ZoneId by lazy { ZoneId.of(naturalCases.timezone) }
    val referenceMillis: Long by lazy {
        referenceDate.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    }

    fun dateStartMillis(date: String): Long =
        LocalDate.parse(date).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    // 金额和笔数由样本原始方向、月份独立汇总，避免用被测查询自身生成答案。
    fun checkedQueries() = with(RealBillCatalog) {
        val rows = rowsToEntities()
        listOf(
            Triple("这个月花了多少？", 32, 98791L),
            Triple("上个月一共花了多少？", 30, 283893L),
            Triple("这个月收入多少？", 6, 116100L)
        ).map { (text, count, cents) ->
            val turn = LocalConversation.handle(text, categories, ledgers, people, platforms, accounts,
                naturalCases.referenceDate, referenceMillis, zone.id)
            check(turn.drafts.isEmpty() && turn.updatedDraft == null)
            val query = checkNotNull(turn.query) { text }
            val lookup = BillLookup.create(query, categories, referenceMillis)
            val hits = lookup.matching(rows)
            check(hits.size == count && lookup.total(hits) == cents) { text }
            lookup.answer(query.metric, query.title, hits, categories, zone = zone)
        }
    }

    fun rowsToEntities(
        rows: List<RealBillRow> = sampleRows.rows,
        categories: List<CategoryEntity> = RealBillCatalog.categories,
        accounts: List<PaymentAccountEntity> = RealBillCatalog.accounts,
        platforms: List<PlatformEntity> = RealBillCatalog.platforms
    ): List<TransactionEntity> {
        val catalogCategories = CatalogAdapters.categories(categories)
        val accountsByName = accounts.associateBy { it.name }
        val platformsByName = platforms.associateBy { it.name }
        return rows.mapIndexed { index, row ->
            val root = RootType.valueOf(row.direction)
            // 先按真实二级分类，再退回一级分类/商户，避免一级“餐饮食品”和二级“外卖”同长度互相否决。
            val matched = listOf(row.categoryL2, row.categoryL1, row.merchant)
                .asSequence()
                .filter { it.isNotBlank() }
                .mapNotNull { hint ->
                    CategoryMatcher.match(rootType = root.name, hints = listOf(hint), categories = catalogCategories)
                }
                .firstOrNull()
            val categoryId = matched?.id
                ?: PendingCategories.idFor(root)
            val account = mapAccount(row, accountsByName)
            val platform = mapPlatform(row, platformsByName)
            TransactionEntity(
                id = index + 1L,
                rootType = root,
                amountCents = row.amountCents,
                categoryId = categoryId,
                occurredAtMillis = dateStartMillis(row.date),
                merchant = row.merchant,
                platformId = platform?.id,
                paymentAccountId = account?.id,
                note = "",
                createdByAi = false,
                createdAtMillis = dateStartMillis(row.date),
                stableId = "real-${row.sampleId}",
                sourceDraftId = null
            )
        }
    }

    private fun mapAccount(
        row: RealBillRow,
        accountsByName: Map<String, PaymentAccountEntity>
    ): PaymentAccountEntity? {
        val account = row.account
        val name = when {
            row.channel == "微信支付" && "零钱通" in account -> "微信零钱通"
            row.channel == "微信支付" && "零钱" in account -> "微信零钱"
            row.channel == "微信支付" && "工商银行" in account -> "工商银行储蓄卡"
            row.channel == "微信支付" && "邮储" in account -> "邮储银行储蓄卡"
            row.channel == "支付宝" && "余额宝" in account -> "余额宝"
            row.channel == "支付宝" && "花呗" in account -> "蚂蚁花呗"
            row.channel == "支付宝" && "余额" in account -> "支付宝余额"
            row.channel == "支付宝" && "工商银行" in account -> "工商银行储蓄卡"
            row.channel == "支付宝" && "邮储" in account -> "邮储银行储蓄卡"
            row.channel == "支付宝" && "建设银行" in account -> "建设银行储蓄卡"
            row.channel == "支付宝" && "浙江农商" in account -> "浙江农商银行储蓄卡"
            row.channel == "银联" && "邮储" in account -> "邮储银行储蓄卡"
            row.channel == "银联" && "工商银行" in account -> "工商银行储蓄卡"
            row.channel == "银联" && "建设银行" in account -> "建设银行储蓄卡"
            row.channel == "现金" -> "现金钱包"
            row.channel == "储值卡" -> "超市储值卡"
            else -> null
        }
        return name?.let { accountsByName[it] }
    }

    private fun mapPlatform(
        row: RealBillRow,
        platformsByName: Map<String, PlatformEntity>
    ): PlatformEntity? {
        val merchant = row.merchant
        val name = when {
            "京东" in merchant -> "京东"
            "淘宝" in merchant || "天猫" in merchant || "淘工厂" in merchant || "淘票" in merchant -> "淘宝/天猫"
            "美团" in merchant -> "美团"
            "拼多多" in merchant || "多多买菜" in merchant -> "拼多多"
            "抖音" in merchant -> "抖音商城"
            "山姆" in merchant || "盒马" in merchant -> "山姆/盒马"
            "高德" in merchant || "滴滴" in merchant || "花小猪" in merchant -> "滴滴/高德打车"
            "官网" in merchant || "App Store" in merchant -> "官网/App订阅"
            else -> null
        }
        return name?.let { platformsByName[it] }
    }
}

object RealBillCatalog {
    private fun cat(id: Long, root: RootType, parentId: Long?, name: String) = CategoryEntity(
        id = id,
        rootType = root,
        parentId = parentId,
        name = name,
        iconKey = "icon_$id",
        colorHex = 0xFF112233
    )

    val categories: List<CategoryEntity> = listOf(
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

    val ledgers: List<LedgerEntity> = listOf(
        LedgerEntity(id = 1, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, isDefault = true),
        LedgerEntity(id = 2, name = "旅行出行", iconKey = "ledger_travel", colorHex = 0xFF29B6F6),
        LedgerEntity(id = 3, name = "人情往来", iconKey = "ledger_social", colorHex = 0xFFFF8A65),
        LedgerEntity(id = 4, name = "数码与订阅", iconKey = "ledger_tech", colorHex = 0xFF7E57C2),
        LedgerEntity(id = 5, name = "公司报销", iconKey = "ledger_work", colorHex = 0xFF26A69A)
    )

    val people: List<PersonEntity> = listOf(
        PersonEntity(id = 1, parentId = null, name = "朋友", iconKey = "person_friend", colorHex = 0xFF42A5F5),
        PersonEntity(id = 2, parentId = 1, name = "饭搭子", iconKey = "person_foodbuddy", colorHex = 0xFF42A5F5)
    )

    val platforms: List<PlatformEntity> = listOf(
        PlatformEntity(id = 1, name = "线下门店", iconKey = "plat_offline", colorHex = 0xFF26A69A, sortOrder = 1),
        PlatformEntity(id = 2, name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107, sortOrder = 2),
        PlatformEntity(id = 3, name = "淘宝/天猫", iconKey = "plat_taobao", colorHex = 0xFFFF6D00, sortOrder = 3),
        PlatformEntity(id = 4, name = "京东", iconKey = "plat_jd", colorHex = 0xFFE53935, sortOrder = 4),
        PlatformEntity(id = 5, name = "拼多多", iconKey = "plat_pdd", colorHex = 0xFFFF5252, sortOrder = 5),
        PlatformEntity(id = 6, name = "抖音商城", iconKey = "plat_douyin", colorHex = 0xFF37474F, sortOrder = 6),
        PlatformEntity(id = 7, name = "山姆/盒马", iconKey = "plat_fresh", colorHex = 0xFF00ACC1, sortOrder = 7),
        PlatformEntity(id = 8, name = "滴滴/高德打车", iconKey = "plat_ride", colorHex = 0xFFFF9800, sortOrder = 8),
        PlatformEntity(id = 9, name = "官网/App订阅", iconKey = "plat_app", colorHex = 0xFF7E57C2, sortOrder = 9),
        PlatformEntity(id = 10, name = "微信/支付宝直转", iconKey = "plat_direct", colorHex = 0xFF4CAF50, sortOrder = 10)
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

    val accounts: List<PaymentAccountEntity> = listOf(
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
        account(12, "交通银行储蓄卡", AccountGroupType.DEBIT_CARD, "交通银行"),
        account(13, "蚂蚁花呗", AccountGroupType.CREDIT, "支付宝", liability = true),
        account(14, "京东白条", AccountGroupType.CREDIT, "京东金融", liability = true),
        account(15, "招行信用卡", AccountGroupType.CREDIT, "招商银行", liability = true),
        account(16, "Visa 外币/双标卡", AccountGroupType.CREDIT, "Visa", liability = true),
        account(17, "Mastercard 万事达卡", AccountGroupType.CREDIT, "Mastercard", liability = true),
        account(18, "超市储值卡", AccountGroupType.STORED_VALUE, "山姆/沃尔玛/商超"),
        account(19, "咖啡/餐饮充值卡", AccountGroupType.STORED_VALUE, "商户储值卡"),
        account(20, "现金钱包", AccountGroupType.CASH, "现金"),
        account(21, "邮储银行储蓄卡", AccountGroupType.DEBIT_CARD, "中国邮政储蓄银行"),
        account(22, "浙江农商银行储蓄卡", AccountGroupType.DEBIT_CARD, "浙江农商银行")
    )
}

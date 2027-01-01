package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.CatalogAdapters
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

@Serializable
private data class SyntheticManifest(
    val version: Int,
    val seed: Long,
    val referenceDate: String,
    val timezone: String,
    val sha256: Map<String, String>
)

data class EvalFixtures(val cases: NaturalCasesFixture, val samples: SampleRowsFixture)

object RealBillFixtures {
    // Re-pin only after reviewing a generator change. A replacement manifest cannot authorize itself.
    private const val EVAL_MANIFEST_SHA256 = "371ea2fc490ff16cb45026eb496682fab34ff05803cc6f44cd8905794861fa51"

    fun verifiedForEval(read: (String) -> String?): EvalFixtures {
        fun checked(name: String, expected: String): String {
            val text = requireNotNull(read("real-bill/$name")) { "缺少合成资源 $name" }
                .replace("\r\n", "\n")
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
            require(digest == expected) { "合成资源校验失败 $name" }
            return text
        }

        val manifest = Json.decodeFromString<SyntheticManifest>(checked("synthetic_manifest.json", EVAL_MANIFEST_SHA256))
        require(manifest.version == 2 && manifest.seed == 73019L && manifest.sha256.size == 7)
        fun resource(name: String) = checked(name, manifest.sha256.getValue("app/src/test/resources/real-bill/$name"))

        // Parse exactly the verified strings, including the expansion rows used by probeLimits.
        val cases = Json.decodeFromString<NaturalCasesFixture>(resource("natural_cases.json"))
        val samples = Json.decodeFromString<SampleRowsFixture>(resource("sample_rows.json"))
        val stats = Json.decodeFromString<DatasetStats>(resource("dataset_stats.json"))
        require(cases.fixtureVersion == manifest.version && samples.fixtureVersion == manifest.version &&
            stats.fixtureVersion == manifest.version && samples.seed == manifest.seed)
        require(cases.referenceDate == manifest.referenceDate && cases.timezone == manifest.timezone)
        require(cases.bookkeepingCases.size == 32 && cases.rejectionCases.size == 6)
        require(samples.count == 240 && samples.rows.size == samples.count && stats.rowCount == samples.count)
        return EvalFixtures(cases, samples)
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun resourceText(name: String): String =
        requireNotNull(RealBillFixtures::class.java.classLoader?.getResourceAsStream(name)) {
            "缺少测试资源 $name，请运行 scripts/generate_synthetic_fixtures.py 生成"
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
            Triple("这个月花了多少？", 0L, "EXPENSE"),
            Triple("上个月一共花了多少？", 1L, "EXPENSE"),
            Triple("这个月收入多少？", 0L, "INCOME")
        ).map { (text, monthsBack, direction) ->
            val month = referenceDate.minusMonths(monthsBack).toString().take(7)
            val expected = sampleRows.rows.filter { it.direction == direction && it.date.startsWith(month) }
            val count = expected.size
            val cents = expected.sumOf { it.amountCents }
            check(count > 0 && cents > 0)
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
            // 先按样本二级分类，再退回一级分类/商户，避免一级“餐饮食品”和二级“外卖”同长度互相否决。
            val matched = listOf(row.categoryL2, row.categoryL1, row.merchant)
                .asSequence()
                .filter { it.isNotBlank() }
                .mapNotNull { hint ->
                    CategoryMatcher.match(rootType = root.name, hints = listOf(hint), categories = catalogCategories)
                }
                .firstOrNull()
            val categoryId = matched?.id
                ?: PendingCategories.idFor(root)
            val account = accountsByName[row.account]
            val platform = platformsByName[row.merchant]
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
        PersonEntity(id = 2, parentId = 1, name = "阿弦", iconKey = "person_foodbuddy", colorHex = 0xFF42A5F5)
    )

    val platforms: List<PlatformEntity> = listOf(
        PlatformEntity(id = 1, name = "云帆车社", iconKey = "plat_1", colorHex = 0xFF26A69A, sortOrder = 1),
        PlatformEntity(id = 2, name = "织星商城", iconKey = "plat_2", colorHex = 0xFF26A69A, sortOrder = 2),
        PlatformEntity(id = 3, name = "星礁水站", iconKey = "plat_3", colorHex = 0xFF26A69A, sortOrder = 3),
        PlatformEntity(id = 4, name = "绒云铺", iconKey = "plat_4", colorHex = 0xFF26A69A, sortOrder = 4),
        PlatformEntity(id = 5, name = "沙漏便利店", iconKey = "plat_5", colorHex = 0xFF26A69A, sortOrder = 5),
        PlatformEntity(id = 6, name = "微光工房", iconKey = "plat_6", colorHex = 0xFF26A69A, sortOrder = 6),
        PlatformEntity(id = 7, name = "小舟集市", iconKey = "plat_7", colorHex = 0xFF26A69A, sortOrder = 7),
        PlatformEntity(id = 8, name = "雾彩屋", iconKey = "plat_8", colorHex = 0xFF26A69A, sortOrder = 8),
        PlatformEntity(id = 9, name = "星霜商社", iconKey = "plat_9", colorHex = 0xFF26A69A, sortOrder = 9),
        PlatformEntity(id = 10, name = "云莓集", iconKey = "plat_10", colorHex = 0xFF26A69A, sortOrder = 10),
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
        account(1, "月鲸零钱", AccountGroupType.E_WALLET, "微信支付"),
        account(2, "风谷借记卡(9401)", AccountGroupType.DEBIT_CARD, "风谷银行"),
        account(3, "星屿余额", AccountGroupType.E_WALLET, "支付宝"),
        account(4, "风谷信用卡(9402)", AccountGroupType.CREDIT, "风谷银行", liability = true),
        account(5, "云朵零钱包", AccountGroupType.CASH, "云朵"),
        account(6, "星霜会员卡", AccountGroupType.STORED_VALUE, "星霜"),
        account(7, "织星零钱", AccountGroupType.E_WALLET, "织星商城"),
        account(8, "绒云零钱", AccountGroupType.E_WALLET, "绒云铺"),
        account(9, "云莓周转金", AccountGroupType.INVESTMENT, "云莓集"),
        account(10, "极光备用金", AccountGroupType.INVESTMENT, "极光行"),
        account(11, "极光储蓄卡(9403)", AccountGroupType.DEBIT_CARD, "极光行"),
        account(12, "冰河储蓄卡(9404)", AccountGroupType.DEBIT_CARD, "冰河行"),
        account(13, "石星储蓄卡(9405)", AccountGroupType.DEBIT_CARD, "石星行"),
        account(14, "银河储蓄卡(9406)", AccountGroupType.DEBIT_CARD, "银河行"),
        account(15, "静海储蓄卡(9407)", AccountGroupType.DEBIT_CARD, "静海行"),
        account(16, "银叶储蓄卡(9408)", AccountGroupType.DEBIT_CARD, "银叶行"),
        account(17, "雨林储蓄卡(9409)", AccountGroupType.DEBIT_CARD, "雨林行"),
        account(18, "静海信用卡(9410)", AccountGroupType.CREDIT, "静海行", liability = true),
        account(19, "月鲸分期", AccountGroupType.CREDIT, "月鲸馆", liability = true),
        account(20, "织星月付", AccountGroupType.CREDIT, "织星商城", liability = true),
        account(21, "微光双币卡", AccountGroupType.CREDIT, "微光工房", liability = true),
        account(22, "云帆乘车卡", AccountGroupType.STORED_VALUE, "云帆车社")
    )
}

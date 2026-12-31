package com.tuanji.bookkeeping.data.local

import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.AiProviderEntity
import com.tuanji.bookkeeping.data.local.entity.AmortizationItemEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotEntryEntity
import com.tuanji.bookkeeping.data.local.entity.AssetSnapshotPeriodEntity
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.model.ThinkingEffort
import com.tuanji.bookkeeping.domain.BillFingerprint
import java.util.UUID
import java.util.concurrent.TimeUnit

object DemoData {

    suspend fun populateDemoData(db: TuanJiDatabase) {
        val now = System.currentTimeMillis()
        val day = TimeUnit.DAYS.toMillis(1)

        val categories = db.categoryDao().getAllCategories()
        val ledgers = db.ledgerDao().getAllLedgers()
        val people = db.personDao().getAllPeople()
        val platforms = db.platformDao().getAllPlatforms()
        val accounts = db.paymentAccountDao().getAllAccounts()

        fun catId(name: String) = categories.firstOrNull { it.name == name }?.id ?: categories.first().id
        fun ledgerId(name: String) = ledgers.firstOrNull { it.name == name }?.id ?: ledgers.first().id
        fun personId(name: String) = people.firstOrNull { it.name == name }?.id
        fun platId(name: String) = platforms.firstOrNull { it.name == name }?.id
        fun accId(name: String) = accounts.firstOrNull { it.name == name }?.id

        if (db.transactionDao().count() == 0) {
            val sampleTxs = listOf(
                Triple(
                    TransactionEntity(
                        rootType = RootType.EXPENSE,
                        amountCents = 2850,
                        categoryId = catId("奶茶咖啡"),
                        occurredAtMillis = now - 2 * TimeUnit.HOURS.toMillis(1),
                        merchant = "瑞幸咖啡",
                        platformId = platId("线下门店"),
                        paymentAccountId = accId("微信零钱"),
                        note = "生椰拿铁 + 桂花拿铁",
                        createdByAi = true
                    ),
                    listOf(ledgerId("日常账本")),
                    ""
                ),
                Triple(
                    TransactionEntity(
                        rootType = RootType.EXPENSE,
                        amountCents = 26800,
                        categoryId = catId("聚餐宵夜"),
                        occurredAtMillis = now - 1 * day,
                        merchant = "海底捞火锅",
                        platformId = platId("美团"),
                        paymentAccountId = accId("蚂蚁花呗"),
                        personId = personId("饭搭子"),
                        note = "周末和朋友聚餐，团购券抵扣了一点",
                        createdByAi = true
                    ),
                    listOf(ledgerId("日常账本"), ledgerId("人情往来")),
                    ""
                ),
                Triple(
                    TransactionEntity(
                        rootType = RootType.EXPENSE,
                        amountCents = 14800,
                        categoryId = catId("AI 工具订阅"),
                        occurredAtMillis = now - 3 * day,
                        merchant = "OpenCode Go",
                        platformId = platId("官网/App订阅"),
                        paymentAccountId = accId("Visa 外币/双标卡"),
                        note = "本月 AI Coding Plan 订阅续费",
                        createdByAi = false
                    ),
                    listOf(ledgerId("日常账本"), ledgerId("数码与订阅")),
                    ""
                ),
                Triple(
                    TransactionEntity(
                        rootType = RootType.EXPENSE,
                        amountCents = 31900,
                        categoryId = catId("日用百货"),
                        occurredAtMillis = now - 5 * day,
                        merchant = "山姆会员商店",
                        platformId = platId("山姆/盒马"),
                        paymentAccountId = accId("超市储值卡"),
                        personId = personId("妈妈"),
                        note = "给家里采购牛奶水果和纸巾",
                        createdByAi = false
                    ),
                    listOf(ledgerId("日常账本")),
                    ""
                ),
                Triple(
                    TransactionEntity(
                        rootType = RootType.INCOME,
                        amountCents = 1680000,
                        categoryId = catId("工资薪水"),
                        occurredAtMillis = now - 8 * day,
                        merchant = "公司发薪",
                        platformId = platId("微信/支付宝直转"),
                        paymentAccountId = accId("招商银行储蓄卡"),
                        note = "本月税后实发工资",
                        createdByAi = false
                    ),
                    listOf(ledgerId("日常账本")),
                    ""
                ),
                Triple(
                    TransactionEntity(
                        rootType = RootType.EXCLUDED,
                        amountCents = 250000,
                        categoryId = catId("信用卡还款"),
                        occurredAtMillis = now - 6 * day,
                        merchant = "招行掌上生活",
                        platformId = platId("微信/支付宝直转"),
                        paymentAccountId = accId("招商银行储蓄卡"),
                        note = "归还上月招行信用卡账单（不计入重复支出）",
                        createdByAi = false
                    ),
                    listOf(ledgerId("日常账本")),
                    ""
                )
            )
            sampleTxs.forEach { (tx, lIds, _) ->
                val prepared = tx.copy(
                    stableId = UUID.randomUUID().toString(),
                    dedupFingerprint = BillFingerprint.compute(tx)
                )
                val txId = db.transactionDao().insertTransaction(prepared)
                db.transactionDao().insertLedgerRefs(lIds.map { TransactionLedgerCrossRef(txId, it) })
            }
        }

        if (db.assetSnapshotDao().getPeriodsWithEntries().isEmpty()) {
            val cmb = accounts.firstOrNull { it.name == "招商银行储蓄卡" }
            val wechat = accounts.firstOrNull { it.name == "微信零钱" }
            val yuebao = accounts.firstOrNull { it.name == "余额宝" }
            val licaitong = accounts.firstOrNull { it.name == "微信理财通" }
            val huabei = accounts.firstOrNull { it.name == "蚂蚁花呗" }
            val stored = accounts.firstOrNull { it.name == "超市储值卡" }

            fun entry(periodId: Long, acc: PaymentAccountEntity?, balance: Long, note: String = ""): AssetSnapshotEntryEntity? {
                if (acc == null) return null
                return AssetSnapshotEntryEntity(
                    periodId = periodId,
                    accountId = acc.id,
                    accountNameSnapshot = acc.name,
                    groupTypeSnapshot = acc.groupType,
                    iconKeySnapshot = acc.iconKey,
                    colorHexSnapshot = acc.colorHex,
                    balanceCents = balance,
                    isLiability = acc.isLiability,
                    note = note
                )
            }

            val p1 = db.assetSnapshotDao().insertPeriod(
                AssetSnapshotPeriodEntity(
                    title = "上月资产盘点",
                    recordedAtMillis = now - 30 * day,
                    note = "月末定期对账"
                )
            )
            db.assetSnapshotDao().insertEntries(
                listOfNotNull(
                    entry(p1, cmb, 3820000),
                    entry(p1, wechat, 185000),
                    entry(p1, yuebao, 2150000),
                    entry(p1, licaitong, 3200000),
                    entry(p1, stored, 50000, "山姆礼品卡"),
                    entry(p1, huabei, 128000, "待还账单")
                )
            )

            val p2 = db.assetSnapshotDao().insertPeriod(
                AssetSnapshotPeriodEntity(
                    title = "本月资产盘点",
                    recordedAtMillis = now - 2 * day,
                    note = "发薪后盘点，储值卡已用完归零"
                )
            )
            db.assetSnapshotDao().insertEntries(
                listOfNotNull(
                    entry(p2, cmb, 4950000),
                    entry(p2, wechat, 212000),
                    entry(p2, yuebao, 2260000),
                    entry(p2, licaitong, 3450000),
                    entry(p2, stored, 0, "余额已用光，下期自动不再出现"),
                    entry(p2, huabei, 68000, "本月花呗待还")
                )
            )
        }

        if (db.amortizationDao().getAll().isEmpty()) {
            db.amortizationDao().insert(
                AmortizationItemEntity(
                    name = "MacBook Pro 14\"",
                    itemType = AmortizationItemType.DURABLE_ASSET,
                    categoryLabel = "数码主力",
                    iconKey = "shop_digital",
                    colorHex = 0xFF7E57C2,
                    purchasePriceCents = 1399900,
                    extraCostCents = 29900,
                    resaleValueCents = 0,
                    purchaseDateMillis = now - 420 * day,
                    cycleDays = 1460, // 预期用 4 年
                    billingCycleLabel = "预期 4 年",
                    usageCount = 380,
                    status = AmortizationStatus.ACTIVE,
                    note = "含保护壳与贴膜 299 元，每天干活都在用"
                )
            )
            db.amortizationDao().insert(
                AmortizationItemEntity(
                    name = "AI Coding Plan 订阅",
                    itemType = AmortizationItemType.SUBSCRIPTION,
                    categoryLabel = "效率工具",
                    iconKey = "sub_ai",
                    colorHex = 0xFFFF7A90,
                    purchasePriceCents = 14800,
                    purchaseDateMillis = now - 10 * day,
                    cycleDays = 30,
                    billingCycleLabel = "按月",
                    usageCount = 26,
                    status = AmortizationStatus.ACTIVE,
                    note = "日常编程和 AI 记账都在用"
                )
            )
            db.amortizationDao().insert(
                AmortizationItemEntity(
                    name = "微单相机套机",
                    itemType = AmortizationItemType.DURABLE_ASSET,
                    categoryLabel = "兴趣爱好",
                    iconKey = "fun_travel",
                    colorHex = 0xFF29B6F6,
                    purchasePriceCents = 680000,
                    extraCostCents = 45000,
                    resaleValueCents = 0,
                    purchaseDateMillis = now - 260 * day,
                    cycleDays = 1095,
                    billingCycleLabel = "预期 3 年",
                    usageCount = 14,
                    status = AmortizationStatus.IDLE,
                    note = "最近两个月在吃灰，考虑是否出二手"
                )
            )
            db.amortizationDao().insert(
                AmortizationItemEntity(
                    name = "云盘年度超级会员",
                    itemType = AmortizationItemType.SUBSCRIPTION,
                    categoryLabel = "云服务",
                    iconKey = "sub_cloud",
                    colorHex = 0xFF26A69A,
                    purchasePriceCents = 19800,
                    purchaseDateMillis = now - 95 * day,
                    cycleDays = 365,
                    billingCycleLabel = "按年",
                    usageCount = 90,
                    status = AmortizationStatus.ACTIVE,
                    note = "存家庭照片和资料备份"
                )
            )
        }
    }
}


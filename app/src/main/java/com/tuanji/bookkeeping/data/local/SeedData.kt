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
import java.util.concurrent.TimeUnit

object SeedData {

    suspend fun ensureSeeded(db: TuanJiDatabase, preserveCustomCategories: Boolean = false) {
        if (!preserveCustomCategories || db.categoryDao().count() == 0) {
            ensureBuiltInCategories(db)
        }
        PendingCategories.ensure(db)
        if (db.ledgerDao().count() == 0) {
            seedLedgers(db)
        }
        if (db.personDao().count() == 0) {
            seedPeople(db)
        }
        if (db.platformDao().count() == 0) {
            seedPlatforms(db)
        }
        if (db.paymentAccountDao().count() == 0) {
            seedPaymentAccounts(db)
        }
        val existing = db.aiProviderDao().getAll()
        val missing = presets.filter { p -> existing.none { it.name == p.name } }
        if (missing.isNotEmpty()) db.aiProviderDao().insertAll(missing)
    }

    private data class BuiltInCategoryGroup(
        val root: RootType,
        val name: String,
        val icon: String,
        val color: Long,
        val order: Int,
        val children: List<Triple<String, String, Long>>
    )

    private val builtInCategoryGroups: List<BuiltInCategoryGroup> = listOf(
        // === 支出 (EXPENSE) ===
        BuiltInCategoryGroup(
            RootType.EXPENSE, "餐饮美食", "food_rice", 0xFFFF8A65, 1,
            listOf(
                Triple("三餐正餐", "food_bento", 0xFFFF8A65),
                Triple("奶茶咖啡", "food_coffee", 0xFFFFA726),
                Triple("零食水果", "food_fruit", 0xFFFF7043),
                Triple("聚餐宵夜", "food_hotpot", 0xFFEF5350),
                Triple("买菜做饭", "food_veggie", 0xFF66BB6A)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "交通出行", "transport_car", 0xFF42A5F5, 2,
            listOf(
                Triple("地铁公交", "transport_subway", 0xFF42A5F5),
                Triple("打车网约车", "transport_taxi", 0xFF29B6F6),
                Triple("高铁机票", "transport_flight", 0xFF5C6BC0),
                Triple("加油停车", "transport_fuel", 0xFF26A69A),
                Triple("车辆养护", "home_repair", 0xFF8D6E63)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "日用购物", "shop_bag", 0xFFEC407A, 3,
            listOf(
                Triple("日用百货", "shop_daily", 0xFFEC407A),
                Triple("服饰鞋包", "shop_clothes", 0xFFAB47BC),
                Triple("数码电子", "shop_digital", 0xFF7E57C2),
                Triple("美妆护肤", "shop_beauty", 0xFFF06292)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "居家生活", "home_house", 0xFF26A69A, 4,
            listOf(
                Triple("房租房贷", "home_rent", 0xFF26A69A),
                Triple("水电燃气", "home_utility", 0xFF29B6F6),
                Triple("话费宽带", "home_wifi", 0xFF5C6BC0),
                Triple("物业维修", "home_repair", 0xFF8D6E63)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "数字订阅", "sub_sparkle", 0xFF7E57C2, 5,
            listOf(
                Triple("AI 工具订阅", "sub_ai", 0xFF7E57C2),
                Triple("影音会员", "sub_video", 0xFFEC407A),
                Triple("云盘软件", "sub_cloud", 0xFF42A5F5)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "休闲娱乐", "fun_game", 0xFFFFB74D, 6,
            listOf(
                Triple("电影演出", "fun_movie", 0xFFFFB74D),
                Triple("游戏充值", "fun_game", 0xFF7E57C2),
                Triple("旅行度假", "fun_travel", 0xFF26C6DA),
                Triple("运动健身", "fun_sport", 0xFF66BB6A)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "医疗健康", "health_pill", 0xFFEF5350, 7,
            listOf(
                Triple("看病买药", "health_pill", 0xFFEF5350),
                Triple("体检保健", "health_heart", 0xFFEC407A)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "人情社交", "social_gift", 0xFFFF7043, 8,
            listOf(
                Triple("请客吃饭", "social_dinner", 0xFFFF7043),
                Triple("礼物红包", "social_gift", 0xFFEF5350),
                Triple("孝敬长辈", "social_family", 0xFFFF8A65)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "宠物育儿", "pet_paw", 0xFF8D6E63, 9,
            listOf(
                Triple("宠物口粮", "pet_paw", 0xFF8D6E63),
                Triple("医疗洗护", "pet_care", 0xFFFFB74D),
                Triple("宠物医疗", "pet_care", 0xFFEF5350)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "教育学习", "sub_cloud", 0xFF5C6BC0, 10,
            listOf(
                Triple("学费培训", "sub_cloud", 0xFF5C6BC0),
                Triple("书籍文具", "shop_daily", 0xFFEC407A)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "育儿成长", "social_family", 0xFFFF8A65, 11,
            listOf(
                Triple("母婴用品", "shop_bag", 0xFFFF8A65),
                Triple("早教托育", "fun_game", 0xFF7E57C2)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXPENSE, "保险保障", "health_heart", 0xFF78909C, 12,
            listOf(
                Triple("社保医保", "health_pill", 0xFFEF5350),
                Triple("商业保险", "health_heart", 0xFF26A69A)
            )
        ),
        // === 收入 (INCOME) ===
        BuiltInCategoryGroup(
            RootType.INCOME, "职业收入", "income_salary", 0xFF26A69A, 1,
            listOf(
                Triple("工资薪水", "income_salary", 0xFF26A69A),
                Triple("奖金绩效", "income_bonus", 0xFFFFB300),
                Triple("副业兼职", "income_side", 0xFF66BB6A)
            )
        ),
        BuiltInCategoryGroup(
            RootType.INCOME, "理财收益", "income_invest", 0xFF42A5F5, 2,
            listOf(
                Triple("余额宝/理财通", "income_invest", 0xFF42A5F5),
                Triple("利息分红", "income_dividend", 0xFF26C6DA)
            )
        ),
        BuiltInCategoryGroup(
            RootType.INCOME, "其他进账", "income_redpacket", 0xFFFF7043, 3,
            listOf(
                Triple("红包礼金", "income_redpacket", 0xFFEF5350),
                Triple("闲置二手", "income_resale", 0xFFFFA726)
            )
        ),
        // === 不计收支 (EXCLUDED) ===
        BuiltInCategoryGroup(
            RootType.EXCLUDED, "信用还款", "excluded_repay", 0xFF78909C, 1,
            listOf(
                Triple("信用卡还款", "excluded_repay", 0xFF78909C),
                Triple("花呗/白条还款", "excluded_huabei", 0xFF29B6F6)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXCLUDED, "资金划转", "excluded_transfer", 0xFF5C6BC0, 2,
            listOf(
                Triple("账户互转", "excluded_transfer", 0xFF5C6BC0),
                Triple("转入余额宝/理财通", "excluded_fund", 0xFF26A69A),
                Triple("提现充值", "excluded_cash", 0xFF8D6E63)
            )
        ),
        BuiltInCategoryGroup(
            RootType.EXCLUDED, "往来垫付", "excluded_advance", 0xFFAB47BC, 3,
            listOf(
                Triple("帮人代付/AA垫付", "excluded_advance", 0xFFAB47BC),
                Triple("借出与收回", "excluded_loan", 0xFF7E57C2)
            )
        )
    )

    /**
     * 内置分类增量补种：按 根类型 + 父级 + 名称 匹配全部现有分类（含归档），
     * 只插入缺失项，不修改/恢复/重命名用户已有或归档分类。
     * 全新库与旧库升级共用这一入口，新增内置分类后旧安装也能补齐。
     */
    suspend fun ensureBuiltInCategories(db: TuanJiDatabase): Int {
        val dao = db.categoryDao()
        val existing = dao.getAllCategories().toMutableList()
        var inserted = 0
        builtInCategoryGroups.forEach { group ->
            val existingParent = existing.firstOrNull {
                it.rootType == group.root &&
                    it.parentId == null &&
                    it.name == group.name &&
                    !PendingCategories.isPendingCategoryId(it.id)
            }
            val parentId = if (existingParent != null) {
                existingParent.id
            } else {
                val id = dao.insert(
                    CategoryEntity(
                        rootType = group.root,
                        parentId = null,
                        name = group.name,
                        iconKey = group.icon,
                        colorHex = group.color,
                        sortOrder = group.order
                    )
                )
                existing += CategoryEntity(
                    id = id,
                    rootType = group.root,
                    parentId = null,
                    name = group.name,
                    iconKey = group.icon,
                    colorHex = group.color,
                    sortOrder = group.order
                )
                inserted++
                id
            }
            // 用户归档的既有内置分组保持归档，不再往其中追加缺失子分类。
            if (existingParent?.isArchived == true) return@forEach
            group.children.forEachIndexed { idx, (cName, cIcon, cColor) ->
                val exists = existing.any {
                    it.rootType == group.root && it.parentId == parentId && it.name == cName
                }
                if (!exists) {
                    val child = CategoryEntity(
                        rootType = group.root,
                        parentId = parentId,
                        name = cName,
                        iconKey = cIcon,
                        colorHex = cColor,
                        sortOrder = idx
                    )
                    val ids = dao.insertAll(listOf(child))
                    ids.firstOrNull()?.let { existing += child.copy(id = it) }
                    inserted++
                }
            }
        }
        return inserted
    }

    private suspend fun seedLedgers(db: TuanJiDatabase) {
        db.ledgerDao().insertAll(
            listOf(
                LedgerEntity(name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, description = "每日柴米油盐与生活消费", isDefault = true, sortOrder = 1),
                LedgerEntity(name = "旅行出行", iconKey = "ledger_travel", colorHex = 0xFF29B6F6, description = "出游、机酒、门票合集", sortOrder = 2),
                LedgerEntity(name = "人情往来", iconKey = "ledger_social", colorHex = 0xFFFF8A65, description = "聚餐、请客、礼物红包", sortOrder = 3),
                LedgerEntity(name = "数码与订阅", iconKey = "ledger_tech", colorHex = 0xFF7E57C2, description = "设备购入与 AI/会员订阅", sortOrder = 4),
                LedgerEntity(name = "公司报销", iconKey = "ledger_work", colorHex = 0xFF26A69A, description = "差旅及办公垫付待报销", sortOrder = 5)
            )
        )
    }

    private suspend fun seedPeople(db: TuanJiDatabase) {
        val dao = db.personDao()
        suspend fun group(name: String, icon: String, color: Long, order: Int, members: List<Pair<String, String>>) {
            val pid = dao.insert(
                PersonEntity(parentId = null, name = name, iconKey = icon, colorHex = color, sortOrder = order)
            )
            dao.insertAll(
                members.mapIndexed { idx, (mName, mIcon) ->
                    PersonEntity(parentId = pid, name = mName, iconKey = mIcon, colorHex = color, sortOrder = idx)
                }
            )
        }
        group("家人", "person_family", 0xFFFF7A90, 1, listOf("爸爸" to "person_dad", "妈妈" to "person_mom", "伴侣" to "person_love"))
        group("朋友", "person_friend", 0xFF42A5F5, 2, listOf("发小" to "person_buddy", "饭搭子" to "person_foodbuddy"))
        group("同事", "person_work", 0xFF26A69A, 3, listOf("团队聚餐" to "person_team"))
    }

    private suspend fun seedPlatforms(db: TuanJiDatabase) {
        db.platformDao().insertAll(
            listOf(
                PlatformEntity(name = "线下门店", iconKey = "plat_offline", colorHex = 0xFF26A69A, sortOrder = 1),
                PlatformEntity(name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107, sortOrder = 2),
                PlatformEntity(name = "淘宝/天猫", iconKey = "plat_taobao", colorHex = 0xFFFF6D00, sortOrder = 3),
                PlatformEntity(name = "京东", iconKey = "plat_jd", colorHex = 0xFFE53935, sortOrder = 4),
                PlatformEntity(name = "拼多多", iconKey = "plat_pdd", colorHex = 0xFFFF5252, sortOrder = 5),
                PlatformEntity(name = "抖音商城", iconKey = "plat_douyin", colorHex = 0xFF37474F, sortOrder = 6),
                PlatformEntity(name = "山姆/盒马", iconKey = "plat_fresh", colorHex = 0xFF00ACC1, sortOrder = 7),
                PlatformEntity(name = "滴滴/高德打车", iconKey = "plat_ride", colorHex = 0xFFFF9800, sortOrder = 8),
                PlatformEntity(name = "官网/App订阅", iconKey = "plat_app", colorHex = 0xFF7E57C2, sortOrder = 9),
                PlatformEntity(name = "微信/支付宝直转", iconKey = "plat_direct", colorHex = 0xFF4CAF50, sortOrder = 10)
            )
        )
    }

    private suspend fun seedPaymentAccounts(db: TuanJiDatabase) {
        db.paymentAccountDao().insertAll(
            listOf(
                // 电子钱包
                PaymentAccountEntity(name = "微信零钱", groupType = AccountGroupType.E_WALLET, institution = "微信支付", iconKey = "pay_wechat", colorHex = 0xFF07C160, sortOrder = 1),
                PaymentAccountEntity(name = "微信零钱通", groupType = AccountGroupType.E_WALLET, institution = "微信支付", iconKey = "pay_wechat_fund", colorHex = 0xFF26A69A, sortOrder = 2),
                PaymentAccountEntity(name = "支付宝余额", groupType = AccountGroupType.E_WALLET, institution = "支付宝", iconKey = "pay_alipay", colorHex = 0xFF1677FF, sortOrder = 3),
                PaymentAccountEntity(name = "余额宝", groupType = AccountGroupType.E_WALLET, institution = "支付宝", iconKey = "pay_yuebao", colorHex = 0xFFFF7043, sortOrder = 4),

                // 理财投资
                PaymentAccountEntity(name = "微信理财通", groupType = AccountGroupType.INVESTMENT, institution = "腾讯理财通", iconKey = "pay_licaitong", colorHex = 0xFF29B6F6, sortOrder = 1),
                PaymentAccountEntity(name = "支付宝基金理财", groupType = AccountGroupType.INVESTMENT, institution = "蚂蚁财富", iconKey = "pay_ant_wealth", colorHex = 0xFF1E88E5, sortOrder = 2),

                // 银行储蓄卡（中国大陆主流银行）
                PaymentAccountEntity(name = "招商银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD, institution = "招商银行", iconKey = "bank_cmb", colorHex = 0xFFE53935, sortOrder = 1),
                PaymentAccountEntity(name = "工商银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD, institution = "中国工商银行", iconKey = "bank_icbc", colorHex = 0xFFD32F2F, sortOrder = 2),
                PaymentAccountEntity(name = "建设银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD, institution = "中国建设银行", iconKey = "bank_ccb", colorHex = 0xFF1565C0, sortOrder = 3),
                PaymentAccountEntity(name = "农业银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD, institution = "中国农业银行", iconKey = "bank_abc", colorHex = 0xFF00897B, sortOrder = 4),
                PaymentAccountEntity(name = "中国银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD, institution = "中国银行", iconKey = "bank_boc", colorHex = 0xFFC62828, sortOrder = 5),
                PaymentAccountEntity(name = "交通银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD, institution = "交通银行", iconKey = "bank_bocom", colorHex = 0xFF283593, sortOrder = 6),

                // 信用支付（含花呗、国内信用卡、Visa / Mastercard）
                PaymentAccountEntity(name = "蚂蚁花呗", groupType = AccountGroupType.CREDIT, institution = "支付宝", iconKey = "pay_huabei", colorHex = 0xFF00B0FF, isLiability = true, sortOrder = 1),
                PaymentAccountEntity(name = "京东白条", groupType = AccountGroupType.CREDIT, institution = "京东金融", iconKey = "pay_baitiao", colorHex = 0xFFE53935, isLiability = true, sortOrder = 2),
                PaymentAccountEntity(name = "招行信用卡", groupType = AccountGroupType.CREDIT, institution = "招商银行", iconKey = "card_credit", colorHex = 0xFFEC407A, isLiability = true, sortOrder = 3),
                PaymentAccountEntity(name = "Visa 外币/双标卡", groupType = AccountGroupType.CREDIT, institution = "Visa", iconKey = "card_visa", colorHex = 0xFF1A237E, isLiability = true, sortOrder = 4),
                PaymentAccountEntity(name = "Mastercard 万事达卡", groupType = AccountGroupType.CREDIT, institution = "Mastercard", iconKey = "card_mastercard", colorHex = 0xFFFF6F00, isLiability = true, sortOrder = 5),

                // 储值卡 & 现金
                PaymentAccountEntity(name = "超市储值卡", groupType = AccountGroupType.STORED_VALUE, institution = "山姆/沃尔玛/商超", iconKey = "card_stored", colorHex = 0xFFFFA726, sortOrder = 1),
                PaymentAccountEntity(name = "咖啡/餐饮充值卡", groupType = AccountGroupType.STORED_VALUE, institution = "商户储值卡", iconKey = "card_coffee", colorHex = 0xFF8D6E63, sortOrder = 2),
                PaymentAccountEntity(name = "现金钱包", groupType = AccountGroupType.CASH, institution = "现金", iconKey = "pay_cash", colorHex = 0xFF66BB6A, sortOrder = 1)
            )
        )
    }

    // 只补齐缺少的预设。升级时不重写用户的端点、模型或密钥。
    internal val presets = listOf(
        AiProviderEntity(name = "OpenCode Go", category = AiProviderCategory.TOKEN_PLAN,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "https://opencode.ai/inference/go/openai/v1",
            modelId = "deepseek-v4.1-flash", supportsVision = true, sortOrder = 1,
            helperHint = "使用 OpenCode Go 订阅密钥。此预设选择 DeepSeek。"),
        AiProviderEntity(name = "OpenCode Go · HY4 Flash", category = AiProviderCategory.TOKEN_PLAN,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "https://opencode.ai/inference/go/openai/v1",
            modelId = "hy4-flash", supportsVision = false, sortOrder = 2,
            helperHint = "使用 OpenCode Go 订阅密钥。此预设选择 HY4 Flash。"),
        AiProviderEntity(name = "DeepSeek 官方", category = AiProviderCategory.STANDARD,
            protocol = AiProtocol.OPENAI_COMPATIBLE, baseUrl = "https://api.deepseek.com/v1",
            modelId = "deepseek-chat", supportsVision = false, sortOrder = 3,
            helperHint = "使用 DeepSeek 官方 API 密钥，与 OpenCode Go 订阅分开配置。")
    )
}


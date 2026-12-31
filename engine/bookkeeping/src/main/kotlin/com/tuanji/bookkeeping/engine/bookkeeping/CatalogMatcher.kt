package com.tuanji.bookkeeping.engine.bookkeeping

import java.text.Normalizer
import java.util.Locale

data class CatalogCategory(
    val id: Long,
    val rootType: String,
    val parentId: Long?,
    val name: String,
    val archived: Boolean = false
)

data class CatalogPlatform(
    val id: Long,
    val name: String,
    val archived: Boolean = false
)

data class CatalogAccount(
    val id: Long,
    val name: String,
    val institution: String = "",
    val isLiability: Boolean = false,
    val archived: Boolean = false,
    val lastFour: String = "",
    val groupType: String = ""
)

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * 用于匹配的折叠形式：NFKC、trim、Locale.ROOT 小写并去除全部空白。
 * 与现有 BillFingerprint.normalizeMerchant 保持同一语义。
 */
private fun foldForMatch(raw: String): String {
    val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
    return nfkc.trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, "")
}

object MerchantNormalizer {

    fun normalize(raw: String): String = foldForMatch(raw)

    private data class BrandRule(val aliases: List<String>, val canonical: String)

    private val brandRules = listOf(
        BrandRule(listOf("瑞幸咖啡", "瑞幸"), "瑞幸咖啡"),
        BrandRule(listOf("星巴克"), "星巴克"),
        BrandRule(listOf("滴滴出行", "滴滴"), "滴滴出行"),
        BrandRule(listOf("美团"), "美团"),
        BrandRule(listOf("饿了么"), "饿了么"),
        BrandRule(listOf("天猫"), "天猫"),
        BrandRule(listOf("塔斯汀"), "塔斯汀"),
        BrandRule(listOf("赵一鸣"), "赵一鸣"),
        BrandRule(listOf("多多买菜"), "多多买菜"),
        BrandRule(listOf("闲鱼"), "闲鱼"),
        BrandRule(listOf("淘宝"), "淘宝"),
        BrandRule(listOf("京东"), "京东"),
        BrandRule(listOf("拼多多"), "拼多多"),
        BrandRule(listOf("山姆"), "山姆"),
        BrandRule(listOf("盒马"), "盒马"),
        BrandRule(listOf("海底捞"), "海底捞"),
        BrandRule(listOf("麦当劳"), "麦当劳"),
        BrandRule(listOf("肯德基"), "肯德基"),
        BrandRule(listOf("霸王茶姬"), "霸王茶姬"),
        BrandRule(listOf("喜茶"), "喜茶"),
        BrandRule(listOf("蜜雪冰城"), "蜜雪冰城"),
        BrandRule(listOf("苹果商店", "appstore"), "苹果商店"),
        BrandRule(listOf("opencode"), "OpenCode Go")
    )

    fun canonicalMerchant(text: String): String {
        storeNumber.find(text)?.let { return it.value }
        val normalized = normalize(text).replace("京东超市卡", "")
        if (normalized.isEmpty()) return ""
        for (rule in brandRules) {
            if (rule.aliases.any { normalized.contains(it) }) return rule.canonical
        }
        return ""
    }
}

private data class KeywordRule(val keyword: String, val targets: List<String>)

private fun rule(keyword: String, vararg targets: String): KeywordRule =
    KeywordRule(keyword, targets.toList())

private fun isAsciiAlnum(c: Char): Boolean =
    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'

/**
 * 英文/数字关键词按 ASCII 字母数字边界匹配，避免 AI 命中 AirPods、steam 命中 steamed。
 * 中文关键词仍按子串匹配。
 */
private fun containsKeyword(hint: String, keyword: String): Boolean {
    if (hint.isEmpty() || keyword.isEmpty()) return false
    var from = 0
    while (true) {
        val index = hint.indexOf(keyword, from)
        if (index < 0) return false
        val end = index + keyword.length
        val leftOk = !isAsciiAlnum(keyword.first()) || index == 0 || !isAsciiAlnum(hint[index - 1])
        val rightOk = !isAsciiAlnum(keyword.last()) || end >= hint.length || !isAsciiAlnum(hint[end])
        if (leftOk && rightOk &&
            !(keyword.endsWith("面包") && hint.getOrNull(end) in listOf('机', '车')) &&
            !(keyword == "买水" && hint.getOrNull(end) == '果')
        ) return true
        from = index + 1
    }
}

object CategoryMatcher {

    /** 旧种子分类到当前真实分类的窄别名。仅在旧目标不存在时启用，保留旧目录测试兼容。 */
    private val legacyTargetAliases = mapOf(
        "餐饮美食" to listOf("餐饮食品"),
        "奶茶咖啡" to listOf("饮品"),
        "聚餐宵夜" to listOf("饭店"),
        "美妆护肤" to listOf("美妆个护"),
        "数码电子" to listOf("数码产品"),
        "AI 工具订阅" to listOf("AI工具"),
        "游戏充值" to listOf("游戏玩具"),
        "体检保健" to listOf("体检疫苗"),
        "工资薪水" to listOf("工资收入"),
        "奖金绩效" to listOf("工资收入"),
        "余额宝/理财通" to listOf("货币基金"),
        "利息分红" to listOf("基金与利息")
    )

    // 查账可按一级汇总。没有就餐方式时不把所有「吃饭」都算成到店堂食。
    private val queryAliases = mapOf(
        "餐饮美食" to "餐饮食品", "吃饭" to "餐饮食品", "用餐" to "餐饮食品", "交通" to "交通出行", "居住" to "居住生活",
        "电子产品" to "数码产品", "手机话费" to "话费", "宽带" to "网费", "网盘" to "软件服务",
        "高铁" to "火车", "滴滴" to "打车", "买菜" to "做饭食材", "日用品" to "日用百货",
        "医院" to "看病诊疗", "药店" to "药品器械", "买药" to "药品器械",
        "学费" to "学杂费", "保费" to "保险费"
    )

    /** 只接受完整对象，防止按句中一个关键词回答包含其他未知限制的问题。 */
    internal fun queryCategory(direction: String, word: String, categories: List<CatalogCategory>): CatalogCategory? {
        val key = foldForMatch(word)
        val active = categories.filter { !it.archived && it.rootType == direction }
        val exact = active.filter { foldForMatch(it.name) == key }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        if (direction == "EXPENSE") {
            val alias = queryAliases[word]
            val matches = active.filter { it.name == alias }
            if (matches.isNotEmpty()) return matches.singleOrNull()
        }
        val keyword = if (word == "用餐") "餐饮" else key
        val rule = rulesFor(direction).firstOrNull { foldForMatch(it.keyword) == keyword } ?: return null
        return resolveTarget(rule, active)
    }

    private val expenseRules = listOf(
        // 餐饮美食
        rule("餐饮", "餐饮美食"),
        rule("奶茶", "奶茶咖啡"),
        rule("咖啡", "奶茶咖啡"),
        rule("瑞幸", "奶茶咖啡"),
        rule("瑞幸咖啡", "奶茶咖啡"),
        rule("星巴克", "奶茶咖啡"),
        rule("喜茶", "奶茶咖啡"),
        rule("霸王茶姬", "奶茶咖啡"),
        rule("蜜雪冰城", "奶茶咖啡"),

        rule("午饭", "三餐正餐"),
        rule("晚饭", "三餐正餐"),
        rule("早饭", "三餐正餐"),
        rule("午餐", "三餐正餐"),
        rule("晚餐", "三餐正餐"),
        rule("早餐", "三餐正餐"),
        rule("外卖", "三餐正餐"),
        rule("吃饭", "三餐正餐"),
        rule("三餐", "三餐正餐"),
        rule("全麦面包", "预制代餐", "三餐正餐"),
        rule("面包", "预制代餐", "三餐正餐"),
        rule("包子", "三餐正餐"),
        rule("买包子", "三餐正餐"),
        rule("馒头", "三餐正餐"),
        rule("早点", "三餐正餐"),

        rule("火锅", "聚餐宵夜"),
        rule("烧烤", "聚餐宵夜"),
        rule("聚餐", "聚餐宵夜"),
        rule("宵夜", "聚餐宵夜"),
        rule("夜宵", "聚餐宵夜"),
        rule("海底捞", "聚餐宵夜"),

        rule("水果", "零食水果"),
        rule("零食", "零食水果"),

        rule("买菜", "买菜做饭", "做饭食材"),
        rule("买水", "饮品"),
        rule("矿泉水", "饮品"),
        rule("牛奶", "饮品"),
        rule("香蕉", "水果"),
        rule("燕麦", "做饭食材"),
        rule("淘宝闪购", "外卖"),
        rule("软件", "软件服务"),
        rule("菜市场", "买菜做饭"),

        // 交通出行
        rule("滴滴", "打车网约车"),
        rule("滴滴出行", "打车网约车"),
        rule("高德打车", "打车网约车"),
        rule("打车", "打车网约车"),
        rule("网约车", "打车网约车"),
        rule("出租车", "打车网约车"),

        rule("地铁", "地铁公交"),
        rule("公交", "地铁公交"),
        rule("乘车码", "地铁公交"),

        rule("高铁", "高铁机票"),
        rule("机票", "高铁机票"),
        rule("12306", "高铁机票"),
        rule("航空", "高铁机票"),

        rule("加油", "加油停车"),
        rule("停车", "加油停车"),
        rule("过路费", "加油停车"),
        rule("高速费", "加油停车"),

        rule("保养", "车辆养护"),
        rule("修车", "车辆养护"),
        rule("洗车", "车辆养护"),
        rule("车辆维修", "车辆养护"),

        // 日用购物
        rule("日用百货", "日用百货"),
        rule("超市", "日用百货"),
        rule("便利店", "日用百货"),
        rule("山姆", "日用百货"),
        rule("盒马", "日用百货"),
        rule("沃尔玛", "日用百货"),
        rule("日用", "日用百货"),
        rule("百货", "日用百货"),

        rule("鞋", "服饰鞋包"),
        rule("运动鞋", "服饰鞋包"),
        rule("球鞋", "服饰鞋包"),
        rule("衣服", "服饰鞋包"),
        rule("服饰", "服饰鞋包"),
        rule("买包", "服饰鞋包"),
        rule("包包", "服饰鞋包"),
        rule("背包", "服饰鞋包"),
        rule("双肩包", "服饰鞋包"),
        rule("手提包", "服饰鞋包"),
        rule("皮包", "服饰鞋包"),
        rule("天猫买鞋", "服饰鞋包"),

        rule("手机", "数码电子"),
        rule("电脑", "数码电子"),
        rule("数码", "数码电子"),
        rule("耳机", "数码电子"),
        rule("iPad", "数码电子"),
        rule("iPhone", "数码电子"),

        rule("美妆", "美妆护肤"),
        rule("护肤", "美妆护肤"),
        rule("化妆品", "美妆护肤"),

        // 居家生活
        rule("房租", "房租房贷"),
        rule("房贷", "房租房贷"),

        rule("水费", "水电燃气"),
        rule("电费", "水电燃气"),
        rule("燃气", "水电燃气"),
        rule("水电", "水电燃气"),

        rule("话费", "话费宽带"),
        rule("流量", "话费宽带"),
        rule("宽带", "话费宽带"),
        rule("通讯", "话费宽带"),
        rule("充话费", "话费宽带"),

        rule("物业", "物业维修"),
        rule("维修", "物业维修"),

        // 数字订阅
        rule("AI", "AI 工具订阅"),
        rule("OpenAI", "AI 工具订阅"),
        rule("ChatGPT", "AI 工具订阅"),
        rule("OpenCode", "AI 工具订阅"),
        rule("Claude", "AI 工具订阅"),
        rule("Gemini", "AI 工具订阅"),
        rule("AI订阅", "AI 工具订阅"),
        rule("工具订阅", "AI 工具订阅"),

        rule("视频会员", "影音会员"),
        rule("影音", "影音会员"),
        rule("音乐会员", "影音会员"),
        rule("爱奇艺", "影音会员"),
        rule("腾讯视频", "影音会员"),
        rule("网易云", "影音会员"),

        rule("云盘", "云盘软件"),
        rule("iCloud", "云盘软件"),
        rule("网盘", "云盘软件"),
        rule("云存储", "云盘软件"),

        // 休闲娱乐
        rule("电影", "电影演出"),
        rule("演出", "电影演出"),
        rule("电影票", "电影演出"),

        rule("游戏", "游戏充值"),
        rule("游戏充值", "游戏充值"),
        rule("steam", "游戏充值"),

        rule("旅行", "旅行度假"),
        rule("旅游", "旅行度假"),
        rule("酒店", "旅行度假"),
        rule("门票", "旅行度假"),

        rule("健身", "运动健身"),
        rule("运动", "运动健身"),
        rule("健身房", "运动健身"),

        // 医疗健康
        rule("医院", "看病买药"),
        rule("挂号", "看病买药"),
        rule("医院挂号", "看病买药"),
        rule("看病", "看病买药"),
        rule("门诊", "看病买药"),
        rule("药店", "看病买药"),
        rule("买药", "看病买药"),
        rule("药房", "看病买药"),

        rule("体检", "体检保健"),

        // 宠物
        rule("带猫去医院", "宠物医疗", "医疗洗护"),
        rule("带狗去医院", "宠物医疗", "医疗洗护"),
        rule("猫去医院", "宠物医疗", "医疗洗护"),
        rule("狗去医院", "宠物医疗", "医疗洗护"),
        rule("猫医院", "宠物医疗", "医疗洗护"),
        rule("狗医院", "宠物医疗", "医疗洗护"),
        rule("猫住院", "宠物医疗", "医疗洗护"),
        rule("狗住院", "宠物医疗", "医疗洗护"),
        rule("宠物药", "宠物医疗", "医疗洗护"),
        rule("猫看病", "宠物医疗", "医疗洗护"),
        rule("猫咪看病", "宠物医疗", "医疗洗护"),
        rule("猫生病", "宠物医疗", "医疗洗护"),
        rule("宠物医院", "宠物医疗", "医疗洗护"),
        rule("宠物看病", "宠物医疗", "医疗洗护"),
        rule("兽医", "宠物医疗", "医疗洗护"),
        rule("猫瘟", "宠物医疗", "医疗洗护"),
        rule("狗看病", "宠物医疗", "医疗洗护"),

        rule("猫粮", "宠物口粮"),
        rule("狗粮", "宠物口粮"),
        rule("猫砂", "宠物口粮"),

        // 人情社交
        rule("请客吃饭", "请客吃饭"),
        rule("请客", "礼物红包"),
        rule("份子钱", "礼物红包"),
        rule("礼物", "礼物红包"),
        rule("红包", "礼物红包", "礼金红包"),

        rule("孝敬", "孝敬长辈"),
        rule("爸妈", "孝敬长辈"),
        rule("父母", "孝敬长辈"),

        // 新增可选类别：教育、育儿、保险
        rule("学费", "教育培训", "学费培训", "教育"),
        rule("培训", "教育培训", "学费培训", "教育"),
        rule("课程", "教育培训", "学费培训", "教育"),
        rule("补课", "教育培训", "学费培训", "教育"),
        rule("教育", "教育培训", "学费培训", "教育"),
        rule("网课", "教育培训", "学费培训", "教育"),

        rule("奶粉", "母婴用品", "育儿"),
        rule("纸尿裤", "母婴用品", "育儿"),
        rule("尿不湿", "母婴用品", "育儿"),
        rule("母婴", "母婴用品", "育儿"),
        rule("育儿", "母婴用品", "育儿"),
        rule("托育", "母婴用品", "育儿"),

        rule("社保", "社保医保"),
        rule("医保", "社保医保"),

        rule("保险", "保险", "商业保险", "保险保费"),
        rule("保费", "保险", "商业保险", "保险保费"),
        rule("意外险", "保险", "商业保险", "保险保费"),
        rule("医疗险", "保险", "商业保险", "保险保费"),
        rule("车险", "保险", "商业保险", "保险保费")
    )

    private val incomeRules = listOf(
        rule("助学金", "奖助学金"),
        rule("工资", "工资薪水"),
        rule("发薪", "工资薪水"),
        rule("薪水", "工资薪水"),

        rule("奖金", "奖金绩效"),
        rule("绩效", "奖金绩效"),

        rule("兼职", "副业兼职"),
        rule("副业", "副业兼职"),

        rule("余额宝收益", "余额宝/理财通"),
        rule("理财收益", "余额宝/理财通"),
        rule("利息", "利息分红"),
        rule("分红", "利息分红"),

        rule("红包", "红包礼金"),
        rule("礼金", "红包礼金"),

        rule("二手", "闲置二手"),
        rule("闲置卖出", "闲置二手"),
        rule("闲置", "闲置二手")
    )

    private val excludedRules = listOf(
        rule("还信用卡", "信用卡还款"),
        rule("信用卡还款", "信用卡还款"),

        rule("还花呗", "花呗/白条还款", "花呗白条还款"),
        rule("还白条", "花呗/白条还款", "花呗白条还款"),
        rule("花呗还款", "花呗/白条还款", "花呗白条还款"),
        rule("白条还款", "花呗/白条还款", "花呗白条还款"),

        rule("互转", "账户互转"),
        rule("转账", "账户互转"),
        rule("转出", "账户互转"),

        rule("转入余额宝", "转入余额宝/理财通", "转入余额宝", "转入理财通"),
        rule("转入理财通", "转入余额宝/理财通", "转入余额宝", "转入理财通"),
        rule("理财通", "转入余额宝/理财通", "转入余额宝", "转入理财通"),
        rule("余额宝", "转入余额宝/理财通", "转入余额宝", "转入理财通"),

        rule("提现", "提现充值"),
        rule("充值", "提现充值"),

        rule("垫付", "帮人代付/AA垫付", "帮人代付", "AA垫付"),
        rule("代付", "帮人代付/AA垫付", "帮人代付", "AA垫付"),
        rule("AA", "帮人代付/AA垫付", "帮人代付", "AA垫付"),

        rule("借出", "借出与收回"),
        rule("借给", "借出与收回"),
        rule("收回", "借出与收回")
    )

    private data class DirectMatch(val matched: Boolean, val category: CatalogCategory?)

    internal fun isCategoryWord(direction: String, word: String, categories: List<CatalogCategory>): Boolean =
        categories.any { it.rootType == direction && it.name == word } ||
            rulesFor(direction).any { it.keyword == word }

    fun match(rootType: String, hints: List<String>, categories: List<CatalogCategory>): CatalogCategory? {
        val direction = rootType.trim()
        val scoped = categories.filter {
            !it.archived && it.rootType.trim().equals(direction, ignoreCase = true)
        }
        if (scoped.isEmpty()) return null

        val foldedHints = hints.map { foldForMatch(it).replace("多多买菜", "").replace("京东超市卡", "") }.filter { it.isNotEmpty() }
        if (foldedHints.isEmpty()) return null

        val leaves = scoped.filter { it.parentId != null }
        val roots = scoped.filter { it.parentId == null }

        // 1) 显式分类全名：叶子优先，叶子无直接命中时才考虑根类别自身被直接点名。
        if (leaves.isNotEmpty()) {
            val leafDirect = directNameMatch(leaves, foldedHints)
            if (leafDirect.matched) return leafDirect.category
        }
        val rootDirect = directNameMatch(roots, foldedHints)
        if (rootDirect.matched) return rootDirect.category

        // 2) 内置词典：最长/最具体关键词优先，方向隔离。
        val rules = rulesFor(direction)
        if (rules.isEmpty()) return null

        val matched = mutableListOf<Pair<KeywordRule, Int>>()
        for (rule in rules) {
            val keyword = foldForMatch(rule.keyword)
            if (keyword.isEmpty()) continue
            if (foldedHints.any { containsKeyword(it, keyword) }) {
                matched.add(rule to keyword.length)
            }
        }
        if (matched.isEmpty()) return null

        // 盒马、淘宝闪购可购买多种商品。用户说了具体用途时，平台名只作兜底。
        val specific = matched.filterNot { (rule, _) -> rule.keyword == "盒马" || rule.keyword == "淘宝闪购" }
            .ifEmpty { matched }
        val maxLength = specific.maxOf { it.second }
        val topRules = specific.filter { it.second == maxLength }.map { it.first }.distinct()

        val distinct = topRules.mapNotNull { resolveTarget(it, scoped) }.distinctBy { it.id }
        return if (distinct.size == 1) distinct.first() else null
    }

    private fun directNameMatch(
        candidates: List<CatalogCategory>,
        foldedHints: List<String>
    ): DirectMatch {
        if (candidates.isEmpty()) return DirectMatch(false, null)
        val hits = mutableListOf<Pair<CatalogCategory, Int>>()
        for (category in candidates) {
            val name = foldForMatch(category.name)
            if (name.isEmpty()) continue
            if (foldedHints.any { it.contains(name) }) {
                hits.add(category to name.length)
            }
        }
        if (hits.isEmpty()) return DirectMatch(false, null)
        val maxLength = hits.maxOf { it.second }
        val best = hits.filter { it.second == maxLength }.map { it.first }.distinctBy { it.id }
        return if (best.size == 1) DirectMatch(true, best.first()) else DirectMatch(true, null)
    }

    private fun resolveTarget(rule: KeywordRule, scoped: List<CatalogCategory>): CatalogCategory? {
        val targets = rule.targets + rule.targets.flatMap { legacyTargetAliases[it].orEmpty() }
        for (target in targets) {
            val foldedTarget = foldForMatch(target)
            if (foldedTarget.isEmpty()) continue
            val matches = scoped.filter { foldForMatch(it.name) == foldedTarget }
            if (matches.isNotEmpty()) {
                return matches.singleOrNull()
            }
        }

        // 目标名可能已改版，但规则关键词仍能唯一指向真实叶子分类。
        // 叶子优先，多个候选或只有多个根分类时保持不猜测。
        val keyword = foldForMatch(rule.keyword)
        if (keyword.length < 2) return null
        val hits = scoped.filter { containsKeyword(foldForMatch(it.name), keyword) }
        val leaves = hits.filter { it.parentId != null }.distinctBy { it.id }
        if (leaves.size == 1) return leaves.single()
        val roots = hits.filter { it.parentId == null }.distinctBy { it.id }
        return if (leaves.isEmpty() && roots.size == 1) roots.single() else null
    }

    private fun rulesFor(rootType: String): List<KeywordRule> = when (rootType.uppercase(Locale.ROOT)) {
        "EXPENSE" -> expenseRules
        "INCOME" -> incomeRules
        "EXCLUDED" -> excludedRules
        else -> emptyList()
    }
}

private fun commonPrefixLength(a: String, b: String): Int {
    val limit = minOf(a.length, b.length)
    var index = 0
    while (index < limit && a[index] == b[index]) index++
    return index
}

object ChannelMatcher {
    // 场景只使用固定词表，不记录原始文案、卡号或窗口名。
    fun captureScene(packageName: String, platform: String?): String? {
        val wallet = when (packageName) {
            "com.eg.android.AlipayGphone" -> "支付宝"
            "com.tencent.mm" -> "微信"
            else -> null
        }
        return if (platform == "微信/支付宝直转") wallet?.plus("直转") else platform ?: wallet
    }

    private val orderPlatform = mapOf(
        "淘宝/天猫" to Regex("""(?:淘宝|天猫)(?:购物|订单|商城订单)"""),
        "美团" to Regex("""美团(?:外卖|订单)"""),
        "京东" to Regex("""京东(?:商城|订单)"""),
        "线下门店" to Regex("""线下门店|到店付(?:款)?|门店名称[：:]""")
    )

    internal fun isPlatformLabel(text: String): Boolean = orderPlatform.values.any { it.matches(text) }

    /** 仅在付款状态已通过各自解析器后使用。钱包包名不等于购物平台。 */
    fun capturePlatform(packageName: String, content: String): String? {
        val hints = orderPlatform.filterValues { it.containsMatchIn(content) }.keys.toMutableSet()
        when (packageName) {
            "com.taobao.taobao", "com.tmall.wireless" -> hints += "淘宝/天猫"
            "com.jingdong.app.mall" -> hints += "京东"
            "com.sankuai.meituan", "com.sankuai.meituan.takeoutnew" -> hints += "美团"
            "com.unionpay" -> if (hints.isEmpty()) hints += "云闪付"
            "com.eg.android.AlipayGphone", "com.tencent.mm" -> {
                val personal = packageName == "com.eg.android.AlipayGphone" &&
                    content.contains("回首页") && content.contains("交易方式") && content.contains("支付成功") &&
                    !content.contains("商户") && !content.contains("商家")
                if (personal || AccessibilityPaymentParser.transferSuccessRegex.containsMatchIn(content) ||
                    Regex("""收到转账|向你转账|向.{1,20}转账""").containsMatchIn(content)) {
                    hints += "微信/支付宝直转"
                }
            }
            else -> if (Regex("""(?:储蓄卡|借记卡|信用卡|银行卡)(?:尾号)?[（(\s*]*\d{4}[）)\s]*?(?:消费|扣款|支出)""").containsMatchIn(content)) {
                hints += "银行卡"
            }
        }
        return hints.singleOrNull()
    }


    fun match(
        hints: List<String>,
        platforms: List<CatalogPlatform>,
        sourceChannel: String? = null
    ): CatalogPlatform? {
        val active = platforms.filter { !it.archived }
        val foldedHints = hints.map { foldForMatch(it) }.filter { it.isNotEmpty() }

        val hits = mutableListOf<Pair<CatalogPlatform, Int>>()
        for (platform in active) {
            val fullName = foldForMatch(platform.name)
            if (fullName.isEmpty()) continue
            val fragments = platform.name.split("/").map { foldForMatch(it) }.filter { it.isNotEmpty() }
            val tokens = (listOf(fullName) + fragments).distinct()
            var best = 0
            for (hint in foldedHints) {
                for (token in tokens) {
                    val prefix = commonPrefixLength(hint, token)
                    val score = when {
                        hint == token -> token.length
                        hint.contains(token) -> token.length
                        token.contains(hint) && hint.length >= 2 -> hint.length
                        prefix >= 2 -> prefix
                        else -> 0
                    }
                    if (score > best) best = score
                }
            }
            if (best > 0) hits.add(platform to best)
        }

        if (hits.isNotEmpty()) {
            val maxScore = hits.maxOf { it.second }
            val best = hits.filter { it.second == maxScore }.map { it.first }.distinctBy { it.id }
            return if (best.size == 1) best.first() else null
        }

        if (foldedHints.any { "微信" in it }) return active.singleOrNull { it.name == "微信支付" }
        val channel = sourceChannel?.trim()?.uppercase(Locale.ROOT)
        return when (channel) {
            "WECHAT" -> active.firstOrNull { foldForMatch(it.name).contains("微信") }
                ?: active.firstOrNull { foldForMatch(it.name).contains("线下") }
            "ALIPAY" -> active.firstOrNull { foldForMatch(it.name).contains("淘宝") }
                ?: active.firstOrNull { foldForMatch(it.name).contains("线下") }
            else -> null
        }
    }
}

object AccountMatcher {

    /** 捕获结果只用明确资金产品或唯一账户，不把钱包包名默认当成余额。 */
    fun matchCapture(method: String, accounts: List<CatalogAccount>): CatalogAccount? {
        val hint = method.trim().replace("借记卡", "储蓄卡")
        if (hint.isBlank() || hint in channelOnlyHints || hint in setOf("信用卡", "储蓄卡", "余额")) return null
        val active = accounts.filterNot { it.archived }
        if (active.any { it.name == hint }) return active.singleOrNull { it.name == hint }
        if ("信用卡" in hint && !bankName.containsMatchIn(hint)) return null
        return queryCandidates(hint, active).singleOrNull()
    }

    /** 查账时银行简称默认只看储蓄卡，显式信用卡/万事达/visa 才匹配信用卡；同银行多张储蓄卡保留全部候选供选择。 */
    internal fun queryCandidates(text: String, accounts: List<CatalogAccount>): List<CatalogAccount> {
        val raw = foldForMatch(text)
        val active = accounts.filterNot { it.archived }
        if (isDigitalRmbHint(raw)) return digitalRmbCandidates(raw, active)
        bankCandidates(raw, active)?.let { return it }
        val wallet = listOf("零钱通", "余额宝").firstOrNull(raw::contains)
        if (wallet != null) return active.filter { wallet in foldForMatch(it.name) }
        val full = accounts.filter { it.name.isNotBlank() && raw.contains(foldForMatch(it.name)) }
        if (full.isNotEmpty()) return full.filter { a ->
            !a.archived && full.none { foldForMatch(it.name) != foldForMatch(a.name) && foldForMatch(it.name).contains(foldForMatch(a.name)) }
        }
        if (!product.containsMatchIn(raw)) return emptyList()
        val normalizedRaw = raw.replace("借记卡", "储蓄卡")
        val explicitDebit = "储蓄卡" in normalizedRaw
        val explicitCredit = "信用卡" in normalizedRaw
        if (explicitDebit && explicitCredit) return emptyList()
        return active.filter { account ->
            match(raw, accounts = listOf(account)) != null &&
                (!explicitDebit || !effectiveLiability(account)) &&
                (!explicitCredit || effectiveLiability(account))
        }
    }

    private val product = Regex("花呗|白条|零钱|余额宝|理财通|现金|储值卡|信用卡|储蓄卡|数字人民币|数币|visa|万事达|mastercard", RegexOption.IGNORE_CASE)
    private val paymentSource = Regex("""(?:用|从)[^，。？?]{1,16}(?:卡|钱包|账户|银行|余额)(?:付|支付|付款|花|扣|的|呢|$)""")

    internal fun hasAccountHint(text: String) =
        product.containsMatchIn(text) || paymentSource.containsMatchIn(text) ||
            bankName.containsMatchIn(text) || cardTail.containsMatchIn(text)

    private val channelOnlyHints = setOf(
        "微信",
        "微信支付",
        "微信绑卡",
        "绑定银行卡",
        "银行卡",
        "支付宝",
        "支付宝支付"
    )

    private val banks = listOf(
        listOf("招商银行", "招行"), listOf("工商银行", "工行"), listOf("建设银行", "建行"),
        listOf("农业银行", "农行"), listOf("中国银行", "中行"), listOf("交通银行", "交行"),
        listOf("邮储银行", "邮政储蓄银行", "邮储"), listOf("浙江农商银行", "浙江农商")
    )
    private val bankName = Regex(banks.flatten().joinToString("|"))
    internal val bankCard = Regex(
        "(?:$bankName)(?:(?:万事达|visa|mastercard)?(?:储蓄卡|借记卡|信用卡|卡)|万事达|visa|mastercard)?",
        RegexOption.IGNORE_CASE
    )
    internal val cardTail = Regex(
        """(?:尾号|卡尾号?|$bankCard)\s*[:：(（]?\s*(\d{4})(?!\d|[.元块年月日]|以上|以下|以内)[)）]?(?:的?银行卡)?""",
        RegexOption.IGNORE_CASE
    )

    /** 账户说明是目录补充信息。明确写成储蓄卡/借记卡时，优先于名称里的品牌词。 */
    private fun isDebitDescription(text: String): Boolean =
        text.contains("储蓄卡") || text.contains("借记卡") || text.contains("借记") ||
            text.contains("非信用") || text.contains("不是信用") || text.contains("非负债")

    /**
     * 账户负债属性严格以用户设置为准：
     * - 说明写明储蓄卡/借记卡/非负债时一律按非负债处理；
     * - 带账户分组（来自数据库实体）时直接尊重 isLiability，不按 Visa/万事达品牌硬编码；
     * - 无分组的纯文本夹具仅以 isLiability 或名称里的「信用卡」兜底。
     */
    fun effectiveLiability(account: CatalogAccount): Boolean {
        val description = foldForMatch(account.institution)
        if (isDebitDescription(description)) return false
        if (account.isLiability) return true
        if (account.groupType.isNotBlank()) return false
        val name = foldForMatch(account.name)
        return "信用卡" in name
    }

    private fun isCreditAccount(account: CatalogAccount, foldedName: String): Boolean =
        effectiveLiability(account)

    // null 表示没有银行卡线索。条件冲突时返回空集，不能退回钱包或第一张卡。
    // 银行简称未明示卡种（信用卡/万事达/visa）且无尾号时默认只看储蓄卡，过滤掉信用卡/负债卡。
    private fun bankCandidates(raw: String, active: List<CatalogAccount>): List<CatalogAccount>? {
        val normalizedRaw = raw.replace("借记卡", "储蓄卡")
        val names = banks.filter { aliases -> aliases.any(normalizedRaw::contains) }
        val tails = cardTail.findAll(normalizedRaw).map { it.groupValues[1] }.distinct().toList()
        if (names.isEmpty() && tails.isEmpty()) return null
        if (names.size > 1 || tails.size > 1) return emptyList()
        val bank = names.singleOrNull()
        val tail = tails.singleOrNull()
        val explicitDebit = "储蓄卡" in normalizedRaw
        val explicitCredit = "信用卡" in normalizedRaw
        val mastercard = "万事达" in normalizedRaw || "mastercard" in normalizedRaw
        val visa = "visa" in normalizedRaw
        if (explicitDebit && explicitCredit) return emptyList()
        val defaultDebit = bank != null && tail == null && !explicitDebit && !explicitCredit && !mastercard && !visa
        return active.filter { account ->
            val name = foldForMatch(account.name)
            val institution = foldForMatch(account.institution)
            val credit = isCreditAccount(account, name)
            val debitMatched = !credit && (
                account.groupType.equals("DEBIT_CARD", ignoreCase = true) ||
                    "储蓄卡" in name.replace("借记卡", "储蓄卡") ||
                    isDebitDescription(institution)
                )
            (bank == null || bank.any { it in name || it in institution } ||
                ("邮储" in bank && (name.startsWith("邮政") || institution == "邮政"))) &&
                (!explicitDebit || debitMatched) &&
                (!defaultDebit || !credit) &&
                (!explicitCredit || credit) &&
                (!mastercard || "万事达" in name || "mastercard" in name) &&
                (!visa || "visa" in name) &&
                (tail == null || account.lastFour.ifBlank { name.removeSuffix(")").takeLast(4) } == tail)
        }
    }

    fun isDigitalRmbHint(text: String) = "数字人民币" in text || "数币" in text

    fun snapshotCandidates(text: String, accounts: List<CatalogAccount>) = queryCandidates(text, accounts)

    private fun digitalRmbCandidates(raw: String, active: List<CatalogAccount>): List<CatalogAccount> {
        val normalized = raw.replace(Regex("邮政(?:银行)?(?=的?(?:数字人民币|数币))"), "邮储")
        val exact = active.filter { foldForMatch(it.name) == raw }
        if (exact.isNotEmpty()) return exact
        bankCandidates(normalized, active)?.let { bank ->
            return bank.filter { isDigitalRmbHint(it.name) }.ifEmpty { bank }
        }
        val otherBank = Regex("""(?:中信|光大|浦发|平安|民生|兴业|广发|华夏|浙商|宁波|杭州|北京|上海|江苏|南京|网商|微众|农商)(?:银行)?(?=的?(?:数字人民币|数币))""")
            .find(normalized)?.value?.removeSuffix("银行")
        if (otherBank != null) return active.filter {
            (it.name.contains(otherBank) || it.institution.contains(otherBank)) && !isCreditAccount(it, foldForMatch(it.name))
        }
        if ("银行" in normalized) return emptyList()
        val generic = active.filter { foldForMatch(it.name) in setOf("数字人民币", "数币", "现金/数字人民币") }
        return generic.ifEmpty { active.filter { isDigitalRmbHint(it.name) }.takeIf { it.size > 1 }.orEmpty() }
    }

    /** 同银行存在多张储蓄卡等不唯一候选时返回候选列表，供草稿展示选择而不猜卡。 */
    internal fun ambiguousBankCandidates(text: String, accounts: List<CatalogAccount>): List<CatalogAccount> {
        val raw = foldForMatch(text)
        if (raw.isEmpty() || raw in channelOnlyHints) return emptyList()
        val active = accounts.filterNot { it.archived }
        val candidates = if (isDigitalRmbHint(raw)) digitalRmbCandidates(raw, active)
            else bankCandidates(raw, active) ?: return emptyList()
        return if (candidates.size > 1) candidates else emptyList()
    }

    fun match(
        rawHint: String,
        sourceChannel: String? = null,
        accounts: List<CatalogAccount>
    ): CatalogAccount? {
        val active = accounts.filter { !it.archived }
        if (active.isEmpty()) return null

        val trimmed = rawHint.trim()
        if (trimmed.isEmpty() || trimmed == "/") return matchBySource(sourceChannel, active)

        val raw = foldForMatch(trimmed)
        if (raw.isEmpty() || raw == "/") return matchBySource(sourceChannel, active)
        if (raw in channelOnlyHints) return null
        if (isDigitalRmbHint(raw)) return digitalRmbCandidates(raw, active).singleOrNull()
        bankCandidates(raw, active)?.let { candidates ->
            // 草稿只携带名称，同名卡无法安全回填。
            val chosen = candidates.singleOrNull() ?: return null
            return active.singleOrNull { it.name == chosen.name }
        }

        // 1) 显式资金产品/别名，具体优先；命中别名后不再继续回退到更宽泛的规则。
        //    先于泛化的完整账户名匹配，确保“支付宝余额宝”按“余额宝”而不是“支付宝余额”处理。
        if (raw.contains("零钱通")) {
            return findNameContains(active, "微信零钱通") ?: findNameContains(active, "零钱通")
        }
        if (raw.contains("零钱")) {
            return active.firstOrNull { foldForMatch(it.name) == "微信零钱" }
                ?: active.firstOrNull {
                    val name = foldForMatch(it.name)
                    name.contains("微信零钱") && !name.contains("零钱通")
                }
                ?: active.firstOrNull {
                    val name = foldForMatch(it.name)
                    name.contains("零钱") && !name.contains("零钱通")
                }
        }
        if (raw.contains("花呗")) {
            val products = active.filter { "花呗" in it.name }
            return products.singleOrNull { it.name == "花呗" } ?: products.singleOrNull()
        }
        if (raw.contains("白条")) return findNameContains(active, "白条")
        if (raw.contains("余额宝")) return findNameContains(active, "余额宝")
        if (raw.contains("理财通")) return findNameContains(active, "理财通")
        if (raw.contains("现金")) {
            return active.firstOrNull { foldForMatch(it.name) == "现金钱包" }
                ?: findNameContains(active, "现金")
        }
        if (raw.contains("储值卡")) return findNameContains(active, "储值卡")
        if (raw.contains("visa")) return active.singleOrNull { "visa" in foldForMatch(it.name) }
        if (raw.contains("万事达") || raw.contains("mastercard")) {
            return active.singleOrNull { "mastercard" in foldForMatch(it.name) || "万事达" in it.name }
        }

        // 2) 明确完整账户名：rawHint 包含账户全名，长名优先。
        val containedFullNames = active.filter { account ->
            val name = foldForMatch(account.name)
            name.isNotEmpty() && raw.contains(name)
        }
        if (containedFullNames.isNotEmpty()) {
            return pickUniqueLongest(containedFullNames)
        }

        if ("信用卡" in raw) return active.singleOrNull { "信用卡" in it.name }

        // 3) 账户全名包含 rawHint（rawHint 长度 >= 2）。
        if (raw.length >= 2) {
            val partial = active.filter { foldForMatch(it.name).contains(raw) }
            if (partial.isNotEmpty()) return pickUniqueLongest(partial)
        }
        return null
    }

    private fun matchBySource(sourceChannel: String?, active: List<CatalogAccount>): CatalogAccount? {
        return when (sourceChannel?.trim()?.uppercase(Locale.ROOT)) {
            "WECHAT" -> active.firstOrNull { foldForMatch(it.name) == "微信零钱" }
                ?: active.firstOrNull {
                    val name = foldForMatch(it.name)
                    name.contains("微信零钱") && !name.contains("零钱通")
                }
            "ALIPAY" -> active.firstOrNull { foldForMatch(it.name) == "支付宝余额" }
                ?: active.firstOrNull { foldForMatch(it.name).contains("支付宝余额") }
            else -> null
        }
    }

    private fun findNameContains(active: List<CatalogAccount>, token: String): CatalogAccount? {
        val foldedToken = foldForMatch(token)
        return active.firstOrNull { foldForMatch(it.name).contains(foldedToken) }
    }

    private fun pickUniqueLongest(candidates: List<CatalogAccount>): CatalogAccount? {
        if (candidates.isEmpty()) return null
        val maxLength = candidates.maxOf { foldForMatch(it.name).length }
        val best = candidates.filter { foldForMatch(it.name).length == maxLength }.distinctBy { it.id }
        return if (best.size == 1) best.first() else null
    }
}

package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.*

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** T9 日常目录。姓名、卡尾和组合均为合成数据。每组从独立会话开始。 */
class DailyQueryCorpusTest {
    private val day = LocalDate.of(2026, 12, 29)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val catalog = DialogueCatalog(
        categories = RecentCatalog.categories,
        accounts = RecentCatalog.accounts,
        platforms = "微信支付 支付宝 银联 京东钱包 美团钱包 抖音钱包 现金 多多钱包 储值卡"
            .split(" ").mapIndexed { i, name -> CatalogPlatform(i + 1L, name) },
        people = listOf(CatalogPerson(1, "阿槐", 10, "同事"), CatalogPerson(2, "阿槐", 11, "朋友"),
            CatalogPerson(3, "阿弦", 11, "朋友"))
    )
    private fun ask(text: String, state: ConversationState = ConversationState()) =
        DialogueEngine.handle(DialogueInput(text, day, now), catalog, state)

    @Test fun fullDirectory() {
        assertEquals(22, catalog.categories.count { it.parentId == null })
        assertEquals(85, catalog.categories.count { it.parentId != null })
        for (c in catalog.categories) {
            assertEquals(c.name, c, CategoryMatcher.match(c.rootType, listOf(c.name), catalog.categories))
            val word = when (c.rootType) { "INCOME" -> "收入"; "EXPENSE" -> "支出"; else -> "不计收支" }
            val result = ask("今年" + c.name + word + "多少")
            if (word == "不计收支") assertNull(c.name, result.query)
            else assertEquals(c.name, c.id, result.query?.focus?.categoryId)
        }
    }

    private fun midnight(date: String) = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
    private val windows = mapOf(
        "年" to (midnight("2026-01-01") to now),
        "全年" to (midnight("2026-01-01") to midnight("2027-01-01") - 1),
        "去年" to (midnight("2025-01-01") to midnight("2026-01-01") - 1),
        "月" to (midnight("2026-12-01") to midnight("2027-01-01") - 1),
        "上月" to (midnight("2026-11-01") to midnight("2026-12-01") - 1),
        "八月" to (midnight("2026-08-01") to midnight("2026-09-01") - 1),
        "上周" to (midnight("2026-12-21") to midnight("2026-12-28") - 1),
        "昨天" to (midnight("2026-12-28") to midnight("2026-12-29") - 1),
        "近七" to (now - 7 * 86400000L to now), "历史" to (0L to now)
    )
    private val failures = mutableListOf<String>()

    private fun checkTurn(text: String, period: String, labels: String = "", income: Boolean = false,
                          metric: QueryMetric = QueryMetric.TOTAL, review: Boolean = false,
                          compare: Boolean = false, after: String? = null) {
        val state = after?.let { ask(it).state } ?: ConversationState()
        val result = ask(text, state)
        val q = result.query

        val ok = if (period == "?") {
            q == null && result.action in listOf(DialogueAction.ASK_CLARIFICATION, DialogueAction.REJECTED) &&
                result.replyText.isNotBlank() && result.state.pendingDraft == null && result.state.lastQuery == state.lastQuery
        } else {
            q != null && (q.startMillis to q.endMillis) == windows.getValue(period) &&
                q.income == income && q.review == review && q.compare == compare && q.metric == metric &&
                q.focus.labels().joinToString("/") == labels &&
                (q.focus.amount?.let { it.min to it.max } == when {
                    "1000元以上" in labels -> 100000L to null
                    "原单 超过1000元" in labels -> 100001L to null
                    "1000元以内" in labels || "1000元以下" in labels || "不超过1000元" in labels -> null to 100000L
                    "等于1000元" in labels -> 100000L to 100000L
                    else -> null
                })
        }
        if (ok && q != null) checkTotals(text, q, windows.getValue(period), labels, income)
        if (!ok || result.drafts.isNotEmpty() || result.updatedDraft != null) failures +=
            "$text => ${result.action} ${q?.describe()} ${result.replyText}"
    }
    private val categories = catalog.categories.map {
        CategoryEntity(it.id, RootType.valueOf(it.rootType), it.parentId, it.name, "test", 0)
    }

    // 从预期条件独立构造三笔临界金额，另放入跨期、反向和条件不符的干扰行。
    private fun checkTotals(text: String, query: QueryContext, window: Pair<Long, Long>, labels: String, income: Boolean) {
        val fields = labels.split("/").associate { it.substringBefore(" ") to it.substringAfter(" ") }
        val type = if (income) RootType.INCOME else RootType.EXPENSE
        val group = categories.singleOrNull { it.name == fields["分类"] }
        val category = categories.firstOrNull { group != null && it.parentId == group.id } ?: group
            ?: categories.first { it.rootType == type }
        val sample = TransactionEntity(1, type, 99900, category.id, window.first + 1,
            merchant = fields["商户"].orEmpty(),
            paymentAccountId = catalog.accounts.singleOrNull { it.name == fields["账户"] }?.id,
            platformId = catalog.platforms.singleOrNull { it.name == fields["平台"] }?.id,
            personId = catalog.people.firstOrNull { it.name == fields["关联人"] }?.id)
        val high = sample.copy(id = 3, amountCents = 100100)
        val rows = listOfNotNull(sample, sample.copy(id = 2, amountCents = 100000), high,
            high.copy(id = 4, occurredAtMillis = window.second + 1),
            high.copy(id = 5, rootType = if (income) RootType.EXPENSE else RootType.INCOME),
            group?.let { high.copy(id = 6, categoryId = -1) },
            sample.paymentAccountId?.let { high.copy(id = 7, paymentAccountId = null) },
            sample.platformId?.let { high.copy(id = 8, platformId = null) },
            sample.personId?.let { high.copy(id = 9, personId = null) },
            fields["商户"]?.let { high.copy(id = 10, merchant = "别家") })
        val expected = when (fields["原单"]) {
            null -> 3 to 300000L
            "1000元以上" -> 2 to 200100L
            "超过1000元" -> 1 to 100100L
            "等于1000元" -> 1 to 100000L
            "1000元以内", "1000元以下", "不超过1000元" -> 2 to 199900L
            else -> error(text)
        }
        val lookup = BillLookup.create(query, categories, now)
        val hits = lookup.matching(rows)
        assertEquals(text, expected, hits.size to lookup.total(hits))
    }

    private fun verify() = assertTrue(failures.joinToString("\n"), failures.isEmpty())

    @Test fun everydayCategories() {
        for ((name, phrases) in mapOf(
            "数码产品" to "今年手机花多少 今年数码产平花多少 今年电子产品花多少",
            "通讯数码" to "今年通讯数码消费多少", "餐饮食品" to "今年餐饮花多少 今年吃饭花了多少钱",
            "饮品" to "今年奶茶多少 今年咖啡花了多少", "交通出行" to "今年交通花费多少",
            "打车" to "今年打车多少", "公交地铁" to "今年地铁多少",
            "房租房贷" to "今年房租花多少", "居住生活" to "今年居住支出多少",
            "AI工具" to "今年AI工具花多少 今年AI订阅多少", "话费" to "今年手机话费多少",
            "网费" to "今年宽带花多少", "服饰美妆" to "今年服饰美妆花了多少",
            "日用购物" to "今年日用购物多少", "家具家电" to "今年家具家电花多少",
            "服饰鞋包" to "今年衣服花多少", "日用百货" to "今年日用品多少钱"
        )) for (text in phrases.split(" ")) checkTurn(text, "年", "分类 $name")
        checkTurn("奶茶多少", "月", "分类 饮品")
        checkTurn("上月吃饭呢", "上月", "分类 餐饮食品")
        checkTurn("上个月房租", "上月", "分类 房租房贷")
        checkTurn("上次买手机多少", "历史", "分类 数码产品", metric = QueryMetric.LATEST)
        verify()
    }

    private val first = "查一下我今年1000元以上的数码消费"
    private val both = "分类 数码产品/原单 1000元以上"

    @Test fun datesMoneyAndMetrics() {
        for (text in listOf(first, "1000以上的数码今年花了多少", "今年原单1000元以上的数码支出")) checkTurn(text, "年", both)
        checkTurn("今年数码消费超1000的", "年", "分类 数码产品/原单 超过1000元")
        for (bound in listOf("1000元以内", "1000元以下", "不超过1000元", "等于1000元"))
            checkTurn("今年单笔" + bound + "的支出多少", "年", "原单 $bound")
        checkTurn("8月房租多少", "八月", "分类 房租房贷")
        checkTurn("2026年8月房租多少", "八月", "分类 房租房贷")
        checkTurn("2026-12-28我花了多少", "昨天")
        checkTurn("昨天支初多少", "昨天")
        checkTurn("最近7天花废多少", "近七")
        checkTurn("去年净支出是多少", "去年")
        checkTurn("上周一共几笔", "上周", metric = QueryMetric.COUNT)
        checkTurn("这个月平均每笔多少钱", "月", metric = QueryMetric.AVERAGE)
        checkTurn("这个月比上个月多花多少", "月", compare = true)
        checkTurn("本月对比上月同期支出多少", "月", compare = true)
        checkTurn("本月结余多少", "月", review = true)
        checkTurn("复盘本月收支", "月", review = true)
        for (text in listOf("今年工资多少", "今年奖金到账多少")) checkTurn(text, "年", "分类 工资收入", true)
        for (text in listOf("上月到账多少", "上月收款多少", "上月收入多少")) checkTurn(text, "上月", income = true)
        verify()
    }

    @Test fun uniqueAliasesAndConflictingDates() {
        for ((word, name) in mapOf("电脑" to "数码产品", "买菜" to "做饭食材", "买药" to "药品器械",
            "用餐" to "餐饮食品", "网盘" to "软件服务", "高铁" to "火车", "医院" to "看病诊疗",
            "药店" to "药品器械", "学费" to "学杂费", "保费" to "保险费")) {
            assertEquals(word, name, ask("最近七天" + word + "花了多少").query?.focus?.categoryName)
        }
        for (text in listOf("上月和本月消费多少", "今年和去年支出多少", "13月房租多少",
            "2026-02-30花了多少", "尾号0914和尾号5678消费多少")) {
            assertEquals(text, DialogueAction.ASK_CLARIFICATION, ask(text).action)
        }
    }

    @Test fun selectionAndFiltersDoNotCrossSessionOrRestore() {
        val input = DialogueInput(first, day, now, sessionId = 1, ledgerEpoch = 42)
        val scoped = DialogueEngine.handle(input, catalog).state
        val pending = DialogueEngine.handle(input.copy(text = "昨天微信花了多少"), catalog, scoped).state
        assertNotNull(pending.pendingQuery)
        for (boundary in listOf(input.copy(sessionId = 2), input.copy(ledgerEpoch = 43))) {
            val turn = DialogueEngine.handle(boundary.copy(text = "上周呢"), catalog, pending)
            assertTrue(turn.query!!.focus.isEmpty)
            assertNull(turn.state.pendingQuery)
        }
        assertTrue(ask("上周呢").query!!.focus.isEmpty)
    }

    @Test fun transitions() {
        for (text in listOf("2026年一共消费了多少钱", "那2026年一共消费了多少钱呢")) checkTurn(text, "全年", after = first)
        checkTurn("本月支出多少", "月", after = first)
        checkTurn("上周呢", "上周", both, after = first)
        checkTurn("那餐饮呢", "上周", "分类 餐饮食品", after = "上周花了多少")
        checkTurn("那收入呢", "年", income = true, after = first)
        checkTurn("不对，我说的是今年", "年", "分类 数码产品", after = "上月数码多少钱")
        checkTurn("不是餐饮，是交通", "上月", "分类 交通出行", after = "上月餐饮多少")
        for (text in listOf("取消筛选", "全部分类", "清除筛选")) checkTurn(text, "年", after = first)
        for (text in listOf("按账户看", "再看平台")) checkTurn(text, "?", after = first)
        verify()
    }

    @Test fun channelsAndPeople() {
        for ((word, account) in mapOf("现金" to "星港现金", "零钱" to "星港微信零钱", "余额宝" to "星港余额宝",
            "白条" to "星港京东白条", "花呗" to "星港花呗", "星港抖音月付" to "星港抖音月付",
            "尾号0914的银行卡" to "星港工商银行储蓄卡(0914)")) checkTurn("上月用" + word + "花多少", "上月", "账户 $account")
        for (name in listOf("银联", "美团钱包", "抖音钱包", "储值卡", "支付宝"))
            checkTurn("上月在" + name + "平台花了多少", "上月", "平台 $name")
        checkTurn("去年在京东买电子产品花多少钱", "去年", "分类 数码产品/商户 京东")
        checkTurn("昨天和阿弦在美团钱包上用花呗买咖啡花了多少", "昨天", "分类 饮品/关联人 阿弦/账户 星港花呗/平台 美团钱包")
        checkTurn("上周和同事阿槐吃饭花了多少", "上周", "分类 餐饮食品/关联人 阿槐")
        verify()
    }

    @Test fun bankAndPurposeFilters() {
        for ((word, name) in mapOf("工行卡" to "星港工商银行储蓄卡(0914)", "工行信用卡" to "星港工商银行信用卡(0918)",
            "建行卡" to "星港建设银行储蓄卡(0913)", "招行万事达" to "星港招商银行万事达信用卡",
            "星港京东超市卡" to "星港京东超市卡", "农行卡0911" to "星港农业银行储蓄卡(0911)",
            "农行0912" to "星港农业银行储蓄卡(0912)", "工行卡0914" to "星港工商银行储蓄卡(0914)"))
            checkTurn("上月用" + word + "花多少", "上月", "账户 $name")
        for (word in listOf("农行卡", "招行卡", "农行卡0914", "建行尾号0911", "工行信用卡0914", "火星银行卡"))
            checkTurn("上月用" + word + "花多少", "?")
        // 招行卡默认只列 3 张储蓄卡，不含万事达信用卡；农行卡列 2 张储蓄卡。
        val cmbChoices = ask("上月用招行卡花多少").state.pendingQuery!!.payments.map { it.name }
        assertEquals(listOf("星港招商银行储蓄卡(0915)", "星港招商银行储蓄卡(0916)", "星港招商银行储蓄卡(0917)"), cmbChoices)
        val abcChoices = ask("上月用农行卡花多少").state.pendingQuery!!.payments.map { it.name }
        assertEquals(listOf("星港农业银行储蓄卡(0911)", "星港农业银行储蓄卡(0912)"), abcChoices)
        checkTurn("今年工行卡支出多少", "年", "账户 星港工商银行储蓄卡(0914)")
        checkTurn("上月用支付宝工行卡花多少", "上月", "账户 星港工商银行储蓄卡(0914)/平台 支付宝")
        checkTurn("上月用支付宝农行卡0911花多少", "上月", "账户 星港农业银行储蓄卡(0911)/平台 支付宝")
        checkTurn("上月用支付宝、建行卡花多少", "上月", "账户 星港建设银行储蓄卡(0913)/平台 支付宝")
        checkTurn("上月用微信农行卡花多少", "?")
        checkTurn("今年全麦面包花多少", "年", "分类 预制代餐")
        checkTurn("今年ChatGPT花多少", "年", "分类 AI工具")
        verify()
    }

    @Test fun unsafeOrUnclear() {
        for (text in listOf("上月支出300到500之间", "今年500-800元有几笔",
            "今年支出不超过100元又超过200元", "最近花得多吗", "我那个会员多少钱",
            "今年订阅花多少", "今年不计收支有几笔", "退款多少", "上月报销了多少", "这笔钱呢", "今年给老婆转了多少",
            "本月花了多少又到账多少", "上月星际周边花多少", "上月用现金买星际周边花多少", "上月数码和餐饮一共多少",
            "上个月支付宝餐饮花多少", "昨天微信花了多少", "上月用月付花多少", "今年农行卡支出多少",
            "上周和阿槐吃饭多少", "本月帮我记午饭28再查支出多少"))
            checkTurn(text, "?")
        verify()
    }
}

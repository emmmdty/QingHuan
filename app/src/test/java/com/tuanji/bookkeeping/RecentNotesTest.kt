package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.engine.bookkeeping.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class RecentNotesTest {
    private val notes = File("src/androidTest/assets/recent-notes.txt").readText().replace("\r", "").trim().split("\n\n")
    private val catalog = DialogueCatalog(
        accounts = RecentCatalog.accounts,
        people = listOf(CatalogPerson(1, "阿弦", 2, "朋友")),
        platforms = listOf(CatalogPlatform(1, "支付宝"), CatalogPlatform(2, "微信支付")),
        categories = RecentCatalog.categories
    )
    private fun parse(note: String, directory: DialogueCatalog = catalog) =
        DialogueEngine.handle(DialogueInput(note, LocalDate.of(2025, 3, 18), 1742270400000), directory)

    @Test fun incompleteOrUnrelatedTablesCannotProducePayments() {
        val table = notes.first()
        val split = table.lastIndexOf("2025年")
        for (bad in listOf(table.take(split), table.drop(split), table.replace("x1", "x?"),
            table.replaceFirst("08:16", "08:17"), table + "\n其他费用 5")) {
            assertEquals(DialogueAction.ASK_CLARIFICATION, parse(bad).action)
        }
    }

    @Test fun peopleAndAccountsMustBeUnique() {
        val note = notes[7]
        val duplicate = catalog.people.single().copy(id = 3, parentId = 4, parentName = "家人")
        assertEquals(DialogueAction.ASK_CLARIFICATION, parse(note, catalog.copy(people = catalog.people + duplicate)).action)
        assertNull(parse(note, catalog.copy(people = emptyList())).drafts.single().personId)
        val unique = catalog.copy(accounts = catalog.accounts.take(1))
        assertEquals(unique.accounts.single().name, parse(note, unique).drafts.single().paymentAccountName)
        assertTrue(parse(notes.last(), catalog.copy(accounts = catalog.accounts.filterNot { it.name == "星港花呗" }))
            .drafts.single().paymentAccountName.isEmpty())
    }

    @Test fun purposeDistinguishesGiftCardAndFood() {
        val gift = notes[1]
        assertEquals("待分类", parse(gift.replace("用于购买 Claude", "")).drafts.single().categoryName)
        assertEquals("AI工具", parse(gift.replace("用于购买 Claude", "用于 ChatGPT 订阅")).drafts.single().categoryName)
        assertEquals("AI工具", parse(gift.replace("用于购买 Claude", "用于 Gemini 订阅")).drafts.single().categoryName)
        assertEquals("预制代餐", parse(notes[12].replace("全麦面包", "面包")).drafts.single().categoryName)
        assertNotEquals("预制代餐", parse(notes[12].replace("全麦面包", "面包机")).drafts.single().categoryName)
        assertEquals("饮品", parse("买水 5 元").drafts.single().categoryName)
        assertEquals("水果", parse("买水果 15 元").drafts.single().categoryName)
        assertEquals("饭店", parse("晚饭吃火锅 120 元").drafts.single().categoryName)
    }

    @Test fun cardHintsNarrowOnlyActiveCandidates() {
        assertEquals(32, catalog.accounts.size)
        val bank = "星港工商银行储蓄卡(0914)"
        val credit = "星港工商银行信用卡(0918)"
        val ccb = "星港建设银行储蓄卡(0913)"
        val cmbMaster = "星港招商银行万事达信用卡"
        val first = "星港农业银行储蓄卡(0911)"
        val abcDebits = listOf(first, "星港农业银行储蓄卡(0912)")
        val cmbDebits = listOf("星港招商银行储蓄卡(0915)", "星港招商银行储蓄卡(0916)", "星港招商银行储蓄卡(0917)")
        val failures = mutableListOf<String>()
        fun check(hint: String, expected: String, directory: DialogueCatalog = catalog,
                  candidates: List<String> = emptyList()) {
            val out = parse("买牛奶原价20元，优惠2元，实付18元，用${hint}支付", directory)
            val draft = out.drafts.singleOrNull()
            if (draft?.paymentAccountName != expected || draft.amountCents != 1800L ||
                out.state.awaitingAccountCandidates != candidates) {
                failures += "$hint => ${draft?.paymentAccountName} ${draft?.amountCents} ${out.state.awaitingAccountCandidates}"
            }
        }
        // 默认匹配储蓄卡，过滤同银行信用卡/万事达；不要求口语带尾号。
        for (hint in listOf("工行卡", "微信工行卡", "支付宝工行卡", "工行储蓄卡", "工行借记卡")) check(hint, bank)
        for (hint in listOf("建行卡", "支付宝建行卡", "支付宝、建行卡")) check(hint, ccb)
        check("工行信用卡", credit)
        for (hint in listOf("招行万事达", "招行万事达信用卡")) check(hint, cmbMaster)
        // 同银行多张储蓄卡：留空并在草稿/候选展示可选储蓄卡，不猜错也不包含万事达信用卡。
        for (hint in listOf("农行卡", "支付宝农行卡", "微信农行卡")) check(hint, "", candidates = abcDebits)
        check("招行卡", "", candidates = cmbDebits)
        // 仅存万事达信用卡而无招行储蓄卡时，泛称招行卡不默认到万事达。
        check("招行卡", "", catalog.copy(accounts = catalog.accounts.filterNot { it.name in cmbDebits }))
        // 浙江农商双储蓄卡同样留空待选，不要求说尾号。
        val zjDebits = listOf("浙江农商储蓄卡(5001)", "浙江农商储蓄卡(8002)")
        val withZj = catalog.copy(accounts = catalog.accounts + listOf(
            CatalogAccount(50, zjDebits[0]), CatalogAccount(51, zjDebits[1])))
        check("浙江农商卡", "", withZj, candidates = zjDebits)
        // 显式选择候选账户可直接更新草稿，无需口述尾号。
        val multiOut = parse("买牛奶18元，支付宝农行卡支付")
        assertEquals("", multiOut.drafts.single().paymentAccountName)
        assertEquals("支付宝", multiOut.drafts.single().platformName)
        assertEquals(abcDebits, multiOut.state.awaitingAccountCandidates)
        val picked = DialogueEngine.handle(
            DialogueInput(first, LocalDate.of(2025, 3, 18), 1742270400000), catalog, multiOut.state)
        assertEquals(DialogueAction.UPDATE_DRAFT, picked.action)
        assertEquals(first, picked.updatedDraft?.paymentAccountName)
        // 显式 Visa 精确命中且不影响招行卡默认储蓄卡。
        val cmbVisa = CatalogAccount(52, "招商银行Visa信用卡", "招商银行", isLiability = true)
        val withVisa = catalog.copy(accounts = catalog.accounts + cmbVisa)
        check("招行visa", cmbVisa.name, withVisa)
        check("招行卡", "", withVisa, candidates = cmbDebits)
        // 无账户线索与未知账户不误填；未知账户查账提示澄清。
        val plain = parse("买牛奶18元")
        assertEquals("", plain.drafts.single().paymentAccountName)
        assertTrue(plain.state.awaitingAccountCandidates.isEmpty())
        check("火星银行卡", "")
        assertEquals(DialogueAction.ASK_CLARIFICATION, parse("上月用火星银行卡花多少").action)
        // 冲突或带尾号的精确补充用例（尾号仅作精确补充，非口语常规要求）。
        for (hint in listOf("农行0914", "工行信用卡0914", "建行卡9999", "工行万事达", "工行储蓄卡0918")) check(hint, "")
        for (hint in listOf("支付宝农行卡0911", "尾号0911", "农行卡（0911）", "农行尾号 0911")) check(hint, first)
        check("农行0912", "星港农业银行储蓄卡(0912)")
        check("工行卡0914", bank)
        check("工行卡0918", credit)
        val extra = CatalogAccount(40, "工商银行信用卡(0911)", isLiability = true)
        val more = catalog.copy(accounts = catalog.accounts + extra)
        check("工行信用卡", "", more, candidates = listOf(credit, extra.name))
        check("尾号0911", "", more, candidates = listOf(first, extra.name))
        check("工行卡0911", extra.name, more)
        val archived = catalog.copy(accounts = catalog.accounts + extra.copy(archived = true))
        check("尾号0911", first, archived)
        check("工行卡0911", "", archived)
        check("工行信用卡", credit, archived)
        val named = CatalogAccount(42, "常用储蓄卡", "农业银行", lastFour = "0099")
        check("农行0099", named.name, catalog.copy(accounts = catalog.accounts + named))
        check("尾号0099", "", catalog.copy(accounts = listOf(named, named.copy(id = 43, lastFour = "0888"))))
        check("农行卡0911或农行卡0912", "")
        for (word in listOf("工行卡1000元", "工行卡1000.50元")) {
            val draft = parse("买电脑用$word").drafts.single()
            assertEquals(bank, draft.paymentAccountName)
            assertEquals(if ("." in word) 100050L else 100000L, draft.amountCents)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun timestampedNotesKeepPaymentAndPeople() {
        val amounts = listOf(3700L, 8126, 73500, 2386, 73, 426, 9852, 31500, 4236, 88, 1207, 2163, 2644, 4567, 1382)
        val icbc = "星港工商银行储蓄卡(0914)"
        val ccb = "星港建设银行储蓄卡(0913)"
        val abcDebits = listOf("星港农业银行储蓄卡(0911)", "星港农业银行储蓄卡(0912)")
        val account = listOf("", "", icbc, "", ccb, ccb, "", "", "星港招商银行万事达信用卡", ccb, ccb,
            "星港京东超市卡", "星港京东超市卡", "", "星港花呗")
        val categories = "做饭食材 AI工具 奖助学金 外卖 饮品 饮品 饭店 礼金红包 软件服务 饮品 饮品 做饭食材 预制代餐 饮品 水果".split(" ")
        val failures = mutableListOf<String>()
        assertEquals(15, notes.size)
        for ((i, note) in notes.withIndex()) {
            val result = parse(note)
            val draft = result.drafts.singleOrNull()
            val date = note.substringBefore("日").replace("年", "-").replace("月", "-")
            val time = note.substringBefore("\n").substringAfter("日").trim().padStart(5, '0')
            val wrong = buildList {
                if (draft == null) add(result.action.name + result.drafts.size)
                if (draft?.amountCents != amounts[i]) add("amount")
                if (draft?.occurredDate != date || draft.occurredTime != time) add("time")
                if (draft?.rootType != if (i == 2) "INCOME" else "EXPENSE") add("direction")
                val merchant = when (i) {
                    1 -> "淘宝"
                    3 -> "美团"
                    4, 10 -> "喜茶"
                    5 -> "星巴克"
                    9 -> "蜜雪冰城"
                    13 -> "天猫"
                    14 -> "拼多多"
                    else -> ""
                }
                if (draft?.merchant != merchant) add("merchant")
                if (draft?.categoryName != categories[i]) add("category")
                if (draft?.paymentAccountName != account[i]) add("account")
                val expectedCandidates = if (i in setOf(1, 3, 6, 7, 13)) abcDebits else emptyList()
                if (result.state.awaitingAccountCandidates != expectedCandidates) add("candidates")
                if (draft?.personId != (if (i == 7) 1L else null)) add("person")
                if (draft?.platformName != when {
                    "支付宝" in note -> "支付宝"
                    "微信" in note -> "微信支付"
                    else -> ""
                }) add("channel")
            }
            if (wrong.isNotEmpty()) failures += "$i $wrong"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}

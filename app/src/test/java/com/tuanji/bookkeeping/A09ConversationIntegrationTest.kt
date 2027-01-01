package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.ai.AnalyticsQueryEngine
import com.tuanji.bookkeeping.ai.LocalBookkeepingParser
import com.tuanji.bookkeeping.ai.LocalConversation
import com.tuanji.bookkeeping.ai.LocalConversationResult
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueAction
import com.tuanji.bookkeeping.engine.bookkeeping.QueryContext
import com.tuanji.bookkeeping.engine.bookkeeping.QueryFocus
import com.tuanji.bookkeeping.ui.components.validConversationState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** A09 接入 app 适配层后的 T07 多轮场景与查询筛选回归（纯 JVM，不依赖 Room/Android）。 */
class A09ConversationIntegrationTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val refMillis = LocalDateTime.of(2026, 12, 19, 15, 30).atZone(zone).toInstant().toEpochMilli()
    private val today = "2026-12-19"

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
        cat(110, RootType.EXPENSE, null, "交通出行"),
        cat(111, RootType.EXPENSE, 110, "地铁公交"),
        cat(112, RootType.EXPENSE, 110, "打车网约车"),
        cat(300, RootType.INCOME, null, "职业收入"),
        cat(301, RootType.INCOME, 300, "工资薪水")
    )

    private val ledgers: List<LedgerEntity> = listOf(
        LedgerEntity(id = 1, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFFF7A90, isDefault = true),
        LedgerEntity(id = 2, name = "旅行出行", iconKey = "ledger_travel", colorHex = 0xFF29B6F6),
        LedgerEntity(id = 3, name = "人情往来", iconKey = "ledger_social", colorHex = 0xFFFF8A65)
    )

    private val people: List<PersonEntity> = listOf(
        PersonEntity(id = 1, parentId = null, name = "朋友", iconKey = "person_friend", colorHex = 0xFF42A5F5),
        PersonEntity(id = 3, parentId = null, name = "同事", iconKey = "person_work", colorHex = 0xFF42A5F5),
        PersonEntity(id = 11, parentId = 1, name = "小王", iconKey = "person_wang", colorHex = 0xFF42A5F5)
    )

    private val duplicatePeople: List<PersonEntity> = people + PersonEntity(
        id = 12,
        parentId = 3,
        name = "小王",
        iconKey = "person_wang2",
        colorHex = 0xFF42A5F5
    )

    private val platforms: List<PlatformEntity> = listOf(
        PlatformEntity(id = 1, name = "线下门店", iconKey = "plat_offline", colorHex = 0xFF26A69A),
        PlatformEntity(id = 2, name = "美团", iconKey = "plat_meituan", colorHex = 0xFFFFC107),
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
        account(20, "现金钱包", AccountGroupType.CASH, "现金")
    )

    private data class Flow(val result: LocalConversationResult, val state: ConversationState)

    private fun send(
        text: String,
        state: ConversationState,
        peopleList: List<PersonEntity> = people,
        counter: IntArray = intArrayOf(0)
    ): Flow {
        val result = LocalConversation.handle(
            text = text,
            categories = categories,
            ledgers = ledgers,
            people = peopleList,
            platforms = platforms,
            accounts = accounts,
            today = today,
            referenceTimeMillis = refMillis,
            zoneId = "Asia/Shanghai",
            state = state,
            newDraftId = { "app-draft-${++counter[0]}" }
        )
        return Flow(result, result.outcome.state)
    }

    private fun initialState() = ConversationState(sessionId = 1L, ledgerEpoch = 3L)

    @Test
    fun t07_appLocalConversation_fullMultiTurnSequence() {
        val counter = intArrayOf(0)
        val state0 = initialState()

        val out1 = send("昨天和小王吃饭", state0, counter = counter)
        assertEquals(DialogueAction.ASK_CLARIFICATION, out1.result.outcome.action)
        assertTrue(out1.result.drafts.isEmpty())
        assertTrue(out1.result.outcome.replyText.contains("多少钱"))
        assertNotNull(out1.state.pendingDraft)
        assertEquals("2026-12-18", out1.state.pendingDraft!!.occurredDate)

        val out2 = send("186", out1.state, counter = counter)
        assertEquals(DialogueAction.CREATE_DRAFTS, out2.result.outcome.action)
        val draft: AiTransactionDraft = out2.result.drafts.single()
        assertEquals(186.0, draft.amountYuan, 0.001)
        assertEquals("2026-12-18", draft.occurredDate)
        assertEquals("三餐正餐", draft.categoryName)
        assertEquals("小王", draft.personName)
        assertEquals(11L, draft.personId)
        assertTrue(draft.ledgerNames.contains("人情往来"))
        assertEquals("app-draft-1", draft.draftId)
        assertNull(out2.result.updatedDraft)

        // “不对，是支付宝”：同 draftId 原地更新，渠道词不发散默认账户
        val out3 = send("不对，是支付宝", out2.state, counter = counter)
        assertEquals(DialogueAction.UPDATE_DRAFT, out3.result.outcome.action)
        assertTrue(out3.result.drafts.isEmpty())
        val updated = out3.result.updatedDraft!!
        assertEquals("app-draft-1", updated.draftId)
        assertEquals(186.0, updated.amountYuan, 0.001)
        assertEquals("微信/支付宝直转", updated.platformName)
        assertEquals("", updated.paymentAccountName)
        assertTrue(out3.state.awaitingAccountCandidates.contains("支付宝余额"))
        assertTrue(out3.state.awaitingAccountCandidates.contains("余额宝"))
        assertTrue(out3.state.awaitingAccountCandidates.contains("蚂蚁花呗"))

        // “他转了93”：不新增草稿，不伪装入账
        val out4 = send("他转了93", out3.state, counter = counter)
        assertEquals(DialogueAction.REJECTED, out4.result.outcome.action)
        assertTrue(out4.result.drafts.isEmpty())
        assertNull(out4.result.updatedDraft)
        assertTrue(out4.result.outcome.replyText.contains("小王"))
        assertTrue(out4.result.outcome.replyText.contains("93"))
        assertTrue(out4.result.outcome.replyText.contains("不会"))

        // 查询：昨天/上周呢，时间窗正确且查询不写账
        val out5 = send("昨天花了多少", out4.state, counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, out5.result.outcome.action)
        assertTrue(out5.result.drafts.isEmpty())
        assertNull(out5.result.updatedDraft)
        assertEquals("昨天", out5.result.query!!.title)
        assertEquals("昨天", out5.state.lastQuery!!.title)

        val out6 = send("上周呢", out5.state, counter = counter)
        assertEquals(DialogueAction.ANSWER_QUERY, out6.result.outcome.action)
        assertTrue(out6.result.drafts.isEmpty())
        assertEquals("上周", out6.result.query!!.title)
        assertEquals(
            LocalDateTime.of(2026, 12, 7, 0, 0).atZone(zone).toInstant().toEpochMilli(),
            out6.result.query!!.startMillis
        )
    }

    @Test
    fun t07_duplicatePersonNamesAskAndSelectedPersonIdIsPreserved() {
        val counter = intArrayOf(0)
        val oneShot = send("昨天和小王吃饭花了186", initialState(), duplicatePeople, counter)
        assertEquals(DialogueAction.ASK_CLARIFICATION, oneShot.result.outcome.action)
        assertTrue(oneShot.result.drafts.isEmpty())
        assertTrue(oneShot.result.outcome.replyText.contains("朋友·小王"))
        assertTrue(oneShot.result.outcome.replyText.contains("同事·小王"))

        val chosen = send("同事", oneShot.state, duplicatePeople, counter)
        assertEquals(DialogueAction.CREATE_DRAFTS, chosen.result.outcome.action)
        val draft = chosen.result.drafts.single()
        assertEquals(12L, draft.personId)
        assertEquals("小王", draft.personName)

        // 旧解析入口在同名多人时不填人，绝不默认取第一位
        val legacy = LocalBookkeepingParser.parse(
            input = "昨天和小王吃饭花了186",
            categories = categories,
            ledgers = ledgers,
            people = duplicatePeople,
            platforms = platforms,
            accounts = accounts,
            today = today
        ).single()
        assertEquals("", legacy.personName)
        assertNull(legacy.personId)
    }

    @Test
    fun t07_contextResetsOnSwitchSessionLockAndLedgerEpoch() {
        val counter = intArrayOf(0)
        val made = send("昨天和小王吃饭", initialState(), counter = counter)
        val drafted = send("186", made.state, counter = counter)
        val activeState = drafted.state
        assertNotNull(activeState.activeDraft)

        // 同一会话且纪元一致：保留上下文
        assertEquals(activeState, validConversationState(activeState, 1L, 3L))
        // 切换会话：清空悬空指代
        val switched = validConversationState(activeState, 2L, 3L)
        assertNull(switched.activeDraft)
        assertNull(switched.pendingDraft)
        assertNull(switched.lastQuery)
        assertEquals(2L, switched.sessionId)
        // 恢复备份后账本纪元变化：清空
        val restored = validConversationState(activeState, 1L, 4L)
        assertNull(restored.activeDraft)
        assertNull(restored.pendingDraft)
        // 锁定清空（传入 null）后从空状态开始
        val locked = validConversationState(null, 1L, 3L)
        assertNull(locked.activeDraft)
        assertNull(locked.pendingDraft)

        // 切换后的会话发修正：不修改上一会话草稿
        val correctionAfterSwitch = send("不对，是支付宝", switched, counter = counter)
        assertEquals(DialogueAction.ASK_CLARIFICATION, correctionAfterSwitch.result.outcome.action)
        assertNull(correctionAfterSwitch.result.updatedDraft)
    }

    @Test
    fun queryFocusFiltersPayloadReadOnlyAndTitleShowsFocus() {
        val yesterdayStart = LocalDateTime.of(2026, 12, 18, 0, 0).atZone(zone).toInstant().toEpochMilli()
        val query = QueryContext(
            title = "昨天",
            startMillis = yesterdayStart,
            endMillis = yesterdayStart + 86_400_000L - 1L,
            focus = QueryFocus(categoryId = 112L, categoryName = "打车网约车")
        )
        val taxi = TransactionEntity(
            id = 1,
            rootType = RootType.EXPENSE,
            amountCents = 3_200L,
            categoryId = 112L,
            occurredAtMillis = yesterdayStart + 1_000L,
            personId = 11L,
            merchant = "滴滴出行"
        )
        val meal = TransactionEntity(
            id = 2,
            rootType = RootType.EXPENSE,
            amountCents = 2_500L,
            categoryId = 101L,
            occurredAtMillis = yesterdayStart + 2_000L,
            personId = 11L,
            merchant = "海底捞"
        )
        fun filteredBy(context: QueryContext) = com.tuanji.bookkeeping.ai.BillLookup
            .create(context, categories, yesterdayStart).matching(listOf(taxi, meal))
        val filtered = filteredBy(query)
        assertEquals(listOf(1L), filtered.map { it.id })
        assertEquals("昨天 · 打车网约车", AnalyticsQueryEngine.displayTitle(query))

        val byPerson = query.copy(focus = QueryFocus(personId = 11L, personName = "小王"))
        assertEquals(listOf(1L, 2L), filteredBy(byPerson).map { it.id })
        val byOtherPerson = query.copy(focus = QueryFocus(personId = 99L, personName = "别人"))
        assertTrue(filteredBy(byOtherPerson).isEmpty())
        val noFocus = query.copy(focus = QueryFocus())
        assertEquals(2, filteredBy(noFocus).size)
    }

    @Test
    fun oldDraftJsonWithoutPersonIdStillDecodes() {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val oldPayload = """{"draftId":"old-1","amountYuan":18.0,"merchant":"瑞幸咖啡","occurredDate":"2026-12-19"}"""
        val draft = json.decodeFromString(AiTransactionDraft.serializer(), oldPayload)
        assertEquals("old-1", draft.draftId)
        assertNull(draft.personId)
        assertFalse(draft.saved)
    }
}

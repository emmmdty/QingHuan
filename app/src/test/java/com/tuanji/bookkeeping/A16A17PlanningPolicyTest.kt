package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.EventEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemEntity
import com.tuanji.bookkeeping.data.local.entity.EventItemShareEntity
import com.tuanji.bookkeeping.data.local.entity.EventParticipantEntity
import com.tuanji.bookkeeping.data.local.entity.EventPaymentEntity
import com.tuanji.bookkeeping.data.local.entity.EventWithDetails
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.EventBalanceDirection
import com.tuanji.bookkeeping.data.model.EventBalanceStatus
import com.tuanji.bookkeeping.data.model.EventPaymentKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BackupCategoryDto
import com.tuanji.bookkeeping.data.repository.BackupEventDto
import com.tuanji.bookkeeping.data.repository.BackupEventItemDto
import com.tuanji.bookkeeping.data.repository.BackupEventParticipantDto
import com.tuanji.bookkeeping.data.repository.BackupEventPaymentDto
import com.tuanji.bookkeeping.data.repository.BackupEventShareDto
import com.tuanji.bookkeeping.data.repository.BackupManager
import com.tuanji.bookkeeping.data.repository.BackupRecurringBillDto
import com.tuanji.bookkeeping.data.repository.BackupRecurringOccurrenceDto
import com.tuanji.bookkeeping.data.repository.BackupTemplateDto
import com.tuanji.bookkeeping.data.repository.BackupTransactionDto
import com.tuanji.bookkeeping.data.repository.TuanJiBackupPayload
import com.tuanji.bookkeeping.domain.BackupReminderPolicy
import com.tuanji.bookkeeping.domain.BackupReminderReason
import com.tuanji.bookkeeping.domain.EventAccounting
import com.tuanji.bookkeeping.domain.EventDraft
import com.tuanji.bookkeeping.domain.EventItemDraft
import com.tuanji.bookkeeping.domain.EventParticipantDraft
import com.tuanji.bookkeeping.domain.EventPaymentDraft
import com.tuanji.bookkeeping.domain.EventSplitCalculator
import com.tuanji.bookkeeping.domain.LedgerMath
import com.tuanji.bookkeeping.domain.LedgerSelfCheck
import com.tuanji.bookkeeping.domain.RecurringBillMath
import com.tuanji.bookkeeping.domain.RecurringCycleKind
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.system.measureTimeMillis

/** A16/A17 纯逻辑与数据契约回归：活动账单元/分摊/往来、周期账单、备份提醒、备份与自检。 */
class A16A17PlanningPolicyTest {

    // === 活动分账：均分与零头 ===

    @Test
    fun eventSplit_equalSharesAndRemainderGoToSelf() {
        assertEquals(listOf(10_000L, 10_000L, 10_000L), EventSplitCalculator.splitEqual(30_000L, 3))
        // 100 元 3 人：多出的 1 分计入发起人（下标 0），其余份额严格相等。
        assertEquals(listOf(3_334L, 3_333L, 3_333L), EventSplitCalculator.splitEqual(10_000L, 3))
        val maxPeople = EventSplitCalculator.splitEqual(1_000L, 20)
        assertEquals(20, maxPeople.size)
        assertEquals(1_000L, maxPeople.sum())
        // 单人活动也允许（只按项目拆分类记账）
        assertEquals(listOf(300L), EventSplitCalculator.splitEqual(300L, 1))
        assertThrows(IllegalArgumentException::class.java) { EventSplitCalculator.splitEqual(0L, 3) }
        assertThrows(IllegalArgumentException::class.java) { EventSplitCalculator.splitEqual(300L, 0) }
        assertThrows(IllegalArgumentException::class.java) { EventSplitCalculator.splitEqual(300L, 21) }
        assertThrows(IllegalArgumentException::class.java) { EventSplitCalculator.splitEqual(2L, 3) }
    }

    // === 活动分账：草稿校验与默认垫付流水 ===

    @Test
    fun eventAccounting_userExample_othersAdvanceCreatesPayableThenSettles() {
        // 2026-12-19 19:17:39 三人聚餐+打车；林舟代垫原总账 305.5（餐费 284=252 券+32 付，打车 21.5=9.3+12.2）。
        // 我通过微信零钱通群收款实付 101.67：餐饮分摊 94.51 + 打车分摊 7.16。
        val draft = EventDraft(
            sourceDraftId = "evt-user-example",
            title = "聚餐+打车 AA",
            occurredAtMillis = 1_797_751_059_000L,
            note = "3人聚餐及来回打车AA群收款",
            participants = listOf(
                EventParticipantDraft("我", isSelf = true),
                EventParticipantDraft("林舟"),
                EventParticipantDraft("同行人3")
            ),
            items = listOf(
                EventItemDraft(
                    categoryId = 11L,
                    title = "餐饮",
                    totalCents = 28_400L,
                    payerIndex = 1,
                    shares = listOf(9_451L, 9_474L, 9_475L),
                    note = "252元券+额外付32元"
                ),
                EventItemDraft(
                    categoryId = 12L,
                    title = "打车",
                    totalCents = 2_150L,
                    payerIndex = 1,
                    shares = listOf(716L, 717L, 717L),
                    note = "去9.3元+回12.2元"
                )
            ),
            selfPaymentAccountId = 2L,
            selfPlatformId = 3L
        )
        assertNull(EventAccounting.validateDraft(draft))
        val defaults = EventAccounting.effectivePayments(draft)
        assertEquals(2, defaults.size)
        assertTrue(defaults.all { it.kind == EventPaymentKind.ADVANCE && it.fromIndex == 1 })
        assertEquals(listOf(28_400L, 2_150L), defaults.map { it.amountCents })

        val graph = graphFromDraft(draft, payments = defaults)
        assertEquals(10_167L, EventAccounting.selfExpenseCents(graph))
        val balances = EventAccounting.computeBalances(graph)
        assertEquals(1, balances.size)
        val wang = balances.single()
        assertEquals("林舟", wang.participantName)
        assertEquals(EventBalanceDirection.PAYABLE, wang.direction)
        assertEquals(10_167L, wang.originalCents)
        assertEquals(0L, wang.settledCents)
        assertEquals(10_167L, wang.openCents)
        assertEquals(EventBalanceStatus.OPEN, wang.status)

        // 结算方向校验：只能由“我”向林舟付，不能反向或超额。
        assertNotNull(EventAccounting.validateSettlement(wang, 1L, fromSelf = false))
        assertNotNull(EventAccounting.validateSettlement(wang, 10_168L, fromSelf = true))
        assertNotNull(EventAccounting.validateSettlement(wang, 0L, fromSelf = true))
        assertNull(EventAccounting.validateSettlement(wang, 10_167L, fromSelf = true))

        // 登记微信群收款：我通过零钱通向林舟付款 101.67，应付结清。
        val settledGraph = graphFromDraft(
            draft,
            payments = defaults + EventPaymentDraft(
                kind = EventPaymentKind.SETTLEMENT,
                fromIndex = 0,
                toIndex = 1,
                amountCents = 10_167L,
                paymentAccountId = 2L,
                platformId = 3L,
                occurredAtMillis = 1_797_751_059_000L,
                note = "微信群收款"
            )
        )
        val settled = EventAccounting.computeBalances(settledGraph).single()
        assertEquals(EventBalanceDirection.PAYABLE, settled.direction)
        assertEquals(10_167L, settled.originalCents)
        assertEquals(10_167L, settled.settledCents)
        assertEquals(0L, settled.openCents)
        assertEquals(EventBalanceStatus.SETTLED, settled.status)
    }

    @Test
    fun eventAccounting_iFrontedOthersOwePartialAndFullSettlement() {
        val draft = EventDraft(
            sourceDraftId = "evt-self-front",
            title = "三人火锅",
            occurredAtMillis = 1_700_000_000_000L,
            participants = listOf(
                EventParticipantDraft("我", isSelf = true),
                EventParticipantDraft("甲"),
                EventParticipantDraft("乙")
            ),
            items = listOf(
                EventItemDraft(
                    categoryId = 11L,
                    title = "火锅",
                    totalCents = 30_000L,
                    payerIndex = 0,
                    shares = listOf(10_000L, 10_000L, 10_000L)
                )
            ),
            selfPaymentAccountId = 9L,
            selfPlatformId = 3L
        )
        val defaults = EventAccounting.effectivePayments(draft)
        val advance = defaults.single()
        assertEquals(EventPaymentKind.ADVANCE, advance.kind)
        assertEquals(0, advance.fromIndex)
        assertEquals(30_000L, advance.amountCents)
        assertEquals(9L, advance.paymentAccountId)

        val graph = graphFromDraft(draft, payments = defaults)
        val balances = EventAccounting.computeBalances(graph)
        assertEquals(listOf("甲", "乙"), balances.map { it.participantName })
        assertTrue(balances.all {
            it.direction == EventBalanceDirection.RECEIVABLE &&
                it.originalCents == 10_000L &&
                it.openCents == 10_000L &&
                it.status == EventBalanceStatus.OPEN
        })

        val jia = balances.first()
        // 应收只能由甲付给我，超额/反向拒绝。
        assertNotNull(EventAccounting.validateSettlement(jia, 1L, fromSelf = true))
        assertNotNull(EventAccounting.validateSettlement(jia, 10_001L, fromSelf = false))
        assertNull(EventAccounting.validateSettlement(jia, 4_000L, fromSelf = false))

        // 甲先付 40，再付 60，分两次结清；乙仍待收。
        val partialGraph = graphFromDraft(
            draft,
            payments = defaults + EventPaymentDraft(
                kind = EventPaymentKind.SETTLEMENT,
                fromIndex = 1,
                toIndex = 0,
                amountCents = 4_000L,
                paymentAccountId = 9L
            )
        )
        val partial = EventAccounting.computeBalances(partialGraph).first { it.participantName == "甲" }
        assertEquals(EventBalanceStatus.PARTIAL, partial.status)
        assertEquals(4_000L, partial.settledCents)
        assertEquals(6_000L, partial.openCents)

        val fullGraph = graphFromDraft(
            draft,
            payments = defaults + listOf(
                EventPaymentDraft(
                    kind = EventPaymentKind.SETTLEMENT,
                    fromIndex = 1,
                    toIndex = 0,
                    amountCents = 4_000L,
                    paymentAccountId = 9L
                ),
                EventPaymentDraft(
                    kind = EventPaymentKind.SETTLEMENT,
                    fromIndex = 1,
                    toIndex = 0,
                    amountCents = 6_000L,
                    paymentAccountId = 9L
                )
            )
        )
        val jiaFull = EventAccounting.computeBalances(fullGraph).first { it.participantName == "甲" }
        assertEquals(EventBalanceStatus.SETTLED, jiaFull.status)
        assertEquals(0L, jiaFull.openCents)
        val yi = EventAccounting.computeBalances(fullGraph).first { it.participantName == "乙" }
        assertEquals(10_000L, yi.openCents)
    }

    @Test
    fun eventAccounting_mixedPayersNetBalancesAndSingleParticipantMultiCategory() {
        val draft = EventDraft(
            sourceDraftId = "evt-mixed",
            title = "餐饮+打车混合垫付",
            occurredAtMillis = 1_700_000_000_000L,
            participants = listOf(
                EventParticipantDraft("我", isSelf = true),
                EventParticipantDraft("甲"),
                EventParticipantDraft("乙")
            ),
            items = listOf(
                // 我付餐费 100：我 30，甲 35，乙 35
                EventItemDraft(11L, "餐饮", 10_000L, payerIndex = 0, shares = listOf(3_000L, 3_500L, 3_500L)),
                // 甲付打车 60：三人各 20
                EventItemDraft(12L, "打车", 6_000L, payerIndex = 1, shares = listOf(2_000L, 2_000L, 2_000L))
            )
        )
        assertNull(EventAccounting.validateDraft(draft))
        val graph = graphFromDraft(draft, payments = EventAccounting.effectivePayments(draft))
        val balances = EventAccounting.computeBalances(graph).associateBy { it.participantName }
        // 甲：欠我 35 - 我欠甲 20 = 净应收 15
        assertEquals(EventBalanceDirection.RECEIVABLE, balances.getValue("甲").direction)
        assertEquals(1_500L, balances.getValue("甲").openCents)
        // 乙：欠我 35，无代垫
        assertEquals(3_500L, balances.getValue("乙").openCents)
        // 我的净支出 = 30 + 20 = 50
        assertEquals(5_000L, EventAccounting.selfExpenseCents(graph))

        // 单人活动（只做多项目拆分展示）合法且不产生往来。
        val solo = EventDraft(
            sourceDraftId = "evt-solo-split",
            title = "一餐两项目拆分",
            occurredAtMillis = 1_700_000_000_000L,
            participants = listOf(EventParticipantDraft("我", isSelf = true)),
            items = listOf(
                EventItemDraft(11L, "餐饮", 9_451L, payerIndex = 0, shares = listOf(9_451L)),
                EventItemDraft(12L, "打车", 716L, payerIndex = 0, shares = listOf(716L))
            )
        )
        assertNull(EventAccounting.validateDraft(solo))
        val soloGraph = graphFromDraft(solo, payments = EventAccounting.effectivePayments(solo))
        assertEquals(10_167L, EventAccounting.selfExpenseCents(soloGraph))
        assertTrue(EventAccounting.computeBalances(soloGraph).isEmpty())
    }

    @Test
    fun eventAccounting_validationRejectsBrokenDrafts() {
        fun base() = EventDraft(
            sourceDraftId = "evt-validate",
            title = "测试活动",
            occurredAtMillis = 1_700_000_000_000L,
            participants = listOf(
                EventParticipantDraft("我", isSelf = true),
                EventParticipantDraft("甲")
            ),
            items = listOf(
                EventItemDraft(11L, "餐饮", 10_000L, 0, listOf(5_000L, 5_000L))
            )
        )
        assertNull(EventAccounting.validateDraft(base()))
        val three = base().copy(participants = base().participants + EventParticipantDraft("乙"),
            items = listOf(EventItemDraft(11L, "餐饮", 10_000L, 0, listOf(5000L, 3000L, 2000L))))
        assertNotNull(EventAccounting.validateDraft(three.copy(
            payments = listOf(EventPaymentDraft(EventPaymentKind.SETTLEMENT, 1, 2, 100))
        )))
        assertNotNull(EventAccounting.validateDraft(three.copy(
            items = listOf(EventItemDraft(11L, "餐饮", 1L, 0, listOf(Long.MAX_VALUE, Long.MAX_VALUE, 3L)))
        )))
        assertNotNull(EventAccounting.validateDraft(base().copy(title = " ")))
        assertNotNull(EventAccounting.validateDraft(base().copy(occurredAtMillis = 0L)))
        assertNotNull(EventAccounting.validateDraft(base().copy(participants = listOf(EventParticipantDraft("甲")))))
        assertNotNull(
            EventAccounting.validateDraft(
                base().copy(
                    participants = listOf(
                        EventParticipantDraft("我", isSelf = true),
                        EventParticipantDraft("甲", isSelf = true)
                    )
                )
            )
        )
        assertNotNull(
            EventAccounting.validateDraft(
                base().copy(participants = listOf(EventParticipantDraft(" "), EventParticipantDraft("甲")))
            )
        )
        assertNotNull(
            EventAccounting.validateDraft(
                base().copy(
                    participants = listOf(
                        EventParticipantDraft("我", isSelf = true),
                        EventParticipantDraft("我")
                    )
                )
            )
        )
        assertNotNull(EventAccounting.validateDraft(base().copy(items = emptyList())))
        assertNotNull(EventAccounting.validateDraft(base().copy(items = listOf(base().items.single().copy(categoryId = 0L)))))
        assertNotNull(EventAccounting.validateDraft(base().copy(items = listOf(base().items.single().copy(totalCents = 0L)))))
        assertNotNull(EventAccounting.validateDraft(base().copy(items = listOf(base().items.single().copy(shares = listOf(5_000L, 4_999L))))))
        assertNotNull(EventAccounting.validateDraft(base().copy(items = listOf(base().items.single().copy(shares = listOf(5_000L, -1L))))))
        assertNotNull(EventAccounting.validateDraft(base().copy(items = listOf(base().items.single().copy(payerIndex = 5)))))
        assertNotNull(
            EventAccounting.validateDraft(
                base().copy(items = listOf(base().items.single().copy(shares = listOf(10_000L))))
            )
        )
        assertNotNull(
            EventAccounting.validateDraft(
                base().copy(
                    payments = listOf(
                        EventPaymentDraft(EventPaymentKind.SETTLEMENT, 0, 0, amountCents = 100L)
                    )
                )
            )
        )
        assertNotNull(
            EventAccounting.validateDraft(
                base().copy(
                    payments = listOf(
                        EventPaymentDraft(EventPaymentKind.SETTLEMENT, 0, null, amountCents = 100L)
                    )
                )
            )
        )
        assertNotNull(
            EventAccounting.validateDraft(
                base().copy(
                    payments = listOf(
                        EventPaymentDraft(EventPaymentKind.ADVANCE, 0, amountCents = 0L)
                    )
                )
            )
        )
    }

    @Test
    fun eventAccounting_incomeItemsAndCustomPaidAmounts() {
        val incomeSelfReceived = EventDraft(
            sourceDraftId = "evt-income-self",
            title = "红包代收",
            occurredAtMillis = 1_700_000_000_000L,
            participants = listOf(EventParticipantDraft("我", isSelf = true), EventParticipantDraft("甲")),
            items = listOf(
                EventItemDraft(
                    categoryId = 31L,
                    title = "红包收入",
                    totalCents = 10_000L,
                    payerIndex = 0,
                    shares = listOf(5_000L, 5_000L),
                    rootType = RootType.INCOME,
                    paidCents = 8_000L
                )
            )
        )
        assertNull(EventAccounting.validateDraft(incomeSelfReceived))
        val incomePayments = EventAccounting.effectivePayments(incomeSelfReceived)
        assertEquals(8_000L, incomePayments.single().amountCents)
        val incomeGraph = graphFromDraft(incomeSelfReceived, incomePayments)
        assertEquals(5_000L, EventAccounting.selfIncomeCents(incomeGraph))
        assertEquals(0L, EventAccounting.selfExpenseCents(incomeGraph))
        val payable = EventAccounting.computeBalances(incomeGraph).single()
        assertEquals("甲", payable.participantName)
        assertEquals(EventBalanceDirection.PAYABLE, payable.direction)
        assertEquals(5_000L, payable.openCents)

        val incomeOtherReceived = incomeSelfReceived.copy(
            items = listOf(
                incomeSelfReceived.items.single().copy(payerIndex = 1, paidCents = null)
            )
        )
        assertNull(EventAccounting.validateDraft(incomeOtherReceived))
        val receivable = EventAccounting.computeBalances(
            graphFromDraft(incomeOtherReceived, EventAccounting.effectivePayments(incomeOtherReceived))
        ).single()
        assertEquals("甲", receivable.participantName)
        assertEquals(EventBalanceDirection.RECEIVABLE, receivable.direction)
        assertEquals(5_000L, receivable.openCents)

        val invalidIncome = incomeSelfReceived.copy(
            items = listOf(incomeSelfReceived.items.single().copy(rootType = RootType.EXCLUDED))
        )
        assertNotNull(EventAccounting.validateDraft(invalidIncome))
        val invalidPaid = incomeSelfReceived.copy(
            items = listOf(incomeSelfReceived.items.single().copy(paidCents = 0L))
        )
        assertNotNull(EventAccounting.validateDraft(invalidPaid))
    }

    @Test
    fun eventAccounting_settlementRevisionFlipsToOppositeCreditBalance() {
        val draft = EventDraft(
            sourceDraftId = "evt-over",
            title = "结算与修订测试",
            occurredAtMillis = 1_700_000_000_000L,
            participants = listOf(
                EventParticipantDraft("我", isSelf = true),
                EventParticipantDraft("甲")
            ),
            items = listOf(
                EventItemDraft(11L, "餐饮", 10_000L, 0, listOf(5_000L, 5_000L))
            )
        )
        // 甲原本只欠 50，却已付 60：超出 10 自动变成我应付甲 10（同一活动下继续挂账/可结算）。
        val overPaid = graphFromDraft(
            draft,
            payments = EventAccounting.effectivePayments(draft) + EventPaymentDraft(
                kind = EventPaymentKind.SETTLEMENT,
                fromIndex = 1,
                toIndex = 0,
                amountCents = 6_000L,
                paymentAccountId = 9L
            )
        )
        val balance = EventAccounting.computeBalances(overPaid).single()
        assertEquals(EventBalanceDirection.PAYABLE, balance.direction)
        assertEquals(1_000L, balance.originalCents)
        assertEquals(1_000L, balance.openCents)
        assertEquals(EventBalanceStatus.OPEN, balance.status)
        // 反向结算（我付甲 10）则净应收变成 60（仍挂在同一活动下，不丢结算流水）。
        val wrongDirection = graphFromDraft(
            draft,
            payments = EventAccounting.effectivePayments(draft) + EventPaymentDraft(
                kind = EventPaymentKind.SETTLEMENT,
                fromIndex = 0,
                toIndex = 1,
                amountCents = 1_000L,
                paymentAccountId = 9L
            )
        )
        val flipped = EventAccounting.computeBalances(wrongDirection).single()
        assertEquals(EventBalanceDirection.RECEIVABLE, flipped.direction)
        assertEquals(6_000L, flipped.openCents)
        assertEquals(EventBalanceStatus.OPEN, flipped.status)
    }

    // === 周期账单日期 ===

    @Test
    fun recurringMath_clampsMonthEndAndBuildsStableKeys() {
        val anchor = LocalDate.of(2026, 1, 31)
        val upTo = LocalDate.of(2026, 4, 30)
        val monthly = RecurringBillMath.dueInstances(anchor, RecurringCycleKind.MONTHLY, 1, upTo)
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 30)
            ),
            monthly.map { it.dueDate }
        )
        assertEquals(listOf("2026-01", "2026-02", "2026-03", "2026-04"), monthly.map { it.periodKey })
        assertEquals(LocalDate.of(2026, 3, 31), RecurringBillMath.nextDueDateAfter(anchor, RecurringCycleKind.MONTHLY, 1, LocalDate.of(2026, 2, 28)))
        assertEquals(LocalDate.of(2026, 5, 31), RecurringBillMath.nextDueDateAfter(anchor, RecurringCycleKind.MONTHLY, 1, LocalDate.of(2026, 4, 30)))

        val biMonthly = RecurringBillMath.dueInstances(anchor, RecurringCycleKind.MONTHLY, 2, LocalDate.of(2026, 5, 31))
        assertEquals(listOf("2026-01", "2026-03", "2026-05"), biMonthly.map { it.periodKey })
        val quarterly = RecurringBillMath.dueInstances(anchor, RecurringCycleKind.QUARTERLY, 1, LocalDate.of(2026, 10, 31))
        assertEquals(listOf("2026-01", "2026-04", "2026-07", "2026-10"), quarterly.map { it.periodKey })
        val weekly = RecurringBillMath.dueInstances(LocalDate.of(2026, 12, 1), RecurringCycleKind.WEEKLY, 1, LocalDate.of(2026, 12, 15))
        assertEquals(
            listOf("2026-12-01", "2026-12-08", "2026-12-15"),
            weekly.map { it.periodKey }
        )
        val yearly = RecurringBillMath.dueInstances(LocalDate.of(2024, 2, 29), RecurringCycleKind.YEARLY, 1, LocalDate.of(2027, 12, 31))
        assertEquals(
            listOf(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 2, 28), LocalDate.of(2026, 2, 28), LocalDate.of(2027, 2, 28)),
            yearly.map { it.dueDate }
        )
        assertEquals(listOf("2024", "2025", "2026", "2027"), yearly.map { it.periodKey })
        assertTrue(RecurringBillMath.dueInstances(LocalDate.of(2026, 12, 10), RecurringCycleKind.DAILY, 1, LocalDate.of(2026, 12, 1)).isEmpty())
    }

    @Test
    fun recurringMath_preservesAnchorTimeAndHandlesLargeBacklogWithinBudget() {
        val zone = ZoneId.of("Asia/Shanghai")
        val anchorMillis = LocalDate.of(2026, 1, 31).atTime(LocalTime.of(9, 15, 30)).atZone(zone).toInstant().toEpochMilli()
        val dueMillis = RecurringBillMath.dueAtMillis(LocalDate.of(2026, 2, 28), anchorMillis, zone)
        assertEquals(LocalTime.of(9, 15, 30), java.time.Instant.ofEpochMilli(dueMillis).atZone(zone).toLocalTime())

        val tenYearsDaily = LocalDate.of(2016, 1, 1)
        // 预热 JVM/类加载后再计时，避免把首次加载波动计入周期计算 SLA。
        RecurringBillMath.dueInstances(tenYearsDaily, RecurringCycleKind.DAILY, 1, LocalDate.of(2025, 12, 31))
        var instances = emptyList<com.tuanji.bookkeeping.domain.RecurringDueInstance>()
        val elapsed = measureTimeMillis {
            instances = RecurringBillMath.dueInstances(
                tenYearsDaily,
                RecurringCycleKind.DAILY,
                1,
                LocalDate.of(2025, 12, 31)
            )
        }
        assertEquals(RecurringBillMath.MAX_INSTANCES, instances.size)
        assertEquals("2025-12-31", instances.last().periodKey)
        assertEquals(instances.size, instances.map { it.periodKey }.distinct().size)
        val budgetMs = if (System.getenv("CI").equals("true", ignoreCase = true)) 2_000L else 500L
        assertTrue("大跨度周期计算耗时过长: ${elapsed}ms（预算 ${budgetMs}ms）", elapsed < budgetMs)

        val huge = RecurringBillMath.dueInstances(
            LocalDate.of(1900, 1, 1),
            RecurringCycleKind.DAILY,
            1,
            LocalDate.of(2100, 1, 1)
        )
        assertEquals(RecurringBillMath.MAX_INSTANCES, huge.size)
        assertEquals(LocalDate.of(2100, 1, 1), huge.last().dueDate)
        assertEquals("2100-01-01", huge.last().periodKey)
        assertEquals(LocalDate.of(2100, 1, 1).minusDays((RecurringBillMath.MAX_INSTANCES - 1).toLong()), huge.first().dueDate)
        assertTrue(RecurringBillMath.dueInstances(LocalDate.of(2026, 1, 1), RecurringCycleKind.MONTHLY, 0, LocalDate.of(2026, 12, 1)).isEmpty())
    }

    @Test
    fun recurringMath_mapsStandardCycleDaysAndFallsBackToCustomDays() {
        assertEquals(RecurringCycleKind.DAILY to 1, RecurringBillMath.cycleForDays(1))
        assertEquals(RecurringCycleKind.WEEKLY to 1, RecurringBillMath.cycleForDays(7))
        assertEquals(RecurringCycleKind.WEEKLY to 2, RecurringBillMath.cycleForDays(14))
        assertEquals(RecurringCycleKind.MONTHLY to 1, RecurringBillMath.cycleForDays(30))
        assertEquals(RecurringCycleKind.MONTHLY to 1, RecurringBillMath.cycleForDays(31))
        assertEquals(RecurringCycleKind.MONTHLY to 2, RecurringBillMath.cycleForDays(60))
        assertEquals(RecurringCycleKind.QUARTERLY to 1, RecurringBillMath.cycleForDays(90))
        assertEquals(RecurringCycleKind.QUARTERLY to 2, RecurringBillMath.cycleForDays(180))
        assertEquals(RecurringCycleKind.YEARLY to 1, RecurringBillMath.cycleForDays(365))
        assertEquals(RecurringCycleKind.YEARLY to 2, RecurringBillMath.cycleForDays(730))
        assertNull(RecurringBillMath.cycleForDays(0))
        assertEquals(RecurringCycleKind.CUSTOM_DAYS to 2, RecurringBillMath.cycleForDays(2))
        assertEquals(RecurringCycleKind.CUSTOM_DAYS to 10, RecurringBillMath.cycleForDays(10))
        assertEquals(RecurringCycleKind.CUSTOM_DAYS to 45, RecurringBillMath.cycleForDays(45))
        assertEquals(RecurringCycleKind.CUSTOM_DAYS to 100, RecurringBillMath.cycleForDays(100))
        assertEquals(RecurringCycleKind.CUSTOM_DAYS to 200, RecurringBillMath.cycleForDays(200))
        assertEquals(RecurringCycleKind.CUSTOM_DAYS to 349, RecurringBillMath.cycleForDays(349))
        // 自定义天数：每 10 天生成一次，期键按日期稳定去重
        val custom = RecurringBillMath.dueInstances(
            LocalDate.of(2026, 12, 1),
            RecurringCycleKind.CUSTOM_DAYS,
            10,
            LocalDate.of(2026, 12, 31)
        )
        assertEquals(listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 31)), custom.map { it.dueDate })
        assertEquals(4, custom.map { it.periodKey }.distinct().size)
    }

    // === 备份提醒 ===

    @Test
    fun backupReminder_triggersOnNeverStaleAndThirtyNewTransactions() {
        val day = 86_400_000L
        val now = 1_800_000_000_000L
        assertFalse(
            BackupReminderPolicy.evaluate(now, null, currentTransactionCount = 0, lastBackupTransactionCount = null).due
        )
        val never = BackupReminderPolicy.evaluate(now, null, currentTransactionCount = 1, lastBackupTransactionCount = null)
        assertTrue(never.due)
        assertEquals(BackupReminderReason.NEVER_BACKED_UP, never.reason)

        val exactly14 = BackupReminderPolicy.evaluate(now, now - 14 * day, 10, 0)
        assertFalse(exactly14.due)
        val over14 = BackupReminderPolicy.evaluate(now, now - 14 * day - 1, 10, 0)
        assertTrue(over14.due)
        assertEquals(BackupReminderReason.STALE_DAYS, over14.reason)
        assertEquals(14L, over14.daysSinceBackup)

        val fresh = now - day
        assertFalse(BackupReminderPolicy.evaluate(now, fresh, 129, 100).due)
        val newTx = BackupReminderPolicy.evaluate(now, fresh, 130, 100)
        assertTrue(newTx.due)
        assertEquals(BackupReminderReason.NEW_TRANSACTIONS, newTx.reason)
        assertEquals(30, newTx.newTransactions)

        assertFalse(BackupReminderPolicy.evaluate(now, fresh, 500, null).due)
        val shrunk = BackupReminderPolicy.evaluate(now, fresh, 10, 100)
        assertFalse(shrunk.due)
        assertEquals(0, shrunk.newTransactions)
    }

    // === 备份 DTO 与校验 ===

    private fun validCategory() = BackupCategoryDto(
        id = 11L,
        rootType = "EXPENSE",
        name = "餐饮美食",
        iconKey = "ic",
        colorHex = 1L
    )

    private fun validPayload(): TuanJiBackupPayload = TuanJiBackupPayload(
        schemaVersion = BackupManager.CURRENT_SCHEMA_VERSION,
        categories = listOf(validCategory()),
        transactions = listOf(
            BackupTransactionDto(
                id = 100L,
                rootType = "EXPENSE",
                amountCents = 10_000L,
                categoryId = 11L,
                occurredAtMillis = 1_700_000_000_000L,
                merchant = "聚餐+打车 AA",
                stableId = "stable-100",
                eventId = 10L,
                eventItemId = 1000L
            ),
            BackupTransactionDto(
                id = 101L,
                rootType = "EXCLUDED",
                amountCents = 20_000L,
                categoryId = 11L,
                occurredAtMillis = 1_700_000_000_000L,
                merchant = "聚餐+打车 AA",
                stableId = "stable-101",
                eventId = 10L,
                eventPaymentId = 1001L
            )
        ),
        templates = listOf(
            BackupTemplateDto(
                id = 1L,
                name = "午饭",
                rootType = "EXPENSE",
                amountCents = 2_500L,
                categoryId = 11L
            )
        ),
        recurringBills = listOf(
            BackupRecurringBillDto(
                id = 10L,
                title = "视频会员",
                rootType = "EXPENSE",
                amountCents = 2_500L,
                categoryId = 11L,
                startAtMillis = 1_700_000_000_000L
            )
        ),
        recurringOccurrences = listOf(
            BackupRecurringOccurrenceDto(
                id = 20L,
                ruleId = 10L,
                periodKey = "2026-12",
                dueAtMillis = 1_700_000_000_000L,
                title = "视频会员",
                rootType = "EXPENSE",
                amountCents = 2_500L,
                categoryId = 11L
            )
        ),
        events = listOf(
            BackupEventDto(
                id = 10L,
                title = "聚餐+打车 AA",
                occurredAtMillis = 1_700_000_000_000L,
                note = "三人",
                participants = listOf(
                    BackupEventParticipantDto(id = 1L, name = "我", isSelf = true, sortOrder = 0),
                    BackupEventParticipantDto(id = 2L, name = "甲", sortOrder = 1)
                ),
                items = listOf(
                    BackupEventItemDto(
                        id = 1000L,
                        categoryId = 11L,
                        title = "餐饮",
                        totalCents = 20_000L,
                        payerParticipantId = 1L
                    )
                ),
                shares = listOf(
                    BackupEventShareDto(id = 1L, itemId = 1000L, participantId = 1L, amountCents = 10_000L),
                    BackupEventShareDto(id = 2L, itemId = 1000L, participantId = 2L, amountCents = 10_000L)
                ),
                payments = listOf(
                    BackupEventPaymentDto(
                        id = 1001L,
                        kind = "ADVANCE",
                        fromParticipantId = 1L,
                        amountCents = 20_000L,
                        occurredAtMillis = 1_700_000_000_000L,
                        linkedTransactionId = 101L
                    )
                )
            )
        )
    )

    @Test
    fun backupPayload_validatesAndRoundTripsEventGraph() {
        val encoded = Json { encodeDefaults = true }.encodeToString(validPayload())
        val decoded = BackupManager.parseAndValidate(encoded)
        assertEquals(1, decoded.templates.size)
        assertEquals(1, decoded.recurringBills.size)
        assertEquals(1, decoded.recurringOccurrences.size)
        assertEquals(1, decoded.events.size)
        val event = decoded.events.single()
        assertEquals(2, event.participants.size)
        assertEquals(1, event.items.size)
        assertEquals(2, event.shares.size)
        assertEquals(1, event.payments.size)
        assertEquals(10L, decoded.transactions.first().eventId)
        assertEquals(1000L, decoded.transactions.first().eventItemId)
        assertEquals(1001L, decoded.transactions.last().eventPaymentId)

        // 不再兼容旧 v1 备份：直接按版本不兼容拒绝。
        val oldJson = """{"schemaVersion":1,"categories":[{"id":1,"rootType":"EXPENSE","name":"餐饮","iconKey":"ic","colorHex":1}],"transactions":[{"id":2,"rootType":"EXPENSE","amountCents":100,"categoryId":1,"occurredAtMillis":1700000000000,"merchant":"面馆"}]}"""
        assertThrows(IllegalArgumentException::class.java) { BackupManager.parseAndValidate(oldJson) }
    }

    @Test
    fun backupValidation_rejectsBrokenEventReferencesAndValues() {
        fun rejects(payload: TuanJiBackupPayload) {
            assertThrows(IllegalArgumentException::class.java) { BackupManager.validate(payload) }
        }
        val base = validPayload()
        val event = base.events.single()

        // 参与者没有“我”或出现两个“我”
        rejects(base.copy(
            ledgers = listOf(com.tuanji.bookkeeping.data.repository.BackupLedgerDto(1, "日常", "book", 1)),
            events = listOf(event.copy(ledgerIds = listOf(1L, 99L)))
        ))
        rejects(base.copy(events = listOf(event.copy(participants = event.participants.map { it.copy(isSelf = false) }))))
        rejects(base.copy(events = listOf(event.copy(participants = event.participants.map { it.copy(isSelf = true) }))))
        // 参与者姓名重复 / 为空
        rejects(base.copy(events = listOf(event.copy(participants = listOf(
            BackupEventParticipantDto(1L, "我", isSelf = true),
            BackupEventParticipantDto(2L, "我")
        )))))
        rejects(base.copy(events = listOf(event.copy(participants = listOf(
            BackupEventParticipantDto(1L, "我", isSelf = true),
            BackupEventParticipantDto(2L, " ")
        )))))
        // 分摊合计不一致 / 分摊引用不存在参与者
        rejects(base.copy(events = listOf(event.copy(
            shares = listOf(
                BackupEventShareDto(1L, 1000L, 1L, 10_000L),
                BackupEventShareDto(2L, 1000L, 2L, 9_999L)
            )
        ))))
        rejects(base.copy(events = listOf(event.copy(
            shares = event.shares.map { it.copy(participantId = 99L) }
        ))))
        // 项目付款人不存在
        rejects(base.copy(events = listOf(event.copy(
            items = listOf(event.items.single().copy(payerParticipantId = 99L))
        ))))
        // 涉及本人的流水缺少关联账单 / 关联账单金额不一致 / 流水类型不对
        rejects(base.copy(events = listOf(event.copy(
            payments = listOf(event.payments.single().copy(linkedTransactionId = null))
        ))))
        rejects(base.copy(events = listOf(event.copy(
            payments = listOf(event.payments.single().copy(amountCents = 19_999L))
        ))))
        rejects(base.copy(events = listOf(event.copy(
            payments = listOf(event.payments.single().copy(kind = "SETTLEMENT", toParticipantId = 1L, linkedTransactionId = 101L))
        ))))
        // 活动子账单引用不存在的项目/流水
        rejects(base.copy(transactions = listOf(
            base.transactions.first().copy(eventItemId = 9999L),
            base.transactions.last()
        )))
        rejects(base.copy(transactions = listOf(
            base.transactions.first(),
            base.transactions.last().copy(eventPaymentId = 9999L)
        )))
        // 活动子账单标记冲减/转账冲突
        rejects(base.copy(transactions = listOf(
            base.transactions.first().copy(transferAccountId = 3L, paymentAccountId = 4L),
            base.transactions.last()
        )))
        // 账单带入活动字段却没有 eventId
        rejects(base.copy(transactions = listOf(
            base.transactions.first().copy(eventId = null, eventItemId = null),
            base.transactions.last().copy(eventId = null, eventPaymentId = null)
        )))
        // 周期规则非法间隔/周期类型
        rejects(base.copy(recurringBills = listOf(base.recurringBills.single().copy(intervalCount = 0))))
        rejects(base.copy(recurringBills = listOf(base.recurringBills.single().copy(cycle = "HOURLY"))))
        // 模板金额为 0 / 无名称
        rejects(base.copy(templates = listOf(base.templates.single().copy(amountCents = 0L))))
        rejects(base.copy(templates = listOf(base.templates.single().copy(name = " "))))
        // 转账同账户 / 转账误挂支出
        rejects(
            base.copy(
                transactions = listOf(
                    base.transactions.first().copy(
                        eventId = null,
                        eventItemId = null,
                        paymentAccountId = 3L,
                        transferAccountId = 3L,
                        rootType = "EXCLUDED"
                    )
                ),
                events = emptyList()
            )
        )
        rejects(
            base.copy(
                transactions = listOf(
                    base.transactions.first().copy(
                        eventId = null,
                        eventItemId = null,
                        paymentAccountId = 3L,
                        transferAccountId = 4L,
                        rootType = "EXPENSE"
                    )
                ),
                events = emptyList()
            )
        )
    }

    @Test
    fun backupValidation_rejectsCrossEventDuplicateIdsAndSourceDraftIds() {
        fun rejects(payload: TuanJiBackupPayload) {
            assertThrows(IllegalArgumentException::class.java) { BackupManager.validate(payload) }
        }
        val base = validPayload()
        val first = base.events.single().copy(sourceDraftId = "event-dup")
        val second = first.copy(
            id = 11L,
            title = "第二场",
            participants = listOf(BackupEventParticipantDto(id = 3L, name = "我", isSelf = true, sortOrder = 0)),
            items = listOf(BackupEventItemDto(id = 1002L, categoryId = 11L, title = "餐饮", totalCents = 10_000L, payerParticipantId = 3L)),
            shares = listOf(BackupEventShareDto(id = 3L, itemId = 1002L, participantId = 3L, amountCents = 10_000L)),
            payments = emptyList()
        )
        // 正常情况下两场活动本身合法（不同 sourceDraftId 时通过）
        BackupManager.validate(base.copy(events = listOf(first.copy(sourceDraftId = null), second.copy(sourceDraftId = null))))
        rejects(base.copy(events = listOf(first, second)))
        rejects(base.copy(events = listOf(first.copy(sourceDraftId = null), second.copy(
            participants = second.participants.map { it.copy(id = 1L) },
            items = second.items.map { it.copy(payerParticipantId = 1L) },
            shares = second.shares.map { it.copy(participantId = 1L) }
        ))))
        rejects(base.copy(events = listOf(first.copy(sourceDraftId = null), second.copy(
            items = second.items.map { it.copy(id = 1000L) },
            shares = second.shares.map { it.copy(itemId = 1000L) }
        ))))
        rejects(base.copy(events = listOf(first.copy(sourceDraftId = null), second.copy(
            shares = second.shares.map { it.copy(id = 1L) }
        ))))
        rejects(base.copy(events = listOf(first.copy(sourceDraftId = null), second.copy(
            payments = listOf(BackupEventPaymentDto(
                id = 1001L,
                kind = "ADVANCE",
                fromParticipantId = 3L,
                amountCents = 10_000L,
                occurredAtMillis = 1_700_000_000_000L
            ))
        ))))
    }

    // === 账本自检与统计口径 ===

    private fun tx(
        id: Long,
        amount: Long = 10_000L,
        rootType: RootType = RootType.EXPENSE,
        categoryId: Long = 12L,
        deletedAt: Long? = null,
        transferAccountId: Long? = null,
        paymentAccountId: Long? = null,
        eventId: Long? = null,
        eventItemId: Long? = null,
        eventPaymentId: Long? = null
    ) = TransactionEntity(
        id = id,
        rootType = rootType,
        amountCents = amount,
        categoryId = categoryId,
        occurredAtMillis = 1_700_000_000_000L,
        merchant = "测试",
        deletedAtMillis = deletedAt,
        stableId = "stable-$id",
        transferAccountId = transferAccountId,
        paymentAccountId = paymentAccountId,
        eventId = eventId,
        eventItemId = eventItemId,
        eventPaymentId = eventPaymentId
    )

    private val cats = listOf(
        CategoryEntity(id = 12L, rootType = RootType.EXPENSE, name = "三餐", iconKey = "ic", colorHex = 1L),
        CategoryEntity(id = 13L, rootType = RootType.EXCLUDED, name = "账户互转", iconKey = "ic", colorHex = 1L)
    )

    private fun selfFrontedGraph(
        eventDeletedAt: Long? = null,
        txDeletedAt: Long? = null,
        itemTotal: Long = 20_000L,
        shares: List<Long> = listOf(10_000L, 10_000L),
        payments: List<EventPaymentEntity>? = null,
        childTxs: List<TransactionEntity>? = null
    ): EventWithDetails {
        val event = EventEntity(
            id = 10L,
            title = "三人聚餐",
            occurredAtMillis = 1_700_000_000_000L,
            deletedAtMillis = eventDeletedAt,
            createdAtMillis = 1_700_000_000_000L
        )
        val participants = listOf(
            EventParticipantEntity(id = 1L, eventId = 10L, name = "我", isSelf = true, sortOrder = 0),
            EventParticipantEntity(id = 2L, eventId = 10L, name = "甲", sortOrder = 1)
        )
        val item = EventItemEntity(
            id = 1000L,
            eventId = 10L,
            categoryId = 12L,
            title = "餐饮",
            totalCents = itemTotal,
            payerParticipantId = 1L
        )
        val shareEntities = shares.mapIndexed { idx, amount ->
            EventItemShareEntity(
                id = (idx + 1).toLong(),
                eventId = 10L,
                itemId = 1000L,
                participantId = (idx + 1).toLong(),
                amountCents = amount
            )
        }
        val paymentEntities = payments ?: listOf(
            EventPaymentEntity(
                id = 1001L,
                eventId = 10L,
                kind = EventPaymentKind.ADVANCE,
                fromParticipantId = 1L,
                amountCents = itemTotal,
                paymentAccountId = 9L,
                occurredAtMillis = 1_700_000_000_000L,
                linkedTransactionId = 102L
            )
        )
        val transactions = childTxs ?: listOf(
            tx(101L, amount = 10_000L, categoryId = 12L, deletedAt = txDeletedAt, eventId = 10L, eventItemId = 1000L),
            tx(102L, amount = itemTotal, rootType = RootType.EXCLUDED, categoryId = 13L, deletedAt = txDeletedAt, paymentAccountId = 9L, eventId = 10L, eventPaymentId = 1001L)
        )
        return EventWithDetails(
            event = event,
            participants = participants,
            items = listOf(item),
            shares = shareEntities,
            payments = paymentEntities,
            transactions = transactions,
            ledgers = emptyList()
        )
    }

    @Test
    fun ledgerSelfCheck_cleanEventPassesAndFlagsBrokenAnomalies() {
        val cleanEvent = selfFrontedGraph()
        val allTx = cleanEvent.transactions
        val clean = LedgerSelfCheck.check(
            transactions = allTx,
            categories = cats,
            checkCategories = true,
            events = listOf(cleanEvent)
        )
        assertTrue(clean.anomalies.map { it.code }.toString(), clean.isClean)

        // 转账同账户 + 误挂支出方向
        val transferBroken = LedgerSelfCheck.check(
            transactions = listOf(
                tx(1L, amount = 5_000L, rootType = RootType.EXPENSE, transferAccountId = 3L, paymentAccountId = 3L),
                tx(2L, amount = 5_000L, rootType = RootType.EXCLUDED, categoryId = 13L, transferAccountId = 3L, paymentAccountId = 3L)
            ),
            categories = cats,
            checkCategories = true
        )
        val transferCodes = transferBroken.anomalies.map { it.code }.toSet()
        assertTrue("TRANSFER_SAME_ACCOUNT" in transferCodes)
        assertTrue("TRANSFER_WRONG_ROOT" in transferCodes)

        // 活动：分摊合计不一致 + 子账单金额/分类错误 + 流水关联缺失/方向错误 + 删除状态不一致。
        val brokenEvent = selfFrontedGraph(
            eventDeletedAt = null,
            txDeletedAt = 123L,
            shares = listOf(10_000L, 9_999L),
            childTxs = listOf(
                tx(101L, amount = 9_000L, rootType = RootType.EXCLUDED, categoryId = 13L, deletedAt = 123L, eventId = 10L, eventItemId = 1000L),
                tx(102L, amount = 20_000L, rootType = RootType.EXPENSE, categoryId = 12L, deletedAt = 123L, eventId = 10L, eventPaymentId = 1001L)
            )
        )
        val brokenCodes = LedgerSelfCheck.check(
            transactions = brokenEvent.transactions,
            categories = cats,
            checkCategories = true,
            events = listOf(brokenEvent)
        ).anomalies.map { it.code }.toSet()
        assertTrue("EVENT_ITEM_SHARE_SUM" in brokenCodes)
        assertTrue("EVENT_ITEM_POSTING_ROOT" in brokenCodes)
        assertTrue("EVENT_ITEM_POSTING_AMOUNT" in brokenCodes)
        assertTrue("EVENT_ITEM_POSTING_CATEGORY" in brokenCodes)
        assertTrue("EVENT_PAYMENT_WRONG_ROOT" in brokenCodes)
        assertTrue("EVENT_DELETE_STATE_MISMATCH" in brokenCodes)

        // 账单带活动字段却没有 eventId
        val orphanLink = LedgerSelfCheck.check(
            transactions = listOf(tx(1L, eventItemId = 1000L)),
            categories = cats,
            checkCategories = true
        )
        assertTrue(orphanLink.anomalies.any { it.code == "EVENT_LINK_WITHOUT_EVENT" })

        // 同一活动内多结算不丢流水，自动转为反向往来，自检保持干净。
        val overEvent = selfFrontedGraph(
            payments = listOf(
                EventPaymentEntity(
                    id = 1001L,
                    eventId = 10L,
                    kind = EventPaymentKind.ADVANCE,
                    fromParticipantId = 1L,
                    amountCents = 20_000L,
                    occurredAtMillis = 1_700_000_000_000L,
                    linkedTransactionId = 102L
                ),
                EventPaymentEntity(
                    id = 1002L,
                    eventId = 10L,
                    kind = EventPaymentKind.SETTLEMENT,
                    fromParticipantId = 2L,
                    toParticipantId = 1L,
                    amountCents = 12_000L,
                    occurredAtMillis = 1_700_000_100_000L,
                    linkedTransactionId = 103L
                )
            ),
            childTxs = listOf(
                tx(101L, amount = 10_000L, categoryId = 12L, eventId = 10L, eventItemId = 1000L),
                tx(102L, amount = 20_000L, rootType = RootType.EXCLUDED, categoryId = 13L, eventId = 10L, eventPaymentId = 1001L),
                tx(103L, amount = 12_000L, rootType = RootType.EXCLUDED, categoryId = 13L, eventId = 10L, eventPaymentId = 1002L)
            )
        )
        val overReport = LedgerSelfCheck.check(
            transactions = overEvent.transactions,
            categories = cats,
            checkCategories = true,
            events = listOf(overEvent)
        )
        assertTrue(overReport.anomalies.map { it.code }.toString(), overReport.isClean)
        val overBalance = EventAccounting.computeBalances(overEvent).single()
        assertEquals(EventBalanceDirection.PAYABLE, overBalance.direction)
        assertEquals(2_000L, overBalance.openCents)
    }

    @Test
    fun ledgerMath_eventItemPostingsAndExcludedPaymentsDoNotDistortTotals() {
        val txs = listOf(
            // 活动分项：餐饮 94.51 + 打车 7.16 = 101.67
            tx(1L, amount = 9_451L, categoryId = 12L, eventId = 10L, eventItemId = 1000L),
            tx(2L, amount = 716L, categoryId = 12L, eventId = 10L, eventItemId = 1001L),
            // 微信群收款实付 101.67：不计收支
            tx(3L, amount = 10_167L, rootType = RootType.EXCLUDED, categoryId = 13L, eventId = 10L, eventPaymentId = 1002L),
            // 账户互转 50：不计收支
            tx(4L, amount = 5_000L, rootType = RootType.EXCLUDED, categoryId = 13L, transferAccountId = 4L, paymentAccountId = 3L)
        )
        val summary = LedgerMath.summarize(txs)
        assertEquals(10_167L, summary.netExpenseCents)
        assertEquals(0L, summary.incomeCents)
        assertEquals(15_167L, summary.excludedCents)
        assertEquals(2, summary.grossExpenseCount)
        assertEquals(0, summary.incomeCount)
        assertEquals(-10_167L, summary.balanceCents)

        val catMap = cats.associateBy { it.id }
        val expenseTotals = LedgerMath.categoryTotalsByL1(txs, catMap, RootType.EXPENSE)
        assertEquals(10_167L, expenseTotals.single().netAmountCents)
        assertEquals(2, expenseTotals.single().grossCount)
    }

    // === helpers ===

    private fun graphFromDraft(
        draft: EventDraft,
        payments: List<EventPaymentDraft>
    ): EventWithDetails {
        val selfIndex = draft.participants.indexOfFirst { it.isSelf }
        check(selfIndex >= 0)
        val eventId = 10L
        val participants = draft.participants.mapIndexed { index, p ->
            EventParticipantEntity(
                id = (index + 1).toLong(),
                eventId = eventId,
                name = p.name,
                personId = p.personId,
                isSelf = p.isSelf,
                sortOrder = index
            )
        }
        val items = mutableListOf<EventItemEntity>()
        val shares = mutableListOf<EventItemShareEntity>()
        val txs = mutableListOf<TransactionEntity>()
        var txId = 100L
        draft.items.forEachIndexed { index, item ->
            val itemId = 1000L + index
            items += EventItemEntity(
                id = itemId,
                eventId = eventId,
                categoryId = item.categoryId,
                title = item.title,
                totalCents = item.totalCents,
                payerParticipantId = participants[item.payerIndex].id,
                note = item.note,
                sortOrder = index,
                rootType = item.rootType
            )
            item.shares.forEachIndexed { pIdx, amount ->
                shares += EventItemShareEntity(
                    id = (shares.size + 1).toLong(),
                    eventId = eventId,
                    itemId = itemId,
                    participantId = participants[pIdx].id,
                    amountCents = amount
                )
            }
            val selfShare = item.shares[selfIndex]
            if (selfShare > 0L) {
                txs += TransactionEntity(
                    id = txId++,
                    rootType = item.rootType,
                    amountCents = selfShare,
                    categoryId = item.categoryId,
                    occurredAtMillis = draft.occurredAtMillis,
                    merchant = draft.title,
                    note = item.note.ifBlank { item.title },
                    stableId = "stable-${txId - 1}",
                    eventId = eventId,
                    eventItemId = itemId
                )
            }
        }
        val paymentEntities = payments.mapIndexed { index, payment ->
            val paymentId = 1001L + index
            val entity = EventPaymentEntity(
                id = paymentId,
                eventId = eventId,
                kind = payment.kind,
                fromParticipantId = participants[payment.fromIndex].id,
                toParticipantId = payment.toIndex?.let { participants[it].id },
                amountCents = payment.amountCents,
                paymentAccountId = payment.paymentAccountId,
                platformId = payment.platformId,
                occurredAtMillis = payment.occurredAtMillis ?: draft.occurredAtMillis,
                note = payment.note
            )
            val involvesSelf = when (payment.kind) {
                EventPaymentKind.ADVANCE -> payment.fromIndex == selfIndex
                EventPaymentKind.SETTLEMENT -> payment.fromIndex == selfIndex || payment.toIndex == selfIndex
            }
            if (involvesSelf) {
                val linkedId = txId++
                txs += TransactionEntity(
                    id = linkedId,
                    rootType = RootType.EXCLUDED,
                    amountCents = payment.amountCents,
                    categoryId = 13L,
                    occurredAtMillis = payment.occurredAtMillis ?: draft.occurredAtMillis,
                    merchant = draft.title,
                    paymentAccountId = payment.paymentAccountId,
                    note = payment.note,
                    stableId = "stable-$linkedId",
                    eventId = eventId,
                    eventPaymentId = paymentId
                )
                entity.copy(linkedTransactionId = linkedId)
            } else {
                entity
            }
        }
        return EventWithDetails(
            event = EventEntity(
                id = eventId,
                title = draft.title,
                occurredAtMillis = draft.occurredAtMillis,
                note = draft.note,
                createdAtMillis = draft.occurredAtMillis
            ),
            participants = participants,
            items = items,
            shares = shares,
            payments = paymentEntities,
            transactions = txs,
            ledgers = listOf(LedgerEntity(id = 1L, name = "日常账本", iconKey = "ledger_daily", colorHex = 1L))
        )
    }
}

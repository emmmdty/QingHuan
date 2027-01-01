package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiDraftUndoGuard
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.ui.components.nextMidnight
import com.tuanji.bookkeeping.ui.components.shouldStartFloatingBall
import com.tuanji.bookkeeping.ui.components.selectMessagesForSession
import com.tuanji.bookkeeping.engine.bookkeeping.ConversationState
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueDraft
import com.tuanji.bookkeeping.ui.components.mergeConversationStateAfterTurn
import com.tuanji.bookkeeping.ui.components.validConversationState
import com.tuanji.bookkeeping.ui.screens.buildDayBillGroups
import com.tuanji.bookkeeping.widget.WidgetLabelPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** 纯逻辑回归：不依赖 Android 运行时、Room 或 Compose。 */
class UiLogicRegressionTest {

    private fun msg(id: Long, sessionId: Long) = AiChatMessageEntity(
        id = id,
        sessionId = sessionId,
        role = ChatRole.USER,
        content = "msg-$id"
    )

    @Test
    fun selectMessagesForSession_filtersExactlyOneSessionAndPreservesOrder() {
        val all = listOf(msg(1, 10), msg(2, 20), msg(3, 10), msg(4, 30))
        assertEquals(listOf(1L, 3L), selectMessagesForSession(all, 10L).map { it.id })
        assertEquals(listOf(2L), selectMessagesForSession(all, 20L).map { it.id })
        assertTrue(selectMessagesForSession(all, 99L).isEmpty())
    }

    @Test
    fun selectMessagesForSession_noActiveSessionReturnsEmpty() {
        val all = listOf(msg(1, 10), msg(2, 20))
        assertTrue(selectMessagesForSession(all, null).isEmpty())
        assertTrue(selectMessagesForSession(emptyList(), 10L).isEmpty())
    }

    @Test
    fun validConversationState_clearsDanglingDraftOnSessionSwitchOrLedgerEpochChange() {
        val draft = DialogueDraft(
            draftId = "d-1",
            rootType = "EXPENSE",
            amountCents = 18_600L,
            categoryName = "三餐正餐",
            personName = "小王",
            occurredDate = "2026-12-18"
        )
        val state = ConversationState(
            sessionId = 10L,
            ledgerEpoch = 3L,
            activeDraft = draft,
            lastQuery = null
        )
        assertEquals(state, validConversationState(state, 10L, 3L))
        val otherSession = validConversationState(state, 20L, 3L)
        assertEquals(20L, otherSession.sessionId)
        assertEquals(null, otherSession.activeDraft)
        val otherEpoch = validConversationState(state, 10L, 4L)
        assertEquals(4L, otherEpoch.ledgerEpoch)
        assertEquals(null, otherEpoch.activeDraft)
        val fromNull = validConversationState(null, 10L, 3L)
        assertEquals(10L, fromNull.sessionId)
        assertEquals(null, fromNull.activeDraft)
    }

    @Test
    fun mergeConversationStateAfterTurn_keepsSavedFlagWhenConfirmedDuringThinking() {
        val draft = DialogueDraft(
            draftId = "d-1",
            rootType = "EXPENSE",
            amountCents = 18_600L,
            categoryName = "三餐正餐",
            personName = "小王",
            occurredDate = "2026-12-18"
        )
        val current = ConversationState(
            sessionId = 10L,
            ledgerEpoch = 3L,
            activeDraft = draft,
            activeDraftSaved = true,
            awaitingAccountCandidates = listOf("支付宝余额")
        )
        val incomingStale = ConversationState(
            sessionId = 10L,
            ledgerEpoch = 3L,
            activeDraft = draft.copy(platformName = "微信/支付宝直转"),
            activeDraftSaved = false
        )
        val merged = mergeConversationStateAfterTurn(current, incomingStale, 10L, 3L)
        assertEquals(true, merged.activeDraftSaved)
        assertEquals(draft, merged.activeDraft)
        assertTrue(merged.awaitingAccountCandidates.isEmpty())

        // 新的草稿（不同 draftId）不被旧 saved 状态污染
        val otherDraft = draft.copy(draftId = "d-2")
        val incomingNew = ConversationState(sessionId = 10L, ledgerEpoch = 3L, activeDraft = otherDraft, activeDraftSaved = false)
        assertFalse(mergeConversationStateAfterTurn(current, incomingNew, 10L, 3L).activeDraftSaved)
        // 不同会话/纪元不合并
        assertFalse(mergeConversationStateAfterTurn(current, incomingStale, 20L, 3L).activeDraftSaved)
        assertFalse(mergeConversationStateAfterTurn(current, incomingStale, 10L, 4L).activeDraftSaved)
    }

    @Test
    fun nextMidnight_returnsTimeUntilNextLocalMidnight() {
        val zone = ZoneId.of("Asia/Shanghai")
        val afternoon = ZonedDateTime.of(2026, 12, 19, 13, 45, 30, 0, zone)
        assertEquals(Duration.ofHours(10) + Duration.ofMinutes(14) + Duration.ofSeconds(30), nextMidnight(afternoon))

        val exactlyMidnight = ZonedDateTime.of(2026, 12, 19, 0, 0, 0, 0, zone)
        assertEquals(Duration.ofDays(1), nextMidnight(exactlyMidnight))

        val nearMidnight = ZonedDateTime.of(2026, 12, 31, 23, 59, 0, 0, zone)
        assertEquals(Duration.ofMinutes(1), nextMidnight(nearMidnight))
    }

    @Test
    fun nextMidnight_handlesDstSpringForward() {
        // 美国 2026-03-08 凌晨 02:00 跳过一小时：当天 00:30 EST 到次日 00:00 EDT 只有 22h30m。
        val newYork = ZoneId.of("America/New_York")
        val beforeJump = ZonedDateTime.of(2026, 3, 8, 0, 30, 0, 0, newYork)
        assertEquals(Duration.ofHours(22) + Duration.ofMinutes(30), nextMidnight(beforeJump))
    }

    @Test
    fun aiDraftUndoGuard_onlyAllowsUnchangedMatchingTransaction() {
        val tx = TransactionEntity(
            id = 7L,
            rootType = RootType.EXPENSE,
            amountCents = 1_800L,
            categoryId = 11L,
            occurredAtMillis = 1_700_000_000_000L,
            merchant = "老王家",
            note = "午饭",
            createdByAi = true,
            createdAtMillis = 1_700_000_000_100L,
            stableId = "stable-7",
            sourceDraftId = "d-1"
        )
        val signature = AiDraftUndoGuard.signature(tx)
        val draft = AiTransactionDraft(
            draftId = "d-1",
            amountYuan = 18.0,
            merchant = "老王家",
            saved = true,
            savedTransactionId = 7L,
            savedTxSignature = signature,
            savedLedgerEpoch = 3L,
            savedStableUid = "stable-7"
        )
        assertEquals(AiDraftUndoGuard.UndoCheck.Allowed, AiDraftUndoGuard.check(draft, tx, 3L))
        // 恢复备份后账本纪元变化：即使 ID 与内容完全相同，旧对话撤销也失效。
        assertTrue(AiDraftUndoGuard.check(draft, tx, 4L) is AiDraftUndoGuard.UndoCheck.Rejected)
        // 恢复备份后同 ID 被另一笔交易占用：ID 相同但签名不同，必须拒绝。
        val replaced = tx.copy(merchant = "别人的店")
        assertTrue(AiDraftUndoGuard.check(draft, replaced, 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        // 用户已手动修改金额或备注：拒绝自动删除。
        assertTrue(AiDraftUndoGuard.check(draft, tx.copy(amountCents = 1_900L), 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(AiDraftUndoGuard.check(draft, tx.copy(note = "改过"), 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        // 分类、账本关联、心情或摊销关联被改过：同样拒绝自动删除。
        assertTrue(AiDraftUndoGuard.check(draft, tx.copy(categoryId = 99L), 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(AiDraftUndoGuard.check(draft, tx.copy(mood = "开心"), 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(AiDraftUndoGuard.check(draft, tx.copy(amortizationItemId = 5L), 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        val ledgerSig = AiDraftUndoGuard.signature(tx, listOf(1L, 2L))
        val ledgerDraft = draft.copy(savedTxSignature = ledgerSig)
        assertEquals(AiDraftUndoGuard.UndoCheck.Allowed, AiDraftUndoGuard.check(ledgerDraft, tx, 3L, listOf(1L, 2L)))
        assertTrue(AiDraftUndoGuard.check(ledgerDraft, tx, 3L, listOf(1L)) is AiDraftUndoGuard.UndoCheck.Rejected)
        // 已在回收站或已不存在：拒绝。
        assertTrue(AiDraftUndoGuard.check(draft, tx.copy(deletedAtMillis = 123L), 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        assertTrue(AiDraftUndoGuard.check(draft, null, 3L) is AiDraftUndoGuard.UndoCheck.Rejected)
        // 稳定 ID 不一致（同 ID 但被另一笔交易占用）必须拒绝。
        assertTrue(
            AiDraftUndoGuard.check(draft, tx.copy(stableId = "stable-other", sourceDraftId = "other"), 3L)
                is AiDraftUndoGuard.UndoCheck.Rejected
        )
        // 旧版本消息没有签名/纪元/稳定标识：保持只读安全，不按自增 ID 直接删除。
        assertTrue(
            AiDraftUndoGuard.check(draft.copy(savedTxSignature = null), tx, 3L) is AiDraftUndoGuard.UndoCheck.Rejected
        )
        assertTrue(
            AiDraftUndoGuard.check(draft.copy(savedLedgerEpoch = null), tx, 3L) is AiDraftUndoGuard.UndoCheck.Rejected
        )
        assertTrue(
            AiDraftUndoGuard.check(draft.copy(savedStableUid = null), tx, 3L) is AiDraftUndoGuard.UndoCheck.Rejected
        )
    }

    @Test
    fun widgetLabelPolicy_hidesAmountsWhenAppLockEnabled() {
        val locked = WidgetLabelPolicy.resolve(lockEnabled = true, thisMonthCount = 12, netExpenseCents = 123_456L)
        assertEquals(WidgetLabelPolicy.locked, locked)
        assertFalse(locked.title.contains("12"))
        assertFalse(locked.subtitle.contains("1,234") || locked.subtitle.contains("¥"))
        assertFalse(locked.subtitle.any { it.isDigit() })

        val unlocked = WidgetLabelPolicy.resolve(lockEnabled = false, thisMonthCount = 2, netExpenseCents = 7_000L)
        assertEquals("本月已记 2 笔", unlocked.title)
        assertTrue(unlocked.subtitle.contains("70"))
        assertEquals(WidgetLabelPolicy.fallback, WidgetLabelPolicy.resolve(false, 0, 0L))
    }

    @Test
    fun shouldStartFloatingBall_requiresPrefAndOverlayAndNotificationPermission() {
        assertTrue(shouldStartFloatingBall(enabled = true, canDrawOverlays = true, hasNotificationPermission = true))
        assertFalse(shouldStartFloatingBall(enabled = false, canDrawOverlays = true, hasNotificationPermission = true))
        assertFalse(shouldStartFloatingBall(enabled = true, canDrawOverlays = false, hasNotificationPermission = true))
        // Android 13+ 缺通知权限时跳过，不抛异常。
        assertFalse(shouldStartFloatingBall(enabled = true, canDrawOverlays = true, hasNotificationPermission = false))
    }

    @Test
    fun buildDayBillGroups_groupsByLocalDateAcrossYearsAndComputesDailyTotals() {
        val zone = ZoneId.of("Asia/Shanghai")
        fun tx(id: Long, date: LocalDate, hour: Int, amount: Long, root: RootType = RootType.EXPENSE) =
            com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails(
                transaction = TransactionEntity(
                    id = id,
                    rootType = root,
                    amountCents = amount,
                    categoryId = 1L,
                    occurredAtMillis = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
                    merchant = "商户$id"
                ),
                ledgers = emptyList(),
                attachments = emptyList()
            )
        // 跨年同月同日（2026-12-25 与 2025-12-25）必须分成两组，且同一天多笔汇总正确
        val items = listOf(
            tx(1L, LocalDate.of(2026, 12, 25), 18, 2500L, RootType.EXPENSE),
            tx(2L, LocalDate.of(2026, 12, 25), 12, 1500L, RootType.EXPENSE),
            tx(3L, LocalDate.of(2026, 12, 25), 9, 8000L, RootType.INCOME),
            tx(4L, LocalDate.of(2025, 12, 25), 14, 3000L, RootType.EXPENSE)
        )
        val groups = buildDayBillGroups(items, zone)
        assertEquals(2, groups.size)
        assertEquals(LocalDate.of(2026, 12, 25), groups[0].dayDate)
        assertEquals(3, groups[0].items.size)
        assertEquals(4000L, groups[0].netExpenseCents)
        assertEquals(8000L, groups[0].incomeCents)
        assertEquals(LocalDate.of(2025, 12, 25), groups[1].dayDate)
        assertEquals(1, groups[1].items.size)
        assertEquals(3000L, groups[1].netExpenseCents)
    }
}

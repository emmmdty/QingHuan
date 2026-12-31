package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.ai.AiAppTool
import com.tuanji.bookkeeping.ai.AiDraftPayloadCodec
import com.tuanji.bookkeeping.ai.PreTurnDecision
import com.tuanji.bookkeeping.ai.TurnPlanner
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class AiAppToolTest {
    private fun command(prompt: String, action: String, value: String) =
        AiAppTool.decode(buildJsonObject {
            put("action", action)
            put("value", value)
        }, prompt, YearMonth.of(2026, 12), null)?.let { AiDraftPayloadCodec.decodeTextMeta(it.payloadJson)?.appAction }

    @Test fun clearBoundarySurvivesReloadAndDoesNotForwardOldMessages() {
        val turns = listOf("旧任务", "分隔", "新任务").mapIndexed { index, content ->
            com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity(
                content = content,
                role = if (index == 1) com.tuanji.bookkeeping.data.model.ChatRole.ASSISTANT
                    else com.tuanji.bookkeeping.data.model.ChatRole.USER,
                payloadJson = if (index == 1) AiDraftPayloadCodec.encodeTextMeta(
                    com.tuanji.bookkeeping.ai.AiTextMessagePayload(contextReset = true)) else null
            )
        }
        val history = com.tuanji.bookkeeping.ai.AiChatHistoryFilter.buildOnlineHistory(turns)
        assertEquals(listOf("新任务"), history.map { it.text })
    }

    @Test fun explicitBudgetUsesYuanAndMatchesInput() {
        val result = command("把本月总预算设为 3000 元", "SET_BUDGET", "3000")
        assertEquals("300000", result?.value)
        assertEquals("2026-12", result?.month)
        listOf("怎么设置本月预算 3000", "本月预算改为 30", "不要设置本月预算 3000", "本月预算设 3000，再改主题",
            "下个月总预算设为3000", "将本月预算设为 3000 万", "如果本月预算设为3000", "请勿把本月总预算设为3000元", "把本月总预算调低3000元", "本月预算设置为3000元了没").forEach {
            assertNull(it, command(it, "SET_BUDGET", "3000"))
        }
    }

    @Test fun localOnlyMessagesAreExcludedFromOnlineContextAndMergeResumption() {
        val pair = listOf(
            com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity(
                role = com.tuanji.bookkeeping.data.model.ChatRole.USER, content = "将两个分期账户合并保留到主卡",
                payloadJson = AiDraftPayloadCodec.encodeTextMeta(com.tuanji.bookkeeping.ai.AiTextMessagePayload(localOnly = true))),
            com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity(
                role = com.tuanji.bookkeeping.data.model.ChatRole.ASSISTANT, content = "合并未执行，请确认")
        )
        assertTrue(com.tuanji.bookkeeping.ai.AiChatHistoryFilter.buildOnlineHistory(pair).isEmpty())
        assertNull(com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge.resumeMerge("确认", pair))
    }

    @Test fun modelCannotReplaceWriteReceipt() {
        listOf("已经帮你记下了", "删除成功", "已将账户合并").forEach {
            assertTrue(com.tuanji.bookkeeping.ai.AiLedgerHarnessBridge.claimsWrite(it))
        }
    }

    @Test fun cannotInventRouteOrEscalatePermission() {
        assertNull(AiAppTool.page("主题乐园门票280元"))
        assertNull(command("打开设置", "OPEN", "https://example.com"))
        assertNull(command("打开无障碍", "ENABLE_ACCESSIBILITY", "true"))
        assertNull(command("显示资产金额", "HIDE_ASSETS", "false"))
        assertEquals("ACCESSIBILITY", command("打开无障碍", "OPEN", "ACCESSIBILITY")?.value)
        assertEquals(PreTurnDecision.Harness, TurnPlanner.planPreTurn("打开无障碍设置", false, false))
    }

    @Test fun neverAppliesAnotherThemeOrSpeculativeSuggestion() {
        assertEquals("XUANTIAN_STAR", command("主题切换到玄天星象", "SET_THEME", "玄天星象")?.value)
        assertNull(command("主题切换到玄天星象", "SET_THEME", "青碧琉璃"))
        assertNull(command("玄天星象主题怎么切换", "SET_THEME", "玄天星象"))
    }

    @Test fun pendingDraftCancellationStaysLocalAndAvoidsFilterCommands() {
        assertTrue(TurnPlanner.isCancelPendingDraftsIntent("取消这两笔草稿"))
        assertTrue(TurnPlanner.isCancelPendingDraftsIntent("放弃这些账"))
        assertFalse(TurnPlanner.isCancelPendingDraftsIntent("取消筛选"))
        assertFalse(TurnPlanner.isCancelPendingDraftsIntent("取消这笔已入账账单"))
    }
}

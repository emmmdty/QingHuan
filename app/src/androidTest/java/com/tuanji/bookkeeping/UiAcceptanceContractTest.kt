package com.tuanji.bookkeeping

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionWithDetails
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.LocalToday
import com.tuanji.bookkeeping.ui.components.SettingsDivider
import com.tuanji.bookkeeping.ui.components.SettingsGroup
import com.tuanji.bookkeeping.ui.components.SettingsGroupTitle
import com.tuanji.bookkeeping.ui.components.SettingsRow
import com.tuanji.bookkeeping.ui.components.SettingsScaffold
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.screens.AmountSummary
import com.tuanji.bookkeeping.ui.screens.BillCalendarPage
import com.tuanji.bookkeeping.ui.screens.SummaryMetric
import com.tuanji.bookkeeping.ui.screens.financialAmount
import com.tuanji.bookkeeping.ui.theme.TuanJiConfirmDialog
import com.tuanji.bookkeeping.ui.theme.TuanJiTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * 核心公共 UI 组件基础交互契约测试。
 */
class UiAcceptanceContractTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun financialAmount_preservesSymbolFractionAndTabularSpans() {
        val annotated = financialAmount("¥12,345.67")
        assertEquals("¥12,345.67", annotated.text)
        val symbolSpan = annotated.spanStyles.firstOrNull { it.start == 0 && it.end == 1 }
        val fractionSpan = annotated.spanStyles.firstOrNull { it.start == 7 && it.end == 10 }
        val tnumSpan = annotated.spanStyles.firstOrNull { it.item.fontFeatureSettings == "tnum" }
        assertEquals(0.72.em, symbolSpan?.item?.fontSize)
        assertEquals(0.76.em, fractionSpan?.item?.fontSize)
        assertEquals(0, tnumSpan?.start)
        assertEquals(annotated.text.length, tnumSpan?.end)

        val metrics = listOf(
            SummaryMetric("本月支出", "¥123,456.78"),
            SummaryMetric("本月收入", "¥89,012.34"),
            SummaryMetric("净结余", "-¥34,444.44")
        )
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .width(360.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    AmountSummary(metrics = metrics)
                }
            }
        }
        for (metric in metrics) {
            compose.onNodeWithText(metric.label).assertIsDisplayed()
            compose.onNodeWithText(metric.value).assertIsDisplayed()
        }
    }

    @Test
    fun tuanJiConfirmDialog_locksBackPressAndOutsideTapWhenDestructive() {
        val message = "删除后无法恢复，关联的照片也会一起删除。请先核对账单。".repeat(32)
        var dismissed = 0

        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                TuanJiConfirmDialog(
                    title = "彻底删除记录？",
                    message = message,
                    confirmText = "确认删除",
                    isDestructive = true,
                    onConfirm = {},
                    onDismiss = { dismissed++ }
                )
            }
        }

        val body = compose.onNodeWithText(message)
        val scroll = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("长正文应支持滚动", scroll.maxValue() > 0f)
        val start = scroll.value()
        body.performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue("正文必须发生滚动", scroll.value() > start)

        val inst = InstrumentationRegistry.getInstrumentation()
        val time = SystemClock.uptimeMillis()
        val metrics = inst.targetContext.resources.displayMetrics
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(
                time,
                time + 40L * action,
                action,
                metrics.widthPixels / 2f,
                metrics.heightPixels * 0.11f,
                0
            )
            try {
                inst.sendPointerSync(event)
            } finally {
                event.recycle()
            }
        }
        compose.waitForIdle()
        assertEquals("点击遮罩不能关闭危险弹窗", 0, dismissed)

        Espresso.pressBackUnconditionally()
        compose.waitForIdle()
        compose.onNodeWithText("确认删除").assertIsDisplayed()
        assertEquals("返回键不能关闭危险弹窗", 0, dismissed)
    }

    @Test
    fun tuanJiConfirmDialog_twoStepConfirmDoesNotInvokeDismiss() {
        val reviewed = mutableStateOf(false)
        var confirmed = 0
        var dismissed = 0

        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                TuanJiConfirmDialog(
                    title = if (reviewed.value) "再次确认 · 合并支付账户" else "合并支付账户",
                    message = "将把来源账户的流水改指向保留账户，并归档来源账户。",
                    confirmText = if (reviewed.value) "确认执行" else "核对下一步",
                    isDestructive = true,
                    dismissOnConfirm = false,
                    onConfirm = {
                        if (!reviewed.value) reviewed.value = true else confirmed++
                    },
                    onDismiss = { dismissed++ }
                )
            }
        }

        compose.onNodeWithText("合并支付账户").assertIsDisplayed()
        compose.onNodeWithText("核对下一步").performClick()
        compose.waitForIdle()
        assertEquals("第一步核对不得触发取消回调", 0, dismissed)
        assertEquals("第一步核对不得提前执行", 0, confirmed)
        compose.onNodeWithText("再次确认 · 合并支付账户").assertIsDisplayed()

        compose.onNodeWithText("确认执行").performClick()
        compose.waitForIdle()
        assertEquals("第二步确认应触发执行", 1, confirmed)
        assertEquals("确认执行不得误触发取消回调", 0, dismissed)

        compose.onNodeWithText("取消").performClick()
        compose.waitForIdle()
        assertEquals("点击取消应触发取消回调", 1, dismissed)
    }

    @Test
    fun settingsScaffoldAndSwitchRow_toggleAndNavigate() {
        val checked = mutableStateOf(false)
        var rowClicks = 0
        var backClicks = 0

        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Box(Modifier.width(360.dp).height(640.dp)) {
                    SettingsScaffold(
                        title = "隐私安全",
                        subtitle = "本地加密与外发边界",
                        onBack = { backClicks++ }
                    ) {
                        SettingsGroupTitle("访问保护")
                        SettingsGroup {
                            SettingsSwitchRow(
                                title = "防截屏保护",
                                subtitle = "阻止在系统多任务与截屏中暴露账单",
                                checked = checked.value,
                                onCheckedChange = { checked.value = it }
                            )
                            SettingsDivider()
                            SettingsRow(
                                title = "本地安全快照",
                                value = "已就绪",
                                onClick = { rowClicks++ }
                            )
                        }
                    }
                }
            }
        }

        val switchRowNode = compose.onNode(hasText("防截屏保护") and isToggleable())
        assertEquals(Role.Switch, switchRowNode.fetchSemanticsNode().config[SemanticsProperties.Role])
        switchRowNode.performClick()
        compose.runOnIdle { assertTrue(checked.value) }

        compose.onNodeWithText("本地安全快照").performClick()
        compose.runOnIdle { assertEquals(1, rowClicks) }

        compose.onNodeWithContentDescription("返回").performClick()
        compose.runOnIdle { assertEquals(1, backClicks) }
    }

    @Test
    fun calendar_selectsLeapDayAndReturnsToToday() {
        val today = mutableStateOf(LocalDate.of(2024, 3, 1))
        val time = LocalDate.of(2024, 2, 8).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val sample = TransactionEntity(
            id = 21,
            amountCents = 1850,
            occurredAtMillis = time,
            categoryId = 1,
            rootType = RootType.EXPENSE
        )
        val entries = listOf(sample, sample.copy(id = 22, rootType = RootType.INCOME, amountCents = 6100))
            .map { TransactionWithDetails(it, emptyList(), emptyList()) }

        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Surface(Modifier.width(360.dp).height(800.dp)) {
                        BillCalendarPage(
                            TuanJiUiState(),
                            2024,
                            1,
                            null,
                            { _, _ -> flowOf(entries) },
                            {},
                            { _, _ -> },
                            {}
                        )
                    }
                }
            }
        }

        val label = "2024年2月8日，2笔，净支出${FormatUtils.formatYuan(1850)}，收入${FormatUtils.formatYuan(6100)}"
        compose.waitUntil(5000) { compose.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(label).performScrollTo().performClick().assertIsSelected()

        compose.onNodeWithText("29").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("回今天").performScrollTo().performClick()
        compose.onNodeWithText("今").assertIsSelected()
    }
}

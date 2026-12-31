package com.tuanji.bookkeeping

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText as textMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compose UI 仪器化冒烟：验证加密库异步初始化结束后，主导航与新手引导均正常渲染。
 * 兼容全新安装（自动弹出新手引导）与已有数据安装（直接进入主导航）。
 */
@RunWith(AndroidJUnit4::class)
class AppStartupUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun app_reachesMainNavigationAfterSecureOpen() {
        composeRule.waitUntil(timeoutMillis = 20_000) {
            hasText("选好了，进入账本") ||
                (hasText("清欢智记") && hasText("账单") && hasText("统计") &&
                    hasDesc("智记") && hasText("资产") && hasText("我的"))
        }
        if (hasText("选好了，进入账本")) {
            composeRule.onAllNodesWithText("跳过")[0].performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                hasText("清欢智记") && hasText("账单") && hasText("统计") &&
                    hasDesc("智记") && hasText("资产") && hasText("我的")
            }
        }
        assertTrue("首屏智记未渲染", hasText("清欢智记"))
        assertTrue("账单页签未渲染", hasText("账单"))
        assertTrue("统计页签未渲染", hasText("统计"))
        assertTrue("智记中轴页签未渲染", hasDesc("智记"))
        assertTrue("资产页签未渲染", hasText("资产"))
        assertTrue("我的页签未渲染", hasText("我的"))
    }

    @Test
    fun replayBackStepsThroughGuideBeforeReturningToMine() {
        fun press(text: String) {
            composeRule.waitUntil(timeoutMillis = 20_000) { hasText(text) }
            composeRule.onAllNodesWithText(text)[0].performClick()
        }
        fun back() {
            composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
        }
        composeRule.waitUntil(timeoutMillis = 20_000) { hasText("跳过") || hasText("我的") }
        if (hasText("跳过")) press("跳过")
        press("我的")
        composeRule.waitUntil(timeoutMillis = 20_000) { hasText("自动记账") }
        val verticalList = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeRule.onNode(verticalList and hasAnyDescendant(textMatcher("自动记账")))
            .performScrollToNode(textMatcher("使用指南"))
        press("使用指南")
        press("重播引导")
        press("选好了，进入账本")
        assertTrue(hasText("指引 1 / 3 · 智记对话栏"))
        // 真实 MainActivity 重播切回智记主界面，通过 onGloballyPositioned 采集真实输入栏锚点并镂空
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("onboarding-spotlight-anchored"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("onboarding-spotlight-anchored").assertExists()
        if (InstrumentationRegistry.getArguments().getString("qhEvidence") == "true") {
            composeRule.waitForIdle()
            val bmp = composeRule.onRoot().captureToImage().asAndroidBitmap()
            try {
                File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "qh-t5a-onboarding-live-main.png")
                    .outputStream().use { check(bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bmp.recycle()
            }
        }
        press("下一步")
        composeRule.waitForIdle()
        assertTrue(hasText("指引 2 / 3 · 中轴主题图案"))
        composeRule.onNodeWithTag("onboarding-spotlight-anchored").assertExists()
        back()
        assertTrue(hasText("指引 1 / 3 · 智记对话栏"))
        back()
        assertTrue(hasText("选好了，进入账本"))
        back()
        composeRule.waitUntil(timeoutMillis = 5_000) { !hasText("跳过") && hasText("使用指南") }
        assertTrue(!hasText("跳过") && hasText("使用指南"))
    }

    @Test
    fun allSettingsDestinationsOpenAndReturnWithoutChangingPreferences() {
        composeRule.waitUntil(20_000) { hasText("跳过") || hasText("我的") }
        if (hasText("跳过")) composeRule.onAllNodesWithText("跳过")[0].performClick()
        composeRule.waitUntil(10_000) { hasText("我的") }
        composeRule.onAllNodesWithText("我的")[0].performClick()
        composeRule.waitUntil(10_000) { hasText("自动记账") }
        for (label in listOf("自动记账", "AI 与语音", "记账习惯", "账本管理", "分类与资料", "外观主题",
            "悬浮球与桌面组件", "数据管理", "回收站", "隐私安全", "使用指南", "关于清欢账本")) {
            composeRule.onNodeWithTag("settings-list").performScrollToNode(textMatcher(label))
            composeRule.onAllNodesWithText(label)[0].assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
            composeRule.waitUntil(6000) { hasDesc("返回") }
            composeRule.onAllNodesWithContentDescription("返回")[0].assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp).performClick()
            composeRule.waitUntil(6000) { !hasDesc("返回") && hasText("我的") }
        }
    }

    private fun hasText(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun hasDesc(desc: String): Boolean =
        composeRule.onAllNodesWithContentDescription(desc).fetchSemanticsNodes().isNotEmpty()
}

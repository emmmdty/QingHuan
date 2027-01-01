package com.tuanji.bookkeeping

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.ai.AiAnalysisPayload
import com.tuanji.bookkeeping.ai.AiBookkeepingAgent
import com.tuanji.bookkeeping.ai.AiCategorySlice
import com.tuanji.bookkeeping.ai.AiMetricHighlight
import com.tuanji.bookkeeping.ai.AiSessionUsageSummary
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.ai.BillLookup
import com.tuanji.bookkeeping.ai.LargeExpense
import com.tuanji.bookkeeping.ai.LocalInsights
import com.tuanji.bookkeeping.data.repository.MemoryCommandExecutor
import com.tuanji.bookkeeping.ai.MonthForecast
import com.tuanji.bookkeeping.ai.SpendChange
import com.tuanji.bookkeeping.ai.SpendingPattern
import com.tuanji.bookkeeping.ai.WeekdaySpend
import com.tuanji.bookkeeping.ai.answer
import com.tuanji.bookkeeping.core.model.DraftTime
import com.tuanji.bookkeeping.core.model.TimePrecision
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.domain.AiSnapshotDraft
import com.tuanji.bookkeeping.domain.SnapshotAction
import com.tuanji.bookkeeping.domain.AiDraftPayload
import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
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
import com.tuanji.bookkeeping.data.local.entity.SnapshotPeriodWithEntries
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionLedgerCrossRef
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.AiProtocol
import com.tuanji.bookkeeping.data.model.AiProviderCategory
import com.tuanji.bookkeeping.data.model.AmortizationItemType
import com.tuanji.bookkeeping.data.model.AmortizationStatus
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.ChatPayloadType
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.data.model.OffsetKind
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.domain.BillDocument
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.engine.bookkeeping.QueryMetric
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.engine.memory.EvidenceRecord
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.components.AppLockContent
import com.tuanji.bookkeeping.ui.components.CenterAxisDestination
import com.tuanji.bookkeeping.ui.components.ChatAxisButton
import com.tuanji.bookkeeping.ui.components.ChatDictation
import com.tuanji.bookkeeping.ui.components.LocalToday
import com.tuanji.bookkeeping.ui.components.SettingsSwitchRow
import com.tuanji.bookkeeping.ui.components.rememberChatDictation
import com.tuanji.bookkeeping.ui.screens.AiAnalysisReportCard
import com.tuanji.bookkeeping.ui.screens.AiChatScreen
import com.tuanji.bookkeeping.ui.screens.AiMergedDraftCard
import com.tuanji.bookkeeping.ui.screens.AiProviderUsageDetails
import com.tuanji.bookkeeping.ui.screens.AiUsageFooterRow
import com.tuanji.bookkeeping.ui.screens.AmortizationEditorDialog
import com.tuanji.bookkeeping.ui.screens.AssetTrendAndReconDialog
import com.tuanji.bookkeeping.ui.screens.BillAttachment
import com.tuanji.bookkeeping.ui.screens.BillCalendarPage
import com.tuanji.bookkeeping.ui.screens.BillLookupCard
import com.tuanji.bookkeeping.ui.screens.CaptureAppWhitelistPage
import com.tuanji.bookkeeping.ui.screens.CategorySlice
import com.tuanji.bookkeeping.ui.screens.ChatMessageBubble
import com.tuanji.bookkeeping.ui.screens.DocumentPreview
import com.tuanji.bookkeeping.ui.screens.HabitMemoryDialog
import com.tuanji.bookkeeping.ui.screens.OnboardingAnchors
import com.tuanji.bookkeeping.ui.screens.OnboardingGuideOverlay
import com.tuanji.bookkeeping.ui.screens.QuickEditDraftDialog
import com.tuanji.bookkeeping.ui.screens.RestoreBackupConfirmDialog
import com.tuanji.bookkeeping.ui.screens.StatsTabScreen
import com.tuanji.bookkeeping.ui.screens.ThemeCategoryPrimaryChart
import com.tuanji.bookkeeping.ui.screens.TransactionEditorDialog
import com.tuanji.bookkeeping.ui.screens.countsTowardCurrentCost
import com.tuanji.bookkeeping.ui.theme.LocalReduceMotion
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.TuanJiProgressBar
import com.tuanji.bookkeeping.ui.theme.TuanJiSnackbarHost
import com.tuanji.bookkeeping.ui.theme.TuanJiTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * 界面交互、手势、状态恢复与数据库联动核心回归测试。
 */
class V7LayoutTest {
    @get:Rule val compose = createComposeRule()
    private val today = mutableStateOf(LocalDate.now())

    @Test
    fun chatAxisSeparatesTapHoldAndRelease() {
        val events = mutableListOf<String>()
        compose.setContent {
            TuanJiTheme(themeId = AppThemeId.YUNXIU_JADE) {
                ChatAxisButton(
                    isSelected = true,
                    navBarStyle = LocalTuanJiDesign.current.navBarStyle,
                    modifier = Modifier.width(68.dp),
                    onClick = { events.add("tap") },
                    onHold = { down -> events.add(if (down) "start" else "stop") }
                )
            }
        }
        val axis = compose.onNodeWithContentDescription("智记")
        axis.performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(listOf("tap"), events)
        axis.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitForIdle()
        assertEquals(listOf("tap", "start"), events)
        axis.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(listOf("tap", "start", "stop"), events)
    }

    @Test
    fun axisStopsOnceAcrossPageChangesCancellationAndDisposal() {
        val events = mutableListOf<String>()
        val selected = mutableStateOf(false)
        val visible = mutableStateOf(true)
        compose.setContent {
            TuanJiTheme(themeId = AppThemeId.YUNXIU_JADE) {
                if (visible.value) ChatAxisButton(
                    isSelected = selected.value,
                    navBarStyle = LocalTuanJiDesign.current.navBarStyle,
                    modifier = Modifier.width(68.dp),
                    onClick = { events.add("tap") },
                    onHold = {
                        events.add(if (it) "start" else "stop")
                        if (it) selected.value = !selected.value
                    },
                    onCancel = { events.add("discard") }
                )
            }
        }
        val axis = compose.onNodeWithContentDescription("智记")
        fun hold() {
            axis.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(1_000L)
            compose.waitForIdle()
            assertEquals("start", events.last())
        }
        repeat(20) {
            hold()
            axis.performTouchInput { up() }
            compose.waitForIdle()
            assertEquals(listOf("start", "stop"), events.toList())
            events.clear()
        }
        hold()
        axis.performTouchInput { cancel() }
        compose.waitForIdle()
        assertEquals(listOf("start", "stop"), events.toList())
        events.clear()
        hold()
        axis.performTouchInput { moveTo(center.copy(y = center.y - 80.dp.toPx())); up() }
        compose.waitForIdle()
        assertEquals(listOf("start", "discard"), events.toList())
        events.clear()
        hold()
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        assertEquals(listOf("start", "stop"), events.toList())
    }

    @Test
    fun recallFiltersAndHabitBasisStayActionable() {
        val lookup = BillLookup(0L, 1000L, false, accountId = 1, platformId = 2, minOriginal = 10001)
        val tx = TransactionEntity(
            1, RootType.EXPENSE, 9_999_999_998, 1, 500, "合成咖啡馆",
            platformId = 2, paymentAccountId = 1, stableId = "sample"
        )
        val rows = listOf(tx, tx.copy(id = 2, merchant = "其他账户", paymentAccountId = 2))
        val labels = listOf("账户 招商银行储蓄卡", "平台 美团", "原单 超过100元、99999999.99元以内")
        val report = lookup.answer(QueryMetric.LATEST, "全部历史记录", lookup.matching(rows), emptyList())
            .copy(filterLabels = labels)
        val emptyReport = lookup.report("上月", emptyList(), null).copy(filterLabels = listOf("账户 招商银行储蓄卡"))
        val showEmpty = mutableStateOf(false)
        val detail = "分类 → 奶茶咖啡（近 90 天有效选择 4 次、覆盖 3 个日期）"
        val draft = AiTransactionDraft("coffee", amountYuan = 18.5, merchant = "合成门店", memoryBasis = listOf(detail))
        var clears = 0
        var opens = 0
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Column(Modifier.statusBarsPadding().width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    if (showEmpty.value) {
                        BillLookupCard(emptyReport, emptyList(), { clears++ }) { emptyList() }
                    } else {
                        BillLookupCard(report, emptyList(), { clears++ }) { it.matching(rows) }
                        AiMergedDraftCard(
                            listOf(draft, draft.copy(draftId = "next", merchant = "另一家", memoryBasis = listOf("平台 → 美团（固定规则）"))),
                            emptyList(), "日常", null, {}, {}, {}, {}, onOpenHabits = { opens++ }
                        )
                    }
                }
            }
        }
        val amount = "¥99,999,999.98"
        compose.onNodeWithText(amount).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("按你的习惯").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("第2笔 · 另一家").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("记账习惯").performScrollTo().performClick()
        compose.onNodeWithText("取消筛选").performScrollTo().performClick()
        compose.onNodeWithText("查看流水").performScrollTo().performClick()
        compose.onNodeWithText("当前 1 笔 · $amount").assertIsDisplayed()
        compose.onNodeWithText("其他账户", substring = true).assertDoesNotExist()
        compose.onNodeWithText("返回智记").performClick()

        compose.runOnIdle { showEmpty.value = true }
        compose.onNodeWithText("没有匹配的记录").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("查看流水").assertDoesNotExist()
        compose.onNodeWithText("取消筛选").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(2, clears)
            assertEquals(1, opens)
        }
    }

    @Test
    fun editedUnsavedDraftDropsHabitBasisOnConfirmation() {
        val original = AiTransactionDraft(
            "coffee", amountYuan = 19.0, merchant = "合成门店", occurredDate = "2026-12-12",
            memoryBasis = listOf("平台 → 美团（固定规则）")
        )
        var submitted: AiTransactionDraft? = null
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    QuickEditDraftDialog(original, TuanJiUiState(), {}) { draft, confirm, done ->
                        assertTrue(confirm)
                        submitted = draft
                        done(true)
                    }
                }
            }
        }
        compose.onNodeWithText("金额（元）").performTextReplacement("16.50")
        compose.onNodeWithText("保存并入账").performClick()
        compose.runOnIdle {
            assertEquals(16.5, checkNotNull(submitted).amountYuan, 0.0)
            assertTrue(checkNotNull(submitted).memoryBasis.isEmpty())
        }
    }

    @Test
    fun computerLookupAlsoShowsDurableItemsWithoutDuplicatingExpenses() {
        val lookup = BillLookup(100, 200, false, itemTerms = listOf("电脑", "MacBook"), showDetails = true)
        val report = lookup.report("今年", emptyList(), null).copy(noMatches = true)
        val computer = AmortizationItemEntity(1, "MacBook Air", AmortizationItemType.DURABLE_ASSET, "数码",
            "computer", 0, purchasePriceCents = 550000, purchaseDateMillis = 150)
        val items = listOf(computer, computer.copy(id = 2, name = "手机"),
            computer.copy(id = 3, name = "电脑包"), computer.copy(id = 4, name = "旧电脑", purchaseDateMillis = 99))
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                BillLookupCard(report, emptyList(), amortizationItems = items) { emptyList() }
            }
        }
        compose.onNodeWithText("MacBook Air", substring = true).assertIsDisplayed()
        compose.onNodeWithText("电脑包", substring = true).assertDoesNotExist()
        compose.onNodeWithText("旧电脑", substring = true).assertDoesNotExist()
        compose.onNodeWithText("未找到相应的消费流水").assertIsDisplayed()
    }

    @Test
    fun compactLookupOpensMatchingRowsAndReturns() {
        val lookup = BillLookup(0L, 1000L, false, setOf(1L))
        val sample = TransactionEntity(
            id = 7L, rootType = RootType.EXPENSE,
            amountCents = 1850L, categoryId = 1L, occurredAtMillis = 200L, merchant = "测试咖啡"
        )
        val rows = listOf(sample, sample.copy(id = 8L, categoryId = 2L, merchant = "未选中商户"))
        val report = lookup.report("本月 · 咖啡", rows, null)
            .copy(suggestions = listOf("AI 回答 · 这些记录的净支出为 ¥18.50。"))
        var opened: Long? = null
        compose.setContent {
            TuanJiTheme(themeId = AppThemeId.YUNXIU_JADE) {
                BillLookupCard(report, emptyList(), onViewBill = { opened = it }) { it.matching(rows) }
            }
        }
        compose.onNodeWithText("AI 回答", substring = true).assertIsDisplayed()
        compose.onNodeWithText("查看流水").performClick()
        compose.onNodeWithText("测试咖啡", substring = true).assertIsDisplayed()
        compose.onNodeWithText("未选中商户", substring = true).assertDoesNotExist()
        compose.onNodeWithText("返回智记").performClick()
        compose.onNodeWithText("测试咖啡", substring = true).assertDoesNotExist()
        compose.onNodeWithText("查看流水").assertIsDisplayed().performClick()
        val row = compose.onNodeWithText("测试咖啡", substring = true)
        row.assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(sample.id, opened) }
        compose.onNodeWithText("返回智记").assertDoesNotExist()
    }

    @Test
    fun refundOnlyOpensCategoryAndOriginalRow() {
        val expense = RootType.EXPENSE
        val cat = CategoryEntity(1, expense, name = "合成分类", iconKey = "food", colorHex = 0)
        val refund = TransactionEntity(
            id = 2, rootType = expense, categoryId = 1, amountCents = 5000,
            occurredAtMillis = System.currentTimeMillis(), merchant = "测试退货",
            offsetTargetId = 1, offsetKind = OffsetKind.REFUND
        )
        var selected = 0L
        compose.setContent {
            TuanJiTheme(themeId = AppThemeId.YUNXIU_JADE) {
                CompositionLocalProvider(LocalToday provides today) {
                    StatsTabScreen(
                        TuanJiUiState(allCategories = listOf(cat)), null,
                        { _, _, _ -> flowOf(listOf(refund)) }, { selected = it }, {}
                    )
                }
            }
        }
        val label = hasText("合成分类 ·", substring = true)
        compose.waitUntil(6000) {
            compose.onAllNodes(hasText("本期有退款", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(label)
        compose.onNode(label).performClick()
        compose.onNodeWithText("测试退货").performClick()
        compose.runOnIdle { assertEquals(2L, selected) }
    }

    private fun statsRows(): List<TransactionEntity> {
        fun millis(day: String) = LocalDate.parse(day)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val sample = TransactionEntity(
            1, RootType.EXPENSE, 123456789, 1, millis("2024-03-01"), merchant = "合成书店",
            personId = 1, platformId = 1, paymentAccountId = 1
        )
        return listOf(
            sample, sample.copy(id = 2, occurredAtMillis = millis("2024-03-02"), merchant = "合成食堂", amountCents = 2800),
            sample.copy(id = 3, occurredAtMillis = millis("2024-03-03"), amountCents = 700, offsetTargetId = 1),
            sample.copy(id = 4, occurredAtMillis = millis("2024-02-01"), amountCents = 100000000),
            sample.copy(id = 5, occurredAtMillis = millis("2024-02-02"), amountCents = 1700)
        )
    }

    @Test
    fun statsDimensionsDrillDownAndExpandWithoutRequerying() {
        val fixed = mutableStateOf(LocalDate.of(2024, 3, 16))
        val rows = statsRows().map { if (it.id == 1L) it.copy(note = "购入画册") else it }.let { base ->
            base + (6L..10L).map { base.first().copy(id = it, merchant = "样例商户$it", amountCents = it) }
        }
        val state = TuanJiUiState(
            allPeople = listOf(PersonEntity(1, name = "小云", iconKey = "", colorHex = 0)),
            allPlatforms = listOf(PlatformEntity(1, "合成平台", "", 0)),
            allPaymentAccounts = listOf(PaymentAccountEntity(1, "零钱", AccountGroupType.CASH, "", "", 0))
        )
        val queries = mutableListOf<Long?>()
        var selected = 0L
        compose.setContent {
            CompositionLocalProvider(LocalToday provides fixed) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Box(Modifier.statusBarsPadding().width(360.dp)) {
                        StatsTabScreen(state, 7, { _, _, ledger -> queries.add(ledger); flowOf(rows) }, { selected = it }, {})
                    }
                }
            }
        }
        compose.waitUntil(6000) { compose.onAllNodes(hasText("分类构成")).fetchSemanticsNodes().isNotEmpty() }
        val dimensions = listOf("关联人" to "小云", "账户" to "零钱", "平台" to "合成平台", "商户" to "合成书店")
        for ((label, name) in dimensions) {
            compose.onNodeWithText(label).performScrollTo().performClick()
            compose.waitUntil(5000) { compose.onAllNodes(hasText("${label}构成")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(label).assertIsSelected()
            compose.onNodeWithText("$name ·", substring = true).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("合成书店 ·", substring = true).performClick()
        compose.onNodeWithText("2024年3月 · 2 笔").assertIsDisplayed()
        compose.onNodeWithText("合成食堂").assertDoesNotExist()
        compose.onNodeWithText("购入画册").assertIsDisplayed()
        compose.onNodeWithText("合成书店").assertIsDisplayed()
        compose.onNodeWithText("冲减 · 2024-03-03").performClick()
        compose.runOnIdle { assertEquals(3L, selected) }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("查看全部 7 个商户").performScrollTo().performClick()
        compose.onNodeWithText("样例商户6 ·", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("2024年3月 · 1 笔").assertIsDisplayed()
        compose.onNodeWithText("2024-03-01").performClick()
        compose.runOnIdle {
            assertEquals(6L, selected)
            assertEquals(listOf(7L), queries)
        }
    }

    @Test
    fun statsWideRailShowsBothPanesAndRetainsCompleteSnapshotDuringLoad() {
        val fixed = mutableStateOf(LocalDate.of(2024, 3, 16))
        val pending = MutableSharedFlow<List<TransactionEntity>>(replay = 1)
        var calls = 0
        val rows = statsRows()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1.1f, 1f), LocalToday provides fixed) {
                TuanJiTheme(AppThemeId.XUANTIAN_STAR) {
                    Row(Modifier.statusBarsPadding().width(900.dp).height(410.dp)) {
                        NavigationRail {
                            NavigationRailItem(selected = true, onClick = {}, icon = { Text("统计") })
                        }
                        StatsTabScreen(TuanJiUiState(), null, { _, _, _ ->
                            if (calls++ == 0) flowOf(rows) else pending
                        }, {}, {})
                    }
                }
            }
        }
        compose.waitUntil(6000) { compose.onAllNodes(hasText("记账笔数")).fetchSemanticsNodes().isNotEmpty() }
        val left = compose.onNodeWithText("分类构成").fetchSemanticsNode().boundsInRoot
        val right = compose.onNodeWithText("记账笔数").fetchSemanticsNode().boundsInRoot
        assertTrue(left.right < right.left)
        compose.onNodeWithText("年").performClick()
        compose.waitUntil(5000) { pending.subscriptionCount.value > 0 }
        compose.onNodeWithText("2024年3月").assertIsDisplayed()
        compose.onNodeWithText("-¥1,234,588.89").assertIsDisplayed()
        assertTrue(pending.tryEmit(rows))
        compose.waitUntil(5000) { compose.onAllNodes(hasText("月均支出")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("2024年").assertIsDisplayed()
        compose.onNodeWithText("月均支出").assertIsDisplayed()
        val pane = compose.onAllNodes(hasScrollToIndexAction())[1]
        pane.performScrollToNode(hasText("对比上期"))
        compose.onNodeWithText("对比上期").performScrollTo().performClick()
        compose.onNodeWithText("每月趋势").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("收支趋势").performScrollTo().performTouchInput {
            click(Offset(width * 6.5f / 12, centerY))
        }
        compose.onNodeWithText("2024年7月 · 较上年").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun statsWeekSwitchesMetricsAndHandlesEmptyPeriods() {
        val fixed = mutableStateOf(LocalDate.of(2024, 3, 13))
        val days = listOf(
            6000L, 4200L, 2400L, 4600L, 8100L, 5600L, 3000L,
            12000L, 3800L, -4000L, 8500L, 6300L, 7500L, 3200L
        )
        val expenses = days.mapIndexed { i, amount ->
            val time = fixed.value.plusDays(i - 9L).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            TransactionEntity(
                i + 1L, RootType.EXPENSE, abs(amount), 1L, time,
                offsetTargetId = if (amount < 0) 1L else null
            )
        }
        val rows = expenses + listOf(0, 7).map {
            expenses[it].copy(id = 101L + it, rootType = RootType.INCOME)
        }
        compose.setContent {
            CompositionLocalProvider(LocalToday provides fixed) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Box(Modifier.statusBarsPadding().width(360.dp)) {
                        StatsTabScreen(TuanJiUiState(), null, { _, _, _ -> flowOf(rows) }, {}, {})
                    }
                }
            }
        }
        compose.onNodeWithText("周").performClick()
        compose.waitUntil(6000) { compose.onAllNodes(hasText("3/11–3/17")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("对比上期"))
        compose.onNodeWithText("对比上期").performScrollTo().performClick()
        compose.onNodeWithText("三").performScrollTo().performClick()
        compose.onNodeWithText("3月13日 · 较上周").assertIsDisplayed()
        compose.onNodeWithText("-¥64").assertIsDisplayed()
        compose.onNode(hasText("结余") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("三").performScrollTo().performClick()
        compose.onNodeWithText("+¥64").assertIsDisplayed()
        compose.onNode(hasText("收入") and hasClickAction() and hasAnySibling(hasText("结余"))).performScrollTo().performClick()
        compose.onNodeWithText("三").performScrollTo().performClick()
        compose.onNodeWithText("3月13日 · 较上周").assertIsDisplayed()
        compose.onNodeWithText("本期所选时段无记录。").assertIsDisplayed()
        compose.onNodeWithText("差额").assertDoesNotExist()
        compose.onNodeWithText("+¥64").assertDoesNotExist()
    }

    @Test
    fun statsCanvasFollowsMetricLedgerAndSameLengthWeekChanges() {
        val fixed = mutableStateOf(LocalDate.of(2024, 3, 13))
        val daily = LedgerEntity(1, "日常", "book", 0, isDefault = true)
        val books = listOf(daily, daily.copy(id = 2, name = "出行", isDefault = false))
        val rows = (4..17).map { day ->
            val time = fixed.value.withDayOfMonth(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            TransactionEntity(day.toLong(), RootType.INCOME, day * 100L, 1, time)
        } + statsRows().first().copy(
            id = 21,
            occurredAtMillis = fixed.value.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1.1f, 1f), LocalToday provides fixed) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Box(Modifier.statusBarsPadding().width(900.dp)) {
                        StatsTabScreen(TuanJiUiState(allLedgers = books), 1, { _, _, ledger ->
                            flowOf(if (ledger == 1L) rows else rows.map { it.copy(amountCents = it.amountCents * 2) })
                        }, {}, {})
                    }
                }
            }
        }
        fun awaitText(label: String) = compose.waitUntil(6000) {
            compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()
        }
        fun tapDay(slot: Int, day: Int) {
            compose.onNodeWithContentDescription("收支趋势").performTouchInput {
                click(Offset(width * (slot + 0.5f) / 7, centerY))
            }
            compose.onNodeWithText("3月${day}日 · 较上周").assertIsDisplayed()
        }
        compose.onNodeWithText("周").performClick()
        awaitText("较上周")
        compose.onNodeWithText("对比上期").performClick()
        tapDay(0, 11)
        compose.onNode(hasText("收入") and hasClickAction() and hasAnySibling(hasText("结余"))).performClick()
        tapDay(1, 12)
        compose.onNodeWithText("+¥7").assertIsDisplayed()
        compose.onNodeWithText("日常").performClick()
        compose.onNodeWithText("出行").performClick()
        awaitText("¥196")
        tapDay(3, 14)
        compose.onNodeWithText("+¥14").assertIsDisplayed()
        compose.onNodeWithContentDescription("上一周期").performClick()
        awaitText("3/4–3/10")
        tapDay(5, 9)
        compose.onNodeWithText("上期对应时段无记录。").assertIsDisplayed()
        compose.onNodeWithText("差额").assertDoesNotExist()
    }

    @Test
    fun statsMissingRecordsNeverImplyAZeroComparison() {
        val fixed = mutableStateOf(LocalDate.of(2024, 3, 16))
        val current = statsRows().first()
        val prior = statsRows()[3]
        val future = current.copy(
            occurredAtMillis = fixed.value.plusDays(2)
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        )
        val rows = MutableStateFlow(listOf(prior))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1.1f, 1f), LocalToday provides fixed) {
                TuanJiTheme(AppThemeId.SUJIAN_SCROLL) {
                    Box(Modifier.statusBarsPadding().width(360.dp)) {
                        StatsTabScreen(TuanJiUiState(), null, { _, _, _ -> rows }, {}, {})
                    }
                }
            }
        }
        fun awaitText(label: String) = compose.waitUntil(6000) {
            compose.onAllNodes(hasText(label, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        fun checkEmpty() {
            awaitText("这一周期还没有收支")
            compose.onNodeWithText("对比上期").assertDoesNotExist()
            compose.onNodeWithText("较上月同期").assertDoesNotExist()
            compose.onNodeWithText("较上月").assertDoesNotExist()
            compose.onNodeWithText("-100.0%").assertDoesNotExist()
        }
        checkEmpty()
        rows.value = listOf(prior, future)
        awaitText("本期暂无可比记录")
        compose.onNodeWithText("-100.0%").assertDoesNotExist()
        compose.onNodeWithText("对比上期").performClick()
        compose.onNodeWithText("所选日期晚于今天，不计入同期比较。").assertIsDisplayed()
        compose.onNodeWithText("差额").assertDoesNotExist()
        rows.value = listOf(current)
        awaitText("上期无记录")
        compose.onNodeWithText("+¥1,234,567.89").assertDoesNotExist()
        compose.onNodeWithText("差额").assertDoesNotExist()
        compose.onNodeWithContentDescription("下一周期").performClick()
        awaitText("2024年4月")
        checkEmpty()
    }

    @Test
    fun statsRoomJoinUsesOriginalOutsideBothPeriodsAndFiltersLedgerAndDeletedRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, db)
            val sample = statsRows().first()
            val original = sample.copy(occurredAtMillis = 100L, categoryId = 25L, personId = null)
            val refund = sample.copy(
                id = 2, occurredAtMillis = 500L, offsetTargetId = 1, merchant = "退款渠道",
                amountCents = 900L, paymentAccountId = 9, platformId = 2
            )
            runBlocking {
                db.ledgerDao().insert(LedgerEntity(7, "合成", "", 0))
                val dao = db.transactionDao()
                dao.insertTransaction(original)
                dao.insertTransaction(refund)
                dao.insertTransaction(refund.copy(id = 3, offsetTargetId = null))
                dao.insertTransaction(refund.copy(id = 4, deletedAtMillis = 600L))
                dao.insertLedgerRefs(listOf(2L, 4L).map { TransactionLedgerCrossRef(it, 7) })
                val attributed = repo.observeStatsInRange(300L, 500L, 7L).first().single()
                assertEquals(
                    refund.copy(
                        categoryId = 25, merchant = "合成书店", personId = null,
                        paymentAccountId = 1, platformId = 1
                    ),
                    attributed
                )
                assertEquals(listOf(3L, 2L), repo.observeStatsInRange(300L, 500L, null).first().map { it.id })
                assertEquals(refund, repo.observeEntitiesInRange(300L, 500L, 7L).first().single())
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun snapshotCardShowsInheritedAmountsAndSelectsOnlyPendingPeriods() {
        val rows = listOf(
            AiSnapshotDraft("1", "2026-11-20", mapOf("Visa" to 20032L), periodId = 7),
            AiSnapshotDraft("2", "2026-12-01", mapOf("Visa" to 20032L), inherited = setOf("Visa")),
            AiSnapshotDraft("3", "2026-12-14", mapOf("Visa" to 0L))
        )
        val message = AiChatMessageEntity(role = ChatRole.ASSISTANT, content = "三期盘点",
            payloadType = ChatPayloadType.DRAFT_TRANSACTIONS,
            payloadJson = AiDraftPayloadCodec.encode(AiDraftPayload(snapshots = rows)))
        val actions = mutableListOf<Pair<List<String>, SnapshotAction>>()
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Column(Modifier.statusBarsPadding().width(360.dp).verticalScroll(rememberScrollState())) {
                    ChatMessageBubble(message, onConfirmDraft = {}, onConfirmAllDrafts = {}, onUndoDraft = {},
                        onEditDraft = {}, onSnapshotAction = { selected, action ->
                            actions.add(selected.map { it.draftId } to action)
                        })
                }
            }
        }
        compose.onNodeWithText("Visa（沿用）").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("撤销本期").performScrollTo().performClick()
        compose.onNodeWithText("确认全部 2 期").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf("1") to SnapshotAction.UNDO, listOf("2", "3") to SnapshotAction.CONFIRM), actions)
        }
    }

    @Test
    fun retryOnlyTheFailedDraft() {
        val saved = AiTransactionDraft("old", merchant = "午餐", amountYuan = 18.5, saved = true)
        val failed = AiTransactionDraft("retry", merchant = "饮料", amountYuan = 7.0, bookingIssue = "入账失败")
        val confirmations = mutableListOf<String>()
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Box(Modifier.statusBarsPadding().width(360.dp)) {
                    AiMergedDraftCard(
                        listOf(saved, failed), emptyList(), "日常", null,
                        { confirmations.add(it.draftId) }, { error("不能整批重试") }, {}, {}
                    )
                }
            }
        }
        compose.onNodeWithText("重试").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("retry"), confirmations) }
    }

    @Test
    fun compactMultiDraftEditsAndUndoesOnlySelectedRow() {
        val drafts = listOf("午餐", "咖啡").mapIndexed { i, title ->
            AiTransactionDraft(
                draftId = title, merchant = title, amountYuan = 18.50 + i, saved = true, savedTransactionId = i + 1L
            )
        }
        val operations = mutableListOf<String>()
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Box(Modifier.statusBarsPadding().width(360.dp)) {
                    AiMergedDraftCard(
                        drafts, emptyList(), "日常", null, {}, {},
                        { operations.add("撤销" + it.draftId) }, { operations.add("编辑" + it.draftId) }
                    )
                }
            }
        }
        compose.onNodeWithText("咖啡").assertIsDisplayed()
        compose.onNodeWithText("编辑").performClick()
        compose.onNodeWithText("第2笔 · 咖啡").performClick()
        compose.onNodeWithText("午餐").performClick()
        compose.onNodeWithContentDescription("撤销第2笔").performClick()
        compose.runOnIdle {
            assertEquals(listOf("编辑咖啡", "编辑午餐", "撤销咖啡"), operations)
        }
    }

    @Test
    fun statsAndCalendarPassSelectedLedgerAndDayToEditor() {
        val daily = LedgerEntity(1, "日常", "book", 0, isDefault = true)
        val trip = daily.copy(id = 2, name = "出行", isDefault = false)
        val books = listOf(daily, trip)
        val state = TuanJiUiState(ledgers = books, allLedgers = books)
        val calendar = mutableStateOf(false)
        val selection = mutableListOf<Long?>()
        var date: LocalDate? = null
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Box(Modifier.statusBarsPadding().width(360.dp)) {
                        if (!calendar.value) {
                            StatsTabScreen(
                                state, daily.id, { _, _, _ -> flowOf(emptyList()) },
                                {}, { selection.add(it) }
                            )
                        } else {
                            BillCalendarPage(
                                state, 2024, 1, daily.id, { _, _ -> flowOf(emptyList()) },
                                {}, { millis, ledger ->
                                    date = FormatUtils.toLocalDate(millis)
                                    selection.add(ledger)
                                }, {}
                            )
                        }
                    }
                }
            }
        }
        fun selectTrip() {
            compose.onNodeWithText("日常").performClick()
            compose.onNodeWithText("出行").performClick()
        }
        selectTrip()
        compose.onNodeWithContentDescription("记一笔").performClick()
        compose.runOnIdle { calendar.value = true }
        selectTrip()
        compose.onNodeWithText("29").performClick()
        compose.onNodeWithText("补记当日").assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertEquals(listOf(trip.id, trip.id), selection)
            assertEquals(LocalDate.of(2024, 2, 29), date)
        }
    }

    @Test
    fun subscriptionUsesServiceStatesAndRejectsInvalidPeriods() {
        val sample = AmortizationItemEntity(
            id = 13, name = "云空间", itemType = AmortizationItemType.SUBSCRIPTION,
            categoryLabel = "服务", iconKey = "sub_video", colorHex = 0xFF297463,
            purchasePriceCents = 2500, purchaseDateMillis = System.currentTimeMillis()
        )
        var saved: AmortizationItemEntity? = null
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    AmortizationEditorDialog(
                        editing = sample, onDismiss = {}, onDelete = {}, onSave = { saved = it }
                    )
                }
            }
        }
        compose.onNodeWithText("编辑订阅").assertIsDisplayed()
        compose.onNodeWithTag("amortization-form").performScrollToNode(hasText("续费间隔"))
        compose.onNodeWithText("按月").assertIsSelected()
        for (label in listOf("每周", "按季", "按年")) {
            compose.onNodeWithText(label).assertIsNotSelected()
        }
        compose.onNodeWithText("30 天").assertDoesNotExist()
        compose.onNodeWithText("自定义天数").assertDoesNotExist()
        compose.onNodeWithText("自定义").performClick()
        compose.onNodeWithTag("amortization-form").performScrollToNode(hasText("自定义天数"))
        compose.onNodeWithText("自定义天数").performTextReplacement("0")
        compose.onNodeWithTag("amortization-form").performScrollToNode(hasText("已暂停"))
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals(null, saved) }
        compose.onNodeWithText("请输入大于 0 的整数天数").assertIsDisplayed()
        compose.onNodeWithText("自定义天数").performTextReplacement("45")
        compose.onNodeWithTag("amortization-form").performScrollToNode(hasText("已暂停"))
        compose.onNodeWithText("已出二手").assertDoesNotExist()
        compose.onNodeWithText("已暂停").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(45, saved?.cycleDays)
            assertEquals("每 45 天", saved?.billingCycleLabel)
            assertEquals(AmortizationStatus.IDLE, saved?.status)
            assertEquals(sample.id, saved?.id)
            assertFalse(requireNotNull(saved).countsTowardCurrentCost())
        }
    }

    @Test
    fun durableItemCyclePresetsUseNaturalUnitsAndStayExclusiveFromCustom() {
        var saved: AmortizationItemEntity? = null
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.XUANTIAN_STAR) {
                    AmortizationEditorDialog(
                        editing = null,
                        initialType = AmortizationItemType.DURABLE_ASSET,
                        onDismiss = {},
                        onDelete = null,
                        onSave = { saved = it }
                    )
                }
            }
        }
        compose.onNodeWithText("物品名称").performTextInput("降噪耳机")
        compose.onNodeWithText("购入金额（元）").performTextInput("1999")
        compose.onNodeWithTag("amortization-form").performScrollToNode(hasText("目标使用周期"))
        compose.onNodeWithText("1 年").assertIsDisplayed().assertIsSelected()
        for (label in listOf("2 年", "3 年", "4 年", "自定义")) {
            compose.onNodeWithText(label).assertIsDisplayed().assertIsNotSelected()
        }
        compose.onNodeWithText("365 天").assertDoesNotExist()
        compose.onNodeWithText("自定义天数").assertDoesNotExist()

        compose.onNodeWithText("自定义").performClick()
        compose.onNodeWithTag("amortization-form").performScrollToNode(hasText("自定义天数"))
        compose.onNodeWithText("自定义天数").performTextReplacement("365")
        compose.onNodeWithText("自定义").assertIsSelected()
        compose.onNodeWithText("1 年").assertIsNotSelected()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(365, saved?.cycleDays)
            assertEquals("每 365 天", saved?.billingCycleLabel)
        }

        compose.runOnIdle { saved = null }
        compose.onNodeWithTag("amortization-form").performScrollToNode(hasText("2 年"))
        compose.onNodeWithText("2 年").performClick()
        compose.onNodeWithText("2 年").assertIsSelected()
        compose.onNodeWithText("自定义").assertIsNotSelected()
        compose.onNodeWithText("自定义天数").assertDoesNotExist()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(730, saved?.cycleDays)
            assertEquals("2 年", saved?.billingCycleLabel)
        }
    }

    @Test
    fun aiEditPreservesTargetAndKeepsChangesOnFailedSave() {
        val original = AiTransactionDraft(
            draftId = "second", merchant = "咖啡", categoryName = "饮料", amountYuan = 19.0,
            occurredDate = "2026-12-12", saved = true, savedTransactionId = 42L
        )
        var closed = false
        val submitted = mutableListOf<AiTransactionDraft>()
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.XUANTIAN_STAR) {
                    QuickEditDraftDialog(original, TuanJiUiState(), { closed = true }) { draft, confirm, done ->
                        assertFalse(confirm)
                        submitted.add(draft)
                        done(submitted.size == 2)
                    }
                }
            }
        }
        compose.onNodeWithText("支出").performClick()
        compose.onNodeWithText("金额（元）").performTextReplacement("16.50")
        compose.onNodeWithText("分类").performClick()
        compose.onNodeWithText("选择分类").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("保存修改").performClick()
        compose.runOnIdle { assertFalse(closed) }
        compose.onNodeWithText("保存修改").performClick()
        compose.runOnIdle {
            assertTrue(closed)
            assertEquals(listOf(original.copy(amountYuan = 16.5), original.copy(amountYuan = 16.5)), submitted)
        }
    }

    @Test
    fun composerSeparatesMicrophoneFromManualSendAndStopGeneration() {
        val reply = MutableStateFlow<String?>(null)
        val events = mutableListOf<String>()
        lateinit var voice: ChatDictation
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    voice = rememberChatDictation()
                    Box(Modifier.statusBarsPadding().width(360.dp).height(580.dp)) {
                        AiChatScreen(
                            loadBills = { emptyList() },
                            state = TuanJiUiState(isAiThinking = reply.collectAsState().value != null),
                            streamingReply = reply,
                            onStopGeneration = { events.add("停止"); reply.value = null },
                            onSendPrompt = { text, _ -> events.add(text) },
                            onSendDocument = { _, _, _ -> false },
                            onConfirmAiSend = {}, onRejectAiSend = {}, onCancelAiSend = {}, onConsumeRestoredInput = {},
                            onConfirmDraft = { _, _, _ -> }, onConfirmAllDrafts = {}, onUndoDraft = { _, _ -> },
                            onUpdateDraft = { _, _, _ -> }, onStartNewChat = {}, onSelectSession = {}, onDeleteSession = {},
                            onGoBillsTab = {}, onOpenProviderSettings = {}, onOpenHistory = {},
                            voice = voice, onStartVoice = { events.add("语音") }
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("开始语音输入").assertIsDisplayed().performClick()
        compose.runOnIdle { voice.input = TextFieldValue("午饭28") }
        compose.onNodeWithContentDescription("开始语音输入").assertDoesNotExist()
        compose.onNodeWithContentDescription("发送").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf("语音", "午饭28"), events)
            events.clear()
        }

        val sample = "午饭28块。咖啡19.5块。打车32.5块。买了两杯奶茶，一共26块。晚饭原价58，优惠10块，实付48。".repeat(6)
        compose.runOnIdle { voice.input = TextFieldValue(sample) }
        compose.onNodeWithContentDescription("展开编辑").performClick()
        compose.onNodeWithContentDescription("收起编辑").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(sample, voice.input.text) }
        compose.onNodeWithContentDescription("发送").performClick()
        compose.runOnIdle { assertEquals(listOf(sample), events); events.clear() }

        compose.runOnIdle { reply.value = "" }
        compose.onNodeWithText("正在思考…").assertIsDisplayed()
        val answer = "本月餐饮支出比上月少了 28 元。"
        compose.runOnIdle { reply.value = answer }
        compose.onNodeWithText(answer).assertIsDisplayed()
        compose.runOnIdle { voice.input = TextFieldValue("明天的预算") }
        compose.onNodeWithContentDescription("发送").assertDoesNotExist()
        compose.onNodeWithContentDescription("停止生成").assertIsDisplayed().performClick()
        compose.onNodeWithText(answer).assertDoesNotExist()
        compose.onNodeWithContentDescription("发送").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf("停止"), events)
            assertEquals("明天的预算", voice.input.text)
        }
    }

    @Test
    fun localAnalysisExpandsDrillsDownAndSelectsWeekday() {
        val forecast = MonthForecast(9_999_999_998L, 8, 31, 28)
        val store = "老街转角的面包和咖啡小店"
        val lookup = BillLookup(0, 1000, false, purchaseId = 7, purchaseUid = "sample")
        val purchase = TransactionEntity(
            7, RootType.EXPENSE, 10500, 1, 800, merchant = store,
            note = "生日蛋糕和餐具", stableId = "sample"
        )
        val rows = listOf(
            purchase,
            purchase.copy(id = 8, amountCents = 500, offsetTargetId = 7),
            purchase.copy(id = 9, merchant = "无关商户")
        )
        val insights = LocalInsights(
            comparison = "净支出较上月同期", comparisonDates = listOf("截至3月28日", "上月截至2月28日"),
            deltaCents = 8800, percent = "110.0",
            categoryChanges = listOf(SpendChange("购物", 10000), SpendChange("出行", -5000), SpendChange("餐饮", 3800)),
            merchantChanges = listOf(SpendChange(store, 7800), SpendChange("书店", 2000), SpendChange("水果店", -1000)),
            weekdays = listOf(1000L, 1, -800, 1000, 1000, 1000, 11000).mapIndexed { i, amount ->
                if (i == 2) WeekdaySpend(3, amount, 0, 1) else WeekdaySpend(i + 1, amount, if (i == 6) 2 else 1)
            },
            sampleCount = 8, largeExpenses = listOf(LargeExpense("2026-03-08", "购物", 10000, store, purchase.note, lookup)),
            forecast = forecast
        )
        val report = mutableStateOf(
            AiAnalysisPayload(
                "三月",
                listOf(
                    AiMetricHighlight("周期支出", "¥168", "8 笔"),
                    AiMetricHighlight("周期收入", "¥1,168"),
                    AiMetricHighlight("账面结余", "+¥1,000"),
                    AiMetricHighlight("每日均摊损耗", "¥3.50")
                ),
                topCategories = listOf("购物", "出行", "餐饮", "居家", "其他").map { AiCategorySlice(it, 33.60, 0.2f) },
                personHighlights = listOf("朋友 · 小王"),
                assetSummary = "本月完成资产盘点",
                amortizationSummary = "有 2 项订阅",
                suggestions = listOf("本月有退款，已计入总净支出。"),
                usage = AiUsageMetrics(totalTokens = 150),
                patterns = listOf(SpendingPattern("小额消费", "合计 3 笔", BillLookup(0, 1000, false, maxPurchase = 1000)))
            )
        )
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Column(Modifier.statusBarsPadding().width(360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    AiAnalysisReportCard(report.value, emptyList()) { it.matching(rows) }
                }
            }
        }
        compose.onNodeWithText("本机深度分析").assertDoesNotExist()
        compose.runOnIdle { report.value = report.value.copy(localInsights = insights) }
        compose.onNodeWithText("消费节奏").assertDoesNotExist()
        compose.onNodeWithText("展开分析").performScrollTo().performClick()
        compose.onNodeWithText("本机深度分析").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("查看这笔流水").performScrollTo().performClick()
        compose.onNodeWithText("当前 1 笔 · 冲减 1 笔 · ¥100").assertIsDisplayed()
        compose.onNodeWithText("无关商户", substring = true).assertDoesNotExist()
        compose.onNodeWithText("返回智记").performClick()

        compose.onNodeWithContentDescription("周三，净支出 -¥8，支出 0 笔，冲减 1 笔").performScrollTo().performClick()
        compose.onNodeWithText("周三净支出 · 支出 0 笔，冲减 1 笔").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("-¥8").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("收起分析").performScrollTo().performClick()
    }

    @Test
    fun localMemoryWithImage_undoChipRevertsRoomChange() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java).build()
        try {
            val repo = BookkeepingRepository(context, database)
            val agent = AiBookkeepingAgent(repo)
            val refused = runBlocking { agent.handleUserPrompt("不要记这笔午餐28元", "synthetic.png") }
            assertEquals(ChatPayloadType.TEXT, refused.message.payloadType)
            assertTrue(refused.message.content.contains("未记账"))
            val input = "把老王家改成老王面馆"
            val turn = runBlocking { agent.handleUserPrompt(input, "synthetic.png") }
            val snapshot = checkNotNull(turn.memoryUndoSnapshot)
            assertEquals("老王面馆", runBlocking { repo.getAllMemoryAliases().single().targetMerchant })
            val clicked = mutableListOf<String>()
            compose.setContent {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.statusBarsPadding().padding(24.dp)) {
                            val user = AiChatMessageEntity(
                                sessionId = 1, role = ChatRole.USER, content = input,
                                payloadType = ChatPayloadType.TEXT
                            )
                            for (item in listOf(user, turn.message)) {
                                ChatMessageBubble(
                                    item,
                                    activeMemoryUndoTokens = setOf(snapshot.token),
                                    onConfirmDraft = {},
                                    onConfirmAllDrafts = {},
                                    onUndoDraft = {},
                                    onEditDraft = {},
                                    onUndoMemoryAction = { _, token -> clicked.add(token) }
                                )
                            }
                        }
                    }
                }
            }
            compose.onNodeWithText("撤销").assertIsDisplayed().performClick()
            assertEquals(listOf(snapshot.token), clicked)
            assertTrue(runBlocking { MemoryCommandExecutor.undo(snapshot, repo) })
            assertTrue(runBlocking { repo.getAllMemoryAliases().isEmpty() })
        } finally {
            database.close()
        }
    }

    @Test
    fun tokenDetails_expandInline() {
        val usage = AiUsageMetrics(
            promptTokens = 409, cachedTokens = 256, completionTokens = 400,
            reasoningTokens = 296, modelId = "deepseek-v4.1-flash", latencyMs = 3499
        )
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Surface(Modifier.statusBarsPadding().width(360.dp).padding(24.dp)) {
                    AiUsageFooterRow(usage)
                }
            }
        }
        compose.onNodeWithText("809 个词元", substring = true).performClick()
        compose.onNodeWithText("其中思考").assertIsDisplayed()
        compose.onNodeWithText("809 个词元", substring = true).performClick()
        compose.onNodeWithText("其中思考").assertDoesNotExist()
    }

    @Test
    fun providerDetails_showPartialCoverage() {
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Column {
                    AiProviderUsageDetails(AiSessionUsageSummary(callCount = 3, reportedCallCount = 2, totalTokens = 27000))
                }
            }
        }
        compose.onNodeWithText("2/3 次").assertExists()
        compose.onNodeWithText("27,000 个词元").assertExists()
    }

    @Test
    fun manualEditorKeepsCategoryOrderAndSubcategorySelection() {
        val expense = RootType.EXPENSE
        val categories = listOf(
            CategoryEntity(1, expense, null, "餐饮美食", "food_rice", 0, sortOrder = 1),
            CategoryEntity(2, expense, null, "交通出行", "transport_car", 0, sortOrder = 2),
            CategoryEntity(3, expense, null, "日用购物", "shop_bag", 0, sortOrder = 3),
            CategoryEntity(11, expense, 1, "三餐正餐", "food_bento", 0, sortOrder = 1),
            CategoryEntity(12, expense, 1, "奶茶咖啡", "food_coffee", 0, sortOrder = 2)
        )
        val ledger = LedgerEntity(1, "日常账本", "book", 0, isDefault = true)
        val account = PaymentAccountEntity(
            id = 1, name = "工商银行储蓄卡", groupType = AccountGroupType.DEBIT_CARD,
            institution = "工商银行", iconKey = "bank_icbc", colorHex = 0xFFC62828
        )
        val state = TuanJiUiState(
            categories = categories, allCategories = categories, ledgers = listOf(ledger),
            paymentAccounts = listOf(account), allPaymentAccounts = listOf(account), lastPaymentAccountId = 1L
        )
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    TransactionEditorDialog(
                        state = state, editing = null, onCopyAttachment = { null },
                        loadTransaction = { null },
                        observeOffsetTotalForTarget = { _, _ -> flowOf(0L) },
                        onDismiss = {}, onSave = { _, done -> done(true) }
                    )
                }
            }
        }
        fun boundsOf(label: String) = compose.onAllNodes(hasText(label), useUnmergedTree = true)[0]
            .fetchSemanticsNode().boundsInRoot
        val tabs = compose.onNodeWithTag("editor-root-tabs", useUnmergedTree = true)
        for ((left, label) in listOf(true to "收入", true to "不计", false to "收入", false to "支出")) {
            tabs.performTouchInput { if (left) swipeLeft() else swipeRight() }
            compose.onNode(hasText(label) and isSelected()).assertExists()
        }
        // 第 1 步先展出一级分类（不弹键盘），顺序稳定；点选后进入第 2 步才出现账户芯片、二级胶囊与键盘
        val foodBefore = boundsOf("餐饮美食")
        val trafficBefore = boundsOf("交通出行")
        val shopBefore = boundsOf("日用购物")
        assertTrue(foodBefore.left < trafficBefore.left || foodBefore.top < trafficBefore.top)
        assertTrue(trafficBefore.left < shopBefore.left || trafficBefore.top < shopBefore.top)
        compose.onNodeWithText("日用购物").performClick()
        compose.onNodeWithText("工行储蓄").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回选分类").performClick()
        assertEquals(foodBefore, boundsOf("餐饮美食"))
        assertEquals(trafficBefore, boundsOf("交通出行"))
        assertEquals(shopBefore, boundsOf("日用购物"))
        compose.onAllNodes(hasText("餐饮美食"))[0].performClick()
        compose.onAllNodes(hasText("奶茶咖啡"))[0].performClick()
    }

    @Test
    fun spendingPatternCardDrillsDownToMatchingRows() {
        val zone = ZoneId.of("Asia/Shanghai")
        val expense = RootType.EXPENSE
        fun dayMs(iso: String) = LocalDate.parse(iso).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val start = dayMs("2026-09-01") - 43_200_000L
        val end = dayMs("2026-12-31") + 43_199_999L
        val rows = listOf(
            TransactionEntity(1, expense, 1500, 1, occurredAtMillis = dayMs("2026-10-01"), merchant = "某云服务"),
            TransactionEntity(2, expense, 1500, 1, occurredAtMillis = dayMs("2026-10-31"), merchant = "某云服务"),
            TransactionEntity(3, expense, 1500, 1, occurredAtMillis = dayMs("2026-11-30"), merchant = "某云服务"),
            TransactionEntity(4, expense, 800, 1, occurredAtMillis = dayMs("2026-12-01"), merchant = "楼下便利店"),
            TransactionEntity(5, expense, 900, 1, occurredAtMillis = dayMs("2026-12-02"), merchant = "楼下便利店"),
            TransactionEntity(6, expense, 700, 1, occurredAtMillis = dayMs("2026-12-03"), merchant = "楼下便利店"),
            TransactionEntity(7, expense, 1200, 1, occurredAtMillis = dayMs("2026-12-04"), merchant = "楼下便利店"),
            TransactionEntity(8, expense, 600, 1, occurredAtMillis = dayMs("2026-12-05"), merchant = "楼下便利店"),
            TransactionEntity(9, expense, 30000, 1, occurredAtMillis = dayMs("2026-12-06"), merchant = "大商场")
        )
        val lookup = BillLookup(start, end, false)
        val patterns = lookup.patterns(rows, zone)
        assertEquals(listOf("规律支出", "高频小额"), patterns.map { it.title })
        assertTrue(patterns.first().detail.contains("是否为订阅需核实"))
        val report = lookup.report("近三月消费", rows, null).copy(patterns = patterns)
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                BillLookupCard(report, emptyList()) { it.matching(rows) }
            }
        }
        compose.onNodeWithText("查看规律支出流水").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(3, compose.onAllNodes(hasText("¥15")).fetchSemanticsNodes().size)
        compose.onNodeWithText("¥8").assertDoesNotExist()
        compose.onNodeWithText("大商场", substring = true).assertDoesNotExist()
        compose.onNodeWithText("返回智记").performClick()
        compose.onNodeWithText("查看高频小额流水").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, compose.onAllNodes(hasText("¥8")).fetchSemanticsNodes().size)
        compose.onNodeWithText("¥15").assertDoesNotExist()
        compose.onNodeWithText("大商场", substring = true).assertDoesNotExist()
        compose.onNodeWithText("返回智记").performClick()
    }

    @Test
    fun processRecreationPreservesManualEditorInput() {
        val expense = RootType.EXPENSE
        val categories = listOf(
            CategoryEntity(1, expense, null, "餐饮美食", "food", 0, sortOrder = 1),
            CategoryEntity(11, expense, 1, "三餐正餐", "food", 0, sortOrder = 1),
            CategoryEntity(12, expense, 1, "奶茶咖啡", "coffee", 0, sortOrder = 2)
        )
        val ledger = LedgerEntity(1, "日常账本", "book", 0, isDefault = true)
        val state = TuanJiUiState(
            categories = categories, allCategories = categories, ledgers = listOf(ledger)
        )
        var savedTime: DraftTime? = null
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    TransactionEditorDialog(
                        state = state, editing = null, onCopyAttachment = { null },
                        loadTransaction = { null },
                        observeOffsetTotalForTarget = { _, _ -> flowOf(0L) },
                        onDismiss = {}, onSave = { payload, done -> savedTime = payload.draft.occurredAt; done(true) }
                    )
                }
            }
        }
        compose.onNodeWithText("餐饮美食").performClick()
        compose.onNodeWithText("奶茶咖啡").performClick()
        compose.onNodeWithText("2").performClick()
        compose.onNodeWithText("8").performClick()
        compose.onAllNodes(hasText("28", substring = true))[0].assertIsDisplayed()
        compose.onNodeWithText("今天").performScrollTo().performClick()
        val seconds = compose.onNodeWithTag("editor-time-2")
        seconds.performTextReplacement("60")
        compose.onNodeWithTag("editor-picker-done").assertIsNotEnabled()
        seconds.performTextReplacement("37")
        compose.onNodeWithTag("editor-picker-done").assertIsEnabled().performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText("1")).fetchSemanticsNodes().isNotEmpty() }
        restorationTester.emulateSavedInstanceStateRestore()
        compose.onAllNodes(hasText("28", substring = true))[0].assertIsDisplayed()
        compose.onNode(hasText("奶茶咖啡") and isSelected()).assertExists()
        compose.onNodeWithText("完成").performClick()
        compose.waitUntil(5000) { savedTime != null }
        assertEquals(TimePrecision.SECOND, savedTime?.precision)
        assertEquals(37L, savedTime!!.resolvedEpochMillis() / 1000 % 60)
    }

    @Test
    fun streamingAutoScrollPausesOnSwipeUpAndResumesOnNewUserMessage() {
        val reply = MutableStateFlow<String?>(null)
        val initialMessages = (1..18).map { i ->
            AiChatMessageEntity(
                id = i.toLong(),
                sessionId = 1L,
                role = if (i % 2 == 1) ChatRole.USER else ChatRole.ASSISTANT,
                content = "历史消息 $i\n用于占满多屏高度\n确认滚动位置稳定"
            )
        }
        val messages = mutableStateOf(initialMessages)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, 1f), LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    val voice = rememberChatDictation()
                    Box(Modifier.statusBarsPadding().width(360.dp).height(520.dp)) {
                        AiChatScreen(
                            loadBills = { emptyList() },
                            state = TuanJiUiState(
                                activeSessionId = 1L,
                                activeChatMessages = messages.value,
                                isAiThinking = reply.collectAsState().value != null
                            ),
                            streamingReply = reply,
                            onStopGeneration = { reply.value = null },
                            onSendPrompt = { _, _ -> },
                            onSendDocument = { _, _, _ -> false },
                            onConfirmAiSend = {}, onRejectAiSend = {}, onCancelAiSend = {}, onConsumeRestoredInput = {},
                            onConfirmDraft = { _, _, _ -> }, onConfirmAllDrafts = {}, onUndoDraft = { _, _ -> },
                            onUpdateDraft = { _, _, _ -> }, onStartNewChat = {}, onSelectSession = {}, onDeleteSession = {},
                            onGoBillsTab = {}, onOpenProviderSettings = {}, onOpenHistory = {},
                            voice = voice, onStartVoice = {}
                        )
                    }
                }
            }
        }
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("历史消息 18", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("历史消息 18", substring = true).assertIsDisplayed()

        compose.runOnIdle { reply.value = "流式首段\n第二行\n第三行" }
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("流式首段", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("流式首段", substring = true).assertIsDisplayed()

        repeat(5) {
            compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        }
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("历史消息 1\n", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("历史消息 1\n", substring = true).assertIsDisplayed()

        compose.runOnIdle {
            reply.value = "流式首段\n" + "追加分析内容\n".repeat(12) + "最新流式尾句"
        }
        compose.waitForIdle()
        compose.onNodeWithText("历史消息 1\n", substring = true).assertIsDisplayed()

        compose.runOnIdle {
            reply.value = null
            messages.value = messages.value + AiChatMessageEntity(
                id = 100L, sessionId = 1L, role = ChatRole.USER, content = "刚刚发送的新问题"
            )
        }
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("刚刚发送的新问题")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("刚刚发送的新问题").assertIsDisplayed()

        compose.runOnIdle { reply.value = "恢复自动跟随的新流式回复" }
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasText("恢复自动跟随的新流式回复")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("恢复自动跟随的新流式回复").assertIsDisplayed()
    }

    @Test
    fun wideSidebarDisablesQuickReviewDuringGeneration() {
        val reply = MutableStateFlow<String?>(null)
        val asked = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f), LocalToday provides today) {
                TuanJiTheme(AppThemeId.SUJIAN_SCROLL) {
                    val voice = rememberChatDictation()
                    Box(Modifier.statusBarsPadding().width(840.dp).height(600.dp)) {
                        AiChatScreen(
                            loadBills = { emptyList() },
                            state = TuanJiUiState(isAiThinking = reply.collectAsState().value != null),
                            streamingReply = reply,
                            onStopGeneration = { reply.value = null },
                            onSendPrompt = { prompt, _ -> asked.add(prompt) },
                            onSendDocument = { _, _, _ -> false },
                            onConfirmAiSend = {}, onRejectAiSend = {}, onCancelAiSend = {}, onConsumeRestoredInput = {},
                            onConfirmDraft = { _, _, _ -> }, onConfirmAllDrafts = {}, onUndoDraft = { _, _ -> },
                            onUpdateDraft = { _, _, _ -> }, onStartNewChat = {}, onSelectSession = {}, onDeleteSession = {},
                            onGoBillsTab = {}, onOpenProviderSettings = {}, onOpenHistory = {},
                            voice = voice, onStartVoice = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("本月消费复盘").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("物品与订阅评估").assertIsDisplayed().assertIsEnabled()

        compose.runOnIdle { reply.value = "" }
        compose.onNodeWithText("本月消费复盘").assertIsNotEnabled()
        compose.onNodeWithText("物品与订阅评估").assertIsNotEnabled()
        compose.onNodeWithContentDescription("停止生成").assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()

        compose.onNodeWithText("本月消费复盘").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, asked.size) }
    }

    @Test
    fun appLock_unlocksWithPinAndBackspace() {
        val pin = mutableStateOf("")
        val verified = mutableListOf<String>()
        compose.setContent {
            TuanJiTheme(AppThemeId.XUANTIAN_STAR) {
                Box(Modifier.width(360.dp).height(640.dp).consumeWindowInsets(WindowInsets.systemBars)) {
                    AppLockContent(
                        pin = pin.value,
                        errorMsg = null,
                        lockoutNotice = null,
                        biometricReady = false,
                        onDigit = { if (pin.value.length < 6) pin.value += it },
                        onBackspace = { if (pin.value.isNotEmpty()) pin.value = pin.value.dropLast(1) },
                        onTriggerBiometric = {},
                        onUnlock = {
                            verified.add(pin.value)
                            pin.value = ""
                        }
                    )
                }
            }
        }
        compose.onNodeWithText("输入 4–6 位数字后点击解锁").assertIsDisplayed()
        for (digit in listOf("1", "2", "3", "4", "0", "9")) {
            compose.onNodeWithText(digit).performClick()
        }
        compose.onNodeWithContentDescription("退格").performClick()
        compose.onNodeWithText("6").performClick()
        compose.onNodeWithText("解锁").performClick()
        compose.runOnIdle { assertEquals(listOf("123406"), verified) }
    }

    @Test
    fun onboardingGuide_stepsThroughAnchorsAndFallback() {
        val anchors = mutableStateOf(
            OnboardingAnchors(
                composerBounds = Rect(165f, 420f, 975f, 510f),
                axisBounds = Rect(18f, 195f, 102f, 279f),
                navBounds = Rect(0f, 0f, 120f, 540f)
            )
        )
        var finished = 0
        var skipped = 0
        compose.setContent {
            TuanJiTheme(AppThemeId.QINGBI_GLASS) {
                Box(Modifier.width(680.dp).height(360.dp).consumeWindowInsets(WindowInsets.systemBars)) {
                    OnboardingGuideOverlay(
                        currentTheme = AppThemeId.QINGBI_GLASS,
                        initialNickname = "",
                        onSelectTheme = {},
                        onSaveNickname = {},
                        onFinishToAi = { finished++ },
                        onFinishToImportBackup = {},
                        onSkip = { skipped++ },
                        anchors = anchors.value
                    )
                }
            }
        }
        compose.onNodeWithText("选好了，进入账本").assertIsDisplayed().performClick()
        compose.onNodeWithText("指引 1 / 3 · 智记对话栏").assertIsDisplayed()
        compose.onNodeWithTag("onboarding-spotlight-anchored").assertExists()
        compose.onNodeWithText("下一步").performClick()

        compose.onNodeWithText("指引 2 / 3 · 中轴主题图案").assertIsDisplayed()
        compose.onNodeWithTag("onboarding-spotlight-anchored").assertExists()
        compose.onNodeWithText("下一步").performClick()

        compose.onNodeWithText("指引 3 / 3 · 五栏切换与导入").assertIsDisplayed()
        compose.onNodeWithText("导入历史账单").assertIsDisplayed()
        compose.onNodeWithText("开始记账").performClick()
        compose.runOnIdle { assertEquals(1, finished) }

        compose.runOnIdle { anchors.value = OnboardingAnchors() }
        compose.onNodeWithTag("onboarding-spotlight-fallback").assertExists()
        compose.onNodeWithText("跳过引导").performClick()
        compose.runOnIdle { assertEquals(1, skipped) }
    }

    @Test
    fun emptyChatWelcome_manualAddPillOpensManualWithoutWritingFakeBill() {
        val sentPrompts = mutableListOf<String>()
        var manualOpens = 0
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, 1f), LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    val voice = rememberChatDictation()
                    Box(Modifier.width(360.dp).height(640.dp)) {
                        AiChatScreen(
                            loadBills = { emptyList() },
                            state = TuanJiUiState(),
                            streamingReply = MutableStateFlow(null),
                            onStopGeneration = {},
                            onSendPrompt = { p, _ -> sentPrompts.add(p) },
                            onSendDocument = { _, _, _ -> false },
                            onConfirmAiSend = {}, onRejectAiSend = {}, onCancelAiSend = {}, onConsumeRestoredInput = {},
                            onConfirmDraft = { _, _, _ -> }, onConfirmAllDrafts = {}, onUndoDraft = { _, _ -> },
                            onUpdateDraft = { _, _, _ -> }, onStartNewChat = {}, onSelectSession = {}, onDeleteSession = {},
                            onGoBillsTab = {}, onOpenProviderSettings = {}, onOpenHistory = {},
                            onQuickAddManual = { manualOpens++ },
                            voice = voice, onStartVoice = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("记一笔").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertEquals(1, manualOpens)
            assertTrue("点击空库「记一笔」不应直接发送虚构记账文本", sentPrompts.isEmpty())
        }
        val input = compose.onNodeWithContentDescription("记一笔，或问账目")
        val narrow = input.fetchSemanticsNode().boundsInRoot.width
        val text = "盘点日\t微信\t支付宝\n2026-11-20\t120.50\t15.20"
        input.performTextReplacement(text)
        compose.onNodeWithContentDescription("展开编辑").assertIsDisplayed()
        assertTrue(input.fetchSemanticsNode().boundsInRoot.width > narrow)
        compose.onNodeWithContentDescription("发送").assertIsDisplayed()
    }

    @Test
    fun settingsSwitchRow_mergesSwitchSemanticsAndReduceMotionRendersCleanly() {
        var blockShot = false
        val reduceMotion = mutableStateOf(true)
        val theme = mutableStateOf(AppThemeId.XUANTIAN_STAR)
        compose.setContent {
            CompositionLocalProvider(LocalReduceMotion provides reduceMotion.value) {
                TuanJiTheme(theme.value) {
                    Column(Modifier.width(360.dp).height(640.dp)) {
                        SettingsSwitchRow(
                            title = "防截屏",
                            subtitle = "禁止系统截屏与录屏",
                            checked = blockShot,
                            onCheckedChange = { blockShot = it }
                        )
                        CenterAxisDestination(
                            isSelected = true,
                            isPressed = false,
                            navBarStyle = LocalTuanJiDesign.current.navBarStyle
                        )
                        val ext = LocalTuanJiColors.current
                        ThemeCategoryPrimaryChart(
                            chartStyle = LocalTuanJiDesign.current.chartStyle,
                            slices = listOf(
                                CategorySlice(
                                    categoryId = 1L, name = "餐饮美食", iconKey = "cat_food",
                                    colorHex = 0xFF297463L, totalCents = 12000L, count = 2
                                )
                            ),
                            breakdownTotal = 12000L,
                            netBreakdownTotal = 12000L,
                            rootLabel = "支出",
                            palette = ext.chartPalette,
                            goldAccent = ext.goldAccent,
                            cardBorder = ext.cardBorder
                        )
                    }
                }
            }
        }
        val switchNode = compose.onNode(hasText("防截屏") and isToggleable())
        switchNode.assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertTrue(blockShot) }

        compose.onNodeWithTag("center-axis-static").assertExists()
        compose.onNodeWithTag("star-mandala-static").assertExists()
        compose.onNodeWithTag("center-axis-animating").assertDoesNotExist()
        compose.onNodeWithTag("star-mandala-animating").assertDoesNotExist()

        compose.runOnIdle { reduceMotion.value = false }
        compose.onNodeWithTag("center-axis-animating").assertExists()
        compose.onNodeWithTag("star-mandala-animating").assertExists()
        compose.runOnIdle { theme.value = AppThemeId.SUJIAN_SCROLL }
        compose.onNodeWithTag("center-axis-static").assertExists()
        compose.onNodeWithTag("center-axis-animating").assertDoesNotExist()
    }

    @Test
    fun documentPreviewConfirming_locksBackPressAndClosesOnReturn() {
        val showPreview = mutableStateOf(true)
        var confirmed = 0
        var closed = 0
        val provider = AiProviderEntity(
            id = 1L, name = "测试服务商",
            category = AiProviderCategory.CUSTOM, protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://127.0.0.1/v1", apiKey = "sk-synthetic-test",
            modelId = "test-model", isActive = true, isEnabled = true
        )
        val doc = BillDocument(name = "synthetic_statement.csv", text = "2026-12-26,午餐,28.00")
        compose.setContent {
            TuanJiTheme(AppThemeId.XUANTIAN_STAR) {
                if (showPreview.value) {
                    DocumentPreview(
                        document = doc,
                        instruction = "整理账单",
                        state = TuanJiUiState(aiProviders = listOf(provider), localLedgerHarnessEnabled = true),
                        confirming = true,
                        onClose = { closed++; showPreview.value = false },
                        onConfirm = { confirmed++; showPreview.value = false }
                    )
                }
            }
        }
        compose.onNodeWithText("synthetic_statement.csv").assertIsDisplayed()
        compose.onNodeWithText("确认发送").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("返回修改").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        Espresso.pressBackUnconditionally()
        compose.waitForIdle()
        compose.onNodeWithText("确认发送").assertIsDisplayed()
        assertEquals(0, closed)
        assertEquals(0, confirmed)
        compose.onNodeWithText("返回修改").performClick()
        compose.runOnIdle {
            assertEquals(1, closed)
            assertEquals(0, confirmed)
        }
    }

    @Test
    fun restoreDialogLocksBackPressAndSnackbarDismisses() {
        val showRestoreDialog = mutableStateOf(true)
        val password = mutableStateOf("")
        var cancelled = 0

        compose.setContent {
            val snackHost = remember { SnackbarHostState() }
            LaunchedEffect(showRestoreDialog.value) {
                snackHost.currentSnackbarData?.dismiss()
                if (!showRestoreDialog.value) {
                    snackHost.showSnackbar(
                        message = "已移入回收站",
                        actionLabel = "撤销",
                        withDismissAction = true,
                        duration = SnackbarDuration.Indefinite
                    )
                }
            }
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                val ext = LocalTuanJiColors.current
                Scaffold(
                    snackbarHost = { TuanJiSnackbarHost(snackHost) },
                    containerColor = MaterialTheme.colorScheme.background,
                    modifier = Modifier.width(360.dp).height(640.dp)
                ) { inner ->
                    Column(
                        modifier = Modifier.fillMaxSize().padding(inner).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TuanJiProgressBar(progress = { 0.86f }, color = ext.warningColor, height = 8.dp)
                        Text("不计收支：¥120.00", color = ext.excludedColor)
                    }
                }
                if (showRestoreDialog.value) {
                    RestoreBackupConfirmDialog(
                        restorePassword = password.value,
                        onPasswordChange = { password.value = it },
                        restoreError = null,
                        restoreInProgress = false,
                        onConfirm = {},
                        onCancel = { cancelled++; showRestoreDialog.value = false }
                    )
                }
            }
        }

        compose.onNodeWithText("恢复备份数据？").assertIsDisplayed()
        val inst = InstrumentationRegistry.getInstrumentation()
        val metrics = inst.targetContext.resources.displayMetrics
        val outsideY = (metrics.heightPixels * 0.14f).coerceAtLeast(240f)
        val downAt = SystemClock.uptimeMillis()
        inst.sendPointerSync(MotionEvent.obtain(downAt, downAt, MotionEvent.ACTION_DOWN, 24f, outsideY, 0))
        inst.sendPointerSync(MotionEvent.obtain(downAt, downAt + 40L, MotionEvent.ACTION_UP, 24f, outsideY, 0))
        compose.waitForIdle()
        compose.onNodeWithText("确认恢复").assertIsDisplayed()
        assertEquals(0, cancelled)

        Espresso.pressBackUnconditionally()
        compose.waitForIdle()
        compose.onNodeWithText("确认恢复").assertIsDisplayed()
        assertEquals(0, cancelled)

        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(1, cancelled) }
        compose.onNodeWithText("已移入回收站").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭提示").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("已移入回收站").assertDoesNotExist()
    }

    @Test
    fun editorGripDismissesOnlyOnDownwardDragOrAccessibilityAction() {
        var dismissed = 0
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    TransactionEditorDialog(
                        state = TuanJiUiState(), editing = null, onCopyAttachment = { null }, loadTransaction = { null },
                        observeOffsetTotalForTarget = { _, _ -> flowOf(0L) },
                        onDismiss = { dismissed++ }, onSave = { _, _ -> error("不应保存") }
                    )
                }
            }
        }
        val handle = compose.onNodeWithContentDescription("下拉关闭记账面板")
        handle.assertHeightIsAtLeast(48.dp)
        handle.performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, dismissed) }
        restoration.emulateSavedInstanceStateRestore()
        handle.performTouchInput { swipe(center, center.copy(y = height * 3f)) }
        compose.runOnIdle { assertEquals(1, dismissed) }
        handle.performSemanticsAction(SemanticsActions.Dismiss)
        compose.runOnIdle { assertEquals(2, dismissed) }
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.runOnIdle { assertEquals(3, dismissed) }
        compose.onNodeWithText("1").performClick()
        restoration.emulateSavedInstanceStateRestore()
        handle.performTouchInput { swipe(center, center.copy(y = height * 3f)) }
        compose.onNodeWithText("放弃未保存的内容？").assertIsDisplayed()
        compose.runOnIdle { assertEquals(3, dismissed) }
    }

    @Test
    fun negativeWorthAndWhitelistSearch_keepReadingsAndClearAction() {
        val search = mutableStateOf(false)
        val periods = listOf(2L, 1L).map { id ->
            SnapshotPeriodWithEntries(
                AssetSnapshotPeriodEntity(id, "第${id}期", 1707000000000L + id * 86400000L),
                listOf(
                    AssetSnapshotEntryEntity(
                        periodId = id, accountId = 1L, accountNameSnapshot = "合成账户",
                        groupTypeSnapshot = AccountGroupType.CREDIT, iconKeySnapshot = "card_credit",
                        colorHexSnapshot = 0L, balanceCents = 1850L * id, isLiability = true
                    )
                )
            )
        }
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Surface(Modifier.width(360.dp).height(800.dp)) {
                        if (search.value) {
                            CaptureAppWhitelistPage("选择应用", setOf("test.synthetic"), { _, _ -> }, {})
                        } else {
                            AssetTrendAndReconDialog(
                                TuanJiUiState(snapshotPeriods = periods), 2L, false,
                                {}, {}, {}, {}, {}, { _, _ -> emptyList() }
                            )
                        }
                    }
                }
            }
        }
        val description = (1L..2L).joinToString("。") {
            "第${it}期，资产${FormatUtils.formatYuan(0)}，负债${FormatUtils.formatYuan(1850 * it)}，净资产${FormatUtils.formatYuan(-1850 * it)}"
        }
        compose.onNodeWithContentDescription(description).assertIsDisplayed()

        compose.runOnIdle { search.value = true }
        compose.onNode(hasSetTextAction()).performTextReplacement("synthetic-no-result")
        compose.waitUntil(5000) { compose.onAllNodes(hasText("没有匹配的应用")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("没有匹配的应用").assertIsDisplayed()
        compose.onNodeWithContentDescription("清除搜索").performClick()
        compose.onNodeWithText("test.synthetic").assertExists()
    }

    @Test
    fun attachmentPreviewZoomAndReturn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photo = File(context.cacheDir, "receipt-sample.webp")
        context.resources.openRawResource(R.drawable.qinghuan_mascot).use { source ->
            photo.outputStream().use { source.copyTo(it) }
        }
        compose.setContent {
            TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                Surface(Modifier.width(360.dp).height(640.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        BillAttachment(photo.path, "附件照片", Modifier.size(96.dp))
                    }
                }
            }
        }
        compose.waitForIdle()
        val thumbnail = compose.onNodeWithContentDescription("附件照片")
        thumbnail.performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("图片预览")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("图片预览").performTouchInput { doubleClick() }
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "缩放 250%")).assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭图片预览").performClick()
        thumbnail.assertIsDisplayed()
    }

    @Test
    fun habitDeletionAndSearchableRuleTargets() {
        val platforms = listOf(PlatformEntity(12, "微信/支付宝直转", "plat_direct", 0))
        val categories = (1L..60L).map {
            CategoryEntity(it, RootType.EXPENSE, null, "餐饮$it", "food", 0)
        }
        val state = TuanJiUiState(
            categories = categories, allCategories = categories,
            platforms = platforms, allPlatforms = platforms,
            memoryAliases = listOf(
                AliasEntry(15, alias = "小店", aliasKey = "小店", targetMerchant = "街角小店", targetMerchantKey = "街角小店")
            ),
            allLedgers = listOf(LedgerEntity(1, "日常", "book", 0)),
            memoryEvidence = listOf(
                EvidenceRecord(
                    "synthetic", MemoryField.PLATFORM, 1, "EXPENSE", "王五", "支付宝直转", 12,
                    System.currentTimeMillis(), LocalDate.now(), EvidenceOrigin.USER_CORRECTION
                )
            ),
            memoryRules = listOf(PreferenceRule(16, field = MemoryField.CATEGORY, targetValue = 12))
        )
        val removed = mutableListOf<Long>()
        compose.setContent {
            CompositionLocalProvider(LocalToday provides today) {
                TuanJiTheme(AppThemeId.YUNXIU_JADE) {
                    Surface(Modifier.width(360.dp).height(840.dp)) {
                        HabitMemoryDialog(
                            state, {}, {}, { _, _ -> }, { removed.add(it) }, {},
                            { _, _ -> }, { removed.add(it) }, {}, {}, {}
                        )
                    }
                }
            }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("你已纠正，下次自动带出"))
        compose.onNode(hasText("支付宝直转 · 王五", substring = true)).assertIsDisplayed()
        for ((label, expected) in listOf("删除别名" to 15L, "删除规则" to 16L)) {
            list.performScrollToNode(hasContentDescription(label))
            val action = compose.onNodeWithContentDescription(label)
            action.performClick()
            compose.onNodeWithText("取消").performClick()
            compose.runOnIdle { assertTrue(removed.isEmpty()) }
            action.performClick()
            compose.onNodeWithText("确认删除").performClick()
            compose.runOnIdle { assertEquals(listOf(expected), removed); removed.clear() }
        }
        list.performScrollToNode(hasText("添加规则"))
        compose.onNodeWithText("添加规则").performClick()
        val target = hasText("目标分类", substring = true)
        list.performScrollToNode(target)
        compose.onNode(target).performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("餐饮60")
        compose.onNodeWithText("支出 · 餐饮60").performClick()
        compose.onNodeWithText("目标分类 · 支出 · 餐饮60").assertIsDisplayed()
    }
}

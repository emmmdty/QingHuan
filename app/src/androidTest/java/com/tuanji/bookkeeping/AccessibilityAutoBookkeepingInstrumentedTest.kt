package com.tuanji.bookkeeping

import android.view.accessibility.AccessibilityEvent
import com.tuanji.bookkeeping.accessibility.AccessibilityBookkeepingService
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawable
import java.io.File
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.accessibility.ReceiptBackgroundDrawable
import com.tuanji.bookkeeping.accessibility.ReceiptOverlayController
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.widget.QuickBookkeepingWidgetProvider
import com.tuanji.bookkeeping.widget.SystemTouchpointTheme
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.domain.AccessibilityAiClassification
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.PendingCategoryIds
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.domain.toDraftRootType
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCaptureParser
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationSnapshot
import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.MemoryField
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.EvidenceOrigin
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.engine.memory.LearningOptions
import com.tuanji.bookkeeping.data.local.PendingCategories
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.repository.BookkeepingRepository
import com.tuanji.bookkeeping.data.repository.captureScene
import com.tuanji.bookkeeping.data.repository.NOTIFICATION_NOTE
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityScreenTriggerPolicy
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPageSnapshot
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPaymentParser
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 无障碍自动记账数据层：内存库验证直接入账、AI 分类校验/回退、待分类与幂等去重。 */
@RunWith(AndroidJUnit4::class)
class AccessibilityAutoBookkeepingInstrumentedTest {

    @Test
    fun receiptEditRequiresCurrentOneTimeRequest() {
        val old = Intent()
        val current = Intent()
        ReceiptOverlayController.requestEdit(old, 1L)
        ReceiptOverlayController.requestEdit(current, 2L)
        val external = Intent(current.action).putExtra("extra_accessibility_transaction_id", 2L)
        assertTrue(ReceiptOverlayController.consumeEdit(external) == null)
        assertTrue(ReceiptOverlayController.consumeEdit(old) == null)
        assertEquals(2L, ReceiptOverlayController.consumeEdit(Intent(current)))
        assertTrue(ReceiptOverlayController.consumeEdit(current) == null)
    }

    private fun runWithRepo(block: suspend (TuanJiDatabase, BookkeepingRepository) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TuanJiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = BookkeepingRepository(context, db)
        try {
            runBlocking {
                repo.ensureSeeded()
                block(db, repo)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun receiptUndoDoesNotTeachOrRebookAfterReopen() = runWithRepo { db, repo ->
        val sample = parseSample()
        val before = db.memoryDao().getAllEvidence()
        val saved = repo.saveAccessibilityPayment(sample)
        val tx = requireNotNull(db.transactionDao().getById(saved.transactionId))
        assertEquals(before, db.memoryDao().getAllEvidence())
        repo.deleteTransaction(tx)
        val reopened = BookkeepingRepository(ApplicationProvider.getApplicationContext<Context>(), db)
        assertTrue(reopened.saveAccessibilityPayment(sample).duplicate)
        assertEquals(0, db.transactionDao().count())
        assertEquals(before, db.memoryDao().getAllEvidence())
    }

    @Test
    fun receiptEditChangesCategoryAndReplayPreservesCorrection() = runWithRepo { db, repo ->
        val sample = parseSample()
        val saved = repo.saveAccessibilityPayment(sample)
        var editId: Long? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val view = LayoutInflater.from(context).inflate(R.layout.view_accessibility_receipt, FrameLayout(context), false)
            ReceiptOverlayController.bindReceiptActions(view, saved.transactionId, { editId = it }, { error("unexpected undo") }) { true }
            view.findViewById<View>(R.id.accessibility_receipt_btn_edit).performClick()
        }
        val tx = requireNotNull(db.transactionDao().getById(requireNotNull(editId)))
        val corrected = db.categoryDao().getAllCategories().first {
            it.rootType == tx.rootType && it.id != tx.categoryId && !it.isArchived && it.parentId != null
        }
        val ledgers = repo.getLedgerIdsForTransaction(tx.id)
        val edit = TransactionDraftFactory.fromAccessibility(
            sample, tx.rootType.toDraftRootType(), corrected.id, ledgers,
            tx.platformId, tx.paymentAccountId, tx.merchant, tx.note, tx.createdByAi, tx.createdAtMillis
        ).copy(source = DraftSource.MANUAL, existingTransactionId = tx.id, stableId = tx.stableId)
        val options = LearningOptions(origin = EvidenceOrigin.USER_ACTIVE, remember = false)
        assertEquals(tx.id, repo.saveDraft(edit, options))
        assertTrue(repo.saveAccessibilityPayment(sample).duplicate)
        val updated = requireNotNull(db.transactionDao().getById(tx.id))
        assertEquals(corrected.id, updated.categoryId)
        assertEquals(tx.stableId, updated.stableId)
        assertEquals(tx.sourceDraftId, updated.sourceDraftId)
        assertEquals(ledgers, repo.getLedgerIdsForTransaction(tx.id))
        assertEquals(1, db.transactionDao().count())
        assertTrue(db.memoryDao().getAllEvidence().isEmpty())
    }

    @Test
    fun receiptButtonsRouteOnceAndIgnoreReplacedReceipt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val edits = mutableListOf<Long>()
            val undos = mutableListOf<Long>()
            var current = 2L
            fun receipt(id: Long): View {
                val view = LayoutInflater.from(context).inflate(R.layout.view_accessibility_receipt, FrameLayout(context), false)
                ReceiptOverlayController.bindReceiptActions(view, id, { edits.add(it) }, { undos.add(it) }) { id == current }
                return view
            }
            receipt(1L).performClick()
            val second = receipt(2L)
            second.findViewById<View>(R.id.accessibility_receipt_btn_edit).performClick()
            second.findViewById<View>(R.id.accessibility_receipt_btn_undo).performClick()
            current = 3L
            val third = receipt(3L)
            third.findViewById<View>(R.id.accessibility_receipt_btn_undo).performClick()
            third.performClick()
            assertEquals(listOf(2L), edits)
            assertEquals(listOf(3L), undos)
        }
    }

    @Test
    fun simultaneousCallbacksProduceOneReceiptAndOneTransaction() = runWithRepo { db, repo ->
        val sample = parseSample()
        val results = coroutineScope {
            List(8) { async { repo.saveAccessibilityPayment(sample) } }.awaitAll()
        }
        assertEquals(1, results.count { !it.duplicate })
        assertEquals(1, results.map { it.transactionId }.distinct().size)
        assertEquals(1, db.transactionDao().count())
        assertTrue(db.memoryDao().getAllEvidence().isEmpty())
    }

    @Test
    fun sameOrderAccessibilityAndNotificationConcurrentConfirm_producesSingleTransactionInBothOrders() {
        fun verifyOrder(notificationFirst: Boolean) = runWithRepo { db, repo ->
            val t0 = 1_800_000_000_000L
            val orderRef = "QH20261225001"
            val a11y = parseSample(merchant = "瑞幸咖啡", orderRef = orderRef, amountText = "¥18.50", at = t0)
            val notifParsed = NotificationCaptureParser.parse(
                snapshot = NotificationSnapshot(
                    packageName = "com.eg.android.AlipayGphone",
                    appLabel = "支付宝",
                    title = "支付宝",
                    text = "向瑞幸咖啡付款18.50元，订单号：$orderRef",
                    postedAtMillis = t0 + 2_000L
                ),
                policy = NotificationCapturePolicy(true, setOf("com.eg.android.AlipayGphone"))
            ).draft!!
            val catalog = DraftCatalog(
                categories = db.categoryDao().getAllCategories(),
                ledgers = db.ledgerDao().getAllLedgers(),
                platforms = db.platformDao().getAllPlatforms(),
                paymentAccounts = db.paymentAccountDao().getAllAccounts(),
                people = db.personDao().getAllPeople()
            )
            val reviewDraft = ReviewDraft(
                id = notifParsed.draftId,
                source = DraftSource.NOTIFICATION,
                title = notifParsed.appLabel,
                sourcePackage = notifParsed.packageName,
                sourceAppLabel = notifParsed.appLabel,
                occurredAtMillis = notifParsed.occurredAtMillis,
                amountCents = notifParsed.amountCents,
                direction = notifParsed.direction,
                merchant = notifParsed.merchant,
                categoryName = PendingCategories.NAME,
                note = "通知解析草稿（仅解析字段，原文未保存）",
                orderRef = notifParsed.orderRef,
                dedupKey = notifParsed.dedupKey,
                status = ReviewDraftStatus.PENDING
            )
            val txDraft = TransactionDraftFactory.fromReview(reviewDraft, catalog)
            val beforeEvidence = db.memoryDao().getAllEvidence()

            // 先测试串行顺序（保证先入账路径），再并发冲刷另一路径与重复回调
            val outcomes: List<Pair<Long, Boolean>> = coroutineScope {
                val first = if (notificationFirst) {
                    repo.saveConfirmedReviewDraft(
                        draft = txDraft,
                        orderRef = reviewDraft.orderRef,
                        learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
                    )
                } else {
                    val saved = repo.saveAccessibilityPayment(a11y)
                    saved.transactionId to saved.duplicate
                }
                val burst = buildList {
                    repeat(8) {
                        add(async {
                            val saved = repo.saveAccessibilityPayment(a11y)
                            saved.transactionId to saved.duplicate
                        })
                    }
                    repeat(3) {
                        add(async {
                            repo.saveConfirmedReviewDraft(
                                draft = txDraft,
                                orderRef = reviewDraft.orderRef,
                                learning = LearningOptions(origin = EvidenceOrigin.MODEL_BACKFILL)
                            )
                        })
                    }
                }.awaitAll()
                listOf(first) + burst
            }

            assertEquals(1, outcomes.count { !it.second })
            assertEquals(1, outcomes.map { it.first }.distinct().size)
            assertEquals(1, db.transactionDao().count())
            assertEquals(beforeEvidence, db.memoryDao().getAllEvidence())
        }

        verifyOrder(notificationFirst = false)
        verifyOrder(notificationFirst = true)
    }

    @Test
    fun serviceConsumesOneResultEventOnlyInItsUnlockedWindow() {
        val service = AccessibilityBookkeepingService()
        val pkg = "com.tencent.mm"
        val policy = AccessibilityCapturePolicy(true, setOf(pkg))
        val result = listOf("支付成功", "¥15.00", "账单详情")
        fun send(cls: String?, lines: List<String> = result, id: Int = 8, locked: Boolean = false,
                 password: Boolean = false, source: String = pkg, active: Int? = id): Boolean {
            val event = AccessibilityEvent(if (cls == null) AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            event.packageName = source
            event.className = cls
            event.isPassword = password
            event.text.addAll(lines)
            return service.acceptWindowEvent(event, source, id, policy, locked) { active }
        }
        fun consume(id: Int = 8) = service.takeWechatTexts(id, policy, emptyList(), false)
        fun accepted() = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot(pkg, "", consume().orEmpty(), 123456L), policy
        ).accepted
        assertFalse(send(null))
        assertTrue(send("WalletPaidOrderUI"))
        assertFalse(send("android.widget.FrameLayout", id = 7, active = 8))
        assertTrue(accepted())
        assertFalse(accepted())
        assertTrue(send(null))
        assertFalse(send("android.widget.FrameLayout", id = 9))
        assertFalse(accepted())
        assertTrue(send("WalletPaidOrderUI", emptyList()))
        assertFalse(send(null, id = 9))
        assertFalse(send(null, password = true))
        assertFalse(send(null, locked = true))
        assertFalse(accepted())
        assertTrue(send(null))
        assertEquals(null, consume(9))
        assertFalse(accepted())
        assertTrue(send(null, listOf("支付成功")))
        assertTrue(send(null, listOf("¥15.00")))
        assertFalse(accepted())
        for (cls in listOf("ChattingUI", "LauncherUI", "ScanUI", "WalletPayPwdUI", "WalletBillDetailUI")) {
            assertTrue(send("WalletPaidOrderUI"))
            assertFalse(send(cls))
            assertFalse(accepted())
        }
        assertTrue(send("WalletPaidOrderUI"))
        assertFalse(send("WalletPaidOrderUI", source = "other.app"))
        assertFalse(accepted())
        assertTrue(send("WalletPaidOrderUI", listOf("支付成功", "¥15.00", "查看交易详情")))
        assertTrue(accepted())
        for (lines in listOf(listOf("交易详情") + result, result + "全部账单", result + "退款成功", result + "待付款")) {
            assertTrue(send(null, lines))
            assertFalse(accepted())
        }
    }

    @Test
    fun bankSuffixMustMatchExactlyWhenPresent() = runWithRepo { db, repo ->
        val dao = db.paymentAccountDao()
        val card = dao.getAllAccounts().single { it.name == "招商银行储蓄卡" }
        val draft = ReviewDraft("notif_card", DraftSource.NOTIFICATION, occurredAtMillis = 1234567L, amountCents = 100)
        suspend fun match(suffix: String) = repo.prefillNotification(draft, null, card.name + suffix).paymentAccountName
        assertEquals(card.name, match(""))
        assertEquals("", match("(9999)"))
        dao.update(card.copy(lastFour = "8123"))
        assertEquals(card.name, match("(8123)"))
        assertEquals("", match("(9999)"))
    }

    @Test
    fun mixedPrecisionReconcilesBothWaysAndRefinesOnlyIdentity() = runWithRepo { db, repo ->
        val pkg = "com.eg.android.AlipayGphone"
        val catalog = DraftCatalog(db.categoryDao().getAllCategories(), db.ledgerDao().getAllLedgers(),
            emptyList(), emptyList(), emptyList())
        fun page(time: String) = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot(pkg, "支付宝", listOf("支付成功", "¥18.50", "收款方 瑞幸咖啡",
                "支付时间 2026-12-28 $time"), 123456L), AccessibilityCapturePolicy(true, setOf(pkg))
        ).draft!!
        suspend fun notice(time: String): Long {
            val n = NotificationCaptureParser.parse(
                NotificationSnapshot(packageName = pkg, title = "支付宝", postedAtMillis = 123456L,
                    text = "向瑞幸咖啡付款18.50元，支付时间 2026-12-28 $time"),
                NotificationCapturePolicy(true, setOf(pkg))
            ).draft!!
            val review = ReviewDraft(n.draftId, DraftSource.NOTIFICATION, occurredAtMillis = n.occurredAtMillis,
                paymentTimeMillis = n.paymentTimeMillis, paymentMinuteOnly = n.paymentMinuteOnly,
                amountCents = n.amountCents, merchant = n.merchant)
            return repo.saveConfirmedReviewDraft(TransactionDraftFactory.fromReview(review, catalog),
                null, review.confirmationLearning()).first
        }
        val id = notice("18:20")
        assertTrue(db.transactionDao().getById(id)!!.paymentMinuteOnly)
        val precise = page("18:20:31")
        assertEquals(id, repo.saveAccessibilityPayment(precise).transactionId)
        val updated = db.transactionDao().getById(id)!!
        assertEquals(precise.occurredAtMillis, updated.paymentTimeMillis)
        assertFalse(updated.paymentMinuteOnly)
        assertFalse(repo.saveAccessibilityPayment(page("18:20:00")).duplicate)
        val next = repo.saveAccessibilityPayment(page("18:21:59"))
        assertEquals(next.transactionId, notice("18:21"))
        assertFalse(repo.saveAccessibilityPayment(page("18:22")).duplicate)
        assertEquals(4, db.transactionDao().count())
    }

    @Test
    fun wechatEventAndNotificationRaceThenReopenDatabase() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "capture-reopen-test.db"
        val pkg = "com.tencent.mm"
        val policy = AccessibilityCapturePolicy(true, setOf(pkg))
        fun event(second: Int, visit: String, order: String = "") = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot(pkg, "微信", AccessibilityScreenTriggerPolicy.wechatResultTexts(
                "com.tencent.mm.plugin.wallet_core.ui.WalletPaidOrderUI", policy, emptyList(),
                listOf("微信支付", "支付成功", "￥", "19.80", "收款方", "示例书店", "付款方式",
                    "招商银行储蓄卡(8123)", "支付时间", "2026-12-28 16:20:$second", order, "完成")
            ), 1_900_000_000_123L), policy, dedupSalt = visit
        ).draft!!
        suspend fun openLedger(block: suspend (TuanJiDatabase) -> Unit) {
            val db = Room.databaseBuilder(context, TuanJiDatabase::class.java, name).build()
            try { block(db) } finally { db.close() }
        }
        val first = event(31, "first")
        try {
            openLedger { db ->
                val repo = BookkeepingRepository(context, db)
                repo.ensureSeeded()
                val catalog = DraftCatalog(
                    categories = db.categoryDao().getAllCategories(), ledgers = db.ledgerDao().getAllLedgers(),
                    platforms = db.platformDao().getAllPlatforms(), paymentAccounts = db.paymentAccountDao().getAllAccounts(),
                    people = emptyList()
                )
                val card = catalog.paymentAccounts.single { it.name == "招商银行储蓄卡" }
                db.paymentAccountDao().update(card.copy(lastFour = "8123"))
                val notice = repo.prefillNotification(ReviewDraft(
                    id = "notif_race", source = DraftSource.NOTIFICATION, sourcePackage = pkg,
                    occurredAtMillis = first.occurredAtMillis + 2100, merchant = "示例书店", amountCents = 1980
                ), null, first.paymentMethod)
                val saved = coroutineScope {
                    listOf(
                        async { repo.saveAccessibilityPayment(first).transactionId },
                        async { repo.saveConfirmedReviewDraft(TransactionDraftFactory.fromReview(notice, catalog),
                            null, notice.confirmationLearning()).first }
                    ).awaitAll()
                }
                assertEquals(1, saved.distinct().size)
                val tx = db.transactionDao().getById(saved.first())!!
                assertEquals("", tx.note)
                assertEquals("微信", tx.captureScene)
                assertEquals(first.occurredAtMillis, tx.paymentTimeMillis)
                assertEquals(catalog.paymentAccounts.single { it.name == "招商银行储蓄卡" }.id, tx.paymentAccountId)
            }
            openLedger { db ->
                val repo = BookkeepingRepository(context, db)
                assertTrue(repo.saveAccessibilityPayment(event(31, "restart")).duplicate)
                assertFalse(repo.saveAccessibilityPayment(event(32, "restart")).duplicate)
                assertFalse(repo.saveAccessibilityPayment(event(33, "visit", "订单号 QH202612280001"), aiUsed = true).duplicate)
                assertFalse(repo.saveAccessibilityPayment(event(33, "visit", "订单号 QH202612280002"), aiUsed = true).duplicate)
                assertEquals(4, db.transactionDao().count())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun missingMerchantMayLoadLaterButMissingTimeExpires() = runWithRepo { db, repo ->
        val pkg = "com.tencent.mm"
        fun result(ms: Long, shop: String) = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot(pkg, "微信", listOf("支付成功", "¥25.70", shop), ms),
            AccessibilityCapturePolicy(true, setOf(pkg)), dedupSalt = ms.toString()
        ).draft!!
        val time = 1_800_000_050_123L
        val first = repo.saveAccessibilityPayment(result(time, ""))
        assertEquals(time, db.transactionDao().getById(first.transactionId)?.occurredAtMillis)
        assertTrue(repo.saveAccessibilityPayment(result(time + 800, "收款方 小店")).duplicate)
        assertFalse(repo.saveAccessibilityPayment(result(time + 120000, "收款方 小店")).duplicate)
        assertEquals(2, db.transactionDao().count())
    }

    private fun parseSample(
        merchant: String = "瑞幸咖啡",
        orderRef: String = "ORD-A11Y-0001",
        amountText: String = "¥28.50",
        at: Long = 1_800_000_000_000L
    ) = AccessibilityPaymentParser.parse(
        snapshot = AccessibilityPageSnapshot(
            packageName = "com.eg.android.AlipayGphone",
            appLabel = "支付宝",
            visibleTexts = listOf("支付成功", amountText, "收款方 $merchant", "订单号 $orderRef", "完成"),
            capturedAtMillis = at
        ),
        policy = AccessibilityCapturePolicy(
            enabled = true,
            allowedPackages = setOf("com.eg.android.AlipayGphone")
        ),
        nowMillis = at
    ).draft!!

    @Test
    fun autoPost_savesDirectlyWithAiCategory_andIsIdempotent() = runWithRepo { db, repo ->
        val parsed = parseSample()
        val saved = repo.saveAccessibilityPayment(
            parsed = parsed,
            ai = AccessibilityAiClassification(rootType = "EXPENSE", categoryName = "奶茶咖啡", merchant = ""),
            aiUsed = true,
            nowMillis = parsed.occurredAtMillis
        )
        assertFalse(saved.duplicate)
        assertEquals(2850L, saved.amountCents)
        assertEquals("瑞幸咖啡", saved.merchant)
        assertEquals("奶茶咖啡", saved.categoryName)
        assertEquals(1, db.transactionDao().count())
        val tx = db.transactionDao().getById(saved.transactionId)!!
        assertEquals(parsed.draftId, tx.sourceDraftId)
        assertTrue(tx.createdByAi)
        val expectedCat = db.categoryDao().getAllCategories().first { it.name == "奶茶咖啡" }
        assertEquals(expectedCat.id, tx.categoryId)
        assertEquals(expectedCat.id, saved.transactionId.let { db.transactionDao().getById(it)!!.categoryId })

        // 同一无障碍来源重复触发：直接返回原交易，不重复入账/弹小票
        assertEquals(saved.transactionId, repo.findAccessibilityTransactionId(parsed.draftId))
        val duplicate = repo.saveAccessibilityPayment(parsed, null, aiUsed = false)
        assertTrue(duplicate.duplicate)
        assertEquals(saved.transactionId, duplicate.transactionId)
        assertEquals(1, db.transactionDao().count())
    }

    @Test
    fun correctedAccessibilityCategory_winsOverNextAiGuess() = runWithRepo { db, repo ->
        val pkg = "com.eg.android.AlipayGphone"
        val now = System.currentTimeMillis()
        val guess = AccessibilityAiClassification("EXPENSE", "奶茶咖啡", "模型误读")
        val categories = db.categoryDao().getAllCategories().associateBy { it.name }
        val platforms = db.platformDao().getAllPlatforms().associateBy { it.name }
        val account = db.paymentAccountDao().getAllAccounts().first { !it.isArchived }
        val shop = platforms.getValue("线下门店")
        fun payment(n: Int) = AccessibilityPaymentParser.parse(
            AccessibilityPageSnapshot(
                packageName = pkg, appLabel = "支付宝",
                visibleTexts = listOf("回首页", "支付成功", "王五", "￥1.0$n", "交易方式", "余额宝(转出资金付款)", "完成"),
                capturedAtMillis = now
            ), AccessibilityCapturePolicy(true, setOf(pkg)), nowMillis = now
        ).draft!!
        suspend fun book(n: Int) = repo.saveAccessibilityPayment(payment(n), guess, aiUsed = true)
        val first = book(1)
        val original = requireNotNull(db.transactionDao().getById(first.transactionId))
        assertEquals("王五", original.merchant)
        assertEquals("支付宝直转", original.copy(note = original.note + " · 午饭 · 美团").captureScene())
        assertEquals("", original.note)
        assertEquals("支付宝直转", original.copy(note = "午饭 · 美团").captureScene())
        assertEquals(null, original.copy(captureScene = null, note = "午饭 · 美团").captureScene())
        val fund = db.paymentAccountDao().getAllAccounts().single { it.name == "余额宝" }
        assertEquals(fund.id, original.paymentAccountId)
        assertEquals(null, original.copy(sourceDraftId = "notif_other", captureScene = null, note = "无障碍自动记账 · 支付宝直转").captureScene())
        assertEquals(null, original.copy(sourceDraftId = null).captureScene())
        assertEquals(platforms.getValue("微信/支付宝直转").id, original.platformId)
        assertEquals("奶茶咖啡", first.categoryName)
        assertTrue(repo.getAllMemoryEvidence().isEmpty())
        repo.updateMemorySettings(MemorySettings(accountLearningEnabled = true))
        suspend fun correct(name: String) {
            val edit = TransactionDraftFactory.fromAccessibility(
                payment(1), original.rootType.toDraftRootType(), categories.getValue(name).id,
                repo.getLedgerIdsForTransaction(original.id), shop.id, account.id, original.merchant,
                original.note, original.createdByAi, original.createdAtMillis
            ).copy(source = DraftSource.MANUAL, existingTransactionId = original.id, stableId = original.stableId)
            repo.saveDraft(edit, LearningOptions())
        }
        correct("零食水果")
        val second = repo.saveAccessibilityPayment(payment(2).copy(paymentMethod = null), guess, aiUsed = true)
        val saved = requireNotNull(db.transactionDao().getById(second.transactionId))
        assertEquals("零食水果", second.categoryName)
        assertEquals(shop.id, saved.platformId)
        assertEquals(account.id, saved.paymentAccountId)
        assertEquals(3, repo.getAllMemoryEvidence().size)
        correct("奶茶咖啡")
        assertEquals("奶茶咖啡", repo.saveAccessibilityPayment(payment(3)).categoryName)
        assertEquals(3, repo.getAllMemoryEvidence().size)
        correct("零食水果")
        val draft = AiTransactionDraft("local", amountYuan = 4.0, merchant = "王五", platformName = "微信/支付宝直转", ledgerNames = emptyList())
        val prefill = repo.prefillAiDraftsWithMemory(listOf(draft, draft.copy(platformName = "淘宝/天猫")))
        assertEquals("零食水果", prefill.first().categoryName)
        assertEquals("", prefill.last().categoryName)
        assertTrue(prefill.first().memoryBasis.isNotEmpty())
        repo.updateMemorySettings(MemorySettings(preferencesEnabled = false))
        assertEquals("奶茶咖啡", book(4).categoryName)
        repo.updateMemorySettings(MemorySettings())
        assertEquals(fund.id, db.transactionDao().getById(book(5).transactionId)?.paymentAccountId)
        val unknown = repo.saveAccessibilityPayment(payment(8).copy(paymentMethod = null))
        assertEquals(null, db.transactionDao().getById(unknown.transactionId)?.paymentAccountId)
        val evidence = repo.getAllMemoryEvidence().single { it.field == MemoryField.CATEGORY }
        repo.deleteMemoryEvidenceGroup(evidence.groupKey())
        assertEquals("奶茶咖啡", book(6).categoryName)
        repo.clearPersonalMemory()
        assertEquals(platforms.getValue("微信/支付宝直转").id, db.transactionDao().getById(book(7).transactionId)?.platformId)
    }

    @Test
    fun dictionaryAndPlatformCarryOverToNotificationButDoNotCastVotes() = runWithRepo { db, repo ->
        repo.saveMemoryAlias(AliasEntry(alias = "老王店", aliasKey = "老王店", targetMerchant = "老王面馆", targetMerchantKey = "老王面馆"))
        val saved = repo.saveAccessibilityPayment(parseSample("老王店").copy(platformHint = "淘宝/天猫"))
        val tx = requireNotNull(db.transactionDao().getById(saved.transactionId))
        assertEquals("老王面馆", tx.merchant)
        val draft = ReviewDraft(id = "notif_shop", source = DraftSource.NOTIFICATION, merchant = "老王店",
            note = NOTIFICATION_NOTE,
            sourcePackage = "com.taobao.taobao", occurredAtMillis = System.currentTimeMillis(), amountCents = 2100)
        val review = repo.prefillNotification(draft, "淘宝/天猫")
        assertEquals("老王面馆", review.merchant)
        assertEquals("淘宝/天猫", review.platformName)
        assertEquals("", review.note)
        assertEquals("蚂蚁花呗", repo.prefillNotification(draft, "淘宝/天猫", "花呗").paymentAccountName)
        assertEquals("", repo.prefillNotification(draft, "云闪付").platformName)
        assertTrue(repo.getAllMemoryEvidence().isEmpty())
        assertEquals(1, db.transactionDao().count())
        val catalog = DraftCatalog(
            categories = db.categoryDao().getAllCategories(), ledgers = db.ledgerDao().getAllLedgers(),
            platforms = db.platformDao().getAllPlatforms(), paymentAccounts = db.paymentAccountDao().getAllAccounts(),
            people = db.personDao().getAllPeople()
        )
        val category = catalog.categories.first { it.name == "零食水果" }
        val edit = review.copy(categoryId = category.id, categoryName = category.name, categoryCorrected = true)
        repo.saveConfirmedReviewDraft(TransactionDraftFactory.fromReview(edit, catalog), null, edit.confirmationLearning())
        val learned = repo.getAllMemoryEvidence().single()
        assertEquals(MemoryField.CATEGORY, learned.field)
        assertEquals("淘宝/天猫", learned.scene)
        assertEquals("老王面馆", learned.merchantKey)
        val next = repo.prefillNotification(draft.copy(id = "notif_next"), "淘宝/天猫")
        assertEquals(category.id, next.categoryId)
        assertEquals(EvidenceOrigin.MODEL_BACKFILL, next.confirmationLearning().origin)
        assertEquals(null, repo.prefillNotification(draft, "京东").categoryId)
    }

    @Test
    fun aiUnknownCategory_fallsBackToLocalMatcherOrDirectionalPending() = runWithRepo { db, repo ->
        val parsed = parseSample(merchant = "不知名小卖部", orderRef = "ORD-A11Y-0002")
        val savedUnknown = repo.saveAccessibilityPayment(
            parsed = parsed,
            ai = AccessibilityAiClassification(rootType = "EXPENSE", categoryName = "AI编造的分类", merchant = ""),
            aiUsed = true
        )
        val txUnknown = db.transactionDao().getById(savedUnknown.transactionId)!!
        assertTrue(PendingCategories.isPendingCategoryId(txUnknown.categoryId))
        assertEquals(PendingCategoryIds.EXPENSE, txUnknown.categoryId)
        assertEquals("待分类", savedUnknown.categoryName)

        val parsedMatched = parseSample(merchant = "瑞幸咖啡", orderRef = "ORD-A11Y-0003", amountText = "¥18.00")
        val savedMatched = repo.saveAccessibilityPayment(parsed = parsedMatched, ai = null, aiUsed = false)
        assertEquals("奶茶咖啡", savedMatched.categoryName)
    }

    @Test
    fun aiCanJudgeExcludedType_andLocalRulesPreserveMerchantFallback() = runWithRepo { db, repo ->
        val parsed = parseSample(merchant = "招商银行信用卡", orderRef = "ORD-A11Y-0004", amountText = "¥1,200.00")
        val saved = repo.saveAccessibilityPayment(
            parsed = parsed,
            ai = AccessibilityAiClassification(rootType = "EXCLUDED", categoryName = "", merchant = ""),
            aiUsed = true
        )
        val tx = db.transactionDao().getById(saved.transactionId)!!
        assertEquals(com.tuanji.bookkeeping.data.model.RootType.EXCLUDED, tx.rootType)
        assertEquals(PendingCategoryIds.EXCLUDED, tx.categoryId)
        assertEquals(120_000L, tx.amountCents)
        assertNotNull(repo.findAccessibilityTransactionId(parsed.draftId))
    }

    @Test
    fun receiptAndWidgetViews_followFourThemesAndKeep48dpTouchTargets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val density = context.resources.displayMetrics.density
        val min48Px = (48f * density).toInt()
        val captureEvidence = InstrumentationRegistry.getArguments().getString("qhEvidence") == "true"
        fun saveViewPng(view: View, widthPx: Int, heightPx: Int?, bgColor: Int, fileName: String) {
            val hSpec = if (heightPx != null) {
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
            } else {
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            }
            view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY), hSpec)
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            val pad = (12f * density).toInt()
            val bmp = Bitmap.createBitmap(
                view.measuredWidth + pad * 2,
                view.measuredHeight + pad * 2,
                Bitmap.Config.ARGB_8888
            )
            try {
                val canvas = Canvas(bmp)
                canvas.drawColor(bgColor)
                canvas.translate(pad.toFloat(), pad.toFloat())
                view.draw(canvas)
                File(context.cacheDir, fileName).outputStream().use {
                    check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bmp.recycle()
            }
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            var cachedAvatarBmp: Bitmap? = null
            for (themeId in AppThemeId.entries) {
                val receipt = LayoutInflater.from(context)
                    .inflate(R.layout.view_accessibility_receipt, FrameLayout(context), false)
                receipt.findViewById<TextView>(R.id.accessibility_receipt_title).text = "自动记账 · ${themeId.displayName}"
                receipt.findViewById<TextView>(R.id.accessibility_receipt_amount).text =
                    ReceiptOverlayController.formatReceiptAmount("-¥28.50")
                receipt.findViewById<TextView>(R.id.accessibility_receipt_detail).text = "餐饮美食 · 瑞幸咖啡"
                receipt.findViewById<TextView>(R.id.accessibility_receipt_hint).text = "4.5 秒后自动收起"
                ReceiptOverlayController.applyReceiptTheme(
                    view = receipt,
                    themeId = themeId,
                    density = density,
                    rootType = RootType.EXPENSE,
                    redacted = false
                )
                val style = SystemTouchpointTheme.receiptFor(themeId)
                val receiptBg = receipt.findViewById<View>(R.id.accessibility_receipt_card).background
                assertTrue(receiptBg is ReceiptBackgroundDrawable)
                receiptBg as ReceiptBackgroundDrawable
                assertEquals(themeId, receiptBg.appliedThemeId)
                assertEquals(style.cornerStyle, receiptBg.cornerStyle)
                val avatarDrawable = receipt.findViewById<ImageView>(R.id.accessibility_receipt_icon).drawable
                assertTrue("receipt avatar should use circular drawable", avatarDrawable is RoundedBitmapDrawable && avatarDrawable.isCircular)
                val avatarBmp = (avatarDrawable as RoundedBitmapDrawable).bitmap
                assertNotNull("receipt avatar bitmap should not be null", avatarBmp)
                if (cachedAvatarBmp == null) {
                    cachedAvatarBmp = avatarBmp
                } else {
                    assertTrue("receipt avatar should reuse cached mascot bitmap without re-decoding", cachedAvatarBmp === avatarBmp)
                }
                val amountView = receipt.findViewById<TextView>(R.id.accessibility_receipt_amount)
                val spannedAmount = amountView.text as? Spanned
                assertNotNull("receipt amount should use Spanned RelativeSizeSpan", spannedAmount)
                val sizeSpans = spannedAmount!!.getSpans(0, spannedAmount.length, RelativeSizeSpan::class.java)
                assertEquals("receipt amount should scale ¥ and decimals", 2, sizeSpans.size)
                assertEquals(0.72f, sizeSpans[0].sizeChange, 0.001f)
                assertEquals(1, spannedAmount.getSpanStart(sizeSpans[0]))
                assertEquals(2, spannedAmount.getSpanEnd(sizeSpans[0]))
                assertEquals(0.76f, sizeSpans[1].sizeChange, 0.001f)
                assertEquals(4, spannedAmount.getSpanStart(sizeSpans[1]))
                assertEquals(7, spannedAmount.getSpanEnd(sizeSpans[1]))
                val editBtn = receipt.findViewById<TextView>(R.id.accessibility_receipt_btn_edit)
                val undoBtn = receipt.findViewById<TextView>(R.id.accessibility_receipt_btn_undo)
                assertEquals("tnum", amountView.fontFeatureSettings)
                assertEquals(style.expenseColor, amountView.currentTextColor)
                assertEquals(style.editBtnColor, editBtn.currentTextColor)
                assertEquals(style.undoBtnColor, undoBtn.currentTextColor)
                assertTrue("receipt edit minHeight ${editBtn.minimumHeight} < $min48Px", editBtn.minimumHeight >= min48Px)
                assertTrue("receipt undo minHeight ${undoBtn.minimumHeight} < $min48Px", undoBtn.minimumHeight >= min48Px)
                if (captureEvidence) {
                    val backdrop = if (themeId.isDark) 0xFF04090B.toInt() else 0xFFDDE5E2.toInt()
                    saveViewPng(receipt, (360f * density).toInt(), null, backdrop, "qh-t5a-receipt-${themeId.name}.png")
                }

                val remote = QuickBookkeepingWidgetProvider.buildViews(context, "本月已记 3 笔", "累计支出 ¥88.00", themeId)
                val widgetView = remote.apply(context, FrameLayout(context))
                val rootView = widgetView.findViewById<View>(R.id.widget_root)
                val mascotView = widgetView.findViewById<ImageView>(R.id.widget_mascot)
                val aiBtn = widgetView.findViewById<TextView>(R.id.widget_btn_ai)
                val addBtn = widgetView.findViewById<TextView>(R.id.widget_btn_add)
                val wStyle = SystemTouchpointTheme.widgetFor(themeId)
                val rootBg = rootView.background as? GradientDrawable
                val mascotBg = mascotView.background as? GradientDrawable
                val addBg = addBtn.background as? GradientDrawable
                val aiBg = aiBtn.background as? GradientDrawable
                assertNotNull("widget root drawable missing for $themeId", rootBg)
                assertNotNull("widget mascot oval ring missing for $themeId", mascotBg)
                assertEquals("$themeId widget mascot ring should be oval", GradientDrawable.OVAL, mascotBg!!.shape)
                assertNotNull("widget mascot drawable missing for $themeId", mascotView.drawable)
                assertNotNull("widget add drawable missing for $themeId", addBg)
                assertNotNull("widget ai drawable missing for $themeId", aiBg)
                assertEquals("$themeId widget root bg color mismatch", wStyle.rootBgColor, rootBg!!.color?.defaultColor)
                assertEquals("$themeId widget primary btn bg color mismatch", wStyle.primaryBtnBgColor, addBg!!.color?.defaultColor)
                assertEquals("$themeId widget secondary btn bg color mismatch", wStyle.secondaryBtnBgColor, aiBg!!.color?.defaultColor)
                assertEquals("智记", aiBtn.text.toString())
                assertEquals("+ 记一笔", addBtn.text.toString())
                assertEquals(wStyle.secondaryBtnTextColor, aiBtn.currentTextColor)
                assertEquals(wStyle.primaryBtnTextColor, addBtn.currentTextColor)
                assertTrue("widget ai minHeight ${aiBtn.minimumHeight} < $min48Px", aiBtn.minimumHeight >= min48Px)
                assertTrue("widget add minHeight ${addBtn.minimumHeight} < $min48Px", addBtn.minimumHeight >= min48Px)
                if (captureEvidence) {
                    val backdrop = if (themeId.isDark) 0xFF050A0E.toInt() else 0xFFE6ECEA.toInt()
                    saveViewPng(widgetView, (340f * density).toInt(), (72f * density).toInt(), backdrop, "qh-t5a-widget-${themeId.name}.png")
                }
            }
        }
    }
}

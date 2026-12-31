package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.accessibility.ReceiptDisplayMode
import com.tuanji.bookkeeping.accessibility.ReceiptOverlayPrivacyPolicy
import com.tuanji.bookkeeping.ai.AccessibilityAiClassifier
import com.tuanji.bookkeeping.core.model.CategoryAssignment
import com.tuanji.bookkeeping.core.model.DraftRootType
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.core.model.DraftStatus
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.TransactionEntity
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.DraftCatalog
import com.tuanji.bookkeeping.domain.ReconciliationAdapters
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import com.tuanji.bookkeeping.domain.SavedAccessibilityPayment
import com.tuanji.bookkeeping.domain.TransactionDraftFactory
import com.tuanji.bookkeeping.domain.TransactionEntrySource
import com.tuanji.bookkeeping.domain.TransactionSourceBadge
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPageSnapshot
import com.tuanji.bookkeeping.engine.bookkeeping.AccessibilityPaymentParser
import com.tuanji.bookkeeping.engine.bookkeeping.CrossSourceReconciler
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCaptureParser
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationCapturePolicy
import com.tuanji.bookkeeping.engine.bookkeeping.NotificationSnapshot
import com.tuanji.bookkeeping.engine.bookkeeping.ParsedAccessibilityPayment
import com.tuanji.bookkeeping.engine.bookkeeping.ReconciliationEntry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityAutoBookkeepingTest {

    private val parsed = ParsedAccessibilityPayment(
        draftId = "a11y_test",
        packageName = "com.eg.android.AlipayGphone",
        appLabel = "支付宝",
        amountCents = 2850L,
        direction = "EXPENSE",
        merchant = "瑞幸咖啡",
        occurredAtMillis = 1_800_000_000_000L,
        dedupKey = "dedup",
        summary = "支付成功 · 瑞幸咖啡"
    )

    @Test
    fun accessibilityFactory_createsConfirmedDraftWithSourceIdAndPendingFallback() {
        val draft = TransactionDraftFactory.fromAccessibility(
            parsed = parsed,
            rootType = DraftRootType.EXPENSE,
            categoryId = null,
            ledgerIds = listOf(1L),
            platformId = 2L,
            paymentAccountId = null,
            merchant = "瑞幸咖啡",
            note = "无障碍自动记账 · 支付宝",
            createdByAi = true,
            nowMillis = 1234L
        )
        assertEquals(DraftSource.ACCESSIBILITY, draft.source)
        assertEquals(DraftStatus.CONFIRMED, draft.status)
        assertEquals("a11y_test", draft.sourceDraftId)
        assertEquals(2850L, draft.amountCents.value)
        assertEquals(DraftRootType.EXPENSE, draft.rootType.value)
        assertEquals(CategoryAssignment.Pending(DraftRootType.EXPENSE), draft.category.value)
        assertEquals(listOf(1L), draft.ledgerIds.value)
        assertTrue(draft.createdByAi)
    }

    @Test
    fun accessibilityFactory_excludedRootHasNoDirection() {
        val draft = TransactionDraftFactory.fromAccessibility(
            parsed = parsed.copy(direction = "EXCLUDED"),
            rootType = DraftRootType.EXCLUDED,
            categoryId = 99L,
            ledgerIds = listOf(1L),
            createdByAi = false
        )
        assertEquals(DraftRootType.EXCLUDED, draft.rootType.value)
        assertNull(draft.direction.value)
        assertNull(draft.transferAccountId)
        assertEquals(CategoryAssignment.Resolved(99L), draft.category.value)
        assertFalse(draft.createdByAi)
    }

    @Test
    fun accessibilityFactory_passesTransferAccountIdForOwnAccountTransfer() {
        val draft = TransactionDraftFactory.fromAccessibility(
            parsed = parsed.copy(
                direction = "EXCLUDED",
                transferFromHint = "招商银行储蓄卡(1234)",
                transferToHint = "工商银行储蓄卡(5678)"
            ),
            rootType = DraftRootType.EXCLUDED,
            categoryId = null,
            ledgerIds = listOf(1L),
            paymentAccountId = 11L,
            transferAccountId = 22L
        )
        assertEquals(DraftRootType.EXCLUDED, draft.rootType.value)
        assertNull(draft.direction.value)
        assertEquals(11L, draft.paymentAccountId.value)
        assertEquals(22L, draft.transferAccountId)
        assertEquals(CategoryAssignment.Pending(DraftRootType.EXCLUDED), draft.category.value)
    }

    @Test
    fun aiClassifier_parsesValidJsonAndRejectsInvalidPayload() {
        val valid = AccessibilityAiClassifier.parseResponse(
            """```json
            {"rootType":"expense","categoryName":"奶茶咖啡","merchant":"瑞幸咖啡"}
            ```"""
        )
        assertNotNull(valid)
        assertEquals("EXPENSE", valid!!.rootType)
        assertEquals("奶茶咖啡", valid.categoryName)
        assertEquals("瑞幸咖啡", valid.merchant)

        assertNull(AccessibilityAiClassifier.parseResponse("not json at all"))
        assertNull(AccessibilityAiClassifier.parseResponse("""{"rootType":"OTHER","categoryName":"","merchant":""}"""))
        val onlyMerchant = AccessibilityAiClassifier.parseResponse("""{"rootType":"bad","categoryName":"","merchant":"面馆"}""")
        assertNotNull(onlyMerchant)
        assertNull(onlyMerchant!!.rootType)
        assertEquals("面馆", onlyMerchant.merchant)
    }

    @Test
    fun aiClassifier_promptIncludesActiveCategoryNamesAndMinimalLocalHintsOnly() {
        val categories = listOf(
            CategoryEntity(id = 1L, rootType = RootType.EXPENSE, name = "餐饮", iconKey = "food", colorHex = 0L),
            CategoryEntity(id = 2L, rootType = RootType.EXPENSE, parentId = 1L, name = "奶茶咖啡", iconKey = "coffee", colorHex = 0L),
            CategoryEntity(id = 3L, rootType = RootType.INCOME, name = "工资", iconKey = "salary", colorHex = 0L)
        )
        val prompt = AccessibilityAiClassifier.buildSystemPrompt(categories)
        assertTrue(prompt.contains("奶茶咖啡"))
        assertTrue(prompt.contains("工资"))
        assertTrue(prompt.contains("JSON"))
        assertFalse(prompt.contains("API Key"))
        val user = AccessibilityAiClassifier.buildUserText(parsed)
        assertTrue(user.contains("支付宝"))
        assertTrue(user.contains("2850"))
        assertTrue(user.contains("瑞幸咖啡"))
        // 不把整页长文本/订单号/账号带进文字提示（截图由图片通道单独发送）
        assertFalse(user.contains("订单号"))
    }

    @Test
    fun receiptOverlayPrivacyPolicy_hidesOnKeyguardAndShowsFullWhenUnlocked() {
        val payment = SavedAccessibilityPayment(
            transactionId = 42L,
            duplicate = false,
            amountCents = 2850L,
            rootType = RootType.EXPENSE,
            merchant = "瑞幸咖啡",
            categoryName = "奶茶咖啡",
            occurredAtMillis = 1_800_000_000_000L,
            sourceAppLabel = "支付宝",
            aiUsed = false
        )

        // 1) System lockscreen: completely hidden, even if app lock & blockScreenshots are off
        val lockedScreen = ReceiptOverlayPrivacyPolicy.resolve(
            payment = payment,
            blockScreenshots = false,
            keyguardLocked = true,
            appLockEnabled = false
        )
        assertEquals(ReceiptDisplayMode.HIDDEN, lockedScreen.mode)
        assertFalse(lockedScreen.showUndoButton)
        assertTrue(lockedScreen.secureWindow)
        assertFalse(lockedScreen.detail.contains("瑞幸"))
        assertFalse(lockedScreen.amountText.contains("28.50"))

        // 2) Device unlocked even with app lock enabled: shows full receipt with edit/undo, respects blockScreenshots
        val unlockedWithAppLock = ReceiptOverlayPrivacyPolicy.resolve(
            payment = payment,
            blockScreenshots = false,
            keyguardLocked = false,
            appLockEnabled = true
        )
        assertEquals(ReceiptDisplayMode.FULL, unlockedWithAppLock.mode)
        assertTrue(unlockedWithAppLock.detail.contains("瑞幸咖啡"))
        assertTrue(unlockedWithAppLock.detail.contains("奶茶咖啡"))
        assertTrue(unlockedWithAppLock.amountText.contains("28.50"))
        assertTrue(unlockedWithAppLock.showUndoButton)
        assertFalse(unlockedWithAppLock.secureWindow)
        assertEquals("改分类", unlockedWithAppLock.editButtonText)

        // 3) Unlocked + blockScreenshots enabled: full details with FLAG_SECURE
        val fullProtected = ReceiptOverlayPrivacyPolicy.resolve(
            payment = payment,
            blockScreenshots = true,
            keyguardLocked = false,
            appLockEnabled = true
        )
        assertEquals(ReceiptDisplayMode.FULL, fullProtected.mode)
        assertTrue(fullProtected.detail.contains("瑞幸咖啡"))
        assertTrue(fullProtected.detail.contains("奶茶咖啡"))
        assertTrue(fullProtected.amountText.contains("28.50"))
        assertTrue(fullProtected.showUndoButton)
        assertTrue(fullProtected.secureWindow)
        assertEquals("改分类", fullProtected.editButtonText)

        val fullUnprotected = ReceiptOverlayPrivacyPolicy.resolve(
            payment = payment,
            blockScreenshots = false,
            keyguardLocked = false,
            appLockEnabled = false
        )
        assertEquals(ReceiptDisplayMode.FULL, fullUnprotected.mode)
        assertFalse(fullUnprotected.secureWindow)
        assertTrue(fullUnprotected.showUndoButton)
    }

    @Test
    fun reviewFactory_keepsReferenceOutOfUserNote() {
        val catalog = DraftCatalog(
            categories = listOf(CategoryEntity(id = 1L, rootType = RootType.EXPENSE, name = "奶茶咖啡", iconKey = "coffee", colorHex = 0L)),
            ledgers = listOf(LedgerEntity(id = 1L, name = "日常账本", iconKey = "book", colorHex = 0L, isDefault = true)),
            platforms = emptyList(),
            paymentAccounts = emptyList(),
            people = emptyList()
        )
        val review = ReviewDraft(
            id = "notif_qh_001",
            source = DraftSource.NOTIFICATION,
            title = "支付宝",
            sourcePackage = "com.eg.android.AlipayGphone",
            sourceAppLabel = "支付宝",
            occurredAtMillis = 1_800_000_000_000L,
            amountCents = 1850L,
            direction = "EXPENSE",
            merchant = "瑞幸咖啡",
            categoryName = "奶茶咖啡",
            note = "通知解析草稿（仅解析字段，原文未保存）",
            orderRef = "QH20261225001",
            dedupKey = "dedup_qh_001",
            status = ReviewDraftStatus.PENDING
        )
        val txDraft = TransactionDraftFactory.fromReview(review, catalog)
        assertEquals("QH20261225001", txDraft.sourceRef)
        assertEquals("", txDraft.note)
        assertEquals("午饭 · 饮料", TransactionDraftFactory.fromReview(review.copy(note = "午饭 · 饮料"), catalog).note)
        assertEquals(com.tuanji.bookkeeping.core.model.TimePrecision.SECOND, txDraft.occurredAt.precision)

        val persisted = TransactionEntity(
            id = 77L,
            rootType = RootType.EXPENSE,
            amountCents = 1850L,
            categoryId = 1L,
            occurredAtMillis = review.occurredAtMillis,
            merchant = review.merchant,
            note = txDraft.note,
            orderRef = txDraft.sourceRef,
            sourceDraftId = txDraft.sourceDraftId
        )
        val entry = ReconciliationAdapters.fromTransaction(persisted)
        assertEquals("QH20261225001", entry.sourceRef)
    }

    @Test
    fun concurrentSameOrderAccessibilityAndNotification_producesSingleTransactionInBothOrders() = runBlocking {
        val t0 = 1_800_000_000_000L
        val a11y = AccessibilityPaymentParser.parse(
            snapshot = AccessibilityPageSnapshot(
                packageName = "com.eg.android.AlipayGphone",
                appLabel = "支付宝",
                visibleTexts = listOf("支付成功", "¥18.50", "收款方 瑞幸咖啡", "订单号 QH20261225001", "完成"),
                capturedAtMillis = t0
            ),
            policy = AccessibilityCapturePolicy(true, setOf("com.eg.android.AlipayGphone")),
            nowMillis = t0
        ).draft!!
        val notif = NotificationCaptureParser.parse(
            snapshot = NotificationSnapshot(
                packageName = "com.eg.android.AlipayGphone",
                appLabel = "支付宝",
                title = "支付宝",
                text = "向瑞幸咖啡付款18.50元，订单号：QH20261225001",
                postedAtMillis = t0 + 3_000L
            ),
            policy = NotificationCapturePolicy(true, setOf("com.eg.android.AlipayGphone"))
        ).draft!!

        // 模拟与 BookkeepingRepository 相同的串行写事务门禁（sourceDraftId + CrossSourceReconciler 订单号精确判重）
        suspend fun runConcurrentRace(notifFirst: Boolean) {
            val writeLock = Mutex()
            val rows = mutableListOf<TransactionEntity>()
            var nextId = 1L

            suspend fun writeGuarded(
                sourceDraftId: String,
                source: DraftSource,
                orderRef: String?,
                amountCents: Long,
                occurredAtMillis: Long,
                merchant: String,
                baseNote: String
            ): Pair<Long, Boolean> = writeLock.withLock {
                rows.firstOrNull { it.sourceDraftId == sourceDraftId }?.let { return@withLock it.id to true }
                val note = CrossSourceReconciler.appendOrderRefToNote(baseNote, orderRef)
                val cleanRef = CrossSourceReconciler.normalizeSourceRef(orderRef)
                if (cleanRef != null) {
                    val matched = CrossSourceReconciler.findExactDuplicateConfirmed(
                        candidate = ReconciliationEntry(
                            key = "cand:$sourceDraftId",
                            source = source,
                            sourceRef = cleanRef,
                            occurredAtMillis = occurredAtMillis,
                            amountCents = amountCents,
                            direction = "EXPENSE",
                            merchant = merchant,
                            note = note,
                            confirmed = false
                        ),
                        confirmed = rows.map { ReconciliationAdapters.fromTransaction(it) }
                    )
                    val matchedId = matched?.key?.removePrefix("tx:")?.toLongOrNull()
                    if (matchedId != null) return@withLock matchedId to true
                }
                val id = nextId++
                rows.add(
                    TransactionEntity(
                        id = id,
                        rootType = RootType.EXPENSE,
                        amountCents = amountCents,
                        categoryId = 1L,
                        occurredAtMillis = occurredAtMillis,
                        merchant = merchant,
                        note = note,
                        sourceDraftId = sourceDraftId
                    )
                )
                id to false
            }

            val tasks = buildList {
                if (notifFirst) {
                    repeat(3) {
                        add(async {
                            writeGuarded(
                                sourceDraftId = notif.draftId,
                                source = DraftSource.NOTIFICATION,
                                orderRef = notif.orderRef,
                                amountCents = notif.amountCents,
                                occurredAtMillis = notif.occurredAtMillis,
                                merchant = notif.merchant,
                                baseNote = "通知解析草稿"
                            )
                        })
                    }
                }
                repeat(8) {
                    add(async {
                        writeGuarded(
                            sourceDraftId = a11y.draftId,
                            source = DraftSource.ACCESSIBILITY,
                            orderRef = a11y.orderRef,
                            amountCents = a11y.amountCents,
                            occurredAtMillis = a11y.occurredAtMillis,
                            merchant = a11y.merchant,
                            baseNote = "无障碍自动记账 · 支付宝"
                        )
                    })
                }
                if (!notifFirst) {
                    repeat(3) {
                        add(async {
                            writeGuarded(
                                sourceDraftId = notif.draftId,
                                source = DraftSource.NOTIFICATION,
                                orderRef = notif.orderRef,
                                amountCents = notif.amountCents,
                                occurredAtMillis = notif.occurredAtMillis,
                                merchant = notif.merchant,
                                baseNote = "通知解析草稿"
                            )
                        })
                    }
                }
            }
            val results = tasks.awaitAll()
            assertEquals(1, rows.size)
            assertEquals(1, results.count { !it.second })
            assertEquals(1, results.map { it.first }.distinct().size)
        }

        runConcurrentRace(notifFirst = false)
        runConcurrentRace(notifFirst = true)
    }

    @Test
    fun oldAppLabelsAreSplitOnlyForWholeGeneratedNotes() {
        val catalog = DraftCatalog(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        fun restore(note: String, id: String = "a11y_x") = TransactionDraftFactory.fromReview(
            ReviewDraft(id, DraftSource.ACCESSIBILITY, occurredAtMillis = 123456L, amountCents = 200, note = note), catalog
        )
        for (label in listOf("拼多多", "抖音", "滴滴", "滴滴出行", "12306", "铁路12306", "铁路 12306",
            "数字人民币", "大众点评", "宁波银行", "中国建设银行", "美团外卖", "淘宝")) {
            val note = "无障碍自动记账 · $label · 单号 ord-12345"
            val draft = restore(note)
            assertEquals("", draft.note)
            assertEquals(label, draft.captureScene)
            assertEquals("ORD-12345", draft.sourceRef)
            assertEquals(note, restore(note, "manual").note)
            assertEquals("$note 午餐", restore("$note 午餐").note)
        }
        for (custom in listOf("无障碍自动记账 · 周末聚餐", "无障碍自动记账 · 陪妈妈去银行")) {
            assertEquals(custom, restore(custom).note)
        }
        val notice = restore("通知解析草稿（仅解析字段，原文未保存） · 交通银行 · 单号 ABC12345", "notif_x")
        assertEquals("", notice.note)
        assertEquals("ABC12345", notice.sourceRef)
    }

    @Test
    fun pendingMatchesSameMinuteOnlyWhenSecondsAreMissing() {
        val time = 1_800_000_000_000L
        val pending = ReconciliationAdapters.fromReviewDraft(ReviewDraft(
            "notif_test", DraftSource.NOTIFICATION, occurredAtMillis = time, paymentTimeMillis = time,
            paymentMinuteOnly = true, merchant = "书店", amountCents = 1234
        ))
        fun matches(delta: Long, minute: Boolean = true): Boolean {
            val confirmed = pending.copy(key = "tx:1", source = DraftSource.ACCESSIBILITY, confirmed = true,
                occurredAtMillis = time + delta, paymentTimeMillis = time + delta, paymentMinuteOnly = false)
            return CrossSourceReconciler.findExactDuplicateConfirmed(
                pending.copy(paymentMinuteOnly = minute), listOf(confirmed), 15_000L
            ) != null
        }
        assertTrue(matches(31_000))
        assertFalse(matches(-1_000))
        assertFalse(matches(1_000, false))
        assertTrue(matches(0, false))
        val first = pending.copy(key = "first", paymentMinuteOnly = false)
        val second = first.copy(key = "second", paymentTimeMillis = time + 31_000, occurredAtMillis = time + 31_000)
        val group = CrossSourceReconciler.reconcile(listOf(first, pending, second), 15_000L)
        assertFalse(group.matchFor(pending.key)!!.exact)
    }

    @Test
    fun screenshotExtraction_parsesTransactionRedPacketAndRejectsNonPayments() {
        val ok = AccessibilityAiClassifier.parseScreenshotExtraction(
            """```json
            {"isTransaction":true,"amount":"¥18.88","rootType":"INCOME","categoryName":"红包","merchant":"张三","orderRef":"42000012345678","occurredAt":"2026-12-26 20:15:30","statusText":"收款成功","paymentMethod":" 零钱 "}
            ```"""
        )
        assertNotNull(ok)
        assertTrue(ok!!.isTransaction)
        assertEquals(1888L, ok.amountCents)
        assertEquals("INCOME", ok.rootType)
        assertEquals("红包", ok.categoryName)
        assertEquals("张三", ok.merchant)
        assertEquals("42000012345678", ok.orderRef)
        assertNotNull(ok.occurredAtMillis)
        assertEquals("收款成功", ok.statusText)
        assertEquals("零钱", ok.paymentMethod)
        assertFalse(ok.paymentMinuteOnly)
        fun extract(time: String) = AccessibilityAiClassifier.parseScreenshotExtraction(
            """{"isTransaction":true,"amount":"18.88","occurredAt":"$time"}"""
        )!!
        assertNull(extract("2026-12-26").occurredAtMillis)
        assertTrue(extract("2026-12-26 20:15").paymentMinuteOnly)

        val nonTx = AccessibilityAiClassifier.parseScreenshotExtraction(
            """{"isTransaction":false,"reason":"普通聊天页面"}"""
        )
        assertNotNull(nonTx)
        assertFalse(nonTx!!.isTransaction)
        assertEquals("普通聊天页面", nonTx.reason)

        // 零金额或无金额不可判为有效交易
        assertNull(
            AccessibilityAiClassifier.parseScreenshotExtraction(
                """{"isTransaction":true,"amount":"0","rootType":"EXPENSE"}"""
            )
        )
        assertNull(
            AccessibilityAiClassifier.parseScreenshotExtraction(
                """{"isTransaction":true,"amount":"","rootType":"EXPENSE"}"""
            )
        )
    }

    @Test
    fun transactionSourceBadge_separatesManualAiAndAutoCleanly() {
        // 手动记账无标识
        val manual = TransactionSourceBadge.resolve(sourceDraftId = null, createdByAi = false)
        assertEquals(TransactionEntrySource.MANUAL, manual)
        assertNull(TransactionSourceBadge.listBadgeLabel(manual))
        assertNull(TransactionSourceBadge.detailBadgeLabel(manual))
        assertEquals("手动", TransactionSourceBadge.searchSourceLabel(manual))

        // 智记标 AI
        val ai = TransactionSourceBadge.resolve(sourceDraftId = "ai_draft_1", createdByAi = true)
        assertEquals(TransactionEntrySource.AI, ai)
        assertEquals("AI", TransactionSourceBadge.listBadgeLabel(ai))
        assertEquals("AI 记账", TransactionSourceBadge.detailBadgeLabel(ai))
        assertTrue(TransactionSourceBadge.searchSourceLabel(ai).contains("AI"))

        // 自动记账（无障碍/识屏即使启用 AI 辅助分类，以及通知/周期）统一标 自动
        for ((draftId, createdByAi) in listOf(
            "a11y_abc123" to true,
            "a11y_def456" to false,
            "notif_xyz789" to false,
            "recurring:3:2026-12" to false
        )) {
            val auto = TransactionSourceBadge.resolve(sourceDraftId = draftId, createdByAi = createdByAi)
            assertEquals(draftId, TransactionEntrySource.AUTO, auto)
            assertEquals("自动", TransactionSourceBadge.listBadgeLabel(auto))
            assertEquals("自动记账", TransactionSourceBadge.detailBadgeLabel(auto))
            assertEquals("自动", TransactionSourceBadge.searchSourceLabel(auto))
        }
    }
}

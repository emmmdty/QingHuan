package com.tuanji.bookkeeping

import android.app.UiAutomation
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.accessibility.AccessibilityBookkeepingService
import com.tuanji.bookkeeping.data.local.TuanJiDatabase
import com.tuanji.bookkeeping.data.preferences.AccessibilityDiagnosticsStore
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import com.tuanji.bookkeeping.data.preferences.ThemePreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import android.content.ComponentName
import android.content.pm.PackageManager
import org.junit.Assert.assertThrows
import org.junit.Test

/** Opt in via receipt_flow_smoke.ps1 on a disposable AVD only. Uses the installed app's encrypted DB. */
class ReceiptFlowTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = runner.targetContext
    private val fixture = runner.context.packageName
    private val component = context.packageName + "/" + AccessibilityBookkeepingService::class.java.name
    private val ui by lazy {
        runner.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).apply {
            serviceInfo = serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
        }
    }

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }

    private fun await(label: String, check: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + 15_000
        do {
            if (check()) return
            SystemClock.sleep(150)
        } while (SystemClock.elapsedRealtime() < until)
        error("Timed out: $label")
    }

    private fun receipt() = ui.windows.singleOrNull {
        it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && it.root?.packageName == context.packageName
    }

    // Compose exposes virtual children. Android's findAccessibilityNodeInfosByText
    // can miss them even when they are present in the active window.
    private fun find(root: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (root.isVisibleToUser && (root.text?.toString() == text || root.contentDescription?.toString() == text)) {
            return root
        }
        for (index in 0 until root.childCount) {
            val child = root.getChild(index) ?: continue
            find(child, text)?.let { return it }
        }
        return null
    }

    private fun click(text: String, overlay: Boolean = false) {
        await(text) {
            val root = if (overlay) receipt()?.root else ui.rootInActiveWindow
            if (root == null || root.packageName != context.packageName) return@await false
            var node = find(root, text)
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        SystemClock.sleep(400)
    }

    private fun enable(value: Boolean) {
        shell(if (value) "settings put secure enabled_accessibility_services $component"
              else "settings delete secure enabled_accessibility_services")
        await("accessibility connected=$value") { AccessibilityBookkeepingService.connected == value }
    }

    private fun present(order: Int, exitMs: Int = 0) {
        shell("am start -W -f 0x10008000 -n $fixture/com.tuanji.bookkeeping.fixture.PaymentResultActivity --ei order $order --ei exitMs $exitMs")
        if (exitMs == 0) await("payment page") { ui.rootInActiveWindow?.packageName == fixture }
    }

    @Test
    fun fixtureIsTestOnlyAndRunsRequestedScenario() {
        val name = "com.tuanji.bookkeeping.fixture.PaymentResultActivity"
        val info = runner.context.packageManager.getActivityInfo(ComponentName(fixture, name), 0)
        assertEquals(fixture, info.processName)
        assertThrows(PackageManager.NameNotFoundException::class.java) {
            context.packageManager.getActivityInfo(ComponentName(context.packageName, name), 0)
        }
        when (InstrumentationRegistry.getArguments().getString("resultFlow")) {
            "true" -> realtimeResult()
            "timing" -> realtimeResult(timing = true)
            "quick" -> realtimeResult(timing = true, quick = true)
        }
        InstrumentationRegistry.getArguments().getString("receiptFlow")?.let { receiptToEditorAndReplay(it) }
    }

    // Explicit opt-in after the host has stashed the original data and checked the empty test directories.
    private fun realtimeResult(timing: Boolean = false, quick: Boolean = false) {
        check(shell("getprop ro.boot.qemu.avd_name") == "shizhang-emu")
        check(shell("settings get secure enabled_accessibility_services") == "null")
        // UiAutomation temporarily enables accessibility. Check the configured services above.
        val db = TuanJiDatabase.getInstance(context)
        fun rows() = runBlocking { db.transactionDao().getAllActiveEntities() }
        check(rows().isEmpty())
        val settings = CaptureSettingsStore.getInstance(context)
        val diagnostics = AccessibilityDiagnosticsStore.getInstance(context)
        settings.setAccessibilityAiClassifyEnabled(false)
        settings.setAccessibilityAllowedPackages(setOf(fixture))
        settings.setAccessibilityAllowDetailPage(true)
        settings.setAccessibilityCaptureEnabled(true)
        fun expectForeground(active: Boolean) {
            await("accessibility foreground=$active") {
                val dump = shell("dumpsys activity services ${context.packageName}")
                dump.contains("AccessibilityBookkeepingService") &&
                    (dump.contains("isForeground=true") && dump.contains("foregroundId=7002")) == active
            }
        }
        try {
            enable(true)
            expectForeground(true)
            settings.setAccessibilityAllowedPackages(emptySet())
            expectForeground(false)
            settings.setAccessibilityAllowedPackages(setOf(fixture))
            expectForeground(true)
            if (timing) {
                // Use the fixture's first window event as time zero. Poll the committed row and overlay separately.
                val window = java.util.concurrent.atomic.AtomicLong()
                ui.setOnAccessibilityEventListener { event ->
                    if (event.packageName?.toString() == fixture &&
                        event.eventType == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    ) window.compareAndSet(0, event.eventTime)
                }
                try {
                    for (order in 21..26) {
                        await("previous receipt dismissed") { receipt() == null }
                        window.set(0)
                        val exitMs = if (quick) listOf(200, 350, 500)[(order - 21) % 3] else 0
                        present(order, exitMs)
                        val deadline = SystemClock.uptimeMillis() + 8000
                        while (rows().size < order - 20 && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(10)
                        val committed = SystemClock.uptimeMillis()
                        while (receipt() == null && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(10)
                        val shown = SystemClock.uptimeMillis()
                        check(window.get() in 1..committed && shown < deadline)
                        val row = rows().single { it.amountCents == order.toLong() }
                        assertEquals("王五", row.merchant)
                        if (quick) await("result closed") { ui.rootInActiveWindow?.packageName != fixture }
                        runner.sendStatus(0, android.os.Bundle().apply {
                            putString("stream", "\nsample=$order exitMs=$exitMs committedMs=${committed - window.get()} overlayMs=${shown - window.get()}\n")
                        })
                    }
                    assertEquals(6, rows().size)
                    if (quick) {
                        await("last receipt dismissed") { receipt() == null }
                        for (order in listOf(10, 11, 17)) {
                            present(order, 200)
                            noReceipt()
                            assertEquals(6, rows().size)
                        }
                        present(18, 500)
                        await("late actual amount") { receipt() != null }
                        assertEquals(18L, rows().maxBy { it.id }.amountCents)
                        assertEquals(7, rows().size)
                    }
                } finally {
                    ui.setOnAccessibilityEventListener(null)
                }
                return
            }
            for ((order, reason) in listOf(
                10 to "退款或已取消", 11 to "支付未成功或处理中", 13 to "退款或已取消",
                15 to "转账页信息不足，未自动入账", 16 to "支付结果页（未读取到支付文字）"
            )) {
                val previous = diagnostics.entries.value.firstOrNull()
                present(order)
                await(reason) {
                    val latest = diagnostics.entries.value.firstOrNull()
                    latest != previous && latest?.detail == reason
                }
                noReceipt()
                assertEquals(0, rows().size)
            }
            present(12)
            val start = SystemClock.elapsedRealtime()
            await("offline receipt during continuous events") { receipt() != null }
            check(SystemClock.elapsedRealtime() - start < 6000)
            await("automatic diagnostic") { diagnostics.entries.value.any { it.detail.startsWith("自动识别 · 支出") } }
            SystemClock.sleep(7500)
            assertEquals(1850L, rows().single().amountCents)
            present(12)
            noReceipt()
            assertEquals(1, rows().size)
            present(14)
            await("personal qr receipt") { receipt() != null }
            await("personal qr persisted") { rows().any { it.amountCents == 1L } }
            val personalRow = rows().single { it.amountCents == 1L }
            assertEquals("王五", personalRow.merchant)
            SystemClock.sleep(5500)
            present(14)
            noReceipt()
            assertEquals(2, rows().size)
            val counters = shell("dumpsys activity service $component")
            check("connected=true fg=true" in counters && "receiptWindows=2 attachFailures=0" in counters)
            settings.setAccessibilityCaptureEnabled(false)
            expectForeground(false)
        } finally {
            settings.setAccessibilityCaptureEnabled(false)
            enable(false)
            shell("am force-stop $fixture")
        }
    }

    private fun receiptToEditorAndReplay(mode: String) {
        require(mode == "edit" || mode == "replay")
        check(shell("getprop ro.kernel.qemu") == "1" || shell("getprop ro.boot.qemu") == "1")
        check(shell("getprop ro.boot.qemu.avd_name") == "qh-receipt")
        assertEquals(android.os.Build.VERSION.SDK_INT >= 30, CaptureSettingsStore.supportsPaymentScreenshots(context))
        val store = CaptureSettingsStore.getInstance(context)
        val db = TuanJiDatabase.getInstance(context)
        fun rows() = runBlocking { db.transactionDao().getAllActiveEntities() }
        fun assertCorrection() = runBlocking {
            val row = rows().single { it.sourceDraftId == correctedId }
            assertEquals(2850L, row.amountCents)
            assertEquals("零食水果", db.categoryDao().getAllCategories().single { it.id == row.categoryId }.name)
            assertEquals("现金钱包", db.paymentAccountDao().getAllAccounts().single { it.id == row.paymentAccountId }.name)
        }
        if (mode == "edit") {
            check(rows().isEmpty())
            check(shell("settings get secure enabled_accessibility_services") in listOf("null", ""))
            runBlocking {
                ThemePreferences(context).setOnboardingCompleted(true)
                ThemePreferences(context).setBlockScreenshotsEnabled(true)
            }
            store.setAccessibilityAiClassifyEnabled(false)
            store.setAccessibilityAllowedPackages(setOf(fixture))
            store.setAccessibilityCaptureEnabled(true)
            enable(true)
            present(1)
            await("first receipt") { receipt() != null }
            val dump = shell("dumpsys window windows")
            val overlay = dump.split(Regex("""\n\s*Window #\d+ Window""")).single {
                it.contains("ty=ACCESSIBILITY_OVERLAY") && it.contains(context.packageName)
            }
            check(Regex("""\bSECURE\b""").containsMatchIn(overlay)) { "Receipt missing FLAG_SECURE" }
            enable(false)
            await("unbound overlay removed") { receipt() == null }
            assertEquals(1, rows().size)
            enable(true)
            present(1)
            noReceipt()
            assertEquals(1, rows().size)
            present(2)
            click("改分类", overlay = true)
            correctedId = requireNotNull(rows().maxBy { it.id }.sourceDraftId)
            await("editor opened") { receipt() == null && ui.rootInActiveWindow?.packageName == context.packageName }
            click("餐饮美食")
            click("零食水果")
            click("选账户")
            click("现金钱包")
            click("保存")
            await("edit persisted") { rows().singleOrNull { it.sourceDraftId == correctedId }?.paymentAccountId != null }
            context.getSharedPreferences("receipt_test", 0).edit().putString("id", correctedId).commit()
        } else {
            check(store.settings.value.accessibilityAllowedPackages == setOf(fixture))
            correctedId = requireNotNull(context.getSharedPreferences("receipt_test", 0).getString("id", null))
            // Android force-stops the target when starting a new instrumentation.
            enable(false)
            enable(true)
        }
        assertCorrection()
        present(2)
        noReceipt()
        assertEquals(2, rows().size)
        assertCorrection()
        if (mode == "replay") {
            present(3)
            click("撤销", overlay = true)
            await("undo persisted") { rows().size == 2 && receipt() == null }
            present(3)
            noReceipt()
            assertEquals(2, rows().size)
            assertCorrection()
            enable(false)
            store.setAccessibilityCaptureEnabled(false)
        }
    }

    private lateinit var correctedId: String

    private fun noReceipt() {
        repeat(15) {
            SystemClock.sleep(180)
            check(receipt() == null) { "duplicate or stale receipt" }
        }
    }
}

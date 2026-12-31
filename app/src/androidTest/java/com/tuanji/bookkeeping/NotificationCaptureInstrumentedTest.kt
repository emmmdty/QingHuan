package com.tuanji.bookkeeping

import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.capture.NotificationCaptureService
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.screens.autoBookkeepingOverview
import com.tuanji.bookkeeping.data.preferences.CaptureSettingsStore
import com.tuanji.bookkeeping.data.repository.AddReviewDraftResult
import com.tuanji.bookkeeping.data.repository.ReviewDraftStore
import com.tuanji.bookkeeping.data.security.KeystoreCrypto
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A14 仪器化测试：在真实 Android 通知服务上注入合成通知，验证
 * 1) 白名单 + 开启后只生成待核对草稿，原文不落盘；
 * 2) 重复通知不产生第二条草稿；
 * 3) 应用内关闭或系统撤回通知使用权后不再捕获。
 * 测试前后恢复通知监听设置、捕获开关/白名单与待核对文件，不污染现有数据。
 */
@RunWith(AndroidJUnit4::class)
class NotificationCaptureInstrumentedTest {

    @Test
    fun authorizationsAloneDoNotIndicateConnectedServices() {
        val enabled = TuanJiUiState(
            notificationCaptureEnabled = true, notificationAllowedPackages = setOf("test"),
            notificationListenerAuthorized = true, accessibilityServiceAuthorized = true,
            accessibilityCaptureEnabled = true, accessibilityAllowedPackages = setOf("test")
        )
        assertFalse(autoBookkeepingOverview(enabled).anyEffective)
        val partial = autoBookkeepingOverview(enabled.copy(notificationConnected = true))
        assertTrue(partial.notifyEffective)
        assertFalse(partial.a11yEffective)
        val live = enabled.copy(notificationConnected = true, accessibilityConnected = true)
        assertTrue(autoBookkeepingOverview(live).allEnabledEffective)
        assertFalse(autoBookkeepingOverview(live.copy(notificationListenerAuthorized = false)).notifyEffective)
        assertFalse(autoBookkeepingOverview(live.copy(accessibilityAllowedPackages = emptySet())).a11yEffective)
    }

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }.trim()
    }

    private fun waitUntil(timeoutMs: Long, stepMs: Long = 120L, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (runCatching(condition).getOrDefault(false)) return true
            Thread.sleep(stepMs)
        }
        return runCatching(condition).getOrDefault(false)
    }

    private fun post(tag: String, title: String, text: String) {
        // 合成通知的标题/正文统一不含空格，避免 UiAutomation.executeShellCommand 参数切分歧义。
        require(' ' !in tag && ' ' !in title && ' ' !in text)
        shell("cmd notification post -t $title $tag $text")
    }

    @Test
    fun syntheticNotification_dedupAndRevocation_restoresState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val capture = CaptureSettingsStore.getInstance(context)
        val store = ReviewDraftStore.getInstance(context)
        val dataFile = ReviewDraftStore.dataFileForTests(context)
        val oldFileBytes = if (dataFile.exists()) dataFile.readBytes() else null
        val oldEnabled = capture.settings.value.notificationCaptureEnabled
        val oldPackages = capture.settings.value.notificationAllowedPackages
        fun listeners() = shell("settings get secure enabled_notification_listeners")
            .split(':').filter { it.isNotBlank() && it != "null" }.toSet()
        val oldListeners = listeners()
        val component = ComponentName(context, NotificationCaptureService::class.java).flattenToString()
        val token = System.currentTimeMillis().toString()
        val ref = "ORD$token"
        val refDisabled = "DIS$token"
        val refRevoked = "REV$token"

        try {
            capture.setNotificationCaptureEnabled(true)
            capture.setAllowedPackages(setOf("com.android.shell"))
            shell("cmd notification allow_listener $component")
            val connected = waitUntil(10_000L) { NotificationCaptureService.connected }
            assertTrue("系统未绑定 NotificationCaptureService", connected)

            // 1) 白名单内支付通知 -> 生成一条待核对草稿
            val title = "瑞幸咖啡"
            val body = "您已支付18.50元订单号：$ref"
            post("tag_${token}_1", title, body)
            val created = waitUntil(5_000L) {
                store.snapshot().any { it.orderRef == ref && it.source == DraftSource.NOTIFICATION }
            }
            assertTrue("未捕获到合成通知草稿", created)
            val draft = store.snapshot().first { it.orderRef == ref }
            assertEquals(1850L, draft.amountCents)
            assertEquals("瑞幸咖啡", draft.merchant)
            assertEquals("com.android.shell", draft.sourcePackage)
            assertEquals(ReviewDraftStatus.PENDING, draft.status)
            assertEquals("EXPENSE", draft.direction)

            // 原文不落盘：解密文件只有解析后的字段，不含通知正文/订单号之间的正文片段
            val plain = String(KeystoreCrypto.decrypt(dataFile.readBytes()), Charsets.UTF_8)
            assertFalse("通知原文不应落盘", plain.contains("您已支付"))
            assertTrue(plain.contains("瑞幸咖啡"))

            // 2) 重复通知（不同系统通知 ID、同内容/同订单号）不产生第二条
            post("tag_${token}_2", title, body)
            Thread.sleep(900L)
            assertEquals(1, store.snapshot().count { it.orderRef == ref })

            // 验证码/失败通知即使来自白名单应用也不产生草稿
            val codeRef = "COD$token"
            post("tag_${token}_code", "银行", "验证码123456，支付88.00元订单号：$codeRef")
            post("tag_${token}_fail", "银行", "支付失败66.00元订单号：$codeRef")
            Thread.sleep(900L)
            assertFalse(store.snapshot().any { it.orderRef == codeRef })

            // 3) 应用内关闭捕获（撤权）后不再产生新草稿
            capture.setNotificationCaptureEnabled(false)
            post("tag_${token}_off", "星巴克", "支付成功77.70元订单号：$refDisabled")
            Thread.sleep(1_000L)
            assertFalse("关闭捕获后仍写入草稿", store.snapshot().any { it.orderRef == refDisabled })

            // 4) 系统撤回通知使用权后不再产生新草稿
            capture.setNotificationCaptureEnabled(true)
            shell("cmd notification disallow_listener $component")
            val disconnected = waitUntil(8_000L) { !NotificationCaptureService.connected }
            assertTrue("系统撤回通知使用权后服务仍保持连接", disconnected)
            post("tag_${token}_revoked", "麦当劳", "支付成功33.30元订单号：$refRevoked")
            Thread.sleep(1_000L)
            assertFalse("系统撤回通知使用权后仍写入草稿", store.snapshot().any { it.orderRef == refRevoked })

            // Re-authorize explicitly. Replayed orders stay deduplicated.
            shell("cmd notification allow_listener $component")
            assertTrue(waitUntil(10_000L) { NotificationCaptureService.connected })
            val next = "NEW$token"
            post("repeat_$token", title, body)
            post("resume_$token", "银行", "消费成功12.34元，余额￥920.00，订单号：$next")
            assertTrue(waitUntil(8_000L) { store.snapshot().any { it.orderRef == next && it.amountCents == 1234L } })
            assertEquals(1, store.snapshot().count { it.orderRef == ref })
            assertFalse(store.snapshot().any { it.orderRef == refRevoked })
        } finally {
            runCatching { shell("cmd statusbar collapse") }
            // 仅切换本应用的组件。UiAutomation 会把引号原样写入 settings，不能覆写整串授权。
            capture.setNotificationCaptureEnabled(false)
            val wasAllowed = oldListeners.any { ComponentName.unflattenFromString(it)?.flattenToString() == component }
            val restoreAction = if (wasAllowed) "allow_listener" else "disallow_listener"
            runCatching { shell("cmd notification $restoreAction $component") }
            // 恢复捕获开关/白名单
            capture.setNotificationCaptureEnabled(oldEnabled)
            capture.setAllowedPackages(oldPackages)
            // 恢复待核对草稿文件（丢弃测试产生的草稿）
            if (oldFileBytes != null) {
                dataFile.parentFile?.mkdirs()
                dataFile.writeBytes(oldFileBytes)
            } else if (dataFile.exists()) {
                dataFile.delete()
            }
            store.reloadFromDisk()
            assertTrue("通知监听授权未恢复", waitUntil(5_000L) { listeners() == oldListeners })
        }
    }
}

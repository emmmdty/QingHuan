package com.tuanji.bookkeeping.engine.bookkeeping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCaptureAdapterTest {

    private val wechatPkg = WechatCaptureAdapter.PACKAGE_NAME
    private val alipayPkg = "com.eg.android.AlipayGphone"
    private val unionPayPkg = "com.unionpay"

    @Test
    fun registryResolvesWechatAdapterAndFallsBackToGenericAdapter() {
        val registry = AppCaptureAdapterRegistry.Default
        assertTrue(registry.isRegistered(wechatPkg))
        assertFalse(registry.isRegistered(alipayPkg))
        assertSame(WechatCaptureAdapter, registry.forPackage(wechatPkg))

        val generic = registry.forPackage(alipayPkg)
        assertTrue(generic is GenericPaymentAdapter)
        assertEquals(alipayPkg, generic.packageName)
        assertTrue(generic.requiresUnlockedWindow)
        assertFalse(generic.supportsEventFallbackWhenRootNull)
        assertFalse(generic.blocksScreenshotFallbackWhenVisibleTextsUnparsed)

        assertTrue(WechatCaptureAdapter.requiresUnlockedWindow)
        assertTrue(WechatCaptureAdapter.supportsEventFallbackWhenRootNull)
        assertTrue(WechatCaptureAdapter.blocksScreenshotFallbackWhenVisibleTextsUnparsed)
    }

    @Test
    fun wechatAdapterEnforcesWindowIdentityLockPasswordAndResultClass() {
        val policy = AccessibilityCapturePolicy(enabled = true, allowedPackages = setOf(wechatPkg))
        val sampleTexts = listOf("支付成功", "¥15.00", "完成")

        // 命中支付结果页类名且窗口一致时接受，并缓存事件文本
        val ok = WechatCaptureAdapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = wechatPkg,
                windowId = 8,
                lastWindowPackage = wechatPkg,
                lastWindowClassName = "com.tencent.mm.plugin.wallet_core.ui.WalletPaidOrderUI",
                lastWindowId = 8,
                isPassword = false,
                isDeviceLocked = false,
                eventTexts = sampleTexts
            ),
            policy
        )
        assertTrue(ok.accepted)
        assertFalse(ok.resetActivePageKey)
        assertEquals(sampleTexts, ok.capturedEventTexts)

        // 窗口 ID 不一致 / 锁屏 / 密码输入页必须拒绝
        val mismatchedWindow = WechatCaptureAdapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = wechatPkg,
                windowId = 9,
                lastWindowPackage = wechatPkg,
                lastWindowClassName = "WalletPaidOrderUI",
                lastWindowId = 8,
                isPassword = false,
                isDeviceLocked = false,
                eventTexts = sampleTexts
            ),
            policy
        )
        assertFalse(mismatchedWindow.accepted)
        assertFalse(mismatchedWindow.resetActivePageKey)

        val locked = WechatCaptureAdapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = wechatPkg,
                windowId = 8,
                lastWindowPackage = wechatPkg,
                lastWindowClassName = "WalletPaidOrderUI",
                lastWindowId = 8,
                isPassword = false,
                isDeviceLocked = true,
                eventTexts = sampleTexts
            ),
            policy
        )
        assertFalse(locked.accepted)

        val password = WechatCaptureAdapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = wechatPkg,
                windowId = 8,
                lastWindowPackage = wechatPkg,
                lastWindowClassName = "WalletPaidOrderUI",
                lastWindowId = 8,
                isPassword = true,
                isDeviceLocked = false,
                eventTexts = sampleTexts
            ),
            policy
        )
        assertFalse(password.accepted)

        // 非结果页（如聊天界面）拒绝并要求重置 activePageKey
        val chatting = WechatCaptureAdapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = wechatPkg,
                windowId = 8,
                lastWindowPackage = wechatPkg,
                lastWindowClassName = "com.tencent.mm.ui.chatting.ChattingUI",
                lastWindowId = 8,
                isPassword = false,
                isDeviceLocked = false,
                eventTexts = sampleTexts
            ),
            policy
        )
        assertFalse(chatting.accepted)
        assertTrue(chatting.resetActivePageKey)
        assertNull(chatting.capturedEventTexts)

        // 详情页开启时接受事件但不把事件文本缓存为实时结果页文本
        val detailPolicy = AccessibilityCapturePolicy(
            enabled = true,
            allowedPackages = setOf(wechatPkg),
            allowDetailPage = true
        )
        val detailDecision = WechatCaptureAdapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = wechatPkg,
                windowId = 8,
                lastWindowPackage = wechatPkg,
                lastWindowClassName = "WalletBillDetailUI",
                lastWindowId = 8,
                isPassword = false,
                isDeviceLocked = false,
                eventTexts = sampleTexts
            ),
            detailPolicy
        )
        assertTrue(detailDecision.accepted)
        assertNull(detailDecision.capturedEventTexts)
    }

    @Test
    fun wechatAdapterExtractsFallbackTextsAndChecksTerminalStatusForScreenshot() {
        val policy = AccessibilityCapturePolicy(enabled = true, allowedPackages = setOf(wechatPkg))
        val eventLines = listOf("支付成功", "¥19.80", "账单详情", "完成")

        // 可见节点空白时使用事件文本并过滤成功标题后的账单详情入口
        val extracted = WechatCaptureAdapter.extractPageTexts(
            windowClassName = "WalletPaidOrderUI",
            windowId = 8,
            lastWindowPackage = wechatPkg,
            lastWindowId = 8,
            policy = policy,
            visibleTexts = emptyList(),
            eventTexts = eventLines,
            isDeviceLocked = false
        )
        assertNotNull(extracted)
        assertTrue(extracted!!.contains("支付成功"))
        assertTrue(extracted.contains("¥19.80"))
        assertFalse(extracted.contains("账单详情"))

        // 窗口不匹配或锁屏返回 null
        assertNull(
            WechatCaptureAdapter.extractPageTexts(
                windowClassName = "WalletPaidOrderUI",
                windowId = 9,
                lastWindowPackage = wechatPkg,
                lastWindowId = 8,
                policy = policy,
                visibleTexts = emptyList(),
                eventTexts = eventLines,
                isDeviceLocked = false
            )
        )
        assertNull(
            WechatCaptureAdapter.extractPageTexts(
                windowClassName = "WalletPaidOrderUI",
                windowId = 8,
                lastWindowPackage = wechatPkg,
                lastWindowId = 8,
                policy = policy,
                visibleTexts = emptyList(),
                eventTexts = eventLines,
                isDeviceLocked = true
            )
        )

        // 微信 AI 识屏必须具备终态状态词
        assertTrue(WechatCaptureAdapter.acceptsScreenshotExtraction(true, 1850L, "支付成功"))
        assertFalse(WechatCaptureAdapter.acceptsScreenshotExtraction(true, 1850L, "待支付"))
        assertFalse(WechatCaptureAdapter.acceptsScreenshotExtraction(true, 1850L, ""))
        assertFalse(WechatCaptureAdapter.acceptsScreenshotExtraction(false, 1850L, "支付成功"))
        assertFalse(WechatCaptureAdapter.acceptsScreenshotExtraction(true, null, "支付成功"))
    }

    @Test
    fun genericAdapterFollowsWhitelistScreenTriggerAndVisibleTextsDirectly() {
        val adapter = AppCaptureAdapterRegistry.forPackage(alipayPkg)
        val policy = AccessibilityCapturePolicy(enabled = true, allowedPackages = setOf(alipayPkg))

        val accepted = adapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = alipayPkg,
                windowId = 3,
                lastWindowPackage = null,
                lastWindowClassName = null,
                lastWindowId = -1,
                isPassword = false,
                isDeviceLocked = false
            ),
            policy
        )
        assertTrue(accepted.accepted)
        assertFalse(accepted.resetActivePageKey)

        val blocked = adapter.evaluateWindowEvent(
            WindowEventContext(
                packageName = unionPayPkg,
                windowId = 3,
                lastWindowPackage = null,
                lastWindowClassName = null,
                lastWindowId = -1,
                isPassword = false,
                isDeviceLocked = false
            ),
            policy
        )
        assertFalse(blocked.accepted)

        // 通用空白页类名触发与敏感页屏蔽
        val payResult = adapter.evaluateScreenTrigger("com.alipay.mobile.PayResultActivity", policy)
        assertTrue(payResult.shouldTrigger)
        assertFalse(payResult.isDetailPage)
        assertFalse(adapter.evaluateScreenTrigger("com.alipay.mobile.PayPasswordActivity", policy).shouldTrigger)

        // 通用适配器直接透传可见文本，且识屏不要求微信终态词
        val visible = listOf("支付成功", "¥28.50", "瑞幸咖啡")
        assertEquals(
            visible,
            adapter.extractPageTexts(
                windowClassName = "PayResultActivity",
                windowId = 3,
                lastWindowPackage = alipayPkg,
                lastWindowId = 3,
                policy = policy,
                visibleTexts = visible,
                eventTexts = listOf("ignored"),
                isDeviceLocked = false
            )
        )
        assertTrue(adapter.acceptsScreenshotExtraction(true, 2850L, ""))
        assertFalse(adapter.acceptsScreenshotExtraction(true, null, "支付成功"))
        assertTrue(adapter.isWindowConsistent(3, alipayPkg, "AnyActivity", 3, policy))

        // 锁屏与密码页必须拒绝通用适配器窗口事件和文本提取（防止锁屏隐私泄漏）
        assertTrue(adapter.requiresUnlockedWindow)
        assertFalse(
            adapter.evaluateWindowEvent(
                WindowEventContext(alipayPkg, 3, null, null, -1, isPassword = false, isDeviceLocked = true),
                policy
            ).accepted
        )
        assertFalse(
            adapter.evaluateWindowEvent(
                WindowEventContext(alipayPkg, 3, null, null, -1, isPassword = true, isDeviceLocked = false),
                policy
            ).accepted
        )
        assertEquals(
            null,
            adapter.extractPageTexts(
                windowClassName = "PayResultActivity",
                windowId = 3,
                lastWindowPackage = alipayPkg,
                lastWindowId = 3,
                policy = policy,
                visibleTexts = visible,
                eventTexts = emptyList(),
                isDeviceLocked = true
            )
        )
    }

    @Test
    fun customRegistryAllowsRegisteringNewPaymentAppAdapter() {
        val customUnionPay = object : AppCaptureAdapter {
            override val packageName: String = unionPayPkg
            override fun evaluateWindowEvent(
                context: WindowEventContext,
                policy: AccessibilityCapturePolicy
            ) = WindowEventDecision(accepted = policy.enabled && context.packageName == unionPayPkg)

            override fun evaluateScreenTrigger(
                windowClassName: String?,
                policy: AccessibilityCapturePolicy
            ) = ScreenTriggerDecision(shouldTrigger = windowClassName == "UnionPaySuccessActivity", sceneHint = "云闪付成功页")

            override fun extractPageTexts(
                windowClassName: String?,
                windowId: Int?,
                lastWindowPackage: String?,
                lastWindowId: Int,
                policy: AccessibilityCapturePolicy,
                visibleTexts: List<String>,
                eventTexts: List<String>,
                isDeviceLocked: Boolean
            ) = visibleTexts
        }
        val registry = AppCaptureAdapterRegistry(listOf(WechatCaptureAdapter, customUnionPay))
        assertEquals(setOf(wechatPkg, unionPayPkg), registry.registeredPackages())
        assertSame(customUnionPay, registry.forPackage(unionPayPkg))
        assertTrue(
            registry.forPackage(unionPayPkg)
                .evaluateScreenTrigger("UnionPaySuccessActivity", AccessibilityCapturePolicy(true, setOf(unionPayPkg)))
                .shouldTrigger
        )
    }
}

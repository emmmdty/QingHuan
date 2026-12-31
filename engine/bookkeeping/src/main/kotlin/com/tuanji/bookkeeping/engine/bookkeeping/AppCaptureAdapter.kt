package com.tuanji.bookkeeping.engine.bookkeeping

/**
 * 窗口事件上下文（纯数据模型，不依赖 Android 框架）。
 */
data class WindowEventContext(
    val packageName: String,
    val windowId: Int,
    val lastWindowPackage: String?,
    val lastWindowClassName: String?,
    val lastWindowId: Int,
    val isPassword: Boolean,
    val isDeviceLocked: Boolean,
    val eventTexts: List<String> = emptyList()
)

/**
 * 窗口事件过滤与事件文本缓冲决策。
 * - [accepted]: 是否继续进入页面检查调度
 * - [resetActivePageKey]: 当前窗口不再属于支付结果页时是否重置活跃页面键
 * - [capturedEventTexts]: 非 null 时用该文本覆盖本窗口的事件回退缓冲；null 表示保持原缓冲不变
 */
data class WindowEventDecision(
    val accepted: Boolean,
    val resetActivePageKey: Boolean = false,
    val capturedEventTexts: List<String>? = null
)

/**
 * 按应用解耦的无障碍捕获适配器（纯 Kotlin，遵守 R17 模块隔离约束）。
 * 后续新增支付宝、云闪付、美团等应用专属适配只需实现本接口并在 [AppCaptureAdapterRegistry] 注册。
 */
interface AppCaptureAdapter {
    /** 适配的目标应用包名。 */
    val packageName: String

    /** 窗口事件入口是否强制校验设备已解锁。 */
    val requiresUnlockedWindow: Boolean get() = false

    /** 当活动窗口根节点为空时，是否允许使用本窗口事件文本进行回退解析。 */
    val supportsEventFallbackWhenRootNull: Boolean get() = false

    /** 页面有可见文本但本地规则未命中时，是否禁止降级到 AI 识屏（防绕过失败/退款过滤）。 */
    val blocksScreenshotFallbackWhenVisibleTextsUnparsed: Boolean get() = false

    /** 判断当前窗口事件是否允许进入页面检查，并可选提取事件文本缓冲。 */
    fun evaluateWindowEvent(
        context: WindowEventContext,
        policy: AccessibilityCapturePolicy
    ): WindowEventDecision

    /** 空白页自动截屏与窗口类名触发判定。 */
    fun evaluateScreenTrigger(
        windowClassName: String?,
        policy: AccessibilityCapturePolicy
    ): ScreenTriggerDecision

    /** 校验当前活动窗口 ID 与类名是否仍与目标结果页一致。 */
    fun isWindowConsistent(
        windowId: Int?,
        lastWindowPackage: String?,
        lastWindowClassName: String?,
        lastWindowId: Int,
        policy: AccessibilityCapturePolicy
    ): Boolean = true

    /** 提取当前页面用于解析的文本；返回 null 表示放弃本次检查。 */
    fun extractPageTexts(
        windowClassName: String?,
        windowId: Int?,
        lastWindowPackage: String?,
        lastWindowId: Int,
        policy: AccessibilityCapturePolicy,
        visibleTexts: List<String>,
        eventTexts: List<String>,
        isDeviceLocked: Boolean
    ): List<String>?

    /** 校验 AI 识屏提取结果是否满足该应用的交易终态要求。 */
    fun acceptsScreenshotExtraction(
        isTransaction: Boolean,
        amountCents: Long?,
        statusText: String
    ): Boolean = isTransaction && amountCents != null
}

/**
 * 微信（com.tencent.mm）专属无障碍适配器：
 * 收拢微信窗口 ID 一致性、锁屏/密码页拦截、结果页事件文本回退、
 * 空白节点树触发与 AI 识屏终态状态校验。
 */
object WechatCaptureAdapter : AppCaptureAdapter {
    const val PACKAGE_NAME: String = "com.tencent.mm"
    private const val MAX_EVENT_TEXT_LINES = 24
    private const val MAX_EVENT_TEXT_LENGTH = 160

    override val packageName: String = PACKAGE_NAME
    override val requiresUnlockedWindow: Boolean = true
    override val supportsEventFallbackWhenRootNull: Boolean = true
    override val blocksScreenshotFallbackWhenVisibleTextsUnparsed: Boolean = true

    override fun evaluateWindowEvent(
        context: WindowEventContext,
        policy: AccessibilityCapturePolicy
    ): WindowEventDecision {
        if (!policy.enabled || context.packageName != PACKAGE_NAME || PACKAGE_NAME !in policy.allowedPackages) {
            return WindowEventDecision(accepted = false)
        }
        if (context.packageName != context.lastWindowPackage ||
            context.windowId != context.lastWindowId ||
            context.lastWindowId < 0 ||
            context.isPassword ||
            context.isDeviceLocked
        ) {
            return WindowEventDecision(accepted = false)
        }
        val decision = evaluateScreenTrigger(context.lastWindowClassName, policy)
        if (!decision.shouldTrigger) {
            return WindowEventDecision(accepted = false, resetActivePageKey = true)
        }
        val captured = if (!decision.isDetailPage && context.eventTexts.isNotEmpty()) {
            context.eventTexts.take(MAX_EVENT_TEXT_LINES).map { it.take(MAX_EVENT_TEXT_LENGTH) }
        } else {
            null
        }
        return WindowEventDecision(accepted = true, capturedEventTexts = captured)
    }

    override fun evaluateScreenTrigger(
        windowClassName: String?,
        policy: AccessibilityCapturePolicy
    ): ScreenTriggerDecision = AccessibilityScreenTriggerPolicy.evaluate(PACKAGE_NAME, windowClassName, policy)

    override fun isWindowConsistent(
        windowId: Int?,
        lastWindowPackage: String?,
        lastWindowClassName: String?,
        lastWindowId: Int,
        policy: AccessibilityCapturePolicy
    ): Boolean = lastWindowPackage == PACKAGE_NAME &&
        windowId != null &&
        windowId == lastWindowId &&
        evaluateScreenTrigger(lastWindowClassName, policy).shouldTrigger

    override fun extractPageTexts(
        windowClassName: String?,
        windowId: Int?,
        lastWindowPackage: String?,
        lastWindowId: Int,
        policy: AccessibilityCapturePolicy,
        visibleTexts: List<String>,
        eventTexts: List<String>,
        isDeviceLocked: Boolean
    ): List<String>? {
        if (lastWindowPackage != PACKAGE_NAME || (windowId != null && windowId != lastWindowId) || isDeviceLocked) {
            return null
        }
        return AccessibilityScreenTriggerPolicy.wechatResultTexts(
            windowClass = windowClassName,
            policy = policy,
            visible = visibleTexts,
            event = eventTexts
        )
    }

    override fun acceptsScreenshotExtraction(
        isTransaction: Boolean,
        amountCents: Long?,
        statusText: String
    ): Boolean = isTransaction && amountCents != null && AccessibilityPaymentParser.hasTerminalStatus(statusText)
}

/**
 * 通用支付/消费应用无障碍适配器（支付宝、云闪付、美团、京东、银行等）。
 */
class GenericPaymentAdapter(
    override val packageName: String
) : AppCaptureAdapter {
    override val requiresUnlockedWindow: Boolean = true

    override fun evaluateWindowEvent(
        context: WindowEventContext,
        policy: AccessibilityCapturePolicy
    ): WindowEventDecision {
        if (context.isDeviceLocked || context.isPassword) {
            return WindowEventDecision(accepted = false)
        }
        val cleanPkg = context.packageName.trim()
        val allowed = policy.enabled && cleanPkg.isNotEmpty() && cleanPkg in policy.allowedPackages
        return WindowEventDecision(accepted = allowed)
    }

    override fun evaluateScreenTrigger(
        windowClassName: String?,
        policy: AccessibilityCapturePolicy
    ): ScreenTriggerDecision = AccessibilityScreenTriggerPolicy.evaluate(packageName, windowClassName, policy)

    override fun extractPageTexts(
        windowClassName: String?,
        windowId: Int?,
        lastWindowPackage: String?,
        lastWindowId: Int,
        policy: AccessibilityCapturePolicy,
        visibleTexts: List<String>,
        eventTexts: List<String>,
        isDeviceLocked: Boolean
    ): List<String>? = if (isDeviceLocked) null else visibleTexts
}

/**
 * 应用捕获适配器注册表：优先返回专属适配器，未登记包名回退至 [GenericPaymentAdapter]。
 */
class AppCaptureAdapterRegistry(
    adapters: List<AppCaptureAdapter> = listOf(WechatCaptureAdapter)
) {
    private val adapterByPackage: Map<String, AppCaptureAdapter> =
        adapters.associateBy { it.packageName.trim() }.filterKeys { it.isNotEmpty() }

    fun forPackage(packageName: String): AppCaptureAdapter {
        val clean = packageName.trim()
        return adapterByPackage[clean] ?: GenericPaymentAdapter(clean)
    }

    fun isRegistered(packageName: String): Boolean = packageName.trim() in adapterByPackage

    fun registeredPackages(): Set<String> = adapterByPackage.keys

    companion object {
        val Default: AppCaptureAdapterRegistry = AppCaptureAdapterRegistry()

        fun forPackage(packageName: String): AppCaptureAdapter = Default.forPackage(packageName)
    }
}

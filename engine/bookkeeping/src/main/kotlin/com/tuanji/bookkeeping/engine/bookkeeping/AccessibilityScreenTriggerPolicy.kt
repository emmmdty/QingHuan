package com.tuanji.bookkeeping.engine.bookkeeping

/**
 * 无障碍页面节点文本空白（例如新版微信云控屏蔽节点树）时的窗口类名自动截屏触发策略：
 * - 纯函数，不依赖 Android；
 * - 明确排除密码输入页、普通聊天主界面、桌面和列表页，严禁在敏感输入页触发自动截屏；
 * - 仅当白名单应用的当前窗口类名命中已知支付成功/转账结果/红包详情/收款结果页时，返回可触发状态。
 */
data class ScreenTriggerDecision(
    val shouldTrigger: Boolean,
    val isDetailPage: Boolean = false,
    val sceneHint: String = ""
)

object AccessibilityScreenTriggerPolicy {

    /** 敏感/普通界面黑名单：命中任一关键字一律拒绝自动截屏。 */
    private val blockedClassTokens = listOf(
        "launcherui",
        "pwd",
        "password",
        "passcode",
        "pin",
        "keyboard",
        "login",
        "auth",
        "verify",
        "biometric",
        "fingerprint",
        "face",
        "camera",
        "scan",
        "qrcode",
        "settings",
        "setting",
        "chatting",
        "conversation",
        "contact",
        "timeline",
        "sns",
        "webview",
        "browser",
        "search",
        "home",
        "mainactivity",
        "indexui",
        "billlist",
        "recordlist",
        "tradelist",
        "listui"
    )

    /** 微信已知支付结果/转账/红包终态窗口类名（不区分大小写，只匹配完整简单类名）。 */
    private val wechatRealtimeClasses = listOf(
        "walletpaidorderui" to "微信支付结果页",
        "walletorderinfonewui" to "微信支付结果页",
        "walletorderinfooldui" to "微信支付结果页",
        "walletorderinfoui" to "微信支付结果页",
        "remittanceresultnewui" to "微信转账结果页",
        "remittanceresultoldui" to "微信转账结果页",
        "remittanceresultui" to "微信转账结果页",
        "remittancedetailui" to "微信转账状态页",
        "luckymoneydetailui" to "微信红包详情页",
        "luckymoneybusidetailui" to "微信红包详情页"
    )

    /** 跨应用通用实时支付结果页窗口类名特征。 */
    private val genericRealtimeTokens = listOf(
        "payresult" to "支付结果页",
        "paysuccess" to "支付成功页",
        "paidorder" to "支付完成页",
        "paymentresult" to "支付结果页",
        "paymentsuccess" to "支付成功页",
        "transfersuccess" to "转账成功页",
        "transferresult" to "转账结果页",
        "remittanceresult" to "转账结果页",
        "luckymoneydetail" to "红包领取页",
        "redpacketdetail" to "红包领取页",
        "hongbaodetail" to "红包领取页"
    )

    /** 单笔账单详情页类名（仅在开启「账单详情页补录」时自动触发）。 */
    private val detailPageTokens = listOf(
        "billdetail" to "账单详情页",
        "tradedetail" to "交易详情页",
        "orderdetail" to "订单详情页",
        "recorddetail" to "交易详情页",
        "voucherdetail" to "电子回单页"
    )

    /** 单个事件只供当前窗口本地读取。不与其他事件拼接，不持久化。 */
    fun wechatResultTexts(
        windowClass: String?, policy: AccessibilityCapturePolicy,
        visible: List<String>, event: List<String>
    ): List<String> {
        val decision = evaluate("com.tencent.mm", windowClass, policy)
        if (!decision.shouldTrigger) return emptyList()
        val texts = visible.ifEmpty { event }
        if (decision.isDetailPage) return texts
        val status = texts.joinToString("").filterNot(Char::isWhitespace)
        if (!AccessibilityPaymentParser.hasTerminalStatus(status)) return emptyList()
        // 只忽略已知结果窗口成功标题之后的独立入口。页首详情标题、列表及正文仍交给解析器拦截。
        val lines = texts.flatMap { it.lines() }
        val heading = lines.indexOfFirst { it.trim() in setOf("支付成功", "付款成功", "支付完成", "付款完成") }
        if (heading < 0) return texts
        return lines.filterIndexed { index, line ->
            index <= heading || line.trim() !in setOf("账单详情", "交易详情", "查看账单详情", "查看交易详情")
        }
    }

    fun evaluate(
        packageName: String,
        windowClassName: String?,
        policy: AccessibilityCapturePolicy
    ): ScreenTriggerDecision {
        if (!policy.enabled) return ScreenTriggerDecision(false)
        val pkg = packageName.trim()
        if (pkg.isEmpty() || pkg !in policy.allowedPackages) return ScreenTriggerDecision(false)
        val rawClass = windowClassName?.trim().orEmpty()
        if (rawClass.isEmpty()) return ScreenTriggerDecision(false)

        val lowerFull = rawClass.lowercase()
        val simpleName = lowerFull.substringAfterLast('.')
        if (simpleName.isEmpty() || simpleName in setOf("framelayout", "linearlayout", "relativelayout", "view", "viewgroup", "dialog", "alertdialog", "popupwindow", "toast")) {
            return ScreenTriggerDecision(false)
        }
        if (blockedClassTokens.any { simpleName.contains(it) }) {
            return ScreenTriggerDecision(false)
        }

        if (pkg == "com.tencent.mm") {
            wechatRealtimeClasses.firstOrNull { (token, _) ->
                simpleName == token
            }?.let { (_, hint) ->
                return ScreenTriggerDecision(shouldTrigger = true, isDetailPage = false, sceneHint = hint)
            }
        }

        if (pkg != "com.tencent.mm") genericRealtimeTokens.firstOrNull { (token, _) ->
            simpleName.contains(token)
        }?.let { (_, hint) ->
            return ScreenTriggerDecision(shouldTrigger = true, isDetailPage = false, sceneHint = hint)
        }

        if (policy.allowDetailPage && (pkg != "com.tencent.mm" ||
                simpleName in setOf("walletbilldetailui", "walletorderdetailui", "wallettradedetailui"))) {
            detailPageTokens.firstOrNull { (token, _) ->
                simpleName.contains(token)
            }?.let { (_, hint) ->
                return ScreenTriggerDecision(shouldTrigger = true, isDetailPage = true, sceneHint = hint)
            }
        }

        return ScreenTriggerDecision(false)
    }
}

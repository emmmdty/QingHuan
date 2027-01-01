package com.tuanji.bookkeeping.domain

/** 在线 AI 外发范围。智记手选图片逐次确认，无障碍识屏另由 CapturePrivacyGate 检查。 */
enum class AiSendScope(
    val label: String,
    val description: String,
    val defaultEnabled: Boolean
) {
    HISTORY("对话历史", "同会话最近对话文字，排除仅本地处理、文件、记忆管理和工具回执", true),
    CATEGORIES("分类名录", "你的收支分类名称，复盘时包括分类支出变化汇总", true),
    LEDGERS("账本标签", "你的账本名称", true),
    PLATFORMS("消费平台", "你的消费平台名称", true),
    ACCOUNTS("支付账户", "你的支付账户名称", true),
    PEOPLE("关联人", "你的关联人姓名（较敏感，默认不发送）", false),
    ANALYSIS_EXTRAS("资产与关联人汇总", "复盘时额外发送资产盘点、损耗与关联人支出汇总", true),
    MERCHANTS("商户与备注", "按需发送候选账单的商户和备注，以及复盘的商户变化，可能包含姓名或昵称", true),
    IMAGES("图片识图", "智记手选图片逐次确认。无障碍识屏可直接发送整页截图和分类", true)
}

data class AiSendScopes(
    val sendHistory: Boolean = true,
    val sendCategories: Boolean = true,
    val sendLedgers: Boolean = true,
    val sendPlatforms: Boolean = true,
    val sendAccounts: Boolean = true,
    val sendPeople: Boolean = false,
    val sendAnalysisExtras: Boolean = true,
    val sendImages: Boolean = true,
    val sendMerchants: Boolean = true
) {
    val contextEnabled: Boolean
        get() = sendHistory || sendCategories || sendLedgers || sendPlatforms ||
            sendAccounts || sendAnalysisExtras || sendMerchants

    fun isEnabled(scope: AiSendScope): Boolean = when (scope) {
        AiSendScope.HISTORY -> sendHistory
        AiSendScope.CATEGORIES -> sendCategories
        AiSendScope.MERCHANTS -> sendMerchants
        AiSendScope.LEDGERS -> sendLedgers
        AiSendScope.PLATFORMS -> sendPlatforms
        AiSendScope.ACCOUNTS -> sendAccounts
        AiSendScope.PEOPLE -> sendPeople
        AiSendScope.ANALYSIS_EXTRAS -> sendAnalysisExtras
        AiSendScope.IMAGES -> sendImages
    }

    fun with(scope: AiSendScope, enabled: Boolean): AiSendScopes = when (scope) {
        AiSendScope.HISTORY -> copy(sendHistory = enabled)
        AiSendScope.CATEGORIES -> copy(sendCategories = enabled)
        AiSendScope.MERCHANTS -> copy(sendMerchants = enabled)
        AiSendScope.LEDGERS -> copy(sendLedgers = enabled)
        AiSendScope.PLATFORMS -> copy(sendPlatforms = enabled)
        AiSendScope.ACCOUNTS -> copy(sendAccounts = enabled)
        AiSendScope.PEOPLE -> copy(sendPeople = enabled)
        AiSendScope.ANALYSIS_EXTRAS -> copy(sendAnalysisExtras = enabled)
        AiSendScope.IMAGES -> copy(sendImages = enabled)
    }

    fun withContextEnabled(enabled: Boolean): AiSendScopes = copy(
        sendHistory = enabled,
        sendCategories = enabled,
        sendLedgers = enabled,
        sendPlatforms = enabled,
        sendAccounts = enabled,
        sendAnalysisExtras = enabled,
        sendMerchants = enabled
    )

    companion object {
        val contextScopes: List<AiSendScope> = listOf(
            AiSendScope.HISTORY,
            AiSendScope.CATEGORIES,
            AiSendScope.LEDGERS,
            AiSendScope.PLATFORMS,
            AiSendScope.ACCOUNTS,
            AiSendScope.ANALYSIS_EXTRAS,
            AiSendScope.MERCHANTS
        )

        fun defaults(): AiSendScopes = AiSendScopes()

        fun minimal(): AiSendScopes = AiSendScopes(
            sendHistory = false,
            sendCategories = false,
            sendLedgers = false,
            sendPlatforms = false,
            sendAccounts = false,
            sendPeople = false,
            sendAnalysisExtras = false,
            sendImages = true,
            sendMerchants = false
        )
    }
}

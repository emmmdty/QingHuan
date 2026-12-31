package com.tuanji.bookkeeping.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class RootType(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    EXCLUDED("不计收支")
}

@Serializable
enum class AccountGroupType(val label: String, val defaultLiability: Boolean = false) {
    E_WALLET("电子钱包", false),
    DEBIT_CARD("银行储蓄卡", false),
    CREDIT("信用支付", true),
    INVESTMENT("理财投资", false),
    STORED_VALUE("储值卡/预付卡", false),
    CASH("现金", false)
}

@Serializable
enum class AmortizationItemType(val label: String) {
    SUBSCRIPTION("周期订阅"),
    DURABLE_ASSET("大件耐用物")
}

@Serializable
enum class AmortizationStatus(val label: String) {
    ACTIVE("服役中"),
    IDLE("闲置中"),
    RETIRED("已退役"),
    SOLD("已出二手")
}

@Serializable
enum class AiProviderCategory(val label: String) {
    TOKEN_PLAN("订阅套餐"),
    STANDARD("官方按量"),
    CUSTOM("自定义")
}

@Serializable
enum class AiProtocol(val label: String) {
    OPENAI_COMPATIBLE("OpenAI 协议"),
    ANTHROPIC_COMPATIBLE("Anthropic 协议")
}

@Serializable
enum class ThinkingEffort(val label: String, val apiValue: String) {
    OFF("关闭思考", "none"),
    LOW("轻度思考", "low"),
    MEDIUM("中度思考", "medium"),
    HIGH("深度思考", "high")
}

@Serializable
enum class ChatRole {
    USER,
    ASSISTANT
}

@Serializable
enum class ChatPayloadType {
    TEXT,
    DRAFT_TRANSACTIONS,
    ANALYSIS_REPORT
}

@Serializable
enum class OffsetKind(val label: String) {
    REFUND("退款"),
    REIMBURSEMENT("报销")
}

@Serializable
enum class RecurringCycle(val label: String) {
    DAILY("每天"),
    WEEKLY("每周"),
    MONTHLY("每月"),
    QUARTERLY("每季"),
    YEARLY("每年"),
    CUSTOM_DAYS("自定义天数")
}

@Serializable
enum class RecurringOccurrenceStatus(val label: String) {
    PENDING("待确认"),
    CONFIRMED("已入账"),
    SKIPPED("已跳过"),
    CANCELLED("已取消")
}

@Serializable
enum class EventPaymentKind(val label: String) {
    ADVANCE("垫付/实付"),
    SETTLEMENT("结算")
}

enum class EventBalanceDirection(val label: String) {
    RECEIVABLE("应收"),
    PAYABLE("应付")
}

@Serializable
enum class EventBalanceStatus(val label: String) {
    OPEN("待结清"),
    PARTIAL("部分结清"),
    SETTLED("已结清")
}

enum class AppThemeId(
    val displayName: String,
    val subtitle: String,
    val previewPrimaryHex: Long,
    val previewBgHex: Long,
    val isDark: Boolean = false
) {
    YUNXIU_JADE("云岫玉露", "日间主打 · 青铜钱双玉弧 · 玉雾瓷卡", 0xFF1F6959, 0xFFEFF6F3, false),
    XUANTIAN_STAR("玄天星象", "夜间主打 · 黑曜鎏金 · 浑天星仪", 0xFFDFC080, 0xFF081115, true),
    SUJIAN_SCROLL("素笺道卷", "雅致人文 · 宣纸松烟 · 五龙玉玺", 0xFF242A26, 0xFFF5EFE2, false),
    QINGBI_GLASS("青碧琉璃", "流体琉璃 · 冰青折射 · 琉璃玉璧", 0xFF0B7080, 0xFFE2F4F8, false)
}

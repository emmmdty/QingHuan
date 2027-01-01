package com.tuanji.bookkeeping.ai

import com.tuanji.bookkeeping.domain.AiUsageMetrics
import com.tuanji.bookkeeping.core.model.MoneyParseResult
import com.tuanji.bookkeeping.core.model.MoneyParser
import com.tuanji.bookkeeping.data.local.entity.AiChatMessageEntity
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.data.model.ChatRole
import com.tuanji.bookkeeping.domain.FormatUtils
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.YearMonth

@Serializable
data class AppAction(
    val action: String,
    val value: String,
    val month: String = "",
    val previous: String? = null
)

/** 模型只给出枚举或参数。路由、按钮文案、修改前的值全部由客户端决定。 */
internal object AiAppTool {
    val pages = mapOf(
        "PROVIDERS" to ("AI 服务商" to "ai/providers"),
        "VOICE" to ("AI 与语音" to "mine/ai_voice"),
        "AUTO" to ("自动记账" to "mine/auto"),
        "ACCESSIBILITY" to ("无障碍设置" to "mine/auto/accessibility"),
        "NOTIFICATIONS" to ("通知使用权" to "mine/auto/notification"),
        "SECURITY" to ("隐私安全" to "mine/data/security"),
        "DATA" to ("数据管理" to "mine/data"),
        "IMPORT" to ("导入账单" to "data/import"),
        "TRASH" to ("回收站" to "mine/data/recycle"),
        "THEME" to ("主题" to "mine/appearance/theme"),
        "SHORTCUTS" to ("快捷入口" to "mine/shortcuts"),
        "MEMORY" to ("记账习惯" to "mine/taxonomy/habit"),
        "HISTORY" to ("历史会话" to "ai/history"),
        "CATALOG" to ("资料管理" to "mine/catalog"),
        "GUIDE" to ("使用指南" to "mine/guide"),
        "RECURRING" to ("周期账单" to "home/recurring"),
        "REVIEW" to ("待核对" to "home/review"),
        "TEMPLATES" to ("常用模板" to "home/templates"),
        "RECEIVABLES" to ("待收款" to "home/receivables"),
        "BUDGET" to ("预算" to "bills/budget")
    )
    private val keywords = linkedMapOf(
        "通知捕获" to "NOTIFICATIONS", "资产数字" to "SECURITY", "聊过的对话" to "HISTORY",
        "历史对话" to "HISTORY", "账单文件导进来" to "IMPORT", "导成表格" to "DATA",
        "无障碍" to "ACCESSIBILITY", "通知使用权" to "NOTIFICATIONS", "通知权限" to "NOTIFICATIONS",
        "自动记账" to "AUTO", "应用锁" to "SECURITY", "隐私" to "SECURITY", "防截屏" to "SECURITY",
        "备份" to "DATA", "导出" to "DATA", "数据管理" to "DATA", "导入" to "IMPORT",
        "主题" to "THEME", "资产金额" to "SECURITY", "预算" to "BUDGET", "提醒设置" to "PROVIDERS",
        "智记提醒" to "PROVIDERS", "外部AI" to "PROVIDERS", "服务商" to "PROVIDERS", "模型设置" to "PROVIDERS",
        "语音包" to "VOICE", "指南" to "GUIDE", "使用说明" to "GUIDE", "桌面小组件" to "SHORTCUTS",
        "悬浮球" to "SHORTCUTS", "历史会话" to "HISTORY", "记账习惯" to "MEMORY", "分类管理" to "CATALOG",
        "账户管理" to "CATALOG", "会话管理" to "HISTORY", "待核对" to "REVIEW", "待收款" to "RECEIVABLES"
    )
    fun page(text: String): String? {
        val compact = text.filterNot(Char::isWhitespace)
        if (Regex("清空|永久删除|删除账单|批量|记一笔|同时|然后|快照|检查点").containsMatchIn(compact)) return null
        if (compact !in keywords && !Regex("打开|启用|授权|关闭|配置|切换|更换|换成|换个|改成|改到|设为|设到|设置|调整|改为|调为|调到|开启|跳转|隐藏|藏起来|备份|导入|导进来|导出|导成表格|怎么|如何|在哪里|在哪儿").containsMatchIn(compact)) return null
        return keywords.entries.firstOrNull { it.key in compact }?.value
    }
    fun open(target: String, usage: AiUsageMetrics? = null): AiChatMessageEntity? {
        val label = pages[target]?.first ?: return null
        return reply("点下方按钮打开「$label」。需要授权或选择文件的步骤由你在手机上完成。", AppAction("OPEN", target), usage)
    }
    fun decode(args: JsonObject, text: String, month: YearMonth, usage: AiUsageMetrics?): AiChatMessageEntity? {
        fun arg(key: String) = (args[key] as? JsonPrimitive)?.content.orEmpty()
        val value = arg("value")
        if (arg("action") == "OPEN") return open(value, usage)
        val request = text.filterNot(Char::isWhitespace).trimEnd('。', '！', '!')
            .replaceFirst(Regex("^(?:麻烦|请)?(?:帮我|给我)?(?:把|将)?"), "")
        return when (arg("action")) {
            "SET_THEME" -> {
                val theme = AppThemeId.entries.singleOrNull { it.displayName == value } ?: return null
                val switch = "(?:切换|换|改|设|设置)(?:到|成|为)?"
                val name = Regex.escape(theme.displayName)
                if (!Regex("(?:主题$switch$name|$switch(?:主题(?:为|到|成)?)?$name(?:主题)?|使用$name(?:主题)?)").matches(request)) return null
                reply("主题切换为「$value」", AppAction("SET_THEME", theme.name), usage)
            }
            "SET_BUDGET" -> {
                val amount = Regex("""(?:(?:本月|这个月|当月|月度)的?总?预算|总预算)(?:设置|设|调整|调|改|定)(?:到|为|成)(\d+(?:\.\d{1,2})?)元?""")
                    .matchEntire(request)?.groupValues?.get(1) ?: return null
                val cents = (MoneyParser.parseToCents(value) as? MoneyParseResult.Ok)?.cents ?: return null
                if (cents <= 0 || (MoneyParser.parseToCents(amount) as? MoneyParseResult.Ok)?.cents != cents) return null
                reply("$month 总预算设为 ${FormatUtils.formatYuan(cents)}", AppAction("SET_BUDGET", cents.toString(), month.toString()), usage)
            }
            "HIDE_ASSETS" -> {
                if (value != "true" || !Regex("隐藏资产(?:金额|数字)|资产(?:金额|数字)(?:设为隐藏|先?隐藏|先?藏起来)").matches(request)) return null
                reply("已隐藏资产金额", AppAction("HIDE_ASSETS", value), usage)
            }
            else -> null
        }
    }
    private fun reply(content: String, app: AppAction, usage: AiUsageMetrics?) = AiChatMessageEntity(
        role = ChatRole.ASSISTANT, content = content,
        payloadJson = AiMessageCodec.encodeTextMeta(AiTextMessagePayload(usage = usage, appAction = app))
    )
}

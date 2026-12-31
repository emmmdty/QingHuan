package com.tuanji.bookkeeping.widget

import com.tuanji.bookkeeping.domain.FormatUtils

/** 小组件文案策略：纯逻辑，便于 JVM 单测锁定隐私规则（T09）。 */
data class WidgetLabels(val title: String, val subtitle: String)

object WidgetLabelPolicy {
    const val FALLBACK_TITLE = "快捷记账"
    const val FALLBACK_SUBTITLE = "打开应用查看账单"
    const val LOCKED_TITLE = "账本已锁定"
    const val LOCKED_SUBTITLE = "解锁后查看金额"

    val fallback = WidgetLabels(FALLBACK_TITLE, FALLBACK_SUBTITLE)
    val locked = WidgetLabels(LOCKED_TITLE, LOCKED_SUBTITLE)

    fun resolve(
        lockEnabled: Boolean,
        thisMonthCount: Int,
        netExpenseCents: Long
    ): WidgetLabels {
        if (lockEnabled) return locked
        if (thisMonthCount == 0 && netExpenseCents == 0L) return fallback
        return WidgetLabels(
            title = "本月已记 $thisMonthCount 笔",
            // observeTotals 是全库累计口径，文案按“累计”写，避免误导为本月支出。
            subtitle = "累计支出 ${FormatUtils.formatYuan(netExpenseCents)}"
        )
    }
}

package com.tuanji.bookkeeping.domain

/** 账单记录的录入来源分类：手动无标识，智记标 AI，自动记账标自动。 */
enum class TransactionEntrySource {
    MANUAL,
    AI,
    AUTO
}

object TransactionSourceBadge {
    fun resolve(sourceDraftId: String?, createdByAi: Boolean): TransactionEntrySource {
        val draftId = sourceDraftId?.trim().orEmpty()
        return when {
            draftId.startsWith("a11y_") ||
                draftId.startsWith("notif_") ||
                draftId.startsWith("recurring:") -> TransactionEntrySource.AUTO
            createdByAi -> TransactionEntrySource.AI
            else -> TransactionEntrySource.MANUAL
        }
    }

    /** 账单列表紧凑徽标文案；手动记账返回 null（不显示标识）。 */
    fun listBadgeLabel(source: TransactionEntrySource): String? = when (source) {
        TransactionEntrySource.AI -> "AI"
        TransactionEntrySource.AUTO -> "自动"
        TransactionEntrySource.MANUAL -> null
    }

    /** 账单详情页来源胶囊文案；手动记账返回 null（不显示标识）。 */
    fun detailBadgeLabel(source: TransactionEntrySource): String? = when (source) {
        TransactionEntrySource.AI -> "AI 记账"
        TransactionEntrySource.AUTO -> "自动记账"
        TransactionEntrySource.MANUAL -> null
    }

    /** 账单搜索匹配用来源词，兼容搜 AI / 智记 / 自动 / 手动。 */
    fun searchSourceLabel(source: TransactionEntrySource): String = when (source) {
        TransactionEntrySource.AI -> "AI 智记"
        TransactionEntrySource.AUTO -> "自动"
        TransactionEntrySource.MANUAL -> "手动"
    }
}

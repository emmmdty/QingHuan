package com.tuanji.bookkeeping.domain

/**
 * 活动账单元的分摊计算（分）。
 * 默认均分；除不尽的零头计入发起人（下标 0，通常为“我”），保证合计严格等于总额。
 */
object EventSplitCalculator {

    const val MIN_PARTICIPANTS = 1
    const val MAX_PARTICIPANTS = 20

    fun splitEqual(totalCents: Long, participantCount: Int): List<Long> {
        require(totalCents > 0L) { "分摊金额必须大于 0" }
        require(participantCount in MIN_PARTICIPANTS..MAX_PARTICIPANTS) {
            "参与人数需在 $MIN_PARTICIPANTS-$MAX_PARTICIPANTS 人之间"
        }
        require(totalCents >= participantCount.toLong()) { "金额太小，无法拆分为 $participantCount 份" }
        val base = totalCents / participantCount
        val shares = MutableList(participantCount) { base }
        shares[0] += totalCents - base * participantCount
        return shares
    }
}

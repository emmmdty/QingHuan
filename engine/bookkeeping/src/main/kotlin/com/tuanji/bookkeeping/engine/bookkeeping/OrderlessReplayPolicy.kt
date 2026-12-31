package com.tuanji.bookkeeping.engine.bookkeeping

/**
 * 无订单号支付页的跨进程重放状态：只保留页面哈希、访问 salt 与时间戳，
 * 不存页面原文、金额、商户或交易 ID。
 */
data class OrderlessReplayState(
    val lastPageKey: String,
    val lastVisitSalt: String,
    val lastSuccessAtMillis: Long
)

data class OrderlessReplayDecision(
    val visitSalt: String,
    val isCrossProcessReplay: Boolean
)

/**
 * 无订单号页面的跨进程重放判重策略（纯函数，JVM 可直接测试）：
 * - 若进程被杀重启后仍在 TTL（默认 5 分钟）内重现完全相同的页面哈希（lastPageKey），复用原 visitSalt，
 *   解析器生成同一 draftId，从而在落库前被幂等拦截，不重复记账；
 * - 若页面内容发生变化（例如新的一笔支付时间/对象/按钮文本不同）或超过 TTL，则签发新的 visitSalt，
 *   避免把 genuinely 新支付误合并。
 */
object OrderlessReplayPolicy {

    const val DEFAULT_TTL_MILLIS: Long = 5 * 60_000L

    fun resolve(
        persisted: OrderlessReplayState?,
        currentPageKey: String,
        nowMillis: Long,
        ttlMillis: Long = DEFAULT_TTL_MILLIS,
        newSaltProvider: () -> String
    ): OrderlessReplayDecision {
        if (persisted != null &&
            persisted.lastPageKey.isNotBlank() &&
            persisted.lastVisitSalt.isNotBlank() &&
            persisted.lastPageKey == currentPageKey &&
            nowMillis >= persisted.lastSuccessAtMillis &&
            (nowMillis - persisted.lastSuccessAtMillis) <= ttlMillis
        ) {
            return OrderlessReplayDecision(
                visitSalt = persisted.lastVisitSalt,
                isCrossProcessReplay = true
            )
        }
        return OrderlessReplayDecision(
            visitSalt = newSaltProvider(),
            isCrossProcessReplay = false
        )
    }
}

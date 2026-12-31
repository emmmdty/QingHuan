package com.tuanji.bookkeeping.ui.components

import java.time.Duration
import java.time.ZonedDateTime

/**
 * 距下一个本地零点的时长。DST 切换日由 atStartOfDay(zone) 正确处理。
 * 单独放在无 Android/Compose 依赖的文件里，便于 JVM 单测直接调用。
 */
fun nextMidnight(now: ZonedDateTime): Duration {
    val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
    val duration = Duration.between(now, next)
    return if (duration.isNegative || duration.isZero) Duration.ofDays(1) else duration
}

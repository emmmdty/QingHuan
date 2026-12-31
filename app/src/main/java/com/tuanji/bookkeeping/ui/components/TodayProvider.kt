package com.tuanji.bookkeeping.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * 全局唯一的“今天”来源。各页面不要再各自 `remember { LocalDate.now() }`，
 * 否则跨日/跨月后停留在前台的页面会继续显示昨天的日期。
 *
 * ProvideToday 挂在根 Composable 上；子页面用 `val today by LocalToday.current` 读取。
 */
val LocalToday = compositionLocalOf<State<LocalDate>> {
    error("LocalToday 未初始化：请用 ProvideToday 包住根 Composable")
}

/** 生命周期感知：随根 Composable 退出组合自动取消计时协程。 */
@Composable
fun ProvideToday(content: @Composable () -> Unit) {
    val today by produceState(initialValue = LocalDate.now()) {
        while (true) {
            val now = ZonedDateTime.now()
            delay(nextMidnight(now).toMillis().coerceAtLeast(1L))
            value = LocalDate.now()
        }
    }
    // rememberUpdatedState 保证下游拿到的 State 实例稳定，但 value 永远是最新的一天。
    val todayState = rememberUpdatedState(today)
    CompositionLocalProvider(LocalToday provides todayState) {
        content()
    }
}

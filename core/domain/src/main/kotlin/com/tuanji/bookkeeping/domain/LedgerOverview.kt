package com.tuanji.bookkeeping.domain

import java.time.LocalDate

/**
 * 全库账单概览（由 SQL 聚合与轻量事件时间流推导），供「我的」页、AI 欢迎页等长期展示使用，
 * 不再依赖把全部账单明细常驻在 UiState 中。
 */
data class LedgerOverview(
    val activeCount: Int = 0,
    val trackedDays: Int = 0,
    val recordedDates: Set<LocalDate> = emptySet(),
    val todayCount: Int = 0,
    val currentMonthCount: Int = 0,
    val currentMonthNetExpenseCents: Long = 0L,
    val currentMonthIncomeCents: Long = 0L,
    val currentMonthExcludedCents: Long = 0L,
    val totalNetExpenseCents: Long = 0L,
    val totalIncomeCents: Long = 0L
)

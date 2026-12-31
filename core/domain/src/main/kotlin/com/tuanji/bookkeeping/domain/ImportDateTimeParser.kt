package com.tuanji.bookkeeping.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** 外部账单 CSV 与导入预览共用的日期/时间解析，避免两处格式漂移。 */
object ImportDateTimeParser {
    private fun strict(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.CHINA)
        .withResolverStyle(ResolverStyle.STRICT)
    private val dateTime = strict("uuuu-M-d H:m[:s]")
    private val dateOnly = strict("uuuu-M-d")
    private val timeOnly = strict("H:mm[:ss]")

    fun parse(raw: String): Long? {
        val cleaned = raw.trim().replace('/', '-')
        if (cleaned.isEmpty()) return null
        val zone = ZoneId.systemDefault()
        return runCatching {
            if (' ' in cleaned) LocalDateTime.parse(cleaned, dateTime).atZone(zone).toInstant().toEpochMilli()
            // 日期行必须能重复导入去重，不能用每次预览时的当前时分秒参与指纹。
            else LocalDate.parse(cleaned, dateOnly).atStartOfDay(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }

    fun parse(dateText: String, timeText: String): Long? {
        val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return null
        val time = runCatching { LocalTime.parse(timeText, timeOnly) }.getOrNull() ?: return null
        return date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}

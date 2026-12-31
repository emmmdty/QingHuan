package com.tuanji.bookkeeping.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object FormatUtils {
    private val zoneId: ZoneId get() = ZoneId.systemDefault()
    private val dateTimeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MM月dd日 HH:mm", Locale.CHINA)
    private val fullDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
    private val dotDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.CHINA)
    private val shortDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MM月dd日", Locale.CHINA)
    private val monthLabelFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年MM月", Locale.CHINA)
    private val dayHeaderFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MM月dd日 EEEE", Locale.CHINA)
    private val timeOnlyFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val timeWithSecondsFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.CHINA)
    private val fullDateTimeWithSecondsFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.CHINA)

    fun formatYuan(cents: Long, showPlus: Boolean = false): String {
        val sign = when {
            cents < 0 -> "-"
            showPlus && cents > 0 -> "+"
            else -> ""
        }
        val absVal = abs(cents)
        val yuan = absVal / 100
        val fen = absVal % 100
        return if (fen == 0L) {
            String.format(Locale.CHINA, "%s¥%,d", sign, yuan)
        } else {
            String.format(Locale.CHINA, "%s¥%,d.%02d", sign, yuan, fen)
        }
    }

    fun formatPlainYuan(cents: Long): String {
        val absVal = abs(cents)
        val yuan = absVal / 100
        val fen = absVal % 100
        val prefix = if (cents < 0) "-" else ""
        return if (fen == 0L) "$prefix$yuan" else String.format(Locale.CHINA, "%s%d.%02d", prefix, yuan, fen)
    }

    fun yuanDoubleToCents(yuan: Double): Long {
        if (!yuan.isFinite()) return 0L
        return (yuan * 100.0).roundToLong()
    }

    /**
     * 严格换算模型返回的元金额：必须有限、为正、最多两位小数且不超上限；不满足返回 null，
     * 禁止依赖浮点二次舍入把 18.999 静默变成 1900 分或把超大数饱和到 Long.MAX_VALUE。
     */
    fun yuanDoubleToCentsExact(yuan: Double): Long? {
        if (!yuan.isFinite() || yuan <= 0.0) return null
        val decimal = runCatching { BigDecimal.valueOf(yuan) }.getOrNull() ?: return null
        if (decimal.stripTrailingZeros().scale() > 2) return null
        val cents = runCatching {
            decimal.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        }.getOrNull() ?: return null
        return cents.takeIf { it in 1L..99_999_999_999_99L }
    }

    private val signedDecimalRegex = Regex("^[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)$")
    private const val MAX_ABS_CENTS = 100_000_000_000_000L

    fun parseYuanToCents(text: String): Long? {
        val cleaned = text.trim().replace("¥", "").replace(",", "").replace("￥", "")
        if (cleaned.isEmpty() || !signedDecimalRegex.matches(cleaned)) return null
        val normalized = if (cleaned.endsWith('.')) cleaned.dropLast(1) else cleaned
        if (normalized.isEmpty() || normalized == "+" || normalized == "-") return null
        val decimal = runCatching { BigDecimal(normalized) }.getOrNull() ?: return null
        if (decimal.stripTrailingZeros().scale() > 2) return null
        val cents = runCatching {
            decimal.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        }.getOrNull() ?: return null
        return cents.takeIf { it in -MAX_ABS_CENTS..MAX_ABS_CENTS }
    }

    fun formatDateTime(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(dateTimeFmt)

    fun formatFullDate(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(fullDateFmt)

    fun formatDotDate(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(dotDateFmt)

    fun formatShortDate(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(shortDateFmt)

    fun formatTimeOnly(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(timeOnlyFmt)

    fun formatTimeWithSeconds(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(timeWithSecondsFmt)

    fun formatFullDateTimeWithSeconds(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(fullDateTimeWithSecondsFmt)

    fun formatMonthLabel(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(monthLabelFmt)

    fun formatDayHeader(millis: Long): String =
        formatDayHeader(toLocalDate(millis))

    fun formatDayHeader(date: LocalDate): String =
        date.format(dayHeaderFmt)

    fun formatFullDate(date: LocalDate): String =
        date.format(fullDateFmt)

    fun toLocalDate(millis: Long, zone: ZoneId = zoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun localDateToMillisKeepingTime(targetDate: LocalDate, referenceMillis: Long = System.currentTimeMillis()): Long {
        val refTime = Instant.ofEpochMilli(referenceMillis).atZone(zoneId).toLocalTime()
        return targetDate.atTime(refTime).atZone(zoneId).toInstant().toEpochMilli()
    }

    fun parseIsoDateKeepingTime(dateStr: String, fallbackMillis: Long = System.currentTimeMillis()): Long {
        val trimmed = dateStr.trim()
        if (trimmed.isEmpty()) return fallbackMillis
        return runCatching {
            val date = LocalDate.parse(trimmed, fullDateFmt)
            localDateToMillisKeepingTime(date, fallbackMillis)
        }.getOrDefault(fallbackMillis)
    }

    /** A11：日期 + 显式时分（HH:mm 或 HH:mm:ss）按本地时区落库；无时间时沿用旧逻辑不伪造时刻。 */
    fun parseIsoDateTime(
        dateStr: String,
        timeStr: String,
        fallbackMillis: Long = System.currentTimeMillis()
    ): Long {
        val trimmedDate = dateStr.trim()
        val trimmedTime = timeStr.trim()
        if (trimmedDate.isEmpty()) return fallbackMillis
        if (trimmedTime.isNotEmpty()) {
            val date = runCatching { LocalDate.parse(trimmedDate, fullDateFmt) }.getOrNull()
            val pattern = if (trimmedTime.count { it == ':' } >= 2) "HH:mm:ss" else "HH:mm"
            val time = runCatching { LocalTime.parse(trimmedTime, DateTimeFormatter.ofPattern(pattern)) }.getOrNull()
            if (date != null && time != null) {
                return date.atTime(time).atZone(zoneId).toInstant().toEpochMilli()
            }
        }
        return parseIsoDateKeepingTime(trimmedDate, fallbackMillis)
    }

    fun monthRange(year: Int, monthZeroBased: Int): Pair<Long, Long> {
        val firstDay = LocalDate.of(year, monthZeroBased + 1, 1)
        val start = firstDay.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = firstDay.plusMonths(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
        return start to end
    }

    fun currentMonthRange(): Pair<Long, Long> {
        val today = LocalDate.now(zoneId)
        return monthRange(today.year, today.monthValue - 1)
    }

    fun lastDaysRange(days: Int, endMillis: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val end = endMillis
        val start = end - days.toLong() * 86_400_000L
        return start to end
    }
}

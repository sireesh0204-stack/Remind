package com.portfolio.remind.ui

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeFormatters {

    const val MIN_FUTURE_MILLIS = 5_000L
    private const val OVERDUE_GRACE_MILLIS = 60_000L

    private fun timeFormatter(is24Hour: Boolean): DateTimeFormatter {
        val pattern = if (is24Hour) "HH:mm" else "hh:mm a"
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
    }

    private fun dateTimeFormatter(is24Hour: Boolean, includeYear: Boolean): DateTimeFormatter {
        val pattern = when {
            includeYear && is24Hour -> "MMM d, yyyy, HH:mm"
            includeYear -> "MMM d, yyyy, hh:mm a"
            is24Hour -> "MMM d, HH:mm"
            else -> "MMM d, hh:mm a"
        }
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
    }

    fun formatClock(
        millis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        is24Hour: Boolean = false,
    ): String {
        return ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), zoneId)
            .format(timeFormatter(is24Hour))
    }

    fun formatAlarmBadge(
        millis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        is24Hour: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), zoneId)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val timeFmt = timeFormatter(is24Hour)
        return when (zdt.toLocalDate()) {
            today -> "Today, ${zdt.format(timeFmt)}"
            today.plusDays(1) -> "Tomorrow, ${zdt.format(timeFmt)}"
            else -> zdt.format(dateTimeFormatter(is24Hour, includeYear = zdt.year != today.year))
        }
    }

    fun formatCountdown(targetMillis: Long, nowMillis: Long): String {
        val deltaMillis = targetMillis - nowMillis
        if (deltaMillis < -OVERDUE_GRACE_MILLIS) return "Overdue"
        if (deltaMillis <= 0L) return "Ringing now"
        val diffSec = deltaMillis / 1000L
        if (diffSec == 0L) return "Ringing now"
        val hours = diffSec / 3600L
        val mins = (diffSec % 3600L) / 60L
        val secs = diffSec % 60L
        return when {
            hours >= 24L -> {
                val days = hours / 24L
                val remH = hours % 24L
                "in ${days}d ${remH}h"
            }
            hours > 0L -> "in ${hours}h ${mins}m"
            mins > 0L -> "in ${mins}m ${secs.toString().padStart(2, '0')}s"
            else -> "in ${secs}s"
        }
    }

    fun plusMinutes(minutes: Long, nowMillis: Long = System.currentTimeMillis()): Long {
        return nowMillis + minutes * 60_000L
    }

    fun tonightAt(
        hour24: Int,
        minute: Int = 0,
        zoneId: ZoneId = ZoneId.systemDefault(),
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val cutoff = now.plusNanos(MIN_FUTURE_MILLIS * 1_000_000L)
        var target = ZonedDateTime.of(now.toLocalDate(), LocalTime.of(hour24, minute), zoneId)
        if (!target.isAfter(cutoff)) target = target.plusDays(1)
        return target.toInstant().toEpochMilli()
    }

    fun tomorrowAt(
        hour24: Int,
        minute: Int = 0,
        zoneId: ZoneId = ZoneId.systemDefault(),
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val tomorrow = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate().plusDays(1)
        return ZonedDateTime.of(tomorrow, LocalTime.of(hour24, minute), zoneId).toInstant().toEpochMilli()
    }

    /**
     * Converts a local calendar date (derived from [epochMillis] or today) into UTC midnight
     * millis so Material 3 DatePicker always opens on the correct local day east of UTC.
     */
    fun localDateUtcMidnightMillis(
        epochMillis: Long?,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val localDate = if (epochMillis != null) {
            Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        } else {
            LocalDate.now(zoneId)
        }
        return localDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    fun tonightChipLabel(
        hour24: Int = 19,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): String {
        val hour12 = when {
            hour24 == 0 -> "12 AM"
            hour24 < 12 -> "$hour24 AM"
            hour24 == 12 -> "12 PM"
            else -> "${hour24 - 12} PM"
        }
        val cutoff = now.plusNanos(MIN_FUTURE_MILLIS * 1_000_000L)
        val todayTarget = ZonedDateTime.of(now.toLocalDate(), LocalTime.of(hour24, 0), now.zone)
        val dayWord = if (todayTarget.isAfter(cutoff)) "Tonight" else "Tomorrow"
        return "$dayWord $hour12"
    }
}

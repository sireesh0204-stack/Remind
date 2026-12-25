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

    private val timeFmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault())
    private val dateTimeFmt = DateTimeFormatter.ofPattern("MMM d, hh:mm a", Locale.getDefault())

    fun formatClock(millis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        return ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), zoneId).format(timeFmt)
    }

    fun formatAlarmBadge(millis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), zoneId)
        val today = LocalDate.now(zoneId)
        return when (zdt.toLocalDate()) {
            today -> "Today, ${zdt.format(timeFmt)}"
            today.plusDays(1) -> "Tomorrow, ${zdt.format(timeFmt)}"
            else -> zdt.format(dateTimeFmt)
        }
    }

    fun formatCountdown(targetMillis: Long, nowMillis: Long): String {
        val diffSec = ((targetMillis - nowMillis) / 1000L).coerceAtLeast(0L)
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

    fun tonightAt(hour24: Int, minute: Int = 0, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        val now = ZonedDateTime.now(zoneId)
        var target = ZonedDateTime.of(now.toLocalDate(), LocalTime.of(hour24, minute), zoneId)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return target.toInstant().toEpochMilli()
    }

    fun tomorrowAt(hour24: Int, minute: Int = 0, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        val tomorrow = LocalDate.now(zoneId).plusDays(1)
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
        val dayWord = if (now.hour < hour24) "Tonight" else "Tomorrow"
        return "$dayWord $hour12"
    }
}

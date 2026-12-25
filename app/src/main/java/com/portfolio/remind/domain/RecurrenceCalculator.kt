package com.portfolio.remind.domain

import com.portfolio.remind.model.RecurrenceRule
import com.portfolio.remind.model.RecurrenceType
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Deterministic calendar math, JSON persistence, and human formatting for recurring reminders.
 * Anchors wall-clock hour/minute and starting epoch day so snoozes, early check-offs,
 * month-end clamping (Jan 31 -> Feb 28 -> Mar 31), leap years, and DST shifts never drift.
 */
object RecurrenceCalculator {

    private val DAY_SHORT = mapOf(
        1 to "Mon",
        2 to "Tue",
        3 to "Wed",
        4 to "Thu",
        5 to "Fri",
        6 to "Sat",
        7 to "Sun",
    )

    private val MONTH_SHORT = mapOf(
        1 to "Jan",
        2 to "Feb",
        3 to "Mar",
        4 to "Apr",
        5 to "May",
        6 to "Jun",
        7 to "Jul",
        8 to "Aug",
        9 to "Sep",
        10 to "Oct",
        11 to "Nov",
        12 to "Dec",
    )

    fun toJsonOrNull(rule: RecurrenceRule): String? {
        val clean = rule.sanitized()
        if (!clean.isRepeating) return null
        val obj = JSONObject().apply {
            put("type", clean.type.name)
            put("interval", clean.interval)
            if (clean.daysOfWeek.isNotEmpty()) {
                put("days", JSONArray(clean.daysOfWeek.sorted()))
            }
            if (clean.monthsOfYear.isNotEmpty()) {
                put("months", JSONArray(clean.monthsOfYear.sorted()))
            }
            if (clean.dayOfMonth != null) put("dom", clean.dayOfMonth)
            if (clean.anchorHour != null) put("ah", clean.anchorHour)
            if (clean.anchorMinute != null) put("am", clean.anchorMinute)
            if (clean.anchorEpochDay != null) put("ad", clean.anchorEpochDay)
        }
        return obj.toString()
    }

    fun fromJson(raw: String?): RecurrenceRule {
        if (raw.isNullOrBlank()) return RecurrenceRule.NONE
        return runCatching {
            val obj = JSONObject(raw)
            val typeName = obj.optString("type", RecurrenceType.NONE.name)
            val type = enumValues<RecurrenceType>().firstOrNull { it.name == typeName }
                ?: return@runCatching RecurrenceRule.NONE
            if (type == RecurrenceType.NONE) return@runCatching RecurrenceRule.NONE
            val days = buildSet {
                obj.optJSONArray("days")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val v = arr.optInt(i, -1)
                        if (v in 1..7) add(v)
                    }
                }
            }
            val months = buildSet {
                obj.optJSONArray("months")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val v = arr.optInt(i, -1)
                        if (v in 1..12) add(v)
                    }
                }
            }
            RecurrenceRule(
                type = type,
                interval = obj.optInt("interval", 1),
                daysOfWeek = days,
                monthsOfYear = months,
                dayOfMonth = if (obj.has("dom") && !obj.isNull("dom")) obj.optInt("dom") else null,
                anchorHour = if (obj.has("ah") && !obj.isNull("ah")) obj.optInt("ah") else null,
                anchorMinute = if (obj.has("am") && !obj.isNull("am")) obj.optInt("am") else null,
                anchorEpochDay = if (obj.has("ad") && !obj.isNull("ad")) obj.optLong("ad") else null,
            ).sanitized()
        }.getOrDefault(RecurrenceRule.NONE)
    }

    fun anchorRule(
        rule: RecurrenceRule,
        triggerMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): RecurrenceRule {
        val clean = rule.sanitized()
        if (!clean.isRepeating) return RecurrenceRule.NONE
        val zdt = Instant.ofEpochMilli(triggerMillis).atZone(zoneId)
        return clean.copy(
            anchorHour = clean.anchorHour ?: zdt.hour,
            anchorMinute = clean.anchorMinute ?: zdt.minute,
            anchorEpochDay = clean.anchorEpochDay ?: zdt.toLocalDate().toEpochDay(),
            daysOfWeek = if (clean.type == RecurrenceType.WEEKLY && clean.daysOfWeek.isEmpty()) {
                setOf(zdt.dayOfWeek.value)
            } else {
                clean.daysOfWeek
            },
            dayOfMonth = if ((clean.type == RecurrenceType.MONTHLY || clean.type == RecurrenceType.YEARLY) && clean.dayOfMonth == null) {
                zdt.dayOfMonth
            } else {
                clean.dayOfMonth
            },
            monthsOfYear = if (clean.type == RecurrenceType.YEARLY && clean.monthsOfYear.isEmpty()) {
                setOf(zdt.monthValue)
            } else {
                clean.monthsOfYear
            },
        ).sanitized()
    }

    fun alignFirstTrigger(
        rule: RecurrenceRule,
        desiredTriggerMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<Long, RecurrenceRule> {
        val clean = rule.sanitized()
        if (!clean.isRepeating) return desiredTriggerMillis to RecurrenceRule.NONE

        val desiredZdt = Instant.ofEpochMilli(desiredTriggerMillis).atZone(zoneId)
        val anchorTime = LocalTime.of(
            clean.anchorHour ?: desiredZdt.hour,
            clean.anchorMinute ?: desiredZdt.minute,
        )
        val anchored = anchorRule(
            clean.copy(anchorHour = anchorTime.hour, anchorMinute = anchorTime.minute),
            desiredTriggerMillis,
            zoneId,
        )
        val cutoffMillis = nowMillis + LocalTimeParser.MIN_FUTURE_MILLIS
        val cutoffZdt = Instant.ofEpochMilli(cutoffMillis).atZone(zoneId)
        val startDate = maxOf(desiredZdt.toLocalDate(), cutoffZdt.toLocalDate())

        val firstZdt = findNextMatching(
            rule = anchored,
            startDate = startDate,
            anchorTime = anchorTime,
            strictlyAfterZdt = cutoffZdt,
            zoneId = zoneId,
            alignIntervalFromStart = true,
        ) ?: return desiredTriggerMillis to anchored

        val firstMillis = firstZdt.toInstant().toEpochMilli()
        val finalRule = anchored.copy(
            anchorHour = anchorTime.hour,
            anchorMinute = anchorTime.minute,
            anchorEpochDay = firstZdt.toLocalDate().toEpochDay(),
        ).sanitized()
        return firstMillis to finalRule
    }

    fun nextOccurrenceAfter(
        rule: RecurrenceRule,
        previousTriggerMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val clean = rule.sanitized()
        if (!clean.isRepeating) return null

        val minFutureMillis = nowMillis + LocalTimeParser.MIN_FUTURE_MILLIS
        val cutoffMillis = maxOf(previousTriggerMillis ?: nowMillis, minFutureMillis)
        val cutoffZdt = Instant.ofEpochMilli(cutoffMillis).atZone(zoneId)
        val refZdt = Instant.ofEpochMilli(previousTriggerMillis ?: nowMillis).atZone(zoneId)
        val anchorTime = LocalTime.of(
            clean.anchorHour ?: refZdt.hour,
            clean.anchorMinute ?: refZdt.minute,
        )
        val anchored = clean.copy(
            anchorHour = anchorTime.hour,
            anchorMinute = anchorTime.minute,
            anchorEpochDay = clean.anchorEpochDay ?: refZdt.toLocalDate().toEpochDay(),
            daysOfWeek = if (clean.type == RecurrenceType.WEEKLY && clean.daysOfWeek.isEmpty()) {
                setOf(refZdt.dayOfWeek.value)
            } else {
                clean.daysOfWeek
            },
            dayOfMonth = if ((clean.type == RecurrenceType.MONTHLY || clean.type == RecurrenceType.YEARLY) && clean.dayOfMonth == null) {
                refZdt.dayOfMonth
            } else {
                clean.dayOfMonth
            },
            monthsOfYear = if (clean.type == RecurrenceType.YEARLY && clean.monthsOfYear.isEmpty()) {
                setOf(refZdt.monthValue)
            } else {
                clean.monthsOfYear
            },
        )

        return findNextMatching(
            rule = anchored,
            startDate = cutoffZdt.toLocalDate(),
            anchorTime = anchorTime,
            strictlyAfterZdt = cutoffZdt,
            zoneId = zoneId,
            alignIntervalFromStart = false,
        )?.toInstant()?.toEpochMilli()
    }

    private fun findNextMatching(
        rule: RecurrenceRule,
        startDate: LocalDate,
        anchorTime: LocalTime,
        strictlyAfterZdt: ZonedDateTime,
        zoneId: ZoneId,
        alignIntervalFromStart: Boolean,
    ): ZonedDateTime? {
        val anchorDate = LocalDate.ofEpochDay(rule.anchorEpochDay ?: startDate.toEpochDay())
        return when (rule.type) {
            RecurrenceType.NONE -> null
            RecurrenceType.DAILY -> {
                var candidate = ZonedDateTime.of(startDate, anchorTime, zoneId)
                if (!candidate.isAfter(strictlyAfterZdt)) {
                    candidate = ZonedDateTime.of(startDate.plusDays(1), anchorTime, zoneId)
                }
                candidate
            }
            RecurrenceType.EVERY_N_DAYS -> {
                val interval = rule.interval.coerceAtLeast(2).toLong()
                if (alignIntervalFromStart) {
                    val c0 = ZonedDateTime.of(startDate, anchorTime, zoneId)
                    if (c0.isAfter(strictlyAfterZdt)) return c0
                    return ZonedDateTime.of(startDate.plusDays(interval), anchorTime, zoneId)
                }
                val anchorDay = anchorDate.toEpochDay()
                val delta = (startDate.toEpochDay() - anchorDay).coerceAtLeast(0L)
                var k = delta / interval
                repeat(6) {
                    val d = LocalDate.ofEpochDay(anchorDay + k * interval)
                    val candidate = ZonedDateTime.of(d, anchorTime, zoneId)
                    if (candidate.isAfter(strictlyAfterZdt)) return candidate
                    k++
                }
                ZonedDateTime.of(startDate.plusDays(interval), anchorTime, zoneId)
            }
            RecurrenceType.WEEKLY -> {
                val interval = rule.interval.coerceAtLeast(1).toLong()
                val step = if (alignIntervalFromStart) 1L else interval
                val days = rule.daysOfWeek.ifEmpty { setOf(startDate.dayOfWeek.value) }.sorted()
                val anchorMonday = (if (alignIntervalFromStart) startDate else anchorDate)
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val startMonday = startDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                var weekIndex = if (alignIntervalFromStart) {
                    0L
                } else {
                    val weeksBetween = ChronoUnit.WEEKS.between(anchorMonday, startMonday).coerceAtLeast(0L)
                    if (weeksBetween % interval == 0L) {
                        weeksBetween
                    } else {
                        ((weeksBetween / interval) + 1L) * interval
                    }
                }
                repeat(6) {
                    val monday = anchorMonday.plusWeeks(weekIndex)
                    for (isoDay in days) {
                        val date = monday.plusDays((isoDay - 1).toLong())
                        val candidate = ZonedDateTime.of(date, anchorTime, zoneId)
                        if (!date.isBefore(startDate) && candidate.isAfter(strictlyAfterZdt)) {
                            return candidate
                        }
                    }
                    weekIndex += step
                }
                null
            }
            RecurrenceType.MONTHLY -> {
                val dom = (rule.dayOfMonth ?: anchorDate.dayOfMonth).coerceIn(1, 31)
                if (rule.monthsOfYear.isNotEmpty()) {
                    var ym = YearMonth.from(startDate)
                    repeat(24) {
                        if (ym.monthValue in rule.monthsOfYear) {
                            val date = ym.atDay(dom.coerceAtMost(ym.lengthOfMonth()))
                            val candidate = ZonedDateTime.of(date, anchorTime, zoneId)
                            if (!date.isBefore(startDate) && candidate.isAfter(strictlyAfterZdt)) {
                                return candidate
                            }
                        }
                        ym = ym.plusMonths(1)
                    }
                    null
                } else {
                    val interval = rule.interval.coerceAtLeast(1).toLong()
                    val step = if (alignIntervalFromStart) 1L else interval
                    val anchorYm = YearMonth.from(if (alignIntervalFromStart) startDate else anchorDate)
                    val startYm = YearMonth.from(startDate)
                    var monthOffset = if (alignIntervalFromStart) {
                        0L
                    } else {
                        val mDelta = ChronoUnit.MONTHS.between(anchorYm, startYm).coerceAtLeast(0L)
                        (mDelta / interval) * interval
                    }
                    repeat(6) {
                        val ym = anchorYm.plusMonths(monthOffset)
                        val date = ym.atDay(dom.coerceAtMost(ym.lengthOfMonth()))
                        val candidate = ZonedDateTime.of(date, anchorTime, zoneId)
                        if (!date.isBefore(startDate) && candidate.isAfter(strictlyAfterZdt)) {
                            return candidate
                        }
                        monthOffset += step
                    }
                    null
                }
            }
            RecurrenceType.YEARLY -> {
                val interval = rule.interval.coerceAtLeast(1)
                val step = if (alignIntervalFromStart) 1 else interval
                val months = rule.monthsOfYear.ifEmpty { setOf(anchorDate.monthValue) }.sorted()
                val dom = (rule.dayOfMonth ?: anchorDate.dayOfMonth).coerceIn(1, 31)
                val anchorYear = (if (alignIntervalFromStart) startDate else anchorDate).year
                var yearOffset = if (alignIntervalFromStart) {
                    0
                } else {
                    val yDelta = (startDate.year - anchorYear).coerceAtLeast(0)
                    (yDelta / interval) * interval
                }
                repeat(6) {
                    val year = anchorYear + yearOffset
                    for (m in months) {
                        val ym = YearMonth.of(year, m)
                        val date = ym.atDay(dom.coerceAtMost(ym.lengthOfMonth()))
                        val candidate = ZonedDateTime.of(date, anchorTime, zoneId)
                        if (!date.isBefore(startDate) && candidate.isAfter(strictlyAfterZdt)) {
                            return candidate
                        }
                    }
                    yearOffset += step
                }
                null
            }
        }
    }

    fun shortBadge(rule: RecurrenceRule): String {
        val clean = rule.sanitized()
        return when (clean.type) {
            RecurrenceType.NONE -> ""
            RecurrenceType.DAILY -> "Daily"
            RecurrenceType.EVERY_N_DAYS -> if (clean.interval == 2) "Alt days" else "Every ${clean.interval} days"
            RecurrenceType.WEEKLY -> {
                val days = clean.daysOfWeek
                val dayPart = when {
                    days.size == 7 && clean.interval == 1 -> return "Daily"
                    days == setOf(1, 2, 3, 4, 5) && clean.interval == 1 -> return "Weekdays"
                    days == setOf(6, 7) && clean.interval == 1 -> return "Weekends"
                    days.isEmpty() -> ""
                    else -> days.sorted().mapNotNull { DAY_SHORT[it] }.joinToString(", ")
                }
                when {
                    clean.interval > 1 && dayPart.isNotEmpty() -> "Every ${clean.interval} wks \u00B7 $dayPart"
                    clean.interval > 1 -> "Every ${clean.interval} wks"
                    dayPart.isNotEmpty() -> dayPart
                    else -> "Weekly"
                }
            }
            RecurrenceType.MONTHLY -> {
                val domSuffix = clean.dayOfMonth?.let { " \u00B7 ${ordinal(it)}" }.orEmpty()
                if (clean.monthsOfYear.isNotEmpty()) {
                    val monthText = if (clean.monthsOfYear.size > 4) {
                        "${clean.monthsOfYear.size} mos"
                    } else {
                        clean.monthsOfYear.sorted().mapNotNull { MONTH_SHORT[it] }.joinToString(", ")
                    }
                    "$monthText$domSuffix"
                } else {
                    val base = if (clean.interval == 1) "Monthly" else "Every ${clean.interval} mos"
                    "$base$domSuffix"
                }
            }
            RecurrenceType.YEARLY -> {
                val prefix = if (clean.interval == 1) "Yearly" else "Every ${clean.interval} yrs"
                val months = clean.monthsOfYear.sorted()
                when {
                    months.size == 1 && clean.dayOfMonth != null ->
                        "$prefix \u00B7 ${MONTH_SHORT[months[0]]} ${clean.dayOfMonth}"
                    months.isNotEmpty() -> {
                        val mLabel = if (months.size > 3) {
                            "${months.size} mos"
                        } else {
                            months.mapNotNull { MONTH_SHORT[it] }.joinToString(", ")
                        }
                        val domPart = clean.dayOfMonth?.let { " \u00B7 ${ordinal(it)}" }.orEmpty()
                        "$prefix \u00B7 $mLabel$domPart"
                    }
                    clean.dayOfMonth != null -> "$prefix \u00B7 ${ordinal(clean.dayOfMonth)}"
                    else -> prefix
                }
            }
        }
    }

    fun summaryText(
        rule: RecurrenceRule,
        triggerAtMillis: Long?,
        is24Hour: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val badge = shortBadge(rule)
        if (badge.isEmpty()) return "One-time reminder"
        val timeText = triggerAtMillis?.let {
            val zdt = Instant.ofEpochMilli(it).atZone(zoneId)
            val pattern = if (is24Hour) "HH:mm" else "hh:mm a"
            " at ${zdt.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))}"
        }.orEmpty()
        return "Repeats: $badge$timeText"
    }

    fun isDue(
        triggerAtMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean = triggerAtMillis == null || triggerAtMillis <= nowMillis + LocalTimeParser.MIN_FUTURE_MILLIS

    fun ordinal(day: Int): String {
        val mod100 = day % 100
        val suffix = if (mod100 in 11..13) {
            "th"
        } else {
            when (day % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
        }
        return "$day$suffix"
    }

    fun dayShortLabel(isoDay: Int): String = DAY_SHORT[isoDay].orEmpty()

    fun monthShortLabel(month: Int): String = MONTH_SHORT[month].orEmpty()
}

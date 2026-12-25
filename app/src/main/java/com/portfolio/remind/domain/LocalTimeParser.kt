package com.portfolio.remind.domain

import com.portfolio.remind.model.TimeParseResult
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Deterministic offline natural-language date/time parser for reminders.
 * Supports English plus common Indian English / Tenglish / Hinglish time cues.
 * Returns hasTime=false when no explicit time anchor is present.
 */
object LocalTimeParser {

    private val RELATIVE_COMBO_REGEX = Regex(
        """\b(?:in|after)\s+(\d+|an?|one|half\s+an?)\s*(hours?|hrs?|hr)\s*(?:and\s*)?(\d+)\s*(minutes?|mins?|min)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val RELATIVE_REGEX = Regex(
        """\b(?:in|after)\s+(half\s+an?\s+hour|\d+\s*(?:minutes?|mins?|min|hours?|hrs?|hr)|(?:an?|one)\s+(?:hour|hr|minute|min))\b""",
        RegexOption.IGNORE_CASE,
    )

    const val MIN_FUTURE_MILLIS = 5_000L

    fun isValidFutureTrigger(
        triggerAtMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean = triggerAtMillis != null && triggerAtMillis > nowMillis + MIN_FUTURE_MILLIS

    private val TIME_EXPLICIT_COLON_REGEX = Regex(
        """\b(?:at\s+|by\s+)?(\d{1,2}):(\d{2})\s*(a\.?m\.?|p\.?m\.?)?\b""",
        RegexOption.IGNORE_CASE,
    )

    private val TIME_EXPLICIT_SPACE_AMPM_REGEX = Regex(
        """\b(?:at\s+|by\s+)?(\d{1,2})\s+([0-5]\d)\s*(a\.?m\.?|p\.?m\.?)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val TIME_HOUR_MERIDIEM_REGEX = Regex(
        """\b(?:at\s+|by\s+)?(\d{1,2})\s*(a\.?m\.?|p\.?m\.?)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val TIME_INDIAN_REGEX = Regex(
        """\b(?:at\s+|by\s+)?(\d{1,2})(?::(\d{2}))?\s*(?:ki|baje|o'?\s*clock)\b""",
        RegexOption.IGNORE_CASE,
    )

    private const val QUANTITY_UNIT_PATTERN =
        "tablets?|pills?|capsules?|drops?|mg|ml|mins?|minutes?|hrs?|hours?|days?|weeks?|times?|items?|cups?|liters?|kg|g|l|rupees?|rs"

    private val TIME_PERIOD_FIRST_REGEX = Regex(
        """\b(morning|afternoon|evening|night|tonight)\s+(?:at\s+)?(\d{1,2})(?::(\d{2}))?(?!(?:\d|:\d))(?:\s*(?:ki|baje)\b)?(?!\s*(?:(?:a\.?m\.?|p\.?m\.?)(?![a-z])|(?:$QUANTITY_UNIT_PATTERN)\b))""",
        RegexOption.IGNORE_CASE,
    )

    private val TIME_AT_BARE_HOUR_REGEX = Regex(
        """\b(?:at|by)\s+(\d{1,2})\b(?!\s*(?:$QUANTITY_UNIT_PATTERN)\b)""",
        RegexOption.IGNORE_CASE,
    )

    private val WORD_TIME_REGEX = Regex(
        """\b(noon|midday|midnight)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val DAY_WORD_REGEX = Regex(
        """\b(day\s+after\s+tomorrow|tomorrow|today|tonight|this\s+(?:morning|afternoon|evening|night))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val WEEKDAY_REGEX = Regex(
        """\b(?:(next|this|on)\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val STANDALONE_PERIOD_REGEX = Regex(
        """\b(morning|afternoon|evening|night)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val EXPLICIT_PREPOSITION_PERIOD_REGEX = Regex(
        """\b(?:in\s+the\s+(morning|afternoon|evening|night)|at\s+(night))\b""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(
        text: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): TimeParseResult {
        val raw = text.trim()
        if (raw.isEmpty()) return TimeParseResult(false, null, null)

        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val lower = raw.lowercase(Locale.ROOT)

        // 1. Relative combined duration: "in 1 hour 30 minutes", "in half an hour and 10 minutes"
        RELATIVE_COMBO_REGEX.find(lower)?.let { match ->
            val firstExpr = match.groupValues[1].trim().lowercase(Locale.ROOT)
            val mins = match.groupValues[3].toLongOrNull() ?: 0L
            val target = if (firstExpr.startsWith("half")) {
                now.plusMinutes(30L + mins)
            } else {
                val hours = parseSmallNumber(firstExpr)?.toLong() ?: 1L
                now.plusHours(hours).plusMinutes(mins)
            }
            val targetMillis = target.toInstant().toEpochMilli()
            return if (isValidFutureTrigger(targetMillis, nowMillis)) {
                TimeParseResult(true, targetMillis, match.value)
            } else {
                TimeParseResult(false, null, null)
            }
        }

        // 2. Relative single duration: "in 15 minutes", "after 2 hours", "in half an hour"
        RELATIVE_REGEX.find(lower)?.let { match ->
            val expr = match.groupValues[1].trim()
            val target = when {
                expr.startsWith("half") -> now.plusMinutes(30)
                expr.startsWith("an ") || expr.startsWith("a ") || expr.startsWith("one ") -> {
                    if (expr.contains("hour") || expr.contains("hr")) now.plusHours(1) else now.plusMinutes(1)
                }
                else -> {
                    val numMatch = Regex("""(\d+)\s*(minutes?|mins?|min|hours?|hrs?|hr)""").find(expr)
                    val amount = numMatch?.groupValues?.get(1)?.toLongOrNull() ?: return@let null
                    val unit = numMatch.groupValues[2]
                    if (unit.startsWith("h")) now.plusHours(amount) else now.plusMinutes(amount)
                }
            }
            if (target != null) {
                val targetMillis = target.toInstant().toEpochMilli()
                return if (isValidFutureTrigger(targetMillis, nowMillis)) {
                    TimeParseResult(true, targetMillis, match.value)
                } else {
                    TimeParseResult(false, null, null)
                }
            }
            Unit
        }

        // 3. Determine optional date anchor
        var explicitDate: LocalDate? = null
        var defaultPeriod: String? = null
        var matchedWeekday = false
        val matchedParts = mutableListOf<String>()

        DAY_WORD_REGEX.find(lower)?.let { match ->
            val token = match.groupValues[1].replace(Regex("""\s+"""), " ")
            matchedParts.add(match.value)
            when {
                token == "day after tomorrow" -> explicitDate = now.toLocalDate().plusDays(2)
                token == "tomorrow" -> explicitDate = now.toLocalDate().plusDays(1)
                token == "today" -> explicitDate = now.toLocalDate()
                token == "tonight" -> {
                    explicitDate = now.toLocalDate()
                    defaultPeriod = "night"
                }
                token.startsWith("this ") -> {
                    explicitDate = now.toLocalDate()
                    defaultPeriod = token.removePrefix("this ").trim()
                }
            }
        }

        if (explicitDate == null) {
            WEEKDAY_REGEX.find(lower)?.let { match ->
                val prefix = match.groupValues[1]
                val dow = parseDayOfWeek(match.groupValues[2])
                if (dow != null) {
                    val baseDate = if (prefix == "next") {
                        now.toLocalDate().with(TemporalAdjusters.next(dow))
                    } else {
                        now.toLocalDate().with(TemporalAdjusters.nextOrSame(dow))
                    }
                    explicitDate = baseDate
                    matchedWeekday = true
                    matchedParts.add(match.value)
                }
            }
        }

        if (defaultPeriod == null) {
            if (explicitDate != null) {
                STANDALONE_PERIOD_REGEX.find(lower)?.let { match ->
                    defaultPeriod = match.groupValues[1]
                    matchedParts.add(match.value)
                }
            } else {
                EXPLICIT_PREPOSITION_PERIOD_REGEX.find(lower)?.let { match ->
                    defaultPeriod = match.groupValues[1].ifEmpty { match.groupValues[2] }
                    matchedParts.add(match.value)
                }
            }
        }

        // 4. Parse explicit time-of-day
        var parsedTime: LocalTime? = null

        TIME_PERIOD_FIRST_REGEX.find(lower)?.let { match ->
            val period = match.groupValues[1]
            val hour = match.groupValues[2].toIntOrNull()
            val minute = match.groupValues[3].toIntOrNull() ?: 0
            if (hour != null && hour in 1..12 && minute in 0..59) {
                parsedTime = resolveWithPeriod(hour, minute, period)
                defaultPeriod = period
                matchedParts.add(match.value)
            }
        }

        if (parsedTime == null) {
            TIME_EXPLICIT_COLON_REGEX.find(lower)?.let { match ->
                val hour = match.groupValues[1].toIntOrNull()
                val minute = match.groupValues[2].toIntOrNull()
                val mer = match.groupValues[3].replace(".", "").lowercase(Locale.ROOT)
                if (hour != null && minute != null && minute in 0..59) {
                    parsedTime = resolveHourMinute(hour, minute, mer, defaultPeriod, now.toLocalTime())
                    if (parsedTime != null) matchedParts.add(match.value)
                }
            }
        }

        if (parsedTime == null) {
            TIME_EXPLICIT_SPACE_AMPM_REGEX.find(lower)?.let { match ->
                val hour = match.groupValues[1].toIntOrNull()
                val minute = match.groupValues[2].toIntOrNull()
                val mer = match.groupValues[3].replace(".", "").lowercase(Locale.ROOT)
                if (hour != null && minute != null && minute in 0..59) {
                    parsedTime = resolveHourMinute(hour, minute, mer, defaultPeriod, now.toLocalTime())
                    if (parsedTime != null) matchedParts.add(match.value)
                }
            }
        }

        if (parsedTime == null) {
            TIME_HOUR_MERIDIEM_REGEX.find(lower)?.let { match ->
                val hour = match.groupValues[1].toIntOrNull()
                val mer = match.groupValues[2].replace(".", "").lowercase(Locale.ROOT)
                if (hour != null && hour in 1..12) {
                    parsedTime = resolveHourMinute(hour, 0, mer, defaultPeriod, now.toLocalTime())
                    if (parsedTime != null) matchedParts.add(match.value)
                }
            }
        }

        if (parsedTime == null) {
            TIME_INDIAN_REGEX.find(lower)?.let { match ->
                val hour = match.groupValues[1].toIntOrNull()
                val minute = match.groupValues[2].toIntOrNull() ?: 0
                if (hour != null && hour in 0..23 && minute in 0..59) {
                    parsedTime = resolveHourMinute(hour, minute, "", defaultPeriod, now.toLocalTime())
                    if (parsedTime != null) matchedParts.add(match.value)
                }
            }
        }

        if (parsedTime == null) {
            WORD_TIME_REGEX.find(lower)?.let { match ->
                parsedTime = when (match.groupValues[1]) {
                    "midnight" -> LocalTime.of(0, 0)
                    else -> LocalTime.of(12, 0)
                }
                matchedParts.add(match.value)
            }
        }

        if (parsedTime == null) {
            TIME_AT_BARE_HOUR_REGEX.find(lower)?.let { match ->
                val hour = match.groupValues[1].toIntOrNull()
                if (hour != null && hour in 0..23) {
                    parsedTime = resolveHourMinute(hour, 0, "", defaultPeriod, now.toLocalTime())
                    if (parsedTime != null) matchedParts.add(match.value)
                }
            }
        }

        // If neither time nor date/period cue exists, report MISSING_TIME
        if (parsedTime == null && explicitDate == null && defaultPeriod == null) {
            return TimeParseResult(hasTime = false, triggerAtMillis = null, matchedText = null)
        }

        val finalTime = parsedTime ?: when (defaultPeriod) {
            "morning" -> LocalTime.of(9, 0)
            "afternoon" -> LocalTime.of(14, 0)
            "evening" -> LocalTime.of(18, 0)
            "night" -> LocalTime.of(21, 0)
            else -> LocalTime.of(9, 0)
        }

        val cutoff = now.plusSeconds(5)
        var finalDate = explicitDate ?: now.toLocalDate()
        var candidate = ZonedDateTime.of(finalDate, finalTime, zoneId)
        val isEarlyNightHour = (defaultPeriod == "night" || defaultPeriod == "tonight") &&
            finalTime.hour in 0..4

        if (!candidate.isAfter(cutoff)) {
            when {
                matchedWeekday -> {
                    finalDate = finalDate.plusWeeks(1)
                    candidate = ZonedDateTime.of(finalDate, finalTime, zoneId)
                }
                isEarlyNightHour -> {
                    finalDate = finalDate.plusDays(1)
                    candidate = ZonedDateTime.of(finalDate, finalTime, zoneId)
                }
                explicitDate == null -> {
                    finalDate = finalDate.plusDays(1)
                    candidate = ZonedDateTime.of(finalDate, finalTime, zoneId)
                }
                parsedTime == null && defaultPeriod != null -> {
                    finalDate = finalDate.plusDays(1)
                    candidate = ZonedDateTime.of(finalDate, finalTime, zoneId)
                }
            }
        }

        val candidateMillis = candidate.toInstant().toEpochMilli()
        if (!isValidFutureTrigger(candidateMillis, nowMillis)) {
            return TimeParseResult(hasTime = false, triggerAtMillis = null, matchedText = null)
        }

        val matched = matchedParts.distinct().joinToString(" ").trim().ifEmpty { null }
        return TimeParseResult(
            hasTime = true,
            triggerAtMillis = candidateMillis,
            matchedText = matched,
        )
    }

    private fun resolveWithPeriod(hour: Int, minute: Int, period: String): LocalTime {
        val normalized = when (period.lowercase(Locale.ROOT)) {
            "morning" -> if (hour == 12) 0 else hour
            "afternoon", "evening" -> if (hour < 12) hour + 12 else hour
            "night", "tonight" -> when {
                hour == 12 -> 0
                hour in 1..4 -> hour
                hour in 5..11 -> hour + 12
                else -> hour
            }
            else -> hour
        }
        return LocalTime.of(normalized.coerceIn(0, 23), minute)
    }

    private fun resolveHourMinute(
        hour: Int,
        minute: Int,
        meridiem: String,
        period: String?,
        nowTime: LocalTime,
    ): LocalTime? {
        if (hour !in 0..23 || minute !in 0..59) return null
        val h = when {
            meridiem == "am" -> {
                if (hour !in 1..12) return null
                if (hour == 12) 0 else hour
            }
            meridiem == "pm" -> {
                if (hour !in 1..12) return null
                if (hour == 12) 12 else hour + 12
            }
            hour >= 13 -> hour
            period != null -> return resolveWithPeriod(hour, minute, period)
            hour in 1..11 -> {
                val am = LocalTime.of(hour, minute)
                val pm = LocalTime.of(hour + 12, minute)
                if (am.isAfter(nowTime)) am.hour else pm.hour
            }
            else -> hour
        }
        return LocalTime.of(h.coerceIn(0, 23), minute)
    }

    private fun parseSmallNumber(token: String): Int? {
        val clean = token.trim().lowercase(Locale.ROOT)
        return when (clean) {
            "a", "an", "one" -> 1
            else -> clean.toIntOrNull()
        }
    }

    private fun parseDayOfWeek(word: String): DayOfWeek? = when (word.lowercase(Locale.ROOT)) {
        "monday" -> DayOfWeek.MONDAY
        "tuesday" -> DayOfWeek.TUESDAY
        "wednesday" -> DayOfWeek.WEDNESDAY
        "thursday" -> DayOfWeek.THURSDAY
        "friday" -> DayOfWeek.FRIDAY
        "saturday" -> DayOfWeek.SATURDAY
        "sunday" -> DayOfWeek.SUNDAY
        else -> null
    }
}

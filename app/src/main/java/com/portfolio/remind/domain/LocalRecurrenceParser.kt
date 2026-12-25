package com.portfolio.remind.domain

import com.portfolio.remind.model.RecurrenceRule
import com.portfolio.remind.model.RecurrenceType
import java.util.Locale

data class RecurrenceParseResult(
    val rule: RecurrenceRule,
    val strippedText: String,
    val impliedPeriod: String? = null,
    val hasCalendarAnchor: Boolean = false,
)

/**
 * Deterministic offline natural-language recurrence parser.
 * Covers daily, alternate / every-N days, weekdays/weekends, selective days in a week,
 * selective weekly (biweekly / every N weeks), monthly, selective months, and yearly.
 */
object LocalRecurrenceParser {

    private const val DAY_TOKEN =
        "(?:mondays?|mon|tuesdays?|tues?|wednesdays?|wed|thursdays?|thurs?|thu|fridays?|fri|saturdays?|sat|sundays?|sun)"
    private const val MONTH_TOKEN =
        "(?:january|jan|february|feb|march|mar|april|apr|may|june|jun|july|jul|august|aug|september|sept|sep|october|oct|november|nov|december|dec)"
    private const val NUMBER_WORD =
        "(?:\\d+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fourteen|fifteen|twenty|thirty)"
    private const val DOM_TOKEN =
        "(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\b(?!\\s*(?::\\d|(?:a\\.?m\\.?|p\\.?m\\.?)(?![a-z])|ki\\b|baje\\b|o'?\\s*clock\\b))"
    private const val ADVERB_FOLLOW =
        "(?=\\s*(?:$|[,.;!?]|at\\b|on\\b|by\\b|from\\b|starting\\b|in\\b|to\\b|for\\b|\\d))"

    private val MULTI_SPACE = Regex("""\s{2,}""")

    // 1. Alternate days / every N days
    private val ALT_DAYS_REGEX = Regex(
        """\b(?:(?:on|every)\s+)?(?:alt(?:ernate|ernative)\s+days?|every\s+(?:other|second|2nd)\s+day)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val EVERY_N_DAYS_REGEX = Regex(
        """\bevery\s+($NUMBER_WORD)\s+days?\b""",
        RegexOption.IGNORE_CASE,
    )

    // 2. Daily & daily periods
    private val EVERY_PERIOD_REGEX = Regex(
        """\b(?:every|each)\s+(morning|afternoon|evening|night)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val DAILY_REGEX = Regex(
        """\b(?:every\s+day|everyday|each\s+day|once\s+a\s+day|daily\b$ADVERB_FOLLOW)""",
        RegexOption.IGNORE_CASE,
    )

    // 3. Yearly (check before monthly/single-month rules so "every year on Dec 25" matches cleanly)
    private val YEARLY_WITH_MONTH_DAY_REGEX = Regex(
        """\b(?:every\s+(?:($NUMBER_WORD)\s+)?years?|annually|once\s+a\s+year|yearly\b$ADVERB_FOLLOW)(?:\s+on\s+(?:(?:($MONTH_TOKEN)\s+$DOM_TOKEN)|(?:$DOM_TOKEN\s+(?:of\s+)?($MONTH_TOKEN))))?""",
        RegexOption.IGNORE_CASE,
    )
    private val EVERY_SINGLE_MONTH_DAY_REGEX = Regex(
        """\bevery\s+(?:(?:($MONTH_TOKEN)\s+$DOM_TOKEN)|(?:$DOM_TOKEN\s+(?:of\s+)?($MONTH_TOKEN)))""",
        RegexOption.IGNORE_CASE,
    )

    // 4. Selective months & Monthly
    private val SELECTIVE_MONTHS_REGEX = Regex(
        """\b(?:every|in)\s+($MONTH_TOKEN(?:\s*(?:,|and|&)\s*$MONTH_TOKEN)+)(?:\s+(?:on\s+$DOM_TOKEN|(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)\b))?""",
        RegexOption.IGNORE_CASE,
    )
    private val QUARTERLY_REGEX = Regex(
        """\b(?:quarterly|every\s+quarter)(?:\s+on\s+$DOM_TOKEN)?""",
        RegexOption.IGNORE_CASE,
    )
    private val EVERY_OTHER_MONTH_REGEX = Regex(
        """\bevery\s+(?:other|alternate|alternative|second|2nd)\s+month(?:\s+on\s+$DOM_TOKEN)?""",
        RegexOption.IGNORE_CASE,
    )
    private val EVERY_N_MONTHS_REGEX = Regex(
        """\bevery\s+($NUMBER_WORD)\s+months?(?:\s+on\s+$DOM_TOKEN)?""",
        RegexOption.IGNORE_CASE,
    )
    private val MONTHLY_DOM_FIRST_REGEX = Regex(
        """\b(?:on\s+)?$DOM_TOKEN\s+of\s+(?:every|each)\s+month\b""",
        RegexOption.IGNORE_CASE,
    )
    private val MONTHLY_REGEX = Regex(
        """\b(?:every\s+month|each\s+month|once\s+a\s+month|monthly\b$ADVERB_FOLLOW)(?:\s+on\s+$DOM_TOKEN)?""",
        RegexOption.IGNORE_CASE,
    )

    // 5. Weekdays / Weekends / Selective weekly / Selective days in a week
    private val WEEKDAYS_REGEX = Regex(
        """\b(?:(?:every|each)\s+weekday|(?:on\s+)?weekdays)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val WEEKENDS_REGEX = Regex(
        """\b(?:(?:every|each)\s+weekend|(?:on\s+)?weekends)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val BIWEEKLY_REGEX = Regex(
        """\b(?:bi-?weekly|every\s+(?:other|alternate|alternative|second|2nd)\s+week)(?:\s+(?:on\s+)?($DAY_TOKEN(?:\s*(?:,|and|&)\s*$DAY_TOKEN)*))?\b""",
        RegexOption.IGNORE_CASE,
    )
    private val EVERY_N_WEEKS_REGEX = Regex(
        """\bevery\s+($NUMBER_WORD)\s+weeks?(?:\s+(?:on\s+)?($DAY_TOKEN(?:\s*(?:,|and|&)\s*$DAY_TOKEN)*))?\b""",
        RegexOption.IGNORE_CASE,
    )
    private val WEEKLY_REGEX = Regex(
        """\b(?:every\s+week|each\s+week|once\s+a\s+week|weekly\b$ADVERB_FOLLOW)(?:\s+(?:on\s+)?($DAY_TOKEN(?:\s*(?:,|and|&)\s*$DAY_TOKEN)*))?""",
        RegexOption.IGNORE_CASE,
    )
    private val EVERY_DAY_LIST_REGEX = Regex(
        """\bevery\s+($DAY_TOKEN(?:\s*(?:,|and|&)\s*$DAY_TOKEN)*)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val MULTI_DAY_LIST_REGEX = Regex(
        """\b(?:on\s+)?($DAY_TOKEN(?:\s*(?:,|and|&)\s*$DAY_TOKEN)+)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val PLURAL_WEEKDAY_REGEX = Regex(
        """\b(?:on\s+)?(mondays|tuesdays|wednesdays|thursdays|fridays|saturdays|sundays)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val DAY_WORD_TOKEN = Regex(DAY_TOKEN, RegexOption.IGNORE_CASE)
    private val MONTH_WORD_TOKEN = Regex(MONTH_TOKEN, RegexOption.IGNORE_CASE)
    private val TRAILING_OF_MONTH_NOISE = Regex("""\b(?:on\s+)?(?:every|each)\s+month\b""", RegexOption.IGNORE_CASE)

    fun parse(raw: String): RecurrenceParseResult {
        val text = raw.trim()
        if (text.isEmpty()) return RecurrenceParseResult(RecurrenceRule.NONE, text)

        // 1. Alternate days / every N days
        ALT_DAYS_REGEX.find(text)?.let { match ->
            return RecurrenceParseResult(
                rule = RecurrenceRule(type = RecurrenceType.EVERY_N_DAYS, interval = 2),
                strippedText = removeRange(text, match.range),
            )
        }
        EVERY_N_DAYS_REGEX.find(text)?.let { match ->
            val n = parseNumber(match.groupValues[1]) ?: 1
            val rule = if (n <= 1) {
                RecurrenceRule(type = RecurrenceType.DAILY, interval = 1)
            } else {
                RecurrenceRule(type = RecurrenceType.EVERY_N_DAYS, interval = n).sanitized()
            }
            return RecurrenceParseResult(rule = rule, strippedText = removeRange(text, match.range))
        }

        // 2. Daily & daily periods
        EVERY_PERIOD_REGEX.find(text)?.let { match ->
            val period = match.groupValues[1].lowercase(Locale.ROOT)
            return RecurrenceParseResult(
                rule = RecurrenceRule(type = RecurrenceType.DAILY, interval = 1),
                strippedText = removeRange(text, match.range),
                impliedPeriod = period,
            )
        }
        DAILY_REGEX.find(text)?.let { match ->
            return RecurrenceParseResult(
                rule = RecurrenceRule(type = RecurrenceType.DAILY, interval = 1),
                strippedText = removeRange(text, match.range),
            )
        }

        // 3. Yearly & "every December 25" / "every 15th August"
        YEARLY_WITH_MONTH_DAY_REGEX.find(text)?.let { match ->
            val interval = match.groupValues[1].takeIf { it.isNotBlank() }?.let(::parseNumber) ?: 1
            val m1 = match.groupValues[2]
            val d1 = match.groupValues[3]
            val d2 = match.groupValues[4]
            val m2 = match.groupValues[5]
            val month = parseMonth(m1.ifEmpty { m2 })
            val dom = (d1.ifEmpty { d2 }).toIntOrNull()?.takeIf { it in 1..31 }
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.YEARLY,
                    interval = interval,
                    monthsOfYear = if (month != null) setOf(month) else emptySet(),
                    dayOfMonth = dom,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = month != null || dom != null,
            )
        }
        EVERY_SINGLE_MONTH_DAY_REGEX.find(text)?.let { match ->
            val m1 = match.groupValues[1]
            val d1 = match.groupValues[2]
            val d2 = match.groupValues[3]
            val m2 = match.groupValues[4]
            val month = parseMonth(m1.ifEmpty { m2 })
            val dom = (d1.ifEmpty { d2 }).toIntOrNull()?.takeIf { it in 1..31 }
            if (month != null && dom != null) {
                return RecurrenceParseResult(
                    rule = RecurrenceRule(
                        type = RecurrenceType.YEARLY,
                        interval = 1,
                        monthsOfYear = setOf(month),
                        dayOfMonth = dom,
                    ).sanitized(),
                    strippedText = removeRange(text, match.range),
                    hasCalendarAnchor = true,
                )
            }
        }

        // 4. Selective months & Monthly
        SELECTIVE_MONTHS_REGEX.find(text)?.let { match ->
            val months = parseMonthSet(match.groupValues[1])
            val dom = match.groupValues[2].ifEmpty { match.groupValues[3] }.toIntOrNull()?.takeIf { it in 1..31 }
            if (months.size >= 2) {
                return RecurrenceParseResult(
                    rule = RecurrenceRule(
                        type = RecurrenceType.MONTHLY,
                        interval = 1,
                        monthsOfYear = months,
                        dayOfMonth = dom,
                    ).sanitized(),
                    strippedText = removeRange(text, match.range),
                    hasCalendarAnchor = true,
                )
            }
        }
        QUARTERLY_REGEX.find(text)?.let { match ->
            val dom = match.groupValues[1].toIntOrNull()?.takeIf { it in 1..31 }
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.MONTHLY,
                    interval = 3,
                    dayOfMonth = dom,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = dom != null,
            )
        }
        EVERY_OTHER_MONTH_REGEX.find(text)?.let { match ->
            val dom = match.groupValues[1].toIntOrNull()?.takeIf { it in 1..31 }
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.MONTHLY,
                    interval = 2,
                    dayOfMonth = dom,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = dom != null,
            )
        }
        EVERY_N_MONTHS_REGEX.find(text)?.let { match ->
            val interval = parseNumber(match.groupValues[1]) ?: 1
            val dom = match.groupValues[2].toIntOrNull()?.takeIf { it in 1..31 }
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.MONTHLY,
                    interval = interval,
                    dayOfMonth = dom,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = dom != null,
            )
        }
        MONTHLY_DOM_FIRST_REGEX.find(text)?.let { match ->
            val dom = match.groupValues[1].toIntOrNull()?.takeIf { it in 1..31 }
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.MONTHLY,
                    interval = 1,
                    dayOfMonth = dom,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = dom != null,
            )
        }
        MONTHLY_REGEX.find(text)?.let { match ->
            val dom = match.groupValues[1].toIntOrNull()?.takeIf { it in 1..31 }
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.MONTHLY,
                    interval = 1,
                    dayOfMonth = dom,
                ).sanitized(),
                strippedText = removeRange(text, match.range).replace(TRAILING_OF_MONTH_NOISE, " "),
                hasCalendarAnchor = dom != null,
            )
        }

        // 5. Weekdays / Weekends / Selective weekly / Selective days in a week
        WEEKDAYS_REGEX.find(text)?.let { match ->
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.WEEKLY,
                    interval = 1,
                    daysOfWeek = setOf(1, 2, 3, 4, 5),
                ),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = true,
            )
        }
        WEEKENDS_REGEX.find(text)?.let { match ->
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.WEEKLY,
                    interval = 1,
                    daysOfWeek = setOf(6, 7),
                ),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = true,
            )
        }
        BIWEEKLY_REGEX.find(text)?.let { match ->
            val days = parseDaySet(match.groupValues[1])
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.WEEKLY,
                    interval = 2,
                    daysOfWeek = days,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = days.isNotEmpty(),
            )
        }
        EVERY_N_WEEKS_REGEX.find(text)?.let { match ->
            val interval = parseNumber(match.groupValues[1]) ?: 1
            val days = parseDaySet(match.groupValues[2])
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.WEEKLY,
                    interval = interval,
                    daysOfWeek = days,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = days.isNotEmpty(),
            )
        }
        WEEKLY_REGEX.find(text)?.let { match ->
            val days = parseDaySet(match.groupValues[1])
            return RecurrenceParseResult(
                rule = RecurrenceRule(
                    type = RecurrenceType.WEEKLY,
                    interval = 1,
                    daysOfWeek = days,
                ).sanitized(),
                strippedText = removeRange(text, match.range),
                hasCalendarAnchor = days.isNotEmpty(),
            )
        }
        EVERY_DAY_LIST_REGEX.find(text)?.let { match ->
            val days = parseDaySet(match.groupValues[1])
            if (days.isNotEmpty()) {
                return RecurrenceParseResult(
                    rule = RecurrenceRule(
                        type = RecurrenceType.WEEKLY,
                        interval = 1,
                        daysOfWeek = days,
                    ).sanitized(),
                    strippedText = removeRange(text, match.range),
                    hasCalendarAnchor = true,
                )
            }
        }
        MULTI_DAY_LIST_REGEX.find(text)?.let { match ->
            val days = parseDaySet(match.groupValues[1])
            if (days.size >= 2) {
                return RecurrenceParseResult(
                    rule = RecurrenceRule(
                        type = RecurrenceType.WEEKLY,
                        interval = 1,
                        daysOfWeek = days,
                    ).sanitized(),
                    strippedText = removeRange(text, match.range),
                    hasCalendarAnchor = true,
                )
            }
        }
        PLURAL_WEEKDAY_REGEX.find(text)?.let { match ->
            val days = parseDaySet(match.groupValues[1])
            if (days.isNotEmpty()) {
                return RecurrenceParseResult(
                    rule = RecurrenceRule(
                        type = RecurrenceType.WEEKLY,
                        interval = 1,
                        daysOfWeek = days,
                    ).sanitized(),
                    strippedText = removeRange(text, match.range),
                    hasCalendarAnchor = true,
                )
            }
        }

        return RecurrenceParseResult(RecurrenceRule.NONE, text)
    }

    private fun removeRange(text: String, range: IntRange): String {
        val before = text.substring(0, range.first)
        val after = text.substring(range.last + 1)
        return "$before $after".replace(MULTI_SPACE, " ").trim(' ', ',', ';', '-')
    }

    private fun parseDaySet(segment: String): Set<Int> {
        if (segment.isBlank()) return emptySet()
        return buildSet {
            DAY_WORD_TOKEN.findAll(segment).forEach { m ->
                parseDay(m.value)?.let { add(it) }
            }
        }
    }

    private fun parseMonthSet(segment: String): Set<Int> {
        if (segment.isBlank()) return emptySet()
        return buildSet {
            MONTH_WORD_TOKEN.findAll(segment).forEach { m ->
                parseMonth(m.value)?.let { add(it) }
            }
        }
    }

    private fun parseDay(token: String): Int? = when (token.lowercase(Locale.ROOT).take(3)) {
        "mon" -> 1
        "tue" -> 2
        "wed" -> 3
        "thu" -> 4
        "fri" -> 5
        "sat" -> 6
        "sun" -> 7
        else -> null
    }

    private fun parseMonth(token: String): Int? = when (token.lowercase(Locale.ROOT).take(3)) {
        "jan" -> 1
        "feb" -> 2
        "mar" -> 3
        "apr" -> 4
        "may" -> 5
        "jun" -> 6
        "jul" -> 7
        "aug" -> 8
        "sep" -> 9
        "oct" -> 10
        "nov" -> 11
        "dec" -> 12
        else -> null
    }

    private fun parseNumber(token: String): Int? {
        val clean = token.trim().lowercase(Locale.ROOT)
        clean.toIntOrNull()?.let { return it }
        return when (clean) {
            "one" -> 1
            "two" -> 2
            "three" -> 3
            "four" -> 4
            "five" -> 5
            "six" -> 6
            "seven" -> 7
            "eight" -> 8
            "nine" -> 9
            "ten" -> 10
            "eleven" -> 11
            "twelve" -> 12
            "fourteen" -> 14
            "fifteen" -> 15
            "twenty" -> 20
            "thirty" -> 30
            else -> null
        }
    }
}

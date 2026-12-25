package com.portfolio.remind.domain

import com.portfolio.remind.model.RecurrenceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRecurrenceParserTest {

    @Test
    fun parsesDailyAndPeriodDaily() {
        val daily = LocalRecurrenceParser.parse("Take vitamins every day at 8 am")
        assertEquals(RecurrenceType.DAILY, daily.rule.type)
        assertEquals(1, daily.rule.interval)

        val bare = LocalRecurrenceParser.parse("Drink water daily")
        assertEquals(RecurrenceType.DAILY, bare.rule.type)

        val morning = LocalRecurrenceParser.parse("Stretch every morning")
        assertEquals(RecurrenceType.DAILY, morning.rule.type)
        assertEquals("morning", morning.impliedPeriod)
    }

    @Test
    fun parsesAlternateDaysAndEveryNDays() {
        for (phrase in listOf(
            "Water plants alternate days at 7 am",
            "Alternative days at 6 pm gym",
            "Take tablet every other day at 9 am",
        )) {
            val res = LocalRecurrenceParser.parse(phrase)
            assertEquals("Failed for: $phrase", RecurrenceType.EVERY_N_DAYS, res.rule.type)
            assertEquals("Failed for: $phrase", 2, res.rule.interval)
        }

        val every3 = LocalRecurrenceParser.parse("Change filter every 3 days at 10 am")
        assertEquals(RecurrenceType.EVERY_N_DAYS, every3.rule.type)
        assertEquals(3, every3.rule.interval)
    }

    @Test
    fun parsesSelectiveWeeklyAndSelectiveDays() {
        val mwf = LocalRecurrenceParser.parse("Yoga every Monday, Wednesday and Friday at 7 am")
        assertEquals(RecurrenceType.WEEKLY, mwf.rule.type)
        assertEquals(1, mwf.rule.interval)
        assertEquals(setOf(1, 3, 5), mwf.rule.daysOfWeek)
        assertTrue(mwf.hasCalendarAnchor)

        val every2w = LocalRecurrenceParser.parse("Every 2 weeks on Monday and Thursday at 5 pm")
        assertEquals(RecurrenceType.WEEKLY, every2w.rule.type)
        assertEquals(2, every2w.rule.interval)
        assertEquals(setOf(1, 4), every2w.rule.daysOfWeek)

        val weekdays = LocalRecurrenceParser.parse("Take meds on weekdays at 8 am")
        assertEquals(RecurrenceType.WEEKLY, weekdays.rule.type)
        assertEquals(setOf(1, 2, 3, 4, 5), weekdays.rule.daysOfWeek)

        val weekends = LocalRecurrenceParser.parse("Clean house weekends at 10 am")
        assertEquals(RecurrenceType.WEEKLY, weekends.rule.type)
        assertEquals(setOf(6, 7), weekends.rule.daysOfWeek)

        val biweekly = LocalRecurrenceParser.parse("Biweekly Friday at 4 pm")
        assertEquals(RecurrenceType.WEEKLY, biweekly.rule.type)
        assertEquals(2, biweekly.rule.interval)
        assertEquals(setOf(5), biweekly.rule.daysOfWeek)

        val plural = LocalRecurrenceParser.parse("Trash out on Mondays and Thursdays")
        assertEquals(RecurrenceType.WEEKLY, plural.rule.type)
        assertEquals(setOf(1, 4), plural.rule.daysOfWeek)
    }

    @Test
    fun parsesMonthlyAndSelectiveMonths() {
        val monthly = LocalRecurrenceParser.parse("Pay rent every month on the 1st at 9 am")
        assertEquals(RecurrenceType.MONTHLY, monthly.rule.type)
        assertEquals(1, monthly.rule.interval)
        assertEquals(1, monthly.rule.dayOfMonth)
        assertTrue(monthly.hasCalendarAnchor)

        val selective = LocalRecurrenceParser.parse("Pay quarterly tax every January, April, July and October on the 1st at 10 am")
        assertEquals(RecurrenceType.MONTHLY, selective.rule.type)
        assertEquals(setOf(1, 4, 7, 10), selective.rule.monthsOfYear)
        assertEquals(1, selective.rule.dayOfMonth)

        val twoMonths = LocalRecurrenceParser.parse("Service AC in March and September on the 15th at 11 am")
        assertEquals(RecurrenceType.MONTHLY, twoMonths.rule.type)
        assertEquals(setOf(3, 9), twoMonths.rule.monthsOfYear)
        assertEquals(15, twoMonths.rule.dayOfMonth)

        val every2m = LocalRecurrenceParser.parse("Every 2 months on the 5th check meter")
        assertEquals(RecurrenceType.MONTHLY, every2m.rule.type)
        assertEquals(2, every2m.rule.interval)
        assertEquals(5, every2m.rule.dayOfMonth)
    }

    @Test
    fun parsesYearlyAndAnnualMonthDay() {
        val xmas = LocalRecurrenceParser.parse("Wish Mom every year on December 25 at 9 am")
        assertEquals(RecurrenceType.YEARLY, xmas.rule.type)
        assertEquals(1, xmas.rule.interval)
        assertEquals(setOf(12), xmas.rule.monthsOfYear)
        assertEquals(25, xmas.rule.dayOfMonth)

        val aug15 = LocalRecurrenceParser.parse("Yearly on 15th August flag hoisting")
        assertEquals(RecurrenceType.YEARLY, aug15.rule.type)
        assertEquals(setOf(8), aug15.rule.monthsOfYear)
        assertEquals(15, aug15.rule.dayOfMonth)

        val every2y = LocalRecurrenceParser.parse("Renew passport every 2 years on June 1")
        assertEquals(RecurrenceType.YEARLY, every2y.rule.type)
        assertEquals(2, every2y.rule.interval)
        assertEquals(setOf(6), every2y.rule.monthsOfYear)
        assertEquals(1, every2y.rule.dayOfMonth)

        val everyDec25 = LocalRecurrenceParser.parse("Send card every December 25")
        assertEquals(RecurrenceType.YEARLY, everyDec25.rule.type)
        assertEquals(setOf(12), everyDec25.rule.monthsOfYear)
        assertEquals(25, everyDec25.rule.dayOfMonth)
    }

    @Test
    fun leavesOneTimeRemindersNonRepeating() {
        val singleMonday = LocalRecurrenceParser.parse("Call mom on Monday at 5 pm")
        assertFalse(singleMonday.rule.isRepeating)

        val meds = LocalRecurrenceParser.parse("Take morning 2 tablets at 8 am")
        assertFalse(meds.rule.isRepeating)

        val notes = LocalRecurrenceParser.parse("Prepare 1:1 notes tomorrow")
        assertFalse(notes.rule.isRepeating)

        for (singularOrAdjective in listOf(
            "Clean garage this weekend",
            "Visit parents next weekend",
            "Call bank on a weekday",
            "Prepare weekly report tomorrow at 4",
            "Pay monthly rent",
            "Join daily standup at 10 am",
        )) {
            val res = LocalRecurrenceParser.parse(singularOrAdjective)
            assertFalse("Unexpected repeat for: $singularOrAdjective", res.rule.isRepeating)
        }
    }

    @Test
    fun selectiveMonthsDoesNotSwallowClockHourAsDayOfMonth() {
        val res = LocalRecurrenceParser.parse("Service AC in March and September 9 am")
        assertEquals(RecurrenceType.MONTHLY, res.rule.type)
        assertEquals(setOf(3, 9), res.rule.monthsOfYear)
        assertEquals(null, res.rule.dayOfMonth)
        assertTrue("Expected 9 am left in strippedText, got: ${res.strippedText}", res.strippedText.contains("9 am", ignoreCase = true))
    }

    @Test
    fun parsesDailyAndWeeklyFollowedByToOrForAndRespectsAmBoundary() {
        val dailyTo = LocalRecurrenceParser.parse("Remind me daily to take pills at 9")
        assertEquals(RecurrenceType.DAILY, dailyTo.rule.type)

        val weeklyTo = LocalRecurrenceParser.parse("Remind me weekly to call mom")
        assertEquals(RecurrenceType.WEEKLY, weeklyTo.rule.type)

        val doThisDaily = LocalRecurrenceParser.parse("Do this daily")
        assertEquals(RecurrenceType.DAILY, doThisDaily.rule.type)

        val dailyFor = LocalRecurrenceParser.parse("Take pills daily for headache")
        assertEquals(RecurrenceType.DAILY, dailyFor.rule.type)

        val amazon = LocalRecurrenceParser.parse("Every month on 15 amazon")
        assertEquals(RecurrenceType.MONTHLY, amazon.rule.type)
        assertEquals(15, amazon.rule.dayOfMonth)
    }

    @Test
    fun allDomainRegexesHaveBoundedLookbehindsForAndroidIcu() {
        val lookbehindStart = Regex("""\(\?<[=!]""")
        val unboundedQuantifier = Regex("""(?<!\\)(?:\*|\+|\{\d+,\s*\})""")
        val targets = listOf(LocalRecurrenceParser, LocalReminderRephraser, LocalTimeParser)
        for (target in targets) {
            for (field in target::class.java.declaredFields) {
                field.isAccessible = true
                val value = field.get(target)
                val regexes: List<Regex> = when (value) {
                    is Regex -> listOf(value)
                    is List<*> -> value.filterIsInstance<Regex>()
                    else -> emptyList()
                }
                for (rx in regexes) {
                    val pat = rx.pattern
                    lookbehindStart.findAll(pat).forEach { m ->
                        var depth = 1
                        var idx = m.range.last + 1
                        var escaped = false
                        while (idx < pat.length && depth > 0) {
                            val ch = pat[idx]
                            if (escaped) {
                                escaped = false
                            } else if (ch == '\\') {
                                escaped = true
                            } else if (ch == '(') {
                                depth++
                            } else if (ch == ')') {
                                depth--
                            }
                            idx++
                        }
                        val body = pat.substring(m.range.last + 1, (idx - 1).coerceAtLeast(m.range.last + 1))
                        assertFalse(
                            "Unbounded lookbehind in ${target::class.simpleName}.${field.name}: (?<...$body)",
                            unboundedQuantifier.containsMatchIn(body),
                        )
                    }
                }
            }
        }
    }
}

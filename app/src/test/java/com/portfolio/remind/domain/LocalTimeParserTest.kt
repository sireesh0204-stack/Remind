package com.portfolio.remind.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class LocalTimeParserTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    // Fixed anchor: Friday 2026-12-25 14:00 IST
    private val now: ZonedDateTime = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
    private val nowMillis: Long = now.toInstant().toEpochMilli()

    private fun at(millis: Long): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

    @Test
    fun parsesExplicitClockPm() {
        val res = LocalTimeParser.parse("Call mom at 6:30 pm", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(25, zdt.dayOfMonth)
        assertEquals(18, zdt.hour)
        assertEquals(30, zdt.minute)
    }

    @Test
    fun parses24HourTime() {
        val res = LocalTimeParser.parse("Submit report at 18:45", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(25, zdt.dayOfMonth)
        assertEquals(18, zdt.hour)
        assertEquals(45, zdt.minute)
    }

    @Test
    fun rollsPassedClockTimeToTomorrow() {
        val res = LocalTimeParser.parse("Take vitamin at 9 am", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(26, zdt.dayOfMonth)
        assertEquals(9, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun parsesRelativeMinutes() {
        val res = LocalTimeParser.parse("Turn off stove in 15 minutes", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(14, zdt.hour)
        assertEquals(15, zdt.minute)
    }

    @Test
    fun parsesRelativeCombo() {
        val res = LocalTimeParser.parse("Check oven in 1 hour 30 minutes", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(15, zdt.hour)
        assertEquals(30, zdt.minute)
    }

    @Test
    fun parsesHalfAnHour() {
        val res = LocalTimeParser.parse("Drink water in half an hour", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(14, zdt.hour)
        assertEquals(30, zdt.minute)
    }

    @Test
    fun parsesTomorrowMorning() {
        val res = LocalTimeParser.parse("Buy milk tomorrow morning", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(26, zdt.dayOfMonth)
        assertEquals(9, zdt.hour)
    }

    @Test
    fun parsesIndianTimeCues() {
        val ki = LocalTimeParser.parse("Evening 6 ki milk boil cheyali", nowMillis, zone)
        assertTrue(ki.hasTime)
        val kiZdt = at(ki.triggerAtMillis!!)
        assertEquals(18, kiZdt.hour)
        assertEquals(0, kiZdt.minute)

        val baje = LocalTimeParser.parse("Dinner 7 baje", nowMillis, zone)
        assertTrue(baje.hasTime)
        val bajeZdt = at(baje.triggerAtMillis!!)
        assertEquals(19, bajeZdt.hour)
    }

    @Test
    fun parsesNoonAndMidnight() {
        val noon = LocalTimeParser.parse("Lunch at noon", nowMillis, zone)
        assertTrue(noon.hasTime)
        assertEquals(12, at(noon.triggerAtMillis!!).hour)
        assertEquals(26, at(noon.triggerAtMillis!!).dayOfMonth)

        val midnight = LocalTimeParser.parse("Restart router at midnight", nowMillis, zone)
        assertTrue(midnight.hasTime)
        val midZdt = at(midnight.triggerAtMillis!!)
        assertEquals(0, midZdt.hour)
        assertEquals(26, midZdt.dayOfMonth)
    }

    @Test
    fun parsesNextWeekday() {
        val res = LocalTimeParser.parse("Pay rent next monday", nowMillis, zone)
        assertTrue(res.hasTime)
        assertNotNull(res.triggerAtMillis)
        assertEquals(28, at(res.triggerAtMillis!!).dayOfMonth)
    }

    @Test
    fun returnsMissingTimeWhenNoCueExists() {
        val res = LocalTimeParser.parse("Buy milk and vegetables", nowMillis, zone)
        assertFalse(res.hasTime)
        assertNull(res.triggerAtMillis)
        assertNull(res.matchedText)
    }

    @Test
    fun explicitTodayPastTimeReturnsMissingTime() {
        val res = LocalTimeParser.parse("Call bank today at 9 am", nowMillis, zone)
        assertFalse(res.hasTime)
        assertNull(res.triggerAtMillis)
    }

    @Test
    fun sameDayWeekdayPastTimeRollsToNextWeek() {
        // 2026-12-25 is Friday 14:00, so Friday 9 am should roll to next Friday (2027-01-01).
        val res = LocalTimeParser.parse("Standup friday at 9 am", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(2027, zdt.year)
        assertEquals(1, zdt.monthValue)
        assertEquals(1, zdt.dayOfMonth)
        assertEquals(9, zdt.hour)
    }

    @Test
    fun tonightAtMidnightAnd1AmRollToNextDay() {
        val midnight = LocalTimeParser.parse("Back up phone tonight at 12", nowMillis, zone)
        assertTrue(midnight.hasTime)
        val midZdt = at(midnight.triggerAtMillis!!)
        assertEquals(26, midZdt.dayOfMonth)
        assertEquals(0, midZdt.hour)

        val oneAm = LocalTimeParser.parse("Drink water tonight at 1", nowMillis, zone)
        assertTrue(oneAm.hasTime)
        val oneZdt = at(oneAm.triggerAtMillis!!)
        assertEquals(26, oneZdt.dayOfMonth)
        assertEquals(1, oneZdt.hour)
    }

    @Test
    fun rejectsSpaceTimeWithoutMeridiemFalsePositive() {
        val res = LocalTimeParser.parse("Take 2 10 mg tablets", nowMillis, zone)
        assertFalse(res.hasTime)
        assertNull(res.triggerAtMillis)
    }

    @Test
    fun parsesBareHourFollowedByWordStartingWithL() {
        val res = LocalTimeParser.parse("Meet at 5 lunch", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(25, zdt.dayOfMonth)
        assertEquals(17, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun ignoresBareNightAdjectiveWithoutPreposition() {
        val res = LocalTimeParser.parse("Apply night cream", nowMillis, zone)
        assertFalse(res.hasTime)
        assertNull(res.triggerAtMillis)
    }

    @Test
    fun validatesFutureTriggerThreshold() {
        assertFalse(LocalTimeParser.isValidFutureTrigger(null, nowMillis))
        assertFalse(LocalTimeParser.isValidFutureTrigger(nowMillis - 1_000L, nowMillis))
        assertFalse(LocalTimeParser.isValidFutureTrigger(nowMillis + 3_000L, nowMillis))
        assertTrue(LocalTimeParser.isValidFutureTrigger(nowMillis + 10_000L, nowMillis))
    }

    @Test
    fun rejectsZeroRelativeDuration() {
        val res = LocalTimeParser.parse("Turn off gas in 0 minutes", nowMillis, zone)
        assertFalse(res.hasTime)
        assertNull(res.triggerAtMillis)
    }

    @Test
    fun parsesHalfAnHourAndTenMinutes() {
        val res = LocalTimeParser.parse("Check rice in half an hour and 10 minutes", nowMillis, zone)
        assertTrue(res.hasTime)
        val zdt = at(res.triggerAtMillis!!)
        assertEquals(14, zdt.hour)
        assertEquals(40, zdt.minute)
    }

    @Test
    fun rejectsPeriodFirstQuantities() {
        for (phrase in listOf("morning 2 tablets", "morning 2 pills", "morning 20 tablets", "evening 10 ml")) {
            val res = LocalTimeParser.parse(phrase, nowMillis, zone)
            assertFalse("Expected no time for '$phrase'", res.hasTime)
            assertNull(res.triggerAtMillis)
        }
    }

    @Test
    fun periodFirstRespectsExplicitMeridiem() {
        val pm = LocalTimeParser.parse("morning 7 pm", nowMillis, zone)
        assertTrue(pm.hasTime)
        assertEquals(19, at(pm.triggerAtMillis!!).hour)
        assertEquals(0, at(pm.triggerAtMillis!!).minute)

        val pmColon = LocalTimeParser.parse("morning 7:30 pm", nowMillis, zone)
        assertTrue(pmColon.hasTime)
        assertEquals(19, at(pmColon.triggerAtMillis!!).hour)
        assertEquals(30, at(pmColon.triggerAtMillis!!).minute)

        val compact = LocalTimeParser.parse("morning 2pm", nowMillis, zone)
        assertTrue(compact.hasTime)
        assertEquals(14, at(compact.triggerAtMillis!!).hour)
        assertEquals(0, at(compact.triggerAtMillis!!).minute)

        val amDotted = LocalTimeParser.parse("morning 7 p.m.", nowMillis, zone)
        assertTrue(amDotted.hasTime)
        assertEquals(19, at(amDotted.triggerAtMillis!!).hour)
    }
}

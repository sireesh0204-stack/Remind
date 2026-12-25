package com.portfolio.remind.domain

import com.portfolio.remind.model.RecurrenceRule
import com.portfolio.remind.model.RecurrenceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class RecurrenceCalculatorTest {

    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")
    private val nyc: ZoneId = ZoneId.of("America/New_York")

    private fun ms(y: Int, m: Int, d: Int, h: Int, min: Int, zone: ZoneId = ist): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private fun zdt(millis: Long, zone: ZoneId = ist): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

    @Test
    fun dailyHandlesEarlyCheckOffAndSnoozedDismissWithoutDrift() {
        val rule = RecurrenceRule(
            type = RecurrenceType.DAILY,
            anchorHour = 8,
            anchorMinute = 0,
            anchorEpochDay = LocalDate.of(2026, 12, 25).toEpochDay(),
        )
        // Early check-off at 07:50 for 08:00 alarm -> advances to tomorrow 08:00.
        val earlyNext = RecurrenceCalculator.nextOccurrenceAfter(
            rule = rule,
            previousTriggerMillis = ms(2026, 12, 25, 8, 0),
            nowMillis = ms(2026, 12, 25, 7, 50),
            zoneId = ist,
        )
        assertNotNull(earlyNext)
        val e = zdt(earlyNext!!)
        assertEquals(LocalDate.of(2026, 12, 26), e.toLocalDate())
        assertEquals(8, e.hour)
        assertEquals(0, e.minute)

        // Snoozed to 08:15, dismissed at 08:16 -> tomorrow stays anchored at 08:00.
        val snoozedNext = RecurrenceCalculator.nextOccurrenceAfter(
            rule = rule,
            previousTriggerMillis = ms(2026, 12, 25, 8, 15),
            nowMillis = ms(2026, 12, 25, 8, 16),
            zoneId = ist,
        )
        assertNotNull(snoozedNext)
        val s = zdt(snoozedNext!!)
        assertEquals(LocalDate.of(2026, 12, 26), s.toLocalDate())
        assertEquals(8, s.hour)
        assertEquals(0, s.minute)
    }

    @Test
    fun alternateDaysPreservesCadenceAcrossMidnightSnooze() {
        val anchorDay = LocalDate.of(2026, 12, 25).toEpochDay()
        val rule = RecurrenceRule(
            type = RecurrenceType.EVERY_N_DAYS,
            interval = 2,
            anchorHour = 23,
            anchorMinute = 55,
            anchorEpochDay = anchorDay,
        )
        // Snoozed across midnight to Dec 26 00:05 and dismissed at 00:06 -> next stays Dec 27 23:55.
        val next = RecurrenceCalculator.nextOccurrenceAfter(
            rule = rule,
            previousTriggerMillis = ms(2026, 12, 26, 0, 5),
            nowMillis = ms(2026, 12, 26, 0, 6),
            zoneId = ist,
        )
        assertNotNull(next)
        val n = zdt(next!!)
        assertEquals(LocalDate.of(2026, 12, 27), n.toLocalDate())
        assertEquals(23, n.hour)
        assertEquals(55, n.minute)

        // Every 3 days anchored Dec 25 -> Dec 28.
        val every3 = rule.copy(interval = 3, anchorHour = 9, anchorMinute = 0)
        val next3 = RecurrenceCalculator.nextOccurrenceAfter(
            rule = every3,
            previousTriggerMillis = ms(2026, 12, 25, 9, 0),
            nowMillis = ms(2026, 12, 25, 9, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2026, 12, 28), zdt(next3!!).toLocalDate())
    }

    @Test
    fun weeklySelectiveDaysAndMultiWeekIntervalAdvanceAccurately() {
        // 2026-12-25 is Friday (5). Mon=1, Wed=3, Fri=5.
        val mwf = RecurrenceRule(
            type = RecurrenceType.WEEKLY,
            interval = 1,
            daysOfWeek = setOf(1, 3, 5),
            anchorHour = 7,
            anchorMinute = 30,
            anchorEpochDay = LocalDate.of(2026, 12, 25).toEpochDay(),
        )
        val nextAfterFri = RecurrenceCalculator.nextOccurrenceAfter(
            rule = mwf,
            previousTriggerMillis = ms(2026, 12, 25, 7, 30),
            nowMillis = ms(2026, 12, 25, 7, 31),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2026, 12, 28), zdt(nextAfterFri!!).toLocalDate()) // Monday

        // Every 2 weeks on Mon(1) and Thu(4), anchored Mon Dec 21 -> Thu Dec 24 -> skips Dec 28-Jan 3 -> Mon Jan 4.
        val biweekly = RecurrenceRule(
            type = RecurrenceType.WEEKLY,
            interval = 2,
            daysOfWeek = setOf(1, 4),
            anchorHour = 17,
            anchorMinute = 0,
            anchorEpochDay = LocalDate.of(2026, 12, 21).toEpochDay(),
        )
        val afterThu = RecurrenceCalculator.nextOccurrenceAfter(
            rule = biweekly,
            previousTriggerMillis = ms(2026, 12, 24, 17, 0),
            nowMillis = ms(2026, 12, 24, 17, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 1, 4), zdt(afterThu!!).toLocalDate())
    }

    @Test
    fun monthlyClampsDay31WithoutLosingAnchorAndSupportsSelectiveMonths() {
        val monthly31 = RecurrenceRule(
            type = RecurrenceType.MONTHLY,
            interval = 1,
            dayOfMonth = 31,
            anchorHour = 9,
            anchorMinute = 0,
            anchorEpochDay = LocalDate.of(2027, 1, 31).toEpochDay(),
        )
        val feb = RecurrenceCalculator.nextOccurrenceAfter(
            rule = monthly31,
            previousTriggerMillis = ms(2027, 1, 31, 9, 0),
            nowMillis = ms(2027, 1, 31, 9, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 2, 28), zdt(feb!!).toLocalDate())

        val mar = RecurrenceCalculator.nextOccurrenceAfter(
            rule = monthly31,
            previousTriggerMillis = feb,
            nowMillis = feb + 60_000L,
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 3, 31), zdt(mar!!).toLocalDate())

        // Selective months: Jan, Apr, Jul, Oct on 1st; after Oct 1 -> next Jan 1.
        val quarterly = RecurrenceRule(
            type = RecurrenceType.MONTHLY,
            monthsOfYear = setOf(1, 4, 7, 10),
            dayOfMonth = 1,
            anchorHour = 10,
            anchorMinute = 0,
            anchorEpochDay = LocalDate.of(2026, 10, 1).toEpochDay(),
        )
        val nextJan = RecurrenceCalculator.nextOccurrenceAfter(
            rule = quarterly,
            previousTriggerMillis = ms(2026, 10, 1, 10, 0),
            nowMillis = ms(2026, 10, 1, 10, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 1, 1), zdt(nextJan!!).toLocalDate())

        // Every 2 months on 5th: Jan 5 -> Mar 5.
        val biMonthly = RecurrenceRule(
            type = RecurrenceType.MONTHLY,
            interval = 2,
            dayOfMonth = 5,
            anchorHour = 9,
            anchorMinute = 0,
            anchorEpochDay = LocalDate.of(2027, 1, 5).toEpochDay(),
        )
        val mar5 = RecurrenceCalculator.nextOccurrenceAfter(
            rule = biMonthly,
            previousTriggerMillis = ms(2027, 1, 5, 9, 0),
            nowMillis = ms(2027, 1, 5, 9, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 3, 5), zdt(mar5!!).toLocalDate())
    }

    @Test
    fun yearlyHandlesLeapDayClampingAndMultiYearInterval() {
        val leap = RecurrenceRule(
            type = RecurrenceType.YEARLY,
            interval = 1,
            monthsOfYear = setOf(2),
            dayOfMonth = 29,
            anchorHour = 9,
            anchorMinute = 0,
            anchorEpochDay = LocalDate.of(2028, 2, 29).toEpochDay(),
        )
        val y2029 = RecurrenceCalculator.nextOccurrenceAfter(
            rule = leap,
            previousTriggerMillis = ms(2028, 2, 29, 9, 0),
            nowMillis = ms(2028, 2, 29, 9, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2029, 2, 28), zdt(y2029!!).toLocalDate())

        val y2032 = RecurrenceCalculator.nextOccurrenceAfter(
            rule = leap,
            previousTriggerMillis = ms(2031, 2, 28, 9, 0),
            nowMillis = ms(2031, 2, 28, 9, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2032, 2, 29), zdt(y2032!!).toLocalDate())

        val biennial = RecurrenceRule(
            type = RecurrenceType.YEARLY,
            interval = 2,
            monthsOfYear = setOf(6),
            dayOfMonth = 1,
            anchorHour = 9,
            anchorMinute = 0,
            anchorEpochDay = LocalDate.of(2026, 6, 1).toEpochDay(),
        )
        val nextBiennial = RecurrenceCalculator.nextOccurrenceAfter(
            rule = biennial,
            previousTriggerMillis = ms(2026, 6, 1, 9, 0),
            nowMillis = ms(2026, 6, 1, 9, 1),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2028, 6, 1), zdt(nextBiennial!!).toLocalDate())
    }

    @Test
    fun dailyKeepsWallClockHourAcrossDstTransition() {
        // Spring forward in America/New_York: 2026-03-08 02:00 jumps to 03:00.
        val rule = RecurrenceRule(
            type = RecurrenceType.DAILY,
            anchorHour = 8,
            anchorMinute = 30,
            anchorEpochDay = LocalDate.of(2026, 3, 7).toEpochDay(),
        )
        val next = RecurrenceCalculator.nextOccurrenceAfter(
            rule = rule,
            previousTriggerMillis = ms(2026, 3, 7, 8, 30, nyc),
            nowMillis = ms(2026, 3, 7, 8, 31, nyc),
            zoneId = nyc,
        )
        val n = zdt(next!!, nyc)
        assertEquals(LocalDate.of(2026, 3, 8), n.toLocalDate())
        assertEquals(8, n.hour)
        assertEquals(30, n.minute)
    }

    @Test
    fun alignFirstTriggerSnapsToNextMatchingWeekday() {
        // Dec 25, 2026 is Friday; rule is Mon(1), Wed(3).
        val (aligned, anchored) = RecurrenceCalculator.alignFirstTrigger(
            rule = RecurrenceRule(type = RecurrenceType.WEEKLY, daysOfWeek = setOf(1, 3)),
            desiredTriggerMillis = ms(2026, 12, 25, 18, 0),
            nowMillis = ms(2026, 12, 25, 14, 0),
            zoneId = ist,
        )
        val a = zdt(aligned)
        assertEquals(LocalDate.of(2026, 12, 28), a.toLocalDate())
        assertEquals(18, a.hour)
        assertEquals(0, a.minute)
        assertEquals(LocalDate.of(2026, 12, 28).toEpochDay(), anchored.anchorEpochDay)
    }

    @Test
    fun jsonRoundTripAndCorruptFallbackWorkSafely() {
        assertNull(RecurrenceCalculator.toJsonOrNull(RecurrenceRule.NONE))
        assertEquals(RecurrenceRule.NONE, RecurrenceCalculator.fromJson(null))
        assertEquals(RecurrenceRule.NONE, RecurrenceCalculator.fromJson("{not json"))
        assertEquals(RecurrenceRule.NONE, RecurrenceCalculator.fromJson("""{"type":"UNKNOWN"}"""))

        val original = RecurrenceRule(
            type = RecurrenceType.MONTHLY,
            interval = 1,
            monthsOfYear = setOf(1, 4, 7, 10),
            dayOfMonth = 15,
            anchorHour = 9,
            anchorMinute = 30,
            anchorEpochDay = LocalDate.of(2027, 1, 15).toEpochDay(),
        )
        val json = RecurrenceCalculator.toJsonOrNull(original)
        assertNotNull(json)
        assertEquals(original, RecurrenceCalculator.fromJson(json))
    }

    @Test
    fun shortBadgeFormatsEveryRecurrenceType() {
        assertEquals("", RecurrenceCalculator.shortBadge(RecurrenceRule.NONE))
        assertEquals("Daily", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.DAILY)))
        assertEquals("Alt days", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.EVERY_N_DAYS, interval = 2)))
        assertEquals("Every 3 days", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.EVERY_N_DAYS, interval = 3)))
        assertEquals("Weekdays", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.WEEKLY, daysOfWeek = setOf(1, 2, 3, 4, 5))))
        assertEquals("Weekends", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.WEEKLY, daysOfWeek = setOf(6, 7))))
        assertEquals("Mon, Wed, Fri", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.WEEKLY, daysOfWeek = setOf(5, 1, 3))))
        assertEquals("Every 2 wks \u00B7 Mon, Thu", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.WEEKLY, interval = 2, daysOfWeek = setOf(1, 4))))
        assertEquals("Monthly \u00B7 1st", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.MONTHLY, dayOfMonth = 1)))
        assertEquals("Jan, Apr, Jul, Oct \u00B7 1st", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.MONTHLY, monthsOfYear = setOf(1, 4, 7, 10), dayOfMonth = 1)))
        assertEquals("Yearly \u00B7 Dec 25", RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.YEARLY, monthsOfYear = setOf(12), dayOfMonth = 25)))
        assertTrue(RecurrenceCalculator.shortBadge(RecurrenceRule(RecurrenceType.YEARLY, interval = 2, monthsOfYear = setOf(6), dayOfMonth = 1)).startsWith("Every 2 yrs"))
    }

    @Test
    fun alignFirstTriggerFindsFirstHitWhenIntervalGreaterThanOne() {
        // Dec 26, 2026 is Saturday; biweekly Monday should land on Mon Dec 28 (NOT Jan 11).
        val (biweeklyFirst, biweeklyRule) = RecurrenceCalculator.alignFirstTrigger(
            rule = RecurrenceRule(type = RecurrenceType.WEEKLY, interval = 2, daysOfWeek = setOf(1)),
            desiredTriggerMillis = ms(2026, 12, 26, 9, 0),
            nowMillis = ms(2026, 12, 25, 14, 0),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2026, 12, 28), zdt(biweeklyFirst).toLocalDate())
        val biweeklySecond = RecurrenceCalculator.nextOccurrenceAfter(
            rule = biweeklyRule,
            previousTriggerMillis = biweeklyFirst,
            nowMillis = biweeklyFirst + 60_000L,
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 1, 11), zdt(biweeklySecond!!).toLocalDate())

        // Every 2 months on 5th starting Dec 25 -> Jan 5, 2027 (NOT Feb 5), then Mar 5, 2027.
        val (monthlyFirst, monthlyRule) = RecurrenceCalculator.alignFirstTrigger(
            rule = RecurrenceRule(type = RecurrenceType.MONTHLY, interval = 2, dayOfMonth = 5),
            desiredTriggerMillis = ms(2026, 12, 25, 9, 0),
            nowMillis = ms(2026, 12, 25, 14, 0),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 1, 5), zdt(monthlyFirst).toLocalDate())
        val monthlySecond = RecurrenceCalculator.nextOccurrenceAfter(
            rule = monthlyRule,
            previousTriggerMillis = monthlyFirst,
            nowMillis = monthlyFirst + 60_000L,
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 3, 5), zdt(monthlySecond!!).toLocalDate())

        // Every 2 years on Jun 1 starting Dec 25, 2026 -> Jun 1, 2027 (NOT 2028), then Jun 1, 2029.
        val (yearlyFirst, yearlyRule) = RecurrenceCalculator.alignFirstTrigger(
            rule = RecurrenceRule(type = RecurrenceType.YEARLY, interval = 2, monthsOfYear = setOf(6), dayOfMonth = 1),
            desiredTriggerMillis = ms(2026, 12, 25, 9, 0),
            nowMillis = ms(2026, 12, 25, 14, 0),
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2027, 6, 1), zdt(yearlyFirst).toLocalDate())
        val yearlySecond = RecurrenceCalculator.nextOccurrenceAfter(
            rule = yearlyRule,
            previousTriggerMillis = yearlyFirst,
            nowMillis = yearlyFirst + 60_000L,
            zoneId = ist,
        )
        assertEquals(LocalDate.of(2029, 6, 1), zdt(yearlySecond!!).toLocalDate())
    }

    @Test
    fun isDueDistinguishesPastWithinGraceAndFutureTriggers() {
        val now = ms(2026, 12, 25, 14, 0)
        assertTrue(RecurrenceCalculator.isDue(null, now))
        assertTrue(RecurrenceCalculator.isDue(now - 1_000L, now))
        assertTrue(RecurrenceCalculator.isDue(now + LocalTimeParser.MIN_FUTURE_MILLIS, now))
        assertTrue(!RecurrenceCalculator.isDue(now + LocalTimeParser.MIN_FUTURE_MILLIS + 1L, now))
    }
}

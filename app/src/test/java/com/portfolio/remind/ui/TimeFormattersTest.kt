package com.portfolio.remind.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class TimeFormattersTest {

    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")

    @Test
    fun localDateUtcMidnightMillisPreservesLocalDayEastOfUtc() {
        // 2026-12-25 02:00 IST is still 2026-12-24 20:30 UTC; picker seed must be 2026-12-25 UTC midnight.
        val earlyIst = ZonedDateTime.of(2026, 12, 25, 2, 0, 0, 0, ist).toInstant().toEpochMilli()
        val seedUtc = TimeFormatters.localDateUtcMidnightMillis(earlyIst, ist)
        val utcDate = Instant.ofEpochMilli(seedUtc).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals(2026, utcDate.year)
        assertEquals(12, utcDate.monthValue)
        assertEquals(25, utcDate.dayOfMonth)
    }

    @Test
    fun tonightChipLabelSwitchesToTomorrowAfterTargetHour() {
        val afternoon = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, ist)
        val evening = ZonedDateTime.of(2026, 12, 25, 20, 0, 0, 0, ist)
        val nearCutoff = ZonedDateTime.of(2026, 12, 25, 18, 59, 56, 0, ist)
        assertEquals("Tonight 7 PM", TimeFormatters.tonightChipLabel(19, afternoon))
        assertEquals("Tomorrow 7 PM", TimeFormatters.tonightChipLabel(19, evening))
        assertEquals("Tomorrow 7 PM", TimeFormatters.tonightChipLabel(19, nearCutoff))
    }

    @Test
    fun formatCountdownReportsOverdueAfterGracePeriod() {
        val now = 1_000_000L
        assertEquals("Ringing now", TimeFormatters.formatCountdown(now, now))
        assertEquals("Ringing now", TimeFormatters.formatCountdown(now - 30_000L, now))
        assertEquals("Ringing now", TimeFormatters.formatCountdown(now - 60_000L, now))
        assertEquals("Overdue", TimeFormatters.formatCountdown(now - 60_001L, now))
        assertEquals("in 2m 05s", TimeFormatters.formatCountdown(now + 125_000L, now))
    }

    @Test
    fun formatAlarmBadgeIncludesYearAcrossYearBoundary() {
        val nowDec = ZonedDateTime.of(2026, 12, 25, 12, 0, 0, 0, ist).toInstant().toEpochMilli()
        val nextYear = ZonedDateTime.of(2027, 1, 3, 9, 30, 0, 0, ist).toInstant().toEpochMilli()
        val sameYear = ZonedDateTime.of(2026, 12, 30, 9, 30, 0, 0, ist).toInstant().toEpochMilli()
        val nextYearBadge = TimeFormatters.formatAlarmBadge(nextYear, ist, is24Hour = true, nowMillis = nowDec)
        val sameYearBadge = TimeFormatters.formatAlarmBadge(sameYear, ist, is24Hour = true, nowMillis = nowDec)
        assertTrue("Expected year in $nextYearBadge", nextYearBadge.contains("2027"))
        assertTrue("Did not expect year in $sameYearBadge", !sameYearBadge.contains("2026"))
    }

    @Test
    fun tonightAtRollsToTomorrowWithinMinFutureMargin() {
        val justBefore7Pm = ZonedDateTime.of(2026, 12, 25, 18, 59, 56, 0, ist).toInstant().toEpochMilli()
        val result = Instant.ofEpochMilli(TimeFormatters.tonightAt(19, 0, ist, justBefore7Pm)).atZone(ist)
        assertEquals(26, result.dayOfMonth)
        assertEquals(19, result.hour)
        assertEquals(0, result.minute)

        val safelyBefore7Pm = ZonedDateTime.of(2026, 12, 25, 18, 59, 50, 0, ist).toInstant().toEpochMilli()
        val sameDay = Instant.ofEpochMilli(TimeFormatters.tonightAt(19, 0, ist, safelyBefore7Pm)).atZone(ist)
        assertEquals(25, sameDay.dayOfMonth)
        assertEquals(19, sameDay.hour)
    }
}

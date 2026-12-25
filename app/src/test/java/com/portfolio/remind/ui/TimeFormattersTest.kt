package com.portfolio.remind.ui

import org.junit.Assert.assertEquals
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
        assertEquals("Tonight 7 PM", TimeFormatters.tonightChipLabel(19, afternoon))
        assertEquals("Tomorrow 7 PM", TimeFormatters.tonightChipLabel(19, evening))
    }
}

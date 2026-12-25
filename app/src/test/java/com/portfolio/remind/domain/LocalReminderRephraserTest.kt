package com.portfolio.remind.domain

import com.portfolio.remind.model.CaptureSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class LocalReminderRephraserTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val nowMillis: Long = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun stripsFillersAndTimePhrase() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "Hey um remind me to buy milk at 6:30 pm please",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(res.hasTime)
        assertNotNull(res.triggerAtMillis)
        assertEquals(CaptureSource.OFFLINE_LOCAL, res.captureSource)
        assertEquals("Buy milk", res.cleanText)
    }

    @Test
    fun preservesUntimedNoteAndFlagsMissingTime() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "please remind me to pick up dry cleaning",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(res.hasTime)
        assertNull(res.triggerAtMillis)
        assertEquals("Pick up dry cleaning", res.cleanText)
    }

    @Test
    fun handlesRelativeTimeAndCapitalization() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "set a reminder to call the plumber in 20 minutes",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(res.hasTime)
        assertEquals("Call the plumber", res.cleanText)
    }

    @Test
    fun keepsTrailingPrepositionWhenNoTimeWasParsed() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "Check what she asked for",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(res.hasTime)
        assertEquals("Check what she asked for", res.cleanText)
    }

    @Test
    fun preservesDosageAndRatioTextWhenAnotherTimeIsPresent() {
        val meds = LocalReminderRephraser.process(
            rawTranscript = "Take morning 2 tablets at 8 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(meds.hasTime)
        assertEquals("Take morning 2 tablets", meds.cleanText)

        val ratio = LocalReminderRephraser.process(
            rawTranscript = "Prepare 1:1 notes tomorrow",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(ratio.hasTime)
        assertEquals("Prepare 1:1 notes", ratio.cleanText)
    }
}

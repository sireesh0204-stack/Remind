package com.portfolio.remind.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIdleTrackerTest {

    @Test
    fun expiresAfterFiveSecondsOfSilenceFromStart() {
        val tracker = VoiceIdleTracker(idleTimeoutMs = 5_000L, speechRmsThreshold = 0.22f)
        tracker.reset(1_000L)

        assertEquals(5_000L, tracker.remainingMs(1_000L))
        assertFalse(tracker.isIdleExpired(5_999L))
        assertEquals(1L, tracker.remainingMs(5_999L))
        assertTrue(tracker.isIdleExpired(6_000L))
    }

    @Test
    fun resetsOnNewTranscriptAndIgnoresDuplicateText() {
        val tracker = VoiceIdleTracker(idleTimeoutMs = 5_000L, speechRmsThreshold = 0.22f)
        tracker.reset(0L)

        assertTrue(tracker.onTranscript("Call mom", 2_000L))
        assertEquals(5_000L, tracker.remainingMs(2_000L))
        assertFalse(tracker.onTranscript("  Call mom  ", 4_000L))
        assertEquals(3_000L, tracker.remainingMs(4_000L))
        assertTrue(tracker.onTranscript("Call mom at 6 pm", 4_500L))
        assertEquals(5_000L, tracker.remainingMs(4_500L))
    }

    @Test
    fun streamingModeIgnoresAmbientRmsAfterTranscriptWhileCloudWavUsesRms() {
        val tracker = VoiceIdleTracker(idleTimeoutMs = 5_000L, speechRmsThreshold = 0.22f)
        tracker.reset(0L)
        // Before any transcript arrives, loud speech RMS resets idle timer
        assertTrue(tracker.onRms(0.40f, 1_500L, useRmsWhenTranscriptPresent = false))
        assertEquals(5_000L, tracker.remainingMs(1_500L))

        // Once transcript is present, streaming mode ignores RMS so fan/TV noise does not stall auto-save
        assertTrue(tracker.onTranscript("Buy milk", 2_000L))
        assertFalse(tracker.onRms(0.65f, 4_000L, useRmsWhenTranscriptPresent = false))
        assertEquals(3_000L, tracker.remainingMs(4_000L))

        // Cloud WAV mode (no live transcript) still uses RMS activity
        assertTrue(tracker.onRms(0.65f, 4_000L, useRmsWhenTranscriptPresent = true))
        assertEquals(5_000L, tracker.remainingMs(4_000L))
    }

    @Test
    fun ignoresSubThresholdAmbientNoise() {
        val tracker = VoiceIdleTracker(idleTimeoutMs = 5_000L, speechRmsThreshold = 0.22f)
        tracker.reset(0L)

        assertFalse(tracker.onRms(0.10f, 3_000L, useRmsWhenTranscriptPresent = true))
        assertFalse(tracker.onRms(0.21f, 4_000L, useRmsWhenTranscriptPresent = false))
        assertEquals(1_000L, tracker.remainingMs(4_000L))
    }
}

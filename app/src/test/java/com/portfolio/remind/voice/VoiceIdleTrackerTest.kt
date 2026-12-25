package com.portfolio.remind.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIdleTrackerTest {

    @Test
    fun expiresAfterFiveSecondsOfSilenceFromStart() {
        assertEquals(3_000L, VoiceIdleTracker.DEFAULT_POST_SPEECH_IDLE_TIMEOUT_MS)
        val tracker = VoiceIdleTracker()
        tracker.reset(1_000L)

        assertEquals(5_000L, tracker.activeTimeoutMs())
        assertEquals(5_000L, tracker.remainingMs(1_000L))
        assertFalse(tracker.isIdleExpired(5_999L))
        assertEquals(1L, tracker.remainingMs(5_999L))
        assertTrue(tracker.isIdleExpired(6_000L))
    }

    @Test
    fun switchesToPostSpeechTimeoutAfterTranscriptAndIgnoresDuplicates() {
        val tracker = VoiceIdleTracker()
        tracker.reset(0L)

        assertTrue(tracker.onTranscript("Call mom", 2_000L))
        assertEquals(3_000L, tracker.activeTimeoutMs())
        assertEquals(3_000L, tracker.remainingMs(2_000L))

        assertFalse(tracker.onTranscript("  Call mom  ", 3_000L))
        assertEquals(2_000L, tracker.remainingMs(3_000L))

        assertTrue(tracker.onTranscript("Call mom at 6 pm", 3_500L))
        assertEquals(3_000L, tracker.remainingMs(3_500L))
        assertFalse(tracker.isIdleExpired(6_499L))
        assertTrue(tracker.isIdleExpired(6_500L))
    }

    @Test
    fun streamingModeIgnoresAmbientRmsAfterTranscript() {
        val tracker = VoiceIdleTracker()
        tracker.reset(0L)

        // Before any transcript arrives, loud speech RMS refreshes the 5s pre-speech timer without shortening it.
        assertTrue(tracker.onRms(0.40f, 1_500L, useRmsWhenTranscriptPresent = false))
        assertEquals(5_000L, tracker.activeTimeoutMs())
        assertEquals(5_000L, tracker.remainingMs(1_500L))

        // Once transcript is present, streaming mode ignores RMS so fan/TV noise does not stall the 3.0s save.
        assertTrue(tracker.onTranscript("Buy milk", 2_000L))
        assertEquals(3_000L, tracker.activeTimeoutMs())
        assertFalse(tracker.onRms(0.65f, 3_000L, useRmsWhenTranscriptPresent = false))
        assertEquals(2_000L, tracker.remainingMs(3_000L))
        assertFalse(tracker.isIdleExpired(4_999L))
        assertTrue(tracker.isIdleExpired(5_000L))
    }

    @Test
    fun cloudWavModeRequiresSustainedSpeechBeforeShorteningTimeout() {
        val tracker = VoiceIdleTracker()
        tracker.reset(0L)

        // Single brief RMS spike keeps the 5s timeout.
        assertTrue(tracker.onRms(0.45f, 1_000L, useRmsWhenTranscriptPresent = true))
        assertEquals(5_000L, tracker.activeTimeoutMs())
        assertEquals(5_000L, tracker.remainingMs(1_000L))

        // Quiet frame resets consecutive speech counter.
        assertFalse(tracker.onRms(0.10f, 1_200L, useRmsWhenTranscriptPresent = true))
        assertTrue(tracker.onRms(0.45f, 1_500L, useRmsWhenTranscriptPresent = true))
        assertEquals(5_000L, tracker.activeTimeoutMs())

        // Second consecutive voice frame switches to 3.0s post-speech timeout.
        assertTrue(tracker.onRms(0.50f, 1_600L, useRmsWhenTranscriptPresent = true))
        assertEquals(3_000L, tracker.activeTimeoutMs())
        assertEquals(3_000L, tracker.remainingMs(1_600L))

        // Continued speech refreshes the 3.0s window; silence after it expires cleanly at +3.0s.
        assertTrue(tracker.onRms(0.35f, 2_200L, useRmsWhenTranscriptPresent = true))
        assertEquals(3_000L, tracker.remainingMs(2_200L))
        assertFalse(tracker.isIdleExpired(5_199L))
        assertTrue(tracker.isIdleExpired(5_200L))
    }

    @Test
    fun resetRestoresFiveSecondPreSpeechTimeout() {
        val tracker = VoiceIdleTracker()
        tracker.reset(0L)
        assertTrue(tracker.onTranscript("Drink water", 1_000L))
        assertEquals(3_000L, tracker.activeTimeoutMs())

        tracker.reset(2_000L)
        assertEquals(5_000L, tracker.activeTimeoutMs())
        assertEquals(5_000L, tracker.remainingMs(2_000L))
    }

    @Test
    fun ignoresSubThresholdAmbientNoise() {
        val tracker = VoiceIdleTracker()
        tracker.reset(0L)

        assertFalse(tracker.onRms(0.10f, 3_000L, useRmsWhenTranscriptPresent = true))
        assertFalse(tracker.onRms(0.21f, 4_000L, useRmsWhenTranscriptPresent = false))
        assertEquals(1_000L, tracker.remainingMs(4_000L))
    }
}

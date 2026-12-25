package com.portfolio.remind.voice

/**
 * Tracks speech/transcript activity after the microphone opens so capture can
 * auto-save after [idleTimeoutMs] of inactivity without ambient noise stalling
 * live-transcription modes once words have appeared.
 */
class VoiceIdleTracker(
    val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    val speechRmsThreshold: Float = DEFAULT_SPEECH_RMS_THRESHOLD,
) {
    private var lastActivityMs: Long = 0L
    private var lastTranscript: String = ""
    private var hasHeardTranscript: Boolean = false

    @Synchronized
    fun reset(nowMs: Long) {
        lastActivityMs = nowMs
        lastTranscript = ""
        hasHeardTranscript = false
    }

    @Synchronized
    fun onTranscript(text: String, nowMs: Long): Boolean {
        val cleaned = text.trim()
        if (cleaned.isEmpty() || cleaned == lastTranscript) return false
        lastTranscript = cleaned
        hasHeardTranscript = true
        lastActivityMs = nowMs
        return true
    }

    @Synchronized
    fun onRms(rmsLevel: Float, nowMs: Long, useRmsWhenTranscriptPresent: Boolean): Boolean {
        if (rmsLevel < speechRmsThreshold) return false
        if (hasHeardTranscript && !useRmsWhenTranscriptPresent) return false
        lastActivityMs = nowMs
        return true
    }

    @Synchronized
    fun remainingMs(nowMs: Long): Long {
        val elapsed = (nowMs - lastActivityMs).coerceAtLeast(0L)
        return (idleTimeoutMs - elapsed).coerceAtLeast(0L)
    }

    @Synchronized
    fun isIdleExpired(nowMs: Long): Boolean = remainingMs(nowMs) == 0L

    companion object {
        const val DEFAULT_IDLE_TIMEOUT_MS = 5_000L
        const val DEFAULT_SPEECH_RMS_THRESHOLD = 0.22f
    }
}

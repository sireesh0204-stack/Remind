package com.portfolio.remind.voice

/**
 * Tracks speech/transcript activity after the microphone opens so capture can
 * auto-save after [initialIdleTimeoutMs] of pre-speech silence, or quickly
 * after [postSpeechIdleTimeoutMs] once the user finishes speaking, without
 * ambient noise stalling live-transcription modes once words have appeared.
 */
class VoiceIdleTracker(
    val initialIdleTimeoutMs: Long = DEFAULT_INITIAL_IDLE_TIMEOUT_MS,
    val postSpeechIdleTimeoutMs: Long = DEFAULT_POST_SPEECH_IDLE_TIMEOUT_MS,
    val speechRmsThreshold: Float = DEFAULT_SPEECH_RMS_THRESHOLD,
    val minRmsFramesForSpeech: Int = DEFAULT_MIN_RMS_FRAMES_FOR_SPEECH,
) {
    private var lastActivityMs: Long = 0L
    private var lastTranscript: String = ""
    private var hasHeardTranscript: Boolean = false
    private var hasHeardSpeech: Boolean = false
    private var consecutiveSpeechRmsFrames: Int = 0

    @Synchronized
    fun reset(nowMs: Long) {
        lastActivityMs = nowMs
        lastTranscript = ""
        hasHeardTranscript = false
        hasHeardSpeech = false
        consecutiveSpeechRmsFrames = 0
    }

    @Synchronized
    fun onTranscript(text: String, nowMs: Long): Boolean {
        val cleaned = text.trim()
        if (cleaned.isEmpty() || cleaned == lastTranscript) return false
        lastTranscript = cleaned
        hasHeardTranscript = true
        hasHeardSpeech = true
        lastActivityMs = nowMs
        return true
    }

    @Synchronized
    fun onRms(rmsLevel: Float, nowMs: Long, useRmsWhenTranscriptPresent: Boolean): Boolean {
        if (rmsLevel < speechRmsThreshold) {
            consecutiveSpeechRmsFrames = 0
            return false
        }
        if (hasHeardTranscript && !useRmsWhenTranscriptPresent) return false
        lastActivityMs = nowMs
        if (useRmsWhenTranscriptPresent) {
            consecutiveSpeechRmsFrames += 1
            if (consecutiveSpeechRmsFrames >= minRmsFramesForSpeech) {
                hasHeardSpeech = true
            }
        }
        return true
    }

    @Synchronized
    fun activeTimeoutMs(): Long =
        if (hasHeardSpeech) postSpeechIdleTimeoutMs else initialIdleTimeoutMs

    @Synchronized
    fun remainingMs(nowMs: Long): Long {
        val elapsed = (nowMs - lastActivityMs).coerceAtLeast(0L)
        return (activeTimeoutMs() - elapsed).coerceAtLeast(0L)
    }

    @Synchronized
    fun isIdleExpired(nowMs: Long): Boolean = remainingMs(nowMs) == 0L

    companion object {
        const val DEFAULT_INITIAL_IDLE_TIMEOUT_MS = 5_000L
        const val DEFAULT_POST_SPEECH_IDLE_TIMEOUT_MS = 3_000L
        const val DEFAULT_SPEECH_RMS_THRESHOLD = 0.22f
        const val DEFAULT_MIN_RMS_FRAMES_FOR_SPEECH = 2
    }
}

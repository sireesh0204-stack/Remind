package com.portfolio.remind.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveProtocolTest {

    @Test
    fun buildsSecureWssUrlAndRejectsHttp() {
        assertEquals(
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent",
            GeminiLiveProtocol.buildWebSocketUrl("https://generativelanguage.googleapis.com/"),
        )
        assertTrue(runCatching { GeminiLiveProtocol.buildWebSocketUrl("http://example.com") }.isFailure)
        assertTrue(runCatching { GeminiLiveProtocol.buildWebSocketUrl("https://example.com?key=abc") }.isFailure)
        assertTrue(runCatching { GeminiLiveProtocol.buildWebSocketUrl("https://example.com#frag") }.isFailure)
        assertTrue(runCatching { GeminiLiveProtocol.buildWebSocketUrl("https://u:p@example.com") }.isFailure)
        assertTrue(runCatching { GeminiLiveProtocol.buildWebSocketUrl("https://localhost") }.isFailure)
        assertTrue(runCatching { GeminiLiveProtocol.buildWebSocketUrl("https://127.0.0.1") }.isFailure)
        assertTrue(runCatching { GeminiLiveProtocol.buildWebSocketUrl("https://169.254.169.254") }.isFailure)
    }

    @Test
    fun buildsDedicatedTranscribeSetupJson() {
        val json = JSONObject(GeminiLiveProtocol.buildSetupJson("gemini-transcribe-live-1"))
        val setup = json.getJSONObject("setup")
        assertEquals("models/gemini-transcribe-live-1", setup.getString("model"))
        assertEquals(
            "TEXT",
            setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0),
        )
        assertEquals(
            "SMART",
            setup.getJSONObject("inputAudioTranscription").getString("mode"),
        )
    }

    @Test
    fun parsesInterimFinalAndTurnCompleteEvents() {
        val msg = """
            {
              "serverContent": {
                "interimInputTranscription": {"text": "buy"},
                "inputTranscription": {"text": "Buy milk at 6 pm"},
                "turnComplete": true
              }
            }
        """.trimIndent()
        val events = GeminiLiveProtocol.parseServerMessage(msg)
        assertEquals(3, events.size)
        assertTrue(events[0] is LiveServerEvent.InterimTranscript)
        assertEquals("Buy milk at 6 pm", (events[1] as LiveServerEvent.FinalTranscript).text)
        assertTrue(events[2] is LiveServerEvent.TurnComplete)
    }

    @Test
    fun reducerReplacesCumulativeFinalAndAppendsWhenIncremental() {
        val replace = TranscriptReducer(replaceOnFinal = true)
        replace.onInterim("buy")
        assertEquals("buy", replace.liveDisplayText())
        replace.onFinal("Buy milk")
        assertEquals("Buy milk", replace.bestFinalText())
        replace.onFinal("Buy milk tomorrow")
        assertEquals("Buy milk tomorrow", replace.bestFinalText())

        val append = TranscriptReducer(replaceOnFinal = false)
        append.onFinal("Buy milk")
        append.onFinal("at 6 pm")
        assertEquals("Buy milk at 6 pm", append.bestFinalText())

        // Blank final frames must never wipe existing final or interim text.
        replace.onFinal("")
        replace.onFinal("   ")
        assertEquals("Buy milk tomorrow", replace.bestFinalText())
        replace.onInterim("at noon")
        replace.onFinal("")
        assertEquals("Buy milk tomorrow at noon", replace.liveDisplayText())
    }

    @Test
    fun reducerPreservesIncrementalInterimAndDeduplicatesCumulativeInterim() {
        val append = TranscriptReducer(replaceOnFinal = false)
        append.onFinal("Buy milk")
        append.onInterim("at 6 pm")
        assertEquals("Buy milk at 6 pm", append.bestFinalText())
        assertEquals("Buy milk at 6 pm", append.liveDisplayText())

        val replace = TranscriptReducer(replaceOnFinal = true)
        replace.onFinal("Buy milk")
        replace.onInterim("Buy milk at 7 pm")
        assertEquals("Buy milk at 7 pm", replace.liveDisplayText())
    }

    @Test
    fun reducerBestFinalTextPrefersLongerExtendingInterimOnlyWhenReplacing() {
        val replace = TranscriptReducer(replaceOnFinal = true)
        replace.onFinal("Buy milk")
        replace.onInterim("Buy milk at 7 pm")
        assertEquals("Buy milk at 7 pm", replace.bestFinalText())

        replace.onInterim("Buy")
        assertEquals("Buy milk", replace.bestFinalText())

        replace.onInterim("something else")
        assertEquals("Buy milk", replace.bestFinalText())
    }
}

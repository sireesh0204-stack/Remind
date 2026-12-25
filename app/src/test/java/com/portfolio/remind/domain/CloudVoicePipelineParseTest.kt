package com.portfolio.remind.domain

import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class CloudVoicePipelineParseTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    @Test
    fun parsesOpenAiChatCompletionContent() {
        val body = """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": "{\"clean_text\":\"Boil milk\",\"has_time\":true,\"trigger_iso\":\"2026-12-25T18:00\"}"
                  }
                }
              ]
            }
        """.trimIndent()
        val content = CloudVoicePipeline.parseOpenAiRewriteResponse(body)
        assertNotNull(content)
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = content!!,
            rawTranscript = "evening 6 ki boil milk",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
        )
        assertNotNull(parsed)
        assertEquals("Boil milk", parsed!!.cleanText)
        assertTrue(parsed.hasTime)
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(parsed.triggerAtMillis!!), zone)
        assertEquals(18, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun parsesGeminiCandidateAndMarkdownFences() {
        val body = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "text": "```json\n{\"clean_text\":\"Buy groceries\",\"has_time\":false,\"trigger_iso\":null}\n```"
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val content = CloudVoicePipeline.parseGeminiRewriteResponse(body)
        assertNotNull(content)
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = content!!,
            rawTranscript = "uh buy groceries",
            zoneId = zone,
            source = CaptureSource.CLOUD_API,
        )
        assertNotNull(parsed)
        assertEquals("Buy groceries", parsed!!.cleanText)
        assertFalse(parsed.hasTime)
        assertNull(parsed.triggerAtMillis)
    }

    @Test
    fun parsesAnthropicMessagesResponse() {
        val body = """
            {
              "content": [
                {
                  "type": "text",
                  "text": "{\"clean_text\":\"Call dentist\",\"has_time\":false,\"trigger_iso\":null}"
                }
              ]
            }
        """.trimIndent()
        val content = CloudVoicePipeline.parseAnthropicRewriteResponse(body)
        assertNotNull(content)
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = content!!,
            rawTranscript = "um call dentist",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
        )
        assertNotNull(parsed)
        assertEquals("Call dentist", parsed!!.cleanText)
        assertFalse(parsed.hasTime)
    }

    @Test
    fun malformedModelOutputReturnsNullForFallback() {
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = "Sorry, I did not understand that.",
            rawTranscript = "Call doctor",
            zoneId = zone,
            source = CaptureSource.CLOUD_API,
        )
        assertNull(parsed)
    }

    @Test
    fun pastTriggerIsoDowngradesToMissingTime() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Take pill","has_time":true,"trigger_iso":"2026-12-25T09:00"}""",
            rawTranscript = "take pill at 9 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(parsed)
        assertFalse(parsed!!.hasTime)
        assertNull(parsed.triggerAtMillis)
    }

    @Test
    fun validateHttpsBaseUrlRejectsInsecureAndSchemeless() {
        assertEquals(
            "https://api.groq.com/openai/v1",
            CloudVoicePipeline.validateHttpsBaseUrl("https://api.groq.com/openai/v1/"),
        )
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("http://api.example.com/v1") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("api.example.com/v1") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("https://api.example.com/v1?foo=bar") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("https://api.example.com/v1#frag") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("https://user:pass@api.example.com/v1") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("https://localhost/v1") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("https://127.0.0.1/v1") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("https://[::1]/v1") }.isFailure)
        assertTrue(runCatching { CloudVoicePipeline.validateHttpsBaseUrl("https://169.254.169.254/latest") }.isFailure)
    }

    @Test
    fun skipsThoughtAndThinkingBlocksInGeminiAndAnthropicResponses() {
        val gemini = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {"thought": true, "text": "thinking..."},
                      {"text": "{\"clean_text\":\"Walk dog\",\"has_time\":false,\"trigger_iso\":null}"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val gText = CloudVoicePipeline.parseGeminiRewriteResponse(gemini)
        assertNotNull(gText)
        assertEquals("Walk dog", CloudVoicePipeline.extractReminderJson(gText!!, "walk dog", zone, CaptureSource.CLOUD_API)?.cleanText)

        val anthropic = """
            {
              "content": [
                {"type": "thinking", "thinking": "reasoning..."},
                {"type": "text", "text": "{\"clean_text\":\"Water plants\",\"has_time\":false,\"trigger_iso\":null}"}
              ]
            }
        """.trimIndent()
        val aText = CloudVoicePipeline.parseAnthropicRewriteResponse(anthropic)
        assertNotNull(aText)
        assertEquals("Water plants", CloudVoicePipeline.extractReminderJson(aText!!, "water plants", zone, CaptureSource.CLOUD_API)?.cleanText)
    }

    @Test
    fun encodePathSegmentStripsModelsPrefixWithoutSlashEncoding() {
        assertEquals(
            "gemini-3.5-flash-lite",
            CloudVoicePipeline.encodePathSegment("models/gemini-3.5-flash-lite".trim().removePrefix("models/")),
        )
    }

    @Test
    fun defaultModelsMatchVoiceFlowGeminiLiveAndFlashLite() {
        val s = AppSettings()
        assertEquals(ApiProviderProfile.DEFAULT_GEMINI_ID, s.activeVoiceProviderId)
        assertEquals("gemini-transcribe-live-1", s.activeVoiceModelId)
        assertEquals(ApiProviderProfile.DEFAULT_GEMINI_ID, s.activeRewriteProviderId)
        assertEquals("gemini-3.5-flash-lite", s.activeRewriteModelId)
        assertFalse(s.useDifferentRewriteProvider)
        assertEquals(ApiProviderProfile.DEFAULT_GEMINI_ID, s.effectiveRewriteProvider()?.id)
    }
}

package com.portfolio.remind.domain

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
        val httpFailed = runCatching {
            CloudVoicePipeline.validateHttpsBaseUrl("http://api.example.com/v1")
        }.isFailure
        assertTrue(httpFailed)
        val schemelessFailed = runCatching {
            CloudVoicePipeline.validateHttpsBaseUrl("api.example.com/v1")
        }.isFailure
        assertTrue(schemelessFailed)
    }

    @Test
    fun appSettingsToStringRedactsSecrets() {
        val s = AppSettings(
            transcriberApiKey = "gsk_super_secret_123",
            rewriteApiKey = "AIza_super_secret_456",
        )
        val text = s.toString()
        assertFalse(text.contains("gsk_super_secret_123"))
        assertFalse(text.contains("AIza_super_secret_456"))
        assertTrue(text.contains("<redacted>"))
    }
}

package com.portfolio.remind.domain

import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.RecurrenceType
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

    @Test
    fun extractReminderJsonHonorsIsNoteAndClearsTimeFields() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val untimed = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Wifi password is blue42","is_note":true,"has_time":true,"trigger_iso":"2026-12-26T10:00"}""",
            rawTranscript = "wifi password is blue42",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(untimed)
        assertTrue(untimed!!.isNote)
        assertFalse(untimed.hasTime)
        assertNull(untimed.triggerAtMillis)
        assertEquals("Wifi password is blue42", untimed.cleanText)

        val declarative = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Plumber comes tomorrow at 10 am","is_note":true,"has_time":true,"trigger_iso":"2026-12-26T10:00"}""",
            rawTranscript = "this is a note plumber comes tomorrow at 10 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(declarative)
        assertTrue(declarative!!.isNote)
        assertFalse(declarative.hasTime)
        assertNull(declarative.triggerAtMillis)
        assertEquals("Plumber comes tomorrow at 10 am", declarative.cleanText)
    }

    @Test
    fun extractReminderJsonFallsBackToRawTranscriptNoteIntent() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val omitted = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"This is a note wifi password is blue42","has_time":true,"trigger_iso":"2026-12-26T10:00"}""",
            rawTranscript = "this is a note wifi password is blue42",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(omitted)
        assertTrue(omitted!!.isNote)
        assertFalse(omitted.hasTime)
        assertNull(omitted.triggerAtMillis)
        assertEquals("Wifi password is blue42", omitted.cleanText)

        val explicitFalse = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Wifi password is blue42","is_note":false,"has_time":true,"trigger_iso":"2026-12-26T10:00"}""",
            rawTranscript = "this is a note wifi password is blue42",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(explicitFalse)
        assertTrue(explicitFalse!!.isNote)
        assertFalse(explicitFalse.hasTime)
        assertNull(explicitFalse.triggerAtMillis)
        assertEquals("Wifi password is blue42", explicitFalse.cleanText)
    }

    @Test
    fun cloudTimedTakeNotesIsNotOverriddenAsNote() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Take notes at the lecture","has_time":true,"trigger_iso":"2026-12-26T10:00","is_note":false}""",
            rawTranscript = "Take notes at the lecture tomorrow at 10 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(parsed)
        assertFalse(parsed!!.isNote)
        assertTrue(parsed.hasTime)
        assertNotNull(parsed.triggerAtMillis)
        assertEquals("Take notes at the lecture", parsed.cleanText)
    }

    @Test
    fun cloudNoteStrippingCapitalizesLeadingCharacter() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"This is a note wifi password is blue42","has_time":false,"trigger_iso":null,"is_note":true}""",
            rawTranscript = "This is a note wifi password is blue42",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(parsed)
        assertTrue(parsed!!.isNote)
        assertFalse(parsed.hasTime)
        assertNull(parsed.triggerAtMillis)
        assertEquals("Wifi password is blue42", parsed.cleanText)
    }

    @Test
    fun cloudSoftAndVerbNoteWithTimeRoutesToConfirmation() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val soft = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Call mom at 5 pm","is_note":true,"has_time":false,"trigger_iso":null}""",
            rawTranscript = "Note to self: call mom at 5 pm",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(soft)
        assertFalse(soft!!.isNote)
        assertFalse(soft.hasTime)
        assertNull(soft.triggerAtMillis)
        assertEquals("Call mom at 5 pm", soft.cleanText)

        val verb = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Write a note to the teacher tomorrow at 8 am","is_note":false,"has_time":true,"trigger_iso":"2026-12-26T08:00"}""",
            rawTranscript = "Write a note to the teacher tomorrow at 8 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(verb)
        assertFalse(verb!!.isNote)
        assertFalse(verb.hasTime)
        assertNull(verb.triggerAtMillis)
        assertEquals("Write a note to the teacher tomorrow at 8 am", verb.cleanText)
    }

    @Test
    fun cloudModelIsNoteTrueWithSpokenTimeAndNoExplicitNoteRoutesToConfirmation() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val parsed = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Call mom","is_note":true,"has_time":true,"trigger_iso":"2026-12-26T10:00"}""",
            rawTranscript = "Call mom tomorrow at 10 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(parsed)
        assertFalse(parsed!!.isNote)
        assertFalse(parsed.hasTime)
        assertNull(parsed.triggerAtMillis)
        assertEquals("Call mom", parsed.cleanText)
    }

    @Test
    fun parsesCloudRecurrenceAndFallsBackToLocalRecurrence() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val withJson = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Take vitamins","is_note":false,"has_time":true,"trigger_iso":"2026-12-26T08:00","recurrence":{"type":"weekly","interval":1,"days_of_week":[1,3,5]}}""",
            rawTranscript = "take vitamins every monday wednesday friday at 8 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(withJson)
        assertTrue(withJson!!.hasTime)
        assertEquals(RecurrenceType.WEEKLY, withJson.recurrence.type)
        assertEquals(setOf(1, 3, 5), withJson.recurrence.daysOfWeek)
        // Dec 26 2026 is Saturday; aligned first trigger snaps to Monday Dec 28 08:00.
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(withJson.triggerAtMillis!!), zone)
        assertEquals(28, zdt.dayOfMonth)
        assertEquals(8, zdt.hour)

        val fallbackLocal = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Water plants","is_note":false,"has_time":true,"trigger_iso":"2026-12-26T07:00"}""",
            rawTranscript = "Water plants alternate days at 7 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(fallbackLocal)
        assertEquals(RecurrenceType.EVERY_N_DAYS, fallbackLocal!!.recurrence.type)
        assertEquals(2, fallbackLocal.recurrence.interval)

        val noteClearsRecurrence = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Plumber comes every Monday","is_note":true,"has_time":false,"trigger_iso":null,"recurrence":{"type":"weekly","days_of_week":[1]}}""",
            rawTranscript = "This is a note, plumber comes every Monday",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(noteClearsRecurrence)
        assertTrue(noteClearsRecurrence!!.isNote)
        assertEquals(RecurrenceType.NONE, noteClearsRecurrence.recurrence.type)
    }

    @Test
    fun cloudExplicitNoneRecurrenceIsNotOverriddenAndConfirmationKeepsRecurrence() {
        val nowMillis = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        val explicitNone = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Prepare weekly report","is_note":false,"has_time":true,"trigger_iso":"2026-12-25T16:00","recurrence":{"type":"none"}}""",
            rawTranscript = "Prepare weekly report at 4 pm",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(explicitNone)
        assertEquals(RecurrenceType.NONE, explicitNone!!.recurrence.type)

        val confirmWithRecurrence = CloudVoicePipeline.extractReminderJson(
            modelText = """{"clean_text":"Write a note every Monday at 8 am","is_note":true,"has_time":false,"trigger_iso":null}""",
            rawTranscript = "Write a note every Monday at 8 am",
            zoneId = zone,
            source = CaptureSource.HYBRID_STREAM_REWRITE,
            nowMillis = nowMillis,
        )
        assertNotNull(confirmWithRecurrence)
        assertEquals(false, confirmWithRecurrence!!.isNote)
        assertEquals(false, confirmWithRecurrence.hasTime)
        assertEquals(RecurrenceType.WEEKLY, confirmWithRecurrence.recurrence.type)
        assertEquals(setOf(1), confirmWithRecurrence.recurrence.daysOfWeek)
    }
}

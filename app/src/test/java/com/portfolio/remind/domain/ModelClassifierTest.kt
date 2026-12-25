package com.portfolio.remind.domain

import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.VoiceTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelClassifierTest {

    @Test
    fun parsesAndRanksGeminiModelsWithDefaultsFirst() {
        val raw = """
            {
              "models": [
                {
                  "name": "models/gemini-3.8-flash",
                  "displayName": "Gemini 3.8 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3.5-flash-lite",
                  "displayName": "Gemini 3.5 Flash-Lite",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-transcribe-1",
                  "displayName": "Gemini Transcribe 1",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-transcribe-live-1",
                  "displayName": "Gemini Transcribe Live 1",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Embedding",
                  "supportedGenerationMethods": ["embedContent"]
                }
              ]
            }
        """.trimIndent()

        val (items, nextToken) = ModelClassifier.parseGeminiModelsJson(raw)
        assertEquals(null, nextToken)
        val result = ModelClassifier.buildDiscoveryResult(items)

        assertEquals("gemini-transcribe-live-1", result.voiceModels.first().id)
        assertEquals(VoiceTransport.GEMINI_LIVE_WS, result.voiceModels.first().voiceTransport)
        assertEquals("gemini-3.5-flash-lite", result.rewriteModels.first().id)
        assertTrue(result.voiceModels.none { it.id.contains("embedding") })
        assertTrue(result.rewriteModels.none { it.id.contains("transcribe") })
    }

    @Test
    fun parsesOpenAiAndAnthropicLists() {
        val openAiJson = """
            {"data":[{"id":"whisper-large-v3-turbo"},{"id":"llama-3.1-8b-instant"}]}
        """.trimIndent()
        val oRes = ModelClassifier.buildDiscoveryResult(ModelClassifier.parseOpenAiModelsJson(openAiJson))
        assertEquals("whisper-large-v3-turbo", oRes.voiceModels.first().id)
        assertEquals("llama-3.1-8b-instant", oRes.rewriteModels.first().id)

        val anthropicJson = """
            {"data":[{"id":"claude-haiku-4-5","display_name":"Claude Haiku 4.5"}]}
        """.trimIndent()
        val aItems = ModelClassifier.parseAnthropicModelsJson(anthropicJson)
        assertEquals(1, aItems.size)
        assertTrue(aItems.first().isRewriteCapable)
    }

    @Test
    fun dropdownHelperPinsDefaultAndFiltersByKeyword() {
        val gemini = ApiProviderProfile.defaultGeminiProfile()
        val rewrite = ModelDropdownHelper.buildRewriteModels(gemini, "gemini-3.5-flash-lite")
        assertEquals("gemini-3.5-flash-lite", rewrite.first().id)
        val filtered = ModelDropdownHelper.filterByKeyword(rewrite, "helium")
        assertEquals(1, filtered.size)
        assertEquals("gemini-helium", filtered.first().id)
        assertTrue(ModelClassifier.isTranscribeVoiceModel("gemini-transcribe-live-1", ApiProviderType.GEMINI))
    }

    @Test
    fun retainsGroqAndNvidiaLlama33ModelsAndInfersLiveBadgeForUnlistedDefault() {
        val openAiJson = """
            {"data":[
              {"id":"llama-3.1-8b-instant"},
              {"id":"llama-3.3-70b-versatile"},
              {"id":"meta/llama-3.3-70b-instruct"}
            ]}
        """.trimIndent()
        val result = ModelClassifier.buildDiscoveryResult(ModelClassifier.parseOpenAiModelsJson(openAiJson))
        val ids = result.rewriteModels.map { it.id }
        assertTrue(ids.contains("llama-3.1-8b-instant"))
        assertTrue(ids.contains("llama-3.3-70b-versatile"))
        assertTrue(ids.contains("meta/llama-3.3-70b-instruct"))

        val pinned = ModelDropdownHelper.pinDefaultFirst(emptyList(), "gemini-transcribe-live-1")
        assertEquals(VoiceTransport.GEMINI_LIVE_WS, pinned.first().voiceTransport)
    }
}

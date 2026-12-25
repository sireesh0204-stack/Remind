package com.portfolio.remind.domain

import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.DiscoveredModel
import com.portfolio.remind.model.VoiceTransport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class VoiceCaptureOrchestratorTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val nowMillis: Long = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun offlineForcesLocalStream() {
        val settings = AppSettings()
        assertEquals(
            CaptureStrategy.OFFLINE_LOCAL_STREAM,
            VoiceCaptureOrchestrator.decideStrategy(settings, voiceApiKey = "AIzaTest", isOnline = false),
        )
    }

    @Test
    fun defaultGeminiLiveWithKeyUsesGeminiLiveWs() {
        val settings = AppSettings()
        assertEquals(
            CaptureStrategy.GEMINI_LIVE_WS,
            VoiceCaptureOrchestrator.decideStrategy(settings, voiceApiKey = "AIzaTest", isOnline = true),
        )
    }

    @Test
    fun groqWhisperUsesCloudWavRest() {
        val settings = AppSettings(
            activeVoiceProviderId = ApiProviderProfile.DEFAULT_GROQ_ID,
            activeVoiceModelId = "whisper-large-v3-turbo",
        )
        assertEquals(
            CaptureStrategy.CLOUD_WAV_REST,
            VoiceCaptureOrchestrator.decideStrategy(settings, voiceApiKey = "gsk_test", isOnline = true),
        )
    }

    @Test
    fun localProviderOrBlankKeyUsesOfflineLocalStream() {
        val local = AppSettings(
            activeVoiceProviderId = ApiProviderProfile.LOCAL_PROVIDER_ID,
            activeVoiceModelId = ApiProviderProfile.LOCAL_VOICE_MODEL_ID,
        )
        assertEquals(
            CaptureStrategy.OFFLINE_LOCAL_STREAM,
            VoiceCaptureOrchestrator.decideStrategy(local, voiceApiKey = "ignored", isOnline = true),
        )
        assertEquals(
            CaptureStrategy.OFFLINE_LOCAL_STREAM,
            VoiceCaptureOrchestrator.decideStrategy(AppSettings(), voiceApiKey = "", isOnline = true),
        )
    }

    @Test
    fun effectiveRewriteProviderSharesVoiceUnlessChecked() {
        val shared = AppSettings(
            activeVoiceProviderId = ApiProviderProfile.DEFAULT_GEMINI_ID,
            activeRewriteProviderId = ApiProviderProfile.DEFAULT_OPENAI_ID,
            useDifferentRewriteProvider = false,
        )
        assertEquals(ApiProviderProfile.DEFAULT_GEMINI_ID, shared.effectiveRewriteProvider()?.id)

        val separate = shared.copy(useDifferentRewriteProvider = true)
        assertEquals(ApiProviderProfile.DEFAULT_OPENAI_ID, separate.effectiveRewriteProvider()?.id)
    }

    @Test
    fun anthropicAndBlankVoiceModelFallBackToOfflineLocalStream() {
        val anthropic = AppSettings(
            activeVoiceProviderId = ApiProviderProfile.DEFAULT_ANTHROPIC_ID,
            activeVoiceModelId = "claude-haiku-4-5",
        )
        assertEquals(
            CaptureStrategy.OFFLINE_LOCAL_STREAM,
            VoiceCaptureOrchestrator.decideStrategy(anthropic, voiceApiKey = "sk-ant-test", isOnline = true),
        )
        val blankModel = AppSettings(
            activeVoiceProviderId = ApiProviderProfile.DEFAULT_GROQ_ID,
            activeVoiceModelId = "",
        )
        assertEquals(
            CaptureStrategy.OFFLINE_LOCAL_STREAM,
            VoiceCaptureOrchestrator.decideStrategy(blankModel, voiceApiKey = "gsk_test", isOnline = true),
        )
    }

    @Test
    fun sttOnlyVoiceProviderReturnsNullEffectiveRewriteWhenUnchecked() {
        val sttOnly = ApiProviderProfile(
            id = "custom_stt",
            name = "Custom STT",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://stt.example.com/v1",
            voiceModels = listOf(
                DiscoveredModel("whisper-custom", "Whisper Custom", true, false, VoiceTransport.OPENAI_AUDIO_REST),
            ),
            rewriteModels = emptyList(),
        )
        val settings = AppSettings(
            providers = ApiProviderProfile.defaultBuiltInProviders() + sttOnly,
            activeVoiceProviderId = "custom_stt",
            activeVoiceModelId = "whisper-custom",
            activeRewriteProviderId = ApiProviderProfile.DEFAULT_GEMINI_ID,
            useDifferentRewriteProvider = false,
        )
        assertNull(settings.effectiveRewriteProvider())
    }

    @Test
    fun processTranscriptFallsBackLocallyWhenOffline() = runTest {
        val res = VoiceCaptureOrchestrator.processTranscript(
            rawTranscript = "Hey um remind me to pay bill at 6:30 pm",
            settings = AppSettings(),
            rewriteApiKey = "AIzaTest",
            isOnline = false,
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals(CaptureSource.OFFLINE_LOCAL, res.captureSource)
        assertTrue(res.hasTime)
        assertEquals("Pay bill", res.cleanText)
    }
}

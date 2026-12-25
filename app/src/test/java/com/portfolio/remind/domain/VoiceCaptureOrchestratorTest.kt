package com.portfolio.remind.domain

import com.portfolio.remind.model.ApiProviderFormat
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
    fun offlineForcesLocalMode() {
        val settings = AppSettings(
            transcriberApiKey = "key1",
            rewriteApiKey = "key2",
            preferLiveStreaming = false,
        )
        assertEquals(CaptureSource.OFFLINE_LOCAL, VoiceCaptureOrchestrator.decideMode(settings, isOnline = false))
    }

    @Test
    fun onlineWithPreferStreamingAndRewriteKeyUsesHybrid() {
        val settings = AppSettings(
            transcriberApiKey = "key1",
            rewriteApiKey = "key2",
            preferLiveStreaming = true,
            clearSentenceRewrite = true,
        )
        assertEquals(
            CaptureSource.HYBRID_STREAM_REWRITE,
            VoiceCaptureOrchestrator.decideMode(settings, isOnline = true),
        )
    }

    @Test
    fun onlineWithoutPreferStreamingAndTranscriberKeyUsesCloudWav() {
        val settings = AppSettings(
            transcriberApiKey = "key1",
            rewriteApiKey = "key2",
            preferLiveStreaming = false,
        )
        assertEquals(
            CaptureSource.CLOUD_API,
            VoiceCaptureOrchestrator.decideMode(settings, isOnline = true),
        )
    }

    @Test
    fun onlineWithoutKeysOrOfflineFormatUsesLocal() {
        val blank = AppSettings()
        assertEquals(CaptureSource.OFFLINE_LOCAL, VoiceCaptureOrchestrator.decideMode(blank, isOnline = true))

        val offlineOnly = AppSettings(
            transcriberFormat = ApiProviderFormat.OFFLINE_ONLY,
            transcriberApiKey = "key1",
            rewriteFormat = ApiProviderFormat.OFFLINE_ONLY,
            rewriteApiKey = "key2",
            preferLiveStreaming = false,
        )
        assertEquals(CaptureSource.OFFLINE_LOCAL, VoiceCaptureOrchestrator.decideMode(offlineOnly, isOnline = true))
    }

    @Test
    fun processTranscriptFallsBackLocallyWhenOffline() = runTest {
        val settings = AppSettings(rewriteApiKey = "key2", clearSentenceRewrite = true)
        val res = VoiceCaptureOrchestrator.processTranscript(
            rawTranscript = "Hey um remind me to pay bill at 6:30 pm",
            settings = settings,
            isOnline = false,
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals(CaptureSource.OFFLINE_LOCAL, res.captureSource)
        assertTrue(res.hasTime)
        assertEquals("Pay bill", res.cleanText)
    }
}

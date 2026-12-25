package com.portfolio.remind.domain

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.portfolio.remind.model.ApiProviderFormat
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ParsedReminderResult
import java.time.ZoneId

/**
 * Decides whether a voice capture runs via hybrid live streaming + cloud rewrite,
 * full cloud WAV transcription + rewrite, or fully offline local processing.
 * Enforces the single-mic rule: the UI runs either SpeechRecognizer or AudioRecord, never both.
 */
object VoiceCaptureOrchestrator {

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun decideMode(settings: AppSettings, isOnline: Boolean): CaptureSource {
        if (!isOnline) return CaptureSource.OFFLINE_LOCAL

        val hasCloudTranscriber = settings.transcriberFormat != ApiProviderFormat.OFFLINE_ONLY &&
            settings.transcriberApiKey.isNotBlank()
        val hasCloudRewrite = settings.rewriteFormat != ApiProviderFormat.OFFLINE_ONLY &&
            settings.rewriteApiKey.isNotBlank() &&
            settings.clearSentenceRewrite

        if (!settings.preferLiveStreaming && hasCloudTranscriber) {
            return CaptureSource.CLOUD_API
        }
        if (hasCloudRewrite) {
            return CaptureSource.HYBRID_STREAM_REWRITE
        }
        return CaptureSource.OFFLINE_LOCAL
    }

    fun modeLabel(mode: CaptureSource): String = when (mode) {
        CaptureSource.CLOUD_API -> "Cloud Transcriber + Rewrite"
        CaptureSource.HYBRID_STREAM_REWRITE -> "Live Stream + Cloud Rewrite"
        CaptureSource.OFFLINE_LOCAL -> "Offline Local"
        CaptureSource.MANUAL -> "Manual Note"
    }

    suspend fun processTranscript(
        rawTranscript: String,
        settings: AppSettings,
        isOnline: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        source: CaptureSource = CaptureSource.HYBRID_STREAM_REWRITE,
    ): ParsedReminderResult {
        val hasCloudRewrite = isOnline &&
            settings.clearSentenceRewrite &&
            settings.rewriteFormat != ApiProviderFormat.OFFLINE_ONLY &&
            settings.rewriteApiKey.isNotBlank()

        if (!hasCloudRewrite) {
            return LocalReminderRephraser.process(
                rawTranscript = rawTranscript,
                nowMillis = nowMillis,
                zoneId = zoneId,
            )
        }
        return CloudVoicePipeline.rewriteAndExtract(
            rawTranscript = rawTranscript,
            nowMillis = nowMillis,
            zoneId = zoneId,
            settings = settings,
            baseSource = source,
        )
    }

    suspend fun processRecordedWav(
        wavBytes: ByteArray,
        settings: AppSettings,
        isOnline: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Result<ParsedReminderResult> {
        if (!isOnline) {
            return Result.failure(IllegalStateException("Phone is offline. Switch to Offline Local mode or reconnect."))
        }
        val transcriptResult = CloudVoicePipeline.transcribeAudio(wavBytes, settings)
        val rawText = transcriptResult.getOrElse { err ->
            return Result.failure(err)
        }
        if (rawText.isBlank()) {
            return Result.failure(IllegalStateException("No words were transcribed from the recording."))
        }
        val parsed = processTranscript(
            rawTranscript = rawText,
            settings = settings,
            isOnline = true,
            nowMillis = nowMillis,
            zoneId = zoneId,
            source = CaptureSource.CLOUD_API,
        )
        return Result.success(parsed)
    }
}

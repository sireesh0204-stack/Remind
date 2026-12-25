package com.portfolio.remind.domain

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ParsedReminderResult
import com.portfolio.remind.model.VoiceTransport
import java.time.ZoneId

enum class CaptureStrategy {
    GEMINI_LIVE_WS,
    CLOUD_WAV_REST,
    OFFLINE_LOCAL_STREAM,
}

/**
 * Selects the best capture strategy matching VoiceFlow's provider configuration while
 * enforcing the single-mic rule and falling back cleanly offline.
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

    fun decideStrategy(
        settings: AppSettings,
        voiceApiKey: String,
        isOnline: Boolean,
    ): CaptureStrategy {
        if (!isOnline) return CaptureStrategy.OFFLINE_LOCAL_STREAM
        val provider = settings.activeVoiceProvider() ?: return CaptureStrategy.OFFLINE_LOCAL_STREAM
        if (provider.type == ApiProviderType.LOCAL_ON_DEVICE ||
            provider.type == ApiProviderType.ANTHROPIC ||
            voiceApiKey.isBlank() ||
            settings.activeVoiceModelId.isBlank()
        ) {
            return CaptureStrategy.OFFLINE_LOCAL_STREAM
        }
        val activeModel = settings.activeVoiceModel()
        val isGeminiLive = provider.type == ApiProviderType.GEMINI && (
            activeModel?.voiceTransport == VoiceTransport.GEMINI_LIVE_WS ||
                settings.activeVoiceModelId.lowercase().contains("live")
            )
        return if (isGeminiLive) {
            CaptureStrategy.GEMINI_LIVE_WS
        } else {
            CaptureStrategy.CLOUD_WAV_REST
        }
    }

    fun strategyLabel(strategy: CaptureStrategy, modelId: String): String = when (strategy) {
        CaptureStrategy.GEMINI_LIVE_WS -> "Live WS · $modelId"
        CaptureStrategy.CLOUD_WAV_REST -> "Cloud · $modelId"
        CaptureStrategy.OFFLINE_LOCAL_STREAM -> "Offline Local"
    }

    fun decideCaptureSource(
        strategy: CaptureStrategy,
        settings: AppSettings,
        rewriteApiKey: String,
        isOnline: Boolean,
    ): CaptureSource {
        val rewriteProvider = settings.effectiveRewriteProvider()
        val hasCloudRewrite = isOnline &&
            settings.clearSentenceRewrite &&
            rewriteProvider != null &&
            rewriteProvider.type != ApiProviderType.LOCAL_ON_DEVICE &&
            settings.activeRewriteModelId.isNotBlank() &&
            rewriteApiKey.isNotBlank()
        return when (strategy) {
            CaptureStrategy.GEMINI_LIVE_WS -> CaptureSource.GEMINI_LIVE_WS
            CaptureStrategy.CLOUD_WAV_REST -> CaptureSource.CLOUD_API
            CaptureStrategy.OFFLINE_LOCAL_STREAM ->
                if (hasCloudRewrite) CaptureSource.HYBRID_STREAM_REWRITE else CaptureSource.OFFLINE_LOCAL
        }
    }

    suspend fun processTranscript(
        rawTranscript: String,
        settings: AppSettings,
        rewriteApiKey: String,
        isOnline: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        source: CaptureSource = CaptureSource.HYBRID_STREAM_REWRITE,
    ): ParsedReminderResult {
        val rewriteProvider = settings.effectiveRewriteProvider()
        val hasCloudRewrite = isOnline &&
            settings.clearSentenceRewrite &&
            rewriteProvider != null &&
            rewriteProvider.type != ApiProviderType.LOCAL_ON_DEVICE &&
            settings.activeRewriteModelId.isNotBlank() &&
            rewriteApiKey.isNotBlank()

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
            provider = rewriteProvider,
            apiKey = rewriteApiKey,
            modelId = settings.activeRewriteModelId,
            clearSentenceRewrite = settings.clearSentenceRewrite,
            baseSource = source,
        )
    }

    suspend fun processRecordedWav(
        wavBytes: ByteArray,
        settings: AppSettings,
        voiceApiKey: String,
        rewriteApiKey: String,
        isOnline: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Result<ParsedReminderResult> {
        if (!isOnline) {
            return Result.failure(IllegalStateException("Phone is offline."))
        }
        val voiceProvider = settings.activeVoiceProvider()
            ?: return Result.failure(IllegalStateException("No voice provider selected."))
        val transcriptResult = CloudVoicePipeline.transcribeAudio(
            wavBytes = wavBytes,
            provider = voiceProvider,
            apiKey = voiceApiKey,
            modelId = settings.activeVoiceModelId,
        )
        val rawText = transcriptResult.getOrElse { err ->
            return Result.failure(err)
        }
        if (rawText.isBlank()) {
            return Result.failure(IllegalStateException("No words were transcribed."))
        }
        val parsed = processTranscript(
            rawTranscript = rawText,
            settings = settings,
            rewriteApiKey = rewriteApiKey,
            isOnline = true,
            nowMillis = nowMillis,
            zoneId = zoneId,
            source = CaptureSource.CLOUD_API,
        )
        return Result.success(parsed)
    }
}

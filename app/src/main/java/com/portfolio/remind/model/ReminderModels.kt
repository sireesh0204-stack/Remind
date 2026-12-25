package com.portfolio.remind.model

enum class ReminderStatus {
    MISSING_TIME,
    SCHEDULED,
    SNOOZED,
    COMPLETED,
}

enum class CaptureSource {
    GEMINI_LIVE_WS,
    CLOUD_API,
    HYBRID_STREAM_REWRITE,
    OFFLINE_LOCAL,
    MANUAL,
}

enum class ThemeMode(val displayName: String) {
    SYSTEM_ADAPTIVE("System Adaptive"),
    LIGHT("Light"),
    OLED_DARK("OLED Dark"),
}

data class ReminderItem(
    val id: Long = 0L,
    val rawTranscript: String,
    val cleanText: String,
    val status: ReminderStatus,
    val triggerAtMillis: Long? = null,
    val ringtoneUri: String? = null,
    val ringtoneTitle: String? = null,
    val captureSource: CaptureSource = CaptureSource.MANUAL,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class AppSettings(
    val providers: List<ApiProviderProfile> = ApiProviderProfile.defaultBuiltInProviders(),
    val activeVoiceProviderId: String = ApiProviderProfile.DEFAULT_GEMINI_ID,
    val activeVoiceModelId: String = ApiProviderProfile.DEFAULT_VOICE_MODEL_ID,
    val activeRewriteProviderId: String = ApiProviderProfile.DEFAULT_GEMINI_ID,
    val activeRewriteModelId: String = ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID,
    val useDifferentRewriteProvider: Boolean = false,
    val clearSentenceRewrite: Boolean = true,
    val defaultRingtoneUri: String? = null,
    val defaultRingtoneTitle: String = "Default Alarm",
    val ringOnSilent: Boolean = true,
    val snoozeMinutes: Int = 10,
    val speakConfirmations: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM_ADAPTIVE,
) {
    fun activeVoiceProvider(): ApiProviderProfile? =
        providers.firstOrNull { it.id == activeVoiceProviderId } ?: providers.firstOrNull()

    fun activeVoiceModel(): DiscoveredModel? {
        val provider = activeVoiceProvider() ?: return null
        return provider.voiceModels.firstOrNull { it.id == activeVoiceModelId }
            ?: provider.allModels.firstOrNull { it.id == activeVoiceModelId }
    }

    fun activeRewriteProvider(): ApiProviderProfile? =
        providers.firstOrNull { it.id == activeRewriteProviderId } ?: activeVoiceProvider()

    fun effectiveRewriteProvider(): ApiProviderProfile? {
        if (!useDifferentRewriteProvider) {
            val voice = activeVoiceProvider() ?: return null
            val canRewrite = voice.rewriteModels.isNotEmpty() || voice.type == ApiProviderType.LOCAL_ON_DEVICE
            return if (canRewrite) voice else null
        }
        return activeRewriteProvider()
    }
}

data class TimeParseResult(
    val hasTime: Boolean,
    val triggerAtMillis: Long?,
    val matchedText: String?,
)

data class ParsedReminderResult(
    val rawTranscript: String,
    val cleanText: String,
    val hasTime: Boolean,
    val triggerAtMillis: Long?,
    val captureSource: CaptureSource,
    val fallbackNote: String? = null,
)

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
)

package com.portfolio.remind.model

enum class ReminderStatus {
    MISSING_TIME,
    SCHEDULED,
    SNOOZED,
    COMPLETED,
}

enum class CaptureSource {
    CLOUD_API,
    HYBRID_STREAM_REWRITE,
    OFFLINE_LOCAL,
    MANUAL,
}

enum class ApiProviderFormat(val displayName: String) {
    OPENAI_COMPATIBLE("OpenAI / Groq"),
    GEMINI("Gemini"),
    OFFLINE_ONLY("Offline Local"),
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
    val transcriberFormat: ApiProviderFormat = ApiProviderFormat.OPENAI_COMPATIBLE,
    val transcriberBaseUrl: String = "https://api.groq.com/openai/v1",
    val transcriberModel: String = "whisper-large-v3-turbo",
    val transcriberApiKey: String = "",
    val rewriteFormat: ApiProviderFormat = ApiProviderFormat.OPENAI_COMPATIBLE,
    val rewriteBaseUrl: String = "https://api.groq.com/openai/v1",
    val rewriteModel: String = "llama-3.1-8b-instant",
    val rewriteApiKey: String = "",
    val clearSentenceRewrite: Boolean = true,
    val preferLiveStreaming: Boolean = true,
    val defaultRingtoneUri: String? = null,
    val defaultRingtoneTitle: String = "Default Alarm",
    val ringOnSilent: Boolean = true,
    val snoozeMinutes: Int = 10,
    val speakConfirmations: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM_ADAPTIVE,
) {
    override fun toString(): String {
        val tKey = if (transcriberApiKey.isBlank()) "" else "<redacted>"
        val rKey = if (rewriteApiKey.isBlank()) "" else "<redacted>"
        return "AppSettings(transcriberFormat=$transcriberFormat, transcriberBaseUrl=$transcriberBaseUrl, " +
            "transcriberModel=$transcriberModel, transcriberApiKey=$tKey, " +
            "rewriteFormat=$rewriteFormat, rewriteBaseUrl=$rewriteBaseUrl, " +
            "rewriteModel=$rewriteModel, rewriteApiKey=$rKey, " +
            "clearSentenceRewrite=$clearSentenceRewrite, preferLiveStreaming=$preferLiveStreaming, " +
            "defaultRingtoneUri=$defaultRingtoneUri, defaultRingtoneTitle=$defaultRingtoneTitle, " +
            "ringOnSilent=$ringOnSilent, snoozeMinutes=$snoozeMinutes, " +
            "speakConfirmations=$speakConfirmations, themeMode=$themeMode)"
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

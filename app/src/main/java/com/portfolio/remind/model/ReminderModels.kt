package com.portfolio.remind.model

enum class ReminderStatus {
    MISSING_TIME,
    SCHEDULED,
    SNOOZED,
    COMPLETED,
    NOTE,
}

enum class RecurrenceType {
    NONE,
    DAILY,
    EVERY_N_DAYS,
    WEEKLY,
    MONTHLY,
    YEARLY,
}

data class RecurrenceRule(
    val type: RecurrenceType = RecurrenceType.NONE,
    val interval: Int = 1,
    val daysOfWeek: Set<Int> = emptySet(),
    val monthsOfYear: Set<Int> = emptySet(),
    val dayOfMonth: Int? = null,
    val anchorHour: Int? = null,
    val anchorMinute: Int? = null,
    val anchorEpochDay: Long? = null,
) {
    val isRepeating: Boolean get() = type != RecurrenceType.NONE

    fun sanitized(): RecurrenceRule {
        if (type == RecurrenceType.NONE) return NONE
        val safeInterval = when (type) {
            RecurrenceType.DAILY -> 1
            RecurrenceType.EVERY_N_DAYS -> interval.coerceIn(2, 365)
            RecurrenceType.WEEKLY -> interval.coerceIn(1, 52)
            RecurrenceType.MONTHLY -> interval.coerceIn(1, 24)
            RecurrenceType.YEARLY -> interval.coerceIn(1, 20)
            RecurrenceType.NONE -> 1
        }
        val safeDays = daysOfWeek.filter { it in 1..7 }.toSet()
        val safeMonths = monthsOfYear.filter { it in 1..12 }.toSet()
        val safeDom = dayOfMonth?.coerceIn(1, 31)
        val safeHour = anchorHour?.coerceIn(0, 23)
        val safeMin = anchorMinute?.coerceIn(0, 59)
        return copy(
            interval = safeInterval,
            daysOfWeek = if (type == RecurrenceType.WEEKLY) safeDays else emptySet(),
            monthsOfYear = if (type == RecurrenceType.MONTHLY || type == RecurrenceType.YEARLY) safeMonths else emptySet(),
            dayOfMonth = if (type == RecurrenceType.MONTHLY || type == RecurrenceType.YEARLY) safeDom else null,
            anchorHour = safeHour,
            anchorMinute = safeMin,
        )
    }

    companion object {
        val NONE = RecurrenceRule()
    }
}

enum class CaptureSource {
    GEMINI_LIVE_WS,
    CLOUD_API,
    HYBRID_STREAM_REWRITE,
    OFFLINE_LOCAL,
    MANUAL,
}

enum class ThemeMode(
    val displayName: String,
    val subtitle: String,
) {
    SYSTEM_ADAPTIVE("System Adaptive", "Nexar light · Dunelight OLED"),
    DUNELIGHT("Dunelight", "OLED obsidian · violet horizon"),
    DRIFT("Drift", "Warm espresso · calm focus"),
    HAVEN("Haven", "Spatial glass · mint-teal glow"),
    NEXAR("Nexar", "Airy daylight · crisp bento"),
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
    val recurrence: RecurrenceRule = RecurrenceRule.NONE,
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
    val isNote: Boolean = false,
    val recurrence: RecurrenceRule = RecurrenceRule.NONE,
)

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
)

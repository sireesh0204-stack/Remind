package com.portfolio.remind.data

import android.content.Context
import android.content.SharedPreferences
import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.util.concurrent.Executor
import java.util.concurrent.Executors

class SettingsRepository internal constructor(
    private val prefs: SharedPreferences,
    private val secretStore: SecretBackend,
    private val secretExecutor: Executor,
) {

    constructor(context: Context) : this(
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        secretStore = ApiSecretStore(context),
        secretExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "RemindSecretStore").apply { isDaemon = true }
        },
    )

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _providerHasKey = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val providerHasKey: StateFlow<Map<String, Boolean>> = _providerHasKey.asStateFlow()

    private val _decryptFailedProviders = MutableStateFlow<Set<String>>(emptySet())
    val decryptFailedProviders: StateFlow<Set<String>> = _decryptFailedProviders.asStateFlow()

    private val _secretSaveError = MutableStateFlow<String?>(null)
    val secretSaveError: StateFlow<String?> = _secretSaveError.asStateFlow()

    val current: AppSettings
        get() = _settings.value

    init {
        refreshKeyStatesAsync()
    }

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        save(next)
        _settings.value = next
    }

    fun selectActiveVoiceModel(providerId: String, modelId: String) {
        update { cfg ->
            var nextRewriteProviderId = cfg.activeRewriteProviderId
            var nextRewriteModelId = cfg.activeRewriteModelId
            if (!cfg.useDifferentRewriteProvider) {
                val p = cfg.providers.firstOrNull { it.id == providerId }
                if (p != null && (p.rewriteModels.isNotEmpty() || p.type == ApiProviderType.LOCAL_ON_DEVICE)) {
                    nextRewriteProviderId = providerId
                    nextRewriteModelId = when {
                        p.type == ApiProviderType.LOCAL_ON_DEVICE -> ApiProviderProfile.LOCAL_REWRITE_MODEL_ID
                        cfg.activeRewriteProviderId == providerId && cfg.activeRewriteModelId.isNotBlank() ->
                            cfg.activeRewriteModelId
                        p.type == ApiProviderType.GEMINI -> ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
                        else -> p.rewriteModels.first().id
                    }
                }
            }
            cfg.copy(
                activeVoiceProviderId = providerId,
                activeVoiceModelId = modelId.trim(),
                activeRewriteProviderId = nextRewriteProviderId,
                activeRewriteModelId = nextRewriteModelId,
            )
        }
    }

    fun selectActiveRewriteModel(providerId: String, modelId: String) {
        update { cfg ->
            cfg.copy(
                activeRewriteProviderId = providerId,
                activeRewriteModelId = modelId.trim(),
            )
        }
    }

    fun setUseDifferentRewriteProvider(enabled: Boolean) {
        update { cfg ->
            if (!enabled) {
                val voice = cfg.activeVoiceProvider()
                val canShare = voice != null &&
                    (voice.rewriteModels.isNotEmpty() || voice.type == ApiProviderType.LOCAL_ON_DEVICE)
                if (canShare && voice != null) {
                    val nextModel = when {
                        voice.type == ApiProviderType.LOCAL_ON_DEVICE -> ApiProviderProfile.LOCAL_REWRITE_MODEL_ID
                        cfg.activeRewriteProviderId == voice.id && cfg.activeRewriteModelId.isNotBlank() ->
                            cfg.activeRewriteModelId
                        voice.type == ApiProviderType.GEMINI -> ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
                        else -> voice.rewriteModels.first().id
                    }
                    cfg.copy(
                        useDifferentRewriteProvider = false,
                        activeRewriteProviderId = voice.id,
                        activeRewriteModelId = nextModel,
                    )
                } else {
                    cfg.copy(useDifferentRewriteProvider = false)
                }
            } else {
                cfg.copy(useDifferentRewriteProvider = true)
            }
        }
    }

    fun upsertProvider(profile: ApiProviderProfile, selectAsActive: Boolean = false) {
        update { cfg ->
            val idx = cfg.providers.indexOfFirst { it.id == profile.id }
            val nextProviders = if (idx >= 0) {
                cfg.providers.toMutableList().apply { set(idx, profile) }
            } else {
                cfg.providers + profile
            }

            var nextVoiceProviderId = cfg.activeVoiceProviderId
            var nextVoiceModelId = cfg.activeVoiceModelId
            var nextRewriteProviderId = cfg.activeRewriteProviderId
            var nextRewriteModelId = cfg.activeRewriteModelId

            if (selectAsActive || cfg.activeVoiceProviderId == profile.id) {
                if (selectAsActive) nextVoiceProviderId = profile.id
                if (profile.voiceModels.isNotEmpty() &&
                    profile.voiceModels.none { it.id == nextVoiceModelId } &&
                    profile.allModels.none { it.id == nextVoiceModelId }
                ) {
                    nextVoiceModelId = profile.voiceModels.first().id
                }
            }

            if (selectAsActive || cfg.activeRewriteProviderId == profile.id) {
                if (selectAsActive && profile.rewriteModels.isNotEmpty()) {
                    nextRewriteProviderId = profile.id
                }
                if (profile.rewriteModels.isNotEmpty() &&
                    profile.rewriteModels.none { it.id == nextRewriteModelId } &&
                    profile.allModels.none { it.id == nextRewriteModelId }
                ) {
                    nextRewriteModelId = profile.rewriteModels.first().id
                }
            }

            cfg.copy(
                providers = nextProviders,
                activeVoiceProviderId = nextVoiceProviderId,
                activeVoiceModelId = nextVoiceModelId,
                activeRewriteProviderId = nextRewriteProviderId,
                activeRewriteModelId = nextRewriteModelId,
            )
        }
        refreshKeyStatesAsync()
    }

    fun removeProvider(providerId: String) {
        if (ApiProviderProfile.isBuiltInId(providerId)) return
        update { cfg ->
            val remaining = cfg.providers.filterNot { it.id == providerId }
                .ifEmpty { listOf(ApiProviderProfile.defaultGeminiProfile()) }
            val fallback = remaining.first()
            cfg.copy(
                providers = remaining,
                activeVoiceProviderId = if (cfg.activeVoiceProviderId == providerId) fallback.id else cfg.activeVoiceProviderId,
                activeVoiceModelId = if (cfg.activeVoiceProviderId == providerId) {
                    fallback.voiceModels.firstOrNull()?.id.orEmpty()
                } else {
                    cfg.activeVoiceModelId
                },
                activeRewriteProviderId = if (cfg.activeRewriteProviderId == providerId) fallback.id else cfg.activeRewriteProviderId,
                activeRewriteModelId = if (cfg.activeRewriteProviderId == providerId) {
                    fallback.rewriteModels.firstOrNull()?.id.orEmpty()
                } else {
                    cfg.activeRewriteModelId
                },
            )
        }
        removeProviderKey(providerId)
        refreshKeyStatesAsync()
    }

    fun saveProviderKey(
        providerId: String,
        rawKey: String,
        onDone: (Boolean) -> Unit = {},
    ) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            onDone(false)
            return
        }
        secretExecutor.execute {
            val ok = secretStore.saveProviderKey(providerId, trimmed)
            if (ok) {
                _secretSaveError.value = null
                _decryptFailedProviders.value = _decryptFailedProviders.value - providerId
                _providerHasKey.value = _providerHasKey.value + (providerId to true)
            } else {
                _secretSaveError.value = "Could not save API key to Android Keystore. Please try again."
            }
            onDone(ok)
        }
    }

    fun removeProviderKey(
        providerId: String,
        onDone: (Boolean) -> Unit = {},
    ) {
        secretExecutor.execute {
            val ok = secretStore.removeProviderKey(providerId)
            if (ok) {
                _decryptFailedProviders.value = _decryptFailedProviders.value - providerId
                val stillPresent = _settings.value.providers.any { it.id == providerId }
                _providerHasKey.value = if (stillPresent) {
                    _providerHasKey.value + (providerId to false)
                } else {
                    _providerHasKey.value - providerId
                }
            }
            onDone(ok)
        }
    }

    fun clearSecretSaveError() {
        _secretSaveError.value = null
    }

    fun getProviderKey(providerId: String): String {
        return secretStore.getProviderKey(providerId)
    }

    fun hasProviderKey(providerId: String): Boolean {
        return _providerHasKey.value[providerId] == true
    }

    private fun refreshKeyStatesAsync() {
        secretExecutor.execute {
            refreshKeyStatesOnExecutor(_settings.value.providers)
        }
    }

    private fun refreshKeyStatesOnExecutor(providers: List<ApiProviderProfile>) {
        val hasMap = mutableMapOf<String, Boolean>()
        val failedSet = mutableSetOf<String>()
        for (p in providers) {
            if (p.type == ApiProviderType.LOCAL_ON_DEVICE) {
                hasMap[p.id] = false
                continue
            }
            when (secretStore.readProviderKey(p.id)) {
                is SecretReadResult.Found -> hasMap[p.id] = true
                SecretReadResult.Missing -> hasMap[p.id] = false
                SecretReadResult.DecryptFailed -> {
                    hasMap[p.id] = false
                    failedSet.add(p.id)
                }
            }
        }
        _providerHasKey.value = hasMap
        _decryptFailedProviders.value = failedSet
    }

    private fun load(): AppSettings {
        val rawProviders = prefs.getString(K_PROVIDERS_JSON, null)
        var providers = if (!rawProviders.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(rawProviders)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(ApiProviderProfile.fromJson(it)) }
                    }
                }
            }.getOrNull().orEmpty()
        } else {
            emptyList()
        }.ifEmpty { ApiProviderProfile.defaultBuiltInProviders() }

        // Always keep built-in providers present and refresh Local catalog without wiping fetched models.
        val builtIns = ApiProviderProfile.defaultBuiltInProviders()
        val existingIds = providers.map { it.id }.toSet()
        val missing = builtIns.filter { it.id !in existingIds }
        val localFresh = ApiProviderProfile.defaultLocalProfile()
        if (missing.isNotEmpty() || providers.any { it.id == ApiProviderProfile.LOCAL_PROVIDER_ID }) {
            providers = providers.map { p ->
                if (p.id == ApiProviderProfile.LOCAL_PROVIDER_ID) localFresh else p
            } + missing
        }

        val voiceProviderId = prefs.getString(K_ACTIVE_VOICE_PROVIDER, ApiProviderProfile.DEFAULT_GEMINI_ID)
            ?: ApiProviderProfile.DEFAULT_GEMINI_ID
        val voiceModelId = prefs.getString(K_ACTIVE_VOICE_MODEL, ApiProviderProfile.DEFAULT_VOICE_MODEL_ID)
            ?.ifBlank { ApiProviderProfile.DEFAULT_VOICE_MODEL_ID }
            ?: ApiProviderProfile.DEFAULT_VOICE_MODEL_ID
        val rewriteProviderId = prefs.getString(K_ACTIVE_REWRITE_PROVIDER, voiceProviderId)
            ?: voiceProviderId
        val rewriteModelId = prefs.getString(K_ACTIVE_REWRITE_MODEL, ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID)
            ?.ifBlank { ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID }
            ?: ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
        val defaultUseDiff = rewriteProviderId != voiceProviderId

        val themeMode = parseThemeMode(prefs.getString(K_THEME_MODE, null))

        return AppSettings(
            providers = providers,
            activeVoiceProviderId = voiceProviderId,
            activeVoiceModelId = voiceModelId,
            activeRewriteProviderId = rewriteProviderId,
            activeRewriteModelId = rewriteModelId,
            useDifferentRewriteProvider = prefs.getBoolean(K_USE_DIFF_REWRITE_PROVIDER, defaultUseDiff),
            clearSentenceRewrite = prefs.getBoolean(K_CLEAR_REWRITE, true),
            defaultRingtoneUri = prefs.getString(K_RINGTONE_URI, null),
            defaultRingtoneTitle = prefs.getString(K_RINGTONE_TITLE, "Default Alarm") ?: "Default Alarm",
            ringOnSilent = prefs.getBoolean(K_RING_ON_SILENT, true),
            snoozeMinutes = prefs.getInt(K_SNOOZE_MINUTES, 10).coerceIn(1, 60),
            speakConfirmations = prefs.getBoolean(K_SPEAK_CONFIRMATIONS, false),
            themeMode = themeMode,
        )
    }

    private fun save(s: AppSettings) {
        val arr = JSONArray(s.providers.map { it.toJson() })
        prefs.edit()
            .putString(K_PROVIDERS_JSON, arr.toString())
            .putString(K_ACTIVE_VOICE_PROVIDER, s.activeVoiceProviderId)
            .putString(K_ACTIVE_VOICE_MODEL, s.activeVoiceModelId)
            .putString(K_ACTIVE_REWRITE_PROVIDER, s.activeRewriteProviderId)
            .putString(K_ACTIVE_REWRITE_MODEL, s.activeRewriteModelId)
            .putBoolean(K_USE_DIFF_REWRITE_PROVIDER, s.useDifferentRewriteProvider)
            .putBoolean(K_CLEAR_REWRITE, s.clearSentenceRewrite)
            .putString(K_RINGTONE_URI, s.defaultRingtoneUri)
            .putString(K_RINGTONE_TITLE, s.defaultRingtoneTitle)
            .putBoolean(K_RING_ON_SILENT, s.ringOnSilent)
            .putInt(K_SNOOZE_MINUTES, s.snoozeMinutes.coerceIn(1, 60))
            .putBoolean(K_SPEAK_CONFIRMATIONS, s.speakConfirmations)
            .putString(K_THEME_MODE, s.themeMode.name)
            .apply()
    }

    private fun parseThemeMode(raw: String?): ThemeMode = when (raw) {
        null -> ThemeMode.SYSTEM_ADAPTIVE
        "OLED_DARK" -> ThemeMode.DUNELIGHT
        "LIGHT" -> ThemeMode.NEXAR
        else -> enumValues<ThemeMode>().firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM_ADAPTIVE
    }

    companion object {
        private const val PREFS_NAME = "remind_settings"
        private const val K_PROVIDERS_JSON = "providers_json"
        private const val K_ACTIVE_VOICE_PROVIDER = "active_voice_provider"
        private const val K_ACTIVE_VOICE_MODEL = "active_voice_model"
        private const val K_ACTIVE_REWRITE_PROVIDER = "active_rewrite_provider"
        private const val K_ACTIVE_REWRITE_MODEL = "active_rewrite_model"
        private const val K_USE_DIFF_REWRITE_PROVIDER = "use_different_rewrite_provider"
        private const val K_CLEAR_REWRITE = "clear_rewrite"
        private const val K_RINGTONE_URI = "ringtone_uri"
        private const val K_RINGTONE_TITLE = "ringtone_title"
        private const val K_RING_ON_SILENT = "ring_on_silent"
        private const val K_SNOOZE_MINUTES = "snooze_minutes"
        private const val K_SPEAK_CONFIRMATIONS = "speak_confirmations"
        private const val K_THEME_MODE = "theme_mode"
    }
}

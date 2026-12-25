package com.portfolio.remind.data

import android.content.Context
import com.portfolio.remind.model.ApiProviderFormat
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secretStore = ApiSecretStore(context)
    private val secretExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "RemindSecretStore").apply { isDaemon = true }
    }

    private val _transcriberDecryptFailed = MutableStateFlow(false)
    val transcriberDecryptFailed: StateFlow<Boolean> = _transcriberDecryptFailed.asStateFlow()

    private val _rewriteDecryptFailed = MutableStateFlow(false)
    val rewriteDecryptFailed: StateFlow<Boolean> = _rewriteDecryptFailed.asStateFlow()

    private val _secretSaveError = MutableStateFlow<String?>(null)
    val secretSaveError: StateFlow<String?> = _secretSaveError.asStateFlow()

    @Volatile
    private var lastSavedTranscriberKey: String = ""

    @Volatile
    private var lastSavedRewriteKey: String = ""

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings
        get() = _settings.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val prev = _settings.value
        val next = transform(prev)
        save(next)
        _settings.value = next
    }

    fun clearTranscriberKey() {
        lastSavedTranscriberKey = ""
        _transcriberDecryptFailed.value = false
        _settings.value = _settings.value.copy(transcriberApiKey = "")
        secretExecutor.execute { secretStore.clearSecret(ApiSecretStore.KEY_TRANSCRIBER) }
    }

    fun clearRewriteKey() {
        lastSavedRewriteKey = ""
        _rewriteDecryptFailed.value = false
        _settings.value = _settings.value.copy(rewriteApiKey = "")
        secretExecutor.execute { secretStore.clearSecret(ApiSecretStore.KEY_REWRITE) }
    }

    private fun load(): AppSettings {
        val transcriberFormat = parseEnum(
            prefs.getString(K_TRANSCRIBER_FORMAT, null),
            ApiProviderFormat.OPENAI_COMPATIBLE,
        )
        val rewriteFormat = parseEnum(
            prefs.getString(K_REWRITE_FORMAT, null),
            ApiProviderFormat.OPENAI_COMPATIBLE,
        )
        val themeMode = parseEnum(
            prefs.getString(K_THEME_MODE, null),
            ThemeMode.SYSTEM_ADAPTIVE,
        )

        val tSecret = when (val res = secretStore.readSecret(ApiSecretStore.KEY_TRANSCRIBER)) {
            is SecretReadResult.Found -> {
                _transcriberDecryptFailed.value = false
                res.value
            }
            SecretReadResult.DecryptFailed -> {
                _transcriberDecryptFailed.value = true
                ""
            }
            SecretReadResult.Missing -> {
                _transcriberDecryptFailed.value = false
                ""
            }
        }
        val rSecret = when (val res = secretStore.readSecret(ApiSecretStore.KEY_REWRITE)) {
            is SecretReadResult.Found -> {
                _rewriteDecryptFailed.value = false
                res.value
            }
            SecretReadResult.DecryptFailed -> {
                _rewriteDecryptFailed.value = true
                ""
            }
            SecretReadResult.Missing -> {
                _rewriteDecryptFailed.value = false
                ""
            }
        }

        lastSavedTranscriberKey = tSecret
        lastSavedRewriteKey = rSecret

        return AppSettings(
            transcriberFormat = transcriberFormat,
            transcriberBaseUrl = prefs.getString(
                K_TRANSCRIBER_URL,
                "https://api.groq.com/openai/v1",
            ) ?: "https://api.groq.com/openai/v1",
            transcriberModel = prefs.getString(
                K_TRANSCRIBER_MODEL,
                "whisper-large-v3-turbo",
            ) ?: "whisper-large-v3-turbo",
            transcriberApiKey = tSecret,
            rewriteFormat = rewriteFormat,
            rewriteBaseUrl = prefs.getString(
                K_REWRITE_URL,
                "https://api.groq.com/openai/v1",
            ) ?: "https://api.groq.com/openai/v1",
            rewriteModel = prefs.getString(
                K_REWRITE_MODEL,
                "llama-3.1-8b-instant",
            ) ?: "llama-3.1-8b-instant",
            rewriteApiKey = rSecret,
            clearSentenceRewrite = prefs.getBoolean(K_CLEAR_REWRITE, true),
            preferLiveStreaming = prefs.getBoolean(K_PREFER_STREAMING, true),
            defaultRingtoneUri = prefs.getString(K_RINGTONE_URI, null),
            defaultRingtoneTitle = prefs.getString(K_RINGTONE_TITLE, "Default Alarm") ?: "Default Alarm",
            ringOnSilent = prefs.getBoolean(K_RING_ON_SILENT, true),
            snoozeMinutes = prefs.getInt(K_SNOOZE_MINUTES, 10).coerceIn(1, 60),
            speakConfirmations = prefs.getBoolean(K_SPEAK_CONFIRMATIONS, false),
            themeMode = themeMode,
        )
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putString(K_TRANSCRIBER_FORMAT, s.transcriberFormat.name)
            .putString(K_TRANSCRIBER_URL, s.transcriberBaseUrl.trim())
            .putString(K_TRANSCRIBER_MODEL, s.transcriberModel.trim())
            .putString(K_REWRITE_FORMAT, s.rewriteFormat.name)
            .putString(K_REWRITE_URL, s.rewriteBaseUrl.trim())
            .putString(K_REWRITE_MODEL, s.rewriteModel.trim())
            .putBoolean(K_CLEAR_REWRITE, s.clearSentenceRewrite)
            .putBoolean(K_PREFER_STREAMING, s.preferLiveStreaming)
            .putString(K_RINGTONE_URI, s.defaultRingtoneUri)
            .putString(K_RINGTONE_TITLE, s.defaultRingtoneTitle)
            .putBoolean(K_RING_ON_SILENT, s.ringOnSilent)
            .putInt(K_SNOOZE_MINUTES, s.snoozeMinutes.coerceIn(1, 60))
            .putBoolean(K_SPEAK_CONFIRMATIONS, s.speakConfirmations)
            .putString(K_THEME_MODE, s.themeMode.name)
            .apply()

        val nextT = s.transcriberApiKey.trim()
        if (nextT != lastSavedTranscriberKey && !(nextT.isEmpty() && _transcriberDecryptFailed.value)) {
            val prevT = lastSavedTranscriberKey
            lastSavedTranscriberKey = nextT
            if (nextT.isNotEmpty()) _transcriberDecryptFailed.value = false
            secretExecutor.execute {
                val ok = secretStore.putSecret(ApiSecretStore.KEY_TRANSCRIBER, nextT)
                if (ok) {
                    _secretSaveError.value = null
                } else {
                    lastSavedTranscriberKey = prevT
                    _secretSaveError.value = "Could not save API key to Android Keystore. Please try again."
                }
            }
        }

        val nextR = s.rewriteApiKey.trim()
        if (nextR != lastSavedRewriteKey && !(nextR.isEmpty() && _rewriteDecryptFailed.value)) {
            val prevR = lastSavedRewriteKey
            lastSavedRewriteKey = nextR
            if (nextR.isNotEmpty()) _rewriteDecryptFailed.value = false
            secretExecutor.execute {
                val ok = secretStore.putSecret(ApiSecretStore.KEY_REWRITE, nextR)
                if (ok) {
                    _secretSaveError.value = null
                } else {
                    lastSavedRewriteKey = prevR
                    _secretSaveError.value = "Could not save API key to Android Keystore. Please try again."
                }
            }
        }
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw == null) return fallback
        return enumValues<T>().firstOrNull { it.name == raw } ?: fallback
    }

    companion object {
        private const val PREFS_NAME = "remind_settings"
        private const val K_TRANSCRIBER_FORMAT = "transcriber_format"
        private const val K_TRANSCRIBER_URL = "transcriber_url"
        private const val K_TRANSCRIBER_MODEL = "transcriber_model"
        private const val K_REWRITE_FORMAT = "rewrite_format"
        private const val K_REWRITE_URL = "rewrite_url"
        private const val K_REWRITE_MODEL = "rewrite_model"
        private const val K_CLEAR_REWRITE = "clear_rewrite"
        private const val K_PREFER_STREAMING = "prefer_streaming"
        private const val K_RINGTONE_URI = "ringtone_uri"
        private const val K_RINGTONE_TITLE = "ringtone_title"
        private const val K_RING_ON_SILENT = "ring_on_silent"
        private const val K_SNOOZE_MINUTES = "snooze_minutes"
        private const val K_SPEAK_CONFIRMATIONS = "speak_confirmations"
        private const val K_THEME_MODE = "theme_mode"
    }
}

package com.portfolio.remind.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.alarm.AlarmRingingService
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.domain.ModelDiscoveryService
import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import com.portfolio.remind.model.VoiceTransport
import com.portfolio.remind.voice.GeminiLiveTranscribeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ReminderFilter(val label: String) {
    ALL("All"),
    MISSING_TIME("Missing Time"),
    UPCOMING("Upcoming"),
}

data class RemindUiNavState(
    val showSettings: Boolean = false,
    val showQuickSheet: Boolean = false,
    val editingReminderId: Long? = null,
    val pendingRingtoneUri: String? = null,
    val pendingRingtoneTitle: String? = null,
    val ringtoneTargetIsDefault: Boolean = false,
)

class RemindViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RemindApplication
    private val reminderRepo = app.reminderRepository
    private val settingsRepo = app.settingsRepository
    private val scheduler = app.alarmScheduler
    private val discoveryService = ModelDiscoveryService(app.httpClient)

    val reminders: StateFlow<List<ReminderItem>> = reminderRepo.reminders
    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val providerHasKey: StateFlow<Map<String, Boolean>> = settingsRepo.providerHasKey
    val decryptFailedProviders: StateFlow<Set<String>> = settingsRepo.decryptFailedProviders
    val secretSaveError: StateFlow<String?> = settingsRepo.secretSaveError

    private val _filter = MutableStateFlow(ReminderFilter.ALL)
    val filter: StateFlow<ReminderFilter> = _filter.asStateFlow()

    private val _navState = MutableStateFlow(RemindUiNavState())
    val navState: StateFlow<RemindUiNavState> = _navState.asStateFlow()

    private val _busyProviderId = MutableStateFlow<String?>(null)
    val busyProviderId: StateFlow<String?> = _busyProviderId.asStateFlow()

    private val _providerStatusBanner = MutableStateFlow<Pair<String, Boolean>?>(null)
    val providerStatusBanner: StateFlow<Pair<String, Boolean>?> = _providerStatusBanner.asStateFlow()

    fun setFilter(filter: ReminderFilter) {
        _filter.value = filter
    }

    fun openSettings() {
        _navState.value = _navState.value.copy(showSettings = true)
    }

    fun closeSettings() {
        _navState.value = _navState.value.copy(showSettings = false)
    }

    fun openNewManualSheet() {
        _navState.value = _navState.value.copy(
            showQuickSheet = true,
            editingReminderId = null,
            pendingRingtoneUri = null,
            pendingRingtoneTitle = null,
        )
    }

    fun openEditSheet(item: ReminderItem) {
        _navState.value = _navState.value.copy(
            showSettings = false,
            showQuickSheet = true,
            editingReminderId = item.id,
            pendingRingtoneUri = item.ringtoneUri,
            pendingRingtoneTitle = item.ringtoneTitle,
        )
    }

    fun closeQuickSheet() {
        _navState.value = _navState.value.copy(showQuickSheet = false)
    }

    fun setRingtoneTargetDefault(isDefault: Boolean) {
        _navState.value = _navState.value.copy(ringtoneTargetIsDefault = isDefault)
    }

    fun applyPickedRingtone(uriString: String?, title: String) {
        val state = _navState.value
        if (state.ringtoneTargetIsDefault) {
            updateSettings { it.copy(defaultRingtoneUri = uriString, defaultRingtoneTitle = title) }
        } else {
            _navState.value = state.copy(
                pendingRingtoneUri = uriString,
                pendingRingtoneTitle = title,
            )
        }
    }

    fun getReminderById(id: Long): ReminderItem? = reminderRepo.getById(id)

    fun saveReminder(
        existingId: Long?,
        cleanText: String,
        triggerAtMillis: Long?,
        ringtoneUri: String?,
        ringtoneTitle: String?,
    ) {
        val text = cleanText.trim()
        if (text.isEmpty()) return
        val safeTrigger = if (LocalTimeParser.isValidFutureTrigger(triggerAtMillis)) triggerAtMillis else null
        val status = if (safeTrigger != null) ReminderStatus.SCHEDULED else ReminderStatus.MISSING_TIME

        viewModelScope.launch(Dispatchers.IO) {
            if (existingId != null && existingId > 0) {
                val existing = reminderRepo.getById(existingId) ?: return@launch
                val updated = reminderRepo.update(
                    existing.copy(
                        cleanText = text,
                        status = status,
                        triggerAtMillis = safeTrigger,
                        ringtoneUri = ringtoneUri,
                        ringtoneTitle = ringtoneTitle,
                    ),
                )
                if (safeTrigger != null) {
                    scheduler.schedule(updated)
                } else {
                    scheduler.cancel(updated.id)
                }
            } else {
                val inserted = reminderRepo.insert(
                    ReminderItem(
                        rawTranscript = text,
                        cleanText = text,
                        status = status,
                        triggerAtMillis = safeTrigger,
                        ringtoneUri = ringtoneUri,
                        ringtoneTitle = ringtoneTitle,
                        captureSource = CaptureSource.MANUAL,
                    ),
                )
                if (safeTrigger != null) {
                    scheduler.schedule(inserted)
                }
            }
        }
    }

    fun toggleCompleted(item: ReminderItem) {
        viewModelScope.launch(Dispatchers.IO) {
            if (item.status == ReminderStatus.COMPLETED) {
                val hasFuture = LocalTimeParser.isValidFutureTrigger(item.triggerAtMillis)
                val restoredStatus = if (hasFuture) ReminderStatus.SCHEDULED else ReminderStatus.MISSING_TIME
                val updated = reminderRepo.update(
                    item.copy(
                        status = restoredStatus,
                        triggerAtMillis = if (hasFuture) item.triggerAtMillis else null,
                    ),
                )
                if (hasFuture) {
                    scheduler.schedule(updated)
                }
            } else {
                dismissIfActive(item.id)
                scheduler.cancel(item.id)
                reminderRepo.markCompleted(item.id)
            }
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            dismissIfActive(id)
            scheduler.cancel(id)
            reminderRepo.delete(id)
        }
    }

    private fun dismissIfActive(id: Long) {
        if (AlarmRingingService.activeAlarmId.value == id) {
            runCatching {
                app.startService(
                    AlarmRingingService.createActionIntent(app, AlarmRingingService.ACTION_DISMISS, id),
                )
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsRepo.update(transform)
    }

    fun selectVoiceModel(providerId: String, modelId: String) {
        settingsRepo.selectActiveVoiceModel(providerId, modelId)
    }

    fun selectRewriteModel(providerId: String, modelId: String) {
        settingsRepo.selectActiveRewriteModel(providerId, modelId)
    }

    fun setUseDifferentRewriteProvider(enabled: Boolean) {
        settingsRepo.setUseDifferentRewriteProvider(enabled)
    }

    fun upsertProvider(profile: ApiProviderProfile, selectAsActive: Boolean = false) {
        settingsRepo.upsertProvider(profile, selectAsActive)
    }

    fun removeProvider(providerId: String) {
        if (_busyProviderId.value != null) return
        settingsRepo.removeProvider(providerId)
    }

    fun clearProviderKey(providerId: String) {
        settingsRepo.removeProviderKey(providerId)
        _providerStatusBanner.value = "API key cleared." to false
    }

    fun saveKeyAndFetchModels(
        profile: ApiProviderProfile,
        rawKey: String,
        forVoice: Boolean,
    ) {
        if (_busyProviderId.value != null) return
        val entered = rawKey.trim()
        _busyProviderId.value = profile.id
        _providerStatusBanner.value = null

        viewModelScope.launch {
            if (entered.isNotEmpty()) {
                val saveResult = withContext(Dispatchers.IO) {
                    val saved = kotlinx.coroutines.CompletableDeferred<Boolean>()
                    settingsRepo.saveProviderKey(profile.id, entered) { ok -> saved.complete(ok) }
                    saved.await()
                }
                if (!saveResult) {
                    _busyProviderId.value = null
                    _providerStatusBanner.value = "${profile.name}: Failed to store key securely." to true
                    return@launch
                }
            }

            val keyToUse = entered.ifEmpty {
                withContext(Dispatchers.IO) { settingsRepo.getProviderKey(profile.id) }
            }
            if (keyToUse.isBlank()) {
                _busyProviderId.value = null
                _providerStatusBanner.value = "Enter an API key for ${profile.name} first." to true
                return@launch
            }

            val result = discoveryService.discoverModels(profile, keyToUse)
            _busyProviderId.value = null
            result.onSuccess { discovered ->
                val latestProfile = settingsRepo.current.providers.firstOrNull { it.id == profile.id }
                    ?: return@onSuccess
                val mergedVoice = discovered.voiceModels.ifEmpty { latestProfile.voiceModels }
                val mergedRewrite = discovered.rewriteModels.ifEmpty { latestProfile.rewriteModels }
                val updated = latestProfile.copy(
                    voiceModels = mergedVoice,
                    rewriteModels = mergedRewrite,
                    allModels = discovered.allModels.ifEmpty { latestProfile.allModels },
                    lastFetchedEpochMs = System.currentTimeMillis(),
                )
                settingsRepo.upsertProvider(updated, selectAsActive = false)
                val cfg = settingsRepo.current
                if (forVoice && mergedVoice.isNotEmpty() &&
                    (cfg.activeVoiceProviderId != profile.id || mergedVoice.none { it.id == cfg.activeVoiceModelId })
                ) {
                    val defaultId = if (profile.id == ApiProviderProfile.DEFAULT_GEMINI_ID &&
                        mergedVoice.any { it.id == ApiProviderProfile.DEFAULT_VOICE_MODEL_ID }
                    ) {
                        ApiProviderProfile.DEFAULT_VOICE_MODEL_ID
                    } else {
                        mergedVoice.first().id
                    }
                    settingsRepo.selectActiveVoiceModel(profile.id, defaultId)
                }
                if (!forVoice && mergedRewrite.isNotEmpty() &&
                    (cfg.activeRewriteProviderId != profile.id || mergedRewrite.none { it.id == cfg.activeRewriteModelId })
                ) {
                    val defaultId = if (profile.id == ApiProviderProfile.DEFAULT_GEMINI_ID &&
                        mergedRewrite.any { it.id == ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID }
                    ) {
                        ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
                    } else {
                        mergedRewrite.first().id
                    }
                    settingsRepo.selectActiveRewriteModel(profile.id, defaultId)
                }
                _providerStatusBanner.value =
                    "${profile.name}: Key saved. ${mergedVoice.size} voice & ${mergedRewrite.size} rewrite models ready." to false
            }.onFailure { err ->
                _providerStatusBanner.value = "${profile.name}: ${err.message ?: "Fetch failed"}" to true
            }
        }
    }

    fun testGeminiLiveHandshake(profile: ApiProviderProfile) {
        if (_busyProviderId.value != null) return
        _busyProviderId.value = profile.id
        _providerStatusBanner.value = null
        val cfg = settingsRepo.current
        viewModelScope.launch {
            val key = withContext(Dispatchers.IO) { settingsRepo.getProviderKey(profile.id) }
            if (key.isBlank()) {
                _busyProviderId.value = null
                _providerStatusBanner.value = "Save your ${profile.name} API key first." to true
                return@launch
            }
            val modelId = if (cfg.activeVoiceProviderId == profile.id &&
                (cfg.activeVoiceModel()?.voiceTransport == VoiceTransport.GEMINI_LIVE_WS ||
                    cfg.activeVoiceModelId.lowercase().contains("live"))
            ) {
                cfg.activeVoiceModelId
            } else {
                ApiProviderProfile.DEFAULT_VOICE_MODEL_ID
            }
            val res = GeminiLiveTranscribeEngine.testLiveHandshake(
                client = app.httpClient,
                baseUrl = profile.normalizedBaseUrl(),
                apiKey = key,
                modelId = modelId,
            )
            _busyProviderId.value = null
            res.onSuccess { _providerStatusBanner.value = it to false }
                .onFailure { _providerStatusBanner.value = (it.message ?: "Live WS handshake failed") to true }
        }
    }

    fun dismissProviderBanner() {
        _providerStatusBanner.value = null
        settingsRepo.clearSecretSaveError()
    }
}

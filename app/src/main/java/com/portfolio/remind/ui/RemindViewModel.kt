package com.portfolio.remind.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.alarm.AlarmRingingService
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.domain.RecurrenceCalculator
import com.portfolio.remind.model.RecurrenceRule
import java.time.ZoneId
import com.portfolio.remind.domain.ModelDiscoveryService
import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import com.portfolio.remind.model.VoiceTransport
import com.portfolio.remind.voice.GeminiLiveTranscribeEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ReminderFilter(
    val label: String,
    val shortLabel: String = label,
) {
    ALL("All", "All"),
    MISSING_TIME("Missing Time", "Missing"),
    UPCOMING("Upcoming", "Upcoming"),
    NOTES("Notes", "Notes"),
}

data class RemindUiNavState(
    val showSettings: Boolean = false,
    val showQuickSheet: Boolean = false,
    val editingReminderId: Long? = null,
    val pendingRingtoneUri: String? = null,
    val pendingRingtoneTitle: String? = null,
    val hasPickedRingtone: Boolean = false,
    val ringtoneTargetIsDefault: Boolean = false,
)

class RemindViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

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

    private val _navState = MutableStateFlow(readNavStateFromHandle())
    val navState: StateFlow<RemindUiNavState> = _navState.asStateFlow()

    private val _busyProviderId = MutableStateFlow<String?>(null)
    val busyProviderId: StateFlow<String?> = _busyProviderId.asStateFlow()

    private val _providerStatusBanner = MutableStateFlow<Pair<String, Boolean>?>(null)
    val providerStatusBanner: StateFlow<Pair<String, Boolean>?> = _providerStatusBanner.asStateFlow()

    private val _uiNotice = MutableStateFlow<String?>(null)
    val uiNotice: StateFlow<String?> = _uiNotice.asStateFlow()

    private fun readNavStateFromHandle(): RemindUiNavState {
        val rawEditId = savedStateHandle.get<Long>(KEY_EDITING_REMINDER_ID) ?: NO_REMINDER_ID
        return RemindUiNavState(
            showSettings = savedStateHandle.get<Boolean>(KEY_SHOW_SETTINGS) ?: false,
            showQuickSheet = savedStateHandle.get<Boolean>(KEY_SHOW_QUICK_SHEET) ?: false,
            editingReminderId = rawEditId.takeIf { it > 0L },
            pendingRingtoneUri = savedStateHandle.get<String>(KEY_PENDING_RINGTONE_URI),
            pendingRingtoneTitle = savedStateHandle.get<String>(KEY_PENDING_RINGTONE_TITLE),
            hasPickedRingtone = savedStateHandle.get<Boolean>(KEY_HAS_PICKED_RINGTONE) ?: false,
            ringtoneTargetIsDefault = savedStateHandle.get<Boolean>(KEY_RINGTONE_TARGET_DEFAULT) ?: false,
        )
    }

    private fun updateNavState(transform: (RemindUiNavState) -> RemindUiNavState) {
        val next = transform(_navState.value)
        savedStateHandle[KEY_SHOW_SETTINGS] = next.showSettings
        savedStateHandle[KEY_SHOW_QUICK_SHEET] = next.showQuickSheet
        savedStateHandle[KEY_EDITING_REMINDER_ID] = next.editingReminderId ?: NO_REMINDER_ID
        savedStateHandle[KEY_PENDING_RINGTONE_URI] = next.pendingRingtoneUri
        savedStateHandle[KEY_PENDING_RINGTONE_TITLE] = next.pendingRingtoneTitle
        savedStateHandle[KEY_HAS_PICKED_RINGTONE] = next.hasPickedRingtone
        savedStateHandle[KEY_RINGTONE_TARGET_DEFAULT] = next.ringtoneTargetIsDefault
        _navState.value = next
    }

    fun consumeUiNotice() {
        _uiNotice.value = null
    }

    fun setFilter(filter: ReminderFilter) {
        _filter.value = filter
    }

    fun openSettings() {
        updateNavState { it.copy(showSettings = true) }
    }

    fun closeSettings() {
        updateNavState { it.copy(showSettings = false) }
    }

    fun openNewManualSheet() {
        updateNavState {
            it.copy(
                showQuickSheet = true,
                editingReminderId = null,
                pendingRingtoneUri = null,
                pendingRingtoneTitle = null,
                hasPickedRingtone = false,
            )
        }
    }

    fun openEditSheet(item: ReminderItem) {
        updateNavState {
            it.copy(
                showSettings = false,
                showQuickSheet = true,
                editingReminderId = item.id,
                pendingRingtoneUri = item.ringtoneUri,
                pendingRingtoneTitle = item.ringtoneTitle,
                hasPickedRingtone = false,
            )
        }
    }

    fun closeQuickSheet() {
        updateNavState {
            it.copy(
                showQuickSheet = false,
                editingReminderId = null,
                pendingRingtoneUri = null,
                pendingRingtoneTitle = null,
                hasPickedRingtone = false,
            )
        }
    }

    fun setRingtoneTargetDefault(isDefault: Boolean) {
        updateNavState { it.copy(ringtoneTargetIsDefault = isDefault) }
    }

    fun applyPickedRingtone(uriString: String?, title: String) {
        val state = _navState.value
        if (state.ringtoneTargetIsDefault) {
            updateSettings { it.copy(defaultRingtoneUri = uriString, defaultRingtoneTitle = title) }
        } else {
            updateNavState {
                it.copy(
                    pendingRingtoneUri = uriString,
                    pendingRingtoneTitle = title,
                    hasPickedRingtone = true,
                )
            }
        }
    }

    fun getReminderById(id: Long): ReminderItem? = reminderRepo.getById(id)

    fun saveReminder(
        existingId: Long?,
        cleanText: String,
        triggerAtMillis: Long?,
        ringtoneUri: String?,
        ringtoneTitle: String?,
        isNote: Boolean = false,
        recurrence: RecurrenceRule = RecurrenceRule.NONE,
    ) {
        val text = cleanText.trim()
        if (text.isEmpty()) return
        val safeTrigger = if (!isNote && LocalTimeParser.isValidFutureTrigger(triggerAtMillis)) triggerAtMillis else null
        val (finalTrigger, finalRecurrence) = when {
            isNote -> null to RecurrenceRule.NONE
            safeTrigger != null && recurrence.isRepeating ->
                RecurrenceCalculator.alignFirstTrigger(
                    rule = recurrence,
                    desiredTriggerMillis = safeTrigger,
                    nowMillis = System.currentTimeMillis(),
                    zoneId = ZoneId.systemDefault(),
                )
            else -> safeTrigger to recurrence.sanitized()
        }
        val status = when {
            isNote -> ReminderStatus.NOTE
            finalTrigger != null -> ReminderStatus.SCHEDULED
            else -> ReminderStatus.MISSING_TIME
        }

        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (existingId != null && existingId > 0) {
                    val updated = reminderRepo.updateById(existingId) { existing ->
                        existing.copy(
                            cleanText = text,
                            status = status,
                            triggerAtMillis = finalTrigger,
                            ringtoneUri = ringtoneUri,
                            ringtoneTitle = ringtoneTitle,
                            recurrence = finalRecurrence,
                        )
                    } ?: return@runCatching
                    if (finalTrigger != null) {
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
                            triggerAtMillis = finalTrigger,
                            ringtoneUri = ringtoneUri,
                            ringtoneTitle = ringtoneTitle,
                            captureSource = CaptureSource.MANUAL,
                            recurrence = finalRecurrence,
                        ),
                    )
                    if (finalTrigger != null) {
                        scheduler.schedule(inserted)
                    }
                }
                Unit
            }.onFailure {
                _uiNotice.value = "Could not save reminder. Please try again."
            }
        }
    }

    fun toggleCompleted(item: ReminderItem) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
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
                    if (item.recurrence.isRepeating) {
                        val updated = reminderRepo.completeOrAdvance(item.id)
                        if (updated != null &&
                            updated.status == ReminderStatus.SCHEDULED &&
                            updated.triggerAtMillis != null
                        ) {
                            scheduler.schedule(updated)
                            _uiNotice.value = "Next: ${TimeFormatters.formatAlarmBadge(updated.triggerAtMillis)}"
                        }
                    } else {
                        reminderRepo.markCompleted(item.id)
                    }
                }
                Unit
            }.onFailure {
                _uiNotice.value = "Could not update reminder. Please try again."
            }
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                dismissIfActive(id)
                scheduler.cancel(id)
                reminderRepo.delete(id)
            }.onFailure {
                _uiNotice.value = "Could not delete reminder. Please try again."
            }
        }
    }

    private fun dismissIfActive(id: Long) {
        if (AlarmRingingService.activeAlarmId.value == id) {
            runCatching {
                app.startService(
                    AlarmRingingService.createActionIntent(app, AlarmRingingService.ACTION_STOP, id),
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
        if (_busyProviderId.value != null) return
        _busyProviderId.value = providerId
        settingsRepo.removeProviderKey(providerId) { ok ->
            _busyProviderId.value = null
            _providerStatusBanner.value = if (ok) {
                "API key cleared." to false
            } else {
                "Failed to clear API key from Keystore." to true
            }
        }
    }

    fun saveKeyAndFetchModels(
        profile: ApiProviderProfile,
        rawKey: String,
        forVoice: Boolean,
        onKeySaved: (Boolean) -> Unit = {},
    ) {
        if (_busyProviderId.value != null) return
        val entered = rawKey.trim()
        _busyProviderId.value = profile.id
        _providerStatusBanner.value = null

        viewModelScope.launch {
            val keyToUse = entered.ifEmpty {
                withContext(Dispatchers.IO) { settingsRepo.getProviderKey(profile.id) }
            }
            if (keyToUse.isBlank()) {
                _busyProviderId.value = null
                _providerStatusBanner.value = "Enter an API key for ${profile.name} first." to true
                onKeySaved(false)
                return@launch
            }

            // Validate before overwriting Keystore when a new key is entered so bad keys never replace working ones.
            val result = discoveryService.discoverModels(profile, keyToUse)
            result.onFailure { err ->
                _busyProviderId.value = null
                val reason = err.message ?: "Fetch failed"
                val suffix = if (entered.isNotEmpty()) " Key was not saved — kept in field to edit." else ""
                _providerStatusBanner.value = "${profile.name}: $reason$suffix" to true
                onKeySaved(false)
                return@launch
            }

            if (entered.isNotEmpty()) {
                val saveResult = withContext(Dispatchers.IO) {
                    val saved = CompletableDeferred<Boolean>()
                    settingsRepo.saveProviderKey(profile.id, entered) { ok -> saved.complete(ok) }
                    saved.await()
                }
                if (!saveResult) {
                    _busyProviderId.value = null
                    _providerStatusBanner.value =
                        "${profile.name}: Models fetched, but failed to store key securely." to true
                    onKeySaved(false)
                    return@launch
                }
            }

            val discovered = result.getOrThrow()
            _busyProviderId.value = null
            val latestProfile = settingsRepo.current.providers.firstOrNull { it.id == profile.id }
                ?: run {
                    onKeySaved(entered.isNotEmpty())
                    return@launch
                }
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
            onKeySaved(true)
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

    companion object {
        private const val NO_REMINDER_ID = -1L
        private const val KEY_SHOW_SETTINGS = "nav_show_settings"
        private const val KEY_SHOW_QUICK_SHEET = "nav_show_quick_sheet"
        private const val KEY_EDITING_REMINDER_ID = "nav_editing_reminder_id"
        private const val KEY_PENDING_RINGTONE_URI = "nav_pending_ringtone_uri"
        private const val KEY_PENDING_RINGTONE_TITLE = "nav_pending_ringtone_title"
        private const val KEY_HAS_PICKED_RINGTONE = "nav_has_picked_ringtone"
        private const val KEY_RINGTONE_TARGET_DEFAULT = "nav_ringtone_target_is_default"
    }
}

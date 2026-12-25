package com.portfolio.remind.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.alarm.AlarmRingingService
import com.portfolio.remind.domain.CloudVoicePipeline
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ConnectionTestResult
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    val reminders: StateFlow<List<ReminderItem>> = reminderRepo.reminders
    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val transcriberDecryptFailed: StateFlow<Boolean> = settingsRepo.transcriberDecryptFailed
    val rewriteDecryptFailed: StateFlow<Boolean> = settingsRepo.rewriteDecryptFailed
    val secretSaveError: StateFlow<String?> = settingsRepo.secretSaveError

    private val _filter = MutableStateFlow(ReminderFilter.ALL)
    val filter: StateFlow<ReminderFilter> = _filter.asStateFlow()

    private val _navState = MutableStateFlow(RemindUiNavState())
    val navState: StateFlow<RemindUiNavState> = _navState.asStateFlow()

    private val _transcriberTest = MutableStateFlow<ConnectionTestResult?>(null)
    val transcriberTest: StateFlow<ConnectionTestResult?> = _transcriberTest.asStateFlow()

    private val _rewriteTest = MutableStateFlow<ConnectionTestResult?>(null)
    val rewriteTest: StateFlow<ConnectionTestResult?> = _rewriteTest.asStateFlow()

    private val _testingTranscriber = MutableStateFlow(false)
    val testingTranscriber: StateFlow<Boolean> = _testingTranscriber.asStateFlow()

    private val _testingRewrite = MutableStateFlow(false)
    val testingRewrite: StateFlow<Boolean> = _testingRewrite.asStateFlow()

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

    fun clearTranscriberKey() {
        settingsRepo.clearTranscriberKey()
    }

    fun clearRewriteKey() {
        settingsRepo.clearRewriteKey()
    }

    fun testTranscriberConnection() {
        if (_testingTranscriber.value) return
        _testingTranscriber.value = true
        _transcriberTest.value = null
        val snapshot = settingsRepo.current
        viewModelScope.launch {
            _transcriberTest.value = CloudVoicePipeline.testTranscriberConnection(snapshot)
            _testingTranscriber.value = false
        }
    }

    fun testRewriteConnection() {
        if (_testingRewrite.value) return
        _testingRewrite.value = true
        _rewriteTest.value = null
        val snapshot = settingsRepo.current
        viewModelScope.launch {
            _rewriteTest.value = CloudVoicePipeline.testRewriteConnection(snapshot)
            _testingRewrite.value = false
        }
    }
}

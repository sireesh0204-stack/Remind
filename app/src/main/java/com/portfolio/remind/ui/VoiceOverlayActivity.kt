package com.portfolio.remind.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.portfolio.remind.MainActivity
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.domain.VoiceCaptureOrchestrator
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ParsedReminderResult
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import com.portfolio.remind.ui.theme.RemindTheme
import com.portfolio.remind.voice.LocalVoiceSpeaker
import com.portfolio.remind.voice.OnDeviceStreamingRecognizer
import com.portfolio.remind.voice.WavAudioRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

class VoiceOverlayActivity : ComponentActivity() {

    private var uiState by mutableStateOf<VoiceOverlayState>(VoiceOverlayState.RequestingPermission)
    private var streamingRecognizer: OnDeviceStreamingRecognizer? = null
    private var wavRecorder: WavAudioRecorder? = null
    private var voiceSpeaker: LocalVoiceSpeaker? = null
    private var activeMode: CaptureSource = CaptureSource.OFFLINE_LOCAL
    private var latestPartial: String = ""
    private var isProcessing = false
    private var forceStreamingOnNextRetry = false
    private val sessionCounter = AtomicInteger(0)

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            beginCapture()
        } else {
            uiState = VoiceOverlayState.Error("Microphone permission is required to record reminders.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val app = application as RemindApplication

        setContent {
            RemindTheme(themeMode = app.settingsRepository.current.themeMode) {
                VoiceOverlayScreen(
                    state = uiState,
                    onStopAndSave = { stopCaptureAndProcess() },
                    onRetry = { ensurePermissionAndStart() },
                    onQuickAssignTime = { reminderId, triggerMillis ->
                        assignQuickTime(reminderId, triggerMillis)
                    },
                    onPickCustomTime = { reminderId ->
                        openMainForEdit(reminderId)
                    },
                    onClose = { finish() },
                )
            }
        }

        ensurePermissionAndStart()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isProcessing) return
        ensurePermissionAndStart()
    }

    private fun ensurePermissionAndStart() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            beginCapture()
        } else {
            uiState = VoiceOverlayState.RequestingPermission
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun beginCapture() {
        stopActiveCapture()
        isProcessing = false
        val sessionId = sessionCounter.incrementAndGet()
        val app = application as RemindApplication
        val settings = app.settingsRepository.current
        val online = VoiceCaptureOrchestrator.isOnline(this)
        val forceStreaming = forceStreamingOnNextRetry
        forceStreamingOnNextRetry = false

        activeMode = if (forceStreaming) {
            if (online) CaptureSource.HYBRID_STREAM_REWRITE else CaptureSource.OFFLINE_LOCAL
        } else {
            VoiceCaptureOrchestrator.decideMode(settings, online)
        }
        val label = VoiceCaptureOrchestrator.modeLabel(activeMode)
        latestPartial = ""

        if (activeMode == CaptureSource.CLOUD_API) {
            val recorder = WavAudioRecorder()
            wavRecorder = recorder
            val ok = recorder.start(
                onRmsNormalized = { rms ->
                    runOnUiThread {
                        if (sessionId != sessionCounter.get()) return@runOnUiThread
                        val cur = uiState
                        if (cur is VoiceOverlayState.Listening) {
                            uiState = cur.copy(rmsLevel = rms)
                        }
                    }
                },
                onMaxDurationReached = {
                    runOnUiThread {
                        if (sessionId == sessionCounter.get() && !isProcessing) {
                            stopCaptureAndProcess()
                        }
                    }
                },
            )
            if (!ok) {
                wavRecorder = null
                startStreamingFallback(sessionId, preferOffline = true)
                return
            }
            uiState = VoiceOverlayState.Listening(
                modeLabel = label,
                partialText = "Recording... tap Stop & Send when done",
                rmsLevel = 0.25f,
                isCloudWavMode = true,
            )
        } else {
            startStreamingFallback(sessionId, preferOffline = !online || activeMode == CaptureSource.OFFLINE_LOCAL)
        }
    }

    private fun startStreamingFallback(sessionId: Int, preferOffline: Boolean) {
        val label = VoiceCaptureOrchestrator.modeLabel(activeMode)
        uiState = VoiceOverlayState.Listening(
            modeLabel = label,
            partialText = "",
            rmsLevel = 0.15f,
            isCloudWavMode = false,
        )
        val recognizer = OnDeviceStreamingRecognizer(this)
        streamingRecognizer = recognizer
        recognizer.startListening(
            preferOffline = preferOffline,
            onPartial = { text ->
                if (sessionId != sessionCounter.get()) return@startListening
                latestPartial = text
                runOnUiThread {
                    if (sessionId != sessionCounter.get()) return@runOnUiThread
                    val cur = uiState
                    if (cur is VoiceOverlayState.Listening) {
                        uiState = cur.copy(partialText = text)
                    }
                }
            },
            onFinal = { text ->
                if (sessionId != sessionCounter.get()) return@startListening
                latestPartial = text
                runOnUiThread {
                    if (sessionId == sessionCounter.get()) {
                        handleFinalTranscript(sessionId, text)
                    }
                }
            },
            onRmsNormalized = { rms ->
                if (sessionId != sessionCounter.get()) return@startListening
                runOnUiThread {
                    if (sessionId != sessionCounter.get()) return@runOnUiThread
                    val cur = uiState
                    if (cur is VoiceOverlayState.Listening) {
                        uiState = cur.copy(rmsLevel = rms)
                    }
                }
            },
            onError = { message ->
                if (sessionId != sessionCounter.get()) return@startListening
                runOnUiThread {
                    if (sessionId != sessionCounter.get()) return@runOnUiThread
                    if (latestPartial.isNotBlank()) {
                        handleFinalTranscript(sessionId, latestPartial)
                    } else {
                        uiState = VoiceOverlayState.Error(message)
                    }
                }
            },
        )
    }

    private fun stopCaptureAndProcess() {
        val sessionId = sessionCounter.get()
        val recorder = wavRecorder
        if (recorder != null) {
            wavRecorder = null
            isProcessing = true
            val app = application as RemindApplication
            val settings = app.settingsRepository.current
            val online = VoiceCaptureOrchestrator.isOnline(this)
            val label = VoiceCaptureOrchestrator.modeLabel(activeMode)
            uiState = VoiceOverlayState.Processing(label, "Transcribing your recording...")

            // Process in appScope so Back/Close or rotation never drops the recorded note.
            app.appScope.launch {
                try {
                    val wavBytes = withContext(Dispatchers.IO) { recorder.stopAndBuildWav() }
                    val res = VoiceCaptureOrchestrator.processRecordedWav(
                        wavBytes = wavBytes,
                        settings = settings,
                        isOnline = online,
                    )
                    res.fold(
                        onSuccess = { parsed ->
                            val saved = saveParsedReminder(app, null, parsed)
                            withContext(Dispatchers.Main) {
                                if (sessionId == sessionCounter.get()) {
                                    isProcessing = false
                                    presentSavedResult(app, sessionId, saved, parsed.fallbackNote)
                                }
                            }
                        },
                        onFailure = { err ->
                            val summary = err::class.simpleName ?: "Error"
                            withContext(Dispatchers.Main) {
                                forceStreamingOnNextRetry = true
                                if (sessionId == sessionCounter.get()) {
                                    isProcessing = false
                                    uiState = VoiceOverlayState.Error(
                                        "Cloud transcription failed ($summary). Tap Try Again to switch to live streaming.",
                                    )
                                }
                            }
                        },
                    )
                } catch (t: Throwable) {
                    val summary = t::class.simpleName ?: "Error"
                    withContext(Dispatchers.Main) {
                        forceStreamingOnNextRetry = true
                        if (sessionId == sessionCounter.get()) {
                            isProcessing = false
                            uiState = VoiceOverlayState.Error(
                                "Could not process audio ($summary). Tap Try Again to switch to live streaming.",
                            )
                        }
                    }
                }
            }
            return
        }

        val recognizer = streamingRecognizer
        if (recognizer != null) {
            recognizer.stopListening()
            if (latestPartial.isNotBlank()) {
                streamingRecognizer?.destroy()
                streamingRecognizer = null
                handleFinalTranscript(sessionId, latestPartial)
            }
        }
    }

    private fun handleFinalTranscript(sessionId: Int, rawText: String) {
        if (isProcessing) return
        isProcessing = true
        streamingRecognizer?.destroy()
        streamingRecognizer = null

        val app = application as RemindApplication
        val settings = app.settingsRepository.current
        val online = VoiceCaptureOrchestrator.isOnline(this)
        val label = VoiceCaptureOrchestrator.modeLabel(activeMode)
        val modeSnapshot = activeMode
        uiState = VoiceOverlayState.Processing(label, rawText)

        // Save MISSING_TIME draft immediately on appScope before cloud calls finish.
        app.appScope.launch {
            var draft: ReminderItem? = null
            try {
                draft = app.reminderRepository.insert(
                    ReminderItem(
                        rawTranscript = rawText,
                        cleanText = rawText.trim(),
                        status = ReminderStatus.MISSING_TIME,
                        triggerAtMillis = null,
                        ringtoneUri = settings.defaultRingtoneUri,
                        ringtoneTitle = settings.defaultRingtoneTitle,
                        captureSource = CaptureSource.OFFLINE_LOCAL,
                    ),
                )
                val result = VoiceCaptureOrchestrator.processTranscript(
                    rawTranscript = rawText,
                    settings = settings,
                    isOnline = online,
                    source = modeSnapshot,
                )
                val saved = saveParsedReminder(app, draft, result)
                withContext(Dispatchers.Main) {
                    if (sessionId == sessionCounter.get()) {
                        isProcessing = false
                        presentSavedResult(app, sessionId, saved, result.fallbackNote)
                    }
                }
            } catch (_: Throwable) {
                val fallbackDraft = draft
                withContext(Dispatchers.Main) {
                    if (sessionId == sessionCounter.get()) {
                        isProcessing = false
                        if (fallbackDraft != null) {
                            uiState = VoiceOverlayState.MissingTime(
                                reminderId = fallbackDraft.id,
                                cleanText = fallbackDraft.cleanText,
                                note = "Saved locally",
                            )
                        } else {
                            uiState = VoiceOverlayState.Error("Could not save reminder. Please try again.")
                        }
                    }
                }
            }
        }
    }

    private fun saveParsedReminder(
        app: RemindApplication,
        draft: ReminderItem?,
        result: ParsedReminderResult,
    ): ReminderItem {
        val settings = app.settingsRepository.current
        val trigger = result.triggerAtMillis
        val hasValidFutureTime = result.hasTime && LocalTimeParser.isValidFutureTrigger(trigger)
        val saved = if (draft != null) {
            app.reminderRepository.update(
                draft.copy(
                    cleanText = result.cleanText,
                    status = if (hasValidFutureTime) ReminderStatus.SCHEDULED else ReminderStatus.MISSING_TIME,
                    triggerAtMillis = if (hasValidFutureTime) trigger else null,
                    captureSource = result.captureSource,
                ),
            )
        } else {
            app.reminderRepository.insert(
                ReminderItem(
                    rawTranscript = result.rawTranscript,
                    cleanText = result.cleanText,
                    status = if (hasValidFutureTime) ReminderStatus.SCHEDULED else ReminderStatus.MISSING_TIME,
                    triggerAtMillis = if (hasValidFutureTime) trigger else null,
                    ringtoneUri = settings.defaultRingtoneUri,
                    ringtoneTitle = settings.defaultRingtoneTitle,
                    captureSource = result.captureSource,
                ),
            )
        }
        if (hasValidFutureTime && trigger != null) {
            app.alarmScheduler.schedule(saved)
        }
        return saved
    }

    private fun presentSavedResult(
        app: RemindApplication,
        sessionId: Int,
        saved: ReminderItem,
        fallbackNote: String?,
    ) {
        if (sessionId != sessionCounter.get() || isFinishing || isDestroyed) return
        val settings = app.settingsRepository.current
        val trigger = saved.triggerAtMillis
        if (saved.status == ReminderStatus.SCHEDULED && trigger != null) {
            uiState = VoiceOverlayState.Confirmed(
                cleanText = saved.cleanText,
                triggerAtMillis = trigger,
                note = fallbackNote,
            )
            if (settings.speakConfirmations) {
                val speaker = getOrCreateSpeaker()
                var closed = false
                val finishSafely = {
                    runOnUiThread {
                        if (!closed && sessionId == sessionCounter.get() && !isFinishing && !isDestroyed) {
                            closed = true
                            finish()
                        }
                    }
                }
                speaker.speak("Alarm set for ${TimeFormatters.formatAlarmBadge(trigger)}") {
                    finishSafely()
                }
                lifecycleScope.launch {
                    delay(4_500L)
                    finishSafely()
                }
            } else {
                lifecycleScope.launch {
                    delay(1_600L)
                    if (sessionId == sessionCounter.get() && !isFinishing && !isDestroyed) finish()
                }
            }
        } else {
            uiState = VoiceOverlayState.MissingTime(
                reminderId = saved.id,
                cleanText = saved.cleanText,
                note = fallbackNote,
            )
            if (settings.speakConfirmations) {
                getOrCreateSpeaker().speak("Saved. You missed the time.")
            }
        }
    }

    private fun assignQuickTime(reminderId: Long, triggerMillis: Long) {
        val sessionId = sessionCounter.get()
        val app = application as RemindApplication
        app.appScope.launch {
            try {
                val updated = app.reminderRepository.setAlarmTime(
                    id = reminderId,
                    triggerAtMillis = triggerMillis,
                    status = ReminderStatus.SCHEDULED,
                ) ?: return@launch
                app.alarmScheduler.schedule(updated)
                withContext(Dispatchers.Main) {
                    if (sessionId == sessionCounter.get() && !isFinishing && !isDestroyed) {
                        uiState = VoiceOverlayState.Confirmed(
                            cleanText = updated.cleanText,
                            triggerAtMillis = triggerMillis,
                        )
                        lifecycleScope.launch {
                            delay(1_400L)
                            if (sessionId == sessionCounter.get() && !isFinishing && !isDestroyed) finish()
                        }
                    }
                }
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    if (sessionId == sessionCounter.get() && !isFinishing && !isDestroyed) {
                        uiState = VoiceOverlayState.Error("Could not set alarm time. Please open Remind to edit.")
                    }
                }
            }
        }
    }

    private fun openMainForEdit(reminderId: Long) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_REMINDER_ID, reminderId)
        }
        startActivity(intent)
        finish()
    }

    private fun getOrCreateSpeaker(): LocalVoiceSpeaker {
        return voiceSpeaker ?: LocalVoiceSpeaker(this).also { voiceSpeaker = it }
    }

    private fun stopActiveCapture() {
        streamingRecognizer?.destroy()
        streamingRecognizer = null
        wavRecorder?.cancel()
        wavRecorder = null
    }

    override fun onDestroy() {
        sessionCounter.incrementAndGet()
        stopActiveCapture()
        voiceSpeaker?.shutdown()
        voiceSpeaker = null
        super.onDestroy()
    }

    companion object {
        fun createLaunchIntent(context: Context): Intent {
            return Intent(context, VoiceOverlayActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }
}

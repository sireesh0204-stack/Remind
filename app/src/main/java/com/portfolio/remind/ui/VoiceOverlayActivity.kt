package com.portfolio.remind.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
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
import com.portfolio.remind.domain.CaptureStrategy
import com.portfolio.remind.domain.CloudVoicePipeline
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.domain.VoiceCaptureOrchestrator
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ParsedReminderResult
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import com.portfolio.remind.ui.theme.RemindTheme
import com.portfolio.remind.voice.GeminiLiveTranscribeEngine
import com.portfolio.remind.voice.LocalVoiceSpeaker
import com.portfolio.remind.voice.OnDeviceStreamingRecognizer
import com.portfolio.remind.voice.VoiceIdleTracker
import com.portfolio.remind.voice.WavAudioRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

class VoiceOverlayActivity : ComponentActivity() {

    private var uiState by mutableStateOf<VoiceOverlayState>(VoiceOverlayState.RequestingPermission)
    private var streamingRecognizer: OnDeviceStreamingRecognizer? = null
    private var wavRecorder: WavAudioRecorder? = null
    private var liveEngine: GeminiLiveTranscribeEngine? = null
    private var voiceSpeaker: LocalVoiceSpeaker? = null
    private var activeStrategy: CaptureStrategy = CaptureStrategy.OFFLINE_LOCAL_STREAM
    private var activeMode: CaptureSource = CaptureSource.OFFLINE_LOCAL
    @Volatile
    private var latestPartial: String = ""
    private var isProcessing = false
    private var isPreparingCapture = false
    private var isFinalizingOffline = false
    private var forceOfflineStreamingOnNextRetry = false
    private val sessionCounter = AtomicInteger(0)
    private val idleTracker = VoiceIdleTracker()
    private var idleAutoSaveJob: Job? = null
    private var offlineStopFallbackJob: Job? = null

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
        isFinalizingOffline = false
        val sessionId = sessionCounter.incrementAndGet()
        val app = application as RemindApplication
        val settings = app.settingsRepository.current
        val online = VoiceCaptureOrchestrator.isOnline(this)
        val voiceProvider = settings.activeVoiceProvider()
        val rewriteProvider = settings.effectiveRewriteProvider()

        val forceOffline = forceOfflineStreamingOnNextRetry
        forceOfflineStreamingOnNextRetry = false

        isPreparingCapture = true
        lifecycleScope.launch {
            val (voiceKey, rewriteKey) = withContext(Dispatchers.IO) {
                val vk = voiceProvider?.let { app.settingsRepository.getProviderKey(it.id) }.orEmpty()
                val rk = rewriteProvider?.let { app.settingsRepository.getProviderKey(it.id) }.orEmpty()
                vk to rk
            }
            if (sessionId != sessionCounter.get() || isFinishing || isDestroyed) {
                isPreparingCapture = false
                return@launch
            }
            isPreparingCapture = false
            startCaptureWithKeys(
                sessionId = sessionId,
                settings = settings,
                online = online,
                voiceProvider = voiceProvider,
                voiceKey = voiceKey,
                rewriteKey = rewriteKey,
                forceOffline = forceOffline,
            )
        }
    }

    private fun startCaptureWithKeys(
        sessionId: Int,
        settings: com.portfolio.remind.model.AppSettings,
        online: Boolean,
        voiceProvider: com.portfolio.remind.model.ApiProviderProfile?,
        voiceKey: String,
        rewriteKey: String,
        forceOffline: Boolean,
    ) {
        val app = application as RemindApplication
        activeStrategy = if (forceOffline) {
            CaptureStrategy.OFFLINE_LOCAL_STREAM
        } else {
            VoiceCaptureOrchestrator.decideStrategy(settings, voiceKey, online)
        }
        activeMode = VoiceCaptureOrchestrator.decideCaptureSource(activeStrategy, settings, rewriteKey, online)
        val label = VoiceCaptureOrchestrator.strategyLabel(activeStrategy, settings.activeVoiceModelId)
        latestPartial = ""

        when (activeStrategy) {
            CaptureStrategy.GEMINI_LIVE_WS -> {
                if (voiceProvider == null || voiceKey.isBlank()) {
                    startStreamingFallback(sessionId, label = "Offline Local", preferOffline = !online)
                    return
                }
                val engine = GeminiLiveTranscribeEngine(
                    client = app.httpClient,
                    baseUrl = voiceProvider.normalizedBaseUrl(),
                    apiKey = voiceKey,
                    modelId = settings.activeVoiceModelId,
                )
                liveEngine = engine
                idleTracker.reset(SystemClock.elapsedRealtime())
                engine.start(
                    onLiveText = { text ->
                        if (sessionId != sessionCounter.get()) return@start
                        latestPartial = text
                        idleTracker.onTranscript(text, SystemClock.elapsedRealtime())
                        runOnUiThread {
                            if (sessionId != sessionCounter.get()) return@runOnUiThread
                            val cur = uiState
                            if (cur is VoiceOverlayState.Listening) {
                                uiState = cur.copy(partialText = text)
                            }
                        }
                    },
                    onError = { message ->
                        if (sessionId != sessionCounter.get()) return@start
                        runOnUiThread {
                            if (sessionId != sessionCounter.get() || isProcessing) return@runOnUiThread
                            stopActiveCapture()
                            if (latestPartial.isNotBlank()) {
                                handleFinalTranscript(sessionId, latestPartial)
                            } else {
                                forceOfflineStreamingOnNextRetry = true
                                uiState = VoiceOverlayState.Error("$message Tap Try Again for offline speech.")
                            }
                        }
                    },
                )

                val recorder = WavAudioRecorder()
                wavRecorder = recorder
                val ok = recorder.start(
                    onRmsNormalized = { rms ->
                        if (sessionId == sessionCounter.get()) {
                            idleTracker.onRms(rms, SystemClock.elapsedRealtime(), useRmsWhenTranscriptPresent = false)
                        }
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
                    onPcmChunk = { chunk, len ->
                        if (sessionId == sessionCounter.get()) {
                            engine.sendPcm16k(chunk, len)
                        }
                    },
                )
                if (!ok) {
                    stopActiveCapture()
                    activeStrategy = CaptureStrategy.OFFLINE_LOCAL_STREAM
                    startStreamingFallback(sessionId, label = "Offline Local", preferOffline = true)
                    return
                }
                uiState = VoiceOverlayState.Listening(
                    modeLabel = label,
                    partialText = "",
                    rmsLevel = 0.2f,
                    isCloudWavMode = false,
                )
                startIdleAutoSaveTimer(sessionId)
            }

            CaptureStrategy.CLOUD_WAV_REST -> {
                val recorder = WavAudioRecorder()
                wavRecorder = recorder
                idleTracker.reset(SystemClock.elapsedRealtime())
                val ok = recorder.start(
                    onRmsNormalized = { rms ->
                        if (sessionId == sessionCounter.get()) {
                            idleTracker.onRms(rms, SystemClock.elapsedRealtime(), useRmsWhenTranscriptPresent = true)
                        }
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
                    activeStrategy = CaptureStrategy.OFFLINE_LOCAL_STREAM
                    startStreamingFallback(sessionId, label = "Offline Local", preferOffline = true)
                    return
                }
                uiState = VoiceOverlayState.Listening(
                    modeLabel = label,
                    partialText = "Listening...",
                    rmsLevel = 0.25f,
                    isCloudWavMode = true,
                )
                startIdleAutoSaveTimer(sessionId)
            }

            CaptureStrategy.OFFLINE_LOCAL_STREAM -> {
                startStreamingFallback(
                    sessionId = sessionId,
                    label = label,
                    preferOffline = !online || activeMode == CaptureSource.OFFLINE_LOCAL,
                )
            }
        }
    }

    private fun startStreamingFallback(sessionId: Int, label: String, preferOffline: Boolean) {
        uiState = VoiceOverlayState.Listening(
            modeLabel = label,
            partialText = "",
            rmsLevel = 0.15f,
            isCloudWavMode = false,
        )
        val recognizer = OnDeviceStreamingRecognizer(this)
        streamingRecognizer = recognizer
        idleTracker.reset(SystemClock.elapsedRealtime())
        recognizer.startListening(
            preferOffline = preferOffline,
            onPartial = { text ->
                if (sessionId != sessionCounter.get()) return@startListening
                latestPartial = text
                idleTracker.onTranscript(text, SystemClock.elapsedRealtime())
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
                idleTracker.onRms(rms, SystemClock.elapsedRealtime(), useRmsWhenTranscriptPresent = false)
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
                        stopActiveCapture()
                        uiState = VoiceOverlayState.Error(message)
                    }
                }
            },
        )
        startIdleAutoSaveTimer(sessionId)
    }

    private fun startIdleAutoSaveTimer(sessionId: Int) {
        idleAutoSaveJob?.cancel()
        idleAutoSaveJob = lifecycleScope.launch {
            while (sessionId == sessionCounter.get() && !isProcessing && !isFinishing && !isDestroyed) {
                val remaining = idleTracker.remainingMs(SystemClock.elapsedRealtime())
                if (remaining <= 0L) {
                    stopCaptureAndProcess(fromIdleTimeout = true)
                    break
                }
                delay(remaining.coerceAtMost(200L))
            }
        }
    }

    private fun stopCaptureAndProcess(fromIdleTimeout: Boolean = false) {
        if (isProcessing) return
        idleAutoSaveJob?.cancel()
        idleAutoSaveJob = null
        val sessionId = sessionCounter.get()
        val app = application as RemindApplication

        // Branch 1: Gemini Live WebSocket finish
        val activeLive = liveEngine
        if (activeLive != null) {
            liveEngine = null
            val recorder = wavRecorder
            wavRecorder = null
            isProcessing = true
            uiState = VoiceOverlayState.Processing(
                modeLabel = VoiceCaptureOrchestrator.strategyLabel(
                    activeStrategy,
                    app.settingsRepository.current.activeVoiceModelId,
                ),
                transcript = latestPartial,
            )
            val finishTimeoutMs = if (fromIdleTimeout && latestPartial.isBlank()) 1_200L else 3_500L
            app.appScope.launch {
                val recorderCleanup = launch(Dispatchers.IO) { recorder?.cancel() }
                try {
                    val finalText = activeLive.finishAndAwaitFinal(timeoutMs = finishTimeoutMs)
                        .ifBlank { latestPartial.trim() }
                    recorderCleanup.join()
                    if (finalText.isBlank()) {
                        withContext(Dispatchers.Main) {
                            if (sessionId == sessionCounter.get()) {
                                forceOfflineStreamingOnNextRetry = true
                                isProcessing = false
                                uiState = VoiceOverlayState.Error("No speech received. Tap Try Again for offline speech.")
                            }
                        }
                        return@launch
                    }
                    processTranscriptInScope(app, sessionId, finalText)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    recorderCleanup.join()
                    val summary = t::class.simpleName ?: "Error"
                    withContext(Dispatchers.Main) {
                        if (sessionId == sessionCounter.get()) {
                            forceOfflineStreamingOnNextRetry = true
                            isProcessing = false
                            uiState = VoiceOverlayState.Error("Live stream failed ($summary). Tap Try Again.")
                        }
                    }
                }
            }
            return
        }

        // Branch 2: Cloud WAV REST upload
        val recorder = wavRecorder
        if (recorder != null) {
            wavRecorder = null
            isProcessing = true
            val settings = app.settingsRepository.current
            val online = VoiceCaptureOrchestrator.isOnline(this)
            uiState = VoiceOverlayState.Processing(
                VoiceCaptureOrchestrator.strategyLabel(activeStrategy, settings.activeVoiceModelId),
                "Transcribing your recording...",
            )

            app.appScope.launch {
                try {
                    val wavBytes = withContext(Dispatchers.IO) { recorder.stopAndBuildWav() }
                    if (!online) {
                        withContext(Dispatchers.Main) {
                            if (sessionId == sessionCounter.get()) {
                                forceOfflineStreamingOnNextRetry = true
                                isProcessing = false
                                uiState = VoiceOverlayState.Error(
                                    "Phone is offline. Tap Try Again for offline speech.",
                                )
                            }
                        }
                        return@launch
                    }
                    val voiceProvider = settings.activeVoiceProvider()
                    val voiceKey = voiceProvider?.let { app.settingsRepository.getProviderKey(it.id) }.orEmpty()
                    if (voiceProvider == null || voiceKey.isBlank()) {
                        withContext(Dispatchers.Main) {
                            if (sessionId == sessionCounter.get()) {
                                forceOfflineStreamingOnNextRetry = true
                                isProcessing = false
                                uiState = VoiceOverlayState.Error(
                                    "API key missing for transcription. Tap Try Again for offline speech.",
                                )
                            }
                        }
                        return@launch
                    }
                    val transcriptRes = CloudVoicePipeline.transcribeAudio(
                        wavBytes = wavBytes,
                        provider = voiceProvider,
                        apiKey = voiceKey,
                        modelId = settings.activeVoiceModelId,
                    )
                    val rawText = transcriptRes.getOrElse { err ->
                        val summary = err::class.simpleName ?: "Error"
                        withContext(Dispatchers.Main) {
                            if (sessionId == sessionCounter.get()) {
                                forceOfflineStreamingOnNextRetry = true
                                isProcessing = false
                                uiState = VoiceOverlayState.Error(
                                    "Cloud transcription failed ($summary). Tap Try Again for offline speech.",
                                )
                            }
                        }
                        return@launch
                    }
                    if (rawText.isBlank()) {
                        withContext(Dispatchers.Main) {
                            if (sessionId == sessionCounter.get()) {
                                forceOfflineStreamingOnNextRetry = true
                                isProcessing = false
                                uiState = VoiceOverlayState.Error(
                                    "No words were transcribed. Tap Try Again for offline speech.",
                                )
                            }
                        }
                        return@launch
                    }
                    withContext(Dispatchers.Main) {
                        if (sessionId == sessionCounter.get()) {
                            uiState = VoiceOverlayState.Processing(
                                VoiceCaptureOrchestrator.strategyLabel(activeStrategy, settings.activeVoiceModelId),
                                rawText,
                            )
                        }
                    }
                    processTranscriptInScope(
                        app = app,
                        sessionId = sessionId,
                        rawText = rawText,
                        sourceOverride = CaptureSource.CLOUD_API,
                    )
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    val summary = t::class.simpleName ?: "Error"
                    withContext(Dispatchers.Main) {
                        if (sessionId == sessionCounter.get()) {
                            forceOfflineStreamingOnNextRetry = true
                            isProcessing = false
                            uiState = VoiceOverlayState.Error(
                                "Could not process audio ($summary). Tap Try Again for offline speech.",
                            )
                        }
                    }
                }
            }
            return
        }

        // Branch 3: Android on-device streaming recognizer
        val recognizer = streamingRecognizer
        if (recognizer != null) {
            if (latestPartial.isNotBlank()) {
                streamingRecognizer?.destroy()
                streamingRecognizer = null
                handleFinalTranscript(sessionId, latestPartial)
            } else {
                if (isFinalizingOffline) return
                isFinalizingOffline = true
                val settings = app.settingsRepository.current
                uiState = VoiceOverlayState.Processing(
                    VoiceCaptureOrchestrator.strategyLabel(activeStrategy, settings.activeVoiceModelId),
                    "Finalizing speech...",
                )
                recognizer.stopListening()
                offlineStopFallbackJob?.cancel()
                offlineStopFallbackJob = lifecycleScope.launch {
                    delay(2_000L)
                    if (sessionId == sessionCounter.get() && !isProcessing && !isFinishing && !isDestroyed) {
                        stopActiveCapture()
                        uiState = VoiceOverlayState.Error("No speech detected. Tap Try Again.")
                    }
                }
            }
        }
    }

    private fun handleFinalTranscript(sessionId: Int, rawText: String) {
        if (isProcessing) return
        idleAutoSaveJob?.cancel()
        idleAutoSaveJob = null
        offlineStopFallbackJob?.cancel()
        offlineStopFallbackJob = null
        isProcessing = true
        streamingRecognizer?.destroy()
        streamingRecognizer = null

        val app = application as RemindApplication
        val settings = app.settingsRepository.current
        uiState = VoiceOverlayState.Processing(
            VoiceCaptureOrchestrator.strategyLabel(activeStrategy, settings.activeVoiceModelId),
            rawText,
        )
        app.appScope.launch {
            processTranscriptInScope(app, sessionId, rawText)
        }
    }

    private suspend fun processTranscriptInScope(
        app: RemindApplication,
        sessionId: Int,
        rawText: String,
        sourceOverride: CaptureSource? = null,
    ) {
        val settings = app.settingsRepository.current
        val online = VoiceCaptureOrchestrator.isOnline(app)
        val rewriteKey = settings.effectiveRewriteProvider()?.let { app.settingsRepository.getProviderKey(it.id) }.orEmpty()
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
                rewriteApiKey = rewriteKey,
                isOnline = online,
                source = sourceOverride ?: activeMode,
            )
            val saved = saveParsedReminder(app, draft, result)
            withContext(Dispatchers.Main) {
                if (sessionId == sessionCounter.get()) {
                    isProcessing = false
                    presentSavedResult(app, sessionId, saved, result.fallbackNote)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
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
        if (hasValidFutureTime && trigger != null && saved.id > 0L) {
            runCatching { app.alarmScheduler.schedule(saved) }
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
            if (!LocalTimeParser.isValidFutureTrigger(triggerMillis)) {
                withContext(Dispatchers.Main) {
                    if (sessionId == sessionCounter.get() && !isFinishing && !isDestroyed) {
                        uiState = VoiceOverlayState.Error("Selected time is in the past. Please choose a future time.")
                    }
                }
                return@launch
            }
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
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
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
        idleAutoSaveJob?.cancel()
        idleAutoSaveJob = null
        offlineStopFallbackJob?.cancel()
        offlineStopFallbackJob = null
        isPreparingCapture = false
        isFinalizingOffline = false
        streamingRecognizer?.destroy()
        streamingRecognizer = null
        liveEngine?.cancel()
        liveEngine = null
        wavRecorder?.cancel()
        wavRecorder = null
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isProcessing &&
            (isPreparingCapture || liveEngine != null || wavRecorder != null || streamingRecognizer != null)
        ) {
            sessionCounter.incrementAndGet()
            stopActiveCapture()
            finish()
        }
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

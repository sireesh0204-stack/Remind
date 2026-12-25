package com.portfolio.remind.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlin.math.min

/**
 * Streams live spoken words via Android's on-device SpeechRecognizer when available,
 * falling back explicitly to a non-Remind RecognitionService component so it never
 * loops back into Remind's stub service when Remind holds the Assistant role.
 */
class OnDeviceStreamingRecognizer(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var finished = false
    private var usedFallback = false
    private var watchdogRunnable: Runnable? = null

    fun startListening(
        preferOffline: Boolean,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onRmsNormalized: (Float) -> Unit,
        onError: (String) -> Unit,
    ) {
        usedFallback = false
        startInternal(
            useOnDevice = true,
            preferOffline = preferOffline,
            onPartial = onPartial,
            onFinal = onFinal,
            onRmsNormalized = onRmsNormalized,
            onError = onError,
        )
    }

    private fun startInternal(
        useOnDevice: Boolean,
        preferOffline: Boolean,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onRmsNormalized: (Float) -> Unit,
        onError: (String) -> Unit,
    ) {
        destroy()
        finished = false

        val (instance, startedOnDevice) = createRecognizer(useOnDevice)
        if (instance == null) {
            onError("Speech recognition is not available on this phone.")
            return
        }
        recognizer = instance

        instance.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                cancelWatchdog()
            }

            override fun onBeginningOfSpeech() {
                cancelWatchdog()
            }

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onRmsNormalized(min(1f, normalized))
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                cancelWatchdog()
                if (finished) return
                val isLangError = error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE
                if (startedOnDevice && isLangError && !usedFallback) {
                    usedFallback = true
                    startInternal(
                        useOnDevice = false,
                        preferOffline = false,
                        onPartial = onPartial,
                        onFinal = onFinal,
                        onRmsNormalized = onRmsNormalized,
                        onError = onError,
                    )
                    return
                }
                finished = true
                onError(mapError(error))
            }

            override fun onResults(results: Bundle?) {
                cancelWatchdog()
                if (finished) return
                finished = true
                val text = extractTopText(results)
                if (text.isBlank()) {
                    onError("No speech detected.")
                } else {
                    onFinal(text)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                cancelWatchdog()
                if (finished) return
                val text = extractTopText(partialResults)
                if (text.isNotBlank()) onPartial(text)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        }
        armWatchdog(onError)
        try {
            instance.startListening(intent)
        } catch (t: Throwable) {
            cancelWatchdog()
            finished = true
            onError(t.message ?: "Could not start speech listener.")
        }
    }

    fun stopListening() {
        try {
            recognizer?.stopListening()
        } catch (_: Throwable) {
        }
    }

    fun destroy() {
        cancelWatchdog()
        finished = true
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Throwable) {
        } finally {
            recognizer = null
        }
    }

    private fun armWatchdog(onError: (String) -> Unit) {
        cancelWatchdog()
        val task = Runnable {
            if (!finished) {
                destroy()
                onError("Speech recognizer did not respond. Please try again.")
            }
        }
        watchdogRunnable = task
        mainHandler.postDelayed(task, WATCHDOG_TIMEOUT_MS)
    }

    private fun cancelWatchdog() {
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
    }

    private fun createRecognizer(allowOnDevice: Boolean): Pair<SpeechRecognizer?, Boolean> {
        return try {
            if (allowOnDevice &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context) to true
            } else {
                val external = findExternalRecognitionComponent(context)
                if (external != null) {
                    SpeechRecognizer.createSpeechRecognizer(context, external) to false
                } else {
                    null to false
                }
            }
        } catch (_: Throwable) {
            null to false
        }
    }

    private fun extractTopText(bundle: Bundle?): String {
        val matches = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        return matches?.firstOrNull()?.trim().orEmpty()
    }

    private fun mapError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio capture error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during recognition."
        SpeechRecognizer.ERROR_NO_MATCH -> "Could not catch that. Please try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Did not hear anything."
        ERROR_LANGUAGE_NOT_SUPPORTED,
        ERROR_LANGUAGE_UNAVAILABLE -> "On-device speech language pack is not available."
        else -> "Speech recognition stopped (code $code)."
    }

    companion object {
        private const val WATCHDOG_TIMEOUT_MS = 12_000L
        private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        private const val ERROR_LANGUAGE_UNAVAILABLE = 13

        private val PREFERRED_PACKAGES = listOf(
            "com.google.android.as",
            "com.google.android.tts",
            "com.google.android.googlequicksearchbox",
            "com.samsung.",
        )

        fun isOnDeviceSupported(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            } else {
                false
            }
        }

        fun findExternalRecognitionComponent(context: Context): ComponentName? {
            val query = Intent(RecognitionService.SERVICE_INTERFACE)
            val candidates = runCatching {
                context.packageManager.queryIntentServices(query, 0)
            }.getOrDefault(emptyList())
                .mapNotNull { it.serviceInfo }
                .filter { it.packageName != context.packageName }

            if (candidates.isEmpty()) return null
            val chosen = candidates.minByOrNull { info ->
                val idx = PREFERRED_PACKAGES.indexOfFirst { prefix ->
                    info.packageName.startsWith(prefix)
                }
                if (idx >= 0) idx else PREFERRED_PACKAGES.size
            } ?: return null
            return ComponentName(chosen.packageName, chosen.name)
        }
    }
}

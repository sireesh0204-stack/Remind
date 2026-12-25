package com.portfolio.remind.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight offline Text-to-Speech helper using Android's installed voice engine.
 * Used optionally for short capture confirmations and alarm read-aloud.
 */
class LocalVoiceSpeaker(context: Context) {

    private val lock = Any()
    private var ready = false
    private var isShutdown = false
    private var pendingCall: Triple<String, Boolean, (() -> Unit)?>? = null
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        val pendingToSpeak: Triple<String, Boolean, (() -> Unit)?>?
        val pendingToCancel: (() -> Unit)?
        synchronized(lock) {
            if (isShutdown) {
                pendingToSpeak = null
                pendingToCancel = null
                pendingCall = null
            } else if (status == TextToSpeech.SUCCESS) {
                ready = true
                setLanguageSafelyLocked()
                pendingToSpeak = pendingCall
                pendingToCancel = null
                pendingCall = null
            } else {
                pendingToSpeak = null
                pendingToCancel = pendingCall?.third
                pendingCall = null
            }
        }
        pendingToCancel?.invoke()
        pendingToSpeak?.let { (text, forAlarm, onDone) ->
            speak(text, forAlarm, onDone)
        }
    }.also { engine ->
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId != null) {
                    callbacks.remove(utteranceId)?.invoke()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != null) {
                    callbacks.remove(utteranceId)?.invoke()
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != null) {
                    callbacks.remove(utteranceId)?.invoke()
                }
            }
        })
    }

    fun speak(
        text: String,
        forAlarm: Boolean = false,
        onDone: (() -> Unit)? = null,
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone?.invoke()
            return
        }
        val usage = if (forAlarm) {
            AudioAttributes.USAGE_ALARM
        } else {
            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val id = "remind_tts_${System.nanoTime()}"
        var callDoneNow = false
        var droppedPending: (() -> Unit)? = null
        synchronized(lock) {
            if (isShutdown) {
                callDoneNow = true
            } else if (!ready) {
                droppedPending = pendingCall?.third
                pendingCall = Triple(clean, forAlarm, onDone)
            } else {
                if (onDone != null) {
                    callbacks[id] = onDone
                }
                val res = runCatching {
                    tts.setAudioAttributes(attrs)
                    tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
                }.getOrDefault(TextToSpeech.ERROR)
                if (res != TextToSpeech.SUCCESS) {
                    callbacks.remove(id)
                    callDoneNow = true
                }
            }
        }
        droppedPending?.invoke()
        if (callDoneNow) {
            onDone?.invoke()
        }
    }

    fun stop() {
        val droppedPending: (() -> Unit)?
        synchronized(lock) {
            droppedPending = pendingCall?.third
            pendingCall = null
            callbacks.clear()
            if (!isShutdown) {
                runCatching { tts.stop() }
            }
        }
        droppedPending?.invoke()
    }

    fun shutdown() {
        synchronized(lock) {
            if (isShutdown) return
            isShutdown = true
            ready = false
            pendingCall = null
            callbacks.clear()
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    private fun setLanguageSafelyLocked() {
        try {
            val res = tts.setLanguage(Locale.getDefault())
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US)
            }
        } catch (_: Throwable) {
        }
    }
}

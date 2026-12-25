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

    private var ready = false
    private var pendingCall: Triple<String, Boolean, (() -> Unit)?>? = null
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            setLanguageSafely()
            pendingCall?.let { (text, forAlarm, onDone) ->
                pendingCall = null
                speak(text, forAlarm, onDone)
            }
        } else {
            pendingCall?.third?.invoke()
            pendingCall = null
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
        if (!ready) {
            pendingCall = Triple(clean, forAlarm, onDone)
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
        if (onDone != null) {
            callbacks[id] = onDone
        }
        tts.setAudioAttributes(attrs)
        val res = tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
        if (res != TextToSpeech.SUCCESS) {
            callbacks.remove(id)?.invoke()
        }
    }

    fun stop() {
        callbacks.clear()
        try {
            tts.stop()
        } catch (_: Throwable) {
        }
    }

    fun shutdown() {
        callbacks.clear()
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Throwable) {
        }
    }

    private fun setLanguageSafely() {
        try {
            val res = tts.setLanguage(Locale.getDefault())
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US)
            }
        } catch (_: Throwable) {
        }
    }
}

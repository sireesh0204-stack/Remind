package com.portfolio.remind.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.portfolio.remind.ui.VoiceOverlayActivity

class RemindAssistService : VoiceInteractionService() {
    override fun onLaunchVoiceAssistFromKeyguard() {
        val launch = VoiceOverlayActivity.createLaunchIntent(this, fromAssistButton = true)
        runCatching { startActivity(launch) }
    }
}

class RemindAssistSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = RemindAssistSession(this)
}

class RemindRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        // Remind handles voice capture directly in VoiceOverlayActivity; fail fast so
        // system-bound callers never hang if Android routes default recognition here.
        runCatching { listener?.error(SpeechRecognizer.ERROR_CLIENT) }
    }

    override fun onCancel(listener: Callback?) = Unit
    override fun onStopListening(listener: Callback?) = Unit
}

private class RemindAssistSession(
    private val serviceContext: Context,
) : VoiceInteractionSession(serviceContext) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val launch = VoiceOverlayActivity.createLaunchIntent(serviceContext, fromAssistButton = true)
        try {
            startAssistantActivity(launch)
        } catch (_: Throwable) {
            runCatching { serviceContext.startActivity(launch) }
        }
        hide()
    }
}

class RemindTileService : TileService() {
    override fun onClick() {
        super.onClick()
        val intent = VoiceOverlayActivity.createLaunchIntent(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                701,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pi)
        } else {
            startActivityAndCollapseLegacy(intent)
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startActivityAndCollapseLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}

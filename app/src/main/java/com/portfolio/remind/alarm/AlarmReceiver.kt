package com.portfolio.remind.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.portfolio.remind.RemindApplication

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0) return

        val serviceAction = when (intent.action) {
            ACTION_SNOOZE -> AlarmRingingService.ACTION_SNOOZE
            ACTION_DISMISS -> AlarmRingingService.ACTION_DISMISS
            else -> AlarmRingingService.ACTION_START
        }

        val serviceIntent = AlarmRingingService.createActionIntent(context, serviceAction, reminderId)
        if (serviceAction == AlarmRingingService.ACTION_START) {
            AlarmWakeLock.acquire(context)
            try {
                ContextCompat.startForegroundService(context, serviceIntent)
            } catch (_: Throwable) {
                AlarmWakeLock.release()
                postFallbackNotification(context, reminderId)
            }
        } else {
            runCatching { context.startService(serviceIntent) }
        }
    }

    private fun postFallbackNotification(context: Context, reminderId: Long) {
        val app = context.applicationContext as? RemindApplication ?: return
        val reminder = app.reminderRepository.getById(reminderId) ?: return
        val settings = app.settingsRepository.current
        AlarmRingingService.ensureFallbackChannel(context)
        val notification = AlarmRingingService.buildAlarmNotification(
            context = context,
            reminderId = reminder.id,
            title = reminder.cleanText,
            snoozeMinutes = settings.snoozeMinutes,
            channelId = AlarmRingingService.FALLBACK_CHANNEL_ID,
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(AlarmRingingService.NOTIFICATION_ID, notification)
    }

    companion object {
        const val ACTION_FIRE = "com.portfolio.remind.alarm.FIRE"
        const val ACTION_SNOOZE = "com.portfolio.remind.alarm.NOTIFICATION_SNOOZE"
        const val ACTION_DISMISS = "com.portfolio.remind.alarm.NOTIFICATION_DISMISS"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
    }
}

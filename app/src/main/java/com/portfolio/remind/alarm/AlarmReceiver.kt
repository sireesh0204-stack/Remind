package com.portfolio.remind.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.model.ReminderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0) return

        when (intent.action) {
            ACTION_SNOOZE, ACTION_DISMISS -> {
                val app = context.applicationContext as? RemindApplication ?: return
                val pendingResult = goAsync()
                app.appScope.launch(Dispatchers.IO) {
                    try {
                        runCatching {
                            if (intent.action == ACTION_SNOOZE) {
                                val settings = app.settingsRepository.current
                                val nextTrigger = System.currentTimeMillis() + settings.snoozeMinutes * 60_000L
                                val updated = app.reminderRepository.setAlarmTime(
                                    id = reminderId,
                                    triggerAtMillis = nextTrigger,
                                    status = ReminderStatus.SNOOZED,
                                )
                                if (updated != null) {
                                    app.alarmScheduler.schedule(updated)
                                }
                            } else {
                                val updated = app.reminderRepository.completeOrAdvance(reminderId, onlyIfDue = true)
                                if (updated != null &&
                                    (updated.status == ReminderStatus.SCHEDULED || updated.status == ReminderStatus.SNOOZED) &&
                                    updated.triggerAtMillis != null
                                ) {
                                    app.alarmScheduler.schedule(updated)
                                } else {
                                    app.alarmScheduler.cancel(reminderId)
                                }
                            }
                            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            nm.cancel(AlarmRingingService.NOTIFICATION_ID)
                            if (AlarmRingingService.activeAlarmId.value != null) {
                                val stopIntent = AlarmRingingService.createActionIntent(
                                    app,
                                    AlarmRingingService.ACTION_STOP,
                                    reminderId,
                                )
                                runCatching { app.startService(stopIntent) }
                            }
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            else -> {
                val serviceIntent = AlarmRingingService.createActionIntent(
                    context,
                    AlarmRingingService.ACTION_START,
                    reminderId,
                )
                AlarmWakeLock.acquire(context)
                try {
                    ContextCompat.startForegroundService(context, serviceIntent)
                } catch (_: Throwable) {
                    AlarmWakeLock.release()
                    postFallbackNotification(context, reminderId)
                }
            }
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

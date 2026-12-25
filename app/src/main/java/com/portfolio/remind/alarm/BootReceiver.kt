package com.portfolio.remind.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.model.ReminderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) {
            val app = context.applicationContext as? RemindApplication ?: return
            val pendingResult = goAsync()
            app.appScope.launch(Dispatchers.IO) {
                try {
                    runCatching {
                        AlarmRingingService.restoreAlarmVolumeIfStale(app)
                        val alarms = app.reminderRepository.getScheduledAlarms()
                        val (overdueRepeating, regularAlarms) = alarms.partition {
                            it.recurrence.isRepeating && !LocalTimeParser.isValidFutureTrigger(it.triggerAtMillis)
                        }
                        for (item in overdueRepeating) {
                            val advanced = app.reminderRepository.completeOrAdvance(item.id, onlyIfDue = true)
                            if (advanced != null &&
                                advanced.status == ReminderStatus.SCHEDULED &&
                                advanced.triggerAtMillis != null
                            ) {
                                app.alarmScheduler.schedule(advanced)
                            }
                        }
                        val staggered = app.alarmScheduler.rescheduleAll(regularAlarms)
                        for (item in staggered) {
                            val trigger = item.triggerAtMillis ?: continue
                            app.reminderRepository.setAlarmTime(
                                id = item.id,
                                triggerAtMillis = trigger,
                                status = item.status,
                            )
                        }
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

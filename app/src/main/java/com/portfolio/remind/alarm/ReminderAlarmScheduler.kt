package com.portfolio.remind.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.portfolio.remind.MainActivity
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus

/**
 * Schedules exact wake-up alarms using AlarmManager.setAlarmClock when permitted,
 * with a safe inexact fallback so the app never crashes if exact-alarm access is revoked.
 */
class ReminderAlarmScheduler(private val context: Context) {

    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean = alarmManager.canScheduleExactAlarms()

    fun schedule(reminder: ReminderItem, allowImmediatePast: Boolean = false) {
        val triggerAt = reminder.triggerAtMillis ?: return
        if (reminder.status == ReminderStatus.COMPLETED ||
            reminder.status == ReminderStatus.MISSING_TIME ||
            reminder.status == ReminderStatus.NOTE
        ) {
            cancel(reminder.id)
            return
        }
        if (!allowImmediatePast && !LocalTimeParser.isValidFutureTrigger(triggerAt)) {
            cancel(reminder.id)
            return
        }
        val firePi = buildAlarmPendingIntent(reminder.id)
        if (alarmManager.canScheduleExactAlarms()) {
            val showIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_REMINDER_ID, reminder.id)
            }
            val showPi = PendingIntent.getActivity(
                appContext,
                reminder.id.toInt(),
                showIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val info = AlarmManager.AlarmClockInfo(triggerAt, showPi)
            runCatching {
                alarmManager.setAlarmClock(info, firePi)
            }.onFailure {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, firePi)
            }
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, firePi)
        }
    }

    fun cancel(reminderId: Long) {
        val pi = PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(reminderId),
            Intent(appContext, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    fun rescheduleAll(reminders: List<ReminderItem>): List<ReminderItem> {
        val now = System.currentTimeMillis()
        var overdueIndex = 0
        val adjusted = mutableListOf<ReminderItem>()
        for (item in reminders.sortedBy { it.triggerAtMillis ?: Long.MAX_VALUE }) {
            val trigger = item.triggerAtMillis ?: continue
            if (item.status == ReminderStatus.SCHEDULED || item.status == ReminderStatus.SNOOZED) {
                val isOverdue = trigger <= now + LocalTimeParser.MIN_FUTURE_MILLIS
                val safeTrigger = if (isOverdue) {
                    val staggered = now + 5_000L + overdueIndex * 60_000L
                    overdueIndex++
                    staggered
                } else {
                    trigger
                }
                val scheduledItem = item.copy(triggerAtMillis = safeTrigger)
                schedule(scheduledItem, allowImmediatePast = true)
                if (isOverdue) {
                    adjusted.add(scheduledItem)
                }
            }
        }
        return adjusted
    }

    private fun buildAlarmPendingIntent(reminderId: Long): PendingIntent {
        val intent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_FIRE
            putExtra(AlarmReceiver.EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun requestCodeFor(reminderId: Long): Int = (reminderId and 0x7FFF_FFFF).toInt()
}

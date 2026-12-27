package com.portfolio.remind.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.alarm.AlarmRingingService
import com.portfolio.remind.ui.theme.RemindTheme
import kotlinx.coroutines.flow.collectLatest

class AlarmRingingActivity : ComponentActivity() {

    private var reminderId: Long = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val app = application as RemindApplication
        val reminder = app.reminderRepository.getById(reminderId)
        val settings = app.settingsRepository.current

        if (reminder == null) {
            finish()
            return
        }

        val clockText = TimeFormatters.formatClock(
            millis = reminder.triggerAtMillis ?: System.currentTimeMillis(),
            is24Hour = DateFormat.is24HourFormat(this),
        )
        val ringtoneTitle = reminder.ringtoneTitle ?: settings.defaultRingtoneTitle

        setContent {
            val activeId by AlarmRingingService.activeAlarmId.collectAsState()
            LaunchedEffect(Unit) {
                var sawActive = activeId == reminderId
                AlarmRingingService.activeAlarmId.collectLatest { id ->
                    if (id == reminderId) {
                        sawActive = true
                    } else if (sawActive && id == null) {
                        finish()
                    }
                }
            }

            val activeSettings by app.settingsRepository.settings.collectAsState()
            RemindTheme(themeMode = activeSettings.themeMode, forceDarkForAlarm = true) {
                AlarmRingingScreen(
                    clockText = clockText,
                    reminderText = reminder.cleanText,
                    ringtoneTitle = ringtoneTitle,
                    silentBypassActive = settings.ringOnSilent,
                    snoozeMinutes = settings.snoozeMinutes,
                    onSnooze = {
                        val svc = AlarmRingingService.createActionIntent(
                            this,
                            AlarmRingingService.ACTION_SNOOZE,
                            reminderId,
                        )
                        startService(svc)
                        finish()
                    },
                    onDismiss = {
                        val svc = AlarmRingingService.createActionIntent(
                            this,
                            AlarmRingingService.ACTION_DISMISS,
                            reminderId,
                        )
                        startService(svc)
                        finish()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (reminderId > 0L && AlarmRingingService.activeAlarmId.value == reminderId) {
            runCatching {
                startService(
                    AlarmRingingService.createActionIntent(
                        this,
                        AlarmRingingService.ACTION_UI_VISIBLE,
                        reminderId,
                    ),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val incomingId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (incomingId > 0L && incomingId != reminderId) {
            setIntent(intent)
            recreate()
        }
    }

    companion object {
        const val EXTRA_REMINDER_ID = "extra_reminder_id"

        fun createIntent(context: Context, reminderId: Long): Intent {
            return Intent(context, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_REMINDER_ID, reminderId)
            }
        }
    }
}

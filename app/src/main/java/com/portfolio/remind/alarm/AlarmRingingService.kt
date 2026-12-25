package com.portfolio.remind.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.portfolio.remind.R
import com.portfolio.remind.RemindApplication
import com.portfolio.remind.model.ReminderStatus
import com.portfolio.remind.ui.AlarmRingingActivity
import com.portfolio.remind.voice.LocalVoiceSpeaker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Foreground service that plays the chosen alarm ringtone on USAGE_ALARM,
 * temporarily raises alarm volume when silent-bypass is enabled, vibrates,
 * holds partial wakelocks, and shows a full-screen lock-screen notification.
 */
class AlarmRingingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var voiceSpeaker: LocalVoiceSpeaker? = null
    private var activeReminderId: Long = -1L
    private var activeReminderTitle: String = "Reminder Alarm"
    private val autoSilenceHandler = Handler(Looper.getMainLooper())
    private val autoSnoozeRunnable = Runnable {
        if (activeReminderId > 0L) {
            handleSnooze(activeReminderId)
        }
    }

    private val runtimePrefs by lazy {
        getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        val reminderId = intent?.getLongExtra(EXTRA_REMINDER_ID, -1L) ?: -1L
        when (action) {
            ACTION_DISMISS -> {
                handleDismiss(if (reminderId > 0) reminderId else activeReminderId)
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                handleSnooze(if (reminderId > 0) reminderId else activeReminderId)
                return START_NOT_STICKY
            }
            else -> {
                val app = application as RemindApplication
                val snoozeMins = app.settingsRepository.current.snoozeMinutes
                ensureChannel(this)

                if (reminderId <= 0L) {
                    if (activeReminderId > 0L) {
                        val activeNotif = buildAlarmNotification(
                            context = this,
                            reminderId = activeReminderId,
                            title = activeReminderTitle,
                            snoozeMinutes = snoozeMins,
                        )
                        startForegroundCompat(activeNotif)
                        AlarmWakeLock.release()
                        return START_REDELIVER_INTENT
                    }
                    val placeholder = buildAlarmNotification(
                        context = this,
                        reminderId = 1L,
                        title = "Reminder Alarm",
                        snoozeMinutes = snoozeMins,
                    )
                    startForegroundCompat(placeholder)
                    AlarmWakeLock.release()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }

                // Always satisfy FGS contract immediately; keep current ringing alarm if incoming ID is stale.
                if (activeReminderId <= 0L) {
                    val placeholder = buildAlarmNotification(
                        context = this,
                        reminderId = reminderId,
                        title = "Reminder Alarm",
                        snoozeMinutes = snoozeMins,
                    )
                    startForegroundCompat(placeholder)
                }
                startRinging(reminderId)
                return START_REDELIVER_INTENT
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
    }

    private fun startRinging(reminderId: Long) {
        val app = application as RemindApplication
        val settings = app.settingsRepository.current
        val reminder = app.reminderRepository.getById(reminderId)
        if (reminder == null || reminder.status == ReminderStatus.COMPLETED) {
            if (activeReminderId > 0L) {
                val activeNotif = buildAlarmNotification(
                    context = this,
                    reminderId = activeReminderId,
                    title = activeReminderTitle,
                    snoozeMinutes = settings.snoozeMinutes,
                )
                startForegroundCompat(activeNotif)
                AlarmWakeLock.release()
                return
            }
            AlarmWakeLock.release()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        // Auto-snooze any earlier active alarm so concurrent triggers never silently drop it.
        if (activeReminderId > 0L && activeReminderId != reminderId) {
            val prevSnoozeAt = System.currentTimeMillis() + settings.snoozeMinutes * 60_000L
            val prevUpdated = app.reminderRepository.setAlarmTime(
                id = activeReminderId,
                triggerAtMillis = prevSnoozeAt,
                status = ReminderStatus.SNOOZED,
            )
            if (prevUpdated != null) {
                app.alarmScheduler.schedule(prevUpdated)
            }
        }

        stopPlayback()
        activeReminderId = reminderId
        activeReminderTitle = reminder.cleanText
        _activeAlarmId.value = reminderId

        val notification = buildAlarmNotification(
            context = this,
            reminderId = reminder.id,
            title = reminder.cleanText,
            snoozeMinutes = settings.snoozeMinutes,
        )
        startForegroundCompat(notification)

        if (settings.ringOnSilent) {
            raiseAlarmVolumeIfMuted()
        }

        val soundUri = resolveRingtoneUri(reminder.ringtoneUri ?: settings.defaultRingtoneUri)
        startRingtone(soundUri)
        startVibration()
        autoSilenceHandler.removeCallbacks(autoSnoozeRunnable)
        autoSilenceHandler.postDelayed(autoSnoozeRunnable, AUTO_SNOOZE_MS)

        if (settings.speakConfirmations) {
            voiceSpeaker = LocalVoiceSpeaker(this).also {
                it.speak("Reminder: ${reminder.cleanText}", forAlarm = true)
            }
        }

        AlarmWakeLock.release()

        val fullScreen = AlarmRingingActivity.createIntent(this, reminder.id)
        try {
            startActivity(fullScreen)
        } catch (_: Throwable) {
        }
    }

    private fun handleDismiss(reminderId: Long) {
        val app = application as RemindApplication
        if (reminderId > 0) {
            app.alarmScheduler.cancel(reminderId)
            app.reminderRepository.markCompleted(reminderId)
        }
        shutdownAlarm()
    }

    private fun handleSnooze(reminderId: Long) {
        val app = application as RemindApplication
        val settings = app.settingsRepository.current
        if (reminderId > 0) {
            val nextTrigger = System.currentTimeMillis() + settings.snoozeMinutes * 60_000L
            val updated = app.reminderRepository.setAlarmTime(
                id = reminderId,
                triggerAtMillis = nextTrigger,
                status = ReminderStatus.SNOOZED,
            )
            if (updated != null) {
                app.alarmScheduler.schedule(updated)
            }
        }
        shutdownAlarm()
    }

    private fun shutdownAlarm() {
        stopPlayback()
        restoreAlarmVolume()
        AlarmWakeLock.release()
        activeReminderId = -1L
        activeReminderTitle = "Reminder Alarm"
        _activeAlarmId.value = null
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopPlayback()
        restoreAlarmVolume()
        AlarmWakeLock.release()
        activeReminderId = -1L
        _activeAlarmId.value = null
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    private fun resolveRingtoneUri(customUri: String?): Uri {
        if (!customUri.isNullOrBlank()) {
            return Uri.parse(customUri)
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    private fun startRingtone(uri: Uri) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val player = MediaPlayer()
        try {
            player.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            player.setAudioAttributes(attrs)
            player.setDataSource(this, uri)
            player.isLooping = true
            player.prepare()
            player.start()
            mediaPlayer = player
        } catch (_: Throwable) {
            player.release()
            val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            if (fallback != null && fallback != uri) {
                val second = MediaPlayer()
                try {
                    second.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    second.setAudioAttributes(attrs)
                    second.setDataSource(this, fallback)
                    second.isLooping = true
                    second.prepare()
                    second.start()
                    mediaPlayer = second
                } catch (_: Throwable) {
                    second.release()
                }
            }
        }
    }

    private fun startVibration() {
        val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        val vib = manager.defaultVibrator
        vibrator = vib
        val pattern = longArrayOf(0, 600, 400, 600, 800)
        val effect = VibrationEffect.createWaveform(pattern, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vib.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(effect)
        }
    }

    private fun raiseAlarmVolumeIfMuted() {
        if (runtimePrefs.contains(K_PREV_VOL)) return
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        if (current == 0) {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = (max * 0.6f).roundToInt().coerceAtLeast(1)
            try {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
                runtimePrefs.edit()
                    .putInt(K_PREV_VOL, current)
                    .putInt(K_RAISED_VOL, target)
                    .apply()
            } catch (_: SecurityException) {
            }
        }
    }

    private fun restoreAlarmVolume() {
        if (!runtimePrefs.contains(K_PREV_VOL)) return
        val prev = runtimePrefs.getInt(K_PREV_VOL, 0)
        val raised = runtimePrefs.getInt(K_RAISED_VOL, -1)
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            // Respect user volume changes made while the alarm was ringing.
            if (raised < 0 || current == raised) {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
            }
        } catch (_: SecurityException) {
        } finally {
            runtimePrefs.edit()
                .remove(K_PREV_VOL)
                .remove(K_RAISED_VOL)
                .apply()
        }
    }

    private fun stopPlayback() {
        autoSilenceHandler.removeCallbacks(autoSnoozeRunnable)
        try {
            mediaPlayer?.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Throwable) {
        }
        mediaPlayer = null

        try {
            vibrator?.cancel()
        } catch (_: Throwable) {
        }
        vibrator = null

        voiceSpeaker?.shutdown()
        voiceSpeaker = null
    }

    companion object {
        const val ACTION_START = "com.portfolio.remind.alarm.START"
        const val ACTION_SNOOZE = "com.portfolio.remind.alarm.SNOOZE"
        const val ACTION_DISMISS = "com.portfolio.remind.alarm.DISMISS"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"

        const val CHANNEL_ID = "remind_alarm_channel"
        const val FALLBACK_CHANNEL_ID = "remind_alarm_fallback_channel"
        const val NOTIFICATION_ID = 4101

        private const val AUTO_SNOOZE_MS = 10 * 60_000L
        private const val RUNTIME_PREFS = "remind_alarm_runtime"
        private const val K_PREV_VOL = "saved_prev_alarm_vol"
        private const val K_RAISED_VOL = "saved_raised_alarm_vol"

        private val _activeAlarmId = MutableStateFlow<Long?>(null)
        val activeAlarmId: StateFlow<Long?> = _activeAlarmId.asStateFlow()

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.alarm_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.alarm_channel_desc)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }

        fun ensureFallbackChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(FALLBACK_CHANNEL_ID) != null) return
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                FALLBACK_CHANNEL_ID,
                context.getString(R.string.alarm_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.alarm_channel_desc)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                if (sound != null) setSound(sound, attrs)
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }

        fun buildAlarmNotification(
            context: Context,
            reminderId: Long,
            title: String,
            snoozeMinutes: Int,
            channelId: String = CHANNEL_ID,
        ): Notification {
            val fullScreenIntent = AlarmRingingActivity.createIntent(context, reminderId)
            val fullScreenPi = PendingIntent.getActivity(
                context,
                9001,
                fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val snoozeIntent = Intent(context, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_SNOOZE
                putExtra(AlarmReceiver.EXTRA_REMINDER_ID, reminderId)
            }
            val snoozePi = PendingIntent.getBroadcast(
                context,
                9002,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val dismissIntent = Intent(context, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_DISMISS
                putExtra(AlarmReceiver.EXTRA_REMINDER_ID, reminderId)
            }
            val dismissPi = PendingIntent.getBroadcast(
                context,
                9003,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            return NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_alarm_bell)
                .setContentTitle("Reminder Alarm")
                .setContentText(title)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setFullScreenIntent(fullScreenPi, true)
                .setContentIntent(fullScreenPi)
                .addAction(0, "Snooze ${snoozeMinutes}m", snoozePi)
                .addAction(0, "Dismiss", dismissPi)
                .build()
        }

        fun createActionIntent(context: Context, action: String, reminderId: Long): Intent {
            return Intent(context, AlarmRingingService::class.java).apply {
                this.action = action
                putExtra(EXTRA_REMINDER_ID, reminderId)
            }
        }
    }
}

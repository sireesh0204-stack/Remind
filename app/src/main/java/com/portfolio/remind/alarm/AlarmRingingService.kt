package com.portfolio.remind.alarm

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Foreground service that plays the chosen alarm ringtone on USAGE_ALARM,
 * temporarily raises alarm volume when silent-bypass is enabled, vibrates,
 * holds partial wakelocks, and shows a full-screen lock-screen notification.
 */
class AlarmRingingService : Service() {

    private val playerLock = Any()
    private var playbackGeneration = 0
    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { }
    private var vibrator: Vibrator? = null
    private var voiceSpeaker: LocalVoiceSpeaker? = null
    private var ttsRingtoneRunnable: Runnable? = null
    private var activeReminderId: Long = -1L
    private var activeReminderTitle: String = "Reminder Alarm"
    private var postedFallbackNotification = false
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
            ACTION_STOP -> {
                if (reminderId <= 0L || activeReminderId == reminderId) {
                    shutdownAlarm()
                } else if (activeReminderId <= 0L) {
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_DISMISS -> {
                handleDismiss(if (reminderId > 0) reminderId else activeReminderId)
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                handleSnooze(if (reminderId > 0) reminderId else activeReminderId)
                return START_NOT_STICKY
            }
            ACTION_UI_VISIBLE -> {
                if (activeReminderId > 0L && (reminderId <= 0L || reminderId == activeReminderId)) {
                    demoteNotificationToQuiet()
                }
                return START_NOT_STICKY
            }
            else -> {
                val app = application as RemindApplication
                val snoozeMins = app.settingsRepository.current.snoozeMinutes
                ensureChannel(this)
                ensureQuietChannel(this)

                if (reminderId <= 0L) {
                    if (activeReminderId > 0L) {
                        val activeNotif = buildAlarmNotification(
                            context = this,
                            reminderId = activeReminderId,
                            title = activeReminderTitle,
                            snoozeMinutes = snoozeMins,
                        )
                        startForegroundCompat(
                            notification = activeNotif,
                            fallbackReminderId = activeReminderId,
                            fallbackTitle = activeReminderTitle,
                            snoozeMinutes = snoozeMins,
                        )
                        AlarmWakeLock.release()
                        return START_NOT_STICKY
                    }
                    restoreAlarmVolumeIfStale(this)
                    val placeholder = buildAlarmNotification(
                        context = this,
                        reminderId = 1L,
                        title = "Reminder Alarm",
                        snoozeMinutes = snoozeMins,
                    )
                    val started = startForegroundCompat(placeholder)
                    AlarmWakeLock.release()
                    if (started) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                // Always satisfy FGS contract immediately; keep current ringing alarm if incoming ID is stale.
                if (activeReminderId <= 0L) {
                    val quiet = shouldStartQuiet()
                    val placeholder = buildAlarmNotification(
                        context = this,
                        reminderId = reminderId,
                        title = "Reminder Alarm",
                        snoozeMinutes = snoozeMins,
                        channelId = if (quiet) CHANNEL_ID_QUIET else CHANNEL_ID,
                        includeFullScreenIntent = !quiet,
                    )
                    val started = startForegroundCompat(
                        notification = placeholder,
                        fallbackReminderId = reminderId,
                        fallbackTitle = app.reminderRepository.getById(reminderId)?.cleanText ?: "Reminder Alarm",
                        snoozeMinutes = snoozeMins,
                    )
                    if (!started) {
                        postedFallbackNotification = true
                        AlarmWakeLock.release()
                        stopSelf()
                        return START_NOT_STICKY
                    }
                }
                startRinging(reminderId)
                return START_NOT_STICKY
            }
        }
    }

    private fun startForegroundCompat(
        notification: Notification,
        fallbackReminderId: Long? = null,
        fallbackTitle: String? = null,
        snoozeMinutes: Int? = null,
    ): Boolean {
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            postedFallbackNotification = false
            true
        } catch (_: Throwable) {
            if (fallbackReminderId != null && fallbackReminderId > 0L) {
                ensureFallbackChannel(this)
                val fallbackNotif = buildAlarmNotification(
                    context = this,
                    reminderId = fallbackReminderId,
                    title = fallbackTitle ?: "Reminder Alarm",
                    snoozeMinutes = snoozeMinutes ?: 10,
                    channelId = FALLBACK_CHANNEL_ID,
                )
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                runCatching { nm.notify(NOTIFICATION_ID, fallbackNotif) }
                postedFallbackNotification = true
            }
            false
        }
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
                startForegroundCompat(
                    notification = activeNotif,
                    fallbackReminderId = activeReminderId,
                    fallbackTitle = activeReminderTitle,
                    snoozeMinutes = settings.snoozeMinutes,
                )
                AlarmWakeLock.release()
                return
            }
            restoreAlarmVolumeIfStale(this)
            AlarmWakeLock.release()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val wasRinging = activeReminderId > 0L

        // Auto-snooze any earlier active alarm so concurrent triggers never silently drop it.
        if (wasRinging && activeReminderId != reminderId) {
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
        val generation = synchronized(playerLock) { playbackGeneration }
        activeReminderId = reminderId
        activeReminderTitle = reminder.cleanText
        _activeAlarmId.value = reminderId

        val useQuiet = shouldStartQuiet()
        val notification = buildAlarmNotification(
            context = this,
            reminderId = reminder.id,
            title = reminder.cleanText,
            snoozeMinutes = settings.snoozeMinutes,
            channelId = if (useQuiet) CHANNEL_ID_QUIET else CHANNEL_ID,
            includeFullScreenIntent = !useQuiet,
        )
        if (!startForegroundCompat(
                notification = notification,
                fallbackReminderId = reminder.id,
                fallbackTitle = reminder.cleanText,
                snoozeMinutes = settings.snoozeMinutes,
            )
        ) {
            stopPlayback()
            abandonAlarmAudioFocus()
            if (!wasRinging) restoreAlarmVolume()
            AlarmWakeLock.release()
            activeReminderId = -1L
            activeReminderTitle = "Reminder Alarm"
            _activeAlarmId.value = null
            stopSelf()
            return
        }

        if (settings.ringOnSilent) {
            raiseAlarmVolumeIfMuted(allowOverwriteSaved = !wasRinging)
        }

        requestAlarmAudioFocus()
        startVibration()
        autoSilenceHandler.removeCallbacks(autoSnoozeRunnable)
        autoSilenceHandler.postDelayed(autoSnoozeRunnable, AUTO_SNOOZE_MS)

        val candidates = buildCandidateRingtoneUris(reminder.ringtoneUri ?: settings.defaultRingtoneUri)
        if (settings.speakConfirmations) {
            val ringtoneStarted = AtomicBoolean(false)
            val launchRingtoneOnce = {
                autoSilenceHandler.post {
                    if (ringtoneStarted.compareAndSet(false, true) &&
                        isCurrentGeneration(generation) &&
                        activeReminderId == reminderId
                    ) {
                        ttsRingtoneRunnable?.let { autoSilenceHandler.removeCallbacks(it) }
                        ttsRingtoneRunnable = null
                        startRingtone(candidates, generation)
                    }
                }
                Unit
            }
            val fallback = Runnable { launchRingtoneOnce() }
            ttsRingtoneRunnable = fallback
            autoSilenceHandler.postDelayed(fallback, TTS_MAX_WAIT_MS)
            voiceSpeaker = LocalVoiceSpeaker(this).also {
                it.speak(
                    text = "Reminder: ${reminder.cleanText}",
                    forAlarm = true,
                    onDone = launchRingtoneOnce,
                )
            }
        } else {
            startRingtone(candidates, generation)
        }

        AlarmWakeLock.release()

        val fullScreen = AlarmRingingActivity.createIntent(this, reminder.id)
        try {
            startActivity(fullScreen)
        } catch (_: Throwable) {
            if (useQuiet) {
                val highNotif = buildAlarmNotification(
                    context = this,
                    reminderId = reminder.id,
                    title = reminder.cleanText,
                    snoozeMinutes = settings.snoozeMinutes,
                    channelId = CHANNEL_ID,
                    includeFullScreenIntent = true,
                )
                startForegroundCompat(
                    notification = highNotif,
                    fallbackReminderId = reminder.id,
                    fallbackTitle = reminder.cleanText,
                    snoozeMinutes = settings.snoozeMinutes,
                )
            }
        }
    }

    private fun shouldStartQuiet(): Boolean {
        val app = application as RemindApplication
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return shouldUseQuietNotification(
            isAppInForeground = app.isAppInForeground,
            isInteractive = pm.isInteractive,
            isKeyguardLocked = km.isKeyguardLocked,
        )
    }

    private fun demoteNotificationToQuiet() {
        val app = application as RemindApplication
        ensureQuietChannel(this)
        val quietNotif = buildAlarmNotification(
            context = this,
            reminderId = activeReminderId,
            title = activeReminderTitle,
            snoozeMinutes = app.settingsRepository.current.snoozeMinutes,
            channelId = CHANNEL_ID_QUIET,
            includeFullScreenIntent = false,
        )
        startForegroundCompat(quietNotif)
    }

    private fun handleDismiss(reminderId: Long) {
        val app = application as RemindApplication
        if (reminderId > 0) {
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
        postedFallbackNotification = false
        stopPlayback()
        abandonAlarmAudioFocus()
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
        abandonAlarmAudioFocus()
        restoreAlarmVolume()
        AlarmWakeLock.release()
        activeReminderId = -1L
        _activeAlarmId.value = null
        if (!postedFallbackNotification) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIFICATION_ID)
        }
        super.onDestroy()
    }

    private fun buildCandidateRingtoneUris(customUri: String?): List<Uri> {
        return buildList {
            if (!customUri.isNullOrBlank()) {
                runCatching { Uri.parse(customUri) }.getOrNull()?.let { add(it) }
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { add(it) }
        }.distinct()
    }

    private fun isCurrentGeneration(generation: Int): Boolean {
        return synchronized(playerLock) { generation == playbackGeneration }
    }

    private fun startRingtone(candidates: List<Uri>, generation: Int) {
        if (candidates.isEmpty() || !isCurrentGeneration(generation)) return
        val appContext = applicationContext
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        Thread {
            for (uri in candidates) {
                if (!isCurrentGeneration(generation)) return@Thread
                val player = MediaPlayer()
                try {
                    player.setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK)
                    player.setAudioAttributes(attrs)
                    player.setDataSource(appContext, uri)
                    player.isLooping = true
                    player.prepare()
                    val shouldStart = synchronized(playerLock) {
                        if (generation != playbackGeneration) {
                            false
                        } else {
                            player.start()
                            mediaPlayer = player
                            true
                        }
                    }
                    if (!shouldStart) {
                        runCatching { player.release() }
                    }
                    return@Thread
                } catch (_: Throwable) {
                    runCatching { player.release() }
                }
            }
        }.apply {
            name = "RemindAlarmPlayer"
            isDaemon = true
            start()
        }
    }

    private fun requestAlarmAudioFocus() {
        if (audioFocusRequest != null) return
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
        if (runCatching { audio.requestAudioFocus(request) }.isSuccess) {
            audioFocusRequest = request
        }
    }

    private fun abandonAlarmAudioFocus() {
        val request = audioFocusRequest ?: return
        audioFocusRequest = null
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching { audio.abandonAudioFocusRequest(request) }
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

    private fun raiseAlarmVolumeIfMuted(allowOverwriteSaved: Boolean) {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        if (current == 0) {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = (max * 0.6f).roundToInt().coerceAtLeast(1)
            try {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
                val editor = runtimePrefs.edit().putInt(K_RAISED_VOL, target)
                if (allowOverwriteSaved || !runtimePrefs.contains(K_PREV_VOL)) {
                    editor.putInt(K_PREV_VOL, current)
                }
                editor.commit()
            } catch (_: SecurityException) {
            }
        } else if (allowOverwriteSaved && runtimePrefs.contains(K_PREV_VOL)) {
            val raised = runtimePrefs.getInt(K_RAISED_VOL, -1)
            if (raised >= 0 && current != raised) {
                runtimePrefs.edit()
                    .remove(K_PREV_VOL)
                    .remove(K_RAISED_VOL)
                    .commit()
            }
        }
    }

    private fun restoreAlarmVolume() {
        restoreAlarmVolumeInternal(this)
    }

    private fun stopPlayback() {
        autoSilenceHandler.removeCallbacks(autoSnoozeRunnable)
        ttsRingtoneRunnable?.let { autoSilenceHandler.removeCallbacks(it) }
        ttsRingtoneRunnable = null

        val player = synchronized(playerLock) {
            playbackGeneration++
            val current = mediaPlayer
            mediaPlayer = null
            current
        }
        try {
            player?.stop()
        } catch (_: Throwable) {
        }
        try {
            player?.release()
        } catch (_: Throwable) {
        }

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
        const val ACTION_STOP = "com.portfolio.remind.alarm.STOP"
        const val ACTION_UI_VISIBLE = "com.portfolio.remind.alarm.UI_VISIBLE"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"

        const val CHANNEL_ID = "remind_alarm_channel"
        const val CHANNEL_ID_QUIET = "remind_alarm_quiet_channel"
        const val FALLBACK_CHANNEL_ID = "remind_alarm_fallback_channel"
        const val NOTIFICATION_ID = 4101

        internal fun shouldUseQuietNotification(
            isAppInForeground: Boolean,
            isInteractive: Boolean,
            isKeyguardLocked: Boolean,
        ): Boolean = isAppInForeground && isInteractive && !isKeyguardLocked

        private const val AUTO_SNOOZE_MS = 10 * 60_000L
        private const val TTS_MAX_WAIT_MS = 6_000L
        private const val RUNTIME_PREFS = "remind_alarm_runtime"
        private const val K_PREV_VOL = "saved_prev_alarm_vol"
        private const val K_RAISED_VOL = "saved_raised_alarm_vol"

        private val _activeAlarmId = MutableStateFlow<Long?>(null)
        val activeAlarmId: StateFlow<Long?> = _activeAlarmId.asStateFlow()

        fun restoreAlarmVolumeIfStale(context: Context) {
            if (_activeAlarmId.value != null) return
            restoreAlarmVolumeInternal(context.applicationContext)
        }

        private fun restoreAlarmVolumeInternal(context: Context) {
            val prefs = context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
            if (!prefs.contains(K_PREV_VOL)) return
            val prev = prefs.getInt(K_PREV_VOL, 0)
            val raised = prefs.getInt(K_RAISED_VOL, -1)
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            try {
                val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
                // Respect user volume changes made while the alarm was ringing.
                if (raised < 0 || current == raised) {
                    audio.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
                }
            } catch (_: SecurityException) {
            } finally {
                prefs.edit()
                    .remove(K_PREV_VOL)
                    .remove(K_RAISED_VOL)
                    .commit()
            }
        }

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

        fun ensureQuietChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID_QUIET) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID_QUIET,
                context.getString(R.string.alarm_quiet_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.alarm_quiet_channel_desc)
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
            includeFullScreenIntent: Boolean = (channelId != CHANNEL_ID_QUIET),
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

            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_alarm_bell)
                .setContentTitle("Reminder Alarm")
                .setContentText(title)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(
                    if (includeFullScreenIntent) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW,
                )
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(fullScreenPi)
                .addAction(0, "Snooze ${snoozeMinutes}m", snoozePi)
                .addAction(0, "Dismiss", dismissPi)
            if (includeFullScreenIntent) {
                builder.setFullScreenIntent(fullScreenPi, true)
            }
            return builder.build()
        }

        fun createActionIntent(context: Context, action: String, reminderId: Long): Intent {
            return Intent(context, AlarmRingingService::class.java).apply {
                this.action = action
                putExtra(EXTRA_REMINDER_ID, reminderId)
            }
        }
    }
}

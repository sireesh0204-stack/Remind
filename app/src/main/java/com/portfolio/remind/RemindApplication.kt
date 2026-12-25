package com.portfolio.remind

import android.app.Application
import com.portfolio.remind.alarm.ReminderAlarmScheduler
import com.portfolio.remind.data.ReminderRepository
import com.portfolio.remind.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class RemindApplication : Application() {
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var reminderRepository: ReminderRepository
        private set

    lateinit var alarmScheduler: ReminderAlarmScheduler
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        reminderRepository = ReminderRepository(this)
        alarmScheduler = ReminderAlarmScheduler(this)
    }
}

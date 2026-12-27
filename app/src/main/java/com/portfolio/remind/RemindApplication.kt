package com.portfolio.remind

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.portfolio.remind.alarm.ReminderAlarmScheduler
import com.portfolio.remind.data.ReminderRepository
import com.portfolio.remind.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class RemindApplication : Application() {
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val resumedActivityCount = AtomicInteger(0)

    val isAppInForeground: Boolean
        get() = resumedActivityCount.get() > 0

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
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    resumedActivityCount.incrementAndGet()
                }

                override fun onActivityPaused(activity: Activity) {
                    resumedActivityCount.updateAndGet { (it - 1).coerceAtLeast(0) }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }
}

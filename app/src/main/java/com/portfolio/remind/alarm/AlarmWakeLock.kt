package com.portfolio.remind.alarm

import android.content.Context
import android.os.PowerManager

/**
 * Holds a short partial wakelock across the AlarmReceiver -> AlarmRingingService handoff
 * so the CPU does not sleep before foreground playback initializes.
 */
object AlarmWakeLock {

    private const val LOCK_TAG = "Remind:AlarmWakeLock"
    private const val TIMEOUT_MS = 15_000L

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context) {
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = wakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_TAG).apply {
            setReferenceCounted(false)
        }.also { wakeLock = it }
        runCatching { lock.acquire(TIMEOUT_MS) }
    }

    @Synchronized
    fun release() {
        val lock = wakeLock ?: return
        runCatching {
            if (lock.isHeld) lock.release()
        }
    }
}

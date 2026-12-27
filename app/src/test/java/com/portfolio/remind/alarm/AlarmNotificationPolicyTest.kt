package com.portfolio.remind.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmNotificationPolicyTest {

    @Test
    fun usesQuietChannelOnlyWhenAppForegroundInteractiveAndUnlocked() {
        assertTrue(
            AlarmRingingService.shouldUseQuietNotification(
                isAppInForeground = true,
                isInteractive = true,
                isKeyguardLocked = false,
            ),
        )
        assertFalse(
            AlarmRingingService.shouldUseQuietNotification(
                isAppInForeground = false,
                isInteractive = true,
                isKeyguardLocked = false,
            ),
        )
        assertFalse(
            AlarmRingingService.shouldUseQuietNotification(
                isAppInForeground = true,
                isInteractive = false,
                isKeyguardLocked = false,
            ),
        )
        assertFalse(
            AlarmRingingService.shouldUseQuietNotification(
                isAppInForeground = true,
                isInteractive = true,
                isKeyguardLocked = true,
            ),
        )
    }
}

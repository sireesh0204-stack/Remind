package com.portfolio.remind.ui

import com.portfolio.remind.ui.components.SwipeConfirmPhysics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeConfirmPhysicsTest {

    @Test
    fun shouldCommitRespectsProgressThreshold() {
        assertFalse(SwipeConfirmPhysics.shouldCommit(progress = 0.0f, velocityPxPerSec = 0f))
        assertFalse(SwipeConfirmPhysics.shouldCommit(progress = 0.79f, velocityPxPerSec = 0f))
        assertTrue(SwipeConfirmPhysics.shouldCommit(progress = 0.80f, velocityPxPerSec = 0f))
        assertTrue(SwipeConfirmPhysics.shouldCommit(progress = 1.0f, velocityPxPerSec = 0f))
    }

    @Test
    fun shouldCommitAllowsFastFlingPastMinimumProgress() {
        assertTrue(SwipeConfirmPhysics.shouldCommit(progress = 0.45f, velocityPxPerSec = 1_400f))
        assertTrue(SwipeConfirmPhysics.shouldCommit(progress = 0.62f, velocityPxPerSec = 2_200f))
        assertFalse(SwipeConfirmPhysics.shouldCommit(progress = 0.44f, velocityPxPerSec = 2_500f))
        assertFalse(SwipeConfirmPhysics.shouldCommit(progress = 0.60f, velocityPxPerSec = 800f))
        assertFalse(SwipeConfirmPhysics.shouldCommit(progress = 0.55f, velocityPxPerSec = -2_000f))
    }

    @Test
    fun clampOffsetAndNormalizedProgressHandleBoundsAndZeroWidth() {
        assertEquals(0f, SwipeConfirmPhysics.clampOffset(-25f, 300f), 0.001f)
        assertEquals(150f, SwipeConfirmPhysics.clampOffset(150f, 300f), 0.001f)
        assertEquals(300f, SwipeConfirmPhysics.clampOffset(450f, 300f), 0.001f)
        assertEquals(0f, SwipeConfirmPhysics.clampOffset(100f, 0f), 0.001f)
        assertEquals(0f, SwipeConfirmPhysics.clampOffset(100f, -10f), 0.001f)

        assertEquals(0f, SwipeConfirmPhysics.normalizedProgress(-10f, 200f), 0.001f)
        assertEquals(0.5f, SwipeConfirmPhysics.normalizedProgress(100f, 200f), 0.001f)
        assertEquals(1f, SwipeConfirmPhysics.normalizedProgress(250f, 200f), 0.001f)
        assertEquals(0f, SwipeConfirmPhysics.normalizedProgress(100f, 0f), 0.001f)
    }
}

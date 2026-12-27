package com.portfolio.remind.ui

import com.portfolio.remind.ui.components.Spatial3DMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class Spatial3DMathTest {

    @Test
    fun rotateXYZPreservesVectorLength() {
        val x = 0.6f
        val y = -0.8f
        val z = 1.2f
        val originalLen = sqrt(x * x + y * y + z * z)
        val rotated = Spatial3DMath.rotateXYZ(x, y, z, rx = 0.7f, ry = -1.1f, rz = 0.45f)
        val rotatedLen = sqrt(rotated.x * rotated.x + rotated.y * rotated.y + rotated.z * rotated.z)
        assertEquals(originalLen, rotatedLen, 1e-4f)
    }

    @Test
    fun projectPerspectiveForeshortensAndClampsNearPlane() {
        val near = Spatial3DMath.projectPerspective(
            x = 1f, y = 0f, z = 0.5f, focalLength = 200f, cameraZ = 3f, centerX = 500f, centerY = 500f,
        )
        val far = Spatial3DMath.projectPerspective(
            x = 1f, y = 0f, z = -0.5f, focalLength = 200f, cameraZ = 3f, centerX = 500f, centerY = 500f,
        )
        assertTrue(near.scale > far.scale)
        assertTrue(near.x > far.x)

        val clipped = Spatial3DMath.projectPerspective(
            x = 1f, y = 1f, z = 5f, focalLength = 200f, cameraZ = 3f, centerX = 500f, centerY = 500f,
        )
        assertFalse(clipped.x.isNaN())
        assertFalse(clipped.y.isNaN())
        assertFalse(clipped.scale.isInfinite())
    }

    @Test
    fun fibonacciSpherePointsHaveUnitRadius() {
        val pts = Spatial3DMath.fibonacciSpherePoints(96)
        assertEquals(96, pts.size)
        for (p in pts) {
            val len = sqrt(p.x * p.x + p.y * p.y + p.z * p.z)
            assertEquals(1f, len, 1e-4f)
        }
    }

    @Test
    fun clampTiltAndLowPassBehaveSmoothly() {
        assertEquals(-1f, Spatial3DMath.clampTilt(-9f, 4.5f), 1e-4f)
        assertEquals(0.5f, Spatial3DMath.clampTilt(2.25f, 4.5f), 1e-4f)
        assertEquals(1f, Spatial3DMath.clampTilt(12f, 4.5f), 1e-4f)

        val step1 = Spatial3DMath.lowPass(0f, 1f, 0.1f)
        assertEquals(0.1f, step1, 1e-4f)
        val step2 = Spatial3DMath.lowPass(step1, 1f, 0.1f)
        assertEquals(0.19f, step2, 1e-4f)
    }
}

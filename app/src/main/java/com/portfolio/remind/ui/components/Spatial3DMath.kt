package com.portfolio.remind.ui.components

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float,
)

data class ProjectedPoint(
    val x: Float,
    val y: Float,
    val scale: Float,
    val depth: Float,
)

object Spatial3DMath {
    private val GOLDEN_ANGLE = (PI * (3.0 - sqrt(5.0))).toFloat()

    fun rotateXYZ(
        x: Float,
        y: Float,
        z: Float,
        rx: Float,
        ry: Float,
        rz: Float = 0f,
    ): Vec3 {
        val cx = cos(rx)
        val sx = sin(rx)
        val y1 = y * cx - z * sx
        val z1 = y * sx + z * cx

        val cy = cos(ry)
        val sy = sin(ry)
        val x2 = x * cy + z1 * sy
        val z2 = -x * sy + z1 * cy

        if (rz == 0f) return Vec3(x2, y1, z2)

        val cz = cos(rz)
        val sz = sin(rz)
        val x3 = x2 * cz - y1 * sz
        val y3 = x2 * sz + y1 * cz
        return Vec3(x3, y3, z2)
    }

    fun projectPerspective(
        x: Float,
        y: Float,
        z: Float,
        focalLength: Float,
        cameraZ: Float,
        centerX: Float,
        centerY: Float,
    ): ProjectedPoint {
        val denom = (cameraZ - z).coerceAtLeast(0.15f)
        val scale = focalLength / denom
        return ProjectedPoint(
            x = centerX + x * scale,
            y = centerY + y * scale,
            scale = scale,
            depth = z,
        )
    }

    fun fibonacciSpherePoints(count: Int): Array<Vec3> {
        if (count <= 0) return emptyArray()
        return Array(count) { i ->
            val y = 1f - (i.toFloat() / (count - 1).coerceAtLeast(1).toFloat()) * 2f
            val r = sqrt((1f - y * y).coerceAtLeast(0f))
            val theta = GOLDEN_ANGLE * i
            Vec3(
                x = cos(theta) * r,
                y = y,
                z = sin(theta) * r,
            )
        }
    }

    fun clampTilt(raw: Float, maxRange: Float = 4.5f): Float {
        if (maxRange <= 0f) return 0f
        return (raw / maxRange).coerceIn(-1f, 1f)
    }

    fun lowPass(current: Float, target: Float, alpha: Float = 0.08f): Float {
        return current + (target - current) * alpha.coerceIn(0f, 1f)
    }
}

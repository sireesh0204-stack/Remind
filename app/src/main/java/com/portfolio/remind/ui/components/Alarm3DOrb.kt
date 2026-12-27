package com.portfolio.remind.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.remindColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class OrbitalRingDef(
    val tiltX: Float,
    val tiltZ: Float,
    val radius: Float,
    val speedMul: Float,
    val useAccent: Boolean,
)

@Composable
fun Alarm3DOrb(
    swipeProgress: Float,
    tilt: Tilt3D,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = remindColors()
    val containerSize = if (compact) 160.dp else 236.dp

    val timeState = remember { mutableFloatStateOf(0f) }
    val p = swipeProgress.coerceIn(0f, 1f)
    val confirmed = p >= SwipeConfirmPhysics.COMMIT_PROGRESS_THRESHOLD

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos == 0L) lastNanos = nanos
                val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = nanos
                val speed = 1f + p * 3.2f
                timeState.floatValue += dt * speed
            }
        }
    }

    val spherePoints = remember { Spatial3DMath.fibonacciSpherePoints(96) }
    val ringDefs = remember {
        arrayOf(
            OrbitalRingDef(tiltX = 1.05f, tiltZ = 0.25f, radius = 1.08f, speedMul = 1.0f, useAccent = false),
            OrbitalRingDef(tiltX = -0.82f, tiltZ = 0.78f, radius = 1.20f, speedMul = -0.78f, useAccent = true),
            OrbitalRingDef(tiltX = 0.36f, tiltZ = -1.12f, radius = 1.32f, speedMul = 0.56f, useAccent = false),
        )
    }
    val ringSteps = 48
    val ringBasePts = remember {
        Array(ringSteps) { i ->
            val a = (i.toFloat() / ringSteps.toFloat()) * (2.0 * PI).toFloat()
            Vec3(cos(a), 0f, sin(a))
        }
    }
    val reusablePath = remember { Path() }

    // Pre-allocated projected particle buffers (zero per-frame GC allocation)
    val projX = remember { FloatArray(spherePoints.size) }
    val projY = remember { FloatArray(spherePoints.size) }
    val projZ = remember { FloatArray(spherePoints.size) }

    val primaryColor = lerp(colors.primary, colors.success, p)
    val glowColor = lerp(colors.accentGlow, colors.success, p)
    val compressScale = if (p < 0.8f) {
        1f - p * 0.22f
    } else {
        0.824f + ((p - 0.8f) / 0.2f) * 0.28f
    }

    Box(
        modifier = modifier.size(containerSize),
        contentAlignment = Alignment.Center,
    ) {
        // Single depth-ordered 3D canvas: back particles -> luminous energy core -> 3 orbital rings -> front particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val t = timeState.floatValue
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val radiusScale = size.minDimension * 0.34f * compressScale
            val focal = radiusScale * 2.9f
            val camZ = 3.2f

            val rotY = t * 0.55f + tilt.roll * 0.72f
            val rotX = t * 0.22f - tilt.pitch * 0.64f

            // Outer ambient halo bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowColor.copy(alpha = 0.22f + p * 0.20f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = size.minDimension * 0.50f,
                ),
                radius = size.minDimension * 0.50f,
                center = Offset(cx, cy),
            )

            for (i in spherePoints.indices) {
                val v = spherePoints[i]
                val r = Spatial3DMath.rotateXYZ(v.x, v.y, v.z, rotX, rotY)
                val pp = Spatial3DMath.projectPerspective(r.x, r.y, r.z, focal, camZ, cx, cy)
                projX[i] = pp.x
                projY[i] = pp.y
                projZ[i] = pp.depth
            }

            // Back-hemisphere particles
            for (i in spherePoints.indices) {
                val z = projZ[i]
                if (z < 0f) {
                    val depthNorm = ((z + 1f) * 0.5f).coerceIn(0f, 1f)
                    val dotColor = if (i % 3 == 0) glowColor else primaryColor
                    drawCircle(
                        color = dotColor.copy(alpha = 0.14f + depthNorm * 0.28f),
                        radius = (1.1f + depthNorm * 1.5f).dp.toPx(),
                        center = Offset(projX[i], projY[i]),
                    )
                }
            }

            // Soft borderless luminous inner energy core (replaces solid circle & bell icon)
            val corePulse = 0.90f + 0.10f * sin(t * 2.1f)
            val coreRadius = radiusScale * 0.72f * corePulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f + p * 0.18f),
                        primaryColor.copy(alpha = 0.28f + p * 0.16f),
                        glowColor.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = coreRadius * 1.35f,
                ),
                radius = coreRadius * 1.35f,
                center = Offset(cx, cy),
            )

            // Three 3D-tilted gyroscopic orbital rings with traveling sparks
            for (ring in ringDefs) {
                drawOrbitalRing(
                    ring = ring,
                    basePts = ringBasePts,
                    t = t,
                    tilt = tilt,
                    radiusScale = radiusScale,
                    focal = focal,
                    camZ = camZ,
                    cx = cx,
                    cy = cy,
                    color = if (ring.useAccent) glowColor else primaryColor,
                    path = reusablePath,
                    energy = p,
                )
            }

            // Front-hemisphere luminous particles for unmistakable 3D volume
            for (i in spherePoints.indices) {
                val z = projZ[i]
                if (z >= 0f) {
                    val depthNorm = z.coerceIn(0f, 1f)
                    val dotColor = if (i % 4 == 0) Color.White else if (i % 2 == 0) glowColor else primaryColor
                    val radiusPx = (1.5f + depthNorm * 2.2f).dp.toPx()
                    drawCircle(
                        color = dotColor.copy(alpha = (0.34f + depthNorm * 0.58f).coerceIn(0f, 0.96f)),
                        radius = radiusPx,
                        center = Offset(projX[i], projY[i]),
                    )
                }
            }
        }

        // Clean borderless emerald check appears ONLY once dragged past the 80% dismiss threshold
        AnimatedVisibility(
            visible = confirmed,
            enter = fadeIn(tween(150)) + scaleIn(RemindMotion.tactilePressSpring(), initialScale = 0.55f),
            exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.55f),
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = colors.success,
                modifier = Modifier.size(if (compact) 38.dp else 52.dp),
            )
        }
    }
}

private fun DrawScope.drawOrbitalRing(
    ring: OrbitalRingDef,
    basePts: Array<Vec3>,
    t: Float,
    tilt: Tilt3D,
    radiusScale: Float,
    focal: Float,
    camZ: Float,
    cx: Float,
    cy: Float,
    color: Color,
    path: Path,
    energy: Float,
) {
    val rx = ring.tiltX + tilt.pitch * 0.45f
    val ry = t * ring.speedMul * 0.68f + tilt.roll * 0.65f
    val rz = ring.tiltZ

    path.reset()
    var sparkX = cx
    var sparkY = cy
    val sparkIdx = (((t * 10f * ring.speedMul).toInt() % basePts.size) + basePts.size) % basePts.size
    var first = true

    for (i in basePts.indices) {
        val bp = basePts[i]
        val rv = Spatial3DMath.rotateXYZ(bp.x * ring.radius, bp.y * ring.radius, bp.z * ring.radius, rx, ry, rz)
        val pp = Spatial3DMath.projectPerspective(
            rv.x * radiusScale / (focal / 3.0f),
            rv.y * radiusScale / (focal / 3.0f),
            rv.z * 0.95f,
            focal,
            camZ,
            cx,
            cy,
        )
        if (first) {
            path.moveTo(pp.x, pp.y)
            first = false
        } else {
            path.lineTo(pp.x, pp.y)
        }
        if (i == sparkIdx) {
            sparkX = pp.x
            sparkY = pp.y
        }
    }
    path.close()

    drawPath(
        path = path,
        color = color.copy(alpha = (0.34f + energy * 0.32f).coerceIn(0f, 0.78f)),
        style = Stroke(width = (1.6f + energy * 1.1f).dp.toPx(), cap = StrokeCap.Round),
    )

    // Glowing orbital spark traveling along the 3D ellipse
    drawCircle(
        color = color.copy(alpha = 0.36f),
        radius = 8.dp.toPx(),
        center = Offset(sparkX, sparkY),
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.95f),
        radius = 3.dp.toPx(),
        center = Offset(sparkX, sparkY),
    )
}

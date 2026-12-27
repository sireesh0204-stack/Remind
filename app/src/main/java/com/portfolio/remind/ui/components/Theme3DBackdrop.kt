package com.portfolio.remind.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.portfolio.remind.model.ThemeMode
import com.portfolio.remind.ui.theme.remindColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val DRIFT_AURORA_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float2 uTilt;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
    float2 p = uv - float2(0.5, 0.5);
    p += uTilt * float2(0.06, -0.05);

    float w1 = sin(p.x * 4.2 + uTime * 0.45 + cos(p.y * 3.1 - uTime * 0.30));
    float w2 = cos(p.y * 5.0 - uTime * 0.38 + sin(p.x * 3.6 + uTime * 0.25));
    float ribbon = smoothstep(-0.35, 0.85, (w1 + w2) * 0.5);
    float glow = smoothstep(0.15, 0.98, w1 * 0.5 + 0.5) * (1.0 - smoothstep(0.0, 0.92, length(p * float2(1.0, 1.25))));

    float3 espresso = float3(0.086, 0.074, 0.055);
    float3 olive = float3(0.180, 0.149, 0.098);
    float3 peach = float3(0.910, 0.616, 0.420);
    float3 terra = float3(0.788, 0.427, 0.294);

    float3 col = mix(espresso, olive, clamp(uv.y * 0.85 + ribbon * 0.28, 0.0, 1.0));
    col += peach * (glow * 0.28);
    col += terra * (pow(max(ribbon, 0.0), 3.0) * (1.0 - uv.y * 0.4) * 0.18);
    return half4(col, 1.0);
}
"""

private data class StarParticle(
    val xNorm: Float,
    val yNorm: Float,
    val speed: Float,
    val sizeDp: Float,
    val phase: Float,
)

private data class FloatingPrism(
    val cxNorm: Float,
    val cyNorm: Float,
    val radiusRatio: Float,
    val speedY: Float,
    val speedX: Float,
    val phase: Float,
    val isAmber: Boolean,
)

@Composable
fun Theme3DBackdrop(
    modifier: Modifier = Modifier,
    tilt: Tilt3D = Tilt3D(),
    breathing: Boolean = false,
    energyBoost: Float = 0f,
) {
    val colors = remindColors()
    val timeState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos == 0L) lastNanos = nanos
                val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = nanos
                val speed = 1f + energyBoost.coerceIn(0f, 1f) * 1.6f
                timeState.floatValue += dt * speed
            }
        }
    }

    val particles = remember {
        Array(24) { i ->
            val seed = (i * 1973 + 9277) % 1000 / 1000f
            val seed2 = (i * 3511 + 1237) % 1000 / 1000f
            StarParticle(
                xNorm = seed,
                yNorm = seed2,
                speed = 0.025f + (i % 5) * 0.012f,
                sizeDp = 1.4f + (i % 3) * 0.9f,
                phase = i * 0.9f,
            )
        }
    }

    val prisms = remember {
        arrayOf(
            FloatingPrism(0.84f, 0.14f, 0.13f, 0.34f, 0.22f, 0.2f, isAmber = false),
            FloatingPrism(0.14f, 0.28f, 0.09f, -0.28f, 0.31f, 1.4f, isAmber = true),
            FloatingPrism(0.88f, 0.56f, 0.11f, 0.22f, -0.26f, 2.7f, isAmber = true),
            FloatingPrism(0.18f, 0.72f, 0.14f, -0.31f, 0.19f, 3.8f, isAmber = false),
            FloatingPrism(0.55f, 0.10f, 0.08f, 0.25f, 0.36f, 4.9f, isAmber = false),
            FloatingPrism(0.68f, 0.84f, 0.10f, -0.24f, -0.29f, 5.6f, isAmber = false),
        )
    }

    val cubeVerts = remember {
        arrayOf(
            Vec3(-1f, -1f, -1f), Vec3(1f, -1f, -1f), Vec3(1f, 1f, -1f), Vec3(-1f, 1f, -1f),
            Vec3(-1f, -1f, 1f), Vec3(1f, -1f, 1f), Vec3(1f, 1f, 1f), Vec3(-1f, 1f, 1f),
        )
    }
    val cubeEdges = remember {
        intArrayOf(
            0, 1, 1, 2, 2, 3, 3, 0,
            4, 5, 5, 6, 6, 7, 7, 4,
            0, 4, 1, 5, 2, 6, 3, 7,
        )
    }

    // Reusable buffers for zero-allocation 3D wireframe terrain drawing
    val rows = 12
    val cols = 20
    val projX = remember { FloatArray(rows * cols) }
    val projY = remember { FloatArray(rows * cols) }
    val reusablePath = remember { Path() }
    val projectedCubeX = remember { FloatArray(8) }
    val projectedCubeY = remember { FloatArray(8) }

    val driftShaderState = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            DriftAgslShaderHolder.createOrNull()
        } else {
            null
        }
    }

    val theme = colors.resolvedTheme
    val isDark = colors.isDark
    val bgTop = colors.backgroundGradientTop
    val bgBottom = colors.backgroundGradientBottom
    val glowPrimary = colors.ambientGlowPrimary
    val glowSecondary = colors.ambientGlowSecondary
    val primary = colors.primary
    val accentGlow = colors.accentGlow

    Canvas(modifier = modifier.fillMaxSize()) {
        val t = timeState.floatValue
        val energy = energyBoost.coerceIn(0f, 1f)
        val breathBoost = if (breathing) 0.14f + sin(t * 1.4f) * 0.08f else 0f

        when (theme) {
            ThemeMode.DUNELIGHT -> {
                drawDunelight3D(
                    t = t,
                    tilt = tilt,
                    energy = energy + breathBoost,
                    bgTop = bgTop,
                    bgBottom = bgBottom,
                    glowPrimary = glowPrimary,
                    glowSecondary = glowSecondary,
                    rows = rows,
                    cols = cols,
                    projX = projX,
                    projY = projY,
                    path = reusablePath,
                    particles = particles,
                )
            }

            ThemeMode.DRIFT -> {
                val shaderDrawn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && driftShaderState != null) {
                    DriftAgslShaderHolder.draw(this, driftShaderState, t + energy * 1.5f, tilt)
                } else {
                    false
                }
                if (!shaderDrawn) {
                    drawDriftFallbackAurora(t, tilt, energy + breathBoost, bgTop, bgBottom, glowPrimary, glowSecondary, reusablePath)
                }
                drawWarmBokeh(t, tilt, glowPrimary, glowSecondary, particles, energy + breathBoost)
            }

            ThemeMode.HAVEN -> {
                drawHavenSpatialGlass(
                    t = t,
                    tilt = tilt,
                    energy = energy + breathBoost,
                    bgTop = bgTop,
                    bgBottom = bgBottom,
                    primary = primary,
                    glowSecondary = glowSecondary,
                    accentGlow = accentGlow,
                    rows = rows,
                    cols = cols,
                    projX = projX,
                    projY = projY,
                )
            }

            ThemeMode.NEXAR, ThemeMode.SYSTEM_ADAPTIVE -> {
                if (isDark) {
                    drawNexarNight3DGrid(
                        t = t,
                        tilt = tilt,
                        energy = energy + breathBoost,
                        bgTop = bgTop,
                        bgBottom = bgBottom,
                        primary = primary,
                        accentGlow = accentGlow,
                        rows = rows,
                        cols = cols,
                        projX = projX,
                        projY = projY,
                        particles = particles,
                    )
                } else {
                    drawNexarDaylightPrisms(
                        t = t,
                        tilt = tilt,
                        energy = energy,
                        bgTop = bgTop,
                        bgBottom = bgBottom,
                        glowPrimary = glowPrimary,
                        glowSecondary = glowSecondary,
                        prisms = prisms,
                        cubeVerts = cubeVerts,
                        cubeEdges = cubeEdges,
                        outX = projectedCubeX,
                        outY = projectedCubeY,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDunelight3D(
    t: Float,
    tilt: Tilt3D,
    energy: Float,
    bgTop: Color,
    bgBottom: Color,
    glowPrimary: Color,
    glowSecondary: Color,
    rows: Int,
    cols: Int,
    projX: FloatArray,
    projY: FloatArray,
    path: Path,
    particles: Array<StarParticle>,
) {
    drawRect(brush = Brush.verticalGradient(listOf(bgTop, bgBottom)))

    val w = size.width
    val h = size.height
    val horizonY = h * (0.44f - tilt.pitch * 0.045f)
    val glowAlpha = (0.28f + energy * 0.22f).coerceIn(0.15f, 0.56f)

    // Luminous horizon nebula bloom
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowPrimary.copy(alpha = glowAlpha), glowSecondary.copy(alpha = glowAlpha * 0.45f), Color.Transparent),
            center = Offset(w * (0.5f + tilt.roll * 0.14f), horizonY + h * 0.06f),
            radius = w * 0.92f,
        ),
        radius = w * 0.92f,
        center = Offset(w * (0.5f + tilt.roll * 0.14f), horizonY + h * 0.06f),
    )

    // Project 3D undulating wireframe dunes
    val focal = w * 0.95f
    val camZ = 2.6f
    val centerX = w * 0.5f + tilt.roll * w * 0.08f
    val amp = 0.24f + energy * 0.10f

    for (r in 0 until rows) {
        val rz = r.toFloat() / (rows - 1).toFloat() // 0 = far, 1 = near
        val zWorld = -2.2f + rz * 3.8f
        for (c in 0 until cols) {
            val rx = c.toFloat() / (cols - 1).toFloat() - 0.5f
            val xWorld = rx * 4.6f
            val wave = sin(xWorld * 1.45f + t * 1.05f) * cos(zWorld * 1.15f - t * 0.65f) * amp +
                sin(xWorld * 0.8f - zWorld * 0.9f + t * 0.55f) * (amp * 0.45f)
            val yWorld = 1.18f - wave - tilt.pitch * 0.12f
            val p = Spatial3DMath.projectPerspective(xWorld, yWorld, zWorld, focal, camZ, centerX, horizonY)
            val idx = r * cols + c
            projX[idx] = p.x
            projY[idx] = p.y
        }
    }

    // Horizontal contour ridges (bright magenta-violet near foreground, fading into void)
    val ridgeStroke = 1.15.dp.toPx()
    for (r in 0 until rows) {
        val depthRatio = r.toFloat() / (rows - 1).toFloat()
        val alpha = (0.10f + depthRatio * 0.52f + energy * 0.14f).coerceIn(0f, 0.82f)
        val lineColor = if (r % 2 == 0) glowPrimary.copy(alpha = alpha) else glowSecondary.copy(alpha = alpha * 0.9f)
        path.reset()
        path.moveTo(projX[r * cols], projY[r * cols])
        for (c in 1 until cols) {
            path.lineTo(projX[r * cols + c], projY[r * cols + c])
        }
        drawPath(path = path, color = lineColor, style = Stroke(width = ridgeStroke * (0.65f + depthRatio * 0.7f), cap = StrokeCap.Round))
    }

    // Receding longitudinal grid ribs
    val colStroke = 0.85.dp.toPx()
    for (c in 0 until cols step 2) {
        path.reset()
        path.moveTo(projX[c], projY[c])
        for (r in 1 until rows) {
            path.lineTo(projX[r * cols + c], projY[r * cols + c])
        }
        drawPath(
            path = path,
            color = glowSecondary.copy(alpha = (0.20f + energy * 0.12f).coerceIn(0f, 0.45f)),
            style = Stroke(width = colStroke),
        )
    }

    // Rising horizon stardust particles
    for (p in particles) {
        val py = ((p.yNorm - t * p.speed) % 1f + 1f) % 1f
        val px = ((p.xNorm + tilt.roll * 0.06f * (0.4f + p.speed * 10f)) % 1f + 1f) % 1f
        val twinkle = 0.45f + 0.55f * sin(t * 2.2f + p.phase)
        val alpha = (twinkle * (0.18f + (1f - py) * 0.38f) * (1f + energy * 0.4f)).coerceIn(0f, 0.85f)
        drawCircle(
            color = if (p.phase.toInt() % 2 == 0) glowPrimary.copy(alpha = alpha) else Color.White.copy(alpha = alpha * 0.8f),
            radius = p.sizeDp.dp.toPx(),
            center = Offset(px * w, py * h * 0.88f),
        )
    }
}

private fun DrawScope.drawDriftFallbackAurora(
    t: Float,
    tilt: Tilt3D,
    energy: Float,
    bgTop: Color,
    bgBottom: Color,
    glowPrimary: Color,
    glowSecondary: Color,
    path: Path,
) {
    drawRect(brush = Brush.verticalGradient(listOf(bgTop, bgBottom)))
    val w = size.width
    val h = size.height
    for (band in 0 until 4) {
        val baseY = h * (0.22f + band * 0.19f - tilt.pitch * 0.04f)
        path.reset()
        path.moveTo(0f, baseY)
        val steps = 24
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            val x = f * w
            val y = baseY + sin(f * 3.8f + t * (0.55f + band * 0.12f) + band * 1.1f) * h * 0.065f
            path.lineTo(x, y)
        }
        path.lineTo(w, h)
        path.lineTo(0f, h)
        path.close()
        val c = if (band % 2 == 0) glowPrimary else glowSecondary
        drawPath(path = path, color = c.copy(alpha = (0.07f + energy * 0.05f).coerceIn(0f, 0.18f)))
    }
}

private fun DrawScope.drawWarmBokeh(
    t: Float,
    tilt: Tilt3D,
    glowPrimary: Color,
    glowSecondary: Color,
    particles: Array<StarParticle>,
    energy: Float,
) {
    val w = size.width
    val h = size.height
    for (i in 0 until 14) {
        val p = particles[i]
        val x = ((p.xNorm + sin(t * 0.25f + p.phase) * 0.04f + tilt.roll * 0.07f) % 1f + 1f) % 1f
        val y = ((p.yNorm - t * p.speed * 0.4f - tilt.pitch * 0.05f) % 1f + 1f) % 1f
        val radius = (18f + (i % 4) * 16f).dp.toPx()
        val color = if (i % 2 == 0) glowPrimary else glowSecondary
        val alpha = ((0.06f + (sin(t + p.phase) * 0.025f)) * (1f + energy * 0.5f)).coerceIn(0.02f, 0.16f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                center = Offset(x * w, y * h),
                radius = radius,
            ),
            radius = radius,
            center = Offset(x * w, y * h),
        )
    }
}

private fun DrawScope.drawHavenSpatialGlass(
    t: Float,
    tilt: Tilt3D,
    energy: Float,
    bgTop: Color,
    bgBottom: Color,
    primary: Color,
    glowSecondary: Color,
    accentGlow: Color,
    rows: Int,
    cols: Int,
    projX: FloatArray,
    projY: FloatArray,
) {
    drawRect(brush = Brush.verticalGradient(listOf(bgTop, bgBottom)))
    val w = size.width
    val h = size.height

    // Sweeping volumetric mint-lime light caustics reacting to tilt
    val beamShift = sin(t * 0.45f) * w * 0.14f + tilt.roll * w * 0.18f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowSecondary.copy(alpha = 0.20f + energy * 0.14f), Color.Transparent),
            center = Offset(w * 0.85f + beamShift, h * (0.14f - tilt.pitch * 0.06f)),
            radius = w * 0.85f,
        ),
        radius = w * 0.85f,
        center = Offset(w * 0.85f + beamShift, h * (0.14f - tilt.pitch * 0.06f)),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accentGlow.copy(alpha = 0.18f + energy * 0.16f), Color.Transparent),
            center = Offset(w * 0.15f - beamShift * 0.6f, h * 0.78f),
            radius = w * 0.80f,
        ),
        radius = w * 0.80f,
        center = Offset(w * 0.15f - beamShift * 0.6f, h * 0.78f),
    )

    // Subtle 3D tilted spatial glass grid floor
    val focal = w * 0.90f
    val camZ = 2.5f
    val horizonY = h * (0.50f - tilt.pitch * 0.04f)
    val centerX = w * 0.5f + tilt.roll * w * 0.06f
    val zScroll = (t * 0.55f) % 1f

    val gRows = 8.coerceAtMost(rows)
    val gCols = 10.coerceAtMost(cols)
    for (r in 0 until gRows) {
        val rz = (r + zScroll) / gRows.toFloat()
        val zWorld = -2.0f + rz * 3.4f
        for (c in 0 until gCols) {
            val rx = c.toFloat() / (gCols - 1).toFloat() - 0.5f
            val p = Spatial3DMath.projectPerspective(rx * 4.4f, 1.35f, zWorld, focal, camZ, centerX, horizonY)
            projX[r * gCols + c] = p.x
            projY[r * gCols + c] = p.y
        }
    }
    val stroke = 0.9.dp.toPx()
    for (r in 0 until gRows) {
        val a = (0.04f + (r.toFloat() / gRows) * 0.20f + energy * 0.12f).coerceIn(0f, 0.42f)
        drawLine(
            color = primary.copy(alpha = a),
            start = Offset(projX[r * gCols], projY[r * gCols]),
            end = Offset(projX[r * gCols + gCols - 1], projY[r * gCols + gCols - 1]),
            strokeWidth = stroke,
        )
    }
    for (c in 0 until gCols) {
        drawLine(
            color = primary.copy(alpha = (0.10f + energy * 0.08f).coerceIn(0f, 0.28f)),
            start = Offset(projX[c], projY[c]),
            end = Offset(projX[(gRows - 1) * gCols + c], projY[(gRows - 1) * gCols + c]),
            strokeWidth = stroke,
        )
    }

    // Subtle upper spatial glass rings
    val ringCx = w * (0.86f + tilt.roll * 0.04f)
    val ringCy = h * (0.16f - tilt.pitch * 0.03f)
    drawCircle(
        color = glowSecondary.copy(alpha = 0.18f),
        radius = w * 0.22f,
        center = Offset(ringCx, ringCy),
        style = Stroke(width = 1.dp.toPx()),
    )
    drawCircle(
        color = primary.copy(alpha = 0.14f),
        radius = w * 0.34f,
        center = Offset(ringCx, ringCy),
        style = Stroke(width = 0.8.dp.toPx()),
    )
}

private fun DrawScope.drawNexarNight3DGrid(
    t: Float,
    tilt: Tilt3D,
    energy: Float,
    bgTop: Color,
    bgBottom: Color,
    primary: Color,
    accentGlow: Color,
    rows: Int,
    cols: Int,
    projX: FloatArray,
    projY: FloatArray,
    particles: Array<StarParticle>,
) {
    drawRect(brush = Brush.verticalGradient(listOf(bgTop, bgBottom)))
    val w = size.width
    val h = size.height
    val horizonY = h * (0.48f - tilt.pitch * 0.04f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accentGlow.copy(alpha = 0.26f + energy * 0.2f), Color.Transparent),
            center = Offset(w * 0.5f, horizonY),
            radius = w * 0.9f,
        ),
        radius = w * 0.9f,
        center = Offset(w * 0.5f, horizonY),
    )

    val focal = w * 0.92f
    val camZ = 2.6f
    val centerX = w * 0.5f + tilt.roll * w * 0.08f
    val zScroll = (t * 0.85f) % 1f
    val gRows = 10.coerceAtMost(rows)
    val gCols = 14.coerceAtMost(cols)
    for (r in 0 until gRows) {
        val rz = (r + zScroll) / gRows.toFloat()
        val zWorld = -2.2f + rz * 3.8f
        for (c in 0 until gCols) {
            val rx = c.toFloat() / (gCols - 1).toFloat() - 0.5f
            val p = Spatial3DMath.projectPerspective(rx * 5.0f, 1.25f, zWorld, focal, camZ, centerX, horizonY)
            projX[r * gCols + c] = p.x
            projY[r * gCols + c] = p.y
        }
    }
    for (r in 0 until gRows) {
        val a = (0.08f + (r.toFloat() / gRows) * 0.42f + energy * 0.16f).coerceIn(0f, 0.72f)
        drawLine(
            color = primary.copy(alpha = a),
            start = Offset(projX[r * gCols], projY[r * gCols]),
            end = Offset(projX[r * gCols + gCols - 1], projY[r * gCols + gCols - 1]),
            strokeWidth = 1.1.dp.toPx(),
        )
    }
    for (c in 0 until gCols) {
        drawLine(
            color = accentGlow.copy(alpha = (0.20f + energy * 0.14f).coerceIn(0f, 0.48f)),
            start = Offset(projX[c], projY[c]),
            end = Offset(projX[(gRows - 1) * gCols + c], projY[(gRows - 1) * gCols + c]),
            strokeWidth = 0.9.dp.toPx(),
        )
    }
    for (p in particles) {
        val py = ((p.yNorm - t * p.speed) % 1f + 1f) % 1f
        val twinkle = 0.4f + 0.6f * sin(t * 2.1f + p.phase)
        drawCircle(
            color = accentGlow.copy(alpha = (twinkle * 0.45f).coerceIn(0f, 0.7f)),
            radius = p.sizeDp.dp.toPx(),
            center = Offset(p.xNorm * w, py * h * 0.85f),
        )
    }
}

private fun DrawScope.drawNexarDaylightPrisms(
    t: Float,
    tilt: Tilt3D,
    energy: Float,
    bgTop: Color,
    bgBottom: Color,
    glowPrimary: Color,
    glowSecondary: Color,
    prisms: Array<FloatingPrism>,
    cubeVerts: Array<Vec3>,
    cubeEdges: IntArray,
    outX: FloatArray,
    outY: FloatArray,
) {
    drawRect(brush = Brush.verticalGradient(listOf(bgTop, bgBottom)))
    val w = size.width
    val h = size.height

    // Airy sky & sunlit amber ambient glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowPrimary.copy(alpha = 0.24f), Color.Transparent),
            center = Offset(w * (0.85f + tilt.roll * 0.08f), h * 0.12f),
            radius = w * 0.85f,
        ),
        radius = w * 0.85f,
        center = Offset(w * (0.85f + tilt.roll * 0.08f), h * 0.12f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowSecondary.copy(alpha = 0.20f), Color.Transparent),
            center = Offset(w * (0.14f - tilt.roll * 0.06f), h * 0.82f),
            radius = w * 0.72f,
        ),
        radius = w * 0.72f,
        center = Offset(w * (0.14f - tilt.roll * 0.06f), h * 0.82f),
    )

    // 6 slow-tumbling 3D wireframe glass prisms
    val strokePx = 1.25.dp.toPx()
    for (prism in prisms) {
        val cx = w * prism.cxNorm + tilt.roll * w * (0.04f + prism.radiusRatio * 0.25f)
        val cy = h * prism.cyNorm + sin(t * 0.65f + prism.phase) * 14.dp.toPx() - tilt.pitch * h * 0.04f
        val scale = w * prism.radiusRatio
        val rx = t * prism.speedX + prism.phase + tilt.pitch * 0.5f
        val ry = t * prism.speedY + prism.phase * 0.6f + tilt.roll * 0.6f

        for (i in 0 until 8) {
            val v = cubeVerts[i]
            val r = Spatial3DMath.rotateXYZ(v.x, v.y, v.z, rx, ry, prism.phase * 0.2f)
            val p = Spatial3DMath.projectPerspective(r.x, r.y, r.z, focalLength = scale * 2.2f, cameraZ = 4.2f, centerX = cx, centerY = cy)
            outX[i] = p.x
            outY[i] = p.y
        }

        val edgeColor = if (prism.isAmber) {
            Color(0xFFD97706).copy(alpha = (0.20f + energy * 0.1f).coerceIn(0f, 0.38f))
        } else {
            Color(0xFF1D4ED8).copy(alpha = (0.20f + energy * 0.12f).coerceIn(0f, 0.42f))
        }

        var e = 0
        while (e < cubeEdges.size) {
            val a = cubeEdges[e]
            val b = cubeEdges[e + 1]
            drawLine(
                color = edgeColor,
                start = Offset(outX[a], outY[a]),
                end = Offset(outX[b], outY[b]),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            e += 2
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object DriftAgslShaderHolder {
    class Handle(val shader: RuntimeShader, val brush: ShaderBrush)

    fun createOrNull(): Handle? = runCatching {
        val shader = RuntimeShader(DRIFT_AURORA_AGSL)
        Handle(shader, ShaderBrush(shader))
    }.getOrNull()

    fun draw(scope: DrawScope, handle: Handle, t: Float, tilt: Tilt3D): Boolean = runCatching {
        handle.shader.setFloatUniform("uResolution", scope.size.width.coerceAtLeast(1f), scope.size.height.coerceAtLeast(1f))
        handle.shader.setFloatUniform("uTime", t)
        handle.shader.setFloatUniform("uTilt", tilt.roll, tilt.pitch)
        scope.drawRect(brush = handle.brush)
        true
    }.getOrDefault(false)
}

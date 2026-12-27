package com.portfolio.remind.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.portfolio.remind.ui.theme.remindColors
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AetherVoiceWaveform(
    rmsLevel: Float,
    modifier: Modifier = Modifier,
) {
    val colors = remindColors()
    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0.34f, 1.0f),
        animationSpec = tween(durationMillis = 80),
        label = "aetherRms",
    )

    val inf = rememberInfiniteTransition(label = "aetherPhase")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavePhase",
    )

    val layerCount = 7
    val paths = remember { Array(layerCount) { Path() } }
    val primary = colors.primary
    val glow = colors.accentGlow

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp),
    ) {
        val w = size.width
        val h = size.height
        val brush = Brush.horizontalGradient(
            colors = listOf(
                primary.copy(alpha = 0.14f),
                primary,
                glow,
                primary,
                primary.copy(alpha = 0.14f),
            ),
            startX = 0f,
            endX = w,
        )

        val steps = 36
        // Draw back-to-front so foreground wave crest sits cleanly on top in 3D space
        for (layer in layerCount - 1 downTo 0) {
            val zNorm = layer.toFloat() / (layerCount - 1).toFloat() // 0 = front, 1 = deep horizon
            val perspectiveScale = 1f - zNorm * 0.44f
            val rowWidth = w * perspectiveScale
            val leftOffset = (w - rowWidth) * 0.5f
            val baseY = h * (0.72f - zNorm * 0.48f)
            val amp = h * 0.24f * smoothedRms * (1f - zNorm * 0.50f)
            val layerPhase = phase * (1f + zNorm * 0.15f) - zNorm * 1.1f
            val freq = 2.0f + (layer % 3) * 0.35f

            val path = paths[layer]
            path.reset()
            var prevX = leftOffset
            var prevY = baseY
            path.moveTo(prevX, prevY)

            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
                val x = leftOffset + t * rowWidth
                val env = sin(t * PI).toFloat()
                val envelope = env * env
                val y = baseY + sin(t * 2f * PI.toFloat() * freq + layerPhase) * amp * envelope
                val midX = (prevX + x) * 0.5f
                path.cubicTo(midX, prevY, midX, y, x, y)
                prevX = x
                prevY = y
            }

            val alpha = (0.96f - zNorm * 0.74f).coerceIn(0.14f, 0.96f)
            val strokePx = (3.0f - zNorm * 1.8f).dp.toPx()
            drawPath(
                path = path,
                brush = brush,
                alpha = alpha,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            // Futuristic spatial dots along front 2 acoustic crests
            if (layer <= 1) {
                val dotStep = 4
                for (i in dotStep until steps step dotStep) {
                    val t = i.toFloat() / steps.toFloat()
                    val x = leftOffset + t * rowWidth
                    val env = sin(t * PI).toFloat()
                    val y = baseY + sin(t * 2f * PI.toFloat() * freq + layerPhase) * amp * (env * env)
                    drawCircle(
                        color = if (layer == 0) Color.White.copy(alpha = 0.85f) else glow.copy(alpha = 0.55f),
                        radius = (if (layer == 0) 2.2f else 1.5f).dp.toPx(),
                        center = Offset(x, y),
                    )
                }
            }
        }
    }
}

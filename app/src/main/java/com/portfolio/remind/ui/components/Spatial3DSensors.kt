package com.portfolio.remind.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class Tilt3D(
    val pitch: Float = 0f,
    val roll: Float = 0f,
)

@Composable
fun rememberGyroTilt(enabled: Boolean = true): State<Tilt3D> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var sensorPitch by remember { mutableFloatStateOf(0f) }
    var sensorRoll by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, lifecycleOwner, enabled) {
        if (!enabled) {
            return@DisposableEffect onDispose {}
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var initialized = false
        var baseX = 0f
        var baseY = 0f
        var smoothPitch = 0f
        var smoothRoll = 0f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                if (!initialized) {
                    baseX = x
                    baseY = y
                    initialized = true
                } else {
                    // Gently adapt neutral holding posture so any phone angle stays centered
                    baseX = Spatial3DMath.lowPass(baseX, x, 0.004f)
                    baseY = Spatial3DMath.lowPass(baseY, y, 0.004f)
                }
                val targetRoll = Spatial3DMath.clampTilt(-(x - baseX), 4.2f)
                val targetPitch = Spatial3DMath.clampTilt(y - baseY, 4.2f)
                smoothRoll = Spatial3DMath.lowPass(smoothRoll, targetRoll, 0.09f)
                smoothPitch = Spatial3DMath.lowPass(smoothPitch, targetPitch, 0.09f)
                sensorRoll = smoothRoll
                sensorPitch = smoothPitch
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        var registered = false
        fun register() {
            if (!registered) {
                runCatching {
                    sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                    registered = true
                }
            }
        }

        fun unregister() {
            if (registered) {
                runCatching { sensorManager.unregisterListener(listener) }
                registered = false
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    // Subtle living float when resting flat on a desk or emulator
    val inf = rememberInfiniteTransition(label = "ambientTiltFloat")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "tiltFloatPhase",
    )

    return remember {
        derivedStateOf {
            val mag = abs(sensorPitch) + abs(sensorRoll)
            val ambientWeight = (1f - mag * 2.2f).coerceIn(0.15f, 1f)
            val pitch = (sensorPitch + sin(phase) * 0.16f * ambientWeight).coerceIn(-1f, 1f)
            val roll = (sensorRoll + cos(phase * 0.85f) * 0.18f * ambientWeight).coerceIn(-1f, 1f)
            Tilt3D(pitch = pitch, roll = roll)
        }
    }
}

fun Modifier.spatial3DTilt(
    tilt: Tilt3D,
    shape: Shape = RectangleShape,
    maxDegrees: Float = 6.0f,
    sheenColor: Color = Color.White,
    sheenAlpha: Float = 0.14f,
): Modifier = this
    .graphicsLayer {
        rotationX = -tilt.pitch * maxDegrees
        rotationY = tilt.roll * maxDegrees
        cameraDistance = 14f * density
    }
    .drawWithContent {
        drawContent()
        if (sheenAlpha > 0.005f) {
            val cx = size.width * (0.5f + tilt.roll * 0.42f)
            val cy = size.height * (0.28f - tilt.pitch * 0.34f)
            val span = size.maxDimension * 0.92f
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(
                outline = outline,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        sheenColor.copy(alpha = sheenAlpha),
                        Color.Transparent,
                    ),
                    start = Offset(cx - span * 0.55f, cy - span * 0.45f),
                    end = Offset(cx + span * 0.55f, cy + span * 0.45f),
                ),
            )
        }
    }

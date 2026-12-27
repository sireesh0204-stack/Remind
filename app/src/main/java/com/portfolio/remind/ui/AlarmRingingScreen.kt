package com.portfolio.remind.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.ui.components.Alarm3DOrb
import com.portfolio.remind.ui.components.AmbientBackdrop
import com.portfolio.remind.ui.components.KineticRollingText
import com.portfolio.remind.ui.components.SpecularSurface
import com.portfolio.remind.ui.components.SwipeToDismissTrack
import com.portfolio.remind.ui.components.TactilePillButton
import com.portfolio.remind.ui.components.rememberGyroTilt
import com.portfolio.remind.ui.components.spatial3DTilt
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.RemindTextStyles
import com.portfolio.remind.ui.theme.remindColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AlarmRingingScreen(
    clockText: String,
    reminderText: String,
    ringtoneTitle: String,
    silentBypassActive: Boolean,
    snoozeMinutes: Int,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Require an explicit Snooze or Swipe-to-Dismiss so Back / edge-swipe never leaves the service ringing headless.
    BackHandler(enabled = true) { }

    val colors = remindColors()
    val tilt by rememberGyroTilt()
    var swipeProgress by remember { mutableFloatStateOf(0f) }

    val transition = rememberInfiniteTransition(label = "alarmDot")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "liveDot",
    )

    // Staggered GPU entrance reveal
    val topReveal = remember { Animatable(0f) }
    val midReveal = remember { Animatable(0f) }
    val bottomReveal = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            topReveal.animateTo(1f, tween(340, easing = RemindMotion.aquamorphicEasing))
        }
        launch {
            delay(70L)
            midReveal.animateTo(1f, tween(420, easing = RemindMotion.aquamorphicEasing))
        }
        launch {
            delay(130L)
            bottomReveal.animateTo(1f, tween(420, easing = RemindMotion.aquamorphicEasing))
        }
    }

    AmbientBackdrop(
        modifier = Modifier.fillMaxSize(),
        breathing = true,
        tilt = tilt,
        energyBoost = swipeProgress,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .windowInsetsPadding(WindowInsets.displayCutout),
        ) {
            val compactHeight = maxHeight < 580.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = if (compactHeight) 16.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top Zone: live status pill + 3D kinetic rolling clock
                Column(
                    modifier = Modifier.graphicsLayer {
                        alpha = topReveal.value
                        translationY = (1f - topReveal.value) * 18f
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compactHeight) 8.dp else 12.dp),
                ) {
                    SpecularSurface(
                        shape = RoundedCornerShape(999.dp),
                        containerColor = colors.surfaceCard.copy(alpha = 0.85f),
                        borderAccent = colors.primary.copy(alpha = 0.45f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .graphicsLayer { alpha = dotAlpha }
                                    .clip(CircleShape)
                                    .background(colors.accentGlow),
                            )
                            Text(
                                text = "REMINDER ALARM",
                                style = RemindTextStyles.hudLabel,
                                color = colors.primary,
                                maxLines = 1,
                            )
                        }
                    }

                    KineticRollingText(
                        text = clockText,
                        style = if (compactHeight) RemindTextStyles.heroClockCompact else RemindTextStyles.heroClock,
                        color = colors.onSurface,
                    )
                }

                Spacer(Modifier.height(if (compactHeight) 14.dp else 20.dp))

                // Middle Zone: finger-coupled 3D gyroscopic particle/orbital alarm orb + reminder text
                Column(
                    modifier = Modifier.graphicsLayer {
                        alpha = midReveal.value
                        translationY = (1f - midReveal.value) * 26f
                        val s = 0.94f + midReveal.value * 0.06f
                        scaleX = s
                        scaleY = s
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compactHeight) 12.dp else 18.dp),
                ) {
                    Alarm3DOrb(
                        swipeProgress = swipeProgress,
                        tilt = tilt,
                        compact = compactHeight,
                    )

                    Text(
                        text = reminderText,
                        fontSize = if (compactHeight) 22.sp else 28.sp,
                        lineHeight = if (compactHeight) 28.sp else 35.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )

                    SpecularSurface(
                        shape = RoundedCornerShape(999.dp),
                        containerColor = colors.surfaceCard.copy(alpha = 0.85f),
                        borderAccent = if (silentBypassActive) colors.success.copy(alpha = 0.45f) else null,
                    ) {
                        Text(
                            text = if (silentBypassActive) "$ringtoneTitle · Silent Bypass" else ringtoneTitle,
                            style = RemindTextStyles.monoTelemetry,
                            color = if (silentBypassActive) colors.success else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }

                Spacer(Modifier.height(if (compactHeight) 16.dp else 24.dp))

                // Bottom Thumb Zone: 3D-tilting Snooze pill + Swipe-to-Dismiss rail
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = bottomReveal.value
                            translationY = (1f - bottomReveal.value) * 32f
                        },
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TactilePillButton(
                        onClick = onSnooze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .spatial3DTilt(
                                tilt = tilt,
                                shape = RoundedCornerShape(24.dp),
                                maxDegrees = 4f,
                                sheenColor = colors.specularHighlight,
                                sheenAlpha = 0.12f,
                            ),
                        minHeight = 64.dp,
                        cornerRadius = 24.dp,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Snooze,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Snooze $snoozeMinutes min",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    SwipeToDismissTrack(
                        onDismiss = onDismiss,
                        onProgressChanged = { swipeProgress = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

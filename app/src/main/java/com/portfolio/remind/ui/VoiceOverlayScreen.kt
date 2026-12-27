package com.portfolio.remind.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.ui.components.AetherVoiceWaveform
import com.portfolio.remind.ui.components.SpecularSurface
import com.portfolio.remind.ui.components.TactilePillButton
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.RemindTextStyles
import com.portfolio.remind.ui.theme.remindColors
import com.portfolio.remind.ui.theme.tabularNums

sealed interface VoiceOverlayState {
    data object RequestingPermission : VoiceOverlayState
    data class Listening(
        val modeLabel: String,
        val partialText: String,
        val rmsLevel: Float,
        val isCloudWavMode: Boolean,
    ) : VoiceOverlayState

    data class Processing(
        val modeLabel: String,
        val transcript: String,
    ) : VoiceOverlayState

    data class Confirmed(
        val cleanText: String,
        val triggerAtMillis: Long,
        val note: String? = null,
        val recurrenceBadge: String? = null,
    ) : VoiceOverlayState

    data class NoteConfirmed(
        val cleanText: String,
        val note: String? = null,
    ) : VoiceOverlayState

    data class MissingTime(
        val reminderId: Long,
        val cleanText: String,
        val note: String? = null,
        val recurrenceBadge: String? = null,
    ) : VoiceOverlayState

    data class Error(
        val message: String,
    ) : VoiceOverlayState
}

private enum class VoiceStateKind {
    REQUESTING_PERMISSION,
    LISTENING,
    PROCESSING,
    CONFIRMED,
    NOTE_CONFIRMED,
    MISSING_TIME,
    ERROR,
}

private fun VoiceOverlayState.kind(): VoiceStateKind = when (this) {
    VoiceOverlayState.RequestingPermission -> VoiceStateKind.REQUESTING_PERMISSION
    is VoiceOverlayState.Listening -> VoiceStateKind.LISTENING
    is VoiceOverlayState.Processing -> VoiceStateKind.PROCESSING
    is VoiceOverlayState.Confirmed -> VoiceStateKind.CONFIRMED
    is VoiceOverlayState.NoteConfirmed -> VoiceStateKind.NOTE_CONFIRMED
    is VoiceOverlayState.MissingTime -> VoiceStateKind.MISSING_TIME
    is VoiceOverlayState.Error -> VoiceStateKind.ERROR
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceOverlayScreen(
    state: VoiceOverlayState,
    onStopAndSave: () -> Unit,
    onRetry: () -> Unit,
    onQuickAssignTime: (reminderId: Long, triggerAtMillis: Long) -> Unit,
    onPickCustomTime: (reminderId: Long) -> Unit,
    onSaveAsNote: (reminderId: Long) -> Unit = {},
    onDiscardDraft: (reminderId: Long) -> Unit = {},
    onClose: () -> Unit,
) {
    val colors = remindColors()
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val canDismissOnScrim = state is VoiceOverlayState.RequestingPermission ||
        state is VoiceOverlayState.MissingTime ||
        state is VoiceOverlayState.Error
    val scrimInteractionSource = remember { MutableInteractionSource() }

    // Prevent losing save confirmation while transcription/rewrite is committing.
    BackHandler(enabled = state is VoiceOverlayState.Processing) { }

    // Critically damped sheet entrance glide
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 420f))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Sibling scrim keeps TalkBack from merging card content into an onClose action.
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(
                    if (canDismissOnScrim) {
                        Modifier.clickable(
                            interactionSource = scrimInteractionSource,
                            indication = null,
                            onClickLabel = "Close",
                            onClick = onClose,
                        )
                    } else {
                        Modifier
                    },
                ),
        )

        SpecularSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .graphicsLayer {
                    val p = entrance.value
                    translationY = (1f - p) * 140f
                    val scale = 0.96f + p * 0.04f
                    scaleX = scale
                    scaleY = scale
                    alpha = p.coerceIn(0f, 1f)
                }
                .animateContentSize(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 480f),
                ),
            shape = RoundedCornerShape(32.dp),
            containerColor = colors.surfaceElevated,
            borderAccent = if (state is VoiceOverlayState.MissingTime) colors.primary.copy(alpha = 0.72f) else null,
            borderWidth = if (state is VoiceOverlayState.MissingTime) 1.5.dp else 1.dp,
        ) {
            AnimatedContent(
                targetState = state,
                contentKey = { it.kind() },
                transitionSpec = {
                    (fadeIn(tween(210, easing = RemindMotion.aquamorphicEasing)) +
                        scaleIn(tween(210, easing = RemindMotion.aquamorphicEasing), initialScale = 0.97f))
                        .togetherWith(
                            fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.98f),
                        )
                },
                label = "voiceOverlayStateMorph",
            ) { current ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (current) {
                        VoiceOverlayState.RequestingPermission -> {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = "Allow microphone access to speak a reminder.",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            OutlinedButton(
                                onClick = onClose,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text("Close")
                            }
                        }

                        is VoiceOverlayState.Listening -> {
                            val listening = current
                            ModeBadge(listening.modeLabel, showPulse = true)
                            AetherVoiceWaveform(rmsLevel = listening.rmsLevel)
                            Text(
                                text = if (listening.partialText.isNotBlank()) listening.partialText else "Listening...",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = if (listening.isCloudWavMode) {
                                    "Saves after a brief pause, or tap Stop & Send"
                                } else {
                                    "Auto-saves right after you finish speaking"
                                },
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (listening.isCloudWavMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = onClose,
                                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, colors.outlineVariant),
                                    ) {
                                        Text("Cancel", fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                                    }
                                    TactilePillButton(
                                        onClick = onStopAndSave,
                                        modifier = Modifier.weight(1.35f),
                                        minHeight = 52.dp,
                                    ) {
                                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stop & Send", fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onClose,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, colors.outlineVariant),
                                ) {
                                    Text("Cancel", fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                                }
                            }
                        }

                        is VoiceOverlayState.Processing -> {
                            val processing = current
                            ModeBadge(processing.modeLabel, showPulse = false)
                            LuminousProcessingRing()
                            Text(
                                text = processing.transcript.ifBlank { "Cleaning up your reminder..." },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }

                        is VoiceOverlayState.Confirmed -> {
                            val confirmed = current
                            PopBadge(
                                containerColor = colors.successContainer,
                                iconTint = colors.success,
                                icon = Icons.Rounded.CheckCircle,
                            )
                            Text(
                                text = "Alarm set for ${
                                    TimeFormatters.formatAlarmBadge(confirmed.triggerAtMillis, is24Hour = is24Hour)
                                }",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.success,
                                style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            if (!confirmed.recurrenceBadge.isNullOrBlank()) {
                                RepeatBadgePill(confirmed.recurrenceBadge)
                            }
                            Text(
                                text = confirmed.cleanText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            if (!confirmed.note.isNullOrBlank()) {
                                Text(
                                    text = confirmed.note,
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        is VoiceOverlayState.NoteConfirmed -> {
                            val confirmed = current
                            PopBadge(
                                containerColor = colors.primaryContainer,
                                iconTint = colors.primary,
                                icon = Icons.Rounded.Description,
                            )
                            Text(
                                text = "Note saved",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            Text(
                                text = confirmed.cleanText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            if (!confirmed.note.isNullOrBlank()) {
                                Text(
                                    text = confirmed.note,
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        is VoiceOverlayState.MissingTime -> {
                            val missing = current
                            Surface(
                                color = colors.primaryContainer,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.7f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(colors.primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PriorityHigh,
                                            contentDescription = "Confirmation needed",
                                            tint = colors.onPrimary,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    Text(
                                        text = "Reminder or Note?",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primary,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }
                            }
                            Text(
                                text = "You didn't mention a time or say 'note'.",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = missing.cleanText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            if (!missing.recurrenceBadge.isNullOrBlank()) {
                                RepeatBadgePill("Repeats: ${missing.recurrenceBadge}")
                            }
                            if (!missing.note.isNullOrBlank()) {
                                Text(
                                    text = missing.note,
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            TactilePillButton(
                                onClick = { onSaveAsNote(missing.reminderId) },
                                modifier = Modifier.fillMaxWidth(),
                                minHeight = 52.dp,
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Save as Note", fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "OR SET REMINDER TIME",
                                style = RemindTextStyles.hudLabel,
                                color = colors.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = false,
                                    onClick = { onQuickAssignTime(missing.reminderId, TimeFormatters.plusMinutes(15)) },
                                    label = { Text("+15 min") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { onQuickAssignTime(missing.reminderId, TimeFormatters.plusMinutes(60)) },
                                    label = { Text("+1 hour") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { onQuickAssignTime(missing.reminderId, TimeFormatters.tonightAt(19, 0)) },
                                    label = { Text(TimeFormatters.tonightChipLabel(19)) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { onPickCustomTime(missing.reminderId) },
                                    label = { Text("Pick time") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                            var confirmDiscard by remember(missing.reminderId) { mutableStateOf(false) }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (confirmDiscard) {
                                            onDiscardDraft(missing.reminderId)
                                        } else {
                                            confirmDiscard = true
                                        }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
                                ) {
                                    Text(
                                        text = if (confirmDiscard) "Confirm Discard" else "Discard",
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.error,
                                    )
                                }
                                OutlinedButton(
                                    onClick = onRetry,
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, colors.outlineVariant),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Speak Again", fontWeight = FontWeight.Bold, color = colors.onSurface)
                                }
                            }
                        }

                        is VoiceOverlayState.Error -> {
                            val err = current
                            Text(
                                text = err.message,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.error,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onClose,
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text("Close")
                                }
                                Button(
                                    onClick = onRetry,
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text("Try Again", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopBadge(
    containerColor: Color,
    iconTint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    val popScale = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) {
        popScale.animateTo(1f, RemindMotion.tactilePressSpring())
    }
    Box(
        modifier = Modifier
            .size(62.dp)
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(34.dp),
        )
    }
}

@Composable
private fun LuminousProcessingRing() {
    val colors = remindColors()
    val inf = rememberInfiniteTransition(label = "processingRing")
    val angle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "processingAngle",
    )
    val primary = colors.primary
    val glow = colors.accentGlow
    Canvas(modifier = Modifier.size(46.dp)) {
        drawCircle(
            color = primary.copy(alpha = 0.16f),
            style = Stroke(width = 3.5.dp.toPx()),
        )
        rotate(degrees = angle) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(Color.Transparent, primary.copy(alpha = 0.4f), glow, primary),
                ),
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun RepeatBadgePill(label: String) {
    val colors = remindColors()
    Surface(
        color = colors.primaryContainer,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Repeat,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
            )
        }
    }
}

@Composable
private fun ModeBadge(
    label: String,
    showPulse: Boolean,
) {
    val colors = remindColors()
    val dotAlpha = if (showPulse) {
        val inf = rememberInfiniteTransition(label = "modeDot")
        val a by inf.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(720, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "modeDotAlpha",
        )
        a
    } else {
        1f
    }

    Surface(
        color = colors.primaryContainer,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (showPulse) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer { alpha = dotAlpha }
                        .clip(CircleShape)
                        .background(colors.accentGlow),
                )
            }
            Text(
                text = label,
                style = RemindTextStyles.monoTelemetry.copy(fontSize = 11.sp),
                color = colors.primary,
            )
        }
    }
}

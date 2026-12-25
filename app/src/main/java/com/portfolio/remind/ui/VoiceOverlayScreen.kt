package com.portfolio.remind.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            color = colors.surfaceCard,
            shape = RoundedCornerShape(30.dp),
            border = BorderStroke(
                width = if (state is VoiceOverlayState.MissingTime) 2.dp else 1.dp,
                color = if (state is VoiceOverlayState.MissingTime) colors.primary else colors.outlineVariant,
            ),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (state) {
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
                        ModeBadge(state.modeLabel)
                        WaveformBars(rmsLevel = state.rmsLevel, tint = colors.primary)
                        Text(
                            text = if (state.partialText.isNotBlank()) state.partialText else "Listening...",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (state.isCloudWavMode) {
                                "Saves after a brief pause, or tap Stop & Send"
                            } else {
                                "Auto-saves right after you finish speaking"
                            },
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (state.isCloudWavMode) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onClose,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = onStopAndSave,
                                    modifier = Modifier.weight(1.3f).heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primary,
                                        contentColor = colors.onPrimary,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Stop & Send",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = onClose,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text("Cancel", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    is VoiceOverlayState.Processing -> {
                        ModeBadge(state.modeLabel)
                        CircularProgressIndicator(
                            color = colors.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = state.transcript.ifBlank { "Cleaning up your reminder..." },
                            fontSize = 15.sp,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }

                    is VoiceOverlayState.Confirmed -> {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(colors.successContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = colors.success,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        Text(
                            text = "Alarm set for ${
                                TimeFormatters.formatAlarmBadge(state.triggerAtMillis, is24Hour = is24Hour)
                            }",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.success,
                            style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (!state.recurrenceBadge.isNullOrBlank()) {
                            RepeatBadgePill(state.recurrenceBadge)
                        }
                        Text(
                            text = state.cleanText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        if (!state.note.isNullOrBlank()) {
                            Text(
                                text = state.note,
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    is VoiceOverlayState.NoteConfirmed -> {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Text(
                            text = "Note saved",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        Text(
                            text = state.cleanText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        if (!state.note.isNullOrBlank()) {
                            Text(
                                text = state.note,
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    is VoiceOverlayState.MissingTime -> {
                        Surface(
                            color = colors.primaryContainer,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, colors.primary),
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
                            text = state.cleanText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        if (!state.recurrenceBadge.isNullOrBlank()) {
                            RepeatBadgePill("Repeats: ${state.recurrenceBadge}")
                        }
                        if (!state.note.isNullOrBlank()) {
                            Text(
                                text = state.note,
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Button(
                            onClick = { onSaveAsNote(state.reminderId) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary,
                            ),
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save as Note", fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "OR SET REMINDER TIME",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = colors.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = { onQuickAssignTime(state.reminderId, TimeFormatters.plusMinutes(15)) },
                                label = { Text("+15 min") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                            FilterChip(
                                selected = false,
                                onClick = { onQuickAssignTime(state.reminderId, TimeFormatters.plusMinutes(60)) },
                                label = { Text("+1 hour") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                            FilterChip(
                                selected = false,
                                onClick = { onQuickAssignTime(state.reminderId, TimeFormatters.tonightAt(19, 0)) },
                                label = { Text(TimeFormatters.tonightChipLabel(19)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                            FilterChip(
                                selected = false,
                                onClick = { onPickCustomTime(state.reminderId) },
                                label = { Text("Pick time") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                        var confirmDiscard by remember(state.reminderId) { mutableStateOf(false) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (confirmDiscard) {
                                        onDiscardDraft(state.reminderId)
                                    } else {
                                        confirmDiscard = true
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                shape = RoundedCornerShape(16.dp),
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
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Speak Again", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is VoiceOverlayState.Error -> {
                        Text(
                            text = state.message,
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
private fun ModeBadge(label: String) {
    val colors = remindColors()
    Surface(
        color = colors.primaryContainer,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun WaveformBars(
    rmsLevel: Float,
    tint: androidx.compose.ui.graphics.Color,
) {
    val weights = listOf(0.45f, 0.72f, 1.0f, 0.85f, 0.62f, 0.92f, 0.50f)
    Row(
        modifier = Modifier.height(54.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        weights.forEachIndexed { idx, weight ->
            val targetScale = (0.2f + rmsLevel * weight * 0.85f).coerceIn(0.2f, 1f)
            val animated by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = tween(durationMillis = 90),
                label = "bar_$idx",
            )
            Box(
                modifier = Modifier
                    .width(8.dp)
                    .height(48.dp)
                    .graphicsLayer { scaleY = animated }
                    .clip(RoundedCornerShape(999.dp))
                    .background(tint),
            )
        }
    }
}

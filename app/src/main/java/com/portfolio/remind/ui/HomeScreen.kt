package com.portfolio.remind.ui

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.domain.RecurrenceCalculator
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import com.portfolio.remind.model.ThemeMode
import com.portfolio.remind.ui.components.AmbientBackdrop
import com.portfolio.remind.ui.components.KineticRollingText
import com.portfolio.remind.ui.components.SlidingPillTabBar
import com.portfolio.remind.ui.components.SpecularSurface
import com.portfolio.remind.ui.components.TactilePillButton
import com.portfolio.remind.ui.components.rememberGyroTilt
import com.portfolio.remind.ui.components.spatial3DTilt
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.RemindTextStyles
import com.portfolio.remind.ui.theme.remindColors
import com.portfolio.remind.ui.theme.tabularNums
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    reminders: List<ReminderItem>,
    filter: ReminderFilter,
    onFilterChange: (ReminderFilter) -> Unit,
    onSpeakClick: () -> Unit,
    onAddManualClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onEditReminder: (ReminderItem) -> Unit,
    onToggleCompleted: (ReminderItem) -> Unit,
    onDeleteReminder: (ReminderItem) -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    val colors = remindColors()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val configuration = LocalConfiguration.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val missingItems = remember(reminders) {
        reminders.filter { it.status == ReminderStatus.MISSING_TIME }
    }
    val upcomingItems = remember(reminders) {
        reminders.filter { it.status == ReminderStatus.SCHEDULED || it.status == ReminderStatus.SNOOZED }
    }
    val noteItems = remember(reminders) {
        reminders.filter { it.status == ReminderStatus.NOTE }
    }
    val completedItems = remember(reminders) {
        reminders.filter { it.status == ReminderStatus.COMPLETED }
    }
    val nextAlarm = upcomingItems.firstOrNull { it.triggerAtMillis != null }
    val tilt by rememberGyroTilt()

    AmbientBackdrop(
        modifier = Modifier.fillMaxSize(),
        tilt = tilt,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .windowInsetsPadding(WindowInsets.displayCutout),
        ) {
            val isCompactHeight = maxHeight < 520.dp || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            Column(modifier = Modifier.fillMaxSize()) {
                // Top Zone: read-only telemetry & hero next-alarm bento card
                if (isCompactHeight) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandHudWordmark()
                        SpecularSurface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            containerColor = colors.surfaceCard.copy(alpha = if (colors.isDark) 0.86f else 0.94f),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (nextAlarm?.triggerAtMillis != null) {
                                    Text(
                                        text = TimeFormatters.formatClock(nextAlarm.triggerAtMillis, is24Hour = is24Hour),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        style = LocalTextStyle.current.tabularNums(),
                                    )
                                    Text(
                                        text = TimeFormatters.formatCountdown(nextAlarm.triggerAtMillis, nowMillis),
                                        style = RemindTextStyles.monoTelemetry,
                                        color = colors.success,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = nextAlarm.cleanText,
                                        fontSize = 12.sp,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Text(
                                        text = "No upcoming alarm",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = missingItems.isNotEmpty(),
                            enter = fadeIn(tween(180)) + scaleIn(RemindMotion.tactilePressSpring(), initialScale = 0.85f),
                            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.85f),
                        ) {
                            MissingTimeBadge(count = missingItems.size)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BrandHudWordmark()
                            AnimatedVisibility(
                                visible = missingItems.isNotEmpty(),
                                enter = fadeIn(tween(200)) + scaleIn(RemindMotion.tactilePressSpring(), initialScale = 0.82f),
                                exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.82f),
                            ) {
                                MissingTimeBadge(count = missingItems.size)
                            }
                        }

                        SpecularSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .spatial3DTilt(
                                    tilt = tilt,
                                    shape = RoundedCornerShape(28.dp),
                                    maxDegrees = 5.5f,
                                    sheenColor = colors.specularHighlight,
                                    sheenAlpha = if (colors.isDark) 0.14f else 0.24f,
                                ),
                            shape = RoundedCornerShape(28.dp),
                            containerColor = colors.surfaceCard.copy(alpha = if (colors.isDark) 0.84f else 0.94f),
                            borderAccent = if (nextAlarm != null) colors.primary.copy(alpha = 0.45f) else null,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AnimatedContent(
                                    targetState = nextAlarm,
                                    contentKey = { it?.id },
                                    transitionSpec = {
                                        fadeIn(tween(260, easing = RemindMotion.aquamorphicEasing))
                                            .togetherWith(fadeOut(tween(160)))
                                    },
                                    label = "heroAlarmCard",
                                ) { alarm ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = if (alarm != null) "NEXT ALARM" else "ALL CLEAR",
                                                style = RemindTextStyles.hudLabel,
                                                color = if (alarm != null) colors.primary else colors.onSurfaceVariant,
                                            )
                                            if (alarm?.triggerAtMillis != null) {
                                                Surface(
                                                    color = colors.successContainer,
                                                    shape = RoundedCornerShape(999.dp),
                                                    border = BorderStroke(1.dp, colors.success.copy(alpha = 0.35f)),
                                                ) {
                                                    KineticRollingText(
                                                        text = TimeFormatters.formatCountdown(alarm.triggerAtMillis, nowMillis),
                                                        style = RemindTextStyles.monoTelemetry,
                                                        color = colors.success,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                                    )
                                                }
                                            }
                                        }
                                        if (alarm?.triggerAtMillis != null) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    KineticRollingText(
                                                        text = TimeFormatters.formatClock(
                                                            alarm.triggerAtMillis,
                                                            is24Hour = is24Hour,
                                                        ),
                                                        style = RemindTextStyles.cardClock,
                                                        color = colors.onSurface,
                                                    )
                                                    Text(
                                                        text = alarm.cleanText,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = colors.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                ThemeHeroMiniGauge(
                                                    remainingMillis = (alarm.triggerAtMillis - nowMillis).coerceAtLeast(0L),
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = if (colors.resolvedTheme == ThemeMode.DRIFT) {
                                                    "Quiet horizon, nothing overdue."
                                                } else {
                                                    "No upcoming alarm"
                                                },
                                                style = if (colors.resolvedTheme == ThemeMode.DRIFT) {
                                                    RemindTextStyles.editorialWhisper
                                                } else {
                                                    LocalTextStyle.current.copy(
                                                        fontSize = 21.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                },
                                                color = colors.onSurface,
                                            )
                                            Text(
                                                text = "Hold your side button or tap Speak Reminder below.",
                                                fontSize = 13.sp,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }

                                if (upcomingItems.isNotEmpty() || noteItems.isNotEmpty() || completedItems.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        TelemetryCountPill(
                                            label = "Upcoming",
                                            count = upcomingItems.size,
                                            accent = colors.primary,
                                            container = colors.primaryContainer.copy(alpha = if (colors.isDark) 0.65f else 0.9f),
                                            modifier = Modifier.weight(1f),
                                        )
                                        TelemetryCountPill(
                                            label = if (noteItems.isNotEmpty()) "Notes" else "Done",
                                            count = if (noteItems.isNotEmpty()) noteItems.size else completedItems.size,
                                            accent = if (noteItems.isNotEmpty()) colors.warning else colors.success,
                                            container = if (noteItems.isNotEmpty()) {
                                                colors.warningContainer.copy(alpha = if (colors.isDark) 0.6f else 0.9f)
                                            } else {
                                                colors.successContainer.copy(alpha = if (colors.isDark) 0.6f else 0.9f)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Middle Zone: choreographed reminders feed
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        horizontal = if (isCompactHeight) 16.dp else 20.dp,
                        vertical = 8.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val showMissing = filter == ReminderFilter.ALL || filter == ReminderFilter.MISSING_TIME
                    val showUpcoming = filter == ReminderFilter.ALL || filter == ReminderFilter.UPCOMING
                    val showNotes = filter == ReminderFilter.ALL || filter == ReminderFilter.NOTES
                    val showCompleted = filter == ReminderFilter.ALL

                    if (showMissing && missingItems.isNotEmpty()) {
                        item(key = "hdr_missing") {
                            SectionLabel(
                                text = "NEEDS TIME",
                                tint = colors.error,
                                modifier = Modifier.animateItemPlacement(RemindMotion.itemPlacementSpring()),
                            )
                        }
                        items(missingItems, key = { "m_${it.id}" }) { item ->
                            MissingTimeCard(
                                item = item,
                                modifier = Modifier
                                    .animateItemPlacement(RemindMotion.itemPlacementSpring())
                                    .deck3DScrollEffect("m_${item.id}", listState),
                                onClick = { onEditReminder(item) },
                                onDelete = { onDeleteReminder(item) },
                            )
                        }
                    }

                    if (showUpcoming && upcomingItems.isNotEmpty()) {
                        item(key = "hdr_upcoming") {
                            SectionLabel(
                                text = "UPCOMING",
                                tint = colors.primary,
                                modifier = Modifier.animateItemPlacement(RemindMotion.itemPlacementSpring()),
                            )
                        }
                        items(upcomingItems, key = { "u_${it.id}" }) { item ->
                            ScheduledReminderCard(
                                item = item,
                                is24Hour = is24Hour,
                                modifier = Modifier
                                    .animateItemPlacement(RemindMotion.itemPlacementSpring())
                                    .deck3DScrollEffect("u_${item.id}", listState),
                                onClick = { onEditReminder(item) },
                                onToggleComplete = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleCompleted(item)
                                },
                            )
                        }
                    }

                    if (showNotes && noteItems.isNotEmpty()) {
                        item(key = "hdr_notes") {
                            SectionLabel(
                                text = "NOTES",
                                tint = colors.warning,
                                modifier = Modifier.animateItemPlacement(RemindMotion.itemPlacementSpring()),
                            )
                        }
                        items(noteItems, key = { "n_${it.id}" }) { item ->
                            NoteCard(
                                item = item,
                                modifier = Modifier
                                    .animateItemPlacement(RemindMotion.itemPlacementSpring())
                                    .deck3DScrollEffect("n_${item.id}", listState),
                                onClick = { onEditReminder(item) },
                                onDelete = { onDeleteReminder(item) },
                            )
                        }
                    }

                    if (showCompleted && completedItems.isNotEmpty()) {
                        item(key = "hdr_completed") {
                            SectionLabel(
                                text = "COMPLETED",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.animateItemPlacement(RemindMotion.itemPlacementSpring()),
                            )
                        }
                        items(completedItems, key = { "c_${it.id}" }) { item ->
                            CompletedReminderCard(
                                item = item,
                                modifier = Modifier
                                    .animateItemPlacement(RemindMotion.itemPlacementSpring())
                                    .deck3DScrollEffect("c_${item.id}", listState),
                                onToggleComplete = { onToggleCompleted(item) },
                                onDelete = { onDeleteReminder(item) },
                            )
                        }
                    }

                    val isEmptyView = (!showMissing || missingItems.isEmpty()) &&
                        (!showUpcoming || upcomingItems.isEmpty()) &&
                        (!showNotes || noteItems.isEmpty()) &&
                        (!showCompleted || completedItems.isEmpty())
                    if (isEmptyView) {
                        item(key = "empty_state") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItemPlacement(RemindMotion.itemPlacementSpring())
                                    .padding(vertical = if (isCompactHeight) 18.dp else 44.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(colors.primaryContainer.copy(alpha = 0.65f))
                                            .border(1.dp, colors.specularHighlight, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsNone,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
                                    Text(
                                        text = when (filter) {
                                            ReminderFilter.MISSING_TIME -> "No missing-time notes"
                                            ReminderFilter.UPCOMING -> "No scheduled reminders"
                                            ReminderFilter.NOTES -> "No notes yet"
                                            ReminderFilter.ALL -> if (colors.resolvedTheme == ThemeMode.DRIFT) {
                                                "Your day is wide open."
                                            } else {
                                                "No reminders yet"
                                            }
                                        },
                                        style = if (colors.resolvedTheme == ThemeMode.DRIFT && filter == ReminderFilter.ALL) {
                                            RemindTextStyles.editorialWhisper
                                        } else {
                                            LocalTextStyle.current.copy(
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        },
                                        color = colors.onSurface,
                                    )
                                    Text(
                                        text = "Tap Speak Reminder or type a quick note.",
                                        fontSize = 13.sp,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Ergonomic Thumb Dock
                val dockShape = RoundedCornerShape(
                    topStart = if (isCompactHeight) 22.dp else 30.dp,
                    topEnd = if (isCompactHeight) 22.dp else 30.dp,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(dockShape)
                        .background(colors.surfaceLow.copy(alpha = if (colors.isDark) 0.92f else 0.96f))
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(colors.specularHighlight, Color.Transparent),
                            ),
                            shape = dockShape,
                        ),
                ) {
                    if (isCompactHeight) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterTabBar(
                                filter = filter,
                                missingCount = missingItems.size,
                                onFilterChange = onFilterChange,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SpeakHeroButton(
                                    compact = true,
                                    modifier = Modifier.weight(1.4f),
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSpeakClick()
                                    },
                                )
                                DockSecondaryButton(
                                    label = "Type Note",
                                    icon = Icons.Rounded.Add,
                                    compact = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = onAddManualClick,
                                )
                                SpecularSurface(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    containerColor = colors.surfaceCard,
                                    onClick = onSettingsClick,
                                    onClickLabel = "Settings",
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = "Settings",
                                            modifier = Modifier.size(20.dp),
                                            tint = colors.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            FilterTabBar(
                                filter = filter,
                                missingCount = missingItems.size,
                                onFilterChange = onFilterChange,
                            )

                            SpeakHeroButton(
                                compact = false,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSpeakClick()
                                },
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DockSecondaryButton(
                                    label = "Type Note",
                                    icon = Icons.Rounded.Add,
                                    compact = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = onAddManualClick,
                                )
                                DockSecondaryButton(
                                    label = "Settings",
                                    icon = Icons.Rounded.Settings,
                                    compact = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = onSettingsClick,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandHudWordmark() {
    val colors = remindColors()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(colors.primary),
        )
        Text(
            text = "REMIND",
            style = RemindTextStyles.hudLabel.copy(fontSize = 12.sp, letterSpacing = 2.4.sp),
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun TelemetryCountPill(
    label: String,
    count: Int,
    accent: Color,
    container: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = container,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = remindColors().onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = count.toString(),
                style = RemindTextStyles.monoTelemetry,
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FilterTabBar(
    filter: ReminderFilter,
    missingCount: Int,
    onFilterChange: (ReminderFilter) -> Unit,
) {
    val entries = ReminderFilter.entries
    SlidingPillTabBar(
        items = entries,
        selectedIndex = entries.indexOf(filter).coerceAtLeast(0),
        labelFor = { it.shortLabel },
        badgeCountFor = { tab -> if (tab == ReminderFilter.MISSING_TIME) missingCount else 0 },
        alertBadgeFor = { tab -> tab == ReminderFilter.MISSING_TIME },
        onSelect = { _, tab -> onFilterChange(tab) },
    )
}

@Composable
private fun MissingTimeBadge(count: Int) {
    val colors = remindColors()
    Surface(
        color = colors.errorContainer,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(colors.error),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "!",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = colors.onError,
                )
            }
            Text(
                text = "$count missing",
                style = RemindTextStyles.monoTelemetry.copy(fontSize = 11.sp),
                color = colors.error,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SpeakHeroButton(
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    TactilePillButton(
        onClick = onClick,
        modifier = modifier,
        minHeight = if (compact) 48.dp else 58.dp,
        cornerRadius = 999.dp,
    ) {
        Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = null,
            modifier = Modifier.size(if (compact) 18.dp else 22.dp),
        )
        Spacer(Modifier.width(if (compact) 6.dp else 10.dp))
        Text(
            text = "Speak Reminder",
            fontSize = if (compact) 14.sp else 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DockSecondaryButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = remindColors()
    SpecularSurface(
        modifier = modifier.heightIn(min = if (compact) 48.dp else 50.dp),
        shape = RoundedCornerShape(16.dp),
        containerColor = colors.surfaceCard,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (compact) 48.dp else 50.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onSurface,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionLabel(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = RemindTextStyles.hudLabel,
        color = tint,
        modifier = modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
    )
}

@Composable
private fun MissingTimeCard(
    item: ReminderItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = remindColors()
    SpecularSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        containerColor = colors.errorContainer,
        borderAccent = colors.error.copy(alpha = 0.85f),
        borderWidth = 1.5.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.error),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PriorityHigh,
                    contentDescription = "Missing time",
                    tint = colors.onError,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.cleanText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onErrorContainer,
                )
                val missingRepeat = RecurrenceCalculator.shortBadge(item.recurrence)
                Text(
                    text = if (missingRepeat.isNotEmpty()) {
                        "Time missing - tap to set \u00B7 $missingRepeat"
                    } else {
                        "Time missing - tap to set"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.error,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete reminder",
                    tint = colors.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduledReminderCard(
    item: ReminderItem,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit,
) {
    val colors = remindColors()
    val repeatLabel = RecurrenceCalculator.shortBadge(item.recurrence)
    SpecularSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        containerColor = colors.surfaceCard.copy(alpha = if (colors.isDark) 0.90f else 0.98f),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = onToggleComplete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (item.recurrence.isRepeating) {
                        "Complete occurrence and schedule next"
                    } else {
                        "Mark done"
                    },
                    tint = colors.primary,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = item.cleanText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (item.triggerAtMillis != null) {
                        Surface(
                            color = colors.primaryContainer,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = TimeFormatters.formatAlarmBadge(
                                        item.triggerAtMillis,
                                        is24Hour = is24Hour,
                                    ),
                                    style = RemindTextStyles.monoTelemetry.copy(fontSize = 11.sp),
                                    color = colors.primary,
                                )
                            }
                        }
                    }
                    if (repeatLabel.isNotEmpty()) {
                        Surface(
                            color = colors.surfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Repeat,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = repeatLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                )
                            }
                        }
                    }
                    if (item.status == ReminderStatus.SNOOZED) {
                        Surface(
                            color = colors.successContainer,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = "Snoozed",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.success,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteCard(
    item: ReminderItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = remindColors()
    SpecularSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        containerColor = colors.surfaceCard.copy(alpha = if (colors.isDark) 0.90f else 0.98f),
        borderAccent = colors.warning.copy(alpha = 0.45f),
        onClick = onClick,
        onClickLabel = "Edit note",
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.warningContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = colors.warning,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.cleanText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    text = "Note \u00B7 tap to edit or add alarm",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete note",
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CompletedReminderCard(
    item: ReminderItem,
    modifier: Modifier = Modifier,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = remindColors()
    SpecularSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        containerColor = colors.surfaceLow.copy(alpha = if (colors.isDark) 0.72f else 0.85f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onToggleComplete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Restore reminder",
                    tint = colors.success,
                )
            }
            Text(
                text = item.cleanText,
                modifier = Modifier.weight(1f),
                fontSize = 14.sp,
                color = colors.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete reminder",
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

private fun Modifier.deck3DScrollEffect(
    itemKey: Any,
    listState: LazyListState,
): Modifier = graphicsLayer {
    val layoutInfo = listState.layoutInfo
    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return@graphicsLayer
    val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
    val viewportCenter = layoutInfo.viewportStartOffset + viewportHeight * 0.5f
    val itemCenter = itemInfo.offset + itemInfo.size * 0.5f
    val t = ((itemCenter - viewportCenter) / (viewportHeight * 0.5f)).coerceIn(-1.2f, 1.2f)
    val absT = abs(t)
    if (absT > 0.55f) {
        val edge = ((absT - 0.55f) / 0.65f).coerceIn(0f, 1f) * if (t >= 0f) 1f else -1f
        rotationX = -edge * 7.5f
        val s = 1f - abs(edge) * 0.035f
        scaleX = s
        scaleY = s
        alpha = 1f - abs(edge) * 0.14f
        cameraDistance = 16f * density
    } else {
        rotationX = 0f
        scaleX = 1f
        scaleY = 1f
        alpha = 1f
    }
}

@Composable
private fun ThemeHeroMiniGauge(
    remainingMillis: Long,
) {
    val colors = remindColors()
    val inf = rememberInfiniteTransition(label = "heroGauge")
    val spin by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "heroGaugeSpin",
    )
    // Normalize progress over a 60-minute window for crisp visual motion
    val progress = (1f - (remainingMillis / 3_600_000f)).coerceIn(0.14f, 0.96f)
    val primary = colors.primary
    val glow = colors.accentGlow
    val warning = colors.warning
    val track = colors.outlineVariant.copy(alpha = 0.45f)

    Canvas(modifier = Modifier.size(width = 62.dp, height = 52.dp)) {
        when (colors.resolvedTheme) {
            ThemeMode.HAVEN -> {
                // Haven circular luminous dial + orbiting spark
                val r = size.minDimension * 0.42f
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(color = track, radius = r, center = c, style = Stroke(width = 4.dp.toPx()))
                drawArc(
                    brush = Brush.sweepGradient(listOf(primary, glow, Color(0xFFD9F99D), primary)),
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
                val angle = (spin * 2f * PI).toFloat()
                drawCircle(
                    color = Color.White,
                    radius = 2.6.dp.toPx(),
                    center = Offset(c.x + cos(angle) * r, c.y + sin(angle) * r),
                )
            }

            ThemeMode.NEXAR, ThemeMode.SYSTEM_ADAPTIVE -> {
                // Bitescan-style 12-segment semicircular gauge
                val r = size.minDimension * 0.48f
                val cx = size.width * 0.5f
                val cy = size.height * 0.72f
                val segCount = 12
                val activeCount = (segCount * progress).toInt().coerceIn(2, segCount)
                for (i in 0 until segCount) {
                    val startAngle = 180f + i * (180f / segCount) + 2f
                    val segColor = when {
                        i >= activeCount -> track
                        i >= segCount - 3 -> warning
                        else -> primary
                    }
                    drawArc(
                        color = segColor,
                        startAngle = startAngle,
                        sweepAngle = (180f / segCount) - 5f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }

            ThemeMode.DUNELIGHT -> {
                // Luminous horizon wave bars
                val barCount = 7
                val gap = 4.dp.toPx()
                val barW = (size.width - gap * (barCount - 1)) / barCount
                for (i in 0 until barCount) {
                    val wave = 0.35f + 0.65f * abs(sin(spin * 2f * PI.toFloat() + i * 0.75f))
                    val bh = size.height * 0.72f * wave
                    drawLine(
                        brush = Brush.verticalGradient(listOf(glow, primary)),
                        start = Offset(i * (barW + gap) + barW / 2f, size.height * 0.85f),
                        end = Offset(i * (barW + gap) + barW / 2f, size.height * 0.85f - bh),
                        strokeWidth = barW.coerceAtMost(4.dp.toPx()),
                        cap = StrokeCap.Round,
                    )
                }
            }

            ThemeMode.DRIFT -> {
                // Calm breathing peach-terracotta arc
                val r = size.minDimension * 0.42f
                val c = Offset(size.width * 0.5f, size.height * 0.55f)
                val breathe = 0.88f + 0.12f * sin(spin * 2f * PI.toFloat())
                drawCircle(color = glow.copy(alpha = 0.14f), radius = r * breathe, center = c)
                drawArc(
                    brush = Brush.horizontalGradient(listOf(primary, glow)),
                    startAngle = -140f,
                    sweepAngle = 220f * progress,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}

package com.portfolio.remind.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.remindColors
import com.portfolio.remind.ui.theme.tabularNums
import kotlinx.coroutines.delay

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
) {
    val colors = remindColors()
    val haptics = LocalHapticFeedback.current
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
    val completedItems = remember(reminders) {
        reminders.filter { it.status == ReminderStatus.COMPLETED }
    }
    val nextAlarm = upcomingItems.firstOrNull { it.triggerAtMillis != null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // Top Zone: read-only status & next alarm readout (no interactive buttons)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "REMIND",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.2.sp,
                    color = colors.onSurfaceVariant,
                )
                if (missingItems.isNotEmpty()) {
                    Surface(
                        color = colors.errorContainer,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                                    color = colors.surfaceCard,
                                )
                            }
                            Text(
                                text = "${missingItems.size} missing time",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.error,
                                style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                            )
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceLow,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (nextAlarm != null) "NEXT ALARM" else "ALL CLEAR",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = if (nextAlarm != null) colors.primary else colors.onSurfaceVariant,
                    )
                    if (nextAlarm?.triggerAtMillis != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = TimeFormatters.formatClock(nextAlarm.triggerAtMillis),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                            )
                            Text(
                                text = TimeFormatters.formatCountdown(nextAlarm.triggerAtMillis, nowMillis),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.success,
                                style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                            )
                        }
                        Text(
                            text = nextAlarm.cleanText,
                            fontSize = 14.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = "No upcoming alarm",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Hold your power button or tap Speak Reminder below.",
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Middle Zone: scrollable reminders list
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val showMissing = filter == ReminderFilter.ALL || filter == ReminderFilter.MISSING_TIME
            val showUpcoming = filter == ReminderFilter.ALL || filter == ReminderFilter.UPCOMING
            val showCompleted = filter == ReminderFilter.ALL

            if (showMissing && missingItems.isNotEmpty()) {
                item(key = "hdr_missing") {
                    SectionLabel("NEEDS TIME", colors.error)
                }
                items(missingItems, key = { "m_${it.id}" }) { item ->
                    MissingTimeCard(
                        item = item,
                        onClick = { onEditReminder(item) },
                        onDelete = { onDeleteReminder(item) },
                    )
                }
            }

            if (showUpcoming && upcomingItems.isNotEmpty()) {
                item(key = "hdr_upcoming") {
                    SectionLabel("UPCOMING", colors.primary)
                }
                items(upcomingItems, key = { "u_${it.id}" }) { item ->
                    ScheduledReminderCard(
                        item = item,
                        onClick = { onEditReminder(item) },
                        onToggleComplete = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleCompleted(item)
                        },
                    )
                }
            }

            if (showCompleted && completedItems.isNotEmpty()) {
                item(key = "hdr_completed") {
                    SectionLabel("COMPLETED", colors.onSurfaceVariant)
                }
                items(completedItems, key = { "c_${it.id}" }) { item ->
                    CompletedReminderCard(
                        item = item,
                        onToggleComplete = { onToggleCompleted(item) },
                        onDelete = { onDeleteReminder(item) },
                    )
                }
            }

            val isEmptyView = (!showMissing || missingItems.isEmpty()) &&
                (!showUpcoming || upcomingItems.isEmpty()) &&
                (!showCompleted || completedItems.isEmpty())
            if (isEmptyView) {
                item(key = "empty_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = when (filter) {
                                    ReminderFilter.MISSING_TIME -> "No missing-time notes"
                                    ReminderFilter.UPCOMING -> "No scheduled reminders"
                                    ReminderFilter.ALL -> "No reminders yet"
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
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

        // Bottom Thumb Zone: filters + primary controls (>= 48dp touch targets)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReminderFilter.entries.forEach { tab ->
                        FilterChip(
                            selected = filter == tab,
                            onClick = { onFilterChange(tab) },
                            label = {
                                Text(
                                    text = tab.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (tab == ReminderFilter.MISSING_TIME) {
                                    colors.errorContainer
                                } else {
                                    colors.primaryContainer
                                },
                                selectedLabelColor = if (tab == ReminderFilter.MISSING_TIME) {
                                    colors.error
                                } else {
                                    colors.primary
                                },
                            ),
                            modifier = Modifier.height(40.dp),
                        )
                    }
                }

                SpeakHeroButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSpeakClick()
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onAddManualClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurface,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Type Note",
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    OutlinedButton(
                        onClick = onSettingsClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurface,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Settings",
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeakHeroButton(onClick: () -> Unit) {
    val colors = remindColors()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = RemindMotion.pressScaleSpring(),
        label = "speakScale",
    )

    Button(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
        ),
    ) {
        Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Speak Reminder",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun SectionLabel(text: String, tint: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp,
        color = tint,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
    )
}

@Composable
private fun MissingTimeCard(
    item: ReminderItem,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = remindColors()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        color = colors.errorContainer,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.5.dp, colors.error),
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
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.error),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PriorityHigh,
                    contentDescription = "Missing time",
                    tint = colors.surfaceCard,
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
                Text(
                    text = "Time missing - tap to set",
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

@Composable
private fun ScheduledReminderCard(
    item: ReminderItem,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit,
) {
    val colors = remindColors()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        color = colors.surfaceCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = onToggleComplete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = "Mark done",
                    tint = colors.primary,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.cleanText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (item.triggerAtMillis != null) {
                        Surface(
                            color = colors.primaryContainer,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
                                    text = TimeFormatters.formatAlarmBadge(item.triggerAtMillis),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primary,
                                    style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                                )
                            }
                        }
                    }
                    if (item.status == ReminderStatus.SNOOZED) {
                        Text(
                            text = "Snoozed",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.success,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletedReminderCard(
    item: ReminderItem,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = remindColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceLow,
        shape = RoundedCornerShape(16.dp),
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

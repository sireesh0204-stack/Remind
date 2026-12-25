package com.portfolio.remind.ui

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.ui.theme.remindColors
import com.portfolio.remind.ui.theme.tabularNums
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickFixSheet(
    initialReminder: ReminderItem?,
    defaultRingtoneUri: String?,
    defaultRingtoneTitle: String,
    selectedRingtoneUri: String?,
    selectedRingtoneTitle: String?,
    onPickRingtone: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (cleanText: String, triggerAtMillis: Long?, ringtoneUri: String?, ringtoneTitle: String?) -> Unit,
    onDelete: (() -> Unit)?,
    hasPickedRingtone: Boolean = false,
) {
    val colors = remindColors()
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var noteText by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialReminder?.cleanText.orEmpty())
    }
    var pickedTimeMillis by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialReminder?.triggerAtMillis)
    }
    var showDatePicker by rememberSaveable(initialReminder?.id) { mutableStateOf(false) }
    var showTimePicker by rememberSaveable(initialReminder?.id) { mutableStateOf(false) }
    var pendingDateMillis by rememberSaveable(initialReminder?.id) { mutableStateOf<Long?>(null) }
    var timeError by rememberSaveable(initialReminder?.id) { mutableStateOf<String?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val activeRingtoneUri = if (hasPickedRingtone) {
        selectedRingtoneUri
    } else {
        initialReminder?.ringtoneUri ?: defaultRingtoneUri
    }
    val activeRingtoneTitle = if (hasPickedRingtone) {
        selectedRingtoneTitle ?: defaultRingtoneTitle
    } else {
        initialReminder?.ringtoneTitle ?: defaultRingtoneTitle
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (initialReminder == null) "New Reminder" else "Edit Reminder",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (pickedTimeMillis == null) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = colors.errorContainer,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PriorityHigh,
                                contentDescription = null,
                                tint = colors.error,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Time missing",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.error,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("Reminder sentence") },
                placeholder = { Text("Example: Buy milk and vegetables") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceLow,
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            tint = if (pickedTimeMillis != null) colors.primary else colors.error,
                        )
                        Text(
                            text = pickedTimeMillis?.let {
                                TimeFormatters.formatAlarmBadge(it, is24Hour = is24Hour, nowMillis = nowMillis)
                            } ?: "No alarm time set",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (pickedTimeMillis != null) colors.onSurface else colors.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                        )
                    }
                    if (pickedTimeMillis != null) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = {
                                pickedTimeMillis = null
                                timeError = null
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            Text(
                text = "QUICK SET",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = colors.onSurfaceVariant,
            )

            if (timeError != null) {
                Text(
                    text = timeError.orEmpty(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.error,
                )
            }

            val nowZdt = remember(nowMillis) {
                ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), ZoneId.systemDefault())
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QuickTimeChip("+15 min") {
                    timeError = null
                    pickedTimeMillis = TimeFormatters.plusMinutes(15)
                }
                QuickTimeChip("+30 min") {
                    timeError = null
                    pickedTimeMillis = TimeFormatters.plusMinutes(30)
                }
                QuickTimeChip("+1 hour") {
                    timeError = null
                    pickedTimeMillis = TimeFormatters.plusMinutes(60)
                }
                QuickTimeChip(TimeFormatters.tonightChipLabel(19, nowZdt)) {
                    timeError = null
                    pickedTimeMillis = TimeFormatters.tonightAt(19, 0)
                }
                QuickTimeChip("Tomorrow 9 AM") {
                    timeError = null
                    pickedTimeMillis = TimeFormatters.tomorrowAt(9, 0)
                }
            }

            OutlinedButton(
                onClick = { showDatePicker = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Custom Date & Time", fontWeight = FontWeight.SemiBold)
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onPickRingtone),
                color = colors.surfaceLow,
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = colors.primary,
                        )
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = "Alarm Ringtone",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                text = activeRingtoneTitle,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Change",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.5f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete",
                            tint = colors.error,
                        )
                    }
                }
                Button(
                    onClick = {
                        val currentTime = pickedTimeMillis
                        if (currentTime != null && !LocalTimeParser.isValidFutureTrigger(currentTime)) {
                            timeError = "Alarm time is in the past. Choose a future time or tap Clear."
                        } else {
                            timeError = null
                            onSave(
                                noteText.trim(),
                                currentTime,
                                activeRingtoneUri,
                                activeRingtoneTitle,
                            )
                        }
                    },
                    enabled = noteText.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Text(
                        text = if (pickedTimeMillis != null) "Set Alarm" else "Save Without Time",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        val todayUtcMidnight = remember {
            TimeFormatters.localDateUtcMidnightMillis(null)
        }
        val currentYear = remember { LocalDate.now().year }
        val selectableDates = remember(todayUtcMidnight, currentYear) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis >= todayUtcMidnight
                }

                override fun isSelectableYear(year: Int): Boolean {
                    return year >= currentYear
                }
            }
        }
        val seedUtcMillis = remember(pickedTimeMillis, todayUtcMidnight) {
            TimeFormatters.localDateUtcMidnightMillis(pickedTimeMillis).coerceAtLeast(todayUtcMidnight)
        }
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = seedUtcMillis,
            selectableDates = selectableDates,
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pendingDateMillis = dateState.selectedDateMillis ?: seedUtcMillis
                    showDatePicker = false
                    showTimePicker = true
                }) {
                    Text("Next")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        var timePickerError by rememberSaveable(showTimePicker) { mutableStateOf<String?>(null) }
        val seed = remember(pickedTimeMillis) {
            val zdt = ZonedDateTime.ofInstant(
                Instant.ofEpochMilli(pickedTimeMillis ?: (System.currentTimeMillis() + 30 * 60_000L)),
                ZoneId.systemDefault(),
            )
            zdt.toLocalTime()
        }
        val timeState = rememberTimePickerState(
            initialHour = seed.hour,
            initialMinute = seed.minute,
            is24Hour = is24Hour,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Pick alarm time") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TimePicker(state = timeState)
                    if (timePickerError != null) {
                        Text(
                            text = timePickerError.orEmpty(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val zone = ZoneId.systemDefault()
                    val fallbackUtc = TimeFormatters.localDateUtcMidnightMillis(pickedTimeMillis)
                    val date = Instant.ofEpochMilli(pendingDateMillis ?: fallbackUtc)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                    val localTime = LocalTime.of(timeState.hour, timeState.minute)
                    val chosen = ZonedDateTime.of(date, localTime, zone).toInstant().toEpochMilli()
                    if (LocalTimeParser.isValidFutureTrigger(chosen)) {
                        pickedTimeMillis = chosen
                        timeError = null
                        timePickerError = null
                        showTimePicker = false
                    } else {
                        timePickerError = "Please choose a future time."
                    }
                }) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun QuickTimeChip(label: String, onClick: () -> Unit) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

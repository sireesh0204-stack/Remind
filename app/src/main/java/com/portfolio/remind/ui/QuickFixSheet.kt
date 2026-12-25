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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Repeat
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portfolio.remind.domain.LocalTimeParser
import com.portfolio.remind.domain.RecurrenceCalculator
import com.portfolio.remind.model.RecurrenceRule
import com.portfolio.remind.model.RecurrenceType
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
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
    onSave: (cleanText: String, triggerAtMillis: Long?, ringtoneUri: String?, ringtoneTitle: String?, isNote: Boolean, recurrence: RecurrenceRule) -> Unit,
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
    var isNoteMode by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialReminder?.status == ReminderStatus.NOTE)
    }
    var pickedTimeMillis by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialReminder?.triggerAtMillis)
    }
    val initialRec = initialReminder?.recurrence ?: RecurrenceRule.NONE
    var repeatTypeName by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialRec.type.name)
    }
    var repeatInterval by rememberSaveable(initialReminder?.id) {
        mutableIntStateOf(initialRec.interval.coerceAtLeast(1))
    }
    var selectedDaysCsv by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialRec.daysOfWeek.sorted().joinToString(","))
    }
    var selectedMonthsCsv by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialRec.monthsOfYear.sorted().joinToString(","))
    }
    var repeatDayOfMonth by rememberSaveable(initialReminder?.id) {
        mutableIntStateOf(
            initialRec.dayOfMonth
                ?: initialReminder?.triggerAtMillis?.let {
                    Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).dayOfMonth
                }
                ?: LocalDate.now().dayOfMonth,
        )
    }
    var userEditedDays by rememberSaveable(initialReminder?.id) {
        mutableStateOf(initialRec.type == RecurrenceType.WEEKLY && initialRec.daysOfWeek.isNotEmpty())
    }
    var userEditedMonths by rememberSaveable(initialReminder?.id) {
        mutableStateOf(
            (initialRec.type == RecurrenceType.MONTHLY || initialRec.type == RecurrenceType.YEARLY) &&
                initialRec.monthsOfYear.isNotEmpty(),
        )
    }
    var userEditedDayOfMonth by rememberSaveable(initialReminder?.id) {
        mutableStateOf(
            (initialRec.type == RecurrenceType.MONTHLY || initialRec.type == RecurrenceType.YEARLY) &&
                initialRec.dayOfMonth != null,
        )
    }
    val repeatType = enumValues<RecurrenceType>().firstOrNull { it.name == repeatTypeName } ?: RecurrenceType.NONE
    val selectedDays = selectedDaysCsv.split(",").mapNotNull { it.toIntOrNull() }.filter { it in 1..7 }.toSet()
    val selectedMonths = selectedMonthsCsv.split(",").mapNotNull { it.toIntOrNull() }.filter { it in 1..12 }.toSet()
    val maxInterval = maxIntervalFor(repeatType)
    val currentRecurrence = when (repeatType) {
        RecurrenceType.NONE -> RecurrenceRule.NONE
        RecurrenceType.DAILY -> RecurrenceRule(type = RecurrenceType.DAILY, interval = 1)
        RecurrenceType.EVERY_N_DAYS -> RecurrenceRule(type = RecurrenceType.EVERY_N_DAYS, interval = repeatInterval.coerceIn(2, maxInterval))
        RecurrenceType.WEEKLY -> RecurrenceRule(
            type = RecurrenceType.WEEKLY,
            interval = repeatInterval.coerceIn(1, maxInterval),
            daysOfWeek = selectedDays,
        )
        RecurrenceType.MONTHLY -> RecurrenceRule(
            type = RecurrenceType.MONTHLY,
            interval = if (selectedMonths.isEmpty()) repeatInterval.coerceIn(1, maxInterval) else 1,
            monthsOfYear = selectedMonths,
            dayOfMonth = repeatDayOfMonth.coerceIn(1, 31),
        )
        RecurrenceType.YEARLY -> RecurrenceRule(
            type = RecurrenceType.YEARLY,
            interval = repeatInterval.coerceIn(1, maxInterval),
            monthsOfYear = selectedMonths,
            dayOfMonth = repeatDayOfMonth.coerceIn(1, 31),
        )
    }.sanitized()
    var showDatePicker by rememberSaveable(initialReminder?.id) { mutableStateOf(false) }
    var showTimePicker by rememberSaveable(initialReminder?.id) { mutableStateOf(false) }
    var pendingDateMillis by rememberSaveable(initialReminder?.id) { mutableStateOf<Long?>(null) }
    var timeError by rememberSaveable(initialReminder?.id) { mutableStateOf<String?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val onUserPickedTime: (Long) -> Unit = { newMillis ->
        timeError = null
        pickedTimeMillis = newMillis
        val zdt = Instant.ofEpochMilli(newMillis).atZone(ZoneId.systemDefault())
        when (repeatType) {
            RecurrenceType.WEEKLY -> if (!userEditedDays) selectedDaysCsv = zdt.dayOfWeek.value.toString()
            RecurrenceType.MONTHLY -> if (!userEditedDayOfMonth) repeatDayOfMonth = zdt.dayOfMonth
            RecurrenceType.YEARLY -> {
                if (!userEditedMonths) selectedMonthsCsv = zdt.monthValue.toString()
                if (!userEditedDayOfMonth) repeatDayOfMonth = zdt.dayOfMonth
            }
            else -> Unit
        }
    }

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
                    text = when {
                        isNoteMode && initialReminder == null -> "New Note"
                        isNoteMode -> "Edit Note"
                        initialReminder == null -> "New Reminder"
                        else -> "Edit Reminder"
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!isNoteMode && pickedTimeMillis == null) {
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModeRadioPill(
                    label = "Reminder",
                    selected = !isNoteMode,
                    onClick = { isNoteMode = false },
                )
                ModeRadioPill(
                    label = "Note",
                    selected = isNoteMode,
                    onClick = {
                        isNoteMode = true
                        timeError = null
                    },
                )
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text(if (isNoteMode) "Note text" else "Reminder sentence") },
                placeholder = { Text(if (isNoteMode) "Example: Wi-Fi password is blue42" else "Example: Buy milk and vegetables") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
            )

            if (!isNoteMode) {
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
                    QuickTimeChip("+15 min") { onUserPickedTime(TimeFormatters.plusMinutes(15)) }
                    QuickTimeChip("+30 min") { onUserPickedTime(TimeFormatters.plusMinutes(30)) }
                    QuickTimeChip("+1 hour") { onUserPickedTime(TimeFormatters.plusMinutes(60)) }
                    QuickTimeChip(TimeFormatters.tonightChipLabel(19, nowZdt)) {
                        onUserPickedTime(TimeFormatters.tonightAt(19, 0))
                    }
                    QuickTimeChip("Tomorrow 9 AM") {
                        onUserPickedTime(TimeFormatters.tomorrowAt(9, 0))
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

                Text(
                    text = "REPEAT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = colors.onSurfaceVariant,
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val modeOptions = listOf(
                        RecurrenceType.NONE to "Once",
                        RecurrenceType.DAILY to "Daily",
                        RecurrenceType.EVERY_N_DAYS to "Alt days",
                        RecurrenceType.WEEKLY to "Weekly",
                        RecurrenceType.MONTHLY to "Monthly",
                        RecurrenceType.YEARLY to "Yearly",
                    )
                    modeOptions.forEach { (type, label) ->
                        FilterChip(
                            selected = repeatType == type,
                            onClick = {
                                if (repeatType == type) return@FilterChip
                                repeatTypeName = type.name
                                timeError = null
                                repeatInterval = if (type == RecurrenceType.EVERY_N_DAYS) 2 else 1
                                val seedZdt = Instant.ofEpochMilli(pickedTimeMillis ?: nowMillis)
                                    .atZone(ZoneId.systemDefault())
                                when (type) {
                                    RecurrenceType.WEEKLY -> {
                                        if (!userEditedDays || selectedDays.isEmpty()) {
                                            selectedDaysCsv = seedZdt.dayOfWeek.value.toString()
                                        }
                                    }
                                    RecurrenceType.MONTHLY -> {
                                        if (!userEditedDayOfMonth) {
                                            repeatDayOfMonth = seedZdt.dayOfMonth
                                        }
                                    }
                                    RecurrenceType.YEARLY -> {
                                        if (!userEditedMonths || selectedMonths.isEmpty()) {
                                            selectedMonthsCsv = seedZdt.monthValue.toString()
                                        }
                                        if (!userEditedDayOfMonth) {
                                            repeatDayOfMonth = seedZdt.dayOfMonth
                                        }
                                    }
                                    else -> Unit
                                }
                            },
                            label = { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                if (repeatType != RecurrenceType.NONE) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.surfaceLow,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (repeatType) {
                                RecurrenceType.EVERY_N_DAYS -> {
                                    val daysMax = maxIntervalFor(RecurrenceType.EVERY_N_DAYS)
                                    IntervalStepperRow(
                                        label = "Every",
                                        value = repeatInterval.coerceIn(2, daysMax),
                                        unit = "days",
                                        min = 2,
                                        max = daysMax,
                                        onChange = { repeatInterval = it },
                                    )
                                }
                                RecurrenceType.WEEKLY -> {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        QuickTimeChip("Weekdays") {
                                            userEditedDays = true
                                            selectedDaysCsv = "1,2,3,4,5"
                                        }
                                        QuickTimeChip("Weekends") {
                                            userEditedDays = true
                                            selectedDaysCsv = "6,7"
                                        }
                                        QuickTimeChip("All days") {
                                            userEditedDays = true
                                            selectedDaysCsv = "1,2,3,4,5,6,7"
                                        }
                                    }
                                    val dayMeta = listOf(
                                        1 to ("M" to "Monday"),
                                        2 to ("T" to "Tuesday"),
                                        3 to ("W" to "Wednesday"),
                                        4 to ("T" to "Thursday"),
                                        5 to ("F" to "Friday"),
                                        6 to ("S" to "Saturday"),
                                        7 to ("S" to "Sunday"),
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        dayMeta.forEach { (iso, pair) ->
                                            val isSelected = iso in selectedDays
                                            Surface(
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .widthIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .toggleable(
                                                        value = isSelected,
                                                        role = Role.Checkbox,
                                                        onValueChange = {
                                                            userEditedDays = true
                                                            val next = if (isSelected && selectedDays.size > 1) {
                                                                selectedDays - iso
                                                            } else {
                                                                selectedDays + iso
                                                            }
                                                            selectedDaysCsv = next.sorted().joinToString(",")
                                                        },
                                                    )
                                                    .semantics { contentDescription = pair.second },
                                                color = if (isSelected) colors.primary else colors.surfaceCard,
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, if (isSelected) colors.primary else colors.outlineVariant),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center,
                                                ) {
                                                    Text(
                                                        text = pair.first,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isSelected) colors.onPrimary else colors.onSurface,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    val weekMax = maxIntervalFor(RecurrenceType.WEEKLY)
                                    IntervalStepperRow(
                                        label = "Every",
                                        value = repeatInterval.coerceIn(1, weekMax),
                                        unit = if (repeatInterval == 1) "week" else "weeks",
                                        min = 1,
                                        max = weekMax,
                                        onChange = { repeatInterval = it },
                                    )
                                }
                                RecurrenceType.MONTHLY -> {
                                    Text(
                                        text = if (selectedMonths.isEmpty()) {
                                            "Months (all months selected)"
                                        } else {
                                            "Selected months (${selectedMonths.size})"
                                        },
                                        fontSize = 12.sp,
                                        color = colors.onSurfaceVariant,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (selectedMonths.isNotEmpty()) {
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    userEditedMonths = true
                                                    selectedMonthsCsv = ""
                                                },
                                                label = { Text("All", fontSize = 12.sp) },
                                                modifier = Modifier.heightIn(min = 44.dp),
                                            )
                                        }
                                        (1..12).forEach { m ->
                                            val isSelected = m in selectedMonths
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    userEditedMonths = true
                                                    val next = if (isSelected) selectedMonths - m else selectedMonths + m
                                                    selectedMonthsCsv = next.sorted().joinToString(",")
                                                },
                                                label = { Text(RecurrenceCalculator.monthShortLabel(m), fontSize = 12.sp) },
                                                modifier = Modifier.heightIn(min = 44.dp),
                                            )
                                        }
                                    }
                                    if (selectedMonths.isEmpty()) {
                                        val monthMax = maxIntervalFor(RecurrenceType.MONTHLY)
                                        IntervalStepperRow(
                                            label = "Every",
                                            value = repeatInterval.coerceIn(1, monthMax),
                                            unit = if (repeatInterval == 1) "month" else "months",
                                            min = 1,
                                            max = monthMax,
                                            onChange = { repeatInterval = it },
                                        )
                                    }
                                    IntervalStepperRow(
                                        label = "On day",
                                        value = repeatDayOfMonth.coerceIn(1, 31),
                                        unit = if (repeatDayOfMonth >= 29) "(clamps month end)" else "",
                                        min = 1,
                                        max = 31,
                                        onChange = {
                                            userEditedDayOfMonth = true
                                            repeatDayOfMonth = it
                                        },
                                    )
                                }
                                RecurrenceType.YEARLY -> {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        (1..12).forEach { m ->
                                            val isSelected = m in selectedMonths
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    userEditedMonths = true
                                                    val next = if (isSelected && selectedMonths.size > 1) {
                                                        selectedMonths - m
                                                    } else {
                                                        selectedMonths + m
                                                    }
                                                    selectedMonthsCsv = next.sorted().joinToString(",")
                                                },
                                                label = { Text(RecurrenceCalculator.monthShortLabel(m), fontSize = 12.sp) },
                                                modifier = Modifier.heightIn(min = 44.dp),
                                            )
                                        }
                                    }
                                    IntervalStepperRow(
                                        label = "On day",
                                        value = repeatDayOfMonth.coerceIn(1, 31),
                                        unit = if (repeatDayOfMonth >= 29) "(clamps Feb 28/29)" else "",
                                        min = 1,
                                        max = 31,
                                        onChange = {
                                            userEditedDayOfMonth = true
                                            repeatDayOfMonth = it
                                        },
                                    )
                                    val yearMax = maxIntervalFor(RecurrenceType.YEARLY)
                                    IntervalStepperRow(
                                        label = "Every",
                                        value = repeatInterval.coerceIn(1, yearMax),
                                        unit = if (repeatInterval == 1) "year" else "years",
                                        min = 1,
                                        max = yearMax,
                                        onChange = { repeatInterval = it },
                                    )
                                }
                                else -> Unit
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Repeat,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = RecurrenceCalculator.summaryText(
                                        rule = currentRecurrence,
                                        triggerAtMillis = pickedTimeMillis,
                                        is24Hour = is24Hour,
                                    ),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primary,
                                )
                            }
                            val previewPicked = pickedTimeMillis
                            if (previewPicked != null && LocalTimeParser.isValidFutureTrigger(previewPicked, nowMillis)) {
                                val (firstAlignedMillis, _) = RecurrenceCalculator.alignFirstTrigger(
                                    rule = currentRecurrence,
                                    desiredTriggerMillis = previewPicked,
                                    nowMillis = nowMillis,
                                )
                                Text(
                                    text = "First alarm: ${
                                        TimeFormatters.formatAlarmBadge(
                                            firstAlignedMillis,
                                            is24Hour = is24Hour,
                                            nowMillis = nowMillis,
                                        )
                                    }",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurfaceVariant,
                                    style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
                                )
                            }
                        }
                    }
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
                        if (isNoteMode) {
                            timeError = null
                            onSave(
                                noteText.trim(),
                                null,
                                activeRingtoneUri,
                                activeRingtoneTitle,
                                true,
                                RecurrenceRule.NONE,
                            )
                        } else {
                            val currentTime = pickedTimeMillis
                            when {
                                currentRecurrence.isRepeating && currentTime == null -> {
                                    timeError = "Choose a time for this repeating reminder."
                                }
                                currentTime != null && !LocalTimeParser.isValidFutureTrigger(currentTime) -> {
                                    timeError = "Alarm time is in the past. Choose a future time or tap Clear."
                                }
                                else -> {
                                    timeError = null
                                    onSave(
                                        noteText.trim(),
                                        currentTime,
                                        activeRingtoneUri,
                                        activeRingtoneTitle,
                                        false,
                                        currentRecurrence,
                                    )
                                }
                            }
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
                        text = when {
                            isNoteMode -> "Save Note"
                            pickedTimeMillis != null -> "Set Alarm"
                            else -> "Save Without Time"
                        },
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
                        onUserPickedTime(chosen)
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

private fun maxIntervalFor(type: RecurrenceType): Int = when (type) {
    RecurrenceType.EVERY_N_DAYS -> 365
    RecurrenceType.WEEKLY -> 52
    RecurrenceType.MONTHLY -> 24
    RecurrenceType.YEARLY -> 20
    RecurrenceType.DAILY, RecurrenceType.NONE -> 1
}

@Composable
private fun IntervalStepperRow(
    label: String,
    value: Int,
    unit: String,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
) {
    val colors = remindColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
        )
        OutlinedButton(
            onClick = { onChange((value - 1).coerceAtLeast(min)) },
            enabled = value > min,
            modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("-", fontWeight = FontWeight.Bold)
        }
        Text(
            text = value.toString(),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            style = androidx.compose.material3.LocalTextStyle.current.tabularNums(),
        )
        OutlinedButton(
            onClick = { onChange((value + 1).coerceAtMost(max)) },
            enabled = value < max,
            modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("+", fontWeight = FontWeight.Bold)
        }
        if (unit.isNotEmpty()) {
            Text(
                text = unit,
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModeRadioPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = remindColors()
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        color = if (selected) colors.primaryContainer else colors.surfaceLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) colors.primary else colors.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) colors.primary else colors.onSurfaceVariant,
            )
        }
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

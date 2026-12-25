package com.portfolio.remind.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.portfolio.remind.model.ApiProviderFormat
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.ConnectionTestResult
import com.portfolio.remind.model.ThemeMode
import com.portfolio.remind.ui.theme.remindColors
import com.portfolio.remind.voice.OnDeviceStreamingRecognizer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    transcriberDecryptFailed: Boolean,
    rewriteDecryptFailed: Boolean,
    secretSaveError: String?,
    transcriberTest: ConnectionTestResult?,
    rewriteTest: ConnectionTestResult?,
    testingTranscriber: Boolean,
    testingRewrite: Boolean,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearTranscriberKey: () -> Unit,
    onClearRewriteKey: () -> Unit,
    onTestTranscriber: () -> Unit,
    onTestRewrite: () -> Unit,
    onPickDefaultRingtone: () -> Unit,
    onRequestNotifications: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = remindColors()

    var onDeviceSpeechReady by remember { mutableStateOf(OnDeviceStreamingRecognizer.isOnDeviceSupported(context)) }
    var canScheduleExactAlarms by remember { mutableStateOf(readExactAlarmAllowed(context)) }
    var batteryUnrestricted by remember { mutableStateOf(readBatteryUnrestricted(context)) }
    var canFullScreen by remember { mutableStateOf(readFullScreenAllowed(context)) }
    var notificationsEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onDeviceSpeechReady = OnDeviceStreamingRecognizer.isOnDeviceSupported(context)
                canScheduleExactAlarms = readExactAlarmAllowed(context)
                batteryUnrestricted = readBatteryUnrestricted(context)
                canFullScreen = readFullScreenAllowed(context)
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var transcriberKeyDraft by remember(settings.transcriberApiKey) {
        mutableStateOf(settings.transcriberApiKey)
    }
    var rewriteKeyDraft by remember(settings.rewriteApiKey) {
        mutableStateOf(settings.rewriteApiKey)
    }
    var showTranscriberKey by remember { mutableStateOf(false) }
    var showRewriteKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.onSurface,
                )
            }
            Text(
                text = "Settings",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Power-Button Assistant & Samsung Galaxy S24 Setup
            item(key = "sec_assistant") {
                SettingsCard("POWER-BUTTON ASSISTANT (GALAXY S24)") {
                    Text(
                        text = "One UI 7: Settings > Advanced features > Side button > Long press > Digital assistant. On One UI 6.1, map side-key hold with Good Lock RegiStar or use the Home widget.",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant,
                    )
                    ActionRow("Default Digital Assistant", "Open settings") {
                        openSettingsIntent(context, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                    }
                    ActionRow(
                        title = "Exact Alarms",
                        buttonLabel = if (canScheduleExactAlarms) "Allowed" else "Allow",
                        ok = canScheduleExactAlarms,
                    ) {
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        openSettingsIntent(context, intent)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ActionRow(
                            title = "Full-Screen Lock-Screen Alarm",
                            buttonLabel = if (canFullScreen) "Allowed" else "Allow",
                            ok = canFullScreen,
                        ) {
                            val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            openSettingsIntent(context, intent)
                        }
                    }
                    ActionRow(
                        title = "Battery Unrestricted",
                        buttonLabel = if (batteryUnrestricted) "Active" else "Fix",
                        ok = batteryUnrestricted,
                    ) {
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        openSettingsIntent(context, intent)
                    }
                    ActionRow(
                        title = "Notification Permission",
                        buttonLabel = if (notificationsEnabled) "Allowed" else "Allow",
                        ok = notificationsEnabled,
                    ) {
                        onRequestNotifications()
                    }
                }
            }

            // 2. Transcriber Model API
            item(key = "sec_transcriber") {
                SettingsCard("TRANSCRIBER MODEL API") {
                    if (!secretSaveError.isNullOrBlank()) {
                        Text(
                            text = secretSaveError,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.error,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ApiProviderFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = settings.transcriberFormat == fmt,
                                onClick = {
                                    val changed = settings.transcriberFormat != fmt
                                    if (changed) {
                                        onClearTranscriberKey()
                                        transcriberKeyDraft = ""
                                    }
                                    onUpdateSettings { s ->
                                        s.copy(
                                            transcriberFormat = fmt,
                                            transcriberBaseUrl = defaultUrlFor(fmt, isTranscriber = true),
                                            transcriberModel = defaultModelFor(fmt, isTranscriber = true),
                                        )
                                    }
                                },
                                label = { Text(fmt.displayName, fontSize = 12.sp) },
                            )
                        }
                    }
                    if (settings.transcriberFormat != ApiProviderFormat.OFFLINE_ONLY) {
                        OutlinedTextField(
                            value = settings.transcriberBaseUrl,
                            onValueChange = { v -> onUpdateSettings { it.copy(transcriberBaseUrl = v) } },
                            label = { Text("Base URL (https://)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = settings.transcriberModel,
                            onValueChange = { v -> onUpdateSettings { it.copy(transcriberModel = v) } },
                            label = { Text("Model name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (transcriberDecryptFailed) {
                            Text(
                                text = "Stored key could not be decrypted. Enter a new key and tap Save Key.",
                                fontSize = 12.sp,
                                color = colors.error,
                            )
                        }
                        OutlinedTextField(
                            value = transcriberKeyDraft,
                            onValueChange = { transcriberKeyDraft = it },
                            label = { Text("API Key (Keystore encrypted)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrect = false,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val k = transcriberKeyDraft.trim()
                                    if (k.isEmpty()) onClearTranscriberKey()
                                    else onUpdateSettings { it.copy(transcriberApiKey = k) }
                                },
                            ),
                            visualTransformation = if (showTranscriberKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showTranscriberKey = !showTranscriberKey }) {
                                    Icon(
                                        imageVector = if (showTranscriberKey) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = "Toggle API key visibility",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val k = transcriberKeyDraft.trim()
                                    if (k.isEmpty()) onClearTranscriberKey()
                                    else onUpdateSettings { it.copy(transcriberApiKey = k) }
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Save Key", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (transcriberKeyDraft.isNotEmpty() || settings.transcriberApiKey.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        transcriberKeyDraft = ""
                                        onClearTranscriberKey()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Clear", fontSize = 12.sp, color = colors.error)
                                }
                            }
                        }
                    }
                    TestConnectionRow(
                        testing = testingTranscriber,
                        result = transcriberTest,
                        onTest = {
                            val k = transcriberKeyDraft.trim()
                            if (k != settings.transcriberApiKey && k.isNotEmpty()) {
                                onUpdateSettings { it.copy(transcriberApiKey = k) }
                            }
                            onTestTranscriber()
                        },
                    )
                }
            }

            // 3. Rewrite Model API
            item(key = "sec_rewrite") {
                SettingsCard("REWRITE MODEL API") {
                    ToggleRow(
                        title = "Clear-sentence rewrite",
                        subtitle = "Clean messy speech into a crisp reminder sentence",
                        checked = settings.clearSentenceRewrite,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(clearSentenceRewrite = c) } },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ApiProviderFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = settings.rewriteFormat == fmt,
                                onClick = {
                                    val changed = settings.rewriteFormat != fmt
                                    if (changed) {
                                        onClearRewriteKey()
                                        rewriteKeyDraft = ""
                                    }
                                    onUpdateSettings { s ->
                                        s.copy(
                                            rewriteFormat = fmt,
                                            rewriteBaseUrl = defaultUrlFor(fmt, isTranscriber = false),
                                            rewriteModel = defaultModelFor(fmt, isTranscriber = false),
                                        )
                                    }
                                },
                                label = { Text(fmt.displayName, fontSize = 12.sp) },
                            )
                        }
                    }
                    if (settings.rewriteFormat != ApiProviderFormat.OFFLINE_ONLY) {
                        OutlinedTextField(
                            value = settings.rewriteBaseUrl,
                            onValueChange = { v -> onUpdateSettings { it.copy(rewriteBaseUrl = v) } },
                            label = { Text("Base URL (https://)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = settings.rewriteModel,
                            onValueChange = { v -> onUpdateSettings { it.copy(rewriteModel = v) } },
                            label = { Text("Model name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (rewriteDecryptFailed) {
                            Text(
                                text = "Stored key could not be decrypted. Enter a new key and tap Save Key.",
                                fontSize = 12.sp,
                                color = colors.error,
                            )
                        }
                        OutlinedTextField(
                            value = rewriteKeyDraft,
                            onValueChange = { rewriteKeyDraft = it },
                            label = { Text("API Key (Keystore encrypted)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrect = false,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val k = rewriteKeyDraft.trim()
                                    if (k.isEmpty()) onClearRewriteKey()
                                    else onUpdateSettings { it.copy(rewriteApiKey = k) }
                                },
                            ),
                            visualTransformation = if (showRewriteKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showRewriteKey = !showRewriteKey }) {
                                    Icon(
                                        imageVector = if (showRewriteKey) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = "Toggle API key visibility",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val k = rewriteKeyDraft.trim()
                                    if (k.isEmpty()) onClearRewriteKey()
                                    else onUpdateSettings { it.copy(rewriteApiKey = k) }
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Save Key", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (rewriteKeyDraft.isNotEmpty() || settings.rewriteApiKey.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        rewriteKeyDraft = ""
                                        onClearRewriteKey()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Clear", fontSize = 12.sp, color = colors.error)
                                }
                            }
                        }
                    }
                    TestConnectionRow(
                        testing = testingRewrite,
                        result = rewriteTest,
                        onTest = {
                            val k = rewriteKeyDraft.trim()
                            if (k != settings.rewriteApiKey && k.isNotEmpty()) {
                                onUpdateSettings { it.copy(rewriteApiKey = k) }
                            }
                            onTestRewrite()
                        },
                    )
                }
            }

            // 4. Offline Local Voice & Fallback
            item(key = "sec_offline") {
                SettingsCard("OFFLINE LOCAL VOICE & FALLBACK") {
                    StatusLine(
                        title = "On-Device Speech Recognition",
                        value = if (onDeviceSpeechReady) "Available" else "Standard fallback",
                        ok = onDeviceSpeechReady,
                    )
                    StatusLine(
                        title = "Offline Rephraser & Time Parser",
                        value = "Always ready (< 5ms)",
                        ok = true,
                    )
                    ToggleRow(
                        title = "Prefer Live Streaming + Cloud Rewrite",
                        subtitle = "Shows words instantly while speaking; falls back offline automatically",
                        checked = settings.preferLiveStreaming,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(preferLiveStreaming = c) } },
                    )
                    ToggleRow(
                        title = "Local Voice Confirmations (TTS)",
                        subtitle = "Speaks saved status and alarm text using Android's offline voice",
                        checked = settings.speakConfirmations,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(speakConfirmations = c) } },
                    )
                    ActionRow("On-Device Speech Language Packs", "Manage") {
                        openSettingsIntent(context, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                    }
                }
            }

            // 5. Alarm & Appearance
            item(key = "sec_alarm") {
                SettingsCard("ALARM & APPEARANCE") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onPickDefaultRingtone),
                        color = colors.surfaceLow,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = colors.primary)
                                Column {
                                    Text("Default Alarm Ringtone", fontSize = 12.sp, color = colors.onSurfaceVariant)
                                    Text(
                                        text = settings.defaultRingtoneTitle,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                    )
                                }
                            }
                            Text("Choose", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                        }
                    }
                    ToggleRow(
                        title = "Ring even on silent or vibrate",
                        subtitle = "Temporarily lifts alarm volume when muted and restores it afterward",
                        checked = settings.ringOnSilent,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(ringOnSilent = c) } },
                    )
                    Text(
                        text = "Snooze duration",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15).forEach { mins ->
                            FilterChip(
                                selected = settings.snoozeMinutes == mins,
                                onClick = { onUpdateSettings { it.copy(snoozeMinutes = mins) } },
                                label = { Text("$mins min") },
                            )
                        }
                    }
                    Text(
                        text = "Theme",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                label = { Text(mode.displayName, fontSize = 12.sp) },
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = remindColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceCard,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = colors.primary,
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = remindColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Text(subtitle, fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActionRow(
    title: String,
    buttonLabel: String,
    ok: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = remindColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (ok) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
        }
        OutlinedButton(onClick = onClick, shape = RoundedCornerShape(12.dp)) {
            Text(buttonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StatusLine(title: String, value: String, ok: Boolean) {
    val colors = remindColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 13.sp, color = colors.onSurface)
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (ok) colors.success else colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun TestConnectionRow(
    testing: Boolean,
    result: ConnectionTestResult?,
    onTest: () -> Unit,
) {
    val colors = remindColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onTest,
            enabled = !testing,
            shape = RoundedCornerShape(12.dp),
        ) {
            if (testing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("Test Connection", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (result != null) {
            Text(
                text = result.message,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (result.ok) colors.success else colors.error,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun readExactAlarmAllowed(context: Context): Boolean {
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    return am.canScheduleExactAlarms()
}

private fun readBatteryUnrestricted(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun readFullScreenAllowed(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.canUseFullScreenIntent()
    } else {
        true
    }
}

private fun defaultUrlFor(format: ApiProviderFormat, isTranscriber: Boolean): String = when (format) {
    ApiProviderFormat.OPENAI_COMPATIBLE -> "https://api.groq.com/openai/v1"
    ApiProviderFormat.GEMINI -> "https://generativelanguage.googleapis.com"
    ApiProviderFormat.OFFLINE_ONLY -> if (isTranscriber) "on-device" else "offline-local"
}

private fun defaultModelFor(format: ApiProviderFormat, isTranscriber: Boolean): String = when (format) {
    ApiProviderFormat.OPENAI_COMPATIBLE -> if (isTranscriber) "whisper-large-v3-turbo" else "llama-3.1-8b-instant"
    ApiProviderFormat.GEMINI -> "gemini-2.5-flash"
    ApiProviderFormat.OFFLINE_ONLY -> if (isTranscriber) "on-device-speech" else "local-rephraser"
}

private fun openSettingsIntent(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(fallback)
        } catch (_: Throwable) {
        }
    }
}

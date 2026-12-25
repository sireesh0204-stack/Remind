package com.portfolio.remind.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.portfolio.remind.domain.CloudVoicePipeline
import com.portfolio.remind.domain.ModelDropdownHelper
import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.AppSettings
import com.portfolio.remind.model.DiscoveredModel
import com.portfolio.remind.model.ThemeMode
import com.portfolio.remind.ui.theme.remindColors
import com.portfolio.remind.voice.OnDeviceStreamingRecognizer
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    providerHasKey: Map<String, Boolean>,
    decryptFailedProviders: Set<String>,
    secretSaveError: String?,
    busyProviderId: String?,
    statusBanner: Pair<String, Boolean>?,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSelectVoiceModel: (providerId: String, modelId: String) -> Unit,
    onSelectRewriteModel: (providerId: String, modelId: String) -> Unit,
    onSetUseDifferentRewriteProvider: (Boolean) -> Unit,
    onUpsertProvider: (ApiProviderProfile, Boolean) -> Unit,
    onRemoveProvider: (String) -> Unit,
    onSaveKeyAndFetch: (profile: ApiProviderProfile, rawKey: String, forVoice: Boolean) -> Unit,
    onClearProviderKey: (String) -> Unit,
    onTestGeminiLiveWs: (ApiProviderProfile) -> Unit,
    onDismissBanner: () -> Unit,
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

    var expandedVoiceProviderId by remember { mutableStateOf<String?>(settings.activeVoiceProviderId) }
    var expandedRewriteProviderId by remember { mutableStateOf<String?>(settings.activeRewriteProviderId) }
    var showAddProviderDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ApiProviderProfile?>(null) }

    val voiceProviders = remember(settings.providers) {
        settings.providers.filter { p ->
            p.type == ApiProviderType.LOCAL_ON_DEVICE ||
                p.voiceModels.isNotEmpty() ||
                !ApiProviderProfile.isBuiltInId(p.id)
        }
    }
    val rewriteProviders = remember(settings.providers) {
        settings.providers.filter { p ->
            p.type == ApiProviderType.LOCAL_ON_DEVICE ||
                p.rewriteModels.isNotEmpty() ||
                !ApiProviderProfile.isBuiltInId(p.id)
        }
    }
    val activeVoiceProvider = settings.activeVoiceProvider()
    val anyBusy = busyProviderId != null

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
            // Optional status banner
            if (statusBanner != null || !secretSaveError.isNullOrBlank()) {
                item(key = "sec_banner") {
                    val text = statusBanner?.first ?: secretSaveError.orEmpty()
                    val isErr = statusBanner?.second ?: true
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = if (isErr) colors.errorContainer else colors.successContainer,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (isErr) colors.error else colors.success),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = text,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isErr) colors.error else colors.success,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissBanner, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = if (isErr) colors.error else colors.success,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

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

            // 2. Live Transcribe Providers (VoiceFlow-style expandable accordion)
            item(key = "sec_transcribe_providers") {
                SettingsCard("LIVE TRANSCRIBE PROVIDERS") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Tap a provider to enter its API key, fetch models, and pick a live transcriber.",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { showAddProviderDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Custom", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        voiceProviders.forEach { profile ->
                            val isActive = settings.activeVoiceProviderId == profile.id
                            val isExpanded = expandedVoiceProviderId == profile.id
                            val isLocal = profile.type == ApiProviderType.LOCAL_ON_DEVICE
                            val hasKey = providerHasKey[profile.id] == true
                            val decryptFailed = profile.id in decryptFailedProviders
                            val isBusy = busyProviderId == profile.id

                            ProviderAccordionCard(
                                profile = profile,
                                isActive = isActive,
                                isExpanded = isExpanded,
                                hasKey = hasKey,
                                isBusy = isBusy,
                                anyBusy = anyBusy,
                                subtitle = if (isLocal) {
                                    "Free · On-device speech (${if (onDeviceSpeechReady) "Available" else "Fallback"})"
                                } else {
                                    "${profile.voiceModels.size} transcribe models"
                                },
                                canDelete = !ApiProviderProfile.isBuiltInId(profile.id),
                                onToggleExpand = {
                                    expandedVoiceProviderId = if (isExpanded) null else profile.id
                                    if (!isActive) {
                                        val firstModel = when {
                                            isLocal -> ApiProviderProfile.LOCAL_VOICE_MODEL_ID
                                            profile.id == ApiProviderProfile.DEFAULT_GEMINI_ID -> ApiProviderProfile.DEFAULT_VOICE_MODEL_ID
                                            else -> profile.voiceModels.firstOrNull()?.id.orEmpty()
                                        }
                                        if (firstModel.isNotEmpty()) {
                                            onSelectVoiceModel(profile.id, firstModel)
                                        }
                                    }
                                },
                                onDelete = { onRemoveProvider(profile.id) },
                            ) {
                                if (isLocal) {
                                    StatusLine(
                                        title = "Android On-Device Speech",
                                        value = if (onDeviceSpeechReady) "Available" else "Standard fallback",
                                        ok = onDeviceSpeechReady,
                                    )
                                    ActionRow("On-Device Language Packs", "Manage") {
                                        openSettingsIntent(context, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                                    }
                                } else {
                                    InlineCloudProviderConfig(
                                        profile = profile,
                                        hasKey = hasKey,
                                        decryptFailed = decryptFailed,
                                        anyBusy = anyBusy,
                                        onSaveAndFetch = { key -> onSaveKeyAndFetch(profile, key, true) },
                                        onClearKey = { onClearProviderKey(profile.id) },
                                        onEditEndpoint = { editingProvider = profile },
                                        onTestLiveWs = if (profile.type == ApiProviderType.GEMINI) {
                                            { onTestGeminiLiveWs(profile) }
                                        } else {
                                            null
                                        },
                                    )

                                    val defaultVoiceId = if (profile.type == ApiProviderType.GEMINI) {
                                        ApiProviderProfile.DEFAULT_VOICE_MODEL_ID
                                    } else {
                                        profile.voiceModels.firstOrNull()?.id.orEmpty()
                                    }
                                    val orderedVoiceModels = remember(profile, defaultVoiceId) {
                                        ModelDropdownHelper.buildVoiceModels(profile, defaultVoiceId)
                                    }
                                    ModelDropdownPicker(
                                        pickerTitle = "${profile.name} Transcribe Models",
                                        searchPlaceholder = "Search transcribe models...",
                                        selectedModelId = if (isActive) settings.activeVoiceModelId else defaultVoiceId,
                                        defaultModelId = defaultVoiceId,
                                        models = orderedVoiceModels,
                                        showTransportBadge = true,
                                        emptyHint = "Save key & fetch models",
                                        onSelectModel = { modelId -> onSelectVoiceModel(profile.id, modelId) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Clear-Sentence Rewrite (shares Voice provider & key unless checkbox is enabled)
            item(key = "sec_rewrite_providers") {
                SettingsCard("CLEAR-SENTENCE REWRITE") {
                    ToggleRow(
                        title = "Clear-sentence rewrite",
                        subtitle = "Convert messy speech into one crisp reminder sentence with alarm time",
                        checked = settings.clearSentenceRewrite,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(clearSentenceRewrite = c) } },
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceLow)
                            .clickable {
                                val next = !settings.useDifferentRewriteProvider
                                onSetUseDifferentRewriteProvider(next)
                                if (next) expandedRewriteProviderId = settings.activeRewriteProviderId
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = settings.useDifferentRewriteProvider,
                            onCheckedChange = { checked ->
                                onSetUseDifferentRewriteProvider(checked)
                                if (checked) expandedRewriteProviderId = settings.activeRewriteProviderId
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use a different provider for Rewrite",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = if (settings.useDifferentRewriteProvider) {
                                    "Pick any provider below with its own API key"
                                } else {
                                    "Reusing ${activeVoiceProvider?.name ?: "Voice"} provider & key"
                                },
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    if (!settings.useDifferentRewriteProvider) {
                        val shared = activeVoiceProvider
                        if (shared != null) {
                            if (shared.type == ApiProviderType.LOCAL_ON_DEVICE) {
                                StatusLine("Offline Rule Rephraser", "Always ready (< 5ms)", ok = true)
                            } else {
                                val defaultRewriteId = if (shared.type == ApiProviderType.GEMINI) {
                                    ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
                                } else {
                                    shared.rewriteModels.firstOrNull()?.id.orEmpty()
                                }
                                val orderedRewriteModels = remember(shared, defaultRewriteId) {
                                    ModelDropdownHelper.buildRewriteModels(shared, defaultRewriteId)
                                }
                                val selectedRewriteId = if (
                                    settings.activeRewriteProviderId == shared.id &&
                                    orderedRewriteModels.any { it.id == settings.activeRewriteModelId }
                                ) {
                                    settings.activeRewriteModelId
                                } else {
                                    defaultRewriteId
                                }
                                ModelDropdownPicker(
                                    pickerTitle = "${shared.name} Rewrite Models",
                                    searchPlaceholder = "Search rewrite models...",
                                    selectedModelId = selectedRewriteId,
                                    defaultModelId = defaultRewriteId,
                                    models = orderedRewriteModels,
                                    showTransportBadge = false,
                                    emptyHint = "No rewrite models on ${shared.name}",
                                    onSelectModel = { modelId -> onSelectRewriteModel(shared.id, modelId) },
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rewriteProviders.forEach { profile ->
                                val isActive = settings.activeRewriteProviderId == profile.id
                                val isExpanded = expandedRewriteProviderId == profile.id
                                val isLocal = profile.type == ApiProviderType.LOCAL_ON_DEVICE
                                val hasKey = providerHasKey[profile.id] == true
                                val decryptFailed = profile.id in decryptFailedProviders
                                val isBusy = busyProviderId == profile.id

                                ProviderAccordionCard(
                                    profile = profile,
                                    isActive = isActive,
                                    isExpanded = isExpanded,
                                    hasKey = hasKey,
                                    isBusy = isBusy,
                                    anyBusy = anyBusy,
                                    subtitle = if (isLocal) {
                                        "Free · Rule rephraser (< 5ms)"
                                    } else {
                                        "${profile.rewriteModels.size} rewrite models"
                                    },
                                    canDelete = !ApiProviderProfile.isBuiltInId(profile.id),
                                    onToggleExpand = {
                                        expandedRewriteProviderId = if (isExpanded) null else profile.id
                                        if (!isActive) {
                                            val firstModel = when {
                                                isLocal -> ApiProviderProfile.LOCAL_REWRITE_MODEL_ID
                                                profile.id == ApiProviderProfile.DEFAULT_GEMINI_ID -> ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
                                                else -> profile.rewriteModels.firstOrNull()?.id.orEmpty()
                                            }
                                            if (firstModel.isNotEmpty()) {
                                                onSelectRewriteModel(profile.id, firstModel)
                                            }
                                        }
                                    },
                                    onDelete = { onRemoveProvider(profile.id) },
                                ) {
                                    if (isLocal) {
                                        StatusLine("Offline Rule Rephraser", "Always ready (< 5ms)", ok = true)
                                    } else {
                                        InlineCloudProviderConfig(
                                            profile = profile,
                                            hasKey = hasKey,
                                            decryptFailed = decryptFailed,
                                            anyBusy = anyBusy,
                                            onSaveAndFetch = { key -> onSaveKeyAndFetch(profile, key, false) },
                                            onClearKey = { onClearProviderKey(profile.id) },
                                            onEditEndpoint = { editingProvider = profile },
                                            onTestLiveWs = null,
                                        )
                                        val defaultRewriteId = if (profile.type == ApiProviderType.GEMINI) {
                                            ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
                                        } else {
                                            profile.rewriteModels.firstOrNull()?.id.orEmpty()
                                        }
                                        val orderedRewriteModels = remember(profile, defaultRewriteId) {
                                            ModelDropdownHelper.buildRewriteModels(profile, defaultRewriteId)
                                        }
                                        ModelDropdownPicker(
                                            pickerTitle = "${profile.name} Rewrite Models",
                                            searchPlaceholder = "Search rewrite models...",
                                            selectedModelId = if (isActive) settings.activeRewriteModelId else defaultRewriteId,
                                            defaultModelId = defaultRewriteId,
                                            models = orderedRewriteModels,
                                            showTransportBadge = false,
                                            emptyHint = "Save key & fetch models",
                                            onSelectModel = { modelId -> onSelectRewriteModel(profile.id, modelId) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Alarm & Appearance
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
                    ToggleRow(
                        title = "Local Voice Confirmations (TTS)",
                        subtitle = "Speaks saved status and alarm text using Android's offline voice",
                        checked = settings.speakConfirmations,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(speakConfirmations = c) } },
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

    if (showAddProviderDialog) {
        ProviderEditorDialog(
            initial = null,
            onDismiss = { showAddProviderDialog = false },
            onSave = { name, url ->
                val profile = ApiProviderProfile(
                    id = "custom_${UUID.randomUUID().toString().take(8)}",
                    name = name,
                    type = ApiProviderType.OPENAI_COMPATIBLE,
                    baseUrl = url,
                )
                onUpsertProvider(profile, false)
                expandedVoiceProviderId = profile.id
                showAddProviderDialog = false
            },
        )
    }

    editingProvider?.let { target ->
        ProviderEditorDialog(
            initial = target,
            onDismiss = { editingProvider = null },
            onSave = { name, url ->
                onUpsertProvider(target.copy(name = name, baseUrl = url), false)
                editingProvider = null
            },
        )
    }
}

@Composable
private fun ProviderAccordionCard(
    profile: ApiProviderProfile,
    isActive: Boolean,
    isExpanded: Boolean,
    hasKey: Boolean,
    isBusy: Boolean,
    anyBusy: Boolean,
    subtitle: String,
    canDelete: Boolean,
    onToggleExpand: () -> Unit,
    onDelete: () -> Unit,
    expandedContent: @Composable () -> Unit,
) {
    val colors = remindColors()
    val isLocal = profile.type == ApiProviderType.LOCAL_ON_DEVICE
    val chevron by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(160),
        label = "chev_${profile.id}",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        color = if (isActive) colors.primaryContainer.copy(alpha = 0.55f) else colors.surfaceLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = profile.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isActive) {
                            Surface(color = colors.primary, shape = RoundedCornerShape(999.dp)) {
                                Text(
                                    text = "Active",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (isLocal) {
                            Surface(color = colors.successContainer, shape = RoundedCornerShape(999.dp)) {
                                Text(
                                    text = "Free",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.success,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        } else if (hasKey) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(colors.success),
                            )
                        }
                    }
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.primary,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    if (canDelete) {
                        IconButton(onClick = onDelete, enabled = !anyBusy, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove provider",
                                tint = colors.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(chevron),
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn(tween(140)) + expandVertically(),
                exit = fadeOut(tween(100)) + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                    expandedContent()
                }
            }
        }
    }
}

@Composable
private fun InlineCloudProviderConfig(
    profile: ApiProviderProfile,
    hasKey: Boolean,
    decryptFailed: Boolean,
    anyBusy: Boolean,
    onSaveAndFetch: (String) -> Unit,
    onClearKey: () -> Unit,
    onEditEndpoint: () -> Unit,
    onTestLiveWs: (() -> Unit)?,
) {
    val colors = remindColors()
    var keyDraft by remember(profile.id) { mutableStateOf("") }
    var showKey by remember(profile.id) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Endpoint: ${profile.normalizedBaseUrl()}",
                fontSize = 10.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Edit URL",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (anyBusy) colors.onSurfaceVariant else colors.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !anyBusy, onClick = onEditEndpoint)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        if (decryptFailed) {
            Text(
                text = "Stored key could not be decrypted. Enter a new key below.",
                fontSize = 11.sp,
                color = colors.error,
            )
        }

        OutlinedTextField(
            value = keyDraft,
            onValueChange = { keyDraft = it },
            placeholder = {
                Text(
                    text = if (hasKey) {
                        "Encrypted key saved · paste to replace"
                    } else {
                        "Paste ${profile.name} API key..."
                    },
                    fontSize = 11.sp,
                )
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrect = false,
            ),
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "Toggle key visibility",
                    )
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = {
                    val toSave = keyDraft
                    onSaveAndFetch(toSave)
                    if (toSave.isNotBlank()) keyDraft = ""
                },
                enabled = !anyBusy && (keyDraft.isNotBlank() || hasKey),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (keyDraft.isNotBlank()) "Save Key & Fetch" else "Fetch Models",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (onTestLiveWs != null) {
                OutlinedButton(
                    onClick = onTestLiveWs,
                    enabled = !anyBusy && hasKey,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text("Test Live WS", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (hasKey) {
                OutlinedButton(
                    onClick = onClearKey,
                    enabled = !anyBusy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text("Clear", fontSize = 11.sp, color = colors.error)
                }
            }
        }
    }
}

@Composable
private fun ModelDropdownPicker(
    pickerTitle: String,
    searchPlaceholder: String,
    selectedModelId: String,
    defaultModelId: String,
    models: List<DiscoveredModel>,
    showTransportBadge: Boolean,
    emptyHint: String,
    onSelectModel: (String) -> Unit,
) {
    val colors = remindColors()
    var expanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val selectedModel = models.firstOrNull { it.id == selectedModelId }
    val isDefault = defaultModelId.isNotBlank() && selectedModelId == defaultModelId

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = models.isNotEmpty()) {
                searchQuery = ""
                expanded = true
            },
        color = colors.surfaceCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (expanded) colors.primary else colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = selectedModelId.ifBlank { emptyHint },
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = if (selectedModelId.isNotBlank()) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isDefault) {
                        Surface(color = colors.primaryContainer, shape = RoundedCornerShape(999.dp)) {
                            Text(
                                text = "Default",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (showTransportBadge && selectedModel?.voiceTransport != null) {
                        Text(
                            text = selectedModel.voiceTransport.badge,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.success,
                        )
                    } else if (models.isNotEmpty()) {
                        Text(
                            text = "${models.size} ${if (models.size == 1) "model" else "models"} · Tap to search",
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Choose model",
                tint = colors.onSurfaceVariant,
            )
        }
    }

    if (expanded) {
        val filtered = remember(models, searchQuery) {
            ModelDropdownHelper.filterByKeyword(models, searchQuery)
        }
        Dialog(
            onDismissRequest = { expanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .imePadding(),
                color = colors.surfaceCard,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = pickerTitle,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        IconButton(onClick = { expanded = false }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.onSurfaceVariant)
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(searchPlaceholder, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filtered, key = { it.id }) { model ->
                            val isSelected = model.id == selectedModelId
                            val isItemDefault = model.id == defaultModelId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onSelectModel(model.id)
                                        expanded = false
                                    },
                                color = if (isSelected) colors.primaryContainer else colors.surfaceLow,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = model.id,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (isItemDefault) {
                                                Text(
                                                    text = "Default",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.primary,
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = model.displayName,
                                                fontSize = 11.sp,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (showTransportBadge && model.voiceTransport != null) {
                                                Text(
                                                    text = model.voiceTransport.badge,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.success,
                                                )
                                            }
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = colors.primary,
                                        )
                                    }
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
private fun ProviderEditorDialog(
    initial: ApiProviderProfile?,
    onDismiss: () -> Unit,
    onSave: (name: String, baseUrl: String) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.baseUrl ?: "https://") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Custom Provider" else "Edit Endpoint") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Provider name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text("Base URL (https://)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error.orEmpty(), fontSize = 12.sp, color = remindColors().error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cleanName = name.trim()
                val validUrl = runCatching { CloudVoicePipeline.validateHttpsBaseUrl(url) }.getOrNull()
                when {
                    cleanName.isEmpty() -> error = "Enter a provider name."
                    validUrl == null -> error = "Enter a valid https:// base URL."
                    else -> onSave(cleanName, validUrl)
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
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

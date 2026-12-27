package com.portfolio.remind.ui

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrightnessAuto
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import com.portfolio.remind.ui.components.AmbientBackdrop
import com.portfolio.remind.ui.components.SpecularSurface
import com.portfolio.remind.ui.theme.RemindTextStyles
import com.portfolio.remind.ui.theme.paletteFor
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
    onSaveKeyAndFetch: (profile: ApiProviderProfile, rawKey: String, forVoice: Boolean, onSaved: (Boolean) -> Unit) -> Unit,
    onClearProviderKey: (String) -> Unit,
    onTestGeminiLiveWs: (ApiProviderProfile) -> Unit,
    onDismissBanner: () -> Unit,
    onPickDefaultRingtone: () -> Unit,
    onRequestNotifications: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(enabled = true) { onBack() }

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

    var expandedVoiceProviderId by rememberSaveable { mutableStateOf<String?>(settings.activeVoiceProviderId) }
    var expandedRewriteProviderId by rememberSaveable { mutableStateOf<String?>(settings.activeRewriteProviderId) }
    var showAddProviderDialog by rememberSaveable { mutableStateOf(false) }
    var editingProviderId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteProviderId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingClearKeyProviderId by rememberSaveable { mutableStateOf<String?>(null) }

    val editingProvider = editingProviderId?.let { id -> settings.providers.firstOrNull { it.id == id } }
    val pendingDeleteProvider = pendingDeleteProviderId?.let { id -> settings.providers.firstOrNull { it.id == id } }
    val pendingClearKeyProvider = pendingClearKeyProviderId?.let { id -> settings.providers.firstOrNull { it.id == id } }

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

    AmbientBackdrop(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .windowInsetsPadding(WindowInsets.displayCutout)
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
                    SpecularSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        containerColor = if (isErr) colors.errorContainer else colors.successContainer,
                        borderAccent = if (isErr) colors.error.copy(alpha = 0.7f) else colors.success.copy(alpha = 0.7f),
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
                            IconButton(onClick = onDismissBanner, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = if (isErr) colors.error else colors.success,
                                    modifier = Modifier.size(18.dp),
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
                        requestIgnoreBatteryOptimizations(context)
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

                            val defaultVoiceModelId = when {
                                isLocal -> ApiProviderProfile.LOCAL_VOICE_MODEL_ID
                                profile.id == ApiProviderProfile.DEFAULT_GEMINI_ID -> ApiProviderProfile.DEFAULT_VOICE_MODEL_ID
                                else -> profile.voiceModels.firstOrNull()?.id.orEmpty()
                            }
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
                                    pluralModelCount(profile.voiceModels.size, "transcribe")
                                },
                                canDelete = !ApiProviderProfile.isBuiltInId(profile.id),
                                onToggleExpand = {
                                    expandedVoiceProviderId = if (isExpanded) null else profile.id
                                },
                                onDelete = { pendingDeleteProviderId = profile.id },
                            ) {
                                if (!isActive) {
                                    OutlinedButton(
                                        onClick = {
                                            if (defaultVoiceModelId.isNotEmpty()) {
                                                onSelectVoiceModel(profile.id, defaultVoiceModelId)
                                            }
                                        },
                                        enabled = !anyBusy && defaultVoiceModelId.isNotEmpty() && (isLocal || hasKey),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            text = if (isLocal || hasKey) {
                                                "Use ${profile.name} for Transcribe"
                                            } else {
                                                "Save API key to activate"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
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
                                        onSaveAndFetch = { key, onSaved ->
                                            onSaveKeyAndFetch(profile, key, true, onSaved)
                                        },
                                        onClearKey = { pendingClearKeyProviderId = profile.id },
                                        onEditEndpoint = { editingProviderId = profile.id },
                                        onTestLiveWs = if (profile.type == ApiProviderType.GEMINI) {
                                            { onTestGeminiLiveWs(profile) }
                                        } else {
                                            null
                                        },
                                    )

                                    val orderedVoiceModels = remember(profile, defaultVoiceModelId) {
                                        ModelDropdownHelper.buildVoiceModels(profile, defaultVoiceModelId)
                                    }
                                    ModelDropdownPicker(
                                        pickerTitle = "${profile.name} Transcribe Models",
                                        searchPlaceholder = "Search transcribe models...",
                                        selectedModelId = if (isActive) settings.activeVoiceModelId else defaultVoiceModelId,
                                        defaultModelId = defaultVoiceModelId,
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

                    val rewriteEnabled = settings.clearSentenceRewrite
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = if (rewriteEnabled) 1f else 0.45f },
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceLow)
                                .clickable(enabled = rewriteEnabled) {
                                    val next = !settings.useDifferentRewriteProvider
                                    onSetUseDifferentRewriteProvider(next)
                                    if (next) expandedRewriteProviderId = settings.activeRewriteProviderId
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = settings.useDifferentRewriteProvider,
                                enabled = rewriteEnabled,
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
                                        enabled = rewriteEnabled,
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
                                    val defaultRewriteModelId = when {
                                        isLocal -> ApiProviderProfile.LOCAL_REWRITE_MODEL_ID
                                        profile.id == ApiProviderProfile.DEFAULT_GEMINI_ID -> ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID
                                        else -> profile.rewriteModels.firstOrNull()?.id.orEmpty()
                                    }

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
                                            pluralModelCount(profile.rewriteModels.size, "rewrite")
                                        },
                                        canDelete = !ApiProviderProfile.isBuiltInId(profile.id),
                                        onToggleExpand = {
                                            if (rewriteEnabled) {
                                                expandedRewriteProviderId = if (isExpanded) null else profile.id
                                            }
                                        },
                                        onDelete = { pendingDeleteProviderId = profile.id },
                                    ) {
                                        if (!isActive) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (defaultRewriteModelId.isNotEmpty()) {
                                                        onSelectRewriteModel(profile.id, defaultRewriteModelId)
                                                    }
                                                },
                                                enabled = rewriteEnabled && !anyBusy && defaultRewriteModelId.isNotEmpty() && (isLocal || hasKey),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            ) {
                                                Text(
                                                    text = if (isLocal || hasKey) {
                                                        "Use ${profile.name} for Rewrite"
                                                    } else {
                                                        "Save API key to activate"
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                        if (isLocal) {
                                            StatusLine("Offline Rule Rephraser", "Always ready (< 5ms)", ok = true)
                                        } else {
                                            InlineCloudProviderConfig(
                                                profile = profile,
                                                hasKey = hasKey,
                                                decryptFailed = decryptFailed,
                                                anyBusy = anyBusy || !rewriteEnabled,
                                                onSaveAndFetch = { key, onSaved ->
                                                    onSaveKeyAndFetch(profile, key, false, onSaved)
                                                },
                                                onClearKey = { pendingClearKeyProviderId = profile.id },
                                                onEditEndpoint = { editingProviderId = profile.id },
                                                onTestLiveWs = null,
                                            )
                                            val orderedRewriteModels = remember(profile, defaultRewriteModelId) {
                                                ModelDropdownHelper.buildRewriteModels(profile, defaultRewriteModelId)
                                            }
                                            ModelDropdownPicker(
                                                pickerTitle = "${profile.name} Rewrite Models",
                                                searchPlaceholder = "Search rewrite models...",
                                                selectedModelId = if (isActive) settings.activeRewriteModelId else defaultRewriteModelId,
                                                defaultModelId = defaultRewriteModelId,
                                                models = orderedRewriteModels,
                                                showTransportBadge = false,
                                                emptyHint = "Save key & fetch models",
                                                enabled = rewriteEnabled,
                                                onSelectModel = { modelId -> onSelectRewriteModel(profile.id, modelId) },
                                            )
                                        }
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
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = colors.primary)
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    Text("Default Alarm Ringtone", fontSize = 12.sp, color = colors.onSurfaceVariant)
                                    Text(
                                        text = settings.defaultRingtoneTitle,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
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
                        text = "THEME GALLERY",
                        style = RemindTextStyles.hudLabel,
                        color = colors.onSurfaceVariant,
                    )
                    ThemeGalleryPicker(
                        selected = settings.themeMode,
                        onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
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
            onDismiss = { editingProviderId = null },
            onSave = { name, url ->
                onUpsertProvider(target.copy(name = name, baseUrl = url), false)
                editingProviderId = null
            },
        )
    }

    pendingDeleteProvider?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteProviderId = null },
            title = { Text("Remove ${target.name}?") },
            text = { Text("This deletes the custom provider and its saved API key.") },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveProvider(target.id)
                    pendingDeleteProviderId = null
                }) {
                    Text("Remove", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteProviderId = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    pendingClearKeyProvider?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingClearKeyProviderId = null },
            title = { Text("Clear API key?") },
            text = { Text("Remove the encrypted API key stored for ${target.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    onClearProviderKey(target.id)
                    pendingClearKeyProviderId = null
                }) {
                    Text("Clear key", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearKeyProviderId = null }) {
                    Text("Cancel")
                }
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

    SpecularSurface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        containerColor = if (isActive) colors.primaryContainer.copy(alpha = 0.55f) else colors.surfaceLow,
        borderAccent = if (isActive) colors.primary.copy(alpha = 0.8f) else null,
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
                            modifier = Modifier.weight(1f, fill = false),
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
                                    .background(colors.success)
                                    .semantics { contentDescription = "API key saved" },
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
                        IconButton(onClick = onDelete, enabled = !anyBusy, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove provider",
                                tint = colors.error,
                                modifier = Modifier.size(20.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineCloudProviderConfig(
    profile: ApiProviderProfile,
    hasKey: Boolean,
    decryptFailed: Boolean,
    anyBusy: Boolean,
    onSaveAndFetch: (rawKey: String, onSaved: (Boolean) -> Unit) -> Unit,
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
            TextButton(
                onClick = onEditEndpoint,
                enabled = !anyBusy,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Edit URL",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (anyBusy) colors.onSurfaceVariant else colors.primary,
                )
            }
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

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                onClick = {
                    val toSave = keyDraft
                    onSaveAndFetch(toSave) { ok ->
                        if (ok && toSave.isNotBlank() && keyDraft == toSave) {
                            keyDraft = ""
                        }
                    }
                },
                enabled = !anyBusy && (keyDraft.isNotBlank() || hasKey),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Test Live WS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (hasKey) {
                OutlinedButton(
                    onClick = onClearKey,
                    enabled = !anyBusy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Clear", fontSize = 12.sp, color = colors.error)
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
    enabled: Boolean = true,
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
            .clickable(enabled = enabled && models.isNotEmpty()) {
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
                tint = colors.onSurfaceVariant.copy(alpha = if (models.isEmpty() || !enabled) 0.35f else 1f),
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
            SpecularSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .imePadding()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .heightIn(max = 460.dp),
                shape = RoundedCornerShape(26.dp),
                containerColor = colors.surfaceElevated,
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(onClick = { expanded = false }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.onSurfaceVariant)
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(searchPlaceholder, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (searchQuery.isBlank()) {
                                    "No models available."
                                } else {
                                    "No models match \"$searchQuery\"."
                                },
                                fontSize = 13.sp,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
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
                                                    modifier = Modifier.weight(1f, fill = false),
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
                                                    modifier = Modifier.weight(1f, fill = false),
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
}

@Composable
private fun ProviderEditorDialog(
    initial: ApiProviderProfile?,
    onDismiss: () -> Unit,
    onSave: (name: String, baseUrl: String) -> Unit,
) {
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var url by rememberSaveable(initial?.id) { mutableStateOf(initial?.baseUrl ?: "https://") }
    var error by rememberSaveable(initial?.id) { mutableStateOf<String?>(null) }
    val defaultUrl = remember(initial?.id) {
        initial?.id?.let { id ->
            ApiProviderProfile.defaultBuiltInProviders().firstOrNull { it.id == id }?.baseUrl
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Custom Provider" else "Edit Endpoint") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Provider name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text("Base URL (https://)") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrect = false,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (defaultUrl != null && url.trim() != defaultUrl) {
                    TextButton(
                        onClick = { url = defaultUrl; error = null },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Reset to default URL")
                    }
                }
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
    SpecularSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surfaceCard.copy(alpha = if (colors.isDark) 0.90f else 0.98f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = RemindTextStyles.hudLabel,
                color = colors.primary,
            )
            content()
        }
    }
}

@Composable
private fun ThemeGalleryPicker(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
) {
    val colors = remindColors()
    val systemSelected = selected == ThemeMode.SYSTEM_ADAPTIVE
    val systemBorder by animateColorAsState(
        targetValue = if (systemSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.65f),
        animationSpec = tween(220),
        label = "sysThemeBorder",
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SpecularSurface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    this.selected = systemSelected
                    this.role = Role.RadioButton
                },
            shape = RoundedCornerShape(18.dp),
            containerColor = if (systemSelected) colors.primaryContainer.copy(alpha = 0.72f) else colors.surfaceLow,
            borderAccent = systemBorder,
            borderWidth = if (systemSelected) 1.5.dp else 1.dp,
            onClick = { onSelect(ThemeMode.SYSTEM_ADAPTIVE) },
            onClickLabel = "Select System Adaptive theme",
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF3B82F6), Color(0xFF7C3AED)),
                            ),
                        )
                        .border(1.dp, colors.specularHighlight, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessAuto,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = ThemeMode.SYSTEM_ADAPTIVE.displayName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = ThemeMode.SYSTEM_ADAPTIVE.subtitle,
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (systemSelected) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = colors.onPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }

        val showcaseModes = listOf(
            listOf(ThemeMode.DUNELIGHT, ThemeMode.DRIFT),
            listOf(ThemeMode.HAVEN, ThemeMode.NEXAR),
        )
        showcaseModes.forEach { rowModes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowModes.forEach { mode ->
                    ThemePreviewCard(
                        mode = mode,
                        isSelected = selected == mode,
                        onClick = { onSelect(mode) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewCard(
    mode: ThemeMode,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = remember(mode) { paletteFor(mode, systemDark = true) }
    val appColors = remindColors()
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) appColors.primary else appColors.outlineVariant.copy(alpha = 0.65f),
        animationSpec = tween(220),
        label = "themeBorder_${mode.name}",
    )

    SpecularSurface(
        modifier = modifier.semantics {
            this.selected = isSelected
            this.role = Role.RadioButton
        },
        shape = RoundedCornerShape(20.dp),
        containerColor = appColors.surfaceLow,
        borderAccent = borderColor,
        borderWidth = if (isSelected) 2.dp else 1.dp,
        onClick = onClick,
        onClickLabel = "Select ${mode.displayName} theme",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Miniature live UI swatch rendered with the theme's real palette
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .drawBehind {
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(preview.backgroundGradientTop, preview.backgroundGradientBottom),
                            ),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(preview.ambientGlowPrimary.copy(alpha = 0.36f), Color.Transparent),
                                center = Offset(size.width * 0.85f, size.height * 0.18f),
                                radius = size.width * 0.65f,
                            ),
                            radius = size.width * 0.65f,
                            center = Offset(size.width * 0.85f, size.height * 0.18f),
                        )
                    }
                    .border(1.dp, preview.specularHighlight, RoundedCornerShape(14.dp))
                    .padding(8.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(28.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(preview.primary.copy(alpha = 0.85f)),
                        )
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(preview.ctaPillBackground),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = preview.ctaPillContent,
                                    modifier = Modifier.size(11.dp),
                                )
                            }
                        }
                    }

                    // Mini card + tabular clock silhouette
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(preview.surfaceCard.copy(alpha = 0.92f))
                            .border(0.75.dp, preview.specularHighlight, RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "07:30",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = preview.onSurface,
                            style = RemindTextStyles.monoTelemetry,
                            maxLines = 1,
                        )
                    }

                    // Mini floating CTA pill bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(preview.ctaPillBackground, preview.ctaPillGradientEnd),
                                ),
                            ),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = mode.displayName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = mode.subtitle,
                    fontSize = 10.sp,
                    color = appColors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
        Text(
            text = title,
            fontSize = 13.sp,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (ok) colors.success else colors.onSurfaceVariant,
        )
    }
}

private fun pluralModelCount(count: Int, kind: String): String {
    val noun = if (count == 1) "model" else "models"
    return "$count $kind $noun"
}

// Exact reminder alarms on Samsung One UI require unrestricted battery to avoid delayed Doze firing.
@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
    }
    openSettingsIntent(context, intent)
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

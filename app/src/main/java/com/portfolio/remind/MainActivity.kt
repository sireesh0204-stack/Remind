package com.portfolio.remind

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.portfolio.remind.ui.HomeScreen
import com.portfolio.remind.ui.QuickFixSheet
import com.portfolio.remind.ui.RemindViewModel
import com.portfolio.remind.ui.SettingsScreen
import com.portfolio.remind.ui.VoiceOverlayActivity
import com.portfolio.remind.ui.theme.RemindMotion
import com.portfolio.remind.ui.theme.RemindTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val viewModel: RemindViewModel by viewModels()

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    private val ringtonePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
        val title = if (pickedUri != null) {
            runCatching { RingtoneManager.getRingtone(this, pickedUri)?.getTitle(this) }.getOrNull()
                ?: "Custom Alarm"
        } else {
            "Default Alarm"
        }
        viewModel.applyPickedRingtone(pickedUri?.toString(), title)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        promptNotificationsOnFirstLaunch()

        setContent {
            val reminders by viewModel.reminders.collectAsState()
            val settings by viewModel.settings.collectAsState()
            val filter by viewModel.filter.collectAsState()
            val nav by viewModel.navState.collectAsState()
            val providerHasKey by viewModel.providerHasKey.collectAsState()
            val decryptFailedProviders by viewModel.decryptFailedProviders.collectAsState()
            val secretSaveError by viewModel.secretSaveError.collectAsState()
            val busyProviderId by viewModel.busyProviderId.collectAsState()
            val providerStatusBanner by viewModel.providerStatusBanner.collectAsState()
            val uiNotice by viewModel.uiNotice.collectAsState()
            val homeListState = rememberLazyListState()

            val editingId = nav.editingReminderId
            val editingReminder = editingId?.let { id ->
                reminders.firstOrNull { it.id == id }
            }

            LaunchedEffect(uiNotice) {
                val msg = uiNotice ?: return@LaunchedEffect
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                viewModel.consumeUiNotice()
            }

            LaunchedEffect(nav.showQuickSheet, editingId, editingReminder) {
                if (nav.showQuickSheet && editingId != null && editingReminder == null) {
                    viewModel.closeQuickSheet()
                }
            }

            RemindTheme(themeMode = settings.themeMode) {
                val sheetDepthProgress by animateFloatAsState(
                    targetValue = if (nav.showQuickSheet) 1f else 0f,
                    animationSpec = tween(durationMillis = 280, easing = RemindMotion.aquamorphicEasing),
                    label = "sheetDepth3D",
                )
                AnimatedContent(
                    targetState = nav.showSettings,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = 1f - sheetDepthProgress * 0.055f
                            scaleX = s
                            scaleY = s
                            rotationX = sheetDepthProgress * 3.2f
                            alpha = 1f - sheetDepthProgress * 0.18f
                            cameraDistance = 16f * density
                        },
                    transitionSpec = {
                        val enterOffset: (Int) -> Int = if (targetState) { w -> w / 6 } else { w -> -w / 6 }
                        val exitOffset: (Int) -> Int = if (targetState) { w -> -w / 10 } else { w -> w / 10 }
                        (slideInHorizontally(
                            animationSpec = tween(280, easing = RemindMotion.aquamorphicEasing),
                            initialOffsetX = enterOffset,
                        ) + scaleIn(
                            animationSpec = tween(280, easing = RemindMotion.aquamorphicEasing),
                            initialScale = 0.94f,
                        ) + fadeIn(tween(240))) togetherWith (
                            slideOutHorizontally(
                                animationSpec = tween(240, easing = RemindMotion.aquamorphicEasing),
                                targetOffsetX = exitOffset,
                            ) + fadeOut(tween(180))
                        )
                    },
                    label = "rootScreenTransition",
                ) { showSettings ->
                    if (showSettings) {
                        SettingsScreen(
                            settings = settings,
                            providerHasKey = providerHasKey,
                            decryptFailedProviders = decryptFailedProviders,
                            secretSaveError = secretSaveError,
                            busyProviderId = busyProviderId,
                            statusBanner = providerStatusBanner,
                            onUpdateSettings = { viewModel.updateSettings(it) },
                            onSelectVoiceModel = { pid, mid -> viewModel.selectVoiceModel(pid, mid) },
                            onSelectRewriteModel = { pid, mid -> viewModel.selectRewriteModel(pid, mid) },
                            onSetUseDifferentRewriteProvider = { viewModel.setUseDifferentRewriteProvider(it) },
                            onUpsertProvider = { profile, active -> viewModel.upsertProvider(profile, active) },
                            onRemoveProvider = { viewModel.removeProvider(it) },
                            onSaveKeyAndFetch = { profile, key, forVoice, onSaved ->
                                viewModel.saveKeyAndFetchModels(profile, key, forVoice, onSaved)
                            },
                            onClearProviderKey = { viewModel.clearProviderKey(it) },
                            onTestGeminiLiveWs = { viewModel.testGeminiLiveHandshake(it) },
                            onDismissBanner = { viewModel.dismissProviderBanner() },
                            onPickDefaultRingtone = {
                                launchRingtonePicker(isDefault = true, currentUri = settings.defaultRingtoneUri)
                            },
                            onRequestNotifications = { requestNotificationPermission() },
                            onBack = { viewModel.closeSettings() },
                        )
                    } else {
                        HomeScreen(
                            reminders = reminders,
                            filter = filter,
                            listState = homeListState,
                            onFilterChange = { viewModel.setFilter(it) },
                            onSpeakClick = {
                                startActivity(VoiceOverlayActivity.createLaunchIntent(this@MainActivity))
                            },
                            onAddManualClick = { viewModel.openNewManualSheet() },
                            onSettingsClick = { viewModel.openSettings() },
                            onEditReminder = { item -> viewModel.openEditSheet(item) },
                            onToggleCompleted = { viewModel.toggleCompleted(it) },
                            onDeleteReminder = { viewModel.deleteReminder(it.id) },
                        )
                    }
                }

                if (nav.showQuickSheet && (editingId == null || editingReminder != null)) {
                    QuickFixSheet(
                        initialReminder = editingReminder,
                        defaultRingtoneUri = settings.defaultRingtoneUri,
                        defaultRingtoneTitle = settings.defaultRingtoneTitle,
                        selectedRingtoneUri = nav.pendingRingtoneUri,
                        selectedRingtoneTitle = nav.pendingRingtoneTitle,
                        hasPickedRingtone = nav.hasPickedRingtone,
                        onPickRingtone = {
                            launchRingtonePicker(
                                isDefault = false,
                                currentUri = if (nav.hasPickedRingtone) {
                                    nav.pendingRingtoneUri
                                } else {
                                    editingReminder?.ringtoneUri ?: settings.defaultRingtoneUri
                                },
                            )
                        },
                        onDismiss = { viewModel.closeQuickSheet() },
                        onSave = { cleanText, triggerAtMillis, ringtoneUri, ringtoneTitle, isNote, recurrence ->
                            if (!isNote && triggerAtMillis != null && !NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                                Toast.makeText(
                                    this,
                                    "Notifications are disabled — allow them so alarms can alert you.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                requestNotificationPermission()
                            }
                            viewModel.saveReminder(
                                existingId = editingReminder?.id,
                                cleanText = cleanText,
                                triggerAtMillis = triggerAtMillis,
                                ringtoneUri = ringtoneUri,
                                ringtoneTitle = ringtoneTitle,
                                isNote = isNote,
                                recurrence = recurrence,
                            )
                            viewModel.closeQuickSheet()
                        },
                        onDelete = editingReminder?.let { target ->
                            {
                                viewModel.deleteReminder(target.id)
                                viewModel.closeQuickSheet()
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val targetId = intent?.getLongExtra(EXTRA_OPEN_REMINDER_ID, -1L) ?: -1L
        if (targetId > 0) {
            lifecycleScope.launch {
                val found = withContext(Dispatchers.IO) {
                    viewModel.getReminderById(targetId)
                }
                if (found != null) {
                    viewModel.openEditSheet(found)
                }
            }
        }
    }

    private fun launchRingtonePicker(isDefault: Boolean, currentUri: String?) {
        viewModel.setRingtoneTargetDefault(isDefault)
        val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose Alarm Ringtone")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            if (!currentUri.isNullOrBlank()) {
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(currentUri))
            }
        }
        runCatching {
            ringtonePickerLauncher.launch(picker)
        }.onFailure { err ->
            val msg = if (err is ActivityNotFoundException) {
                "No alarm ringtone picker available on this device."
            } else {
                "Could not open ringtone picker."
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun promptNotificationsOnFirstLaunch() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val prefs = getSharedPreferences(ONBOARDING_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(K_ASKED_NOTIFS, false)) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            prefs.edit().putBoolean(K_ASKED_NOTIFS, true).apply()
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        const val EXTRA_OPEN_REMINDER_ID = "extra_open_reminder_id"
        private const val ONBOARDING_PREFS = "remind_onboarding"
        private const val K_ASKED_NOTIFS = "asked_notifications"
    }
}

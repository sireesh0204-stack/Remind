package com.portfolio.remind

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.portfolio.remind.ui.HomeScreen
import com.portfolio.remind.ui.QuickFixSheet
import com.portfolio.remind.ui.RemindViewModel
import com.portfolio.remind.ui.SettingsScreen
import com.portfolio.remind.ui.VoiceOverlayActivity
import com.portfolio.remind.ui.theme.RemindTheme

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

            val editingReminder = nav.editingReminderId?.let { id ->
                reminders.firstOrNull { it.id == id }
            }

            RemindTheme(themeMode = settings.themeMode) {
                BackHandler(enabled = nav.showSettings) {
                    viewModel.closeSettings()
                }
                if (nav.showSettings) {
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
                        onSaveKeyAndFetch = { profile, key, forVoice -> viewModel.saveKeyAndFetchModels(profile, key, forVoice) },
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
                        onFilterChange = { viewModel.setFilter(it) },
                        onSpeakClick = {
                            startActivity(VoiceOverlayActivity.createLaunchIntent(this))
                        },
                        onAddManualClick = { viewModel.openNewManualSheet() },
                        onSettingsClick = { viewModel.openSettings() },
                        onEditReminder = { item -> viewModel.openEditSheet(item) },
                        onToggleCompleted = { viewModel.toggleCompleted(it) },
                        onDeleteReminder = { viewModel.deleteReminder(it.id) },
                    )
                }

                if (nav.showQuickSheet) {
                    QuickFixSheet(
                        initialReminder = editingReminder,
                        defaultRingtoneUri = settings.defaultRingtoneUri,
                        defaultRingtoneTitle = settings.defaultRingtoneTitle,
                        selectedRingtoneUri = nav.pendingRingtoneUri,
                        selectedRingtoneTitle = nav.pendingRingtoneTitle,
                        onPickRingtone = {
                            launchRingtonePicker(
                                isDefault = false,
                                currentUri = nav.pendingRingtoneUri
                                    ?: editingReminder?.ringtoneUri
                                    ?: settings.defaultRingtoneUri,
                            )
                        },
                        onDismiss = { viewModel.closeQuickSheet() },
                        onSave = { cleanText, triggerAtMillis, ringtoneUri, ringtoneTitle ->
                            if (triggerAtMillis != null && !NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                                requestNotificationPermission()
                            }
                            viewModel.saveReminder(
                                existingId = editingReminder?.id,
                                cleanText = cleanText,
                                triggerAtMillis = triggerAtMillis,
                                ringtoneUri = ringtoneUri,
                                ringtoneTitle = ringtoneTitle,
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
            val found = viewModel.getReminderById(targetId)
            if (found != null) {
                viewModel.openEditSheet(found)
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
        ringtonePickerLauncher.launch(picker)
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

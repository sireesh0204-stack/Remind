package com.portfolio.remind.data

import android.content.SharedPreferences
import com.portfolio.remind.model.ApiProviderProfile
import com.portfolio.remind.model.ApiProviderType
import com.portfolio.remind.model.DiscoveredModel
import com.portfolio.remind.model.ThemeMode
import com.portfolio.remind.model.VoiceTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque
import java.util.concurrent.Executor

class SettingsRepositoryTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? =
            if (data.containsKey(key)) data[key] as? String else defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            if (data.containsKey(key)) data[key] as? MutableSet<String> else defValues

        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private inner class EditorImpl : SharedPreferences.Editor {
            private val updates = linkedMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = values
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) removals.add(key)
            }

            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                updates.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
    }

    private class FakeSecretBackend : SecretBackend {
        val keys = linkedMapOf<String, String>()
        var failNextSave = false
        var failNextRemove = false
        val decryptFailed = mutableSetOf<String>()

        override fun saveProviderKey(providerId: String, value: String): Boolean {
            if (failNextSave) return false
            keys[providerId] = value.trim()
            decryptFailed.remove(providerId)
            return true
        }

        override fun readProviderKey(providerId: String): SecretReadResult = when {
            providerId in decryptFailed -> SecretReadResult.DecryptFailed
            keys.containsKey(providerId) -> SecretReadResult.Found(keys.getValue(providerId))
            else -> SecretReadResult.Missing
        }

        override fun getProviderKey(providerId: String): String =
            if (providerId in decryptFailed) "" else keys[providerId].orEmpty()

        override fun removeProviderKey(providerId: String): Boolean {
            if (failNextRemove) return false
            keys.remove(providerId)
            decryptFailed.remove(providerId)
            return true
        }
    }

    private class QueuedExecutor : Executor {
        val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) {
            tasks.addLast(command)
        }

        fun runAll() {
            while (tasks.isNotEmpty()) {
                tasks.removeFirst().run()
            }
        }
    }

    @Test
    fun providerProfileJsonRoundTripsTransportAndMethods() {
        val original = ApiProviderProfile.defaultGeminiProfile().copy(
            lastFetchedEpochMs = 123456789L,
            allModels = listOf(
                DiscoveredModel(
                    id = "gemini-transcribe-live-1",
                    displayName = "Gemini Transcribe Live 1",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_LIVE_WS,
                    supportedMethods = listOf("bidiGenerateContent"),
                ),
            ),
        )
        val restored = ApiProviderProfile.fromJson(original.toJson())
        assertEquals(original, restored)
    }

    @Test
    fun selectingGeminiVoiceModelPreservesCustomGeminiRewriteModel() {
        val exec = QueuedExecutor()
        val repo = SettingsRepository(InMemorySharedPreferences(), FakeSecretBackend(), exec)
        exec.runAll()

        repo.selectActiveRewriteModel(ApiProviderProfile.DEFAULT_GEMINI_ID, "gemini-3.8-flash")
        repo.selectActiveVoiceModel(ApiProviderProfile.DEFAULT_GEMINI_ID, "gemini-3.5-transcribe-live")

        assertEquals("gemini-3.5-transcribe-live", repo.current.activeVoiceModelId)
        assertEquals("gemini-3.8-flash", repo.current.activeRewriteModelId)
    }

    @Test
    fun sharedVsSeparateRewriteTransitionsAndSttOnlyCustomProvider() {
        val exec = QueuedExecutor()
        val repo = SettingsRepository(InMemorySharedPreferences(), FakeSecretBackend(), exec)
        exec.runAll()

        val sttOnly = ApiProviderProfile(
            id = "custom_stt",
            name = "Custom STT",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://stt.example.com/v1",
            voiceModels = listOf(
                DiscoveredModel("custom-whisper", "Custom Whisper", true, false, VoiceTransport.OPENAI_AUDIO_REST),
            ),
            rewriteModels = emptyList(),
        )
        repo.upsertProvider(sttOnly, selectAsActive = false)

        // Separate rewrite provider
        repo.setUseDifferentRewriteProvider(true)
        repo.selectActiveRewriteModel(ApiProviderProfile.DEFAULT_OPENAI_ID, "gpt-4.1-mini")
        assertTrue(repo.current.useDifferentRewriteProvider)
        assertEquals(ApiProviderProfile.DEFAULT_OPENAI_ID, repo.current.effectiveRewriteProvider()?.id)

        // Switch back to shared with Gemini (preserves Gemini rewrite)
        repo.setUseDifferentRewriteProvider(false)
        assertFalse(repo.current.useDifferentRewriteProvider)
        assertEquals(ApiProviderProfile.DEFAULT_GEMINI_ID, repo.current.effectiveRewriteProvider()?.id)
        assertEquals(ApiProviderProfile.DEFAULT_REWRITE_MODEL_ID, repo.current.activeRewriteModelId)

        // Shared with STT-only voice provider must return null instead of falling back to another cloud provider
        repo.selectActiveVoiceModel("custom_stt", "custom-whisper")
        assertNull(repo.current.effectiveRewriteProvider())
    }

    @Test
    fun initIsAsyncAndRemoveProviderDeletesKeyWithoutResurrectingMapEntry() {
        val exec = QueuedExecutor()
        val secrets = FakeSecretBackend()
        val repo = SettingsRepository(InMemorySharedPreferences(), secrets, exec)
        // init queued refreshKeyStatesAsync rather than touching secretStore synchronously
        assertTrue(exec.tasks.isNotEmpty())
        exec.runAll()

        val custom = ApiProviderProfile(
            id = "custom_one",
            name = "Custom One",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://one.example.com/v1",
        )
        repo.upsertProvider(custom, selectAsActive = false)
        repo.saveProviderKey("custom_one", "sk-custom-key")
        exec.runAll()
        assertTrue(repo.providerHasKey.value["custom_one"] == true)

        repo.removeProvider("custom_one")
        exec.runAll()
        assertFalse(secrets.keys.containsKey("custom_one"))
        assertFalse(repo.providerHasKey.value.containsKey("custom_one"))
    }

    @Test
    fun clearSecretSaveErrorClearsBannerState() {
        val exec = QueuedExecutor()
        val secrets = FakeSecretBackend().apply { failNextSave = true }
        val repo = SettingsRepository(InMemorySharedPreferences(), secrets, exec)
        exec.runAll()

        repo.saveProviderKey(ApiProviderProfile.DEFAULT_GEMINI_ID, "AIzaFail")
        exec.runAll()
        assertTrue(!repo.secretSaveError.value.isNullOrBlank())

        repo.clearSecretSaveError()
        assertNull(repo.secretSaveError.value)
    }

    @Test
    fun removeProviderKeyReportsSuccessAndFailureViaCallback() {
        val exec = QueuedExecutor()
        val secrets = FakeSecretBackend()
        val repo = SettingsRepository(InMemorySharedPreferences(), secrets, exec)
        exec.runAll()

        repo.saveProviderKey(ApiProviderProfile.DEFAULT_OPENAI_ID, "sk-test")
        exec.runAll()
        assertTrue(repo.providerHasKey.value[ApiProviderProfile.DEFAULT_OPENAI_ID] == true)

        secrets.failNextRemove = true
        var failCallbackResult: Boolean? = null
        repo.removeProviderKey(ApiProviderProfile.DEFAULT_OPENAI_ID) { failCallbackResult = it }
        exec.runAll()
        assertEquals(false, failCallbackResult)
        assertTrue(repo.providerHasKey.value[ApiProviderProfile.DEFAULT_OPENAI_ID] == true)

        secrets.failNextRemove = false
        var okCallbackResult: Boolean? = null
        repo.removeProviderKey(ApiProviderProfile.DEFAULT_OPENAI_ID) { okCallbackResult = it }
        exec.runAll()
        assertEquals(true, okCallbackResult)
        assertEquals(false, repo.providerHasKey.value[ApiProviderProfile.DEFAULT_OPENAI_ID])
    }

    @Test
    fun themeModeRoundTripsAllMotionSitesThemes() {
        val prefs = InMemorySharedPreferences()
        val exec = QueuedExecutor()
        val repo = SettingsRepository(prefs, FakeSecretBackend(), exec)
        exec.runAll()

        for (mode in ThemeMode.entries) {
            repo.update { it.copy(themeMode = mode) }
            val reloadedExec = QueuedExecutor()
            val reloaded = SettingsRepository(prefs, FakeSecretBackend(), reloadedExec)
            reloadedExec.runAll()
            assertEquals(mode, reloaded.current.themeMode)
        }
    }

    @Test
    fun legacyThemeModeStringsMigrateCleanly() {
        val prefs = InMemorySharedPreferences()

        prefs.edit().putString("theme_mode", "OLED_DARK").apply()
        val darkExec = QueuedExecutor()
        val darkRepo = SettingsRepository(prefs, FakeSecretBackend(), darkExec)
        darkExec.runAll()
        assertEquals(ThemeMode.DUNELIGHT, darkRepo.current.themeMode)

        prefs.edit().putString("theme_mode", "LIGHT").apply()
        val lightExec = QueuedExecutor()
        val lightRepo = SettingsRepository(prefs, FakeSecretBackend(), lightExec)
        lightExec.runAll()
        assertEquals(ThemeMode.NEXAR, lightRepo.current.themeMode)

        prefs.edit().putString("theme_mode", "UNKNOWN_OLD").apply()
        val fallbackExec = QueuedExecutor()
        val fallbackRepo = SettingsRepository(prefs, FakeSecretBackend(), fallbackExec)
        fallbackExec.runAll()
        assertEquals(ThemeMode.SYSTEM_ADAPTIVE, fallbackRepo.current.themeMode)
    }
}

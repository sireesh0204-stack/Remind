package com.portfolio.remind.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

sealed interface SecretReadResult {
    data class Found(val value: String) : SecretReadResult
    data object Missing : SecretReadResult
    data object DecryptFailed : SecretReadResult
}

/**
 * Encrypts BYOK API keys at rest using AndroidKeyStore AES-256-GCM
 * with the secret name bound as Associated Authenticated Data (AAD).
 * Never logs or throws plaintext secrets.
 */
class ApiSecretStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun putSecret(name: String, value: String): Boolean {
        return runCatching {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                prefs.edit().remove(name).apply()
                return@runCatching true
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) +
                ":" +
                Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            prefs.edit().putString(name, encoded).apply()
            true
        }.getOrDefault(false)
    }

    fun clearSecret(name: String): Boolean {
        return runCatching {
            prefs.edit().remove(name).apply()
            true
        }.getOrDefault(false)
    }

    fun readSecret(name: String): SecretReadResult {
        val stored = prefs.getString(name, null) ?: return SecretReadResult.Missing
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) return SecretReadResult.DecryptFailed
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
            val value = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            SecretReadResult.Found(value)
        } catch (_: Throwable) {
            SecretReadResult.DecryptFailed
        }
    }

    fun getSecret(name: String): String {
        return when (val res = readSecret(name)) {
            is SecretReadResult.Found -> res.value
            SecretReadResult.Missing,
            SecretReadResult.DecryptFailed -> ""
        }
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "remind_api_secrets"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "remind_api_secret_aes256_gcm"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        const val KEY_TRANSCRIBER = "transcriber_api_key"
        const val KEY_REWRITE = "rewrite_api_key"
    }
}

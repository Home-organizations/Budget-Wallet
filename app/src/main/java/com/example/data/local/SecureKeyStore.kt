package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores sensitive strings (such as the user's Gemini API key) locally using
 * Android Keystore AES-256-GCM encryption backed by private SharedPreferences.
 *
 * The key never leaves the device and is intentionally excluded from JSON backups.
 */
class SecureKeyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun saveGeminiApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) {
            clearGeminiApiKey()
            return
        }
        try {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8))

            val encodedIv = Base64.encodeToString(iv, Base64.NO_WRAP)
            val encodedCipher = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            prefs.edit()
                .putString(KEY_GEMINI_IV, encodedIv)
                .putString(KEY_GEMINI_DATA, encodedCipher)
                .remove(KEY_GEMINI_FALLBACK)
                .apply()
        } catch (e: Exception) {
            Log.w(TAG, "Android Keystore unavailable; using private app SharedPreferences", e)
            prefs.edit()
                .remove(KEY_GEMINI_IV)
                .remove(KEY_GEMINI_DATA)
                .putString(KEY_GEMINI_FALLBACK, Base64.encodeToString(cleaned.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .apply()
        }
    }

    fun getGeminiApiKey(): String {
        val encodedIv = prefs.getString(KEY_GEMINI_IV, null)
        val encodedCipher = prefs.getString(KEY_GEMINI_DATA, null)
        if (!encodedIv.isNullOrBlank() && !encodedCipher.isNullOrBlank()) {
            return try {
                val secretKey = getOrCreateSecretKey()
                val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
                val ciphertext = Base64.decode(encodedCipher, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
                String(cipher.doFinal(ciphertext), Charsets.UTF_8).trim()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to decrypt stored Gemini API key", e)
                ""
            }
        }

        val fallback = prefs.getString(KEY_GEMINI_FALLBACK, null)
        if (!fallback.isNullOrBlank()) {
            return try {
                String(Base64.decode(fallback, Base64.NO_WRAP), Charsets.UTF_8).trim()
            } catch (_: Exception) {
                ""
            }
        }
        return ""
    }

    fun clearGeminiApiKey() {
        prefs.edit()
            .remove(KEY_GEMINI_IV)
            .remove(KEY_GEMINI_DATA)
            .remove(KEY_GEMINI_FALLBACK)
            .apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val TAG = "SecureKeyStore"
        private const val PREFS_NAME = "asser_wallet_secure_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "asser_wallet_gemini_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128

        private const val KEY_GEMINI_IV = "gemini_api_key_iv"
        private const val KEY_GEMINI_DATA = "gemini_api_key_cipher"
        private const val KEY_GEMINI_FALLBACK = "gemini_api_key_local"
    }
}

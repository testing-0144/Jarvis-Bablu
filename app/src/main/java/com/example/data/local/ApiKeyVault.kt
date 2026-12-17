package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.brain.ApiKeyClassifier
import com.example.model.ProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private val Context.keyVaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "bablu_key_vault")

data class StoredKeysSnapshot(
    val geminiKey: String = "",
    val openAiKey: String = "",
    val claudeKey: String = "",
    val customBaseUrl: String = "",
    val customApiKey: String = "",
    val elevenLabsKey: String = "",
    val googleCloudTtsKey: String = "",
    val githubToken: String = ""
) {
    fun hasAnyOnlineLlmKey(): Boolean =
        ProviderType.entries.any { hasCredentialsFor(it) }

    fun hasCredentialsFor(provider: ProviderType): Boolean = when (provider) {
        ProviderType.GEMINI -> geminiKey.isNotBlank()
        ProviderType.OPENAI -> openAiKey.isNotBlank()
        ProviderType.CLAUDE -> claudeKey.isNotBlank()
        ProviderType.CUSTOM -> customBaseUrl.isNotBlank() ||
            (customApiKey.isNotBlank() && com.example.brain.ApiKeyClassifier.inferBaseUrlForKey(customApiKey) != null)
    }

    fun effectiveActiveProvider(preferred: ProviderType): ProviderType? =
        if (hasCredentialsFor(preferred)) preferred
        else ProviderType.entries.firstOrNull { hasCredentialsFor(it) }
}

class ApiKeyVault(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "bablu_vault_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFIX_KEYSTORE = "ak1:"
        private const val PREFIX_APP_AES = "fb1:"

        private val GEMINI_KEY = stringPreferencesKey("enc_gemini_key")
        private val OPENAI_KEY = stringPreferencesKey("enc_openai_key")
        private val CLAUDE_KEY = stringPreferencesKey("enc_claude_key")
        private val CUSTOM_BASE_URL = stringPreferencesKey("enc_custom_base_url")
        private val CUSTOM_API_KEY = stringPreferencesKey("enc_custom_api_key")
        private val ELEVENLABS_KEY = stringPreferencesKey("enc_elevenlabs_key")
        private val GOOGLE_TTS_KEY = stringPreferencesKey("enc_google_tts_key")
        private val GITHUB_TOKEN_KEY = stringPreferencesKey("enc_github_token")
        private val FALLBACK_AES_KEY = stringPreferencesKey("vault_app_aes_key_b64")
        fun buildInjectedGeminiKey(): String {
            val cleaned = ApiKeyClassifier.sanitizeKey(BuildConfig.GEMINI_API_KEY)
            return if (
                cleaned.isBlank() ||
                cleaned == "MY_GEMINI_API_KEY" ||
                cleaned == "YOUR_API_KEY" ||
                cleaned.equals("null", ignoreCase = true)
            ) {
                ""
            } else {
                cleaned
            }
        }
    }

    val snapshotFlow: Flow<StoredKeysSnapshot> = context.keyVaultDataStore.data.map { prefs ->
        val fbKey = prefs[FALLBACK_AES_KEY]
        val storedGemini = decrypt(prefs[GEMINI_KEY], fbKey)
        StoredKeysSnapshot(
            geminiKey = storedGemini.ifBlank { buildInjectedGeminiKey() },
            openAiKey = decrypt(prefs[OPENAI_KEY], fbKey),
            claudeKey = decrypt(prefs[CLAUDE_KEY], fbKey),
            customBaseUrl = decrypt(prefs[CUSTOM_BASE_URL], fbKey),
            customApiKey = decrypt(prefs[CUSTOM_API_KEY], fbKey),
            elevenLabsKey = decrypt(prefs[ELEVENLABS_KEY], fbKey),
            googleCloudTtsKey = decrypt(prefs[GOOGLE_TTS_KEY], fbKey),
            githubToken = decrypt(prefs[GITHUB_TOKEN_KEY], fbKey)
        )
    }

    suspend fun getSnapshot(): StoredKeysSnapshot = snapshotFlow.first()

    suspend fun saveAllKeys(snapshot: StoredKeysSnapshot) {
        val clean = StoredKeysSnapshot(
            geminiKey = sanitizeSecret(snapshot.geminiKey),
            openAiKey = sanitizeSecret(snapshot.openAiKey),
            claudeKey = sanitizeSecret(snapshot.claudeKey),
            customBaseUrl = snapshot.customBaseUrl.trim().trim('"', '\'', '`'),
            customApiKey = sanitizeSecret(snapshot.customApiKey),
            elevenLabsKey = sanitizeSecret(snapshot.elevenLabsKey),
            googleCloudTtsKey = sanitizeSecret(snapshot.googleCloudTtsKey),
            githubToken = sanitizeSecret(snapshot.githubToken)
        )
        context.keyVaultDataStore.edit { prefs ->
            val fbKeyB64 = prefs[FALLBACK_AES_KEY] ?: generateFallbackAesB64().also {
                prefs[FALLBACK_AES_KEY] = it
            }
            prefs[GEMINI_KEY] = encrypt(clean.geminiKey, fbKeyB64)
            prefs[OPENAI_KEY] = encrypt(clean.openAiKey, fbKeyB64)
            prefs[CLAUDE_KEY] = encrypt(clean.claudeKey, fbKeyB64)
            prefs[CUSTOM_BASE_URL] = encrypt(clean.customBaseUrl, fbKeyB64)
            prefs[CUSTOM_API_KEY] = encrypt(clean.customApiKey, fbKeyB64)
            prefs[ELEVENLABS_KEY] = encrypt(clean.elevenLabsKey, fbKeyB64)
            prefs[GOOGLE_TTS_KEY] = encrypt(clean.googleCloudTtsKey, fbKeyB64)
            prefs[GITHUB_TOKEN_KEY] = encrypt(clean.githubToken, fbKeyB64)
        }
    }

    suspend fun clearAllKeys() {
        context.keyVaultDataStore.edit { it.clear() }
    }

    private fun sanitizeSecret(raw: String): String =
        com.example.brain.ApiKeyClassifier.sanitizeKey(raw)

    private fun getOrCreateKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun generateFallbackAesB64(): String {
        val generator = KeyGenerator.getInstance("AES")
        generator.init(256)
        return Base64.encodeToString(generator.generateKey().encoded, Base64.NO_WRAP)
    }

    private fun fallbackKeyFromB64(b64: String?): SecretKey? {
        if (b64.isNullOrBlank()) return null
        return runCatching {
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            SecretKeySpec(bytes, "AES")
        }.getOrNull()
    }

    private fun encrypt(plain: String, fallbackKeyB64: String): String {
        if (plain.isEmpty()) return ""
        val keystoreCipher = runCatching {
            val key = getOrCreateKeystoreKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val packed = packIvAndCipher(iv, encrypted)
            // Verify immediate round-trip to guard against flaky OEM KeyStore implementations
            val verified = decryptWithKey(packed, key)
            if (verified == plain) PREFIX_KEYSTORE + packed else null
        }.getOrNull()
        if (keystoreCipher != null) return keystoreCipher

        val fbKey = fallbackKeyFromB64(fallbackKeyB64)
            ?: throw IllegalStateException("No AES key available for vault encryption")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, fbKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        return PREFIX_APP_AES + packIvAndCipher(iv, encrypted)
    }

    private fun decrypt(encoded: String?, fallbackKeyB64: String?): String {
        if (encoded.isNullOrBlank()) return ""
        return try {
            when {
                encoded.startsWith(PREFIX_APP_AES) -> {
                    val fbKey = fallbackKeyFromB64(fallbackKeyB64) ?: return ""
                    decryptWithKey(encoded.removePrefix(PREFIX_APP_AES), fbKey)
                }
                encoded.startsWith(PREFIX_KEYSTORE) -> {
                    decryptWithKey(encoded.removePrefix(PREFIX_KEYSTORE), getOrCreateKeystoreKey())
                }
                else -> decryptWithKey(encoded, getOrCreateKeystoreKey())
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun packIvAndCipher(iv: ByteArray, encrypted: ByteArray): String {
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptWithKey(b64: String, key: SecretKey): String {
        val combined = Base64.decode(b64, Base64.NO_WRAP)
        val ivSize = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivSize)
        val cipherBytes = combined.copyOfRange(1 + ivSize, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }
}

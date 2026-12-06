package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredAuthSession(
    val accountType: String = "",
    val playerId: String = "",
    val displayName: String = "",
    val email: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val lastRoomKey: String = ""
) {
    val isPresent: Boolean
        get() = playerId.isNotBlank() && accessToken.isNotBlank()
    val isGuest: Boolean
        get() = accountType == "GUEST"
}

/**
 * Encrypts access & refresh tokens at rest using Android Keystore AES-256-GCM.
 * Never persists user passwords, never logs tokens, and cleans up on logout.
 */
class SecureTokenStorage(context: Context) {
    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var fallbackKey: SecretKey? = null

    fun saveSession(session: StoredAuthSession) {
        prefs.edit()
            .putString(KEY_ACCOUNT_TYPE, session.accountType)
            .putString(KEY_PLAYER_ID, session.playerId)
            .putString(KEY_DISPLAY_NAME, session.displayName)
            .putString(KEY_EMAIL, encryptString(session.email))
            .putString(KEY_ACCESS_TOKEN, encryptString(session.accessToken))
            .putString(KEY_REFRESH_TOKEN, encryptString(session.refreshToken))
            .putLong(KEY_EXPIRES_AT, session.expiresAtMs)
            .putString(KEY_ROOM_KEY, session.lastRoomKey)
            .apply()
    }

    fun loadSession(): StoredAuthSession {
        val playerId = prefs.getString(KEY_PLAYER_ID, "").orEmpty()
        val accessEnc = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        if (playerId.isBlank() || accessEnc.isBlank()) return StoredAuthSession()

        val accessToken = decryptString(accessEnc)
        val refreshToken = decryptString(prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty())
        val email = decryptString(prefs.getString(KEY_EMAIL, "").orEmpty())
        if (accessToken.isBlank()) {
            // Corrupt/unrecoverable keystore ciphertext: wipe cleanly instead of crashing
            clearSession()
            return StoredAuthSession()
        }

        return StoredAuthSession(
            accountType = prefs.getString(KEY_ACCOUNT_TYPE, "GUEST").orEmpty().ifBlank { "GUEST" },
            playerId = playerId,
            displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty(),
            email = email,
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtMs = prefs.getLong(KEY_EXPIRES_AT, 0L),
            lastRoomKey = prefs.getString(KEY_ROOM_KEY, "").orEmpty()
        )
    }

    fun updateTokens(accessToken: String, refreshToken: String, expiresAtMs: Long) {
        val current = loadSession()
        if (!current.isPresent) return
        saveSession(
            current.copy(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtMs = expiresAtMs
            )
        )
    }

    fun updateLastRoomKey(roomKey: String) {
        prefs.edit().putString(KEY_ROOM_KEY, roomKey).apply()
    }

    fun clearSession() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateAesKey(): SecretKey {
        val ksRun = runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return@runCatching existing

            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            kg.init(spec)
            kg.generateKey()
        }
        return ksRun.getOrElse {
            // Robolectric / JVM fallback without AndroidKeyStore JCA provider
            fallbackKey ?: synchronized(this) {
                fallbackKey ?: KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also {
                    fallbackKey = it
                }
            }
        }
    }

    private fun encryptString(plain: String): String {
        if (plain.isEmpty()) return ""
        return runCatching {
            val key = getOrCreateAesKey()
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault("")
    }

    private fun decryptString(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_BYTES) return ""
            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = combined.copyOfRange(GCM_IV_BYTES, combined.size)
            val key = getOrCreateAesKey()
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrDefault("")
    }

    companion object {
        private const val PREF_NAME = "hm_world_secure_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "hm_world_session_aes256"
        private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12

        private const val KEY_ACCOUNT_TYPE = "acct_type"
        private const val KEY_PLAYER_ID = "player_id"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_EMAIL = "email_enc"
        private const val KEY_ACCESS_TOKEN = "access_enc"
        private const val KEY_REFRESH_TOKEN = "refresh_enc"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_ROOM_KEY = "last_room_key"
    }
}

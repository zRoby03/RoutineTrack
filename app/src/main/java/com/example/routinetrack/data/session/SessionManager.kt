package com.example.routinetrack.data.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SessionManager(context: Context) {
    private val preferences = context.getSharedPreferences("routine_track_session", Context.MODE_PRIVATE)
    private val tokenCipher = TokenCipher()

    fun saveSession(session: UserSession) {
        val editor = preferences.edit()
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_EMAIL, session.email)
            .putString(KEY_DISPLAY_NAME, session.displayName)
            .remove(KEY_LEGACY_TOKEN)
        if (session.token.isNullOrBlank()) {
            editor.remove(KEY_ENCRYPTED_TOKEN)
        } else {
            editor.putString(KEY_ENCRYPTED_TOKEN, tokenCipher.encrypt(session.token))
        }
        editor.apply()
    }

    fun getCurrentUser(): UserSession? {
        val userId = preferences.getString(KEY_USER_ID, null) ?: return null
        val email = preferences.getString(KEY_EMAIL, null) ?: return null
        return UserSession(
            userId = userId,
            email = email,
            displayName = preferences.getString(KEY_DISPLAY_NAME, null),
            token = readEncryptedToken()
        )
    }

    fun isLoggedIn(): Boolean = getCurrentUser() != null

    fun logout() {
        preferences.edit()
            .remove(KEY_USER_ID)
            .remove(KEY_EMAIL)
            .remove(KEY_DISPLAY_NAME)
            .remove(KEY_ENCRYPTED_TOKEN)
            .remove(KEY_LEGACY_TOKEN)
            .remove(KEY_LAST_SYNC)
            .apply()
    }

    fun saveLastSync(timestamp: Long) {
        preferences.edit().putLong(KEY_LAST_SYNC, timestamp).apply()
    }

    fun getLastSync(): Long = preferences.getLong(KEY_LAST_SYNC, 0L)

    private fun readEncryptedToken(): String? {
        preferences.getString(KEY_ENCRYPTED_TOKEN, null)?.let { encrypted ->
            return runCatching { tokenCipher.decrypt(encrypted) }
                .onFailure { preferences.edit().remove(KEY_ENCRYPTED_TOKEN).apply() }
                .getOrNull()
        }

        val legacyToken = preferences.getString(KEY_LEGACY_TOKEN, null)?.takeIf { it.isNotBlank() }
            ?: return null
        val encrypted = tokenCipher.encrypt(legacyToken)
        preferences.edit()
            .putString(KEY_ENCRYPTED_TOKEN, encrypted)
            .remove(KEY_LEGACY_TOKEN)
            .apply()
        return legacyToken
    }

    private companion object {
        const val KEY_USER_ID = "user_id"
        const val KEY_EMAIL = "email"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_ENCRYPTED_TOKEN = "token_encrypted"
        const val KEY_LEGACY_TOKEN = "token"
        const val KEY_LAST_SYNC = "last_sync"
    }
}

private class TokenCipher {
    private val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val payload = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$FORMAT_VERSION:$iv:$payload"
    }

    fun decrypt(value: String): String {
        val parts = value.split(":", limit = 3)
        require(parts.size == 3 && parts[0] == FORMAT_VERSION) { "Unsupported encrypted token format" }
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val encrypted = Base64.decode(parts[2], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "routinetrack_session_token_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val FORMAT_VERSION = "v1"
    }
}

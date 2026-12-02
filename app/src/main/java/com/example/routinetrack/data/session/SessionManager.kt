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

// Gestisce la sessione locale di AuthRepository e SyncRepository, separata dai dati Room.
class SessionManager(context: Context) {
    // Preferenze private: identita e timestamp in chiaro, token soltanto nella forma cifrata.
    private val preferences = context.getSharedPreferences("routine_track_session", Context.MODE_PRIVATE)
    // Servizio locale che usa la chiave AES non esportabile dell'Android Keystore.
    private val tokenCipher = TokenCipher()

    // Sostituisce i dati di sessione e migra fuori dall'eventuale vecchia chiave token in chiaro.
    fun saveSession(session: UserSession) {
        // Editor raccoglie le modifiche, poi apply le applica e programma la scrittura su disco.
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

    // Restituisce null se manca l'identita minima; il token viene decifrato solo al momento della lettura.
    fun getCurrentUser(): UserSession? {
        // Elvis con return interrompe la funzione senza forzare un valore nullable con !!.
        val userId = preferences.getString(KEY_USER_ID, null) ?: return null
        val email = preferences.getString(KEY_EMAIL, null) ?: return null
        return UserSession(
            userId = userId,
            email = email,
            displayName = preferences.getString(KEY_DISPLAY_NAME, null),
            token = readEncryptedToken()
        )
    }

    // Verifica la presenza della sessione locale, non la scadenza del token sul server.
    fun isLoggedIn(): Boolean = getCurrentUser() != null

    // Elimina identita, token e ultimo sync; non cancella dati Room o l'account TiDB.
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

    // Registra il timestamp ricevuto dal server per l'etichetta delle impostazioni.
    fun saveLastSync(timestamp: Long) {
        preferences.edit().putLong(KEY_LAST_SYNC, timestamp).apply()
    }

    // Zero rappresenta l'assenza di una sincronizzazione registrata nelle preferenze.
    fun getLastSync(): Long = preferences.getLong(KEY_LAST_SYNC, 0L)

    // Recupera il token cifrato o converte il formato precedente; un errore di decifratura lo rimuove.
    private fun readEncryptedToken(): String? {
        preferences.getString(KEY_ENCRYPTED_TOKEN, null)?.let { encrypted ->
            return runCatching { tokenCipher.decrypt(encrypted) }
                .onFailure { preferences.edit().remove(KEY_ENCRYPTED_TOKEN).apply() }
                .getOrNull()
        }

        // takeIf accetta solo un token precedente non vuoto; altrimenti la sessione non ha token.
        val legacyToken = preferences.getString(KEY_LEGACY_TOKEN, null)?.takeIf { it.isNotBlank() }
            ?: return null
        // La conversione cancella la vecchia copia in chiaro solo dopo aver preparato quella cifrata.
        val encrypted = tokenCipher.encrypt(legacyToken)
        preferences.edit()
            .putString(KEY_ENCRYPTED_TOKEN, encrypted)
            .remove(KEY_LEGACY_TOKEN)
            .apply()
        return legacyToken
    }

    // Chiavi dell'archivio: sono nomi tecnici, non valori di credenziali o chiavi crittografiche.
    private companion object {
        const val KEY_USER_ID = "user_id"
        const val KEY_EMAIL = "email"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_ENCRYPTED_TOKEN = "token_encrypted"
        const val KEY_LEGACY_TOKEN = "token"
        const val KEY_LAST_SYNC = "last_sync"
    }
}

// Implementazione privata della cifratura autenticata AES-GCM del token di sessione.
private class TokenCipher {
    // Carica il provider Keystore: la chiave resta nel sistema invece che in un file dell'app.
    private val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    // Cifra il testo UTF-8 e restituisce versione:IV:payload in Base64, senza esporre la chiave.
    fun encrypt(value: String): String {
        // Una nuova istanza di Cipher e un IV casuale evitano il riuso del nonce tra cifrature.
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        // doFinal produce dati cifrati e tag GCM; l'IV non segreto va conservato per la decifratura.
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val payload = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$FORMAT_VERSION:$iv:$payload"
    }

    // Verifica formato e autenticita, poi restituisce il token; gli errori risalgono al chiamante.
    fun decrypt(value: String): String {
        // Le tre parti conservano versione, vettore iniziale e testo cifrato con tag.
        val parts = value.split(":", limit = 3)
        require(parts.size == 3 && parts[0] == FORMAT_VERSION) { "Unsupported encrypted token format" }
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val encrypted = Base64.decode(parts[2], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
    }

    // Riuso della chiave con lo stesso alias oppure creazione AES con vincoli Android Keystore.
    private fun getOrCreateKey(): SecretKey {
        // as? e un cast sicuro: restituisce null se la chiave manca o non ha il tipo richiesto.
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

    // Parametri pubblici dell'algoritmo: alias identifica la chiave, non ne contiene il materiale.
    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "routinetrack_session_token_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val FORMAT_VERSION = "v1"
    }
}

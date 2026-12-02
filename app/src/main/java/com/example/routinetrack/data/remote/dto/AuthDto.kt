package com.example.routinetrack.data.remote.dto

import com.squareup.moshi.Json

// DTO della richiesta login: i nomi Kotlin corrispondono direttamente alle chiavi JSON.
data class LoginRequestDto(
    // Identificatore dell'account; il backend lo normalizza prima della ricerca.
    val email: String,
    // Credenziale inviata via HTTPS, mai salvata in Room o nelle preferenze.
    val password: String
)

// Payload della registrazione; displayName nullable permette account senza nome personalizzato.
data class RegisterRequestDto(
    // Email da rendere univoca nella tabella utenti remota.
    val email: String,
    // Password della richiesta, trasformata in hash solo dal backend.
    val password: String,
    // Nome opzionale mostrato nella schermata Account dopo l'accesso.
    val displayName: String?
)

// Risposta comune a login e registrazione, convertita da Moshi e consumata da AuthRepository.
data class AuthResponseDto(
    // Chiave utente generata sul server; non coincide con l'id Room del record attivo.
    val userId: String,
    // Email e nome normalizzati/restituiti dal backend.
    val email: String,
    val displayName: String?,
    // Token firmato richiesto dagli endpoint sync; SessionManager ne cifra la copia persistente.
    val token: String
)

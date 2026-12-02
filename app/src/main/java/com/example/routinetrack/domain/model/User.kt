package com.example.routinetrack.domain.model

// Identita di dominio esposta alla UI; il token resta nel SessionManager, non in questo modello.
data class User(
    // Chiave del record locale che rappresenta l'utente attivo.
    val id: Long = 0,
    // Identificatore TiDB usato per associare abitudini, progressi e richieste di sync.
    val remoteId: String? = null,
    // Indirizzo dell'account restituito dalle API di autenticazione.
    val email: String,
    // Nome opzionale, sostituito nella UI da un valore alternativo quando assente.
    val displayName: String?,
    // Stato di accesso locale; non verifica da solo la validita remota del token.
    val isLoggedIn: Boolean = true
)

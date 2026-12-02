package com.example.routinetrack.data.session

// Dati della sessione gestiti da SessionManager; distinti dall'Entity Room priva di token.
data class UserSession(
    // Identita remota usata per autorizzare le richieste di sync.
    val userId: String,
    // Informazioni dell'account salvate nelle preferenze private del dispositivo.
    val email: String,
    val displayName: String?,
    // Token in memoria, nullable per sessioni incomplete; su disco viene cifrato da SessionManager.
    val token: String? = null
)

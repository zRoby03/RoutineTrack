package com.example.routinetrack.domain.model

// Enum: insieme chiuso dei temi; storageValue serve alle preferenze, label alla UI.
enum class AppThemeMode(val storageValue: String, val label: String) {
    // Variante chiara con identificatore persistente indipendente dalla traduzione visibile.
    LIGHT("light", "Tema chiaro"),
    // Variante scura, associata anche all'anteprima e all'alias launcher scuri.
    DARK("dark", "Tema scuro");

    // Contiene funzioni associate al tipo, invocabili senza costruire un'istanza.
    companion object {
        // Cerca il valore persistito; ?: sceglie LIGHT se manca o non corrisponde a un tema noto.
        fun fromStorage(value: String?): AppThemeMode {
            return entries.firstOrNull { it.storageValue == value } ?: LIGHT
        }
    }
}

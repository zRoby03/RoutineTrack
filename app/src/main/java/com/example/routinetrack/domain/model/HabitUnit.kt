package com.example.routinetrack.domain.model

// Unita ammesse nel menu dell'editor; TIME esprime un tempo memorizzato come secondi.
enum class HabitUnit(val label: String) {
    ML("ml"),
    L("L"),
    TIMES("Volte"),
    PAGES("Pagine"),
    SETS("Serie"),
    GRAMS("Grammi"),
    TIME("Tempo");

    companion object {
        // Normalizza un valore letto dal database; ?. evita accessi su null e ?: offre un ripiego.
        fun fromLabel(label: String?): HabitUnit {
            // Rimuove spazi esterni senza cambiare il valore persistito originale.
            val normalized = label?.trim()
            return entries.firstOrNull { it.label.equals(normalized, ignoreCase = true) }
                ?: when (normalized?.lowercase()) {
                    "grams", "grammi" -> GRAMS
                    else -> TIMES
                }
        }

        // Produce l'etichetta visibile, traducendo anche la precedente variante "grams".
        fun displayLabel(label: String?): String {
            // orEmpty converte null in stringa vuota per gestire abitudini senza unita.
            val normalized = label?.trim().orEmpty()
            if (normalized.isBlank()) return ""
            return entries.firstOrNull { it.label.equals(normalized, ignoreCase = true) }?.label
                ?: when (normalized.lowercase()) {
                    "grams", "grammi" -> GRAMS.label
                    else -> normalized
                }
        }
    }
}

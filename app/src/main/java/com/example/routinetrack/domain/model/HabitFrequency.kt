package com.example.routinetrack.domain.model

import java.time.DayOfWeek

// Alternative della pianificazione: tutti i giorni oppure un insieme di giorni ISO della settimana.
enum class FrequencyMode {
    DAILY,
    SPECIFIC_DAYS
}

// Valore immutabile che incapsula la frequenza senza dipendere da Room o Android.
data class HabitFrequency(
    // Modalita della regola; in DAILY l'insieme daysOfWeek non limita la frequenza.
    val mode: FrequencyMode = FrequencyMode.DAILY,
    // Set<Int> elimina duplicati: 1 significa lunedi, 7 domenica.
    val daysOfWeek: Set<Int> = allDays
) {
    // Confronta il giorno ricevuto con la regola e restituisce una decisione booleana.
    fun includes(dayOfWeek: DayOfWeek): Boolean {
        return mode == FrequencyMode.DAILY || daysOfWeek.contains(dayOfWeek.value)
    }

    // Serializza in DAILY o SPECIFIC:1,3,5, stringhe condivise da Room e backend.
    fun toStorage(): String {
        // when seleziona il formato in base alla costante enum, senza cambiare il modello.
        return when (mode) {
            FrequencyMode.DAILY -> DAILY_STORAGE
            FrequencyMode.SPECIFIC_DAYS -> daysOfWeek.sorted().joinToString(
                prefix = SPECIFIC_PREFIX,
                separator = ","
            )
        }
    }

    companion object {
        // Costanti private del formato persistito; non sono etichette da tradurre nella UI.
        private const val DAILY_STORAGE = "DAILY"
        private const val SPECIFIC_PREFIX = "SPECIFIC:"
        // Intervallo inclusivo Kotlin convertito nell'insieme di tutti i giorni validi.
        val allDays: Set<Int> = (1..7).toSet()

        // Factory con corpo-espressione: restituisce la configurazione giornaliera predefinita.
        fun daily(): HabitFrequency = HabitFrequency()

        // Crea una regola personalizzata; un insieme vuoto viene sostituito da tutti i giorni.
        fun specific(days: Set<Int>): HabitFrequency {
            return HabitFrequency(
                mode = FrequencyMode.SPECIFIC_DAYS,
                daysOfWeek = days.ifEmpty { allDays }
            )
        }

        // Decodifica dati persistiti; formati sconosciuti ricadono sulla frequenza giornaliera.
        fun fromStorage(raw: String): HabitFrequency {
            if (raw == DAILY_STORAGE || raw.isBlank()) return daily()
            if (!raw.startsWith(SPECIFIC_PREFIX)) return daily()

            // mapNotNull scarta numeri non interpretabili; filter esclude valori fuori da 1..7.
            val days = raw.removePrefix(SPECIFIC_PREFIX)
                .split(",")
                .mapNotNull { it.toIntOrNull() }
                .filter { it in 1..7 }
                .toSet()
            return specific(days)
        }
    }
}

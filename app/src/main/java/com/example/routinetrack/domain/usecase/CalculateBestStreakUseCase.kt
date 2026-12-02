package com.example.routinetrack.domain.usecase

import java.time.LocalDate

// Calcola la sequenza massima di giorni consecutivi presenti nell'insieme dei completamenti.
class CalculateBestStreakUseCase {
    // Un insieme vuoto produce zero; nessun dato viene modificato o persistito.
    operator fun invoke(completedDates: Set<LocalDate>): Int {
        if (completedDates.isEmpty()) return 0

        // Ordinamento cronologico e lunghezze della migliore serie e della serie in corso.
        val sortedDates = completedDates.sorted()
        var best = 1
        var current = 1

        // until esclude l'estremo superiore, consentendo il confronto con index-1 senza uscire lista.
        for (index in 1 until sortedDates.size) {
            val previous = sortedDates[index - 1]
            val currentDate = sortedDates[index]
            if (currentDate == previous.plusDays(1)) {
                current++
            } else {
                best = maxOf(best, current)
                current = 1
            }
        }

        // L'ultima serie puo essere la migliore anche senza incontrare una successiva interruzione.
        return maxOf(best, current)
    }
}

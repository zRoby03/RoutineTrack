package com.example.routinetrack.domain.usecase

import java.time.LocalDate

// Conta una serie di giorni di calendario consecutivi; non salta i giorni non programmati.
class CalculateCurrentStreakUseCase {
    // Cerca a ritroso da referenceDate: se quel giorno manca, la serie restituita vale zero.
    operator fun invoke(
        completedDates: Set<LocalDate>,
        referenceDate: LocalDate = LocalDate.now()
    ): Int {
        // Contatore e cursore locali mutabili; completedDates resta un insieme di sola lettura.
        var streak = 0
        var cursor = referenceDate

        // Ogni data presente prolunga la serie e sposta il confronto al giorno precedente.
        while (completedDates.contains(cursor)) {
            streak++
            cursor = cursor.minusDays(1)
        }

        return streak
    }
}

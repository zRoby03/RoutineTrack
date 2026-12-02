package com.example.routinetrack.domain.usecase

import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCompletion
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// Regola descrittiva basata sui giorni trascorsi: non e un modello predittivo o un servizio remoto.
class SuggestHabitRiskUseCase {
    // Restituisce avvisi per le abitudini ferme da almeno riskAfterDays giorni di calendario.
    operator fun invoke(
        habits: List<Habit>,
        completions: List<HabitCompletion>,
        referenceDate: LocalDate = LocalDate.now(),
        riskAfterDays: Long = 3
    ): List<String> {
        return habits.mapNotNull { habit ->
            // Per ogni abitudine considera soltanto completamenti confermati con data interpretabile.
            val completedDates = completions
                .filter { it.habitId == habit.id && it.completed }
                .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }

            // Ultimo successo noto; se manca, usa la data di creazione nel fuso locale del dispositivo.
            val lastCompletion = completedDates.maxOrNull()
            val fallbackDate = Instant.ofEpochMilli(habit.createdAt)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
            // Elvis sceglie il ripiego e ChronoUnit misura giorni interi tra le due date civili.
            val lastActiveDate = lastCompletion ?: fallbackDate
            val daysMissing = java.time.temporal.ChronoUnit.DAYS.between(lastActiveDate, referenceDate)

            if (daysMissing >= riskAfterDays) {
                "${habit.title} è a rischio: non la completi da $daysMissing giorni."
            } else {
                null
            }
        }
    }
}

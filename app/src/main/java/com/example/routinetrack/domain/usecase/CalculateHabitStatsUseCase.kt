package com.example.routinetrack.domain.usecase

import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCompletion
import com.example.routinetrack.domain.model.HabitStats
import com.example.routinetrack.domain.model.WeeklyHabitReport
import com.example.routinetrack.domain.model.isActiveOn
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

// Logica di dominio priva di UI e database: dai modelli costruisce un riepilogo statistico.
class CalculateHabitStatsUseCase(
    // Casi d'uso separati e sostituibili per serie attuale, miglior serie e rischio di abbandono.
    private val calculateCurrentStreak: CalculateCurrentStreakUseCase = CalculateCurrentStreakUseCase(),
    private val calculateBestStreak: CalculateBestStreakUseCase = CalculateBestStreakUseCase(),
    private val suggestHabitRisk: SuggestHabitRiskUseCase = SuggestHabitRiskUseCase()
) {
    // operator invoke permette calculateHabitStats(...); referenceDate rende il calcolo testabile.
    // Non modifica gli argomenti e restituisce un nuovo HabitStats.
    operator fun invoke(
        habits: List<Habit>,
        completions: List<HabitCompletion>,
        referenceDate: LocalDate = LocalDate.now()
    ): HabitStats {
        // Solo i record completati entrano nei conteggi; le date invalide sono ignorate nelle serie.
        val completed = completions.filter { it.completed }
        val completedDates = completed
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .toSet()

        // La settimana statistica copre gli ultimi sette giorni, non necessariamente lunedi-domenica.
        val weekStart = referenceDate.minusDays(6)
        val monthStart = referenceDate.withDayOfMonth(1)
        val yearStart = referenceDate.withDayOfYear(1)

        // Percentuali riferite ai giorni previsti fino alla data di riferimento, non ai giorni futuri.
        val weeklyRate = completionRate(habits, completed, weekStart, referenceDate)
        val monthlyRate = completionRate(habits, completed, monthStart, referenceDate)
        // Mappa id abitudine -> numero di record completati, usata per i titoli estremi del riepilogo.
        val completionCounts = completed.groupingBy { it.habitId }.eachCount()

        val mostCompletedHabit = habits.maxByOrNull { completionCounts[it.id] ?: 0 }
            ?.takeIf { (completionCounts[it.id] ?: 0) > 0 }
            ?.title
        val leastCompletedHabit = habits.minByOrNull { completionCounts[it.id] ?: 0 }
            ?.title

        // Mappa delle date dell'anno fino a referenceDate, con quanti completamenti sono presenti.
        val annualHeatmap = completed
            .mapNotNull { completion ->
                runCatching { LocalDate.parse(completion.date) }.getOrNull()?.let { date ->
                    if (!date.isBefore(yearStart) && !date.isAfter(referenceDate)) {
                        date.toString()
                    } else {
                        null
                    }
                }
            }
            .groupingBy { it }
            .eachCount()

        // Aggrega i completamenti per giorno settimanale e ne ricava il nome italiano piu frequente.
        val bestDayName = completed
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .groupingBy { it.dayOfWeek }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?.getDisplayName(TextStyle.FULL, Locale.ITALIAN)

        return HabitStats(
            weeklyCompletionRate = weeklyRate,
            monthlyCompletionRate = monthlyRate,
            currentStreak = calculateCurrentStreak(completedDates, referenceDate),
            bestStreak = calculateBestStreak(completedDates),
            totalCompletions = completed.size,
            mostCompletedHabit = mostCompletedHabit,
            leastCompletedHabit = leastCompletedHabit,
            atRiskHabits = suggestHabitRisk(habits, completions, referenceDate),
            bestDayName = bestDayName,
            annualHeatmap = annualHeatmap,
            weeklyRows = weeklyRows(habits, completed, weekStart, referenceDate)
        )
    }

    // Percentuale delle coppie abitudine/data completate rispetto alle coppie effettivamente previste.
    private fun completionRate(
        habits: List<Habit>,
        completions: List<HabitCompletion>,
        start: LocalDate,
        end: LocalDate
    ): Int {
        // L'insieme elimina duplicati usando chiavi composte, senza sommare due volte lo stesso giorno.
        val expectedKeys = habits.flatMap { habit ->
            expectedDates(habit, start, end).map { date -> "${habit.id}|$date" }
        }.toSet()
        if (expectedKeys.isEmpty()) return 0

        // Mantiene solo completamenti nel periodo che corrispondono a un giorno previsto.
        val completionKeys = completions
            .mapNotNull { completion ->
                val date = runCatching { LocalDate.parse(completion.date) }.getOrNull()
                date?.takeIf { !it.isBefore(start) && !it.isAfter(end) }
                    ?.let { "${completion.habitId}|$it" }
            }
            .filter { it in expectedKeys }
            .toSet()

        return ((completionKeys.size.toDouble() / expectedKeys.size.toDouble()) * 100).toInt()
            .coerceIn(0, 100)
    }

    // Produce una riga per abitudine con giorni previsti, giorni completati e rapporto percentuale.
    private fun weeklyRows(
        habits: List<Habit>,
        completions: List<HabitCompletion>,
        start: LocalDate,
        end: LocalDate
    ): List<WeeklyHabitReport> {
        return habits.map { habit ->
            // Intersezione tra periodo, giorni settimanali e completamenti dell'abitudine corrente.
            val expected = expectedDates(habit, start, end)
            val completedDays = completions
                .filter { it.habitId == habit.id }
                .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
                .filter { expected.contains(it) }
                .toSet()
                .size
            WeeklyHabitReport(
                habitTitle = habit.title,
                completedDays = completedDays,
                expectedDays = expected.size,
                rate = if (expected.isEmpty()) 0 else ((completedDays.toDouble() / expected.size) * 100).toInt()
            )
        }
    }

    // Genera le date incluse fra start ed end rispettando periodo di vita e frequenza dell'abitudine.
    private fun expectedDates(habit: Habit, start: LocalDate, end: LocalDate): Set<LocalDate> {
        // Collezione locale modificabile; il chiamante riceve soltanto l'interfaccia Set di lettura.
        val result = mutableSetOf<LocalDate>()
        // var serve per avanzare giorno per giorno nel ciclo, senza modificare start.
        var cursor = start
        while (!cursor.isAfter(end)) {
            if (habit.isActiveOn(cursor) && habit.frequency.includes(cursor.dayOfWeek)) {
                result += cursor
            }
            cursor = cursor.plusDays(1)
        }
        return result
    }
}

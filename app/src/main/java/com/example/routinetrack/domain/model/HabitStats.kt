package com.example.routinetrack.domain.model

// Risultato dei casi d'uso statistici, osservato da StatsViewModel e HabitDetailViewModel.
data class HabitStats(
    // Percentuale intera dei completamenti attesi nella settimana analizzata.
    val weeklyCompletionRate: Int = 0,
    // Percentuale intera riferita al mese analizzato.
    val monthlyCompletionRate: Int = 0,
    // Giorni consecutivi completati a ritroso dalla data di riferimento.
    val currentStreak: Int = 0,
    // Massima sequenza di giorni consecutivi con completamenti.
    val bestStreak: Int = 0,
    // Numero di record giornalieri marcati come completati.
    val totalCompletions: Int = 0,
    // Titolo dell'abitudine con il maggior numero di completamenti; null se non disponibile.
    val mostCompletedHabit: String? = null,
    // Titolo dell'abitudine con meno completamenti tra quelle considerate.
    val leastCompletedHabit: String? = null,
    // Titoli segnalati dal caso d'uso di rischio in base all'ultimo completamento.
    val atRiskHabits: List<String> = emptyList(),
    // Nome localizzato del giorno settimanale con piu completamenti, se presente.
    val bestDayName: String? = null,
    // Mappa data ISO -> numero di completamenti; alimenta l'evidenziazione del calendario.
    val annualHeatmap: Map<String, Int> = emptyMap(),
    // Righe di riepilogo per abitudine costruite sui giorni della settimana.
    val weeklyRows: List<WeeklyHabitReport> = emptyList()
)

// Riga di un report: nome e confronto tra giorni completati e giorni previsti.
data class WeeklyHabitReport(
    // Titolo da visualizzare senza dover ricaricare l'abitudine.
    val habitTitle: String,
    // Giorni con completamento nel periodo considerato.
    val completedDays: Int,
    // Giorni attesi in base a frequenza e periodo dell'abitudine.
    val expectedDays: Int,
    // Percentuale intera completati/previsti, limitata dal caso d'uso.
    val rate: Int
)

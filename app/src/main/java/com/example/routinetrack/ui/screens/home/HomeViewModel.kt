package com.example.routinetrack.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.routinetrack.data.repository.HabitRepository
import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCompletion
import com.example.routinetrack.domain.model.HabitType
import com.example.routinetrack.domain.model.isActiveOn
import com.example.routinetrack.domain.usecase.CalculateCurrentStreakUseCase
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.max

// Proiezione per una card Home: combina la definizione con il progresso del giorno selezionato.
data class HabitTodayItem(
    // Modello della routine e quantita raggiunta nella data corrente della schermata.
    val habit: Habit,
    val progressValue: Double,
    // Stato di soglia raggiunta e serie consecutiva calcolata alla data selezionata.
    val completed: Boolean,
    val currentStreak: Int
)

// Snapshot immutabile osservato dalla schermata, aggiornato quando cambiano dati o selezione.
data class HomeUiState(
    // Data del calendario, card da visualizzare ed eventuale errore dell'ultima azione.
    val selectedDate: LocalDate = LocalDate.now(),
    val items: List<HabitTodayItem> = emptyList(),
    val errorMessage: String? = null
)

// Livello ViewModel della Home: trasforma i flussi Repository in stato e gestisce check/contatori.
class HomeViewModel(
    // Accesso offline-first e caso d'uso di dominio iniettati per separare UI e persistenza.
    private val habitRepository: HabitRepository,
    private val calculateCurrentStreak: CalculateCurrentStreakUseCase = CalculateCurrentStreakUseCase()
) : ViewModel() {
    // Sorgenti modificabili interne: la schermata vede solo lo StateFlow derivato uiState.
    private val selectedDate = MutableStateFlow(LocalDate.now())
    private val transientError = MutableStateFlow<String?>(null)

    // combine emette un nuovo snapshot a ogni variazione di data, dati Room o errore.
    val uiState: StateFlow<HomeUiState> = combine(
        selectedDate,
        habitRepository.observeHabits(),
        habitRepository.observeAllCompletions(),
        transientError
    ) { date, habits, completions, error ->
        // Considera insieme frequenza settimanale e periodo di vita prima di costruire ogni card.
        val items = habits
            .filter { it.frequency.includes(date.dayOfWeek) && it.isActiveOn(date) }
            .map { habit ->
                // Un progresso assente diventa zero/non completato senza creare ancora una riga Room.
                val completion = completions.firstOrNull {
                    it.habitId == habit.id && it.date == date.toString()
                }
                HabitTodayItem(
                    habit = habit,
                    progressValue = completion?.value ?: 0.0,
                    completed = completion?.completed == true,
                    currentStreak = currentStreakFor(habit, completions, date)
                )
            }
        HomeUiState(selectedDate = date, items = items, errorMessage = error)
    // Condivide l'ultimo valore nel ciclo di vita del ViewModel, fermando l'upstream dopo 5 s senza UI.
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    // Cambia solo lo stato di selezione; i flussi ricostruiscono automaticamente le card.
    fun selectDate(date: LocalDate) {
        selectedDate.value = date
    }

    // Sposta la selezione di sette giorni indietro, preservando il giorno settimanale.
    fun previousWeek() {
        selectedDate.value = selectedDate.value.minusWeeks(1)
    }

    // Sposta la selezione di sette giorni in avanti senza modificare i dati dell'abitudine.
    fun nextWeek() {
        selectedDate.value = selectedDate.value.plusWeeks(1)
    }

    // Alterna il completamento; una routine numerica completata assume direttamente il proprio target.
    fun toggleComplete(item: HabitTodayItem) {
        // Stato desiderato e quantita da registrare sono calcolati prima del salvataggio asincrono.
        val targetCompleted = !item.completed
        val value = when {
            item.habit.type == HabitType.NUMERIC && targetCompleted -> item.habit.targetValue ?: item.progressValue
            targetCompleted -> 1.0
            else -> 0.0
        }
        saveCompletion(item.habit, value, targetCompleted)
    }

    // Tap sul piu: aggiunge un'unita e ricalcola il flag completed rispetto al target.
    fun incrementProgress(item: HabitTodayItem) {
        val target = item.habit.targetValue ?: 1.0
        val value = item.progressValue + progressStep()
        saveCompletion(item.habit, value, value >= target)
    }

    // Tap sul meno: sottrae un'unita ma non permette un progresso negativo.
    fun decrementProgress(item: HabitTodayItem) {
        val target = item.habit.targetValue ?: 1.0
        val value = max(0.0, item.progressValue - progressStep())
        saveCompletion(item.habit, value, value >= target)
    }

    // Riceve il valore assoluto dal dialogo, non un incremento, e lo limita inferiormente a zero.
    fun setManualProgress(item: HabitTodayItem, value: Double) {
        val target = item.habit.targetValue ?: 1.0
        val safeValue = max(0.0, value)
        saveCompletion(item.habit, safeValue, safeValue >= target)
    }

    // Unico percorso di scrittura della Home; Room riemette i dati che aggiornano poi uiState.
    private fun saveCompletion(habit: Habit, value: Double, completed: Boolean) {
        // viewModelScope annulla la coroutine quando il ViewModel viene definitivamente rimosso.
        viewModelScope.launch {
            val result = habitRepository.setCompletion(
                habit = habit,
                date = selectedDate.value.toString(),
                value = value,
                completed = completed
            )
            transientError.value = result.exceptionOrNull()?.toHomeMessage()
        }
    }

    // Estrae le date completate della singola routine e le passa al calcolo di dominio.
    private fun currentStreakFor(
        habit: Habit,
        completions: List<HabitCompletion>,
        referenceDate: LocalDate
    ): Int {
        val dates = completions
            .filter { it.habitId == habit.id && it.completed }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .toSet()
        return calculateCurrentStreak(dates, referenceDate)
    }

    // Passo comune ai contatori, incluso il tempo espresso in secondi: ogni tap vale uno.
    private fun progressStep(): Double {
        return 1.0
    }

    companion object {
        // Factory per l'istanza con Repository: Navigation Compose non puo usare un costruttore vuoto.
        fun factory(habitRepository: HabitRepository): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                // T e limitato a ViewModel; la factory costruisce il tipo previsto dal punto di chiamata.
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(habitRepository) as T
                }
            }
        }
    }
}

// Adatta l'errore del Repository a testo della Home senza mostrare SQL o eccezioni tecniche.
private fun Throwable.toHomeMessage(): String {
    return when (message) {
        "Effettua il login prima di modificare le routine." ->
            "Accedi prima di aggiornare le routine."
        else ->
            "Aggiornamento non riuscito. Riprova."
    }
}

package com.example.routinetrack.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.routinetrack.data.repository.HabitRepository
import com.example.routinetrack.data.repository.StatsRepository
import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCompletion
import com.example.routinetrack.domain.model.HabitStats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Dati immutabili del dettaglio: definizione, storico, statistiche e campi di stato predisposti.
data class HabitDetailUiState(
    // null significa che il record non e ancora caricato o non e visibile all'account corrente.
    val habit: Habit? = null,
    // Storico e riepilogo calcolati dal livello dati, non dalla Composable.
    val completions: List<HabitCompletion> = emptyList(),
    val stats: HabitStats = HabitStats(),
    // Campi disponibili nello stato, non valorizzati dal combine corrente.
    val isDeleted: Boolean = false,
    val errorMessage: String? = null
)

// Coordina i flussi dei due Repository per un habitId locale ricevuto dalla navigazione.
class HabitDetailViewModel(
    private val habitId: Long,
    private val habitRepository: HabitRepository,
    statsRepository: StatsRepository
) : ViewModel() {
    // Qualunque variazione di abitudine, storico o statistiche produce una nuova schermata osservabile.
    val uiState: StateFlow<HabitDetailUiState> = combine(
        habitRepository.observeHabit(habitId),
        habitRepository.observeCompletionsForHabit(habitId),
        statsRepository.observeStatsForHabit(habitId)
    ) { habit, completions, stats ->
        HabitDetailUiState(
            habit = habit,
            completions = completions,
            stats = stats
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HabitDetailUiState()
    )

    // Richiede la soft delete e invoca la callback di ritorno dopo la chiamata al Repository.
    // Il Result del Repository non viene controllato in questo percorso esistente.
    fun deleteHabit(onDeleted: () -> Unit) {
        viewModelScope.launch {
            habitRepository.deleteHabit(habitId)
            onDeleted()
        }
    }

    companion object {
        // Cattura id e dipendenze per creare un ViewModel distinto per il dettaglio selezionato.
        fun factory(
            habitId: Long,
            habitRepository: HabitRepository,
            statsRepository: StatsRepository
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                // Implementa l'interfaccia Android di costruzione, con cast al tipo generico richiesto.
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HabitDetailViewModel(habitId, habitRepository, statsRepository) as T
                }
            }
        }
    }
}

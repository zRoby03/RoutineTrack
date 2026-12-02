package com.example.routinetrack.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.routinetrack.data.repository.StatsRepository
import com.example.routinetrack.domain.model.HabitCategory
import com.example.routinetrack.domain.model.HabitStats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

// Selezione del filtro e risultato del calcolo, esposti come unico valore alla schermata Statistiche.
data class StatsUiState(
    // Categoria nullable: null rappresenta il filtro "Tutte".
    val selectedCategory: HabitCategory? = null,
    val stats: HabitStats = HabitStats()
)

// ViewModel di sola lettura dati: il filtro cambia il flusso osservato senza modificare Room.
@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(
    private val statsRepository: StatsRepository
) : ViewModel() {
    // Sorgente mutabile interna; il tipo generico esplicito permette anche il valore null.
    private val selectedCategory = MutableStateFlow<HabitCategory?>(null)

    // flatMapLatest abbandona il vecchio filtro; stateIn condivide l'ultimo risultato con la UI.
    val uiState: StateFlow<StatsUiState> = selectedCategory
        .flatMapLatest { category ->
            statsRepository.observeStatsForCategory(category)
                .map { StatsUiState(selectedCategory = category, stats = it) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsUiState()
        )

    // Evento del chip: aggiorna la selezione che innesca il ricalcolo del Repository.
    fun selectCategory(category: HabitCategory?) {
        selectedCategory.update { category }
    }

    companion object {
        // Factory Android per iniettare StatsRepository senza dipendere da un framework DI.
        fun factory(statsRepository: StatsRepository): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                // Costruisce il ViewModel richiesto dalla destinazione Statistiche.
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return StatsViewModel(statsRepository) as T
                }
            }
        }
    }
}

package com.example.routinetrack.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.routinetrack.data.repository.AuthRepository
import com.example.routinetrack.data.repository.HabitRepository
import com.example.routinetrack.data.repository.LocalDataCounts
import com.example.routinetrack.data.repository.SyncRepository
import com.example.routinetrack.domain.model.User
import com.example.routinetrack.sync.SyncManager
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Stato della schermata Account: identita, conteggi locali ed esito dei comandi cloud.
data class SettingsUiState(
    // Account attivo nullable e conteggi Room gia filtrati dal Repository.
    val user: User? = null,
    val counts: LocalDataCounts = LocalDataCounts(),
    // Flag comune a upload/download per disabilitare i controlli durante un'operazione.
    val isSyncing: Boolean = false,
    // Messaggio facoltativo e timestamp gia formattato per la visualizzazione.
    val message: String? = null,
    val lastSyncLabel: String = "Mai"
)

// Orchestrazione della schermata: la UI emette eventi, i Repository possiedono i dati e il protocollo.
class SettingsViewModel(
    private val authRepository: AuthRepository,
    habitRepository: HabitRepository,
    private val syncRepository: SyncRepository,
    private val syncManager: SyncManager
) : ViewModel() {
    // Sorgenti interne per lo stato transitorio, separate dai flussi persistenti utente/conteggi.
    private val syncing = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    // combine ricostruisce lo snapshot; l'ultimo sync viene riletto quando una sorgente riemette.
    val uiState: StateFlow<SettingsUiState> = combine(
        authRepository.loggedUser,
        habitRepository.observeLocalCounts(),
        syncing,
        message
    ) { user, counts, isSyncing, currentMessage ->
        SettingsUiState(
            user = user,
            counts = counts,
            isSyncing = isSyncing,
            message = currentMessage,
            lastSyncLabel = formatLastSync(syncRepository.getLastSync())
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    // Avvia l'upload manuale e traduce il Result in un messaggio di esito per l'utente.
    fun syncNow() {
        viewModelScope.launch {
            syncing.value = true
            val result = syncManager.syncNow()
            syncing.value = false
            message.value = if (result.isSuccess) {
                "Sincronizzazione completata"
            } else {
                "Sincronizzazione non riuscita. Riprova più tardi."
            }
        }
    }

    // Avvia il download manuale; la gestione dei record ricevuti rimane nel SyncRepository.
    fun restoreFromCloud() {
        viewModelScope.launch {
            syncing.value = true
            val result = syncManager.restoreFromCloud()
            syncing.value = false
            message.value = if (result.isSuccess) {
                "Dati cloud ripristinati"
            } else {
                "Ripristino non riuscito. Riprova più tardi."
            }
        }
    }

    // Cancella la sessione locale e notifica alla View quando puo eseguire la navigazione di uscita.
    fun logout(onLoggedOut: () -> Unit) {
        viewModelScope.launch {
            authRepository.logout()
            onLoggedOut()
        }
    }

    companion object {
        // Factory con dipendenze esplicite, senza istanziare servizi Android dentro la Composable.
        fun factory(
            authRepository: AuthRepository,
            habitRepository: HabitRepository,
            syncRepository: SyncRepository,
            syncManager: SyncManager
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                // La classe anonima implementa l'interfaccia ViewModelProvider.Factory.
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SettingsViewModel(
                        authRepository = authRepository,
                        habitRepository = habitRepository,
                        syncRepository = syncRepository,
                        syncManager = syncManager
                    ) as T
                }
            }
        }
    }
}

// Converte millisecondi Unix in data/ora del fuso locale; zero produce l'etichetta senza sincronizzazioni.
private fun formatLastSync(timestamp: Long): String {
    if (timestamp <= 0L) return "Mai"
    // Il formato riguarda solo il testo UI, non cambia il timestamp salvato in sessione.
    val formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    return Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(formatter)
}

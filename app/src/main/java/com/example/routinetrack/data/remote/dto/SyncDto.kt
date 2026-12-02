package com.example.routinetrack.data.remote.dto

// Contratto JSON realmente utilizzato dal backend Flask; i nomi delle proprieta sono camelCase.
data class HabitSyncDto(
    // Id Room restituito come correlazione della richiesta; puo mancare nei download dal cloud.
    val localId: Long?,
    // Id TiDB, nullo finche il server non crea il record remoto.
    val remoteId: String?,
    // Identita del proprietario, verificata rispetto a URL e token sul server.
    val userId: String,
    // Testi dell'abitudine; la descrizione puo essere assente nel JSON.
    val title: String,
    val description: String?,
    // Il campo storico emoji trasporta il nome della categoria, non un'immagine.
    val emoji: String?,
    // Colore esadecimale opzionale.
    val color: String?,
    // Soglia intera: per Tempo contiene il numero totale di secondi.
    val targetValue: Int,
    // Etichetta dell'unita; null contribuisce a riconoscere le abitudini BOOLEAN al download.
    val unit: String?,
    // Regola DAILY o SPECIFIC:giorni serializzata da HabitFrequency.
    val activeDays: String?,
    // Orario HH:mm opzionale; non pianifica da solo un allarme Android.
    val reminderTime: String?,
    // Limiti inclusivi del periodo, espressi come date ISO opzionali.
    val startDate: String? = null,
    val endDate: String? = null,
    // Istanti Unix della creazione e dell'ultima modifica usati dal protocollo di sync.
    val createdAt: Long,
    val updatedAt: Long,
    // Tombstone che comunica un'eliminazione senza usare una richiesta HTTP DELETE.
    val isDeleted: Boolean
)

// Contratto JSON di un progresso giornaliero, con riferimenti sia locali sia remoti all'abitudine.
data class CompletionSyncDto(
    // Chiavi del progresso: localId correla la risposta, remoteId identifica la riga TiDB.
    val localId: Long?,
    val remoteId: String?,
    // Account proprietario del progresso.
    val userId: String,
    // Collegamenti all'abitudine: il server risolve l'id locale quando l'abitudine e nuova.
    val habitLocalId: Long?,
    val habitRemoteId: String?,
    // Data ISO e quantita registrata, con Tempo rappresentato in secondi interi.
    val date: String,
    val value: Int,
    // Stato del raggiungimento della soglia, distinto da un progresso parziale.
    val isCompleted: Boolean,
    // Metadati temporali per ordinamento delle versioni e indicatore di cancellazione.
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean
)

// Body del POST sync: le liste contengono soltanto i record locali pendingSync.
data class SyncRequestDto(
    // Definizioni di abitudini modificate o cancellate.
    val habits: List<HabitSyncDto>,
    // Progressi da caricare, riferiti alle abitudini della richiesta o gia presenti nel cloud.
    val completions: List<CompletionSyncDto>
)

// Stato completo restituito sia dal download GET sia dal caricamento POST.
data class SyncResponseDto(
    // Liste remote da applicare a Room, comprensive dei tombstone.
    val habits: List<HabitSyncDto>,
    val completions: List<CompletionSyncDto>,
    // Timestamp Unix remoto salvato come ultima sincronizzazione della sessione.
    val lastSync: Long
)

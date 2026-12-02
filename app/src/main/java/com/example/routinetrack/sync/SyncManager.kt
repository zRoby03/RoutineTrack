package com.example.routinetrack.sync

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.routinetrack.data.repository.SyncRepository

// Facciata usata da SettingsViewModel: separa i comandi di sync dal Repository e da WorkManager.
class SyncManager(
    // Contesto necessario a WorkManager e Repository che implementa il protocollo cloud.
    private val context: Context,
    private val syncRepository: SyncRepository
) {
    // Predispone un solo lavoro differibile: non e una pianificazione periodica o automatica.
    // Nelle schermate attuali i pulsanti usano invece i metodi suspend sottostanti.
    fun enqueueSync() {
        // Il parametro generico identifica il CoroutineWorker che WorkManager dovra istanziare.
        val request = OneTimeWorkRequestBuilder<SyncWorker>().build()
        // REPLACE sostituisce un lavoro omonimo gia presente, evitando una coda duplicata.
        WorkManager.getInstance(context).enqueueUniqueWork(
            "routine_track_sync",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    // Delega l'invio immediato della coroutine chiamante e ne restituisce il Result.
    suspend fun syncNow(): Result<Unit> {
        return syncRepository.syncNow()
    }

    // Delega il download dello stato remoto, senza introdurre logica di sync nella UI.
    suspend fun restoreFromCloud(): Result<Unit> {
        return syncRepository.restoreFromCloud()
    }
}

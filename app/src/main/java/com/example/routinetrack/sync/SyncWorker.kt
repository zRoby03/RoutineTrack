package com.example.routinetrack.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.routinetrack.RoutineTrackApplication

// Lavoro in coroutine eseguibile da WorkManager se viene chiamato SyncManager.enqueueSync.
class SyncWorker(
    // Android fornisce contesto applicativo e parametri del lavoro persistito.
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    // Esegue una sync; questo Result appartiene a WorkManager, non a kotlin.Result del Repository.
    override suspend fun doWork(): Result {
        // Recupera dal contenitore di processo le stesse dipendenze usate dall'app in primo piano.
        val app = applicationContext as RoutineTrackApplication
        val result = app.container.syncRepository.syncNow()
        // Qualunque fallimento chiede un nuovo tentativo con le politiche di WorkManager.
        return if (result.isSuccess) Result.success() else Result.retry()
    }
}

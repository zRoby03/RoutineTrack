package com.example.routinetrack.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

// Worker alternativo predisposto per notifiche: lo scheduler attuale usa AlarmManager e Receiver.
// Non esiste qui una richiesta periodica che lo attivi automaticamente.
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    // Legge il titolo dagli input, pubblica una notifica e comunica il completamento a WorkManager.
    override suspend fun doWork(): Result {
        // Ripiego per input assente; l'hash del titolo viene usato come identificatore della notifica.
        val title = inputData.getString(KEY_HABIT_TITLE) ?: "abitudine"
        NotificationHelper.showHabitReminder(applicationContext, title.hashCode().toLong(), title)
        return Result.success()
    }

    companion object {
        // Chiave del Data WorkManager atteso dal worker, non un dato recuperato da Room.
        const val KEY_HABIT_TITLE = "habit_title"
    }
}

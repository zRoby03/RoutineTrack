package com.example.routinetrack.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Componente dichiarato nel Manifest, richiamato dal PendingIntent di AlarmManager.
class HabitReminderReceiver : BroadcastReceiver() {
    // Callback Android breve: pubblica il promemoria e programma la prossima occorrenza giornaliera.
    // Usa gli extra dell'Intent: non rilegge qui frequenza, sessione o completamenti da Room.
    override fun onReceive(context: Context, intent: Intent) {
        // Identificatore, titolo e orario originariamente inseriti dallo scheduler.
        val habitId = intent.getLongExtra(EXTRA_HABIT_ID, -1L)
        val title = intent.getStringExtra(EXTRA_HABIT_TITLE).orEmpty().ifBlank { "abitudine" }
        val hour = intent.getIntExtra(EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(EXTRA_MINUTE, -1)

        NotificationHelper.showHabitReminder(context, habitId, title)

        // Ripianifica solo extra validi; nextTriggerMillis sceglie il giorno successivo se necessario.
        if (habitId > 0 && hour in 0..23 && minute in 0..59) {
            ReminderScheduler(context).schedule(habitId, title, hour, minute)
        }
    }

    companion object {
        // Chiavi condivise con ReminderScheduler per serializzare i dati del broadcast.
        const val EXTRA_HABIT_ID = "habit_id"
        const val EXTRA_HABIT_TITLE = "habit_title"
        const val EXTRA_HOUR = "reminder_hour"
        const val EXTRA_MINUTE = "reminder_minute"
    }
}

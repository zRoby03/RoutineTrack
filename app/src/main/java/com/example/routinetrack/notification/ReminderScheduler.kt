package com.example.routinetrack.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime
import java.time.ZoneId

// Pianifica promemoria locali con AlarmManager; non coinvolge Render o il database remoto.
class ReminderScheduler(private val context: Context) {
    // Servizio di sistema che mantiene gli allarmi anche quando la UI non e in primo piano.
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    // Sostituisce l'allarme della stessa abitudine con la prossima occorrenza dell'ora locale ricevuta.
    fun schedule(habitId: Long, title: String, hour: Int, minute: Int) {
        NotificationHelper.createNotificationChannel(context)
        alarmManager.cancel(pendingIntent(habitId, title, hour, minute))
        // Allarme non esatto, consentito anche in idle: Android puo ritardarne la consegna.
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            nextTriggerMillis(hour, minute),
            pendingIntent(habitId, title, hour, minute)
        )
    }

    // Annulla il PendingIntent identificato dall'id; non elimina la definizione Room dell'abitudine.
    fun cancel(habitId: Long) {
        alarmManager.cancel(pendingIntent(habitId, "", 0, 0))
    }

    // Crea/aggiorna il broadcast privato: habitId come requestCode distingue i promemoria.
    private fun pendingIntent(habitId: Long, title: String, hour: Int, minute: Int): PendingIntent {
        // Gli extra conservano il contenuto necessario al receiver senza una query in onReceive.
        val intent = Intent(context, HabitReminderReceiver::class.java).apply {
            putExtra(HabitReminderReceiver.EXTRA_HABIT_ID, habitId)
            putExtra(HabitReminderReceiver.EXTRA_HABIT_TITLE, title)
            putExtra(HabitReminderReceiver.EXTRA_HOUR, hour)
            putExtra(HabitReminderReceiver.EXTRA_MINUTE, minute)
        }
        return PendingIntent.getBroadcast(
            context,
            habitId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // Converte il prossimo orario civile in millisecondi Unix nel fuso di sistema.
    private fun nextTriggerMillis(hour: Int, minute: Int): Long {
        // now fotografa l'istante locale; trigger viene spostato a domani se l'ora e gia passata.
        val now = LocalDateTime.now()
        var trigger = now.toLocalDate().atTime(hour, minute)
        if (!trigger.isAfter(now)) {
            trigger = trigger.plusDays(1)
        }
        return trigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}

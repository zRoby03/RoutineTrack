package com.example.routinetrack.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

import com.example.routinetrack.MainActivity

// Singleton di presentazione notifiche, condiviso da Activity, scheduler, receiver e worker.
object NotificationHelper {
    // Identificatore stabile del canale che Android mostra nelle impostazioni di sistema.
    const val HABIT_REMINDER_CHANNEL_ID = "habit_reminders"
    // Nome leggibile del canale, distinto dal suo identificatore tecnico.
    private const val CHANNEL_NAME = "Promemoria abitudini"

    // Registrazione idempotente del canale; minSdk 26 consente di usare NotificationChannel direttamente.
    fun createNotificationChannel(context: Context) {
        // Il canale definisce la categoria di notifiche, non un allarme gia pianificato.
        val channel = NotificationChannel(
            HABIT_REMINDER_CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Promemoria giornalieri per le abitudini di RoutineTrack"
        }
        // Servizio Android responsabile della registrazione e delle impostazioni del canale.
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }

    // La soppressione Lint e accompagnata dal controllo esplicito del permesso su Android 13+.
    @SuppressLint("MissingPermission")
    fun showHabitReminder(context: Context, habitId: Long, habitTitle: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Se l'utente ha negato il permesso, termina senza pubblicare o provocare eccezioni.
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        createNotificationChannel(context)

        // Il tap apre l'Activity principale, senza una route di dettaglio specifica dell'abitudine.
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        // PendingIntent concede al sistema un'azione futura; IMMUTABLE ne impedisce alterazioni esterne.
        val contentIntent = PendingIntent.getActivity(
            context,
            habitId.toInt(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Costruisce il contenuto visibile; AutoCancel rimuove la notifica dopo il tap.
        val notification = NotificationCompat.Builder(context, HABIT_REMINDER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("RoutineTrack")
            .setContentText("È il momento di completare: $habitTitle")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        // L'id derivato da habitId sostituisce eventuali notifiche precedenti della stessa abitudine.
        NotificationManagerCompat.from(context)
            .notify(habitId.toInt(), notification)
    }
}

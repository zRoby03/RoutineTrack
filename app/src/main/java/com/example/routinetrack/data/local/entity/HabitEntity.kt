package com.example.routinetrack.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey
import java.time.LocalDate

// Riga Room della tabella habits; i mapper la convertono nel modello di dominio Habit.
@Entity(tableName = "habits")
data class HabitEntity(
    // Chiave locale autogenerata: zero richiede a SQLite di assegnare un nuovo id.
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    // @ColumnInfo separa il nome Kotlin dal nome SQL; null finche il cloud non assegna una chiave.
    @ColumnInfo(name = "remote_id")
    val remoteId: String? = null,
    // Identita del proprietario usata dai DAO per isolare i dati degli account.
    @ColumnInfo(name = "user_id")
    val userId: String = "",
    // Nome e descrizione persistenti visualizzati nelle schermate dell'abitudine.
    val title: String,
    val description: String,
    // Nome enum persistito come testo; il mapper gestisce valori non riconosciuti.
    val category: String,
    // Stringa esadecimale del colore scelto nell'editor.
    val color: String,
    // Nome del tipo BOOLEAN o NUMERIC, senza converter Room dedicati.
    val type: String,
    // Soglia opzionale e unita del contatore; per Tempo si contano secondi.
    val targetValue: Double? = null,
    val unit: String? = null,
    // Regola serializzata da HabitFrequency in DAILY o SPECIFIC:giorni.
    val frequency: String,
    // Abilitazione, orario HH:mm e componenti numeriche del promemoria Android.
    val reminderEnabled: Boolean = false,
    val reminderTime: String? = null,
    val reminderHour: Int? = null,
    val reminderMinute: Int? = null,
    // Limite iniziale incluso del periodo, espresso come data ISO.
    @ColumnInfo(name = "start_date")
    val startDate: String = LocalDate.now().toString(),
    // Limite finale opzionale; null indica nessuna scadenza.
    @ColumnInfo(name = "end_date")
    val endDate: String? = null,
    // Timestamp di creazione e modifica in millisecondi Unix, non date della routine.
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
    // Cancellazione logica conservata per propagare l'eliminazione al server.
    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean = false,
    // True indica che il prossimo invio deve includere questo record.
    @ColumnInfo(name = "pending_sync")
    val pendingSync: Boolean = true
)

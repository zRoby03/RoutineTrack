package com.example.routinetrack.data.remote.dto

import com.squareup.moshi.Json

// DTO generale con JSON snake_case; la sync corrente impiega il distinto HabitSyncDto camelCase.
// @param:Json applica il nome JSON al parametro del costruttore letto da Moshi.
data class HabitDto(
    // Identificatore remoto opzionale, non chiave autogenerata Room.
    val id: String? = null,
    // Proprietario del record remoto.
    @param:Json(name = "user_id")
    val userId: String,
    // Contenuti mostrati nell'editor e nella Home.
    val title: String,
    val description: String,
    // Categoria e tipo sono nomi enum serializzati; color conserva il valore esadecimale.
    val category: String,
    val color: String,
    val type: String,
    // Soglia opzionale, affiancata dall'unita di misura del contatore.
    @param:Json(name = "target_value")
    val targetValue: Double? = null,
    val unit: String? = null,
    // Frequenza nel formato di storage condiviso con HabitFrequency.
    val frequency: String,
    // Configurazione del promemoria: flag e orario HH:mm, non una notifica gia pianificata.
    @param:Json(name = "reminder_enabled")
    val reminderEnabled: Boolean = false,
    @param:Json(name = "reminder_time")
    val reminderTime: String? = null,
    // Periodo ISO opzionale; il mapper fornisce un inizio quando manca nei dati ricevuti.
    @param:Json(name = "start_date")
    val startDate: String? = null,
    @param:Json(name = "end_date")
    val endDate: String? = null,
    // Metadati temporali Unix e tombstone usati nello scambio di versioni dei dati.
    @param:Json(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @param:Json(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
    @param:Json(name = "is_deleted")
    val isDeleted: Boolean = false
)

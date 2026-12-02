package com.example.routinetrack.data.remote.dto

import com.squareup.moshi.Json

// DTO generale dei progressi, distinto da CompletionSyncDto usato dagli endpoint sync attuali.
data class CompletionDto(
    // Chiave del progresso nel database remoto.
    val id: String? = null,
    // Riferimento remoto all'abitudine; @param:Json mappa il nome JSON sul costruttore Kotlin.
    @param:Json(name = "habit_id")
    val habitId: String,
    // Eventuale riferimento locale utile per ricostruire la corrispondenza fra database.
    @param:Json(name = "local_habit_id")
    val localHabitId: Long? = null,
    // Account al quale appartiene il progresso.
    @param:Json(name = "user_id")
    val userId: String,
    // Giorno ISO, quantita e stato di completamento dell'abitudine in quella data.
    val date: String,
    val value: Double = 1.0,
    val completed: Boolean = true,
    // Timestamp Unix per creazione e ultima modifica; is_deleted propaga una cancellazione logica.
    @param:Json(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @param:Json(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
    @param:Json(name = "is_deleted")
    val isDeleted: Boolean = false
)

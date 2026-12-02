package com.example.routinetrack.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.PrimaryKey

// Progresso giornaliero: l'indice univoco impedisce duplicati per utente, abitudine e data.
// habit_id collega logicamente habits; questa Entity non dichiara una ForeignKey Room.
@Entity(
    tableName = "habit_completions",
    indices = [Index(value = ["user_id", "habit_id", "date"], unique = true)]
)
data class HabitCompletionEntity(
    // Identificatore SQLite autogenerato, distinto dall'identificatore del cloud.
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    // Chiave cloud opzionale fino al primo invio riuscito.
    @ColumnInfo(name = "remote_id")
    val remoteId: String? = null,
    // Chiave locale dell'abitudine che riceve il progresso.
    @ColumnInfo(name = "habit_id")
    val habitId: Long,
    // Proprietario remoto necessario a filtrare i progressi dell'account attivo.
    @ColumnInfo(name = "user_id")
    val userId: String = "",
    // Giorno ISO del progresso; il confronto lessicografico permette query BETWEEN sulle date.
    val date: String,
    // Quantita registrata e indicatore del raggiungimento dell'obiettivo.
    val value: Double = 1.0,
    val completed: Boolean = true,
    // Timestamp di creazione del record, indipendente dal giorno indicato in date.
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    // Ultima modifica confrontata dal server nella strategia last-write-wins.
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
    // Marca una cancellazione da sincronizzare senza rimuovere fisicamente il record.
    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean = false,
    // Consente al Repository di selezionare soltanto le modifiche ancora pendenti.
    @ColumnInfo(name = "pending_sync")
    val pendingSync: Boolean = true
)

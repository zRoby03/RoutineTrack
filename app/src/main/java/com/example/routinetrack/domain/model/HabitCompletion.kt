package com.example.routinetrack.domain.model

// Progresso di una singola abitudine in una data; copy permette di creare versioni aggiornate.
data class HabitCompletion(
    // Chiave Room; zero lascia generare la chiave al database durante l'inserimento.
    val id: Long = 0,
    // Chiave del record cloud, non disponibile prima della prima sync.
    val remoteId: String? = null,
    // Identificatore locale dell'abitudine alla quale appartiene il progresso.
    val habitId: Long,
    // Account proprietario: impedisce di aggregare progressi di utenti diversi.
    val userId: String = "",
    // Giorno civile ISO, indipendente dall'ora di aggiornamento del record.
    val date: String,
    // Quantita registrata; per il tempo si contano i secondi.
    val value: Double = 1.0,
    // Indica se il progresso raggiunge la soglia dell'abitudine.
    val completed: Boolean = true,
    // Istante di creazione espresso in millisecondi Unix.
    val createdAt: Long = System.currentTimeMillis(),
    // Istante di modifica usato per risolvere i conflitti di sync.
    val updatedAt: Long = System.currentTimeMillis(),
    // Tombstone: conserva la cancellazione finche viene comunicata al cloud.
    val isDeleted: Boolean = false,
    // True quando il record deve essere incluso nel prossimo invio.
    val pendingSync: Boolean = true
)

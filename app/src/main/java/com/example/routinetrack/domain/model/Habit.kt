package com.example.routinetrack.domain.model

import java.time.LocalDate
import java.time.YearMonth

// Modello di dominio usato da UI e casi d'uso, distinto dall'Entity Room e dai DTO HTTP.
// data class genera equals, hashCode e copy, utile per aggiornamenti immutabili dello stato.
data class Habit(
    // Chiave numerica locale; zero identifica una nuova abitudine ancora da inserire in Room.
    val id: Long = 0,
    // Identificatore cloud; String? ammette l'assenza prima della prima sincronizzazione.
    val remoteId: String? = null,
    // Identifica il proprietario remoto e separa i dati dei diversi account.
    val userId: String = "",
    // Nome mostrato nelle card e nei promemoria.
    val title: String,
    // Testo descrittivo dell'abitudine, eventualmente vuoto.
    val description: String,
    // Categoria tipizzata usata per filtri ed emoji.
    val category: HabitCategory,
    // Colore personalizzato memorizzato come stringa esadecimale.
    val color: String,
    // Distingue completamento singolo e progresso numerico.
    val type: HabitType,
    // Soglia numerica; null per un'abitudine di tipo BOOLEAN.
    val targetValue: Double? = null,
    // Unita visualizzata; per Tempo il valore numerico rappresenta secondi.
    val unit: String? = null,
    // Regola settimanale interpretata da Home e statistiche.
    val frequency: HabitFrequency = HabitFrequency.daily(),
    // Abilita la pianificazione del promemoria durante il salvataggio locale.
    val reminderEnabled: Boolean = false,
    // Orario serializzato HH:mm, usato anche negli scambi con il backend.
    val reminderTime: String? = null,
    // Ora locale opzionale, separata per i controlli dell'editor e AlarmManager.
    val reminderHour: Int? = null,
    // Minuto locale opzionale del promemoria.
    val reminderMinute: Int? = null,
    // Primo giorno del periodo, nel formato ISO yyyy-MM-dd.
    val startDate: String = LocalDate.now().toString(),
    // Ultimo giorno incluso; null indica un periodo senza scadenza.
    val endDate: String? = null,
    // Millisecondi dall'epoca Unix per la creazione del record.
    val createdAt: Long = System.currentTimeMillis(),
    // Ultima modifica: la sincronizzazione lo usa nel confronto last-write-wins.
    val updatedAt: Long = System.currentTimeMillis(),
    // Cancellazione logica, propagabile anche al database remoto.
    val isDeleted: Boolean = false,
    // Segnala una modifica locale ancora da inviare al server.
    val pendingSync: Boolean = true
)

// Extension di dominio: verifica soltanto il periodo inclusivo; i giorni settimanali sono separati.
fun Habit.isActiveOn(date: LocalDate): Boolean {
    // runCatching intercetta date non interpretabili e getOrNull evita di propagarne l'eccezione.
    val start = runCatching { LocalDate.parse(startDate) }.getOrNull()
    // ?.let esegue la conversione soltanto quando endDate non e null.
    val end = endDate?.let { value ->
        runCatching { LocalDate.parse(value) }.getOrNull()
    }
    // Un limite assente o non valido non esclude la data da quel lato del periodo.
    val afterStart = start == null || !date.isBefore(start)
    // L'ultimo giorno resta incluso nel periodo.
    val beforeEnd = end == null || !date.isAfter(end)
    return afterStart && beforeEnd
}

// Restituisce true se il periodo dell'abitudine interseca almeno un giorno del mese richiesto.
fun Habit.isActiveDuring(month: YearMonth): Boolean {
    // Estremi del mese da confrontare con le date opzionali dell'abitudine.
    val firstDay = month.atDay(1)
    val lastDay = month.atEndOfMonth()
    // Le conversioni protette mantengono la stessa tolleranza usata da isActiveOn.
    val start = runCatching { LocalDate.parse(startDate) }.getOrNull()
    val end = endDate?.let { value ->
        runCatching { LocalDate.parse(value) }.getOrNull()
    }
    // Due intervalli si sovrappongono se nessuno termina prima dell'inizio dell'altro.
    val startsBeforeMonthEnds = start == null || !start.isAfter(lastDay)
    val endsAfterMonthStarts = end == null || !end.isBefore(firstDay)
    return startsBeforeMonthEnds && endsAfterMonthStarts
}

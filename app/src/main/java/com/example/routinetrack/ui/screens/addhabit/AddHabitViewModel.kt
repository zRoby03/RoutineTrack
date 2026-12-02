package com.example.routinetrack.ui.screens.addhabit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.routinetrack.data.repository.HabitRepository
import com.example.routinetrack.domain.model.FrequencyMode
import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCategory
import com.example.routinetrack.domain.model.HabitFrequency
import com.example.routinetrack.domain.model.HabitType
import com.example.routinetrack.domain.model.HabitUnit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Stato completo del form, separato dalla riga persistita: consente campi vuoti durante la digitazione.
data class AddHabitUiState(
    // Id opzionale: assente per una nuova abitudine, presente durante la modifica.
    val editingHabitId: Long? = null,
    // Testi modificabili del form e scelta di categoria/colore da convertire nel modello Habit.
    val title: String = "",
    val description: String = "",
    val category: HabitCategory = HabitCategory.HEALTH,
    val color: String = "#C8B88A",
    // Tipo e valore testuale: la conversione numerica viene effettuata solo durante la validazione.
    val type: HabitType = HabitType.BOOLEAN,
    val targetValue: String = "1",
    // Componenti separate del tempo, sommate in secondi al salvataggio.
    val targetHours: Int = 0,
    val targetMinutes: Int = 30,
    val targetSeconds: Int = 0,
    // Unita tipizzata e regola settimanale, con giorni ISO conservati in un Set senza duplicati.
    val unit: HabitUnit = HabitUnit.TIMES,
    val frequencyMode: FrequencyMode = FrequencyMode.DAILY,
    val selectedDays: Set<Int> = HabitFrequency.allDays,
    // Preferenza promemoria e orario locale impostati dal form, dopo l'eventuale permesso Android.
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 20,
    val reminderMinute: Int = 0,
    // Periodo incluso nella visibilita della Home, con fine opzionale.
    val startDate: LocalDate = LocalDate.now(),
    val endDate: LocalDate? = null,
    // Stato dell'operazione, messaggio e id emesso alla UI quando il salvataggio riesce.
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val savedHabitId: Long? = null
)

// Gestisce creazione/modifica, validazione e scrittura tramite Repository, senza conoscere i controlli UI.
class AddHabitViewModel(
    private val habitRepository: HabitRepository,
    private val habitId: Long?
) : ViewModel() {
    // Copia modificabile privata e vista StateFlow pubblica: solo questo ViewModel aggiorna il form.
    private val _uiState = MutableStateFlow(AddHabitUiState(editingHabitId = habitId))
    val uiState: StateFlow<AddHabitUiState> = _uiState.asStateFlow()
    // Originale conserva identita e creazione; loaded impedisce a nuove emissioni di sovrascrivere la bozza.
    private var originalHabit: Habit? = null
    private var loaded = false

    // Blocco del costruttore: per un id esistente avvia il caricamento iniziale legato al ViewModel.
    init {
        if (habitId != null && habitId > 0) {
            viewModelScope.launch {
                habitRepository.observeHabit(habitId).collect { habit ->
                    if (habit != null && !loaded) {
                        originalHabit = habit
                        loaded = true
                        // Normalizza le unita storiche e scompone il target per i menu del tempo.
                        val loadedUnit = HabitUnit.fromLabel(habit.unit)
                        val loadedTimeParts = secondsToTimeParts(
                            habit.targetValue?.toInt()?.takeIf { it > 0 } ?: DEFAULT_TIME_TARGET_SECONDS
                        )
                        _uiState.update {
                            it.copy(
                                title = habit.title,
                                description = habit.description,
                                category = habit.category,
                                color = habit.color,
                                type = habit.type,
                                unit = loadedUnit,
                                targetValue = if (loadedUnit == HabitUnit.TIME) {
                                    "1"
                                } else {
                                    habit.targetValue?.toInt()?.toString().orEmpty()
                                },
                                targetHours = loadedTimeParts.hours,
                                targetMinutes = loadedTimeParts.minutes,
                                targetSeconds = loadedTimeParts.seconds,
                                frequencyMode = habit.frequency.mode,
                                selectedDays = habit.frequency.daysOfWeek,
                                reminderEnabled = habit.reminderEnabled,
                                reminderHour = habit.reminderHour
                                    ?: habit.reminderTime?.substringBefore(":")?.toIntOrNull()
                                    ?: 20,
                                reminderMinute = habit.reminderMinute
                                    ?: habit.reminderTime?.substringAfter(":")?.toIntOrNull()
                                    ?: 0,
                                startDate = parseDateOrDefault(habit.startDate, habit.createdAt),
                                endDate = habit.endDate?.let { endDate -> parseDateOrNull(endDate) }
                            )
                        }
                    }
                }
            }
        }
    }

    // update modifica atomicamente lo StateFlow con copy, mantenendo immutabile lo snapshot precedente.
    fun updateTitle(value: String) = _uiState.update { it.copy(title = value, errorMessage = null) }
    // Riceve la descrizione dal campo testuale senza accedere alla persistenza.
    fun updateDescription(value: String) = _uiState.update { it.copy(description = value) }
    // Aggiorna la categoria selezionata, usata anche per l'emoji dell'editor.
    fun updateCategory(value: HabitCategory) = _uiState.update { it.copy(category = value) }
    // Conserva il valore esadecimale scelto dal selettore di colori.
    fun updateColor(value: String) = _uiState.update { it.copy(color = value) }
    // Cambia check/contatore senza salvare ancora la definizione dell'abitudine.
    fun updateType(value: HabitType) = _uiState.update { it.copy(type = value, errorMessage = null) }
    // Mantiene al massimo nove cifre nell'input, lasciando la verifica della soglia a saveHabit.
    fun updateTargetValue(value: String) {
        _uiState.update { state ->
            val cleaned = value.filter { char -> char.isDigit() }.take(9)
            state.copy(targetValue = cleaned, errorMessage = null)
        }
    }
    // Passa all'unita numerica scelta e prepara il target coerente con il controllo Tempo o intero.
    fun updateUnit(value: HabitUnit) {
        _uiState.update { state ->
            // Conversione tollerante: valori vuoti/non positivi ricadono sul target temporale predefinito.
            val currentTarget = state.targetValue.toIntOrNull()?.takeIf { it > 0 }
            val timeParts = secondsToTimeParts(currentTarget ?: DEFAULT_TIME_TARGET_SECONDS)
            state.copy(
                unit = value,
                type = HabitType.NUMERIC,
                targetValue = if (value == HabitUnit.TIME) {
                    "1"
                } else {
                    if (state.unit == HabitUnit.TIME) {
                        "1"
                    } else {
                        currentTarget?.toString() ?: "1"
                    }
                },
                targetHours = if (value == HabitUnit.TIME) timeParts.hours else state.targetHours,
                targetMinutes = if (value == HabitUnit.TIME) timeParts.minutes else state.targetMinutes,
                targetSeconds = if (value == HabitUnit.TIME) timeParts.seconds else state.targetSeconds,
                errorMessage = null
            )
        }
    }
    // Imposta le ore dell'obiettivo entro il range offerto dall'editor.
    fun updateTargetHours(value: Int) = _uiState.update {
        it.copy(targetHours = value.coerceIn(0, 99), errorMessage = null)
    }
    // Minuti e secondi sono componenti del tempo, non quantita totali indipendenti.
    fun updateTargetMinutes(value: Int) = _uiState.update {
        it.copy(targetMinutes = value.coerceIn(0, 59), errorMessage = null)
    }
    // Limita i secondi al range 0..59 e rimuove un eventuale errore precedente del form.
    fun updateTargetSeconds(value: Int) = _uiState.update {
        it.copy(targetSeconds = value.coerceIn(0, 59), errorMessage = null)
    }
    // Lo switch aggiorna la bozza; l'allarme Android viene gestito soltanto dal Repository al salvataggio.
    fun updateReminderEnabled(value: Boolean) = _uiState.update { it.copy(reminderEnabled = value) }
    // Ora del promemoria nel formato civile 0..23.
    fun updateReminderHour(value: Int) = _uiState.update { it.copy(reminderHour = value.coerceIn(0, 23), errorMessage = null) }
    // Minuto del promemoria nel formato 0..59.
    fun updateReminderMinute(value: Int) = _uiState.update { it.copy(reminderMinute = value.coerceIn(0, 59), errorMessage = null) }
    // Cambia l'inizio e rimuove una fine che diventerebbe precedente al nuovo valore.
    fun updateStartDate(value: LocalDate) {
        _uiState.update { state ->
            state.copy(
                startDate = value,
                endDate = state.endDate?.takeIf { !it.isBefore(value) },
                errorMessage = null
            )
        }
    }
    // null equivale a "nessuna fine"; la coerenza con l'inizio viene verificata al salvataggio.
    fun updateEndDate(value: LocalDate?) = _uiState.update { it.copy(endDate = value, errorMessage = null) }

    // Seleziona tutti i giorni o una regola personalizzata mantenendo la bozza nel ViewModel.
    fun updateFrequencyMode(value: FrequencyMode) {
        _uiState.update { it.copy(frequencyMode = value) }
    }

    // Aggiunge/rimuove un giorno ISO, ma impedisce di lasciare vuoto l'insieme selezionato.
    fun toggleDay(day: Int) {
        _uiState.update { state ->
            val updatedDays = if (state.selectedDays.contains(day)) {
                state.selectedDays - day
            } else {
                state.selectedDays + day
            }
            state.copy(selectedDays = updatedDays.ifEmpty { setOf(day) })
        }
    }

    // Valida lo snapshot, costruisce Habit e avvia il salvataggio Room nella coroutine del ViewModel.
    fun saveHabit() {
        // Fotografa i dati del form e converte il target, in secondi per Tempo.
        val state = _uiState.value
        val target = if (state.unit == HabitUnit.TIME) {
            state.timeTargetSeconds().toDouble()
        } else {
            state.targetValue.toDoubleOrNull()
        }

        // when restituisce il primo errore individuato oppure null per una bozza valida.
        val error = when {
            state.title.isBlank() -> "Il titolo è obbligatorio"
            state.type == HabitType.NUMERIC && state.unit == HabitUnit.TIME && state.timeTargetSeconds() <= 0 ->
                "Il tempo deve essere maggiore di zero"
            state.type == HabitType.NUMERIC && state.unit != HabitUnit.TIME && (target == null || target <= 0.0) ->
                "Inserisci un obiettivo valido"
            state.frequencyMode == FrequencyMode.SPECIFIC_DAYS && state.selectedDays.isEmpty() ->
                "Scegli almeno un giorno"
            state.endDate != null && state.endDate.isBefore(state.startDate) ->
                "La data finale deve essere uguale o successiva alla data iniziale"
            else -> null
        }
        if (error != null) {
            _uiState.update { it.copy(errorMessage = error) }
            return
        }

        // La UI riceve isSaving e poi savedHabitId/errore, senza eseguire direttamente la scrittura.
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            // Conserva id/remoto/creazione dell'originale e serializza data, frequenza e promemoria.
            val base = originalHabit
            val habit = Habit(
                id = base?.id ?: 0,
                remoteId = base?.remoteId,
                userId = base?.userId ?: "",
                title = state.title.trim(),
                description = state.description.trim(),
                category = state.category,
                color = state.color,
                type = state.type,
                targetValue = if (state.type == HabitType.NUMERIC) target else null,
                unit = if (state.type == HabitType.NUMERIC) state.unit.label else null,
                frequency = if (state.frequencyMode == FrequencyMode.DAILY) {
                    HabitFrequency.daily()
                } else {
                    HabitFrequency.specific(state.selectedDays)
                },
                reminderEnabled = state.reminderEnabled,
                reminderTime = if (state.reminderEnabled) {
                    "${state.reminderHour.twoDigits()}:${state.reminderMinute.twoDigits()}"
                } else {
                    null
                },
                reminderHour = if (state.reminderEnabled) state.reminderHour else null,
                reminderMinute = if (state.reminderEnabled) state.reminderMinute else null,
                startDate = state.startDate.toString(),
                endDate = state.endDate?.toString(),
                createdAt = base?.createdAt ?: System.currentTimeMillis()
            )

            // Result separa esito positivo da eccezione; savedHabitId viene osservato dalla schermata.
            val result = habitRepository.saveHabit(habit)
            _uiState.update {
                it.copy(
                    isSaving = false,
                    savedHabitId = result.getOrNull(),
                    errorMessage = if (result.isFailure) {
                        result.exceptionOrNull()?.toSaveMessage() ?: "Salvataggio non riuscito. Riprova."
                    } else {
                        null
                    }
                )
            }
        }
    }

    companion object {
        // Factory che cattura Repository e id opzionale, usata dal NavHost per l'editor corretto.
        fun factory(
            habitRepository: HabitRepository,
            habitId: Long?
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                // Implementazione generica dell'interfaccia Android di creazione dei ViewModel.
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AddHabitViewModel(habitRepository, habitId) as T
                }
            }
        }
    }
}

// Extension privata per serializzare componenti HH:mm con zero iniziale.
private fun Int.twoDigits(): String = toString().padStart(2, '0')

// Target di ripiego per un tempo non ancora impostato, espresso in secondi.
private const val DEFAULT_TIME_TARGET_SECONDS = 30 * 60

// Terna intera privata di ore, minuti e secondi, usata per adattare il valore ai menu del form.
private data class TimeParts(
    val hours: Int,
    val minutes: Int,
    val seconds: Int
)

// Conversione ISO protetta: una data non interpretabile restituisce null invece di interrompere il form.
private fun parseDateOrNull(value: String): LocalDate? {
    return runCatching { LocalDate.parse(value) }.getOrNull()
}

// Se manca una data valida usa il giorno di creazione dell'abitudine nel fuso del dispositivo.
private fun parseDateOrDefault(value: String, createdAt: Long): LocalDate {
    return parseDateOrNull(value)
        ?: Instant.ofEpochMilli(createdAt)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
}

// Extension dello stato: converte le componenti visibili nell'unico intero salvato nel dominio.
private fun AddHabitUiState.timeTargetSeconds(): Int {
    return targetHours.coerceAtLeast(0) * 3600 +
        targetMinutes.coerceIn(0, 59) * 60 +
        targetSeconds.coerceIn(0, 59)
}

// Divisione intera e resto scompongono un totale non negativo per i controlli di editing.
private fun secondsToTimeParts(totalSeconds: Int): TimeParts {
    val safeSeconds = totalSeconds.coerceAtLeast(0)
    return TimeParts(
        hours = safeSeconds / 3600,
        minutes = (safeSeconds % 3600) / 60,
        seconds = safeSeconds % 60
    )
}

// Trasforma l'errore del Repository in un messaggio sintetico senza dettagli tecnici del database.
private fun Throwable.toSaveMessage(): String {
    return when (message) {
        "Effettua il login prima di modificare le routine." ->
            "Accedi prima di salvare una routine."
        else ->
            "Salvataggio non riuscito. Riprova."
    }
}

package com.example.routinetrack.data.repository

import com.example.routinetrack.data.local.dao.HabitCompletionDao
import com.example.routinetrack.data.local.dao.HabitDao
import com.example.routinetrack.data.local.dao.UserDao
import com.example.routinetrack.data.local.entity.HabitCompletionEntity
import com.example.routinetrack.data.mapper.toDomain
import com.example.routinetrack.data.mapper.toEntity
import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCompletion
import com.example.routinetrack.notification.ReminderScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// Repository offline-first: i ViewModel leggono/scrivono Room, poi una sync separata usa pendingSync.
// OptIn abilita flatMapLatest, che sostituisce i flussi precedenti quando cambia l'account osservato.
@OptIn(ExperimentalCoroutinesApi::class)
class HabitRepository(
    // DAO delle definizioni, dei progressi e dell'account attivo, iniettati da AppContainer.
    private val habitDao: HabitDao,
    private val completionDao: HabitCompletionDao,
    private val userDao: UserDao,
    // Servizio Android chiamato dopo salvataggio e cancellazione per aggiornare gli allarmi.
    private val reminderScheduler: ReminderScheduler
) {
    // Espone modelli di dominio dell'utente attivo; senza account emette una lista vuota.
    fun observeHabits(): Flow<List<Habit>> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(emptyList())
            habitDao.observeHabitsForUser(userId).map { habits -> habits.map { it.toDomain() } }
        }
    }

    // Osserva habitId e ne verifica proprietario e cancellazione prima di esporlo alla UI.
    fun observeHabit(habitId: Long): Flow<Habit?> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(null)
            habitDao.getHabitById(habitId).map { habit ->
                habit?.takeIf { it.userId == userId && !it.isDeleted }?.toDomain()
            }
        }
    }

    // Progressi non cancellati dell'utente, convertiti da Entity a dominio senza copiarli nella UI.
    fun observeAllCompletions(): Flow<List<HabitCompletion>> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(emptyList())
            completionDao.observeCompletionsForUser(userId).map { completions ->
                completions.map { it.toDomain() }
            }
        }
    }

    // Storico di una abitudine: completa il filtro del DAO controllando anche l'identita attiva.
    fun observeCompletionsForHabit(habitId: Long): Flow<List<HabitCompletion>> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(emptyList())
            completionDao.getCompletionsForHabit(habitId).map { completions ->
                completions
                    .filter { it.userId == userId && !it.isDeleted }
                    .map { it.toDomain() }
            }
        }
    }

    // Carica reattivamente i progressi della data ISO richiesta dalla Home.
    fun observeCompletionsByDate(date: String): Flow<List<HabitCompletion>> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(emptyList())
            completionDao.getCompletionsByDate(userId, date).map { completions ->
                completions.map { it.toDomain() }
            }
        }
    }

    // combine ricalcola i contatori quando cambia uno dei tre risultati Room dell'account.
    fun observeLocalCounts(): Flow<LocalDataCounts> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(LocalDataCounts())
            combine(
                habitDao.countActiveHabitsForUser(userId),
                habitDao.countPendingHabitsForUser(userId),
                completionDao.countPendingCompletionsForUser(userId)
            ) { activeHabits, pendingHabits, pendingCompletions ->
                LocalDataCounts(
                    activeHabits = activeHabits,
                    unsyncedItems = pendingHabits + pendingCompletions
                )
            }
        }
    }

    // Salva un'abitudine, aggiorna il promemoria e restituisce id o errore racchiuso in Result.
    // suspend permette ai DAO di sospendere senza bloccare il main thread della schermata.
    suspend fun saveHabit(habit: Habit): Result<Long> {
        return runCatching {
            // Identita richiesta e timestamp unico per tutti i metadati di questo salvataggio.
            val userId = requireUserId()
            val now = System.currentTimeMillis()
            // Conserva la data di creazione quando si modifica una riga gia esistente.
            val baseCreatedAt = if (habit.id == 0L) now else habit.createdAt
            // copy produce un nuovo valore immutabile e marca la modifica da inviare al cloud.
            val entity = habit.copy(
                userId = userId,
                updatedAt = now,
                createdAt = baseCreatedAt,
                pendingSync = true
            ).toEntity(pendingSync = true)

            // Id zero inserisce; un id gia assegnato aggiorna la riga e conserva la sua chiave.
            val localId = if (habit.id == 0L) {
                habitDao.insertHabit(entity)
            } else {
                habitDao.updateHabit(entity)
                habit.id
            }

            // Il record salvato fornisce titolo e orario effettivi per l'allarme del dispositivo.
            val saved = habitDao.getHabitByIdOnce(localId)
            if (saved?.reminderEnabled == true) {
                // Ripiego sul vecchio orario testuale se mancano le componenti numeriche separate.
                val hour = saved.reminderHour ?: saved.reminderTime?.substringBefore(":")?.toIntOrNull()
                val minute = saved.reminderMinute ?: saved.reminderTime?.substringAfter(":")?.toIntOrNull()
                if (hour != null && minute != null) {
                    reminderScheduler.schedule(localId, saved.title, hour, minute)
                }
            } else {
                reminderScheduler.cancel(localId)
            }
            localId
        }
    }

    // Scrive il progresso per habit e data, riusando gli id del record giornaliero se gia presente.
    // value viene limitato a zero; completed viene deciso dal ViewModel in base alla soglia.
    suspend fun setCompletion(
        habit: Habit,
        date: String,
        value: Double,
        completed: Boolean
    ): Result<Unit> {
        return runCatching {
            val userId = requireUserId()
            val now = System.currentTimeMillis()
            // La chiave logica utente/abitudine/data evita di creare un evento per ogni tap sul piu.
            val existing = completionDao.getCompletionForHabitOnDate(habit.id, userId, date)
            // Il record mantiene creazione e remoteId ma rende la nuova versione pendingSync.
            val completion = HabitCompletionEntity(
                id = existing?.id ?: 0,
                remoteId = existing?.remoteId,
                habitId = habit.id,
                userId = userId,
                date = date,
                value = value.coerceAtLeast(0.0),
                completed = completed,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                pendingSync = true
            )
            completionDao.insertOrUpdateCompletion(completion)
        }
    }

    // Cancellazione logica locale e annullamento del relativo allarme, senza richiesta HTTP immediata.
    suspend fun deleteHabit(habitId: Long): Result<Unit> {
        return runCatching {
            habitDao.softDeleteHabit(habitId)
            reminderScheduler.cancel(habitId)
        }
    }

    // Fallisce se manca l'account remoto; runCatching delle operazioni pubbliche conserva l'errore.
    private suspend fun requireUserId(): String {
        return userDao.getLoggedUserOnce()?.remoteId
            ?: error("Effettua il login prima di modificare le routine.")
    }
}

// Valore aggregato della schermata Account; non rappresenta una tabella aggiuntiva.
data class LocalDataCounts(
    // Definizioni attive e numero totale di definizioni/progressi ancora pendenti.
    val activeHabits: Int = 0,
    val unsyncedItems: Int = 0
)

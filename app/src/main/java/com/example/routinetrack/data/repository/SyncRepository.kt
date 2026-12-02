package com.example.routinetrack.data.repository

import com.example.routinetrack.data.local.dao.HabitCompletionDao
import com.example.routinetrack.data.local.dao.HabitDao
import com.example.routinetrack.data.local.dao.UserDao
import com.example.routinetrack.data.local.entity.HabitCompletionEntity
import com.example.routinetrack.data.local.entity.HabitEntity
import com.example.routinetrack.data.remote.ApiService
import com.example.routinetrack.data.remote.dto.CompletionSyncDto
import com.example.routinetrack.data.remote.dto.HabitSyncDto
import com.example.routinetrack.data.remote.dto.SyncRequestDto
import com.example.routinetrack.data.remote.dto.SyncResponseDto
import com.example.routinetrack.data.session.SessionManager
import com.example.routinetrack.domain.model.HabitCategory
import com.example.routinetrack.domain.model.HabitFrequency
import com.example.routinetrack.domain.model.HabitType
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

// Sincronizzazione manuale: legge record pendenti da Room e scambia DTO con il backend autenticato.
// I conflitti remoti sono risolti dal server sui timestamp; qui la risposta viene applicata a Room.
@OptIn(ExperimentalCoroutinesApi::class)
class SyncRepository(
    // Retrofit, DAO e SessionManager sono iniettati; nessuna Composable esegue queste operazioni.
    private val apiService: ApiService,
    private val habitDao: HabitDao,
    private val completionDao: HabitCompletionDao,
    private val userDao: UserDao,
    private val sessionManager: SessionManager
) {
    // Carica le modifiche, applica lo stato ricevuto e salva l'ultimo sync; Result contiene gli errori.
    suspend fun syncNow(): Result<Unit> {
        return runCatching {
            // Token e identita devono appartenere allo stesso account locale attivo.
            val credentials = currentCredentials()
            val userId = credentials.userId
            // Le liste includono anche record cancellati logicamente da propagare al cloud.
            val pendingHabits = habitDao.getPendingHabits(userId)
            val pendingCompletions = completionDao.getPendingCompletions(userId)
            // La richiesta POST sospende senza bloccare il thread UI durante l'attesa HTTP.
            val response = apiService.syncData(
                authorization = credentials.authorization,
                userId = userId,
                request = SyncRequestDto(
                    habits = pendingHabits.map { it.toSyncDto() },
                    // Scarta progressi privi di abitudine appartenente allo stesso utente.
                    completions = pendingCompletions.mapNotNull { completion ->
                        val habit = habitDao.getHabitByIdForUser(completion.habitId, userId)
                            ?: return@mapNotNull null
                        completion.toSyncDto(habitRemoteId = habit.remoteId)
                    }
                )
            )
            applyRemoteState(userId, response)
            sessionManager.saveLastSync(response.lastSync)
        }
    }

    // Scarica e applica il cloud senza caricare prima i pending locali: non realizza un merge protetto.
    // Gli aggiornamenti avvengono tramite DAO; questa funzione non ripianifica i promemoria Android.
    suspend fun restoreFromCloud(): Result<Unit> {
        return runCatching {
            val credentials = currentCredentials()
            val userId = credentials.userId
            val response = apiService.getSyncData(credentials.authorization, userId)
            applyRemoteState(userId, response)
            sessionManager.saveLastSync(response.lastSync)
        }
    }

    // Somma reattiva dei record pendenti del solo account corrente; senza sessione emette zero.
    fun observePendingCount(): Flow<Int> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(0)
            combine(
                habitDao.countPendingHabitsForUser(userId),
                completionDao.countPendingCompletionsForUser(userId)
            ) { habits, completions -> habits + completions }
        }
    }

    // Legge il timestamp conservato nelle preferenze della sessione, non interroga il server.
    fun getLastSync(): Long = sessionManager.getLastSync()

    // Prepara l'header Bearer; error/check lanciano eccezioni raccolte dal runCatching chiamante.
    private suspend fun currentCredentials(): SyncCredentials {
        val userId = userDao.getLoggedUserOnce()?.remoteId
            ?: error("Effettua il login prima di sincronizzare.")
        val session = sessionManager.getCurrentUser()
            ?: error("La sessione è scaduta. Effettua nuovamente il login.")
        val token = session.token?.takeIf { it.isNotBlank() }
            ?: error("La sessione non è più valida. Effettua nuovamente il login.")
        check(session.userId == userId) { "La sessione locale non corrisponde all'utente attivo." }
        return SyncCredentials(userId, "Bearer $token")
    }

    // Riallinea id e contenuti della risposta; ogni scrittura DAO resta un'operazione separata.
    // I record ricevuti sostituiscono le versioni locali corrispondenti e diventano non pendenti.
    private suspend fun applyRemoteState(userId: String, response: SyncResponseDto) {
        response.habits.forEach { dto ->
            // Usa l'id locale solo se del proprietario; altrimenti cerca per remoteId o inserisce.
            val localId = dto.localId
                ?.takeIf { id -> habitDao.getHabitByIdForUser(id, userId) != null }
                ?: dto.remoteId?.let { habitDao.getHabitByRemoteIdForUser(it, userId)?.id }
                ?: 0L

            if (localId == 0L) {
                // Una nuova chiave locale viene associata alla chiave remota assegnata dal server.
                val insertedId = habitDao.insertHabit(dto.toEntity(userId = userId, localId = 0L))
                habitDao.updateSyncState(insertedId, userId, dto.remoteId, dto.updatedAt)
            } else {
                habitDao.updateHabit(dto.toEntity(userId = userId, localId = localId))
                habitDao.updateSyncState(localId, userId, dto.remoteId, dto.updatedAt)
            }
        }

        response.completions.forEach { dto ->
            // Il progresso richiede prima la corrispondenza locale dell'abitudine; se manca lo salta.
            val habitLocalId = dto.habitLocalId
                ?.takeIf { id -> habitDao.getHabitByIdForUser(id, userId) != null }
                ?: dto.habitRemoteId?.let { habitDao.getHabitByRemoteIdForUser(it, userId)?.id }
                ?: return@forEach
            val localId = dto.localId
                ?.takeIf { id -> completionDao.getCompletionByIdForUser(id, userId) != null }
                ?: dto.remoteId?.let { completionDao.getCompletionByRemoteIdForUser(it, userId)?.id }
                ?: 0L

            if (localId == 0L) {
                val insertedId = completionDao.insertOrUpdateCompletion(
                    dto.toEntity(userId = userId, habitLocalId = habitLocalId, localId = 0L)
                )
                completionDao.updateSyncState(insertedId, userId, dto.remoteId, dto.updatedAt)
            } else {
                completionDao.insertOrUpdateCompletion(
                    dto.toEntity(userId = userId, habitLocalId = habitLocalId, localId = localId)
                )
                completionDao.updateSyncState(localId, userId, dto.remoteId, dto.updatedAt)
            }
        }
    }
}

// Oggetto privato in memoria: evita di separare userId e header della medesima operazione.
private data class SyncCredentials(
    val userId: String,
    val authorization: String
)

// Mapper specifico del protocollo: converte soglia Double in intero e usa category nel campo emoji.
private fun HabitEntity.toSyncDto(): HabitSyncDto {
    return HabitSyncDto(
        localId = id,
        remoteId = remoteId,
        userId = userId,
        title = title,
        description = description.ifBlank { null },
        emoji = category,
        color = color,
        targetValue = (targetValue ?: 1.0).toInt().coerceAtLeast(1),
        unit = unit,
        activeDays = frequency,
        reminderTime = reminderTime,
        startDate = startDate,
        endDate = endDate,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted
    )
}

// Ricrea un progresso Room dal JSON; i riferimenti locali provengono dalla riconciliazione degli id.
private fun CompletionSyncDto.toEntity(userId: String, habitLocalId: Long, localId: Long): HabitCompletionEntity {
    return HabitCompletionEntity(
        id = localId,
        remoteId = remoteId,
        habitId = habitLocalId,
        userId = userId,
        date = date,
        value = value.toDouble(),
        completed = isCompleted,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        pendingSync = false
    )
}

// Converte il JSON corrente in Entity; ricava il tipo da unita e soglia, non da un campo type.
private fun HabitSyncDto.toEntity(userId: String, localId: Long): HabitEntity {
    // Un nome categoria sconosciuto non interrompe il download: viene usato OTHER.
    val parsedCategory = runCatching { HabitCategory.valueOf(emoji ?: HabitCategory.OTHER.name) }
        .getOrDefault(HabitCategory.OTHER)
    // Il protocollo riconosce un check singolo quando mancano unita e obiettivi superiori a uno.
    val type = if (unit.isNullOrBlank() && targetValue <= 1) HabitType.BOOLEAN else HabitType.NUMERIC

    return HabitEntity(
        id = localId,
        remoteId = remoteId,
        userId = userId,
        title = title,
        description = description.orEmpty(),
        category = parsedCategory.name,
        color = color ?: "#C8B88A",
        type = type.name,
        targetValue = if (type == HabitType.NUMERIC) targetValue.toDouble() else null,
        unit = unit,
        frequency = activeDays ?: HabitFrequency.daily().toStorage(),
        reminderEnabled = !reminderTime.isNullOrBlank(),
        reminderTime = reminderTime,
        reminderHour = reminderTime?.substringBefore(":")?.toIntOrNull(),
        reminderMinute = reminderTime?.substringAfter(":")?.toIntOrNull(),
        startDate = startDate ?: LocalDate.now().toString(),
        endDate = endDate,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        pendingSync = false
    )
}

// Riduce il progresso a intero non negativo e include entrambi i riferimenti all'abitudine.
private fun HabitCompletionEntity.toSyncDto(habitRemoteId: String?): CompletionSyncDto {
    return CompletionSyncDto(
        localId = id,
        remoteId = remoteId,
        userId = userId,
        habitLocalId = habitId,
        habitRemoteId = habitRemoteId,
        date = date,
        value = value.toInt().coerceAtLeast(0),
        isCompleted = completed,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted
    )
}

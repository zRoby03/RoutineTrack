package com.example.routinetrack.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.routinetrack.data.local.entity.HabitCompletionEntity
import kotlinx.coroutines.flow.Flow

// Accesso ai progressi giornalieri: Room associa i parametri :nome agli argomenti dei metodi.
// I Flow riemettono i risultati su invalidazione; le funzioni suspend restituiscono un risultato singolo.
@Dao
interface HabitCompletionDao {
    // Osserva i progressi visibili del proprietario, ordinati dal giorno piu recente.
    @Query("SELECT * FROM habit_completions WHERE user_id = :userId AND is_deleted = 0 ORDER BY date DESC")
    fun observeCompletionsForUser(userId: String): Flow<List<HabitCompletionEntity>>

    // Snapshot singolo delle righe visibili dell'account, senza continuare a raccogliere le invalidazioni.
    @Query("SELECT * FROM habit_completions WHERE user_id = :userId AND is_deleted = 0 ORDER BY date DESC")
    suspend fun getCompletionsForUserOnce(userId: String): List<HabitCompletionEntity>

    // Osserva i progressi di una chiave locale; il Repository filtra anche l'account.
    @Query("SELECT * FROM habit_completions WHERE habit_id = :habitId AND is_deleted = 0 ORDER BY date DESC")
    fun getCompletionsForHabit(habitId: Long): Flow<List<HabitCompletionEntity>>

    // Elenca i progressi di una giornata dell'account, utili per ricostruire la Home.
    @Query("SELECT * FROM habit_completions WHERE user_id = :userId AND date = :date AND is_deleted = 0 ORDER BY created_at DESC")
    fun getCompletionsByDate(userId: String, date: String): Flow<List<HabitCompletionEntity>>

    // Seleziona un intervallo inclusivo di date ISO per i report dell'utente.
    @Query("SELECT * FROM habit_completions WHERE user_id = :userId AND date BETWEEN :startDate AND :endDate AND is_deleted = 0 ORDER BY date DESC")
    fun getCompletionsInRange(userId: String, startDate: String, endDate: String): Flow<List<HabitCompletionEntity>>

    // Cerca il progresso del giorno anche se cancellato: consente di aggiornare la stessa riga.
    @Query("SELECT * FROM habit_completions WHERE habit_id = :habitId AND user_id = :userId AND date = :date LIMIT 1")
    suspend fun getCompletionForHabitOnDate(habitId: Long, userId: String, date: String): HabitCompletionEntity?

    // Lettura per sola chiave locale; chi la usa deve verificare il proprietario.
    @Query("SELECT * FROM habit_completions WHERE id = :id LIMIT 1")
    suspend fun getCompletionByIdOnce(id: Long): HabitCompletionEntity?

    // Lettura puntuale protetta dal filtro dell'account durante l'applicazione della sync.
    @Query("SELECT * FROM habit_completions WHERE id = :id AND user_id = :userId LIMIT 1")
    suspend fun getCompletionByIdForUser(id: Long, userId: String): HabitCompletionEntity?

    // REPLACE risolve anche l'indice unico utente/abitudine/data; restituisce l'id salvato.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateCompletion(completion: HabitCompletionEntity): Long

    // Cancella fisicamente il progresso abitudine/data; non imposta pending_sync.
    @Query("DELETE FROM habit_completions WHERE habit_id = :habitId AND date = :date")
    suspend fun deleteCompletion(habitId: Long, date: String)

    // Recupera tutte le modifiche dell'account ancora da inviare, inclusi i tombstone.
    @Query("SELECT * FROM habit_completions WHERE user_id = :userId AND pending_sync = 1")
    suspend fun getPendingCompletions(userId: String): List<HabitCompletionEntity>

    // Alimenta il contatore reattivo di elementi pendenti nella schermata Account.
    @Query("SELECT COUNT(*) FROM habit_completions WHERE user_id = :userId AND pending_sync = 1")
    fun countPendingCompletionsForUser(userId: String): Flow<Int>

    // Individua una riga per chiave cloud, senza filtro utente in questa variante.
    @Query("SELECT * FROM habit_completions WHERE remote_id = :remoteId LIMIT 1")
    suspend fun getCompletionByRemoteId(remoteId: String): HabitCompletionEntity?

    // Ricostruisce la corrispondenza cloud/Room limitandola al proprietario attivo.
    @Query("SELECT * FROM habit_completions WHERE remote_id = :remoteId AND user_id = :userId LIMIT 1")
    suspend fun getCompletionByRemoteIdForUser(remoteId: String, userId: String): HabitCompletionEntity?

    // Conferma l'invio e aggiorna metadati remoti soltanto sul record dell'utente richiesto.
    @Query("UPDATE habit_completions SET remote_id = :remoteId, pending_sync = 0, updated_at = :updatedAt WHERE id = :id AND user_id = :userId")
    suspend fun updateSyncState(
        id: Long,
        userId: String,
        remoteId: String?,
        updatedAt: Long = System.currentTimeMillis()
    )
}

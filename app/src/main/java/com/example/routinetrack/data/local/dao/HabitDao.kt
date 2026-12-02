package com.example.routinetrack.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.routinetrack.data.local.entity.HabitEntity
import kotlinx.coroutines.flow.Flow

// Contratto Room: genera SQL parametrizzato e accessi asincroni, senza query nelle Composable.
// Flow emette nuove liste al cambiare della tabella; suspend esegue una singola operazione Room.
@Dao
interface HabitDao {
    // Osserva solo abitudini non cancellate di userId, dalla creazione piu recente.
    @Query("SELECT * FROM habits WHERE user_id = :userId AND is_deleted = 0 ORDER BY created_at DESC")
    fun observeHabitsForUser(userId: String): Flow<List<HabitEntity>>

    // Stessa selezione della lista osservabile, ma restituisce un solo snapshot per un'operazione suspend.
    @Query("SELECT * FROM habits WHERE user_id = :userId AND is_deleted = 0 ORDER BY created_at DESC")
    suspend fun getHabitsForUserOnce(userId: String): List<HabitEntity>

    // Osserva una chiave locale senza filtro utente: il chiamante deve controllare il proprietario.
    @Query("SELECT * FROM habits WHERE id = :id LIMIT 1")
    fun getHabitById(id: Long): Flow<HabitEntity?>

    // Lettura singola nullable della stessa chiave; nessun record corrispondente restituisce null.
    @Query("SELECT * FROM habits WHERE id = :id LIMIT 1")
    suspend fun getHabitByIdOnce(id: Long): HabitEntity?

    // Lettura singola vincolata sia alla chiave locale sia all'account.
    @Query("SELECT * FROM habits WHERE id = :id AND user_id = :userId LIMIT 1")
    suspend fun getHabitByIdForUser(id: Long, userId: String): HabitEntity?

    // Inserisce o sostituisce su conflitto di chiave; restituisce l'id locale della riga salvata.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(habit: HabitEntity): Long

    // Aggiorna le colonne dell'Entity identificata dalla sua chiave primaria.
    @Update
    suspend fun updateHabit(habit: HabitEntity)

    // Segna la cancellazione e la modifica pendente; updatedAt alimenta il confronto remoto.
    @Query("UPDATE habits SET is_deleted = 1, pending_sync = 1, updated_at = :updatedAt WHERE id = :id")
    suspend fun softDeleteHabit(id: Long, updatedAt: Long = System.currentTimeMillis())

    // Rimozione fisica per id: a differenza della soft delete non lascia un tombstone da inviare.
    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun hardDeleteHabit(id: Long)

    // Include anche le righe cancellate: il cloud deve ricevere anche le eliminazioni.
    @Query("SELECT * FROM habits WHERE user_id = :userId AND pending_sync = 1")
    suspend fun getPendingHabits(userId: String): List<HabitEntity>

    // Conteggio reattivo delle abitudini visibili nel profilo dell'utente.
    @Query("SELECT COUNT(*) FROM habits WHERE user_id = :userId AND is_deleted = 0")
    fun countActiveHabitsForUser(userId: String): Flow<Int>

    // Conteggio reattivo dei record da inviare, compresi quelli cancellati logicamente.
    @Query("SELECT COUNT(*) FROM habits WHERE user_id = :userId AND pending_sync = 1")
    fun countPendingHabitsForUser(userId: String): Flow<Int>

    // Cerca la corrispondenza di una chiave remota senza filtro di proprietario.
    @Query("SELECT * FROM habits WHERE remote_id = :remoteId LIMIT 1")
    suspend fun getHabitByRemoteId(remoteId: String): HabitEntity?

    // Variante usata per riallineare gli id remoti con quelli locali dell'account corrente.
    @Query("SELECT * FROM habits WHERE remote_id = :remoteId AND user_id = :userId LIMIT 1")
    suspend fun getHabitByRemoteIdForUser(remoteId: String, userId: String): HabitEntity?

    // Conferma la sync della riga appartenente a userId e registra chiave e timestamp remoti.
    @Query("UPDATE habits SET remote_id = :remoteId, pending_sync = 0, updated_at = :updatedAt WHERE id = :id AND user_id = :userId")
    suspend fun updateSyncState(
        id: Long,
        userId: String,
        remoteId: String?,
        updatedAt: Long = System.currentTimeMillis()
    )
}

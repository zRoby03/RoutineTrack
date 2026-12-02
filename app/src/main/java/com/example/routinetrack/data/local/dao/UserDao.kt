package com.example.routinetrack.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.routinetrack.data.local.entity.UserEntity
import kotlinx.coroutines.flow.Flow

// Contratto per l'account attivo sul dispositivo, non per l'elenco degli utenti remoti TiDB.
@Dao
interface UserDao {
    // Flow nullable: la UI riceve null se non esiste un account locale con accesso attivo.
    @Query("SELECT * FROM users WHERE is_logged_in = 1 LIMIT 1")
    fun getLoggedUser(): Flow<UserEntity?>

    // Variante suspend: legge una sola volta l'account per un'azione del Repository.
    @Query("SELECT * FROM users WHERE is_logged_in = 1 LIMIT 1")
    suspend fun getLoggedUserOnce(): UserEntity?

    // Sostituisce il record con la stessa chiave, senza salvare password o token nella tabella.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity)

    // Rimuove l'identita attiva; non elimina abitudini, progressi o l'account nel cloud.
    @Query("DELETE FROM users")
    suspend fun clearUser()
}

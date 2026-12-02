package com.example.routinetrack.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.routinetrack.data.local.dao.HabitCompletionDao
import com.example.routinetrack.data.local.dao.HabitDao
import com.example.routinetrack.data.local.dao.UserDao
import com.example.routinetrack.data.local.entity.HabitCompletionEntity
import com.example.routinetrack.data.local.entity.HabitEntity
import com.example.routinetrack.data.local.entity.UserEntity

// Elenca le Entity, esporta lo schema per i controlli e identifica la versione locale corrente.
@Database(
    entities = [
        HabitEntity::class,
        HabitCompletionEntity::class,
        UserEntity::class
    ],
    version = 5,
    exportSchema = true
)
// Room genera l'implementazione della classe astratta e dei DAO durante la compilazione con KSP.
abstract class RoutineTrackDatabase : RoomDatabase() {
    // Accesso tipizzato alle operazioni sulla tabella habits.
    abstract fun habitDao(): HabitDao
    // Accesso ai progressi giornalieri, separati dalle definizioni delle abitudini.
    abstract fun habitCompletionDao(): HabitCompletionDao
    // Accesso al record dell'account attualmente salvato sul dispositivo.
    abstract fun userDao(): UserDao

    companion object {
        // @Volatile rende visibile agli altri thread il riferimento aggiornato al singleton.
        @Volatile
        private var INSTANCE: RoutineTrackDatabase? = null

        // Restituisce l'istanza condivisa; synchronized evita due creazioni concorrenti.
        fun getDatabase(context: Context): RoutineTrackDatabase {
            // Il secondo controllo protegge anche chi attendeva l'accesso al blocco sincronizzato.
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RoutineTrackDatabase::class.java,
                    "routine_track.db"
                )
                    // La migrazione esplicita conserva i dati della versione precedente supportata.
                    .addMigrations(MIGRATION_4_5)
                    .build()
                    // also salva l'oggetto costruito e restituisce quello stesso oggetto.
                    .also { INSTANCE = it }
            }
        }

        // Oggetto anonimo: implementa il passaggio 4 -> 5 eliminando la vecchia colonna token.
        val MIGRATION_4_5 = object : Migration(4, 5) {
            // Room esegue questi comandi in fase di apertura, nella transazione di migrazione.
            override fun migrate(db: SupportSQLiteDatabase) {
                // Ricrea la struttura users senza token in chiaro, mantenendo gli altri campi.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS users_new (
                        id INTEGER NOT NULL PRIMARY KEY,
                        remote_id TEXT,
                        email TEXT NOT NULL,
                        display_name TEXT,
                        is_logged_in INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                // Copia le colonne conservate prima di sostituire la tabella originale.
                db.execSQL(
                    """
                    INSERT INTO users_new(id, remote_id, email, display_name, is_logged_in)
                    SELECT id, remote_id, email, display_name, is_logged_in FROM users
                    """.trimIndent()
                )
                // Completa la sostituzione; i dati copiati riprendono il nome atteso dai DAO.
                db.execSQL("DROP TABLE users")
                db.execSQL("ALTER TABLE users_new RENAME TO users")
            }
        }
    }
}

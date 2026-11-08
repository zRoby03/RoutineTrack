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

@Database(
    entities = [
        HabitEntity::class,
        HabitCompletionEntity::class,
        UserEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class RoutineTrackDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao
    abstract fun habitCompletionDao(): HabitCompletionDao
    abstract fun userDao(): UserDao

    companion object {
        @Volatile
        private var INSTANCE: RoutineTrackDatabase? = null

        fun getDatabase(context: Context): RoutineTrackDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RoutineTrackDatabase::class.java,
                    "routine_track.db"
                )
                    .addMigrations(MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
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
                db.execSQL(
                    """
                    INSERT INTO users_new(id, remote_id, email, display_name, is_logged_in)
                    SELECT id, remote_id, email, display_name, is_logged_in FROM users
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE users")
                db.execSQL("ALTER TABLE users_new RENAME TO users")
            }
        }
    }
}

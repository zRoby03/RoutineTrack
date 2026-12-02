package com.example.routinetrack.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Test JVM dei comandi e del loro ordine: non apre SQLite e non sostituisce un test strumentale Room.
class RoutineTrackDatabaseMigrationTest {
    // @Test rende il metodo eseguibile da JUnit; verifica che la migrazione conservi i campi non segreti.
    @Test
    fun migrationFourToFiveCopiesUsersBeforeRemovingPlaintextTokens() {
        // Registra SQL tramite un proxy dell'interfaccia, senza connessione o dati personali reali.
        val statements = mutableListOf<String>()
        // Proxy dinamico Java intercetta execSQL e restituisce valori neutri per gli altri metodi.
        val database = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, arguments ->
            if (method.name == "execSQL") {
                statements += arguments?.first() as String
            }
            defaultValue(method.returnType)
        } as SupportSQLiteDatabase

        // Esegue la stessa istanza Migration registrata dal database applicativo.
        RoutineTrackDatabase.MIGRATION_4_5.migrate(database)

        // Assert controllano quattro comandi, copia prima della cancellazione e assenza della colonna token.
        assertEquals(4, statements.size)
        assertTrue(statements[0].contains("CREATE TABLE IF NOT EXISTS users_new"))
        assertTrue(statements[1].contains("INSERT INTO users_new"))
        assertTrue(statements[1].contains("SELECT id, remote_id, email, display_name, is_logged_in FROM users"))
        assertEquals("DROP TABLE users", statements[2])
        assertEquals("ALTER TABLE users_new RENAME TO users", statements[3])
        assertTrue(statements.none { it.contains("token", ignoreCase = true) })
    }

    // Valori di ripiego coerenti con il tipo restituito dai metodi intercettati dal proxy.
    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Byte::class.javaPrimitiveType -> 0.toByte()
        Short::class.javaPrimitiveType -> 0.toShort()
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        Char::class.javaPrimitiveType -> '\u0000'
        else -> null
    }
}

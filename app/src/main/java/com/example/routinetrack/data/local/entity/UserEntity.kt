package com.example.routinetrack.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

// Snapshot Room dell'account attivo, senza password o token: la sessione cifrata e separata.
@Entity(tableName = "users")
data class UserEntity(
    // AuthRepository usa id=0 e sostituisce il record al cambio di account.
    @PrimaryKey
    val id: Long = 0,
    // Chiave utente TiDB, usata come user_id delle abitudini locali.
    @ColumnInfo(name = "remote_id")
    val remoteId: String? = null,
    // Email restituita dal backend, utile al profilo e alla visualizzazione dell'identita.
    val email: String,
    // Nome facoltativo: il tipo nullable rappresenta anche account senza nome.
    @ColumnInfo(name = "display_name")
    val displayName: String?,
    // Flag interrogato dal DAO; non sostituisce la validazione del token da parte del backend.
    @ColumnInfo(name = "is_logged_in")
    val isLoggedIn: Boolean = true
)

package com.example.routinetrack.data.mapper

import com.example.routinetrack.data.local.entity.UserEntity
import com.example.routinetrack.domain.model.User

// Conversione senza effetti collaterali: dall'identita Room al modello esposto alla UI.
fun UserEntity.toDomain(): User {
    return User(
        id = id,
        remoteId = remoteId,
        email = email,
        displayName = displayName,
        isLoggedIn = isLoggedIn
    )
}

// Adatta l'identita di dominio al record locale senza includere informazioni di autenticazione segrete.
fun User.toEntity(): UserEntity {
    return UserEntity(
        id = id,
        remoteId = remoteId,
        email = email,
        displayName = displayName,
        isLoggedIn = isLoggedIn
    )
}

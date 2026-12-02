package com.example.routinetrack.data.mapper

import com.example.routinetrack.data.local.entity.HabitCompletionEntity
import com.example.routinetrack.data.remote.dto.CompletionDto
import com.example.routinetrack.domain.model.HabitCompletion

// Proietta una riga Room nel progresso di dominio utilizzato dai ViewModel e dalle statistiche.
fun HabitCompletionEntity.toDomain(): HabitCompletion {
    return HabitCompletion(
        id = id,
        remoteId = remoteId,
        habitId = habitId,
        userId = userId,
        date = date,
        value = value,
        completed = completed,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        pendingSync = pendingSync
    )
}

// Conversione inversa pura; pendingSync permette al chiamante di marcare un salvataggio locale.
fun HabitCompletion.toEntity(pendingSync: Boolean = this.pendingSync): HabitCompletionEntity {
    return HabitCompletionEntity(
        id = id,
        remoteId = remoteId,
        habitId = habitId,
        userId = userId,
        date = date,
        value = value,
        completed = completed,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        pendingSync = pendingSync
    )
}

// DTO generale del progresso; la sync effettiva usa CompletionSyncDto nel relativo Repository.
// remoteHabitId risolve il riferimento cloud; se assente viene usato l'id locale come stringa.
fun HabitCompletionEntity.toDto(remoteHabitId: String? = null): CompletionDto {
    return CompletionDto(
        id = remoteId,
        habitId = remoteHabitId ?: habitId.toString(),
        localHabitId = habitId,
        userId = userId,
        date = date,
        value = value,
        completed = completed,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted
    )
}

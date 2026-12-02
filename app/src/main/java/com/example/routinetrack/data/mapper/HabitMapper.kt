package com.example.routinetrack.data.mapper

import com.example.routinetrack.data.local.entity.HabitEntity
import com.example.routinetrack.data.remote.dto.HabitDto
import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCategory
import com.example.routinetrack.domain.model.HabitFrequency
import com.example.routinetrack.domain.model.HabitType

// Extension pura: converte una riga Room nel dominio, senza modificare database o stato UI.
fun HabitEntity.toDomain(): Habit {
    return Habit(
        id = id,
        remoteId = remoteId,
        userId = userId,
        title = title,
        description = description,
        // Valori enum non riconosciuti vengono convertiti in alternative note, senza eccezioni.
        category = runCatching { HabitCategory.valueOf(category) }.getOrDefault(HabitCategory.OTHER),
        color = color,
        type = runCatching { HabitType.valueOf(type) }.getOrDefault(HabitType.BOOLEAN),
        targetValue = targetValue,
        unit = unit,
        frequency = HabitFrequency.fromStorage(frequency),
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        reminderHour = reminderHour,
        reminderMinute = reminderMinute,
        startDate = startDate,
        endDate = endDate,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        pendingSync = pendingSync
    )
}

// Converte il dominio in formato Room; il parametro permette di forzare il flag pendingSync.
// this distingue il valore predefinito dell'oggetto dal parametro omonimo della funzione.
fun Habit.toEntity(pendingSync: Boolean = this.pendingSync): HabitEntity {
    return HabitEntity(
        id = id,
        remoteId = remoteId,
        userId = userId,
        title = title,
        description = description,
        // Le enum diventano nomi testuali; la frequenza usa il proprio formato di storage.
        category = category.name,
        color = color,
        type = type.name,
        targetValue = targetValue,
        unit = unit,
        frequency = frequency.toStorage(),
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        reminderHour = reminderHour,
        reminderMinute = reminderMinute,
        startDate = startDate,
        endDate = endDate,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        pendingSync = pendingSync
    )
}

// Converte verso il DTO generale; la sync corrente usa invece HabitSyncDto in SyncRepository.
fun HabitEntity.toDto(): HabitDto {
    return HabitDto(
        id = remoteId,
        userId = userId,
        title = title,
        description = description,
        category = category,
        color = color,
        type = type,
        targetValue = targetValue,
        unit = unit,
        frequency = frequency,
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        startDate = startDate,
        endDate = endDate,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted
    )
}

// Ricostruisce una riga locale da un DTO: localId non va confuso con l'id remoto del JSON.
fun HabitDto.toEntity(localId: Long = 0, pendingSync: Boolean = false): HabitEntity {
    return HabitEntity(
        id = localId,
        remoteId = id,
        userId = userId,
        title = title,
        description = description,
        category = category,
        color = color,
        type = type,
        targetValue = targetValue,
        unit = unit,
        frequency = frequency,
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        // La catena di chiamate sicure gestisce orari assenti o componenti non numeriche.
        reminderHour = reminderTime?.substringBefore(":")?.toIntOrNull(),
        reminderMinute = reminderTime?.substringAfter(":")?.toIntOrNull(),
        startDate = startDate ?: java.time.LocalDate.now().toString(),
        endDate = endDate,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        pendingSync = pendingSync
    )
}

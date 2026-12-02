package com.example.routinetrack.data.repository

import com.example.routinetrack.data.local.dao.HabitCompletionDao
import com.example.routinetrack.data.local.dao.HabitDao
import com.example.routinetrack.data.local.dao.UserDao
import com.example.routinetrack.data.mapper.toDomain
import com.example.routinetrack.domain.model.HabitCategory
import com.example.routinetrack.domain.model.HabitStats
import com.example.routinetrack.domain.usecase.CalculateHabitStatsUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// Legge Room e delega i calcoli al dominio; non invia dati al server e non aggiorna le Entity.
@OptIn(ExperimentalCoroutinesApi::class)
class StatsRepository(
    // DAO delle due sorgenti dati e dell'account da osservare.
    private val habitDao: HabitDao,
    private val completionDao: HabitCompletionDao,
    private val userDao: UserDao,
    // Caso d'uso iniettabile; operator invoke lo rende richiamabile come una funzione.
    private val calculateHabitStats: CalculateHabitStatsUseCase = CalculateHabitStatsUseCase()
) {
    // Ricalcola il riepilogo dell'utente quando cambiano abitudini o progressi.
    fun observeStats(): Flow<HabitStats> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(HabitStats())
            combine(
                habitDao.observeHabitsForUser(userId),
                completionDao.observeCompletionsForUser(userId)
            ) { habits, completions ->
                calculateHabitStats(
                    habits = habits.map { it.toDomain() },
                    completions = completions.map { it.toDomain() }
                )
            }
        }
    }

    // category null significa tutte; flatMapLatest abbandona il vecchio account al cambio sessione.
    fun observeStatsForCategory(category: HabitCategory?): Flow<HabitStats> {
        return userDao.getLoggedUser().flatMapLatest { user ->
            val userId = user?.remoteId ?: return@flatMapLatest flowOf(HabitStats())
            combine(
                habitDao.observeHabitsForUser(userId),
                completionDao.observeCompletionsForUser(userId)
            ) { habits, completions ->
                // Filtra prima le abitudini, poi limita i progressi agli id rimasti nella categoria.
                val domainHabits = habits.map { it.toDomain() }
                    .filter { category == null || it.category == category }
                val habitIds = domainHabits.map { it.id }.toSet()
                calculateHabitStats(
                    habits = domainHabits,
                    completions = completions.map { it.toDomain() }
                        .filter { it.habitId in habitIds }
                )
            }
        }
    }

    // Riepilogo del dettaglio per chiave locale; questa variante usa i DAO senza un filtro utente.
    fun observeStatsForHabit(habitId: Long): Flow<HabitStats> {
        return combine(
            habitDao.getHabitById(habitId),
            completionDao.getCompletionsForHabit(habitId)
        ) { habit, completions ->
            calculateHabitStats(
                habits = listOfNotNull(habit?.toDomain()),
                completions = completions.map { it.toDomain() }
            )
        }
    }

}

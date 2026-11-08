package com.example.routinetrack.domain.usecase

import com.example.routinetrack.domain.model.FrequencyMode
import com.example.routinetrack.domain.model.Habit
import com.example.routinetrack.domain.model.HabitCategory
import com.example.routinetrack.domain.model.HabitCompletion
import com.example.routinetrack.domain.model.HabitFrequency
import com.example.routinetrack.domain.model.HabitType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HabitUseCasesTest {
    private val referenceDate = LocalDate.of(2026, 11, 8)

    @Test
    fun currentStreakCountsBackwardsFromReferenceDate() {
        val completedDates = setOf(
            referenceDate,
            referenceDate.minusDays(1),
            referenceDate.minusDays(2),
            referenceDate.minusDays(4)
        )

        assertEquals(3, CalculateCurrentStreakUseCase()(completedDates, referenceDate))
    }

    @Test
    fun bestStreakFindsLongestConsecutiveSequence() {
        val completedDates = setOf(
            LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 10, 2),
            LocalDate.of(2026, 10, 5),
            LocalDate.of(2026, 10, 6),
            LocalDate.of(2026, 10, 7)
        )

        assertEquals(3, CalculateBestStreakUseCase()(completedDates))
    }

    @Test
    fun frequencyStorageRoundTripKeepsSelectedDays() {
        val frequency = HabitFrequency.specific(setOf(1, 3, 5))

        assertEquals(FrequencyMode.SPECIFIC_DAYS, HabitFrequency.fromStorage(frequency.toStorage()).mode)
        assertEquals(setOf(1, 3, 5), HabitFrequency.fromStorage(frequency.toStorage()).daysOfWeek)
    }

    @Test
    fun completionRateCountsOnlyScheduledDays() {
        val mondayHabit = habit(
            id = 1,
            frequency = HabitFrequency.specific(setOf(1)),
            startDate = "2026-11-01"
        )
        val unscheduledCompletion = completion(habitId = 1, date = "2026-11-03")

        val stats = CalculateHabitStatsUseCase()(
            habits = listOf(mondayHabit),
            completions = listOf(unscheduledCompletion),
            referenceDate = referenceDate
        )

        assertEquals(0, stats.weeklyCompletionRate)
    }

    @Test
    fun completionRateRespectsHabitStartDate() {
        val newHabit = habit(
            id = 2,
            frequency = HabitFrequency.daily(),
            startDate = "2026-11-04"
        )
        val completions = (4..8).map { day -> completion(habitId = 2, date = "2026-11-${day.toString().padStart(2, '0')}") }

        val stats = CalculateHabitStatsUseCase()(
            habits = listOf(newHabit),
            completions = completions,
            referenceDate = referenceDate
        )

        assertEquals(100, stats.weeklyCompletionRate)
    }

    private fun habit(
        id: Long,
        frequency: HabitFrequency,
        startDate: String
    ) = Habit(
        id = id,
        title = "Habit $id",
        description = "",
        category = HabitCategory.OTHER,
        color = "#6750A4",
        type = HabitType.BOOLEAN,
        frequency = frequency,
        startDate = startDate
    )

    private fun completion(habitId: Long, date: String) = HabitCompletion(
        habitId = habitId,
        date = date
    )
}

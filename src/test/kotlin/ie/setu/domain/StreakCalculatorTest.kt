package ie.setu.domain

import org.joda.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The boundary cases of the streak calculation: gaps, repeated activities on
 * one day, the day the streak is read, and histories that have already lapsed.
 */
class StreakCalculatorTest {

    private val today = LocalDate.parse("2026-12-16")

    private fun daysBefore(count: Int) = (1..count).map { today.minusDays(it) }

    @Test
    fun `a user without activities has no streak`() {
        assertEquals(0, StreakCalculator.currentStreak(emptyList(), today))
    }

    @Test
    fun `an activity today is a one-day streak`() {
        assertEquals(1, StreakCalculator.currentStreak(listOf(today), today))
    }

    @Test
    fun `consecutive days ending today are counted`() {
        val dates = daysBefore(4) + today

        assertEquals(5, StreakCalculator.currentStreak(dates, today))
    }

    @Test
    fun `a streak ending yesterday still counts until today is over`() {
        val dates = daysBefore(6)

        assertEquals(6, StreakCalculator.currentStreak(dates, today))
    }

    @Test
    fun `a streak that ended two days ago is over`() {
        val dates = daysBefore(6).drop(1)

        assertEquals(0, StreakCalculator.currentStreak(dates, today))
    }

    @Test
    fun `a gap ends the streak at the gap`() {
        val dates = listOf(today, today.minusDays(1), today.minusDays(3), today.minusDays(4))

        assertEquals(2, StreakCalculator.currentStreak(dates, today))
    }

    @Test
    fun `several activities on the same day count once`() {
        val dates = listOf(today, today, today.minusDays(1), today.minusDays(1))

        assertEquals(2, StreakCalculator.currentStreak(dates, today))
    }

    @Test
    fun `an activity dated in the future does not start a streak`() {
        assertEquals(0, StreakCalculator.currentStreak(listOf(today.plusDays(1)), today))
    }

    @Test
    fun `the longest streak is found anywhere in the history`() {
        val dates = listOf(
            today.minusDays(20), today.minusDays(19), today.minusDays(18), today.minusDays(17),
            today.minusDays(3)
        )

        assertEquals(4, StreakCalculator.longestStreak(dates))
        assertEquals(4, StreakCalculator.longestStreak(dates + dates), "repeats do not inflate it")
        assertEquals(0, StreakCalculator.longestStreak(emptyList()))
        assertEquals(1, StreakCalculator.longestStreak(listOf(today.minusDays(40))))
    }

    @Test
    fun `an old streak does not leak into a new one`() {
        val dates = listOf(today, today.minusDays(1), today.minusDays(5), today.minusDays(6), today.minusDays(7))

        assertEquals(2, StreakCalculator.currentStreak(dates, today))
    }
}

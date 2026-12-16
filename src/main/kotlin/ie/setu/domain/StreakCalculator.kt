package ie.setu.domain

import org.joda.time.LocalDate

/**
 * Consecutive-day streak calculation.
 *
 * Pure, so the cases that are awkward to reach through the API are directly
 * testable: gaps in the history, several activities on the same day, no
 * activities at all, and a streak that ended yesterday.
 */
object StreakCalculator {

    /**
     * The number of consecutive days ending at [today] on which the user
     * logged at least one activity.
     *
     * Today counts when it has an activity, but is not *required*: a user who
     * logged yesterday and has not logged yet today still has their streak
     * (this is what makes the streak survive until the day is over).
     */
    fun currentStreak(activityDates: Collection<LocalDate>, today: LocalDate = LocalDate.now()): Int {
        val days = activityDates.toSet()
        var cursor = if (days.contains(today)) today else today.minusDays(1)
        var streak = 0
        while (days.contains(cursor)) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }
}

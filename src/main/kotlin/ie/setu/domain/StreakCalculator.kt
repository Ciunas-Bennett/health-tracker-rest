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

    /**
     * The longest run of consecutive days anywhere in the history.
     *
     * A badge is earned by the streak that happened, not by the streak that is
     * still running: if a 3-day run ended last week and its badge was never
     * generated (the feature did not exist, or a pod restart lost the queued
     * check), the milestone was still reached and has to be recoverable.
     */
    fun longestStreak(activityDates: Collection<LocalDate>): Int {
        val days = activityDates.distinct().sorted()
        var longest = 0
        var run = 0
        days.forEachIndexed { index, day ->
            run = if (index > 0 && day == days[index - 1].plusDays(1)) run + 1 else 1
            longest = maxOf(longest, run)
        }
        return longest
    }
}

package ie.setu.badges

import ie.setu.domain.BadgeMilestones
import ie.setu.domain.StreakCalculator
import ie.setu.domain.repository.ActivityDAO
import ie.setu.domain.repository.BadgeDAO
import org.joda.time.LocalDate

/**
 * The read side of awarding: what the user's streak is, and which milestones
 * they have reached but not been given. Kept out of [BadgeService] so that
 * class stays about the deciding and the generating.
 */
internal class BadgeAwardLookup(
    private val activityDAO: ActivityDAO,
    private val badgeDAO: BadgeDAO
) {

    /**
     * The best streak the user has ever had: a still-running streak counts, and
     * so does one that lapsed before its badge was generated.
     */
    fun bestStreakOf(userId: Int, today: LocalDate = LocalDate.now()): Int {
        // activities dated in the future are ignored everywhere else, so they
        // must not earn a badge here either
        val dates = activityDates(userId).filterNot { it.isAfter(today) }
        return maxOf(
            StreakCalculator.currentStreak(dates, today),
            StreakCalculator.longestStreak(dates)
        )
    }

    fun hasUnawardedMilestone(userId: Int, today: LocalDate = LocalDate.now()): Boolean {
        val reached = BadgeMilestones.reachedBy(bestStreakOf(userId, today))
        return reached.any { !badgeDAO.existsFor(userId, it) }
    }

    private fun activityDates(userId: Int): List<LocalDate> =
        activityDAO.findByUserId(userId).map { it.started.toLocalDate() }
}

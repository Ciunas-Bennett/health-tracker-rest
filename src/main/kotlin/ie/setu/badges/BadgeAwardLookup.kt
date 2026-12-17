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

    fun streakOf(userId: Int, today: LocalDate = LocalDate.now()): Int =
        StreakCalculator.currentStreak(activityDates(userId), today)

    fun hasUnawardedMilestone(userId: Int): Boolean {
        val reached = BadgeMilestones.reachedBy(streakOf(userId))
        return reached.any { !badgeDAO.existsFor(userId, it) }
    }

    private fun activityDates(userId: Int): List<LocalDate> =
        activityDAO.findByUserId(userId).map { it.started.toLocalDate() }
}

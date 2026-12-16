package ie.setu.services

import ie.setu.domain.Goal
import ie.setu.domain.GoalProgress
import ie.setu.domain.ProgressCalculator
import ie.setu.domain.repository.ActivityDAO
import org.joda.time.DateTime

/**
 * Composes live data for progress reporting: the goal's user's current
 * activities are passed to the pure ProgressCalculator. Nothing is stored,
 * so progress always reflects the latest activity data - adding, editing or
 * deleting an activity is immediately visible.
 */
class ProgressService(
    private val activityDAO: ActivityDAO = ActivityDAO()
) {
    fun progressFor(goal: Goal, now: DateTime = DateTime.now()): GoalProgress =
        ProgressCalculator.calculate(goal, activityDAO.findByUserId(goal.userId), now)
}

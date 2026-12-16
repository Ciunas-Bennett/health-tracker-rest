package ie.setu.domain

import org.joda.time.DateTime
import org.joda.time.Duration

/**
 * Pure progress calculation for goals - no database access, fully
 * deterministic given the goal, the activities and the point in time.
 *
 * Activities count toward a goal when they started within the goal's
 * period, clipped at "now": an activity after the goal's end (or in the
 * future) never contributes.
 */
object ProgressCalculator {

    private const val MILLIS_PER_DAY = 24.0 * 60.0 * 60.0 * 1000.0
    private const val PERCENT = 100.0

    /** Projections further out than this (100 years) are meaningless and not attempted. */
    const val MAX_PREDICTION_DAYS = 36525.0

    fun calculate(goal: Goal, activities: List<Activity>, now: DateTime = DateTime.now()): GoalProgress {
        val period = periodFor(goal, now)
        val effectiveEnd = if (now.isBefore(goal.ended)) now else goal.ended
        val inPeriod = activities.filter {
            !it.started.isBefore(goal.started) && !it.started.isAfter(effectiveEnd)
        }

        val achieved = achievedFor(goal.measure, inPeriod)
        val remaining = (goal.target - achieved).coerceAtLeast(0.0)
        val percent = if (goal.target > 0) achieved / goal.target * PERCENT else 0.0

        val elapsedDays = daysBetween(goal.started, effectiveEnd).coerceAtLeast(0.0)
        val currentRate = if (elapsedDays > 0) achieved / elapsedDays else 0.0

        val requiredRate = if (period == GoalPeriod.ACTIVE) {
            val daysLeft = daysBetween(now, goal.ended)
            if (daysLeft > 0) remaining / daysLeft else null
        } else {
            null
        }

        return GoalProgress(
            goalId = goal.id,
            measure = goal.measure,
            target = goal.target,
            achieved = achieved,
            remaining = remaining,
            percentComplete = percent,
            period = period,
            onTrack = requiredRate != null && currentRate >= requiredRate,
            requiredRatePerDay = requiredRate,
            currentRatePerDay = currentRate,
            predictedCompletion = predictedCompletion(now, currentRate, remaining)
        )
    }

    /** Total of the chosen measure across the given activities. */
    private fun achievedFor(measure: GoalMeasure, activities: List<Activity>): Double = when (measure) {
        GoalMeasure.DURATION -> activities.sumOf { it.duration }
        GoalMeasure.CALORIES -> activities.sumOf { it.calories.toDouble() }
        GoalMeasure.COUNT -> activities.size.toDouble()
    }

    /**
     * Linear projection: remaining / rate days from now; null without a rate.
     * A projection further out than [MAX_PREDICTION_DAYS] (or one whose
     * arithmetic would overflow) is meaningless, so it is not attempted.
     */
    private fun predictedCompletion(now: DateTime, currentRate: Double, remaining: Double): DateTime? {
        if (currentRate <= 0 || remaining <= 0) {
            return null
        }
        val daysToTarget = remaining / currentRate
        return if (!daysToTarget.isFinite() || daysToTarget > MAX_PREDICTION_DAYS) {
            null
        } else {
            now.plus(Duration.millis((daysToTarget * MILLIS_PER_DAY).toLong()))
        }
    }

    private fun daysBetween(from: DateTime, to: DateTime): Double =
        (to.millis - from.millis).toDouble() / MILLIS_PER_DAY
}

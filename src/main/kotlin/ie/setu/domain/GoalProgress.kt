package ie.setu.domain

import org.joda.time.DateTime

/**
 * The progress of a goal, derived from the user's activities within the
 * goal's period.
 *
 * Every figure is computed on demand from live activity data - nothing is
 * stored - so progress can never go stale, including after activity edits
 * or deletions. This satisfies the spec's "automatically update progress
 * when new Activity data is recorded": the computation always reads the
 * current data.
 */
data class GoalProgress(
    val goalId: Int,
    val measure: GoalMeasure,
    val target: Double,
    /** The amount achieved so far, within the goal's period. */
    val achieved: Double,
    /** target - achieved, never below zero. */
    val remaining: Double,
    /** achieved / target as a percentage; values above 100 mean overachieved. */
    val percentComplete: Double,
    val period: GoalPeriod,
    /** True when the current rate already meets the rate still required. */
    val onTrack: Boolean,
    /** remaining / days left; null unless the goal is currently active. */
    val requiredRatePerDay: Double?,
    /** achieved / days elapsed since the goal started. */
    val currentRatePerDay: Double,
    /** Linear projection of when the target is reached at the current rate;
     *  null when there is no rate or nothing left to achieve. */
    val predictedCompletion: DateTime?
)

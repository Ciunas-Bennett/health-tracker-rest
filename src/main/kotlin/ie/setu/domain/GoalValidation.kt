package ie.setu.domain

import org.joda.time.DateTime

/**
 * A goal's period relative to a point in time - computed from the goal's
 * dates, never stored, so it can never go stale.
 */
enum class GoalPeriod { UPCOMING, ACTIVE, EXPIRED }

/** @return the goal's [GoalPeriod] at [now]. */
fun periodFor(goal: Goal, now: DateTime = DateTime.now()): GoalPeriod = when {
    now.isBefore(goal.started) -> GoalPeriod.UPCOMING
    now.isBefore(goal.ended) -> GoalPeriod.ACTIVE
    else -> GoalPeriod.EXPIRED
}

/**
 * Pure validation for goal data, per the spec: "Validate goal data (e.g.
 * target, dates and required fields)".
 *
 * @return a rejection message, or null when the goal data is acceptable.
 */
object GoalValidator {

    fun validate(
        measure: String?,
        target: Double?,
        started: DateTime?,
        ended: DateTime?
    ): String? = when {
        measure.isNullOrBlank() ->
            "A measure (DURATION, CALORIES or COUNT) is required"
        measureOf(measure) == null ->
            "Measure must be one of DURATION, CALORIES or COUNT"
        target == null ->
            "A target is required"
        !target.isFinite() || target <= MIN_TARGET ->
            "The target must be a number greater than $MIN_TARGET"
        started == null ->
            "A start date is required"
        ended == null ->
            "An end date is required"
        !ended.isAfter(started) ->
            "The end date must be after the start date"
        else -> null
    }

    /** Case-insensitive lookup of the measure enum. */
    fun measureOf(measure: String): GoalMeasure? =
        GoalMeasure.entries.find { it.name.equals(measure, ignoreCase = true) }

    const val MIN_TARGET = 0.0
}

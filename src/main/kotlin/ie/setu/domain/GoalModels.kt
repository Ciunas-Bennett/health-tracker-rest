package ie.setu.domain

import org.joda.time.DateTime

/** Request body for creating or updating a goal (every field is validated). */
data class GoalRequest(
    val measure: String? = null,
    val target: Double? = null,
    val started: DateTime? = null,
    val ended: DateTime? = null
)

/** API representation of a goal, including its computed period status. */
data class GoalResponse(
    val id: Int,
    val userId: Int,
    val measure: GoalMeasure,
    val target: Double,
    val started: DateTime,
    val ended: DateTime,
    val status: GoalPeriod
)

/** @return the API representation of this goal at [now]. */
fun Goal.toResponse(now: DateTime = DateTime.now()): GoalResponse = GoalResponse(
    id = id,
    userId = userId,
    measure = measure,
    target = target,
    started = started,
    ended = ended,
    status = periodFor(this, now)
)

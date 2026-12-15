package ie.setu.domain

import org.joda.time.DateTime

data class Goal (var id: Int,
                 val userId: Int,
                 val measure: GoalMeasure,
                 val target: Double,
                 val started: DateTime,
                 val ended: DateTime)

/** The activity measure a goal's target is expressed in. */
enum class GoalMeasure { DURATION, CALORIES, COUNT }

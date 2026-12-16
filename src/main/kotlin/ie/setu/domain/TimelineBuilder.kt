package ie.setu.domain

import org.joda.time.DateTime
import org.joda.time.Days
import org.joda.time.LocalDate

/** One day's activity totals for the activity-over-time chart. */
data class DailyActivity(
    val date: String,
    val duration: Double,
    val calories: Double,
    val count: Int
)

/** One day of a goal's cumulative actual vs cumulative required series. */
data class GoalTimelinePoint(
    val date: String,
    val cumulativeAchieved: Double,
    val cumulativeRequired: Double
)

/** A goal's full timeline: actual cumulative progress against the required pace. */
data class GoalTimeline(
    val goalId: Int,
    val measure: GoalMeasure,
    val target: Double,
    val points: List<GoalTimelinePoint>
)

/**
 * Pure timeline aggregation - no database access, fully deterministic.
 * Days are zero-filled so charts render continuous series.
 */
object TimelineBuilder {

    /** Goal timelines longer than this are clipped to the most recent span. */
    const val MAX_GOAL_TIMELINE_DAYS = 366

    /**
     * Per-day totals of the given activities between [from] and [to]
     * (inclusive), with zero-filled days.
     */
    fun dailyActivity(activities: List<Activity>, from: LocalDate, to: LocalDate): List<DailyActivity> {
        val byDate = activities.groupBy { it.started.toLocalDate() }
        val days = mutableListOf<DailyActivity>()
        var day = from
        while (!day.isAfter(to)) {
            val dayActivities = byDate[day].orEmpty()
            days.add(
                DailyActivity(
                    date = day.toString(),
                    duration = dayActivities.sumOf { it.duration },
                    calories = dayActivities.sumOf { it.calories.toDouble() },
                    count = dayActivities.size
                )
            )
            day = day.plusDays(1)
        }
        return days
    }

    /**
     * The goal's cumulative achieved series against the cumulative required
     * pace, from the goal's start to its end (clipped to
     * [MAX_GOAL_TIMELINE_DAYS]). Achieved only accumulates up to [now];
     * the required pace accumulates across the whole period and ends
     * exactly at the target.
     */
    fun goalTimeline(goal: Goal, activities: List<Activity>, now: DateTime): GoalTimeline {
        val goalStart = goal.started.toLocalDate()
        val goalEnd = goal.ended.toLocalDate()
        val spanDays = Days.daysBetween(goalStart, goalEnd).days + 1
        val start = if (spanDays > MAX_GOAL_TIMELINE_DAYS) {
            goalEnd.minusDays(MAX_GOAL_TIMELINE_DAYS - 1)
        } else {
            goalStart
        }
        // the pace is defined over the FULL goal span, even when the
        // displayed window is clipped - including the omitted days in the
        // cumulative required index keeps the series consistent
        val totalDaysFullSpan = Days.daysBetween(goalStart, goalEnd).days + 1
        val requiredPerDay = goal.target / totalDaysFullSpan
        val today = now.toLocalDate()

        // inside the goal period, and never after "now" - not even later today
        val eligible = activities.filter {
            !it.started.isBefore(goal.started) &&
                !it.started.isAfter(goal.ended) &&
                !it.started.isAfter(now)
        }
        val achievedByDate = eligible.groupBy { it.started.toLocalDate() }

        // achievements before a clipped window still count toward the total
        var achieved = achievedFor(
            goal.measure,
            eligible.filter { it.started.toLocalDate().isBefore(start) }
        )
        var dayIndex = Days.daysBetween(goalStart, start).days
        val points = mutableListOf<GoalTimelinePoint>()
        var day = start
        while (!day.isAfter(goalEnd)) {
            dayIndex += 1
            if (!day.isAfter(today)) {
                achieved += achievedFor(goal.measure, achievedByDate[day].orEmpty())
            }
            points.add(
                GoalTimelinePoint(
                    date = day.toString(),
                    cumulativeAchieved = achieved,
                    cumulativeRequired = requiredPerDay * dayIndex
                )
            )
            day = day.plusDays(1)
        }
        return GoalTimeline(goal.id, goal.measure, goal.target, points)
    }

    private fun achievedFor(measure: GoalMeasure, activities: List<Activity>): Double = when (measure) {
        GoalMeasure.DURATION -> activities.sumOf { it.duration }
        GoalMeasure.CALORIES -> activities.sumOf { it.calories.toDouble() }
        GoalMeasure.COUNT -> activities.size.toDouble()
    }
}

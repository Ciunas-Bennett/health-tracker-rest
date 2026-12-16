package ie.setu.domain

import org.joda.time.DateTime
import org.joda.time.Days
import org.joda.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TimelineBuilderTest {

    private val goalStart = DateTime.parse("2026-12-01T00:00:00Z")
    private val goalEnd = DateTime.parse("2026-12-11T00:00:00Z") // 10-day goal, 11 inclusive days
    private val now = DateTime.parse("2026-12-06T12:00:00Z")

    private fun goal(target: Double = 110.0) = Goal(
        id = 1, userId = 1, measure = GoalMeasure.DURATION,
        target = target, started = goalStart, ended = goalEnd
    )

    private fun activity(at: String, duration: Double = 10.0) = Activity(
        id = 0, description = "Run", duration = duration, calories = 100,
        started = DateTime.parse(at), userId = 1
    )

    @Test
    fun `daily activity zero-fills every day in the range`() {
        val days = TimelineBuilder.dailyActivity(
            emptyList(),
            LocalDate.parse("2026-12-01"),
            LocalDate.parse("2026-12-03")
        )
        assertEquals(3, days.size)
        assertTrue(days.all { it.duration == 0.0 && it.count == 0 })
        assertEquals(listOf("2026-12-01", "2026-12-02", "2026-12-03"), days.map { it.date })
    }

    @Test
    fun `daily activity sums multiple activities on the same day`() {
        val days = TimelineBuilder.dailyActivity(
            listOf(
                activity("2026-12-02T08:00:00Z", 10.0),
                activity("2026-12-02T18:00:00Z", 15.0),
                activity("2026-12-03T09:00:00Z", 5.0)
            ),
            LocalDate.parse("2026-12-01"),
            LocalDate.parse("2026-12-03")
        )
        assertEquals(25.0, days.first { it.date == "2026-12-02" }.duration, 0.001)
        assertEquals(2, days.first { it.date == "2026-12-02" }.count)
        assertEquals(200.0, days.first { it.date == "2026-12-02" }.calories, 0.001)
        assertEquals(5.0, days.first { it.date == "2026-12-03" }.duration, 0.001)
        assertEquals(0.0, days.first { it.date == "2026-12-01" }.duration, 0.001)
    }

    @Test
    fun `daily activity excludes activities outside the range`() {
        val days = TimelineBuilder.dailyActivity(
            listOf(activity("2026-11-30T10:00:00Z", 99.0), activity("2026-12-04T10:00:00Z", 99.0)),
            LocalDate.parse("2026-12-01"),
            LocalDate.parse("2026-12-03")
        )
        assertEquals(0.0, days.sumOf { it.duration }, 0.001)
    }

    @Test
    fun `goal timeline accumulates achieved only up to now`() {
        val timeline = TimelineBuilder.goalTimeline(
            goal(),
            listOf(activity("2026-12-02T08:00:00Z", 20.0), activity("2026-12-08T08:00:00Z", 20.0)),
            now
        )

        assertEquals(11, timeline.points.size)
        // day 2 has 20; day 8 is after now, so it never accumulates
        assertEquals(20.0, timeline.points.first { it.date == "2026-12-02" }.cumulativeAchieved, 0.001)
        assertEquals(20.0, timeline.points.last { it.date == "2026-12-06" }.cumulativeAchieved, 0.001)
        assertEquals(20.0, timeline.points.last().cumulativeAchieved, 0.001)
    }

    @Test
    fun `goal timeline required pace ends exactly at the target`() {
        val timeline = TimelineBuilder.goalTimeline(goal(), emptyList(), now)

        // 110 target over 11 inclusive days -> 10 per day
        assertEquals(10.0, timeline.points.first().cumulativeRequired, 0.001)
        assertEquals(110.0, timeline.points.last().cumulativeRequired, 0.001)
        assertEquals(110.0, timeline.target, 0.001)
    }

    @Test
    fun `goal timeline counts activities by the goal measure`() {
        val countGoal = goal().copy(measure = GoalMeasure.COUNT, target = 5.0)
        val timeline = TimelineBuilder.goalTimeline(
            countGoal,
            listOf(activity("2026-12-02T08:00:00Z"), activity("2026-12-02T18:00:00Z")),
            now
        )
        assertEquals(2.0, timeline.points.first { it.date == "2026-12-02" }.cumulativeAchieved, 0.001)
    }

    @Test
    fun `a calories goal accumulates calories rather than durations`() {
        val calorieGoal = goal().copy(measure = GoalMeasure.CALORIES, target = 1000.0)
        val timeline = TimelineBuilder.goalTimeline(
            calorieGoal,
            listOf(activity("2026-12-02T08:00:00Z"), activity("2026-12-02T18:00:00Z")),
            now
        )
        // two 100-calorie activities, whose durations are only 10 minutes each
        assertEquals(200.0, timeline.points.first { it.date == "2026-12-02" }.cumulativeAchieved, 0.001)
    }

    @Test
    fun `an activity later today is not counted yet`() {
        val withEveningActivity = TimelineBuilder.goalTimeline(
            goal(),
            listOf(activity("2026-12-06T18:00:00Z", 40.0)),
            now // 12:00Z - the activity is after now
        )
        assertEquals(0.0, withEveningActivity.points.last { it.date == "2026-12-06" }.cumulativeAchieved, 0.001)

        val withMorningActivity = TimelineBuilder.goalTimeline(
            goal(),
            listOf(activity("2026-12-06T08:00:00Z", 40.0)),
            now
        )
        assertEquals(40.0, withMorningActivity.points.last { it.date == "2026-12-06" }.cumulativeAchieved, 0.001)
    }

    @Test
    fun `achievements before a clipped window count toward the starting total`() {
        val longGoal = goal().copy(
            started = DateTime.parse("2025-01-01T00:00:00Z"),
            ended = DateTime.parse("2026-12-11T00:00:00Z")
        )
        val timeline = TimelineBuilder.goalTimeline(
            longGoal,
            listOf(activity("2025-01-15T08:00:00Z", 15.0)),
            now
        )
        // the 2025 activity is outside the clipped window but still achieved
        assertEquals(15.0, timeline.points.first().cumulativeAchieved, 0.001)
        assertEquals(TimelineBuilder.MAX_GOAL_TIMELINE_DAYS, timeline.points.size)
    }

    @Test
    fun `a clipped timeline keeps the required pace of the full goal span`() {
        val longGoal = goal().copy(
            started = DateTime.parse("2025-01-01T00:00:00Z"),
            ended = DateTime.parse("2026-12-11T00:00:00Z")
        )
        val timeline = TimelineBuilder.goalTimeline(longGoal, emptyList(), now)

        val firstDate = LocalDate.parse(timeline.points.first().date)
        val fullSpanDays = Days.daysBetween(
            longGoal.started.toLocalDate(), longGoal.ended.toLocalDate()
        ).days + 1
        val elapsedDays = Days.daysBetween(longGoal.started.toLocalDate(), firstDate).days + 1
        assertEquals(
            longGoal.target * elapsedDays / fullSpanDays,
            timeline.points.first().cumulativeRequired,
            0.001
        )
    }

    @Test
    fun `goal timeline is clipped to the maximum span`() {
        val longGoal = goal().copy(
            started = DateTime.parse("2020-01-01T00:00:00Z"),
            ended = DateTime.parse("2026-12-11T00:00:00Z")
        )
        val timeline = TimelineBuilder.goalTimeline(longGoal, emptyList(), now)

        assertEquals(TimelineBuilder.MAX_GOAL_TIMELINE_DAYS, timeline.points.size)
        assertEquals("2026-12-11", timeline.points.last().date)
    }
}

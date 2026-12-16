package ie.setu.domain

import org.joda.time.DateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProgressCalculatorTest {

    // A 30-day duration goal: 10 days elapsed, 20 to go at "now"
    private val started = DateTime.parse("2026-12-01T00:00:00Z")
    private val ended = DateTime.parse("2026-12-31T00:00:00Z")
    private val now = DateTime.parse("2026-12-11T00:00:00Z")

    private fun goal(
        measure: GoalMeasure = GoalMeasure.DURATION,
        target: Double = 300.0,
        start: DateTime = started,
        end: DateTime = ended
    ) = Goal(id = 1, userId = 1, measure = measure, target = target, started = start, ended = end)

    private fun activity(
        duration: Double = 50.0,
        calories: Int = 100,
        at: DateTime = DateTime.parse("2026-12-05T00:00:00Z")
    ) = Activity(id = 0, description = "Run", duration = duration, calories = calories,
        started = at, userId = 1)

    private fun calc(activities: List<Activity>, g: Goal = goal(), at: DateTime = now) =
        ProgressCalculator.calculate(g, activities, at)

    //--------------------------------------------------------------
    // Achieved per measure and period filtering
    //--------------------------------------------------------------

    @Test
    fun `duration measure sums activity durations within the period`() {
        val progress = calc(listOf(activity(duration = 50.0), activity(duration = 70.0)))
        assertEquals(120.0, progress.achieved, 0.001)
    }

    @Test
    fun `calories measure sums activity calories within the period`() {
        val progress = calc(listOf(activity(calories = 300), activity(calories = 450)),
            g = goal(measure = GoalMeasure.CALORIES, target = 2000.0))
        assertEquals(750.0, progress.achieved, 0.001)
    }

    @Test
    fun `count measure counts activities within the period`() {
        val progress = calc(listOf(activity(), activity(), activity()),
            g = goal(measure = GoalMeasure.COUNT, target = 10.0))
        assertEquals(3.0, progress.achieved, 0.001)
    }

    @Test
    fun `activities before the goal starts never contribute`() {
        val before = activity(duration = 999.0, at = started.minusDays(1))
        val progress = calc(listOf(before, activity(duration = 10.0)))
        assertEquals(10.0, progress.achieved, 0.001)
    }

    @Test
    fun `activities after now never contribute`() {
        val future = activity(duration = 999.0, at = now.plusDays(1))
        val progress = calc(listOf(future, activity(duration = 10.0)))
        assertEquals(10.0, progress.achieved, 0.001)
    }

    @Test
    fun `an activity exactly at the start boundary contributes`() {
        val progress = calc(listOf(activity(duration = 10.0, at = started)))
        assertEquals(10.0, progress.achieved, 0.001)
    }

    @Test
    fun `an activity exactly at the end boundary contributes once the goal has ended`() {
        val progress = calc(listOf(activity(duration = 10.0, at = ended)),
            at = ended.plusDays(1))
        assertEquals(10.0, progress.achieved, 0.001)
        assertEquals(GoalPeriod.EXPIRED, progress.period)
    }

    //--------------------------------------------------------------
    // Percent, remaining and rates
    //--------------------------------------------------------------

    @Test
    fun `partial progress computes percent, remaining, rates and on-track state`() {
        // 100 of 300 achieved in 10 of 30 days -> 10/day current, 200/20 = 10/day required
        val progress = calc(listOf(activity(duration = 100.0), activity(duration = 0.0)))

        assertEquals(100.0, progress.achieved, 0.001)
        assertEquals(200.0, progress.remaining, 0.001)
        assertEquals(100.0 / 3.0, progress.percentComplete, 0.001)
        assertEquals(10.0, progress.currentRatePerDay, 0.001)
        assertEquals(10.0, progress.requiredRatePerDay!!, 0.001)
        assertTrue(progress.onTrack) // exactly on the required rate counts as on track
    }

    @Test
    fun `falling behind the required rate is not on track`() {
        // 50 of 300 in 10 days -> 5/day current vs 250/20 = 12.5/day required
        val progress = calc(listOf(activity(duration = 50.0)))
        assertFalse(progress.onTrack)
        assertEquals(12.5, progress.requiredRatePerDay!!, 0.001)
    }

    @Test
    fun `ahead of the required rate is on track`() {
        // 150 of 300 in 10 days -> 15/day current vs 150/20 = 7.5/day required
        val progress = calc(listOf(activity(duration = 150.0)))
        assertTrue(progress.onTrack)
    }

    @Test
    fun `achieving more than the target caps remaining at zero and exceeds 100 percent`() {
        val progress = calc(listOf(activity(duration = 350.0)))

        assertEquals(350.0, progress.achieved, 0.001)
        assertEquals(0.0, progress.remaining, 0.001)
        assertTrue(progress.percentComplete > 100.0)
        assertNull(progress.predictedCompletion)
        assertTrue(progress.onTrack)
    }

    @Test
    fun `achieving exactly the target is complete`() {
        val progress = calc(listOf(activity(duration = 300.0)))

        assertEquals(0.0, progress.remaining, 0.001)
        assertEquals(100.0, progress.percentComplete, 0.001)
        assertNull(progress.predictedCompletion)
    }

    @Test
    fun `no activities means zero achieved, zero rate and no prediction`() {
        val progress = calc(emptyList())

        assertEquals(0.0, progress.achieved, 0.001)
        assertEquals(0.0, progress.currentRatePerDay, 0.001)
        assertFalse(progress.onTrack)
        assertNull(progress.predictedCompletion)
    }

    //--------------------------------------------------------------
    // Period states
    //--------------------------------------------------------------

    @Test
    fun `a goal that has not started has no required rate and counts nothing`() {
        val progress = calc(listOf(activity(duration = 50.0, at = started)),
            at = started.minusDays(5))

        assertEquals(GoalPeriod.UPCOMING, progress.period)
        assertEquals(0.0, progress.achieved, 0.001)
        assertNull(progress.requiredRatePerDay)
        assertFalse(progress.onTrack)
        assertNull(progress.predictedCompletion)
    }

    @Test
    fun `an expired goal has no required rate but keeps its achieved total`() {
        val progress = calc(listOf(activity(duration = 50.0)),
            at = ended.plusDays(5))

        assertEquals(GoalPeriod.EXPIRED, progress.period)
        assertEquals(50.0, progress.achieved, 0.001)
        assertNull(progress.requiredRatePerDay)
        assertFalse(progress.onTrack)
        assertNotNull(progress.predictedCompletion) // a projection is still possible
    }

    //--------------------------------------------------------------
    // Prediction
    //--------------------------------------------------------------

    @Test
    fun `a projection beyond the hundred-year limit is not attempted`() {
        // 0.05 min over 10 elapsed days -> 0.005/day; ~59990 days remain -
        // beyond the horizon, so no prediction rather than an overflow
        val progress = calc(listOf(activity(duration = 0.05)))

        assertNull(progress.predictedCompletion)
        assertEquals(0.005, progress.currentRatePerDay, 1e-9)
    }

    @Test
    fun `prediction projects remaining target at the current rate`() {
        // 100 achieved in 10 days -> 10/day; 200 remaining -> 20 days from now
        val progress = calc(listOf(activity(duration = 100.0)))

        val predicted = progress.predictedCompletion!!
        val daysAhead = (predicted.millis - now.millis).toDouble() / (24.0 * 60.0 * 60.0 * 1000.0)
        assertEquals(20.0, daysAhead, 0.001)
        // which lands exactly on the goal's end date
        assertEquals(0L, predicted.millis - ended.millis)
    }

    @Test
    fun `a zero target reports no progress instead of dividing by zero`() {
        // validation rejects this at the API, but the calculator must stay total
        val progress = calc(listOf(activity(duration = 100.0)), goal(target = 0.0))

        assertEquals(0.0, progress.percentComplete, 1e-9)
        assertEquals(0.0, progress.remaining, 1e-9)
    }

    @Test
    fun `a goal ending exactly now has no days left and so no required rate`() {
        val progress = calc(listOf(activity(duration = 100.0)), at = ended)

        assertNull(progress.requiredRatePerDay, "there is no time left to catch up in")
        assertFalse(progress.onTrack)
        // the activity was inside the period and still counts
        assertEquals(100.0, progress.achieved, 1e-9)
    }
}

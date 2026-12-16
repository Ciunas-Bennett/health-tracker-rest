package ie.setu.domain

import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.filter
import io.kotest.property.arbitrary.long
import io.kotest.property.forAll
import kotlinx.coroutines.runBlocking
import org.joda.time.DateTime
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * Property-based tests for ProgressCalculator (Kotest): instead of example
 * cases, these assert invariants across thousands of generated inputs.
 */
class ProgressCalculatorPropertyTest {

    private val started = DateTime.parse("2026-12-01T00:00:00Z")
    private val ended = DateTime.parse("2026-12-31T00:00:00Z")
    private val now = DateTime.parse("2026-12-11T00:00:00Z")
    private val midGoal = started.plusDays(1)

    private val goal = Goal(
        id = 1, userId = 1, measure = GoalMeasure.DURATION,
        target = 300.0, started = started, ended = ended
    )

    private fun activityAt(at: DateTime, duration: Double = 10.0) = Activity(
        id = 0, description = "Run", duration = duration, calories = 0,
        started = at, userId = 1
    )

    private fun achieved(activities: List<Activity>): Double =
        ProgressCalculator.calculate(goal, activities, now).achieved

    @Test
    fun `remaining is never negative and percent is never negative`() = runBlocking<Unit> {
        forAll(Arb.double(0.0, 1_000_000.0).filter { it.isFinite() }) { duration ->
            val progress = ProgressCalculator.calculate(goal, listOf(activityAt(midGoal, duration)), now)
            progress.remaining >= 0.0 && progress.percentComplete >= 0.0
        }
    }

    @Test
    fun `percent complete always agrees with achieved over target`() = runBlocking<Unit> {
        forAll(Arb.double(0.0, 100_000.0).filter { it.isFinite() }) { duration ->
            val progress = ProgressCalculator.calculate(goal, listOf(activityAt(midGoal, duration)), now)
            progress.percentComplete == progress.achieved / progress.target * 100.0
        }
    }

    @Test
    fun `adding an activity never decreases the achieved total`() = runBlocking<Unit> {
        forAll(Arb.double(0.0, 100_000.0).filter { it.isFinite() },
            Arb.double(0.0, 100_000.0).filter { it.isFinite() }) { first, extra ->
            val withOne = achieved(listOf(activityAt(midGoal, first)))
            val withBoth = achieved(listOf(activityAt(midGoal, first), activityAt(midGoal, extra)))
            withBoth >= withOne
        }
    }

    @Test
    fun `achieved equals the sum of in-period durations`() = runBlocking<Unit> {
        forAll(Arb.long(0L, 50L), Arb.double(0.0, 500.0).filter { it.isFinite() }) { count, duration ->
            val activities = List(count.toInt()) { activityAt(midGoal, duration) }
            abs(achieved(activities) - count.toDouble() * duration) < 1e-6
        }
    }

    @Test
    fun `activities outside the goal period never contribute`() = runBlocking<Unit> {
        forAll(Arb.double(0.0, 10_000.0).filter { it.isFinite() }, Arb.long(1L, 1000L)) { duration, offsetDays ->
            val beforeGoal = activityAt(started.minusDays(offsetDays.toInt()), duration)
            val afterNow = activityAt(now.plusDays(offsetDays.toInt()), duration)
            achieved(listOf(beforeGoal)) == 0.0 && achieved(listOf(afterNow)) == 0.0
        }
    }

    @Test
    fun `on-track is only ever true while a required rate exists`() = runBlocking<Unit> {
        forAll(Arb.long(0L, 60L)) { offsetDays ->
            val at = started.plusDays(offsetDays.toInt())
            val progress = ProgressCalculator.calculate(goal, emptyList(), at)
            progress.requiredRatePerDay != null || !progress.onTrack
        }
    }

    @Test
    fun `a prediction exists exactly when there is a rate, something remaining and a sane horizon`() =
        runBlocking<Unit> {
            forAll(Arb.double(0.0, 100_000.0).filter { it.isFinite() }) { duration ->
                val progress = ProgressCalculator.calculate(
                    goal, listOf(activityAt(midGoal, duration)), now
                )
                val daysToTarget =
                    if (progress.currentRatePerDay > 0) {
                        progress.remaining / progress.currentRatePerDay
                    } else {
                        0.0
                    }
                val shouldPredict = progress.currentRatePerDay > 0 &&
                    progress.remaining > 0 &&
                    daysToTarget <= ProgressCalculator.MAX_PREDICTION_DAYS
                (progress.predictedCompletion != null) == shouldPredict
            }
        }
}

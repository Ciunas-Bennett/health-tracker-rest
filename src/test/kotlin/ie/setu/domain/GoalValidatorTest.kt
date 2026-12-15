package ie.setu.domain

import org.joda.time.DateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class GoalValidatorTest {

    private val started = DateTime.parse("2026-12-01T00:00:00Z")
    private val ended = DateTime.parse("2026-12-31T00:00:00Z")

    @Test
    fun `valid goal data passes validation`() {
        assertNull(GoalValidator.validate("DURATION", 300.0, started, ended))
    }

    @Test
    fun `measure lookup is case-insensitive`() {
        assertEquals(GoalMeasure.DURATION, GoalValidator.measureOf("duration"))
        assertEquals(GoalMeasure.CALORIES, GoalValidator.measureOf("Calories"))
        assertEquals(GoalMeasure.COUNT, GoalValidator.measureOf("COUNT"))
    }

    @Nested
    inner class MeasureTests {

        @Test
        fun `null measure is rejected`() {
            assertNotNull(GoalValidator.validate(null, 300.0, started, ended))
        }

        @Test
        fun `blank measure is rejected`() {
            assertNotNull(GoalValidator.validate("   ", 300.0, started, ended))
        }

        @Test
        fun `unknown measure is rejected`() {
            assertNotNull(GoalValidator.validate("distance", 300.0, started, ended))
        }
    }

    @Test
    fun `null target is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", null, started, ended))
    }

    @Test
    fun `zero target is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", 0.0, started, ended))
    }

    @Test
    fun `negative target is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", -5.0, started, ended))
    }

    @Test
    fun `non-finite target is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", Double.POSITIVE_INFINITY, started, ended))
        assertNotNull(GoalValidator.validate("DURATION", Double.NEGATIVE_INFINITY, started, ended))
        assertNotNull(GoalValidator.validate("DURATION", Double.NaN, started, ended))
    }

    @Test
    fun `fractional target is accepted`() {
        assertNull(GoalValidator.validate("CALORIES", 1500.5, started, ended))
    }

    @Test
    fun `null start date is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", 300.0, null, ended))
    }

    @Test
    fun `null end date is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", 300.0, started, null))
    }

    @Test
    fun `end date equal to start date is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", 300.0, started, started))
    }

    @Test
    fun `end date before start date is rejected`() {
        assertNotNull(GoalValidator.validate("DURATION", 300.0, ended, started))
    }

    @Test
    fun `end date one millisecond after start date is accepted`() {
        assertNull(
            GoalValidator.validate("DURATION", 300.0, started, started.plusMillis(1))
        )
    }

    @Test
    fun `a goal entirely in the past is accepted - history is legitimate`() {
        val pastStart = DateTime.parse("2026-01-01T00:00:00Z")
        val pastEnd = DateTime.parse("2026-01-31T00:00:00Z")
        assertNull(GoalValidator.validate("COUNT", 15.0, pastStart, pastEnd))
    }
}

class GoalPeriodTest {

    private val started = DateTime.parse("2026-12-01T00:00:00Z")
    private val ended = DateTime.parse("2026-12-31T00:00:00Z")
    private val goal = Goal(id = 1, userId = 1, measure = GoalMeasure.DURATION,
        target = 300.0, started = started, ended = ended)

    @Test
    fun `a moment before the start is UPCOMING`() {
        assertEquals(GoalPeriod.UPCOMING, periodFor(goal, started.minusMillis(1)))
    }

    @Test
    fun `the start moment itself is ACTIVE`() {
        assertEquals(GoalPeriod.ACTIVE, periodFor(goal, started))
    }

    @Test
    fun `a moment before the end is ACTIVE`() {
        assertEquals(GoalPeriod.ACTIVE, periodFor(goal, ended.minusMillis(1)))
    }

    @Test
    fun `the end moment itself is EXPIRED`() {
        assertEquals(GoalPeriod.EXPIRED, periodFor(goal, ended))
    }

    @Test
    fun `a moment after the end is EXPIRED`() {
        assertEquals(GoalPeriod.EXPIRED, periodFor(goal, ended.plusMillis(1)))
    }
}

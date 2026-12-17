package ie.setu.badges

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A 3-day badge and a 30-day badge should not look like the same object. */
class BadgeTierTest {

    @Test
    fun `each milestone has its own metal`() {
        assertEquals(BadgeTier.BRONZE, BadgeTier.forStreak(3))
        assertEquals(BadgeTier.SILVER, BadgeTier.forStreak(5))
        assertEquals(BadgeTier.GOLD, BadgeTier.forStreak(7))
        assertEquals(BadgeTier.PLATINUM, BadgeTier.forStreak(10))
        assertEquals(BadgeTier.OBSIDIAN, BadgeTier.forStreak(21))
        assertEquals(BadgeTier.OBSIDIAN, BadgeTier.forStreak(100))
    }

    @Test
    fun `a streak between milestones keeps the tier it has earned`() {
        assertEquals(BadgeTier.BRONZE, BadgeTier.forStreak(4))
        assertEquals(BadgeTier.SILVER, BadgeTier.forStreak(6))
        assertEquals(BadgeTier.GOLD, BadgeTier.forStreak(9))
    }
}

package ie.setu.badges

import ie.setu.domain.Activity
import ie.setu.domain.User
import ie.setu.domain.repository.ActivityDAO
import ie.setu.domain.repository.BadgeDAO
import ie.setu.domain.repository.UserDAO
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joda.time.LocalDate
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/**
 * The awarding rules, the personalisation guarantees and the fallback chain,
 * with the DAOs stubbed so no database and no model are involved.
 */
class BadgeServiceTest {

    private val userId = 7
    private val owner = "Ciunas Bennett"
    private val today = LocalDate.parse("2026-12-16")
    private val badgeDAO = mockk<BadgeDAO>(relaxed = true)
    private val activityDAO = mockk<ActivityDAO>()
    private val userDAO = mockk<UserDAO>()

    private val generated = GeneratedBadge(
        title = "Golden Runner - 3-Day Streak",
        description = "Three days in a row!",
        color = "#FFD700",
        svg = "<svg viewBox='0 0 10 10'><circle cx='5' cy='5' r='4' fill='#FFD700'/></svg>"
    )

    private fun activitiesOn(vararg days: LocalDate) = days.map { day ->
        Activity(
            id = 0,
            description = "Run",
            duration = 10.0,
            calories = 100,
            started = day.toDateTimeAtStartOfDay(),
            userId = userId
        )
    }

    /** Runs the queued check inline, so the test sees what the queue would do. */
    private fun service(generator: BadgeGenerator) =
        BadgeService(badgeDAO, activityDAO, userDAO, generator, Executor { it.run() })

    private fun givenOwner() {
        every { userDAO.findById(userId) } returns
            User(id = userId, name = owner, email = "ciunas@example.com")
    }

    private fun givenStreak(days: Int) {
        val dates = (0 until days).map { today.minusDays(it) }
        every { activityDAO.findByUserId(userId) } returns activitiesOn(*dates.toTypedArray())
    }

    @Test
    fun `a three-day streak awards the milestone, personalised for its owner`() {
        givenOwner()
        givenStreak(3)
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.save(any()) } returns 1

        val awarded = service { generated }.awardReachedMilestones(userId, today)

        assertEquals(1, awarded.size)
        val badge = awarded.first()
        assertEquals(3, badge.streakDays)
        // the palette, not the model's colour, and the owner's name everywhere
        assertEquals(BadgePalette.forBadge(userId, 3), badge.color)
        assertTrue(badge.title.startsWith("Ciunas"))
        assertTrue(badge.title.contains("3"))
        assertTrue(badge.svg.contains("Ciunas"))
        assertTrue(badge.svg.contains("No. 0007"))
    }

    @Test
    fun `an ownerless id awards nothing rather than a badge with no one's name`() {
        every { userDAO.findById(userId) } returns null
        givenStreak(3)

        val awarded = service { generated }.awardReachedMilestones(userId, today)

        assertTrue(awarded.isEmpty())
        verify(exactly = 0) { badgeDAO.save(any()) }
    }

    @Test
    fun `a streak below the first milestone awards nothing and never calls the model`() {
        givenOwner()
        givenStreak(2)
        var generations = 0

        val awarded = service { generations++; generated }.awardReachedMilestones(userId, today)

        assertTrue(awarded.isEmpty())
        assertEquals(0, generations, "there is no badge to generate below the first milestone")
    }

    @Test
    fun `a milestone that was already earned is not awarded again`() {
        givenOwner()
        givenStreak(3)
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.existsFor(userId, 3) } returns true

        val awarded = service { generated }.awardReachedMilestones(userId, today)

        assertTrue(awarded.isEmpty())
        verify(exactly = 0) { badgeDAO.save(any()) }
    }

    @Test
    fun `every reached milestone is awarded, not just the highest`() {
        givenOwner()
        givenStreak(7)
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.save(any()) } returns 1

        val awarded = service { generated }.awardReachedMilestones(userId, today)

        assertEquals(listOf(3, 5, 7), awarded.map { it.streakDays })
    }

    @Test
    fun `the template is used when the model cannot produce a badge, and it is still personal`() {
        givenOwner()
        givenStreak(3)

        val badge = service { null }.awardReachedMilestones(userId, today).first()

        assertTrue(badge.title.startsWith("Ciunas"))
        assertEquals(BadgePalette.forBadge(userId, 3), badge.color)
        assertTrue(badge.svg.contains("Ciunas"), "the name plate is composed, not model output")
    }

    @Test
    fun `the model's colour is ignored in favour of the owner's palette`() {
        givenOwner()
        givenStreak(3)

        val badge = service { generated.copy(color = "#000000") }
            .awardReachedMilestones(userId, today).first()

        assertEquals(BadgePalette.forBadge(userId, 3), badge.color)
    }

    @Test
    fun `a title that misstates the milestone is corrected and still names its owner`() {
        givenOwner()
        givenStreak(3)

        val badge = service { generated.copy(title = "Golden Runner - 10-Day Streak") }
            .awardReachedMilestones(userId, today).first()

        assertEquals("Ciunas - 3-Day Streak", badge.title)
    }

    @Test
    fun `an over-long generated title is trimmed`() {
        givenOwner()
        givenStreak(3)

        val badge = service { generated.copy(title = "3-Day " + "x".repeat(300)) }
            .awardReachedMilestones(userId, today).first()

        assertTrue(badge.title.length <= 80)
        assertTrue(badge.title.startsWith("Ciunas"), "the owner's name survives the trim")
    }

    @Test
    fun `a generated image with a script in it is stored sanitised`() {
        givenOwner()
        givenStreak(3)
        val hostile = generated.copy(
            svg = "<svg viewBox='0 0 10 10'><script>alert(1)</script><circle cx='5' cy='5' r='4'/></svg>"
        )

        val badge = service { hostile }.awardReachedMilestones(userId, today).first()

        assertFalse(badge.svg.contains("script"))
        assertTrue(badge.svg.contains("circle"))
    }

    @Test
    fun `artwork that is not an svg falls back to the template emblem`() {
        givenOwner()
        givenStreak(3)

        val badge = service { generated.copy(svg = "https://example.com/badge.svg") }
            .awardReachedMilestones(userId, today).first()

        assertNotNull(badge.svg)
        assertTrue(badge.svg.startsWith("<svg"))
        assertTrue(badge.svg.contains("Ciunas"))
    }

    @Test
    fun `ensureBadges queues a check when a reached milestone has no badge yet`() {
        givenOwner()
        givenStreak(3)
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.save(any()) } returns 1

        service { generated }.ensureBadges(userId, today)

        verify { badgeDAO.save(match { it.streakDays == 3 }) }
    }

    @Test
    fun `ensureBadges does not queue anything when every reached milestone is awarded`() {
        givenStreak(3)
        every { badgeDAO.existsFor(userId, any()) } returns true
        var generations = 0

        service { generations++; generated }.ensureBadges(userId, today)

        assertEquals(0, generations)
        verify(exactly = 0) { badgeDAO.save(any()) }
    }

    @Test
    fun `ensureBadges does not queue anything for a streak below the first milestone`() {
        givenStreak(1)
        var generations = 0

        service { generations++; generated }.ensureBadges(userId, today)

        assertEquals(0, generations)
    }

    /**
     * The bug this covers: reconciliation used to look only at the streak that
     * is still running, so a 3-day run that ended last week - whose badge was
     * lost to a restart, or predates the feature - could never be recovered.
     */
    @Test
    fun `a lapsed streak still reconciles the milestone it earned`() {
        givenOwner()
        val lastWeek = (8..10).map { today.minusDays(it) }
        every { activityDAO.findByUserId(userId) } returns activitiesOn(*lastWeek.toTypedArray())
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.save(any()) } returns 1

        service { generated }.ensureBadges(userId, today)

        verify { badgeDAO.save(match { it.streakDays == 3 }) }
    }

    @Test
    fun `an activity dated in the future does not earn a badge early`() {
        givenOwner()
        val future = (1..3).map { today.plusDays(it) }
        every { activityDAO.findByUserId(userId) } returns activitiesOn(*future.toTypedArray())
        every { badgeDAO.existsFor(userId, any()) } returns false
        var generations = 0

        val awarded = service { generations++; generated }.awardReachedMilestones(userId, today)

        assertTrue(awarded.isEmpty())
        assertEquals(0, generations)
    }

    @Test
    fun `a three-day streak is not confused with a thirteen-day one`() {
        givenOwner()
        givenStreak(3)

        // "13" contains "3": the milestone has to match as a whole number
        val badge = service { generated.copy(title = "Marathon - 13-Day Streak") }
            .awardReachedMilestones(userId, today).first()

        assertTrue(badge.title.startsWith("Ciunas - "))
        assertTrue(badge.title.contains("3-Day"))
    }

    @Test
    fun `the background check never lets a failure reach activity logging`() {
        every { activityDAO.findByUserId(userId) } throws IllegalStateException("no badge table here")

        // the executor runs inline in this test, so a throw would surface here
        assertDoesNotThrow { service { generated }.checkForNewBadges(userId) }
    }
}

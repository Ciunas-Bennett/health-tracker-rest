package ie.setu.badges

import ie.setu.domain.Activity
import ie.setu.domain.repository.ActivityDAO
import ie.setu.domain.repository.BadgeDAO
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joda.time.LocalDate
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/**
 * The awarding rules and the fallback chain, with the DAOs stubbed so no
 * database and no model are involved: a generated badge is used when it is
 * valid, the template when it is not, and a milestone is never awarded twice.
 */
class BadgeServiceTest {

    private val userId = 7
    private val today = LocalDate.parse("2026-12-16")
    private val badgeDAO = mockk<BadgeDAO>(relaxed = true)
    private val activityDAO = mockk<ActivityDAO>()

    private val generated = GeneratedBadge(
        title = "Golden Runner - 3-Day Streak",
        description = "Ten days in a row!",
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
        BadgeService(badgeDAO, activityDAO, generator, Executor { it.run() })

    @Test
    fun `a three-day streak awards the three-day milestone with the generated badge`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.save(any()) } returns 1

        val awarded = service { generated }.awardReachedMilestones(userId, today)

        assertEquals(1, awarded.size)
        assertEquals(3, awarded.first().streakDays)
        assertEquals("Golden Runner - 3-Day Streak", awarded.first().title)
        assertEquals("#FFD700", awarded.first().color)
        assertTrue(awarded.first().svg.contains("circle"))
    }

    @Test
    fun `a streak below the first milestone awards nothing and never calls the model`() {
        every { activityDAO.findByUserId(userId) } returns activitiesOn(today, today.minusDays(1))
        var generations = 0

        val awarded = service {
            generations++
            generated
        }.awardReachedMilestones(userId, today)

        assertTrue(awarded.isEmpty())
        assertEquals(0, generations, "there is no badge to generate below the first milestone")
    }

    @Test
    fun `a milestone that was already earned is not awarded again`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.existsFor(userId, 3) } returns true

        val awarded = service { generated }.awardReachedMilestones(userId, today)

        assertTrue(awarded.isEmpty())
        verify(exactly = 0) { badgeDAO.save(any()) }
    }

    @Test
    fun `every reached milestone is awarded, not just the highest`() {
        every { activityDAO.findByUserId(userId) } returns activitiesOn(
            today, today.minusDays(1), today.minusDays(2), today.minusDays(3),
            today.minusDays(4), today.minusDays(5), today.minusDays(6)
        )
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.save(any()) } returns 1

        val awarded = service { generated }.awardReachedMilestones(userId, today)

        assertEquals(listOf(3, 5, 7), awarded.map { it.streakDays })
    }

    @Test
    fun `the template is used when the model cannot produce a badge`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))

        val awarded = service { null }.awardReachedMilestones(userId, today)

        assertEquals(TemplateBadge.forStreak(3).title, awarded.first().title)
        assertEquals(TemplateBadge.COLOR, awarded.first().color)
    }

    @Test
    fun `a badge with an unusable colour falls back to the template`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))

        val awarded = service { generated.copy(color = "javascript:alert(1)") }
            .awardReachedMilestones(userId, today)

        assertEquals(TemplateBadge.COLOR, awarded.first().color)
    }

    @Test
    fun `a badge with an over-long title falls back to the template`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))

        val awarded = service { generated.copy(title = "x".repeat(200)) }
            .awardReachedMilestones(userId, today)

        assertEquals(TemplateBadge.forStreak(3).title, awarded.first().title)
    }

    @Test
    fun `a title that does not name the streak is replaced by the template title`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))

        val awarded = service { generated.copy(title = "Golden Runner - 10-Day Streak") }
            .awardReachedMilestones(userId, today)

        // the artwork and the description are still the model's
        assertEquals(TemplateBadge.forStreak(3).title, awarded.first().title)
        assertEquals(generated.description, awarded.first().description)
        assertTrue(awarded.first().svg.contains("circle"))
    }

    @Test
    fun `a generated image with a script in it is stored sanitised`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))
        val hostile = generated.copy(
            svg = "<svg viewBox='0 0 10 10'><script>alert(1)</script><circle cx='5' cy='5' r='4'/></svg>"
        )

        val awarded = service { hostile }.awardReachedMilestones(userId, today)

        assertFalse(awarded.first().svg.contains("script"))
        assertTrue(awarded.first().svg.contains("circle"))
    }

    @Test
    fun `an image that is not an svg never reaches the database`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))

        val awarded = service { generated.copy(svg = "https://example.com/badge.svg") }
            .awardReachedMilestones(userId, today)

        assertEquals(SvgSanitiser.sanitise(TemplateBadge.SVG), awarded.first().svg)
    }

    @Test
    fun `ensureBadges queues a check when a reached milestone has no badge yet`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))
        every { badgeDAO.existsFor(userId, any()) } returns false
        every { badgeDAO.save(any()) } returns 1

        service { generated }.ensureBadges(userId)

        // the inline executor runs the queued check, so the badge is stored
        verify { badgeDAO.save(match { it.streakDays == 3 }) }
    }

    @Test
    fun `ensureBadges does not queue anything when every reached milestone is awarded`() {
        every { activityDAO.findByUserId(userId) } returns
            activitiesOn(today, today.minusDays(1), today.minusDays(2))
        every { badgeDAO.existsFor(userId, any()) } returns true
        var generations = 0

        service {
            generations++
            generated
        }.ensureBadges(userId)

        assertEquals(0, generations)
        verify(exactly = 0) { badgeDAO.save(any()) }
    }

    @Test
    fun `ensureBadges does not queue anything for a streak below the first milestone`() {
        every { activityDAO.findByUserId(userId) } returns activitiesOn(today)
        var generations = 0

        service {
            generations++
            generated
        }.ensureBadges(userId)

        assertEquals(0, generations)
    }

    @Test
    fun `the background check never lets a failure reach activity logging`() {
        every { activityDAO.findByUserId(userId) } throws IllegalStateException("no badge table here")

        // the executor runs inline in this test, so a throw would surface here
        assertDoesNotThrow { service { generated }.checkForNewBadges(userId) }
    }
}

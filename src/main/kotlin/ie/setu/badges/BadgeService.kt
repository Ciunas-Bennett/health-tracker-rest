package ie.setu.badges

import ie.setu.domain.Badge
import ie.setu.domain.BadgeMilestones
import ie.setu.domain.StreakCalculator
import ie.setu.domain.repository.ActivityDAO
import ie.setu.domain.repository.BadgeDAO
import io.github.oshai.kotlinlogging.KotlinLogging
import org.joda.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors

private const val MAX_TITLE_LENGTH = 80
private const val MAX_DESCRIPTION_LENGTH = 200
private val COLOR_PATTERN = Regex("^#[0-9A-Fa-f]{6}$")

private val logger = KotlinLogging.logger {}

/**
 * Awards streak badges.
 *
 * The check is queued rather than run inline: generating a badge takes a local
 * model 10-30 seconds, and logging an activity must not wait for that. The
 * badge is stored once generated, so a badge costs one generation and the
 * badges page only reads rows.
 */
class BadgeService(
    private val badgeDAO: BadgeDAO = BadgeDAO(),
    private val activityDAO: ActivityDAO = ActivityDAO(),
    private val generator: BadgeGenerator = OllamaBadgeGenerator.fromEnvironment(),
    private val executor: Executor = backgroundExecutor()
) {

    /** Users with a check queued or running, so repeated reads queue one check. */
    private val inFlight = ConcurrentHashMap.newKeySet<Int>()

    /** Queues the check for the user's current streak and returns immediately. */
    fun checkForNewBadges(userId: Int) = schedule(userId)

    /**
     * Reconciles on read: a milestone the user has reached but was never
     * awarded is queued now.
     *
     * Two ways that happens, both real: activities logged before the feature
     * existed never triggered a check, and a check queued in memory is lost if
     * the pod is replaced before it runs. The badges page calls this, so
     * opening it repairs those, and the page shows the result on its next load.
     */
    fun ensureBadges(userId: Int) {
        if (!inFlight.contains(userId) && hasUnawardedMilestone(userId)) {
            schedule(userId)
        }
    }

    /** Awards every milestone the user's streak has reached but not yet earned. */
    fun awardReachedMilestones(userId: Int, today: LocalDate = LocalDate.now()): List<Badge> {
        val streak = StreakCalculator.currentStreak(activityDates(userId), today)
        return BadgeMilestones.reachedBy(streak)
            .filterNot { badgeDAO.existsFor(userId, it) }
            .mapNotNull { award(userId, it) }
    }

    private fun hasUnawardedMilestone(userId: Int): Boolean {
        val reached = BadgeMilestones.reachedBy(streakOf(userId))
        return reached.any { !badgeDAO.existsFor(userId, it) }
    }

    private fun streakOf(userId: Int): Int =
        StreakCalculator.currentStreak(activityDates(userId))

    private fun activityDates(userId: Int): List<LocalDate> =
        activityDAO.findByUserId(userId).map { it.started.toLocalDate() }

    /**
     * A badge is a bonus, never a precondition: whatever happens in the
     * background - no database table, no model, a broken answer - activity
     * logging has already succeeded and must not be affected.
     */
    @Suppress("TooGenericExceptionCaught")
    private fun schedule(userId: Int) {
        if (!inFlight.add(userId)) {
            return
        }
        executor.execute {
            try {
                awardReachedMilestones(userId)
            } catch (e: Exception) {
                logger.warn(e) { "The badge check failed for user $userId" }
            } finally {
                inFlight.remove(userId)
            }
        }
    }

    private fun award(userId: Int, streakDays: Int): Badge? {
        val template = TemplateBadge.forStreak(streakDays)
        val chosen = generator.generate(streakDays)?.let { validated(it, streakDays) } ?: template
        val svg = SvgSanitiser.sanitise(chosen.svg) ?: SvgSanitiser.sanitise(template.svg)
        return svg?.let { store(userId, streakDays, chosen, it) }
    }

    /** @return the stored badge, or null when that milestone is already awarded. */
    private fun store(userId: Int, streakDays: Int, chosen: GeneratedBadge, svg: String): Badge? {
        val badge = Badge(
            userId = userId,
            streakDays = streakDays,
            title = chosen.title,
            description = chosen.description,
            color = chosen.color,
            svg = svg
        )
        val id = badgeDAO.save(badge) ?: return null
        logger.info { "Awarded the $streakDays-day badge to user $userId" }
        return badge.copy(id = id)
    }

    /**
     * @return the badge with trimmed fields, or null when it cannot be stored
     *         safely. A title that does not name the milestone is replaced by
     *         the template's: a 3-day badge claiming to be a 10-day one is
     *         wrong however good the artwork is, and no model is relied on for
     *         that detail.
     */
    private fun validated(generated: GeneratedBadge, streakDays: Int): GeneratedBadge? {
        val title = generated.title.trim()
        val description = generated.description.trim()
        val color = generated.color.trim()
        val usable = title.isNotEmpty() && title.length <= MAX_TITLE_LENGTH &&
            description.isNotEmpty() && description.length <= MAX_DESCRIPTION_LENGTH &&
            COLOR_PATTERN.matches(color)
        if (!usable) {
            logger.debug { "Rejected a generated badge and used the template instead" }
            return null
        }
        val honestTitle = if (title.contains(streakDays.toString())) {
            title
        } else {
            logger.debug { "The generated title did not name the $streakDays-day streak; using the template title" }
            TemplateBadge.forStreak(streakDays).title
        }
        return GeneratedBadge(honestTitle, description, color, generated.svg)
    }

    private companion object {
        /** One generation at a time: the model runs on a CPU with two threads. */
        fun backgroundExecutor(): Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "badge-generator").apply { isDaemon = true }
        }
    }
}

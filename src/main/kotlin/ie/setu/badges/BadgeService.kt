package ie.setu.badges

import ie.setu.domain.Badge
import ie.setu.domain.BadgeMilestones
import ie.setu.domain.repository.ActivityDAO
import ie.setu.domain.repository.BadgeDAO
import ie.setu.domain.repository.UserDAO
import io.github.oshai.kotlinlogging.KotlinLogging
import org.joda.time.DateTime
import org.joda.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors

private const val MAX_NAME_LENGTH = 18
private const val MINTED_PATTERN = "MMM yyyy"

/** The model is asked twice and the richer emblem is kept: it is not reliable
 *  enough for one attempt to be the badge, and generation is cached anyway. */
private const val ATTEMPTS = 2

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
    private val userDAO: UserDAO = UserDAO(),
    private val generator: BadgeGenerator = OllamaBadgeGenerator.fromEnvironment(),
    private val executor: Executor = backgroundExecutor()
) {

    /** Users with a check queued or running, so repeated reads queue one check. */
    private val inFlight = ConcurrentHashMap.newKeySet<Int>()
    private val lookup = BadgeAwardLookup(activityDAO, badgeDAO)

    /** Queues the check for the user's streak and returns immediately. */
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
    fun ensureBadges(userId: Int, today: LocalDate = LocalDate.now()) {
        if (!inFlight.contains(userId) && lookup.hasUnawardedMilestone(userId, today)) {
            schedule(userId, today)
        }
    }

    /** Awards every milestone the user's streak has reached but not yet earned. */
    fun awardReachedMilestones(userId: Int, today: LocalDate = LocalDate.now()): List<Badge> {
        val streak = lookup.bestStreakOf(userId, today)
        return BadgeMilestones.reachedBy(streak)
            .filterNot { badgeDAO.existsFor(userId, it) }
            .mapNotNull { award(userId, it) }
    }

    /**
     * A badge is a bonus, never a precondition: whatever happens in the
     * background - no database table, no model, a broken answer - activity
     * logging has already succeeded and must not be affected.
     */
    @Suppress("TooGenericExceptionCaught")
    private fun schedule(userId: Int, today: LocalDate = LocalDate.now()) {
        if (!inFlight.add(userId)) {
            return
        }
        executor.execute {
            try {
                awardReachedMilestones(userId, today)
            } catch (e: Exception) {
                logger.warn(e) { "The badge check failed for user $userId" }
            } finally {
                inFlight.remove(userId)
            }
        }
    }

    private fun award(userId: Int, streakDays: Int): Badge? =
        ownerOf(userId)?.let { owner -> awardTo(designFor(userId, owner, streakDays)) }

    /** No name means no badge: a badge nobody is named on is not worth storing. */
    private fun ownerOf(userId: Int): String? =
        userDAO.findById(userId)?.name?.trim()?.takeIf { it.isNotEmpty() }

    private fun designFor(userId: Int, owner: String, streakDays: Int) = BadgeDesign(
        userId = userId,
        name = owner.substringBefore(' ').take(MAX_NAME_LENGTH),
        streakDays = streakDays,
        palette = BadgePalette.forBadge(userId, streakDays),
        minted = DateTime.now().toString(MINTED_PATTERN, Locale.ENGLISH).uppercase(Locale.ENGLISH)
    )

    private fun awardTo(design: BadgeDesign): Badge? {
        val request = BadgeRequest(
            name = design.name,
            streakDays = design.streakDays,
            color = design.palette,
            metal = design.tier.metal,
            tier = design.tier.label
        )
        val chosen = bestOf(request, design)
        val svg = BadgeComposer.compose(chosen.svg, design) ?: return null
        return store(design, chosen, svg)
    }

    /**
     * @return the richest *usable* candidate, or the template when none is.
     *
     * Each candidate is sanitised before it is ranked: otherwise markup the
     * sanitiser would reject can win on shape count and then send the award to
     * the template while a perfectly good candidate was available.
     */
    private fun bestOf(request: BadgeRequest, design: BadgeDesign): GeneratedBadge =
        (1..ATTEMPTS)
            .mapNotNull { generator.generate(request)?.let { BadgeText.validated(it, design) } }
            .mapNotNull { candidate ->
                SvgSanitiser.sanitise(candidate.svg)?.let { candidate.copy(svg = it) }
            }
            .maxByOrNull { BadgeText.richness(it.svg) }
            ?: TemplateBadge.forStreak(design.streakDays).let {
                it.copy(svg = SvgSanitiser.sanitise(it.svg) ?: TemplateBadge.SVG)
            }

    /** @return the stored badge, or null when that milestone is already awarded. */
    private fun store(design: BadgeDesign, chosen: GeneratedBadge, svg: String): Badge? {
        val badge = Badge(
            userId = design.userId,
            streakDays = design.streakDays,
            title = BadgeText.withIdentity(chosen.title, design),
            description = chosen.description,
            // the palette is the guarantee; the model's own colour is not used
            color = design.palette,
            svg = svg
        )
        val id = badgeDAO.save(badge) ?: return null
        logger.info { "Awarded the ${design.streakDays}-day badge to user ${design.userId}" }
        return badge.copy(id = id)
    }

    private companion object {
        /** One generation at a time: the model runs on a CPU with two threads. */
        fun backgroundExecutor(): Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "badge-generator").apply { isDaemon = true }
        }
    }
}

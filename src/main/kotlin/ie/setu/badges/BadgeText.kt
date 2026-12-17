package ie.setu.badges

import io.github.oshai.kotlinlogging.KotlinLogging
import java.util.Locale

private const val MAX_TITLE_LENGTH = 80
private const val MAX_DESCRIPTION_LENGTH = 200

private val logger = KotlinLogging.logger {}

/**
 * The words on a badge, and the guarantees about them.
 *
 * Neither the owner's name nor the milestone is left to the model: a badge that
 * misstates either is wrong however good the artwork is, and a 1B model did
 * misstate both in testing ("Golden Runner - 10-Day Streak" on a 3-day badge).
 */
internal object BadgeText {

    /** @return the badge with trimmed fields, or null when it cannot be stored safely. */
    fun validated(generated: GeneratedBadge, design: BadgeDesign): GeneratedBadge? {
        val title = generated.title.trim()
        val description = generated.description.trim()
        val usable = title.isNotEmpty() && description.isNotEmpty() &&
            description.length <= MAX_DESCRIPTION_LENGTH
        if (!usable) {
            logger.debug { "Rejected a generated badge and used the template instead" }
            return null
        }
        return generated.copy(title = withIdentity(title, design), description = description)
    }

    /**
     * How much an emblem has going on, used to choose between candidates: a
     * badge with a single plain circle is a worse badge than one with an
     * emblem, a highlight and a ring, and the model produces both.
     */
    fun richness(svg: String): Int = Regex("<([a-zA-Z]+)").findAll(svg)
        .map { it.groupValues[1].lowercase(Locale.ENGLISH) }
        .toSet()
        .size

    /**
     * A title that names its owner and its milestone.
     *
     * The milestone is matched as a whole number, so "3" is not found inside
     * "30" or "13"; and if the composed title has to be shortened it falls back
     * to the canonical form rather than losing the owner or the streak.
     */
    fun withIdentity(title: String, design: BadgeDesign): String {
        val trimmed = title.trim()
        val days = design.streakDays.toString()
        val mentionsDays = Regex("\\b$days\\b").containsMatchIn(trimmed)
        val core = if (mentionsDays) trimmed else "$days-Day Streak"
        val named = if (core.lowercase(Locale.ENGLISH).contains(design.name.lowercase(Locale.ENGLISH))) {
            core
        } else {
            "${design.name} - $core"
        }
        return if (named.length <= MAX_TITLE_LENGTH) named else canonicalTitle(design)
    }

    private fun canonicalTitle(design: BadgeDesign): String =
        "${design.name} - ${design.streakDays}-Day Streak".take(MAX_TITLE_LENGTH)
}

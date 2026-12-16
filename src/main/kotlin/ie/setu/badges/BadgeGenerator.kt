package ie.setu.badges

/** A badge as the generator produced it, before validation and sanitising. */
data class GeneratedBadge(
    val title: String,
    val description: String,
    val color: String,
    val svg: String
)

/**
 * Produces the badge for a milestone. A generator reports failure by returning
 * null rather than by throwing, so the caller always has one path to the
 * template fallback.
 */
fun interface BadgeGenerator {
    fun generate(streakDays: Int): GeneratedBadge?
}

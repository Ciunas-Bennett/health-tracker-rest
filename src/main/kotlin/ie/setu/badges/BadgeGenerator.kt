package ie.setu.badges

/**
 * What the badge is for: enough context for the model to compose something
 * that belongs to this person and this milestone rather than a generic emblem.
 */
data class BadgeRequest(
    val name: String,
    val streakDays: Int,
    val color: String,
    val metal: String,
    val tier: String
)

/**
 * Produces the badge for a milestone. A generator reports failure by returning
 * null rather than by throwing, so the caller always has one path to the
 * template fallback.
 */
fun interface BadgeGenerator {
    fun generate(request: BadgeRequest): GeneratedBadge?
}

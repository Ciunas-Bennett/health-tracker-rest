package ie.setu.domain

import org.joda.time.DateTime

/**
 * An achievement badge awarded when a user's activity streak reaches one of
 * the [BadgeMilestones]. The wording and the image are generated for the
 * milestone when it is reached, and stored so the badge never changes after
 * the fact.
 */
data class Badge(
    val id: Int = 0,
    val userId: Int,
    val streakDays: Int,
    val title: String,
    val description: String,
    val color: String,
    val svg: String,
    val awardedAt: DateTime = DateTime.now()
)

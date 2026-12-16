package ie.setu.domain

/**
 * The streak lengths that earn a badge. Deliberately a constant list rather
 * than a table: the milestones are part of the feature's behaviour, not user
 * data, and a list keeps them reviewable in one place.
 */
object BadgeMilestones {

    // the thresholds are the feature's specification, so they are written out
    @Suppress("MagicNumber")
    val DAYS: List<Int> = listOf(3, 5, 7, 10, 14, 21, 30, 50, 100)

    /** Every milestone a streak of [streakDays] has reached. */
    fun reachedBy(streakDays: Int): List<Int> = DAYS.filter { it <= streakDays }
}

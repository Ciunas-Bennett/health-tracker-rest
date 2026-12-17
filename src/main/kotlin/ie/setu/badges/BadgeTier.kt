package ie.setu.badges

/**
 * The metal a milestone is worth. A 3-day badge and a 30-day badge should not
 * look like the same object in a different colour, so the tier drives the frame
 * and the day marks, and it is named on the badge itself.
 */
@Suppress("MagicNumber") // the milestone days are the feature's specification
enum class BadgeTier(val minimumDays: Int, val metal: String, val label: String) {
    BRONZE(3, "#B87333", "BRONZE"),
    SILVER(5, "#BFC5CC", "SILVER"),
    GOLD(7, "#D4AF37", "GOLD"),
    PLATINUM(10, "#E5E4E2", "PLATINUM"),
    OBSIDIAN(14, "#374151", "OBSIDIAN");

    companion object {
        /** The tier a streak of [streakDays] has reached. */
        fun forStreak(streakDays: Int): BadgeTier =
            entries.lastOrNull { it.minimumDays <= streakDays } ?: BRONZE
    }
}

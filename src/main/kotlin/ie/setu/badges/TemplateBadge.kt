package ie.setu.badges

/**
 * The badge used whenever the model cannot produce a usable one: Ollama down,
 * too slow, or answering something that fails validation. The feature must
 * never fail because the AI did, so this is always available and always valid.
 */
object TemplateBadge {

    const val COLOR = "#4C6EF5"

    const val SVG = "<svg viewBox='0 0 100 100' width='100' height='100' " +
        "xmlns='http://www.w3.org/2000/svg'><circle cx='50' cy='50' r='45' fill='#4C6EF5'/>" +
        "<polygon points='50,20 60,40 82,43 66,59 70,81 50,70 30,81 34,59 18,43 40,40' " +
        "fill='#FFD43B'/></svg>"

    fun forStreak(streakDays: Int) = GeneratedBadge(
        title = "$streakDays-Day Streak",
        description = "Awarded for logging an activity on $streakDays consecutive days.",
        color = COLOR,
        svg = SVG
    )
}

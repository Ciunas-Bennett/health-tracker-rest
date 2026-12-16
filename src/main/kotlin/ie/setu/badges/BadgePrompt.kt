package ie.setu.badges

/**
 * The prompt sent to the model.
 *
 * It carries a complete example badge, image included: with a vague schema the
 * smaller models answer with a made-up URL, and with an `"<svg>...</svg>"`
 * placeholder they answer with a literal `...`. A concrete, renderable example
 * is what makes them return usable SVG.
 */
object BadgePrompt {

    private const val STREAK_PLACEHOLDER = "STREAK_DAYS"
    private const val SVG_PLACEHOLDER = "EXAMPLE_SVG"

    private const val EXAMPLE_SVG =
        "<svg viewBox='0 0 100 100' width='100' height='100' " +
            "xmlns='http://www.w3.org/2000/svg'><circle cx='50' cy='50' r='45' fill='#FFD700'/>" +
            "<polygon points='50,15 62,38 87,42 68,61 73,86 50,74 27,86 32,61 13,42 38,38' " +
            "fill='#FF8C00'/></svg>"

    private val TEMPLATE = """
        |You are a creative achievement badge designer.
        |Generate an achievement badge for a STREAK_DAYS-day activity streak.
        |Return ONLY valid JSON matching this exact structure:
        |{
        |  "title": "Golden Runner - 10-Day Streak",
        |  "description": "Celebrates 10 uninterrupted days of logging activities!",
        |  "color": "#FFD700",
        |  "svg": "EXAMPLE_SVG"
        |}
    """.trimMargin()

    fun forStreak(streakDays: Int): String = TEMPLATE
        .replace(STREAK_PLACEHOLDER, streakDays.toString())
        .replace(SVG_PLACEHOLDER, EXAMPLE_SVG)
}

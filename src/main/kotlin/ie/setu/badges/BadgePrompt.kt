package ie.setu.badges

/**
 * The prompt sent to the model.
 *
 * Two things in here were measured rather than guessed (see the model notes in
 * the README):
 *
 * - it carries a complete example badge, image included. With a vague schema
 *   the smaller models answer with a made-up URL, and with a placeholder they
 *   answer with a literal "..."; the worked example is what gives a 1B model a
 *   usable vocabulary of shapes.
 * - it states that the title must name the milestone and that the palette
 *   should move with the streak length. Without those rules the models reused
 *   the example's "10-Day" title for a 3-day badge and painted everything gold.
 *
 * Instructions to invent something entirely new were tried and rejected: with
 * the example forbidden, these models fall back to a plain circle or an empty
 * rectangle, which is worse than a re-skinned emblem.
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
        |Rules:
        |- The title MUST contain "STREAK_DAYS" and the word "Day" or "Days".
        |- Choose a palette that reflects a STREAK_DAYS-day milestone; do not
        |  default to the example's gold for every streak.
        |- Keep the emblem recognisable and centred, using simple SVG shapes.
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

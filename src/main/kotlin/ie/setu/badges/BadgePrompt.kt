package ie.setu.badges

import java.util.Locale

/**
 * The prompt sent to the model.
 *
 * What is in here, and why, was measured rather than guessed (the README has the
 * table):
 *
 * - a complete example badge, image included. With a vague schema the smaller
 *   models answer with a made-up URL, and with a placeholder they answer with a
 *   literal "..."; the worked example is what gives a 1B model a usable
 *   vocabulary of shapes.
 * - the owner's name, the milestone and the colour. A badge that is only a
 *   recoloured star says nothing about the person who earned it, so the model is
 *   asked to compose around the name and to invent an emblem for the milestone.
 * - instructions to "design something completely new" were tried and rejected:
 *   without an example these models draw a plain circle or an empty rectangle.
 *   The instruction here is to vary the composition, not to abandon shapes.
 */
object BadgePrompt {

    private const val NAME_PLACEHOLDER = "OWNER_NAME"
    private const val INITIAL_PLACEHOLDER = "OWNER_INITIAL"
    private const val STREAK_PLACEHOLDER = "STREAK_DAYS"
    private const val COLOR_PLACEHOLDER = "MAIN_COLOR"
    private const val METAL_PLACEHOLDER = "TIER_METAL"
    private const val TIER_PLACEHOLDER = "TIER_LABEL"
    private const val SVG_PLACEHOLDER = "EXAMPLE_SVG"

    // an emblem, not a badge: the frame, rim, day marks and name plate are drawn
    // around whatever this comes back with
    private const val EXAMPLE_SVG =
        "<svg viewBox='0 0 100 100' width='100' height='100' " +
            "xmlns='http://www.w3.org/2000/svg'>" +
            "<polygon points='50,8 62,38 50,92 38,38' fill='#FFD700'/>" +
            "<circle cx='50' cy='46' r='11' fill='#FF8C00'/></svg>"

    private val TEMPLATE = """
        |You are a creative achievement badge designer.
        |Draw the centre emblem of an achievement badge for OWNER_NAME, who has
        |logged an activity on STREAK_DAYS consecutive days (a STREAK_DAYS-day
        |TIER_LABEL milestone).
        |Rules:
        |- Draw ONLY the emblem: centred, filling the canvas. The frame, metal
        |  rim, day marks and name plate are added around it, so do not draw a
        |  border, ribbon or outer circle of your own.
        |- Use MAIN_COLOR and TIER_METAL as the emblem's colours.
        |- Make it personal and specific: the monogram "OWNER_INITIAL", or a
        |  shape that suggests movement, endurance or the milestone itself.
        |  Vary the composition rather than recolouring the example.
        |- Keep shapes simple (circle, rect, polygon, path, text, g, defs,
        |  linearGradient, stop) and everything inside the viewBox.
        |Return ONLY valid JSON matching this exact structure:
        |{
        |  "title": "OWNER_NAME - STREAK_DAYS-Day Streak",
        |  "description": "Celebrates STREAK_DAYS uninterrupted days of logging activities!",
        |  "color": "MAIN_COLOR",
        |  "svg": "EXAMPLE_SVG"
        |}
    """.trimMargin()

    fun forRequest(request: BadgeRequest): String = TEMPLATE
        .replace(NAME_PLACEHOLDER, request.name)
        .replace(INITIAL_PLACEHOLDER, request.name.take(1).uppercase(Locale.ENGLISH))
        .replace(STREAK_PLACEHOLDER, request.streakDays.toString())
        .replace(COLOR_PLACEHOLDER, request.color)
        .replace(METAL_PLACEHOLDER, request.metal)
        .replace(TIER_PLACEHOLDER, request.tier)
        .replace(SVG_PLACEHOLDER, EXAMPLE_SVG)
}

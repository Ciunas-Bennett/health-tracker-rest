package ie.setu.badges

/**
 * The palette a badge is built from.
 *
 * The colour comes from the user and the milestone rather than from the model:
 * a badge has to look like *this* person's badge, and a 1B model asked for a
 * colour answers with its favourite one (everything came back gold). Deriving it
 * means the same user always gets the same colour for a milestone, two users do
 * not share one, and the model is told which colour to design around.
 *
 * The palette is deliberately dark and saturated so white text on it is legible.
 */
object BadgePalette {

    private const val USER_WEIGHT = 31
    private const val MILESTONE_WEIGHT = 7

    private val COLORS = listOf(
        "#C2410C", "#1D4ED8", "#047857", "#7E22CE",
        "#B91C1C", "#0F766E", "#A16207", "#4338CA"
    )

    fun forBadge(userId: Int, streakDays: Int): String =
        COLORS[Math.floorMod(userId * USER_WEIGHT + streakDays * MILESTONE_WEIGHT, COLORS.size)]

    // perceptual weights (ITU-R BT.601) and the point where dark text wins
    private const val RED_WEIGHT = 299
    private const val GREEN_WEIGHT = 587
    private const val BLUE_WEIGHT = 114
    private const val WEIGHT_SCALE = 1000
    private const val LIGHT_BACKGROUND_THRESHOLD = 150
    private const val HEX_RADIX = 16
    private const val HEX_PAIR_LENGTH = 2
    private const val RED_START = 0
    private const val GREEN_START = 2
    private const val BLUE_START = 4

    /** A legible foreground for the given background. */
    fun textColorOn(background: String): String {
        val rgb = background.removePrefix("#")
        val red = rgb.substring(RED_START, RED_START + HEX_PAIR_LENGTH).toInt(HEX_RADIX)
        val green = rgb.substring(GREEN_START, GREEN_START + HEX_PAIR_LENGTH).toInt(HEX_RADIX)
        val blue = rgb.substring(BLUE_START, BLUE_START + HEX_PAIR_LENGTH).toInt(HEX_RADIX)
        val brightness = (red * RED_WEIGHT + green * GREEN_WEIGHT + blue * BLUE_WEIGHT) / WEIGHT_SCALE
        return if (brightness > LIGHT_BACKGROUND_THRESHOLD) DARK_TEXT else LIGHT_TEXT
    }

    private const val DARK_TEXT = "#111111"
    private const val LIGHT_TEXT = "#FFFFFF"
}

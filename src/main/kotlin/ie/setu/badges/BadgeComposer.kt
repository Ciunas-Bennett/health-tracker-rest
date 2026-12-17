package ie.setu.badges

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.util.Locale

private const val SVG_NAMESPACE = "http://www.w3.org/2000/svg"
private const val VIEWBOX = "0 0 100 100"
private const val EMPTY_SVG = "<svg xmlns='$SVG_NAMESPACE' viewBox='$VIEWBOX' width='100' height='100'/>"

// where the model's emblem sits: a clipped square, above the name plate
private const val ART_SIZE = 58.0
private const val ART_OFFSET_X = 21.0
private const val ART_OFFSET_Y = 14.0

// the frame
private const val CENTER = 50.0
private const val CENTER_ATTRIBUTE = "50"
private const val FRAME_RADIUS = 43.0
private const val FRAME_STROKE = 3.0
private const val INNER_DISC_RADIUS = 29.0
private const val INNER_DISC_OPACITY = 0.22
private const val HEXAGON_SIDES = 6
private const val ROSETTE_POINTS = 12
private const val FULL_TURN_DEGREES = 360.0
private const val START_ANGLE_DEGREES = -90.0
private const val SHIELD_PATH = "M50,7 L87,21 L87,56 Q87,83 50,93 Q13,83 13,56 L13,21 Z"

// one mark per streak day, around the top rim
private const val MAX_DAY_MARKS = 20
private const val DAY_MARK_RADIUS = 1.3
private const val DAY_MARK_RING = 47.0
private const val MARK_ARC_START = 200.0
private const val MARK_ARC_END = 340.0

// the name plate
private const val RIBBON_X = 5.0
private const val RIBBON_Y = 73.0
private const val RIBBON_WIDTH = 90.0
private const val RIBBON_HEIGHT = 19.0
private const val RIBBON_RADIUS = 4.0
private const val NAME_BASELINE = 81.0
private const val NAME_FONT = 8.0
private const val CAPTION_BASELINE = 88.0
private const val CAPTION_FONT = 5.2
private const val MAX_NAME_LENGTH = 18
private const val SERIAL_FORMAT = "No. %04d"

// attributes the model may set on its root that the emblem inherits
private val INHERITED_ATTRIBUTES = listOf(
    "fill", "stroke", "stroke-width", "opacity",
    "font-family", "font-size", "font-weight", "text-anchor"
)

// the seed: which frame family a badge gets
private const val USER_WEIGHT = 31
private const val MILESTONE_WEIGHT = 7

/** The frame family, chosen from the user and milestone so it varies per badge. */
enum class BadgeFrame { MEDALLION, HEXAGON, ROSETTE, SHIELD }

/** Everything the composition needs that must not depend on the model. */
data class BadgeDesign(
    val userId: Int,
    val name: String,
    val streakDays: Int,
    val palette: String,
    val minted: String
) {
    val tier: BadgeTier get() = BadgeTier.forStreak(streakDays)

    val frame: BadgeFrame
        get() = BadgeFrame.entries[
            Math.floorMod(userId * USER_WEIGHT + streakDays * MILESTONE_WEIGHT, BadgeFrame.entries.size)
        ]
}

/**
 * Puts a model's emblem into a badge.
 *
 * The division of labour is deliberate. A 1B model cannot be relied on to draw
 * a legible name, a consistent tier or a distinct frame - measured, see the
 * README - so it draws only the centre, and everything that has to be right is
 * composed here: the frame family (chosen from the user and milestone), the
 * tier metal, one mark per streak day, the name plate and a serial. Two users
 * therefore cannot receive the same badge, whatever the model returns.
 */
object BadgeComposer {

    fun compose(artwork: String, design: BadgeDesign): String? =
        artworkRootOf(artwork)?.let { artworkRoot -> buildBadge(artworkRoot, design) }

    private fun artworkRootOf(artwork: String): Element? =
        SvgSanitiser.sanitise(artwork)?.let { XmlDocuments.parse(it)?.documentElement }

    private fun buildBadge(artworkRoot: Element, design: BadgeDesign): String? =
        XmlDocuments.parse(EMPTY_SVG)?.documentElement?.let { root ->
            val document = root.ownerDocument
            root.appendChild(backdrop(document, design))
        // a tinted disc behind the emblem keeps dark model artwork readable on
        // a dark palette without dictating the emblem's own colours
        root.appendChild(
            element(
                document, "circle",
                listOf(
                    "cx" to CENTER_ATTRIBUTE,
                    "cy" to CENTER_ATTRIBUTE,
                    "r" to Geometry.format(INNER_DISC_RADIUS),
                    "fill" to design.tier.metal,
                    "opacity" to Geometry.format(INNER_DISC_OPACITY)
                )
            )
        )
            root.appendChild(artworkGroup(document, artworkRoot))
            root.appendChild(dayMarks(document, design))
            root.appendChild(namePlate(document, design))
            XmlDocuments.serialise(root)
        }

    private fun backdrop(document: Document, design: BadgeDesign): Element {
        val outline = listOf(
            "fill" to design.palette,
            "stroke" to design.tier.metal,
            "stroke-width" to Geometry.format(FRAME_STROKE)
        )
        return when (design.frame) {
            BadgeFrame.MEDALLION -> element(
                document, "circle",
                outline + listOf(
                    "cx" to CENTER_ATTRIBUTE,
                    "cy" to CENTER_ATTRIBUTE,
                    "r" to Geometry.format(FRAME_RADIUS)
                )
            )
            BadgeFrame.HEXAGON -> element(
                document, "polygon", outline + ("points" to Geometry.polygon(FRAME_RADIUS, HEXAGON_SIDES))
            )
            BadgeFrame.ROSETTE -> element(
                document, "polygon", outline + ("points" to Geometry.rosette(FRAME_RADIUS))
            )
            BadgeFrame.SHIELD -> element(document, "path", outline + ("d" to SHIELD_PATH))
        }
    }

    /**
     * The model's own shapes, placed in their own viewport inside the badge.
     *
     * A nested `<svg>` rather than a scaled group: it clips whatever the model
     * draws, so an oversized shape cannot escape the frame or cover the name
     * plate, and honouring the artwork's own viewBox keeps the scaling right
     * even when the model does not draw on a 100-unit canvas.
     */
    private fun artworkGroup(document: Document, artworkRoot: Element): Element {
        val viewBox = artworkRoot.getAttribute("viewBox").takeIf { it.isNotBlank() } ?: VIEWBOX
        val port = document.createElementNS(SVG_NAMESPACE, "svg")
        port.setAttribute("x", Geometry.format(ART_OFFSET_X))
        port.setAttribute("y", Geometry.format(ART_OFFSET_Y))
        port.setAttribute("width", Geometry.format(ART_SIZE))
        port.setAttribute("height", Geometry.format(ART_SIZE))
        port.setAttribute("viewBox", viewBox)
        port.setAttribute("preserveAspectRatio", "xMidYMid meet")
        INHERITED_ATTRIBUTES.forEach { name ->
            artworkRoot.getAttribute(name).takeIf { it.isNotBlank() }?.let { port.setAttribute(name, it) }
        }
        val children = artworkRoot.childNodes
        for (index in 0 until children.length) {
            port.appendChild(document.importNode(children.item(index), true))
        }
        return port
    }

    private fun dayMarks(document: Document, design: BadgeDesign): Element {
        val group = element(document, "g", listOf("fill" to design.tier.metal))
        val marks = design.streakDays.coerceAtMost(MAX_DAY_MARKS)
        val step = if (marks > 1) (MARK_ARC_END - MARK_ARC_START) / (marks - 1) else 0.0
        repeat(marks) { index ->
            val radians = Math.toRadians(MARK_ARC_START + step * index)
            group.appendChild(
                element(
                    document, "circle",
                    listOf(
                        "cx" to Geometry.format(CENTER + DAY_MARK_RING * Math.cos(radians)),
                        "cy" to Geometry.format(CENTER + DAY_MARK_RING * Math.sin(radians)),
                        "r" to Geometry.format(DAY_MARK_RADIUS)
                    )
                )
            )
        }
        return group
    }

    private fun namePlate(document: Document, design: BadgeDesign): Element {
        val metal = design.tier.metal
        val ink = BadgePalette.textColorOn(metal)
        val group = element(document, "g", emptyList())
        group.appendChild(
            element(
                document, "rect",
                listOf(
                    "x" to Geometry.format(RIBBON_X),
                    "y" to Geometry.format(RIBBON_Y),
                    "width" to Geometry.format(RIBBON_WIDTH),
                    "height" to Geometry.format(RIBBON_HEIGHT),
                    "rx" to Geometry.format(RIBBON_RADIUS),
                    "fill" to metal
                )
            )
        )
        group.appendChild(
            label(document, NAME_STYLE, ink, design.name.trim().take(MAX_NAME_LENGTH))
        )
        group.appendChild(label(document, CAPTION_STYLE, ink, caption(design)))
        return group
    }

    /**
     * The plate carries the name and the serial; the tier is already visible in
     * the frame and the streak length in the day marks and on the card, so the
     * caption stays short enough to remain legible at the size the page renders.
     */
    private fun caption(design: BadgeDesign): String =
        "${String.format(Locale.ROOT, SERIAL_FORMAT, design.userId)} · ${design.minted}"

    private fun label(document: Document, style: LabelStyle, ink: String, value: String): Element {
        val text = element(
            document, "text",
            listOf(
                "x" to CENTER_ATTRIBUTE,
                "y" to Geometry.format(style.baseline),
                "font-size" to Geometry.format(style.fontSize),
                "text-anchor" to "middle",
                "font-family" to "Helvetica, Arial, sans-serif",
                "font-weight" to style.weight,
                "fill" to ink
            )
        )
        text.textContent = value
        return text
    }

    private fun element(document: Document, name: String, attributes: List<Pair<String, String>>): Element {
        val element = document.createElementNS(SVG_NAMESPACE, name)
        attributes.forEach { (key, value) -> element.setAttribute(key, value) }
        return element
    }

    private val NAME_STYLE = LabelStyle(NAME_BASELINE, NAME_FONT, "bold")
    private val CAPTION_STYLE = LabelStyle(CAPTION_BASELINE, CAPTION_FONT, "normal")
}

/** Where a label sits on the plate. */
private data class LabelStyle(val baseline: Double, val fontSize: Double, val weight: String)

/** Circle geometry, kept apart from the document assembly. */
private object Geometry {

    private const val ROSETTE_INNER_RATIO = 0.86

    fun polygon(radius: Double, sides: Int): String =
        (0 until sides).joinToString(" ") { index ->
            val radians = Math.toRadians(START_ANGLE_DEGREES + FULL_TURN_DEGREES / sides * index)
            point(radius, radians)
        }

    fun rosette(radius: Double): String =
        (0 until ROSETTE_POINTS * 2).joinToString(" ") { index ->
            val radians = Math.toRadians(
                START_ANGLE_DEGREES + FULL_TURN_DEGREES / (ROSETTE_POINTS * 2) * index
            )
            val ring = if (index % 2 == 0) radius else radius * ROSETTE_INNER_RATIO
            point(ring, radians)
        }

    private fun point(radius: Double, radians: Double): String =
        "${format(CENTER + radius * Math.cos(radians))},${format(CENTER + radius * Math.sin(radians))}"

    fun format(value: Double): String = String.format(Locale.ROOT, "%.1f", value)
}

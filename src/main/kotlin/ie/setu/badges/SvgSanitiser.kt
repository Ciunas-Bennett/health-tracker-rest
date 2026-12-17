package ie.setu.badges

import io.github.oshai.kotlinlogging.KotlinLogging
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Badge images are produced by a language model, so they are untrusted input:
 * a generated `<script>` or `onload=` would run in the browser of anyone who
 * opens the badges page.
 *
 * Only an allow-list of SVG elements and attributes survives. Everything else
 * is removed - every `on*` handler, `<script>`, `<foreignObject>`, comments and
 * processing instructions and any doctype, which is refused before parsing. A
 * string that is not a usable SVG is rejected outright, so the caller can fall
 * back to the template.
 */
private val logger = KotlinLogging.logger {}

object SvgSanitiser {

    private const val MAX_LENGTH = 4000
    private const val ROOT = "svg"


    private val ALLOWED_ELEMENTS = setOf(
        ROOT, "g", "circle", "rect", "polygon", "path", "text", "defs", "linearGradient", "stop"
    )

    private val ALLOWED_ATTRIBUTES = setOf(
        "xmlns", "viewBox", "width", "height", "cx", "cy", "r", "x", "y", "rx", "ry",
        "points", "d", "fill", "stroke", "stroke-width", "transform", "offset",
        "stop-color", "stop-opacity", "opacity", "font-size", "font-family", "text-anchor",
        "font-weight", "id"
    )

    private val GRAPHICS_ELEMENTS = setOf("circle", "rect", "polygon", "path", "text")

    /** Gradient and clip references (`url(#id)`) only work while the id survives. */
    private val ID_PATTERN = Regex("[A-Za-z_][A-Za-z0-9_-]{0,40}")

    /** @return the sanitised SVG markup, or null when the input is not a usable SVG. */
    fun sanitise(raw: String): String? {
        val candidate = raw.trim()
        val parseable = candidate.startsWith("<$ROOT") && candidate.length <= MAX_LENGTH
        val document = if (parseable) parse(candidate) else null
        val root = document?.documentElement
            ?.takeIf { it.tagName == ROOT || it.localName == ROOT }
            ?: return null
        stripAttributes(root)
        sanitiseChildren(root)
        return if (hasGraphicalContent(root)) serialise(root) else null
    }

    private fun sanitiseChildren(parent: Element) {
        val children = (0 until parent.childNodes.length).map { parent.childNodes.item(it) }
        children.forEach { child ->
            when {
                child is Element && (child.tagName in ALLOWED_ELEMENTS || child.localName in ALLOWED_ELEMENTS) -> {
                    stripAttributes(child)
                    sanitiseChildren(child)
                }
                child.nodeType == Node.TEXT_NODE -> Unit // text is escaped when serialised
                else -> parent.removeChild(child)
            }
        }
    }

    /**
     * A badge has to draw something: a blank `<svg> </svg>` has child nodes and
     * a `<defs>` tree has elements, but neither is artwork.
     */
    private fun hasGraphicalContent(root: Element): Boolean =
        GRAPHICS_ELEMENTS.any { root.getElementsByTagName(it).length > 0 }

    private fun stripAttributes(element: Element) {
        val attributes = element.attributes
        val names = (0 until attributes.length).map { attributes.item(it).nodeName }
        names.filterNot { it in ALLOWED_ATTRIBUTES }.forEach(element::removeAttribute)
        element.getAttributeNode("id")
            ?.takeIf { !ID_PATTERN.matches(it.value) }
            ?.let { element.removeAttribute("id") }
    }

    private fun parse(raw: String): Document? = XmlDocuments.parse(raw)?.also {
        if (it.documentElement == null) logger.debug { "Rejected markup without a root element" }
    }

    private fun serialise(root: Element): String = XmlDocuments.serialise(root)
}

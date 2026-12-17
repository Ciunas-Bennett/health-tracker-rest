package ie.setu.badges

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The guarantee behind "every badge is the owner's": the model supplies only the
 * centre, and the frame, tier metal, day marks, name plate and serial are
 * composed here. These tests are what make that claim checkable rather than
 * hopeful.
 */
class BadgeComposerTest {

    private fun design(userId: Int = 4, name: String = "Ciunas", streakDays: Int = 3) = BadgeDesign(
        userId = userId,
        name = name,
        streakDays = streakDays,
        palette = BadgePalette.forBadge(userId, streakDays),
        minted = "DEC 2026"
    )

    private fun parsed(svg: String) = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }
        .newDocumentBuilder()
        .parse(svg.byteInputStream())

    @Test
    fun `the composed badge carries the owner, the serial and the tier on its plate`() {
        val svg = BadgeComposer.compose(TemplateBadge.SVG, design())

        assertNotNull(svg)
        assertTrue(svg!!.contains("Ciunas"))
        assertTrue(svg.contains("No. 0004"))
        assertTrue(svg.contains("DEC 2026"))
        assertEquals("svg", parsed(svg).documentElement.localName)
    }

    @Test
    fun `the model's own shapes are kept inside the composition`() {
        val svg = BadgeComposer.compose(TemplateBadge.SVG, design())!!

        assertTrue(svg.contains("polygon"), "the emblem itself must survive")
    }

    @Test
    fun `there is one mark per streak day, capped so a long streak cannot flood the rim`() {
        val threeDays = BadgeComposer.compose(TemplateBadge.SVG, design(streakDays = 3))!!
        val thirtyDays = BadgeComposer.compose(TemplateBadge.SVG, design(streakDays = 30))!!

        assertEquals(3, occurrencesOfDayMark(threeDays))
        assertEquals(20, occurrencesOfDayMark(thirtyDays))
    }

    @Test
    fun `the frame follows the user and the milestone, so two owners never share one`() {
        val frames = (1..6).map { BadgeDesign(it, "User$it", 3, "#123456", "DEC 2026").frame }

        assertTrue(frames.toSet().size > 1, "the frame family has to vary between users")
        val first = BadgeComposer.compose(TemplateBadge.SVG, design(userId = 4))!!
        val second = BadgeComposer.compose(TemplateBadge.SVG, design(userId = 5))!!
        assertFalse(first == second, "two users at the same milestone must not get the same badge")
    }

    @Test
    fun `the milestone metal changes with the tier`() {
        val bronze = BadgeComposer.compose(TemplateBadge.SVG, design(streakDays = 3))!!
        val gold = BadgeComposer.compose(TemplateBadge.SVG, design(streakDays = 7))!!

        assertTrue(bronze.contains(BadgeTier.BRONZE.metal))
        assertFalse(bronze.contains(BadgeTier.GOLD.metal), "a 3-day badge is not gold")
        assertTrue(gold.contains(BadgeTier.GOLD.metal))
    }

    @Test
    fun `artwork that is not an svg is refused rather than framed`() {
        assertNull(BadgeComposer.compose("not an svg", design()))
    }

    private fun occurrencesOfDayMark(svg: String): Int =
        Regex("r=\"1\\.3\"").findAll(svg).count()
}

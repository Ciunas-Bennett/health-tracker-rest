package ie.setu.badges

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The palette is the deterministic half of "this badge is mine". */
class BadgePaletteTest {

    @Test
    fun `the same user and milestone always get the same colour`() {
        val first = BadgePalette.forBadge(4, 3)
        val second = BadgePalette.forBadge(4, 3)

        assertEquals(first, second)
        assertTrue(first.matches(Regex("^#[0-9A-F]{6}$")))
    }

    @Test
    fun `different users at the same milestone do not share a colour`() {
        val colours = (1..8).map { BadgePalette.forBadge(it, 3) }

        assertTrue(colours.toSet().size > 1, "the palette has to distinguish users")
        assertNotEquals(BadgePalette.forBadge(4, 3), BadgePalette.forBadge(5, 3))
    }

    @Test
    fun `text colour is chosen for contrast`() {
        assertEquals("#FFFFFF", BadgePalette.textColorOn("#1D4ED8"), "dark background takes light text")
        assertEquals("#111111", BadgePalette.textColorOn("#E5E4E2"), "light background takes dark text")
    }
}

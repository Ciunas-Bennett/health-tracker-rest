package ie.setu.badges

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The badge image is model output, so it is untrusted: these tests are the
 * security boundary between a prompt and someone's browser.
 */
class SvgSanitiserTest {

    private val validBadge = "<svg viewBox='0 0 100 100' width='100' height='100' " +
        "xmlns='http://www.w3.org/2000/svg'><circle cx='50' cy='50' r='45' fill='#FFD700'/>" +
        "<text x='50' y='50' font-size='12'>3</text></svg>"

    @Test
    fun `a plain badge is kept, including its shapes and text`() {
        val cleaned = SvgSanitiser.sanitise(validBadge)

        assertNotNull(cleaned)
        assertTrue(cleaned!!.contains("circle"))
        assertTrue(cleaned.contains("text"))
        assertTrue(cleaned.contains("3"))
    }

    @Test
    fun `a script element is removed with its content`() {
        val hostile = validBadge.replace("</svg>", "<script>alert('xss')</script></svg>")

        val cleaned = SvgSanitiser.sanitise(hostile)

        assertNotNull(cleaned)
        assertFalse(cleaned!!.contains("script"), "the script element must not survive")
        assertFalse(cleaned.contains("alert"), "its content must not survive either")
        assertTrue(cleaned.contains("circle"), "the rest of the badge is still usable")
    }

    @Test
    fun `event handler attributes are removed`() {
        val hostile = validBadge.replace("<circle ", "<circle onload='alert(1)' onclick='alert(2)' ")

        val cleaned = SvgSanitiser.sanitise(hostile)

        assertNotNull(cleaned)
        assertFalse(cleaned!!.contains("onload"))
        assertFalse(cleaned.contains("onclick"))
        assertTrue(cleaned.contains("cx='50'") || cleaned.contains("cx=\"50\""), "real geometry is kept")
    }

    @Test
    fun `foreignObject and other unlisted elements are removed`() {
        val hostile = validBadge.replace(
            "</svg>",
            "<foreignObject><body xmlns='http://www.w3.org/1999/xhtml'>hi</body></foreignObject></svg>"
        )

        val cleaned = SvgSanitiser.sanitise(hostile)

        assertNotNull(cleaned)
        assertFalse(cleaned!!.contains("foreignObject"))
        assertFalse(cleaned.contains("body"))
    }

    @Test
    fun `gradient ids survive so url references still resolve`() {
        val gradient = "<svg viewBox='0 0 10 10'><defs><linearGradient id='g1'><stop offset='0' " +
            "stop-color='#FFD700'/></linearGradient></defs><circle cx='5' cy='5' r='4' fill='url(#g1)'/></svg>"

        val cleaned = SvgSanitiser.sanitise(gradient)

        assertNotNull(cleaned)
        assertTrue(cleaned!!.contains("id=\"g1\"") || cleaned.contains("id='g1'"))
        assertTrue(cleaned.contains("linearGradient"))
        assertTrue(cleaned.contains("url(#g1)"))
    }

    @Test
    fun `an id that is not a plain identifier is dropped`() {
        val hostile = "<svg viewBox='0 0 10 10'><circle id='x onload=alert(1)' cx='5' cy='5' r='4'/></svg>"

        val cleaned = SvgSanitiser.sanitise(hostile)

        assertNotNull(cleaned)
        assertFalse(cleaned!!.contains("onload"))
    }

    @Test
    fun `a doctype is refused before it is parsed`() {
        val withDoctype = "<?xml version='1.0'?><!DOCTYPE svg [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]>" +
            "<svg xmlns='http://www.w3.org/2000/svg'><text>&xxe;</text></svg>"

        assertNull(SvgSanitiser.sanitise(withDoctype))
    }

    @Test
    fun `something that is not an svg is rejected`() {
        assertNull(SvgSanitiser.sanitise("<div>not a badge</div>"))
        assertNull(SvgSanitiser.sanitise("https://example.com/badge.svg"))
        assertNull(SvgSanitiser.sanitise("<svg><broken</svg>"))
    }

    @Test
    fun `an empty or oversized document is rejected`() {
        assertNull(SvgSanitiser.sanitise("<svg></svg>"))
        assertNull(SvgSanitiser.sanitise("<svg>   </svg>"), "whitespace is not artwork")

        val oversized = "<svg>" + "<g></g>".repeat(1000) + "</svg>"
        assertNull(SvgSanitiser.sanitise(oversized))
    }
}

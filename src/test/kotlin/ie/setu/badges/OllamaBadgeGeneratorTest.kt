package ie.setu.badges

import com.sun.net.httpserver.HttpServer
import ie.setu.utils.jsonObjectMapper
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.time.Duration

/**
 * The Ollama client against a stub HTTP server: the wire format, the error
 * handling and the fallback signalling are all testable without a model, and a
 * real model in a unit test would be slow and non-deterministic.
 */
class OllamaBadgeGeneratorTest {

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private var receivedBody = ""

    private val validAnswer = """
        {"title":"Golden Runner","description":"Ten days in a row!","color":"#FFD700",
         "svg":"<svg viewBox='0 0 10 10'><circle cx='5' cy='5' r='4'/></svg>"}
    """.trimIndent()

    @AfterEach
    fun stopServer() {
        server.stop(0)
    }

    /** The wire format: the model's answer is a JSON *string* in the response field. */
    private fun wrapper(innerJson: String): String =
        jsonObjectMapper().createObjectNode().put("response", innerJson).toString()

    private fun startServer(status: Int, body: String, contentType: String = "application/json"): String {
        server.createContext("/api/generate") { exchange ->
            receivedBody = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val bytes = body.toByteArray()
            exchange.responseHeaders.add("Content-Type", contentType)
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        return "http://127.0.0.1:${server.address.port}"
    }

    private fun generator(url: String) =
        OllamaBadgeGenerator(url, "qwen2.5:1.5b", Duration.ofSeconds(5))

    private fun request(streakDays: Int = 5) = BadgeRequest(
        name = "Ciunas",
        streakDays = streakDays,
        color = "#1D4ED8",
        metal = "#B87333",
        tier = "BRONZE"
    )

    @Test
    fun `a well-formed answer is unwrapped and parsed`() {
        val url = startServer(200, wrapper(validAnswer))

        val badge = generator(url).generate(request(10))

        assertNotNull(badge)
        assertEquals("Golden Runner", badge!!.title)
        assertEquals("Ten days in a row!", badge.description)
        assertEquals("#FFD700", badge.color)
        assertTrue(badge.svg.startsWith("<svg"))
    }

    @Test
    fun `the request asks for json, without streaming, for the requested streak`() {
        val url = startServer(200, wrapper(validAnswer))

        generator(url).generate(request())

        assertTrue(receivedBody.contains("\"format\":\"json\""))
        assertTrue(receivedBody.contains("\"stream\":false"))
        assertTrue(receivedBody.contains("Ciunas"), "the prompt names the owner")
        assertTrue(receivedBody.contains("5 consecutive days"))
        assertTrue(receivedBody.contains("#1D4ED8"), "the prompt carries the owner's palette")
        assertTrue(receivedBody.contains("BRONZE"), "the prompt carries the tier")
        assertTrue(receivedBody.contains("monogram"), "the prompt asks for something personal")
        assertTrue(receivedBody.contains("qwen2.5:1.5b"))
        assertTrue(receivedBody.contains("<svg"), "the prompt carries a worked example")
    }

    @Test
    fun `a server error reports failure so the template is used`() {
        val url = startServer(500, "boom")

        assertNull(generator(url).generate(request(3)))
    }

    @Test
    fun `an answer without the response wrapper reports failure`() {
        val url = startServer(200, validAnswer)

        assertNull(generator(url).generate(request(3)))
    }

    @Test
    fun `an answer missing a field reports failure`() {
        val incomplete = """{"title":"x","color":"#FFFFFF"}"""
        val url = startServer(200, wrapper(incomplete))

        assertNull(generator(url).generate(request(3)))
    }

    @Test
    fun `an answer that is not json reports failure`() {
        val url = startServer(200, wrapper("not json at all"))

        assertNull(generator(url).generate(request(3)))
    }

    @Test
    fun `an unreachable server reports failure instead of throwing`() {
        val deadPort = ServerSocket(0).use { it.localPort }

        assertNull(generator("http://127.0.0.1:$deadPort").generate(request(3)))
    }
}

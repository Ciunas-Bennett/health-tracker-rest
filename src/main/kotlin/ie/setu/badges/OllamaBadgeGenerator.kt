package ie.setu.badges

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.JsonNode
import ie.setu.config.ollamaModelFrom
import ie.setu.config.ollamaUrlFrom
import ie.setu.utils.jsonObjectMapper
import io.github.oshai.kotlinlogging.KotlinLogging
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

private const val HTTP_OK = 200
private const val TIMEOUT_SECONDS = 90L
private const val NUM_THREADS = 2
private const val NUM_PREDICT = 400
private const val TEMPERATURE = 0.7
private const val TITLE = "title"
private const val DESCRIPTION = "description"
private const val COLOR = "color"
private const val SVG = "svg"
private val FIELDS = listOf(TITLE, DESCRIPTION, COLOR, SVG)

private val logger = KotlinLogging.logger {}

/**
 * Asks a local Ollama instance for a badge.
 *
 * Every failure mode reports null instead of throwing - unreachable, slow,
 * a non-200 answer, or a body that is not the documented JSON - because the
 * caller has a template to fall back to. The request is bounded by an explicit
 * timeout and a token limit so a runaway generation cannot hang a thread
 * forever.
 */
class OllamaBadgeGenerator(
    private val baseUrl: String,
    private val model: String,
    private val timeout: Duration = Duration.ofSeconds(TIMEOUT_SECONDS)
) : BadgeGenerator {

    private val client = HttpClient.newBuilder().connectTimeout(timeout).build()

    /**
     * The exchange is bounded as a whole. HttpRequest.timeout alone only covers
     * the wait for the response headers, so a model that sends 200 and then
     * stalls mid-body would hold this worker thread forever; the future's
     * timeout covers the body too.
     */
    override fun generate(request: BadgeRequest): GeneratedBadge? {
        val exchange = try {
            client.sendAsync(request(request), HttpResponse.BodyHandlers.ofString())
        } catch (e: IllegalArgumentException) {
            logger.warn(e) { "OLLAMA_URL is not a valid URL; the template badge will be used" }
            return null
        }
        return try {
            val response = exchange.get(timeout.toMillis(), TimeUnit.MILLISECONDS)
            if (response.statusCode() == HTTP_OK) parse(response.body()) else logAndSkip(response.statusCode())
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            exchange.cancel(true)
            logger.warn(e) { "Badge generation was interrupted" }
            null
        } catch (e: TimeoutException) {
            // cancel as well: abandoning the future without it leaves the
            // exchange (and its connection) running in the background
            exchange.cancel(true)
            logger.warn(e) { "Ollama did not answer within $timeout; the template badge will be used" }
            null
        } catch (e: ExecutionException) {
            logger.warn(e.cause ?: e) { "Ollama is unreachable; the template badge will be used" }
            null
        }
    }

    private fun request(badge: BadgeRequest): HttpRequest {
        val payload = jsonObjectMapper().createObjectNode().apply {
            put("model", model)
            put("prompt", BadgePrompt.forRequest(badge))
            put("stream", false)
            put("format", "json")
            putObject("options").apply {
                put("num_thread", NUM_THREADS)
                put("num_predict", NUM_PREDICT)
                put("temperature", TEMPERATURE)
            }
        }
        return HttpRequest.newBuilder(URI.create("$baseUrl/api/generate"))
            .timeout(timeout)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
            .build()
    }

    /** Ollama wraps the model's answer as a JSON string in the `response` field. */
    private fun parse(body: String): GeneratedBadge? =
        readTree(body)?.get("response")?.asText()?.let(::badgeFrom)

    private fun badgeFrom(json: String): GeneratedBadge? {
        val fields = readTree(json)?.let { node -> FIELDS.map { node.get(it)?.asText() } }
        val values = fields?.filterNotNull()?.takeIf { it.size == FIELDS.size } ?: return null
        val byName = FIELDS.zip(values).toMap()
        return GeneratedBadge(
            title = byName.getValue(TITLE),
            description = byName.getValue(DESCRIPTION),
            color = byName.getValue(COLOR),
            svg = byName.getValue(SVG)
        )
    }

    private fun readTree(json: String): JsonNode? = try {
        jsonObjectMapper().readTree(json)
    } catch (e: JsonProcessingException) {
        logger.warn(e) { "The model answered something that is not JSON" }
        null
    }

    private fun logAndSkip(status: Int): GeneratedBadge? {
        logger.warn { "Ollama answered $status for a badge request; the template will be used" }
        return null
    }

    companion object {
        /** Built from OLLAMA_URL and OLLAMA_MODEL, with local-development defaults. */
        fun fromEnvironment() = OllamaBadgeGenerator(
            baseUrl = ollamaUrlFrom(System.getenv("OLLAMA_URL")),
            model = ollamaModelFrom(System.getenv("OLLAMA_MODEL"))
        )
    }
}

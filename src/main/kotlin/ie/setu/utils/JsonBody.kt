package ie.setu.utils

import com.fasterxml.jackson.core.JacksonException
import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.http.Context
import io.javalin.http.HttpStatus

@PublishedApi
internal val logger = KotlinLogging.logger {}

/**
 * Parses the JSON body, answering 400 on malformed input or a JSON null
 * body. Shared by every controller that reads a request body.
 */
inline fun <reified T : Any> Context.parseJsonBody(): T? {
    if (body().trim() == "null") {
        // a JSON null body deserializes to null instead of throwing
        status(HttpStatus.BAD_REQUEST).json(mapOf("message" to "Invalid request body"))
        return null
    }
    return try {
        jsonToObject<T>(body())
    } catch (e: JacksonException) {
        logger.debug(e) { "Rejecting a malformed request body" }
        status(HttpStatus.BAD_REQUEST).json(mapOf("message" to "Invalid request body"))
        null
    }
}

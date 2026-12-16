package ie.setu.config

import io.github.oshai.kotlinlogging.KotlinLogging
import java.util.UUID

private const val DEFAULT_PORT = 8080
private const val DEFAULT_WEB_ORIGIN = "http://localhost:5173"
private const val DEFAULT_OLLAMA_URL = "http://localhost:11434"
private const val DEFAULT_OLLAMA_MODEL = "qwen2.5:1.5b"
private const val LOCAL_DATABASE_URL = "jdbc:h2:mem:test;DB_CLOSE_DELAY=-1"
private const val LOCAL_DATABASE_DRIVER = "org.h2.Driver"
private const val POSTGRES_DRIVER = "org.postgresql.Driver"

private val logger = KotlinLogging.logger {}

/**
 * The port the service listens on.
 *
 * The platform assigns PORT inside a container; 8080 is the local default.
 * An unparsable value fails fast rather than silently moving the service.
 */
fun portFrom(rawPort: String?): Int =
    if (rawPort != null) Integer.parseInt(rawPort) else DEFAULT_PORT

/**
 * The token-signing secret. In production it comes from JWT_SECRET (at least
 * 32 characters). Without it a random secret is generated per start, so every
 * token is invalidated on restart - acceptable for development only.
 */
fun jwtSecretFrom(rawSecret: String?): String {
    if (rawSecret != null) {
        return rawSecret
    }
    logger.warn { "JWT_SECRET not set - using a random development secret; tokens are invalidated on restart" }
    return UUID.randomUUID().toString() + UUID.randomUUID()
}

/**
 * The web origins allowed by CORS, from a comma-separated WEB_ORIGIN value
 * such as "https://ciunas-bennett.github.io,http://localhost:5173".
 *
 * Blank entries are dropped (a trailing comma is a common slip when the value
 * is set by hand) and an empty or blank value falls back to the Vite dev
 * server origin rather than refusing every cross-origin request.
 */
fun webOriginsFrom(rawOrigins: String?): List<String> {
    val origins = rawOrigins
        ?.split(",")
        ?.map(String::trim)
        ?.filter(String::isNotEmpty)
        ?: emptyList()
    return origins.ifEmpty { listOf(DEFAULT_WEB_ORIGIN) }
}

/** Where the service's data lives: a JDBC URL and the driver that serves it. */
data class DataSourceSpec(val url: String, val driver: String) {
    val isPostgres: Boolean get() = driver == POSTGRES_DRIVER
}

/** True when POSTGRESQL_HOST points at the local development machine. */
fun isLocalDatabaseHost(rawHost: String): Boolean =
    rawHost.substringAfterLast("://") == "localhost"

/**
 * Chooses the database from POSTGRESQL_HOST: localhost means the in-memory H2
 * database used for development, anything else is a Postgres instance. The
 * host may arrive as a bare host name or as a URL, so the scheme is stripped
 * before the JDBC URL is built.
 */
fun dataSourceFor(rawHost: String, port: String, database: String): DataSourceSpec =
    if (isLocalDatabaseHost(rawHost)) {
        DataSourceSpec(url = LOCAL_DATABASE_URL, driver = LOCAL_DATABASE_DRIVER)
    } else {
        DataSourceSpec(
            url = "jdbc:postgresql://${rawHost.substringAfterLast("://")}:$port/$database",
            driver = POSTGRES_DRIVER
        )
    }

/**
 * Where Ollama runs. Local development talks to a local instance; the
 * deployment points this at the in-cluster Service (`http://ollama:11434`).
 */
fun ollamaUrlFrom(rawUrl: String?): String = (rawUrl ?: DEFAULT_OLLAMA_URL).trimEnd('/')

/** The model used to generate badges; the smaller one answers faster but reads worse. */
fun ollamaModelFrom(rawModel: String?): String = rawModel ?: DEFAULT_OLLAMA_MODEL

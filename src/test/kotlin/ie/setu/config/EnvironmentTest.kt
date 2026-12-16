package ie.setu.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The environment parsing behind [ServerConfig] and [DbConfig]: the defaults,
 * the fallbacks and the value handling are the parts that cannot be reached
 * through an HTTP test, so they are covered directly here.
 */
class EnvironmentTest {

    @Test
    fun `port falls back to 8080 when the platform does not assign one`() {
        assertEquals(8080, portFrom(null))
    }

    @Test
    fun `port comes from the assigned value`() {
        assertEquals(7000, portFrom("7000"))
    }

    @Test
    fun `an unparsable port fails fast instead of moving the service silently`() {
        assertThrows(NumberFormatException::class.java) {
            portFrom("eighty-eighty")
        }
    }

    @Test
    fun `the configured JWT secret is used verbatim`() {
        val configured = "a-configured-secret-of-at-least-32-chars"

        assertEquals(configured, jwtSecretFrom(configured))
    }

    @Test
    fun `without a configured secret a different random secret is generated per start`() {
        val first = jwtSecretFrom(null)
        val second = jwtSecretFrom(null)

        assertEquals(72, first.length)
        assertNotEquals(first, second, "a reused development secret would survive restarts")
    }

    @Test
    fun `CORS origins default to the Vite dev server when WEB_ORIGIN is unset`() {
        assertEquals(listOf("http://localhost:5173"), webOriginsFrom(null))
    }

    @Test
    fun `CORS origins are split, trimmed and blank entries dropped`() {
        val raw = " https://ciunas-bennett.github.io , http://localhost:5173, "

        assertEquals(
            listOf("https://ciunas-bennett.github.io", "http://localhost:5173"),
            webOriginsFrom(raw)
        )
    }

    @Test
    fun `a blank WEB_ORIGIN falls back to the dev origin rather than allowing no origin at all`() {
        assertEquals(listOf("http://localhost:5173"), webOriginsFrom("   "))
    }

    @Test
    fun `localhost resolves to the in-memory H2 database`() {
        val dataSource = dataSourceFor("localhost", "5432", "health")

        assertTrue(dataSource.url.startsWith("jdbc:h2:mem:"))
        assertEquals("org.h2.Driver", dataSource.driver)
        assertFalse(dataSource.isPostgres)
        assertTrue(isLocalDatabaseHost("localhost"))
    }

    @Test
    fun `a remote host resolves to postgres and any scheme is stripped from the URL`() {
        val bareHost = dataSourceFor("pg.internal", "5432", "health")
        val hostWithScheme = dataSourceFor("postgresql://pg.internal", "5432", "health")

        assertEquals("jdbc:postgresql://pg.internal:5432/health", bareHost.url)
        assertEquals(bareHost, hostWithScheme, "the injected host may arrive as a URL")
        assertTrue(bareHost.isPostgres)
        assertFalse(isLocalDatabaseHost("postgresql://pg.internal"))
    }
}

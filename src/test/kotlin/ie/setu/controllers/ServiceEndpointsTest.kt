package ie.setu.controllers

import ie.setu.helpers.ServerContainer
import kong.unirest.core.Unirest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The routes that are not part of the CRUD surface: the service landing page
 * that replaced the Javalin-served home page, and the 404 fallback.
 */
class ServiceEndpointsTest {

    private val app = ServerContainer.instance
    private val origin = "http://localhost:" + app.port()

    @Test
    fun `the root route describes the service and links its documentation`() {
        val response = Unirest.get(origin + "/").asJson()

        assertEquals(200, response.status)
        val body = response.body.`object`
        assertEquals("Health Tracker API", body.getString("service"))
        val documentation = body.getJSONObject("documentation")
        assertEquals("/swagger", documentation.getString("swagger"))
        assertEquals("/redoc", documentation.getString("redoc"))
        assertEquals("/openapi", documentation.getString("openapi"))
    }

    @Test
    fun `an unknown path answers 404 without demanding a token`() {
        val response = Unirest.get(origin + "/no/such/route").asString()

        assertEquals(404, response.status)
        assertTrue(response.body.contains("Not Found"), "the fallback carries a readable message")
    }
}

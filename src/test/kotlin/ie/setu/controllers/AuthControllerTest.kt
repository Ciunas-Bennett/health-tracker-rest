package ie.setu.controllers

import ie.setu.domain.User
import ie.setu.domain.db.Activities
import ie.setu.domain.db.Badges
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import ie.setu.domain.repository.UserDAO
import ie.setu.helpers.AuthApi
import ie.setu.helpers.ServerContainer
import ie.setu.helpers.VALID_NAME
import ie.setu.helpers.VALID_PASSWORD
import ie.setu.utils.jsonToObject
import kong.unirest.core.Unirest
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.atomic.AtomicInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthControllerTest {

    private val app = ServerContainer.instance
    private val origin = "http://localhost:" + app.port()

    companion object {
        private val userCounter = AtomicInteger()

        @BeforeAll
        @JvmStatic
        fun setupInMemoryDatabase() {
            Database.connect(
                url = "jdbc:h2:mem:test;DB_CLOSE_DELAY=-1",
                driver = "org.h2.Driver",
                user = "sa",
                password = ""
            )
            transaction {
                // idempotent: other test classes may have created the schema already
                SchemaUtils.createMissingTablesAndColumns(Users, Activities, Goals, Badges)
            }
        }
    }

    private fun uniqueEmail() = "auth-${userCounter.incrementAndGet()}@test.com"

    @Nested
    inner class Register {

        @Test
        fun `register with valid details returns 201 and the user without the password hash`() {
            val email = uniqueEmail()

            val response = AuthApi.register(origin, VALID_NAME, email, VALID_PASSWORD)

            assertEquals(201, response.status)
            val user: User = jsonToObject(response.body.toString())
            assertEquals(VALID_NAME, user.name)
            assertEquals(email, user.email)
            // the password hash must never be serialized
            assertFalse(response.body.toString().contains("passwordHash"))
            assertFalse(response.body.toString().contains("password"))
        }

        @Test
        fun `register with an already registered email returns 409`() {
            val email = uniqueEmail()
            AuthApi.register(origin, VALID_NAME, email, VALID_PASSWORD)

            val response = AuthApi.register(origin, "Another Name", email, VALID_PASSWORD)

            assertEquals(409, response.status)
        }

        @Test
        fun `register with a short password returns 400`() {
            val response = AuthApi.register(origin, VALID_NAME, uniqueEmail(), "short")

            assertEquals(400, response.status)
        }

        @Test
        fun `register with an invalid email returns 400`() {
            val response = AuthApi.register(origin, VALID_NAME, "not-an-email", VALID_PASSWORD)

            assertEquals(400, response.status)
        }

        @Test
        fun `register with a blank name returns 400`() {
            val response = AuthApi.register(origin, "  ", uniqueEmail(), VALID_PASSWORD)

            assertEquals(400, response.status)
        }

        @Test
        fun `register with malformed JSON returns 400`() {
            val response = Unirest.post(origin + "/api/auth/register")
                .body("not json {")
                .asJson()

            assertEquals(400, response.status)
        }

        @Test
        fun `register with a JSON null body returns 400`() {
            val response = Unirest.post(origin + "/api/auth/register")
                .body("null")
                .asJson()

            assertEquals(400, response.status)
        }

        @Test
        fun `register with a password over 72 bytes returns 400`() {
            val response = AuthApi.register(origin, VALID_NAME, uniqueEmail(), "x".repeat(73))

            assertEquals(400, response.status)
        }

        @Test
        fun `register with a password of exactly 72 bytes returns 201`() {
            val response = AuthApi.register(origin, VALID_NAME, uniqueEmail(), "x".repeat(72))

            assertEquals(201, response.status)
        }
    }

    @Nested
    inner class Enroll {

        @Test
        fun `enroll claims a legacy account and lets it log in afterwards`() {
            // a user created directly in the database (as the lab fixtures were) has no password
            val email = uniqueEmail()
            val legacy = UserDAO().save(User(id = 0, name = "Legacy User", email = email))

            val response = Unirest.post(origin + "/api/auth/enroll")
                .body("{\"email\":\"$email\", \"password\":\"$VALID_PASSWORD\"}")
                .asJson()

            assertEquals(200, response.status)
            assertTrue(response.body.`object`.getString("token").isNotBlank())
            assertEquals(legacy, response.body.`object`.getJSONObject("user").getInt("id"))

            // the account now logs in through the normal flow
            assertEquals(200, AuthApi.login(origin, email, VALID_PASSWORD).status)
        }

        @Test
        fun `enroll for an account that already has a password returns 409`() {
            val email = uniqueEmail()
            AuthApi.register(origin, VALID_NAME, email, VALID_PASSWORD)

            val response = Unirest.post(origin + "/api/auth/enroll")
                .body("{\"email\":\"$email\", \"password\":\"$VALID_PASSWORD\"}")
                .asJson()

            assertEquals(409, response.status)
        }

        @Test
        fun `enroll for an unknown email returns 404`() {
            val response = Unirest.post(origin + "/api/auth/enroll")
                .body("{\"email\":\"nobody@nowhere.ie\", \"password\":\"$VALID_PASSWORD\"}")
                .asJson()

            assertEquals(404, response.status)
        }

        @Test
        fun `enroll with malformed JSON returns 400`() {
            val response = Unirest.post(origin + "/api/auth/enroll")
                .body("{\"email\":")
                .asJson()

            assertEquals(400, response.status)
        }

        @Test
        fun `enroll with a JSON null body returns 400`() {
            val response = Unirest.post(origin + "/api/auth/enroll")
                .body("null")
                .asJson()

            assertEquals(400, response.status)
        }

        @Test
        fun `enroll with a short password returns 400 and leaves the account claimable`() {
            val email = uniqueEmail()
            UserDAO().save(User(id = 0, name = "Legacy User", email = email))

            val rejected = Unirest.post(origin + "/api/auth/enroll")
                .body("{\"email\":\"$email\", \"password\":\"short\"}")
                .asJson()
            assertEquals(400, rejected.status)

            // the rejected attempt must not have consumed the one-way claim
            val accepted = Unirest.post(origin + "/api/auth/enroll")
                .body("{\"email\":\"$email\", \"password\":\"$VALID_PASSWORD\"}")
                .asJson()
            assertEquals(200, accepted.status)
        }
    }

    @Nested
    inner class Login {

        @Test
        fun `login with correct credentials returns 200 with a token and the user`() {
            val email = uniqueEmail()
            AuthApi.register(origin, VALID_NAME, email, VALID_PASSWORD)

            val response = AuthApi.login(origin, email, VALID_PASSWORD)

            assertEquals(200, response.status)
            val token = response.body.`object`.getString("token")
            assertTrue(token.isNotBlank())
            assertEquals(email, response.body.`object`.getJSONObject("user").getString("email"))
        }

        @Test
        fun `login with a wrong password returns 401`() {
            val email = uniqueEmail()
            AuthApi.register(origin, VALID_NAME, email, VALID_PASSWORD)

            val response = AuthApi.login(origin, email, "wrongPassword")

            assertEquals(401, response.status)
        }

        @Test
        fun `login with an unknown email returns 401`() {
            val response = AuthApi.login(origin, "nobody@nowhere.ie", VALID_PASSWORD)

            assertEquals(401, response.status)
        }

        @Test
        fun `login with malformed JSON returns 400`() {
            val response = Unirest.post(origin + "/api/auth/login")
                .body("not json {")
                .asJson()

            assertEquals(400, response.status)
        }

        @Test
        fun `login with a JSON null body returns 400`() {
            val response = Unirest.post(origin + "/api/auth/login")
                .body("null")
                .asJson()

            assertEquals(400, response.status)
        }

        @Test
        fun `login for a pre-authentication user without a password hash returns 401`() {
            // a user created directly in the database (as the lab fixtures were) has no password
            val email = uniqueEmail()
            UserDAO().save(User(id = 0, name = "Legacy User", email = email))

            val response = AuthApi.login(origin, email, VALID_PASSWORD)

            assertEquals(401, response.status)
        }
    }

    @Nested
    inner class Logout {

        @Test
        fun `logout returns 200`() {
            val response = Unirest.post(origin + "/api/auth/logout").asString()
            assertEquals(200, response.status)
        }
    }
}

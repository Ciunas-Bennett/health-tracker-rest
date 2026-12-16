package ie.setu.controllers

import ie.setu.domain.Badge
import ie.setu.domain.db.Activities
import ie.setu.domain.db.Badges
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import ie.setu.domain.repository.BadgeDAO
import ie.setu.helpers.ServerContainer
import ie.setu.helpers.registerTestUser
import kong.unirest.core.Unirest
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import org.joda.time.DateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BadgeControllerTest {

    private val app = ServerContainer.instance
    private val origin = "http://localhost:" + app.port()

    companion object {
        private const val BADGE_TIMEOUT_MILLIS = 30_000L
        private const val POLL_MILLIS = 250L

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

    private fun badgeFor(userId: Int, streakDays: Int) = Badge(
        userId = userId,
        streakDays = streakDays,
        title = "$streakDays-Day Streak",
        description = "Logged an activity on $streakDays consecutive days.",
        color = "#4C6EF5",
        svg = "<svg viewBox='0 0 10 10'><circle cx='5' cy='5' r='4'/></svg>",
        awardedAt = DateTime.now()
    )

    private fun retrieveBadges(userId: Int, token: String) =
        Unirest.get("$origin/api/users/$userId/badges")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun logActivity(token: String, daysAgo: Int) =
        Unirest.post("$origin/api/activities")
            .header("Authorization", "Bearer $token")
            .body(
                """{"description":"Run","duration":10.0,"calories":100,""" +
                    """"started":"${DateTime.now().withTime(12, 0, 0, 0).minusDays(daysAgo)}"}"""
            )
            .asString()

    @Test
    fun `earned badges are returned oldest milestone first`() {
        val testUser = registerTestUser(origin)
        val badgeDAO = BadgeDAO()
        badgeDAO.save(badgeFor(testUser.user.id, 7))
        badgeDAO.save(badgeFor(testUser.user.id, 3))

        val response = retrieveBadges(testUser.user.id, testUser.token)

        assertEquals(200, response.status)
        val body = response.body
        assertTrue(body.contains("\"streakDays\":3"))
        assertTrue(body.indexOf("\"streakDays\":3") < body.indexOf("\"streakDays\":7"))
        assertTrue(body.contains("<svg"))
    }

    @Test
    fun `a user who has not earned a badge gets an empty list, not a 404`() {
        val testUser = registerTestUser(origin)

        val response = retrieveBadges(testUser.user.id, testUser.token)

        assertEquals(200, response.status)
        assertEquals("[]", response.body.trim())
    }

    @Test
    fun `another user's badges return 403`() {
        val testUser = registerTestUser(origin)
        val other = registerTestUser(origin, name = "Other User")

        assertEquals(403, retrieveBadges(other.user.id, testUser.token).status)
    }

    @Test
    fun `a user id that is not a number returns 400`() {
        val testUser = registerTestUser(origin)

        val response = Unirest.get("$origin/api/users/not-a-number/badges")
            .header("Authorization", "Bearer ${testUser.token}")
            .asString()

        assertEquals(400, response.status)
    }

    @Test
    fun `badges without a token return 401`() {
        assertEquals(401, Unirest.get("$origin/api/users/1/badges").asString().status)
    }

    /**
     * The hook behind POST /api/activities: three consecutive days earn the
     * three-day badge without the caller asking for it. Generation runs in the
     * background, so the badge appears shortly after the third activity; with
     * no model reachable the template is used, which is what CI exercises.
     */
    @Test
    fun `completing a three-day streak awards a badge in the background`() {
        val testUser = registerTestUser(origin)
        logActivity(testUser.token, daysAgo = 2)
        logActivity(testUser.token, daysAgo = 1)
        logActivity(testUser.token, daysAgo = 0)

        val deadline = System.currentTimeMillis() + BADGE_TIMEOUT_MILLIS
        var body = ""
        while (System.currentTimeMillis() < deadline) {
            body = retrieveBadges(testUser.user.id, testUser.token).body
            if (body.contains("\"streakDays\":3")) {
                break
            }
            Thread.sleep(POLL_MILLIS)
        }

        assertTrue(body.contains("\"streakDays\":3"), "expected a three-day badge, got: $body")
    }

}

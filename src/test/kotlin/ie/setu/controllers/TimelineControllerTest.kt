package ie.setu.controllers

import ie.setu.domain.db.Activities
import ie.setu.domain.db.Badges
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import ie.setu.helpers.ServerContainer
import ie.setu.helpers.registerTestUser
import kong.unirest.core.HttpResponse
import kong.unirest.core.JsonNode
import kong.unirest.core.Unirest
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TimelineControllerTest {

    private val app = ServerContainer.instance
    private val origin = "http://localhost:" + app.port()

    companion object {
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
                SchemaUtils.createMissingTablesAndColumns(Users, Activities, Goals, Badges)
            }
        }
    }

    private fun getActivityTimeline(token: String, query: String = ""): HttpResponse<String> =
        Unirest.get(origin + "/api/timeline/activities" + query)
            .header("Authorization", "Bearer $token")
            .asString()

    private fun getGoalTimeline(goalId: String, token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/goals/$goalId/timeline")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun addGoal(token: String, startedDaysAgo: Long = 10, endsInDays: Long = 20): Int {
        val started = java.time.Instant.now().minusSeconds(startedDaysAgo * 86400).toString()
        val ended = java.time.Instant.now().plusSeconds(endsInDays * 86400).toString()
        return Unirest.post(origin + "/api/goals")
            .header("Authorization", "Bearer $token")
            .body("""{"measure":"DURATION","target":300.0,"started":"$started","ended":"$ended"}""")
            .asJson()
            .body.`object`.getInt("id")
    }

    private fun addActivity(token: String, daysAgo: Long, duration: Double): HttpResponse<JsonNode> =
        Unirest.post(origin + "/api/activities")
            .header("Authorization", "Bearer $token")
            .body(
                """{"id":0,"description":"run","duration":$duration,"calories":100,""" +
                """"started":"${java.time.Instant.now().minusSeconds(daysAgo * 86400)}","userId":0}"""
            )
            .asJson()

    @Nested
    inner class ActivityTimeline {

        @Test
        fun `default timeline returns 30 zero-filled days`() {
            val testUser = registerTestUser(origin)

            val response = getActivityTimeline(testUser.token)

            assertEquals(200, response.status)
            val days = response.body
            assertTrue(days.startsWith("["))
            assertEquals(30, days.split("\"date\"").size - 1)
        }

        @Test
        fun `the days parameter controls the number of points`() {
            val testUser = registerTestUser(origin)

            val response = getActivityTimeline(testUser.token, "?days=7")

            assertEquals(200, response.status)
            assertEquals(7, response.body.split("\"date\"").size - 1)
        }

        @Test
        fun `activity totals appear on their day`() {
            val testUser = registerTestUser(origin)
            addActivity(testUser.token, daysAgo = 1, duration = 42.0)

            val body = getActivityTimeline(testUser.token, "?days=7").body

            assertTrue(body.contains("42.0"))
        }

        @Test
        fun `an invalid days value returns 400`() {
            val testUser = registerTestUser(origin)

            assertEquals(400, getActivityTimeline(testUser.token, "?days=0").status)
            assertEquals(400, getActivityTimeline(testUser.token, "?days=366").status)
            assertEquals(400, getActivityTimeline(testUser.token, "?days=abc").status)
        }

        @Test
        fun `the activity timeline without a token returns 401`() {
            assertEquals(401, Unirest.get(origin + "/api/timeline/activities").asString().status)
        }
    }

    @Nested
    inner class GoalTimelineTests {

        @Test
        fun `a goal timeline spans the goal period with the required pace ending at target`() {
            val testUser = registerTestUser(origin)
            val goalId = addGoal(testUser.token)
            addActivity(testUser.token, daysAgo = 5, duration = 150.0)

            val response = getGoalTimeline(goalId.toString(), testUser.token)

            assertEquals(200, response.status)
            val body = response.body
            assertTrue(body.contains("\"target\":300.0"))
            // cumulative actual reflects the in-period activity
            assertTrue(body.contains("150.0"))
            // the final required value is the target itself
            assertTrue(body.contains("\"cumulativeRequired\":300.0"))
        }

        @Test
        fun `another user's goal timeline returns 403`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val goalId = addGoal(other.token)

            assertEquals(403, getGoalTimeline(goalId.toString(), testUser.token).status)
        }

        @Test
        fun `a missing goal timeline returns 404`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, getGoalTimeline("9999", testUser.token).status)
        }

        @Test
        fun `a non-numeric goal id returns 400`() {
            val testUser = registerTestUser(origin)
            assertEquals(400, getGoalTimeline("not-a-number", testUser.token).status)
        }

        @Test
        fun `the goal timeline without a token returns 401`() {
            assertEquals(401, Unirest.get(origin + "/api/goals/1/timeline").asString().status)
        }
    }
}

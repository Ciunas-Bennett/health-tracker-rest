package ie.setu.controllers

import ie.setu.domain.GoalMeasure
import ie.setu.domain.GoalPeriod
import ie.setu.domain.db.Activities
import ie.setu.domain.db.Badges
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import ie.setu.helpers.ServerContainer
import ie.setu.helpers.TestUser
import ie.setu.helpers.registerTestUser
import kong.unirest.core.HttpResponse
import kong.unirest.core.JsonNode
import kong.unirest.core.Unirest
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GoalControllerTest {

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
                // idempotent: other test classes may have created the schema already
                SchemaUtils.createMissingTablesAndColumns(Users, Activities, Goals, Badges)
            }
        }
    }

    //--------------------------------------------------------------
    // Helper functions
    //--------------------------------------------------------------

    private fun goalJson(measure: String, target: Double, started: String, ended: String): String =
        """{"measure":"$measure", "target":$target, "started":"$started", "ended":"$ended"}"""

    private fun addGoal(token: String, measure: String = "DURATION", target: Double = 300.0,
                        started: String = "2026-12-01T00:00:00Z", ended: String = "2026-12-31T00:00:00Z"
    ): HttpResponse<JsonNode> =
        Unirest.post(origin + "/api/goals")
            .header("Authorization", "Bearer $token")
            .body(goalJson(measure, target, started, ended))
            .asJson()

    private fun retrieveGoals(token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/goals")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun retrieveGoalById(id: Int, token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/goals/$id")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun updateGoal(id: Int, token: String, goalData: String): HttpResponse<JsonNode> =
        Unirest.patch(origin + "/api/goals/$id")
            .header("Authorization", "Bearer $token")
            .body(goalData)
            .asJson()

    private fun deleteGoal(id: Int, token: String): HttpResponse<String> =
        Unirest.delete(origin + "/api/goals/$id")
            .header("Authorization", "Bearer $token")
            .asString()

    //--------------------------------------------------------------
    // Tests
    //--------------------------------------------------------------

    @Nested
    inner class CreateGoals {

        @Test
        fun `add a goal returns 201 and assigns it to the authenticated user`() {
            val testUser = registerTestUser(origin)

            val response = addGoal(
                testUser.token,
                started = "2026-01-01T00:00:00Z",
                ended = "2026-02-01T00:00:00Z"
            )
            assertEquals(201, response.status)

            val body = response.body.`object`
            assertEquals(testUser.user.id, body.getInt("userId"))
            assertEquals("DURATION", body.getString("measure"))
            assertEquals(300.0, body.getDouble("target"), 0.01)
            // period status is computed from the dates
            assertEquals(GoalPeriod.EXPIRED.name, body.getString("status"))

            assertEquals(204, deleteGoal(body.getInt("id"), testUser.token).status)
        }

        @Test
        fun `add a goal with an active period returns status ACTIVE`() {
            val testUser = registerTestUser(origin)
            val started = java.time.Instant.now().minusSeconds(86400).toString() // yesterday
            val ended = java.time.Instant.now().plusSeconds(86400 * 30).toString() // 30 days out

            val response = addGoal(testUser.token, started = started, ended = ended)
            assertEquals(201, response.status)
            assertEquals(GoalPeriod.ACTIVE.name, response.body.`object`.getString("status"))

            assertEquals(204, deleteGoal(response.body.`object`.getInt("id"), testUser.token).status)
        }

        @Test
        fun `add a goal with a future start returns status UPCOMING`() {
            val testUser = registerTestUser(origin)
            val started = java.time.Instant.now().plusSeconds(86400 * 30).toString() // 30 days out
            val ended = java.time.Instant.now().plusSeconds(86400 * 60).toString() // 60 days out

            val response = addGoal(testUser.token, started = started, ended = ended)
            assertEquals(201, response.status)
            assertEquals(GoalPeriod.UPCOMING.name, response.body.`object`.getString("status"))

            assertEquals(204, deleteGoal(response.body.`object`.getInt("id"), testUser.token).status)
        }

        @Test
        fun `add a goal with a zero target returns 400`() {
            val testUser = registerTestUser(origin)
            assertEquals(400, addGoal(testUser.token, target = 0.0).status)
        }

        @Test
        fun `add a goal with an unknown measure returns 400`() {
            val testUser = registerTestUser(origin)
            assertEquals(400, addGoal(testUser.token, measure = "distance").status)
        }

        @Test
        fun `add a goal with the end before the start returns 400`() {
            val testUser = registerTestUser(origin)
            assertEquals(400, addGoal(
                testUser.token,
                started = "2026-12-31T00:00:00Z",
                ended = "2026-12-01T00:00:00Z"
            ).status)
        }

        @Test
        fun `add a goal with malformed JSON returns 400`() {
            val testUser = registerTestUser(origin)
            val response = Unirest.post(origin + "/api/goals")
                .header("Authorization", "Bearer ${testUser.token}")
                .body("not json {")
                .asJson()
            assertEquals(400, response.status)
        }

        @Test
        fun `add a goal without a token returns 401`() {
            assertEquals(401, Unirest.post(origin + "/api/goals").asString().status)
        }
    }

    @Nested
    inner class ReadGoals {

        @Test
        fun `GET goals returns only the authenticated user's goals`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            addGoal(testUser.token, measure = "DURATION", target = 100.0)
            addGoal(testUser.token, measure = "CALORIES", target = 2000.0)
            addGoal(other.token, measure = "COUNT", target = 15.0)

            val response = retrieveGoals(testUser.token)

            assertEquals(200, response.status)
            val goals = response.body
            assertTrue(goals.contains("DURATION"))
            assertTrue(goals.contains("CALORIES"))
            assertTrue(!goals.contains("COUNT"))
        }

        @Test
        fun `GET goals for a user with no goals returns 200 with an empty list`() {
            val testUser = registerTestUser(origin)

            val response = retrieveGoals(testUser.token)

            assertEquals(200, response.status)
            assertEquals("[]", response.body)
        }

        @Test
        fun `GET goal by id when it is your own returns 200 with the goal`() {
            val testUser = registerTestUser(origin)
            val addResponse = addGoal(testUser.token)
            val goalId = addResponse.body.`object`.getInt("id")

            val response = retrieveGoalById(goalId, testUser.token)
            assertEquals(200, response.status)
            assertTrue(response.body.contains("DURATION"))
        }

        @Test
        fun `GET goal by id belonging to another user returns 403`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val addResponse = addGoal(other.token)
            val goalId = addResponse.body.`object`.getInt("id")

            assertEquals(403, retrieveGoalById(goalId, testUser.token).status)
        }

        @Test
        fun `GET goal by id when it does not exist returns 404`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, retrieveGoalById(9999, testUser.token).status)
        }
    }

    @Nested
    inner class UpdateGoals {

        @Test
        fun `updating your own goal returns 204 and persists the change`() {
            val testUser = registerTestUser(origin)
            val addResponse = addGoal(testUser.token)
            val goalId = addResponse.body.`object`.getInt("id")

            assertEquals(204, updateGoal(goalId, testUser.token,
                goalJson("CALORIES", 5000.0, "2026-12-01T00:00:00Z", "2027-01-31T00:00:00Z")
            ).status)

            val retrieveResponse = retrieveGoalById(goalId, testUser.token)
            assertTrue(retrieveResponse.body.contains("CALORIES"))
            assertTrue(retrieveResponse.body.contains("5000.0"))
        }

        @Test
        fun `updating a goal that doesn't exist returns 404`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, updateGoal(9999, testUser.token,
                goalJson("CALORIES", 5000.0, "2026-12-01T00:00:00Z", "2027-01-31T00:00:00Z")
            ).status)
        }

        @Test
        fun `updating another user's goal returns 403`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val addResponse = addGoal(other.token)
            val goalId = addResponse.body.`object`.getInt("id")

            assertEquals(403, updateGoal(goalId, testUser.token,
                goalJson("COUNT", 99.0, "2026-12-01T00:00:00Z", "2027-01-31T00:00:00Z")
            ).status)
        }

        @Test
        fun `updating with invalid data returns 400`() {
            val testUser = registerTestUser(origin)
            val addResponse = addGoal(testUser.token)
            val goalId = addResponse.body.`object`.getInt("id")

            assertEquals(400, updateGoal(goalId, testUser.token,
                goalJson("distance", 5000.0, "2026-12-01T00:00:00Z", "2027-01-31T00:00:00Z")
            ).status)
        }
    }

    @Nested
    inner class DeleteGoals {

        @Test
        fun `deleting your own goal returns 204 and then a 404`() {
            val testUser = registerTestUser(origin)
            val addResponse = addGoal(testUser.token)
            val goalId = addResponse.body.`object`.getInt("id")

            assertEquals(204, deleteGoal(goalId, testUser.token).status)
            assertEquals(404, retrieveGoalById(goalId, testUser.token).status)
        }

        @Test
        fun `deleting another user's goal returns 403`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val addResponse = addGoal(other.token)
            val goalId = addResponse.body.`object`.getInt("id")

            assertEquals(403, deleteGoal(goalId, testUser.token).status)
            // the other user's goal is untouched
            assertEquals(200, retrieveGoalById(goalId, other.token).status)
        }

        @Test
        fun `deleting a goal that doesn't exist returns 404`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, deleteGoal(9999, testUser.token).status)
        }
    }

    //--------------------------------------------------------------
    // Progress
    //--------------------------------------------------------------

    private fun getProgress(goalId: Int, token: String): HttpResponse<JsonNode> =
        Unirest.get(origin + "/api/goals/$goalId/progress")
            .header("Authorization", "Bearer $token")
            .asJson()

    private fun addActivity(token: String, duration: Double, startedIso: String): HttpResponse<JsonNode> =
        Unirest.post(origin + "/api/activities")
            .header("Authorization", "Bearer $token")
            .body(
                """{"id":0,"description":"activity","duration":$duration,""" +
                """"calories":100,"started":"$startedIso","userId":0}"""
            )
            .asJson()

    /** A goal running from 10 days ago to 20 days from now, targeting 300 duration minutes. */
    private fun addActiveGoal(token: String): Int {
        val started = java.time.Instant.now().minusSeconds(10 * 86400).toString()
        val ended = java.time.Instant.now().plusSeconds(20 * 86400).toString()
        return addGoal(token, started = started, ended = ended).body.`object`.getInt("id")
    }

    @Nested
    inner class InvalidGoalIds {

        @Test
        fun `a goal id that is not a number returns 400 on every route that takes one`() {
            val testUser = registerTestUser(origin)
            val authorization = "Bearer ${testUser.token}"

            val response = Unirest.get(origin + "/api/goals/not-a-number")
                .header("Authorization", authorization)
                .asString()
            val update = Unirest.patch(origin + "/api/goals/not-a-number")
                .header("Authorization", authorization)
                .body(goalJson("DURATION", 300.0, "2026-12-01T00:00:00Z", "2026-12-31T00:00:00Z"))
                .asJson()
            val delete = Unirest.delete(origin + "/api/goals/not-a-number")
                .header("Authorization", authorization)
                .asString()

            assertEquals(400, response.status)
            assertEquals(400, update.status)
            assertEquals(400, delete.status)
        }

        @Test
        fun `updating a goal with an unparsable body answers 400 and changes nothing`() {
            val testUser = registerTestUser(origin)
            val goalId = addGoal(testUser.token).body.`object`.getInt("id")

            val nullBody = updateGoal(goalId, testUser.token, "null")
            val malformedBody = updateGoal(goalId, testUser.token, "{\"measure\":")

            assertEquals(400, nullBody.status)
            assertEquals(400, malformedBody.status)
            assertEquals(204, deleteGoal(goalId, testUser.token).status)
        }
    }

    @Nested
    inner class GoalProgressTests {

        @Test
        fun `progress for an active goal computes achieved, percent, remaining and on-track`() {
            val testUser = registerTestUser(origin)
            val goalId = addActiveGoal(testUser.token)
            val activityAt = java.time.Instant.now().minusSeconds(5 * 86400).toString()
            addActivity(testUser.token, duration = 150.0, startedIso = activityAt)

            val response = getProgress(goalId, testUser.token)

            assertEquals(200, response.status)
            val progress = response.body.`object`
            assertEquals(150.0, progress.getDouble("achieved"), 0.01)
            assertEquals(50.0, progress.getDouble("percentComplete"), 0.01)
            assertEquals(150.0, progress.getDouble("remaining"), 0.01)
            assertEquals("ACTIVE", progress.getString("period"))
            assertTrue(progress.getBoolean("onTrack")) // 15/day vs 7.5/day required
            assertTrue(!progress.isNull("requiredRatePerDay"))
            assertTrue(!progress.isNull("predictedCompletion"))
        }

        @Test
        fun `progress reflects a newly added activity immediately`() {
            val testUser = registerTestUser(origin)
            val goalId = addActiveGoal(testUser.token)

            val before = getProgress(goalId, testUser.token).body.`object`.getDouble("achieved")
            assertEquals(0.0, before, 0.01)

            addActivity(testUser.token, duration = 120.0,
                startedIso = java.time.Instant.now().minusSeconds(86400).toString())

            val after = getProgress(goalId, testUser.token).body.`object`.getDouble("achieved")
            assertEquals(120.0, after, 0.01)
        }

        @Test
        fun `activities outside the goal period do not count`() {
            val testUser = registerTestUser(origin)
            val goalId = addActiveGoal(testUser.token)
            // 30 days ago - before the goal started (10 days ago)
            addActivity(testUser.token, duration = 999.0,
                startedIso = java.time.Instant.now().minusSeconds(30 * 86400).toString())

            val progress = getProgress(goalId, testUser.token).body.`object`
            assertEquals(0.0, progress.getDouble("achieved"), 0.01)
        }

        @Test
        fun `progress for an expired goal has no required rate`() {
            val testUser = registerTestUser(origin)
            val started = java.time.Instant.now().minusSeconds(30 * 86400).toString()
            val ended = java.time.Instant.now().minusSeconds(5 * 86400).toString()
            val goalId = addGoal(testUser.token, started = started, ended = ended)
                .body.`object`.getInt("id")

            val progress = getProgress(goalId, testUser.token).body.`object`
            assertEquals("EXPIRED", progress.getString("period"))
            assertTrue(progress.isNull("requiredRatePerDay"))
            assertFalse(progress.getBoolean("onTrack"))
        }

        @Test
        fun `progress for another user's goal returns 403`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val goalId = addActiveGoal(other.token)

            assertEquals(403, getProgress(goalId, testUser.token).status)
        }

        @Test
        fun `progress for a goal that does not exist returns 404`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, getProgress(9999, testUser.token).status)
        }

        @Test
        fun `progress with a non-numeric goal id returns 400`() {
            val testUser = registerTestUser(origin)
            val response = Unirest.get(origin + "/api/goals/not-a-number/progress")
                .header("Authorization", "Bearer ${testUser.token}")
                .asString()
            assertEquals(400, response.status)
        }

        @Test
        fun `progress without a token returns 401`() {
            assertEquals(401, Unirest.get(origin + "/api/goals/1/progress").asString().status)
        }
    }
}

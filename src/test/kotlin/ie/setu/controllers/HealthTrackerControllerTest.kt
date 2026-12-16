package ie.setu.controllers

import ie.setu.auth.JwtService
import ie.setu.domain.Activity
import ie.setu.domain.User
import ie.setu.domain.db.Activities
import ie.setu.domain.db.Badges
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import ie.setu.helpers.ServerContainer
import ie.setu.helpers.TEST_JWT_SECRET
import ie.setu.helpers.TestUser
import ie.setu.helpers.activities
import ie.setu.helpers.registerTestUser
import ie.setu.domain.repository.UserDAO
import ie.setu.utils.jsonObjectMapper
import ie.setu.utils.jsonToObject
import kong.unirest.core.HttpResponse
import kong.unirest.core.JsonNode
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kong.unirest.core.Unirest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HealthTrackerControllerTest {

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

    @Nested
    inner class ReadUsers {

        @Test
        fun `GET all users returns only the authenticated user`() {
            val testUser = registerTestUser(origin)
            registerTestUser(origin, name = "Another User")

            val response = retrieveAllUsers(testUser.token)

            assertEquals(200, response.status)
            val retrievedUsers: ArrayList<User> = jsonToObject(response.body.toString())
            assertEquals(1, retrievedUsers.size)
            assertEquals(testUser.user.id, retrievedUsers[0].id)
        }

        @Test
        fun `GET user by id when it is your own id returns a 200 response`() {
            val testUser = registerTestUser(origin)

            val retrieveResponse = retrieveUserById(testUser.user.id, testUser.token)

            assertEquals(200, retrieveResponse.status)
            val retrievedUser: User = jsonToObject(retrieveResponse.body.toString())
            assertEquals(testUser.user.email, retrievedUser.email)
        }

        @Test
        fun `GET user by id belonging to another user returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")

            assertEquals(403, retrieveUserById(other.user.id, testUser.token).status)
        }

        @Test
        fun `GET user by email when it is your own email returns a 200 response`() {
            val testUser = registerTestUser(origin)

            assertEquals(200, retrieveUserByEmail(testUser.user.email, testUser.token).status)
        }

        @Test
        fun `GET user by email belonging to another user returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")

            assertEquals(403, retrieveUserByEmail(other.user.email, testUser.token).status)
        }
    }

    @Nested
    inner class UpdateUsers {

        @Test
        fun `updating your own user returns a 204 response and persists the change`() {
            val testUser = registerTestUser(origin)
            val updatedName = "Updated Name"
            val updatedEmail = "updated-${testUser.user.id}@test.com"

            assertEquals(204, updateUser(testUser.user.id, updatedName, updatedEmail, testUser.token).status)

            val updatedUserResponse = retrieveUserById(testUser.user.id, testUser.token)
            assertEquals(200, updatedUserResponse.status)
            val updatedUser: User = jsonToObject(updatedUserResponse.body.toString())
            assertEquals(updatedName, updatedUser.name)
            assertEquals(updatedEmail, updatedUser.email)
        }

        @Test
        fun `updating another user's id returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")

            assertEquals(403, updateUser(other.user.id, "X", "x@x.ie", testUser.token).status)
        }

        @Test
        fun `updating your email to one already in use returns a 409 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")

            // try to take the other user's email - the unique index rejects it
            assertEquals(409, updateUser(testUser.user.id, "X", other.user.email, testUser.token).status)
            // and the own email still works afterwards
            assertEquals(204, updateUser(testUser.user.id, "New Name", testUser.user.email, testUser.token).status)
        }
    }

    @Nested
    inner class DeleteUsers {

        @Test
        fun `deleting your own user returns a 204 response and invalidates the token`() {
            val testUser = registerTestUser(origin)

            assertEquals(204, deleteUser(testUser.user.id, testUser.token).status)

            // the token now refers to a deleted user -> rejected with 401
            assertEquals(401, retrieveUserById(testUser.user.id, testUser.token).status)
        }

        @Test
        fun `deleting another user's id returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")

            assertEquals(403, deleteUser(other.user.id, testUser.token).status)
            // the other user is untouched
            assertEquals(200, retrieveUserById(other.user.id, other.token).status)
        }
    }

    @Nested
    inner class CreateActivities {

        @Test
        fun `add an activity returns 201 and assigns it to the authenticated user`() {
            val testUser = registerTestUser(origin)

            val addResponse = addActivityForUser(activities[0], testUser.user.id, testUser.token)
            assertEquals(201, addResponse.status)

            val addedActivity: Activity = jsonToObject(addResponse.body.toString())
            assertEquals(activities[0].description, addedActivity.description)
            assertEquals(testUser.user.id, addedActivity.userId)

            assertEquals(200, retrieveActivityById(addedActivity.id, testUser.token).status)

            assertEquals(204, deleteActivityById(addedActivity.id, testUser.token).status)
        }

        @Test
        fun `an activity payload naming another user is still assigned to the authenticated user`() {
            val testUser = registerTestUser(origin)

            val addResponse = addActivityForUser(activities[0], testUser.user.id + 1000, testUser.token)
            assertEquals(201, addResponse.status)

            val addedActivity: Activity = jsonToObject(addResponse.body.toString())
            assertEquals(testUser.user.id, addedActivity.userId)

            assertEquals(204, deleteActivityById(addedActivity.id, testUser.token).status)
        }
    }

    @Nested
    inner class ReadActivities {

        @Test
        fun `GET all activities returns only the authenticated user's activities`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val ownActivity = addActivityForSelf(testUser)
            addActivityForSelf(other)

            val response = retrieveAllActivities(testUser.token)

            assertEquals(200, response.status)
            val retrievedActivities: ArrayList<Activity> = jsonToObject(response.body.toString())
            assertEquals(1, retrievedActivities.size)
            assertEquals(ownActivity.id, retrievedActivities[0].id)

            deleteActivityById(ownActivity.id, testUser.token)
        }

        @Test
        fun `GET activity by id when it does not exist returns a 404 response`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, retrieveActivityById(Integer.MIN_VALUE, testUser.token).status)
        }

        @Test
        fun `GET activity by id belonging to another user returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val otherActivity = addActivityForSelf(other)

            assertEquals(403, retrieveActivityById(otherActivity.id, testUser.token).status)
        }

        @Test
        fun `GET activities by user id when the user has no activities returns a 404 response`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, retrieveActivitiesByUserId(testUser.user.id, testUser.token).status)
        }

        @Test
        fun `GET all activities when the user has none returns a 404 response`() {
            val testUser = registerTestUser(origin)

            val response = Unirest.get(origin + "/api/activities")
                .header("Authorization", "Bearer ${testUser.token}")
                .asString()

            assertEquals(404, response.status)
        }

        @Test
        fun `GET activities by user id for your own id returns a 200 response with your activities`() {
            val testUser = registerTestUser(origin)
            val activity1 = addActivityForSelf(testUser)
            val activity2 = addActivityForSelf(testUser)

            val retrieveResponse = retrieveActivitiesByUserId(testUser.user.id, testUser.token)
            assertEquals(200, retrieveResponse.status)
            val retrievedActivities: ArrayList<Activity> = jsonToObject(retrieveResponse.body.toString())
            assertEquals(2, retrievedActivities.size)

            deleteActivityById(activity1.id, testUser.token)
            deleteActivityById(activity2.id, testUser.token)
        }

        @Test
        fun `GET activities by user id for another user returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")

            assertEquals(403, retrieveActivitiesByUserId(other.user.id, testUser.token).status)
        }
    }

    @Nested
    inner class UpdateActivities {

        @Test
        fun `updating your own activity returns a 204 response and persists the change`() {
            val testUser = registerTestUser(origin)
            val addedActivity = addActivityForSelf(testUser)

            val updatedDescription = "Updated Description"
            val updatedDuration = 99.0
            val updatedCalories = 999
            val updatedActivityObj = Activity(
                id = addedActivity.id,
                description = updatedDescription,
                duration = updatedDuration,
                calories = updatedCalories,
                started = activities[0].started,
                userId = testUser.user.id
            )
            assertEquals(204, updateActivity(addedActivity.id, updatedActivityObj, testUser.token).status)

            val updatedActivity: Activity = jsonToObject(
                retrieveActivityById(addedActivity.id, testUser.token).body.toString()
            )
            assertEquals(updatedDescription, updatedActivity.description)
            assertEquals(updatedDuration, updatedActivity.duration)
            assertEquals(updatedCalories, updatedActivity.calories)

            deleteActivityById(addedActivity.id, testUser.token)
        }

        @Test
        fun `updating an activity that doesn't exist returns a 404 response`() {
            val testUser = registerTestUser(origin)
            val nonExistentActivity = Activity(
                id = -1,
                description = "Updated Description",
                duration = 99.0,
                calories = 999,
                started = activities[0].started,
                userId = testUser.user.id
            )
            assertEquals(404, updateActivity(-1, nonExistentActivity, testUser.token).status)
        }

        @Test
        fun `updating another user's activity returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val otherActivity = addActivityForSelf(other)

            val update = Activity(
                id = otherActivity.id,
                description = "Hacked",
                duration = 1.0,
                calories = 1,
                started = activities[0].started,
                userId = testUser.user.id
            )
            assertEquals(403, updateActivity(otherActivity.id, update, testUser.token).status)
        }

        @Test
        fun `updating an activity with a non-numeric id returns a 400 response`() {
            val testUser = registerTestUser(origin)

            val response = Unirest.patch(origin + "/api/activities/not-a-number")
                .header("Authorization", "Bearer ${testUser.token}")
                .body("""{"id":0,"description":"Run","duration":10.0,"calories":100,""" +
                    """"started":"2026-12-01T00:00:00Z","userId":0}""")
                .asString()

            assertEquals(400, response.status)
        }
    }

    @Nested
    inner class DeleteActivities {

        @Test
        fun `deleting an activity by id when it doesn't exist returns a 404 response`() {
            val testUser = registerTestUser(origin)
            assertEquals(404, deleteActivityById(-1, testUser.token).status)
        }

        @Test
        fun `deleting your own activity returns a 204 response and then a 404`() {
            val testUser = registerTestUser(origin)
            val addedActivity = addActivityForSelf(testUser)

            assertEquals(204, deleteActivityById(addedActivity.id, testUser.token).status)
            assertEquals(404, retrieveActivityById(addedActivity.id, testUser.token).status)
        }

        @Test
        fun `deleting another user's activity returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")
            val otherActivity = addActivityForSelf(other)

            assertEquals(403, deleteActivityById(otherActivity.id, testUser.token).status)
        }

        @Test
        fun `deleting your activities by user id returns a 204 response`() {
            val testUser = registerTestUser(origin)
            addActivityForSelf(testUser)
            addActivityForSelf(testUser)

            assertEquals(204, deleteActivitiesByUserId(testUser.user.id, testUser.token).status)
            assertEquals(404, retrieveActivitiesByUserId(testUser.user.id, testUser.token).status)
        }

        @Test
        fun `deleting activities by another user's id returns a 403 response`() {
            val testUser = registerTestUser(origin)
            val other = registerTestUser(origin, name = "Other User")

            assertEquals(403, deleteActivitiesByUserId(other.user.id, testUser.token).status)
        }

        @Test
        fun `deleting activities when the user has none returns a 404 response`() {
            val testUser = registerTestUser(origin)

            assertEquals(404, deleteActivitiesByUserId(testUser.user.id, testUser.token).status)
        }

        @Test
        fun `a user id that is not a number on the delete-activities route returns a 400 response`() {
            val testUser = registerTestUser(origin)

            val response = Unirest.delete(origin + "/api/users/not-a-number/activities")
                .header("Authorization", "Bearer ${testUser.token}")
                .asString()

            assertEquals(400, response.status)
        }
    }

    @Nested
    inner class Authorisation {

        @Test
        fun `GET users without a token returns a 401 response`() {
            assertEquals(401, Unirest.get(origin + "/api/users").asString().status)
        }

        @Test
        fun `GET users with a malformed token returns a 401 response`() {
            val response = Unirest.get(origin + "/api/users")
                .header("Authorization", "Bearer not-a-real-token")
                .asString()
            assertEquals(401, response.status)
        }

        @Test
        fun `GET users with an expired token returns a 401 response`() {
            val testUser = registerTestUser(origin)
            val expiredToken = JwtService(TEST_JWT_SECRET)
                .generateToken(testUser.user, expiresInSeconds = -60)

            val response = Unirest.get(origin + "/api/users")
                .header("Authorization", "Bearer $expiredToken")
                .asString()
            assertEquals(401, response.status)
        }

        @Test
        fun `POST an activity without a token returns a 401 response`() {
            assertEquals(401, Unirest.post(origin + "/api/activities").asString().status)
        }

        @Test
        fun `a valid token for a user that no longer exists returns a 401 response`() {
            val deletedUser = User(id = 987_654, name = "Deleted User", email = "deleted@example.com")
            val token = JwtService(TEST_JWT_SECRET).generateToken(deletedUser)

            val response = Unirest.get(origin + "/api/users")
                .header("Authorization", "Bearer $token")
                .asString()

            assertEquals(401, response.status)
        }

        @Test
        fun `an activity id that is not a number returns a 400 response`() {
            val testUser = registerTestUser(origin)
            val getResponse = Unirest.get(origin + "/api/activities/not-a-number")
                .header("Authorization", "Bearer ${testUser.token}")
                .asString()
            assertEquals(400, getResponse.status)

            val deleteResponse = Unirest.delete(origin + "/api/activities/not-a-number")
                .header("Authorization", "Bearer ${testUser.token}")
                .asString()
            assertEquals(400, deleteResponse.status)
        }

        @Test
        fun `a user id that is not a number on the activities route returns a 400 response`() {
            val testUser = registerTestUser(origin)
            val response = Unirest.get(origin + "/api/users/not-a-number/activities")
                .header("Authorization", "Bearer ${testUser.token}")
                .asString()
            assertEquals(400, response.status)
        }
    }

    @Nested
    inner class DaoFixtures {
        @Test
        fun `multiple users added via the DAO can be retrieved by email`() {
            transaction {
                val userDAO = UserDAO()
                userDAO.save(ie.setu.helpers.users[0])
                userDAO.save(ie.setu.helpers.users[1])
                userDAO.save(ie.setu.helpers.users[2])

                assertEquals(ie.setu.helpers.users[0].name, userDAO.findByEmail(ie.setu.helpers.users[0].email)?.name)
                assertEquals(ie.setu.helpers.users[1].name, userDAO.findByEmail(ie.setu.helpers.users[1].email)?.name)
                assertEquals(ie.setu.helpers.users[2].name, userDAO.findByEmail(ie.setu.helpers.users[2].email)?.name)
            }
        }
    }

    //--------------------------------------------------------------
    // User helper functions (all authenticated)
    //--------------------------------------------------------------

    private fun retrieveAllUsers(token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/users")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun retrieveUserByEmail(email: String, token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/users/email/${email}")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun retrieveUserById(id: Int, token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/users/${id}")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun updateUser(id: Int, name: String, email: String, token: String): HttpResponse<JsonNode> =
        Unirest.patch(origin + "/api/users/$id")
            .header("Authorization", "Bearer $token")
            .body("{\"name\":\"$name\", \"email\":\"$email\"}")
            .asJson()

    private fun deleteUser(id: Int, token: String): HttpResponse<String> =
        Unirest.delete(origin + "/api/users/$id")
            .header("Authorization", "Bearer $token")
            .asString()

    //--------------------------------------------------------------
    // Activity helper functions (all authenticated)
    //--------------------------------------------------------------

    /** POSTs the fixture [activity] (with its user id overridden to [userId]) as the given user. */
    private fun addActivityForUser(activity: Activity, userId: Int, token: String): HttpResponse<JsonNode> =
        Unirest.post(origin + "/api/activities")
            .header("Authorization", "Bearer $token")
            .body(activityJson(activity.copy(userId = userId)))
            .asJson()

    /** Adds an activity owned by the [testUser] and returns it parsed. */
    private fun addActivityForSelf(testUser: TestUser): Activity =
        jsonToObject(
            addActivityForUser(activities[0], testUser.user.id, testUser.token).body.toString()
        )

    private fun updateActivity(id: Int, activity: Activity, token: String): HttpResponse<JsonNode> =
        Unirest.patch(origin + "/api/activities/$id")
            .header("Authorization", "Bearer $token")
            .body(jsonObjectMapper().writeValueAsString(activity))
            .asJson()

    private fun retrieveAllActivities(token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/activities")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun retrieveActivityById(id: Int, token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/activities/${id}")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun retrieveActivitiesByUserId(userId: Int, token: String): HttpResponse<String> =
        Unirest.get(origin + "/api/users/$userId/activities")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun deleteActivityById(id: Int, token: String): HttpResponse<String> =
        Unirest.delete(origin + "/api/activities/$id")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun deleteActivitiesByUserId(userId: Int, token: String): HttpResponse<String> =
        Unirest.delete(origin + "/api/users/$userId/activities")
            .header("Authorization", "Bearer $token")
            .asString()

    private fun activityJson(activity: Activity): String =
        jsonObjectMapper().writeValueAsString(activity.copy(id = 0))
}

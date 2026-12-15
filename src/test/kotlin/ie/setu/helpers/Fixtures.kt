package ie.setu.helpers

import ie.setu.domain.Activity
import ie.setu.domain.Goal
import ie.setu.domain.GoalMeasure
import ie.setu.domain.User
import ie.setu.domain.repository.ActivityDAO
import ie.setu.domain.repository.GoalDAO
import ie.setu.domain.repository.UserDAO
import org.joda.time.DateTime

const val NON_EXISTING_EMAIL = "112233445566778testUser@xxxxx.xx"
const val VALID_NAME = "Test User 1"
const val VALID_EMAIL = "testuser1@test.com"
const val VALID_PASSWORD = "testPass123"
/** Pinned JWT secret so tests can craft tokens against the test server. */
const val TEST_JWT_SECRET = "test-jwt-secret-0123456789abcdef0123456789abcdef"

val users = arrayListOf<User>(
    User(name = "Alice Wonderland", email = "alice@wonderland.com", id = 1),
    User(name = "Bob Cat", email = "bob@cat.ie", id = 2),
    User(name = "Mary Contrary", email = "mary@contrary.com", id = 3),
    User(name = "Carol Singer", email = "carol@singer.com", id = 4)
)

val activities = arrayListOf<Activity>(
    Activity(id = 1, description = "Running", duration = 22.0, calories = 230, started = DateTime.now(), userId = 1),
    Activity(id = 2, description = "Hiking",  duration = 60.0, calories = 450, started = DateTime.now(), userId = 1),
    Activity(id = 3, description = "Cycling", duration = 45.0, calories = 350, started = DateTime.now(), userId = 2)
)

val goals = arrayListOf<Goal>(
    Goal(id = 1, userId = 1, measure = GoalMeasure.DURATION, target = 300.0,
        started = DateTime.now().minusDays(2), ended = DateTime.now().plusDays(5)),
    Goal(id = 2, userId = 1, measure = GoalMeasure.CALORIES, target = 2000.0,
        started = DateTime.now().minusDays(10), ended = DateTime.now().minusDays(1)),
    Goal(id = 3, userId = 2, measure = GoalMeasure.COUNT, target = 15.0,
        started = DateTime.now(), ended = DateTime.now().plusDays(30))
)

/** Inserts the fixture users into the database (the Users table must already exist). */
fun populateUserTable() {
    val userDAO = UserDAO()
    users.forEach { userDAO.save(it) }
}

/** Inserts the fixture activities into the database (the Activities table must already exist). */
fun populateActivityTable() {
    val activityDAO = ActivityDAO()
    activities.forEach { activityDAO.save(it) }
}

/** Inserts the fixture goals into the database (the Users table must already exist). */
fun populateGoalTable() {
    val goalDAO = GoalDAO()
    goals.forEach { goalDAO.save(it) }
}

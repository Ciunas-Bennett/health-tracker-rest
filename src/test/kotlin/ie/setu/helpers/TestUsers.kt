package ie.setu.helpers

import ie.setu.domain.User
import java.util.concurrent.atomic.AtomicInteger

private val userCounter = AtomicInteger()

/** A registered, logged-in user together with their bearer token. */
data class TestUser(val user: User, val token: String)

/** Registers and logs in a fresh user with a unique email. */
fun registerTestUser(origin: String, name: String = VALID_NAME): TestUser {
    val email = "user-${userCounter.incrementAndGet()}@test.com"
    val (user, token) = AuthApi.registerAndLogin(origin, name, email, VALID_PASSWORD)
    return TestUser(user, token)
}

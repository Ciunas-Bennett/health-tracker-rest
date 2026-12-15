package ie.setu.controllers

import ie.setu.domain.User
import ie.setu.domain.repository.UserDAO
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

class UserControllerMockTest {

    private val currentUser = User(id = 42, name = "Test User", email = "test@example.com")

    /** A relaxed Context mock carrying an authenticated user (as the auth filter would). */
    private fun authenticatedContext(): Context {
        val context = mockk<Context>(relaxed = true)
        every { context.attribute<User>("currentUser") } returns currentUser
        return context
    }

    @Test
    fun `getting a user by id when it doesn't exist returns 404`() {
        val userDao = mockk<UserDAO>()
        val context = authenticatedContext()
        val controller = UserController(userDao)

        every { context.pathParam("user-id") } returns "42"
        every { userDao.findById(42) } returns null

        controller.getUserByUserId(context)

        verify { userDao.findById(42) }
        verify { context.status(HttpStatus.NOT_FOUND) }
    }

    @Test
    fun `getting a user by id belonging to another user returns 403 without touching the dao`() {
        val userDao = mockk<UserDAO>()
        val context = authenticatedContext()
        val controller = UserController(userDao)

        every { context.pathParam("user-id") } returns "43"

        controller.getUserByUserId(context)

        verify(exactly = 0) { userDao.findById(any()) }
        verify { context.status(HttpStatus.FORBIDDEN) }
    }
}

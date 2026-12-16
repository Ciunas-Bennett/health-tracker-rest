package ie.setu.controllers

import ie.setu.auth.JwtService
import ie.setu.domain.repository.UserDAO
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jetbrains.exposed.exceptions.ExposedSQLException
import org.jetbrains.exposed.sql.Transaction
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.sql.SQLException

/**
 * The race-proof backstop behind registration: two requests can pass the
 * "does this email exist" check at the same time, so the unique email index
 * has to decide between them. Reaching that branch over HTTP would mean
 * winning a race, so the DAO is stubbed to raise the violation instead.
 *
 * A genuine database failure must stay a server error: reporting it as a 409
 * would tell the user their email is taken when it may not be.
 */
class AuthControllerMockTest {

    private val context = mockk<Context>(relaxed = true)
    private val userDao = mockk<UserDAO>()

    private fun controller() = AuthController(userDao, mockk<JwtService>(relaxed = true))

    private fun registerBody(email: String = "racer@example.com") =
        """{"name":"Racer","email":"$email","password":"password123"}"""

    /** An Exposed failure carrying the given SQLState (23xxx = integrity constraint). */
    private fun exposedFailure(sqlState: String) = ExposedSQLException(
        SQLException("database error", sqlState),
        emptyList(),
        mockk<Transaction>(relaxed = true)
    )

    @Test
    fun `a registration rejected by the email unique index answers 409`() {
        every { context.body() } returns registerBody()
        every { userDao.findByEmail(any()) } returns null
        every { userDao.save(any()) } throws exposedFailure("23505")

        controller().register(context)

        verify { context.status(HttpStatus.CONFLICT) }
    }

    @Test
    fun `a genuine database failure is rethrown instead of being reported as a conflict`() {
        every { context.body() } returns registerBody()
        every { userDao.findByEmail(any()) } returns null
        every { userDao.save(any()) } throws exposedFailure("08006")

        assertThrows(ExposedSQLException::class.java) {
            controller().register(context)
        }

        verify(exactly = 0) { context.status(HttpStatus.CONFLICT) }
    }

    @Test
    fun `a save that reports no id answers 409 rather than a 201 without a stored user`() {
        every { context.body() } returns registerBody()
        every { userDao.findByEmail(any()) } returns null
        every { userDao.save(any()) } returns null

        controller().register(context)

        verify { context.status(HttpStatus.CONFLICT) }
    }
}

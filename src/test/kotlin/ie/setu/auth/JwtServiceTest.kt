package ie.setu.auth

import ie.setu.domain.User
import ie.setu.helpers.TEST_JWT_SECRET
import io.jsonwebtoken.JwtException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class JwtServiceTest {

    private val jwtService = JwtService(TEST_JWT_SECRET)
    private val user = User(id = 42, name = "Test User", email = "test@example.com", passwordHash = "hash")

    @Test
    fun `generate and verify round-trips the subject and email claim`() {
        val token = jwtService.generateToken(user)

        val claims = jwtService.verifyToken(token)

        assertEquals(user.id.toString(), claims.subject)
        assertEquals(user.email, claims[JwtService.CLAIM_EMAIL])
    }

    @Test
    fun `an expired token fails verification`() {
        val expiredToken = jwtService.generateToken(user, expiresInSeconds = -60)

        assertThrows(JwtException::class.java) {
            jwtService.verifyToken(expiredToken)
        }
    }

    @Test
    fun `a tampered token fails verification`() {
        val token = jwtService.generateToken(user)
        val tampered = token.dropLast(2) + if (token.endsWith("aa")) "bb" else "aa"

        assertThrows(JwtException::class.java) {
            jwtService.verifyToken(tampered)
        }
    }

    @Test
    fun `a token signed with a different secret fails verification`() {
        val token = jwtService.generateToken(user)
        val otherService = JwtService("another-secret-0123456789abcdef0123456789abcdef")

        assertThrows(JwtException::class.java) {
            otherService.verifyToken(token)
        }
    }
}

package ie.setu.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PasswordHasherTest {

    private val plainPassword = "correct horse battery staple"

    @Test
    fun `hash differs from the plain password`() {
        val hash = PasswordHasher.hash(plainPassword)

        assertNotEquals(plainPassword, hash)
    }

    @Test
    fun `hashing is salted - the same password hashes differently twice`() {
        val hash1 = PasswordHasher.hash(plainPassword)
        val hash2 = PasswordHasher.hash(plainPassword)

        assertNotEquals(hash1, hash2)
    }

    @Test
    fun `matches returns true for the correct password`() {
        val hash = PasswordHasher.hash(plainPassword)

        assertTrue(PasswordHasher.matches(plainPassword, hash))
    }

    @Test
    fun `matches returns false for a wrong password`() {
        val hash = PasswordHasher.hash(plainPassword)

        assertFalse(PasswordHasher.matches("wrong password", hash))
    }

    @Test
    fun `matches returns false when no hash exists (pre-authentication user)`() {
        assertFalse(PasswordHasher.matches(plainPassword, null))
    }
}

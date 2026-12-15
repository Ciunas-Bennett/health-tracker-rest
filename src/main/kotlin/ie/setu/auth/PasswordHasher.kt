package ie.setu.auth

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

/**
 * BCrypt password hashing - the de-facto standard for storing passwords:
 * salted, deliberately slow, and verify-only (the plain password can never
 * be recovered from the hash).
 */
object PasswordHasher {

    private val encoder = BCryptPasswordEncoder()

    fun hash(plainPassword: String): String =
        encoder.encode(plainPassword) ?: error("BCrypt hashing failed")

    /** Constant-time verification; a missing hash (pre-auth user) never matches. */
    fun matches(plainPassword: String, passwordHash: String?): Boolean =
        passwordHash != null && encoder.matches(plainPassword, passwordHash)
}

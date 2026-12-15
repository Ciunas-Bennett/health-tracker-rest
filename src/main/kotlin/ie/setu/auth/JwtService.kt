package ie.setu.auth

import ie.setu.domain.User
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import java.time.Instant
import java.util.Date
import javax.crypto.SecretKey

/**
 * Issues and verifies the HMAC-SHA256 signed JSON Web Tokens used for
 * authentication. The token carries the user id (subject) and email, and
 * expires after [TOKEN_TTL_SECONDS].
 */
class JwtService(secret: String) {

    private val key: SecretKey = Keys.hmacShaKeyFor(secret.toByteArray())

    fun generateToken(user: User, expiresInSeconds: Long = TOKEN_TTL_SECONDS): String =
        Jwts.builder()
            .subject(user.id.toString())
            .claim(CLAIM_EMAIL, user.email)
            .issuedAt(Date.from(Instant.now()))
            .expiration(Date.from(Instant.now().plusSeconds(expiresInSeconds)))
            .signWith(key)
            .compact()

    /**
     * Verifies signature and expiry and returns the claims.
     * @throws io.jsonwebtoken.JwtException when the token is malformed,
     *         signed with another key, or expired.
     */
    fun verifyToken(token: String): Claims =
        Jwts.parser()
            .verifyWith(key)
            .build()
            .parseSignedClaims(token)
            .payload

    companion object {
        const val CLAIM_EMAIL = "email"
        const val TOKEN_TTL_SECONDS = 24 * 60 * 60L
    }
}

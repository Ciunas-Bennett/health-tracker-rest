package ie.setu.controllers

import com.fasterxml.jackson.core.JacksonException
import ie.setu.auth.AuthResponse
import ie.setu.auth.JwtService
import ie.setu.auth.LoginRequest
import ie.setu.auth.PasswordHasher
import ie.setu.auth.RegisterRequest
import ie.setu.domain.User
import ie.setu.domain.repository.UserDAO
import ie.setu.utils.isIntegrityConstraintViolation
import ie.setu.utils.jsonToObject
import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiRequestBody
import io.javalin.openapi.OpenApiResponse
import org.jetbrains.exposed.exceptions.ExposedSQLException

private val logger = KotlinLogging.logger {}

/**
 * Handles the authentication endpoints: register, enroll, login and logout.
 *
 * Registration validates the input, hashes the password with BCrypt and
 * stores the user. Enrollment gives accounts that predate authentication a
 * password so their existing data stays reachable. Login verifies the
 * credentials and returns a signed JWT. Logout is stateless - the client
 * simply discards the token.
 */
class AuthController(
    private val userDao: UserDAO = UserDAO(),
    private val jwtService: JwtService
) {

    /** Parses the JSON body, answering 400 on malformed input or a JSON null body. */
    private inline fun <reified T : Any> parseBody(ctx: Context): T? {
        if (ctx.body().trim() == "null") {
            // a JSON null body deserializes to null instead of throwing
            ctx.status(HttpStatus.BAD_REQUEST).json(mapOf("message" to "Invalid request body"))
            return null
        }
        return try {
            jsonToObject<T>(ctx.body())
        } catch (e: JacksonException) {
            logger.debug(e) { "Rejecting a malformed request body" }
            ctx.status(HttpStatus.BAD_REQUEST).json(mapOf("message" to "Invalid request body"))
            null
        }
    }

    /** @return a rejection message when the password is unacceptable, else null. */
    private fun passwordRejection(password: String): String? = when {
        password.length < MIN_PASSWORD_LENGTH ->
            "A password of at least $MIN_PASSWORD_LENGTH characters is required"
        // BCrypt only considers the first 72 bytes of a password
        password.toByteArray(Charsets.UTF_8).size > MAX_PASSWORD_BYTES ->
            "Passwords longer than $MAX_PASSWORD_BYTES bytes are not supported"
        else -> null
    }

    /**
     * Validates a registration request.
     * @return the rejection status and message, or null when the request is acceptable.
     */
    private fun registrationRejection(request: RegisterRequest): Pair<HttpStatus, String>? {
        val passwordProblem = passwordRejection(request.password)
        return when {
            request.name.isBlank() || !request.email.contains('@') ->
                HttpStatus.BAD_REQUEST to "A name and a valid email are required"
            passwordProblem != null ->
                HttpStatus.BAD_REQUEST to passwordProblem
            userDao.findByEmail(request.email) != null ->
                HttpStatus.CONFLICT to "A user with that email already exists"
            else -> null
        }
    }

    @OpenApi(
        path = "/api/auth/register",
        methods = [HttpMethod.POST],
        summary = "Register a new user",
        operationId = "register",
        tags = ["Auth"],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = RegisterRequest::class)],
            required = true,
            description = "The name, email and password of the user to register"
        ),
        responses = [
            OpenApiResponse(
                status = "201",
                content = [OpenApiContent(from = User::class)],
                description = "The user has been created"
            ),
            OpenApiResponse(status = "400", description = "Invalid registration details"),
            OpenApiResponse(status = "409", description = "A user with that email already exists")
        ]
    )
    fun register(ctx: Context) {
        val request = parseBody<RegisterRequest>(ctx) ?: return

        val rejection = registrationRejection(request)
        if (rejection != null) {
            ctx.status(rejection.first).json(mapOf("message" to rejection.second))
            return
        }

        val user = User(
            id = 0,
            name = request.name,
            email = request.email,
            passwordHash = PasswordHasher.hash(request.password)
        )
        // the unique email index is the race-proof backstop to the check above
        val userId = try {
            userDao.save(user)
        } catch (e: ExposedSQLException) {
            if (!e.isIntegrityConstraintViolation()) {
                // a genuine database failure is not a duplicate email
                throw e
            }
            logger.debug(e) { "The email uniqueness constraint rejected a registration" }
            null
        }
        if (userId == null) {
            ctx.status(HttpStatus.CONFLICT).json(
                mapOf("message" to "A user with that email already exists")
            )
        } else {
            user.id = userId
            ctx.status(HttpStatus.CREATED).json(user)
        }
    }

    @OpenApi(
        path = "/api/auth/enroll",
        methods = [HttpMethod.POST],
        summary = "Set a password for a pre-authentication account",
        operationId = "enroll",
        tags = ["Auth"],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = LoginRequest::class)],
            required = true,
            description = "The email of the existing account and the password to set for it"
        ),
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = AuthResponse::class)],
                description = "The account now has a password; the response contains the JWT and the user"
            ),
            OpenApiResponse(status = "400", description = "Invalid request body or password"),
            OpenApiResponse(status = "404", description = "No account exists with that email"),
            OpenApiResponse(status = "409", description = "The account already has a password - log in instead")
        ]
    )
    fun enroll(ctx: Context) {
        val request = parseBody<LoginRequest>(ctx) ?: return

        val user = userDao.findByEmail(request.email)
        val passwordProblem = passwordRejection(request.password)
        val rejection = when {
            user == null ->
                HttpStatus.NOT_FOUND to "No account exists with that email"
            passwordProblem != null ->
                HttpStatus.BAD_REQUEST to passwordProblem
            else -> null
        }
        if (rejection != null) {
            ctx.status(rejection.first).json(mapOf("message" to rejection.second))
            return
        }

        // atomic claim: exactly one concurrent request can set this password,
        // and only the request that changed the row receives a token
        val updated = user!!.copy(passwordHash = PasswordHasher.hash(request.password))
        if (userDao.claimPasswordHash(updated.id, updated.passwordHash!!)) {
            ctx.status(HttpStatus.OK).json(AuthResponse(jwtService.generateToken(updated), updated))
        } else {
            ctx.status(HttpStatus.CONFLICT).json(
                mapOf("message" to "That account already has a password - log in instead")
            )
        }
    }

    @OpenApi(
        path = "/api/auth/login",
        methods = [HttpMethod.POST],
        summary = "Log in with email and password",
        operationId = "login",
        tags = ["Auth"],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = LoginRequest::class)],
            required = true,
            description = "The email and password to log in with"
        ),
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = AuthResponse::class)],
                description = "Authentication succeeded; the response contains the JWT and the user"
            ),
            OpenApiResponse(status = "400", description = "Invalid request body"),
            OpenApiResponse(status = "401", description = "Invalid email or password")
        ]
    )
    fun login(ctx: Context) {
        val request = parseBody<LoginRequest>(ctx) ?: return

        val user = userDao.findByEmail(request.email)
        if (user == null || !PasswordHasher.matches(request.password, user.passwordHash)) {
            // same message for unknown email and wrong password - do not reveal which
            ctx.status(HttpStatus.UNAUTHORIZED).json(
                mapOf("message" to "Invalid email or password")
            )
            return
        }
        ctx.status(HttpStatus.OK).json(AuthResponse(jwtService.generateToken(user), user))
    }

    @OpenApi(
        path = "/api/auth/logout",
        methods = [HttpMethod.POST],
        summary = "Log out",
        operationId = "logout",
        tags = ["Auth"],
        responses = [
            OpenApiResponse(status = "200", description = "Logged out; the client discards the token")
        ]
    )
    fun logout(ctx: Context) {
        // JWTs are stateless: there is no server-side session to invalidate.
        // The client discards the token; tokens expire naturally after 24h.
        ctx.status(HttpStatus.OK).json(
            mapOf("message" to "Logged out - discard the token on the client")
        )
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val MAX_PASSWORD_BYTES = 72
    }
}

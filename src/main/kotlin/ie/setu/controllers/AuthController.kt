package ie.setu.controllers

import ie.setu.auth.AuthResponse
import ie.setu.auth.JwtService
import ie.setu.auth.LoginRequest
import ie.setu.auth.PasswordHasher
import ie.setu.auth.RegisterRequest
import ie.setu.domain.User
import ie.setu.domain.repository.UserDAO
import ie.setu.utils.jsonToObject
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiRequestBody
import io.javalin.openapi.OpenApiResponse

/**
 * Handles the authentication endpoints: register, login and logout.
 *
 * Registration validates the input, hashes the password with BCrypt and
 * stores the user. Login verifies the credentials and returns a signed
 * JWT. Logout is stateless - the client simply discards the token.
 */
class AuthController(
    private val userDao: UserDAO = UserDAO(),
    private val jwtService: JwtService
) {

    @OpenApi(
        path = "/api/auth/register",
        methods = [HttpMethod.POST],
        summary = "Register a new user",
        operationId = "register",
        tags = ["Auth"],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = RegisterRequest::class)],
            required = true,
            description = "The name, email and password (min 8 characters) of the user to register"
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
        val request = jsonToObject<RegisterRequest>(ctx.body())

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
        val userId = userDao.save(user)
        if (userId == null) {
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(
                mapOf("message" to "Could not save the user")
            )
            return
        }
        user.id = userId
        ctx.status(HttpStatus.CREATED).json(user)
    }

    /**
     * Validates a registration request.
     * @return the rejection status and message, or null when the request is acceptable.
     */
    private fun registrationRejection(request: RegisterRequest): Pair<HttpStatus, String>? = when {
        request.name.isBlank() || !request.email.contains('@') ||
            request.password.length < MIN_PASSWORD_LENGTH ->
            HttpStatus.BAD_REQUEST to
                "A name, a valid email and a password of at least " +
                "$MIN_PASSWORD_LENGTH characters are required"
        userDao.findByEmail(request.email) != null ->
            HttpStatus.CONFLICT to "A user with that email already exists"
        else -> null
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
            OpenApiResponse(status = "401", description = "Invalid email or password")
        ]
    )
    fun login(ctx: Context) {
        val request = jsonToObject<LoginRequest>(ctx.body())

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
    }
}

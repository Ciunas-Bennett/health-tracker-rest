package ie.setu.controllers

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import ie.setu.auth.currentUser
import ie.setu.badges.BadgeService
import ie.setu.domain.Badge
import ie.setu.domain.User
import ie.setu.domain.repository.BadgeDAO
import ie.setu.domain.repository.UserDAO
import ie.setu.utils.isIntegrityConstraintViolation
import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiParam
import io.javalin.openapi.OpenApiRequestBody
import io.javalin.openapi.OpenApiResponse
import org.jetbrains.exposed.exceptions.ExposedSQLException

private val logger = KotlinLogging.logger {}

/**
 * Handles the HTTP requests for the user endpoints.
 *
 * All endpoints are owner-scoped: the authenticated user may only read,
 * update or delete their own details. User creation happens through
 * POST /api/auth/register.
 */
class UserController(
    private val userDao: UserDAO = UserDAO(),
    private val badgeDAO: BadgeDAO = BadgeDAO(),
    private val badgeService: BadgeService = BadgeService()
) {

    @OpenApi(
        path = "/api/users",
        methods = [HttpMethod.GET],
        summary = "Get the authenticated user",
        operationId = "getAllUsers",
        tags = ["Users"],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = Array<User>::class)],
                description = "A single-element list containing the authenticated user"
            )
        ]
    )
    fun getAllUsers(ctx: Context) {
        // owner-scoped: a user can only see their own details
        ctx.status(HttpStatus.OK).json(listOf(ctx.currentUser))
    }


    @OpenApi(
        path = "/api/users/{user-id}",
        methods = [HttpMethod.GET],
        summary = "Get a user by ID (own details only)",
        operationId = "getUserByUserId",
        tags = ["Users"],
        pathParams = [OpenApiParam(name = "user-id", type = Int::class, required = true, description = "The user ID")],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = User::class)],
                description = "The user with the specified ID"
            ),
            OpenApiResponse(status = "403", description = "The user id is not the authenticated user's own"),
            OpenApiResponse(status = "404", description = "User not found")
        ]
    )
    fun getUserByUserId(ctx: Context) {
        val user = ctx.currentUser
        val userId = ctx.pathParam("user-id").toInt()
        if (userId != user.id) {
            ctx.status(HttpStatus.FORBIDDEN).json(
                mapOf("message" to "You can only access your own user details")
            )
            return
        }
        val found = userDao.findById(userId)
        if (found != null) {
            ctx.json(found)
            ctx.status(HttpStatus.OK)
        }
        else {
            ctx.status(HttpStatus.NOT_FOUND)
        }
    }

    @OpenApi(
        path = "/api/users/email/{email}",
        methods = [HttpMethod.GET],
        summary = "Get a user by email (own details only)",
        operationId = "getUserByEmail",
        tags = ["Users"],
        pathParams = [
            OpenApiParam(name = "email", type = String::class, required = true, description = "The user's email")
        ],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = User::class)],
                description = "The user with the specified email"
            ),
            OpenApiResponse(status = "403", description = "The email is not the authenticated user's own"),
            OpenApiResponse(status = "404", description = "User not found")
        ]
    )
    fun getUserByEmail(ctx: Context) {
        val user = ctx.currentUser
        val email = ctx.pathParam("email")
        if (email != user.email) {
            ctx.status(HttpStatus.FORBIDDEN).json(
                mapOf("message" to "You can only access your own user details")
            )
            return
        }
        // return the authenticated account itself - never a row looked up by
        // (mutable, possibly duplicated) email
        ctx.json(user)
        ctx.status(HttpStatus.OK)
    }

    @OpenApi(
        path = "/api/users/{user-id}",
        methods = [HttpMethod.DELETE],
        summary = "Delete a user by ID (own account only)",
        operationId = "deleteUser",
        tags = ["Users"],
        pathParams = [OpenApiParam(name = "user-id", type = Int::class, required = true, description = "The user ID")],
        responses = [
            OpenApiResponse(status = "204", description = "The user has been deleted"),
            OpenApiResponse(status = "403", description = "The user id is not the authenticated user's own"),
            OpenApiResponse(status = "404", description = "User not found")
        ]
    )
    fun deleteUser(ctx: Context) {
        val user = ctx.currentUser
        val userId = ctx.pathParam("user-id").toInt()
        if (userId != user.id) {
            ctx.status(HttpStatus.FORBIDDEN).json(
                mapOf("message" to "You can only delete your own account")
            )
            return
        }
        if (userDao.delete(userId) != 0)
            ctx.status(HttpStatus.NO_CONTENT)
        else
            ctx.status(HttpStatus.NOT_FOUND)
    }

    @OpenApi(
        path = "/api/users/{user-id}",
        methods = [HttpMethod.PATCH],
        summary = "Update a user by ID (own details only)",
        operationId = "updateUser",
        tags = ["Users"],
        pathParams = [OpenApiParam(name = "user-id", type = Int::class, required = true, description = "The user ID")],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = User::class)],
            required = true,
            description = "The updated user details"
        ),
        responses = [
            OpenApiResponse(status = "204", description = "The user has been updated"),
            OpenApiResponse(status = "403", description = "The user id is not the authenticated user's own"),
            OpenApiResponse(status = "404", description = "User not found")
        ]
    )
    fun updateUser(ctx: Context) {
        val user = ctx.currentUser
        val userId = ctx.pathParam("user-id").toInt()
        if (userId != user.id) {
            ctx.status(HttpStatus.FORBIDDEN).json(
                mapOf("message" to "You can only update your own user details")
            )
            return
        }
        val mapper = jacksonObjectMapper()
        val userUpdates = mapper.readValue<User>(ctx.body())
        // the unique email index is the race-proof backstop to any check-then-write
        val rowsUpdated: Int? = try {
            userDao.update(userId, userUpdates)
        } catch (e: ExposedSQLException) {
            if (!e.isIntegrityConstraintViolation()) {
                // a genuine database failure is not an email conflict
                throw e
            }
            logger.debug(e) { "The email uniqueness constraint rejected an update" }
            null
        }
        when (rowsUpdated) {
            null ->
                ctx.status(HttpStatus.CONFLICT).json(
                    mapOf("message" to "That email is already in use")
                )
            0 -> ctx.status(HttpStatus.NOT_FOUND)
            else -> ctx.status(HttpStatus.NO_CONTENT)
        }
    }

    /**
     * Returns the badges the user has earned, oldest milestone first.
     *
     * Responds with 200 and the list (empty until a first milestone is
     * reached), 400 when the id is not a number and 403 when the id is not the
     * authenticated user's own.
     */
    @OpenApi(
        path = "/api/users/{user-id}/badges",
        methods = [HttpMethod.GET],
        summary = "Get a user's earned badges (own badges only)",
        operationId = "getUserBadges",
        tags = ["Badges"],
        pathParams = [
            OpenApiParam(
                name = "user-id",
                type = Int::class,
                required = true,
                description = "The user ID"
            )
        ],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = Array<Badge>::class)],
                description = "The badges earned so far, oldest milestone first"
            ),
            OpenApiResponse(status = "400", description = "The user id is not a number"),
            OpenApiResponse(status = "403", description = "The user id is not the authenticated user's own")
        ]
    )
    fun getUserBadges(ctx: Context) {
        val userId = ctx.pathParam("user-id").toIntOrNull()
        if (userId == null) {
            ctx.status(HttpStatus.BAD_REQUEST).json(mapOf("message" to "The user id must be a number"))
            return
        }
        if (userId != ctx.currentUser.id) {
            ctx.status(HttpStatus.FORBIDDEN).json(mapOf("message" to "You can only view your own badges"))
            return
        }
        // a milestone that was reached but never generated (activity logged
        // before the feature existed, or a check lost to a pod restart) is
        // queued here; the page shows it on its next load
        badgeService.ensureBadges(userId)
        ctx.status(HttpStatus.OK).json(badgeDAO.findByUserId(userId))
    }

}

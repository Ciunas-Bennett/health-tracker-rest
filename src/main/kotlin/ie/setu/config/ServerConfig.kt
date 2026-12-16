package ie.setu.config

import ie.setu.auth.ApiRole
import ie.setu.auth.JwtService
import ie.setu.controllers.ActivityController
import ie.setu.controllers.AuthController
import ie.setu.controllers.GoalController
import ie.setu.controllers.TimelineController
import ie.setu.controllers.UserController
import ie.setu.domain.User
import ie.setu.domain.repository.UserDAO
import ie.setu.utils.jsonObjectMapper
import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.Javalin
import io.javalin.config.JavalinConfig
import io.javalin.http.HttpResponseException
import io.javalin.http.HttpStatus
import io.javalin.http.UnauthorizedResponse
import io.javalin.json.JavalinJackson
import io.javalin.openapi.plugin.OpenApiPlugin
import io.javalin.openapi.plugin.redoc.ReDocPlugin
import io.javalin.openapi.plugin.swagger.SwaggerPlugin
import io.jsonwebtoken.JwtException
import java.util.UUID

private const val DEFAULT_PORT = 8080
private const val DEFAULT_WEB_ORIGIN = "http://localhost:5173"

private val logger = KotlinLogging.logger {}

/**
 * The token-signing secret. In production it comes from the JWT_SECRET
 * environment variable (at least 32 characters); without it a random secret
 * is generated per start, so tokens are invalidated on restart (development).
 */
private fun jwtSecretFromEnv(): String {
    val secret = System.getenv("JWT_SECRET")
    if (secret != null) {
        return secret
    }
    logger.warn { "JWT_SECRET not set - using a random development secret; tokens are invalidated on restart" }
    return UUID.randomUUID().toString() + UUID.randomUUID()
}

class ServerConfig(private val jwtSecret: String = jwtSecretFromEnv()) {

    private val userDAO = UserDAO()
    private val jwtService = JwtService(jwtSecret)
    private val userController = UserController()
    private val activityController = ActivityController()
    private val goalController = GoalController()
    private val timelineController = TimelineController()
    private val authController = AuthController(userDAO, jwtService)

    private fun getRemoteAssignedPort(): Int {
        val remotePort = System.getenv("PORT")
        return if (remotePort != null) {
            Integer.parseInt(remotePort)
        } else DEFAULT_PORT
    }

    fun startJavalinService(port: Int = getRemoteAssignedPort()): Javalin {

        val app = Javalin.create { config ->
            config.registerPlugin(OpenApiPlugin { openapi ->
                openapi.withDefinitionConfiguration { _, builder ->
                    builder.info { info ->
                        info.title("Health Tracker API")
                        info.version("1.0.0")
                        info.description(
                            "This API provides endpoints for handling CRUD operations on the Health Tracker data."
                        )
                    }
                }
            })
            config.registerPlugin(SwaggerPlugin())
            config.registerPlugin(ReDocPlugin())
            config.jsonMapper(
                JavalinJackson(jsonObjectMapper())
            )
            // render 401/403/... responses as JSON carrying status and message
            config.routes.exception(HttpResponseException::class.java) { e, ctx ->
                ctx.status(e.status).json(
                    mapOf("status" to e.status, "message" to (e.message ?: "HTTP error"))
                )
            }
            config.routes.exception(Exception::class.java) { e, ctx ->
                logger.error(e) { "Unhandled exception" }
                ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(
                    mapOf("message" to "Internal server error")
                )
            }
            config.routes.error(HttpStatus.NOT_FOUND) { ctx ->
                ctx.json("404 - Not Found")
            }
            enableCorsForWebOrigins(config)
            requireAuthenticationForRoleRoutes(config)
            registerRoutes(config)

            // Serves the Swagger UI and ReDoc webjars used by the API documentation routes
            config.staticFiles.add("/META-INF/resources")

        }.start(port)
        return app
    }

    /**
     * Guards every route that declares a role: the request must carry a valid
     * Bearer token. The authenticated user is attached to the context as
     * "currentUser" for the owner-scoping in the controllers.
     */
    private fun requireAuthenticationForRoleRoutes(config: JavalinConfig) {
        config.routes.beforeMatched { ctx ->
            if (ctx.routeRoles().isEmpty()) {
                return@beforeMatched
            }
            val token = ctx.header("Authorization")?.removePrefix("Bearer ")
            if (token.isNullOrBlank()) {
                throw UnauthorizedResponse("Authentication required")
            }
            ctx.attribute("currentUser", authenticate(token))
        }
    }

    /**
     * Verifies the bearer token and returns the user it belongs to.
     * @throws UnauthorizedResponse when the token is invalid, expired, or its
     *         user no longer exists.
     */
    private fun authenticate(token: String): User {
        val claims = try {
            jwtService.verifyToken(token)
        } catch (e: JwtException) {
            logger.debug(e) { "Rejected an invalid or expired token" }
            throw UnauthorizedResponse("Invalid or expired token")
        }
        return userDAO.findById(claims.subject.toInt())
            ?: throw UnauthorizedResponse("Unknown user")
    }

    private fun enableCorsForWebOrigins(config: JavalinConfig) {
        config.bundledPlugins.enableCors { cors ->
            cors.addRule { rule ->
                webOrigins().forEach { origin ->
                    rule.defaultScheme = origin.substringBefore("://")
                    rule.allowHost(origin.substringAfter("://"))
                }
            }
        }
    }

    // Comma-separated list of allowed origins, e.g. "https://ciunas-bennett.github.io,http://localhost:5173".
    // Defaults to the Vite dev server origin when unset.
    private fun webOrigins(): List<String> {
        val webOrigin = System.getenv("WEB_ORIGIN")
            ?: return listOf(DEFAULT_WEB_ORIGIN)
        return webOrigin.split(",")
            .map(String::trim)
            .filter(String::isNotEmpty)
            .ifEmpty { listOf(DEFAULT_WEB_ORIGIN) }
    }

    private fun registerRoutes(config: JavalinConfig) {
        // authentication endpoints (public)
        config.routes.post("/api/auth/register", authController::register)
        config.routes.post("/api/auth/enroll", authController::enroll)
        config.routes.post("/api/auth/login", authController::login)
        config.routes.post("/api/auth/logout", authController::logout)

        //USERS - API CRUD (authenticated; owner-scoped in the controller)
        config.routes.get("/api/users", userController::getAllUsers, ApiRole.USER)
        config.routes.get("/api/users/{user-id}", userController::getUserByUserId, ApiRole.USER)
        config.routes.get("/api/users/email/{email}", userController::getUserByEmail, ApiRole.USER)
        // user creation moved to POST /api/auth/register (password required)
        config.routes.delete("/api/users/{user-id}", userController::deleteUser, ApiRole.USER)
        config.routes.patch("/api/users/{user-id}", userController::updateUser, ApiRole.USER)
        config.routes.get(
            "/api/users/{user-id}/activities",
            activityController::getActivitiesByUserId,
            ApiRole.USER
        )
        config.routes.delete(
            "/api/users/{user-id}/activities",
            activityController::deleteActivitiesByUserId,
            ApiRole.USER
        )

                //ACTIVITIES - API CRUD (authenticated; owner-scoped in the controller)
                config.routes.get("/api/activities", activityController::getAllActivities, ApiRole.USER)
                config.routes.post("/api/activities", activityController::addActivity, ApiRole.USER)
                        config.routes.get(
                            "/api/activities/{activity-id}",
                            activityController::getActivitiesByActivityId,
                            ApiRole.USER
                        )
                        config.routes.delete(
                            "/api/activities/{activity-id}",
                            activityController::deleteActivityByActivityId,
                            ApiRole.USER
                        )
                config.routes.patch("/api/activities/{activity-id}", activityController::updateActivity, ApiRole.USER)
        
        //GOALS - API CRUD (authenticated; owner-scoped in the controller)
        config.routes.get("/api/goals", goalController::getGoals, ApiRole.USER)
        config.routes.post("/api/goals", goalController::addGoal, ApiRole.USER)
        config.routes.get("/api/goals/{goal-id}", goalController::getGoalByGoalId, ApiRole.USER)
        config.routes.get(
            "/api/goals/{goal-id}/progress",
            goalController::getGoalProgress,
            ApiRole.USER
        )
        config.routes.patch("/api/goals/{goal-id}", goalController::updateGoal, ApiRole.USER)
        config.routes.delete("/api/goals/{goal-id}", goalController::deleteGoal, ApiRole.USER)

        registerTimelineRoutes(config)

        // Service info landing replacing the removed Vue home page
        config.routes.get("/") { ctx ->
            ctx.json(
                mapOf(
                    "service" to "Health Tracker API",
                    "version" to "1.0.0",
                    "documentation" to mapOf(
                        "swagger" to "/swagger",
                        "redoc" to "/redoc",
                        "openapi" to "/openapi"
                    )
                )
            )
        }
    }

    private fun registerTimelineRoutes(config: JavalinConfig) {
        //TIMELINE - read-only chart aggregations (authenticated; owner-scoped)
        config.routes.get("/api/timeline/activities", timelineController::getActivityTimeline, ApiRole.USER)
        config.routes.get(
            "/api/goals/{goal-id}/timeline",
            timelineController::getGoalTimeline,
            ApiRole.USER
        )
    }
}

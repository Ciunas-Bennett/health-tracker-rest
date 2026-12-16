package ie.setu.controllers

import ie.setu.auth.currentUser
import ie.setu.badges.BadgeService
import ie.setu.domain.Activity
import ie.setu.domain.repository.ActivityDAO
import ie.setu.utils.jsonToObject
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiParam
import io.javalin.openapi.OpenApiRequestBody
import io.javalin.openapi.OpenApiResponse

/**
 * Handles the HTTP requests for the activity endpoints.
 *
 * All endpoints are owner-scoped: the authenticated user only sees,
 * creates, updates and deletes their own activities. Newly added
 * activities are always assigned to the authenticated user.
 */
class ActivityController(
    private val activityDAO: ActivityDAO = ActivityDAO(),
    private val badgeService: BadgeService = BadgeService()
) {
    /**
     * Returns the authenticated user's activities.
     *
     * Responds with 200 if the user has activities, otherwise 404.
     */
    @OpenApi(
        path = "/api/activities",
        methods = [HttpMethod.GET],
        summary = "Get the authenticated user's activities",
        operationId = "getAllActivities",
        tags = ["Activities"],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = Array<Activity>::class)],
                description = "A list of the authenticated user's activities"
            ),
            OpenApiResponse(status = "404", description = "The user has no activities")
        ]
    )
    fun getAllActivities(ctx: Context) {
        // owner-scoped: only the authenticated user's activities are returned
        val activities = activityDAO.findByUserId(ctx.currentUser.id)
        if (activities.isNotEmpty()) {
            ctx.status(HttpStatus.OK)
        }
        else {
            ctx.status(HttpStatus.NOT_FOUND)
        }
        ctx.json(activities)
    }

    /**
     * Returns the activities of the user identified by the `user-id` path
     * parameter - which must be the authenticated user.
     *
     * Responds with 403 for any other user id, 200 if the user has
     * activities, otherwise 404.
     */
    @OpenApi(
        path = "/api/users/{user-id}/activities",
        methods = [HttpMethod.GET],
        summary = "Get all activities for a user (own activities only)",
        operationId = "getActivitiesByUserId",
        tags = ["Activities"],
        pathParams = [OpenApiParam(name = "user-id", type = Int::class, required = true, description = "The user ID")],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = Array<Activity>::class)],
                description = "A list of activities for the specified user"
            ),
            OpenApiResponse(status = "403", description = "The user id is not the authenticated user's own"),
            OpenApiResponse(status = "404", description = "The user has no activities")
        ]
    )
    fun getActivitiesByUserId(ctx: Context) {
        val user = ctx.currentUser
        val userId = pathIdOrNull(ctx, "user-id") ?: return
        if (userId != user.id) {
            ctx.status(HttpStatus.FORBIDDEN).json(
                mapOf("message" to "You can only access your own activities")
            )
            return
        }
        val activities = activityDAO.findByUserId(userId)
        if (activities.isNotEmpty()) {
            ctx.json(activities)
            ctx.status(HttpStatus.OK)
        }
        else {
            ctx.status(HttpStatus.NOT_FOUND)
        }
    }

    /**
     * Returns the activity identified by the `activity-id` path parameter,
     * provided it belongs to the authenticated user.
     *
     * Responds with 200 if the activity exists and is owned, 404 if it does
     * not exist, 403 if it belongs to another user.
     */
    @OpenApi(
        path = "/api/activities/{activity-id}",
        methods = [HttpMethod.GET],
        summary = "Get an activity by ID (own activities only)",
        operationId = "getActivitiesByActivityId",
        tags = ["Activities"],
        pathParams = [
            OpenApiParam(name = "activity-id", type = Int::class, required = true, description = "The activity ID")
        ],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = Activity::class)],
                description = "The activity with the specified ID"
            ),
            OpenApiResponse(status = "403", description = "The activity belongs to another user"),
            OpenApiResponse(status = "404", description = "Activity not found")
        ]
    )
    fun getActivitiesByActivityId(ctx: Context) {
        val activityId = pathIdOrNull(ctx, "activity-id") ?: return
        val activity = activityDAO.findByActivityId(activityId)
        when {
            activity == null -> ctx.status(HttpStatus.NOT_FOUND)
            activity.userId != ctx.currentUser.id ->
                ctx.status(HttpStatus.FORBIDDEN).json(
                    mapOf("message" to "You can only access your own activities")
                )
            else -> {
                ctx.json(activity)
                ctx.status(HttpStatus.OK)
            }
        }
    }

    /**
     * Adds the activity supplied as JSON in the request body. The activity
     * is always assigned to the authenticated user, regardless of any user
     * id in the payload.
     *
     * Responds with 201 and the saved activity (including its generated id).
     */
    @OpenApi(
        path = "/api/activities",
        methods = [HttpMethod.POST],
        summary = "Add an activity for the authenticated user",
        operationId = "addActivity",
        tags = ["Activities"],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = Activity::class)],
            required = true,
            description = "The activity to add (the user id is taken from the authenticated user)"
        ),
        responses = [
            OpenApiResponse(
                status = "201",
                content = [OpenApiContent(from = Activity::class)],
                description = "The activity has been created"
            )
        ]
    )
    fun addActivity(ctx: Context) {
        val activity = jsonToObject<Activity>(ctx.body())
        activity.userId = ctx.currentUser.id
        val activityId = activityDAO.save(activity)
        if (activityId != null) {
            activity.id = activityId
            ctx.json(activity)
            ctx.status(HttpStatus.CREATED)
            // the streak check runs in the background: a badge is a bonus and
            // must never delay or fail the activity that earned it
            badgeService.checkForNewBadges(activity.userId)
        }
    }

    /**
     * Deletes the activity identified by the `activity-id` path parameter,
     * provided it belongs to the authenticated user.
     *
     * Responds with 404 if it does not exist, 403 if it belongs to another
     * user, otherwise 204.
     */
    @OpenApi(
        path = "/api/activities/{activity-id}",
        methods = [HttpMethod.DELETE],
        summary = "Delete an activity by ID (own activities only)",
        operationId = "deleteActivityByActivityId",
        tags = ["Activities"],
        pathParams = [
            OpenApiParam(name = "activity-id", type = Int::class, required = true, description = "The activity ID")
        ],
        responses = [
            OpenApiResponse(status = "204", description = "The activity has been deleted"),
            OpenApiResponse(status = "403", description = "The activity belongs to another user"),
            OpenApiResponse(status = "404", description = "Activity not found")
        ]
    )
    fun deleteActivityByActivityId(ctx: Context) {
        val activityId = pathIdOrNull(ctx, "activity-id") ?: return
        val activity = activityDAO.findByActivityId(activityId)
        when {
            activity == null -> ctx.status(HttpStatus.NOT_FOUND)
            activity.userId != ctx.currentUser.id ->
                ctx.status(HttpStatus.FORBIDDEN).json(
                    mapOf("message" to "You can only delete your own activities")
                )
            else -> {
                activityDAO.delete(activity.id)
                ctx.status(HttpStatus.NO_CONTENT)
            }
        }
    }

    /**
     * Deletes all activities of the user identified by the `user-id` path
     * parameter - which must be the authenticated user.
     *
     * Responds with 403 for any other user id, otherwise 204 if any
     * activities were deleted or 404 if there were none.
     */
    @OpenApi(
        path = "/api/users/{user-id}/activities",
        methods = [HttpMethod.DELETE],
        summary = "Delete all activities for a user (own activities only)",
        operationId = "deleteActivitiesByUserId",
        tags = ["Activities"],
        pathParams = [OpenApiParam(name = "user-id", type = Int::class, required = true, description = "The user ID")],
        responses = [
            OpenApiResponse(status = "204", description = "All activities for the user have been deleted"),
            OpenApiResponse(status = "403", description = "The user id is not the authenticated user's own"),
            OpenApiResponse(status = "404", description = "The user has no activities")
        ]
    )
    fun deleteActivitiesByUserId(ctx: Context) {
        val user = ctx.currentUser
        val userId = pathIdOrNull(ctx, "user-id") ?: return
        if (userId != user.id) {
            ctx.status(HttpStatus.FORBIDDEN).json(
                mapOf("message" to "You can only delete your own activities")
            )
            return
        }
        if (activityDAO.deleteByUserId(userId) != 0)
            ctx.status(HttpStatus.NO_CONTENT)
        else
            ctx.status(HttpStatus.NOT_FOUND)
    }

    /**
     * Updates the activity identified by the `activity-id` path parameter
     * with the activity supplied as JSON in the request body, provided it
     * belongs to the authenticated user.
     *
     * Responds with 404 if it does not exist, 403 if it belongs to another
     * user, otherwise 204.
     */
    @OpenApi(
        path = "/api/activities/{activity-id}",
        methods = [HttpMethod.PATCH],
        summary = "Update an activity by ID (own activities only)",
        operationId = "updateActivity",
        tags = ["Activities"],
        pathParams = [
            OpenApiParam(name = "activity-id", type = Int::class, required = true, description = "The activity ID")
        ],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = Activity::class)],
            required = true,
            description = "The updated activity details"
        ),
        responses = [
            OpenApiResponse(status = "204", description = "The activity has been updated"),
            OpenApiResponse(status = "403", description = "The activity belongs to another user"),
            OpenApiResponse(status = "404", description = "Activity not found")
        ]
    )
    fun updateActivity(ctx: Context) {
        val activityId = pathIdOrNull(ctx, "activity-id") ?: return
        val existing = activityDAO.findByActivityId(activityId)
        when {
            existing == null -> ctx.status(HttpStatus.NOT_FOUND)
            existing.userId != ctx.currentUser.id ->
                ctx.status(HttpStatus.FORBIDDEN).json(
                    mapOf("message" to "You can only update your own activities")
                )
            else -> {
                val activity = jsonToObject<Activity>(ctx.body())
                activity.userId = ctx.currentUser.id
                if (activityDAO.update(existing.id, activity) != 0)
                    ctx.status(HttpStatus.NO_CONTENT)
                else
                    ctx.status(HttpStatus.NOT_FOUND)
            }
        }
    }

    /** @return the numeric path parameter, or null when the 400 response was already set. */
    private fun pathIdOrNull(ctx: Context, name: String): Int? {
        val parsed = ctx.pathParam(name).toIntOrNull()
        if (parsed == null) {
            ctx.status(HttpStatus.BAD_REQUEST).json(mapOf("message" to "$name must be a number"))
        }
        return parsed
    }
}

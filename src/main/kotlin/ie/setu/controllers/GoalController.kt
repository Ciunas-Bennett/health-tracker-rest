package ie.setu.controllers

import ie.setu.auth.currentUser
import ie.setu.domain.Goal
import ie.setu.domain.GoalProgress
import ie.setu.domain.GoalRequest
import ie.setu.domain.GoalResponse
import ie.setu.domain.GoalValidator
import ie.setu.domain.toResponse
import ie.setu.domain.repository.GoalDAO
import ie.setu.services.ProgressService
import ie.setu.utils.parseJsonBody
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiParam
import io.javalin.openapi.OpenApiRequestBody
import io.javalin.openapi.OpenApiResponse

/**
 * Handles the HTTP requests for the goal endpoints.
 *
 * All endpoints are owner-scoped: the authenticated user only sees, creates,
 * updates and deletes their own goals. Newly added goals are always assigned
 * to the authenticated user.
 */
class GoalController(
    private val goalDAO: GoalDAO = GoalDAO(),
    private val progressService: ProgressService = ProgressService()
) {

    /**
     * Returns the authenticated user's goals, each with its computed period
     * status. Answers 200 with an empty list when there are none.
     */
    @OpenApi(
        path = "/api/goals",
        methods = [HttpMethod.GET],
        summary = "Get the authenticated user's goals",
        operationId = "getGoals",
        tags = ["Goals"],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = Array<GoalResponse>::class)],
                description = "The authenticated user's goals with their period status"
            )
        ]
    )
    fun getGoals(ctx: Context) {
        val goals = goalDAO.findByUserId(ctx.currentUser.id).map { it.toResponse() }
        ctx.status(HttpStatus.OK).json(goals)
    }

    /**
     * Returns the goal identified by the `goal-id` path parameter, provided
     * it belongs to the authenticated user.
     *
     * Responds with 404 if it does not exist, 403 if it belongs to another
     * user, otherwise 200.
     */
    @OpenApi(
        path = "/api/goals/{goal-id}",
        methods = [HttpMethod.GET],
        summary = "Get a goal by ID (own goals only)",
        operationId = "getGoalByGoalId",
        tags = ["Goals"],
        pathParams = [
            OpenApiParam(name = "goal-id", type = Int::class, required = true, description = "The goal ID")
        ],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = GoalResponse::class)],
                description = "The goal with the specified ID"
            ),
            OpenApiResponse(status = "403", description = "The goal belongs to another user"),
            OpenApiResponse(status = "404", description = "Goal not found")
        ]
    )
    fun getGoalByGoalId(ctx: Context) {
        val goalId = ctx.pathParam("goal-id").toIntOrNull()
        if (goalId == null) {
            ctx.status(HttpStatus.BAD_REQUEST)
                .json(mapOf("message" to "The goal id must be a number"))
            return
        }
        val goal = goalDAO.findByGoalId(goalId)
        when {
            goal == null -> ctx.status(HttpStatus.NOT_FOUND)
            goal.userId != ctx.currentUser.id ->
                ctx.status(HttpStatus.FORBIDDEN).json(
                    mapOf("message" to "You can only access your own goals")
                )
            else -> {
                ctx.json(goal.toResponse())
                ctx.status(HttpStatus.OK)
            }
        }
    }

    /**
     * Adds the goal supplied as JSON in the request body, validated by
     * GoalValidator. The goal is always assigned to the authenticated user.
     *
     * Responds with 201 and the saved goal, or 400 with a validation message.
     */
    @OpenApi(
        path = "/api/goals",
        methods = [HttpMethod.POST],
        summary = "Add a goal for the authenticated user",
        operationId = "addGoal",
        tags = ["Goals"],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = GoalRequest::class)],
            required = true,
            description = "The goal to add (measure, target, started, ended)"
        ),
        responses = [
            OpenApiResponse(
                status = "201",
                content = [OpenApiContent(from = GoalResponse::class)],
                description = "The goal has been created"
            ),
            OpenApiResponse(status = "400", description = "Invalid goal data or malformed body")
        ]
    )
    fun addGoal(ctx: Context) {
        val request = ctx.parseJsonBody<GoalRequest>() ?: return

        val validationMessage = GoalValidator.validate(
            request.measure, request.target, request.started, request.ended
        )
        if (validationMessage != null) {
            ctx.status(HttpStatus.BAD_REQUEST).json(mapOf("message" to validationMessage))
            return
        }

        val goal = toGoal(id = 0, userId = ctx.currentUser.id, request = request)
        val goalId = goalDAO.save(goal)
        if (goalId == null) {
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(
                mapOf("message" to "Could not save the goal")
            )
        } else {
            goal.id = goalId
            ctx.status(HttpStatus.CREATED).json(goal.toResponse())
        }
    }

    /**
     * Updates the goal identified by the `goal-id` path parameter with the
     * validated goal data in the request body, provided it belongs to the
     * authenticated user. The goal's owner never changes.
     *
     * Responds with 404 if it does not exist, 403 if it belongs to another
     * user, 400 on invalid data, otherwise 204.
     */
    @OpenApi(
        path = "/api/goals/{goal-id}",
        methods = [HttpMethod.PATCH],
        summary = "Update a goal by ID (own goals only)",
        operationId = "updateGoal",
        tags = ["Goals"],
        pathParams = [
            OpenApiParam(name = "goal-id", type = Int::class, required = true, description = "The goal ID")
        ],
        requestBody = OpenApiRequestBody(
            content = [OpenApiContent(from = GoalRequest::class)],
            required = true,
            description = "The updated goal data (measure, target, started, ended)"
        ),
        responses = [
            OpenApiResponse(status = "204", description = "The goal has been updated"),
            OpenApiResponse(status = "400", description = "Invalid goal data or malformed body"),
            OpenApiResponse(status = "403", description = "The goal belongs to another user"),
            OpenApiResponse(status = "404", description = "Goal not found")
        ]
    )
    fun updateGoal(ctx: Context) {
        val goalId = ctx.pathParam("goal-id").toIntOrNull()
        if (goalId == null) {
            ctx.status(HttpStatus.BAD_REQUEST)
                .json(mapOf("message" to "The goal id must be a number"))
            return
        }
        val existing = goalDAO.findByGoalId(goalId)
        when {
            existing == null -> ctx.status(HttpStatus.NOT_FOUND)
            existing.userId != ctx.currentUser.id ->
                ctx.status(HttpStatus.FORBIDDEN).json(
                    mapOf("message" to "You can only update your own goals")
                )
            else -> updateExistingGoal(ctx, goalId, existing.userId)
        }
    }

    private fun updateExistingGoal(ctx: Context, goalId: Int, ownerId: Int) {
        val request = ctx.parseJsonBody<GoalRequest>() ?: return

        val validationMessage = GoalValidator.validate(
            request.measure, request.target, request.started, request.ended
        )
        if (validationMessage != null) {
            ctx.status(HttpStatus.BAD_REQUEST).json(mapOf("message" to validationMessage))
            return
        }

        if (goalDAO.update(goalId, toGoal(goalId, ownerId, request)) != 0) {
            ctx.status(HttpStatus.NO_CONTENT)
        } else {
            ctx.status(HttpStatus.NOT_FOUND)
        }
    }

    /**
     * Deletes the goal identified by the `goal-id` path parameter, provided
     * it belongs to the authenticated user.
     *
     * Responds with 404 if it does not exist, 403 if it belongs to another
     * user, otherwise 204.
     */
    @OpenApi(
        path = "/api/goals/{goal-id}",
        methods = [HttpMethod.DELETE],
        summary = "Delete a goal by ID (own goals only)",
        operationId = "deleteGoal",
        tags = ["Goals"],
        pathParams = [
            OpenApiParam(name = "goal-id", type = Int::class, required = true, description = "The goal ID")
        ],
        responses = [
            OpenApiResponse(status = "204", description = "The goal has been deleted"),
            OpenApiResponse(status = "403", description = "The goal belongs to another user"),
            OpenApiResponse(status = "404", description = "Goal not found")
        ]
    )
    fun deleteGoal(ctx: Context) {
        val goalId = ctx.pathParam("goal-id").toIntOrNull()
        if (goalId == null) {
            ctx.status(HttpStatus.BAD_REQUEST)
                .json(mapOf("message" to "The goal id must be a number"))
            return
        }
        val goal = goalDAO.findByGoalId(goalId)
        when {
            goal == null -> ctx.status(HttpStatus.NOT_FOUND)
            goal.userId != ctx.currentUser.id ->
                ctx.status(HttpStatus.FORBIDDEN).json(
                    mapOf("message" to "You can only delete your own goals")
                )
            else -> {
                goalDAO.delete(goal.id)
                ctx.status(HttpStatus.NO_CONTENT)
            }
        }
    }

    /**
     * Returns the live progress of the goal identified by the `goal-id` path
     * parameter, provided it belongs to the authenticated user. Progress is
     * derived from the user's current activity data on every request, so it
     * always reflects the latest recordings.
     *
     * Responds with 404 if the goal does not exist, 403 if it belongs to
     * another user, otherwise 200.
     */
    @OpenApi(
        path = "/api/goals/{goal-id}/progress",
        methods = [HttpMethod.GET],
        summary = "Get the live progress of a goal (own goals only)",
        operationId = "getGoalProgress",
        tags = ["Goals"],
        pathParams = [
            OpenApiParam(name = "goal-id", type = Int::class, required = true, description = "The goal ID")
        ],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = GoalProgress::class)],
                description = "Achieved, remaining, percent complete, rates, on-track state and prediction"
            ),
            OpenApiResponse(status = "400", description = "The goal id is not a number"),
            OpenApiResponse(status = "403", description = "The goal belongs to another user"),
            OpenApiResponse(status = "404", description = "Goal not found")
        ]
    )
    fun getGoalProgress(ctx: Context) {
        val goalId = ctx.pathParam("goal-id").toIntOrNull()
        if (goalId == null) {
            ctx.status(HttpStatus.BAD_REQUEST)
                .json(mapOf("message" to "The goal id must be a number"))
            return
        }
        val goal = goalDAO.findByGoalId(goalId)
        when {
            goal == null -> ctx.status(HttpStatus.NOT_FOUND)
            goal.userId != ctx.currentUser.id ->
                ctx.status(HttpStatus.FORBIDDEN).json(
                    mapOf("message" to "You can only access your own goals")
                )
            else -> ctx.status(HttpStatus.OK).json(progressService.progressFor(goal))
        }
    }

    /**
     * Builds a goal from a request that has already passed
     * GoalValidator.validate - the non-null assertions rely on that contract.
     */
    private fun toGoal(id: Int, userId: Int, request: GoalRequest): Goal = Goal(
        id = id,
        userId = userId,
        measure = GoalValidator.measureOf(request.measure!!)!!,
        target = request.target!!,
        started = request.started!!,
        ended = request.ended!!
    )
}

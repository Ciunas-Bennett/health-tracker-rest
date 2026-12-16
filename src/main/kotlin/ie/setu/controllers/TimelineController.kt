package ie.setu.controllers

import ie.setu.auth.currentUser
import ie.setu.domain.DailyActivity
import ie.setu.domain.GoalTimeline
import ie.setu.domain.TimelineBuilder
import ie.setu.domain.repository.ActivityDAO
import ie.setu.domain.repository.GoalDAO
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiParam
import io.javalin.openapi.OpenApiResponse
import org.joda.time.DateTime

/**
 * Read-only timeline aggregations for the dashboard charts. All endpoints
 * are owner-scoped to the authenticated user.
 */
class TimelineController(
    private val activityDAO: ActivityDAO = ActivityDAO(),
    private val goalDAO: GoalDAO = GoalDAO()
) {

    /**
     * Per-day activity totals for the authenticated user over the last
     * `days` days (default 30, maximum 365), zero-filled per day.
     */
    @OpenApi(
        path = "/api/timeline/activities",
        methods = [HttpMethod.GET],
        summary = "Daily activity totals for the authenticated user",
        operationId = "getActivityTimeline",
        tags = ["Timeline"],
        queryParams = [
            OpenApiParam(name = "days", type = Int::class, required = false,
                description = "Number of days to include, ending today (default 30, max 365)")
        ],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = Array<DailyActivity>::class)],
                description = "One entry per day with duration, calorie and count totals"
            ),
            OpenApiResponse(status = "400", description = "days is not a number between 1 and 365")
        ]
    )
    fun getActivityTimeline(ctx: Context) {
        val days = parseDays(ctx)
        if (days == null) {
            return
        }
        val now = DateTime.now()
        val from = now.toLocalDate().minusDays(days - 1)
        val activities = activityDAO.findByUserId(ctx.currentUser.id)
        ctx.status(HttpStatus.OK).json(
            TimelineBuilder.dailyActivity(activities, from, now.toLocalDate())
        )
    }

    /**
     * The authenticated user's goal timeline: cumulative achieved against
     * the cumulative required pace, for the goal's period.
     */
    @OpenApi(
        path = "/api/goals/{goal-id}/timeline",
        methods = [HttpMethod.GET],
        summary = "Cumulative actual vs required series for a goal (own goals only)",
        operationId = "getGoalTimeline",
        tags = ["Timeline"],
        pathParams = [
            OpenApiParam(name = "goal-id", type = Int::class, required = true, description = "The goal ID")
        ],
        responses = [
            OpenApiResponse(
                status = "200",
                content = [OpenApiContent(from = GoalTimeline::class)],
                description = "One point per day of the goal's period with cumulative actual and required values"
            ),
            OpenApiResponse(status = "400", description = "The goal id is not a number"),
            OpenApiResponse(status = "403", description = "The goal belongs to another user"),
            OpenApiResponse(status = "404", description = "Goal not found")
        ]
    )
    fun getGoalTimeline(ctx: Context) {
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
            else -> ctx.status(HttpStatus.OK).json(
                TimelineBuilder.goalTimeline(goal, activityDAO.findByUserId(goal.userId), DateTime.now())
            )
        }
    }

    /** @return the requested day count, or null when the 400 response was already set. */
    private fun parseDays(ctx: Context): Int? {
        val raw = ctx.queryParam("days") ?: return DEFAULT_TIMELINE_DAYS
        val parsed = raw.toIntOrNull()
        return if (parsed == null || parsed < MIN_TIMELINE_DAYS || parsed > MAX_TIMELINE_DAYS) {
            ctx.status(HttpStatus.BAD_REQUEST).json(
                mapOf("message" to "days must be a number between $MIN_TIMELINE_DAYS and $MAX_TIMELINE_DAYS")
            )
            null
        } else {
            parsed
        }
    }

    companion object {
        const val DEFAULT_TIMELINE_DAYS = 30
        const val MIN_TIMELINE_DAYS = 1
        const val MAX_TIMELINE_DAYS = 365
    }
}

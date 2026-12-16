package ie.setu.utils

import ie.setu.domain.Activity
import ie.setu.domain.Badge
import ie.setu.domain.Goal
import ie.setu.domain.GoalMeasure
import ie.setu.domain.User
import ie.setu.domain.db.Activities
import ie.setu.domain.db.Badges
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import org.jetbrains.exposed.sql.ResultRow

fun mapToUser(it: ResultRow) = User(
    id = it[Users.id],
    name = it[Users.name],
    email = it[Users.email],
    passwordHash = it[Users.passwordHash]
)
fun mapToActivity(it: ResultRow) = Activity(
    id = it[Activities.id],
    description = it[Activities.description],
    duration = it[Activities.duration],
    started = it[Activities.started],
    calories = it[Activities.calories],
    userId = it[Activities.userId]
)

fun mapToGoal(it: ResultRow) = Goal(
    id = it[Goals.id],
    userId = it[Goals.userId],
    measure = GoalMeasure.valueOf(it[Goals.measure]),
    target = it[Goals.target],
    started = it[Goals.started],
    ended = it[Goals.ended]
)

fun mapToBadge(it: ResultRow) = Badge(
    id = it[Badges.id],
    userId = it[Badges.userId],
    streakDays = it[Badges.streakDays],
    title = it[Badges.title],
    description = it[Badges.description],
    color = it[Badges.color],
    svg = it[Badges.svg],
    awardedAt = it[Badges.awardedAt]
)

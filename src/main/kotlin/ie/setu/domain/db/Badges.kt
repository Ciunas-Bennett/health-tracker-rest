package ie.setu.domain.db

import org.jetbrains.exposed.sql.ReferenceOption
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.jodatime.datetime

// SRP - Responsibility is to manage one badge.
//       Database wise, this is the table object.

private const val TITLE_LENGTH = 80
private const val BADGE_DESCRIPTION_LENGTH = 200
private const val COLOR_LENGTH = 7

object Badges : Table("badges") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id, onDelete = ReferenceOption.CASCADE)
    val streakDays = integer("streak_days")
    val title = varchar("title", TITLE_LENGTH)
    val description = varchar("description", BADGE_DESCRIPTION_LENGTH)
    // stored as #RRGGBB, validated before the row is written
    val color = varchar("color", COLOR_LENGTH)
    val svg = text("svg")
    val awardedAt = datetime("awarded_at")

    override val primaryKey = PrimaryKey(id, name = "PK_Badges_ID")

    init {
        // a milestone is awarded once per user, even when two checks overlap
        uniqueIndex("uq_badges_user_streak", userId, streakDays)
    }
}

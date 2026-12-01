package ie.setu.domain.db

import org.jetbrains.exposed.sql.ReferenceOption
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.jodatime.datetime

// SRP - Responsibility is to manage one activity.
//       Database wise, this is the table object.

private const val DESCRIPTION_LENGTH = 100

object Activities : Table("activities") {
    val id = integer("id").autoIncrement()
    val description = varchar("description", DESCRIPTION_LENGTH)
    val duration = double("duration")
    val calories = integer("calories")
    val started = datetime("started")
    val userId = integer("user_id").references(Users.id, onDelete = ReferenceOption.CASCADE)

    override val primaryKey = PrimaryKey(Activities.id, name = "PK_Activities_ID")
}

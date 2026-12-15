package ie.setu.domain.db

import org.jetbrains.exposed.sql.ReferenceOption
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.jodatime.datetime

// SRP - Responsibility is to manage one goal.
//       Database wise, this is the table object.

private const val MEASURE_LENGTH = 20

object Goals : Table("goals") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id, onDelete = ReferenceOption.CASCADE)
    val measure = varchar("measure", MEASURE_LENGTH)
    val target = double("target")
    val started = datetime("started")
    val ended = datetime("ended")

    override val primaryKey = PrimaryKey(Goals.id, name = "PK_Goals_ID")
}

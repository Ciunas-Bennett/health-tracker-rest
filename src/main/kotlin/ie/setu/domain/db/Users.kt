package ie.setu.domain.db

import org.jetbrains.exposed.sql.Table

// SRP - Responsibility is to manage one user.
//       Database wise, this is the table object.

private const val NAME_LENGTH = 100
private const val EMAIL_LENGTH = 255
private const val PASSWORD_HASH_LENGTH = 255

object Users : Table("users") {
    val id = integer("id").autoIncrement()
    val name = varchar("name", NAME_LENGTH)
    val email = varchar("email", EMAIL_LENGTH).uniqueIndex("uq_users_email")
    // nullable: rows created before authentication have no password
    val passwordHash = varchar("password_hash", PASSWORD_HASH_LENGTH).nullable()

    override val primaryKey = PrimaryKey(id, name = "PK_Users_ID")
}

package ie.setu.domain.repository

import ie.setu.domain.Badge
import ie.setu.domain.db.Badges
import ie.setu.utils.isIntegrityConstraintViolation
import ie.setu.utils.mapToBadge
import org.jetbrains.exposed.exceptions.ExposedSQLException
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction

class BadgeDAO {

    /** The user's badges, oldest milestone first. */
    fun findByUserId(userId: Int): List<Badge> = transaction {
        Badges.selectAll()
            .where { Badges.userId eq userId }
            .orderBy(Badges.streakDays)
            .map { mapToBadge(it) }
    }

    fun existsFor(userId: Int, streakDays: Int): Boolean = transaction {
        Badges.selectAll()
            .where { (Badges.userId eq userId) and (Badges.streakDays eq streakDays) }
            .any()
    }

    /** @return the new badge id, or null when that milestone is already awarded. */
    fun save(badge: Badge): Int? = transaction {
        try {
            Badges.insert {
                it[userId] = badge.userId
                it[streakDays] = badge.streakDays
                it[title] = badge.title
                it[description] = badge.description
                it[color] = badge.color
                it[svg] = badge.svg
                it[awardedAt] = badge.awardedAt
            } get Badges.id
        } catch (e: ExposedSQLException) {
            if (!e.isIntegrityConstraintViolation()) {
                throw e
            }
            null
        }
    }
}

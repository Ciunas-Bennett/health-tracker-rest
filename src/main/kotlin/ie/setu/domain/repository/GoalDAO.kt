package ie.setu.domain.repository

import ie.setu.domain.Goal
import ie.setu.domain.db.Goals
import ie.setu.utils.mapToGoal
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update

/**
 * Manages the database transactions for goals and returns the results.
 * A goal's owner never changes: updates leave the user reference alone.
 */
class GoalDAO {

    fun findByUserId(userId: Int): List<Goal> {
        return transaction {
            Goals.selectAll().where { Goals.userId eq userId }
                .map { mapToGoal(it) }
        }
    }

    fun findByGoalId(id: Int): Goal? {
        return transaction {
            Goals.selectAll().where { Goals.id eq id }
                .map { mapToGoal(it) }
                .firstOrNull()
        }
    }

    /**
     * Adds a [goal] to the Goals table.
     * @return the id of the goal following the add.
     */
    fun save(goal: Goal) : Int? {
        return transaction {
            Goals.insert {
                it[userId] = goal.userId
                it[measure] = goal.measure.name
                it[target] = goal.target
                it[started] = goal.started
                it[ended] = goal.ended
            } get Goals.id
        }
    }

    fun update(id: Int, goal: Goal): Int {
        return transaction {
            Goals.update({ Goals.id eq id }) {
                it[measure] = goal.measure.name
                it[target] = goal.target
                it[started] = goal.started
                it[ended] = goal.ended
            }
        }
    }

    fun delete(id: Int): Int {
        return transaction {
            Goals.deleteWhere { Goals.id eq id }
        }
    }
}

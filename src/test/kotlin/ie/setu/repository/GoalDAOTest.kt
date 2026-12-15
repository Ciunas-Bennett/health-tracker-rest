package ie.setu.repository

import ie.setu.domain.Goal
import ie.setu.domain.GoalMeasure
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import ie.setu.domain.repository.GoalDAO
import ie.setu.domain.repository.UserDAO
import ie.setu.helpers.goals
import ie.setu.helpers.users
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.joda.time.DateTime

//retrieving some test data from Fixtures
val goal1 = goals[0]
val goal2 = goals[1]
val goal3 = goals[2]

class GoalDAOTest {

    internal fun populateGoalTable(): GoalDAO {
        SchemaUtils.createMissingTablesAndColumns(Users, Goals)
        val userDAO = UserDAO()
        users.forEach { userDAO.save(it) }
        val goalDAO = GoalDAO()
        goalDAO.save(goal1)
        goalDAO.save(goal2)
        goalDAO.save(goal3)
        return goalDAO
    }

    companion object {

        //Make a connection to a local, in memory H2 database.
        @BeforeAll
        @JvmStatic
        internal fun setupInMemoryDatabaseConnection() {
            Database.connect("jdbc:h2:mem:goaltest", driver = "org.h2.Driver", user = "root", password = "")
        }
    }

    @Nested
    inner class CreateGoals {

        @Test
        fun `multiple goals added to table can be retrieved successfully`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()

                //Act & Assert
                assertEquals(2, goalDAO.findByUserId(1).size)
                assertEquals(1, goalDAO.findByUserId(2).size)
            }
        }
    }

    @Nested
    inner class ReadGoals {

        @Test
        fun `get goal by id that doesn't exist, results in no goal returned`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()

                //Act & Assert
                assertNull(goalDAO.findByGoalId(999))
            }
        }

        @Test
        fun `get goal by id that exists, results in a correct goal returned`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()
                val savedId = goalDAO.findByUserId(1).first().id

                //Act & Assert
                assertEquals(goal1.measure, goalDAO.findByGoalId(savedId)?.measure)
                assertEquals(goal1.target, goalDAO.findByGoalId(savedId)?.target)
            }
        }

        @Test
        fun `goals are only returned for the requesting user`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()

                //Act & Assert - user 2 must never see user 1's goals
                val user2Goals = goalDAO.findByUserId(2)
                assertEquals(1, user2Goals.size)
                assertEquals(goal3.measure, user2Goals.first().measure)
            }
        }
    }

    @Nested
    inner class DeleteGoals {

        @Test
        fun `deleting a non-existent goal in table results in no deletion`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()

                //Act & Assert
                assertEquals(2, goalDAO.findByUserId(1).size)
                goalDAO.delete(999)
                assertEquals(2, goalDAO.findByUserId(1).size)
            }
        }

        @Test
        fun `deleting an existing goal in table results in record being deleted`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()
                val savedId = goalDAO.findByUserId(1).first().id

                //Act & Assert
                goalDAO.delete(savedId)
                assertNull(goalDAO.findByGoalId(savedId))
                assertEquals(1, goalDAO.findByUserId(1).size)
            }
        }

        @Test
        fun `deleting a user cascades to their goals`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()
                val userDAO = UserDAO()

                //Act - delete user 1 (owns two goals)
                userDAO.delete(1)

                //Assert - the goals went with the account
                assertEquals(0, goalDAO.findByUserId(1).size)
                assertEquals(1, goalDAO.findByUserId(2).size)
            }
        }
    }

    @Nested
    inner class UpdateGoals {

        @Test
        fun `updating existing goal in table results in successful update`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()
                val savedId = goalDAO.findByUserId(1).first().id
                val updated = Goal(
                    id = savedId,
                    userId = 1,
                    measure = GoalMeasure.CALORIES,
                    target = 1500.0,
                    started = DateTime.now(),
                    ended = DateTime.now().plusDays(7)
                )

                //Act
                goalDAO.update(savedId, updated)

                //Assert
                assertEquals(GoalMeasure.CALORIES, goalDAO.findByGoalId(savedId)?.measure)
                assertEquals(1500.0, goalDAO.findByGoalId(savedId)?.target)
            }
        }

        @Test
        fun `updating a goal leaves its owner unchanged`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()
                val savedId = goalDAO.findByUserId(1).first().id
                val hijackAttempt = Goal(
                    id = savedId,
                    userId = 2,
                    measure = GoalMeasure.COUNT,
                    target = 99.0,
                    started = DateTime.now(),
                    ended = DateTime.now().plusDays(1)
                )

                //Act - the update payload names a different owner
                goalDAO.update(savedId, hijackAttempt)

                //Assert - the goal still belongs to user 1
                assertEquals(1, goalDAO.findByGoalId(savedId)?.userId)
            }
        }

        @Test
        fun `updating non-existent goal in table results in no updates`() {
            transaction {
                //Arrange - create and populate tables
                val goalDAO = populateGoalTable()
                val phantom = Goal(
                    id = 999,
                    userId = 1,
                    measure = GoalMeasure.COUNT,
                    target = 99.0,
                    started = DateTime.now(),
                    ended = DateTime.now().plusDays(1)
                )

                //Act & Assert
                assertEquals(0, goalDAO.update(999, phantom))
                assertNull(goalDAO.findByGoalId(999))
            }
        }
    }
}

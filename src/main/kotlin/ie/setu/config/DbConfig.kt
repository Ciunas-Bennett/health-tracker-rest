package ie.setu.config

import ie.setu.domain.db.Activities
import ie.setu.domain.db.Badges
import ie.setu.domain.db.Goals
import ie.setu.domain.db.Users
import io.github.oshai.kotlinlogging.KotlinLogging
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import org.postgresql.util.PSQLException

class DbConfig {

    private val logger = KotlinLogging.logger {}
    private lateinit var database: Database

    fun getDbConnection(): Database {

        val rawHost = System.getenv("POSTGRESQL_HOST") ?: "localhost"
        val pgPort = System.getenv("POSTGRESQL_SERVICE_PORT") ?: "5432"
        val pgDatabase = System.getenv("POSTGRESQL_DATABASE") ?: ""
        val pgUser = System.getenv("POSTGRESQL_USER") ?: "sa"
        val pgPassword = System.getenv("POSTGRESQL_PASSWORD") ?: ""
        val dataSource = dataSourceFor(rawHost, pgPort, pgDatabase)

        try {
            logger.info { "Starting DB Connection...PGHOST: ${rawHost.substringAfterLast("://")}" }
            if (dataSource.isPostgres) {
                logger.info { "Using remote PostgreSQL instance." }
            } else {
                logger.info { "Using local h2 instance for development." }
            }

            database = Database.connect(
                url = dataSource.url,
                driver = dataSource.driver,
                user = pgUser,
                password = pgPassword
            )

            // Additive-only schema migration: creates missing tables and
            // columns (e.g. users.password_hash) without touching existing data.
            transaction {
                SchemaUtils.createMissingTablesAndColumns(Users, Activities, Goals, Badges)
            }

            transaction {
                exec("SELECT 1;") // Forces a real connection to test validity
            }
            logger.info { "DB Connected Successfully to $pgDatabase at $rawHost:$pgPort" }

        } catch (e: PSQLException) {
            logger.error(e) { "Error in DB Connection: ${e.message}" }
            logger.info { "Env vars used: host=$rawHost, port=$pgPort, user=$pgUser, db=$pgDatabase" }
        }

        return database
    }
}

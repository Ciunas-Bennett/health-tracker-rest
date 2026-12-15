package ie.setu.config

import ie.setu.domain.db.Activities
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
        val pgHost = rawHost.substringAfterLast("://")
        val pgPort = System.getenv("POSTGRESQL_SERVICE_PORT") ?: "5432"
        val pgDatabase = System.getenv("POSTGRESQL_DATABASE") ?: ""
        val pgUser = System.getenv("POSTGRESQL_USER") ?: "sa"
        val pgPassword = System.getenv("POSTGRESQL_PASSWORD") ?: ""

        try {
            logger.info { "Starting DB Connection...PGHOST: $pgHost" }

            if (pgHost == "localhost"){
                logger.info { "Using local h2 instance for development." }
                database = Database.connect(
                    url = "jdbc:h2:mem:test;DB_CLOSE_DELAY=-1",
                    driver = "org.h2.Driver",
                    user = pgUser,
                    password = pgPassword
                )
            } else {
                logger.info { "Using remote PostgreSQL instance." }
                // JDBC connection string format
                val dbUrl = "jdbc:postgresql://$rawHost:$pgPort/$pgDatabase"

                database = Database.connect(
                    url = dbUrl,
                    driver = "org.postgresql.Driver",
                    user = pgUser,
                    password = pgPassword
                )
            }

            // Additive-only schema migration: creates missing tables and
            // columns (e.g. users.password_hash) without touching existing data.
            transaction {
                SchemaUtils.createMissingTablesAndColumns(Users, Activities, Goals)
            }

            transaction {
                exec("SELECT 1;") // Forces a real connection to test validity
            }
            logger.info { "DB Connected Successfully to $pgDatabase at $rawHost:$pgPort" }

        } catch (e: PSQLException) {
            logger.error(e) { "Error in DB Connection: ${e.message}" }
            logger.info { "Env vars used: host=$pgHost, port=$pgPort, user=$pgUser, db=$pgDatabase" }
        }

        return database
    }
}

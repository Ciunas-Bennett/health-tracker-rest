package ie.setu.utils

import org.jetbrains.exposed.exceptions.ExposedSQLException
import java.sql.SQLException

/**
 * True when the exception is an integrity-constraint violation (SQLState
 * class 23, e.g. a unique index) rather than a general database failure -
 * only those translate to a 409 conflict response.
 */
fun ExposedSQLException.isIntegrityConstraintViolation(): Boolean {
    val sqlState = (cause as? SQLException)?.sqlState
    return sqlState != null && sqlState.startsWith("23")
}

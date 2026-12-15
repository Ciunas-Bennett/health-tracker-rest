package ie.setu.auth

import ie.setu.domain.User
import io.javalin.http.Context
import io.javalin.http.UnauthorizedResponse

/**
 * The authenticated user attached by the auth filter in ServerConfig.
 * Always present on role-protected routes; the defensive 401 covers
 * handler misuse.
 */
val Context.currentUser: User
    get() = attribute("currentUser") ?: throw UnauthorizedResponse("Authentication required")

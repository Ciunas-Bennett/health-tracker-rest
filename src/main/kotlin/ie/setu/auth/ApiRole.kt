package ie.setu.auth

import io.javalin.security.RouteRole

/**
 * Roles a route can require. The authentication filter in ServerConfig
 * enforces them: a request without a valid token for a role-protected
 * route is rejected with 401 before the handler runs.
 */
enum class ApiRole : RouteRole { USER }

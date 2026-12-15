package ie.setu.auth

import ie.setu.domain.User

/** Request/response bodies for the authentication endpoints. */
data class RegisterRequest(val name: String, val email: String, val password: String)

data class LoginRequest(val email: String, val password: String)

data class AuthResponse(val token: String, val user: User)

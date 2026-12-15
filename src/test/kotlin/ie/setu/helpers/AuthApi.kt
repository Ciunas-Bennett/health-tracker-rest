package ie.setu.helpers

import ie.setu.domain.User
import ie.setu.utils.jsonToObject
import kong.unirest.core.HttpResponse
import kong.unirest.core.JsonNode
import kong.unirest.core.Unirest

/** Shared HTTP helpers for the auth endpoints, used by the integration tests. */
object AuthApi {

    fun register(
        origin: String,
        name: String,
        email: String,
        password: String = VALID_PASSWORD
    ): HttpResponse<JsonNode> =
        Unirest.post("$origin/api/auth/register")
            .body("{\"name\":\"$name\", \"email\":\"$email\", \"password\":\"$password\"}")
            .asJson()

    fun login(
        origin: String,
        email: String,
        password: String = VALID_PASSWORD
    ): HttpResponse<JsonNode> =
        Unirest.post("$origin/api/auth/login")
            .body("{\"email\":\"$email\", \"password\":\"$password\"}")
            .asJson()

    /** Registers a fresh user, logs them in and returns the user with their bearer token. */
    fun registerAndLogin(
        origin: String,
        name: String = VALID_NAME,
        email: String,
        password: String = VALID_PASSWORD
    ): Pair<User, String> {
        val registerResponse = register(origin, name, email, password)
        require(registerResponse.status == 201) {
            "register failed: ${registerResponse.status} ${registerResponse.body}"
        }
        val loginResponse = login(origin, email, password)
        require(loginResponse.status == 200) {
            "login failed: ${loginResponse.status} ${loginResponse.body}"
        }
        val user = jsonToObject<User>(registerResponse.body.toString())
        return user to loginResponse.body.`object`.getString("token")
    }
}

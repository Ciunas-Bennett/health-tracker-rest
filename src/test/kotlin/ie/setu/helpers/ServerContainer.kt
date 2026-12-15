package ie.setu.helpers

import ie.setu.config.ServerConfig

object ServerContainer {

    val instance by lazy {
        startServerContainer()
    }

    private fun startServerContainer() =
        // pinned JWT secret so tests can craft tokens (e.g. expired ones)
        // against the running test server
        ServerConfig(jwtSecret = TEST_JWT_SECRET).startJavalinService()

}

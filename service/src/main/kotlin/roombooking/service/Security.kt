package roombooking.service

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.bearer
import java.security.MessageDigest

const val AUTH_PROVIDER: String = "api-token"

fun Application.installApiAuthentication() {
    val expectedToken = environment.config.property("app.apiToken").getString()
    require(expectedToken.isNotBlank()) { "app.apiToken must not be blank" }

    install(Authentication) {
        bearer(AUTH_PROVIDER) {
            authenticate { credential ->
                val presented = credential.token.toByteArray(Charsets.UTF_8)
                val expected = expectedToken.toByteArray(Charsets.UTF_8)
                if (MessageDigest.isEqual(presented, expected)) {
                    UserIdPrincipal(name = "api-client")
                } else {
                    null
                }
            }
        }
    }
}

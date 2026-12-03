package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.netty.EngineMain
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import roombooking.service.persistence.Database
import roombooking.service.persistence.DatabaseConfig
import roombooking.service.persistence.ReservationRepository
import java.time.Clock

fun main(args: Array<String>) {
    EngineMain.main(args)
}

fun Application.module() {
    val apiToken = environment.config.property("app.apiToken").getString()
    val databaseConfig = environment.config.config("app.database")
    val database =
        Database.connect(
            DatabaseConfig(
                jdbcUrl = databaseConfig.property("url").getString(),
                user = databaseConfig.property("user").getString(),
                password = databaseConfig.property("password").getString(),
                maxPoolSize = databaseConfig.property("maxPoolSize").getString().toInt(),
            ),
        )
    database.migrate()
    monitor.subscribe(ApplicationStopped) {
        database.close()
    }

    module(database.reservations(), apiToken, Clock.systemUTC())
}

fun Application.module(
    repository: ReservationRepository,
    apiToken: String,
    clock: Clock = Clock.systemUTC(),
) {
    install(ContentNegotiation) {
        json(
            Json {
                explicitNulls = false
                encodeDefaults = true
            },
        )
    }
    installApiAuthentication(apiToken)
    installErrorHandling()

    routing {
        get("/health") {
            call.respond(HttpStatusCode.OK, HealthResponse(status = "ok"))
        }
        authenticate(AUTH_PROVIDER) {
            reservationRoutes(repository, clock)
        }
    }
}

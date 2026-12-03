package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
)

private fun notImplemented(): ErrorResponse =
    errorResponse(
        code = "not_implemented",
        message = "Reservation handlers are not implemented yet",
    )

fun Route.reservationRoutes() {
    route("/reservations") {
        post {
            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }
        get {
            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }
        get("/{id}") {
            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }
        delete("/{id}") {
            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }
    }
}

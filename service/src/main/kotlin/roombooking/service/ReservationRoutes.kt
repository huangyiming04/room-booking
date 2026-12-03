package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class HealthResponse(
    val status: String,
)

private val requestJson =
    Json {
        ignoreUnknownKeys = false
    }

fun Route.reservationRoutes() {
    route("/reservations") {
        post {
            val request = decodeCreateRequest(call.receiveText())
            if (request == null) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    errorResponse("invalid_request", "The request body could not be parsed"),
                )
                return@post
            }

            val violations = validateCreateRequest(request)
            if (violations.isNotEmpty()) {
                call.respondValidation(violations)
                return@post
            }

            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }

        get {
            val parameters = call.request.queryParameters
            val violations =
                validateListQuery(
                    resourceId = parameters["resourceId"],
                    date = parameters["date"],
                    limit = parameters["limit"],
                    offset = parameters["offset"],
                )
            if (violations.isNotEmpty()) {
                call.respondValidation(violations)
                return@get
            }

            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }

        get("/{id}") {
            val violation = validateReservationId(call.parameters["id"])
            if (violation != null) {
                call.respondValidation(listOf(violation))
                return@get
            }

            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }

        delete("/{id}") {
            val violation = validateReservationId(call.parameters["id"])
            if (violation != null) {
                call.respondValidation(listOf(violation))
                return@delete
            }

            call.respond(HttpStatusCode.NotImplemented, notImplemented())
        }
    }
}

private fun decodeCreateRequest(body: String): CreateReservationRequest? =
    try {
        requestJson.decodeFromString<CreateReservationRequest>(body)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

private suspend fun ApplicationCall.respondValidation(violations: List<RequestViolation>) {
    respond(
        HttpStatusCode.BadRequest,
        errorResponse(
            code = "validation_failed",
            message = "One or more fields are invalid",
            details =
                violations.map {
                    ErrorDetail(field = it.field, issue = it.issue, message = it.message)
                },
        ),
    )
}

private fun notImplemented(): ErrorResponse =
    errorResponse(
        code = "not_implemented",
        message = "Reservation handlers are not implemented yet",
    )

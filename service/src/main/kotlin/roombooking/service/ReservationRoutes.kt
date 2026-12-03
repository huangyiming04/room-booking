package roombooking.service

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import roombooking.domain.ReservationId
import roombooking.domain.ReservationRules
import roombooking.domain.toMicrosecondPrecision
import roombooking.service.persistence.ReservationRepository
import java.sql.SQLException
import java.time.Clock
import java.time.Instant

@Serializable
data class HealthResponse(
    val status: String,
)

private val requestJson =
    Json {
        ignoreUnknownKeys = false
    }

fun Route.reservationRoutes(
    repository: ReservationRepository,
    clock: Clock,
) {
    route("/reservations") {
        createReservationRoute(repository, clock)
        getReservationRoute(repository)
        listReservationsRoute(repository)
        cancelReservationRoute(repository)
    }
}

private fun Route.createReservationRoute(
    repository: ReservationRepository,
    clock: Clock,
) {
    post {
        val request = decodeCreateRequest(call.receiveText())
        if (request == null) {
            call.respond(
                HttpStatusCode.BadRequest,
                errorResponse("invalid_request", "The request body could not be parsed"),
            )
            return@post
        }

        val validation = validateCreateRequest(request)
        if (validation.violations.isNotEmpty() || validation.draft == null) {
            call.respondValidation(validation.violations)
            return@post
        }

        val now = Instant.now(clock).toMicrosecondPrecision()
        val domain = ReservationRules.validate(validation.draft, now)
        if (domain.hasInvalid) {
            call.respondValidation(domain.violations.map { it.toRequestViolation() })
            return@post
        }
        if (!domain.isAcceptable) {
            call.respondUnprocessable(domain.violations.map { it.toRequestViolation() })
            return@post
        }

        val reservation =
            try {
                repository.create(validation.draft, now)
            } catch (exception: SQLException) {
                call.respondRepositoryFailure(exception)
                return@post
            }

        call.response.header(HttpHeaders.Location, "/reservations/${reservation.id.value}")
        call.respond(HttpStatusCode.Created, reservation.toResponse())
    }
}

private fun Route.getReservationRoute(repository: ReservationRepository) {
    get("/{id}") {
        val idValue = call.parameters["id"]
        val violation = validateReservationId(idValue)
        if (violation != null) {
            call.respondValidation(listOf(violation))
            return@get
        }

        val reservation = repository.findById(ReservationId(checkNotNull(idValue)))
        if (reservation == null) {
            call.respond(
                HttpStatusCode.NotFound,
                errorResponse("not_found", "Reservation not found"),
            )
        } else {
            call.respond(HttpStatusCode.OK, reservation.toResponse())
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

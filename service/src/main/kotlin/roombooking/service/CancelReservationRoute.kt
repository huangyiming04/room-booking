package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import roombooking.domain.ReservationId
import roombooking.service.persistence.ReservationRepository
import java.sql.SQLException

/**
 * `DELETE /reservations/{id}` cancels a reservation and keeps the row for history.
 *
 * The repository reports whether the id matched a row, so an unknown id becomes a
 * `404` and a repeated cancellation still becomes a `204`. The route never renders the
 * reservation: success is a bodyless `204` exactly as the contract says.
 */
internal fun Route.cancelReservationRoute(repository: ReservationRepository) {
    delete("/{id}") {
        val idValue = call.parameters["id"]
        val violation = validateReservationId(idValue)
        if (violation != null) {
            call.respondValidation(listOf(violation))
            return@delete
        }

        val cancelled =
            try {
                repository.cancel(ReservationId(checkNotNull(idValue)))
            } catch (exception: SQLException) {
                call.respondRepositoryFailure(exception)
                return@delete
            }

        if (cancelled) {
            call.respond(HttpStatusCode.NoContent)
        } else {
            call.respond(
                HttpStatusCode.NotFound,
                errorResponse("not_found", "Reservation not found"),
            )
        }
    }
}

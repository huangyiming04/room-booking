package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import roombooking.service.persistence.ReservationRepository

/**
 * First-day parallel task: implement DELETE /reservations/{id} with the repository
 * cancellation. Files owned by this task: this file and
 * persistence/JdbcReservationCancellation.kt.
 */
@Suppress("UNUSED_PARAMETER")
internal fun Route.cancelReservationRoute(repository: ReservationRepository) {
    delete("/{id}") {
        val violation = validateReservationId(call.parameters["id"])
        if (violation != null) {
            call.respondValidation(listOf(violation))
            return@delete
        }

        call.respond(HttpStatusCode.NotImplemented, notImplementedResponse())
    }
}

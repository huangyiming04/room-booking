package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import roombooking.service.persistence.ReservationRepository
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * First-day parallel task: implement GET /reservations with the repository day query.
 * Files owned by this task: this file and persistence/JdbcReservationDayQuery.kt.
 */
@Suppress("UNUSED_PARAMETER")
internal fun Route.listReservationsRoute(repository: ReservationRepository) {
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

        call.respond(HttpStatusCode.NotImplemented, notImplementedResponse())
    }
}

private fun validateListQuery(
    resourceId: String?,
    date: String?,
    limit: String?,
    offset: String?,
): List<RequestViolation> =
    buildList {
        if (resourceId.isNullOrBlank()) {
            add(RequestViolation("resourceId", "required", "resourceId must not be blank"))
        }
        if (date.isNullOrBlank()) {
            add(RequestViolation("date", "required", "date must not be blank"))
        } else {
            try {
                LocalDate.parse(date)
            } catch (_: DateTimeParseException) {
                add(RequestViolation("date", "invalid_format", "date must use the yyyy-mm-dd format"))
            }
        }
        if (limit != null) {
            val value = limit.toIntOrNull()
            when {
                value == null -> {
                    add(RequestViolation("limit", "invalid_format", "limit must be an integer"))
                }

                value !in 1..100 -> {
                    add(RequestViolation("limit", "out_of_range", "limit must be between 1 and 100"))
                }
            }
        }
        if (offset != null) {
            val value = offset.toIntOrNull()
            when {
                value == null -> {
                    add(RequestViolation("offset", "invalid_format", "offset must be an integer"))
                }

                value < 0 -> {
                    add(RequestViolation("offset", "out_of_range", "offset must be zero or greater"))
                }
            }
        }
    }

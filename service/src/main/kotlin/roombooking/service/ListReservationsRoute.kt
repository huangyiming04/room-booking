package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import roombooking.domain.ResourceId
import roombooking.service.persistence.ReservationRepository
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * `GET /reservations` lists one resource's active reservations for a single UTC day.
 *
 * The window is `[dateT00:00:00Z, nextDayT00:00:00Z)`. A reservation is included when
 * its interval overlaps the window, so a booking that starts the previous day and ends
 * inside the window still appears. Cancelled reservations are excluded and the order is
 * `startsAt` ascending, then `id` ascending.
 */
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

        val resourceId = ResourceId(checkNotNull(parameters["resourceId"]))
        val day = LocalDate.parse(checkNotNull(parameters["date"]))
        val limit = parameters["limit"]?.toInt() ?: DEFAULT_LIMIT
        val offset = parameters["offset"]?.toInt() ?: DEFAULT_OFFSET

        val reservations = repository.findByResourceAndDay(resourceId, day, limit, offset)

        call.respond(HttpStatusCode.OK, reservations.toPageResponse(limit, offset))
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

private const val DEFAULT_LIMIT = 20
private const val DEFAULT_OFFSET = 0

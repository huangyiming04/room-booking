package roombooking.service

import roombooking.domain.ReservationRules
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.UUID

data class RequestViolation(
    val field: String,
    val issue: String,
    val message: String,
)

fun validateCreateRequest(request: CreateReservationRequest): List<RequestViolation> =
    buildList {
        if (request.resourceId.isBlank()) {
            add(RequestViolation("resourceId", "required", "resourceId must not be blank"))
        }
        if (request.owner.isBlank()) {
            add(RequestViolation("owner", "required", "owner must not be blank"))
        } else if (request.owner.length > ReservationRules.MAX_OWNER_LENGTH) {
            add(
                RequestViolation(
                    "owner",
                    "too_long",
                    "owner must be at most ${ReservationRules.MAX_OWNER_LENGTH} characters",
                ),
            )
        }
        if (request.purpose.isBlank()) {
            add(RequestViolation("purpose", "required", "purpose must not be blank"))
        } else if (request.purpose.length > ReservationRules.MAX_PURPOSE_LENGTH) {
            add(
                RequestViolation(
                    "purpose",
                    "too_long",
                    "purpose must be at most ${ReservationRules.MAX_PURPOSE_LENGTH} characters",
                ),
            )
        }

        val startsAt = timestamp("startsAt", request.startsAt, this)
        val endsAt = timestamp("endsAt", request.endsAt, this)
        if (startsAt != null && endsAt != null && !endsAt.isAfter(startsAt)) {
            add(RequestViolation("endsAt", "invalid_range", "endsAt must be after startsAt"))
        }
    }

fun validateListQuery(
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

fun validateReservationId(id: String?): RequestViolation? {
    if (id.isNullOrBlank()) {
        return RequestViolation("id", "required", "id must not be blank")
    }
    return try {
        UUID.fromString(id)
        null
    } catch (_: IllegalArgumentException) {
        RequestViolation("id", "invalid_format", "id must be a UUID")
    }
}

private fun timestamp(
    field: String,
    value: String,
    violations: MutableList<RequestViolation>,
): Instant? {
    if (value.isBlank()) {
        violations.add(RequestViolation(field, "required", "$field must not be blank"))
        return null
    }
    return try {
        OffsetDateTime.parse(value).toInstant()
    } catch (_: DateTimeParseException) {
        violations.add(
            RequestViolation(
                field,
                "invalid_format",
                "$field must be an ISO 8601 timestamp with an offset",
            ),
        )
        null
    }
}

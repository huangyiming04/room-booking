package roombooking.service

import roombooking.domain.ReservationDraft
import roombooking.domain.ReservationRules
import roombooking.domain.Violation
import roombooking.domain.toMicrosecondPrecision
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.UUID

data class RequestViolation(
    val field: String,
    val issue: String,
    val message: String,
)

data class CreateRequestValidation(
    val violations: List<RequestViolation>,
    val draft: ReservationDraft?,
)

fun validateCreateRequest(request: CreateReservationRequest): CreateRequestValidation {
    val violations = mutableListOf<RequestViolation>()
    if (request.resourceId.isBlank()) {
        violations += RequestViolation("resourceId", "required", "resourceId must not be blank")
    }
    if (request.owner.isBlank()) {
        violations += RequestViolation("owner", "required", "owner must not be blank")
    } else if (request.owner.length > ReservationRules.MAX_OWNER_LENGTH) {
        violations +=
            RequestViolation(
                "owner",
                "too_long",
                "owner must be at most ${ReservationRules.MAX_OWNER_LENGTH} characters",
            )
    }
    if (request.purpose.isBlank()) {
        violations += RequestViolation("purpose", "required", "purpose must not be blank")
    } else if (request.purpose.length > ReservationRules.MAX_PURPOSE_LENGTH) {
        violations +=
            RequestViolation(
                "purpose",
                "too_long",
                "purpose must be at most ${ReservationRules.MAX_PURPOSE_LENGTH} characters",
            )
    }

    val startsAt = timestamp("startsAt", request.startsAt, violations)
    val endsAt = timestamp("endsAt", request.endsAt, violations)
    if (startsAt != null && endsAt != null && !endsAt.isAfter(startsAt)) {
        violations += RequestViolation("endsAt", "invalid_range", "endsAt must be after startsAt")
    }

    val draft =
        if (startsAt != null && endsAt != null) {
            ReservationDraft(
                resourceId = request.resourceId,
                owner = request.owner,
                purpose = request.purpose,
                startsAt = startsAt,
                endsAt = endsAt,
            )
        } else {
            null
        }
    return CreateRequestValidation(violations = violations, draft = draft)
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

fun Violation.toRequestViolation(): RequestViolation = RequestViolation(field, code, message)

private fun timestamp(
    field: String,
    value: String,
    violations: MutableList<RequestViolation>,
): Instant? {
    if (value.isBlank()) {
        violations += RequestViolation(field, "required", "$field must not be blank")
        return null
    }
    return try {
        OffsetDateTime.parse(value).toInstant().toMicrosecondPrecision()
    } catch (_: DateTimeParseException) {
        violations +=
            RequestViolation(
                field,
                "invalid_format",
                "$field must be an ISO 8601 timestamp with an offset",
            )
        null
    }
}

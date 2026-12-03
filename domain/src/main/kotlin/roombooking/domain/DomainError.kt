package roombooking.domain

sealed class DomainError(
    message: String,
) : RuntimeException(message) {
    data class Validation(
        val violations: List<Violation>,
    ) : DomainError("Request validation failed") {
        val hasInvalid: Boolean
            get() = violations.any { it.severity == ViolationSeverity.INVALID }
    }

    data class NotFound(
        val reservationId: String,
    ) : DomainError("Reservation $reservationId was not found")

    data class Conflict(
        val resourceId: String,
        val period: TimeRange,
    ) : DomainError("Resource $resourceId is already reserved for the requested period")
}

package roombooking.domain

import java.time.Duration
import java.time.Instant

enum class ViolationSeverity {
    INVALID,
    UNPROCESSABLE,
}

data class Violation(
    val field: String,
    val code: String,
    val message: String,
    val severity: ViolationSeverity,
)

data class ValidationResult(
    val violations: List<Violation> = emptyList(),
) {
    val isAcceptable: Boolean
        get() = violations.isEmpty()

    val hasInvalid: Boolean
        get() = violations.any { it.severity == ViolationSeverity.INVALID }
}

object ReservationRules {
    const val MAX_OWNER_LENGTH: Int = 100
    const val MAX_PURPOSE_LENGTH: Int = 500

    val MAX_DURATION: Duration = Duration.ofHours(8)

    fun validate(
        draft: ReservationDraft,
        now: Instant,
    ): ValidationResult {
        val violations =
            buildList {
                if (draft.resourceId.isBlank()) {
                    add(invalid("resourceId", "required", "resourceId must not be blank"))
                }
                if (draft.owner.isBlank()) {
                    add(invalid("owner", "required", "owner must not be blank"))
                } else if (draft.owner.length > MAX_OWNER_LENGTH) {
                    add(invalid("owner", "too_long", "owner must be at most $MAX_OWNER_LENGTH characters"))
                }
                if (draft.purpose.isBlank()) {
                    add(invalid("purpose", "required", "purpose must not be blank"))
                } else if (draft.purpose.length > MAX_PURPOSE_LENGTH) {
                    add(invalid("purpose", "too_long", "purpose must be at most $MAX_PURPOSE_LENGTH characters"))
                }
                if (!draft.endsAt.isAfter(draft.startsAt)) {
                    add(invalid("endsAt", "invalid_range", "endsAt must be after startsAt"))
                } else {
                    if (Duration.between(draft.startsAt, draft.endsAt) > MAX_DURATION) {
                        add(
                            unprocessable(
                                "endsAt",
                                "duration_exceeded",
                                "a reservation may last at most ${MAX_DURATION.toHours()} hours",
                            ),
                        )
                    }
                    if (!draft.startsAt.isAfter(now)) {
                        add(unprocessable("startsAt", "start_in_past", "startsAt must be in the future"))
                    }
                }
            }
        return ValidationResult(violations)
    }

    private fun invalid(
        field: String,
        code: String,
        message: String,
    ): Violation = Violation(field, code, message, ViolationSeverity.INVALID)

    private fun unprocessable(
        field: String,
        code: String,
        message: String,
    ): Violation = Violation(field, code, message, ViolationSeverity.UNPROCESSABLE)
}

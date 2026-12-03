package roombooking.domain

import java.time.Instant

data class ReservationDraft(
    val resourceId: String,
    val owner: String,
    val purpose: String,
    val startsAt: Instant,
    val endsAt: Instant,
)

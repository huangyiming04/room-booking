package roombooking.domain

import java.time.Instant

enum class ReservationStatus {
    ACTIVE,
    CANCELLED,
}

data class Reservation(
    val id: ReservationId,
    val resourceId: ResourceId,
    val owner: String,
    val purpose: String,
    val period: TimeRange,
    val createdAt: Instant,
    val status: ReservationStatus = ReservationStatus.ACTIVE,
)

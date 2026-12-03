package roombooking.service

import kotlinx.serialization.Serializable
import roombooking.domain.Reservation
import roombooking.domain.toMicrosecondPrecision

@Serializable
data class ReservationResponse(
    val id: String,
    val resourceId: String,
    val owner: String,
    val purpose: String,
    val startsAt: String,
    val endsAt: String,
    val status: String,
    val createdAt: String,
)

@Serializable
data class ReservationPageResponse(
    val items: List<ReservationResponse>,
    val limit: Int,
    val offset: Int,
)

fun Reservation.toResponse(): ReservationResponse =
    ReservationResponse(
        id = id.value,
        resourceId = resourceId.value,
        owner = owner,
        purpose = purpose,
        startsAt = period.startsAt.toMicrosecondPrecision().toString(),
        endsAt = period.endsAt.toMicrosecondPrecision().toString(),
        status = status.name,
        createdAt = createdAt.toMicrosecondPrecision().toString(),
    )

fun List<Reservation>.toPageResponse(
    limit: Int,
    offset: Int,
): ReservationPageResponse =
    ReservationPageResponse(
        items = map { it.toResponse() },
        limit = limit,
        offset = offset,
    )

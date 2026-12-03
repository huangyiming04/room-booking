package roombooking.service

import kotlinx.serialization.Serializable

@Serializable
data class CreateReservationRequest(
    val resourceId: String,
    val owner: String,
    val purpose: String,
    val startsAt: String,
    val endsAt: String,
)

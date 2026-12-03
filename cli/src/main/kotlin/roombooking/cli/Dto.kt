package roombooking.cli

import kotlinx.serialization.Serializable

@Serializable
data class HealthDto(
    val status: String,
)

@Serializable
data class ReservationDto(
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
data class ReservationPageDto(
    val items: List<ReservationDto>,
    val limit: Int,
    val offset: Int,
)

@Serializable
data class CreateReservationRequest(
    val resourceId: String,
    val owner: String,
    val purpose: String,
    val startsAt: String,
    val endsAt: String,
)

@Serializable
data class ErrorResponseDto(
    val error: ErrorDto,
)

@Serializable
data class ErrorDto(
    val code: String,
    val message: String,
    val details: List<ErrorDetailDto> = emptyList(),
)

@Serializable
data class ErrorDetailDto(
    val field: String? = null,
    val issue: String? = null,
    val message: String? = null,
)

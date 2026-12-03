package roombooking.domain

@JvmInline
value class ResourceId(
    val value: String,
) {
    init {
        require(value.isNotBlank()) { "resourceId must not be blank" }
    }
}

@JvmInline
value class ReservationId(
    val value: String,
) {
    init {
        require(value.isNotBlank()) { "reservationId must not be blank" }
    }
}

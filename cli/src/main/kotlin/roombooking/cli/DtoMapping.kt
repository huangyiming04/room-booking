package roombooking.cli

import roombooking.domain.Reservation
import roombooking.domain.ReservationId
import roombooking.domain.ReservationStatus
import roombooking.domain.ResourceId
import roombooking.domain.TimeRange
import java.time.Instant

fun ReservationDto.toDomain(): Reservation =
    Reservation(
        id = ReservationId(id),
        resourceId = ResourceId(resourceId),
        owner = owner,
        purpose = purpose,
        period = TimeRange(Instant.parse(startsAt), Instant.parse(endsAt)),
        createdAt = Instant.parse(createdAt),
        status = ReservationStatus.valueOf(status),
    )

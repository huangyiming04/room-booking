package roombooking.service.persistence

import roombooking.domain.Reservation
import roombooking.domain.ReservationDraft
import roombooking.domain.ReservationId
import roombooking.domain.ResourceId
import java.time.Instant
import java.time.LocalDate

/**
 * Storage boundary for reservations. Implementations are expected to rely on the database
 * exclusion constraint to reject overlapping active reservations atomically.
 */
interface ReservationRepository {
    suspend fun create(
        draft: ReservationDraft,
        createdAt: Instant,
    ): Reservation

    suspend fun findById(id: ReservationId): Reservation?

    suspend fun findByResourceAndDay(
        resourceId: ResourceId,
        day: LocalDate,
        limit: Int,
        offset: Int,
    ): List<Reservation>

    suspend fun cancel(id: ReservationId): Boolean
}

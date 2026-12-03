package roombooking.service

import roombooking.domain.Reservation
import roombooking.domain.ReservationDraft
import roombooking.domain.ReservationId
import roombooking.domain.ResourceId
import roombooking.service.persistence.ReservationRepository
import java.time.Instant
import java.time.LocalDate

/**
 * Test double for contract tests. Feature-specific tests can subclass it and
 * override the methods they need without editing this file.
 */
open class FakeReservationRepository(
    private val createHandler: suspend (ReservationDraft, Instant) -> Reservation = { _, _ ->
        error("create is not stubbed")
    },
    private val findByIdHandler: suspend (ReservationId) -> Reservation? = { null },
    private val cancelHandler: suspend (ReservationId) -> Boolean = { false },
) : ReservationRepository {
    override suspend fun create(
        draft: ReservationDraft,
        createdAt: Instant,
    ): Reservation = createHandler(draft, createdAt)

    override suspend fun findById(id: ReservationId): Reservation? = findByIdHandler(id)

    override suspend fun cancel(id: ReservationId): Boolean = cancelHandler(id)

    override suspend fun findByResourceAndDay(
        resourceId: ResourceId,
        day: LocalDate,
        limit: Int,
        offset: Int,
    ): List<Reservation> = TODO("Listing is not part of the shared trunk tests")
}

package roombooking.service.persistence

import roombooking.domain.ReservationId
import javax.sql.DataSource

/**
 * First-day parallel task: cancellation. The route owner implements this together
 * with CancelReservationRoute.kt and JdbcReservationCancellationTest.kt.
 */
class JdbcReservationCancellation(
    @Suppress("unused") private val dataSource: DataSource,
) {
    suspend fun cancel(id: ReservationId): Boolean = TODO("Cancellation is not implemented yet")
}

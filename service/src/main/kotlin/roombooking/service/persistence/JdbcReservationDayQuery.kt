package roombooking.service.persistence

import roombooking.domain.Reservation
import roombooking.domain.ResourceId
import java.time.LocalDate
import javax.sql.DataSource

/**
 * First-day parallel task: day listing. The route owner implements this together
 * with ListReservationsRoute.kt and JdbcReservationDayQueryTest.kt.
 */
class JdbcReservationDayQuery(
    @Suppress("unused") private val dataSource: DataSource,
) {
    suspend fun findByResourceAndDay(
        resourceId: ResourceId,
        day: LocalDate,
        limit: Int,
        offset: Int,
    ): List<Reservation> = TODO("Day listing is not implemented yet")
}

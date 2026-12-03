package roombooking.service.persistence

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import roombooking.domain.Reservation
import roombooking.domain.ReservationId
import roombooking.domain.ReservationStatus
import roombooking.domain.ResourceId
import roombooking.domain.TimeRange
import roombooking.domain.toMicrosecondPrecision
import java.sql.ResultSet
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * Day listing for one resource: `[dayT00:00:00Z, nextDayT00:00:00Z)`.
 *
 * The window test is an overlap test (`starts_at < nextDay AND ends_at > day`) rather
 * than a containment test, so a reservation that begins the previous day still appears.
 * Cancelled rows are filtered out and `(resource_id, starts_at)` carries the index.
 */
class JdbcReservationDayQuery(
    private val dataSource: DataSource,
) {
    suspend fun findByResourceAndDay(
        resourceId: ResourceId,
        day: LocalDate,
        limit: Int,
        offset: Int,
    ): List<Reservation> =
        withContext(Dispatchers.IO) {
            val dayStart = day.atStartOfDay().atOffset(ZoneOffset.UTC)
            val nextDayStart = day.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)
            dataSource.connection.use { connection ->
                connection.prepareStatement(SELECT_DAY_SQL).use { statement ->
                    statement.setString(1, resourceId.value)
                    statement.setObject(2, nextDayStart)
                    statement.setObject(3, dayStart)
                    statement.setInt(4, limit)
                    statement.setInt(5, offset)
                    statement.executeQuery().use { result ->
                        buildList {
                            while (result.next()) {
                                add(result.toReservation())
                            }
                        }
                    }
                }
            }
        }

    private fun ResultSet.toReservation(): Reservation =
        Reservation(
            id = ReservationId(getObject("id", UUID::class.java).toString()),
            resourceId = ResourceId(getString("resource_id")),
            owner = getString("owner"),
            purpose = getString("purpose"),
            period =
                TimeRange(
                    startsAt = getObject("starts_at", OffsetDateTime::class.java).toInstant().toMicrosecondPrecision(),
                    endsAt = getObject("ends_at", OffsetDateTime::class.java).toInstant().toMicrosecondPrecision(),
                ),
            createdAt = getObject("created_at", OffsetDateTime::class.java).toInstant().toMicrosecondPrecision(),
            status = ReservationStatus.valueOf(getString("status")),
        )

    private companion object {
        const val SELECT_DAY_SQL =
            """
            SELECT id, resource_id, owner, purpose, starts_at, ends_at, status, created_at
            FROM reservations
            WHERE resource_id = ?
              AND starts_at < ?
              AND ends_at > ?
              AND status = 'ACTIVE'
            ORDER BY starts_at ASC, id ASC
            LIMIT ? OFFSET ?
            """
    }
}

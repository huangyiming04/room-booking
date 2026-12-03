package roombooking.service.persistence

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import roombooking.domain.Reservation
import roombooking.domain.ReservationDraft
import roombooking.domain.ReservationId
import roombooking.domain.ReservationStatus
import roombooking.domain.ResourceId
import roombooking.domain.TimeRange
import roombooking.domain.toMicrosecondPrecision
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

class JdbcReservationRepository(
    private val dataSource: DataSource,
) : ReservationRepository {
    private val cancellation = JdbcReservationCancellation(dataSource)
    private val dayQuery = JdbcReservationDayQuery(dataSource)

    override suspend fun create(
        draft: ReservationDraft,
        createdAt: Instant,
    ): Reservation =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID()
            val startsAt = draft.startsAt.toMicrosecondPrecision()
            val endsAt = draft.endsAt.toMicrosecondPrecision()
            val storedCreatedAt = createdAt.toMicrosecondPrecision()
            dataSource.connection.use { connection ->
                connection.prepareStatement(INSERT_SQL).use { statement ->
                    statement.setObject(1, id)
                    statement.setString(2, draft.resourceId)
                    statement.setString(3, draft.owner)
                    statement.setString(4, draft.purpose)
                    statement.setObject(5, startsAt.atOffset(ZoneOffset.UTC))
                    statement.setObject(6, endsAt.atOffset(ZoneOffset.UTC))
                    statement.setString(7, ReservationStatus.ACTIVE.name)
                    statement.setObject(8, storedCreatedAt.atOffset(ZoneOffset.UTC))
                    statement.executeUpdate()
                }
            }
            Reservation(
                id = ReservationId(id.toString()),
                resourceId = ResourceId(draft.resourceId),
                owner = draft.owner,
                purpose = draft.purpose,
                period = TimeRange(startsAt, endsAt),
                createdAt = storedCreatedAt,
                status = ReservationStatus.ACTIVE,
            )
        }

    override suspend fun findById(id: ReservationId): Reservation? =
        withContext(Dispatchers.IO) {
            val uuid = runCatching { UUID.fromString(id.value) }.getOrNull() ?: return@withContext null
            dataSource.connection.use { connection ->
                connection.prepareStatement(SELECT_BY_ID_SQL).use { statement ->
                    statement.setObject(1, uuid)
                    statement.executeQuery().use { result ->
                        if (result.next()) result.toReservation() else null
                    }
                }
            }
        }

    override suspend fun cancel(id: ReservationId): Boolean = cancellation.cancel(id)

    override suspend fun findByResourceAndDay(
        resourceId: ResourceId,
        day: LocalDate,
        limit: Int,
        offset: Int,
    ): List<Reservation> = dayQuery.findByResourceAndDay(resourceId, day, limit, offset)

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
        const val INSERT_SQL =
            """
            INSERT INTO reservations (id, resource_id, owner, purpose, starts_at, ends_at, status, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """

        const val SELECT_BY_ID_SQL =
            """
            SELECT id, resource_id, owner, purpose, starts_at, ends_at, status, created_at
            FROM reservations
            WHERE id = ?
            """
    }
}

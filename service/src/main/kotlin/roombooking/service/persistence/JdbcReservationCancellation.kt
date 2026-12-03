package roombooking.service.persistence

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import roombooking.domain.ReservationId
import java.util.UUID
import javax.sql.DataSource

/**
 * Cancels a reservation without deleting it.
 *
 * The UPDATE matches on the id alone, not on `status = 'ACTIVE'`, so a second call
 * still matches the row and reports success. PostgreSQL counts a matched row as
 * updated even when the new value equals the old one, which is what makes the
 * operation idempotent while still distinguishing an unknown id.
 */
class JdbcReservationCancellation(
    private val dataSource: DataSource,
) {
    suspend fun cancel(id: ReservationId): Boolean =
        withContext(Dispatchers.IO) {
            val uuid = runCatching { UUID.fromString(id.value) }.getOrNull() ?: return@withContext false
            dataSource.connection.use { connection ->
                connection.prepareStatement(CANCEL_SQL).use { statement ->
                    statement.setObject(1, uuid)
                    statement.executeUpdate() > 0
                }
            }
        }

    private companion object {
        const val CANCEL_SQL =
            """
            UPDATE reservations
            SET status = 'CANCELLED'
            WHERE id = ?
            """
    }
}

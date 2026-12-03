package roombooking.service.persistence

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import roombooking.domain.ReservationDraft
import roombooking.domain.ReservationId
import roombooking.domain.ReservationStatus
import roombooking.domain.ResourceId
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Database-backed tests for cancellation. Each test uses its own resource id so the
 * shared container cannot leak rows between them. Skipped when Docker is unavailable,
 * which mirrors the other JDBC integration tests; CI always has Docker.
 */
class JdbcReservationCancellationTest {
    @Test
    fun `cancels an active reservation and keeps the row`() {
        val repository = database.reservations()
        val created = runBlocking { repository.create(activeDraft("room-cancel-keep"), CREATED_AT) }

        val cancelled = runBlocking { repository.cancel(created.id) }
        val loaded = runBlocking { repository.findById(created.id) }

        assertTrue(cancelled)
        assertNotNull(loaded)
        assertEquals(ReservationStatus.CANCELLED, loaded!!.status)
        assertEquals(created.period, loaded.period)
        assertEquals("alice", loaded.owner)
    }

    @Test
    fun `cancelling twice still reports success`() {
        val repository = database.reservations()
        val created = runBlocking { repository.create(activeDraft("room-cancel-twice"), CREATED_AT) }

        val first = runBlocking { repository.cancel(created.id) }
        val second = runBlocking { repository.cancel(created.id) }

        assertTrue(first)
        assertTrue(second)
        val loaded = runBlocking { repository.findById(created.id) }
        assertEquals(ReservationStatus.CANCELLED, loaded?.status)
    }

    @Test
    fun `returns false for an unknown id`() {
        val cancelled =
            runBlocking {
                database.reservations().cancel(ReservationId(UUID.randomUUID().toString()))
            }

        assertFalse(cancelled)
    }

    @Test
    fun `releases the exclusion constraint for the same resource and interval`() {
        val repository = database.reservations()
        val first = runBlocking { repository.create(activeDraft("room-cancel-rebook"), CREATED_AT) }

        runBlocking { repository.cancel(first.id) }
        val rebooked = runBlocking { repository.create(activeDraft("room-cancel-rebook"), CREATED_AT) }

        assertNotEquals(first.id, rebooked.id)
        assertEquals(ReservationStatus.ACTIVE, rebooked.status)
    }

    @Test
    fun `removes a cancelled reservation from the day listing`() {
        val repository = database.reservations()
        val created = runBlocking { repository.create(activeDraft("room-cancel-listing"), CREATED_AT) }

        runBlocking { repository.cancel(created.id) }
        val page =
            runBlocking {
                repository.findByResourceAndDay(
                    ResourceId("room-cancel-listing"),
                    LocalDate.parse("2026-12-03"),
                    limit = 20,
                    offset = 0,
                )
            }

        assertTrue(page.isEmpty(), "a cancelled reservation must not be listed")
    }

    private fun activeDraft(resourceId: String): ReservationDraft =
        ReservationDraft(
            resourceId = resourceId,
            owner = "alice",
            purpose = "Cancellation",
            startsAt = Instant.parse("2026-12-03T09:00:00Z"),
            endsAt = Instant.parse("2026-12-03T10:00:00Z"),
        )

    companion object {
        private val CREATED_AT: Instant = Instant.parse("2026-12-01T12:00:00Z")

        private lateinit var container: PostgreSQLContainer<Nothing>
        private lateinit var database: Database

        @JvmStatic
        @BeforeAll
        fun startPostgres() {
            val dockerAvailable = DockerClientFactory.instance().isDockerAvailable
            if (!dockerAvailable) {
                println("Docker is not available; skipping the JDBC cancellation integration tests.")
            }
            assumeTrue(dockerAvailable, "Docker is required for the JDBC cancellation integration tests")

            container = PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
            container.start()
            database =
                Database.connect(
                    DatabaseConfig(
                        jdbcUrl = container.jdbcUrl,
                        user = container.username,
                        password = container.password,
                        maxPoolSize = 2,
                    ),
                )
            database.migrate()
        }

        @JvmStatic
        @AfterAll
        fun stopPostgres() {
            if (this::database.isInitialized) {
                database.close()
            }
            if (this::container.isInitialized) {
                container.stop()
            }
        }
    }
}

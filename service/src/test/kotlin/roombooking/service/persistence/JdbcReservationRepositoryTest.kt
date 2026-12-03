package roombooking.service.persistence

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import roombooking.domain.ReservationDraft
import roombooking.domain.ReservationId
import java.sql.SQLException
import java.time.Instant
import java.util.UUID

class JdbcReservationRepositoryTest {
    @Test
    fun `creates and reads a reservation`() {
        val repository = database.reservations()
        val draft =
            ReservationDraft(
                resourceId = "room-b",
                owner = "bob",
                purpose = "Retrospective",
                startsAt = Instant.parse("2026-12-04T09:00:00.123456789Z"),
                endsAt = Instant.parse("2026-12-04T10:00:00.987654321Z"),
            )
        val createdAt = Instant.parse("2026-12-01T12:00:00.111222333Z")
        val expectedStartsAt = Instant.parse("2026-12-04T09:00:00.123456Z")
        val expectedEndsAt = Instant.parse("2026-12-04T10:00:00.987654Z")
        val expectedCreatedAt = Instant.parse("2026-12-01T12:00:00.111222Z")

        val created = runBlocking { repository.create(draft, createdAt) }
        val loaded = runBlocking { repository.findById(created.id) }

        assertNotNull(loaded)
        assertEquals(created.id, loaded!!.id)
        assertEquals("room-b", loaded.resourceId.value)
        assertEquals("bob", loaded.owner)
        assertEquals("Retrospective", loaded.purpose)
        assertEquals(expectedStartsAt, created.period.startsAt)
        assertEquals(expectedEndsAt, created.period.endsAt)
        assertEquals(expectedCreatedAt, created.createdAt)
        assertEquals(expectedStartsAt, loaded.period.startsAt)
        assertEquals(expectedEndsAt, loaded.period.endsAt)
        assertEquals(expectedCreatedAt, loaded.createdAt)
    }

    @Test
    fun `returns null for an unknown reservation id`() {
        val result =
            runBlocking {
                database.reservations().findById(ReservationId(UUID.randomUUID().toString()))
            }

        assertNull(result)
    }

    @Test
    fun `lets the database reject an overlapping reservation`() {
        val repository = database.reservations()
        val createdAt = Instant.parse("2026-12-01T12:00:00Z")
        runBlocking {
            repository.create(
                ReservationDraft(
                    resourceId = "room-c",
                    owner = "carol",
                    purpose = "Planning",
                    startsAt = Instant.parse("2026-12-04T13:00:00Z"),
                    endsAt = Instant.parse("2026-12-04T14:00:00Z"),
                ),
                createdAt,
            )
        }

        val exception =
            assertThrows(SQLException::class.java) {
                runBlocking {
                    repository.create(
                        ReservationDraft(
                            resourceId = "room-c",
                            owner = "dave",
                            purpose = "Review",
                            startsAt = Instant.parse("2026-12-04T13:30:00Z"),
                            endsAt = Instant.parse("2026-12-04T14:30:00Z"),
                        ),
                        createdAt,
                    )
                }
            }

        assertEquals("23P01", exception.sqlState)
    }

    companion object {
        private lateinit var container: PostgreSQLContainer<Nothing>
        private lateinit var database: Database

        @JvmStatic
        @BeforeAll
        fun startPostgres() {
            val dockerAvailable = DockerClientFactory.instance().isDockerAvailable
            if (!dockerAvailable) {
                println("Docker is not available; skipping the JDBC repository integration tests.")
            }
            assumeTrue(dockerAvailable, "Docker is required for the JDBC repository integration tests")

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

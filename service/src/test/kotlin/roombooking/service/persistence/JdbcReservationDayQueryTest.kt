package roombooking.service.persistence

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.runBlocking
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import roombooking.domain.Reservation
import roombooking.domain.ResourceId
import java.sql.DriverManager
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Database-backed tests for the day listing. Each test uses its own resource id so the
 * shared container cannot leak rows between them. Skipped when Docker is unavailable,
 * which mirrors the JDBC repository tests; CI always has Docker.
 */
class JdbcReservationDayQueryTest {
    @Test
    fun `excludes a reservation that starts exactly at the next day boundary`() {
        insert(
            id = "00000000-0000-0000-0000-000000000101",
            resourceId = "room-next-day",
            startsAt = "2026-12-04T00:00:00Z",
            endsAt = "2026-12-04T01:00:00Z",
        )

        val page = find("room-next-day")

        assertTrue(page.isEmpty(), "a reservation starting at the next day's 00:00Z must not be listed")
    }

    @Test
    fun `includes a reservation that starts the previous day and ends inside the window`() {
        insert(
            id = "00000000-0000-0000-0000-000000000102",
            resourceId = "room-previous-day",
            startsAt = "2026-12-02T23:00:00Z",
            endsAt = "2026-12-03T01:00:00Z",
        )

        val page = find("room-previous-day")

        assertEquals(1, page.size)
        val only = page.single()
        val startsAt = only.period.startsAt
        assertEquals("2026-12-02T23:00:00Z", startsAt.toString())
    }

    @Test
    fun `orders reservations with the same start by id`() {
        // Two active reservations for one resource cannot share a start: the exclusion
        // constraint rejects it. The tie-break is still part of the frozen ordering, so
        // it is observed with the constraint lifted. This container belongs to the class,
        // and the constraint and rows are restored in the finally block.
        execute("ALTER TABLE reservations DROP CONSTRAINT reservations_no_overlap")
        try {
            insert(
                id = "00000000-0000-0000-0000-000000000202",
                resourceId = "room-tie",
                startsAt = "2026-12-03T09:00:00Z",
                endsAt = "2026-12-03T10:00:00Z",
            )
            insert(
                id = "00000000-0000-0000-0000-000000000201",
                resourceId = "room-tie",
                startsAt = "2026-12-03T09:00:00Z",
                endsAt = "2026-12-03T09:30:00Z",
            )

            val ids = find("room-tie").map { it.id.value }

            assertEquals(
                listOf("00000000-0000-0000-0000-000000000201", "00000000-0000-0000-0000-000000000202"),
                ids,
            )
        } finally {
            execute("DELETE FROM reservations WHERE resource_id = 'room-tie'")
            execute(RESTORE_EXCLUSION_SQL)
        }
    }

    @Test
    fun `excludes a cancelled reservation`() {
        insert(
            id = "00000000-0000-0000-0000-000000000103",
            resourceId = "room-cancelled",
            startsAt = "2026-12-03T09:00:00Z",
            endsAt = "2026-12-03T10:00:00Z",
            status = "CANCELLED",
        )

        val page = find("room-cancelled")

        assertTrue(page.isEmpty(), "a cancelled reservation must not be listed")
    }

    @Test
    fun `applies the limit and the offset`() {
        insert("00000000-0000-0000-0000-000000000301", "room-paging", "2026-12-03T08:00:00Z", "2026-12-03T08:30:00Z")
        insert("00000000-0000-0000-0000-000000000302", "room-paging", "2026-12-03T09:00:00Z", "2026-12-03T09:30:00Z")
        insert("00000000-0000-0000-0000-000000000303", "room-paging", "2026-12-03T10:00:00Z", "2026-12-03T10:30:00Z")

        val page = find("room-paging", limit = 1, offset = 1)

        assertEquals(1, page.size)
        val only = page.single()
        val startsAt = only.period.startsAt
        assertEquals("2026-12-03T09:00:00Z", startsAt.toString())
    }

    @Test
    fun `returns an empty list when the offset is past the end`() {
        insert("00000000-0000-0000-0000-000000000401", "room-past-end", "2026-12-03T09:00:00Z", "2026-12-03T10:00:00Z")

        val page = find("room-past-end", offset = 5)

        assertTrue(page.isEmpty(), "an offset beyond the total must produce an empty page")
    }

    private fun find(
        resourceId: String,
        day: String = "2026-12-03",
        limit: Int = 20,
        offset: Int = 0,
    ): List<Reservation> =
        runBlocking {
            dayQuery.findByResourceAndDay(ResourceId(resourceId), LocalDate.parse(day), limit, offset)
        }

    private fun insert(
        id: String,
        resourceId: String,
        startsAt: String,
        endsAt: String,
        status: String = "ACTIVE",
    ) {
        DriverManager.getConnection(container.jdbcUrl, container.username, container.password).use { connection ->
            connection.prepareStatement(INSERT_SQL).use { statement ->
                statement.setObject(1, UUID.fromString(id))
                statement.setString(2, resourceId)
                statement.setString(3, "tester")
                statement.setString(4, "Day listing")
                statement.setObject(5, OffsetDateTime.parse(startsAt))
                statement.setObject(6, OffsetDateTime.parse(endsAt))
                statement.setString(7, status)
                statement.setObject(8, OffsetDateTime.parse("2026-12-01T12:00:00Z"))
                statement.executeUpdate()
            }
        }
    }

    private fun execute(sql: String) {
        DriverManager.getConnection(container.jdbcUrl, container.username, container.password).use { connection ->
            connection.createStatement().use { statement ->
                statement.execute(sql)
            }
        }
    }

    companion object {
        private const val INSERT_SQL =
            """
            INSERT INTO reservations (id, resource_id, owner, purpose, starts_at, ends_at, status, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """

        private const val RESTORE_EXCLUSION_SQL =
            """
            ALTER TABLE reservations
                ADD CONSTRAINT reservations_no_overlap
                EXCLUDE USING gist (
                    resource_id WITH =,
                    tstzrange(starts_at, ends_at, '[)') WITH &&
                ) WHERE (status = 'ACTIVE')
            """

        private lateinit var container: PostgreSQLContainer<Nothing>
        private lateinit var dataSource: HikariDataSource
        private lateinit var dayQuery: JdbcReservationDayQuery

        @JvmStatic
        @BeforeAll
        fun startPostgres() {
            val dockerAvailable = DockerClientFactory.instance().isDockerAvailable
            if (!dockerAvailable) {
                println("Docker is not available; skipping the day query integration tests.")
            }
            assumeTrue(dockerAvailable, "Docker is required for the day query integration tests")

            container = PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
            container.start()
            Flyway
                .configure()
                .dataSource(container.jdbcUrl, container.username, container.password)
                .locations("classpath:db/migration")
                .load()
                .migrate()
            dataSource =
                HikariDataSource(
                    HikariConfig().apply {
                        jdbcUrl = container.jdbcUrl
                        username = container.username
                        password = container.password
                        maximumPoolSize = 2
                        driverClassName = "org.postgresql.Driver"
                    },
                )
            dayQuery = JdbcReservationDayQuery(dataSource)
        }

        @JvmStatic
        @AfterAll
        fun stopPostgres() {
            if (this::dataSource.isInitialized) {
                dataSource.close()
            }
            if (this::container.isInitialized) {
                container.stop()
            }
        }
    }
}

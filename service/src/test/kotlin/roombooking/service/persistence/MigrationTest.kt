package roombooking.service.persistence

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.UUID

class MigrationTest {
    @Test
    fun `rejects overlapping active reservations and allows cancelled or adjacent ones`() {
        connection().use { connection ->
            insert(connection, "2026-12-03T09:00:00Z", "2026-12-03T10:00:00Z", "ACTIVE")

            val overlap =
                assertThrows(SQLException::class.java) {
                    insert(connection, "2026-12-03T09:30:00Z", "2026-12-03T10:30:00Z", "ACTIVE")
                }
            assertEquals("23P01", overlap.sqlState)

            insert(connection, "2026-12-03T09:30:00Z", "2026-12-03T10:30:00Z", "CANCELLED")
            insert(connection, "2026-12-03T10:00:00Z", "2026-12-03T11:00:00Z", "ACTIVE")

            assertEquals(3, count(connection))
        }
    }

    @Test
    fun `rejects an interval whose end is not after its start`() {
        connection().use { connection ->
            val exception =
                assertThrows(SQLException::class.java) {
                    insert(connection, "2026-12-03T10:00:00Z", "2026-12-03T09:00:00Z", "ACTIVE")
                }

            assertEquals("23514", exception.sqlState)
        }
    }

    private fun connection(): Connection = DriverManager.getConnection(container.jdbcUrl, container.username, container.password)

    private fun insert(
        connection: Connection,
        startsAt: String,
        endsAt: String,
        status: String,
    ) {
        connection
            .prepareStatement(
                """
                INSERT INTO reservations (id, resource_id, owner, purpose, starts_at, ends_at, status)
                VALUES (?, 'room-a', 'alice', 'Planning', ?::timestamptz, ?::timestamptz, ?)
                """.trimIndent(),
            ).use { statement ->
                statement.setObject(1, UUID.randomUUID())
                statement.setString(2, startsAt)
                statement.setString(3, endsAt)
                statement.setString(4, status)
                statement.executeUpdate()
            }
    }

    private fun count(connection: Connection): Int =
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT count(*) FROM reservations").use { result ->
                result.next()
                result.getInt(1)
            }
        }

    companion object {
        private lateinit var container: PostgreSQLContainer<Nothing>
        private lateinit var database: Database

        @JvmStatic
        @BeforeAll
        fun startPostgres() {
            val dockerAvailable = DockerClientFactory.instance().isDockerAvailable
            if (!dockerAvailable) {
                println("Docker is not available; skipping the PostgreSQL migration integration tests.")
            }
            assumeTrue(dockerAvailable, "Docker is required for the PostgreSQL migration integration tests")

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

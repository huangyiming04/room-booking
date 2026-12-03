package roombooking.service.persistence

import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import java.sql.Connection
import java.sql.SQLException
import java.util.UUID

class MigrationTest {
    @Test
    fun `migrations apply and reject overlapping active reservations`() {
        val dockerAvailable = DockerClientFactory.instance().isDockerAvailable
        if (!dockerAvailable) {
            println("Docker is not available; skipping the PostgreSQL migration integration test.")
        }
        assumeTrue(dockerAvailable, "Docker is required for the PostgreSQL migration integration test")

        val container = PostgreSQLContainer<Nothing>(DockerImageName.parse("postgres:17-alpine"))
        container.start()
        try {
            Flyway
                .configure()
                .dataSource(container.jdbcUrl, container.username, container.password)
                .locations("classpath:db/migration")
                .load()
                .migrate()

            driverConnection(container).use { connection ->
                insert(connection, "2026-12-03T09:00:00Z", "2026-12-03T10:00:00Z", "ACTIVE")

                assertThrows(SQLException::class.java) {
                    insert(connection, "2026-12-03T09:30:00Z", "2026-12-03T10:30:00Z", "ACTIVE")
                }

                insert(connection, "2026-12-03T09:30:00Z", "2026-12-03T10:30:00Z", "CANCELLED")

                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT count(*) FROM reservations").use { result ->
                        assertTrue(result.next())
                        assertTrue(result.getInt(1) == 2)
                    }
                }
            }
        } finally {
            container.stop()
        }
    }

    private fun driverConnection(container: PostgreSQLContainer<Nothing>): Connection =
        java.sql.DriverManager.getConnection(container.jdbcUrl, container.username, container.password)

    private fun insert(
        connection: Connection,
        startsAt: String,
        endsAt: String,
        status: String,
    ) {
        connection
            .prepareStatement(
                """
                INSERT INTO reservations (id, resource_id, owner, purpose, period, status)
                VALUES (?, 'room-a', 'alice', 'Planning', tstzrange(?::timestamptz, ?::timestamptz, '[)'), ?)
                """.trimIndent(),
            ).use { statement ->
                statement.setObject(1, UUID.randomUUID())
                statement.setString(2, startsAt)
                statement.setString(3, endsAt)
                statement.setString(4, status)
                statement.executeUpdate()
            }
    }
}

package roombooking.service.persistence

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway

class Database private constructor(
    private val dataSource: HikariDataSource,
) : AutoCloseable {
    fun migrate(): Int =
        Flyway
            .configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load()
            .migrate()
            .migrationsExecuted

    fun reservations(): ReservationRepository = JdbcReservationRepository(dataSource)

    override fun close() {
        dataSource.close()
    }

    companion object {
        fun connect(config: DatabaseConfig): Database {
            val hikariConfig =
                HikariConfig().apply {
                    jdbcUrl = config.jdbcUrl
                    username = config.user
                    password = config.password
                    maximumPoolSize = config.maxPoolSize
                    driverClassName = "org.postgresql.Driver"
                }
            return Database(HikariDataSource(hikariConfig))
        }
    }
}

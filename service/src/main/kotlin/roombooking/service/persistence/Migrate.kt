package roombooking.service.persistence

fun main() {
    val config = DatabaseConfig.fromEnvironment()
    Database.connect(config).use { database ->
        val applied = database.migrate()
        println("Applied $applied migration(s) to ${config.jdbcUrl}")
    }
}

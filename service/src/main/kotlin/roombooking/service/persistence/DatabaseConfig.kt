package roombooking.service.persistence

data class DatabaseConfig(
    val jdbcUrl: String,
    val user: String,
    val password: String,
    val maxPoolSize: Int = 10,
) {
    init {
        require(jdbcUrl.isNotBlank()) { "jdbcUrl must not be blank" }
        require(user.isNotBlank()) { "user must not be blank" }
        require(maxPoolSize > 0) { "maxPoolSize must be positive" }
    }

    companion object {
        fun fromEnvironment(env: Map<String, String> = System.getenv()): DatabaseConfig =
            DatabaseConfig(
                jdbcUrl = env["DATABASE_URL"] ?: "jdbc:postgresql://localhost:5432/roombooking",
                user = env["DATABASE_USER"] ?: "roombooking",
                password = env["DATABASE_PASSWORD"] ?: "roombooking",
                maxPoolSize = env["DATABASE_POOL_SIZE"]?.toIntOrNull() ?: 10,
            )
    }
}

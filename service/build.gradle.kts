plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktor)
    application
}

application {
    applicationName = "room-booking-service"
    mainClass.set("roombooking.service.ApplicationKt")
}

dependencies {
    implementation(project(":domain"))
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.logback.classic)
    implementation(libs.hikari)
    implementation(libs.postgresql)
    implementation(libs.flyway.core)
    implementation(libs.flyway.postgresql)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.testcontainers.postgresql)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.register<JavaExec>("migrate") {
    group = "application"
    description = "Apply Flyway migrations using DATABASE_* environment variables."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("roombooking.service.persistence.MigrateKt")
}

val dotenv: Map<String, String> =
    rootProject
        .file(".env")
        .takeIf { it.isFile }
        ?.readLines()
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
        ?.associate { line -> line.substringBefore('=').trim() to line.substringAfter('=').trim() }
        ?: emptyMap()

tasks.register<Exec>("dbUp") {
    group = "database"
    description = "Start PostgreSQL with Docker Compose and wait until it is healthy."
    workingDir = rootProject.projectDir
    commandLine("docker", "compose", "up", "-d", "--wait")
}

tasks.register<Exec>("dbDown") {
    group = "database"
    description = "Stop the PostgreSQL container without removing its volume."
    workingDir = rootProject.projectDir
    commandLine("docker", "compose", "down")
}

tasks.named<JavaExec>("migrate") {
    mustRunAfter("dbUp")
    environment(
        mapOf(
            "DATABASE_URL" to
                "jdbc:postgresql://localhost:5432/${dotenv["POSTGRES_DB"] ?: "roombooking"}",
            "DATABASE_USER" to (dotenv["POSTGRES_USER"] ?: "roombooking"),
            "DATABASE_PASSWORD" to (dotenv["POSTGRES_PASSWORD"] ?: "roombooking"),
        ),
    )
}

tasks.register("flywayMigrate") {
    group = "database"
    description = "Start PostgreSQL and apply all Flyway migrations."
    dependsOn("dbUp", "migrate")
}

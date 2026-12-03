package roombooking.service

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

class ReservationFlowIntegrationTest {
    @Test
    fun `creates and reads a reservation through the API and database`() =
        testApplication {
            configureProductionApp()
            val createdResponse =
                client.authorizedPost(
                    createBody(resourceId = "room-flow-a", startsAt = START, endsAt = END),
                )

            assertEquals(HttpStatusCode.Created, createdResponse.status)
            val location = createdResponse.headers[HttpHeaders.Location]
            assertNotNull(location)

            val created =
                json.decodeFromString<ReservationResponse>(createdResponse.bodyAsText())
            assertEquals("room-flow-a", created.resourceId)
            assertEquals("alice", created.owner)
            assertEquals(START_STORED, created.startsAt)
            assertEquals(END_STORED, created.endsAt)
            assertEquals("ACTIVE", created.status)
            assertEquals("/reservations/${created.id}", location)

            val getResponse = client.authorizedGet(location!!)
            assertEquals(HttpStatusCode.OK, getResponse.status)
            val fetched = json.decodeFromString<ReservationResponse>(getResponse.bodyAsText())
            assertEquals(created, fetched)
        }

    @Test
    fun `overlapping reservation returns 409 through the API and database`() =
        testApplication {
            configureProductionApp()
            val body = createBody(resourceId = "room-flow-b", startsAt = START, endsAt = END)

            assertEquals(HttpStatusCode.Created, client.authorizedPost(body).status)
            val conflict = client.authorizedPost(body)

            assertEquals(HttpStatusCode.Conflict, conflict.status)
            val error = json.decodeFromString<ErrorResponse>(conflict.bodyAsText())
            assertEquals("time_conflict", error.error.code)
            assertTrue(error.error.message.isNotBlank())
            assertTrue(error.error.details.isEmpty())
        }

    private fun ApplicationTestBuilder.configureProductionApp() {
        environment {
            config =
                MapApplicationConfig(
                    "app.apiToken" to TOKEN,
                    "app.database.url" to container.jdbcUrl,
                    "app.database.user" to container.username,
                    "app.database.password" to container.password,
                    "app.database.maxPoolSize" to "2",
                )
        }
        application {
            module()
        }
    }

    private suspend fun HttpClient.authorizedPost(body: String): HttpResponse =
        post("/reservations") {
            header(HttpHeaders.Authorization, "Bearer $TOKEN")
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private suspend fun HttpClient.authorizedGet(path: String): HttpResponse =
        get(path) {
            header(HttpHeaders.Authorization, "Bearer $TOKEN")
        }

    private fun createBody(
        resourceId: String,
        startsAt: String,
        endsAt: String,
    ): String =
        """
        {
          "resourceId": "$resourceId",
          "owner": "alice",
          "purpose": "Integration flow",
          "startsAt": "$startsAt",
          "endsAt": "$endsAt"
        }
        """.trimIndent()

    companion object {
        private const val TOKEN = "integration-token"
        private const val START = "2099-01-01T09:00:00.123456789Z"
        private const val END = "2099-01-01T10:00:00.987654321Z"
        private const val START_STORED = "2099-01-01T09:00:00.123456Z"
        private const val END_STORED = "2099-01-01T10:00:00.987654Z"

        private val json =
            Json {
                ignoreUnknownKeys = true
            }

        private lateinit var container: PostgreSQLContainer<Nothing>

        @JvmStatic
        @BeforeAll
        fun startPostgres() {
            val dockerAvailable = DockerClientFactory.instance().isDockerAvailable
            if (!dockerAvailable) {
                println("Docker is not available; skipping the HTTP flow integration tests.")
            }
            assumeTrue(dockerAvailable, "Docker is required for the HTTP flow integration tests")

            container = PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
            container.start()
        }

        @JvmStatic
        @AfterAll
        fun stopPostgres() {
            if (this::container.isInitialized) {
                container.stop()
            }
        }
    }
}

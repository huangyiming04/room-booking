package roombooking.service

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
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
import org.junit.jupiter.api.Assertions.assertNotEquals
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

    @Test
    fun `cancel keeps the reservation and marks it cancelled`() =
        testApplication {
            configureProductionApp()
            val created = client.createReservation("room-flow-cancel-status")

            val cancelResponse = client.authorizedDelete("/reservations/${created.id}")
            assertEquals(HttpStatusCode.NoContent, cancelResponse.status)
            assertEquals("", cancelResponse.bodyAsText())

            val getResponse = client.authorizedGet("/reservations/${created.id}")
            assertEquals(HttpStatusCode.OK, getResponse.status)
            val fetched = json.decodeFromString<ReservationResponse>(getResponse.bodyAsText())
            assertEquals("CANCELLED", fetched.status)
            assertEquals(created.startsAt, fetched.startsAt)
            assertEquals(created.endsAt, fetched.endsAt)
        }

    @Test
    fun `cancelling twice succeeds`() =
        testApplication {
            configureProductionApp()
            val created = client.createReservation("room-flow-cancel-twice")

            assertEquals(HttpStatusCode.NoContent, client.authorizedDelete("/reservations/${created.id}").status)
            assertEquals(HttpStatusCode.NoContent, client.authorizedDelete("/reservations/${created.id}").status)
        }

    @Test
    fun `booking the same interval again after cancellation succeeds`() =
        testApplication {
            configureProductionApp()
            val body = createBody(resourceId = "room-flow-rebook", startsAt = START, endsAt = END)

            val firstResponse = client.authorizedPost(body)
            assertEquals(HttpStatusCode.Created, firstResponse.status)
            val first = json.decodeFromString<ReservationResponse>(firstResponse.bodyAsText())
            assertEquals(HttpStatusCode.NoContent, client.authorizedDelete("/reservations/${first.id}").status)

            val secondResponse = client.authorizedPost(body)
            assertEquals(HttpStatusCode.Created, secondResponse.status)
            val second = json.decodeFromString<ReservationResponse>(secondResponse.bodyAsText())
            assertNotEquals(first.id, second.id)
            assertEquals("ACTIVE", second.status)
        }

    @Test
    fun `cancelled reservation does not appear in the day listing`() =
        testApplication {
            configureProductionApp()
            val created = client.createReservation("room-flow-cancel-listing")
            assertEquals(HttpStatusCode.NoContent, client.authorizedDelete("/reservations/${created.id}").status)

            val listResponse =
                client.authorizedGet("/reservations?resourceId=room-flow-cancel-listing&date=2099-01-01")
            assertEquals(HttpStatusCode.OK, listResponse.status)
            val page = json.decodeFromString<ReservationPageResponse>(listResponse.bodyAsText())
            assertTrue(page.items.isEmpty(), "the cancelled reservation must not be listed")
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

    private suspend fun HttpClient.authorizedDelete(path: String): HttpResponse =
        delete(path) {
            header(HttpHeaders.Authorization, "Bearer $TOKEN")
        }

    private suspend fun HttpClient.createReservation(resourceId: String): ReservationResponse {
        val response = authorizedPost(createBody(resourceId = resourceId, startsAt = START, endsAt = END))
        assertEquals(HttpStatusCode.Created, response.status)
        return json.decodeFromString(response.bodyAsText())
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

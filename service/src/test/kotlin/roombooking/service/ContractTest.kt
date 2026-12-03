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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ContractTest {
    private val token = "test-token"
    private val json =
        Json {
            ignoreUnknownKeys = true
        }

    @Test
    fun `health endpoint is public`() =
        testApplication {
            configureTestApp()
            val response = client.get("/health")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("""{"status":"ok"}""", response.bodyAsText())
        }

    @Test
    fun `missing token returns the unified 401 body`() =
        testApplication {
            configureTestApp()
            val response = client.get("/reservations?resourceId=room-a&date=2026-12-03")

            val error = assertError(response, HttpStatusCode.Unauthorized, "unauthorized")
            assertTrue(error.details.isEmpty())
        }

    @Test
    fun `unknown route returns the unified 404 body`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedGet("/does-not-exist")

            assertError(response, HttpStatusCode.NotFound, "not_found")
        }

    @Test
    fun `missing resource id returns a validation detail`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedGet("/reservations?date=2026-12-03")

            val error = assertError(response, HttpStatusCode.BadRequest, "validation_failed")
            assertTrue(error.details.any { it.field == "resourceId" && it.issue == "required" })
        }

    @Test
    fun `invalid date returns a validation detail`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedGet("/reservations?resourceId=room-a&date=03-12-2026")

            val error = assertError(response, HttpStatusCode.BadRequest, "validation_failed")
            assertTrue(error.details.any { it.field == "date" && it.issue == "invalid_format" })
        }

    @Test
    fun `limit above the maximum returns a validation detail`() =
        testApplication {
            configureTestApp()
            val response =
                client.authorizedGet("/reservations?resourceId=room-a&date=2026-12-03&limit=101")

            val error = assertError(response, HttpStatusCode.BadRequest, "validation_failed")
            assertTrue(error.details.any { it.field == "limit" && it.issue == "out_of_range" })
        }

    @Test
    fun `create rejects a blank owner`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedPost(createBody(owner = ""))
            val error = assertError(response, HttpStatusCode.BadRequest, "validation_failed")

            assertTrue(error.details.any { it.field == "owner" && it.issue == "required" })
        }

    @Test
    fun `create rejects an end before the start`() =
        testApplication {
            configureTestApp()
            val response =
                client.authorizedPost(
                    createBody(endsAt = "2026-12-03T08:00:00Z"),
                )
            val error = assertError(response, HttpStatusCode.BadRequest, "validation_failed")

            assertTrue(error.details.any { it.field == "endsAt" && it.issue == "invalid_range" })
        }

    @Test
    fun `malformed json returns invalid request`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedPost("{not json")

            assertError(response, HttpStatusCode.BadRequest, "invalid_request")
        }

    @Test
    fun `valid create request still returns not implemented`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedPost(createBody())

            val error = assertError(response, HttpStatusCode.NotImplemented, "not_implemented")
            assertTrue(error.details.isEmpty())
        }

    private fun ApplicationTestBuilder.configureTestApp() {
        environment {
            config = MapApplicationConfig("app.apiToken" to token)
        }
        application {
            module()
        }
    }

    private suspend fun HttpClient.authorizedGet(path: String): HttpResponse =
        get(path) {
            header(HttpHeaders.Authorization, "Bearer $token")
        }

    private suspend fun HttpClient.authorizedPost(body: String): HttpResponse =
        post("/reservations") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private fun createBody(
        owner: String = "alice",
        endsAt: String = "2026-12-03T10:00:00Z",
    ): String =
        """
        {
          "resourceId": "room-a",
          "owner": "$owner",
          "purpose": "Sprint planning",
          "startsAt": "2026-12-03T09:00:00Z",
          "endsAt": "$endsAt"
        }
        """.trimIndent()

    private suspend fun assertError(
        response: HttpResponse,
        expectedStatus: HttpStatusCode,
        expectedCode: String,
    ): ApiError {
        assertEquals(expectedStatus, response.status)
        val contentType = response.headers[HttpHeaders.ContentType]
        assertNotNull(contentType)
        assertTrue(contentType!!.startsWith("application/json"))

        val body = json.decodeFromString<ErrorResponse>(response.bodyAsText())
        assertEquals(expectedCode, body.error.code)
        assertTrue(body.error.message.isNotBlank())
        assertNotNull(body.error.details)
        return body.error
    }
}

package roombooking.service

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HealthRouteTest {
    private val token = "test-token"

    @Test
    fun `health endpoint is public`() =
        testApplication {
            configureTestApp()
            val response = client.get("/health")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("""{"status":"ok"}""", response.bodyAsText())
        }

    @Test
    fun `reservation endpoints reject requests without a token`() =
        testApplication {
            configureTestApp()
            val response = client.get("/reservations?resourceId=room-a&date=2026-12-03")

            assertEquals(HttpStatusCode.Unauthorized, response.status)
            assertTrue(response.bodyAsText().contains("\"code\":\"unauthorized\""))
        }

    @Test
    fun `reservation endpoints accept the configured token`() =
        testApplication {
            configureTestApp()
            val response =
                client.get("/reservations?resourceId=room-a&date=2026-12-03") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }

            assertEquals(HttpStatusCode.NotImplemented, response.status)
            assertTrue(response.bodyAsText().contains("\"code\":\"not_implemented\""))
        }

    private fun ApplicationTestBuilder.configureTestApp() {
        environment {
            config = MapApplicationConfig("app.apiToken" to token)
        }
        application {
            module()
        }
    }
}

package roombooking.cli

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.ConnectException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class CliHttpTest {
    private val id = "6f0f0f0f-1111-2222-3333-444455556666"
    private val reservation =
        """{"id":"$id","resourceId":"room-a","owner":"alice","purpose":"Planning",
          "startsAt":"2026-12-10T09:00:00Z","endsAt":"2026-12-10T10:00:00Z",
          "status":"ACTIVE","createdAt":"2026-12-03T12:00:00Z"}"""

    private data class Result(
        val code: Int,
        val out: String,
        val err: String,
    )

    private fun run(
        server: HttpFixture?,
        args: List<String>,
        engine: HttpClientEngine? = server?.engine,
        url: String = server?.baseUrl ?: "http://localhost:8089",
    ): Result {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val cli =
            Cli(
                PrintStream(out, true, StandardCharsets.UTF_8),
                PrintStream(err, true, StandardCharsets.UTF_8),
                emptyMap(),
            ) { base, token -> ApiClient(base, token, engine = checkNotNull(engine)) }
        val code = cli.run(args + listOf("--base-url", url, "--token", "test-token"))
        return Result(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8))
    }

    private fun createArgs(): List<String> =
        listOf(
            "add",
            "--resource-id",
            "room-a",
            "--owner",
            "alice",
            "--purpose",
            "Planning",
            "--starts-at",
            "2026-12-10T17:00:00+08:00",
            "--ends-at",
            "2026-12-10T18:00:00+08:00",
        )

    @Test
    fun `create sends authenticated JSON and prints the returned reservation`() {
        HttpFixture(201, reservation).use { server ->
            val result = run(server, createArgs())
            assertEquals(0, result.code)
            assertEquals("", result.err)
            assertTrue(result.out.contains("$id | room-a | alice | ACTIVE | 2026-12-10T09:00:00Z"))
            val request = server.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/reservations", request.path)
            assertEquals("Bearer test-token", request.token)
            val body = Json.parseToJsonElement(request.body).jsonObject
            assertEquals("2026-12-10T09:00:00Z", body.getValue("startsAt").jsonPrimitive.content)
            assertEquals("Planning", body.getValue("purpose").jsonPrimitive.content)
        }
    }

    @Test
    fun `get prints a cancelled reservation without filtering history`() {
        HttpFixture(200, reservation.replace("ACTIVE", "CANCELLED")).use { server ->
            val result = run(server, listOf("show", "--id", id))
            assertEquals(0, result.code)
            assertTrue(result.out.contains("CANCELLED"))
            assertEquals("GET", server.requests.single().method)
            assertEquals("/reservations/$id", server.requests.single().path)
        }
    }

    @Test
    fun `list encodes query parameters and displays pagination metadata`() {
        HttpFixture(200, """{"items":[$reservation],"limit":2,"offset":3}""").use { server ->
            val result =
                run(server, listOf("list", "--resource-id", "room & café", "--date", "2026-12-10", "--limit", "2", "--offset", "3"))
            assertEquals(0, result.code)
            assertTrue(result.out.contains("limit: 2 | offset: 3 | count: 1"))
            assertEquals("GET", server.requests.single().method)
            assertEquals("/reservations", server.requests.single().path)
            val query =
                server.requests.single().query!!.split("&").associate {
                    val pair = it.split("=", limit = 2)
                    URLDecoder.decode(pair[0], StandardCharsets.UTF_8) to URLDecoder.decode(pair[1], StandardCharsets.UTF_8)
                }
            assertEquals(mapOf("resourceId" to "room & café", "date" to "2026-12-10", "limit" to "2", "offset" to "3"), query)
        }
    }

    @Test
    fun `empty list is a confirmed success`() {
        HttpFixture(200, """{"items":[],"limit":20,"offset":0}""").use { server ->
            val result = run(server, listOf("list", "--resource-id", "room-a", "--date", "2026-12-10"))
            assertEquals(0, result.code)
            assertTrue(result.out.contains("No reservations."))
            assertEquals("", result.err)
        }
    }

    @Test
    fun `cancel accepts no-content response and is safe to invoke again`() {
        HttpFixture(204, "").use { server ->
            repeat(2) {
                val result = run(server, listOf("cancel", "--id", id))
                assertEquals(0, result.code)
                assertTrue(result.out.contains("Cancelled $id"))
                assertEquals("", result.err)
            }
            assertEquals(2, server.requests.size)
            assertTrue(server.requests.all { it.method == "DELETE" && it.path == "/reservations/$id" })
        }
    }

    @Test
    fun `health is public and sends no authorization when no token is configured`() {
        HttpFixture(200, """{"status":"ok"}""").use { server ->
            val output = ByteArrayOutputStream()
            val cli = Cli(PrintStream(output), env = emptyMap()) { base, token -> ApiClient(base, token, engine = server.engine) }
            val code = cli.run(listOf("health", "--base-url", server.baseUrl))
            assertEquals(0, code)
            assertTrue(output.toString().contains("status: ok"))
            assertEquals(null, server.requests.single().token)
        }
    }

    @ParameterizedTest
    @CsvSource("400,2", "422,2", "401,2", "403,2", "404,2", "409,2", "500,2", "501,2", "503,2", "429,2")
    fun `API status maps to a stable exit code and prints validation details`(
        status: Int,
        expected: Int,
    ) {
        val body = """{"error":{"code":"rejected","message":"Cannot accept request",
                "details":[{"field":"endsAt","issue":"invalid_range","message":"End must follow start"}]}}"""
        HttpFixture(status, body).use { server ->
            val result = run(server, createArgs())
            assertEquals(expected, result.code)
            assertEquals("", result.out)
            assertTrue(result.err.contains("rejected (HTTP $status): Cannot accept request"))
            assertTrue(result.err.contains("endsAt: invalid_range: End must follow start"))
            assertEquals(1, server.requests.size)
        }
    }

    @Test
    fun `non JSON server errors keep their status category without dumping the body`() {
        HttpFixture(502, "<html>internal proxy details</html>").use { server ->
            val result = run(server, listOf("show", "--id", id))
            assertEquals(2, result.code)
            assertTrue(result.err.contains("http_502"))
            assertFalse(result.err.contains("internal proxy details"))
            assertEquals("", result.out)
        }
    }

    @Test
    fun `malformed success payload produces no success output`() {
        HttpFixture(200, "not JSON").use { server ->
            val result = run(server, listOf("show", "--id", id))
            assertEquals(4, result.code)
            assertEquals("", result.out)
            assertTrue(result.err.contains("invalid_response"))
        }
    }

    @Test
    fun `wrong success status cannot confirm a cancellation`() {
        HttpFixture(200, "{}").use { server ->
            val result = run(server, listOf("cancel", "--id", id))
            assertEquals(4, result.code)
            assertEquals("", result.out)
        }
    }

    @Test
    fun `invalid second list item cannot produce partial successful output`() {
        val invalid = reservation.replace("ACTIVE", "UNKNOWN")
        HttpFixture(200, """{"items":[$reservation,$invalid],"limit":20,"offset":0}""").use { server ->
            val result = run(server, listOf("list", "--resource-id", "room-a", "--date", "2026-12-10"))
            assertEquals(4, result.code)
            assertEquals("", result.out)
        }
    }

    @Test
    fun `response page must match the requested pagination`() {
        HttpFixture(200, """{"items":[],"limit":100,"offset":0}""").use { server ->
            val result = run(server, listOf("list", "--resource-id", "room-a", "--date", "2026-12-10"))
            assertEquals(4, result.code)
            assertEquals("", result.out)
        }
    }

    @Test
    fun `redirects are not followed and do not forward credentials`() {
        HttpFixture(200, reservation).use { destination ->
            HttpFixture(302, "{}", headers = mapOf("Location" to destination.baseUrl + "/reservations/$id")).use { server ->
                val result = run(server, listOf("show", "--id", id))
                assertEquals(4, result.code)
                assertTrue(destination.requests.isEmpty())
            }
        }
    }

    @Test
    fun `connection refused returns three with target and cause without exposing token`() {
        MockEngine { throw ConnectException("Connection refused") }.use { engine ->
            val result = run(null, listOf("show", "--id", id), engine)
            assertEquals(3, result.code)
            assertEquals("", result.out)
            assertTrue(result.err.contains("http://localhost:8089"))
            assertTrue(result.err.contains("connection refused"))
            assertFalse(result.err.contains("test-token"))
        }
    }

    @Test
    fun `mutation timeout reports the cause and never retries`() {
        var requests = 0
        MockEngine { request ->
            requests++
            throw HttpRequestTimeoutException(request)
        }.use { engine ->
            val result = run(null, createArgs(), engine)
            assertEquals(3, result.code)
            assertEquals("", result.out)
            assertTrue(result.err.contains("http://localhost:8089"))
            assertTrue(result.err.contains("timed out"))
            assertTrue(result.err.contains("No result is confirmed"))
            assertEquals(1, requests)
        }
    }

    @Test
    fun `DNS failure names the target and cause`() {
        MockEngine { throw java.net.UnknownHostException("host not found") }.use { engine ->
            val result = run(null, listOf("show", "--id", id), engine)
            assertEquals(3, result.code)
            assertTrue(result.err.contains("http://localhost:8089"))
            assertTrue(result.err.contains("DNS resolution failed"))
        }
    }

    @Test
    fun `list escapes pipes backslashes and line separators within a cell`() {
        val body = reservation.replace("Planning", "a|b\\nc\\tend\\r\\\\tail")
        HttpFixture(200, """{"items":[$body],"limit":20,"offset":0}""").use { server ->
            val result = run(server, listOf("list", "--resource-id", "room-a", "--date", "2026-12-10"))
            assertEquals(0, result.code)
            assertTrue(result.out.contains("a\\|b\\nc\\tend\\r\\\\tail"))
            assertEquals(2, result.out.lines().count { it.isNotEmpty() })
        }
    }

    @ParameterizedTest
    @CsvSource("202", "206", "301", "302", "307")
    fun `unexpected success and redirects violate the response contract`(status: Int) {
        HttpFixture(status, reservation).use { server ->
            val result = run(server, listOf("show", "--id", id))
            assertEquals(4, result.code)
            assertEquals("", result.out)
        }
    }

    @Test
    fun `server text cannot expose the token or terminal control characters`() {
        HttpFixture(401, """{"error":{"code":"unauthorized","message":"test-token\u001b[31m","details":[]}}""").use { server ->
            val result = run(server, listOf("show", "--id", id))
            assertEquals(2, result.code)
            assertFalse(result.err.contains("test-token"))
            assertFalse(result.err.contains('\u001b'))
            assertTrue(result.err.contains("[redacted]"))
        }
    }
}

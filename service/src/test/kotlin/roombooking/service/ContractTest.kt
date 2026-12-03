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
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import roombooking.domain.Reservation
import roombooking.domain.ReservationDraft
import roombooking.domain.ReservationId
import roombooking.domain.ReservationStatus
import roombooking.domain.ResourceId
import roombooking.domain.TimeRange
import roombooking.service.persistence.ReservationRepository
import java.sql.SQLException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class ContractTest {
    private val token = "test-token"
    private val now = Instant.parse("2026-12-03T08:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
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
            val response = client.authorizedPost(createBody(endsAt = "2026-12-03T08:00:00Z"))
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
    fun `valid create returns 201 with location and reservation body`() =
        testApplication {
            val repository =
                FakeReservationRepository(
                    createHandler = { draft, createdAt -> reservationFor(draft, createdAt) },
                )
            configureTestApp(repository)
            val response = client.authorizedPost(createBody())

            assertEquals(HttpStatusCode.Created, response.status)
            assertEquals(
                "/reservations/$RESERVATION_ID",
                response.headers[HttpHeaders.Location],
            )

            val body = json.decodeFromString<ReservationResponse>(response.bodyAsText())
            assertEquals(RESERVATION_ID, body.id)
            assertEquals("room-a", body.resourceId)
            assertEquals("alice", body.owner)
            assertEquals("Sprint planning", body.purpose)
            assertEquals("2026-12-03T09:00:00Z", body.startsAt)
            assertEquals("2026-12-03T10:00:00Z", body.endsAt)
            assertEquals("ACTIVE", body.status)
            assertEquals("2026-12-03T08:00:00Z", body.createdAt)
        }

    @Test
    fun `create normalizes timestamps to microseconds`() =
        testApplication {
            var captured: ReservationDraft? = null
            val microClock = Clock.fixed(Instant.parse("2026-12-03T08:00:00.111222333Z"), ZoneOffset.UTC)
            val repository =
                FakeReservationRepository(
                    createHandler = { draft, createdAt ->
                        captured = draft
                        reservationFor(draft, createdAt)
                    },
                )
            configureTestApp(repository, microClock)
            val response =
                client.authorizedPost(
                    createBody(
                        startsAt = "2026-12-03T09:00:00.123456789Z",
                        endsAt = "2026-12-03T10:00:00.987654321Z",
                    ),
                )

            assertEquals(HttpStatusCode.Created, response.status)
            val body = json.decodeFromString<ReservationResponse>(response.bodyAsText())
            assertEquals("2026-12-03T09:00:00.123456Z", body.startsAt)
            assertEquals("2026-12-03T10:00:00.987654Z", body.endsAt)
            assertEquals("2026-12-03T08:00:00.111222Z", body.createdAt)
            assertEquals(Instant.parse("2026-12-03T09:00:00.123456Z"), captured?.startsAt)
            assertEquals(Instant.parse("2026-12-03T10:00:00.987654Z"), captured?.endsAt)
        }

    @Test
    fun `overlapping reservation returns 409 without leaking sql details`() =
        testApplication {
            val repository =
                FakeReservationRepository(
                    createHandler = { _, _ ->
                        throw SQLException("duplicate key value violates exclusion constraint", "23P01")
                    },
                )
            configureTestApp(repository)
            val response = client.authorizedPost(createBody())

            val error = assertError(response, HttpStatusCode.Conflict, "time_conflict")
            assertFalse(error.message.contains("exclusion constraint"))
            assertTrue(error.details.isEmpty())
        }

    @Test
    fun `unexpected database error returns 500 without leaking sql details`() =
        testApplication {
            val repository =
                FakeReservationRepository(
                    createHandler = { _, _ ->
                        throw SQLException("password authentication failed for user", "08006")
                    },
                )
            configureTestApp(repository)
            val response = client.authorizedPost(createBody())

            val error = assertError(response, HttpStatusCode.InternalServerError, "internal_error")
            assertFalse(error.message.contains("password"))
            assertTrue(error.details.isEmpty())
        }

    @Test
    fun `a start in the past returns 422`() =
        testApplication {
            configureTestApp()
            val response =
                client.authorizedPost(
                    createBody(
                        startsAt = "2026-12-03T07:00:00Z",
                        endsAt = "2026-12-03T07:30:00Z",
                    ),
                )

            val error = assertError(response, HttpStatusCode.UnprocessableEntity, "unprocessable")
            assertTrue(error.details.any { it.field == "startsAt" && it.issue == "start_in_past" })
        }

    @Test
    fun `a duration above the limit returns 422`() =
        testApplication {
            configureTestApp()
            val response =
                client.authorizedPost(
                    createBody(
                        startsAt = "2026-12-03T09:00:00Z",
                        endsAt = "2026-12-03T18:00:00Z",
                    ),
                )

            val error = assertError(response, HttpStatusCode.UnprocessableEntity, "unprocessable")
            assertTrue(error.details.any { it.field == "endsAt" && it.issue == "duration_exceeded" })
        }

    @Test
    fun `get unknown reservation returns 404`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedGet("/reservations/$RESERVATION_ID")

            assertError(response, HttpStatusCode.NotFound, "not_found")
        }

    @Test
    fun `get with a malformed id returns 400 validation_failed`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedGet("/reservations/$MALFORMED_ID")

            val error = assertError(response, HttpStatusCode.BadRequest, "validation_failed")
            assertTrue(error.details.any { it.field == "id" && it.issue == "invalid_format" })
        }

    @Test
    fun `get existing reservation returns 200 with the reservation body`() =
        testApplication {
            val repository =
                FakeReservationRepository(
                    findByIdHandler = { id -> if (id.value == RESERVATION_ID) sampleReservation() else null },
                )
            configureTestApp(repository)
            val response = client.authorizedGet("/reservations/$RESERVATION_ID")

            assertEquals(HttpStatusCode.OK, response.status)
            val body = json.decodeFromString<ReservationResponse>(response.bodyAsText())
            assertEquals(RESERVATION_ID, body.id)
            assertEquals("room-a", body.resourceId)
            assertEquals("2026-12-03T09:00:00Z", body.startsAt)
            assertEquals("2026-12-03T10:00:00Z", body.endsAt)
            assertEquals("2026-12-03T08:00:00Z", body.createdAt)
        }

    @Test
    fun `list returns the requested page and echoes the effective paging`() =
        testApplication {
            val repository =
                object : FakeReservationRepository() {
                    override suspend fun findByResourceAndDay(
                        resourceId: ResourceId,
                        day: LocalDate,
                        limit: Int,
                        offset: Int,
                    ): List<Reservation> {
                        assertEquals("room-a", resourceId.value)
                        assertEquals(LocalDate.parse("2026-12-03"), day)
                        assertEquals(5, limit)
                        assertEquals(2, offset)
                        return listOf(sampleReservation())
                    }
                }
            configureTestApp(repository)
            val response =
                client.authorizedGet("/reservations?resourceId=room-a&date=2026-12-03&limit=5&offset=2")

            assertEquals(HttpStatusCode.OK, response.status)
            val body = json.decodeFromString<ReservationPageResponse>(response.bodyAsText())
            assertEquals(5, body.limit)
            assertEquals(2, body.offset)
            assertEquals(1, body.items.size)
            assertEquals(RESERVATION_ID, body.items.single().id)
        }

    @Test
    fun `list returns an empty page with 200 when the offset is past the total`() =
        testApplication {
            val repository =
                object : FakeReservationRepository() {
                    override suspend fun findByResourceAndDay(
                        resourceId: ResourceId,
                        day: LocalDate,
                        limit: Int,
                        offset: Int,
                    ): List<Reservation> {
                        assertEquals(20, limit)
                        assertEquals(500, offset)
                        return emptyList()
                    }
                }
            configureTestApp(repository)
            val response =
                client.authorizedGet("/reservations?resourceId=room-a&date=2026-12-03&offset=500")

            assertEquals(HttpStatusCode.OK, response.status)
            val body = json.decodeFromString<ReservationPageResponse>(response.bodyAsText())
            assertTrue(body.items.isEmpty())
            assertEquals(20, body.limit)
            assertEquals(500, body.offset)
        }

    @Test
    fun `cancel returns 204 with an empty body`() =
        testApplication {
            val repository =
                FakeReservationRepository(
                    cancelHandler = { id -> id.value == RESERVATION_ID },
                )
            configureTestApp(repository)
            val response = client.authorizedDelete("/reservations/$RESERVATION_ID")

            assertEquals(HttpStatusCode.NoContent, response.status)
            assertEquals("", response.bodyAsText())
        }

    @Test
    fun `cancelling an already cancelled reservation returns 204 again`() =
        testApplication {
            var calls = 0
            val repository =
                FakeReservationRepository(
                    cancelHandler = { id ->
                        assertEquals(RESERVATION_ID, id.value)
                        calls += 1
                        true
                    },
                )
            configureTestApp(repository)

            val first = client.authorizedDelete("/reservations/$RESERVATION_ID")
            val second = client.authorizedDelete("/reservations/$RESERVATION_ID")

            assertEquals(HttpStatusCode.NoContent, first.status)
            assertEquals(HttpStatusCode.NoContent, second.status)
            assertEquals("", second.bodyAsText())
            assertEquals(2, calls)
        }

    @Test
    fun `cancel of an unknown reservation returns 404`() =
        testApplication {
            configureTestApp(FakeReservationRepository(cancelHandler = { false }))
            val response = client.authorizedDelete("/reservations/$RESERVATION_ID")

            assertError(response, HttpStatusCode.NotFound, "not_found")
        }

    @Test
    fun `cancel with a malformed id returns 400 validation_failed`() =
        testApplication {
            configureTestApp()
            val response = client.authorizedDelete("/reservations/$MALFORMED_ID")

            val error = assertError(response, HttpStatusCode.BadRequest, "validation_failed")
            assertTrue(error.details.any { it.field == "id" && it.issue == "invalid_format" })
        }

    @Test
    fun `cancel without a token returns 401`() =
        testApplication {
            configureTestApp()
            val response = client.delete("/reservations/$RESERVATION_ID")

            assertError(response, HttpStatusCode.Unauthorized, "unauthorized")
        }

    private fun ApplicationTestBuilder.configureTestApp(
        repository: ReservationRepository = FakeReservationRepository(),
        appClock: Clock = clock,
    ) {
        application {
            moduleWithDependencies(repository, token, appClock)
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

    private suspend fun HttpClient.authorizedDelete(path: String): HttpResponse =
        delete(path) {
            header(HttpHeaders.Authorization, "Bearer $token")
        }

    private fun createBody(
        resourceId: String = "room-a",
        owner: String = "alice",
        purpose: String = "Sprint planning",
        startsAt: String = "2026-12-03T09:00:00Z",
        endsAt: String = "2026-12-03T10:00:00Z",
    ): String =
        """
        {
          "resourceId": "$resourceId",
          "owner": "$owner",
          "purpose": "$purpose",
          "startsAt": "$startsAt",
          "endsAt": "$endsAt"
        }
        """.trimIndent()

    private fun reservationFor(
        draft: ReservationDraft,
        createdAt: Instant,
    ): Reservation =
        Reservation(
            id = ReservationId(RESERVATION_ID),
            resourceId = ResourceId(draft.resourceId),
            owner = draft.owner,
            purpose = draft.purpose,
            period = TimeRange(draft.startsAt, draft.endsAt),
            createdAt = createdAt,
            status = ReservationStatus.ACTIVE,
        )

    private fun sampleReservation(): Reservation =
        Reservation(
            id = ReservationId(RESERVATION_ID),
            resourceId = ResourceId("room-a"),
            owner = "alice",
            purpose = "Sprint planning",
            period =
                TimeRange(
                    Instant.parse("2026-12-03T09:00:00Z"),
                    Instant.parse("2026-12-03T10:00:00Z"),
                ),
            createdAt = Instant.parse("2026-12-03T08:00:00Z"),
            status = ReservationStatus.ACTIVE,
        )

    private suspend fun assertError(
        response: HttpResponse,
        expectedStatus: HttpStatusCode,
        expectedCode: String,
    ): ApiError {
        assertEquals(expectedStatus, response.status)
        val contentType = response.headers[HttpHeaders.ContentType]
        assertNotNull(contentType)
        assertTrue(contentType!!.startsWith("application/json"))

        val text = response.bodyAsText()
        val body = json.decodeFromString<ErrorResponse>(text)
        assertEquals(expectedCode, body.error.code)
        assertTrue(body.error.message.isNotBlank())
        assertNotNull(body.error.details)
        return body.error
    }

    private companion object {
        const val RESERVATION_ID = "11111111-1111-1111-1111-111111111111"
        const val MALFORMED_ID = "not-a-uuid"
    }
}

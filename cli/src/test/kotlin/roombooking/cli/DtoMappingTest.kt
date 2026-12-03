package roombooking.cli

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import roombooking.domain.ReservationStatus
import java.time.Instant

class DtoMappingTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
        }

    @Test
    fun `deserializes a reservation page`() {
        val page =
            json.decodeFromString<ReservationPageDto>(
                """
                {
                  "items": [
                    {
                      "id": "6f0f0f0f-1111-2222-3333-444455556666",
                      "resourceId": "room-a",
                      "owner": "alice",
                      "purpose": "Sprint planning",
                      "startsAt": "2026-12-03T09:00:00Z",
                      "endsAt": "2026-12-03T10:00:00Z",
                      "status": "ACTIVE",
                      "createdAt": "2026-12-01T12:00:00Z"
                    }
                  ],
                  "limit": 20,
                  "offset": 0
                }
                """.trimIndent(),
            )

        assertEquals(1, page.items.size)
        assertEquals(20, page.limit)
        assertEquals(0, page.offset)
    }

    @Test
    fun `maps a reservation payload to the domain model`() {
        val dto =
            ReservationDto(
                id = "6f0f0f0f-1111-2222-3333-444455556666",
                resourceId = "room-a",
                owner = "alice",
                purpose = "Sprint planning",
                startsAt = "2026-12-03T09:00:00Z",
                endsAt = "2026-12-03T10:00:00Z",
                status = "ACTIVE",
                createdAt = "2026-12-01T12:00:00Z",
            )

        val reservation = dto.toDomain()

        assertEquals("room-a", reservation.resourceId.value)
        assertEquals(Instant.parse("2026-12-03T09:00:00Z"), reservation.period.startsAt)
        assertEquals(ReservationStatus.ACTIVE, reservation.status)
        assertEquals("alice", reservation.owner)
    }
}

package roombooking.service

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import roombooking.domain.Reservation
import roombooking.domain.ReservationId
import roombooking.domain.ReservationStatus
import roombooking.domain.ResourceId
import roombooking.domain.TimeRange
import java.time.Instant

class ReservationResponseTest {
    private val reservation =
        Reservation(
            id = ReservationId("11111111-1111-1111-1111-111111111111"),
            resourceId = ResourceId("room-a"),
            owner = "alice",
            purpose = "Sprint planning",
            period =
                TimeRange(
                    Instant.parse("2026-12-03T09:00:00.123Z"),
                    Instant.parse("2026-12-03T10:00:00.456Z"),
                ),
            createdAt = Instant.parse("2026-12-01T12:00:00.789Z"),
            status = ReservationStatus.ACTIVE,
        )

    @Test
    fun `serializes every reservation field in UTC`() {
        val element = Json.parseToJsonElement(Json.encodeToString(reservation.toResponse())).jsonObject

        assertEquals(
            setOf("id", "resourceId", "owner", "purpose", "startsAt", "endsAt", "status", "createdAt"),
            element.keys,
        )
        assertEquals("11111111-1111-1111-1111-111111111111", element["id"]!!.jsonPrimitive.content)
        assertEquals("room-a", element["resourceId"]!!.jsonPrimitive.content)
        assertEquals("alice", element["owner"]!!.jsonPrimitive.content)
        assertEquals("Sprint planning", element["purpose"]!!.jsonPrimitive.content)
        assertEquals("2026-12-03T09:00:00.123Z", element["startsAt"]!!.jsonPrimitive.content)
        assertEquals("2026-12-03T10:00:00.456Z", element["endsAt"]!!.jsonPrimitive.content)
        assertEquals("ACTIVE", element["status"]!!.jsonPrimitive.content)
        assertEquals("2026-12-01T12:00:00.789Z", element["createdAt"]!!.jsonPrimitive.content)
    }

    @Test
    fun `truncates nanosecond timestamps to microseconds`() {
        val precise =
            reservation.copy(
                period =
                    TimeRange(
                        Instant.parse("2026-12-03T09:00:00.123456789Z"),
                        Instant.parse("2026-12-03T10:00:00.987654321Z"),
                    ),
                createdAt = Instant.parse("2026-12-01T12:00:00.111222333Z"),
            )
        val element = Json.parseToJsonElement(Json.encodeToString(precise.toResponse())).jsonObject

        assertEquals("2026-12-03T09:00:00.123456Z", element["startsAt"]!!.jsonPrimitive.content)
        assertEquals("2026-12-03T10:00:00.987654Z", element["endsAt"]!!.jsonPrimitive.content)
        assertEquals("2026-12-01T12:00:00.111222Z", element["createdAt"]!!.jsonPrimitive.content)
        val fraction = Regex("""\.(\d+)Z$""")
        val digits =
            fraction
                .find(element["startsAt"]!!.jsonPrimitive.content)
                ?.groupValues
                ?.get(1)
                .orEmpty()
        assertFalse(digits.length > 6)
    }

    @Test
    fun `serializes the page envelope with items limit and offset`() {
        val element =
            Json.parseToJsonElement(Json.encodeToString(listOf(reservation).toPageResponse(20, 40))).jsonObject

        assertEquals(setOf("items", "limit", "offset"), element.keys)
        assertEquals(20, element["limit"]!!.jsonPrimitive.content.toInt())
        assertEquals(40, element["offset"]!!.jsonPrimitive.content.toInt())
        val items = element["items"]!!.jsonArray
        assertEquals(1, items.size)
        assertEquals(
            "11111111-1111-1111-1111-111111111111",
            items[0].jsonObject["id"]!!.jsonPrimitive.content,
        )
        assertEquals("2026-12-03T09:00:00.123Z", items[0].jsonObject["startsAt"]!!.jsonPrimitive.content)
    }
}

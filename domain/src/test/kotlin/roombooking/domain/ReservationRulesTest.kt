package roombooking.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class ReservationRulesTest {
    private val now = Instant.parse("2026-12-03T08:00:00Z")

    @Test
    fun `accepts a valid draft`() {
        val result = ReservationRules.validate(draft(), now)

        assertTrue(result.isAcceptable)
        assertTrue(result.violations.isEmpty())
    }

    @Test
    fun `accepts a reservation of exactly the maximum duration`() {
        val result =
            ReservationRules.validate(
                draft(endsAt = Instant.parse("2026-12-03T17:00:00Z")),
                now,
            )

        assertTrue(result.isAcceptable)
    }

    @Test
    fun `rejects a blank owner`() {
        val result = ReservationRules.validate(draft(owner = "  "), now)

        assertTrue(result.hasInvalid)
        assertEquals("owner", result.violations.single().field)
        assertEquals("required", result.violations.single().code)
    }

    @Test
    fun `rejects a reversed range as invalid input`() {
        val result =
            ReservationRules.validate(
                draft(endsAt = Instant.parse("2026-12-03T08:30:00Z")),
                now,
            )

        assertTrue(result.hasInvalid)
        assertEquals("invalid_range", result.violations.single().code)
    }

    @Test
    fun `rejects a start in the past as unprocessable`() {
        val result =
            ReservationRules.validate(
                draft(
                    startsAt = Instant.parse("2026-12-03T07:00:00Z"),
                    endsAt = Instant.parse("2026-12-03T07:30:00Z"),
                ),
                now,
            )

        assertFalse(result.hasInvalid)
        assertEquals(ViolationSeverity.UNPROCESSABLE, result.violations.single().severity)
        assertEquals("start_in_past", result.violations.single().code)
    }

    @Test
    fun `rejects a reservation longer than the maximum duration as unprocessable`() {
        val result =
            ReservationRules.validate(
                draft(endsAt = Instant.parse("2026-12-03T18:30:00Z")),
                now,
            )

        assertFalse(result.hasInvalid)
        assertEquals(ViolationSeverity.UNPROCESSABLE, result.violations.single().severity)
        assertEquals("duration_exceeded", result.violations.single().code)
    }

    @Test
    fun `rejects a purpose longer than the limit`() {
        val result = ReservationRules.validate(draft(purpose = "x".repeat(501)), now)

        assertTrue(result.hasInvalid)
        assertEquals("too_long", result.violations.single().code)
    }

    private fun draft(
        resourceId: String = "room-a",
        owner: String = "alice",
        purpose: String = "Sprint planning",
        startsAt: Instant = Instant.parse("2026-12-03T09:00:00Z"),
        endsAt: Instant = Instant.parse("2026-12-03T10:00:00Z"),
    ): ReservationDraft = ReservationDraft(resourceId, owner, purpose, startsAt, endsAt)
}

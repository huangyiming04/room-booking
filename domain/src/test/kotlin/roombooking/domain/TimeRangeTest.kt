package roombooking.domain

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class TimeRangeTest {
    private val start = Instant.parse("2026-12-03T09:00:00Z")
    private val end = Instant.parse("2026-12-03T10:00:00Z")
    private val range = TimeRange(start, end)

    @Test
    fun `rejects an empty range`() {
        assertThrows(IllegalArgumentException::class.java) { TimeRange(start, start) }
    }

    @Test
    fun `rejects a reversed range`() {
        assertThrows(IllegalArgumentException::class.java) { TimeRange(end, start) }
    }

    @Test
    fun `treats touching ranges as non-overlapping`() {
        val next = TimeRange(end, end.plusSeconds(3600))

        assertFalse(range.overlaps(next))
        assertFalse(next.overlaps(range))
    }

    @Test
    fun `detects partial overlap`() {
        val shifted = TimeRange(start.plusSeconds(1800), end.plusSeconds(1800))

        assertTrue(range.overlaps(shifted))
        assertTrue(shifted.overlaps(range))
    }

    @Test
    fun `contains the start instant but not the end instant`() {
        assertTrue(range.contains(start))
        assertFalse(range.contains(end))
    }

    @Test
    fun `reports the duration`() {
        assertTrue(range.duration.seconds == 3600L)
    }
}

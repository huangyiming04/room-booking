package roombooking.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant

class TimePrecisionTest {
    @Test
    fun `truncates nanoseconds to microseconds`() {
        val input = Instant.parse("2026-12-03T09:00:00.123456789Z")

        assertEquals(Instant.parse("2026-12-03T09:00:00.123456Z"), input.toMicrosecondPrecision())
    }

    @Test
    fun `keeps values that already have microsecond precision`() {
        val input = Instant.parse("2026-12-03T09:00:00.123456Z")

        assertEquals(input, input.toMicrosecondPrecision())
    }
}

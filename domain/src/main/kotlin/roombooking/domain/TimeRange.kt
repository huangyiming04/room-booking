package roombooking.domain

import java.time.Duration
import java.time.Instant

data class TimeRange(
    val startsAt: Instant,
    val endsAt: Instant,
) {
    init {
        require(endsAt.isAfter(startsAt)) { "endsAt must be after startsAt" }
    }

    val duration: Duration
        get() = Duration.between(startsAt, endsAt)

    fun overlaps(other: TimeRange): Boolean = startsAt.isBefore(other.endsAt) && other.startsAt.isBefore(endsAt)

    fun contains(instant: Instant): Boolean = !instant.isBefore(startsAt) && instant.isBefore(endsAt)
}

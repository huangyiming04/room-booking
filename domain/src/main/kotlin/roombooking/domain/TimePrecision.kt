package roombooking.domain

import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Contract precision for stored and returned timestamps.
 *
 * PostgreSQL `timestamptz` keeps microseconds, so finer values must be truncated
 * before they cross the database or API boundary.
 */
fun Instant.toMicrosecondPrecision(): Instant = truncatedTo(ChronoUnit.MICROS)

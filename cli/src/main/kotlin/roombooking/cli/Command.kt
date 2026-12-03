package roombooking.cli

import java.time.Instant
import java.time.LocalDate

sealed interface Command {
    val baseUrl: String
    val token: String

    data class Health(
        override val baseUrl: String,
        override val token: String,
    ) : Command

    data class Create(
        override val baseUrl: String,
        override val token: String,
        val resourceId: String,
        val owner: String,
        val purpose: String,
        val startsAt: Instant,
        val endsAt: Instant,
    ) : Command

    data class Get(
        override val baseUrl: String,
        override val token: String,
        val id: String,
    ) : Command

    data class ListReservations(
        override val baseUrl: String,
        override val token: String,
        val resourceId: String,
        val date: LocalDate,
        val limit: Int,
        val offset: Int,
    ) : Command

    data class Cancel(
        override val baseUrl: String,
        override val token: String,
        val id: String,
    ) : Command
}

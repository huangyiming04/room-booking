package roombooking.cli

import kotlinx.coroutines.runBlocking
import roombooking.domain.Reservation
import java.io.PrintStream

class Cli(
    private val out: PrintStream = System.out,
    private val err: PrintStream = System.err,
) {
    fun run(args: List<String>): Int {
        val command =
            try {
                CommandParser.parse(args)
            } catch (exception: UsageException) {
                err.println(exception.message)
                return EXIT_USAGE
            }

        ApiClient(command.baseUrl, command.token).use { client ->
            return try {
                runBlocking { execute(command, client) }
                EXIT_OK
            } catch (exception: ApiException) {
                err.println("${exception.code} (HTTP ${exception.status}): ${exception.message}")
                EXIT_FAILURE
            } catch (exception: Exception) {
                err.println("Request failed: ${exception.message ?: exception::class.simpleName}")
                EXIT_FAILURE
            }
        }
    }

    private suspend fun execute(
        command: Command,
        client: ApiClient,
    ) {
        when (command) {
            is Command.Health -> {
                out.println("status: ${client.health().status}")
            }

            is Command.Create -> {
                val created =
                    client
                        .create(
                            CreateReservationRequest(
                                resourceId = command.resourceId,
                                owner = command.owner,
                                purpose = command.purpose,
                                startsAt = command.startsAt.toString(),
                                endsAt = command.endsAt.toString(),
                            ),
                        ).toDomain()
                printReservation(created)
            }

            is Command.Get -> {
                printReservation(client.get(command.id).toDomain())
            }

            is Command.ListReservations -> {
                val page = client.list(command.resourceId, command.date, command.limit, command.offset)
                if (page.items.isEmpty()) {
                    out.println("No reservations.")
                } else {
                    page.items.forEach { printReservation(it.toDomain()) }
                }
            }

            is Command.Cancel -> {
                client.cancel(command.id)
                out.println("Cancelled ${command.id}")
            }
        }
    }

    private fun printReservation(reservation: Reservation) {
        out.println(
            listOf(
                reservation.id.value,
                reservation.resourceId.value,
                reservation.owner,
                reservation.status.name,
                reservation.period.startsAt.toString(),
                reservation.period.endsAt.toString(),
                reservation.purpose,
            ).joinToString("\t"),
        )
    }

    private companion object {
        const val EXIT_OK = 0
        const val EXIT_FAILURE = 1
        const val EXIT_USAGE = 2
    }
}

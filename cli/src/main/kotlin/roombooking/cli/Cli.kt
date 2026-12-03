package roombooking.cli

import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.runBlocking
import roombooking.domain.Reservation
import java.io.IOException
import java.io.PrintStream
import java.nio.channels.UnresolvedAddressException

class Cli(
    private val out: PrintStream = System.out,
    private val err: PrintStream = System.err,
    private val env: Map<String, String> = System.getenv(),
    private val clientFactory: (String, String) -> ApiClient = { url, token -> ApiClient(url, token) },
) {
    fun run(args: List<String>): Int {
        if (args.isEmpty() || args == listOf("--help") || args == listOf("-h") ||
            (args.size == 2 && args[0] in COMMANDS && args[1] in setOf("--help", "-h"))
        ) {
            out.println(CommandParser.usage)
            return ExitCode.OK
        }
        val command =
            try {
                CommandParser.parse(args, env)
            } catch (exception: UsageException) {
                err.println(exception.message)
                return ExitCode.USAGE
            }

        return try {
            clientFactory(command.baseUrl, command.token).use { client ->
                runBlocking { execute(command, client) }
            }
            ExitCode.OK
        } catch (exception: ApiException) {
            err.println(safe("${exception.code} (HTTP ${exception.status}): ${exception.message}", command.token))
            exception.details.forEach { detail ->
                err.println(safe(listOfNotNull(detail.field, detail.issue, detail.message).joinToString(": "), command.token))
            }
            ExitCode.forHttpStatus(exception.status)
        } catch (_: HttpRequestTimeoutException) {
            unavailable()
        } catch (_: IOException) {
            unavailable()
        } catch (_: UnresolvedAddressException) {
            unavailable()
        } catch (_: Exception) {
            err.println("invalid_response: The service response could not be processed. No result is confirmed.")
            ExitCode.FAILURE
        }
    }

    private fun unavailable(): Int {
        err.println(
            "service_unavailable: Connection failed or timed out. Check the service and --base-url. " +
                "No result is confirmed; use get/list before retrying a mutation.",
        )
        return ExitCode.UNAVAILABLE
    }

    private suspend fun execute(
        command: Command,
        client: ApiClient,
    ) {
        when (command) {
            is Command.Health -> {
                val health = client.health()
                if (health.status != "ok") throw InvalidResponseException()
                out.println("status: ${health.status}")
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
                if (page.limit != command.limit || page.offset != command.offset || page.items.size > page.limit) {
                    throw InvalidResponseException()
                }
                val reservations = page.items.map { it.toDomain() }
                if (reservations.isEmpty()) {
                    out.println("No reservations.")
                } else {
                    reservations.forEach(::printReservation)
                }
                out.println("limit: ${page.limit} | offset: ${page.offset} | count: ${reservations.size}")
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
            ).joinToString("\t") { safe(it) },
        )
    }

    private fun safe(
        text: String,
        token: String = "",
    ): String {
        val redacted = if (token.isEmpty()) text else text.replace(token, "[redacted]")
        return redacted.map { if (it.isISOControl()) ' ' else it }.joinToString("")
    }

    private companion object {
        val COMMANDS = setOf("health", "create", "get", "list", "cancel")
    }
}

package roombooking.cli

import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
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
            ExitCode.REJECTED
        } catch (exception: InvalidResponseException) {
            invalidResponse()
        } catch (exception: SerializationException) {
            invalidResponse()
        } catch (exception: HttpRequestTimeoutException) {
            unavailable(command.baseUrl, command.token, exception)
        } catch (exception: IOException) {
            unavailable(command.baseUrl, command.token, exception)
        } catch (exception: UnresolvedAddressException) {
            unavailable(command.baseUrl, command.token, exception)
        } catch (_: Exception) {
            invalidResponse()
        }
    }

    private fun invalidResponse(): Int {
        err.println("invalid_response: The service response does not match the contract. No result is confirmed.")
        return ExitCode.INVALID_RESPONSE
    }

    private fun unavailable(
        baseUrl: String,
        token: String,
        exception: Exception,
    ): Int {
        val cause = generateSequence<Throwable>(exception) { it.cause }.last()
        val reason =
            when (cause) {
                is HttpRequestTimeoutException -> "request timed out"
                is java.net.ConnectException -> "connection refused or failed"
                is java.net.UnknownHostException, is UnresolvedAddressException -> "DNS resolution failed"
                else -> cause.message ?: cause.javaClass.simpleName
            }
        err.println(
            safe(
                "service_unavailable: $baseUrl: $reason. " +
                    "No result is confirmed; use show/list before retrying a mutation.",
                token,
            ),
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
            ).joinToString(" | ") { escapeCell(it) },
        )
    }

    private fun escapeCell(text: String): String =
        buildString {
            text.forEach { character ->
                append(
                    when (character) {
                        '\\' -> "\\\\"
                        '|' -> "\\|"
                        '\t' -> "\\t"
                        '\r' -> "\\r"
                        '\n' -> "\\n"
                        else -> if (character.isISOControl()) " " else character.toString()
                    },
                )
            }
        }

    private fun safe(
        text: String,
        token: String = "",
    ): String {
        val redacted = if (token.isEmpty()) text else text.replace(token, "[redacted]")
        return redacted.map { if (it.isISOControl()) ' ' else it }.joinToString("")
    }

    private companion object {
        val COMMANDS = setOf("health", "add", "show", "create", "get", "list", "cancel")
    }
}

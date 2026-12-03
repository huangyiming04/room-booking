package roombooking.cli

import java.net.URI
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.UUID

class UsageException(
    message: String,
) : RuntimeException(message)

object CommandParser {
    const val DEFAULT_BASE_URL: String = "http://localhost:8080"
    const val DEFAULT_LIMIT: Int = 20
    const val MAX_LIMIT: Int = 100

    val usage: String =
        """
        Usage: room-booking <command> [options]

        Commands:
          health
          add --resource-id <id> --owner <name> --purpose <text> --starts-at <timestamp> --ends-at <timestamp>
          show --id <reservation-id>
          list --resource-id <id> --date <yyyy-mm-dd> [--limit <1..100>] [--offset <n>]
          cancel --id <reservation-id>

        Global options:
          --base-url <url>   default: $DEFAULT_BASE_URL or ROOM_BOOKING_URL
          --token <token>    required for reservations, or ROOM_BOOKING_TOKEN
          --help            print usage without connecting to the service
        """.trimIndent()

    fun parse(
        args: List<String>,
        env: Map<String, String> = System.getenv(),
    ): Command {
        val commandName = args.firstOrNull() ?: throw UsageException(usage)
        if (commandName !in setOf("health", "add", "show", "create", "get", "list", "cancel")) {
            throw UsageException("Unknown command: $commandName\n\n$usage")
        }
        val options = parseOptions(args.drop(1))
        val baseUrl =
            options["base-url"]
                ?: env["ROOM_BOOKING_URL"]
                ?: env["ROOM_BOOKING_BASE_URL"]
                ?: DEFAULT_BASE_URL
        val token =
            options["token"]
                ?: env["ROOM_BOOKING_TOKEN"]
                ?: if (commandName == "health") "" else throw UsageException("Missing --token (or ROOM_BOOKING_TOKEN).")
        validateBaseUrl(baseUrl)
        if ((commandName != "health" && token.isBlank()) || token.any { it.isISOControl() }) {
            throw UsageException("The bearer token must be nonblank and contain no control characters")
        }

        return when (commandName) {
            "health" -> {
                ensureOnly(options, GLOBAL_OPTIONS)
                Command.Health(baseUrl, token)
            }

            "add", "create" -> {
                ensureOnly(
                    options,
                    GLOBAL_OPTIONS + setOf("resource-id", "owner", "purpose", "starts-at", "ends-at"),
                )
                val startsAt = instant(options, "starts-at")
                val endsAt = instant(options, "ends-at")
                if (!endsAt.isAfter(startsAt)) {
                    throw UsageException("--ends-at must be after --starts-at")
                }
                Command.Create(
                    baseUrl = baseUrl,
                    token = token,
                    resourceId = required(options, "resource-id"),
                    owner = bounded(options, "owner", 100),
                    purpose = bounded(options, "purpose", 500),
                    startsAt = startsAt,
                    endsAt = endsAt,
                )
            }

            "show", "get" -> {
                ensureOnly(options, GLOBAL_OPTIONS + "id")
                Command.Get(baseUrl, token, reservationId(options))
            }

            "list" -> {
                ensureOnly(options, GLOBAL_OPTIONS + setOf("resource-id", "date", "limit", "offset"))
                Command.ListReservations(
                    baseUrl = baseUrl,
                    token = token,
                    resourceId = required(options, "resource-id"),
                    date = date(options, "date"),
                    limit = intOption(options, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT),
                    offset = intOption(options, "offset", 0, 0, Int.MAX_VALUE),
                )
            }

            "cancel" -> {
                ensureOnly(options, GLOBAL_OPTIONS + "id")
                Command.Cancel(baseUrl, token, reservationId(options))
            }

            else -> {
                throw UsageException("Unknown command: $commandName\n\n$usage")
            }
        }
    }

    private fun validateBaseUrl(value: String) {
        val uri = runCatching { URI(value) }.getOrNull()
        if (uri == null || uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank() ||
            uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            uri.port == 0 || uri.port > 65535
        ) {
            throw UsageException("--base-url must be an absolute HTTP(S) URL without credentials, query or fragment")
        }
    }

    private fun bounded(
        options: Map<String, String>,
        name: String,
        maximum: Int,
    ): String {
        val value = required(options, name)
        if (value.length > maximum) {
            throw UsageException("--$name must contain at most $maximum characters")
        }
        return value
    }

    private fun reservationId(options: Map<String, String>): String {
        val value = required(options, "id")
        val parsed = runCatching { UUID.fromString(value) }.getOrNull()
        if (parsed == null || !parsed.toString().equals(value, ignoreCase = true)) {
            throw UsageException("--id must be a UUID")
        }
        return parsed.toString()
    }

    private val GLOBAL_OPTIONS = setOf("base-url", "token")

    private fun parseOptions(args: List<String>): Map<String, String> {
        val options = linkedMapOf<String, String>()
        var index = 0
        while (index < args.size) {
            val argument = args[index]
            if (!argument.startsWith("--")) {
                throw UsageException("Unexpected argument: $argument")
            }
            val body = argument.removePrefix("--")
            val separator = body.indexOf('=')
            val key: String
            val value: String
            if (separator >= 0) {
                key = body.substring(0, separator)
                value = body.substring(separator + 1)
                index += 1
            } else {
                key = body
                val next = args.getOrNull(index + 1)
                if (next == null || next.startsWith("--")) {
                    throw UsageException("Missing value for --$key")
                }
                value = next
                index += 2
            }
            if (key.isBlank()) {
                throw UsageException("Invalid option: $argument")
            }
            if (options.put(key, value) != null) {
                throw UsageException("Duplicate option: --$key")
            }
        }
        return options
    }

    private fun ensureOnly(
        options: Map<String, String>,
        allowed: Set<String>,
    ) {
        val unknown = options.keys - allowed
        if (unknown.isNotEmpty()) {
            throw UsageException("Unknown option(s): ${unknown.joinToString(", ") { "--$it" }}")
        }
    }

    private fun required(
        options: Map<String, String>,
        name: String,
    ): String {
        val value = options[name] ?: throw UsageException("Missing --$name")
        if (value.isBlank()) {
            throw UsageException("--$name must not be blank")
        }
        return value
    }

    private fun instant(
        options: Map<String, String>,
        name: String,
    ): java.time.Instant {
        val raw = required(options, name)
        return try {
            OffsetDateTime.parse(raw).toInstant()
        } catch (_: DateTimeParseException) {
            throw UsageException("--$name must be an ISO 8601 timestamp with an offset, for example 2026-12-03T09:00:00Z")
        }
    }

    private fun date(
        options: Map<String, String>,
        name: String,
    ): LocalDate {
        val raw = required(options, name)
        return try {
            LocalDate.parse(raw)
        } catch (_: DateTimeParseException) {
            throw UsageException("--$name must use the yyyy-mm-dd format")
        }
    }

    private fun intOption(
        options: Map<String, String>,
        name: String,
        default: Int,
        minimum: Int,
        maximum: Int,
    ): Int {
        val raw = options[name] ?: return default
        val value = raw.toIntOrNull() ?: throw UsageException("--$name must be an integer")
        if (value < minimum || value > maximum) {
            throw UsageException("--$name must be between $minimum and $maximum")
        }
        return value
    }
}

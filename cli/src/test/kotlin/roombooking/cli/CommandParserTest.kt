package roombooking.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

class CommandParserTest {
    private val env = mapOf("ROOM_BOOKING_TOKEN" to "env-token")

    @Test
    fun `health uses the environment token and the default base url`() {
        val command = CommandParser.parse(listOf("health"), env) as Command.Health

        assertEquals("http://localhost:8080", command.baseUrl)
        assertEquals("env-token", command.token)
    }

    @Test
    fun `global options override defaults`() {
        val command =
            CommandParser.parse(
                listOf("health", "--base-url", "https://api.example.test", "--token", "cli-token"),
                env,
            ) as Command.Health

        assertEquals("https://api.example.test", command.baseUrl)
        assertEquals("cli-token", command.token)
    }

    @Test
    fun `create parses timestamps`() {
        val command =
            CommandParser.parse(
                listOf(
                    "create",
                    "--resource-id",
                    "room-a",
                    "--owner",
                    "alice",
                    "--purpose",
                    "Sprint planning",
                    "--starts-at",
                    "2026-12-03T09:00:00Z",
                    "--ends-at",
                    "2026-12-03T10:00:00Z",
                ),
                env,
            ) as Command.Create

        assertEquals("room-a", command.resourceId)
        assertEquals("alice", command.owner)
        assertEquals("Sprint planning", command.purpose)
        assertEquals(Instant.parse("2026-12-03T09:00:00Z"), command.startsAt)
        assertEquals(Instant.parse("2026-12-03T10:00:00Z"), command.endsAt)
    }

    @Test
    fun `list applies pagination defaults`() {
        val command =
            CommandParser.parse(
                listOf("list", "--resource-id", "room-a", "--date", "2026-12-03"),
                env,
            ) as Command.ListReservations

        assertEquals(LocalDate.parse("2026-12-03"), command.date)
        assertEquals(CommandParser.DEFAULT_LIMIT, command.limit)
        assertEquals(0, command.offset)
    }

    @Test
    fun `list accepts equals style options`() {
        val command =
            CommandParser.parse(
                listOf("list", "--resource-id=room-a", "--date=2026-12-03", "--limit=50", "--offset=10"),
                env,
            ) as Command.ListReservations

        assertEquals(50, command.limit)
        assertEquals(10, command.offset)
    }

    @Test
    fun `list rejects a limit above the maximum`() {
        assertThrows(UsageException::class.java) {
            CommandParser.parse(
                listOf("list", "--resource-id", "room-a", "--date", "2026-12-03", "--limit", "101"),
                env,
            )
        }
    }

    @Test
    fun `missing token is a usage error`() {
        assertThrows(UsageException::class.java) {
            CommandParser.parse(listOf("get", "--id", "6f0f0f0f-1111-2222-3333-444455556666"), emptyMap())
        }
    }

    @Test
    fun `unknown command is a usage error`() {
        assertThrows(UsageException::class.java) {
            CommandParser.parse(listOf("archive"), env)
        }
    }

    @Test
    fun `unknown option is a usage error`() {
        assertThrows(UsageException::class.java) {
            CommandParser.parse(listOf("health", "--verbose", "true"), env)
        }
    }

    @Test
    fun `duplicate option is a usage error`() {
        assertThrows(UsageException::class.java) {
            CommandParser.parse(listOf("health", "--token", "a", "--token", "b"), env)
        }
    }

    @Test
    fun `invalid date is a usage error`() {
        assertThrows(UsageException::class.java) {
            CommandParser.parse(
                listOf("list", "--resource-id", "room-a", "--date", "03-12-2026"),
                env,
            )
        }
    }

    @Test
    fun `timestamp without an offset is a usage error`() {
        assertThrows(UsageException::class.java) {
            CommandParser.parse(
                listOf(
                    "create",
                    "--resource-id",
                    "room-a",
                    "--owner",
                    "alice",
                    "--purpose",
                    "Planning",
                    "--starts-at",
                    "2026-12-03T09:00:00",
                    "--ends-at",
                    "2026-12-03T10:00:00Z",
                ),
                env,
            )
        }
    }
}

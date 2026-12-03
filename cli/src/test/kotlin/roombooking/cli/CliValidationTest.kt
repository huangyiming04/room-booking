package roombooking.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class CliValidationTest {
    private val env = mapOf("ROOM_BOOKING_TOKEN" to "token")
    private val id = "6f0f0f0f-1111-2222-3333-444455556666"

    @Test
    fun `get and cancel require canonical UUID values`() {
        for (name in listOf("show", "cancel")) {
            assertEquals(
                id,
                (CommandParser.parse(listOf(name, "--id", id.uppercase()), env)).let {
                    when (it) {
                        is Command.Get -> it.id
                        is Command.Cancel -> it.id
                        else -> error("Wrong command")
                    }
                },
            )
            for (value in listOf("../health", "1-1-1-1-1", "not-a-uuid", "")) {
                assertThrows(UsageException::class.java) { CommandParser.parse(listOf(name, "--id", value), env) }
            }
        }
    }

    @Test
    fun `base URL rejects unsupported schemes and embedded credentials`() {
        for (url in listOf(
            "",
            "localhost:8080",
            "file:///tmp/x",
            "http://user:secret@localhost",
            "http://localhost?q=x",
            "http://localhost#x",
            "http://localhost:0",
            "http://localhost:65536",
        )) {
            assertThrows(UsageException::class.java) { CommandParser.parse(listOf("health", "--base-url", url), env) }
        }
    }

    @Test
    fun `public health does not require a token but reservations do`() {
        assertEquals("", (CommandParser.parse(listOf("health"), emptyMap()) as Command.Health).token)
        assertThrows(UsageException::class.java) { CommandParser.parse(listOf("show", "--id", id), emptyMap()) }
        for (token in listOf("", " ", "abc\r\nX: y")) {
            assertThrows(UsageException::class.java) { CommandParser.parse(listOf("show", "--id", id, "--token", token), env) }
        }
    }

    @Test
    fun `pagination rejects malformed negative and overflowing integers`() {
        val base = listOf("list", "--resource-id", "room-a", "--date", "2026-12-10")
        for ((name, value) in listOf("limit" to "0", "limit" to "101", "offset" to "-1", "offset" to "2147483648", "limit" to "one")) {
            assertThrows(UsageException::class.java) { CommandParser.parse(base + listOf("--$name", value), env) }
        }
        assertThrows(UsageException::class.java) { CommandParser.parse(base + listOf("--resource-id", "room-b"), env) }
    }

    @Test
    fun `environment options are overridden explicitly and UTC dates are strict`() {
        val command =
            CommandParser.parse(
                listOf("show", "--id", id, "--base-url", "https://example.test/api/", "--token", "explicit"),
                env + ("ROOM_BOOKING_BASE_URL" to "http://localhost:8081"),
            ) as Command.Get
        assertEquals("https://example.test/api/", command.baseUrl)
        assertEquals("explicit", command.token)
        assertThrows(UsageException::class.java) {
            CommandParser.parse(listOf("list", "--resource-id", "room-a", "--date", "2026-02-30"), env)
        }
    }

    @Test
    fun `help is available offline without constructing a client`() {
        for (args in listOf(
            emptyList(),
            listOf("--help"),
            listOf("-h"),
            listOf("add", "--help"),
            listOf("show", "--help"),
            listOf("list", "--help"),
            listOf("cancel", "--help"),
        )) {
            val output = ByteArrayOutputStream()
            val cli = Cli(PrintStream(output), env = emptyMap()) { _, _ -> error("Help must not use HTTP") }
            assertEquals(0, cli.run(args))
            assertTrue(output.toString().contains("Usage: room-booking"))
        }
    }

    @Test
    fun `invalid local input exits one without constructing a client`() {
        val output = ByteArrayOutputStream()
        val errors = ByteArrayOutputStream()
        var connected = false
        val cli =
            Cli(PrintStream(output), PrintStream(errors), env) { _, _ ->
                connected = true
                error("Must not connect")
            }
        assertEquals(1, cli.run(listOf("cancel", "--id", "bad")))
        assertFalse(connected)
        assertEquals("", output.toString())
        assertTrue(errors.toString().contains("UUID"))
    }

    @Test
    fun `create rejects reversed intervals and overlong fields before transport`() {
        val args =
            listOf(
                "add",
                "--resource-id",
                "room-a",
                "--owner",
                "alice",
                "--purpose",
                "Planning",
                "--starts-at",
                "2026-12-10T09:00:00Z",
                "--ends-at",
                "2026-12-10T10:00:00Z",
            )
        for ((name, value) in listOf("owner" to "a".repeat(101), "purpose" to "p".repeat(501), "ends-at" to "2026-12-10T08:00:00Z")) {
            val modified = args.toMutableList()
            modified[modified.indexOf("--$name") + 1] = value
            assertThrows(UsageException::class.java) { CommandParser.parse(modified, env) }
        }
    }

    @Test
    fun `URL environment follows explicit primary legacy default precedence`() {
        fun url(
            values: Map<String, String>,
            options: List<String> = emptyList(),
        ) = CommandParser.parse(listOf("health") + options, values).baseUrl
        val values = mapOf("ROOM_BOOKING_URL" to "http://localhost:8082", "ROOM_BOOKING_BASE_URL" to "http://localhost:8083")
        assertEquals("http://localhost:8082", url(values))
        assertEquals("http://localhost:8083", url(values - "ROOM_BOOKING_URL"))
        assertEquals("http://localhost:8080", url(emptyMap()))
        assertEquals("http://localhost:8084", url(values, listOf("--base-url", "http://localhost:8084")))
    }
}

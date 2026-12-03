package roombooking.cli

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

internal data class RecordedRequest(
    val method: String,
    val path: String,
    val query: String?,
    val token: String?,
    val body: String,
)

/** Real loopback HTTP, with no database or dependency on another member's endpoint. */
internal class HttpFixture(
    private val status: Int,
    private val response: String,
    private val delayMillis: Long = 0,
    private val headers: Map<String, String> = emptyMap(),
) : AutoCloseable {
    val requests = ConcurrentLinkedQueue<RecordedRequest>()
    private val executor = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.executor = executor
        server.createContext("/") { exchange ->
            try {
                requests.add(
                    RecordedRequest(
                        exchange.requestMethod,
                        exchange.requestURI.path,
                        exchange.requestURI.rawQuery,
                        exchange.requestHeaders.getFirst("Authorization"),
                        exchange.requestBody.bufferedReader().use { it.readText() },
                    ),
                )
                if (delayMillis > 0) Thread.sleep(delayMillis)
                exchange.responseHeaders.set("Content-Type", "application/json")
                headers.forEach { (key, value) -> exchange.responseHeaders.set(key, value) }
                val bytes = response.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(status, if (status == 204) -1 else bytes.size.toLong())
                if (status != 204) exchange.responseBody.write(bytes)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: java.io.IOException) {
                // A timed-out client may close before the test response is written.
            } finally {
                exchange.close()
            }
        }
        server.start()
    }

    override fun close() {
        server.stop(0)
        executor.shutdownNow()
    }
}

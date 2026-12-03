package roombooking.cli

import io.ktor.client.engine.HttpClientEngine
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.queryString
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.TestApplication
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ConcurrentLinkedQueue

internal data class RecordedRequest(
    val method: String,
    val path: String,
    val query: String?,
    val token: String?,
    val body: String,
)

/** In-process Ktor testApplication stub; no socket, database or running service. */
internal class HttpFixture(
    private val status: Int,
    private val response: String,
    private val headers: Map<String, String> = emptyMap(),
) : AutoCloseable {
    val requests = ConcurrentLinkedQueue<RecordedRequest>()
    val baseUrl = "http://localhost"
    private val application =
        TestApplication {
            application {
                routing {
                    route("/{path...}") {
                        handle {
                            requests.add(
                                RecordedRequest(
                                    call.request.httpMethod.value,
                                    call.request.path(),
                                    call.request.queryString(),
                                    call.request.headers["Authorization"],
                                    call.receiveText(),
                                ),
                            )
                            headers.forEach { (key, value) -> call.response.headers.append(key, value) }
                            call.respondText(response, ContentType.Application.Json, HttpStatusCode.fromValue(status))
                        }
                    }
                }
            }
        }
    val engine: HttpClientEngine get() = application.client.engine

    init {
        runBlocking { application.start() }
    }

    override fun close() {
        runBlocking { application.stop() }
    }
}

package roombooking.cli

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.time.LocalDate

class ApiException(
    val status: Int,
    val code: String,
    override val message: String,
    val details: List<ErrorDetailDto> = emptyList(),
) : RuntimeException(message)

class InvalidResponseException : RuntimeException("The service returned an invalid response")

class ApiClient(
    baseUrl: String,
    token: String,
    requestTimeoutMillis: Long = 5_000,
    engine: HttpClientEngine? = null,
) : AutoCloseable {
    private val root = baseUrl.trimEnd('/')
    private val transport = engine ?: CIO.create()
    private val ownsTransport = engine == null
    private val client =
        HttpClient(transport) {
            install(HttpTimeout) {
                this.requestTimeoutMillis = requestTimeoutMillis
                connectTimeoutMillis = minOf(2_000, requestTimeoutMillis)
                socketTimeoutMillis = requestTimeoutMillis
            }
            followRedirects = false
            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                    },
                )
            }
            defaultRequest {
                if (token.isNotBlank()) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            }
            expectSuccess = false
        }

    suspend fun health(): HealthDto = getBody("$root/health")

    suspend fun create(request: CreateReservationRequest): ReservationDto =
        client
            .post("$root/reservations") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }.requireStatus(201)
            .body()

    suspend fun get(id: String): ReservationDto = getBody("$root/reservations/$id")

    suspend fun list(
        resourceId: String,
        date: LocalDate,
        limit: Int,
        offset: Int,
    ): ReservationPageDto =
        client
            .get("$root/reservations") {
                parameter("resourceId", resourceId)
                parameter("date", date.toString())
                parameter("limit", limit)
                parameter("offset", offset)
            }.requireStatus(200)
            .body()

    suspend fun cancel(id: String) {
        client.delete("$root/reservations/$id").requireStatus(204)
    }

    override fun close() {
        client.close()
        if (ownsTransport) transport.close()
    }

    private suspend inline fun <reified T> getBody(url: String): T =
        client
            .get(url)
            .requireStatus(200)
            .body()

    private suspend fun HttpResponse.requireStatus(expected: Int): HttpResponse {
        if (status.value == expected) {
            return this
        }
        if (status.isSuccess() || status.value in 300..399) {
            throw InvalidResponseException()
        }
        val error = runCatching { body<ErrorResponseDto>() }.getOrNull()
        throw ApiException(
            status = status.value,
            code = error?.error?.code ?: "http_${status.value}",
            message = error?.error?.message ?: "Request failed with status ${status.value}",
            details = error?.error?.details.orEmpty(),
        )
    }
}

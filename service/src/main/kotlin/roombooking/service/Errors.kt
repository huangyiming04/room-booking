package roombooking.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.uri
import io.ktor.server.response.respond
import kotlinx.serialization.Serializable
import roombooking.domain.DomainError
import roombooking.domain.Violation
import java.sql.SQLException

@Serializable
data class ErrorResponse(
    val error: ApiError,
)

@Serializable
data class ApiError(
    val code: String,
    val message: String,
    val details: List<ErrorDetail> = emptyList(),
)

@Serializable
data class ErrorDetail(
    val field: String? = null,
    val issue: String? = null,
    val message: String? = null,
)

fun errorResponse(
    code: String,
    message: String,
    details: List<ErrorDetail> = emptyList(),
): ErrorResponse = ErrorResponse(ApiError(code, message, details))

fun Application.installErrorHandling() {
    install(StatusPages) {
        exception<DomainError> { call, cause ->
            when (cause) {
                is DomainError.Validation -> {
                    val status =
                        if (cause.hasInvalid) HttpStatusCode.BadRequest else HttpStatusCode.UnprocessableEntity
                    val code = if (cause.hasInvalid) "validation_failed" else "unprocessable"
                    val message =
                        if (cause.hasInvalid) {
                            "One or more fields are invalid"
                        } else {
                            "The request cannot be accepted"
                        }
                    call.respond(status, errorResponse(code, message, cause.violations.map(::toDetail)))
                }

                is DomainError.NotFound -> {
                    call.respond(
                        HttpStatusCode.NotFound,
                        errorResponse("not_found", cause.message ?: "Reservation not found"),
                    )
                }

                is DomainError.Conflict -> {
                    call.respond(
                        HttpStatusCode.Conflict,
                        errorResponse("time_conflict", cause.message ?: "The requested period is not available"),
                    )
                }
            }
        }
        exception<BadRequestException> { call, _ ->
            call.respond(
                HttpStatusCode.BadRequest,
                errorResponse("invalid_request", "The request could not be parsed"),
            )
        }
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled error while serving ${call.request.uri}", cause)
            call.respond(
                HttpStatusCode.InternalServerError,
                errorResponse("internal_error", "Unexpected server error"),
            )
        }
        status(HttpStatusCode.Unauthorized) { call, _ ->
            call.respond(
                HttpStatusCode.Unauthorized,
                errorResponse("unauthorized", "A valid bearer token is required"),
            )
        }
        status(HttpStatusCode.NotFound) { call, _ ->
            call.respond(
                HttpStatusCode.NotFound,
                errorResponse("not_found", "The requested resource does not exist"),
            )
        }
    }
}

private fun toDetail(violation: Violation): ErrorDetail =
    ErrorDetail(field = violation.field, issue = violation.code, message = violation.message)

fun notImplementedResponse(): ErrorResponse =
    errorResponse(
        code = "not_implemented",
        message = "Reservation handlers are not implemented yet",
    )

suspend fun ApplicationCall.respondValidation(violations: List<RequestViolation>) {
    respond(
        HttpStatusCode.BadRequest,
        errorResponse(
            code = "validation_failed",
            message = "One or more fields are invalid",
            details = violations.toErrorDetails(),
        ),
    )
}

suspend fun ApplicationCall.respondUnprocessable(violations: List<RequestViolation>) {
    respond(
        HttpStatusCode.UnprocessableEntity,
        errorResponse(
            code = "unprocessable",
            message = "The request cannot be accepted",
            details = violations.toErrorDetails(),
        ),
    )
}

suspend fun ApplicationCall.respondRepositoryFailure(exception: SQLException) {
    if (exception.sqlState == "23P01") {
        respond(
            HttpStatusCode.Conflict,
            errorResponse("time_conflict", "The requested period overlaps an active reservation"),
        )
    } else {
        application.log.error("Database error while serving ${request.uri}", exception)
        respond(
            HttpStatusCode.InternalServerError,
            errorResponse("internal_error", "Unexpected server error"),
        )
    }
}

private fun List<RequestViolation>.toErrorDetails(): List<ErrorDetail> =
    map { ErrorDetail(field = it.field, issue = it.issue, message = it.message) }

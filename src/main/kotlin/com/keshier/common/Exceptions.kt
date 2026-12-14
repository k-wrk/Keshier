package com.keshier.common

import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI

open class KeshierException(
    val status: HttpStatus,
    val code: String,
    override val message: String,
) : RuntimeException(message)

class NotFoundException(code: String, message: String) :
    KeshierException(HttpStatus.NOT_FOUND, code, message)

class ForbiddenException(code: String = "forbidden", message: String) :
    KeshierException(HttpStatus.FORBIDDEN, code, message)

class UnauthorizedException(code: String = "unauthorized", message: String) :
    KeshierException(HttpStatus.UNAUTHORIZED, code, message)

class TooManyRequestsException(code: String = "too_many_requests", message: String) :
    KeshierException(HttpStatus.TOO_MANY_REQUESTS, code, message)

class BadRequestException(code: String = "bad_request", message: String) :
    KeshierException(HttpStatus.BAD_REQUEST, code, message)

class ConflictException(code: String = "conflict", message: String) :
    KeshierException(HttpStatus.CONFLICT, code, message)

class ProviderException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(KeshierException::class)
    fun handleKeshierException(ex: KeshierException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(ex.status, ex.message).apply {
            type = URI.create("urn:keshier:error:${ex.code}")
            title = ex.status.reasonPhrase
            setProperty("code", ex.code)
        }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidation(ex: MethodArgumentNotValidException): ProblemDetail {
        val errors = ex.bindingResult.fieldErrors.associate { it.field to (it.defaultMessage ?: "invalid") }
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed").apply {
            type = URI.create("urn:keshier:error:validation_failed")
            title = "Bad Request"
            setProperty("code", "validation_failed")
            setProperty("errors", errors)
        }
    }

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgument(ex: IllegalArgumentException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.message ?: "Invalid argument").apply {
            type = URI.create("urn:keshier:error:invalid_argument")
            title = "Bad Request"
            setProperty("code", "invalid_argument")
        }
}

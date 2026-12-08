package com.dukaansaathi.common

import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/** Every error the app can show: [code] is for the app to branch on, [message] is plain words. */
class ApiException(val status: HttpStatus, val code: String, override val message: String) : RuntimeException(message)

data class ErrorBody(val code: String, val message: String)

fun notFound(what: String) = ApiException(HttpStatus.NOT_FOUND, "not_found", "$what not found")
fun badRequest(code: String, message: String) = ApiException(HttpStatus.BAD_REQUEST, code, message)
fun conflict(code: String, message: String) = ApiException(HttpStatus.CONFLICT, code, message)

@RestControllerAdvice
class ErrorHandler {
    @ExceptionHandler(ApiException::class)
    fun api(e: ApiException) = ResponseEntity.status(e.status).body(ErrorBody(e.code, e.message))

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun invalid(e: MethodArgumentNotValidException): ResponseEntity<ErrorBody> {
        val first = e.bindingResult.fieldErrors.firstOrNull()
        val message = first?.let { "${it.field}: ${it.defaultMessage}" } ?: "Invalid request"
        return ResponseEntity.badRequest().body(ErrorBody("invalid_request", message))
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadable() = ResponseEntity.badRequest().body(ErrorBody("invalid_request", "Invalid request"))

    // Two identical requests at the same moment, e.g. a double tap on Register.
    @ExceptionHandler(DataIntegrityViolationException::class)
    fun duplicate() = ResponseEntity.status(HttpStatus.CONFLICT)
        .body(ErrorBody("conflict", "That was already saved. Please try again."))

    @ExceptionHandler(ObjectOptimisticLockingFailureException::class)
    fun stale() = ResponseEntity.status(HttpStatus.CONFLICT)
        .body(ErrorBody("changed", "Someone else just changed this. Please reload."))
}

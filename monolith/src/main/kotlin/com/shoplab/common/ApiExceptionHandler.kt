package com.shoplab.common

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.time.Instant

data class ApiErrorResponse(
    val code: String,
    val message: String,
    val timestamp: Instant = Instant.now()
)

@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(ProductNotFoundException::class, OrderNotFoundException::class)
    fun handleNotFound(ex: RuntimeException): ResponseEntity<ApiErrorResponse> =
        ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ApiErrorResponse(code = "NOT_FOUND", message = ex.message ?: "Resource not found"))

    @ExceptionHandler(InsufficientStockException::class)
    fun handleInsufficientStock(ex: InsufficientStockException): ResponseEntity<ApiErrorResponse> =
        ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ApiErrorResponse(code = "INSUFFICIENT_STOCK", message = ex.message ?: "Insufficient stock"))

    @ExceptionHandler(NotificationFailedException::class)
    fun handleNotificationFailed(ex: NotificationFailedException): ResponseEntity<ApiErrorResponse> =
        ResponseEntity.status(HttpStatus.BAD_GATEWAY)
            .body(ApiErrorResponse(code = "NOTIFICATION_FAILED", message = ex.message ?: "Notification failed"))

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidation(ex: MethodArgumentNotValidException): ResponseEntity<ApiErrorResponse> {
        val detail = ex.bindingResult.fieldErrors.joinToString(", ") { "${it.field}: ${it.defaultMessage}" }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ApiErrorResponse(code = "VALIDATION_ERROR", message = detail))
    }

    @ExceptionHandler(NotImplementedError::class)
    fun handleNotImplemented(ex: NotImplementedError): ResponseEntity<ApiErrorResponse> =
        ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED)
            .body(ApiErrorResponse(code = "NOT_IMPLEMENTED", message = ex.message ?: "Not implemented yet"))
}

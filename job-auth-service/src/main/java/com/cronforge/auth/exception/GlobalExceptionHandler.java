package com.cronforge.auth.exception;

import com.cronforge.auth.dto.ApiErrorResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public Mono<ResponseEntity<ApiErrorResponse>> handleEmailExists(
            EmailAlreadyExistsException ex, ServerWebExchange exchange) {
        return buildError(HttpStatus.CONFLICT, ex.getMessage(), exchange, null);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public Mono<ResponseEntity<ApiErrorResponse>> handleInvalidCredentials(
            InvalidCredentialsException ex, ServerWebExchange exchange) {
        return buildError(HttpStatus.UNAUTHORIZED, ex.getMessage(), exchange, null);
    }

    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<ApiErrorResponse>> handleValidationErrors(
            WebExchangeBindException ex, ServerWebExchange exchange) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return buildError(HttpStatus.BAD_REQUEST, "Request validation failed", exchange, fieldErrors);
    }

    @ExceptionHandler(ServerWebInputException.class)
    public Mono<ResponseEntity<ApiErrorResponse>> handleInvalidInput(
            ServerWebInputException ex, ServerWebExchange exchange) {
        String message = ex.getReason() != null ? ex.getReason() : "Invalid request input";
        return buildError(HttpStatus.BAD_REQUEST, message, exchange, null);
    }

    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<ApiErrorResponse>> handleUnexpected(
            Exception ex, ServerWebExchange exchange) {
        log.error("Unhandled auth error on {}", exchange.getRequest().getPath(), ex);
        return buildError(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", exchange, null);
    }

    private Mono<ResponseEntity<ApiErrorResponse>> buildError(
            HttpStatus status,
            String message,
            ServerWebExchange exchange,
            Map<String, String> validationErrors) {
        ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                exchange.getRequest().getPath().value(),
                validationErrors
        );
        return Mono.just(ResponseEntity.status(status).body(body));
    }
}

package com.hua.mygov.govapp.controller.rest.error;

import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;

/**
 * Provides global error handling for the REST API (/api/**). Returns JSON instead of HTML pages.
 */
@RestControllerAdvice(basePackages = "com.hua.mygov.govapp.controller.rest")
@Order(1)
public class GlobalErrorHandlerRestControllerAdvice {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalErrorHandlerRestControllerAdvice.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleAnyError(final Exception exception,
                                                   final HttpServletRequest httpServletRequest) {
        HttpStatus httpStatus = HttpStatus.INTERNAL_SERVER_ERROR;

        if (exception instanceof NoResourceFoundException) {
            httpStatus = HttpStatus.NOT_FOUND;
        } else if (exception instanceof SecurityException) {
            httpStatus = HttpStatus.UNAUTHORIZED;
        } else if (exception instanceof AuthorizationDeniedException) {
            httpStatus = HttpStatus.FORBIDDEN;
        } else if (exception instanceof ResponseStatusException responseStatusException) {
            try {
                httpStatus = HttpStatus.valueOf(responseStatusException.getStatusCode().value());
            } catch (Exception ignored) {}
        } else if (exception instanceof ErrorResponse errorResponse) {
            // Εξαιρέσεις του Spring MVC με δικό τους status: 405 (λάθος μέθοδος), 415 (λάθος Content-Type) κ.λπ.
            try {
                httpStatus = HttpStatus.valueOf(errorResponse.getStatusCode().value());
            } catch (Exception ignored) {}
            // (3) ΠΡΟΤΕΙΝΟΜΕΝΟ: νέα else-if για τις εξωτερικές υπηρεσίες
        } else if (exception instanceof RemoteUnavailableException) {
            httpStatus = HttpStatus.SERVICE_UNAVAILABLE;   // 503
        } else if (exception instanceof RemoteUncertainException) {
            httpStatus = HttpStatus.ACCEPTED;              // 202
        } else if (exception instanceof RemoteRejectedException) {
            httpStatus = HttpStatus.BAD_GATEWAY;           // 502
            //έλεγχοι στα services -> 400
        } else if (exception instanceof IllegalArgumentException) {
            httpStatus = HttpStatus.BAD_REQUEST;
        }
        LOGGER.warn("REST error [{} {}] -> status={} cause={}: {}",
                httpServletRequest.getMethod(),
                httpServletRequest.getRequestURI(),
                httpStatus.value(),
                exception.getClass().getSimpleName(),
                exception.getMessage()
        );

        //στο 500 να μη φαίνεται το εσωτερικό μήνυμα στον χρήστη
        final String message = httpStatus.is5xxServerError()
                && !(exception instanceof RemoteUnavailableException)
                && !(exception instanceof RemoteRejectedException)
                ? "Απρόσμενο σφάλμα"
                : exception instanceof ResponseStatusException rse && rse.getReason() != null
                        ? rse.getReason() // μόνο το κείμενο, χωρίς το πρόθεμα "401 UNAUTHORIZED"
                        : exception.getMessage();

        final ApiError apiError = new ApiError(
                Instant.now(),
                httpStatus.value(),
                httpStatus.getReasonPhrase(),
                message,
                httpServletRequest.getRequestURI()
        );

        return ResponseEntity.status(httpStatus).body(apiError);
    }
}
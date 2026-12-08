package com.hua.mygov.govapp.controller.rest.error;

import com.hua.mygov.govapp.core.service.exception.AuthenticationFailedException;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.integration.exception.RemoteContractException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.stream.Collectors;

/**
 * Αντιστοιχίζει τις εξαιρέσεις των services σε HTTP status (Πίνακας 14 της αναφοράς), με το ίδιο σχήμα
 * ApiError που χρησιμοποιεί η GlobalErrorHandlerRestControllerAdvice.
 * <p>
 * Έχει @Order(0), δηλαδή ελέγχεται ΠΡΙΝ από τη GlobalErrorHandlerRestControllerAdvice (@Order(1)).
 * Χειρίζεται ΜΟΝΟ τις παρακάτω εξαιρέσεις· όλες οι υπόλοιπες συνεχίζουν να πηγαίνουν στη γενική.
 */
@RestControllerAdvice(basePackages = "com.hua.mygov.govapp.controller.rest")
@Order(0)
public class ServiceExceptionRestControllerAdvice {

    private static final Logger LOGGER = LoggerFactory.getLogger(ServiceExceptionRestControllerAdvice.class);

    @ExceptionHandler(BusinessRuleException.class)
    public ResponseEntity<ApiError> businessRule(final BusinessRuleException e, final HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, e.getMessage(), e, request);               // 400
    }

    @ExceptionHandler(AuthenticationFailedException.class)
    public ResponseEntity<ApiError> authentication(final AuthenticationFailedException e, final HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, e.getMessage(), e, request);              // 401
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiError> forbidden(final ForbiddenException e, final HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, e.getMessage(), e, request);                 // 403
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> notFound(final NotFoundException e, final HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, e.getMessage(), e, request);                 // 404
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiError> conflict(final ConflictException e, final HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, e.getMessage(), e, request);                  // 409
    }

    /** Μη έγκυρη απάντηση εξωτερικής υπηρεσίας (π.χ. MITOS): βλάβη υποδομής, όχι σφάλμα χρήστη. */
    @ExceptionHandler(RemoteContractException.class)
    public ResponseEntity<ApiError> remoteContract(final RemoteContractException e, final HttpServletRequest request) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage(), e, request);       // 503
    }

    /** Bean Validation στα request DTO των controllers (B2γ): 400 με τα πεδία που απέτυχαν. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> validation(final MethodArgumentNotValidException e, final HttpServletRequest request) {
        final String message = e.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, message, e, request);                      // 400
    }

    private ResponseEntity<ApiError> build(final HttpStatus status, final String message, final Exception e,
                                           final HttpServletRequest request) {
        LOGGER.warn("REST error [{} {}] -> status={} cause={}: {}",
                request.getMethod(), request.getRequestURI(), status.value(),
                e.getClass().getSimpleName(), message);
        final ApiError apiError = new ApiError(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI());
        return ResponseEntity.status(status).body(apiError);
    }
}

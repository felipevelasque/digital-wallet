package com.felipevelasque.wallet.common.error;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;
import com.felipevelasque.wallet.common.exception.ConflictException;
import com.felipevelasque.wallet.common.exception.DomainException;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.common.exception.UnauthorizedException;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error into a response in the Problem Details format (RFC 9457),
 * with {@code Content-Type: application/problem+json}.
 *
 * <p>Extending {@link ResponseEntityExceptionHandler} gives us Problem Details for free for
 * Spring MVC's own errors (malformed JSON, missing header, unsupported method...). We add:
 * <ul>
 *   <li>our domain exceptions, each mapped to its status code;</li>
 *   <li>a field-by-field list for Bean Validation errors;</li>
 *   <li>a safe 500 for anything unexpected, which never leaks internal details.</li>
 * </ul>
 *
 * <p>Every response also carries {@code code} (stable, for programs) and {@code timestamp}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        return fromDomainException(HttpStatus.NOT_FOUND, ex);
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail handleConflict(ConflictException ex) {
        return fromDomainException(HttpStatus.CONFLICT, ex);
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail handleBusinessRule(BusinessRuleException ex) {
        return fromDomainException(HttpStatus.UNPROCESSABLE_CONTENT, ex);
    }

    @ExceptionHandler(UnauthorizedException.class)
    ProblemDetail handleUnauthorized(UnauthorizedException ex) {
        return fromDomainException(HttpStatus.UNAUTHORIZED, ex);
    }

    /** No token, malformed token, bad signature or expired token (raised by Spring Security). */
    @ExceptionHandler(AuthenticationException.class)
    ProblemDetail handleAuthentication(AuthenticationException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Missing or invalid access token.");
        return withExtras(problem, "UNAUTHORIZED");
    }

    /** Valid token, but the role is not allowed to do this (e.g. a merchant sending money). */
    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "You are not allowed to perform this operation.");
        return withExtras(problem, "FORBIDDEN");
    }

    /**
     * Could not lock an account in time (lock timeout) or the database broke a deadlock.
     * Nothing was written (the transaction rolled back), so the client can safely try again.
     * 503 + {@code Retry-After}: a temporary condition on our side, not a client error.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> handleLockFailure(PessimisticLockingFailureException ex) {
        log.warn("Lock not acquired: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "The account is busy. Please try again.");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(withExtras(problem, "ACCOUNT_BUSY"));
    }

    /** Last resort: log the full error for us, return a generic message to the client. */
    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
        return withExtras(problem, "INTERNAL_ERROR");
    }

    /** Bean Validation failed on a request body annotated with {@code @Valid}. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        List<FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
                .toList();

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Request has invalid fields.");
        problem.setProperty("errors", errors);
        return ResponseEntity.status(status).headers(headers).body(withExtras(problem, "VALIDATION_ERROR"));
    }

    /** Adds {@code code} and {@code timestamp} to the errors Spring MVC handles by itself. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        if (body instanceof ProblemDetail problem && problem.getProperties() == null) {
            // e.g. 405 -> METHOD_NOT_ALLOWED, 415 -> UNSUPPORTED_MEDIA_TYPE
            HttpStatus known = HttpStatus.resolve(status.value());
            withExtras(problem, known != null ? known.name() : "ERROR");
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private ProblemDetail fromDomainException(HttpStatus status, DomainException ex) {
        return withExtras(ProblemDetail.forStatusAndDetail(status, ex.getMessage()), ex.getCode());
    }

    private ProblemDetail withExtras(ProblemDetail problem, String code) {
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    /** One invalid field: which field and what is wrong with it. */
    public record FieldError(String field, String message) {
    }
}

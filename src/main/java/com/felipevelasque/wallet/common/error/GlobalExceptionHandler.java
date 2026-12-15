package com.felipevelasque.wallet.common.error;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;
import com.felipevelasque.wallet.common.exception.ConflictException;
import com.felipevelasque.wallet.common.exception.DomainException;
import com.felipevelasque.wallet.common.exception.ForbiddenException;
import com.felipevelasque.wallet.common.exception.InvalidRequestException;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.common.exception.UnauthorizedException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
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
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every error as Problem Details (RFC 9457) with a stable {@code code}, a {@code timestamp} (ADR 9) and the
 * {@code traceId} that finds the request in the logs (ADR 33).
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    static final String REJECTIONS_METRIC = "wallet.business.rejections";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Tracer tracer;
    private final MeterRegistry meterRegistry;

    GlobalExceptionHandler(Tracer tracer, MeterRegistry meterRegistry) {
        this.tracer = tracer;
        this.meterRegistry = meterRegistry;
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail handleInvalidRequest(InvalidRequestException ex) {
        return fromDomainException(HttpStatus.BAD_REQUEST, ex);
    }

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

    @ExceptionHandler(ForbiddenException.class)
    ProblemDetail handleForbidden(ForbiddenException ex) {
        return fromDomainException(HttpStatus.FORBIDDEN, ex);
    }

    @ExceptionHandler(AuthenticationException.class)
    ProblemDetail handleAuthentication(AuthenticationException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Missing or invalid access token.");
        return withExtras(problem, "UNAUTHORIZED");
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "You are not allowed to perform this operation.");
        return withExtras(problem, "FORBIDDEN");
    }

    /** Lock timeout or deadlock: the transaction rolled back, so retrying is safe (ADR 18). */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> handleLockFailure(PessimisticLockingFailureException ex) {
        log.warn("Lock not acquired: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "The account is busy. Please try again.");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(withExtras(problem, "ACCOUNT_BUSY"));
    }

    /** Never leaks internals: the cause goes to the log, the client gets a generic message. */
    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
        return withExtras(problem, "INTERNAL_ERROR");
    }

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

    /** Constraints on query parameters and headers, in the same shape as body validation errors. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        List<FieldError> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldError(
                                result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
                .toList();

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Request has invalid parameters.");
        problem.setProperty("errors", errors);
        return ResponseEntity.status(status).headers(headers).body(withExtras(problem, "VALIDATION_ERROR"));
    }

    /** Spring MVC's own errors (405, 415, malformed JSON...) also get {@code code} and {@code timestamp}. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        if (body instanceof ProblemDetail problem && problem.getProperties() == null) {
            HttpStatus known = HttpStatus.resolve(status.value());
            withExtras(problem, known != null ? known.name() : "ERROR");
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    /** Domain codes are a fixed set, so they are safe as a metric tag (ADR 35). */
    private ProblemDetail fromDomainException(HttpStatus status, DomainException ex) {
        meterRegistry.counter(REJECTIONS_METRIC, "code", ex.getCode()).increment();
        return withExtras(ProblemDetail.forStatusAndDetail(status, ex.getMessage()), ex.getCode());
    }

    private ProblemDetail withExtras(ProblemDetail problem, String code) {
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now());
        Span span = tracer.currentSpan();
        if (span != null && !span.context().traceId().isEmpty()) {
            problem.setProperty("traceId", span.context().traceId());
        }
        return problem;
    }

    public record FieldError(String field, String message) {
    }
}

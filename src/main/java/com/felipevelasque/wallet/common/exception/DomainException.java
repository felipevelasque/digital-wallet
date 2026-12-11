package com.felipevelasque.wallet.common.exception;

/**
 * Base class for every expected business error (insufficient balance, user not found...).
 *
 * <p>Domain exceptions know nothing about HTTP. The {@code GlobalExceptionHandler} decides
 * which status code each kind maps to. That keeps the business rules independent of the web layer.
 *
 * <p>{@code code} is a stable, machine-readable identifier (e.g. {@code INSUFFICIENT_BALANCE})
 * that API clients can rely on, unlike the human-readable message, which may change.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;

    protected DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

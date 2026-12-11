package com.felipevelasque.wallet.common.exception;

/**
 * Knows nothing about HTTP: {@code GlobalExceptionHandler} picks the status from the subclass.
 * Clients can rely on {@code code}; the message may change.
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

package com.felipevelasque.wallet.common.exception;

/**
 * The request conflicts with the current state (e.g. e-mail already registered).
 * Mapped to 409 Conflict.
 */
public class ConflictException extends DomainException {

    public ConflictException(String code, String message) {
        super(code, message);
    }
}

package com.felipevelasque.wallet.common.exception;

/** Conflicts with the current state (e.g. e-mail already registered). 409. */
public class ConflictException extends DomainException {

    public ConflictException(String code, String message) {
        super(code, message);
    }
}

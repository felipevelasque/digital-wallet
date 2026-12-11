package com.felipevelasque.wallet.common.exception;

/** Malformed input that Bean Validation does not cover (e.g. a missing or invalid header). 400. */
public class InvalidRequestException extends DomainException {

    public InvalidRequestException(String code, String message) {
        super(code, message);
    }
}

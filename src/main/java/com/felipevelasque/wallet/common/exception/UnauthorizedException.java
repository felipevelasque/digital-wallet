package com.felipevelasque.wallet.common.exception;

/** The caller could not be authenticated (e.g. wrong e-mail or password). Mapped to 401. */
public class UnauthorizedException extends DomainException {

    public UnauthorizedException(String code, String message) {
        super(code, message);
    }
}

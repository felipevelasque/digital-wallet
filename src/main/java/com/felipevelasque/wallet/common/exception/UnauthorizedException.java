package com.felipevelasque.wallet.common.exception;

/** 401. */
public class UnauthorizedException extends DomainException {

    public UnauthorizedException(String code, String message) {
        super(code, message);
    }
}

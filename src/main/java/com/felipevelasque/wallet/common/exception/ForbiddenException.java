package com.felipevelasque.wallet.common.exception;

/** Authenticated, allowed to see the resource, but not to perform this action on it. 403. */
public class ForbiddenException extends DomainException {

    public ForbiddenException(String code, String message) {
        super(code, message);
    }
}

package com.felipevelasque.wallet.common.exception;

/** Something the client asked for does not exist. Mapped to 404 Not Found. */
public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String code, String message) {
        super(code, message);
    }
}

package com.felipevelasque.wallet.common.exception;

/** 404. */
public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String code, String message) {
        super(code, message);
    }
}

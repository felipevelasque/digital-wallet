package com.felipevelasque.wallet.common.exception;

/**
 * The request is well-formed, but a business rule forbids it (e.g. insufficient balance).
 * Mapped to 422 Unprocessable Content.
 */
public class BusinessRuleException extends DomainException {

    public BusinessRuleException(String code, String message) {
        super(code, message);
    }
}

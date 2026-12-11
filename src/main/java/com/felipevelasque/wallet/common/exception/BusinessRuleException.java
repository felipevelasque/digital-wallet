package com.felipevelasque.wallet.common.exception;

/** Well-formed request that a business rule forbids. 422. */
public class BusinessRuleException extends DomainException {

    public BusinessRuleException(String code, String message) {
        super(code, message);
    }
}
